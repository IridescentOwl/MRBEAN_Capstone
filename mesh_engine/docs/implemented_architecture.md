# MRBEAN native Android mesh engine — implemented architecture

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

Version: as built in `0.11.0-merkle-delivery-strategies-lab` · Document date: 2026-10-14
Counterpart of: `MRBEAN_Base_Architecture_Specification.md` v1.0 (2026-10-08, copy in `docs/references/`)
Audience: anyone auditing what was actually built against the specification, including reviewers of the research paper ([evaluation/evaluation.md](evaluation/evaluation.md)).

This document describes **the system as implemented in source code**, not as intended. It follows the specification's section structure (§1–§11) and states for every requirement what was built, how, with which exact formats and parameters, where it deviates, and how it has been verified. Where an earlier document in `docs/` disagrees with this one, this one was written from the code on the date above and takes precedence; the per-topic documents remain the detailed contracts ([storage](storage.md), [security](security.md), [radio-sync](radio-sync.md), [SOS/Wi-Fi/clusters](sos-wifi-clusters.md), [automatic Wi-Fi/neighbour SOS](automatic-wifi-neighbor-sos.md), [Merkle/hybrid](merkle-hybrid-sync.md), [delivery/gateway](delivery-gateway.md), [cluster strategies](cluster-strategies.md), [decisions](decisions.md)).

### Status vocabulary

| Implementation | Meaning |
|---|---|
| **IMPLEMENTED** | Built as specified |
| **IMPLEMENTED (adapted)** | Built; a reversible detail was chosen differently and is recorded |
| **PARTIAL** | Some of the requirement exists; the gap is named |
| **TEST_ONLY** | Works, but only with laboratory keys/servers explicitly not for production |
| **NOT IMPLEMENTED** | Absent |

| Verification | Meaning |
|---|---|
| **HOST-TESTED** | Automated JVM tests (real SQLite through JDBC, real JCA crypto, deterministic fakes for radios/clocks) pass |
| **PHONE-REPORTED** | The project owner reported it working on phones; no recorded per-step result |
| **PHONE NOT RUN** | No phone evidence recorded |
| **SIMULATED** | Exercised by the evaluation simulator (model, not phones) |

Host verification at this date: **149 JVM tests** (148 pass, 1 report generator skipped unless requested), plus **4 Android instrumentation tests** previously passed on one phone (lifecycle, native SQLite, Keystore). Phones reported by the owner: Nothing 3a Lite (Android 16), Redmi Note 12 Pro (LineageOS, Android 15), and earlier report device "A001T" (Android 16).

---

## 1. Authority, scope and implementation rules

### 1.1 What exists

| Item | As implemented |
|---|---|
| Language / build | Java 8 source level; Gradle 8.11.1 (wrapper SHA-256 pinned), Android Gradle Plugin 8.9.2, JDK 17 (Azul Zulu 17.0.20.1); compile/target SDK 35, **minimum SDK 23 (Android 6.0)** |
| Modules | `:engine` — Android library (49 main Java files, ~2.9 k dense lines), package `org.mrbean.engine`. `:harness` — debug harness app `org.mrbean.harness`, version code 11, version name `0.11.0-merkle-delivery-strategies-lab` |
| Dependencies shipped in the APK | None beyond the Android framework (no Room, no third-party crypto, no HTTP client) |
| Host-only test dependencies | JUnit 4.13.2, sqlite-jdbc 3.46.1.0 (real on-disk/in-memory SQLite), slf4j-nop |
| Desktop tools (never in the APK) | `tools/LabAuthorityTool.java` (lab key/grant issuance), `tools/LabIngestServer.java` (lab ingest endpoint), `tools/LabIngestSmoke.java`; scripts in `scripts/` |
| Not built (as the spec requires) | Flutter UI, map, Spring Boot backend, online sign-in, medical triage, emergency-call interception, modem controls, production dispatch |

The harness is a test console (58 buttons/actions), not a production frontend. Every lab/test adapter is labelled `TEST_ONLY`, `SYNTHETIC`, `DEBUG` or `lab` in code, UI text and diagnostics.

### 1.2 Confirmed requirements — compliance matrix

| Spec requirement | As implemented | Status | Verification |
|---|---|---|---|
| Android native engine, broad-support intent; BLE GATT baseline; capability-aware Wi-Fi Direct; no hard dependency on Coded PHY / LE CoC | Native GATT client+server (`BleTransport`), Wi-Fi Direct with DNS-SD and sockets (`WifiDirectTransport`); only legacy 1M PHY GATT features used; capabilities reported from `PackageManager` features | IMPLEMENTED | HOST-TESTED (framing, handshake, socket frames); PHONE-REPORTED (connections) |
| Survivor is default; no survivor account | Every install starts as survivor; local keys created in AndroidKeyStore on first use; no enrolment | IMPLEMENTED | HOST-TESTED; instrumentation (Keystore) |
| Non-expiring rescuer access; survives restart; removed by clear-data; no backup re-grant | Device-bound credential without expiry field; grant sealed by an AndroidKeyStore AES key in `noBackupFilesDir`; `allowBackup=false`, full backup/device-transfer exclusion rules | IMPLEMENTED / TEST_ONLY credentials | HOST-TESTED; PHONE-REPORTED (Phase 2) |
| Survivor privacy; UI flag cannot grant decryption | Payloads AES-GCM encrypted before storage; keys wrapped only to origin and lab recipient; reads checked inside the engine (no role flag input) | IMPLEMENTED (TEST_ONLY recipient) | HOST-TESTED |
| One routine record every 60 s; cached approximate location; real fix age/accuracy; explicit unavailable state | `ObservationClock` 60 s (both profiles); cache-first location with original fix time/age/accuracy; states `CACHED`/`UNAVAILABLE`/`PERMISSION_DENIED`/`PROVIDER_DISABLED` | IMPLEMENTED | HOST-TESTED; PHONE-REPORTED |
| Location refresh 300 s, 10 s timeout; SOS never waits for a fix | Network-provider refresh at most every 300 s, cancelled after 10 s; SOS uses the current cached observation immediately | IMPLEMENTED | HOST-TESTED (clock); PHONE-REPORTED |
| Retention: latest 10 routine per source; global hard cap; protected records follow their own path | Latest 10 per stream; global record and byte caps; older routine history pruned first; protected and each stream's latest never pruned; reject when nothing is safely prunable | IMPLEMENTED; **final cap value OPEN (G3)**, default 15 | HOST-TESTED; SIMULATED (cap study) |
| Diffusion: independent random 120–180 s per cycle, no global round | `DiffusionScheduler`: fresh uniform 120 000–180 000 ms per cycle, missed cycles skipped | IMPLEMENTED | HOST-TESTED; SIMULATED |
| Urgent / rescuer encounters start transfer immediately | Urgent trigger on new contact, newly stored SOS, verified rescuer encounter; 5 s coalescing gap | IMPLEMENTED | HOST-TESTED |
| SOS closable by origin or verified rescuer, not by others; closure ≠ rescue | Signed creation certificate; origin closure by certificate key; rescuer closure with session-free proof bound to event and closure record; foreign closure rejected at validation | IMPLEMENTED (TEST_ONLY authority) | HOST-TESTED |
| Clusters: either-radio neighbours; BLE preferred; Wi-Fi-only contacts kept; affiliation never blocks transfer | Contacts from both transports; data sync independent of clusters; Wi-Fi-only neighbours eligible | IMPLEMENTED | HOST-TESTED; SIMULATED |
| Five strategy comparison (G-DMAC, custom, MOBIC, passive, HEED-inspired) | All five implemented on one controller; compared in simulation | IMPLEMENTED | HOST-TESTED; SIMULATED; PHONE NOT RUN |
| Leader/gateway: signal and battery are factors; follower with internet can be gateway; leader not data owner | Score uses battery band and stability; **signal reported unavailable on Android adapter**; any phone with a verified probe uploads; clusters never own or lock data | IMPLEMENTED (signal input not wired) | HOST-TESTED |
| External probes: ten failures per episode; 60 s leader probe; heartbeats/progress recovery; offline rescue never waits | `ProbeCoordinator`; persisted count; head probes every 60 s; coverage via heartbeat-borne status; separate thread | IMPLEMENTED (TEST_ONLY endpoint, I3 OPEN) | HOST-TESTED; loopback server smoke |
| Sync family: checklist small, Merkle large, same retained view | Negotiated per session by encoded inventory bytes (crossover 4 096 B) | IMPLEMENTED | HOST-TESTED; SIMULATED |
| Evidence: focused proof-of-concept checks, no universal claims | Phase guides/results; evaluation report with stated assumptions | IMPLEMENTED | — |

