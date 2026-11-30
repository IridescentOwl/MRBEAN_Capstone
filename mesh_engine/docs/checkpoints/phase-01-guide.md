# Phase 1 — durable records and retention

## What was built

- Immutable source-stream IDs and sequence-numbered records.
- Transactional SQLite storage, latest-ten history and bounded test storage.
- Duplicate/conflict detection, exact inventories and safe rejection without durable acknowledgement.
- Debug generation, gap injection, cap controls, protected fixtures and failure injection.

## How it works

One repository worker owns the Android database. A source stream means one label, signing fingerprint and installation generation. Sequence is an increasing number within that stream; clock time never orders it. A durable result means the database committed and still retains that record. Duplicates count once. Protected fixtures are excluded from routine pruning.

Host tests use real disk SQLite through a test-only JDBC adapter, executing the same schema, SQL and repository algorithms. They do not substitute for testing Android's database adapter on a phone.

## What you need

For automated host checks: **zero phones**, the local toolchain and internet only for first dependency downloads. Run from `F:\projects\capstone\mrbean\mesh_engine`:

```powershell
. .\scripts\env.ps1
.\gradlew.bat --no-daemon :engine:testDebugUnitTest :harness:assembleDebug
```

For manual checks later: **one phone**, Android 6/API 23+, USB debugging/data cable, app `MRBEAN Debug Harness`, DEBUG profile. No runtime location/radio permissions. Use `adb -d install -r artifacts\mrbean-foundations-debug.apk` and `adb -d shell am start -n org.mrbean.harness/.MainActivity`. A working emulator uses `adb -e`. This host's emulator does not boot; no device checks are claimed.

Mobile data/internet can remain off. Bluetooth/Wi-Fi may be turned on individually in Quick Settings after airplane mode, but these phases do not transmit data.

## How to test

1. On a fresh Phase 1 database, leave DEBUG selected and the number at 12. Tap **Generate N synthetic records**. Within about 2 seconds, inspect count=10, local counter=12 and sequences 3–12 for SYNTHETIC-A. On an existing database, record the starting counter first; generating 12 should retain its greatest ten routine sequences.
2. Force-stop/reopen without clearing data. Tap **Inspect stored metadata**; expect identical count/generation/counter. Set N=1 and generate; counter must increase by one.
3. Tap **Inject duplicate**. Expect DUPLICATE durable=true and unchanged count.
4. Tap **Inject 103 then 101 (gap 102)**. Inspect SYNTHETIC-B: 101 and 103, no 102. Tap **Insert missing 102**; it must appear without altering IDs of 101/103.
5. Tap **Inject same-ID conflict**. Expect CONFLICT durable=false, unchanged original record and conflict count incremented once for that ID.
6. Tap **Fail next record transaction**, then generate one new record. Expect STORAGE_FAILURE durable=false; count, retained IDs and local counter must remain unchanged. Restart and confirm the same metadata. The injection is process-local and is not a real disk failure simulation.
7. Enter 3 and tap **Set test cap to number above**. Older routines may be evicted; latest routines per stream and protected records remain. If already too many protected/latest records exist, expect CAPACITY and the original cap unchanged.
8. Generate protected test records until capacity rejects a write. Expect CAPACITY durable=false, protected records preserved and no sequence increment on rejection. A fresh source-only store can be saturated entirely with protected fixtures; existing latest routines also reserve space. Raise the test cap to 15 or 30 to continue safely; do not delete stored data to repair a persistence test.
9. Tap **Export metadata-only diagnostics**. It prints the app-specific external file path. Pull with `adb -d pull /sdcard/Android/data/org.mrbean.harness/files/mrbean-diagnostics.txt docs/evidence/phase-01-user-diagnostics.txt`. No payload text is exported.
10. Stop and switch NORMAL. Inspect remains available; all mutation requests must return DEBUG_REQUIRED. This is a normal-profile restriction smoke check, not a real sampling run.

## What passes

Counts, sequence retention, generation/counter persistence, sparse gaps, conflict handling, atomic caps and rollback match these exact outcomes. Record manual observations separately; passing JVM tests do not manufacture a manual PASS.

## If it fails

Check the reported outcome and initial store contents. CAPACITY is an expected refusal when only protected/latest records remain. Raise the test cap or report the scenario; never clear app data first. Export diagnostics plus `adb -d logcat -d -v threadtime > docs/evidence/phase-01-user-logcat.txt`. Include device model, Android version, profile and starting counter. Do not export a database containing private data later.

## What remains

Default DEBUG limits: 15 records, 131072 encoded-envelope bytes, 8192 bytes per record. These bound retained envelope bytes, not SQLite file overhead, indexes or keys. Final numerical cap, latest eviction and closure-evidence compaction remain G3. Data here is visibly SYNTHETIC/TEST_ONLY, not encrypted private survivor data. Security is Phase 2; sensors/radios are later. Manual Android storage tests are NOT RUN.
