# Backend architecture

Written 2026-10-26 from the code. Version: `mrbean-backend 0.0.1-SNAPSHOT`, engine core `0.11.1` (see `engine-lib/SOURCE.txt` for the exact engine build it contains).

## 1. What the server is for

MRBEAN works without the internet: phones record their owner's state, encrypt it, and pass copies to every phone they meet. The server is the place where that data ends up **once any phone gets back online**, and the place rescuers read it from.

The server has three jobs:

1. **Receive** — accept records uploaded automatically by any phone, check they are genuine, store each once, and answer with a signed receipt.
2. **Make readable** — decrypt each stored record into a survivor's location, battery and SOS, and keep a per-survivor summary.
3. **Serve people** — accounts and roles; rescuer views (survivors, SOS queue, heatmap, statistics); the rescuer's offline decryption key ("grant").

What it deliberately does **not** do:
- It never takes part in the mesh. Phones swap records with each other over Bluetooth / Wi-Fi Direct without the server.
- Survivors cannot read anything from it.
- It never changes or deletes an uploaded record, and a receipt never deletes anything on a phone.

## 2. Where it sits in the system

```
   survivor phones (mesh engine)                         laptop / server
 +-------------------------------+   any phone with     +-----------------------------------------+
 | records: signed + encrypted   |   internet, no login | Spring Boot 3.5 (Java 17+) :8080        |
 |  A <-BLE/Wi-Fi Direct-> B     | -------------------> |  /mrbean/v1/health   signed proof        |
 |  B carries A's records         |   binary batches    |  /mrbean/v1/records  store + receipt     |
 +-------------------------------+ <------------------- |        |                                 |
          ^   receipts spread back over the mesh        |        v decrypt (recipient key)         |
          |                                             |  envelopes -> observations, sos_events, |
   rescuer phone ---- JSON + login token -------------> |             survivors                   |
   (online views, offline grant)  <-------------------- |  /api/auth  /api/rescuer  /api/admin    |
                                                         |        |                                |
                                                         |   MongoDB 7.0 (127.0.0.1:27017, db mrbean)
                                                         +-----------------------------------------+
```

Two separate channels reach the server:

| Channel | Path prefix | Caller | Authentication | Format |
|---|---|---|---|---|
| **Data upload** | `/mrbean/v1/**` | The mesh engine on any phone, automatically | Each record's own signature + optional app-wide upload token header `X-MRBEAN-Lab-Token`. **No user login** | Binary (engine canonical encoding) |
| **People** | `/api/**` | The app's account layer (`AccountManager`), scripts, Swagger | Login token (JWT) and role | JSON |

The two are joined by the phone's **source fingerprint** (SHA-256 of the phone's signing public key). It is on every record, and a phone's account link stores it.

Why uploads need no login: a relay phone uploads records that belong to other people, and a survivor may be logged out or never have signed up. Delivery is a safety function, so it must not depend on anyone's session.

## 3. Components (packages)

