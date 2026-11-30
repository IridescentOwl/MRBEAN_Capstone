# MRBEAN mesh engine — phased implementation and checking plan

Version: 1.0 · 2026-10-08
Required companion: `MRBEAN_Base_Architecture_Specification.md`
Purpose: reach a demonstrable offline rescue flow quickly, using small build-and-check phases instead of one large unverified implementation.

## 1. Instructions to Codex

Read the specification and existing repository instructions before editing. Work on **one phase at a time**. At every phase, provide executable deliverables, the phase's targeted checks, a simple guide, and an honest result record. Repair current-phase failures before starting the next phase.

A phase may use the test adapters explicitly permitted below. That proves the tested contract only; it does not prove later real hardware/backend features. Do not use a fake radio to pass a real-radio gate or a shared secret present on survivor devices to pass the privacy gate.

Consequential decisions G1–G5 are referenced from the specification. Complete independent work before requesting a dependent decision; keep the blocked feature explicit. Recommendations are not confirmed choices. No source-code implementation is supplied by these two documents.

### Required checkpoint files for every phase

Create `docs/checkpoints/phase-XX-guide.md` and `docs/checkpoints/phase-XX-results.md` in the implementation repository. A guide must be brief, in simple English (short Hinglish clarification is welcome), and specific to the actual implementation.

Each guide contains:

1. **What was built:** 3–5 bullets, no unexplained jargon.
2. **How it works:** a short explanation/example connecting the components; explain any technical term used.
3. **What you need:** exact phone count, permissions, cable/network state, app/build name and test profile. Include how to install/open the debug harness.
4. **How to test:** numbered actions; each has a visible expected result, approximate wait and where to look. Include how to turn on Bluetooth/Wi-Fi while mobile data/internet stays off.
5. **What passes:** precise outcome/count/state; avoid “seems fine.”
6. **If it fails:** common cause, safe troubleshooting steps and how to export the relevant log. Never tell the user to delete data as the first repair step for a persistence test.
7. **What remains:** mocks, simulated data, blocked decisions, omitted devices/features.

Results include test ID, setup/device/OS, profile, expected and observed outcomes, PASS/FAIL/NOT RUN, evidence/log path and defects. Leave user observations blank until supplied; never invent a manual PASS. Automated and manual results are recorded separately.

### Phase gate

- `IMPLEMENTING`: still being built.
- `READY_FOR_USER_CHECK`: required automated checks passed; guide and debug build ready; manual checks remain.
- `PASS`: required checks really passed with evidence, including the user's hardware checks where required.
- `FAIL`: a required outcome failed; fix this phase.
- `BLOCKED`: missing hardware, input or consequential decision; explain exactly what is missing.

Only **PASS permits the next dependent phase**. A timeout/no response is not a pass. User says a test failed → diagnose/reproduce, repair, update guide, rerun affected checks. Do not rebuild already-passing unrelated work. Waiting at these gates is explicitly requested by the user to verify functionality, not a general approval policy.

## 2. Phase overview

| Phase | Build/checkpoint | Useful outcome | Main testing surface |
|---|---|---|---|
| 0 | Repository and harness setup | Reproducible build and visible engine controls | Build + one phone/emulator |
| 1 | Records, ordering, storage and caps | Durable, correctly ordered local data | Deterministic tests + harness |
| 2 | Encrypted payloads and rescuer authorization | Relays cannot read contents; authorized rescuer can | Tests + separate survivor/rescuer installs |
| 3 | Native lifecycle, battery and cached location | Real local source produces records | One real phone |
| 4 | Real BLE discovery/handshake/frames | Two phones exchange application data offline | Two real phones |
| 5 | Checklist sync and periodic diffusion | Encrypted records move and resume correctly | Two phones; third for sequential relay |
| 6 | Rescuer collection and SOS closure | First end-to-end rescue milestone | Survivor + relay + rescuer |
| 7 | Wi-Fi Direct and cross-contact bridging | Second transport works without changing record identity | Two/three real phones |
| 8 | Clustering and coordinator baseline | Groups coordinate without owning data exclusively | Simulation + phone contacts |
| 9 | Merkle/hybrid reconciliation | Both selected sync paths work consistently | Deterministic tests + two phones |
| 10 | Gateway/probe/delivery adapter | Optional internet work handles outages/retries | Fake/local server + phones when available |
| 11 | Five strategies and final demo package | Honest comparison and repeatable demonstration | Small repeatable scenarios + demo |

The earliest meaningful offline demonstration is **Phase 6**. Full planned scope still includes Phases 7–11. A few-day deadline should favor completing each working vertical slice; exact calendar estimates require the actual repository and devices.

