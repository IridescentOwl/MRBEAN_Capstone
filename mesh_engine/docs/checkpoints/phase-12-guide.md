# Phase 12 phone check: mesh engine + online backend

Debug app **0.12.0-online-backend-lab**. Two phones (A = survivor, B = rescuer), this laptop as the server, all on the same Wi-Fi.

Nothing here is marked PASS until you have done it and saved the evidence (screenshots or copied text).

## 0. Laptop (once per session)

Run each step in its own PowerShell window, from `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend`:

1. Start the database and keep the window open:
   ```
   .\scripts\run-mongo.ps1
   ```
2. Start the server and keep the window open:
   ```
   .\scripts\run.ps1
   ```
   Note the Wi-Fi address it prints (on 2026-10-24 it was `172.16.39.134`).
   - If it differs, edit `MRBEAN_PUBLIC_URL` in `.env` to `http://NEW-IP:8080/mrbean` and restart.
   - If Windows asks whether Java may use the network, choose **Private networks → Allow**. Phones cannot connect otherwise.
3. Install the app on both phones (USB, debugging on), from `F:\projects\capstone\mrbean\mesh_engine`:
   ```
   . .\scripts\env.ps1; adb install -r artifacts\mrbean-foundations-debug.apk
   ```
4. Check the network: on each phone, open Chrome at `http://LAPTOP-IP:8080/swagger-ui.html`.
   - The page loads → network OK.
   - It doesn't → firewall, a different Wi-Fi, or a network that blocks devices from talking to each other (common on campus Wi-Fi). Use a phone hotspot that the laptop and both phones join.

## 1. Both phones: permissions and engine

### Registration socket errors: check the actual network

On 2026-10-29, the backend and MongoDB were reachable locally, and the app had the correct laptop URL (`http://172.20.10.2:8080`). However, the Android phone on the iPhone hotspot had only IPv6 on `wlan0`, with no local IPv4 address; its TCP connection to the laptop timed out. After a Wi-Fi reconnect it automatically joined a different saved network (CSED). This is a network-path failure; no registration-code defect was established.

Select the same hotspot explicitly on the phone and laptop. Check the phone has a local IPv4 address on that hotspot before retrying. If necessary, enable the iPhone hotspot's Maximize Compatibility option and reconnect. Verify `http://LAPTOP-IP:8080/swagger-ui.html` loads on the phone, then save the server root in Phase 12 and retry registration. Matching saved server addresses does not establish that both devices are on the same network. Successful recovery remains pending a phone-to-server check.

1. Press **Request location / notification permissions** → allow, **Precise**.
2. Press **Request Bluetooth permissions** → allow.
3. Press **Request Wi-Fi Direct permissions** → allow.
4. *(Optional, proves the production path)* press **Use NORMAL profile**. It must happen before the next step.
5. Press **Start native sampling service**.

## 2. Phone A (survivor): sign up once

In the **Phase 12 - Online backend** section:

1. Server root: `http://LAPTOP-IP:8080` → **Save server address**.
2. Fill Full name, Email, Phone number, Password (8+ characters) → **Register account (links this phone, sets automatic upload)**.
   - Expect JSON with `"role": "SURVIVOR"`, `"serverConfigured": true`, `"offlineRescuerAccess": false`.
3. Wait 60 s for the first observation. Then, in Phase 6, press **Create SOS with current real observation** (no text since 2026-10-25).
4. Press **Show engine status (MeshApi)** every ~30 s.
   - Expect `pendingUpload` to drop to 0, `receipts` to rise, and `lastUpload` to contain `accepted=`. The head probes every 60 s.

## 3. Phone B (rescuer)

1. Same as 2.1–2.2 with a different email and phone number.
2. On the laptop:
   ```
   .\scripts\set-role.ps1 -Email B-EMAIL
   ```
3. On B, press **Refresh role from server (RESCUER gets offline key)** → expect `"role": "RESCUER"`, `"offlineRescuerAccess": true`.
4. Press **Rescuer online: server SOS queue** → expect A's SOS with A's name and phone.
5. Press **Rescuer online: server survivors** → expect A (and B) with battery and location.

## 4. Offline rescue (no internet)

