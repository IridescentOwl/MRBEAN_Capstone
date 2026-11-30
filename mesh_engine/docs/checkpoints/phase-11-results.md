# Phase 11 results — five strategies, evaluation, final package

Gate: **READY_FOR_USER_CHECK** (adapters + simulation comparison done on host; phone strategy runs and final demo NOT RUN). Final counts/hashes: `docs/evidence/phase-11-summary.json`.

## Automated (host)

| ID | Check | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|
| P11-A1 | All five strategies: two static phones agree on one head; head loss → survivor re-elects | Agreement, recovery | As expected | PASS | `StrategyTest.everyStrategyConvergesTwoStaticPhonesToOneHeadAndRecoversFromHeadLoss` |
| P11-A2 | Wi-Fi-only neighbours eligible (all five) | Agreement over Wi-Fi Direct | As expected | PASS | `wifiOnlyNeighborsAreEligibleForEveryStrategy` |
| P11-A3 | Mixed strategies | No affiliation; STRATEGY_MISMATCH bridge | As expected | PASS | `differentStrategiesNeverAffiliateButStayBridgeContacts` |
| P11-A4 | v2 heartbeat compatibility | Read as custom | As expected | PASS | `legacyVersion2HeartbeatIsReadAsCustomBaseline` |
| P11-A5 | G-DMAC hysteresis h / hold | Small gain ignored, large gain followed after hold | As expected | PASS | `gdmacHysteresisIgnoresSmallWeightGainsButFollowsLargeOnesAfterHold` |
| P11-A6 | MOBIC least mobile + CCI | Less mobile heads; brief contact keeps both; >CCI resolves | As expected | PASS | `mobicLeastMobileWinsAndContentionIntervalAvoidsBriefReclustering` |
| P11-A7 | Passive first declaration | Late high-battery phone joins first head | As expected | PASS | `passiveFirstDeclarationWinsOverLaterBetterBattery` |
| P11-A8 | HEED probability doubling + least cost | 4 iterations at E=0.5; least-loaded head; triangle converges | As expected | PASS | `heedIteratesProbabilityDoublingAndJoinsLeastLoadedHead` |
| P11-A9 | Phase 8 controller tests on generalised controller | Pass | As expected | PASS | `ClusterTest` (8) |
| P11-A10 | Simulator deterministic; mesh ≥ direct-only baseline; heads exist; probes ≤ baseline | As stated | As expected | PASS | `SimulationSmokeTest` |
| P11-A10b | Model verification: link range/setup, Wi-Fi group rule, transfer formula, walker speed, relay attribution, fair baseline, metric bounds, common random numbers, MOBIC input | Hand-computed values | As expected (MOBIC test also fails when its defect is reintroduced) | PASS | `SimulatorVerificationTest` (10) |
| P11-A11 | Final evaluation: 230 runs, 10 paired seeds, sensitivity, strategies | Report generated, sources hashed | 35 min run; manifest hashes match sources | REPORTED | `docs/evaluation/evaluation.md`, `simulation-results.md`, raw CSVs, `run-manifest.json` |

## Manual — fill after [phase-11-guide.md](phase-11-guide.md) and [final-demo-guide.md](../final-demo-guide.md)

| ID | Setup/device/OS | Profile | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|---|
| P11-M1 strategy 0 on phones | | DEBUG | One agreed head, recovery | | NOT RUN | |
| P11-M2 strategy 1 G-DMAC | | DEBUG | same | | NOT RUN | |
| P11-M3 strategy 2 MOBIC | | DEBUG | same | | NOT RUN | |
| P11-M4 strategy 3 Passive | | DEBUG | same | | NOT RUN | |
| P11-M5 strategy 4 HEED-inspired | | DEBUG | same | | NOT RUN | |
| P11-M6 mismatch | | DEBUG | Bridge contacts, data still syncs | | NOT RUN | |
| P11-M7 final offline rescue demo A→B→R | | NORMAL + DEBUG buttons noted | Full story per demo guide | | NOT RUN | |
| P11-M8 untouched NORMAL timing run ≥10 min | | NORMAL | Automatic sessions at 120–180 s | | NOT RUN | |

## Package contents

APK `artifacts/mrbean-foundations-debug.apk` (0.11), AAR `engine/build/outputs/aar/engine-debug.aar`, build steps (README), configuration (`harness/src/main/res/xml/engine_*.xml` + DEBUG controls), architecture (`docs/architecture.md`), decisions (`docs/decisions.md`), all phase guides/results, final demo guide, evaluation report.

## Completed-phase list (honest status)

| Phase | Implementation | Host checks | Phone checks |
|---|---|---|---|
| 0–8 | Done (earlier batches) | PASS | User reports tested; individual result tables still list per-step NOT RUN where not recorded |
| 9 | Done | PASS | NOT RUN |
| 10 | Done (lab adapter); real endpoint blocked on I3 | PASS | NOT RUN |
| 11 | Done | PASS + simulation | NOT RUN |

## Final 0.11 verification (2026-10-12, host)

139 host tests: 138 passed, 0 failures/errors, 1 skipped by design (`SimulationReportTest` runs only with `-Pmrbean.sim.out`; it was run separately and produced `docs/evaluation/`). `scripts/build.ps1` (tests, debug APK, test APK, debug lint) and `:engine:assembleDebug :harness:assembleRelease` pass. Debug lint: 0 errors, 52 warnings (48 SetTextI18n static UI text, 2 GradleDependency, 1 InsecureBaseConfiguration + 1 UnusedAttribute for the debug-only lab cleartext config). `verify-apk.py`: no issuer/recipient/ingest private keys or JDBC in the APK. Release APK has no lab assets and no cleartext config. Hashes: `docs/evidence/phase-11-summary.json`; logs: `docs/evidence/phase-11-*.txt`. Phone checks: NOT RUN.
