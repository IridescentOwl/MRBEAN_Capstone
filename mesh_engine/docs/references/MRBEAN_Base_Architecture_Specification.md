# MRBEAN native Android mesh engine — base architecture specification

Version: 1.0 · 2026-10-08
Companion: `MRBEAN_Phased_Implementation_Plan.md`
Audience: Codex implementing the engine, and the student checking each phase.

## 1. Authority, scope and implementation rules

This is the implementation-oriented specification for the latest confirmed choices in `MRBEAN_Rescue_Decisions.md` (evening update U01–U10). Those choices supersede older alternatives in the original handoff and consolidated architecture. This document is not evidence that code exists or works.

Build **the native Android mesh engine only**. Use Java initially, adapting to an existing repository's Android build/language conventions rather than replacing it blindly. Implement a native library/module and a minimal debug harness application to operate/test it. The harness is a testing tool, not a new production frontend.

Do not implement a Flutter UI, map renderer, Spring Boot deployment, online sign-in application, medical triage, native emergency-call interception, modem tower-search controls, or production rescue dispatch. Supply interfaces for frontend, credential provisioning and external delivery. Temporary test adapters must be visibly identified.

User goal: while cellular infrastructure is unavailable, phones collect survivor records, retain encrypted replicas and carry/diffuse them across available nearby contacts. A verified rescuer connecting to any reachable node receives that node's available information without requiring a leader or server. A replica may be incomplete; never describe it as guaranteed whole-cluster/world data.

Follow the companion plan phase by phase. Implement the current phase, verify it, write its simple test guide, and stop at its gate. Do not declare a later feature done because an interface or mock exists. Do not silently select a still-open consequential policy. Reversible implementation details may be chosen and recorded by Codex.

### Confirmed requirements

| Requirement | Implementation rule |
|---|---|
| Android native engine; broad support intent | Native BLE GATT baseline, capability-aware Wi-Fi Direct adapter; minimum API and dependencies follow repository/device inventory. No hard dependency on BLE Coded PHY or LE CoC. |
| Survivor is default; no survivor account | Create local source identity/key material without online enrollment. Signed claims are self-reported, not proof of a unique person or truthful location. |
| Non-expiring rescuer access | Once externally verified/provisioned, preserve device-bound authorization across restart/reboot. No time expiry/re-login policy. Clearing app data/uninstall removes authorization; prevent backup restoration from silently regranting it. |
| Survivor privacy | Other survivors' location, battery, SOS contents and personal details stay encrypted on relay devices. Own-source data can be read locally. A UI flag cannot grant decryption. |
| Routine generation | One record every 60 seconds while execution permits. Mostly cached approximate location, real fix age/accuracy, explicit unavailable state. |
| Location refresh | Initial configurable prototype: bounded refresh every 300 seconds, 10-second timeout. Do not delay SOS waiting for a fix. |
| Retention | Normally latest ten routine records per represented source; global hard record cap. Reduce older routines under pressure; important records follow their protected path. |
| Diffusion | Each node independently chooses a new random interval in 120–180 seconds for each routine cycle. No synchronized global round. |
| Urgent/rescuer encounters | Eligible useful transfer may begin immediately instead of waiting for the routine timer. |
| SOS | Origin survivor or verified rescuer can close an event. Foreign survivor cannot. Closure is not proof of physical rescue. |
| Clusters | Either-radio confirmed neighbors qualify. Prefer BLE routine maintenance; preserve Wi-Fi-only contacts. Cluster affiliation cannot prohibit useful cross-boundary transfer. |
| Comparison | Keep G-DMAC, custom local weighted, MOBIC, passive clustering and HEED-inspired variants as the existing comparison requirement; no validated winner. |
| Leader/gateway | Cellular signal and battery are selection factors; usable follower internet permits a gateway without replacing leader. Leader is not exclusive data owner. |
| External probes | Preserve ten failed MRBEAN checks per disconnected episode, fixed 60-second leader probe interval, heartbeats/progress recovery. Offline rescue never waits for these. |
| Sync family | Checklist for small inventories; Merkle for larger ones, over the same validated retained-record view. |
| Evidence | Focused proof-of-concept checks and possibly a demo; no extensive robustness campaign or universal device support claim. |

