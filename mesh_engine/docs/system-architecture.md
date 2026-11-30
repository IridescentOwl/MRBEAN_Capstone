# MRBEAN system architecture (decided 2026-10-24)

This document describes how the whole system fits together: the mesh engine, the app around it, and the online server.

Related documents:
- [implemented_architecture.md](implemented_architecture.md): the engine's internals.
- [integration-plan.md](integration-plan.md): why each change was made, and the devil's-advocate review.
- [engine-api.md](engine-api.md): the typed API.

## 1. One-paragraph summary

Every phone runs the MRBEAN app. The app wraps the mesh engine, an Android foreground service.

The engine:
- records its owner's encrypted status every minute, and an SOS on request;
- swaps copies of all records with every phone it meets, over Bluetooth LE and Wi-Fi Direct.

A rescuer gets the data in one of two ways:
- **Offline:** the rescuer's phone meets any phone of a group. The rescuer is verified by a server-issued, device-bound grant, receives every record that phone carries (SOS first), and decrypts them on the phone.
- **Online:** any phone of the group gets internet access and uploads every record it holds to the server, automatically. The server decrypts them and shows logged-in rescuers a survivor list, an SOS queue and a heatmap.

Records are encrypted from the moment they are created. Only the origin phone, rescuers holding a grant, and the server can read them.

## 2. Components

```
+------------------------------- Phone (survivor or rescuer, same app) -------------------------------+
|  Flutter UI           login / survivor home + SOS / rescuer map, list, SOS queue                    |
|      | MethodChannel "org.mrbean/engine" (JSON in/out)                                              |
|  On-phone service layer ("offline backend", Kotlin/Java in the Flutter Android app)                 |
|      - MeshApplication subclass (one engine owner)                                                  |
|      - bridge: MeshApi calls, 1-2 s status polling, token + profile in secure storage               |
|      - talks HTTPS/HTTP to the server for login, grant download, rescuer reads                      |
|      | MeshApi (typed, JSON)                                                                        |
|  Mesh engine (Android library)   sampling, encryption, SQLite store, BLE + Wi-Fi Direct sync,       |
|                                  clusters + probing, automatic upload + receipts, rescuer vault     |
+-----------------------------------------------------------------------------------------------------+
        ^ BLE / Wi-Fi Direct (engine only)                    | automatic upload (engine) + app calls
        v other phones                                        v
+------------------------------------ Online backend (Spring Boot + MongoDB) -------------------------+
|  /mrbean/v1/health, /mrbean/v1/records   engine ingest contract (signed health, signed receipts)     |
|  /api/auth/*                             register, login (email or phone + password), device linking |
|  /api/rescuer/*                          survivors, SOS queue, heatmap, history, sealed grant        |
|  /api/admin/*                            role assignment                                             |
|  uses mrbean-engine-core.jar to verify, decrypt and sign with the engine's exact code                |
+-----------------------------------------------------------------------------------------------------+
```

Responsibilities:

| Concern | Owner |
|---|---|
| Discovery, sync, clusters, probing, upload scheduling, retries, receipts | Mesh engine only |
| Sampling battery and location, encrypting, storing, SOS records | Mesh engine |
| Account login, token storage, server address, permission prompts, UI | App (on-phone layer + Flutter) |
| Account database, roles, device-key linking, ingest, decryption, rescuer views, grant issuing | Server |

## 3. Identities

| Identity | Created where | Used for |
|---|---|---|
| Account (name, phone, email, password, medical info, role) | Server, at first online sign-up | Login, profile shown to rescuers, role check |
| Source key (`sourceFingerprint`) | Phone hardware keystore, first engine start | Signs every record the phone creates; the server links it to the account at login |
| Device proof key (`deviceFingerprint`) | Phone keystore | A rescuer grant is bound to it; signs per-session and per-record proofs |
| Origin key (`originFingerprint`) | Phone keystore (decrypt-only) | Opens the phone's own records; the server seals the rescuer grant to it |
| Role | Server database: SURVIVOR by default, RESCUER/ADMIN assigned by an admin | Server endpoints, and whether a grant is issued |

The engine itself never trusts a role flag. On the phone, rescuer power comes only from an imported grant that is:
- signed by the pinned issuer key;
- bound to that phone's device key.

## 4. Keys (least-change choice)

The engine's existing three key pairs are kept unchanged. The private halves move from the laptop folder `.tooling/lab-authority/` to the server's key folder, set by environment variable `MRBEAN_KEY_DIR`. They are never in git and never in the app.

| Key | Public half on phones (app assets `lab/*.der`) | Private half used by the server to |
|---|---|---|
| recipient | encrypt every record | decrypt uploaded records; put into rescuer grants |
| ingest | check health replies and receipts | sign health replies and receipts |
| issuer | check rescuer grants and proofs | sign rescuer grants |

Security level stays the engine's `TEST_ONLY_RSA_AES_V1`: one shared recipient key, RSA-2048, AES-256-GCM.

## 5. Flows

### 5.1 First launch (online, once)

Done by `AccountManager` (module `client/`) through the app's MethodChannel; the UI only calls `setServer`, `register`/`login`.