## 2. Consequential decisions and external inputs (state at this date)

| ID | Topic | State | As implemented meanwhile |
|---|---|---|---|
| G1 | Recipient/key provisioning model | **CONFIRMED 2026-10-24 (least change)** | Single recipient key pair kept; public part in app assets; private part on the online server (`MRBEAN_KEY_DIR`) and inside device-bound grants, which the server seals to the rescuer phone's origin key ([system-architecture.md](system-architecture.md) §4). Profile `TEST_ONLY_RSA_AES_V1`. Harness release build contains no lab assets |
| G2 | Head also coordinates probes | **CONFIRMED** (user, 2026-10-09) | `ClusterController.leading()` = probe coordinator; gateway independent |
| G3 | Global cap, saturation, closure-evidence retention | **ASSUMED 2026-10-24** (evidence-backed; owner may override) | Default cap **512 records / 4 MiB** / 8 192 B per record (was 15 / 131 072 B); DEBUG control 15–512; simulation: 15 blocks most survivors' own SOS at 30 survivors, 64 ≈ 512. Closures never compacted |
| G4 | Reopen / concurrent SOS changes | **OPEN** | New help request = new event ID; any verified closure makes the event CLOSED; all closure assertions retained and counted |
| G5 | Earlier follower delegation | **CONFIRMED** baseline | Ten failures, then pause only under fresh accepted current-head coverage |
| I1 | Repository/devices | Resolved | This repository; devices listed above |
| I2 | Credential issuer / trust root | **CONFIRMED 2026-10-24** | The online server is the issuer (same pinned issuer key, private half on the server) |
| I3 | MRBEAN backend contract | **CONFIRMED 2026-10-24** | Real backend implements the lab HTTP contract unchanged (§8.2); `LabIngestServer` stays the reference; real endpoint NOT RUN yet |

**Integration batch (2026-10-24), E1–E8.** Typed `MeshApi`, sealed grants, cap 512, bounded GPS refresh, structured rescuer pages, `MeshApplication`, service helpers and status fields, and the server core jar. See [integration-plan.md](integration-plan.md) and [engine-api.md](engine-api.md). These change §5.3, §8.4 and §9 below where noted. Phone checks (V4) are not run yet.

Decision register with all delegated defaults: [decisions.md](decisions.md).

## 3. Component boundaries

### 3.1 Implemented component diagram

```mermaid
flowchart TD
    H["Debug harness (MainActivity, HarnessApplication)"] --> L["MeshEngine lifecycle API"]
    H --> DS["DebugSecurity request API (Action enum, correlation IDs)"]
    H --> DF["DebugFoundation (Phase 1 synthetic store)"]
    H -->|start/stop intents| NS["NativeEngineService (foreground service, HandlerThread 'mrbean-native')"]
    NS --> SA["AndroidSampler + ObservationClock"]
    NS --> BLE["BleTransport (GATT client+server)"]
    NS --> WIFI["WifiDirectTransport (DNS-SD, group, sockets)"]
    BLE --> HS["Handshake (signed session)"]
    WIFI --> HS
    NS --> SY["ChecklistSync (+ MerkleTree) + DiffusionScheduler"]
    NS --> CL["ClusterController + 5 strategies"]
    NS --> AD["AndroidDelivery (thread 'mrbean-delivery')"]
    AD --> PC["ProbeCoordinator"]
    AD --> HTTP["HttpDeliveryAdapter -> lab ingest server"]
    NS --> MET["MetricsLog (metadata CSV)"]
    DS --> OWN["Security/store owner (thread 'mrbean-lab-security')"]
    SY --> OWN
    AD --> OWN
    OWN --> REPO["RecordRepository (SQLite phase2-lab-encrypted.sqlite)"]
    OWN --> CRY["Crypto, SosEvent, RescuerVault, RescuerQuery, NeighborSosAlerts"]
    CRY --> KS["AndroidKeys (AndroidKeyStore) + AndroidVaultStore (noBackup file)"]
```

### 3.2 Components, owners and rules

