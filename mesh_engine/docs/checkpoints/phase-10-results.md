# Phase 10 results — probes, gateway, delivery

Gate: **READY_FOR_USER_CHECK** for the lab adapter (automated + real loopback server checks pass; phone checks NOT RUN). Real MRBEAN endpoint (I3): **NOT RUN / BLOCKED on input**. Final counts/hashes: `docs/evidence/phase-11-summary.json`.

## Automated (host)

| ID | Check | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|
| P10-A1 | Failure count persists over restart; network appearance no reset; success resets + new episode | As spec | As expected | PASS | `ProbeCoordinatorTest.failedCountPersistsAcrossRestartAndNetworkAppearanceDoesNotReset` |
| P10-A2 | Outcome classes | timeout / refused / unknown host / auth distinct; all count | As expected | PASS | `authAndServiceOutcomesAreClassifiedAndCountedAsFailedChecks` |
| P10-A3 | 60 s start-to-start, no overlap, no catch-up burst | As spec | As expected | PASS | `fixedStartToStartCadenceNoOverlapNoCatchUpBurst` |
| P10-A4 | Head keeps probing after ten failures | Due | As expected | PASS | `headKeepsProbingAfterTenFailures` |
| P10-A5 | Follower pauses only under fresh accepted current-head coverage; stale heartbeat/progress → staggered recovery | As spec | As expected | PASS | `followerPausesOnlyWhileFreshAcceptedHeadCoverageThenStaggersRecovery` |
| P10-A6 | Head without endpoint cannot accept responsibility; network hint allows one probe | As spec | As expected | PASS | `headWithoutEndpointCannotAcceptResponsibilityAndNetworkHintAllowsOneCoveredProbe` |
| P10-A7 | Coordination replay / malformed | Rejected | As expected | PASS | `coordinationReplayAndMalformedStatusRejected` |
| P10-A8 | Signed health only; captive portal; wrong key; auth; no network; refused port | SUCCESS only for real signed proof; classes distinct | As expected (captive-portal misclassification found and fixed) | PASS | `HttpDeliveryTest.probeAcceptsOnlySignedMrbeanHealthAndClassifiesFailures` |
| P10-A9 | Server stores, response lost | Ambiguous, still pending; retry same IDs; one stored item; identical receipt | As expected | PASS | `lostResponseRetriesSameIdsToOneStoredItemAndStableReceipt` |
| P10-A10 | Partial batch | Rejected item pending with attempt count, others receipted | As expected (same-cycle resend found and fixed) | PASS | `partialBatchAcceptanceKeepsRejectedItemPendingAndCountsAttempt` |
| P10-A11 | Forged receipt; auth rejection on upload | Never retires work; AUTH_REJECTED distinct | As expected | PASS | `forgedReceiptNeverRetiresWorkAndAuthRejectionIsDistinct` |
| P10-A12 | SOS uploaded first; acceptance does not close | ACTIVE after receipt | As expected | PASS | `sosUploadedFirstAndBackendAcceptanceDoesNotCloseIt` |
| P10-A13 | Stale gateway; receipt propagation | No upload when stale; replica retires via verified receipt without deleting | As expected | PASS | `staleGatewayStopsBeforeUploadAndReceiptsPropagateToReplicas` |
| P10-A14 | Real `LabIngestServer` + real adapter (loopback) | Probe SUCCESS; 3 accepted; retry stable receipts; SOS ACTIVE | As expected | PASS | `docs/evidence/phase-10-lab-ingest-smoke.txt` |
| P10-A15 | Ten failures never stop offline rescue | Structural: delivery has its own thread/owner; no sampling/sync/read path calls it | Code review | PASS (structural) | `AndroidDelivery`, `NativeEngineService` |
| P10-A16 | Probe savings with coordination | Fewer probes than 60/node-hour baseline | See evaluation | REPORTED | `docs/evaluation/simulation-results.md` |

## Manual (phones + laptop) — fill after [phase-10-guide.md](phase-10-guide.md)

| ID | Setup/device/OS | Profile | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|---|
| P10-M1 not configured | | DEBUG | NOT_CONFIGURED, mesh unaffected | | NOT RUN | |
| P10-M2 offline episode counting | | DEBUG | ~1 failure/min, roles shown | | NOT RUN | |
| P10-M3 ten-failure pause + persistence | | DEBUG | Paused while covered; count survives restart | | NOT RUN | |
| P10-M4 head lost | | DEBUG | Follower resumes with jitter | | NOT RUN | |
| P10-M5 follower gateway upload | | DEBUG | SUCCESS, receipts, no re-election | | NOT RUN | |
| P10-M6 receipts reach replica | | DEBUG | Receipts on phone that never reached server | | NOT RUN | |
| P10-M7 SOS stays ACTIVE | | DEBUG | ACTIVE after upload | | NOT RUN | |
| P10-M8 dropped responses | | DEBUG | Ambiguous → retry → single stored item | | NOT RUN | |
| P10-M9 wrong token | | DEBUG | AUTH_REJECTED | | NOT RUN | |
| P10-M10 network off/on | | DEBUG | Mesh continues; uploads resume | | NOT RUN | |
| P10-M11 real MRBEAN endpoint | — | — | Requires I3 | — | BLOCKED (I3) | |

## Final 0.11 verification (2026-10-12, host)

139 host tests: 138 passed, 0 failures/errors, 1 skipped by design (`SimulationReportTest` runs only with `-Pmrbean.sim.out`; it was run separately and produced `docs/evaluation/`). `scripts/build.ps1` (tests, debug APK, test APK, debug lint) and `:engine:assembleDebug :harness:assembleRelease` pass. Debug lint: 0 errors, 52 warnings (48 SetTextI18n static UI text, 2 GradleDependency, 1 InsecureBaseConfiguration + 1 UnusedAttribute for the debug-only lab cleartext config). `verify-apk.py`: no issuer/recipient/ingest private keys or JDBC in the APK. Release APK has no lab assets and no cleartext config. Hashes: `docs/evidence/phase-11-summary.json`; logs: `docs/evidence/phase-11-*.txt`. Phone checks: NOT RUN.
