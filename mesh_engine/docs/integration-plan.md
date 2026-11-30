# Engine integration plan (backend + frontend hookup)

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

Date: 2026-10-24. Companion documents:
- [system-architecture.md](system-architecture.md): the decided end-to-end architecture.
- [engine-api.md](engine-api.md): the typed API for the app.
- [decisions.md](decisions.md): the "Integration batch" section.

## 1. Goal this plan serves

The paper's goal is to make rescue possible without infrastructure:
1. Every survivor phone records its own status and SOS, and the mesh engine spreads copies to every phone it meets.
2. A rescuer gets that data in either of two ways:
   - **Offline:** the rescuer meets any phone of a group, whether a member or the cluster head.
   - **Online:** any phone of the group reaches the internet and uploads to the server; the rescuer later reads the server.

Everything below is judged against that goal. A change goes in only if, without it, step 1 or step 2 breaks or gets much worse.

## 2. What the engine could already do (no change needed)

| Need | Already in the engine |
|---|---|
| Spread data phone to phone | BLE + Wi-Fi Direct, checklist/Merkle sync, 120–180 s rounds, SOS first |
| Rescuer collects offline from any phone | Device-bound grant, session proof, urgent sync on rescuer contact, per-item proof to decrypt |
| Upload automatically when online | `ProbeCoordinator` (signed health check, head probes, followers back off) + `DeliveryRunner` (8 × 8 batches, retries) |
| "Data arrived" signal | Signed per-record `Receipt`, stored and spread through the mesh |
| Data encrypted by default | Every record AES-256-GCM, key wrapped for its origin phone and the single recipient key |

## 3. Devil's advocate: what would stop the goal

Each hole is something that would make the goal fail in practice even though the parts above work.

| # | Hole | Why it hurts the goal | Verdict |
|---|---|---|---|
| H1 | Default store cap is **15 records in total** (G3 open) | A group of more than ~15 phones starts dropping other survivors' records. A rescuer who meets one phone does not get everyone. The evaluation showed cap 15 cut coverage to 48 % and blocked most SOS | **FIX** (E3): default 512 |
| H2 | In the normal build, `EXPORT_DEVICE_KEY`, `IMPORT_GRANT` and `SET_INGEST` are refused (`DEBUG_LAB_REQUIRED`) | A production app cannot link the phone to an account, cannot become a rescuer and cannot set the server address. Online delivery and offline rescue are both impossible outside the debug build | **FIX** (E1): typed `MeshApi` allowed in both profiles |
| H3 | Location refresh uses only the **network** provider ("no GPS force") | Network location needs Wi-Fi/cell databases, which are often unavailable in a blackout. Survivors would carry "location unavailable" or hours-old fixes: no heatmap, no way to find people | **FIX** (E4): bounded GPS refresh |
| H4 | The server hands the rescuer a grant containing the **shared recipient private key**. In the laptop demo this goes over plain HTTP | Anyone on the same Wi-Fi who captures that one response can decrypt every survivor's data | **FIX** (E2): the grant is sealed to the rescuer phone's own hardware-backed key |
| H5 | One shared recipient key; grants cannot be revoked | A lost rescuer phone exposes everything | ACCEPT (capstone; engine profile `TEST_ONLY_RSA_AES_V1`). Server logs every grant; key rotation procedure in system-architecture §6 |
| H6 | The upload token ships inside the app and can be extracted; anyone can make keys and upload junk | Floods or fakes the rescuer's view | MITIGATE on server: size/rate limits, and records from sources not linked to an account are flagged `UNLINKED` (kept, never hidden) |
| H7 | Phone clocks are wrong after long outages | Server could show old data as newest | MITIGATE on server: "latest" uses per-source sequence number, not the phone timestamp; also shows server receive time |
| H8 | Reinstall or new phone means a new key | Survivor's history splits | MITIGATE on server: an account may own several source keys |
| H9 | Service is user-started and stops on reboot or process kill; battery optimisation can throttle it | A phone that silently stops is a hole in the mesh | PARTIAL: the app restarts the service on every open, asks for the battery-optimisation exemption, and keeps the stop button. Boot auto-start is **deferred**: Android 14/15 forbids starting location foreground services from boot, so it needs device testing first |
| H10 | Name and medical info are not in mesh records | An offline rescuer sees location, battery and SOS text but not who it is | MITIGATE without engine change: the app pre-fills the SOS text (≤ 512 bytes, encrypted) with name, phone and key medical notes. A separate profile record is a later option |
| H11 | A rescuer must import the grant **before** going offline | A rescuer who never logged in cannot decrypt in the field | PROCEDURE: rescuer logs in during staging; the app shows "offline access ready" |
| H12 | The query snapshot is limited to 512 records and must finish within 120 s | A slow UI could time out | Design: the bridge reads all pages at once and holds the result in memory; 512 = new cap, so they match |
| H13 | Default Merkle crossover (4 096 B) gives staler data than checklist-only under heavy churn (evaluation §4.4) | Fresher data helps the rescuer | KEEP for now (paper §III describes it); **question for the owner** |
| H14 | Wi-Fi Direct may disturb the phone's normal Wi-Fi internet on some models | Gateway uploads could fail | RISK, untested on phones. Note in demo guide |
| H15 | Cleartext HTTP to a laptop | Token visible on the LAN | ACCEPT for demo: records stay encrypted, receipts and health replies are signed, grants are sealed (E2) |

