# Phase 2 — encrypted records and lab rescuer access

## What was built

- Signed envelopes with encrypted synthetic contents and origin/rescuer key wraps.
- Device-bound, issuer-signed, non-expiring TEST_ONLY rescuer credentials.
- Single-use read proofs and encrypted, atomic authorization storage.
- Lab import/export, private read controls and metadata-only diagnostics.

## How it works

Every app starts as survivor. It has its own signing, origin-decryption and proof keys, but no lab rescuer recipient private key. A creates an encrypted record; R imports its encrypted envelope through an explicit lab file adapter. R cannot read it until the desktop lab authority signs a grant for R's public device key. The engine checks that grant and a fresh signed challenge before decryption. This is laboratory provisioning, not real online sign-in or a selected G1 deployment policy.

## What you need

Host automated checks need **zero phones**. Run `. .\scripts\env.ps1` then `.\scripts\build.ps1` and `python scripts\verify-apk.py` in `F:\projects\capstone\mrbean\mesh_engine`. Setup may download dependencies; the tests need no external service.

Manual security checks need **two independent installations**: two phones (Android 6/API 23+) or one phone plus a working emulator. This host's emulator cannot boot, so two phones are needed here when available. Use the same current debug APK `artifacts\mrbean-foundations-debug.apk` (current0.10 automatic-neighbor build) on A and R, DEBUG profile, USB data cables/debugging authorization and a desktop running the lab tool. For this file-adapter security check keep native service STOPPED: no location/Bluetooth permissions, pairing or backend login are needed. Use dummy data only.

Turn mobile data/Wi-Fi internet off. To leave local radios on after airplane mode, toggle Bluetooth/Wi-Fi individually in Quick Settings. File copying here uses USB; it is not a radio test.

## How to test later

1. In PowerShell, list devices, record model/Android version, assign actual serials and install/open on each:
   ```powershell
   . .\scripts\env.ps1
   adb devices
   $survivorSerial='ACTUAL_A_SERIAL'
   $rescuerSerial='ACTUAL_R_SERIAL'
   adb -s $survivorSerial install -r artifacts\mrbean-foundations-debug.apk
   adb -s $rescuerSerial install -r artifacts\mrbean-foundations-debug.apk
   adb -s $survivorSerial shell am start -n org.mrbean.harness/.MainActivity
   adb -s $rescuerSerial shell am start -n org.mrbean.harness/.MainActivity
   ```
   In both apps tap **Inspect lab security metadata**. Allow about 2–10 seconds for first key creation. Expect TEST_ONLY and SURVIVOR_DEFAULT. If already lab-provisioned, use **Remove lab rescuer access (keeps records)** on the disposable fixture install before this negative test.
2. On A tap **Create encrypted synthetic record**, then **Read selected own-source lab record**. Expect durable=true and authorized own-source synthetic contents. Tap **Read selected lab record as rescuer** before provisioning; expect RESCUER_NOT_PROVISIONED. Creation is manual, not periodic sampling.
3. On A tap **Export encrypted lab envelope**. Copy it to R:
   ```powershell
   adb -s $survivorSerial pull /sdcard/Android/data/org.mrbean.harness/files/lab-envelope.bin .tooling/lab-authority/A-envelope.bin
   adb -s $rescuerSerial push .tooling/lab-authority/A-envelope.bin /sdcard/Download/mrbean-lab-envelope.bin
   ```
   On R tap **Import encrypted lab envelope** and choose that file from Downloads. Expect STORED or DUPLICATE durable=true, matching record ID/hash. **Read selected own-source lab record** must show FOREIGN_SOURCE_READ_DENIED; rescuer read must show RESCUER_NOT_PROVISIONED.
