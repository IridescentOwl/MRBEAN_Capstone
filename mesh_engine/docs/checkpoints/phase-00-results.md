# Phase 0 results

Gate: **READY_FOR_USER_CHECK** — the earlier four foundation phone tests now have preserved passing XML (A001T - 16, 2026-10-09). Manual restart/offline observations remain separate and pending. The original emulator environment failure below is historical and remains unresolved.

Setup: Windows 10 build 19044 x64; native Java library and Android harness, minimum API 23, compile/target API 35. Installed emulator: 37.3.3, API 35 AOSP x86_64 revision 2; never booted successfully. No phone is connected at the recorded checkpoint. Profiles: DEBUG and NORMAL. No record generation, sensors, persistence or radio behavior is claimed.

## Automated results

| ID | Setup/profile | Expected | Observed | Status | Evidence / defects |
|---|---|---|---|---|---|
| P0-A01 | JVM JDK 17.0.20.1 / DEBUG | Ordered, idempotent Start/Stop | Ordered requests and repeated transitions correct | PASS | `engine/build/test-results/testDebugUnitTest/TEST-org.mrbean.engine.MeshEngineTest.xml` |
| P0-A02 | JVM / DEBUG | Closed engine rejects restart; new engine STOPPED | Correct rejection and initial state | PASS | Same report |
| P0-A03 | JVM / NORMAL+DEBUG | Invalid config rejected, profile/capabilities retained | All six unit tests passed, zero failures/errors | PASS | Same report |
| P0-A04 | Android build | Debug APK assembles, lint passes | App/test APKs assembled; lint has zero errors; signature verifies | PASS | `docs/evidence/phase-00-build.txt`, `phase-00-apk-verification.txt`; lint warnings include pinned dependency updates and English-only debug text |
| P0-A05 | Phone A001T - 16 / both profiles | Actual buttons and profile guards work | Both lifecycle tests pass in user's foundation run | PASS | docs/evidence/foundation-phone-results |
| P0-A06 | API 35 emulator / DEBUG | App process restarts without crash | No booted device available | NOT RUN | `docs/evidence/phase-00-emulator-live.txt` |
| P0-E01 | Windows host / emulator | Emulator boots for on-device checks | Missing hypervisor; ordinary software mode rejected; forced TCG exits -36863 before ADB device appears | FAIL | `docs/evidence/phase-00-acceleration.txt`, `phase-00-emulator-live.txt`; environment blocker, no app execution |

## Manual results — user observations intentionally blank

| ID | Setup/profile | Expected | User observation | Status | Evidence / defects |
|---|---|---|---|---|---|
| P0-U01 | User emulator / DEBUG | STOPPED and honest capability/profile display | | NOT RUN | |
| P0-U02 | User emulator / both | Start/Stop and profile guards correct | | NOT RUN | |
| P0-U03 | User emulator / both | Home/reopen works; process restart STOPPED/DEBUG | | NOT RUN | |
| P0-U04 | User emulator / DEBUG | Offline lifecycle check works | | NOT RUN | |
| P0-U05 | Physical phone | Support evidence | | NOT RUN | Requested only after emulator fallback failed |

## Environment issues

- Initial shell download attempts failed with Windows Schannel TLS authentication errors. Python HTTPS download is the working alternative for Android tools/Gradle.
- No pre-existing repository, JDK, SDK or emulator was found at the inspected locations.
- Host: Windows 10 build 19044 x64. Local JDK 17.0.20.1, Gradle 8.11.1, SDK/build-tools 35, emulator 37.3.3, platform-tools 37.0.1. Package URLs/checksums are in `docs/evidence/phase-00-sdk-packages.txt`.
- `emulator -accel-check` found no installed hypervisor driver. Software mode was refused by the emulator; explicitly forced TCG still exited -36863 before ADB connectivity. No administrator/system configuration changes were made.
- Initial emulator preference-lock errors were fixed by explicitly setting ANDROID_EMULATOR_HOME to the project-local directory; this did not resolve the CPU/emulator startup blocker.

## Deliverables

- Debug app: `artifacts/mrbean-phase-00-debug.apk`, also in `harness/build/outputs/apk/debug/harness-debug.apk`.
- APK SHA-256: `9320164b6d0993de0d2807379bef375c5cf9cd310dee3778ea041534cca9a5ec`.
- Native library: `engine/build/outputs/aar/engine-debug.aar`.
- Instrumentation test APK: `harness/build/outputs/apk/androidTest/debug/harness-debug-androidTest.apk`.
- Guide: `docs/checkpoints/phase-00-guide.md`. Architecture/decisions: `docs/architecture.md`, `docs/decisions.md`.

Pending device evidence: connect one phone or provide a booted accelerated emulator, run the four current instrumentation tests, perform the user guide checks, and record actual evidence. Only observed device results can make this gate PASS.

Latest user instruction authorizes Phases 3–5 before final phone checks. The earlier four-test foundation report has now been found and preserved: lifecycle/profile, native SQLite restart/rollback and Keystore interoperability all pass on A001T - 16. This supplies automated device evidence only; blank manual observations remain NOT RUN. The later sampling/radio/sync path is not covered by that report.

The initial Phase 0 build had no storage/security implementation. The current combined APK includes Phases 1–2 under the user's later authorization. No manual pass or production device support is inferred. The Phase 0 APK/hash above remain historical evidence; use the current foundations APK for all pending checks.