1. On **both** phones turn Wi-Fi **off**; keep Bluetooth and location on.
2. On A, create a second SOS (a new event).
3. Keep the phones within ~1 m.
   - Wait for **Inspect checklist sync / next timer** to show a completed session, or press **DEBUG sync now** on A (DEBUG profile only).
4. On B, press **Rescuer offline: decrypt everything on this phone**.
   - Expect A's **second** SOS (location and battery; SOS has no text since 2026-10-25). It never reached the server; it came over the mesh only.

## 5. The data returns to the server through any phone

1. On B, turn Wi-Fi back **on**.
2. After about 1–2 minutes, press **Show engine status (MeshApi)** on B: `pendingUpload` → 0.
3. Press **Rescuer online: server SOS queue** on B.
   - Expect A's second SOS. **B** uploaded it, because A is still offline.

## Evidence to send back

- **Step 2:** the register JSON and two status screenshots (before/after upload).
- **Step 3:** the refresh JSON and the SOS queue.
- **Step 4:** the offline decrypt output.
- **Step 5:** the SOS queue showing the second SOS.
- The laptop server window's last 30 lines.

## Device checks (instrumented, non-destructive)

With one phone connected, install the app and test APKs with `adb install -r` and run the instrument command shown under "Results" below. Do not use `connectedDebugAndroidTest`: it uninstalls the app and wipes its data.
`BackendIntegrationTest` proves three things on the real phone:
- `MeshApi.identity()` keys match their fingerprints.
- A grant sealed to the phone opens with its hardware (AndroidKeyStore) origin key; the vault then refuses the test issuer with `UNAUTHORIZED_CREDENTIAL`.
- A box sealed to another key is refused with `SEALED_RECIPIENT_MISMATCH`.

## Results

| Date | Check | Device | Result |
|---|---|---|---|
| 2026-10-24 | `BackendIntegrationTest`, 3 tests: identity keys, sealed grant opened by the AndroidKeyStore origin key, wrong-recipient box refused, status carries no private facts | Nothing Phone (3a) Lite (A001T), Android 16, app 0.12.0 installed with `adb install -r` (data kept) | **PASS** (`OK (3 tests)`, `docs/evidence/phase-12-device-tests.txt`) |
| 2026-10-24 | Full instrumented suite, 7 tests (3 above + lifecycle + SQLite + keystore interop) | same | **PASS** (`OK (7 tests)`, `docs/evidence/phase-12-device-tests-all.txt`) |
| 2026-10-24 | Phone → laptop `172.16.39.134:8080` | phone 172.16.40.235, same /20 on "EACCESS-M3" | **BLOCKED**. The laptop pings the phone (25 ms), so devices are not isolated. Windows marks the network Public and has no inbound rule for the project's Java. The owner must allow it (step 0) |
| 2026-10-24 | Hotspot "dkj" (Private network) | both | BLOCKED: the Java firewall rule covered Public only; the devices then fell back to campus Wi-Fi, where it works |
| 2026-10-25 | Single-phone demo, steps 1–4 equivalent: register, automatic upload (94 receipts, incl. 78 records relayed from the Redmi), SOS reaching the server in ~36 s, promotion to rescuer, real grant import, offline decrypt 91/91, online SOS queue | Nothing Phone (3a) Lite, NORMAL profile, campus Wi-Fi | **PASS** (`docs/evidence/phase-12-demo-summary.txt`) |
| 2026-10-25 | All 7 instrumented tests after the SOS redesign (no open/close or text, fixed neighbor alerts, key at login): `BackendIntegrationTest` now checks the `ownSos`/`neighborSos` status keys | Nothing Phone (3a) Lite (A001T), Android 16, new APK installed with `adb install -r` (data kept) | **PASS** (`OK (7 tests)`, `docs/evidence/phase-12-sos-change-device-tests.txt`) |
| — | Two-phone offline hand-off (steps 4–6 with the Redmi) | — | NOT RUN |

Do not use `gradlew connectedDebugAndroidTest` on a phone with data you want to keep: Gradle uninstalls the app afterwards. Install with `adb install -r` and run `adb shell am instrument -w -r org.mrbean.harness.test/androidx.test.runner.AndroidJUnitRunner` instead.
