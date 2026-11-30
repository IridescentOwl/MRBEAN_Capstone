# Phase 5 — paged checklist and routine diffusion

## What was built
- Exact inventory pages of eight IDs/hashes, with frozen session snapshots.
- Missing-record requests in both directions and commit/retention ACKs.
- Reconciliation after interruption, ACK loss, pruning or restart.
- Fresh random 120–180-second routine delays, one bulk session and peer rotation.
- DEBUG sync control, new-contact and verified laboratory rescuer triggers.

## How it works
A confirmed BLE peer exchanges a frozen checklist, requests exact missing or conflicting IDs, validates/persists each encrypted envelope and reports its outcome. Both directions run before finishing. An absent peer item never means deletion. New observations during comparison enter the next repair. Each phone chooses its own fresh routine delay, without synchronized rounds or catch-up bursts. New contacts, newly imported protected encrypted records and session-verified TEST_ONLY rescuers can trigger eligible work immediately, with a five-second minimum urgent gap. An active bulk session/cooldown defers work. Verified rescuer is not a UI flag: a public issuer-signed lab grant and device-key proof are bound to this fresh BLE session; no recipient private key travels in that announcement.

## What you need
Two Android 6+ BLE-capable phones for direct sync; three for sequential carry. Same `0.6.0-ble-checklist-lab` debug APK and lab authority. Build with `. .\scripts\env.ps1; .\scripts\build.ps1`, install using `adb -s SERIAL install -r artifacts\mrbean-foundations-debug.apk`, open `org.mrbean.harness/.MainActivity`. Grant Bluetooth (and fine location/system location on Android 6–11); optionally approximate location/notifications for real sampling. Start the native service while visible. Turn internet/mobile data off; enable Bluetooth individually after airplane mode. No Wi-Fi or account needed. Use NORMAL for routine timer proof, DEBUG for synthetic controls/manual diagnosis.

## How to test
1. On A/B start service and confirm equal BLE session IDs. Inspect checklist progress after 2–20 seconds: new-contact sync may already run. This is immediate-contact behavior, not timer evidence.
2. To test NORMAL timer, let contact sync finish, then wait for A to produce a new observation while the contact remains unchanged. Do not press DEBUG send/sync. Inspect next timer and B's encrypted metadata for 120–180 seconds plus up to 20 seconds session work. A's missing record must arrive on B during an automatic routine cycle. Retention caps may prevent equal complete history; compare retained IDs/hash and explicit rejection outcomes. Counts can stay capped while sequences advance.
3. In DEBUG, generate encrypted records on each phone after contact settles; choose DEBUG sync now. Expect both inventories to gain the missing retained IDs without duplicates. Phase 1 unsigned fixtures never participate in BLE sync.
4. Interrupt Bluetooth during transfer; allow recovery/cooldown, then sync again. Committed records survive. A fresh exact checklist requests remaining items; repeated records do not increase count. A lost ACK never deletes a sender's copy or fakes receiver durability.
5. Exercise small-cap saturation using the Phase 1 controls separately. Radio store cap is fixed at the labelled prototype default 15 records/131072 encoded bytes, with protected/latest preservation. A full encrypted store reports capacity/rejections rather than falsely ACKing. No final G3 capacity is selected.
6. With C available, let A transfer to B, stop/disconnect A completely, then connect B to C. C receives carried encrypted records with identical IDs/hashes. No simultaneous A–C path is needed. Record a three-phone result only if actually run.
7. Optional lab rescuer: provision R using the Phase 2 guide, stop/start its native service after provisioning, connect R to a survivor/relay. Expect VERIFIED_TEST_ONLY_RESCUER (possibly transient before other status updates) and eligible immediate sync. Read authorization remains separately enforced; announcement is not permanent role storage on the relay.
8. Export native / BLE / sync diagnostics on each, then `adb -s SERIAL pull /sdcard/Android/data/org.mrbean.harness/files/runtime-diagnostics.txt docs/evidence/phase-05-SERIAL-diagnostics.txt`. This contains profile, peer/session/timer/outcome and envelope metadata only.

## What passes
Actual NORMAL timer-driven encrypted diffusion in both directions, interrupted-transfer repair with preserved commits, exact sparse-ID comparison, no false durable ACK, and (when three phones exist) sequential carry. Manual sync and simulated links do not prove timed real-radio behavior.

## If it fails
First check BLE confirmation, permissions and cooldown. Peer busy/timeout is bounded; allow a new contact/routine interval or DEBUG sync after the 30-second cooldown. At MTU 23 long records may exceed the 20-second session budget; committed partial progress remains, and the next inventory resumes. Export metadata and app Logcat with model/OS/profile, initial inventories, timer and exact step. Keep data; don't clear the database to make counts agree.

## What remains
Hardware phase gate pending. Snapshot bound is 512 records; larger inventories reject explicitly, never truncate silently. Routine retention/cap means replicas can differ; session completion is not whole-cluster completeness. No Merkle, Wi-Fi, SOS creation/closure or final G1/I2 provisioning. Urgent protected import is a protocol hook, not an SOS UI. The lab authority may decrypt real observations only after deliberate grant provisioning; use dummy locations/controlled testing. Stop before Phase 6.
