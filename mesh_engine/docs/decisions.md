# Decision register

| ID | State | Decision / dependency | Phase |
|---|---|---|---|
| Architecture | CONFIRMED | Native Java engine library plus debug harness; base architecture specification governs boundaries | All |
| Order | CONFIRMED | Latest user authorizes Phases6–8 with combined phone testing; stop before Phase9 | 6–8 |
| Device | CONFIRMED | Emulator by default; prompt when a physical phone is required | All |
| Toolchain | DELEGATED_DEFAULT | JDK 17, Gradle 8.11.1, AGP 8.9.2, compile/target SDK 35, initial min SDK 23; device support unverified | 0 |
| Emulator | TEST_ONLY | API 35 AOSP x86_64 revision 2 installed; host has no hypervisor and forced software mode exits before boot. Phone/working emulator required for checks | 0 |
| Lifecycle | DELEGATED_DEFAULT | Async correlated start/stop; serial owner; running across activity reopen in same process, stopped after process restart; no Android service until Phase 3 | 0 |
| Config | DELEGATED_DEFAULT | Immutable compiled XML schema 1; DEBUG initial startup; stop/recreate engine to switch profile; no arbitrary XML imports or hot reload | 0 |
| Frontend I/O | OPEN | External frontend not supplied; native lifecycle API available; no Flutter UI | Later |
| G1 / I2 | OPEN | Recipient/provisioning, issuer trust root and device-bound rescuer proof | 2 |
| G2 | CONFIRMED | Elected cluster head also coordinates future external probes. Keep component interfaces separate; gateway may be another phone. User selected 2026-10-09. | 8 |
| G3 | OPEN | Final global cap, latest-record eviction, protected saturation and closure proof retention; proposed DEBUG 15-record test cap only | 1 and later |
| Storage | DELEGATED_DEFAULT | Native SQLiteOpenHelper with one serial repository owner; shared SQL tested with real disk SQLite JDBC on host, JDBC excluded from APK | 1 |
| Retention | TEST_ONLY | DEBUG 15 records/131072 encoded bytes/8192 per envelope; rank oldest routine history by newer sequence count with deterministic stream ties, preserve each stream latest and all important fixtures | 1 |
| Canonical encoding | DELEGATED_DEFAULT | Versioned binary length prefixes, UTF-8 fields and decimal-string sequences; hash/sign exact bytes, no arbitrary JSON serializer order | 1–2 |
| G4 | OPEN | Reopening/concurrent SOS assertions | 6 |
| G5 | CONFIRMED | Preserve ten-failure follower baseline unless user selects refinement | 10 |
| I3 | OPEN | MRBEAN health/upload contract, credentials and URLs | 10 |

No final retention, cryptographic or coordination choice is implied by Phase 0.

Latest authorization (2026-10-09): user reported earlier tests passing, connected a phone, and explicitly requested the next three phases with phone checks at the end. The original four foundation device tests are now preserved from the actual local XML (A001T - 16, four passes, zero failures/errors). Phases 3–5 are implemented with host/build checks and deferred real sensing/radio/diffusion gates. This supersedes the earlier stop-before-Phase-3 instruction, without converting missing checks to PASS. G1/I2 remain open and Phase 2 remains lab-only.

Delegated Phases 3–5 defaults: explicit non-sticky foreground service; NORMAL/DEBUG both use60 s sampling; cache-first network-provider refresh300 s/10 s; no boot restart/wake lock/background-location request. Foreground type location/connectedDevice when prerequisites hold, specialUse fallback for explicitly user-started offline battery collection; production distribution policy not established. BLE polling-read/write GATT baseline, signed session messages,8 pending links, MTU185 request/default23 fallback. Exact checklist pages8, snapshot bound512 (reject rather than truncate), one bulk session20 s/10 s inactivity/30 s failure cooldown, fresh random120000–180000 ms, urgent gap5 s. All prototype limits are documented; no G3 production cap is selected.