| Component | Classes | Single serial owner | Notes |
|---|---|---|---|
| Lifecycle | `MeshEngine`, `EngineConfig`, `EngineCapabilities`, `AndroidEngineFactory` | executor `mrbean-engine` | Smoke-test lifecycle with correlation IDs; does **not** start sensing/radios |
| Native execution | `NativeEngineService` | `HandlerThread mrbean-native` (1 s tick) | Owns sampler, transports, sync scheduling, cluster, delivery glue; static diagnostic strings for the harness |
| Source sampler | `AndroidSampler`, `Observation`, `ObservationClock` | service thread | Battery, cached location, observation JSON |
| Crypto / credentials | `Crypto`, `SosEvent`, `Credential`, `RescuerVault`, `RescuerEncounter`, `RescuerQuery`, `NeighborSosAlerts`, `AndroidKeys`, `AndroidVaultStore` | `mrbean-lab-security` executor (via `DebugSecurity.withStore`) | All database, key and decryption work runs here |
| Repository | `RecordRepository`, `Schema`, `SqlDatabase`, `AndroidSqlDatabase` | same security owner; methods also `synchronized` | One writer per database file |
| Phase 1 fixtures | `DebugFoundation` | executor `mrbean-repository` | Separate database `phase1-synthetic.sqlite`, unsigned synthetic records only |
| Peers / transports | `BleTransport`, `WifiDirectTransport`, `AutomaticWifiContacts`, `Frames`, `SocketFrames`, `Handshake`, `Peer`, `PeerListener` | service thread; Wi-Fi socket IO on `mrbean-wifi-connect`, `-read`, `-write` | Transport-neutral `Peer` (fingerprint, session, transport) |
| Sync | `ChecklistSync`, `MerkleTree`, `DiffusionScheduler` | sync state mutated inside store-owner tasks; scheduling on service thread | One bulk session per phone |
| Clusters | `ClusterController`, `ClusterStrategy`, `ClusterStrategies`, `CustomLocalStrategy` | service thread | Never touches records |
| Coordinator / delivery | `ProbeCoordinator`, `DeliveryAdapter`, `HttpDeliveryAdapter`, `DeliveryRunner`, `Receipt`, `AndroidDelivery` | policy on service thread; network on `mrbean-delivery`; store calls through the security owner (≤30 s bounded wait, never inside a transaction) | Optional; offline paths never wait on it |
| Metrics | `MetricsLog` | synchronized append | Metadata-only CSV |

Rules kept: plain-Java domain logic with Android isolated in adapters; no database transaction is held across network IO; radio/database work never on the main thread; clocks, randomness and stores injectable for deterministic tests.

## 4. Identity, records and private contents

### 4.1 Source identity and ordering

