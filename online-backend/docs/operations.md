# Operations: install, configure, run, reset, troubleshoot

Written 2026-10-26 from `scripts/*.ps1`, `.env.example`, `application.yml` and `docker-compose.yml`. All commands are PowerShell, run from this folder:

```
F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend
```

The laptop's C: drive is full, so everything (JDK, Maven cache, MongoDB, test downloads) lives on F:.

## 1. Prerequisites

| Need | Where it comes from |
|---|---|
| JDK 17+ | `scripts/env.ps1` uses `JAVA_HOME` if it is 17+, otherwise the mesh engine's project-local JDK in `F:\projects\capstone\mrbean\mesh_engine\.tooling\zulu17…` |
| Maven | The wrapper `mvnw.cmd` (downloads Maven into `.tooling\m2home`) |
| MongoDB Compass (optional GUI) | `F:\programs\mongodb-compass\1.53.1`; launcher `F:\programs\mongodb-compass\Open MRBEAN database.cmd` |
| MongoDB 7.0.14 | `F:\programs\mongodb\7.0.14\bin\mongod.exe`, data `F:\programs\mongodb\data`, logs `F:\programs\mongodb\logs`. Alternative: `docker compose up -d mongo` |
| Key files | `F:\projects\capstone\mrbean\mesh_engine\.tooling\lab-authority` (`issuer`, `recipient`, `ingest` × `-public.der`/`-private.der`) |
| Engine core jar | Already in `engine-lib/`; rebuild with `scripts/update-engine-core.ps1` after engine changes |

## 2. Configuration (`.env`)

Copy `.env.example` to `.env` (git-ignored) and fill it in. `run.ps1`, `set-role.ps1` and `show-data.ps1` read it.

| Variable | Required | Default | Meaning |
|---|---|---|---|
| `MONGODB_URI` | no | `mongodb://localhost:27017/mrbean` | Database |
| `PORT` | no | `8080` | HTTP port |
| `BIND_ADDRESS` | no | `0.0.0.0` | Listen on all interfaces so phones on the Wi-Fi can connect |
| `JWT_SECRET` | **yes** | — | ≥ 32 random characters; startup fails otherwise. Changing it logs everyone out |
| `JWT_EXPIRATION_MS` | no | `2592000000` (30 days) | Login token lifetime |
| `MRBEAN_KEY_DIR` | **yes** | — | Folder with the six key files; startup fails otherwise |
| `MRBEAN_UPLOAD_TOKEN` | recommended | empty = not required | App-wide upload token (`[A-Za-z0-9_.-]`), handed to phones at login |
| `MRBEAN_PUBLIC_URL` | **yes for phones** | — | `http://<laptop Wi-Fi IP>:8080/mrbean` — what phones use for automatic upload. **Changes whenever the laptop's IP changes** |
| `MRBEAN_ADMIN_NAME`, `MRBEAN_ADMIN_EMAIL`, `MRBEAN_ADMIN_PHONE`, `MRBEAN_ADMIN_PASSWORD` | for the first admin | — | Created once at startup if the email is new (password ≥ 8) |

## 3. Start and stop

1. **Network.** Put the laptop and phones on the same Wi-Fi. Campus "EACCESS-M3" works. A phone hotspot does **not** (Windows marks it Private and the Java firewall rule allows Public only). Allow Java through Windows Firewall when asked.
2. **Laptop IP.** `ipconfig` → Wi-Fi IPv4 address. Put it into `MRBEAN_PUBLIC_URL` in `.env`.
3. **MongoDB** (window 1, keep open):
   ```powershell
   .\scripts\run-mongo.ps1
   ```
   Listens on `127.0.0.1:27017` only. Stop with Ctrl+C.
4. **Server** (window 2, keep open):
   ```powershell
   .\scripts\run.ps1
   ```
   Builds `target\mrbean-backend-0.0.1-SNAPSHOT.jar` if missing (`-Rebuild` forces it), prints the laptop's addresses, and starts. Ready when the log says `Started MrbeanBackendApplication`. Stop with Ctrl+C.
5. **Check from the laptop:** `http://localhost:8080/swagger-ui.html` loads.
6. **Check from each phone's browser:** `http://<IP>:8080/swagger-ui.html` loads. If the laptop works but the phone doesn't, it is the firewall or the network.

## 4. Scripts

