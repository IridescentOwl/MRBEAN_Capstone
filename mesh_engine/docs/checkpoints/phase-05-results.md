# Phase 5 results

Gate: READY_FOR_USER_CHECK. Phases 3–5 were implemented under the user's explicit instruction to test phones at the end. None of their real sensing/radio/diffusion gates is marked PASS.

| ID | Setup/profile | Expected | Observed | Status | Evidence |
|---|---|---|---|---|---|
| P5-A01 | JVM/deterministic link | Exact paged asymmetric/gapped/reordered two-way inventories | Matched | PASS | docs/evidence/phase-05-unit-results/TEST-org.mrbean.engine.sync.SyncTest.xml |
| P5-A02 | JVM | Snapshot mutation deferred, interruption/ACK loss resume without duplicates | Matched | PASS | Same report |
| P5-A03 | JVM | Capacity/storage failure/conflict/pruned snapshot never falsely ACK | Matched | PASS | Same report; repository's separate real-disk tests cover transactions |
| P5-A04 | JVM | Single session, duplicate initiators, timeout/cooldown | Matched | PASS | Same report |
| P5-A05 | Injected clock/random | Fresh 120–180 s, rotation, no peer/no overlap/catch-up; urgent gap | Matched | PASS | Same report |
| P5-A06 | JCA fixtures | Session-bound rescuer proof, copied/wrong issuer/device/tampered denial; no private material in announcement | Matched | PASS | RescuerEncounterTest report |
| P5-A07 | Android build/package | App/AAR/test APK; lint/signature; no private lab keys/JDBC in APK | Passed (see final summary for warnings/hash) | PASS | phase-05-build.txt, phase-05-release-build.txt, phase-05-package-verification.txt, phase-05-apk-verification.txt |
| P5-U01 | Two phones/NORMAL | Routine timer-driven encrypted diffusion | | NOT RUN | |
| P5-U02 | Two phones | Interrupted transfer/reconnect/ACK recovery | | NOT RUN | |
| P5-U03 | Three phones | A→B, A absent, B→C | | NOT RUN | |
| P5-U04 | Lab rescuer/relay | Verified encounter triggers useful transfer | | NOT RUN | |

Final automated counts/hashes/warning categories are recorded in docs/evidence/phase-05-summary.json:65 host tests pass (6 lifecycle,6 sampling,16 security,1 encounter,16 repository,12 checklist/scheduler,1 encrypted disk-sync integration,7 transport). Debug/release lint each have zero errors and38 warnings (36 English-only debug UI text and2 intentionally pinned test-dependency update notices). Four earlier foundation phone tests are preserved separately in foundation-phone-results; they do not cover this build's new sampling/radio/sync behavior.

User update2026-10-09: sampling and phone connections verified by user on Nothing 3a Lite / Android16 and Redmi Note 12 Pro / LineageOS Android15. No captured logs for this report and no separate confirmation of record transfer, NORMAL timer or privacy negatives; those rows remain pending. Phases6–8 authorized for combined testing. Historical automated evidence above remains the Phase05 build snapshot.