## 2. Consequential decisions and external inputs

These are explicit dependencies, not reasons to stop unrelated foundations.

| ID | Needed decision/input | When needed | Allowed interim work |
|---|---|---|---|
| G1 | Encryption recipient/key provisioning: authority/team key vs known rescuer recipient envelopes | Before claiming complete offline rescuer decryption | Security interfaces and isolated lab-authority fixtures; relay phones receive public encryption material only. |
| G2 | Algorithm head also coordinates external probes, or separate coordinator | Before final cluster/coordination integration | Pure strategy interfaces, custom test strategy, radio/sync independent of roles. |
| G3 | Numerical global record cap, protected-only saturation policy, closure-evidence retention | Before production retention profile is frozen | Exercise configurable small caps. Baseline on saturation: reject unsavable records visibly, no false durable ACK. Never auto-delete active SOS. |
| G4 | Reopening and concurrent SOS state changes | Before complete lifecycle/conflict behavior is declared | Immutable creation plus authorized closure; a new request uses a new event ID. Preserve ambiguous signed facts instead of guessing. |
| G5 | Earlier follower probe delegation than its own ten failures | Only if requested refinement is selected | Implement the current ten-failure baseline and explicit fresh responsibility acceptance. |
| I1 | Actual repository/build, available phones/Android versions | Phase 0 | No invented paths, module wiring, minimum API or device support. |
| I2 | Credential issuer/public trust root/provisioning interface | Security integration | Clearly labelled test issuer with synthetic users, isolated from final credentials. |
| I3 | MRBEAN health/ingestion URL, authentication and expected response | Live external-delivery test | Controlled fake/local ingestion adapter; offline queue remains real. |

Keep a decision register with `CONFIRMED`, `DELEGATED_DEFAULT`, `TEST_ONLY`, `OPEN` and the affected phase. A passing fixture test does not resolve G1–G4. Codex should present a concrete choice when reaching a dependent gate, while continuing only independent authorized work.

## 3. Component boundaries

```mermaid
flowchart TD
    Client["Debug harness or external frontend"] --> API["Engine API and lifecycle"]
    API --> Local["Sampling and own SOS"]
    API --> Rescue["Rescuer access"]
    Local --> Secure["Identity, credentials and crypto"]
    Rescue --> Secure
    Secure --> Store["Transactional local repository"]
    Store <--> Sync["Checklist / Merkle sync and priority scheduler"]
    Sync <--> Radio["BLE / Wi-Fi Direct adapters"]
    Radio --> Peers["Validated peers and cluster strategies"]
    Peers --> Coordination["Leader, heartbeat and gateway coordination"]
    Coordination --> Delivery["External delivery adapter and receipts"]
    Delivery <--> Store
```

| Component | Owns | Must not assume |
|---|---|---|
| Engine lifecycle | Start/stop, capability state, background service, task ownership | Arbitrary indefinite Android execution |
| Source sampler | Battery, cached location, source sequence allocation | Last-known location is fresh, or missing position means zero coordinates |
| Crypto/credential manager | Source signatures, protected payloads, rescuer proof and decryption authorization | Login flag equals permission, or a phone-ID hash authenticates its sender |
| Repository | Records, pruning, counters, queue, durable receipts and recovery | Memory-only persistence or multiple incompatible database writers |
| Discovery/peer registry | Compact advertising, transport capabilities, two-way handshake, freshness | Discovery sighting equals a usable application neighbor |
| Transport adapters | Framing chunks, connections, bounded failure and cancellation | Logical head is Wi-Fi group owner, or every phone supports simultaneous groups |
| Sync controller | Inventories, Merkle comparison, missing records, durable ACK/resume | Highest sequence implies there are no gaps |
| Scheduler | Independent diffusion timers, peer rotation, immediate useful triggers | Every peer can transfer concurrently or full store fits one encounter |
| Cluster strategies | Local affiliation, strategy messages and head proposals | Clustering supplies transport routes or complete replicated data |
| Coordinator | Heartbeats, accepted responsibility, gateway selection | Missing heartbeat proves death, or cellular bars prove server reachability |
| Delivery adapter | MRBEAN probes, idempotent item uploads, receipt validation | Backend acceptance means rescue, or a timeout means nothing was stored |
| Rescuer access API | Authorized decryption, progressive paged results and freshness | Contacted node has every survivor or absence means no survivors |

