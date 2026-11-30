# Phase 0 user guide

## What was built

- A native Java engine library that the debug app uses.
- Start and Stop controls with visible completion results.
- NORMAL and DEBUG startup profiles, visibly labelled.
- Device capability display and automated lifecycle checks.

## How it works

The app sends a numbered request to the engine. One background worker processes requests in order and returns the status. Start shows RUNNING; Stop shows STOPPED. This is lifecycle setup only: it does not generate records or connect radios yet. Hardware declarations mean Android reports a feature, not that mesh communication has been tested.

## What you need

Current host requires **one physical Android phone** (Android 6/API 23 or newer) or a working accelerated emulator. The installed API 35 emulator cannot boot here: no hypervisor driver, and forced software emulation exits before boot. Use the `MRBEAN Debug Harness` app with DEBUG followed by NORMAL. Record the phone model/Android version; support is not yet verified.

For a phone, enable Developer options (usually tap Build number seven times under Settings → About phone), enable USB debugging, connect a USB data cable and accept the computer's debugging prompt. No app runtime permissions or radio connection are needed. Internet is needed for initial downloads/build dependencies, not app lifecycle checks. Keep mobile data off for the offline smoke check.

```powershell
Set-Location F:\projects\capstone\mrbean\mesh_engine
. .\scripts\env.ps1
.\scripts\build.ps1
adb devices
# One physical phone should appear as "device", not "unauthorized".
adb -d install -r .\artifacts\mrbean-foundations-debug.apk
adb -d shell am start -n org.mrbean.harness/.MainActivity
```

## How to test

1. Open the current harness. Within about2 seconds, look for `State: STOPPED`, `Profile: DEBUG`, Android API and hardware declarations. Storage/security must identify TEST_ONLY lab scope; native service should be inactive until explicitly started. Sampling/BLE/checklist controls now exist but are separate from this lifecycle smoke check. The original Phase0 APK is historical.
2. Tap **Start engine**. Within about 1 second, the status must read RUNNING and a request completion must appear. Profile-switch buttons must be disabled while running.
3. Tap **Stop engine**. Within about 1 second, status and request completion must show STOPPED.
4. Tap **Use NORMAL profile** while native service is stopped. Look for NORMAL and a configured60-second interval. Start and Stop engine again; both must complete within about1 second. These smoke controls do not start native sampling; that has its own explicit service button.
5. Start, press Home and reopen the app. Within about 2 seconds, it should still show RUNNING while the process remains alive. Stop it.
6. Restart the process without deleting data:
   ```powershell
   adb -d shell am force-stop org.mrbean.harness
   adb -d shell am start -n org.mrbean.harness/.MainActivity
   ```
   Within about 2 seconds, expect STOPPED and DEBUG with no crash. Lifecycle is not automatically resumed after process death.
7. For an offline smoke check, turn mobile data and Wi-Fi off in Quick Settings and repeat Start/Stop. If using airplane mode, turn Bluetooth and Wi-Fi back on individually when needed for later phases while keeping mobile data/internet off. Phase 0 does not use these radios; their availability does not prove a mesh link.

For a working emulator use the README setup commands and replace `adb -d` with `adb -e` above. Emulator evidence proves the tested harness behavior only.

## What passes

Both profiles display correctly; Start/Stop complete; same-process reopen retains lifecycle state; process restart opens safely in STOPPED/DEBUG. No crash or misleading claim of active sampling/radios. Record your observations for steps 1–7; automated test success alone does not supply your manual PASS.

## If it fails

- If installation fails, check `adb devices`; unlock the phone and accept its USB debugging prompt. Use a data-capable cable. For an emulator, wait until `adb -e shell getprop sys.boot_completed` prints `1`.
- If Gradle fails, source `scripts/env.ps1` and check SDK/tool downloads. Do not delete app data as a repair step.
- If the emulator cannot start, check its log and virtualization support; report the error before changing Windows settings.
- Export a failure log:
  ```powershell
  adb -d logcat -d -v threadtime > .\docs\evidence\phase-00-user-logcat.txt
  ```
  Include the failing step and displayed status. The log should include profile, request ID and lifecycle result.

## What remains

Phases 1–5 are implemented at their declared laboratory/prototype scope. Real sampling/native service/BLE/checklist checks remain pending their new device guides. Phase 6+ is unfinished; G1–G4/external integration inputs remain open. Hardware declarations alone are not evidence of working BLE.

Four foundation instrumentation tests passed in the user's preserved A001T - 16 report. Manual observations for these steps and the new Phase3–5 phone checks remain separate. No full Phase0 manual PASS or new-feature device PASS is inferred.
