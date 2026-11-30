# Phase 9 results — Merkle / hybrid sync

Gate: **READY_FOR_USER_CHECK** (automated checks pass; phone checks NOT RUN). Build `0.11.0-merkle-delivery-strategies-lab`. Final counts/hashes: `docs/evidence/phase-11-summary.json`.

## Automated (host, JDK 17, Windows 10)

| ID | Check | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|
| P9-A1 | Equal sets, shuffled insertion | Equal root; gap/changed content → different root; duplicate leaf rejected | As expected | PASS | `MerkleSyncTest.equalSetsInDifferentInsertionOrderGiveEqualRootAndDifferentSetsDiffer` |
| P9-A2 | 300-record asymmetric stores | MERKLE negotiated both sides; both converge to union; equal roots | As expected | PASS | `largeAsymmetricStoresNegotiateMerkleAndConvergeBothDirections` |
| P9-A3 | Identical 300-record stores | MERKLE, 0 tree requests, 0 inventory entries, fewer bytes than checklist | As expected | PASS | `identicalLargeStoresExchangeOnlyRootLevelAndNoInventory` |
| P9-A4 | Small store / disabled capability / forced crossover 0 | CHECKLIST / CHECKLIST / MERKLE | As expected | PASS | `smallStoresAndDisabledCapabilityUseChecklist` |
| P9-A5 | Pre-0.11 peer ignores OPEN_V2 | timeout → checklist OPEN(20) for 10 min → Merkle offered again | As expected | PASS | `prePhase9PeerTimesOutThenChecklistFallbackThenRetriesLater` |
| P9-A6 | New phone serves legacy OPEN | Completes | As expected | PASS | `newInitiatorStillServesLegacyOpen` |
| P9-A7 | SOS before tree on short contact | SOS stored after 6 messages; rest after resume | As expected | PASS | `protectedRecordsTransferBeforeTreeTraversalOnShortContact` |
| P9-A8 | Interrupted traversal | Committed kept, outcome DISCONNECTED_COMMITTED_PROGRESS_KEPT, later converge, no duplicates | As expected | PASS | `interruptedMerkleTraversalKeepsCommittedRecordsAndResumesWithoutDuplicates` |
| P9-A9 | Arrival during traversal | Deferred, repaired next session | As expected | PASS | `newArrivalDuringTraversalIsDeferredToLaterRepair` |
| P9-A10 | Same ID, different content | Requested, flagged, never overwritten | As expected | PASS | `conflictingContentIsRequestedFlaggedAndNeverOverwritten` |
| P9-A11 | Tampered node / leaf | Abort, store unchanged, no downgrade | As expected | PASS | `tamperedNodeOrLeafAbortsWithoutDowngradeOrStoreChange` |
| P9-A12 | Wrong tree version | Rejected | As expected | PASS | `wrongTreeVersionIsRejectedNotSilentlyDowngraded` |
| P9-A13 | Forged signature via real RSA + SQLite | Not stored; counted rejected | As expected | PASS | `forgedSignatureRejectedByRealRepositoryThroughMerklePath` |
| P9-A14 | Unretainable old routine | Requested once, skipped afterwards | As expected | PASS | `olderRoutineRecordsTheStoreCannotKeepAreRequestedOnlyOnce` |
| P9-A15 | All Phase 5 checklist tests through negotiated open | Pass (one test updated: tamper the page, not the new MODE message) | As expected | PASS | `SyncTest`, `PersistentSyncTest` |
| P9-A16 | Simulation byte comparison | Reported, no optimum claimed | See evaluation | REPORTED | `docs/evaluation/simulation-results.md` |

Defects found and fixed during this phase: snapshot ranking O(n²) with repeated hashing; per-record SQL in `records()`; repeated re-download of unretainable records (see `merkle-hybrid-sync.md`).

## Manual (phones) — fill after running [phase-09-guide.md](phase-09-guide.md)

| ID | Setup/device/OS | Profile | Expected | Observed | Result | Evidence |
|---|---|---|---|---|---|---|
| P9-M1 small store mode | | DEBUG | CHECKLIST session completes | | NOT RUN | |
| P9-M2 60 synthetic records | | DEBUG | MERKLE session, records stored with ACK | | NOT RUN | |
| P9-M3 equal stores | | DEBUG | MERKLE, 0 records, small bytes | | NOT RUN | |
| P9-M4 forced crossover 0 / 70000 | | DEBUG | Mode follows setting | | NOT RUN | |
| P9-M5 interruption | | DEBUG | Progress kept, later equal counts, no duplicates | | NOT RUN | |
| P9-M6 timed run | | NORMAL | Automatic sessions in sync.csv | | NOT RUN | |

## Final 0.11 verification (2026-10-12, host)

139 host tests: 138 passed, 0 failures/errors, 1 skipped by design (`SimulationReportTest` runs only with `-Pmrbean.sim.out`; it was run separately and produced `docs/evaluation/`). `scripts/build.ps1` (tests, debug APK, test APK, debug lint) and `:engine:assembleDebug :harness:assembleRelease` pass. Debug lint: 0 errors, 52 warnings (48 SetTextI18n static UI text, 2 GradleDependency, 1 InsecureBaseConfiguration + 1 UnusedAttribute for the debug-only lab cleartext config). `verify-apk.py`: no issuer/recipient/ingest private keys or JDBC in the APK. Release APK has no lab assets and no cleartext config. Hashes: `docs/evidence/phase-11-summary.json`; logs: `docs/evidence/phase-11-*.txt`. Phone checks: NOT RUN.