Use plain Java domain logic where possible; isolate Android API calls, database, clocks, randomness and transport behind interfaces. This makes deterministic failure/gap tests possible. Run radio/database work off the main thread. Establish one serialized owner per mutable subsystem; do not hold a database transaction while waiting on network callbacks.

## 4. Identity, records and private contents

### Source identity and observation ordering

Survivor display label: SHA-256 over a fixed MRBEAN namespace and normalized ANDROID_ID. Scope follows Android's signing-key/user/device behavior; not a universal immutable phone/person identity. Local signing key fingerprint is separate.

Each installation has a persisted random generation ID and a transactional increasing sequence counter. Source record identity includes label, signing fingerprint, generation and sequence. This prevents normal restart duplicates and separates conflicting key claims. Within one generation, sequence supplies routine ordering. Different generations are not ordered by comparing counters or random IDs. Cross-reinstall historical recovery is outside scope; retain/flag conflicting generations rather than impersonating a proven continuation. Do not silently choose an attacker-supplied key as the owner of an existing label.

### Record layers

| Layer | Fields/concept | Visibility |
|---|---|---|
| Relay envelope | Protocol/schema version, record ID, source signing fingerprint/generation/sequence, broad routine/important class, encrypted content hash, key/profile identifier, source signature, bounded size | Necessary relay/inventory metadata only. Avoid coordinates, battery, personal text and detailed SOS contents. Exact minimum event-reference/closure-proof metadata follows G1/G4. |
| Routine payload | Source label, creation time, battery percent/unavailable, charging, coordinates/unavailable, location fix time/age/accuracy | Origin and authorized rescuer only. |
| Important payload | Event ID, origin, creation facts, category/text where supplied, location reference, signed lifecycle assertions | Origin and authorized rescuer only; relays preserve protected envelopes. |
| Local metadata | Receive elapsed time, persistence state, peer/session cursor, validation result, pending-delivery attempts | Local engine only; forwarding does not rewrite original observation facts. |
| Receipt | Item ID and content/version, accepting party, result and verifiable acceptance | Validation needed before retiring delivery work; do not leak private payload. |

Canonicalize the chosen signed/hashed JSON representation consistently. Never hash arbitrary serializer key order. For counters exceeding interoperable JSON numeric precision, use an explicitly specified decimal-string encoding. Reject malformed, unknown-required-version, invalid-signature and oversized inputs before persistence. Same identity with different content is a conflict, not ordinary duplicate replacement.

Routine payload encryption happens before relay storage/transmission. Origin plaintext, if locally persisted for convenience, belongs in an origin-only private store. Relay payloads must not appear decrypted in logs, debug screens or exported diagnostics. Sign immutable encrypted envelope bytes using a vetted provider/library; never write custom crypto primitives.

### Credential versus decryption material

Rescuer authorization proves role and device-key possession using a pinned issuer public key and nonce challenge. It has no time expiry under the user requirement. Persist it privately and exclude restoration that could regrant removed access. Offline payload decryption requires G1's separate key-provisioning mechanism. Do not ship a universal rescuer private key in the survivor APK. Test private keys belong only in explicit laboratory provisioning tools/fixtures, never production assets or diagnostics.

