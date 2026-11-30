# MRBEAN demo — simple run sheet

One page. App: debug app 0.12.0 (`org.mrbean.harness`). Full explanations, mentor questions and fixes: [demo-guide-detailed.md](demo-guide-detailed.md).

**Phone A** = Nothing Phone (survivor) · **Phone B** = Redmi (helper, later rescuer) · **Laptop** = server

---

## Part 1 — Get ready (once, before anyone watches)

### Laptop
Open 3 PowerShell windows in `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend`.

| Window | Type | Wait for |
|---|---|---|
| 1 | `.\scripts\run-mongo.ps1` | `Waiting for connections` |
| 2 | `.\scripts\run.ps1` | `Started MrbeanBackendApplication` |
| 3 | (keep free for commands below) | — |

- If the laptop's Wi-Fi IP changed (`ipconfig`), put it in `.env` → `MRBEAN_PUBLIC_URL=http://<IP>:8080/mrbean` and restart window 2.
- To look at the data: open MongoDB Compass and connect to `mongodb://127.0.0.1:27017` (no login) — see Appendix A.4.

### Both phones
1. Same Wi-Fi as the laptop (campus "EACCESS-M3", **not** a hotspot).
2. Open the debug app → **Phase 12** section → type `http://<laptop IP>:8080` → **Save server address**.
3. Press **Request location / notification permissions**, **Request Bluetooth permissions**, **Request Wi-Fi Direct permissions** → allow everything.
4. **Phone B only:** fill in a second person's name, email, phone and password → **Register account (links this phone, sets automatic upload)** → then **Log out (automatic upload keeps running)**.
   - **Why:** "Save server address" only remembers the address. A phone starts uploading only after its **first** register or log-in, because that is when the server gives it the upload address and token. After that, uploads keep running even when logged out — which is what step 5 shows.
   - Phone A registers live in step 1.
5. Native service **stopped** for now.

Check: on each phone, Chrome opens `http://<laptop IP>:8080/swagger-ui.html`.

Detailed commands for every part of this setup (and checks): **Appendix A** at the bottom.

---

## Part 2 — The demo (about 20 minutes)

