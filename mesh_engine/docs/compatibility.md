# Compatibility, evidence and phone boundary

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

## Intended baseline

Minimum Android API 23 (Android 6), target/compile API 35, Java 8 source compatibility. Native SQLite and AndroidKeyStore avoid shipping host SQLite binaries; no Google Play services, StrongBox, BLE Coded PHY or LE CoC dependency is required by these foundations. Unsupported/missing key providers fail security operations rather than downgrade encryption. Optional BLE/Wi-Fi hardware declarations do not exclude installation on devices without those radios.

This is an intended broad baseline, not evidence that the app runs on most phones. The user's earlier foundation phone report labels device A001T - 16 and records four passing lifecycle/native SQLite/Keystore checks. User reports working sampling and phone connections on Nothing3a Lite (Android16) and Redmi Note12 Pro (LineageOS Android15); no logs were supplied for this report. Transfer/timed sync/privacy and new Phase6–8 checks remain pending. API 23 compatibility remains compilation/lint evidence; background/radio behavior across vendors is unverified.

| Surface | Evidence now | Remaining |
|---|---|---|
| Java lifecycle/config | JVM tests plus earlier foundation phone buttons/profile PASS | New app/manual reopen checks |
| Shared repository schema/SQL/retention | Real disk host tests plus earlier native SQLite reopen/rollback PASS | New radio/service integration and cap manual checks |
| Crypto/authorization protocol | JCA fixtures plus earlier phone Keystore interoperability PASS | Separate-install privacy/provisioning/reboot |
| APK/AAR and instrumentation APK | Current build/signature/package inspection; earlier foundation install PASS | Current0.9 install and Phase6–8 execution |
| Android 6/API 23 | Static API/lint baseline | A real API 23 device/emulator |
| Android 12–16/API 31–36 | Static target/backup rules; earlier foundation report labelled A001T - 16 | Current installs/clear/reboot and foreground/BLE behavior |
| OEM/device diversity | User reports sampling/connection on Nothing3a Lite Android16 and Redmi Note12 Pro LineageOS Android15 | New build and complete privacy/transfer/radio/role scenarios |
| Sensors/background service | Implemented Phase 3, host logic/build checks | Real sampling/permissions/lock/stop on one phone |
| BLE application link | Implemented Phase 4, host frame/proof/build checks | Actual offline GATT on two phones |
| Checklist diffusion | Implemented Phase 5, protocol/disk/timer tests | NORMAL diffusion/recovery on two phones, carry on three |
| Wi-Fi Direct | Native group/socket adapter and host checks implemented | Two-phone real Wi-Fi and sequential/mixed bridges |

## Verification order when a phone is available

First run Phase 0 lifecycle and the compiled instrumentation suite. Next run Phase 1 counter/retention/restart/failure/cap checks without clearing data. Then use two independent app installations (two phones, or a phone plus working emulator) for the Phase 2 lab negative/positive read checks, provisioning persistence, copied-grant denial and a disposable-install data-clear check. Record exact model/OS/profile/logs and defects. A test failure requires repair and rerunning affected checks before claiming that gate passed.

## Stop point

User authorizes Phases6–8 with combined phone tests at the end. Stop before Phase9. SOS/closure/query, real Wi-Fi Direct and custom cluster/coordinator baseline are implemented and READY_FOR_USER_CHECK. Their phone/privacy/recovery gates are NOT RUN; production G1/G3/G4 policies remain open.

No known failing automated core check may be left unexplained. Tests and static checks reduce defect risk but cannot establish “bug free,” universal reliability or disaster/battery suitability. Preserve the exact evidence and report limitations instead of claiming unmeasured success.

New API behavior: Nearby Wi-Fi runtime permission on33+, legacy fine location below33; P2P channel.close guarded27+, modern receiver flag guarded33+. Sockets are local to a single P2P group, with one confirmed contact and bounded queues; vendor concurrency, pairing prompts, power restrictions and OEM group teardown need actual checks. The maintained-link15 s heartbeat can be delayed by radio congestion; inspect actual receipt age and recovery on each phone. No scan cadence is used as evidence of heartbeat receipt.

## Current0.10 feature update

See [automatic contacts and neighbor SOS](automatic-wifi-neighbor-sos.md): MRBEAN DNS-SD auto-selection/retry replaces required address entry; isolated heads now join after late contact (cluster wire2, frozen head rank/member count), while established groups bridge. Body41 carries an origin-bound one-hop encrypted SOS assertion; receiver pins authority and requires event origin=authenticated peer, commits before alert, persists deduplicated public inbox and reconciles closure. Public emergency status is intentionally shared; private help/location remain encrypted. Notification permission/channel/DND still apply. No relay-as-nearby inference or distance claim. Current host/build evidence is automatic-neighbor-summary.json; phone checks remain pending. Older Phase08 artifacts/results are historical snapshots.
