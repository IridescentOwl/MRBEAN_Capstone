# Complete debug harness guide

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

This is a native-engine test harness, not a production rescue frontend. Current build: **0.10.0-auto-neighbor-sos-lab**, package `org.mrbean.harness`. It supports Phases 0–8. Scroll vertically to reach all sections. Buttons are asynchronous: wait for the result/status before repeating. Status blocks show metadata; only authorized private-read buttons display plaintext.

## Install and first run

From PowerShell in `F:\projects\capstone\mrbean\mesh_engine`:

```powershell
. .\scripts\env.ps1
.\scripts\build.ps1
adb devices -l
adb -d install -r artifacts\mrbean-foundations-debug.apk
adb -d shell am start -n org.mrbean.harness/.MainActivity
```

Unlock and accept USB debugging if ADB says unauthorized. Use `adb -s SERIAL` instead of `-d` when several devices are connected. `install -r` preserves data with the same signing certificate. Do not uninstall/clear storage during persistence checks. Grant location/notification/Bluetooth permissions using the explicit buttons. On Android 12+ approximate location is sufficient for sampling; on Android 6–11 BLE scanning needs fine location and may need the system location toggle. Internet is not required for engine tests; keep Bluetooth on when testing BLE.

The library and harness are separate modules. HarnessApplication owns the lifecycle smoke engine, unsigned fixture facade and encrypted repository facade. NativeEngineService owns sampling, BLE and synchronization while started. A process restart creates STOPPED/DEBUG state and requires an explicit native-service start. Committed records, generation/counters and provisioned lab access survive ordinary restart. Clearing app data/uninstall removes identity/data/authorization.

## Lifecycle and profiles — top section

| Control/display | Exactly what it does |
|---|---|
| Start engine | Starts the original lifecycle state machine only; correlation ID and RUNNING result. Does not start sensors/radio. Kept for original lifecycle tests. |
| Stop engine | Stops that lifecycle state machine only. Use Stop native service for collection/radio. |
| Use DEBUG profile | Selects XML startup config while lifecycle and native service are stopped. Enables synthetic/lab mutations and manual transfer/sync. |
| Use NORMAL profile | Same real 60-second observation and 120–180-second diffusion timing; denies synthetic/lab mutation/manual sync. Own/authorized rescuer reads and metadata inspection remain available. |
| Refresh diagnostics | Refreshes lifecycle state, profile, Android API, declared hardware and native-service flag; does not interrogate a radio link. |
| Request/result block | Correlation ID, completion/state or safe error. Activity reopen keeps application lifecycle; process restart resets it. |

DEBUG currently does **not** accelerate real timers. Compiled XML under `harness/src/main/res/xml` has schema1, observationSeconds60, routineHistory10. Stop both controls before profile changes. Capabilities mean declared hardware, not a confirmed working BLE peer. Neither profile changes G1/I2/G3 from OPEN.

## Phase 3 — real device observations

| Control | Effect and expected result |
|---|---|
| Request location / notification permissions | Opens Android permission prompts; does not start collection. Accept approximate location if desired; denial produces an explicit degraded state. Notifications may be denied but foreground-service restrictions still apply. |
| Start native sampling service | User-starts ongoing notification, real sampling and BLE/sync under the selected profile. First real observation after 60 s; later observations every 60 s while execution permits. Repeated Start is idempotent; start only from visible app. |
| Stop native service | Cancels sampling, location refresh, scans/GATT and sync. Preserves commits/authorization; one already-submitted write may finish. Notification Stop is equivalent. |
| Inspect native service / encrypted store | Shows actual process-local service state, last write/location availability, role, selected ID and encrypted inventory/count/cap. Does not decrypt payloads. Refresh manually to see asynchronous progress. |

Location uses cached fixes and a bounded network-provider refresh once per 300 s, listening up to 10 s. A fresh record can contain an old position: fixAgeMillis grows from original elapsed fix time. Missing data is null, not `(0,0)`. A genuine `(0,0)` is allowed if provided as a valid fix. Denied/disabled states can retain an earlier cached fix with honest age. No GPS force, background-location permission, boot receiver, wake lock or vendor battery-policy bypass. Background/lock reliability needs device evidence.

