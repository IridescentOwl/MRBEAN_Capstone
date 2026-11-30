# MRBEAN backend plan

Status: **IMPLEMENTED 2026-10-24**, checkpoints 0–7 below. Server and on-phone account manager are tested; the Flutter screens are not built. The plan text is kept as agreed; section 8 records what was built, deviations and test results.

## 1. The big picture

```
 phone (survivor or rescuer)                                server (online backend)
 +---------------------------------------------+            +------------------------------+
 | Flutter screens                              |            | Spring Boot + MongoDB        |
 |   | typed calls / events (platform channel)  |  internet  |                              |
 | On-phone service layer ("offline backend")   | ---------> | /v1/health  /v1/records      |
 |   | wraps                                    | <--------- |   signed receipts            |
 | Mesh engine (unchanged code)                 |            | /api/auth  /api/rescuer/...  |
 +---------------------------------------------+            +------------------------------+
        ^  BLE / Wi-Fi Direct (mesh, engine only)
        v  other phones
```

- **Offline:** phones swap records over the mesh. All of this is engine work; the backend does nothing here.
- **Online:** as soon as any phone has internet, the engine uploads everything it holds, its own records and those relayed from others, with no user action. The server answers each record with a signed receipt, which is the "data arrived" signal. The receipts then spread through the mesh.
- **Rescuers:**
  - Online, they log in and read decrypted data from the server: list, heatmap and SOS queue.
  - Offline, their phone decrypts what it collects from the mesh, as the engine already does.
- **Survivors** see nothing from the server.

## 2. Keys: the "least engine change" choice

The engine already uses three key pairs, made by `tools/LabAuthorityTool.java`. The private halves live only in `.tooling/lab-authority/`:

| Key | What it does | Public half (on phones) | Private half (after this plan) |
|---|---|---|---|
| recipient | Every record is encrypted so this key can open it | in the app's debug assets | **server** (to decrypt uploads) + inside rescuer grants |
| ingest | Server signs health replies and receipts with it, so phones know they reached the real server | in the app's debug assets | **server** |
| issuer | Signs rescuer grants (the "you are a rescuer" credential) | in the app's debug assets | **server** (issues grants after rescuer login) |

**Decision:** keep these exact keys and formats, and move the private halves onto the server.
- The server reads them from a folder given by an environment variable. They are never committed and never put in the APK.
- Zero engine code changes: the engine still trusts the same public keys.
- Cost: security stays at the engine's `TEST_ONLY_RSA_AES_V1` level, with one shared recipient key. That is fine for the capstone and stated as a limitation.

**Upload authentication:** none per user.
- Each record is already signed by the phone that created it, and the server checks that signature.
- The engine's optional shared header `X-MRBEAN-Lab-Token` is used as an app-wide upload token.
- Login tokens therefore never expire mid-disaster, and no engine change is needed.

## 3. Online backend work

1. **Accounts and login**
   - Register with name, phone number, email, password and medical info; `/api/auth/login` uses email or phone plus password. This happens online, once, at first launch.
   - On first login the app also sends the phone's device public key, which the engine already exports. The server links that key to the account, so records signed by that phone are matched to the person.
   - Role comes from the database: SURVIVOR by default. An ADMIN endpoint sets RESCUER.
   - Fixes:
     - JWT secret from an environment variable;
     - role checks on every read endpoint (today any logged-in user can read the dashboard);
     - field-name bugs in `User` (`Fullname`, `Accountstatus`).
2. **Ingest, matching the engine's existing contract**
   - `GET /v1/health?nonce=` signs `"MRBEAN-HEALTH-1:"+nonce` with the ingest key.
   - `POST /v1/records` accepts up to 8 envelopes. For each one it checks the origin signature, stores it once by ID (a repeat upload gets the same receipt), and returns a signed receipt.
   - The engine-side reference implementation is `tools/LabIngestServer.java`; the server code mirrors it.
3. **Decrypt and project**
   - Each new envelope is decrypted with the recipient key and turned into a per-survivor view: latest location and accuracy, battery, charging, SOS count, latest SOS text and time, last seen, and history.
   - The view is joined to the account profile through the device key.
   - Raw envelopes are kept unchanged.