## 4. Engine changes (E1–E8)

All changes are additive or default changes in Android-only or non-simulated code. The simulator sets its own store cap and does not use the service, sampler or API classes, so simulated results cannot change. Engine sources are hashed into `docs/evaluation/run-manifest.json`, so the evaluation is rerun afterwards to refresh the hashes, and the numbers are checked to be identical (step V3).

| ID | Change | Files | Why |
|---|---|---|---|
| E1 | Typed, profile-independent app API `MeshApi`: identity, server config, sealed grant import, rescuer status, structured rescuer read, SOS create/close, status JSON | new `MeshApi.java`; additive methods in `DebugSecurity.java` | H2, D8 |
| E2 | Sealed box `Crypto.sealTo` / `Crypto.openSealed` (RSA-OAEP wrap + AES-256-GCM, context-bound); grant import accepts a box sealed to the phone's origin key | `security/Crypto.java`, `DebugSecurity.java` | H4 |
| E3 | Default store cap 15 → 512 records, byte cap 128 KiB → 4 MiB (512 × 8 KiB) | `storage/RecordRepository.java` | H1 (G3 decided) |
| E4 | Location: also request the GPS provider every 300 s for at most 60 s, stopping at the first fix of ≤ 100 m accuracy | `sampling/AndroidSampler.java` | H3 |
| E5 | Structured rescuer page (`RescuerQuery.nextItems`) for the API; the old text form is kept for the debug app | `security/RescuerQuery.java` | E1 needs data, not text |
| E6 | `MeshApplication` base class implementing `NativeEngineService.Provider` | new `MeshApplication.java` | The Flutter app needs exactly one engine owner |
| E7 | Service helpers `stop(context)`, `sos(context, help)` and live status fields (role, head, members, peers) | `NativeEngineService.java` | E1 status, no intent strings in the app |
| E8 | Gradle task `engineCoreJar`: the pure-Java record/crypto/receipt classes as a jar for the Spring Boot server | `engine/build.gradle` | The server uses the engine's exact verification and encryption code instead of a copy |

Not changed on purpose:
- Transport.
- Sync and diffusion timing.
- Clusters and probing.
- Record format.
- Delivery wire contract.
- Receipts.
- Debug actions.

The debug harness keeps working unchanged.

## 5. Verification

- V1: new host unit tests:
  - sealed box round trip; wrong key, wrong context and tampering are rejected;
  - sealed grant imports;
  - default cap 512;
  - structured rescuer page;
  - JSON escaping.
- V2: full engine unit-test suite plus `assembleDebug` / `assembleRelease`.
- V3: evaluation rerun (`SimulationReportTest`, ~18–35 min). Expected: identical CSV numbers, new source hashes.
- V4 (needs phones, owner): GPS fix appears in observations outdoors with network location off; sealed grant import from the server; automatic upload with receipts. **Not marked PASS without phone evidence.**

### Results (2026-10-24)

| Step | Outcome |
|---|---|
| V1 | PASS. New tests: `SecurityTest.sealedGrantOpensOnlyOnItsPhoneForItsDeviceKey`, `SecurityTest.structuredRescuerPageCarriesSosEventAndPlaintext`, `RepositoryTest.defaultCapKeepsAFortyPhoneGroup`, `MeshApiTest.jsonEscapesQuotesControlsAndNull` |
| V2 | PASS. `:engine:testDebugUnitTest`: 153 tests, 0 failures, 1 skipped (the evaluation report, which runs only when asked). `:engine:engineCoreJar` → `engine/build/core/mrbean-engine-core.jar` (115 entries). `:harness:assembleDebug` and `:harness:assembleRelease` build. `scripts/verify-apk.py` PASS: debug APK carries public lab assets only, no private keys |
| V3 | PASS. 230-run evaluation rerun: every result column is identical; only `runtime_s` differs. Statistics and figures unchanged; manifest hashes refreshed (see evaluation.md §"Reproduction after the integration batch") |
| V4 | NOT RUN. Needs phones and the server |

## 6. After the engine: remaining work

**Update 2026-10-24:** steps 1–2 below are implemented and tested (25 server tests + 6 client tests, plus a live smoke test with the real lab keys); see the backend plan §8. Steps 3 (Flutter screens) and 4 (phone demo) remain for the owner.


See [online-backend/docs/backend-plan.md](../../Repo/MRBEAN_Capstone/online-backend/docs/backend-plan.md):
1. Server: auth, ingest contract, decrypt and project, rescuer API, sealed grant issuing.
2. Flutter Android bridge over `MeshApi` (MethodChannel `org.mrbean/engine`).
3. Flutter screens.
4. End-to-end demo.