4. On R tap **Export public device proof key**. Issue its lab grant on the desktop:
   ```powershell
   adb -s $rescuerSerial pull /sdcard/Android/data/org.mrbean.harness/files/lab-device-public.der .tooling/lab-authority/R-device-public.der
   .\scripts\lab-authority.ps1 -Mode issue -DevicePublicKey .tooling/lab-authority/R-device-public.der -OutputGrant .tooling/lab-authority/R-grant.bin
   adb -s $rescuerSerial push .tooling/lab-authority/R-grant.bin /sdcard/Download/mrbean-lab-grant.bin
   ```
   This transient **TEST_ONLY grant contains a lab recipient private key**. Transfer only to its intended lab rescuer. On R tap **Import device-bound lab grant** and choose the file. Expect PROVISIONED_RESCUER. Rescuer read should now show AUTHORIZED RESCUER plus the labelled synthetic sample within about 2 seconds. No UI role flag can grant this.
5. Copy R's grant to default-survivor A and try import. Expect UNAUTHORIZED_CREDENTIAL and no newly granted role. Do not copy desktop authority keys or a valid grant for A to make this negative test pass. Remove disposable Download grant copies after import; keep desktop fixtures private.
6. Force-stop/reopen R, import/select the same envelope if necessary, inspect and read. Expect PROVISIONED_RESCUER and readable data without new provisioning. Reboot R and repeat. App restart/reboot verification is currently NOT RUN; host fixture tests do not replace it.
7. On a **disposable lab install only**, clear app data from Android Settings → Apps → MRBEAN Debug Harness → Storage → Clear storage. Reopen, import the encrypted envelope and try rescuer read: expect RESCUER_NOT_PROVISIONED. This deliberately destroys that test installation's identity/data/access; it is not a persistence repair step. Separately, Remove lab access should revoke authorization while preserving records.
8. Export A/R **lab metadata-only diagnostics** and pull the reported `lab-diagnostics.txt` file. Neither exported file nor Logcat should contain the synthetic location/battery/text. An authorized private screen may show it; ordinary Inspect/export may not. Verify the desktop packaging check also passes.
9. With one test device connected, run `.\gradlew.bat --no-daemon :harness:connectedDebugAndroidTest`. Four prepared device tests cover lifecycle/profiles, native SQLite reopen/rollback and AndroidKeyStore signing/OAEP/GCM. Record actual results; compilation is not execution.

## What passes

Foreign own-source/unprovisioned reads fail, intended device-bound grant succeeds, copied grant fails, authorization survives ordinary restart/reboot, clear/removal removes access, and relay diagnostics remain metadata-only. Only actual observed results count. G1/I2 must also be resolved before claiming final security integration.

## If it fails

Ensure both APKs and the desktop authority use the same public lab trust assets. Re-running initialize keeps existing private lab keys; do not silently replace an established authority. Check that the exported proof key came from R's current installation (data clear/uninstall changes keys). Missing/unsupported Keystore/provider or mismatched credentials fail closed. Never fix this by installing recipient private keys on all survivors.

Use **Export lab metadata-only diagnostics**, then:
```powershell
adb -s $rescuerSerial pull /sdcard/Android/data/org.mrbean.harness/files/lab-diagnostics.txt docs/evidence/phase-02-R-diagnostics.txt
adb -s $rescuerSerial logcat -d -v threadtime > docs/evidence/phase-02-R-logcat.txt
```
Report safe error code, request/profile, device/OS and step. Do not export grant/vault contents or a private database. Avoid clearing app data except the explicit disposable-install revocation check.

## What remains

G1 recipient model and I2 issuer integration are OPEN; phase gate is BLOCKED for final security, even when lab tests pass. The user's earlier foundation report verifies native Keystore/provider interoperability on A001T - 16 only. Separate-install privacy/provisioning, reboot/clear and file picker still need these manual checks. Phases3–5 now implement real sampling/service/BLE/checklist with their own pending phone gates. SOS/closure, real Wi-Fi and custom clusters are now implemented; their phone gates remain pending. Frontend/map and backend remain absent.