Phase 2 delegated lab details: RSA-2048 source/issuer/proof keys; AES-256-GCM payloads, two origin/lab-recipient RSA-OAEP wraps; SHA-256 OAEP with explicit MGF1-SHA1 for API 23 interoperability; SHA256withRSA signatures; AndroidKeyStore device keys and AES-wrapped no-backup provisioning. All authority private keys remain desktop-only, public lab assets are debug-source-set only. This is TEST_ONLY and does not select G1.

Latest batch authorization: implement Phases 6, 7 and 8, with combined user phone checks at the end; stop before Phase 9. This supersedes earlier batch boundaries. User reports working sampling and phone connections on Nothing 3a Lite (Android 16) and Redmi Note 12 Pro (LineageOS Android 15). Actual record transfer, timed automatic sync and negative privacy checks were not separately confirmed.

Phase6–8 delegated interim defaults: protected immutable SOS creation/closure with relay-verifiable public certificate and encrypted private facts; fresh help=new event ID; retain all closure assertions pending G3/G4. Authorized local rescuer snapshots512 IDs/pages8/deadline120 s. Wi-Fi one P2P group/contact, manual address selection and system prompts,15 s discovery per60 s initially then180 s,20 s setup,64-message queues and10 s partial-frame deadline. Cluster custom score weights60 battery/25 available signal/15 stability; current signal unavailable, battery10-percent bands/stability30 s bands. Public score may reveal coarse battery. Maintained-link controls15 s/stale60 s/grace10 s/jitter0–5 s/settle5 s; healthy affiliations stay stable120 s and beyond, foreign contacts bridge. Process incarnation scopes local head term. G2 confirmed coupled; no accepted external responsibility or probes until Phase10.

User authorization2026-10-10: implement fully automatic engine Wi-Fi selection/reconnection; investigate two isolated heads; add direct-neighbor SOS notifications and document public emergency-awareness feature. New boundary: direct authenticated neighbors may see SOS existence/status/event ID, without private payload decryption. Head repair distinguishes isolated singleton joining from merging established groups. Android permission/pairing consent remains OS controlled. User reports manual Wi-Fi connection on previous build; automatic Wi-Fi/data transfer and new alerts/convergence require fresh phone checks.

## Phases 9–11 batch (2026-10-12)

Authorization: user asked to implement the remaining phases (9, 10, 11) in one batch, documenting every decision under `docs/`, keeping in mind a disaster-management capstone (hurricanes/floods, all cellular networks down, Android only) and the need to show results/metrics. User reports Phases 1–8 implemented and tested (commit c9a1165 "till phases 8 and tested"); the per-phase result files still list the individual phone checks as NOT RUN, so no PASS was converted on their behalf. Phase 9–11 phone gates are READY_FOR_USER_CHECK.

