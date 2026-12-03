# Security

Written 2026-10-26 from `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, `KeyMaterial`, `IngestController`, `IngestService`, `DeviceService`, `GrantService` and `AdminController`.

**Level:** TEST_ONLY laboratory security, suitable for the capstone demo. Section 6 lists what a real deployment would change.

## 1. What is protected, and by what

| Asset | Threat | Protection |
|---|---|---|
| Survivor's location, battery, SOS | Read by relay phones, by anyone sniffing the network, by a fake server | Every record is encrypted on the creating phone (AES-256-GCM; key wrapped with RSA-OAEP to the app-wide recipient key and to the phone's own origin key). Only the server, granted rescuer phones and the survivor's own phone can open it |
| Record integrity | A phone or network attacker injects or alters records | Every record is signed by the creating phone's Android Keystore key. The server runs the engine's own `SosEvent.validate` before storing anything; tampered or forged records get `INVALID_ENVELOPE` and are never stored |
| Phone uploads to the wrong place | Captive portal, hotel Wi-Fi login page, impostor server | Before uploading, the phone asks for a signed health proof (`"MRBEAN-HEALTH-1:"+nonce` signed by the ingest key). It also checks the `recipientFingerprint` handed out at login against its built-in key (`RECIPIENT_KEY_MISMATCH`) |
| Proof of delivery | A server claims to have data it never stored | Receipts are signed with the ingest key and issued only after the envelope is durably stored |
| Account passwords | Database leak | BCrypt hashes; the API never returns a password |
| Survivor data on the server | Survivors or the public reading it | `/api/rescuer/**` needs role RESCUER or ADMIN; role re-read from the database on every request |
| Rescuer's offline key | Captured on the network, copied to another phone | The grant is sealed to the rescuer phone's hardware-backed origin key; only that phone's Keystore can open it |
| Linking someone else's records to my account | Claiming a stranger's phone | Posted fingerprints must equal the SHA-256 of the posted keys; a phone already linked to another account never changes owner (survivors sign in without linking it; rescuers and grants get 409); only an admin can unlink |
| Privilege escalation | A user makes themselves rescuer/admin | Sign-up always creates SURVIVOR; only `/api/admin/**` (ADMIN) changes roles; an admin cannot change their own role or status |

## 2. Keys

Three RSA key pairs, created by the mesh engine's `tools/LabAuthorityTool.java`, stored as DER files:

| File (in `MRBEAN_KEY_DIR`) | Server uses the private half to | Public half is |
|---|---|---|
| `ingest-private.der` / `ingest-public.der` | Sign health replies and receipts | Built into the app (phones pin it) |
| `recipient-private.der` / `recipient-public.der` | Decrypt uploaded records; place inside rescuer grants | Built into the app; every record is encrypted to it; returned at login |
| `issuer-private.der` / `issuer-public.der` | Sign rescuer credentials | Built into the app |

- Loaded once at startup by `KeyMaterial`. Startup **fails** if the folder is unset, a file is missing, or a public/private pair does not match — a server that cannot sign with the pinned keys would be rejected by every phone anyway.
- For the demo, `MRBEAN_KEY_DIR` points at `F:\projects\capstone\mrbean\mesh_engine\.tooling\lab-authority`. The private files must never be committed or copied into an APK (`.tooling/` is git-ignored; the engine's `verify-apk.py` checks the APK).
- One app-wide recipient key is shared by every phone. Sharing a **public** key is safe; the danger is the private half, which lives only on the server and inside sealed grants.

## 3. Login tokens (JWT)

| Property | Value |
|---|---|
| Algorithm | HS256 with `JWT_SECRET` (startup fails if shorter than 32 characters) |
| Contents | `sub` = user ID, `role`, `iat`, `exp` |
| Lifetime | 30 days (`JWT_EXPIRATION_MS`) so rescuers stay logged in through a deployment |
| Use | Only for `/api/**` (rescuer views, grant, admin, `me`). **Uploads never use it**, so an expired token never blocks delivery |
| Revocation | The filter reloads the account per request: role changes, blocks and deletion apply immediately. Changing `JWT_SECRET` logs everyone out (uploads keep working) |

Logging out on the phone deletes the token locally; it does not stop automatic upload, by design.

## 4. Upload token

`MRBEAN_UPLOAD_TOKEN` is an app-wide shared value, sent by phones as `X-MRBEAN-Lab-Token` and handed to phones at login. It is compared in constant time. If empty, it is not required.

It is **not** user authentication; it only keeps casual traffic off the ingest path. Authenticity of the data comes from the per-record signatures. Leaking it lets someone upload *validly signed* records only — which they could do anyway with their own phone.

## 5. Roles

| Role | Can |
|---|---|
| `SURVIVOR` (every new account) | Register, log in, `GET /api/auth/me`. Nothing else: survivors see no server data |
| `RESCUER` | Everything under `/api/rescuer/**`, including the offline grant |
| `ADMIN` | Everything a rescuer can, plus `/api/admin/**` (roles, status, unlink). The first admin comes from `MRBEAN_ADMIN_*` in `.env` |

## 6. Known limitations (what a real deployment would change)

| Limitation | Effect | Production answer |
|---|---|---|
| TEST_ONLY lab keys in a folder on the laptop | Anyone with the laptop has every key | Hardware security module or cloud key management; separate keys per deployment |
| One app-wide recipient key | A leaked grant (with its phone) opens every survivor's records | Per-region or per-incident recipient keys; key rotation |
| Grants cannot be revoked once on a phone | A lost rescuer phone keeps decrypt ability | `grants` audit log tells who holds one; short-lived grants and rotation |
| Plain HTTP on the LAN | Login tokens and account JSON readable on the network (records stay encrypted and signed) | TLS everywhere; the app's debug cleartext exception removed |
| No rate limiting | Brute-force logins, upload flooding | Rate limits per IP and per account; lockout |
| JWT secret and admin password in `.env` | Laptop compromise = account compromise | Secret manager; admin MFA |
| Uploads are not tied to an account | Anyone with the app can upload records signed by their own phone | Intended (relays upload for others); records remain attributable by fingerprint |

## 7. Secrets handling checklist

- `.env` is git-ignored; `.env.example` contains no values.
- `scripts/show-data.ps1` and `scripts/set-role.ps1` read the admin password from `.env` and never print it.
- Demo account passwords live in `online-backend/.tooling/demo-accounts.txt` (git-ignored). Do not show it on screen.
- The server never logs plaintext record contents; it logs record ID prefixes, counts and uploader IPs.
