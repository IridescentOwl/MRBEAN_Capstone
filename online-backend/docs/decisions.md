# Backend decisions

Written 2026-10-26, collected from `backend-plan.md`, the code and `mesh_engine/docs/decisions.md`. Each row: what was decided, why, and the consequence. Status: **IN EFFECT** unless stated.

| # | Date | Decision | Why | Consequence |
|---|---|---|---|---|
| B1 | 2026-10-24 | Keep the engine's existing three key pairs and formats; move their private halves onto the server (`MRBEAN_KEY_DIR`) | Zero engine changes; phones already pin these public keys | Security stays at the engine's TEST_ONLY level with one shared recipient key |
| B2 | 2026-10-24 | Uploads need **no user login**; authenticity comes from per-record signatures, plus an app-wide upload token header | Relays upload other people's records; survivors may be logged out; delivery is a safety function | Logging out never stops uploads; the token is not user authentication |
| B3 | 2026-10-24 | Implement exactly the engine's binary contract (`/mrbean/v1/health`, `/mrbean/v1/records`), using the engine's own code (`mrbean-engine-core` jar) | One source of truth for formats; the engine's reference server (`LabIngestServer`) already defined it | Rebuild the jar (`update-engine-core.ps1`) after every engine change |
| B4 | 2026-10-24 | Store every record once by record ID; a repeat upload gets the **same** receipt; different content under a known ID is a CONFLICT and the first copy wins | Many phones carry the same record; receipts must be stable for the engine | `uploadCount` shows how many phones delivered it |
| B5 | 2026-10-24 | Issue a receipt only after the envelope is durably stored; decrypt afterwards, and never let decryption failure cost the receipt | A receipt means "the server has it" | Failed projections are retried at startup |
| B6 | 2026-10-24 | Keep the raw encrypted envelope forever, next to the decrypted view | Evidence of exactly what arrived | Storage grows with every record |
| B7 | 2026-10-24 | "Latest" by sequence number, not phone clock; keep the last **known** location separately | Phone clocks drift during long outages; a reading without GPS must not erase the last position | Survivor view always shows a location once one was known |
| B8 | 2026-10-24 | Sign-up always creates SURVIVOR; only an ADMIN assigns roles; first admin from `.env` | Nobody can self-promote | Rescuers must be promoted before the deployment |
| B9 | 2026-10-24 | Reload the account from the database on every request | Role changes and blocks must apply immediately | One extra database read per API call |
| B10 | 2026-10-24 | Login token lifetime 30 days | Rescuers stay logged in through a deployment; uploads never use it | Revocation relies on B9, not expiry |
| B11 | 2026-10-24 | Rescuer offline grant = credential + recipient private key, **sealed to the phone's hardware origin key** | A captured grant is useless on another phone, even over plain HTTP | Grants cannot be revoked on the phone; `grants` keeps an audit log |
| B12 | 2026-10-24 | Records from phones never linked to an account are kept and shown as `linked: false` | A relay may carry a survivor whose phone never reached the server | Rescuers see anonymous survivors by fingerprint |
| B13 | 2026-10-24 | Names, phone numbers and medical info are **not** sent through the mesh; only at sign-up | Keep mesh records small and private | Offline rescuers see fingerprint, location, battery, SOS; names appear online |
| B14 | 2026-10-24 | Remove the earlier plaintext `/api/sync`, `cluster`, `dashboard` and `predictedSeverity` | Replaced by the engine contract; clusters are engine-internal; severity dropped | Old code recoverable from git history |
| B15 | 2026-10-24 | Java 17 target instead of 21 | Only JDK on the machine is the engine's JDK 17; nothing needs 21 | Runs on newer JDKs too |
| B16 | 2026-10-24 | Login/register/me return `serverUrl` and `uploadToken`; register also accepts `device` | The app never hard-codes server details; sign-up and phone linking in one step | — |
| B17 | 2026-10-25 | Counters on stored envelopes use atomic `$inc`/`$set`, never whole-document saves | Concurrent uploads lost updates (12 uploads counted as 1) | Found by `DuplicateUploadTest`; fixed |
| B18 | 2026-10-25 | Survivor counts are recomputed from stored documents, never incremented | Re-projection double-counted | Idempotent re-projection |
| B19 | 2026-10-25 | **SOS without open/close or text** (engine decision "SOS without open/close or text"): `sos_events` has no `help`/`closed*`; `/sos` lists every SOS with `uploads`; retired closures are refused at ingest; older SOS text is ignored | Simpler, harder to misuse, nothing to keep in sync | A new SOS is a new event; the latest one shows where the person is |
| B20 | 2026-10-25 | Login also returns the app-wide public key (`recipientPublicKey`, `recipientFingerprint`); the phone refuses a mismatch | Stops data being redirected to an impostor server | `RECIPIENT_KEY_MISMATCH` on the phone if keys differ |
| B21 | 2026-10-24 | Everything on F: (MongoDB, Maven cache, test downloads) | The laptop's C: drive is full | Scripts set the paths; see `operations.md` |

## Not built (deliberately, for now)

HTTPS, rate limiting, push notifications to rescuers, a rescuer dashboard UI, multiple server instances, key rotation and grant revocation. See [security.md §6](security.md#6-known-limitations-what-a-real-deployment-would-change).