Self-signed survivor messages provide integrity/key possession, not reliable person identity or truth. Show self-reported provenance to authorized consumers. All grant/read/close checks belong in the engine, not the external UI.

## 5. Persistence, bounded storage and SOS state

Use Room/SQLite with one native repository owner. Tables/entities may be named to fit the repository, but must represent: source identity/counters; encrypted routine records; protected event/assertion records; closure proofs; delivery queue/receipts; persistent rescuer credential references; configuration version. Peer links are rediscovered after restart; a stored peer cache is not a live connection.

Transaction: validate record → insert/deduplicate → apply retention → enqueue any required delivery → commit → durable ACK. On storage failure, do not ACK. Sequence allocation and own-record insertion are one transaction.

Normal routine merge: union valid records from the same source stream, keep greatest ten sequence numbers. Under global cap, prune older non-latest routine records first, then apply an explicit latest-record eviction policy only if selected under G3. Do not promise keeping one latest record per survivor if the number of survivors itself exceeds the cap. Protected-only exhaustion produces visible capacity failure under the baseline. Cap encoded input sizes separately: a record count alone is not a byte bound.

SOS creation is immutable. Either its proven originating signer or a verified rescuer may append an authorized closure referencing it. A foreign survivor is rejected. Relay nodes must validate available proofs without needing private medical/location contents; the exact encrypted-envelope design must support this. If the validation design is not resolved, protect and carry assertions for rescuer validation rather than silently treating them as authoritative deletions.

Closure, server acceptance and rescuer receipt are different facts. Preserve compact closure evidence to prevent stale replicas reviving old events. Retention/compaction is G3; reopen/concurrent changes are G4. Until specified, a fresh request gets a fresh event ID; preserve disagreements and expose `CONFLICT_PENDING` to authorized consumers. A closed event does not block creation of a new help request.

## 6. Discovery, transport and clusters

BLE GATT is the baseline candidate; support both appropriate client/server phone roles, fragmentation, negotiated payload size and serialized callback work. Discovery advertises compact service/capability identifiers, not survivor contents. Wi-Fi Direct uses bounded discovery, connection/group management and sockets. Group owner is a transport role, not automatically the engine leader.

Peer states: discovered candidate → handshake pending → confirmed → stale/disconnected. Successful two-way protocol communication is required. Exchange version, capabilities, random challenge/proof and session identity. Accept data only under the specified signing/size/version policy. Discovery, connection and sync are separate state machines. Resolve simultaneous session initiation deterministically or negotiate one owner; do not run duplicate bulk sessions.

Either radio can establish a useful neighbor. Keep BLE preferred where usable and occasional Wi-Fi exploration. Three-phone relay can use independent sequential contacts: A gives data to B, B retains it, then gives it to C. It does not require a continuous A-to-C route. Do not assume Wi-Fi multi-group concurrency.

Five strategy adapters share common peer events, record workloads, radio policy and sync budgets. Each adapter emits explicit affiliation/head actions; retain source-algorithm assumptions and name phone adaptations. Custom baseline can arrive first, but five adapters/comparison remain unfinished until implemented and checked. G2 determines head/coordinator coupling. Direct head-member relationships, stable affiliations, split handling and bridge contact must be documented per strategy; do not make cross-cluster data access wait for affiliation changes.

## 7. Synchronization and rescuer collection

Pipeline: confirmed peer → capabilities/mode negotiation → urgent/proof batches when eligible → inventory/Merkle comparison → missing-record requests → bounded record batches → transactional persistence/ACK → close or resume later.

Each node chooses a fresh independent uniform 120–180-second routine delay. Default initial peer scheduler: one bulk session at a time, rotate confirmed peers, prioritize verified rescuer/new contacts/unfinished work, avoid starving routine peers. This is a delegated configurable prototype rule, not a proven optimal fanout. No peer means no data loss. Skip missed ticks after suspension, and do not launch overlapping periodic work.

