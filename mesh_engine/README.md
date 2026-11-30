# MRBEAN native Android mesh engine

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](docs/engine-api.md), [decisions.md](docs/decisions.md) ("SOS without open/close or text").

**Start here for 0.12 (current, 2026-10-25):** [**demo guide** (one-page run sheet)](docs/demo-guide.md) · [detailed demo guide (explanations, mentor Q&A)](docs/demo-guide-detailed.md) · [Phase 12 phone check](docs/checkpoints/phase-12-guide.md) · [system architecture (engine + app + server)](docs/system-architecture.md) · [what the server stores](docs/server-data-model.md) · [app API `MeshApi`](docs/engine-api.md) · [integration plan](docs/integration-plan.md) · [copying into the main repo](docs/repository-transfer.md) · [decisions](docs/decisions.md). Current app version: **0.12.0-online-backend-lab** (online backend, automatic upload, rescuer login with offline key, SOS without open/close).

Earlier versions: native Java library (`engine`) plus minimal debug harness (`org.mrbean.harness`). Release **0.11.0-merkle-delivery-strategies-lab** implements all planned Phases 0–11: offline encrypted collection, BLE/Wi-Fi Direct store-carry-forward, SOS with authorized closure and rescuer collection, clusters, **Merkle/hybrid sync (9)**, **optional internet probes/gateway/receipts with a laptop lab server (10)** and **five cluster strategies plus a simulation evaluation and final demo guide (11)**. Phases 9–11 are host-tested and READY_FOR_USER_CHECK on phones. G1/I2 (real keys/issuer), G3 (final storage cap), G4 (SOS reopen/concurrency) and I3 (real MRBEAN backend) remain OPEN; all security is TEST_ONLY lab.

**Reference for 0.11 (engine phases 0–11):** [engine walkthrough (plain-language, all phases)](docs/engine_walkthrough.md) · [implemented architecture (audit reference)](docs/implemented_architecture.md) · [0.11 demo guide (superseded by the 0.12 demo guide)](docs/final-demo-guide.md) · [evaluation results](docs/evaluation/evaluation.md) · [decisions](docs/decisions.md) · phase guides [9](docs/checkpoints/phase-09-guide.md), [10](docs/checkpoints/phase-10-guide.md), [11](docs/checkpoints/phase-11-guide.md) · contracts: [Merkle/hybrid](docs/merkle-hybrid-sync.md), [delivery/gateway](docs/delivery-gateway.md), [cluster strategies](docs/cluster-strategies.md).