Real observations are encrypted to origin and **TEST_ONLY lab recipient** in `phase2-lab-encrypted.sqlite`. This database also contains labelled encrypted synthetic lab records. Phase 1 unsigned fixtures remain separate. A deliberately provisioned lab rescuer can decrypt the real observations; keep tests controlled. Private read screens are sensitive; exports omit their contents.

## Phase 4 — BLE

| Control | Effect and expected result |
|---|---|
| Request Bluetooth permissions | Android 12+: scan/connect/advertise; older: fine/coarse location prompts. Does not enable Bluetooth silently or start native service. |
| Inspect BLE peers / transfer | Shows scanner/advertiser/candidate counts, confirmed identities, signed session IDs, client/server role and most recent transfer outcome. |
| DEBUG send selected encrypted envelope | Sends one selected retained envelope to the first confirmed peer sorted by fingerprint. Requires DEBUG, active native service, selection and eligible bulk availability. A send request is not a durable ACK; inspect remote outcome. |

States: DISCOVERED/HANDSHAKE_PENDING are candidates, CONFIRMED requires two-way fresh signed challenge exchange. STALE/timeouts/disconnection remove live peer status; stored records remain. Simultaneous links choose a deterministic preferred GATT direction, then session-ID tie. Peer IDs are signing fingerprints, not accounts or proven persons. Default survivor proof confers no rescuer access. No private sample is advertised. The prototype client writes RX and polls TX reads, with MTU negotiation and bounded fragmentation. BLE off/permissions/provider failures are explicit; radio recovery retries with failed-contact cooldown. Pairing/GATT/advertising support varies by phone and must be recorded.

## Phase 5 — checklist

| Control | Effect and expected result |
|---|---|
| Inspect checklist sync / next timer | Native/BLE state plus current checklist phase/token/peer/page, durable ACK count, rejections and next routine delay snapshot. Inspect again for a fresh value. |
| DEBUG sync now | Requests immediate eligible checklist work, using rotation/coalescing/cooldown. Requires DEBUG and native service; it cannot prove NORMAL timer behavior. |

Each phone independently draws a new delay of 120000–180000 ms per routine cycle; no missed-cycle backlog. Only one bulk session is active. Routine contacts rotate; new contact/protected import/verified lab rescuer can request immediate work, with 5 s urgent coalescing. Session maximum20 s, inactivity10 s, failed cooldown30 s. Eight exact inventory entries per page, 512-record snapshot bound; larger snapshots reject visibly. New records during snapshots are deferred to repair. Transfers prioritize protected records and newer within-stream routines. Commit outcome ACK includes exact ID/hash and is carried inside a signed replay-protected session. Peers can self-report outcomes falsely; local copies are never deleted on peer ACK.

COMPLETE_LOCAL_VIEW means this bounded comparison completed with no local rejections; it does not mean full cluster/world data or perpetual equality after pruning/new arrivals. COMPLETE_WITH_REJECTIONS keeps visible unsaved/conflicting/missing items for later reconciliation. Lost ACK/link/timeout retains committed progress and restarts exact comparison next time. Wi-Fi/SOS/cluster baseline are implemented below. Merkle and multihop routing remain absent.

## Phase 6 — SOS and authorized local collection

The help-text field is limited to128 characters (engine limit512 UTF-8 bytes). It is private origin input, encrypted with an immediate real battery/cached-location observation. Missing location stays unavailable. These are real engine events under TEST_ONLY security, not Phase1 synthetic fixtures.

| Control | Effect and expected result |
|---|---|
| Create SOS with current real observation | Requires native service running. Allocates a new source sequence/event ID and IMPORTANT encrypted record. Inspect native result for STORED durable=true; rejection is not success. Urgent sync only after commit. Works in either profile. |
| Inspect direct-neighbor SOS alerts | Persistent one-hop public inbox: event/origin IDs and last-known ACTIVE/CLOSED. Duplicates do not notify again; no private help/location. Works in either profile, including when notification permission is denied. |
| Inspect SOS states / closure assertions | Public event ID, ACTIVE/CLOSED and closure count; no decryption. Retained verified closure wins over old creation copies. |
| Close selected SOS as origin or lab rescuer | Select an event record by ID first. Engine requires origin signing identity or provisioned device-bound rescuer proof. Ordinary foreign survivor fails. Result must be durable=true; protected saturation may reject. No automatic reopen/compaction. |
| Begin authorized rescuer collection (8 items) | Replaces previous local snapshot and returns first page. Fresh proof and provisioned vault required; no role-toggle bypass. Important first, at most512 IDs. Authorized private text only in result block. |
| Next authorized rescuer collection page | Reads next8 snapshot items with fresh authorization.120 s snapshot deadline; restart to include later arrivals. Clearing access denies further pages. DONE describes local retained snapshot only. |