| Element | Implementation |
|---|---|
| Survivor label | `SHA-256("MRBEAN-SURVIVOR-V1:" + lowercase(trim(ANDROID_ID)))` hex. Scoped as ANDROID_ID is (signing key/user/device); not a person identity |
| Signing key | RSA-2048 in AndroidKeyStore alias `mrbean-lab-source-v1` (SHA256withRSA, PKCS#1); fingerprint = SHA-256 of the public key DER |
| Generation | Random UUID persisted on first use in the repository `config` table; label and fingerprint pinned with it; a changed identity is rejected (`LOCAL_IDENTITY_CHANGED`) |
| Sequence | Transactional counter in table `streams`; allocated in the same transaction as the own-record insert; never wraps (`SEQUENCE_EXHAUSTED`) |
| Stream key | `SHA-256(len-prefixed "MRBEAN-STREAM-1", label, fingerprint, generation)` |
| Record ID | `SHA-256(len-prefixed streamKey, decimal sequence)` — 64 hex |
| Ordering | Only within one stream by sequence; generations/keys never compared; conflicting key claims for one label remain separate streams |

### 4.2 Encoding (canonical)
The spec allowed a chosen canonical representation; **a versioned binary encoding was chosen instead of JSON** (adapted): 32-bit big-endian length prefixes, UTF-8 text, decimal-string sequences, fixed field order. `EnvelopeCodec.decode` re-encodes and rejects any non-identical input (`NON_CANONICAL_ENVELOPE`), bounded to 8 192 bytes.

Envelope (`Envelope`): `context` = len-prefixed {`"MRBEAN-ENVELOPE-1"`, label, fingerprint, generation, decimal sequence, kind `ROUTINE|IMPORTANT`, profile, recipientId, signer public-key DER}; `signedBytes` = {context, payload}; `canonicalBytes` = {signedBytes, signature}; `contentHash` = SHA-256(canonicalBytes). Size limits at construction: payload ≤ 65 536, public key ≤ 4 096, signature ≤ 1 024 bytes; repository limit 8 192 encoded bytes per record.

### 4.3 Record layers as implemented

| Layer (spec) | Implementation | Visible to relays |
|---|---|---|
| Relay envelope | Envelope context + signature + content hash; profile `TEST_ONLY_RSA_AES_V1` (routine) or `TEST_ONLY_SOS_V1` (SOS) | Yes: label (hashed ANDROID_ID), fingerprint, generation, sequence, kind, profile, recipient fingerprint, sizes. **No** coordinates, battery or text |
| Routine payload | JSON inside AES-GCM: `schema, data:"REAL_DEVICE_OBSERVATION", security, createdMillis, batteryPercent (or null), charging, locationState, location {latitude, longitude, accuracyMeters, fixTimeMillis, fixAgeMillis} or null` | No (encrypted) |
| Important payload (SOS) | `"TEST_ONLY REAL SOS REQUEST\n" + help text (≤512 B; harness ≤128 chars) + "\n" + observation JSON` inside the inner encrypted envelope | No; but SOS **existence, event ID, origin fingerprint and ACTIVE/CLOSED state are public** (certificate and closure flag), by design, and announced to direct neighbours (§7.3) |
| Local metadata | Repository rows, conflicts table, delivery attempts, receipts, settings; per-session metrics in memory and CSV | Local only |
| Receipt | Record ID, content hash, server item ID, server time, ingest-key signature (§8.3) | Propagated publicly (no payload) |

Rules implemented: validate before persistence; unknown profile/version, invalid signature, malformed/trailing bytes and oversize rejected; same ID + different content = `CONFLICT` (original kept, conflict row written), never replacement; forwarding never rewrites a record.

### 4.4 Credentials vs decryption material
See §5 security details below (credential has no expiry; decryption key arrives only inside a device-bound lab grant; no universal rescuer key in any APK; read checks inside the engine).

## 5. Persistence, bounded storage and SOS state

### 5.1 Database
**Adapted:** native `SQLiteOpenHelper` with a shared SQL layer (`SqlDatabase`) instead of Room, so identical SQL runs on Android and in host tests (decision "Storage"). Files: `phase2-lab-encrypted.sqlite` (all real and relayed records), `phase1-synthetic.sqlite` (unsigned fixtures). `PRAGMA synchronous=FULL`, foreign keys on. Schema version `1`; migration deliberately unsupported (no destructive migration).

| Table | Columns | Purpose |
|---|---|---|
| `streams` | stream_key PK, label, fingerprint, generation, counter | Source identity and own counter |
| `records` | id PK, stream_key FK, sequence, kind, profile, recipient, payload, public_key, signature, content_hash, encoded_size; UNIQUE(stream_key, sequence) | All envelopes incl. SOS creations and closures |
| `config` | name PK, value | Schema version, local identity, caps, selected record, neighbour inbox, sync crossover, ingest URL/token, probe failures/episode, cluster strategy |
| `conflicts` | id PK/FK, retained_hash, incoming_hash | Visible same-ID conflicts |
| `receipts` (0.11) | id PK, content_hash, receipt | Validated ingest receipts, ≤ 4 096 |
| `delivery_attempts` (0.11) | id PK, attempts, last_outcome | Upload attempt bookkeeping |

Spec entity mapping: closure proofs are stored as IMPORTANT records in `records` (not a separate table); the rescuer credential lives in the encrypted vault file (§5.4), not in SQLite; peer links are never persisted.

### 5.2 Transaction (as implemented)
`validate → size check → duplicate/conflict check → insert → per-stream history prune (keep 10 newest ROUTINE) → global prune → (debug failure hook) → retained? → commit`. Own records: counter allocation and insert in the same transaction. Outcomes and durable-ACK permission:

| Outcome | Meaning | Durable ACK |
|---|---|---|
| `STORED` | Committed and retained | yes |
| `DUPLICATE` | Identical bytes already present | yes |
| `CONFLICT` | Same ID, different content; original kept | no |
| `NOT_RETAINED` | Older than the stream's retained ten | no |
| `CAPACITY` | Nothing safely prunable; rolled back | no |
| `INVALID` | Policy/validation failure | no |
| `STORAGE_FAILURE` | Exception before commit | no |

The delivery queue (§8.3) is **derived** from this table (records without a matching receipt), so "enqueue" is atomic with the record commit.

### 5.3 Retention and caps
Per stream: newest 10 ROUTINE by sequence. Global: while count > `record_cap` or bytes > `byte_cap`, delete the ROUTINE record with the most newer records in its stream (ties: stream key, then lowest sequence), never a stream's newest routine and never an IMPORTANT record; if no candidate remains the insert returns `CAPACITY` (no false ACK, no silent loss of protected data). Defaults: 15 records, 131 072 bytes, 8 192 bytes per record; DEBUG harness control sets 15–512 records (byte cap = max(128 KiB, cap × 8 KiB)); impossible reductions are refused atomically. **G3 OPEN.**

### 5.4 SOS state
- **Creation** (`SosEvent.create`): outer IMPORTANT envelope, profile `TEST_ONLY_SOS_V1`, payload version 1 = {certificate, action byte 0, empty proof, inner `TEST_ONLY_RSA_AES_V1` envelope with the private help/observation}. Certificate = {`"MRBEAN-SOS-CERT-1"`, label, fingerprint, generation, sequence} signed by the origin key, plus the public key; event ID = creation record ID.
- **Closure** (`SosEvent.close`): a new IMPORTANT record from the closing actor with action byte 1 and the original certificate. Origin closure requires the closing signer to be the certificate's key. Rescuer closure carries a proof from `RescuerVault.encounter(scope)` where scope = `SHA-256("MRBEAN-SOS-CLOSE-1", eventId, closureRecordId)`; validated against the pinned issuer and recipient. A survivor closing someone else's event is rejected at creation and at every receiver (`SosEvent.validate` is the repository validator).
- **State rule:** any retained verified closure ⇒ CLOSED, even if an old ACTIVE creation arrives later; all closure assertions are kept and counted; a new request uses a new event ID; no reopen operation (G4).
- `CONFLICT_PENDING` is **not exposed as a named state** (PARTIAL): same-ID conflicts appear in repository diagnostics and multiple closures as a count.
- Upload/receipts never change SOS state (tested).

## 6. Discovery, transport and clusters

### 6.1 BLE (`BleTransport`)
| Aspect | Implementation |
|---|---|
| Service / characteristics | Service `8bc42dc0-621a-4b80-a647-12a880c00401`; RX (write) `…0402`; TX (read) `…0403` |
| Roles | Both GATT server (advertising, low-power, connectable, service UUID only, no device name) and GATT client (scanning with service-UUID filter, low-power mode) |
| Data path | Client writes RX with response; client **polls** TX reads (≈10 ms after data, 250 ms when empty); no notifications/CCC dependency |
| MTU | Request 185; fall back to 23 (20-byte packets) |
| Scan duty | First 120 s: 10 s scan every 20 s; afterwards 5 s every 30 s. **Constrained mode (5 s/60 s) NOT IMPLEMENTED** |
| Limits | ≤ 8 links (pending + confirmed, both roles); per-address retry cooldown 30 s; GATT operation timeout 10 s; handshake deadline 10 s; stale link 120 s without traffic; keepalive (body 0) every 30 s; outgoing queue ≤ 4 096 fragments per link (else drop) |
| Duplicate links | Prefer the link whose role matches "lower fingerprint is GATT client", then lower session ID; the other is dropped |
| Peer states | discovered → handshake pending → confirmed → dropped (stale/disconnected), with diagnostics distinguishing them |
| Pairing | No bonding used; Android may still show prompts on some devices (documented, PHONE-REPORTED) |

### 6.2 Framing (`Frames`, `SocketFrames`)
Fragment: 12-byte header {magic `0x4D`, version 1, message ID int32, index uint16, count uint16, total length uint16} + payload; packet 20–512 bytes; logical message 1–16 384 bytes, ≤ 2 048 fragments; strictly ordered single reassembly per link with a 10 s deadline; any inconsistency drops the link. Wi-Fi sockets carry the same fragments (512-byte packets) with a 4-byte length prefix; partial frame deadline 10 s; idle socket timeout 120 s.

### 6.3 Handshake and session (`Handshake`)
- HELLO (type 1): protocol 1, capability 1, RSA public key DER (≤ 1 024), 32-byte random nonce.
- PROOF (type 2): signature over {`"MRBEAN-BLE-HANDSHAKE-V1-CHECKLIST"`, sender FP, receiver FP, sender nonce, receiver nonce}.
- Session ID = SHA-256 of the proof structure ordered by fingerprint; self-connections rejected.
- APPLICATION (type 3): per-direction counter (must be exactly previous+1), body ≤ 14 000 bytes, signature over {`"MRBEAN-BLE-MESSAGE-V1"`, session, sender, counter, body}. Replay, gap or bad signature closes the link.
- No link-level encryption: inventories and public control data are readable on air; record payloads are end-to-end encrypted (§4.3). Self-signed keys prove possession, not identity.

### 6.4 Wi-Fi Direct (`WifiDirectTransport`, `AutomaticWifiContacts`)
| Aspect | Implementation |
|---|---|
| Discovery | DNS-SD service `mrbean._mrbean._tcp`, TXT `v=1`, `id=<signing fingerprint>` (a hint only; the handshake must match it or the link is dropped) |
| Windows | 15 s discovery every 60 s for the first 120 s, then every 180 s. **Constrained mode (10 s/300 s) NOT IMPLEMENTED** |
| Selection | Lower fingerprint initiates; hint cache 32 addresses, hints expire after 180 s; least-recently-served first; ≥ 30 s between attempts; failure back-off 60/120/180 s |
| Groups | One P2P group/contact at a time (no multi-group); WPS push-button config; connect timeout 20 s; socket window 20 s (group owner listens on TCP 38471, client retries for up to 18 s); rotation to another eligible contact after 120 s; manual disconnect pauses automation 30 s |
| IO | Separate connect/read/write threads; 64-message bounded queues; reader back-pressure semaphore |
| Group owner ≠ cluster head | Independent |
| OS prompts | Android may require user confirmation; cannot be bypassed (documented) |

### 6.5 Clusters (`ClusterController`, `ClusterStrategies`)
- **Membership:** a contact counts only after the signed handshake and a fresh heartbeat (≤ 60 s, local elapsed time). Contacts from either radio; same phone over both radios is deduplicated by fingerprint.
- **Lifecycle (shared by all strategies):** heartbeat every 15 s on maintained links; head loss ⇒ suspicion, 10 s grace, 0–5 s random jitter, 5 s settling, re-election; 120 s stability hold (only an isolated self-head may re-affiliate during the hold); process incarnation UUID + per-incarnation head term; generations may not regress; heads must be direct neighbours (no indirect affiliation).
- **Heartbeat wire v3** (body 40): incarnation, proposed head, term, rank (0–1000), member count (≤ 32), strategy code (0–4), role state (ELECTING/HEAD/MEMBER). v2 accepted as strategy 0. Different strategy codes never affiliate (`STRATEGY_MISMATCH`), but still exchange data.
- **Strategies** (parameters are prototype values):

| Code | Strategy | Rule as implemented | Phone adaptation |
|---|---|---|---|
| 0 | Custom weighted | Highest score among self and self-announcing direct heads; ties by smallest fingerprint; isolated singleton joins a direct head (established ones first). Score = weighted battery band (60), cellular signal (25, unavailable ⇒ weight dropped), stability band (15, 30 s bands to 120 s) | Signal input not wired (reported unavailable) |
| 1 | G-DMAC [Basagni 1999] | Join heaviest direct head; a head resigns if ≥ k=1 neighbour heads are heavier by > h=50; members switch only to a head heavier than the current one by > h | Weight = custom score; one-hop |
| 2 | MOBIC [Basu et al. 2001] | Lowest aggregate relative mobility heads; members don't re-elect; heads in contact ≥ CCI=30 s resolve (more mobile yields) | Mobility = neighbour-set churn per 2 min (RSSI unavailable on both GATT roles/Wi-Fi) |
| 3 | Passive clustering [Gerla, Kwon & Pei 2000] | First declaration wins; join first-declared head; head–head conflict after 30 s resolved by lowest ID; two-head contacts shown as bridges | State on heartbeat instead of data packets |
| 4 | HEED-inspired [Younis & Fahmy 2004] | Head probability max(0.25·E, 0.05), doubled each round until 1; join least-loaded (fewest members) head | One iteration per heartbeat round; re-cluster only on head loss |

- Selection: DEBUG harness setting `cluster_strategy`, applied at service start; must be identical on all phones.
- Signal factor: spec lists cellular signal as a selection factor; the Android adapter supplies `null` (UNAVAILABLE) and the score renormalises — **PARTIAL**.

## 7. Synchronisation and rescuer collection

### 7.1 Pipeline as implemented
confirmed peer → (urgent or timer) → `ChecklistSync.start` → negotiation (OPEN_V2/MODE, or legacy OPEN) → [Merkle: protected-ID priority pages → missing protected records → tree walk] or [checklist pages] → one-record-at-a-time request/record/durable ACK → turn → other direction → DONE. Closure/proof batches: SOS records travel first in both modes (snapshot ordering puts IMPORTANT first; Merkle priority pages).

### 7.2 Session rules (`ChecklistSync`)
| Rule | Value |
|---|---|
| Snapshot | Frozen at session start, ≤ 512 records (else session refused), ordered IMPORTANT first, then routine by "newer records in same stream" (newest first), then ID |
| Checklist pages | 8 exact ID/hash entries per page, explicit total/index; duplicates rejected |
| Merkle tree v1 | 16 × 16 buckets by the first two hex digits of record ID; sorted leaves; domain-separated SHA-256 (`MRBEAN-MERKLE-LEAF-1/NODE-1/EMPTY-1`); every received node/leaf recomputed against its parent; leaf/priority pages ≤ 32 entries |
| Mode choice | Larger side's inventory bytes (136 B/entry) ≥ crossover (default 4 096 B) and both capable ⇒ MERKLE, else CHECKLIST; DEBUG crossover 0–69 633; legacy peers (no MODE answer before inactivity timeout) use checklist for 10 min |
| Transfer | One record per request (bounded by 8 192 B), insert through repository, re-check retained hash, durable ACK only for STORED/DUPLICATE |
| Limits | One bulk session per phone; 20 s maximum; 10 s inactivity; 30 s cooldown after failure; simultaneous initiators: higher fingerprint yields, other gets BUSY; message ≤ 10 000 B |
| Repair | Interrupted sessions keep committed records; next contact uses a fresh exact snapshot; peer omission is never deletion |
| Unretainable skip (0.11) | IDs refused as NOT_RETAINED or CONFLICT are remembered (LRU 4 096) and not requested again |
| Metrics | Per finished session: mode, outcome, bytes/messages both ways, records stored here/at peer, rejections, inventory entries, tree requests, snapshot size, skipped; written to `metrics/sync.csv` |

Wire bodies 20–39: 20 OPEN, 22 PAGE, 23 PAGE_REQUEST, 24 RECORD_REQUEST, 25 RECORD, 26 ACK, 27 TURN, 28 DONE, 29 BUSY, 30 UNAVAILABLE, 31 OPEN_V2, 32 MODE, 33 MERKLE_TURN, 34/35 NODE_REQUEST/NODE, 36/37 LEAF_REQUEST/LEAF, 38/39 PRIORITY_REQUEST/PRIORITY_PAGE (21 reserved).

### 7.3 Scheduler and urgent triggers (`DiffusionScheduler`, `NativeEngineService`)
Routine: fresh uniform 120–180 s delay per cycle, missed cycles skipped, sorted round-robin peer rotation, no overlap. Urgent: on peer confirmation, on a newly stored SOS/closure (own or received), on a verified rescuer encounter (body 12); minimum 5 s gap; retried each 1 s tick while busy. DEBUG "sync now" buttons are separate and labelled as not timer evidence.

### 7.4 Rescuer collection
- **Encounter:** a provisioned rescuer sends body 12 = {credential, device public key, signature over `"MRBEAN-TEST_ONLY-ENCOUNTER-1"` + session ID} on every new contact; survivors verify against the pinned issuer and recipient and trigger an urgent sync. Contains no private key.
- **Authorized read API** (`RescuerQuery`): snapshot ≤ 512 local IDs, 8 items per page, 120 s query deadline; every item requires a fresh vault challenge (UUID + record ID + 32 random bytes, ≤ 32 outstanding, 120 s) signed by the device key; pruned items reported `NO_LONGER_RETAINED`; authorization re-checked per page.
- **Ordering — DEVIATION:** the specification asks for "important current facts and latest useful location per source before older history". The sync snapshot does this (newest per stream first), but the **authorized read query orders IMPORTANT first and then by record ID, not newest-per-source first**. Content includes creation time, fix age and accuracy, so freshness is visible, but the page order is not recency-ranked.
- Never claims completeness (output says "LOCAL SNAPSHOT").

### 7.5 Direct-neighbour SOS awareness (addition in 0.10, user-authorised)
Body 41 carries one of the origin's own SOS records (creation or closure); the receiver validates it, requires event origin = the authenticated direct peer, stores it, then raises an Android notification and records a persistent public inbox entry (≤ 128 events, ACTIVE/CLOSED). Own events are re-announced one per 15 s round (rotating) and immediately on new SOS/closure/contact. Relayed SOS never produce a "nearby" alert. This intentionally shares SOS existence/state with direct neighbours (not in the original spec's privacy table; recorded decision).

