# Data model: what the phone uploads, and how the server stores it

Copied on 2026-10-26 from the mesh engine's `docs/server-data-model.md` (written 2026-10-25 from the code) so the backend has its own copy; keep both in step. Field definitions come from `src/main/java/com/mrbean/backend/**/entity/*.java`, `IngestService` and `ProjectionService`.

Indexes: `users.email` and `users.phoneNumber` unique; `devices.userId`, `devices.deviceFingerprint`, `envelopes.sourceFingerprint`, `sos_events.sourceFingerprint`, `grants.userId` indexed; every `_id` is unique (this is what makes duplicate uploads store once). Indexes are created automatically at startup (`spring.data.mongodb.auto-index-creation: true`).
MongoDB calls tables **collections** and rows **documents**; "column" below means a field of a document. Database: `mrbean`.

---

## 1. Two separate channels from the phone

The phone talks to the server in two completely different ways:

| Channel | Who sends it | When | Format | Ends up in |
|---|---|---|---|---|
| **A. Account channel** (JSON, needs login) | On-phone service layer (`client` module: `AccountManager` → `ServerClient`) | Sign-up, login, "Refresh role", logout | JSON over HTTP, `Authorization: Bearer <JWT>` | `users`, `devices`, `grants` |
| **B. Data upload channel** (binary, no login) | Mesh engine (`DeliveryRunner` → `HttpDeliveryAdapter`), automatically | Whenever the phone has internet and has records without a receipt | Binary batch of up to 8 signed encrypted envelopes, header `X-MRBEAN-Lab-Token` | `envelopes`, then (after decryption) `observations`, `sos_events`, `survivors` |

**Why two channels?**
- Channel B must keep working even if the person is logged out, or is a *relay* uploading somebody else's records. So it doesn't use the user's login. It only needs the shared upload token, and the records prove themselves with their signatures.
- Channel A is about *who the person is*.
- The two are joined by the phone's **source fingerprint**: a SHA-256 of the phone's signing public key. It appears in both.

---

## 2. Channel B: what one uploaded record (envelope) contains

Every reading the phone takes becomes one **envelope**. The same envelope bytes travel phone → phone over the mesh and phone → server. Nobody re-packages it on the way.

| Part | Readable by anyone? | Meaning |
|---|---|---|
| `source.label` | yes | Stream name, e.g. `MRBEAN-SURVIVOR-...` |
| `source.fingerprint` | yes | SHA-256 of the creating phone's signing public key = **which survivor** |
| `source.generation` | yes | Random ID chosen when the phone's store was created (separates a reinstall from the old install) |
| `sequence` | yes | 1, 2, 3 ... per phone, never reused. **Record ID = function of (stream, sequence)** |
| `kind` | yes | `ROUTINE` (normal reading) or `IMPORTANT` (SOS) |
| `profile` | yes | `TEST_ONLY_RSA_AES_V1` (crypto scheme) |
| `recipientId` | yes | Fingerprint of the key it is encrypted for: the **one app-wide public key** (built into the app, also handed out at login) |
| `publicKey` | yes | The creator's signing public key (so anyone can check the signature) |
| `payload` | **no, encrypted** | AES-256-GCM ciphertext + 12-byte IV, plus the random AES key wrapped (RSA-OAEP) **twice**: once for the app-wide recipient key (the server and every granted rescuer hold its private half) and once for the phone's own *origin* key (so the survivor can read their own data) |
| `signature` | yes | RSA SHA-256 signature over everything above |

