# MRBEAN handoff: start here

Last updated 2026-12-03. For a new chat or another AI assistant. Read this, then
[validation-report.md](validation-report.md), then [roadmap.md](roadmap.md).

## Where things stand

- **Stage 1 (verify engine, backend, and the two together): done.** Bug B1 (stop crashed the app) is fixed and retested;
  verdict is now GO.
- **Stage 2 onward: planned only. Not started. Needs the owner's explicit approval.**
- Committed locally on branch `stage1-validation` (not pushed, not merged into `main`): the B1 fix, its test, and
  `docs/stage1/`. Do not push to a public repository while hole B2 is open.
- Left uncommitted on purpose: `docs/remaining-work-requirements.md`, `docs/frontend-integration-requirements.md`.
- The harness on the owner's phone was updated to the fixed build on 2026-12-03 (`install -r`, data unchanged).
- Baseline commit: `862b2ad`.

- Two-phone BLE sync is DEVICE VERIFIED. Both phones now run the fixed build (Nothing updated 2026-12-03;
  service not restarted since, stop not retested on it).
- Panel demo: [panel-demo-guide.md](panel-demo-guide.md). Proof script: `harness/compare-phones.py`.

## Next actions, in order (each needs approval)

1. Merge `stage1-validation` into `main` when satisfied.
2. Decide D1–D4 in the roadmap, especially how server calls are made and how to fix B2 (device claim).
3. Rebuild `online-backend/engine-lib` (B5), rerun backend tests.
4. Remaining radio tests: Wi-Fi Direct, interrupted transfer, three-phone relay.
5. Begin Stage 2.

## Owner's standing rules

- Do not change working code without a concrete issue; no change to mesh protocol or encrypted record format.
- No extra backend or BFF; no plaintext records; no unnecessary dependencies.
- Source code is the truth; the research paper is background.
- Never report a test as passed without running it or citing existing evidence.
- No Cloudflare deployment or paid resources without authorization.
- No secrets, keys or real survivor data in logs or reports.
- Flutter (`Frontend/`) stays untouched until Stage 2 is approved.

## Layout and environment (Windows)

| Path | What |
|---|---|
| `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone` | the repository |
| `F:\projects\capstone\mrbean\mesh_engine` | older engine checkout holding `.tooling` (JDK 17, SDK, Gradle cache, lab keys) |
| `F:\programs\mongodb\7.0.14\bin\mongod.exe` | MongoDB (real data in `F:\programs\mongodb\data`; do not touch) |
| `online-backend\.env` | real local settings; secrets, do not print |
| `F:\projects\capstone\mrbean\_stage1_verify` | throwaway clone, test runner, logs, phone DB backup |

Java is not on `PATH`. The repo's own `mesh_engine` has no `.tooling`, so `scripts\env.ps1` fails there; use
`harness/env-engine.ps1`. C: has little free space.

## How to rerun

Scripts are copied in [harness/](harness/); their working copies run from `_stage1_verify` and expect that layout
(`repo` clone, `env-engine.ps1`, `it\`). To rebuild it: clone the repo to `_stage1_verify\repo`, write
`mesh_engine\local.properties` with `sdk.dir`, copy `env-engine.ps1` up one level and the rest into `it\`, run the
engine Gradle command in report section 4, then `it\run.ps1`.

`it\device.ps1` also needs, in the clone only: harness `applicationId` changed to `org.mrbean.stage1`, the run's three
public keys in `harness\src\debug\assets\lab`, and `Stage1DeviceTest.java` in `harness\src\androidTest\java\org\mrbean\harness`.

**Phone safety:** never run `connectedDebugAndroidTest` on a phone with data (it uninstalls the app). Use
`adb install -r` and `adb shell am instrument`.

## Key numbers

Engine 153 pass, 1 skipped (after the fix). Client 7. Backend 30. Integration 59 checks. Phone instrumented 7. Phone upload and
recovery worked; service stop crashed 3 of 3 before the fix and was clean 3 of 3 after.

## Evidence

[evidence/](evidence/): build and test summaries, integration transcript (synthetic data only), phone status lines,
crash trace.