## 8. Gateway/probe coordination and external interfaces

### 8.1 Probes (`ProbeCoordinator`, G2/G5)
| Rule | Value |
|---|---|
| Head | Probes every 60 s start-to-start while it has an endpoint; accepts responsibility (only if configured) |
| Follower | Probes every 60 s until 10 failures in the current episode; then pauses only while fresh accepted coverage from its **current** head exists (heartbeat ≤ 60 s old and probe progress age + elapsed ≤ 90 s); otherwise continues every 60 s; recovery after lost coverage staggered by 0–5 s jitter |
| Episode | Count and episode ID persisted in `config`; only a verified MRBEAN response resets; network appearance (Android callback) permits one probe without resetting |
| Timeout | 10 s total (5 s connect + 5 s read) |
| Outcome classes | SUCCESS, NETWORK_UNAVAILABLE, SERVICE_UNAVAILABLE (incl. captive portals / wrong signer), AUTH_REJECTED, TIMEOUT, NOT_CONFIGURED (not counted) |
| Coordination message | Body 42 beside each heartbeat: version, incarnation, term, per-incarnation counter (replays rejected), responsibility accepted, last outcome, progress age, gateway flag, failure count |
| Spec items not separately implemented | "Progress grace 20 s" is subsumed by the 90 s progress-stale rule (adapted) |

