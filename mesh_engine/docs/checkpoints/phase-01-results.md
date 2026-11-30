# Phase 1 results

Gate: **READY_FOR_USER_CHECK** for the synthetic storage checkpoint. Host tests, APK/test APK builds and lint passed. User explicitly authorized continuing device-independent phases without a phone; no manual PASS is inferred.

Host: Windows 10 x64, JDK 17.0.20.1; real disk SQLite via test-only xerial JDBC 3.46.1.0. Profile: SYNTHETIC/TEST_ONLY, DEBUG limits unless a test sets smaller values. The user's later foundation phone test passed native SQLite restart/counter/retention/rollback (A001T - 16; preserved foundation-phone-results XML); the manual fixture-control checks remain below.

| ID | Expected | Observed | Status | Evidence |
|---|---|---|---|---|
| P1-A01 | Restart preserves generation/counter; 1–12 retains 3–12 | Matched, next sequence 13 after reopen | PASS | `engine/build/test-results/testDebugUnitTest/TEST-org.mrbean.engine.storage.RepositoryTest.xml` |
| P1-A02 | Duplicate counted once; changed same-ID content conflicts | Matched, original retained | PASS | Same XML |
| P1-A03 | 101/103 does not hide missing 102; reversed timestamps do not reorder | Matched | PASS | Same XML |
| P1-A04 | Old pruned arrival has no durable ACK | NOT_RETAINED durable=false | PASS | Same XML |
| P1-A05 | Global pruning preserves protected and stream latest | Matched | PASS | Same XML |
| P1-A06 | Protected-only/latest-only capacity rejection is atomic | CAPACITY; no false ACK/counter increment | PASS | Same XML |
| P1-A07 | Failure after insert/pruning rolls back across reopen | IDs/counter/count unchanged | PASS | Same XML |
| P1-A08 | Encoded byte/record limits and lower-cap failure are atomic | Matched | PASS | Same XML |
| P1-A09 | Generations/key claims stay separate, large counters exact, overflow rejected | Matched | PASS | Same XML |
| P1-A10 | Harness APK/test APK builds; lint no errors | All assembled; lint zero errors | PASS | `docs/evidence/phase-01-build.txt` |

12 repository tests passed in the initial run, plus six existing lifecycle tests. The clock test uses timestamp-like synthetic payload text; ordering depends only on sequence. Byte accounting measures canonical envelope encoding, not physical filesystem allocation.

Follow-up review expanded the repository suite to 16 passing tests: valid returned own records advance the counter, aggregate-byte-only saturation is atomic, pruned conflict metadata cascades and concurrent allocation stays monotonic. The final report is preserved in `docs/evidence/phase-02-unit-results/`; it supersedes the original count. Initial Phase 1 evidence remains preserved.

Phase 1 snapshot APK: `artifacts/mrbean-phase-01-debug.apk`. Initial test reports are preserved in `docs/evidence/phase-01-unit-results`. The combined foundations APK later includes security lab controls as well.

## Manual observations — blank until supplied

| ID | Setup/profile | Expected | User observation | Status | Evidence/defects |
|---|---|---|---|---|---|
| P1-U01 | Phone/emulator / DEBUG | Generate/restart/counter/retention match guide | | NOT RUN | |
| P1-U02 | Phone/emulator / DEBUG | Duplicate/gap/conflict outcomes match | | NOT RUN | |
| P1-U03 | Phone/emulator / DEBUG | Cap/protected saturation/rollback match | | NOT RUN | |
| P1-U04 | Phone/emulator / NORMAL | Fixture mutation denied | | NOT RUN | |

Limitations: one foundation native-SQLite test is actual device evidence, not full OEM durability coverage or a manual harness PASS. G3 deployment retention is open. The later sensor/transport paths remain pending Phases3–5 phone checks under the user's explicit authorization.
