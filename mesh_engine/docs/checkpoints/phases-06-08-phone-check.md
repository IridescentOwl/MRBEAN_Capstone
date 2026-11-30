# Combined phone check — Phases 6, 7 and 8

Build:0.10.0-auto-neighbor-sos-lab. See [latest automatic-contact and neighbor-alert checks](../automatic-wifi-neighbor-sos.md). Status READY_FOR_USER_CHECK. Stop before Phase9. Models previously reported: Nothing 3a Lite / Android16; Redmi Note 12 Pro / LineageOS Android15. Earlier sampling/connection report is user evidence, not a recorded new-build SOS/Wi-Fi/role PASS.

## Install without erasing existing keys/data

PowerShell from `F:\projects\capstone\mrbean\mesh_engine`:

```powershell
. .\scripts\env.ps1
adb devices -l
adb -s SERIAL_A install -r artifacts\mrbean-foundations-debug.apk
adb -s SERIAL_B install -r artifacts\mrbean-foundations-debug.apk
adb -s SERIAL_A shell am start -n org.mrbean.harness/.MainActivity
adb -s SERIAL_B shell am start -n org.mrbean.harness/.MainActivity
```

Replace each SERIAL from the device list. Same APK on every participant. Do not clear app data or regenerate desktop authority to update: that loses device identity/authorization. Stop native service before update and reopen explicitly after update. Start service from visible harness with required permissions. Original Start engine is only the lifecycle smoke control.

## Test order

1. Sampling/BLE regression: grant location/Bluetooth/notification, start service, wait60 s, select own record and authorized own read. Check actual battery/location state/age. Establish signed BLE peer and encrypted record transfer, not only radio connection. Check one NORMAL120–180 s automatic diffusion run; record exact ID/count/hash.
2. [Phase6 SOS/rescuer/closure guide](phase-06-guide.md): create real cached-observation SOS, verify encrypted relay and denied private read on ordinary survivor. Provision only rescuer using Phase02 guide. Check origin closure and rescuer closure on separate fresh events, replay old creation, restart and authorized progressive pages/revocation.
3. [Phase7 Wi-Fi guide](phase-07-guide.md): grant Nearby Wi-Fi, restart service, turn Bluetooth off for Wi-Fi-only proof, internet off/Wi-Fi on. Wait for automatic MRBEAN discovery/connection without entering addresses; accept any Android prompt and require WIFI_CONFIRMED. Explicit Wi-Fi sync; compare IDs/counts; interruption/reconnect/dedup. Then restore Bluetooth for mixed/sequential bridge when a third phone is available.
4. [Phase8 roles guide](phase-08-guide.md): inspect roles/head=coordinator, observe actual15 s controls on maintained links. Stop/disconnect head; watch grace/settling/recovery while collection/private reads continue. Three phones are needed to prove continued peer exchange after losing one. Reconnect old head and inspect documented stable bridge behavior.
5. Export **native / BLE / sync diagnostics** on each phone. Pull metadata only:

```powershell
adb -s SERIAL_A pull /sdcard/Android/data/org.mrbean.harness/files/runtime-diagnostics.txt .\runtime-A.txt
adb -s SERIAL_B pull /sdcard/Android/data/org.mrbean.harness/files/runtime-diagnostics.txt .\runtime-B.txt
```

Reports contain identifying public metadata; omit grants and private-read text. Keep evidence with exact APK hash, device/OS/profile and expected/observed result. Two phones support many pair checks but cannot prove disconnected A→B→R with three roles or the three-phone bridge. Mark those NOT RUN until a third install is available.

## Results to fill after testing

| Check | Device/profile | Expected | Observed / evidence | Result |
|---|---|---|---|---|
| Real sampling / original fix age | Pending | Actual values or explicit unavailable | Pending | NOT RUN |
| BLE encrypted transfer / normal timer | Pending | Same ID/hash; no extra duplicate | Pending | NOT RUN |
| SOS relay / unauthorized private read | Pending | Retained ciphertext; read denied | Pending | NOT RUN |
| Origin + rescuer closure / old active copy | Pending | Verified CLOSED persists | Pending | NOT RUN |
| Progressive collection / revocation / restart | Pending | Authorized pages; revoked read denied | Pending | NOT RUN |
| Wi-Fi-only transfer / interruption / duplicate | Pending | Same ID; committed progress kept | Pending | NOT RUN |
| Three-phone sequential / mixed bridge | Pending | Origin IDs reach C | Pending | NOT RUN |
| Either-radio role / head loss / return | Pending | Recovery; data independent; stable bridges | Pending | NOT RUN |

Record failure details and repair before PASS. Host checks are summarized separately in `docs/evidence/phase-08-summary.json`. Tests do not establish universal device support or production emergency reliability.