## 3. Phase details

### Phase 0 — inspect the project and make it runnable

**Build:** inspect existing modules/language/toolchain; choose native module/harness layout; define engine start/stop/status interface; add NORMAL/DEBUG profile indicator and capability display. Inventory supplied phones/OS and external frontend/issuer/backend interfaces. Record unresolved G1–G5 rather than deciding silently.

**Automated check:** existing relevant build checks; debug APK assembles; basic engine lifecycle test.

**User check:** install the actual APK using instructions Codex writes; open it; see current profile/capabilities; Start changes engine status to running; Stop returns to stopped; reopen without crash. The guide includes exact commands or Android Studio clicks for this repository.

**PASS:** reproducible build, correct start/stop and usable diagnostics. **If failed:** fix setup before adding radio features. Missing phones can allow emulator setup checks but real-phone support remains NOT RUN.

### Phase 1 — source records, ordering and persistent storage

**Build:** record/envelope models, counters/generations, repository transactions, latest-ten merge, configurable global cap and protected records. Synthetic data is allowed here, visibly labelled. Provide debug actions: generate N records, view metadata/counts, inject duplicates/out-of-order records, set small test cap and simulate storage failure. Private real payload handling is Phase 2.

**Automated checks:** normal restart preserves counter; sequences 1–12 retain 3–12; duplicate insert does not increase count; 101/103 inventory does not hide missing 102; clock changes do not reverse sequence order; conflicting same-ID content is rejected/flagged; caps never produce false durable ACK; routine pruning preserves important test records.

**User check:** generate 12 synthetic records for one source; see 10 retained; restart the app and verify count/counter; use a small DEBUG cap with several sources, inspect eviction of older routines and visible rejection if only protected records fill it.

**PASS:** counts/order/persistence agree with expected results. Numerical final cap is G3; the guide states its test value rather than inventing deployment capacity.

### Phase 2 — security and persistent rescuer authorization

**Dependency:** resolve G1 before claiming final decryption. For independent testing, an isolated laboratory authority/recipient profile is allowed and explicitly TEST_ONLY.

**Build:** source signing keys; payload encryption; verifiable envelopes; pinned issuer verification; nonce proof; device-bound non-expiring rescuer authorization; authorized read API. Add backup/restoration rules consistent with deletion clearing access. Test provisioning may import a lab credential; it is not implemented real online sign-in.

**Automated checks:** changed ciphertext/signature rejected; relays keep ciphertext only; unverified caller and role-flag spoof fail private-read checks; copied credential without its device key fails proof; valid credential/key decrypts permitted records; logs/export omit plaintext. No date-based credential expiry is applied.

**User check:** on survivor install, attempt to read another source's test location → denied; on properly provisioned rescuer install → readable. Restart/reboot rescuer → access remains; on a disposable test install clear app data → access gone. Verify the relay has no rescuer decryption private key.

**PASS:** positive and negative privacy checks pass. **BLOCKED:** if G1/issuer contract is missing, record a fixture-only result and do not claim final security integration. Never put a rescuer private key into every phone merely to make the demo pass.

### Phase 3 — real Android lifecycle and mostly cached location

**Build:** appropriate service/notification/permissions; battery sampler; location adapter with cached approximate fix, separate fix age, bounded refresh; 60-second normal observation timer and encrypted persistence. Degraded states for location/radio denied; no fabricated coordinates. Debug guide explains location permission and app settings.

**Automated checks:** injected clock samples at configured intervals; unavailable/stale locations preserved honestly; missed ticks skipped; stop cancels tasks.

**User check:** with mobile data off, start engine and wait through at least two NORMAL observation intervals; record count increases. Reusing a fix preserves its original age. Deny/disable location → explicit unavailable/cached state, no zero-coordinate invention. Minimize/lock for a short run, reopen and check actual records/service status. Verify own-source data can be inspected without exposing relay contents.

**PASS:** source sampling/persistence works on the tested phone and no freshness is fabricated. If Android stops execution, record/fix the actual lifecycle issue; don't label it universal support.

### Phase 4 — real BLE application connection

**Build:** GATT client/server roles; service discovery; version/capability negotiation; two-way handshake; nonce/proof; bounded frame fragmentation, timeout and simultaneous-initiator handling. Diagnostic states distinguish discovered from confirmed.

**Automated checks:** fragmented/truncated/oversized frames, bad versions, handshake timeout and deterministic duplicate-session handling.