4. **Rescuer API (RESCUER or ADMIN only)**
   - `GET /api/rescuer/survivors`
   - `GET /api/rescuer/heatmap` (latitude/longitude points with weight)
   - `GET /api/rescuer/sos`
   - `GET /api/rescuer/survivors/{id}`
   - `POST /api/rescuer/grant`: takes the rescuer's device and origin public keys (from `MeshApi.identity()`). It returns a device-bound grant **sealed to the origin key** (`RescuerVault.sealGrant`, engine change E2), so a captured response is useless to anyone else. The rescuer phone imports it once (`MeshApi.importGrant`) and can then decrypt offline.
   - The server reuses the engine's own code from `mrbean-engine-core.jar` (`gradlew :engine:engineCoreJar`, engine change E8) for decoding, verifying, decrypting, receipts and grants. See `mesh_engine/docs/engine-api.md` and `system-architecture.md`.
5. **Remove:**
   - `/api/sync` with plaintext survivors;
   - the `cluster` and `dashboard` modules;
   - `predictedSeverity`.

   Clusters are engine-internal and severity was dropped.
6. **Tests, Swagger docs, and a `docker-compose.yml`** (MongoDB plus the server) for running on a laptop on the LAN.

## 4. On-phone service layer ("offline backend")

The engine stays as it is. This is a new Android/Java layer inside the Flutter app:
- **Bundle the engine** library and the public key assets into the Flutter Android app, as `harness` does today.
- **Platform channel** `org.mrbean/engine`: login state, start/stop, send SOS, import grant, export device key, and rescuer paged reads. It reuses `NativeEngineService` intents and `DebugSecurity` actions underneath.
- **Event channel:** engine status, new nearby SOS, upload receipts.
- **Configuration:** set the delivery base URL to the server and the upload token. Upload is then automatic through the existing `ProbeCoordinator` and `DeliveryRunner`.

## 5. Small engine touches (configuration, not logic)

- Server base URL and token come from app configuration instead of the debug settings screen.
- The lab key assets are debug-only today. For the demo, either ship the debug build, or allow the same public assets in a "demo" build flavour.

Neither change touches simulation code, so the paper's evaluation stays valid.

## 6. Assumptions (correct me if wrong)

- Name, phone and medical info are **not** sent through the mesh. Offline rescuers see device ID, location, battery and SOS; names appear online. Adding it later means a new record type, which is an engine change.
- The server runs on a laptop on the same Wi-Fi for the demo (HTTP in the debug build).
- The Flutter screens are built separately. This plan delivers the native bridge, the Dart API wrapper and the server.

## 7. Order of work

1. Backend auth and role fixes.
2. Ingest contract and receipts, tested against the real engine using the debug app on a phone.
3. Decrypt and project, then the rescuer API and heatmap.
4. Grant issuing; check a rescuer phone imports it and decrypts offline.
5. Native bridge and Dart API in the Flutter app.
6. End-to-end demo: offline mesh, then one phone goes online, then the rescuer sees the heatmap.

## 8. Implementation record (2026-10-24)

### What was built