| ID | State | Decision / dependency | Phase |
|---|---|---|---|
| Merkle placement | DELEGATED_DEFAULT | Merkle lives inside the existing `ChecklistSync` session owner; record request/commit/durable ACK/timeouts reused unchanged (spec: same persistence/resume layer) | 9 |
| Merkle partition | DELEGATED_DEFAULT | Tree v1: fixed record-ID hex-prefix partition, depth 2 (16 × 16 = 256 buckets), sorted leaves, domain-separated SHA-256, fixed empty-bucket hash; every received node/leaf recomputed against its parent | 9 |
| Crossover | TEST_ONLY | 4096 encoded inventory bytes (≈30 records) on the larger side; DEBUG-adjustable; simulation reports bytes, no optimum claimed | 9 |
| Mixed versions | DELEGATED_DEFAULT | OPEN_V2 (31)/MODE (32); unanswered open → checklist for that peer for 10 min, then retry; new phones still answer legacy OPEN (20) | 9 |
| SOS priority in Merkle | DELEGATED_DEFAULT | Protected IDs exchanged first (38/39) before the tree walk | 9 |
| Metrics files | DELEGATED_DEFAULT | Metadata-only CSV (`sync`, `roles`, `probes`, `delivery`) in app external files, 2 MiB rotation, best effort | 9–11 |
| DEBUG store cap control | TEST_ONLY | Harness may set encrypted-store cap 15–512; does NOT select G3 | 9 |
| G2 | CONFIRMED | Head = probe coordinator; follower gateway uploads without re-election | 10 |
| G5 | CONFIRMED | Ten-failure follower budget per episode; pause only under fresh accepted current-head coverage | 10 |
| I3 | OPEN → TEST_ONLY stand-in | Lab HTTP contract + `tools/LabIngestServer.java`; signed health nonce proof; signed receipts; token header optional. Real endpoint NOT RUN | 10 |
| Probe outcome classes | DELEGATED_DEFAULT | NETWORK_UNAVAILABLE / SERVICE_UNAVAILABLE (incl. captive portal) / AUTH_REJECTED / TIMEOUT / NOT_CONFIGURED (not counted) | 10 |
| Network appearance | DELEGATED_DEFAULT | Allows one eligible probe; never resets the count | 10 |
| Delivery queue | DELEGATED_DEFAULT | Derived from retained records lacking a validated receipt (atomic with record commit); protected first, newest routine next; ≤8 items × 8 batches per cycle; rejected/ambiguous retried next cycle | 10 |
| Receipts | DELEGATED_DEFAULT | Signed by lab ingest key, bounded 4096, propagated as body 42/43 beside heartbeats, verified before retiring work; never close an SOS | 10 |
| Debug cleartext | TEST_ONLY | Debug-only network security config permits HTTP to the lab server; release unchanged | 10 |
| Strategy contract | DELEGATED_DEFAULT | `metric`/`elect`/`maintain` over fresh direct same-strategy neighbours; controller lifecycle unchanged; wire v3 (+strategy code, role state), v2 accepted | 11 |
| Strategy parameters | TEST_ONLY | G-DMAC h=50,k=1; MOBIC CCI=30 s, phone mobility = neighbour churn; Passive contention 30 s; HEED Cprob=0.25,pmin=0.05, one iteration per heartbeat | 11 |
| Strategy selection | DELEGATED_DEFAULT | DEBUG harness setting persisted in encrypted store config; applied at service start; mismatched strategies never affiliate | 11 |
| Evaluation method | DELEGATED_DEFAULT | Host simulator reusing real engine classes; all five strategies run side by side on identical contacts; geography/radio/movement are stated model assumptions; real direct-only protocol baseline; 10 paired seeds (5 for one-factor sensitivity); 95 % t intervals; exact Wilcoxon + Holm; Friedman for strategies; dependency-free self-tested statistics; run manifest with source hashes. See docs/evaluation/evaluation.md and methodology.md | 11 |
| Evaluation findings for open decisions | EVIDENCE (not a decision) | G3: cap 15 cut coverage to 48 % and blocked most survivors' own SOS; 64 and 512 indistinguishable here; recommended 512 awaiting user. Sync: checklist-only delivered 56 % more records and fresher data than hybrid in the flood workload; Merkle crossover 4 096 B should be revisited (adaptive or higher) | 9, 11 |
| G1 / I2 | OPEN | Unchanged; all security remains TEST_ONLY lab | — |
| G3 | OPEN (evidence supplied) | Simulation compares caps 15 / 64 / 512 for 30 survivors; user decision still required | 1, 9 |
| G4 | OPEN | Unchanged interim: new request = new event ID; closures retained | 6 |

## Integration batch: backend + frontend hookup (2026-10-24)

Authorization: the user asked for the engine changes needed by the online backend and the app. They must stay aligned with the paper's goal: offline rescue through diffusion, with delivery to a rescuer on contact or through the server once any phone and the rescuer are online. Every change is documented, there is a plan and an architecture document, and there is a devil's-advocate review with assumptions taken where needed.
- Earlier answers from the user: upload is fully automatic and covers everything the engine holds, and the server replies with a per-record success signal; login needs phone, email and password once; the role comes from the online database; data is encrypted by default, with decryption available to rescuers; the key change should be the one that is easiest and needs the least engine change.
- Plan: [integration-plan.md](integration-plan.md). Architecture: [system-architecture.md](system-architecture.md). API: [engine-api.md](engine-api.md).