An SOS/new rescuer can trigger immediate useful exchange subject to bounded coalescing/rate control. Urgent closure proofs accompany SOS so stale active state is not prioritized indefinitely. Rescuer delivery is progressive: important current facts and latest useful location per source before older history. Freshness/accuracy/missing data accompany decrypted results. Cluster-wide completeness is never inferred from a successful contact.

Checklist mode uses paged exact record-key/content-hash inventories. Handle sparse gaps and changing datasets using a session snapshot/generation token; compare both directions. Do not infer all records from max sequence alone.

Merkle mode uses a shared deterministic partition scheme over hashed record keys, canonical leaf encoding and sorted entries inside buckets. Specify empty-bucket hashes/tree version; the same record set yields the same root regardless of insertion order. Compare differing branches and exchange exact leaf inventories before requesting records. Positional trees over each phone's unrelated sorted list must not be assumed to align. Freeze the comparison snapshot; new arrivals enter later repair. Both modes use the same persistence and resume layer.

Define crossover using encoded inventory bytes; keep a configurable test threshold until comparison data supports tuning. Both peers negotiate one compatible mode. Fall back to checklist on unsupported Merkle capability; reject corrupted/authentication-invalid data instead of downgrading it. Do not require Merkle completion before a short rescuer encounter can deliver SOS. Never infer whole-store deletion from a record missing in a peer inventory.

## 8. Gateway/probe coordination and external interfaces

Internet is optional. Stable ID breaks ties; if all cellular measurements are unavailable, use eligible battery/stability fallback without inventing signal. Keep gateway separate from leader: a follower may upload with demonstrated MRBEAN access. No leader failure may lock the replicated store or stop ordinary diffusion.

Preserve ten failed probes per disconnected episode; initial no-confirmed-service is an episode. A successful agreed MRBEAN response resets it; signal/network appearance alone does not. Persist count normally across process restarts. Classify unavailable network/service separately from authorization rejection and ingestion rejection. Exact endpoint/result classification follows I3.

Leader routine probes use a fixed 60-second start-to-start cadence, 10-second total timeout; no overlap/catch-up bursts. After follower budget exhaustion, pause routine follower checks only once fresh accepted coordination covers them; otherwise continue bounded recovery. G5 is needed to change that initial budget. Leader heartbeat includes identity/generation, responsibility state and last completed probe outcome/progress. Use local elapsed receipt times and reject replays. Missing heartbeat initiates suspicion/grace/staggered recovery, not certainty of death.

Heartbeats need a suitable maintained-link or explicit wake policy. The 15-second timer cannot be justified solely by periodic scans. Keep that compatibility check in the implementation phase. Gateway availability expires/revalidates; loss of an upload receipt leads to idempotent retry, not deletion.

Engine API should expose typed equivalents of start/stop/status, capabilities, own observation/SOS creation, authorized closure, credential import/proof, paged authorized records, sync progress, gateway status and diagnostics export. Async requests have correlation IDs and completion/error events. No private query is authorized using a caller-supplied `isRescuer=true`.

External delivery adapter defines probe, upload batch, per-item acceptance and signed/trusted receipt validation. Mock/local adapters test queue recovery and ambiguous timeouts; they are not a deployed backend. Integrate real URLs/credentials only when supplied.

## 9. Configuration baseline

Keep an XML-loaded typed immutable config, schema/version checks and atomic validation. Disable external entities/DTD. Apply startup overrides, not an assumed hot-reload UI. Config profiles identify NORMAL and DEBUG; every diagnostic export names the active profile.