Creation/closure are immutable protected records; changing transport/uploading never closes an event. New help request uses a new event ID (G4 interim). Same-ID content conflicts remain in repository diagnostics; multiple valid closure assertions remain counted. See Phase06 guide for offline A→B→R, unauthorized closure, restart and saturation checks.

## Phase 7 — Wi-Fi Direct

Wi-Fi now discovers/selects/reconnects MRBEAN contacts automatically. No address entry is needed for normal use. Android permission/pairing dialogs may still need consent. Manual fields remain debug fallback. The address field is17 characters and must match a currently discovered address, not a signing fingerprint. Discovery addresses are unverified and potentially randomized. Start service after permissions; the lower fingerprint initiates automatically. Accept any system prompts. For manual debugging, initiate on only one phone.

| Control | Effect and expected result |
|---|---|
| Request Wi-Fi Direct permissions | Requests Nearby Wi-Fi on Android13+, fine location before13. Keep Wi-Fi on; vendor discovery may require system Location. Restart service after granting. |
| Inspect Wi-Fi Direct peers / discovered addresses | Snapshot of discovery addresses, group/socket state and confirmed signed application peer. Request accepted/group formed is not transfer success. |
| Connect selected Wi-Fi Direct address | Optional manual debug fallback; normal connections are automatic. Bounded group/socket setup to listed address. One group/contact baseline; pairing may require system confirmation. Require WIFI_CONFIRMED. |
| Disconnect Wi-Fi Direct group | Temporary disconnect; automatic contacts resume after cooldown. Stop service to stop automation. Cancels pending connect/discovery, closes sockets, requests group removal. Asynchronous; inspect outcome before next contact. Does not erase records or stop BLE. |
| DEBUG sync over confirmed Wi-Fi Direct | Selects confirmed Wi-Fi contact explicitly, invokes shared checklist with busy/cooldown/coalescing rules. Requires DEBUG/native service. Does not prove routine timing. |

Discovery15 s per60 s initially,15 s per180 s after2 min; connect/socket setup20 s; handshake10 s; idle120 s; keepalive30 s. No internet required. Wi-Fi group owner is independent of elected head. See Phase07 guide for sequential/mixed-radio bridge and troubleshooting.

## Phase 8 — cluster baseline

| Control | Effect and expected result |
|---|---|
| Inspect cluster roles / membership / heartbeat | Shows custom strategy, ELECTING/head/member, head/coordinator IDs, affiliation incarnation/term, public score, heartbeat ages and same-affiliation/bridge contacts. G2 couples coordinator to head. External responsibility explicitly NOT_IMPLEMENTED_PHASE_10. |

Maintained-link controls every15 s, stale60 s, grace10 s, recovery jitter0–5 s, settling5 s. Direct head eligibility includes either radio. Self-elected singletons join reachable direct heads after late contact, so two connected phones can agree. Actual multi-member clusters stay stable and bridge without forced merge. Head rank freezes per generation; protocol version2 adds direct-member count. A missing head does not stop data. Score is a public derived battery-band/stability metric; exact location/help never enter control. Current signal is unavailable, battery fallback applies. See Phase08 guide for scoring, return/generation behavior and actual phone checks. Five-strategy comparison is Phase11.

## Phase 1 — unsigned SYNTHETIC/TEST_ONLY fixtures

The number field is shared by Generate N and Set test cap. Enter an integer; default12. These controls use `phase1-synthetic.sqlite` and never feed the encrypted BLE store.