| # | Who | Press / do | You should see | Say in one line |
|---|---|---|---|---|
| 1 | A | (Wi-Fi on.) **Register account** (name, email, phone, password, medical info), then **Show this phone's engine identity** | Role SURVIVOR | "Sign-up is the only time personal details are sent." |
| 2 | A | **Start native sampling service**, wait 30 s, **Inspect native service / encrypted store** | Service RUNNING, record IDs, no readable location | "Every reading is encrypted and signed on the phone." |
| 3 | A | Airplane mode ON, then Bluetooth ON (**A is now offline and stays offline until step 6**). **Create SOS with current real observation**, then **Inspect SOS events / alerts sent** | New SOS ID, `alertsSent=0/5` | "An SOS is a snapshot: where I am and my battery." |
| 4 | B | Airplane mode ON, then Bluetooth ON. **Start native sampling service**. Hold the phones close. **DEBUG sync now**, then **Inspect native service / encrypted store** | B has **two** streams (its own + A's). B gets a "neighbor SOS" notification. On A, `alertsSent` rises to 5/5 over 5 minutes | "No internet. B carries A's data but cannot read it." |
| 5 | B | Airplane OFF, Wi-Fi ON. B stays **logged out** (it registered once in Part 1). Every 20 s: **Inspect delivery queue / receipts**. Laptop window 3: `.\scripts\show-data.ps1 -What sos` | Receipts rising on B. On the laptop: A's SOS with A's name, `uploads: 1` | "A is still offline. B — not even logged in — uploaded A's data for A." |
| 6 | A | Airplane OFF, Wi-Fi ON, wait 1 minute. Laptop: `.\scripts\show-data.ps1 -What sos` | Same SOS, now `uploads: 2` | "Two phones uploaded it; the server keeps one copy." |
| 7 | B | Laptop: `.\scripts\set-role.ps1 -Email <B's email> -Role RESCUER`. B: **Log in** (B's email + password) | Role RESCUER, `offlineRescuerAccess: true` | "Only an admin can make a rescuer." |
| 8 | B | **Rescuer online: server SOS queue**, then airplane ON and **Rescuer offline: decrypt everything on this phone** | A's SOS online; offline decrypt of A's records | "Rescuers see data online, and offline straight from the mesh." |
| 9 | A | **Rescuer online: server SOS queue** | Refused (403) | "Survivors can't read the server." |
| 10 | A | **Log out** | Uploads keep going | "Logging out never stops uploads." |

**Short on time:** do steps 1–6 and 8, and skip the talking.

**Show the database (optional, any time after step 5):** in Compass open `mrbean` → `envelopes` (the encrypted originals) next to `observations` (the decrypted readings), `sos_events`, `users`.

---

## If something goes wrong

| Problem | Fix |
|---|---|
| Phone can't open the laptop address | Same Wi-Fi? Correct IP? Laptop window 2 still running? |
| Window 1 closes at once | Delete `F:\programs\mongodb\data\mongod.lock`, run it again |
| Window 2 errors about MongoDB | Start window 1 first |
| Phones don't find each other | Bluetooth ON and service started on **both**, phones close together |
| Rescuer button says 403 | Run `set-role.ps1`, then **Refresh role from server** |
| Register says `SERVER_URL_NOT_SET` | The server address was never saved. Type `http://<laptop IP>:8080` (with `http://`, nothing after `8080`) → **Save server address** → the status must say `Saved server …` |
| Save says `SERVER_URL_INVALID` | Address typed without `http://` or with extra text; retype exactly `http://<laptop IP>:8080` |
| Register says "server unreachable" / socket exception, but the phone's browser opens the laptop | **Xiaomi/Redmi (HyperOS/MIUI) blocks the app's network.** Settings → Apps → Manage apps → MRBEAN Debug Harness → **Restrict data usage** → tick **Wi-Fi** and **Mobile data** → OK. (Or Security app → Data usage → Network access.) Check from the laptop: `adb -s <serial> shell "dumpsys netpolicy" \| Select-String "UID=<app uid>"` must not say `REJECT_ALL` |
| No receipts / nothing arrives on the laptop | The phone has never registered or logged in, so it has no upload settings. Save the server address, then **Register** or **Log in** once (log out afterwards if you like). Then wait about a minute |

Not rehearsed yet: the full two-phone run (steps 3–6). Do it once before the demo.

---

## Appendix A — Setting everything up again, step by step

Use this whenever the laptop has restarted, the network changed, or something stopped. Folders:

| What | Folder |
|---|---|
| Backend server (scripts, `.env`) | `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend` |
| Mesh engine (app APK, `adb`) | `F:\projects\capstone\mrbean\mesh_engine` |
| MongoDB database program and data | `F:\programs\mongodb` (`7.0.14\bin\mongod.exe`, data in `data\`, log in `logs\mongod.log`) |
| MongoDB Compass (data viewer) | `F:\programs\mongodb-compass` |

### A.1 Find the laptop's IP and update `.env`

The laptop's Wi-Fi address changes from day to day, and phones upload to it.

```powershell
ipconfig
```

Read **Wireless LAN adapter Wi-Fi → IPv4 Address** (on 2026-10-26 it was `172.16.43.90`). Ignore "CloudflareWARP".

Open `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend\.env` in Notepad and set:

```
MRBEAN_PUBLIC_URL=http://<that IP>:8080/mrbean
```

Leave the other lines as they are.

### A.2 Start the database (window 1)

```powershell
cd F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend
.\scripts\run-mongo.ps1
```

Ready when the window shows `MongoDB on 127.0.0.1:27017` and stays open (the log line `Waiting for connections` is in `F:\programs\mongodb\logs\mongod.log`). **Keep this window open.** If it closes at once: delete `F:\programs\mongodb\data\mongod.lock` and run it again.

Check from another window:

```powershell
Test-NetConnection 127.0.0.1 -Port 27017 -InformationLevel Quiet
```

`True` = the database is running.

### A.3 Start the server (window 2)

```powershell
cd F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend
.\scripts\run.ps1
```

Ready when it prints `Started MrbeanBackendApplication`. **Keep this window open.** Start A.2 first, otherwise it cannot reach the database. After code changes use `.\scripts\run.ps1 -Rebuild`.

Checks (window 3, same folder):

```powershell
Test-NetConnection <laptop IP> -Port 8080 -InformationLevel Quiet
.\scripts\show-data.ps1 -What stats
```

`True`, then a small table of counts = the server answers on the Wi-Fi address and can read the database. In a browser, `http://<laptop IP>:8080/swagger-ui.html` should open.

### A.4 View the data in MongoDB Compass

1. Open Compass: double-click `F:\programs\mongodb-compass\Open MRBEAN database.cmd` (keeps Compass settings on F:), or the Compass you installed yourself.
2. **First time only:** click **Add new connection** (or **+** next to Connections).
   - **URI:** `mongodb://127.0.0.1:27017`
   - **Authentication:** None (the database only listens on this laptop, so it has no login)
   - **Name:** `MRBEAN local`
   - Click **Save & Connect**.
3. **Every later time:** click the saved **MRBEAN local** connection → **Connect**.
4. In the left panel open the **`mrbean`** database:

| Collection | What it holds |
|---|---|
| `envelopes` | Records exactly as phones uploaded them, still encrypted (good to show next to `observations`) |
| `observations` | Decrypted readings: battery, location, time |
| `sos_events` | Every SOS |
| `survivors` | One summary per phone |
| `users` | Accounts (passwords only as hashes) |
| `devices` | Which phone belongs to which account |
| `grants` | Rescuer offline keys issued (audit only) |

To refresh a view after new uploads, click the refresh icon above the documents. "Connection refused" means the database (A.2) is not running.

### A.5 Phones: connect, install, point at the server

Plug both phones in with USB debugging on. In a PowerShell window:

```powershell
cd F:\projects\capstone\mrbean\mesh_engine
. .\scripts\env.ps1
adb devices -l
```

Each phone must show `device`. If one shows `unauthorized`, unlock it and tap **Allow** on the USB-debugging prompt (tick "Always allow").

Today's serials: Nothing Phone (A001T) = `00256663S003329`, Redmi Note 12 Pro (22101316I) = `qkmjpbj7jbbyv8sg`.

Install or update the app (keeps the phone's data):

```powershell
adb -s 00256663S003329 install -r artifacts\mrbean-foundations-debug.apk
adb -s qkmjpbj7jbbyv8sg install -r artifacts\mrbean-foundations-debug.apk
```

`Success` = installed. Check the version (should say `0.12.0-online-backend-lab`):

```powershell
adb -s <serial> shell dumpsys package org.mrbean.harness | Select-String versionName
```

For a **clean** phone (removes all its MRBEAN data and login), uninstall first: `adb -s <serial> uninstall org.mrbean.harness`.

Check that a phone is on Wi-Fi and can reach the server:

```powershell
adb -s <serial> shell "ip -4 addr show wlan0 | grep inet"
adb -s <serial> shell "toybox nc -w 4 <laptop IP> 8080 </dev/null && echo PORT_OPEN || echo PORT_CLOSED"
```

An `inet 172.16.…` line and `PORT_OPEN` = ready. No `inet` line = the phone's Wi-Fi is off or not connected. `PORT_CLOSED` with Wi-Fi on = different network, hotspot, or the laptop firewall.

Then, on each phone, in the debug app's **Phase 12** section: type `http://<laptop IP>:8080` → **Save server address** (Part 1 above).

### A.6 Stop everything after the demo

Press **Ctrl+C** in window 2 (server), then in window 1 (database). Close Compass. Phones: **Stop native service** in the app.