**User check:** two phones with mobile data off and Bluetooth on; grant required permissions; start both; see confirmed peers only after two-way exchange. Send a test envelope and compare IDs/hash, not plaintext. Switch Bluetooth off on one phone → connection becomes stale/disconnected; switch back on → rediscovery/reconnection works. No pairing prompt is silently assumed absent; document actual device behavior.

**PASS:** real offline application exchange and clean disconnection/recovery. Fake-transport tests cannot pass this phase. Phone GATT server limitations are an explicit blocker/fallback investigation.

### Phase 5 — checklist synchronization and timed diffusion

**Build:** exact paged inventory comparison, missing-record request/batches, transactional durable ACK, resume, one bulk session at a time, peer rotation. Routine scheduler chooses a fresh independent 120–180-second delay; new urgent data/verified rescuer gets an immediate eligible trigger. Add manual DEBUG sync for diagnosis, clearly separate from timed behavior.

**Automated checks:** duplicate/reordered/gapped records; asymmetric stores; snapshot mutation; interrupted page/batch; ACK loss; no peer; randomized bounds; no overlapping sessions/catch-up burst.

**User check:** A has records absent on B. Wait for a NORMAL routine cycle (allow connection/session overhead); B obtains the missing encrypted records without a manual button. Interrupt transfer, reconnect and verify committed records remain and remaining records arrive without duplicates. With C available, disconnect A after A→B and then demonstrate B→C with A absent. No end-to-end live path is required.

**PASS:** timer-driven real diffusion and resume demonstrated. If only two phones exist, three-phone carry remains BLOCKED/NOT RUN; don't substitute a diagram as hardware evidence.

### Phase 6 — rescuer collection and SOS closure

**Build:** real SOS creation path; protected-event transfer priority; authorized progressive rescuer queries; verified encounter trigger; authorized origin/rescuer closure; closure evidence propagation. G4 defines disputed/reopen behavior; use new event ID for a fresh request unless selected policy says otherwise. External map/UI is not built.

**Automated checks:** upload doesn't close event; unrelated survivor closure rejected; origin closure accepted; verified rescuer closure accepted; duplicate closure safe; old active copies don't override retained closure proof; authorization checked in engine; conflicting facts kept visible.

**User check:** A creates SOS and location → B receives encrypted replicas → A disconnects → rescuer R connects to B without internet and reads data quickly without waiting for the routine cycle or leader. B cannot read it. Test origin closure and rescuer closure on separate fresh events, then sync and verify closed status on R. Attempt unauthorized closure and confirm rejection. Restart R and verify authorization persists.

**PASS:** this is the minimum meaningful **offline rescue-flow milestone**. Capture the test guide/results and a short demo now. Do not call it full mesh scope until later phases pass.

### Phase 7 — Wi-Fi Direct and cross-contact bridging

**Build:** Wi-Fi Direct group/socket adapter; capability fallback; discovery/connection windows; same framing/record IDs/ACKs as BLE; clean cancellation/group teardown. Demonstrate independent sequential contacts before attempting simultaneous groups.

**User check:** two phones transfer the same kind of encrypted record via Wi-Fi Direct with internet off; changing transport does not duplicate records. Use three phones where possible: A→B on one contact, disconnect, then B→C on another. If BLE bridging is available, verify one BLE/Wi-Fi mixed path. Document manual system prompts/group setup steps actually required.

**Automated checks:** adapter timeout/cancel, partial socket frame, transport switch/resume.

**PASS:** real Wi-Fi adapter plus stated bridge scenario. Wi-Fi radio failure may leave BLE usable, but that is partial completion, not a passed Wi-Fi phase. No assumption of universal multiple-group membership.

### Phase 8 — cluster organization and coordinator baseline

**Dependency:** G2 head/coordinator coupling must be selected before final wiring.

**Build:** strategy interface and custom local baseline; explicit affiliation/head states; either-radio membership; bridge-without-forced-merge; deterministic ties, signal-unavailable battery fallback; documented join/leave/split behavior. Heartbeat/control channel must actually support its cadence or explicitly negotiate wake behavior. Gateways do not own/lock data.

**Checks:** identical local inputs yield documented actions; two partitions keep functioning; old head return follows selected generation policy; Wi-Fi-only neighbor is not excluded; loss of leader doesn't stop data collection/diffusion/rescuer read. Use small simulated topologies and a real-phone contact run, not a large robustness matrix.

**User check:** see roles/membership in debug harness; disconnect current head/coordinator; remaining reachable nodes continue exchanging and serving data. Reconnect and see documented convergence/recovery rather than silent role confusion.

**PASS:** baseline grouping/coordination works and cannot block the rescue milestone. Five-strategy completion is Phase 11; do not claim it here.