| Area | Files | Notes |
|---|---|---|
| Toolchain | `pom.xml`, `scripts/env.ps1`, `scripts/update-engine-core.ps1`, `engine-lib/` | Java 17 target (was 21: the only JDK here is the engine's JDK 17; runs on newer JDKs). Engine core and client jars in a project-local Maven repository; the script also clears the `~/.m2` copy, because Maven never re-reads the same version |
| Accounts | `auth/*`, `device/*`, `admin/*`, `security/*` | Register requires full name, email, phone and password. Email is stored lower-case; phone is normalised (`+` and digits, 7–15 digits). Login with email **or** phone. Role always SURVIVOR at sign-up; an ADMIN assigns roles. First admin comes from `MRBEAN_ADMIN_*`. The JWT secret comes from `JWT_SECRET` and startup fails without 32+ characters. The token carries only user ID and role, and the filter reloads the account per request, so role changes and blocks apply at once. Device linking checks that the fingerprints match the posted keys; a phone linked to another account gets 409 |
| Ingest | `ingest/controller/IngestController`, `ingest/service/IngestService` | Exactly the engine contract (`/mrbean/v1/health`, `/mrbean/v1/records`, binary), using the engine's own codec, `SosEvent.validate` and `Receipt`. Each record is stored once by ID (insert-only; races are handled) and the receipt is issued only after storage. Same ID with different content gets `CONFLICT`, and the first copy wins. Invalid records get `INVALID_ENVELOPE`. Malformed batches get 400, oversized ones 413, a wrong token 401 |
| Decrypt and project | `ingest/service/ProjectionService`, `survivor/*` | `Crypto.open` with the recipient key produces `observations`, `sos_events` and `survivors`. "Latest" goes by sequence; the last **known** location is kept. A closure arriving before its SOS is handled. Synthetic harness data is stored but hidden; records for another recipient are kept as UNDECRYPTABLE. Unfinished projections are retried at startup. Plaintext is never logged |
| Rescuer API | `rescuer/*` | survivors, survivor detail (+100 history), SOS queue, heatmap (weight 3 for an active SOS), stats, grant |
| Grant | `rescuer/service/GrantService` | `Credential.issue` + `RescuerVault.bundle`, sealed with `RescuerVault.sealGrant` to the phone's origin key. Every grant is logged in `grants` |
| Removed | `sync/`, `cluster/`, `dashboard/`, old `survivor/` | Plaintext cluster-leader sync replaced by the engine contract (recoverable from git) |
| On-phone manager | `mesh_engine/client` (`AccountManager`, `ServerClient`, `AppEngine`, `SessionStore`) | Pure Java 8 + org.json (built into Android). One call does login → link phone → `configureServer` → (rescuer) download and import the sealed grant. `refresh()` applies promotion/demotion |
| Flutter glue | `Frontend/android/app/...` (`MrbeanApplication.kt`, `EngineBridge.kt`, `MainActivity.kt`, manifest, `network_security_config.xml`, `build.gradle.kts`), `Frontend/lib/mrbean/mrbean_engine.dart` | MethodChannel `org.mrbean/engine`. minSdk raised to 23 (engine). Cleartext HTTP allowed for the LAN demo only. Engine AAR, client jar and **public** lab keys are copied by `mesh_engine/scripts/export-for-flutter.ps1` |

### Deviations from sections 1–7

- Java 17 instead of 21 (toolchain on this machine; no code relies on 21).
- The server returns `uploadToken` and `serverUrl` with every login, so the app never hard-codes them.
- `/api/auth/register` also accepts `device`, so sign-up and phone linking are one step.
- Upload authentication is the app-wide token only (as planned). Records from phones not linked to an account are kept and shown as `linked:false`. They are not rejected, because a relay may carry a survivor whose phone never reached the server.
- The JWT lasts 30 days (`JWT_EXPIRATION_MS`). It is only for rescuer views and grants; uploads never need it.
- Not built: rate limiting, HTTPS, a Flutter UI, push notifications to rescuers.

### Checkpoint results

| CP | What | Result |
|---|---|---|
| 0 | Existing backend builds on JDK 17; context loads on embedded MongoDB 7.0.14 | PASS |
| 1 | Accounts and roles (`AuthFlowTest`, 8 tests): required fields, normalisation, duplicates, login by email or phone, tampered or missing token 401, device link plus forged-fingerprint and hijack refusal, role change effective on the same token, blocked account, admin self-change refused | PASS |
| 2 | Engine contract (`IngestContractTest`, 6 tests) with the **engine's** `HttpDeliveryAdapter` and `DeliveryRunner`: probe SUCCESS / AUTH_REJECTED / wrong pinned key, receipts verify and are identical on repeat, CONFLICT, tampered record rejected and never stored, 21-record drain, 400/413 | PASS |
| 3 | Rescuer views (`RescuerViewTest`, 4 tests): decrypted and linked, SOS first, out-of-order sequence, last known location kept, multi-line SOS text, closure before creation, synthetic and foreign-recipient records hidden, every rescuer endpoint 403 for survivors | PASS |
| 4 | Grant (`GrantFlowTest`, 3 tests): sealed grant opens only on its phone, the engine `RescuerVault` imports it and decrypts an SOS offline, recipient key not visible on the wire, survivor 403, someone else's phone 409, mismatched key 400 | PASS |
| 5 | Live smoke: packaged jar plus MongoDB with the **real lab keys** pinned by the debug APK. The engine's `tools/LabIngestSmoke` gave probe SUCCESS and 3/3 ACCEPTED with stable receipts. HTTP: admin login 200, sign-up 201, survivor on rescuer API 403, promotion 200, rescuer stats 200, OpenAPI lists all 16 paths | PASS |
| 6 | Phone account manager: `mesh_engine/client` 6 host tests, and `PhoneAccountManagerTest` (3 tests) against the real server. Survivor sign-up configures automatic upload and the records match the account. Promotion then refresh gives the grant, offline decrypt works, and the server queue and heatmap are readable; demotion removes access. Login by phone links a second phone. Found and fixed: fixed-length streaming hid the error code of a 401 (`ServerClient`) | PASS |
| 7 | Flutter glue: engine AAR and client jar build and export, and only public keys are copied. Kotlin glue compiles and the APK assembles against the real AAR and jar with stand-ins for the 5 Flutter API classes used (scratch project). Dart wrapper **not compiled** (no Flutter/Dart SDK on this machine) | PARTIAL |

| 8 | Engine and backend end to end (`MeshToRescuerEndToEndTest`): 4 simulated phones on the engine's real `RecordRepository` (SQLite), `ChecklistSync`, `DeliveryRunner`, receipts, `RescuerVault` and `RescuerQuery`. Ravi's SOS goes A→B→G over the mesh, G uploads all 4 records, receipts go back, and the rescuer reads it online with name and medical info. The rescuer phone meeting only B decrypts it offline, closes it with the grant proof, B relays the closure, and the server shows it closed by a rescuer | PASS |
| 9 | Laptop deployment on F: (MongoDB 7.0.14 `F:\programs\mongodb`, `.env`, `run.ps1`). The engine's `LabIngestSmoke` through the **Wi-Fi address** gives probe SUCCESS and 3/3 receipts; a wrong token gives AUTH_REJECTED; `set-role.ps1` promotes and demotes on the live server | PASS (from the laptop; phones need the firewall allowed) |
| 10 | Debug app 0.12.0 "Phase 12" section (same wiring as the Flutter bridge) and the device test `BackendIntegrationTest` build. Lint: 0 errors. `verify-apk`: PASS. The release APK has no lab assets | BUILT, phone run pending (`mesh_engine/docs/checkpoints/phase-12-guide.md`) |
| 11 | Duplicate uploads (`DuplicateUploadTest`, 4 tests, 2026-10-25): the same records uploaded by the survivor and two relays, 12 uploaders at the same moment, a startup re-projection after a crash, and an SOS re-uploaded after its closure. Each case gives one stored envelope, one identical receipt for every uploader, one observation per record, one SOS, and correct counts. **Found and fixed two bugs.** (a) Concurrent uploads lost `uploadCount`, `conflicts` and `projection` updates (whole-document read-modify-save; 12 uploads counted as 1, and `projection` could fall back to PENDING) → atomic `$inc` / `$set`. (b) Re-projection added `observationCount` again (5 records counted 10) → count recomputed from `observations`. Repeated 5 times: stable | PASS |
| 12 | SOS without open/close or text, and the public key at login (2026-10-25, decision in `mesh_engine/docs/decisions.md`). `sos_events` has no `help` or `closed*` fields; `/sos` lists every SOS with `uploads`; `?sosOnly=` replaces `?activeSosOnly=` and `?status=`. Login, register and `me` return `recipientPublicKey` and `recipientFingerprint`, and the phone's `AccountManager` refuses a different key. Retired closures are refused at ingest (`INVALID_ENVELOPE`). Older SOS text is ignored, and its location is still used. Tests changed: `RescuerViewTest`, `DuplicateUploadTest`, e2e (the rescuer re-uploads instead of closing: one SOS, `uploads` = 2), plus the client `AccountManagerTest` (key mismatch) | PASS |

Total: 30 backend tests + 7 client tests, all passing (2026-10-25).

**Not run, and needs the owner:**
- `flutter build apk` with the real Flutter SDK.
- On phones: sign-up, automatic upload over Wi-Fi to the laptop, rescuer grant import through `MeshApi.importGrant`, and an offline rescuer snapshot.
