# MRBEAN roadmap: Stages 2 to 4 (plan only, nothing implemented)

Each gate needs your approval before the next begins. Detail for screens, models and error codes already exists in
`docs/frontend-integration-requirements.md` (IDs `FE-…`); this file sets order, dependencies and decisions.

## Gate 0: fix the baseline

1. ~~Fix B1~~ Done 2026-12-03.
2. Rebuild `engine-lib` (B5) and rerun backend tests.
3. Decide B2 now, because it changes `MeshApi.identity()` or adds a signing call.
4. Run the two-phone sync test (Scenario B). Integration on top of unverified radio sync would hide faults.

## Gate 1: decisions you need to make

| # | Question | Recommendation |
|---|---|---|
| D1 | Server calls from native `AccountManager` (FE-ARC-2) or a Dart HTTP client (your plan)? | Native `AccountManager`. It exists, is tested against the real server, and keeps token, key check and device link in one place. It would need token storage hardened (see 2B). |
| D2 | How to fix B2? | Challenge signed by the record signing key |
| D3 | Offline map tiles? | Bundle or pre-download one region; always keep a list view that needs no tiles |
| D4 | Add location sequence to the server view? | Yes, a small additive field |

## Stage 2: integration

### Architecture (confirmed against the code)

```
Flutter --MethodChannel "org.mrbean/engine"--> Android bridge --> MeshApi --> engine --BLE/Wi-Fi--> phones
                                                    |                          \--auto upload--> Spring --> MongoDB
                                                    \--> AccountManager --HTTP(S)--> /api/**
```

No extra backend. Mesh functions never wait on the server.

### 2B. Android (first)

- `class App : MeshApplication` as `android:name`; exactly one engine owner.
- Add `:engine` and `:client` as library modules; add the three public keys as `assets/lab/*.der`.
- `minSdk 23`, engine builds with Java 8 source, `compileSdk 35`.
- Bridge: one method per `MeshApi` call (`start, stop, identity, configureServer, clearServer, importGrant,
  removeRescuerAccess, status, sos, rescuerSnapshot`) and `AccountManager` call (`register, login, refresh, logout,
  sessionJson, rescuer`). Pass JSON strings through unchanged.
- Threading: engine callbacks arrive on engine threads, post replies to the main thread. `AccountManager` blocks on the
  network, so run it on a background executor. Add a timeout for every call.
- `SessionStore`: use Keystore-backed storage, not plain `SharedPreferences`.
- Permissions before `start`: fine location, Bluetooth scan/connect/advertise, nearby Wi-Fi, notifications; battery
  optimisation exemption. The engine already provides the foreground notification.
- Restart: the service does not return after reboot or process kill. Restart on app open and show STOPPED clearly.

### 2C. Flutter

- Keep Provider if the existing code uses it (to be checked when Flutter inspection is allowed).
- Layers: views → view models → repositories → one `MrbeanEngine` channel client. No channel calls from widgets.
- Typed models: `MeshStatus, Identity, Session, SnapshotItem, Observation, Survivor, SosEvent, HeatPoint, Stats`.
- Every screen has loading, empty, error, offline and stale states.
- Poll `status()` every 1–2 s only while visible. Orchestration (login → configure → grant) stays in `AccountManager`.
- Keep separate stores for: engine status, own telemetry, offline snapshot, online survivors, SOS events, session.

### 2D. Survivor screens

Login and register; start/stop; mesh role and direct peers (never call peers "survivors"); battery; location with age
and accuracy, or "unavailable"; SOS via `sos()` only, no REST call; show "saved on this phone", "passed to nearby
phone" only if evidence exists, and "received by server" when receipts cover it. `status()` does not currently say
whether a particular SOS has a receipt; add that field if the screen must promise delivery.

### 2E. Rescuer screens

Sources: `rescuerSnapshot()` (offline, needs grant imported while online) and `/api/rescuer/*` through
`AccountManager.rescuer()`. Map with markers, geographic clustering with survivor count and SOS count per group (not
mesh clusters), SOS styling, detail, list, SOS queue, battery and charging, accuracy, age, source badge
(online / offline / both), stale and unknown states. No location means list-only, never a marker at 0,0.

### 2F. Reconciliation rules

1. Survivor key = `sourceFingerprint`. SOS key = `eventId` (record ID in both sources). Record key = record ID.
2. Within one source, newer = higher `sequence`. Never order by phone clock.
3. Latest battery and latest location are chosen separately, each with its own sequence.
4. `null` means unknown and never overwrites a known value; keep the known value with its age.
5. Merge is a union. An empty or failed response never deletes cached data; removal needs an explicit user action.
6. Counts come from unique keys after the merge, not by adding online and offline totals.
7. Different fingerprints for one account (reinstall) stay separate entries, grouped by account only when linked.
8. Show phone time as "reported" and server `receivedAt` as "received"; flag large disagreement.
9. Skip `TEST_ONLY SYNTHETIC` records and retired closures; parse legacy SOS by last line.
10. Snapshot is limited to 512 records and 120 s; cache the last good one, encrypted, and clear it on access removal.