| Parameter | Initial value/status |
|---|---|
| Observation interval / routine history | 60 s / 10 records |
| Routine diffusion interval | Independently randomized 120–180 s; replaces older 60 s repair timer |
| Cached-location refresh / acquisition timeout | 300 s / 10 s; prototype defaults |
| Startup/change discovery boost | 120 s |
| BLE boost / normal / constrained scan | 10 s per 20 s / 5 s per 30 s / 5 s per 60 s |
| Wi-Fi boost / normal / constrained discovery | 15 s per 60 s / 15 s per 180 s / 10 s per 300 s |
| Wi-Fi connection / cooldown | 20 s / 30 s |
| Handshake timeout / peer stale | 10 s / 120 s |
| Heartbeat / stale / suspicion grace | 15 s / 60 s / 10 s; requires compatible link policy |
| Follower recovery jitter | Uniform 0–5 s |
| Coordinator minimum hold / election settling hook | 120 s / 5 s; not a full strategy protocol |
| Leader probe / timeout / progress grace | 60 s / 10 s / 20 s |
| Probe progress stale target | 90 s, with explicit local-time progress anchor |
| Failed initial probe budget | 10 per disconnected episode |
| Gateway availability freshness | 90 s; recheck before upload |
| Upload response timeout | 20 s; outcome may be ambiguous |
| Sync max / inactivity timeout / failed cooldown | 20 s / 10 s / 30 s |
| Urgent trigger minimum gap | 5 s configurable coalescing baseline |
| Record/byte caps, Merkle crossover, battery thresholds | Configure/test explicitly; G3 for final retention cap; no claimed optimum |

DEBUG may shorten timers and use small caps/synthetic positions to make testing practical. A normal-profile smoke check is still required. Never label simulated positions, mocked delivery or shortened clocks as real-world measurements.

## 10. Definition of done and evidence

The core offline demo must show: encrypted source record → real phone-to-phone relay → persisted copy → verified rescuer decryption while internet is disabled → closure by either allowed actor → no unauthorized closure/read → data/access survives ordinary restart → correct routine timing/retention behavior.

Full scope additionally needs real Wi-Fi/sequential bridge, cluster/coordinator behavior, hybrid checklist/Merkle exchange, gateway adapter and five candidate implementations/comparison. If some are unfinished by the deadline, list them explicitly and describe the last passing milestone; do not downgrade scope silently or claim full completion.

Broad support is an intent; report tested OS/devices. Focused functional tests are sufficient for this capstone plan, not a universal disaster reliability/battery claim. Security/retention failures still block dependent phases. Guide the user using the companion plan's plain-language checkpoint document.

## 11. Primary implementation references

These sources were checked in the preceding research discussion. Recheck version-specific API/dependency details against the actual repository when implementing; pin compatible dependencies then.

- [Android background BLE](https://developer.android.com/develop/connectivity/bluetooth/ble/background)
- [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Bluetooth GATT transfer](https://developer.android.com/develop/connectivity/bluetooth/ble/transfer-ble-data)
- [Wi-Fi Direct](https://developer.android.com/develop/connectivity/wifi/wifi-direct)
- [Room persistence](https://developer.android.com/training/data-storage/room)
- [ANDROID_ID](https://developer.android.com/reference/android/provider/Settings.Secure#ANDROID_ID)
- [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [Cached/current location](https://developer.android.com/develop/sensors-and-location/location/retrieve-current)
- [RFC 8785 canonical JSON](https://www.rfc-editor.org/rfc/rfc8785.html)
- [RFC 7515 signatures](https://www.rfc-editor.org/rfc/rfc7515.html)
- [RFC 9180 encryption building block](https://www.rfc-editor.org/rfc/rfc9180.html)
- [Dynamo Merkle reconciliation paper](https://www.allthingsdistributed.com/files/amazon-dynamo-sosp2007.pdf)
- [RFC 9171 store-carry-forward](https://www.rfc-editor.org/rfc/rfc9171.html)
- [G-DMAC](https://ece.northeastern.edu/fac-ece/basagni/papers/Basagni99d.pdf), [MOBIC](https://sites.bu.edu/mcl/files/2026/02/TR-01-15-2001.pdf), [passive clustering](https://web.cs.ucla.edu/classes/fall03/cs218/paper/kwon-wcnc00.pdf), [HEED](https://www.cs.purdue.edu/homes/fahmy/papers/heed.pdf)
