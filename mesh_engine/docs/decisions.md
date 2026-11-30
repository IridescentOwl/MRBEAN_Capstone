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