### 8.2 External delivery (lab contract, I3 OPEN)
- `HttpDeliveryAdapter`: `GET {base}/v1/health?nonce=<64 hex>` must return {`"MRBEAN-HEALTH-1:"+nonce`, signature by the pinned lab ingest key}; anything else is not MRBEAN. `POST {base}/v1/records` with up to 8 canonical envelopes; per-item answer {ID, hash, status, reason, receipt}; optional `X-MRBEAN-Lab-Token`.
- `DeliveryRunner`: after a verified probe, up to 8 batches per cycle, re-checking the 90 s gateway window before each; partial acceptance retires only receipted items; rejected/ambiguous items retried next cycle with the same IDs (idempotent server returns the same receipt).
- Queue order: IMPORTANT, then newest routine per stream, then fewer attempts.
- Android: request bound to the active network or any Wi-Fi/Ethernet/cellular network; cleartext HTTP allowed **only in the debug build** (network security config).
- Lab server `tools/LabIngestServer.java` (JDK HttpServer): idempotent storage by ID, signed receipts, token option, fault injection (reject every N, drop response every N), loopback-only decrypted "HQ summary".

### 8.3 Receipts
`Receipt` = {version 1, record ID, content hash, server item ID, server time, ingest-key signature}; verified before storing; stored ≤ 4 096 (receipts of no-longer-retained records discarded first); propagated as body 43 (≤ 8 per message, rotating window) on contact and every 15 s; never delete records; never close SOS.

### 8.4 Engine API (spec: typed equivalents with correlation IDs)
| Spec API item | As implemented | Status |
|---|---|---|
| start/stop/status | `MeshEngine.start/stop(requestId, completion)`, `status()`; native execution via `NativeEngineService.start(context, profile)` / stop intent | IMPLEMENTED (two separate surfaces) |
| capabilities | `EngineCapabilities` (declared features + API level) | IMPLEMENTED (declarations, not live radio state) |
| own observation / SOS creation | automatic sampling; SOS via service intent `org.mrbean.engine.SOS` with help text | PARTIAL (intent, no typed result object) |
| authorized closure, credential import/proof, paged authorized records | `DebugSecurity.request(id, Action, input, profile, completion)` with correlation IDs (`CLOSE_SOS`, `IMPORT_GRANT`, `EXPORT_DEVICE_KEY`, `BEGIN_QUERY`, `NEXT_QUERY`, …) | PARTIAL (debug-named facade; results are strings) |
| sync progress, gateway status, diagnostics export | static diagnostic strings on `NativeEngineService`; metadata exports; metrics CSV | PARTIAL (no typed event stream) |
| no `isRescuer=true` input | No role flag exists; authorization from the vault only | IMPLEMENTED |