| Package | Main classes | Responsibility |
|---|---|---|
| `ingest` | `IngestController`, `IngestService`, `ProjectionService`, `StoredEnvelope` | The engine's upload contract; storing envelopes; receipts; decryption into survivor data |
| `survivor` | `Observation`, `SosRecord`, `SurvivorState` + repositories | The readable (decrypted) data |
| `auth` | `AuthController`, `AuthServiceImpl`, `User`, `MedicalInfo`, DTOs | Sign-up, login (email or phone), current account |
| `device` | `DeviceService`, `Device`, `DeviceLinkRequest` | Links a phone's engine keys to an account |
| `rescuer` | `RescuerController`, `RescuerService`, `GrantService`, `RescuerViews`, `GrantRecord` | Rescuer read views and the offline grant |
| `admin` | `AdminController`, `AdminBootstrap` | Roles, account status, unlinking phones; first admin from `.env` |
| `security` | `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `CustomUserPrincipal` | Access rules, login tokens, role reloaded per request |
| `config` | `KeyMaterial`, `MrbeanProperties`, `MongoConfig`, `SwaggerConfig` | The three key pairs; settings; auditing; OpenAPI |
| `common` | `ApiResponse`, `ApiException`, `GlobalExceptionHandler`, `SecurityUtils` | Response envelope and error codes |

### Engine code reused by the server

The server does not re-implement the engine's formats. It depends on `org.mrbean:mrbean-engine-core:0.11.1`, a pure-Java jar built from the mesh engine (`gradlew :engine:engineCoreJar`) and installed into the project-local Maven repository `engine-lib/` by `scripts/update-engine-core.ps1`.

| Engine class | Used by the server for |
|---|---|
| `EnvelopeCodec`, `Envelope`, `Bytes` | Decoding uploaded records and encoding binary answers |
| `SosEvent.validate`, `SosEvent.parse`, `SosEvent.isEvent/current` | Exactly the checks every phone makes before storing a record (signature, structure, recipient key) |
| `Crypto.open`, `Crypto.sign`, `Crypto.fingerprint`, `Crypto.publicKey` | Decryption, signing, key checks |
| `Receipt.issue` | The signed receipt format phones verify |
| `HttpDeliveryAdapter.healthBody`, `MAX_BATCH` | The health message and batch limit, so both sides agree |
| `Credential.issue`, `RescuerVault.bundle`, `RescuerVault.sealGrant` | Building the rescuer's sealed grant |

`mrbean-client` (the phone's account manager) is used **only by the tests**, to drive the server exactly as a phone would.

**After any engine change, run `scripts/update-engine-core.ps1`**, otherwise the server and phones may disagree on formats.

## 4. Flows

### 4.1 A phone proves it reached the real server (health check)

1. The engine's probe calls `GET /mrbean/v1/health?nonce=<64 hex>` with header `X-MRBEAN-Lab-Token`.
2. The server signs `"MRBEAN-HEALTH-1:" + nonce` with the **ingest private key** and returns `{text, signature}` in the engine encoding.
3. The phone checks the signature against the ingest public key built into the app. A captive portal, hotel login page or fake server cannot produce it, so the phone never uploads to them.

Status codes the engine understands: `200` proof, `401` wrong token (`AUTH_REJECTED`), `400` bad nonce.

### 4.2 Upload, storage and receipt

1. The engine's `DeliveryRunner` sends `POST /mrbean/v1/records`: a binary batch of 1–8 canonical envelopes (each ≤ 8 192 bytes; whole request ≤ 8 × 8 300 + 16 bytes).
2. The whole batch is parsed first. A malformed batch is refused as a whole (`400`); a too-large one gets `413`; a wrong token `401`.
3. Each item, independently:
   - decode it; if that fails → `INVALID_ENVELOPE`;
   - `SosEvent.validate(record, recipientPublic)`: the creator's signature, structure, and (for SOS) the app-wide recipient key. Fails → `INVALID_ENVELOPE`, nothing stored. Retired SOS closure records also fail here;
   - look the record ID up in `envelopes`:
     - **new** → insert the exact bytes together with a freshly signed receipt, then decrypt (4.3), answer `ACCEPTED` + receipt;
     - **known, same content hash** → atomic `uploadCount + 1`, answer `ACCEPTED` with the **same** receipt as before;
     - **known, different content** → atomic `conflicts + 1`, answer `CONFLICT` (the first copy wins);
     - storage error → `STORAGE_UNAVAILABLE` (the phone retries next cycle with the same ID).
4. The phone verifies every receipt with the ingest public key, saves it, and marks the record delivered. Receipts then spread to other phones over the mesh, so they stop re-uploading it.

A receipt is only issued **after** the envelope is durably stored. Decryption happens afterwards and can never cost the phone its receipt.

Two phones uploading the same new record at the same instant: the unique `_id` makes one insert fail with a duplicate key; the loser reads the winner's document and returns the winner's receipt. Counters use MongoDB `$inc`, never a whole-document save (a bug fixed on 2026-10-25, see [testing.md](testing.md)).

### 4.3 Decryption ("projection")

`ProjectionService.project` runs right after a new envelope is stored (serialized within one server instance):

| Record | Result (`envelopes.projection`) | Written |
|---|---|---|
| Routine reading | `PROJECTED` | one `observations` document; `survivors` summary updated |
| Current SOS | `PROJECTED` | `sos_events` document, its embedded reading in `observations`, `survivors` updated (SOS count, last SOS time) |
| Older SOS (before 2026-10-25, with text) | `PROJECTED` | as above; the text is ignored, the last line (the observation) is used |
| Retired SOS closure | `RETIRED` | nothing; kept only as evidence |
| Debug-app synthetic load (`TEST_ONLY SYNTHETIC …`) | `SYNTHETIC` | nothing shown to rescuers |
| Encrypted for a different recipient key | `UNDECRYPTABLE` | nothing; kept |
| Any exception | `FAILED` | retried at the next server start |

Rules in the survivor summary:
- "Latest" is decided by the record's **sequence number**, not the phone clock (clocks drift during long outages).
- The **last known location** is kept separately: a newer reading without a GPS fix never erases where the person was last seen.
- Counts (`observationCount`, `sosTotal`) are recomputed from the stored documents, so re-projecting after a crash never double-counts.
- Plaintext is never written to the log.

At startup (`ApplicationReadyEvent`), every envelope still `PENDING` or `FAILED` is projected again.

### 4.4 Sign-up, login and linking the phone

1. The app calls `POST /api/auth/register` (full name, email, phone, password, optional medical info, optional `device` = `MeshApi.identity()`), or `POST /api/auth/login` with email **or** phone plus password.
2. The account is always created as `SURVIVOR`. Email is stored lower-case; the phone number is normalised (`+` and digits, 7–15 digits). The password is stored as a BCrypt hash.
3. If `device` is present, `DeviceService` checks that each posted fingerprint really is the SHA-256 of the posted key, then links the phone's source fingerprint to the account. If another account already owns the phone, a survivor is signed in without linking it; rescuers, admins and grant requests are refused (`409`). The owner never changes.
4. The response contains the login token and an `engine` block: `serverUrl`, `uploadToken`, `recipientPublicKey`, `recipientFingerprint`. The app passes these to the engine (`configureServer`), after checking the recipient fingerprint equals the key built into the engine. From then on upload is automatic.

### 4.5 Rescuers

1. An admin promotes an account: `PUT /api/admin/users/{id}/role` (or `scripts/set-role.ps1`).
2. The token stays the same; `JwtAuthenticationFilter` reloads the account from MongoDB on **every** request, so the new role applies at once (and so does a demotion or block).
3. Online views (`/api/rescuer/survivors`, `/sos`, `/heatmap`, `/stats`) read the decrypted collections and join each survivor's fingerprint → `devices` → `users` to add name, phone and medical information. Phones never linked to an account appear with `linked: false`.
4. Offline grant: `POST /api/rescuer/grant` with the rescuer phone's `identity()`. `GrantService` links the phone to this rescuer, issues an issuer-signed credential bound to the phone's device key, bundles it with the **recipient private key**, and seals the bundle to the phone's hardware-backed **origin** public key. Only that phone's Android Keystore can open it. The grant itself is not stored; `grants` keeps an audit row.

## 5. Keys

| Key pair | Private half used by the server for | Public half |
|---|---|---|
| **ingest** | Signing health replies and receipts | Built into the app; phones pin it |
| **recipient** (the one app-wide key) | Decrypting uploaded records; inside every rescuer grant | Built into the app; every record is encrypted to it; also returned at login |
| **issuer** | Signing rescuer credentials inside grants | Built into the app |

They are loaded once at start from `MRBEAN_KEY_DIR` (`issuer|recipient|ingest-{public,private}.der`). Startup fails with a clear message if the folder or a file is missing, or a public and private half do not match. In the demo they are the mesh engine's TEST_ONLY lab keys from `mesh_engine/.tooling/lab-authority`. Details: [security.md](security.md).

## 6. Runtime and deployment

| Item | Value |
|---|---|
| Runtime | Java 17+ (built and tested on the engine's JDK 17, Azul Zulu 17.0.20.1) |
| Framework | Spring Boot 3.5.15 (web, security, validation, data-mongodb), jjwt 0.12.6, springdoc-openapi 2.8.9 |
| Database | MongoDB 7.0.14, database `mrbean`, `127.0.0.1:27017` only (phones never talk to MongoDB) |
| Listen address | `BIND_ADDRESS` (default `0.0.0.0`), port `PORT` (default `8080`) |
| Packaging | `target/mrbean-backend-0.0.1-SNAPSHOT.jar`, built by `scripts/run.ps1` when missing |
| Transport | Plain HTTP on the LAN for the demo (the debug app allows cleartext). Records are end-to-end encrypted and signed regardless; login tokens are not protected in transit |
| Scaling | One instance. Projection is serialized per instance; storage is safe with concurrent uploads |

How to run it: [operations.md](operations.md).

## 7. Limits (stated honestly)

- TEST_ONLY lab keys; one shared recipient key for every phone; grants cannot be revoked once on a phone (the `grants` log says who holds one).
- HTTP, no TLS; no rate limiting; no push notifications to rescuers; no rescuer dashboard UI (data is available through the API, `show-data.ps1` and Swagger).
- Single server instance.
- The Flutter app is not yet connected to this server on a phone; the debug app (`org.mrbean.harness` 0.12) is, through the same account layer.