| Control | Effect |
|---|---|
| Generate N synthetic records | Generates N routine records on SYNTHETIC-A; sequences allocated atomically. Greatest ten survive. Fresh N12 leaves3–12. |
| Inspect stored metadata | Fixture counts, limits, generation, exact sequences/IDs/hashes and conflicts. Available in NORMAL. |
| Inject duplicate | Reinserts existing fixture identity/content; DUPLICATE durable=true, count unchanged. |
| Inject 103 then 101 (gap 102) | Creates sparse SYNTHETIC-B inventory containing101/103, without claiming102. |
| Insert missing 102 | Repairs that exact gap. |
| Inject same-ID conflict | Changes fixture content under an existing ID; original remains, conflict flagged, durable=false. |
| Set test cap to number above | Transactionally adjusts unsigned-fixture record cap; prunes older routines, preserves latest/protected. Refuses impossible cap without changing prior limit. |
| Fail next record transaction | Arms a process-local injected failure after mutation/pruning, before commit. Next applicable fixture transaction rolls back; not a real disk-full test. |
| Generate protected test record | Creates IMPORTANT fixture excluded from routine pruning. Saturation rejects visibly; no false ACK or counter advance. |
| Export metadata-only diagnostics | Writes unsigned-fixture profile/inventory to `mrbean-diagnostics.txt`; no payload. |

All fixture mutation requires DEBUG. Default limits (since 2026-10-24, integration E3): 512 records, 4194304 encoded bytes, 8192 per record (previously 15 records, 131072 bytes). These measure retained envelopes, not physical SQLite/index/key bytes. Raising cap is appropriate for a deliberate test; clearing data is not the first repair. Final retention is G3 OPEN. Existing fixtures change starting counts; record initial state rather than expecting fresh sequences every run.

## Phase 2 — security, selection and files

| Control | Effect |
|---|---|
| Inspect lab security metadata | Initializes source keys/repository if needed; shows SURVIVOR_DEFAULT/PROVISIONED_RESCUER, selection and encrypted metadata. No decryption. |
| Create encrypted synthetic record | Generates labelled fake location/battery/text, signed/encrypted with the same engine format, selects committed record. DEBUG only. |
| Export public device proof key | Writes `lab-device-public.der`, safe public input to desktop grant tool. It is separate from source signing key. |
| Import device-bound lab grant | Opens Android document picker; engine validates issuer/device/private-key correspondence before persisting device-wrapped access. DEBUG only; bounded8192 bytes. |
| Export encrypted lab envelope | Writes selected canonical envelope to `lab-envelope.bin`; no plaintext. DEBUG only. |
| Import encrypted lab envelope | Bounded picker import; validates signature/profile/size, transactionally inserts and selects only retained commits. Protected imports notify urgent scheduler. DEBUG only. |
| Read selected own-source lab record | Engine checks own label/signing identity and decrypts with own origin key. Foreign source denied. Works in NORMAL. |
| Select latest own encrypted record | Selects highest retained local-generation sequence, useful after relay traffic changes selection. No decryption; works in NORMAL. |
| Retained record ID field + DEBUG select retained record ID | Paste exact64-hex retained ID from metadata. Selects it for read/export/manual send; missing/malformed IDs fail. Selection grants no permission. |
| Read selected lab record as rescuer | Requires pinned device-bound grant and fresh single-use proof. Default survivor denied; authorized plaintext shown only in private result block. Works in NORMAL. |
| Remove lab rescuer access (keeps records) | Deletes authorization vault, preserves encrypted records. DEBUG only. Stop/start native service after authorization changes so encounter claims are renegotiated. |
| Export lab metadata-only diagnostics | Writes `lab-diagnostics.txt`, profile/role/inventory only. DEBUG only. |
| Export native / BLE / sync diagnostics | Writes `runtime-diagnostics.txt`, service/BLE/Wi-Fi/sync/cluster snapshots plus encrypted inventory. Available in either profile. No private help/location payload. Public contact/score metadata remains identifying. |

All exports go to `/sdcard/Android/data/org.mrbean.harness/files/`. Grant import is deliberate lab provisioning, not online sign-in. The grant file contains a lab recipient private key: do not share it with survivor devices. Public trust DER assets alone are bundled; desktop private authority files stay ignored under `.tooling/lab-authority`. See Phase 2 guide for exact issuing commands. Grant has no date expiry. Clearing access/storage removes local authorization. No UI role toggle exists. Exported metadata still exposes source IDs/inventory/contact patterns; handle it appropriately.

## Privacy and data boundaries

Only explicit authorized reads expose private observations. Do not paste their screens, decrypted text, grants, Keystore/vault contents or databases into bug reports. Signed/encrypted envelopes remain safe from default-survivor reads; self-signed source integrity does not prove real-world truth. One serialized encrypted repository owner handles sampling, imports and sync. Profile changes never erase records or resurrect access. Release compilation is a static compatibility check without lab assets, not a production app. G1/I2 final provisioning and G3/G4 production policies remain open; Phases9–11 remain unimplemented.

