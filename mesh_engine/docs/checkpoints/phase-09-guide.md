# Phase 9 guide — Merkle / hybrid sync

Status: READY_FOR_USER_CHECK. Build `0.11.0-merkle-delivery-strategies-lab`. Technical contract: [merkle-hybrid-sync.md](../merkle-hybrid-sync.md).

## 1. What was built

- A second way for two phones to compare their stored records: a **Merkle tree** (a tree of hashes), next to the old full list ("checklist").
- Phones agree on the method at the start of each contact. Small stores use the checklist, bigger ones use Merkle.
- SOS records are still sent first, before the tree comparison, so a short rescuer contact still gets emergencies.
- Every finished contact writes one line of numbers (bytes, messages, records moved, time) to `metrics/sync.csv` on the phone.
- Older 0.10 phones still work: a new phone falls back to the checklist with them.

## 2. How it works

A **hash** is a short fingerprint of data; if two hashes match, the data matches. Each phone puts every record ID into one of 256 fixed buckets (by the first two characters of the ID), hashes each bucket, then hashes groups of buckets, then hashes everything into one **root**.
Example: phone A and B both hold 300 records. They swap roots. Roots are equal → done after one small message (checklist would have sent all 300 IDs). If B has 3 records A lacks, only the 1–3 buckets that differ are opened, and only those 3 records move. (Hinglish: *poori list bhejne ki jagah sirf fingerprint compare hota hai.*)

## 3. What you need

- 2 phones with build 0.11 (same APK), USB cable for install, Bluetooth ON, mobile data OFF, Wi-Fi ON is fine (no internet needed).
- Permissions granted as in earlier phases (location, nearby/Bluetooth, notifications).
- Profile **DEBUG** (needed for the DEBUG buttons below).
- Install/open (PowerShell in the project folder):

```powershell
. .\scripts\env.ps1
adb devices -l
adb -s SERIAL_A install -r artifacts\mrbean-foundations-debug.apk
adb -s SERIAL_B install -r artifacts\mrbean-foundations-debug.apk
```

Do **not** uninstall or clear app data (that would remove identity and lab rescuer access).

## 4. How to test

1. On both phones open MRBEAN Debug Harness → **Stop native service** if running → **Start native sampling service**. Wait ~10 s.
2. On both phones, scroll to *Phase 9 - Merkle / hybrid sync*. Type `100` in the number box → **DEBUG set encrypted store cap (15-512 records)**. Expected: `DEBUG store cap applied: 100 records`.
3. **Small store (checklist):** wait until the phones are connected (Inspect BLE peers shows a confirmed peer), then press **DEBUG sync now** (Phase 5 section) on A. After ~10–30 s press **Inspect sync mode / last session metrics**. Expected: `Last session CHECKLIST COMPLETE_LOCAL_VIEW ...` (with fewer than ~30 records).
4. **Larger store (Merkle):** on phone A type `60` → **DEBUG add N encrypted synthetic load records**. Expected: `SYNTHETIC_LOAD ... stored=60` (takes 5–20 s; these are labelled synthetic). Press **DEBUG sync now** on A. Wait 20–60 s (BLE is slow; a session lasts at most 20 s and resumes on the next contact). Inspect again. Expected: `Last session MERKLE ...` and `storedHere`/`peerStored` > 0. Repeat sync until B's encrypted store count equals A's for the synthetic records (Inspect native service / encrypted store shows count).
5. **Equal stores:** when both have the same records, press **DEBUG sync now** again. Expected: `MERKLE COMPLETE_LOCAL_VIEW storedHere=0 peerStored=0` and very small `bytesIn/bytesOut` (around 1–2 KB) compared with step 4.
6. **Force a mode:** type `0` → **DEBUG set Merkle crossover bytes** → next session is Merkle even when small. Type `70000` → next session is checklist even when large. Set it back to `4096` afterwards.
7. **Interruption:** start a big sync (step 4 with another 60 records), switch Bluetooth OFF on B after ~5 s, wait 30 s, switch it ON. Expected: last session `DISCONNECTED_COMMITTED_PROGRESS_KEPT`; after reconnecting and the next sync, counts match and no record appears twice (count does not exceed the sum).
8. **Timed (no button) run:** stop pressing buttons for 3–5 minutes. Expected: the 120–180 s timer starts sessions by itself; `sync.csv` gains lines.
9. Export: **Export native / BLE / sync diagnostics**, then pull metrics:

```powershell
adb -s SERIAL_A pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-A
adb -s SERIAL_B pull /sdcard/Android/data/org.mrbean.harness/files/metrics .\metrics-B
```

## 5. What passes

- Step 3 shows CHECKLIST; step 4 shows MERKLE; both move records with `durable` ACKs.
- Step 5 equal-store Merkle session moves 0 records and clearly fewer bytes than step 4.
- Step 7: committed records kept, later equal counts, no duplicates.
- `sync.csv` contains both CHECKLIST and MERKLE rows from your phones.

## 6. If it fails

- `CAP_REDUCTION_IMPOSSIBLE` or store stays at 15: re-run step 2 (cap must be set before loading).
- `PEER_BUSY` / `TIMED_OUT_RECONCILE_ON_NEXT_CONTACT`: normal on slow BLE; wait 30 s (cooldown) and sync again.
- Always `CHECKLIST` with a large store: check the other phone also runs 0.11 (`legacyPeers=1` in diagnostics means it looked like an old phone; it retries Merkle after 10 minutes, or restart both services).
- `SYNC_REJECTED_OR_STORAGE_FAILURE`: export diagnostics and send `runtime-diagnostics.txt` + `metrics/sync.csv`. Do not clear data as a first step.

## 7. What remains

- Synthetic load records are labelled test data. Crossover 4096 bytes is a test value, not an optimum.
- Store cap is still a test value (G3 OPEN; see evaluation for cap evidence).
- Phone results for this phase are NOT RUN until you perform the steps above.