**Inside the encrypted payload** (only the server, a granted rescuer, or the survivor's own phone can read it):
- **Routine reading**, one line of JSON:
  ```json
  {"schema":1,"data":"REAL_DEVICE_OBSERVATION","security":"TEST_ONLY_LAB_RECIPIENT",
   "createdMillis":1761380000000,"batteryPercent":78,"charging":false,"locationState":"CACHED",
   "location":{"latitude":13.0831,"longitude":80.2711,"accuracyMeters":12.5,"fixTimeMillis":...,"fixAgeMillis":1000}}
  ```
- **SOS:** the same observation JSON, taken when the SOS was raised. No text and no open/close (since 2026-10-25). The readable SOS certificate around it says only "this phone raised an SOS".
  - SOS records from older phones (`TEST_ONLY REAL SOS REQUEST` / text / observation) are read by their last line, and the text is ignored.
  - Old closure records are refused (`INVALID_ENVELOPE`).

**Not uploaded:** names, phone numbers or medical info. Those are only sent once, over channel A at sign-up. The envelope carries only the device fingerprint, battery, location and time.

**Login (channel A) also hands out the public key:** the `engine` block of the login, register and `me` responses holds:
- `serverUrl` and `uploadToken`;
- `recipientPublicKey` (hex X.509 DER) and `recipientFingerprint`.

The phone checks that the fingerprint equals the key built into its engine before it turns uploading on (`RECIPIENT_KEY_MISMATCH` otherwise). A rescuer then receives the matching **private** key, sealed to their phone (the grant), which lets them decrypt every survivor's records offline.

**What the server returns per record:**
- record ID and content hash;
- a status (`ACCEPTED`, `CONFLICT`, `INVALID_ENVELOPE`, `STORAGE_UNAVAILABLE`);
- for `ACCEPTED`, a **receipt** signed by the ingest key. The phone verifies the receipt and saves it in its own `receipts` table, which marks the record as delivered.

---

## 3. The server collections, field by field

### 3a. `envelopes`: the exact uploaded records (the evidence locker)
One document per record ID. Written by `IngestService` before any decryption, so a receipt only goes out once the record is safely stored.

| Field | Holds | Example / note |
|---|---|---|
| `_id` (`recordId`) | Engine record ID | 64 hex chars; **duplicate protection**: one document per ID |
| `contentHash` | SHA-256 of the exact bytes | Same ID + different hash → `CONFLICT` |
| `canonical` | **The full envelope bytes, still encrypted** | Binary. Coordinates don't appear in it |
| `kind` | `ROUTINE` / `IMPORTANT` | |
| `profile` | `TEST_ONLY_RSA_AES_V1` | |
| `sourceFingerprint` | Which phone created it | Indexed |
| `sourceLabel`, `sourceGeneration`, `sequence` | Copied from the envelope header | |
| `receipt` | The signed receipt bytes | The *same* bytes go to every uploader of this record |
| `serverItem` | `srv-` + first 16 chars of the ID | Server-side reference |
| `receivedAt` | When the **first** copy arrived | |
| `firstUploaderAddress` | IP of the first phone that uploaded it | Can be a relay, not the survivor |
| `uploadCount` | How many times it was uploaded (survivor + relays) | Atomic `$inc` |
| `conflicts` | How many different-content copies were refused | Atomic `$inc` |
| `projection` | Decryption outcome | `PENDING` → `PROJECTED`; `SYNTHETIC` (test load), `UNDECRYPTABLE` (for another key), `FAILED` (retried at startup), `RETIRED` (an old SOS closure, kept but not shown) |

### 3b. `observations`: one decrypted reading per record
Written by `ProjectionService` after it decrypts with the recipient private key.

| Field | Holds |
|---|---|
| `_id` (`recordId`) | Same ID as the envelope (so re-decrypting overwrites, never duplicates) |
| `sourceFingerprint`, `sequence` | Which phone, which reading (index `sourceFingerprint + sequence desc`) |
| `kind` | `ROUTINE` or `SOS` (the reading embedded in an SOS) |
| `createdMillis` | Phone clock when taken (can be wrong after long outages, so order by `sequence`) |
| `batteryPercent`, `charging` | Battery state |
| `locationState` | `CACHED`, `UNAVAILABLE`, `PERMISSION_DENIED`, `PROVIDER_DISABLED` |
| `latitude`, `longitude`, `accuracyMeters` | GPS fix (null if none) |
| `fixTimeMillis`, `fixAgeMillis` | When the fix was taken / how old it was |
| `receivedAt` | When the server received it |

### 3c. `sos_events`: one per SOS (no open/close, no text)
| Field | Holds |
|---|---|
| `_id` (`eventId`) | SOS event ID = the SOS record's ID |
| `sourceFingerprint` | Whose SOS (indexed) |
| `sequence` | The SOS record's sequence number |
| `createdMillis`, `latitude`, `longitude`, `accuracyMeters`, `batteryPercent` | Where, when and at what battery the SOS was raised |
| `receivedAt` | When the first copy arrived |

The API adds `uploads` to each SOS: the `envelopes.uploadCount` of the same ID, i.e. how many times phones (the survivor's own and relays) delivered it. Old documents may still contain `help` or `closed*` fields. They are ignored and never returned.

### 3d. `survivors`: one summary per phone (what the rescuer list shows)
| Field | Holds |
|---|---|
| `_id` (`sourceFingerprint`) | The phone |
| `sourceLabel` | Stream label |
| `lastSequence`, `lastCreatedMillis` | Newest reading (by sequence, not clock) |
| `batteryPercent`, `charging`, `locationState` | From the newest reading |
| `locationSequence`, `latitude`, `longitude`, `accuracyMeters`, `fixTimeMillis` | Last **known** location (kept even if newer readings had no GPS) |
| `observationCount` | Number of readings (recomputed from `observations`) |
| `sosTotal` | SOS events raised by this phone |
| `lastSosCreatedMillis` | When the latest SOS was raised |
| `firstReceivedAt`, `lastReceivedAt` | First and latest arrival at the server |

### 3e. `users`: accounts (channel A)
| Field | Holds |
|---|---|
| `_id` | Account ID |
| `fullName`, `email` (unique), `phoneNumber` (unique) | Identity |
| `password` | **BCrypt hash**, never the password |
| `role` | `SURVIVOR` (default) / `RESCUER` / `ADMIN`. Only an admin can change it |
| `accountStatus` | `ACTIVE` / `INACTIVE` / `BLOCKED` (blocked accounts can't log in) |
| `medical` | `bloodGroup`, `conditions`, `medications`, `allergies`, `emergencyContactName`, `emergencyContactPhone`, `notes` |
| `createdAt`, `updatedAt`, `lastLoginAt` | Timestamps |
| `deviceModel`, `platform`, `appVersion` | Last phone used |

### 3f. `devices`: which phone belongs to which account
| Field | Holds |
|---|---|
| `_id` (`sourceFingerprint`) | The phone's data identity; **this joins `users` to `survivors`** |
| `userId` | The account |
| `sourceLabel` | Stream label |
| `deviceFingerprint`, `devicePublicKey` | The phone's device key (for mesh identity) |
| `originFingerprint`, `originPublicKey` | The phone's Keystore origin key; sealed grants are encrypted to it |
| `deviceModel`, `platform`, `appVersion`, `firstLinkedAt`, `lastSeenAt` | Phone details |

### 3g. `grants`: offline keys issued to rescuers
| Field | Holds |
|---|---|
| `_id` (`grantId`) | Grant ID |
| `userId` | The rescuer |
| `sourceFingerprint`, `deviceFingerprint`, `originFingerprint` | Which phone it was sealed to |
| `recipientFingerprint` | Which decryption key was handed out |
| `issuedAt`, `requestAddress` | When and from which IP |

The grant **itself** (the sealed key) is **not** stored; only the fact it was issued is (an audit log).

---

## 4. How one reading flows

```
Phone A takes a reading
  -> engine seals it (encrypt + sign) -> SQLite `records` on phone A
  -> mesh sync -> same bytes in phone B's `records` (B can't read it)
  -> B gets internet -> uploads batch -> server checks signature
  -> `envelopes` (encrypted, + receipt)        -> receipt back to B -> B's `receipts`
  -> decrypt with recipient key
       -> `observations` (+1 reading)
       -> `sos_events` (if SOS)
       -> `survivors` (summary updated)
Rescuer app -> /api/rescuer/survivors   = `survivors` + `devices` -> `users` (name, phone, medical)
             -> /api/rescuer/sos        = `sos_events` (newest first, + uploads)
             -> /api/rescuer/heatmap    = `survivors` last-known locations (weight 3 if the survivor raised an SOS, else 1)
```

**Joining it up:** `survivors._id` = `devices._id` (sourceFingerprint) → `devices.userId` → `users._id`. That's how an anonymous fingerprint from the mesh becomes "Ravi, blood group O+, battery 34%, at 13.08, 80.27".
