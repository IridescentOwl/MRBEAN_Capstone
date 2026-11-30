# Demo guide — the server side

Written 2026-10-26. This is the **server half** of the live demo. The full run sheet with every phone button is `mesh_engine/docs/demo-guide.md` (in `F:\projects\capstone\mrbean\mesh_engine`); the step numbers below match it.

Roles: **Phone A** = Nothing Phone (survivor). **Phone B** = Redmi (relay, later rescuer). **Laptop** = this server, on the projector. App: debug app `org.mrbean.harness` 0.12.0, installed from `mesh_engine\artifacts\mrbean-foundations-debug.apk`.

## 0. Before the audience (about 10 minutes)

1. Laptop and both phones on the same Wi-Fi (campus "EACCESS-M3"; **not** a phone hotspot).
2. `ipconfig` → put the Wi-Fi IPv4 address into `.env`: `MRBEAN_PUBLIC_URL=http://<IP>:8080/mrbean`.
3. Window 1: `.\scripts\run-mongo.ps1` (keep open).
4. Window 2: `.\scripts\run.ps1` (keep open; wait for `Started MrbeanBackendApplication`).
5. Window 3: this folder, for the commands below.
6. Laptop browser: `http://localhost:8080/swagger-ui.html` loads. Each phone's browser: `http://<IP>:8080/swagger-ui.html` loads.
7. On each phone, in the debug app's **Phase 12** section: type `http://<IP>:8080` → **Save server address**. Then on Phone B: **Register account** once and **Log out**. A phone only starts uploading after its first register/log-in (that is when the server gives it the upload address and token); after that, uploads continue while logged out.
8. Optional clean start: see [operations.md §7](operations.md#7-reset-clean-demo). Use new email addresses for the demo accounts.
9. Keep `.tooling\demo-accounts.txt` open privately; never on screen.

Quick check that the server is answering:

```powershell
.\scripts\show-data.ps1 -What stats
```

## 1. Opening picture (say this)

"The phones work without internet; they record, encrypt and pass data to each other. This laptop is the server. It only matters once **any** phone gets internet: that phone uploads everything it carries, the server checks every record's signature, stores it once, sends back a signed receipt, and decrypts it for rescuers. Survivors can't read anything here."

## 2. Server moments in the run sheet

| Run-sheet step | Phone action | Laptop: do | Laptop: they see | Say |
|---|---|---|---|---|
| 1 — A registers | A: **Register account** | `.\scripts\show-data.ps1 -What users` | A's account, role `SURVIVOR`, medical info; no password anywhere | "Sign-up is the only time personal details travel, over this JSON channel. The password is stored only as a BCrypt hash. The phone's key fingerprint is linked to the account in `devices`." |
| 1 — key check | A: **Show this phone's engine identity** | — | `recipientFingerprint` `0a0cba8a…` | "Login also returns the app-wide public key; the phone refuses a server whose key differs, so data can't be redirected to an impostor." |
| 5 — B uploads A's data (A still offline) | B: Wi-Fi on, **not logged in** | Watch window 2: `Ingest batch from <B's IP>: N item(s)`. Then `.\scripts\show-data.ps1 -What sos` and `-What survivors` | A's SOS with location, battery, time, A's name, `uploads: 1` | "B never logged in. First it checked our signed health reply, so a fake Wi-Fi can't steal data. The server stored each encrypted record, sent a signed receipt, then decrypted it." |
| 6 — duplicates | A: airplane off, Wi-Fi on | `.\scripts\show-data.ps1 -What stats` then `-What sos` | `totalSos` unchanged; the same SOS now `uploads: 2` | "Record ID = phone + sequence number, and it's the database key. A repeat upload gets the same receipt back; the counter goes up. Tested with 12 phones uploading at the same instant: one copy." |
| 7 — make B a rescuer | B: **Register account** | `.\scripts\set-role.ps1 -Email <B's email> -Role RESCUER` | `… is now RESCUER` | "Only an admin can make a rescuer. On refresh, B's phone downloads a sealed grant: the private key, locked to B's hardware key." |
| 8 — rescuer views | B: **Rescuer online: server SOS queue / survivors / stats** | Optional: `.\scripts\show-data.ps1 -What heatmap` | Same data as on the laptop | "Online, the server has already decrypted everything. Offline, B's phone decrypts with its grant." |
| 9 — access control | A: **Rescuer online: server SOS queue** → 403; then | `.\scripts\set-role.ps1 -Email <B's email> -Role SURVIVOR` | B is now refused too, with the same login token | "The role is re-read from the database on every request, so removing a rescuer is immediate." |
| 10 — logout | A: **Log out** | Watch window 2 | Uploads keep arriving | "Logging out stops viewing, never uploading." |

## 3. Showing the database directly (optional)

- `.\scripts\show-data.ps1 -What all` prints stats, SOS, survivors, heatmap and users.
- Swagger UI (`/swagger-ui.html`): log in, **Authorize** with the token, try `/api/rescuer/survivors/{sourceFingerprint}` for one survivor's history.
- **MongoDB Compass** (installed 2026-10-26): double-click `F:\programs\mongodb-compass\Open MRBEAN database.cmd` (settings stay in `F:\programs\mongodb-compass\userdata`). First time: **Add new connection** → URI `mongodb://127.0.0.1:27017`, Authentication None, Name `MRBEAN local` → **Save & Connect**. Later: click **MRBEAN local** → **Connect**, then open the `mrbean` database. Step-by-step: `mesh_engine/docs/demo-guide.md` Appendix A.4.
- In Compass, show `envelopes` (the encrypted originals, `canonical` is binary) next to `observations` (the decrypted readings). That contrast makes the encryption point well. Field meanings: [data-model.md](data-model.md).

## 4. Numbers to quote

- 30 backend tests passing (2026-10-25), including a mesh → upload → rescuer end-to-end test and duplicate-upload tests ([testing.md](testing.md)).
- One-phone rehearsal on 2026-10-25: 94 receipts (78 of them records relayed from the other phone), SOS on the server about 36 s after upload started, offline decrypt 91/91 (`mesh_engine/docs/evidence/phase-12-demo-summary.txt`).

## 5. Honest limits to say if asked

- Lab (TEST_ONLY) keys; HTTP on the LAN; one server instance; no rate limiting.
- No rescuer dashboard UI yet — the data is in the API.
- The two-phone offline hand-off followed by upload has not been rehearsed end to end; rehearse once before the audience.

## 6. If something goes wrong

See [operations.md §8](operations.md#8-troubleshooting). The common ones: the phone can't reach `http://<IP>:8080` (network/firewall/IP changed), MongoDB not started first, a stale `mongod.lock`, and 403 on rescuer buttons (role not set or not refreshed).