| ID | State | Decision / dependency | Change |
|---|---|---|---|
| G1 / I2 | CONFIRMED (least change) | Keep the existing issuer/recipient/ingest key pairs and formats; their private halves live on the server (`MRBEAN_KEY_DIR`), never in git or APK; server is the grant issuer. Security level unchanged: `TEST_ONLY_RSA_AES_V1`, one shared recipient key, no revocation (stated limitation) | — |
| I3 | CONFIRMED | Real backend implements the existing lab wire contract unchanged (`/v1/health` signed nonce, `/v1/records` 8-item batches, signed receipts, `X-MRBEAN-Lab-Token` = app upload token). No per-user upload auth: records are already signed per source | — |
| G3 | ASSUMED (evidence-backed, owner may override) | Default store cap 512 records / 4 MiB (was 15 / 128 KiB). Simulation: 15 cut coverage to 48 % and blocked most SOS; 64 and 512 equal; 512 matches sync `MAX_RECORDS` and the rescuer snapshot limit | E3 |
| D8 / Frontend I/O | CONFIRMED | Typed `MeshApi` (JSON results, upper-case error codes) works in NORMAL and DEBUG; authorization stays in the vault, never a profile or UI flag. Debug actions unchanged for the harness | E1, E5–E7 |
| Grant transport | DELEGATED_DEFAULT | Server seals each grant (which contains the recipient private key) to the rescuer phone's hardware-backed origin key: `Crypto.sealTo` RSA-OAEP(SHA-256, MGF1-SHA1) + AES-256-GCM, context `MRBEAN-GRANT-BOX-1` + device fingerprint. Plain lab grant files still accepted | E2 |
| Location in blackout | DELEGATED_DEFAULT (deviation from spec §9 "no GPS force") | Same 300 s refresh round also requests GPS for ≤ 60 s, stopping at the first fix ≤ 100 m; fine permission required; never a fake fix. Reason: network location usually has no data without Wi-Fi/cell, so survivors could not be found | E4 |
| Identity export | DELEGATED_DEFAULT | Public keys exported as lowercase hex of X.509 DER (`java.util.Base64` needs API 26) | E1 |
| Server code reuse | DELEGATED_DEFAULT | `:engine:engineCoreJar` = every engine source without `android.*`, Java 8 bytecode, for the Spring Boot server | E8 |
| Offline profile | ASSUMED | No new record type. The app pre-fills SOS help text (≤ 512 B, encrypted) with name, phone and key medical notes; full profile only on the server | — |
| Boot auto-start | DEFERRED | Not added: Android 14/15 restrict starting location foreground services from boot; needs phone testing. App restarts the service on open and asks for the battery-optimisation exemption | — |
| Merkle crossover | UNCHANGED, question to owner | Default 4096 B kept to match paper §III, although evaluation §4.4 found checklist-only fresher under churn | — |
| Evaluation | REQUIRED | Engine sources are hashed in the run manifest. The simulator sets its own cap and does not use the service, sampler or API, so numbers must be identical; rerun to refresh hashes | V3 |

### Integration batch, part 2: server and on-phone manager (2026-10-24)

The user asked to implement the plan with testing at every checkpoint. Implementation record and checkpoint results: `Repo/MRBEAN_Capstone/online-backend/docs/backend-plan.md` §8.

| ID | State | Decision | Where |
|---|---|---|---|
| On-phone manager | DELEGATED_DEFAULT | New pure-Java module `:client` (`AccountManager`, `ServerClient`, `AppEngine`, `SessionStore`). It is outside `engine/src/main/java`, so evaluation hashes are unaffected. One call: login → link phone → `MeshApi.configureServer` → for RESCUER/ADMIN, download and import the sealed grant. `refresh()` follows role changes; logout keeps upload running | `client/` |
| Flutter export | DELEGATED_DEFAULT | `scripts/export-for-flutter.ps1` copies the engine release AAR, the client jar and only the three **public** lab keys into the Flutter app; it refuses to continue if a private key reaches app assets | `scripts/` |
| HTTP client | FIX | Buffered request bodies, because fixed-length streaming hid the JSON error body of a 401 to a POST (found by the real-server test) | `client/ServerClient.java` |
| Engine sources | UNCHANGED | No engine source changed in part 2; the evaluation manifest from part 1 stays valid | — |

