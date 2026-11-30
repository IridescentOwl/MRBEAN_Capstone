# MRBEAN mesh engine — what we built (all phases, 0 → 11)

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

Version: `0.11.0-merkle-delivery-strategies-lab` · Written: 2026-10-14

This is the **reader's guide** to the engine. It explains, in plain language, what each part does, why it exists, and how the parts work together. It covers all twelve phases (0–11) in one place.

- Want the exact formats, numbers and spec-compliance table? See [implemented_architecture.md](implemented_architecture.md).
- Want the reasons behind each choice? See [decisions.md](decisions.md).
- Want the research results? See [evaluation/evaluation.md](evaluation/evaluation.md).

Words in **bold** the first time are explained in the [glossary](#13-glossary) at the end.

---

## 1. The problem in one paragraph

A hurricane or flood has knocked out every cellular tower. People are scattered across shelters, rooftops and houses. Their phones still have Bluetooth and Wi-Fi, which can talk directly to nearby phones (about 10–100 m) with no tower. MRBEAN turns those phones into a **mesh**: each phone records its owner's status (battery, last known location, and an SOS if they ask for help), encrypts it, and passes copies to every phone it meets. Phones carry those copies as people move around (**store-carry-forward**). When a **rescuer** with an authorised phone meets *any* phone in the area, that rescuer can collect and read everyone's information that has reached it, even people the rescuer never visited. If one phone somewhere finds a working internet connection, it can also upload the data to headquarters.

Nobody's private data can be read by ordinary phones that carry it. Only the person themselves and an authorised rescuer can read it.

## 2. The big picture

```mermaid
flowchart LR
    S["Survivor phone<br/>creates encrypted record<br/>every 60 s (+ SOS)"] -->|BLE / Wi-Fi Direct| R1["Relay phone<br/>stores a copy<br/>(cannot read it)"]
    R1 -->|carried as people move| R2["Another relay"]
    R2 --> RES["Rescuer phone<br/>verifies itself,<br/>collects and decrypts"]
    R1 -.->|if any phone finds internet| HQ["Lab ingest server<br/>(stand-in for HQ)"]
    HQ -.->|signed receipt spreads back| R2
```

What happens on every phone, all the time, once the service is started:

1. **Sense** — every 60 s, read battery and the last known location, encrypt it, store it.
2. **Discover** — scan for nearby MRBEAN phones over Bluetooth Low Energy (BLE) and Wi-Fi Direct.
3. **Prove** — on each new contact, both phones prove who they are with signatures.
4. **Sync** — compare what each phone holds and swap whatever is missing. Every 2–3 minutes, and immediately for new contacts, SOS or a rescuer.
5. **Organise** — nearby phones form small **clusters** with a **head**. The head checks for internet so not every phone wastes battery doing it.
6. **Deliver** — if internet is found, upload to the server and spread the server's signed receipts back through the mesh.
7. **Rescue** — a verified rescuer phone gets data urgently and can read it page by page.

## 3. Who is who

| Role | What it is | Can read data? |
|---|---|---|
| **Survivor** | Every phone, by default. No account or sign-up. | Only its own records |
| **Relay** | Any survivor phone carrying copies of other people's records. Not a separate role, just what every phone does. | No: it sees only the outside "envelope" |
| **Rescuer** | A phone that has been given a **grant** (a lab credential) by the desktop lab authority tool | Yes, after proving itself for each item |
| **Cluster head** | A phone elected by its neighbours to coordinate internet checks | No extra read rights. It does not own or lock data |
| **Gateway** | Any phone that currently has verified internet and uploads | No extra read rights |

Important: "head" and "gateway" are **jobs**, not privileges. Data keeps flowing even with no head, no internet and no rescuer.

## 4. How the engine is laid out

Two Gradle modules:

- **`:engine`** — the actual mesh engine, an Android library in Java 8 (49 source files). It has no third-party libraries in the app; everything uses the Android framework.
- **`:harness`** — a **debug app** with about 58 buttons for starting and stopping the engine, creating an SOS, inspecting state and running tests. It is a test console, not the final user app (the spec says the real UI is someone else's job).

Inside `engine/src/main/java/org/mrbean/engine/`:

| Folder | What lives there | Phases |
|---|---|---|
| (root) | `MeshEngine` (start/stop), `NativeEngineService` (the always-running service that ties everything together), `DebugSecurity` (debug buttons → engine), `MetricsLog`, `AndroidDelivery` | 0, 3, 10 |
| `records/` | Record IDs, the signed **envelope**, binary encoding | 1–2 |
| `storage/` | SQLite database, retention rules, delivery queue, receipts | 1, 10 |
| `security/` | Encryption, signatures, SOS, rescuer credentials and reads, neighbour SOS alerts | 2, 6 |
| `sampling/` | Battery/location reading and the 60 s clock | 3 |
| `transport/` | BLE, Wi-Fi Direct, framing, handshake | 4, 7 |
| `sync/` | Checklist sync, Merkle tree, the 2–3 minute scheduler | 5, 9 |
| `cluster/` | Cluster controller and the five head-election strategies | 8, 11 |
| `delivery/` | Internet probes, HTTP upload, receipts | 10 |

Threads (so nothing freezes the phone): one service thread drives everything on a 1-second tick. All database, key and decryption work goes through **one** "security owner" thread, so there is only ever one writer to the database. Wi-Fi socket reads and writes, and internet uploads, each have their own threads.

---

## 5. Phase by phase: what was built

Each phase adds one layer on top of the last. For each one: what it does, how it works inside, and how it was checked.

### Phase 0 — Engine skeleton

**What:** A Java engine library, a debug app, and Start/Stop with visible results. Two profiles: **NORMAL** (as a real user would run it) and **DEBUG** (unlocks test buttons). Both use the same timers.

**How:** The app sends numbered requests (correlation IDs) to the engine. One background worker handles them in order and replies, for example "RUNNING". It also shows what hardware the phone *says* it has (BLE, Wi-Fi Direct).

**Checked:** 6 host tests; 2 instrumentation tests on a phone.

### Phase 1 — Records and safe storage

**What:** Every piece of data is an unchangeable **record** stored in SQLite, with rules about how many are kept.

**How a record is identified:**
- Each phone has a **source stream**, made from its label (a hash of the Android ID), its signing-key fingerprint and a random "generation" ID created on first run.
- Each new record gets the next **sequence number** in that stream (1, 2, 3 …). Clock time is never used for ordering, because phone clocks can be wrong.
- Record ID = SHA-256 of (stream, sequence). The same record has the same ID on every phone, so copies are easy to match up.

**How storage works (one database transaction):**
check the record is valid → check size → is it a duplicate or a conflict? → insert → trim old history → enforce the global limit → commit.

The result is one of: `STORED`, `DUPLICATE`, `CONFLICT` (same ID, different content: the original is kept and the conflict is logged), `NOT_RETAINED`, `CAPACITY` (full, nothing safe to delete), `INVALID`, or `STORAGE_FAILURE`. Only `STORED` and `DUPLICATE` count as "safely saved". The sender is told the record is safe (a **durable ACK**) only then. A phone never claims to have saved something it didn't.

**Retention rules:**
- Keep the **latest 10 routine records per person**.
- A **global cap** on total records and bytes (default 512 records / 4 MiB since 2026-10-24; it was 15 / 128 KiB, which the evaluation showed drops data in groups larger than 15; adjustable 15–512 in DEBUG). Decision **G3** is assumed, and the owner may override it.
- When full, delete the oldest routine record from whoever has the most history. **Never** delete an SOS record or anyone's newest record. If nothing is safe to delete, refuse the new record.

**Checked:** 16 repository tests using real SQLite on disk, including crash/failure injection.

### Phase 2 — Encryption and the rescuer's key

**What:** Every record is signed and its contents are encrypted. Only the origin phone and an authorised rescuer can read it.

**How it works:**
- Each phone has an RSA-2048 signing key in the **Android Keystore** (the private key cannot be copied out of the phone's secure storage).
- Contents are encrypted with a fresh AES-256-GCM key. That key is then "wrapped" (encrypted) twice: once for the origin phone and once for the **lab recipient** key, the rescuer-side key.
- The **envelope** (visible to relays) contains only: hashed label, key fingerprint, generation, sequence, kind (ROUTINE/IMPORTANT), recipient, signature and sizes. **No** location, battery or message text.
- **Rescuer access:** the desktop tool `tools/LabAuthorityTool.java` signs a **grant** for one specific rescuer phone's public key. The grant contains the lab recipient private key, sealed so only that phone can open it. It is stored in a file excluded from backups. It never expires but is removed by "clear data".
- **Every read** needs a fresh challenge signed by the rescuer phone's own key (single use, expires in 120 s). A UI flag cannot unlock data. There is no `isRescuer=true` switch anywhere.

**Labelled `TEST_ONLY`:** there is one lab recipient key for the whole prototype. A real key system is open decision **G1/I2**. The private lab keys stay on the desktop in `.tooling/lab-authority` and are checked to be absent from the APK by `scripts/verify-apk.py`.

**Checked:** 16 security tests; owner-reported on phones.

### Phase 3 — Real observations from the phone

**What:** A foreground service (with a notification and a Stop button) that writes one real encrypted observation every 60 s.

**How:**
- Battery level and charging state come from Android.
- Location is **cache-first**: it uses the last known location and keeps that fix's original time, age and accuracy. It never invents coordinates.
- At most every 300 s it asks the network location provider for a fresh fix, and gives up after 10 s.
- If location isn't available, the record says so: `UNAVAILABLE`, `PERMISSION_DENIED` or `PROVIDER_DISABLED`.
- The 60 s clock uses elapsed time, not wall-clock time. Missed ticks are skipped, never bunched up.

**Checked:** 6 sampling tests; owner-reported on phones.

### Phase 4 — Bluetooth (BLE) link

**What:** Two phones find each other over BLE, prove their identity, and exchange signed messages.

**How:**
- Every phone is both a **GATT server** (advertising the MRBEAN service, without a device name) and a **GATT client** (scanning for it).
- Scanning: 10 s of every 20 s for the first 2 minutes, then 5 s of every 30 s to save battery.
- The client writes to one characteristic and reads (polls) another. This avoids BLE notifications, which are unreliable on many phones.
- Messages are split into small **fragments** (12-byte header; up to 16 KiB per message) and put back together on the other side. Anything malformed drops the link.
- **Handshake:** both phones send their public key and a random number, then sign both numbers. This proves each phone owns its key. It does **not** prove someone is a rescuer; that's Phase 2's grant.
- After the handshake, every message carries a counter and a signature, so replayed or altered messages are rejected.
- Limits: at most 8 links, 30 s cooldown after a failed link, keepalive every 30 s, a link with no traffic for 120 s is dropped. If two phones connect to each other twice, one link is dropped by a fixed rule.

**Checked:** 7 transport tests; owner-reported on phones.

### Phase 5 — Checklist sync and the 2–3 minute timer

**What:** Two connected phones work out which records each is missing and swap them.

**How a sync session works:**
1. Phone A freezes a snapshot of what it holds: SOS first, then each person's newest records.
2. It sends the list as **checklist pages** (8 record IDs and hashes per page).
3. Phone B asks for the records it doesn't have, **one at a time**. Each is validated and stored, and B sends a durable ACK.
4. They swap roles, so B's missing records go to A.
5. Done. If the link breaks, whatever was saved stays saved, and the next contact starts a fresh comparison. Something missing on the other phone is **never** treated as "delete it".

**When sessions run (the scheduler):**
- **Routine:** each phone picks its own random delay of 120–180 s each cycle. There are no global rounds, so phones don't all transmit at once.
- **Urgent (immediately, at least 5 s apart):** new contact, a new SOS or closure, or a verified rescuer arriving.
- Only one sync session per phone at a time; 20 s maximum per session, 10 s with no activity ends it, 30 s cooldown after a failure.

**Rescuer encounter:** a rescuer phone shows its public grant plus a signature tied to this session. Survivors verify it and start an urgent sync. No private key is sent.

**Checked:** 13 sync tests + 2 tests over real encrypted SQLite.

### Phase 6 — SOS

**What:** A survivor can ask for help. The SOS travels with priority, and can be **closed** only by the person who raised it or by a verified rescuer.

**How:**
- **Create:** an IMPORTANT record containing a signed SOS **certificate** (public) and the encrypted help text plus the current location (private). It uses whatever location is cached right now and never waits for GPS.
- **What's public vs private:** that an SOS exists, its event ID, who raised it (key fingerprint) and whether it's ACTIVE or CLOSED are visible to everyone. The help text and location are encrypted.
- **Close:** a new record signed either by the original phone, or by a rescuer with proof bound to this specific event. If another survivor tries to close someone's SOS, it is rejected on every phone.
- **Rule:** if any valid closure exists, the SOS is CLOSED, even if an old "active" copy arrives later. Closing means "handled", not "rescued". A new emergency gets a new event ID. Reopening is open decision **G4**.
- Uploading to the server never closes an SOS.

**Checked:** 9 SOS tests.

### Phase 7 (+ 0.10 update) — Wi-Fi Direct

**What:** A second, faster radio. Phones discover each other over Wi-Fi Direct and sync over a socket.

**How:**
- Discovery uses a Wi-Fi Direct service advertisement (`mrbean._mrbean._tcp`) that includes a hint of the phone's key fingerprint. The handshake must match the hint or the link is dropped.
- Discovery runs 15 s every 60 s at first, then every 180 s.
- **Automatic** (0.10): the phone with the lower fingerprint starts the connection. It rotates through neighbours (least recently served first), waits at least 30 s between attempts, and backs off 60/120/180 s on failure.
- Only **one Wi-Fi group at a time** (Android limitation). After 120 s it may rotate to another neighbour.
- The same fragments, handshake and sync messages as BLE run over a TCP socket on port 38471.
- Android may show a "connect?" prompt that cannot be bypassed; this is documented.
- The Wi-Fi "group owner" is just a radio role. It is unrelated to the cluster head.

**0.10 addition — neighbour SOS alerts** (you approved this): when a phone raises an SOS, its **direct** neighbours get a phone notification and a public inbox entry (up to 128 events). Only the fact that a nearby phone needs help and its state are shared, never the message. SOS records relayed from further away never trigger a "nearby" alert.

**Checked:** 5 socket-framing tests, 6 automatic-selection tests, 6 neighbour-alert tests; owner-reported manual connection.

### Phase 8 — Clusters and heads

**What:** Nearby phones group themselves into clusters and elect a head. Per decision G2, **the head is also the internet-probe coordinator**.

**How:**
- A neighbour counts only after the signed handshake **and** a heartbeat in the last 60 s. Neighbours from BLE or Wi-Fi both count, and the same phone on both radios is counted once.
- Every phone sends a **heartbeat** every 15 s (its proposed head, a term number, a score, member count, role).
- The **custom** score uses battery (in 10 % bands, weight 60) and stability (how long it's been connected, weight 15). Phone signal strength (weight 25) is in the design but reported unavailable on Android, so the weights are rescaled without it.
- **If the head disappears:** after a 10 s grace period, a random 0–5 s wait (so not everyone reacts at once) and 5 s settling, a new head is chosen. A healthy cluster stays stable for at least 120 s.
- Heads must be direct neighbours. There is no "following someone who follows someone".
- **Clusters never block data.** Sync, SOS and rescuer reads all work while electing, or with no cluster at all.

**Checked:** 8 controller tests.

### Phase 9 — Merkle sync for large stores

**What:** A second way to compare stores that sends much less data when both phones hold many records and differ in only a few.

**The idea:** Instead of listing every record, each phone builds a **Merkle tree**: a hash "fingerprint" of the whole store, split into 16 groups, each split again into 16 buckets (by the first two characters of the record ID). If the top hashes match, the stores are identical, so nothing more needs to be sent. If not, the phones only open the groups and buckets whose hashes differ.

**How the engine chooses (hybrid):**
- At the start of a session the phones negotiate. If the larger store's checklist would be 4 096 bytes or more (about 30 records), and both support it, use **MERKLE**. Otherwise use **CHECKLIST**.
- In Merkle mode, SOS record IDs are still sent first in "priority pages", so SOS never waits behind the tree walk.
- Every received tree node is re-hashed and checked against its parent, so tampering is detected.
- Older phones that don't reply to the negotiation fall back to checklist for 10 minutes.
- **Added after evaluation:** records the other phone refused as "not retained" are remembered (up to 4 096) and not requested again. This removed about 7 300 pointless transfers per simulated run.

**Checked:** 14 Merkle tests (including tamper, legacy fallback, priority).

### Phase 10 — Internet probes, upload and receipts

**What:** If any phone finds internet, upload records to the server. Coordinate so not every phone drains battery checking.

**Probes (the rules, from G2/G5):**
- The **head** checks for internet every 60 s.
- A **follower** also checks every 60 s, until it has failed 10 times. After that it stops only while its current head is clearly still checking (fresh heartbeat and recent probe progress, within 90 s). If the head goes quiet, the follower starts again.
- A check passes only if the server signs a random number with the pinned lab ingest key. A captive portal or a fake server does **not** count as internet.

**Upload:**
- Records waiting for upload are simply "records with no receipt yet", so nothing can be lost between saving and queueing.
- Order: SOS first, then newest routine records, then those tried least often.
- Batches of up to 8, up to 8 batches per cycle. The engine re-checks that internet is still fresh before each batch.
- The server returns a **signed receipt** per record. Receipts are checked, stored, and spread to other phones (8 per message, every 15 s), so other phones learn the record already reached headquarters. Receipts never delete records or close an SOS.

**Lab server:** `tools/LabIngestServer.java` runs on a laptop as a stand-in for headquarters, since the real backend contract is open input **I3**. It can inject faults (rejecting or dropping responses) for testing.

**Checked:** 7 probe tests, 6 HTTP tests, a loopback smoke run (`docs/evidence/phase-10-lab-ingest-smoke.txt`).

### Phase 11 — Five clustering strategies and the evaluation

**What:** The same cluster controller now supports five different head-election rules, so they can be compared fairly. All phones must use the same one; a phone using a different strategy is treated as a "bridge" contact and still exchanges data.

| # | Strategy | In one sentence |
|---|---|---|
| 0 | **Custom** | Highest battery/stability score wins |
| 1 | **G-DMAC** | Heaviest neighbour is head; switch only for a clearly heavier one (avoids flip-flopping) |
| 2 | **MOBIC** | The least mobile phone is head (mobility = how much its neighbour list changes per 2 min) |
| 3 | **Passive** | Whoever declares first is head; conflicts are settled by lowest ID after 30 s |
| 4 | **HEED-inspired** | Phones volunteer with a probability based on battery; members join the least-loaded head |

**Evaluation:** a simulator (`engine/src/test/.../sim/`) runs the **real engine code** (real sync, real storage, real cluster controller) for many virtual phones moving around a flooded area, with modelled radios. It runs 230 simulations. The full method, assumptions and results are in [evaluation/evaluation.md](evaluation/evaluation.md). The headline: a rescuer boat that stopped at only 2 of 5 shelters left with data from about 99 % of the 30 survivors when phones relayed for each other, compared with about 40 % when it could collect only from phones it met directly.

**Checked:** 8 strategy tests, 10 simulator-verification tests, 2 smoke tests.

---

## 6. Following one record from start to finish

A concrete example of everything working together:

1. **12:00:00** — Phone A (in shelter 1) wakes for its 60 s tick. Battery 64 %, last fix 4 min old. It encrypts this, signs it as sequence 231 in A's stream, and stores it: `STORED`.
2. **12:00:40** — A's owner presses SOS and types "2 people, water rising". An IMPORTANT record is created with the same cached location (no waiting). A's direct neighbour B gets a "nearby SOS" notification. The new SOS triggers an urgent sync.
3. **12:00:41** — A and B already have a confirmed BLE link. A sync session starts. Both stores are small, so they use CHECKLIST. B sees the SOS ID first, requests it, validates the signature, stores it and ACKs. Then the routine record. Then B sends A anything A is missing.
4. **12:15** — B's owner walks to shelter 2. B meets phone C over Wi-Fi Direct (new contact → urgent sync). C now has A's SOS too. C can't read it; it only sees the envelope and that an SOS from fingerprint `a1b2…` is ACTIVE.
5. **12:40** — A rescuer arrives at shelter 2. Their phone R connects to C and sends its grant and session proof. C verifies it, and urgent sync gives R everything C holds, SOS first.
6. **12:41** — On R, "Begin authorised collection" pages through 8 items at a time. Each item needs a fresh signed challenge before decryption. The rescuer reads "2 people, water rising" plus A's location and its age, even though nobody visited shelter 1.
7. **12:45** — The rescuer closes A's SOS. The closure record spreads back through the mesh, and every phone marks the event CLOSED.
8. **Meanwhile** — if any phone (say C) had verified internet, it would have uploaded A's records and spread back signed receipts.

---

## 7. Messages the phones send each other

Every message below travels inside the signed session from Phase 4.

| Code | Message | Purpose |
|---|---|---|
| 0 | Keepalive | "still here" every 30 s |
| 10 / 11 | Manual record / outcome | DEBUG manual send |
| 12 | Rescuer encounter | Rescuer proves itself |
| 20–30 | Checklist sync | open, pages, record request, record, ACK, turn, done, busy, unavailable |
| 31–39 | Hybrid/Merkle sync | open v2, mode choice, tree nodes, leaves, priority pages |
| 40 | Cluster heartbeat | head proposal, score, strategy |
| 41 | Neighbour SOS | own SOS to direct neighbours |
| 42 | Coordination status | probe progress (who is checking for internet) |
| 43 | Receipts | server receipts spreading back |

## 8. Key numbers at a glance

| Thing | Value |
|---|---|
| Observation interval | 60 s |
| History kept per person | 10 routine records |
| Global store cap (default, G3 assumed 2026-10-24) | 512 records / 4 MiB (DEBUG 15–512; was 15 / 128 KiB) |
| Max record size | 8 192 bytes |
| Routine sync | random 120–180 s per phone |
| Urgent sync gap | 5 s |
| Sync session limit | 20 s total, 10 s idle, 30 s cooldown after failure |
| Checklist page | 8 entries |
| Merkle switch-over | 4 096 bytes of inventory (~30 records) |
| BLE scan | 10 s/20 s for 2 min, then 5 s/30 s |
| BLE links | max 8; stale after 120 s |
| Wi-Fi discovery | 15 s every 60 s for 2 min, then every 180 s |
| Cluster heartbeat | 15 s; head lost after 60 s silence |
| Election | 10 s grace + 0–5 s jitter + 5 s settle; 120 s stability hold |
| Internet probe | every 60 s; followers pause after 10 failures if the head is covering |
| Upload | batches of 8, 20 s timeout, internet must be ≤ 90 s fresh |
| Rescuer read page | 8 items, 120 s per challenge |

All values with their source class are in [implemented_architecture.md §9](implemented_architecture.md#9-configuration-baseline).

## 9. Privacy and safety: what anyone can and cannot see

| Who | Can see | Cannot see |
|---|---|---|
| Anyone nearby with a radio | That MRBEAN phones exist; record IDs and envelope metadata (hashed label, fingerprint, sequence, sizes); SOS existence and ACTIVE/CLOSED state; cluster scores (which hint at battery level) | Locations, battery readings, help text |
| A relay phone | The same, plus it stores the encrypted copies | Contents |
| Direct neighbour of an SOS | A notification that a nearby phone needs help | The help text or location |
| Verified rescuer | Everything, one item at a time with a fresh proof | — |
| Server | Uploaded encrypted envelopes; only the lab "HQ summary" (laptop-only) decrypts | — |

There is **no link-level encryption**: the radio traffic itself is signed but readable. Contents are protected because they are encrypted end to end.

## 10. How it was tested

| Kind | What | Result |
|---|---|---|
| Host (JVM) tests | 149 tests: real SQLite, real cryptography, fake radios and clocks | 148 pass, 1 skipped by design (the report generator) |
| Android instrumentation | 4 tests on a phone (lifecycle, native SQLite, Keystore) | Passed earlier |
| Phones | You reported Phases 0–8 working on Nothing 3a Lite and Redmi Note 12 Pro | Owner-reported |
| Phones, Phases 9–11 | Steps in the phase guides and [final-demo-guide.md](final-demo-guide.md) | **NOT RUN yet** |
| Simulation | 230 runs, 10 paired seeds, statistics with confidence intervals | See evaluation |
| Build checks | Lint, APK scan for leaked private keys, release build without lab files | Pass |

Per-phase step-by-step results are in `docs/checkpoints/phase-NN-results.md`.

## 11. What is NOT done, or done differently from the spec

Being honest about the gaps matters for the paper. Full list: [implemented_architecture.md §11](implemented_architecture.md#11-consolidated-deviations-partial-items-and-additions).

**Open decisions (yours to make):**
- **G1/I2:** the real key system. Today everything uses one TEST_ONLY lab key.
- **G3:** the store cap. The default of 15 is too small for large groups (the simulation shows SOS getting blocked with 30 survivors). The recommendation is 512.
- **G4:** reopening an SOS.
- **I3:** the real backend. Today it's a laptop lab server.

**Built differently or partially:**
- The rescuer's read order is SOS first, then by record ID, not "newest per person first" (the sync order *is* newest first).
- Only 4 settings come from XML config; the rest are constants in code.
- No battery-saving "constrained" scan mode.
- Phone signal strength isn't used for electing heads.
- The engine's API for a future real app is debug-style (strings and intents), not a typed API.
- No named "conflict pending" SOS state (conflicts appear in diagnostics).
- Room was replaced by plain SQLite, and JSON by a binary encoding (both deliberate, no functional impact).

**General limits:** the service runs only after the user starts it (no auto-start on boot); Android may show connection prompts; this is a prototype and not a deployed emergency service.

## 12. Where to go next for each topic

| Topic | Detailed doc |
|---|---|
| Exact formats, spec compliance | [implemented_architecture.md](implemented_architecture.md) |
| Storage and retention | [storage.md](storage.md) |
| Security and keys | [security.md](security.md) |
| BLE and checklist sync | [radio-sync.md](radio-sync.md) |
| SOS, Wi-Fi, clusters (Phases 6–8) | [sos-wifi-clusters.md](sos-wifi-clusters.md) |
| Automatic Wi-Fi + neighbour SOS (0.10) | [automatic-wifi-neighbor-sos.md](automatic-wifi-neighbor-sos.md) |
| Merkle / hybrid sync | [merkle-hybrid-sync.md](merkle-hybrid-sync.md) |
| Probes, upload, receipts | [delivery-gateway.md](delivery-gateway.md) |
| Five strategies | [cluster-strategies.md](cluster-strategies.md) |
| Debug app buttons | [debug-app.md](debug-app.md) |
| Troubleshooting | [debugging.md](debugging.md) |
| Running the full demo on phones (0.12, with the server) | [demo-guide.md](demo-guide.md) (0.11 offline-only version: [final-demo-guide.md](final-demo-guide.md)) |
| Every decision and why | [decisions.md](decisions.md) |
| Research results | [evaluation/evaluation.md](evaluation/evaluation.md) |

## 13. Glossary

| Term | Meaning |
|---|---|
| **Mesh** | Phones talking directly to each other, with no tower or router |
| **Store-carry-forward** | Keep a copy, physically carry it as you move, hand it on when you meet someone |
| **Record** | One unchangeable piece of data (an observation, an SOS, a closure) |
| **Source stream** | All records from one installation, numbered 1, 2, 3 … |
| **Envelope** | The signed outer wrapper of a record that relays can see; the contents inside are encrypted |
| **Durable ACK** | "I have committed this to my database and am keeping it." Sent only then |
| **Routine / IMPORTANT** | Normal 60 s observations / SOS-related records (never pruned, sent first) |
| **Grant** | A lab-issued credential that makes one specific phone a rescuer |
| **Fingerprint** | SHA-256 hash of a phone's public key, its identity on the mesh |
| **Handshake** | Both phones signing random numbers to prove they own their keys |
| **GATT** | The BLE way of exchanging data through "characteristics" |
| **Checklist sync** | Compare stores by sending the full list of record IDs |
| **Merkle tree** | A tree of hashes; matching top hashes mean matching stores, so only differing branches are explored |
| **Cluster / head** | A local group of neighbours / the elected coordinator of that group |
| **Heartbeat** | The 15 s "I'm here, this is who I think the head is" message |
| **Probe** | A check for real internet: the server must sign a random number |
| **Gateway** | Any phone currently uploading because it has verified internet |
| **Receipt** | The server's signed proof that it received a record |
| **TEST_ONLY** | Lab-grade security or keys, clearly marked as not for real deployment |
| **NORMAL / DEBUG** | Run profiles: same timers; DEBUG adds test buttons |
| **G1–G5, I1–I3** | Open/confirmed decisions and external inputs from the spec (see [decisions.md](decisions.md)) |