| Script | Use |
|---|---|
| `scripts\env.ps1` | Dot-source (`. .\scripts\env.ps1`) to select JDK 17+ and keep Maven/test caches in `.tooling\` |
| `scripts\run-mongo.ps1 [-Root F:\programs\mongodb] [-Port 27017]` | Start MongoDB on F: |
| `scripts\run.ps1 [-Rebuild]` | Load `.env`, build if needed, start the server |
| `scripts\set-role.ps1 -Email <email> [-Role RESCUER\|SURVIVOR\|ADMIN] [-Server http://127.0.0.1:8080]` | Change an account's role using the bootstrap admin; the phone then presses **Refresh role from server** |
| `scripts\show-data.ps1 [-What survivors\|sos\|heatmap\|stats\|users\|all]` | Print what the server holds, as a rescuer sees it (logs in as the admin, never prints the password) |
| `scripts\update-engine-core.ps1 [-Engine <path>]` | Rebuild the engine core and client jars from the mesh engine and install them into `engine-lib/`. Run after every engine change, then `run.ps1 -Rebuild` |

## 5. Calling the API by hand

```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/auth/login -ContentType application/json `
  -Body (@{ identifier = 'admin@example.com'; password = '<from .env>' } | ConvertTo-Json)
$h = @{ Authorization = "Bearer $($login.data.token)" }
(Invoke-RestMethod -Uri http://localhost:8080/api/rescuer/stats -Headers $h).data
```

Or use Swagger UI: log in with `/api/auth/login`, copy `data.token`, press **Authorize**, paste it.

## 6. Logs and data

| What | Where |
|---|---|
| Server log | The `run.ps1` window (each upload batch: `Ingest batch from <ip>: N item(s)`; grants; rejections) |
| MongoDB log | `F:\programs\mongodb\logs\mongod.log` |
| Database files | `F:\programs\mongodb\data` |
| Build/test caches | `.tooling\m2`, `.tooling\m2home`, `.tooling\embedmongo` |

**MongoDB Compass 1.53.1** (GUI) is installed portably in `F:\programs\mongodb-compass\1.53.1` (official `mongodb-js/compass` GitHub release; SHA-256 checked against the digest GitHub publishes). Open it with `F:\programs\mongodb-compass\Open MRBEAN database.cmd`, which keeps Compass settings in `F:\programs\mongodb-compass\userdata` (not on C:). Connect with **Add new connection** → URI `mongodb://127.0.0.1:27017`, Authentication **None** (MongoDB listens only on this laptop and has no login), Name `MRBEAN local` → **Save & Connect**; afterwards pick the saved connection. Open the `mrbean` database. (Passing the URI on the command line made Compass 1.53.1 show an Error window, so the launcher no longer does.) MongoDB must be running (window 1). `mongosh` is not installed.

## 7. Reset (clean demo)

Old data is harmless (it shows as history). For a completely clean server:

1. Stop the server (Ctrl+C).
2. With MongoDB running, drop the database: in Compass, hover the `mrbean` database, click the trash icon and type `mrbean` to confirm. Or stop MongoDB and delete the contents of `F:\programs\mongodb\data` (**this deletes all MRBEAN server data permanently**).
3. Start MongoDB and the server again; the bootstrap admin is recreated.

Phones keep their own data and receipts. For a clean phone, uninstall the app (`adb uninstall org.mrbean.harness`), which wipes its MRBEAN data.

## 8. Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `run.ps1`: `Missing .env` | No `.env` | Copy `.env.example` to `.env` and fill it in |
| Startup: `JWT_SECRET must be set to at least 32 characters` | Secret empty/short | Set a 32+ character `JWT_SECRET` |
| Startup: `MRBEAN_KEY_DIR is not set` / `Cannot load MRBEAN keys … missing …` / `public and private keys do not match` | Wrong key folder | Point `MRBEAN_KEY_DIR` at `mesh_engine\.tooling\lab-authority` |
| Startup: cannot connect to MongoDB | MongoDB not running | Start `run-mongo.ps1` first |
| `run-mongo.ps1` exits at once (code 4/100) | Unclean previous shutdown | Delete `F:\programs\mongodb\data\mongod.lock`, retry |
| Port 8080 in use | Another server instance | Close the old window, or set `PORT` |
| Phone browser cannot open `http://<IP>:8080` | Firewall, different network, hotspot, or IP changed | Same campus Wi-Fi; allow Java; re-check `ipconfig` and `MRBEAN_PUBLIC_URL`; restart the server |
| Phone shows `AUTH_REJECTED` on probe | Upload token differs | Log in again on the phone (it receives the token), or align `MRBEAN_UPLOAD_TOKEN` |
| Phone shows `SERVICE_UNAVAILABLE` / probe fails | Wrong URL or server keys differ from the app's pinned keys | Check the saved server address; use the lab keys the APK was built with |
| Phone refuses login with `RECIPIENT_KEY_MISMATCH` | Server's recipient key is not the one built into the app | Use the matching key folder |
| No receipts on the phone | No probe success yet, or nothing pending | Wait one cycle (about a minute); check the server log for `Ingest batch` |
| Rescuer endpoints return 403 `FORBIDDEN_ROLE` | Account is SURVIVOR | `set-role.ps1 -Email … -Role RESCUER`, then **Refresh role from server** on the phone |
| Rescuer login or grant returns 409 `DEVICE_LINKED_TO_ANOTHER_ACCOUNT` | That phone belongs to another account (survivors can still sign in on it; its records stay with the owner) | Use the owner account, or an admin unlinks it (`DELETE /api/admin/devices/{fingerprint}`) |
| Tests stall on network | Windows IPv6 address selection | `env.ps1` sets `-Djava.net.preferIPv4Stack=true`; always dot-source it first |