### Integration batch, part 3: engine ↔ backend on phones (2026-10-24)

The user asked to skip the Flutter frontend for now, and to integrate the mesh engine with everything else and test it.

| ID | State | Decision | Where |
|---|---|---|---|
| Test vehicle | DELEGATED_DEFAULT | The debug harness (0.12.0) gets a "Phase 12 - Online backend" section using the same `MeshApi` + `AccountManager` wiring as the Flutter bridge, so the real server can be exercised on phones without Flutter | `harness/.../MainActivity.java`, `BackendBridge.java` |
| Device tests | DELEGATED_DEFAULT | `BackendIntegrationTest` (instrumented, non-destructive): identity keys, a sealed grant opened by the AndroidKeyStore origin key, a wrong-recipient box refused | `harness/src/androidTest` |
| End-to-end test | EVIDENCE | `MeshToRescuerEndToEndTest` (server suite) runs the engine's real `RecordRepository` (SQLite), `ChecklistSync`, `DeliveryRunner`/`HttpDeliveryAdapter`, receipts, `RescuerVault` and `RescuerQuery` for 4 simulated phones with the real server. Covers SOS diffusion A→B→G, the gateway upload, receipts back, the rescuer reading online, the rescuer decrypting offline, an offline rescuer closure accepted by relays and the server | online-backend tests |
| Toolchain location | CONFIRMED (user) | Everything on F: (C: is full). Flutter 3.47.7 in `F:\programs\flutter`, caches in `F:\programs\flutter-cache`, MongoDB 7.0.14 in `F:\programs\mongodb`, Maven and embedded-Mongo caches in `online-backend/.tooling`. Android SDK platform 36 + build-tools 36 added to the engine's F: SDK | scripts |
| Engine sources | UNCHANGED | Evaluation manifest still matches (55/55) | — |

### Duplicate uploads on the server (2026-10-25)

The user asked how the server handles many people uploading the same data, and to make sure it works.

| ID | State | Decision | Where |
|---|---|---|---|
| Dedup key | UNCHANGED | A record is identified by its engine record ID (stream + sequence), which is the Mongo `_id` of `envelopes`. First copy stored; same ID + same content hash = repeat (same receipt returned, `uploadCount`+1); same ID + different hash = CONFLICT, first copy kept. Insert race is resolved by the unique `_id` (`DuplicateKeyException` → answer from the winner) | `IngestService` |
| Counter updates | FIX | `uploadCount`, `conflicts` and `projection` are written with atomic `$inc`/`$set`, not whole-document saves, which lost updates under concurrent uploaders | `IngestService`, `ProjectionService` |
| Survivor counts | FIX | `observationCount` is recomputed from the `observations` collection instead of incremented, so a repeated projection (startup retry) cannot double-count | `ProjectionService` |
| Multi-instance | OPEN | `ProjectionService.project` is `synchronized` per server process; running several server instances would need a per-survivor DB lock or atomic upserts. One instance for the capstone | — |
| Engine sources | UNCHANGED | Server-only change; evaluation manifest unaffected | — |

### SOS without open/close or text; one public key handed out at login (2026-10-25)

The user asked for these changes:
- SOS events have no open/close, and an SOS carries no text.
- The SOS alert goes only to immediate neighbors, a fixed number of times at fixed intervals.
- The fact that an SOS was raised spreads to the whole cluster and beyond.
- One public key for the whole app, given on login. The matching private key goes to rescuers, so everyone can encrypt but only the server and rescuers (plus the survivor, for their own data) can decrypt, offline too.

Clarified answers:
- Public key: built in, and also sent on login.
- The survivor keeps read access to their own data.

