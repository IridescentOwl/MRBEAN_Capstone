# Phase 3 — native observations

## What was built
- Explicit foreground service and Stop notification.
- Real battery level/charging and cache-first location.
- Encrypted persistence through the existing single repository owner.
- Monotonic 60-second observations with skipped missed ticks and no overlap.

## How it works
The native service is separate from the original lifecycle smoke controls. It waits 60 seconds, reads battery and available cached location, encrypts the payload and commits it. Reusing a position preserves its original fix timestamp; age grows using elapsed time. Network-provider refresh is limited to once per 300 seconds and 10 seconds listening. No fix is invented, and no GPS acquisition is forced. REAL observations still use the TEST_ONLY lab recipient; this is not production security.

## What you need
One Android 6+ phone, USB debugging and the current debug APK. Run `. .\scripts\env.ps1`, `adb -d install -r artifacts\mrbean-foundations-debug.apk`, then `adb -d shell am start -n org.mrbean.harness/.MainActivity`. Select NORMAL while both lifecycle and native service are stopped. Enable location services; use the permission button and allow approximate location/notifications. Internet/mobile data may be off. Bluetooth/Wi-Fi may be enabled individually after airplane mode, but Phase 3 needs neither.

## How to test
1. Inspect lab metadata and record starting count/sequence. Tap Start native sampling service while the app is visible. Refresh native status after 2 seconds: RUNNING and notification should appear.
2. Wait 125 seconds, inspect again: at least two new sequence allocations (retention may keep count at ten). Use Read selected own-source lab record to view the encrypted real observation privately. Battery is real or null; location is cached/unavailable with original time, age and accuracy.
3. Wait another interval. A reused fix keeps fixTimeMillis and increases fixAgeMillis. Wall clock changes cannot order records or reset fix age.
4. Stop service; deny location or disable system location. Start while visible and wait 65 seconds: explicit PERMISSION_DENIED/PROVIDER_DISABLED and no invented coordinates. An existing cached fix may remain with its honest age.
5. Minimize/lock for at least 125 seconds, reopen, inspect sequence progression and actual service status. Record OEM interruptions rather than assuming success.
6. Stop via notification. Wait 65 seconds: no new sampling writes, apart from one already submitted transaction. Reopen after force-stop: service stays STOPPED; records remain. Restart explicitly.

## What passes
Real encrypted observations, correct age/missing-state behavior, timed sequence increases and cancellation match on the recorded device. Host timing tests alone cannot pass background execution.

## If it fails
Keep stored data. Inspect native status and lab metadata, permission settings, location toggle and notification. Start only from the visible app. If permissions/toggles change, stop/start to re-evaluate foreground type. Export lab metadata diagnostics in DEBUG and capture `adb -d logcat -d -v threadtime > docs/evidence/phase-03-phone-logcat.txt`. Never export private screens, coordinates or grant files as diagnostics.

## What remains
No background-location request, automatic boot restart, wake lock, GPS forcing or battery-optimization exemption. Android may suspend/kill execution. The fallback specialUse foreground type supports user-started offline battery collection without location; production distribution/policy approval is not established. G1/I2/G3 remain open. Phone outcomes pending under the user's explicit instruction to test after Phase 5.