~~A production-grade typed API for an external frontend remains OPEN.~~ **Closed 2026-10-24:** `MeshApi` provides start/stop, identity, server configuration, sealed grant import, status, SOS create/close and the structured rescuer snapshot, all allowed in NORMAL ([engine-api.md](engine-api.md)).

## 9. Configuration baseline

**Adapted / PARTIAL:** the XML configuration (`res/xml/engine_debug.xml`, `engine_normal.xml`) carries only `schemaVersion=1`, `profile`, `observationSeconds=60`, `routineHistory=10`; it is parsed from compiled resources only (no external XML, DTD or entities) and validated atomically. All other parameters are **compile-time constants** in the classes below, or persisted DEBUG settings. DEBUG and NORMAL use the **same timers** (DEBUG only unlocks test actions).

| Parameter (spec §9) | Spec value | Implemented value | Where |
|---|---|---|---|
| Observation interval / history | 60 s / 10 | 60 s / 10 | XML + `ObservationClock`, `RecordRepository` |
| Routine diffusion | 120–180 s random | 120–180 s random | `DiffusionScheduler` |
| Location refresh / timeout | 300 s / 10 s | 300 s / 10 s (network provider) + GPS ≤ 60 s in the same round, stop at first fix ≤ 100 m (E4, deviation from "no GPS force") | `AndroidSampler` |
| Startup discovery boost | 120 s | 120 s (BLE and Wi-Fi) | transports |
| BLE boost / normal / constrained | 10/20, 5/30, 5/60 s | 10/20, 5/30 s; constrained not implemented | `BleTransport` |
| Wi-Fi boost / normal / constrained | 15/60, 15/180, 10/300 s | 15/60, 15/180 s; constrained not implemented | `WifiDirectTransport` |
| Wi-Fi connection / cooldown | 20 s / 30 s | 20 s / ≥ 30 s (+ back-off 60–180 s) | `WifiDirectTransport`, `AutomaticWifiContacts` |
| Handshake timeout / peer stale | 10 s / 120 s | 10 s / 120 s | `Handshake`, transports |
| Heartbeat / stale / grace | 15 / 60 / 10 s | 15 / 60 / 10 s | `ClusterController` |
| Follower recovery jitter | 0–5 s | 0–5 s (cluster and probes) | `ClusterController`, `ProbeCoordinator` |
| Coordinator hold / election settle | 120 s / 5 s | 120 s / 5 s | `ClusterController` |
| Leader probe / timeout / progress grace | 60 / 10 / 20 s | 60 / 10 s; progress via 90 s stale rule | `ProbeCoordinator` |
| Probe progress stale | 90 s | 90 s | `ProbeCoordinator` |
| Failed probe budget | 10 | 10 | `ProbeCoordinator` |
| Gateway freshness | 90 s | 90 s, re-checked per batch | `ProbeCoordinator`, `DeliveryRunner` |
| Upload response timeout | 20 s | 20 s (10 s connect + 10 s read) | `HttpDeliveryAdapter` |
| Sync max / inactivity / failed cooldown | 20 / 10 / 30 s | 20 / 10 / 30 s | `ChecklistSync` |
| Urgent trigger gap | 5 s | 5 s | `DiffusionScheduler` |
| Record/byte caps, Merkle crossover, battery thresholds | configure/test | 15 rec / 128 KiB / 8 KiB; crossover 4 096 B; battery bands of 10 % | `RecordRepository`, `ChecklistSync`, strategies |

Diagnostics exports name the active profile.

## 10. Definition of done and evidence

### 10.1 Core offline demo items (spec §10)
| Item | Implemented | Evidence |
|---|---|---|
| Encrypted source record | Yes | HOST-TESTED; PHONE-REPORTED |
| Real phone-to-phone relay | Yes (BLE, Wi-Fi Direct) | HOST-TESTED protocol; PHONE-REPORTED connections; three-phone sequential relay PHONE NOT RUN |
| Persisted copy | Yes | HOST-TESTED (disk SQLite, restart) |
| Verified rescuer decryption offline | Yes (TEST_ONLY) | HOST-TESTED; PHONE-REPORTED (Phase 2) |
| Closure by origin or rescuer; foreign rejected | Yes | HOST-TESTED; phone PHONE NOT RUN |
| No unauthorized read/closure | Yes | HOST-TESTED |
| Survives restart | Yes | HOST-TESTED; instrumentation (SQLite/Keystore) |
| Routine timing / retention | Yes | HOST-TESTED; SIMULATED |

### 10.2 Full scope items
| Item | Status |
|---|---|
| Real Wi-Fi / sequential bridge | Implemented; PHONE-REPORTED manual connection; automatic selection and three-phone bridge PHONE NOT RUN |
| Cluster / coordinator behaviour | Implemented (5 strategies); HOST-TESTED, SIMULATED; PHONE NOT RUN for 0.11 |
| Hybrid checklist/Merkle | Implemented; HOST-TESTED, SIMULATED; PHONE NOT RUN |
| Gateway adapter | Implemented against lab server; HOST-TESTED + loopback smoke; real backend BLOCKED (I3) |
| Five candidates + comparison | Implemented; simulation comparison in [evaluation](evaluation/evaluation.md) |

### 10.3 Automated tests by area (149)
| Suite | Tests | Area |
|---|---|---|
| `MeshEngineTest` | 6 | lifecycle, config |
| `RepositoryTest` | 16 | identity, counters, retention, caps, conflicts, failure injection |
| `SecurityTest` | 16 | encryption, signatures, credentials, vault, reads, nonce replay |
| `SosEventTest` | 9 | SOS creation/closure authority |
| `RescuerEncounterTest` | 1 | encounter proof |
| `NeighborSosAlertsTest` | 6 | neighbour inbox |
| `SamplingTest` | 6 | observation clock/states |
| `TransportTest` | 7 | framing, handshake, session messages |
| `SocketFramesTest` | 5 | Wi-Fi socket framing |
| `AutomaticWifiContactsTest` | 6 | Wi-Fi selection/back-off |
| `SyncTest` | 13 | checklist protocol, scheduler |
| `PersistentSyncTest` | 2 | sync over real encrypted SQLite |
| `MerkleSyncTest` | 14 | Merkle/hybrid, tamper, legacy, priority, unretainable skip |
| `ClusterTest` | 8 | controller lifecycle |
| `StrategyTest` | 8 | five strategies |
| `ProbeCoordinatorTest` | 7 | probe policy |
| `HttpDeliveryTest` | 6 | HTTP adapter, receipts, delivery |
| `SimulatorVerificationTest` | 10 | evaluation model verification |
| `SimulationSmokeTest` | 2 | simulator determinism/invariants |
| `SimulationReportTest` | 1 | evaluation data generator (skipped unless requested) |
| Android instrumentation | 4 | `HarnessLifecycleTest` 2, `NativeFoundationTest` 2 (passed earlier on one phone) |