| ID | State | Decision | Where |
|---|---|---|---|
| SOS lifecycle | CHANGED (user) | No open/close. `SosEvent.close`, closure proofs and the `closeSos` API are removed. A new SOS is a new event | `SosEvent`, `MeshApi`, `DebugSecurity`, harness |
| SOS content | CHANGED (user) | Plaintext = the observation JSON at that moment (battery, location, time). No help text | `DebugSecurity.createSos` |
| Wire format | DELEGATED_DEFAULT | The SOS layout version 1 is kept, so SOS records from older phones still parse. The closure action byte (1) is now refused (`SOS_CLOSURE_RETIRED`). Phones and the server reject new closures. Retained ones are skipped (`SosEvent.current`, `RescuerQuery`), and the server marks stored ones `RETIRED` | `SosEvent`, `ProjectionService` |
| Older SOS text | DELEGATED_DEFAULT | The server reads the last line (the observation) of an older SOS and never shows its text | `ProjectionService.sosObservation` |
| Neighbor alerts | CHANGED (user) | The origin alerts directly connected phones `ALERTS` = 5 times, `ALERT_INTERVAL_MS` = 60 s apart, per own SOS, then stops. Alerts on every connection and every heartbeat are removed. Each SOS has its own schedule. The count is persisted (it survives restarts); the next due time is kept in memory, so after a restart the next alert is due at once | `NeighborSosAlerts`, `NativeEngineService.alertNeighbors` |
| Alert with no neighbor | ASSUMPTION | An alert counts only when at least one direct neighbor is connected to receive it. Otherwise it waits (checked every second) and fires as soon as one connects. So neighbors are always notified exactly 5 times, at least 60 s apart. If a fixed clock is wanted instead (5 alerts at minutes 0–4, whether or not anyone is listening), change one line in `alertNeighbors` | `NativeEngineService` |
| Receiver | DELEGATED_DEFAULT | Notifies the user once per SOS, counts the alerts received (`alertsReceived`), and never re-alerts others. The inbox format changed (`direct_neighbor_sos_v2`), and old v1 rows are ignored | `NeighborSosAlerts.accept` |
| Spreading | UNCHANGED | The SOS record still spreads by normal sync as an IMPORTANT record (priority, never evicted). That's how it reaches the whole cluster and beyond | `ChecklistSync` |
| Public key on login | CHANGED (user) | The login, register and `me` responses carry `engine.recipientPublicKey` (hex DER) and `recipientFingerprint`. `AccountManager` compares the fingerprint with the engine's built-in key (`MeshApi.identity().recipientFingerprint`). If they differ it throws `RECIPIENT_KEY_MISMATCH`, and nothing is stored or uploaded. The key stays built into the app, so a phone that has never been online can still encrypt | `AuthResponse`, `AuthServiceImpl`, `AccountManager` |
| Who can decrypt | UNCHANGED | Every record's AES key is wrapped twice: for the app-wide recipient key (the server and every granted rescuer hold its private half, so they can read everyone, online or offline) and for the survivor's own origin key (their own data only) | `Crypto.seal` |
| Server data | CHANGED | `sos_events`: `help`, `creationReceived` and all `closed*` fields are removed. `survivors`: `sosActive` and `lastSosHelp` are removed. `/api/rescuer/sos` lists every SOS newest first, plus `uploads` (how many times phones delivered it). `?status=` and `?activeSosOnly=` are replaced by `?sosOnly=`. The heatmap weight is 3 if the survivor ever raised an SOS. Stats drop `activeSos` | backend `survivor`, `rescuer` |
| Bug found | FIX | `RescuerQuery.begin` used `List.sort` (API 24). With minSdk 23 the rescuer offline read would crash on Android 6. Now `Collections.sort`. Engine lint now passes with 0 errors | `RescuerQuery` |
| Evaluation | RERUN | The simulator's SOS size is now an observation-only SOS. Engine sources changed, so the full 230-run evaluation was rerun on 2026-10-25 (2 001 s on 6 threads). The SOS record shrank from 3 417 to 3 262 bytes. Coverage, SOS delivery and freshness are identical in every scenario except BLE-only (coverage 59.0 % → 59.3 %); byte counts and SOS latency moved by under 1 %. All 12 hypothesis conclusions and Holm p-values are unchanged (`docs/evaluation/run-manifest.json`, combined hash `0ded367a…`) | `MeshSimulator.measure` |