## Test order and references

Run automated tests, then Phase3 one-phone NORMAL sampling/denial/lock/stop checks, Phase4 two-phone offline confirmation/transfer/recovery, Phase5 two-phone NORMAL timer/interruption and optional three-phone carry. Use the checkpoint guide/results pairs and keep observed phone results separate from host tests. [Debugging commands and error reference](debugging.md), [architecture](architecture.md), [storage](storage.md), [security](security.md), [compatibility](compatibility.md), [radio and sync protocol](radio-sync.md).

Latest feature contracts and exact new phone tests: [Automatic Wi-Fi and neighbor SOS](automatic-wifi-neighbor-sos.md). Fresh durably saved local SOS triggers a one-hop signed announcement; after receiver validation/retention, a normal Android notification opens this harness. Use Inspect direct-neighbor SOS alerts for status. Relays never announce foreign origins as nearby. Protected-cap failure is not a saved notification/record. No distance measurement or decryption permission is implied.

## 0.11 controls — Phases 9, 10 and 11

Build `0.11.0-merkle-delivery-strategies-lab`. All new mutating controls are DEBUG-only; inspection works in NORMAL. Nothing here shows private payloads.

### Phase 9 - Merkle / hybrid sync

| Control | Exactly what it does |
|---|---|
| Number field | Input for the three DEBUG actions below. |
| DEBUG set Merkle crossover bytes | Stores the encoded-inventory threshold (0 – 69 633). Applied at the next session start. `0` forces Merkle, `69633` forces checklist; default 4096. |
| DEBUG set encrypted store cap (15-512 records) | Atomically sets the encrypted repository cap (byte cap = max(128 KiB, cap × 8 KiB)). A reduction that would need deleting protected/latest records is refused and the previous cap kept. TEST_ONLY; G3 final cap OPEN. |
| DEBUG add N encrypted synthetic load records (1-200) | Creates N encrypted records labelled `SYNTHETIC_LOAD` (10 per stream so latest-ten retention keeps them), signed with this phone's key, sealed to the lab recipient. For Merkle tests only. |
| Inspect sync mode / last session metrics | Current session state, crossover, legacy-peer count and the last finished session: mode, outcome, records stored here/at peer, bytes each way, duration; plus the metrics folder path. |

### Phase 10 - Optional internet / lab ingest (TEST_ONLY)

| Control | Exactly what it does |
|---|---|
| Endpoint field | `http://LAPTOP-IP:8080/mrbean` optionally followed by a space and a token. |
| DEBUG save lab ingest endpoint | Validates and stores URL/token in the encrypted store config. Requires the debug ingest public key asset. Token is never displayed afterwards. Picked up within one heartbeat round (15 s). |
| DEBUG clear lab ingest endpoint | Stops probes (NOT_CONFIGURED). Pending records and receipts kept. |
| Inspect probes / gateway / upload | Probe role (head coordinator / follower budget n/10 / paused covered / exhausted uncovered / not configured), persisted failures, last outcome, gateway freshness, last upload summary, direct contacts reporting gateway access, followed by cluster diagnostics. |
| Inspect delivery queue / receipts | Endpoint (no token), pending delivery count, receipts count, persisted probe failures. |

### Phase 11 - Cluster strategy comparison

| Control | Exactly what it does |
|---|---|
| Strategy number field | 0 Custom, 1 G-DMAC, 2 MOBIC, 3 Passive clustering, 4 HEED-inspired. |
| DEBUG select cluster strategy | Persists the choice; **stop and start the native service** to apply. Use the same number on every phone. |

Cluster diagnostics now also show the strategy and wire code, metric, mobility proxy, role changes, elections, heartbeats sent, and `STRATEGY_MISMATCH(...)` for contacts using another strategy.

### Metrics files (pull with adb)

`/sdcard/Android/data/org.mrbean.harness/files/metrics/`: `sync.csv` (one row per finished session), `roles.csv` (every role/head/member-count change), `probes.csv` (every probe), `delivery.csv` (every upload pass). Columns start with wall-clock and elapsed milliseconds. Peers appear as 12-character fingerprint prefixes; no locations, battery readings, help text or tokens.