**Integration (2026-10-24):** [system architecture (engine + app + server)](docs/system-architecture.md) · [integration plan and devil's-advocate review](docs/integration-plan.md) · [app API `MeshApi`](docs/engine-api.md).

Start with [the complete debug-app guide](docs/debug-app.md): every button/field, profiles, permissions, timing, selection, exports, outcomes and privacy boundaries. [Debugging](docs/debugging.md) has install/test/log commands and error troubleshooting. Technical documentation: [architecture](docs/architecture.md), [storage](docs/storage.md), [security](docs/security.md), [radio/sync](docs/radio-sync.md), [compatibility](docs/compatibility.md), [decisions](docs/decisions.md). Each phase has guide/results files in `docs/checkpoints`. Latest update: [automatic Wi-Fi, head convergence and direct-neighbor SOS](docs/automatic-wifi-neighbor-sos.md), with simple SOS explanation and phone checks.

## Build and host checks

PowerShell in `F:\projects\capstone\mrbean\mesh_engine`:

```powershell
. .\scripts\env.ps1
.\scripts\build.ps1
.\gradlew.bat --no-daemon :engine:assembleDebug
python scripts\verify-apk.py
```

The script runs host tests, builds debug app/test APK and lint, preserving the lab authority and generating only public debug trust assets. APK: `artifacts/mrbean-foundations-debug.apk` (the filename is retained for existing install instructions). Library: `engine/build/outputs/aar/engine-debug.aar`. Private authority/grant files remain under ignored `.tooling`; never ship them to survivor devices or commit them. Release compiles without lab assets and is a static check, not a production rescue application.

Pinned JDK17, Gradle8.11.1 with wrapper SHA-256 pin, AGP8.9.2, compile/targetSDK35, minSDK23, Java8 source. Native Android SQLite and Keystore; JDBC only in host tests. Device baseline is Android6+, not universal compatibility. Tools/caches/config are project-local; `env.ps1` modifies only the current shell.

Fresh setup: install/extract JDK17 into `.tooling`, Android command-line tools into `.tooling/sdk/cmdline-tools/latest`, source env, accept SDK licenses using sdkmanager, install platform-tools/platforms;android-35/build-tools;35.0.0, and write ignored local.properties sdk.dir to that SDK. Initial host Schannel download problems required the checksum-verified Python fallback `scripts/install-sdk.py`; Python is also used for optional APK inspection, not the app. See docs/evidence/phase-00-sdk-packages.txt for exact initial downloads. Emulator37.3.3/API35 is installed locally, but this host's missing hypervisor/failed forced-TCG boot remains an environment limitation. Use physical phones for sensing/radio checks.

## Phone tests

```powershell
adb devices -l
adb -d install -r artifacts\mrbean-foundations-debug.apk
adb -d shell am start -n org.mrbean.harness/.MainActivity
.\gradlew.bat --no-daemon :harness:connectedDebugAndroidTest
```

Accept the phone's USB debugging prompt; use `-s SERIAL` for multiple phones. Four original instrumentation tests passed in the user's earlier run on report device `A001T - 16`; preserved under docs/evidence/foundation-phone-results. Those tests cover lifecycle, native SQLite and Keystore, not new service/BLE/sync. User reports sampling and phone connections working on Nothing3a Lite (Android16) and Redmi Note12 Pro (LineageOS Android15). Transfer, routine diffusion and negative privacy checks were not separately confirmed. Next run combined Phase06 SOS/closure, Phase07 Wi-Fi/mixed bridge and Phase08 head-loss guides. These gates remain READY_FOR_USER_CHECK, not hardware PASS.

Latest host test counts/artifact hashes are in docs/evidence/automatic-neighbor-summary.json; Phase05’s65-test snapshot is historical. They include real disk SQLite/encrypted-protocol integration and deterministic sampling/framing/handshake/sync/scheduler failure checks. Lint/API/package evidence is separate from actual hardware behavior.

## Native execution and privacy

Start engine/Stop engine retain the original lifecycle smoke controls. **Start native sampling service** owns real collection, BLE and diffusion with an ongoing Stop notification. Start while visible after requesting permissions; stop service and lifecycle before profile changes. Process restart is STOPPED/DEBUG and requires explicit restart. No boot receiver or indefinite execution guarantee.

Both profiles use real observations every60 s and fresh independently random diffusion delays120–180 s. Location is cache-first with original age/accuracy or explicit unavailability; bounded network refresh300 s/10 s, no fabricated coordinates. Unsigned Phase1 fixtures are in their own SQLite store. REAL observations and encrypted synthetic lab fixtures share the single encrypted repository owner and TEST_ONLY lab recipient policy. Private reads enforce own-source or device-bound rescuer authorization in the engine. Exports/logs contain metadata only. Do not share private-read screens or grants in bug reports.

BLE uses real GATT client/server, signed two-way fresh challenges, session-bound message signatures, bounded fragmentation and duplicate-link selection. Checklist uses exact frozen pages, validated transactional ACK, partial-progress repair and one bulk session. Real Wi-Fi Direct, protected SOS closure and the custom cluster baseline are now wired in; see [Phases6–8 contracts](docs/sos-wifi-clusters.md). G2 couples head/future probe coordinator. Wi-Fi service discovery/selection/retry is automatic; isolated heads now join after late contact. Direct authenticated neighbors receive public SOS status notifications/inbox while private help/location stay encrypted. Phases 9–11 are now implemented (see the 0.11 section below).

## Laboratory provisioning

`scripts/lab-authority.ps1 -Mode initialize` preserves/creates desktop keys and debug public assets. Export intended R's public proof key, then use `-Mode issue -DevicePublicKey PATH -OutputGrant PATH`; import only on that intended lab device. Full commands and cross-install denial/persistence checks are in the Phase02 guide. A grant contains a lab recipient private key; public encounter announcements do not. No date-based credential expiry, role toggle or real online enrollment exists. Stop/start native service after grant changes to refresh encounter announcements.

## Version control

Original Phases0–2 baseline was committed by the user as `5823aab`. The current environment cannot write `.git/index.lock` despite filesystem grants, so this batch could not be committed. User commit b88fd13 contains Phases3–5; Phase6–8 changes remain uncommitted. Source/docs/evidence remain in this working tree for review and a local commit. Generated/private/tooling files remain ignored. Preserve phone evidence and commit results after checks; never mark a real-radio gate PASS from host fixtures.

## 0.11 additions (Phases 9–11)

- **Merkle/hybrid sync:** negotiated per session; SOS first; `metrics/sync.csv` on phones. DEBUG controls for crossover, store cap and synthetic load.
- **Optional internet:** start the TEST_ONLY lab server with `.\scripts\lab-ingest.ps1 -Port 8080 -Decrypt`; save `http://LAPTOP-IP:8080/mrbean` on phones (DEBUG). Head probes every 60 s; followers stop after 10 failures only while covered; gateways upload and receipts spread phone-to-phone. Smoke evidence: `docs/evidence/phase-10-lab-ingest-smoke.txt`.
- **Strategies:** Custom, G-DMAC, MOBIC, Passive clustering, HEED-inspired; select in the harness (same on every phone, restart service).
- **Evaluation:** `.\gradlew.bat --no-daemon :engine:testDebugUnitTest --tests org.mrbean.engine.sim.SimulationReportTest -Pmrbean.sim.out=F:/projects/capstone/mrbean/mesh_engine/docs/evaluation -Pmrbean.sim.threads=6 --rerun` regenerates the raw data, then `python scripts\evaluation-stats.py` and `python scripts\evaluation-charts.py` produce tables and figures. Paper-style report: [docs/evaluation/evaluation.md](docs/evaluation/evaluation.md).
- `scripts/lab-authority.ps1 initialize` now also creates the lab ingest receipt key (`ingest-public.der` debug asset); existing issuer/recipient keys are preserved. Rebuild the APK after initializing.
- Engine fix found while building the simulator: sync snapshot ranking was O(n²) with repeated SHA-256 work per record pair; now O(n log n) with each hash computed once (same ordering).
