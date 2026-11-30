# MRBEAN online backend

This is the server half of MRBEAN.
- When **any** phone gets internet, its mesh engine automatically uploads every record it holds. That covers its own records and the ones it carried for other survivors. The server stores them, decrypts them, and answers each one with a signed receipt.
- Logged-in **rescuers** read the survivor list, the SOS queue and a heatmap. They also download the grant that lets their phone decrypt mesh data offline.
- Survivors never see anything from the server.

**Documentation** — start at [docs/README.md](docs/README.md):

| Document | Contents |
|---|---|
| [Architecture](docs/architecture.md) | Parts of the server and how a record travels from a phone to a rescuer |
| [Operations](docs/operations.md) | Install, `.env` reference, start/stop, scripts, reset, troubleshooting |
| [Demo guide](docs/demo-guide.md) | The server side of the live demo |
| [API reference](docs/api-reference.md) | Every endpoint, request/response and error code |
| [Data model](docs/data-model.md) | What phones upload and every MongoDB collection |
| [Security](docs/security.md) | Keys, tokens, roles, protections and limitations |
| [Testing](docs/testing.md) | The 30 tests and what each proves |
| [Decisions](docs/decisions.md) | Design decisions with reasons |
| [Backend plan](docs/backend-plan.md) | Original plan and implementation record |

Engine side (in `F:\projects\capstone\mrbean\mesh_engine\docs`): `system-architecture.md`, `engine-api.md`, `demo-guide.md`.

## Run it (laptop on the same Wi-Fi as the phones)

1. MongoDB: run `.\scripts\run-mongo.ps1` (MongoDB 7.0.14 in `F:\programs\mongodb`, data on F:). `docker compose up -d mongo` also works.
2. Copy `.env.example` to `.env` and fill in:
   - `JWT_SECRET`: 32+ random characters.
   - `MRBEAN_KEY_DIR`: the mesh engine's `.tooling/lab-authority` folder.
   - `MRBEAN_UPLOAD_TOKEN`.
   - `MRBEAN_PUBLIC_URL`: `http://<laptop Wi-Fi IP>:8080/mrbean`.
   - The `MRBEAN_ADMIN_*` values for the first admin.
3. Run `.\scripts\run.ps1`. It needs JDK 17+, or it uses the engine's project-local JDK. Swagger UI is at `http://localhost:8080/swagger-ui.html`.
4. In the app: call `setServer('http://<laptop IP>:8080')`, then register or log in. The phone is linked and uploads start on their own.
5. Promote a rescuer with `.\scripts\set-role.ps1 -Email rescuer@example.com` (or `PUT /api/admin/users/{id}/role {"role":"RESCUER"}`). On the rescuer's next login (or `refresh`), the phone downloads its sealed offline grant.

Windows firewall: allow inbound TCP 8080 on the private network, or phones cannot reach the laptop.

## Endpoints

| Path | Who | Purpose |
|---|---|---|
| `GET /mrbean/v1/health?nonce=` | phones (automatic) | Signed proof that this is the real MRBEAN server (captive portals fail it) |
| `POST /mrbean/v1/records` | phones (automatic) | Up to 8 signed, encrypted engine records; one signed receipt per record. Header `X-MRBEAN-Lab-Token` |
| `POST /api/auth/register` | anyone | Sign-up: full name, email, phone number, password, optional medical info, optional `device` (= `MeshApi.identity()`). Always SURVIVOR |
| `POST /api/auth/login` | anyone | `identifier` (email or phone) + `password` (+ `device`). Returns the token and the upload settings for the phone: server URL, upload token, and the app-wide public key (`recipientPublicKey`, `recipientFingerprint`), which the phone checks against its built-in key |
| `GET /api/auth/me` | logged in | Current account and upload settings |
| `GET /api/rescuer/survivors[?sosOnly=true]` | RESCUER, ADMIN | Latest state per phone, joined to the account (name, phone, medical). Survivors who raised an SOS first |
| `GET /api/rescuer/survivors/{sourceFingerprint}` | RESCUER, ADMIN | One survivor, their SOS events and their last 100 observations |
| `GET /api/rescuer/sos` | RESCUER, ADMIN | Every SOS, newest first: location, battery, time, person, `uploads` (times phones delivered it). An SOS has no text and no open/close |
| `GET /api/rescuer/heatmap` | RESCUER, ADMIN | One point per survivor with a known location (weight 3 if the survivor raised an SOS) |
| `GET /api/rescuer/stats` | RESCUER, ADMIN | Counts |
| `POST /api/rescuer/grant` | RESCUER, ADMIN | Body = `MeshApi.identity()` of this rescuer's phone. Returns a grant sealed to that phone (base64) |
| `GET /api/admin/users`, `PUT /api/admin/users/{id}/role`, `PUT /api/admin/users/{id}/status`, `GET /api/admin/users/{id}/devices`, `DELETE /api/admin/devices/{sourceFingerprint}` | ADMIN | Accounts and roles |

Errors are `{"success":false,"code":"UPPER_CASE_CODE","message":"..."}`.

## Tests

Run `.\mvnw.cmd test` (with JDK 17+; `. .\scripts\env.ps1` selects one).
- The tests start a throw-away embedded MongoDB, downloaded once.
- They generate fresh key pairs, and drive the engine's **own** upload client, grant vault and the phone's account manager against the running server.
- 30 tests (all passing on 2026-10-25), including `MeshToRescuerEndToEndTest`, which covers mesh diffusion → gateway upload → rescuer online and offline. Results are in `docs/backend-plan.md`.
- All caches stay on F: (`.tooling/`, set by `scripts/env.ps1`).

## Engine code used by the server

`engine-lib/` holds two jars built from the mesh engine:
- `mrbean-engine-core`: envelope codec, signatures, decryption, receipts, grants.
- `mrbean-client`: the phone's account manager, used by tests only.

After any engine change, run `.\scripts\update-engine-core.ps1`.