### Phase 9 — Merkle and hybrid comparison

**Build:** deterministic shared partition tree, canonical leaf/hash scheme, snapshot traversal, exact leaf diff and session-mode negotiation. Configurable inventory-byte crossover and checklist fallback. Same transfer/persistence layer as Phase 5.

**Automated checks:** equal datasets inserted in different orders → equal root; different key sets → correct missing IDs; gaps/changed content detected; new data during traversal deferred/repairable; incompatible tree version falls back appropriately; bad signature rejected. Both directions reconcile without interpreting peer omissions as deletions.

**User check:** use DEBUG synthetic load/threshold to force checklist on a small store and Merkle on a larger one; see actual selected mode and resulting equal retained set/hash. Remove a link midway, reconnect and verify durable progress/reconciliation. No claimed optimal crossover from this small demo.

**PASS:** both real protocol paths exercised, equal logical sets agree and failures recover. A class named Merkle with no negotiated exchange is insufficient.

### Phase 10 — optional internet path, probes and durable delivery

**Build:** ten-failure episode counter, fixed coordinator probes, heartbeat/progress recovery, follower gateway status, durable queue, per-item idempotent acceptance and receipt propagation. Preserve G5's current policy unless changed. Test server/adapter clearly labelled; implement no production backend deployment.

**Automated checks:** failed count persists; signal appearance doesn't reset it; agreed successful response does; auth/service outcomes classified; ten failures do not stop offline rescue; no accepted coordinator means follower cannot pause forever. Server stores item but response is lost → retry same ID, one logical stored item, stable receipt. Partial batch acceptance doesn't clear rejected items. Backend acceptance does not close SOS.

**User check:** run controlled endpoint using exact guide; a follower gets external service access, uploads without head reelection, returns receipt to replicas. Turn external service/network off → local mesh continues; restore it → pending delivery resumes. With no live endpoint, fixture checks can pass adapter logic but real delivery remains explicitly NOT RUN.

**PASS:** implemented contract tested with declared endpoint/adapter and receipts; failure doesn't break offline collection. Do not equate a local test server with the deployed MRBEAN service.

### Phase 11 — five strategy adapters and final proof-of-concept package

**Build:** finish G-DMAC, MOBIC, passive and HEED-inspired adapters alongside custom baseline; record exact adaptations. Run small repeatable common workloads with identical record generation, discovery, sync and retention policies. Package debug APK, build steps, configuration, architecture summary, completed-phase list and final demo guide.

**Checks:** every implemented adapter has meaningful membership/head behavior under its stated inputs; same controlled static/join/leave/partition scenario runs for all five. Record role churn/control work and useful delivery as available. Small simulations support functional comparison, not phone battery claims or a universal winner.

**User demo:** provision lab rescuer before disconnecting internet; generate synthetic labelled survivor SOS/location; relay via B; disconnect origin; collect on R; close event; restart and verify persisted state/access. Show actual timers/profile and optional Wi-Fi/Merkle/gateway features only when passed. Include one normal-profile timing run; accelerated demo doesn't replace it.

**PASS:** prior gates and the actual supported demonstration are documented; sources/adaptations and unfinished work are explicit. Final handoff states what is implemented, fixture-only, tested on phones, and not tested. No invented success percentages, phone count or measurements.

## 4. Deadline handling

- Prioritize Phases 0–6 as the offline vertical slice. Save a working APK/demo after Phase 6 before extending it.
- Continue Phases 7–10 in order; freeze working checkpoints with version-control commits when a repository is available. Keep algorithms modular from Phase 8 so Phase 11 doesn't require rewriting transport/storage.
- If the deadline arrives early, deliver the last passing milestone and an exact remaining-feature list. This is an explicit partial deliverable, not a claim that required later scope became optional.
- Use synthetic records, accelerated DEBUG timers and a local endpoint to make checks practical; clearly distinguish them from real sensors, NORMAL timing and external service tests.
- Do not spend deadline time on a full frontend, production map/dispatch service, broad vendor certification or micro-optimizing crossover values. Do not skip privacy, durable data, SOS authorization or real-radio checks merely to show more features.

## 5. Copyable continuation instruction

> Read MRBEAN_Base_Architecture_Specification.md and MRBEAN_Phased_Implementation_Plan.md, then inspect the repository instructions. Start with the first phase without a recorded PASS. Implement only that phase, run the targeted checks, and write its guide/results files. Explain what was built and give simple exact manual test steps. Stop at READY_FOR_USER_CHECK when human/device evidence is needed. Repair failures before advancing; do not treat mocks, missing responses or unselected policy recommendations as passed final behavior.