Build evidence for 0.11: debug lint 0 errors (52 warnings, listed in `docs/evidence/phase-11-summary.json`), APK scanned for absence of all lab private keys and host JDBC, release build without lab assets or cleartext permission.

## 11. Consolidated deviations, partial items and additions

| # | Spec reference | Deviation / partial | Reason | Impact |
|---|---|---|---|---|
| D1 | §5 "Room/SQLite" | Native SQLiteOpenHelper + shared SQL adapter | Same SQL tested on host with real SQLite | None functional |
| D2 | §4 canonical JSON | Canonical binary encoding | Unambiguous, simpler to make canonical | None functional |
| D3 | §9 typed XML config for all parameters | Only 4 parameters in XML; others are constants or DEBUG settings; no DEBUG-shortened timers | Prototype simplicity | Retuning needs a rebuild |
| D4 | §6, §9 constrained scan/discovery modes | Not implemented (boost + normal only) | Not reached in scope | Battery behaviour under constraint untested |
| D5 | §1, §6 signal as head factor | Android adapter reports signal unavailable | No reliable cross-device signal API used | Strategies use battery/stability only |
| D6 | §7 rescuer progressive order "latest location per source first" | Authorized read pages: IMPORTANT first, then by record ID | — | Rescuer may page through older history before newer for some sources; ages are shown per item |
| D7 | §5 `CONFLICT_PENDING` to authorized consumers | Conflicts visible in diagnostics, closures counted; no named state | G4 open | Ambiguity visible but not typed |
| D8 | §8 typed engine API | **Closed 2026-10-24:** typed `MeshApi` (JSON results, error codes, both profiles), see [engine-api.md](engine-api.md); debug actions remain for the harness. Progress is polled through `status()`, not pushed as an event stream | Flutter bridge polls | Frontend still to be built |
| D9 | §8 progress grace 20 s | Covered by 90 s progress-stale rule | Simplification | Slightly slower suspicion of stalled probing |
| D10 | §3 one storage entity per concept | Closure proofs in `records`; credential in vault file | Natural fit | None |
| A1 | Addition | Direct-neighbour SOS awareness (body 41, notification, public inbox) | User-authorised (2026-10-10) | Shares SOS existence/state with direct neighbours |
| A2 | Addition | Metadata metrics CSV (`metrics/*.csv`) | Evaluation evidence | Metadata only |
| A3 | Addition | Unretainable-record skip, O(n log n) snapshot, single-query `records()` | Found by evaluation | Less airtime/CPU |
| A4 | Addition | DEBUG synthetic load, store cap, crossover, ingest endpoint, strategy selection controls | Phase 9–11 testing | DEBUG only |
| A5 | Addition | Host evaluation simulator (`engine/src/test/.../sim`) | Research evaluation | Not in APK |

Known limitations beyond the spec's own exclusions: no boot restart or indefinite background guarantee (user-started foreground service, `START_NOT_STICKY`); no link-level encryption (inventories/public control data readable over the air); all security remains at the TEST_ONLY profile level (G1/I2 confirmed as the least-change model: one shared recipient key, no revocation); store cap default raised to 512 (G3 assumed); Merkle crossover default disadvantageous under high churn (see evaluation §4.4).

## Appendix A — Application message catalogue (inside the signed session)

| Body | Name | Sender | Purpose |
|---|---|---|---|
| 0 | KEEPALIVE | any | Link liveness (30 s) |
| 10 / 11 | MANUAL_RECORD / COMMIT_OUTCOME | DEBUG | Manual envelope transfer and result |
| 12 | RESCUER_ENCOUNTER | provisioned rescuer | Public credential + session proof |
| 20–39 | SYNC | both | §7.2 |
| 40 | CLUSTER_HEARTBEAT v3 | all | §6.5 |
| 41 | NEIGHBOUR_SOS | origin | §7.5 |
| 42 | COORDINATION_STATUS | all | §8.1 |
| 43 | RECEIPTS | any | §8.3 |

## Appendix B — Source map

| Path (engine/src/main/java/org/mrbean/engine/) | Responsibility |
|---|---|
| `MeshEngine`, `EngineConfig`, `EngineCapabilities`, `AndroidEngineFactory` | Lifecycle, configuration, capabilities |
| `NativeEngineService` | Foreground service; owns sampling, radios, sync scheduling, clusters, neighbour SOS, delivery glue, metrics |
| `DebugSecurity`, `DebugFoundation` | Correlated request facades (lab/debug) over the stores |
| `AndroidDelivery`, `MetricsLog` | Phase 10 Android glue; metrics CSV |
| `records/` `Bytes`, `Envelope`, `EnvelopeCodec`, `SourceStream` | Identity, envelope, canonical encoding |
| `storage/` `RecordRepository`, `Schema`, `SqlDatabase`, `AndroidSqlDatabase` | Persistence, retention, delivery queue, receipts |
| `security/` `Crypto`, `SosEvent`, `Credential`, `RescuerVault`, `RescuerEncounter`, `RescuerQuery`, `NeighborSosAlerts`, `AndroidKeys`, `AndroidVaultStore` | Encryption, signatures, SOS authority, rescuer authorization, keys, vault |
| `sampling/` `AndroidSampler`, `Observation`, `ObservationClock` | Battery/location observations and timing |
| `transport/` `BleTransport`, `WifiDirectTransport`, `AutomaticWifiContacts`, `Frames`, `SocketFrames`, `Handshake`, `Peer`, `PeerListener` | Radios, framing, signed sessions |
| `sync/` `ChecklistSync`, `MerkleTree`, `DiffusionScheduler` | Reconciliation and timing |
| `cluster/` `ClusterController`, `ClusterStrategy`, `ClusterStrategies`, `CustomLocalStrategy` | Affiliation and five strategies |
| `delivery/` `ProbeCoordinator`, `DeliveryAdapter`, `HttpDeliveryAdapter`, `DeliveryRunner`, `Receipt` | Probes, gateway upload, receipts |
| `harness/…/MainActivity`, `HarnessApplication` | Debug console |
| `tools/` | Desktop lab authority, lab ingest server, smoke client |
| `engine/src/test/java/org/mrbean/engine/sim/` | Evaluation simulator (host only) |
