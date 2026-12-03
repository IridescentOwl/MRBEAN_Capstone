# API reference

Written 2026-10-26 from the controllers (`IngestController`, `AuthController`, `RescuerController`, `AdminController`), `SecurityConfig` and `GlobalExceptionHandler`. The live, clickable version is Swagger UI: `http://<server>:8080/swagger-ui.html` (OpenAPI JSON at `/v3/api-docs`).

Base URL in the examples: `http://<laptop-ip>:8080`.

## Contents

1. [Access rules](#1-access-rules)
2. [JSON response envelope and error codes](#2-json-response-envelope-and-error-codes)
3. [Engine upload contract (`/mrbean/v1`)](#3-engine-upload-contract-mrbeanv1)
4. [Accounts (`/api/auth`)](#4-accounts-apiauth)
5. [Rescuer views and grant (`/api/rescuer`)](#5-rescuer-views-and-grant-apirescuer)
6. [Administration (`/api/admin`)](#6-administration-apiadmin)
7. [Shared objects](#7-shared-objects)

---

## 1. Access rules

| Path | Who | How it is checked |
|---|---|---|
| `/mrbean/v1/**` | Any phone (automatic) | No login. Each record carries its creator's signature. If `MRBEAN_UPLOAD_TOKEN` is set, header `X-MRBEAN-Lab-Token` must equal it (constant-time compare) |
| `/api/auth/register`, `/api/auth/login` | Anyone | — |
| `/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**` | Anyone | — |
| `/api/rescuer/**` | `RESCUER` or `ADMIN` | Login token + role |
| `/api/admin/**` | `ADMIN` | Login token + role |
| Everything else under `/api` (e.g. `/api/auth/me`) | Any logged-in account | Login token |

Login token: header `Authorization: Bearer <token>`. The token holds only the user ID and role, is signed HS256 with `JWT_SECRET`, and is valid 30 days (`JWT_EXPIRATION_MS`). **On every request the account is reloaded from MongoDB**: a role change, block or deletion applies immediately, even with an old token. A blocked/inactive account's token is ignored (→ `401`).

## 2. JSON response envelope and error codes

Every `/api/**` response:

```json
{ "success": true,  "message": "Login successful.", "data": { ... }, "timestamp": "2026-10-26T10:15:30Z" }
{ "success": false, "code": "INVALID_CREDENTIALS", "message": "Invalid email/phone or password.", "timestamp": "..." }
```

| HTTP | `code` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | A field fails validation; `message` names the field |
| 400 | `MALFORMED_REQUEST` | Body is not valid JSON for the endpoint |
| 400 | `INVALID_PHONE` | Phone has fewer than 7 or more than 15 digits after normalising |
| 400 | `INVALID_DEVICE_KEY` | A posted public key is not a valid RSA 2048–4096 key |
| 400 | `DEVICE_FINGERPRINT_MISMATCH`, `ORIGIN_FINGERPRINT_MISMATCH` | A posted fingerprint is not the SHA-256 of the posted key |
| 400 | `CANNOT_CHANGE_OWN_ACCOUNT` | An admin tried to change their own role or status |
| 401 | `UNAUTHENTICATED` | No/invalid/expired token, or the account is not active |
| 401 | `INVALID_CREDENTIALS` | Wrong email/phone or password |
| 403 | `FORBIDDEN_ROLE` | Logged in, but the role does not allow the path |
| 403 | `ACCOUNT_INACTIVE`, `ACCOUNT_BLOCKED` | Login to a non-active account |
| 404 | `NOT_FOUND` | Unknown user, survivor, device or endpoint |
| 409 | `EMAIL_ALREADY_REGISTERED`, `PHONE_ALREADY_REGISTERED`, `ACCOUNT_ALREADY_REGISTERED` | Duplicate sign-up (the last one is a simultaneous-sign-up race) |
| 409 | `DEVICE_LINKED_TO_ANOTHER_ACCOUNT` | This phone already belongs to a different account |
| 500 | `INTERNAL_ERROR` | Unexpected; details only in the server log |

The binary `/mrbean/v1` endpoints do not use this envelope (section 3).

---

## 3. Engine upload contract (`/mrbean/v1`)

Called only by the mesh engine (`HttpDeliveryAdapter`, `DeliveryRunner`). Reference implementation on the engine side: `mesh_engine/tools/LabIngestServer.java`.

**Binary encoding** (the engine's `Bytes`): `int` = 4-byte big-endian; *text* = int length + UTF-8 bytes; *field* = int length + raw bytes.

### `GET /mrbean/v1/health?nonce=<64 lower-case hex>`

| Header | `X-MRBEAN-Lab-Token: <upload token>` (if configured) |
|---|---|

| Status | Body |
|---|---|
| 200 | `application/octet-stream`: *text* `"MRBEAN-HEALTH-1:" + nonce`, then *field* RSA-SHA256 signature of that text with the **ingest** private key |
| 400 | nonce missing or not 64 hex characters |
| 401 | wrong or missing upload token |

The phone accepts the internet as "real MRBEAN" only if the signature verifies with its built-in ingest public key.

### `POST /mrbean/v1/records`

Request body (`application/octet-stream`): `int count` (1–8), then `count` × *field* canonical envelope (each ≤ 8 192 bytes). Nothing may follow.

| Status | Meaning |
|---|---|
| 200 | Per-item answers (below) |
| 400 | Malformed batch (count out of range, truncated, trailing bytes) — nothing processed |
| 401 | Wrong or missing upload token |
| 413 | Request larger than 66 416 bytes |

200 body: `int count`, then per item, in request order: *text* record ID, *text* content hash, `byte` status (0 = accepted, 1 = not accepted), *text* reason, *field* receipt (empty unless accepted).

| Reason | Status byte | Meaning | Phone does |
|---|---|---|---|
| `ACCEPTED` | 0 | Stored now, or already stored with identical content. Receipt is identical for every uploader | Verifies and stores the receipt; record counts as delivered |
| `CONFLICT` | 1 | This ID is stored with different content; first copy wins | Keeps the record; does not get a receipt |
| `INVALID_ENVELOPE` | 1 | Cannot decode, bad signature/structure, wrong recipient for an SOS, or a retired SOS closure | Not stored on the server |
| `STORAGE_UNAVAILABLE` | 1 | Database error; nothing or unknown stored | Retries next cycle with the same ID |

Receipt (engine `Receipt`): record ID, content hash, server item ID (`srv-` + first 16 ID characters), server time, signed with the ingest private key.

---

## 4. Accounts (`/api/auth`)

### `POST /api/auth/register` — public, 201

```json
{
  "fullName": "Ravi Kumar",
  "email": "ravi@example.com",
  "phoneNumber": "+91 98765 43210",
  "password": "at-least-8-chars",
  "medical": { "bloodGroup": "O+", "allergies": "penicillin", "conditions": "", "medications": "",
               "emergencyContactName": "Asha", "emergencyContactPhone": "+919800000000", "notes": "" },
  "device": { ...DeviceLinkRequest, section 7... }
}
```

| Field | Rule |
|---|---|
| `fullName` | required, ≤ 100 |
| `email` | required, valid email; stored lower-case; unique |
| `phoneNumber` | required, `+?[0-9 ()-]{7,20}`; stored as `+` and digits; 7–15 digits; unique |
| `password` | required, 8–128 characters; stored as BCrypt |
| `medical` | optional (section 7) |
| `device` | optional; links this phone in the same call. Validated **before** the account is created |

The role is always `SURVIVOR`; it cannot be chosen here. Response `data`: an `AuthResponse` (section 7). Errors: 400 `VALIDATION_FAILED`/`INVALID_PHONE`/device errors, 409 duplicates.

### `POST /api/auth/login` — public, 200

```json
{ "identifier": "ravi@example.com", "password": "...", "device": { ... optional ... } }
```

`identifier` containing `@` is treated as an email, otherwise as a phone number (normalised). Optional `device` links or re-confirms this phone (logging in on a second phone links it too). If another account already owns the phone, a survivor can still register and log in: the owner does not change and `linkedSourceFingerprint` is absent. A rescuer or admin gets 409. Response `data`: `AuthResponse`. Errors: 401 `INVALID_CREDENTIALS`, 403 `ACCOUNT_BLOCKED`/`ACCOUNT_INACTIVE`, 409 `DEVICE_LINKED_TO_ANOTHER_ACCOUNT` (rescuer or admin on another account's phone).

### `GET /api/auth/me` — logged in, 200

Current account (`user`) and `engine` settings; no new token.

---

## 5. Rescuer views and grant (`/api/rescuer`)

All require role `RESCUER` or `ADMIN`; a survivor gets 403 `FORBIDDEN_ROLE`. Times ending in `Millis` come from the **phone's** clock (may drift after long outages); `receivedAt` values come from the server's clock.

### `GET /api/rescuer/survivors[?sosOnly=true]`

One entry per phone the server has heard from: survivors who raised an SOS first, then the most recently heard from. `sosOnly=true` keeps only survivors with at least one SOS. Each item is a `Survivor` (section 7).

### `GET /api/rescuer/survivors/{sourceFingerprint}`

```json
{ "survivor": { ...Survivor... }, "sos": [ ...Sos, newest first... ], "history": [ ...up to 100 observations, newest sequence first... ] }
```

404 if the server has never heard from that phone.

### `GET /api/rescuer/sos`

Every SOS, newest first (by phone time, then server time). Each is an `Sos` (section 7) with `uploads` = how many times phones delivered it (the survivor's own phone and relays). An SOS has no text and no open/close; a new SOS is a new event.

### `GET /api/rescuer/heatmap`

One point per survivor with a known location:

```json
{ "sourceFingerprint": "…", "latitude": 13.0831, "longitude": 80.2711, "weight": 3.0, "sos": true, "fixTimeMillis": 1761380000000 }
```

`weight` is 3 if the survivor ever raised an SOS, otherwise 1.

### `GET /api/rescuer/stats`

```json
{ "survivors": 12, "survivorsWithLocation": 10, "linkedSurvivors": 9, "totalSos": 3, "storedRecords": 841, "lastReceivedAt": "2026-10-26T10:15:30Z" }
```

### `POST /api/rescuer/grant`

Body: the rescuer phone's `DeviceLinkRequest` (= `MeshApi.identity()`). The phone is linked to this rescuer (409 if it belongs to someone else), then a grant sealed to that phone's origin key is returned:

```json
{ "grantId": "…uuid…", "grant": "<base64 sealed bytes>", "deviceFingerprint": "…", "recipientFingerprint": "…", "issuedAt": "…" }
```

The app decodes `grant` and calls `MeshApi.importGrant(bytes)`. The `AccountManager` does this automatically on login/refresh for a rescuer. The grant is useless on any other phone. Each issue is logged in `grants`.

---

## 6. Administration (`/api/admin`)

All require role `ADMIN`. The first admin is created at startup from `MRBEAN_ADMIN_*` in `.env`.

| Method and path | Body | Effect |
|---|---|---|
| `GET /api/admin/users` | — | All accounts (`UserSummary`, no passwords) |
| `PUT /api/admin/users/{id}/role` | `{"role":"RESCUER"}` (`SURVIVOR`, `RESCUER`, `ADMIN`) | Changes the role; applies on the user's next request |
| `PUT /api/admin/users/{id}/status` | `{"status":"BLOCKED"}` (`ACTIVE`, `INACTIVE`, `BLOCKED`) | Blocked/inactive accounts cannot log in and their tokens stop working |
| `GET /api/admin/users/{id}/devices` | — | Phones linked to the account |
| `DELETE /api/admin/devices/{sourceFingerprint}` | — | Unlinks a phone (shared/sold phone); its survivor data becomes unlinked |

An admin cannot change their own role or status (`400 CANNOT_CHANGE_OWN_ACCOUNT`). Script shortcut: `scripts/set-role.ps1 -Email <email> -Role RESCUER`.

---

## 7. Shared objects

### `DeviceLinkRequest` (the phone's engine identity, `MeshApi.identity()`)

| Field | Format | Meaning |
|---|---|---|
| `sourceFingerprint` | 64 lower-case hex | Fingerprint on every record this phone creates; links survivor data to the account |
| `sourceLabel` | ≤ 128 | Stream label |
| `deviceFingerprint`, `devicePublicKey` | 64 hex; hex X.509 DER (100–2000 hex chars) | The phone's device key (rescuer credential is bound to it) |
| `originFingerprint`, `originPublicKey` | as above | The phone's hardware-backed origin key; grants are sealed to it |
| `deviceModel` (≤ 100), `platform` (`ANDROID`/`IOS`), `appVersion` (≤ 50) | optional | Phone details |

### `AuthResponse`

```json
{
  "token": "eyJ…", "expiresAt": "2026-11-25T10:15:30Z",
  "user": { "id": "…", "fullName": "…", "email": "…", "phoneNumber": "+91…", "role": "SURVIVOR", "accountStatus": "ACTIVE", "medical": { … } },
  "engine": { "serverUrl": "http://<ip>:8080/mrbean", "uploadToken": "…",
              "recipientPublicKey": "<hex X.509 DER>", "recipientFingerprint": "0a0cba8a…" },
  "linkedSourceFingerprint": "…"
}
```

`token`/`expiresAt` are absent in `/me`; `linkedSourceFingerprint` only when a device was sent and the phone is this account's. The phone must check `recipientFingerprint` equals its built-in key before enabling upload (`RECIPIENT_KEY_MISMATCH` on the phone otherwise).

### `MedicalInfo` (all optional)

`bloodGroup` (≤ 8), `conditions`, `medications`, `allergies`, `notes` (≤ 500 each), `emergencyContactName` (≤ 100), `emergencyContactPhone` (≤ 20).

### `Survivor`

`sourceFingerprint`, `linked` (true if the phone belongs to an account), `person` (`userId`, `fullName`, `phoneNumber`, `email`, `medical`; absent if unlinked), `batteryPercent`, `charging`, `locationState`, `latitude`, `longitude`, `accuracyMeters`, `fixTimeMillis` (last **known** location), `lastCreatedMillis`, `lastSequence`, `firstReceivedAt`, `lastReceivedAt`, `observationCount`, `sosTotal`, `lastSosCreatedMillis`.

### `Sos`

`eventId`, `sourceFingerprint`, `person`, `createdMillis`, `latitude`, `longitude`, `accuracyMeters`, `batteryPercent`, `receivedAt`, `uploads`.

### Observation (in survivor `history`)

`recordId`, `sourceFingerprint`, `sequence`, `kind` (`ROUTINE`/`SOS`), `createdMillis`, `batteryPercent`, `charging`, `locationState`, `latitude`, `longitude`, `accuracyMeters`, `fixTimeMillis`, `fixAgeMillis`, `receivedAt`.