1. The app starts the engine. The engine creates the keys and the store.
2. The user registers or logs in: name, phone, email, password and medical info. The app sends `MeshApi.identity()` with the login.
3. The server links `sourceFingerprint` to the account (several are allowed per account) and returns a JWT plus the server URL, upload token and the **app-wide public key** (`recipientPublicKey`, `recipientFingerprint`).
4. The app checks that this key is the one built into the engine (`MeshApi.identity().recipientFingerprint`; otherwise `RECIPIENT_KEY_MISMATCH`, and nothing is stored or uploaded), then calls `MeshApi.configureServer(url, token)`.
5. **If the role is RESCUER:** the app calls `POST /api/rescuer/grant` with the body `MeshApi.identity()`, which carries the device and origin public keys. The server returns a grant sealed to the origin key, and the app calls `MeshApi.importGrant(bytes)`. The phone can now decrypt offline. A single captured response is useless to anyone else.

### 5.2 Offline (the disaster)

- Every 60 s the engine records battery, charging and location. Location comes from the network provider plus a bounded GPS window every 300 s. Records are encrypted.
- SOS (changed 2026-10-25): the app calls `MeshApi.sos()`. The SOS is one IMPORTANT record holding the current observation only: no text, no open/close. A new SOS is a new event. It spreads through the whole mesh by sync. Separately, the origin alerts its **directly connected** phones 5 times, 60 s apart (an alert waits until a neighbor is connected). Receivers notify once and never re-alert. Who the survivor is (name, medical info) comes from their account on the server.
- The engine syncs with every neighbour every 120–180 s, immediately on new contacts and SOS. Each phone keeps up to 512 records: the last 10 routine records per person, and SOS records are never pruned.
- Cluster heads probe for internet every 60 s; members stop after 10 failures while covered.

### 5.3 Rescuer meets any phone (offline)

1. A connection is established and the rescuer proves its grant for that session.
2. The survivor phone starts an urgent sync, SOS first. The rescuer receives every record that phone carries, which covers survivors it never met.
3. The app calls `MeshApi.rescuerSnapshot()`. Every item is decrypted behind a fresh device proof, and the result is shown on the rescuer map and in the list.
4. The rescuer can read every survivor's records because the grant is the private half of the **one app-wide key** that every phone encrypts to. There is nothing to close: each SOS is a snapshot, and the latest one shows where the person is now.

### 5.4 Any phone gets internet

1. The engine's probe sends `GET {url}/v1/health?nonce=…`. The server signs `MRBEAN-HEALTH-1:<nonce>` with the ingest key. Captive portals and fake networks fail this check.
2. The engine posts batches of up to 8 envelopes to `POST {url}/v1/records` (up to 8 batches per cycle), with header `X-MRBEAN-Lab-Token: <app upload token>`.
3. The server, for each envelope:
   - verifies the signature with the engine's code;
   - stores it once by record ID (a repeat gets the same receipt);
   - decrypts it with the recipient key into the survivor view;
   - returns a signed receipt.
4. The engine stores the receipts and spreads them through the mesh, so other phones stop re-uploading those records. Receipts never delete records.
5. No user action is involved, and survivors see nothing about it.

### 5.5 Rescuer reads the server (online)

The rescuer logs in, and the role is checked in the database. The app reads:
- `GET /api/rescuer/survivors[?sosOnly=true]`
- `/sos` (every SOS, newest first, with `uploads` = how many times phones delivered it)
- `/heatmap`
- `/stats`
- `/survivors/{sourceFingerprint}`

The app merges this with any offline snapshot by record ID.

## 6. What the server stores

| Collection | Content |
|---|---|
| `users` | account, BCrypt password hash, role, status, medical info |
| `devices` | `sourceFingerprint`, device and origin fingerprints and public keys, owning user, first/last seen |
| `envelopes` | canonical envelope bytes as received (encrypted), record ID, content hash, receipt, received-at, uploader address |
| `observations` | decrypted fields per record: source, sequence, battery, charging, location (lat, lon, accuracy, fix time), phone time, server receive time |
| `sos_events` | event ID, source, sequence, location, battery and phone time at SOS (no text, no open/close since 2026-10-25) |
| `survivors` | per source: latest observation by **sequence**, SOS count, linked account profile, `UNLINKED` flag |
| `grants` | who received a grant, for which device, when |

Key rotation, for when a grant phone is lost:
1. Generate new keys with `LabAuthorityTool`.
2. Ship new public assets in an app update.
3. The server keeps the old recipient key to read old records.

## 7. Non-goals and limitations (stated, not hidden)

- **One shared recipient key and no grant revocation.** Profile `TEST_ONLY_RSA_AES_V1`.
- **No boot auto-start.** The service runs after the app is opened.
- **Name and medical info cross the mesh only inside SOS text.** Routine records carry battery and location only.
- **HTTP to a laptop for the demo.** Records stay encrypted, the health reply and receipts are signed, and grants are sealed; only the upload token is visible on the LAN.
- **Not measured on phones:** GPS-in-blackout, gateway upload, and Wi-Fi Direct alongside a normal Wi-Fi connection. These are owner checks (integration-plan V4).