### 2G. Cloudflare (after local end-to-end passes; verify current Cloudflare limits first)

- Option to evaluate: Cloudflare Containers running the existing jar, fronted by a small Worker that only forwards.
- Build: multi-stage Dockerfile, JDK 17; `engine-lib` is committed, so the Maven build can resolve it.
- Database: MongoDB Atlas or another managed instance; container disk is not persistent. Confirm outbound
  connectivity from the container, backups and a restore drill.
- Cold start risk: the phone health probe allows 5 s to connect and 5 s to read. A sleeping JVM container would likely
  miss it. Keep it warm or accept a delayed first upload.
- Single instance: projection ordering is protected only inside one process.
- Keys are read from files in `MRBEAN_KEY_DIR`: an entry script must write them from secrets at start.
- Set `MRBEAN_PUBLIC_URL=https://…/mrbean`, `JWT_SECRET`, `MONGODB_URI`, `MRBEAN_UPLOAD_TOKEN`, admin variables.
- Binary bodies must pass through unchanged; recorded uploader addresses will be proxy addresses.
- If Containers do not fit, any small VM or container host with HTTPS keeps the same jar.

## Stage 3: system test scenarios

| ID | Scenario | Phones | Pass condition | Depends on | Now |
|---|---|---|---|---|---|
| A | Single survivor offline: start, telemetry, SOS, persistence, feedback | 1 | SOS stored and shown honestly with no network | Gate 0 | engine part verified with server down |
| B | Discover, handshake, sync, SOS transfer | 2 | same record IDs on both, no duplicates | Gate 0 | NOT TESTED |
| C | A → B → C relay, with interrupted sync | 3 | C holds A's SOS without meeting A | B | host only |
| D | Provision rescuer, go offline, collect, decrypt; unprovisioned phone fails | 2–3 | authorized decrypt only | B | NOT TESTED now |
| E | Register, link, configure, upload, receipts, rescuer query | 1 | data visible to rescuer | Stage 2 | verified without Flutter |
| F | Lose and restore internet | 1–2 | drains with no re-login and no duplicates | E | verified without Flutter |
| G | Overlapping online and offline data | 2–3 | matches 2F rules | Stage 2 | NOT TESTED |
| H | Survivor on rescuer API, bad grant, bad device, expired JWT, admin, source claim | 1–2 | every attempt refused | B2 fix | all but source claim refused |
| I | Background, lock, Bluetooth off, permission revoked, service stop, kill, reboot, low battery, no Wi-Fi Direct | 1–2 | no crash; documented recovery | B1 fix (done) | stop verified; rest NOT TESTED |
| J | Deployed server: HTTPS, auth, ingest, signed health, real phone upload, restart, persistence | 2 | all pass, not only health | A–I, security gate | not started |

## Stage 4: automation and acceptance

Layers: engine unit; backend unit and integration (`mvnw test`); `harness/run.ps1` (real jar and MongoDB); Flutter unit
and widget; MethodChannel tests with a fake channel; contract tests that decode fixture JSON captured from
`MeshApi` and `/api` into Dart models; Android instrumented tests (`am instrument`, never uninstalling data phones);
scripted multi-device runs; manual radio checklist.

Reproducible setup: pinned toolchain, one script that builds a clean clone, throwaway keys, fresh MongoDB folder,
throwaway application ID for phone runs.

Record for every test: name, components, initial state, steps, expected, actual, evidence file, status.

| Acceptance requirement | Tests |
|---|---|
| 1 Offline survivor use | A, I |
| 2 SOS from the real engine | A, E, `SosEventTest` |
| 3 Multi-hop relay | B, C, `PersistentSyncTest` |
| 4 Offline rescuer collection | D, `GrantFlowTest` |
| 5 Automatic upload on reconnection | F, integration recovery checks |
| 6 Online rescuer retrieval | E, `RescuerViewTest` |
| 7 Merged without duplication | G, Flutter reconciliation unit tests |
| 8 Geographic clustering and SOS counts | G, Flutter clustering unit tests with known coordinates |
| 9 Authentication and device binding | H, `AuthFlowTest`, `SecurityTest` |
| 10 Deployed backend keeps engine behaviour | J, rerun of integration checks against the deployed URL (test database only) |
