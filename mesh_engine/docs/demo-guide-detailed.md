# MRBEAN live demo guide — detailed version

> The short one-page run sheet is [demo-guide.md](demo-guide.md). This page keeps the full explanations: where data is stored, every talking point, mentor questions and fixes.

Written 2026-10-25, updated the same day for the SOS and key changes (no SOS open/close or text; fixed neighbor alerts; public key at login). Every button name below is the exact text in the debug app (`org.mrbean.harness`, version 0.12.0).
Paths: engine repo = `F:\projects\capstone\mrbean\mesh_engine`, backend = `F:\projects\capstone\mrbean\Repo\MRBEAN_Capstone\online-backend`.

---

## 1. The story in one paragraph (say this first)

In a disaster, phones lose internet. MRBEAN keeps working anyway:

- Every phone quietly records the survivor's state (battery, GPS location, SOS) as small **signed, encrypted records**. Every phone encrypts with the **same app-wide public key**. Only the server and rescuers hold the matching private key; the survivor can also read their own records.
- Phones pass these records to each other over **Bluetooth (BLE) and Wi-Fi Direct**, with no internet needed. This is the "mesh".
- As soon as **any** phone reaches the internet, it uploads **everything it is carrying**: its own records and the ones it relayed for others. The server sends back a **receipt** for each record.
- An SOS carries only where the person is and their battery: no text, nothing to open or close. It spreads through the whole mesh like any record. The phone also **alerts its immediate neighbors 5 times, 60 s apart**.
- Rescuers log in and see survivors, SOS events and a heatmap. A rescuer phone receives the private key at login, so it can also **decrypt every survivor's records offline**, straight from the mesh, without the server.

---

## 2. Where is the data saved?

There are three places: the **phone**, the **server database**, and the **lab keys on the laptop**.

### 2a. On each phone (the mesh engine)

| What | Where | Encrypted? |
|---|---|---|
| Records (own + relayed from other phones) | SQLite file `phase2-lab-encrypted.sqlite` inside the app's private folder (`/data/data/org.mrbean.harness/databases/`) | **Yes.** Every record's payload is AES-256-GCM encrypted. The AES key is wrapped with the app-wide RSA-2048 public key (for the server and rescuers) and with the phone's own key (so the survivor can read their own data). Each record is also **signed** by the phone that created it. |
| Tables in that file | `streams` (one row per phone/source), `records` (the encrypted envelopes), `receipts` (proof the server got a record), `delivery_attempts` (upload retry count), `config` (store cap and similar), `conflicts` | Record payloads yes; the bookkeeping columns (IDs, hashes, sizes) are not secret |
| The phone's own identity keys (private keys) | **Android Keystore**, the phone's hardware-backed key vault. The private key never leaves the chip, not even to the app. | Yes (OS-protected) |
| Login session (server address, token, role, upload token) | Android SharedPreferences `mrbean-session` (app-private) | App-private (the OS sandbox stops other apps reading it) |
| Rescuer's offline decryption key ("sealed grant") | The private half of the app-wide key, delivered at login to a RESCUER account only. It is encrypted to that phone's own hardware key, so it is useless on any other phone | Yes |
| SOS alert counters | `config` table: `own_sos_alerts_v1` (alerts sent per own SOS, max 5), `direct_neighbor_sos_v2` (SOS heard from neighbors + alerts received) | Metadata only, no location |

**Storage limit:** by default a phone keeps at most **512 records / 4 MiB**. When full, it drops old routine records first and keeps the newest record of each survivor and every SOS ("important") record.

**Simple explanation:** the phone is a sealed mailbag. It carries letters (records) for itself and for others. Everyone can seal a letter with the shared public "lock", but only the server and rescuers have the key that opens everyone's letters. A relay phone can't read the other people's letters.

### 2b. On the server (Spring Boot + MongoDB)

Field-by-field detail of every collection, and exactly what is uploaded: [server-data-model.md](server-data-model.md).

MongoDB runs on the laptop: program `F:\programs\mongodb\7.0.14\bin\mongod.exe`, data files in `F:\programs\mongodb\data`, database name `mrbean`.

| Collection | What is inside |
|---|---|
| `users` | Accounts: name, phone, email, **hashed** password (BCrypt), role (SURVIVOR / RESCUER / ADMIN), medical info |
| `devices` | Which phone (engine identity fingerprint) belongs to which account |
| `envelopes` | **The exact encrypted records** as uploaded, plus their receipts and upload counts. This is the untouched original: proof of what arrived. |
| `observations` | The **decrypted** readings (battery, location, time), one per record. The server holds the lab recipient key, so it can open records on arrival ("online decrypt"). |
| `survivors` | One summary per survivor: latest battery, latest location, SOS count, last seen |
| `sos_events` | Every SOS: where, when, battery (no text, no open/close). The API adds how many times phones delivered it |
| `grants` | Which rescuer received an offline decryption key, and when |

**Simple explanation:** `envelopes` is the locked evidence locker. `observations`, `survivors` and `sos_events` are the readable case files the server makes for rescuers.

**Survivors cannot see any of this.** Only RESCUER/ADMIN logins can call `/api/rescuer/...`, and the role is re-checked against the database on **every** request. So removing a rescuer's role takes effect immediately.

### 2c. On the laptop (lab keys)

`F:\projects\capstone\mrbean\mesh_engine\.tooling\lab-authority` holds the TEST_ONLY lab key pairs:
- **issuer**: signs rescuer credentials (inside the grant);
- **recipient**: the **one app-wide key pair**. The public half is in every app and is also sent at login; the private half stays on the server and is handed to rescuers as a sealed grant;
- **ingest**: signs the server's receipts and health replies.

The backend reads this folder through `MRBEAN_KEY_DIR` in `.env`. The **public** halves are built into the app; the **private** halves never go in the APK or the repo. Say clearly that these are lab/test keys, and that a real deployment would keep them in an HSM or key-management service.

---

## 3. Before the mentor arrives (setup checklist, ~10 minutes)

Do these in order. Run commands in PowerShell from the backend folder unless the step says otherwise.

1. **Join both the laptop and the phones to the same Wi-Fi.** Use campus "EACCESS-M3".
   - A phone hotspot will **not** work: Windows treats it as a Private network, and the Java firewall rule only allows Public.
2. **Find the laptop IP:** `ipconfig` and read the Wi-Fi IPv4 line (today it was `172.16.40.214`; it changes).
3. **Put that IP in `.env`:** `MRBEAN_PUBLIC_URL=http://<IP>:8080/mrbean`
4. **Start MongoDB** (leave this window open):
   ```
   .\scripts\run-mongo.ps1
   ```
   If it exits straight away with code 4/100, an old run did not shut down cleanly: delete `F:\programs\mongodb\data\mongod.lock` and try again.
5. **Start the server** (a second window, leave it open):
   ```
   .\scripts\run.ps1
   ```
   Wait for "Started ...Application".
6. **Test it from the laptop:** open `http://localhost:8080/mrbean/v1/health?nonce=abc` in a browser. You should get a signed reply.
7. **Test it from the phone:** open `http://<IP>:8080/mrbean/v1/health?nonce=abc` in the phone's browser. If the laptop works but the phone doesn't, it is the firewall or network (step 1).
8. **On each phone:** open the debug app, go to **Phase 12**, type `http://<IP>:8080` and press **Save server address**.
9. **Install the current app on both phones** (version with the new SOS):
   ```
   adb -s <serial> install -r artifacts\mrbean-foundations-debug.apk
   ```
   `install -r` keeps the phone's data. For a **clean** demo (no records from earlier tests), uninstall first with `adb -s <serial> uninstall org.mrbean.harness`. This wipes that phone's MRBEAN data. You then register again in step 4.
10. Keep `.tooling\demo-accounts.txt` open privately. **Don't show it on screen.**

---

## 4. The demo run sheet (step by step, about 25 minutes)

**Roles:** **Phone A** = the Nothing Phone (survivor). **Phone B** = the Redmi (relay, later the rescuer). **Laptop** = the server, screen-shared or on a projector.

**Before you start:**
- Both phones: the app is open on the Phase 12 section, the server address is saved, and the native service is **stopped**.
- Laptop: two PowerShell windows already running `run-mongo.ps1` and `run.ps1`, plus a third window in the backend folder for commands.
- Fresh data for the demo (optional): use new email addresses. Old records stay on the server, which is fine; they show up as history.

The layout below is: **Do** = what you press, **They see** = what appears, **Say** = the explanation.

---

### Step 0: The picture (1 min, no phones)
**Do:** Show `docs/system-architecture.md` (or draw it): phones <-> mesh <-> any phone with internet -> server -> rescuers.

**Say:**
- "Three parts. The **mesh engine** on every phone collects, encrypts and passes data along. The **on-phone service layer** handles login. The **server** collects everything and shows it to rescuers."
- "The rule: the phone never waits for the internet, and never needs a person to press upload."

---

### Step 1: Phone A starts collecting (2 min)
**Do (Phone A):**
1. **Request location / notification permissions** -> allow all.
2. **Start native sampling service**.
3. Pull down the notification shade to show the MRBEAN notification.
4. Wait ~30 s, then press **Inspect native service / encrypted store**.

**They see:** service RUNNING, a record count, and record IDs and hashes. No battery or location values in plain text.

**Say:**
- "This is a foreground service, so Android won't kill it."
- "Every reading (battery, GPS, time) becomes an *envelope*. It's encrypted with AES-256, the AES key is locked with the rescuer authority's RSA public key, and the whole thing is signed by this phone's private key, which lives in the hardware Keystore."
- "Each reading has a sequence number: 1, 2, 3 ... That gives it a unique ID, which matters later for duplicates."

---

### Step 2: Phone A raises an SOS (1 min)
**Do (Phone A):** **Create SOS with current real observation**, then **Inspect SOS events / alerts sent**.

**They see:**
- the new SOS event ID;
- `alertsSent=0/5`. No neighbor is connected yet, so the first alert is waiting.

**Say:**
- "An SOS is one record: where I am and my battery, right now. No text and nothing to close. If I need help again, I press again, and that's a new SOS."
- "It's marked IMPORTANT, so it's never deleted when storage is full and it spreads first."
- "The phone will alert the phones **directly** around it exactly 5 times, 60 seconds apart. The count only goes up when a neighbor is actually there to hear it."

---

### Step 3: Go offline and use the mesh (5 min, the core of the project)
**Do:**
1. **Both phones:** airplane mode ON, then **Bluetooth ON** again (Wi-Fi off, no SIM data). Show the status bar: no internet.
2. **Phone B:** **Request Bluetooth permissions** -> allow; **Start native sampling service**.
3. Hold the phones close together. **Both:** **Inspect BLE peers / transfer**: each lists the other.
4. **Phone B:** **DEBUG sync now** (otherwise it syncs on its own every 120-180 s).
5. **Phone B:** **Inspect checklist sync / next timer** -> last session OK, number of records received.
6. **Phone B:** **Inspect native service / encrypted store** -> now **two streams**: B's own and A's.
7. **Phone B:** a "Direct neighbor raised an SOS" notification appears (once). Press **Inspect direct-neighbor SOS alerts**: A's SOS, with `alertsReceived=1`. Press it again a minute later: `alertsReceived=2`, and so on up to 5.
8. **Phone A:** **Inspect SOS events / alerts sent**: `alertsSent` goes 1/5, 2/5 … and stops at 5/5.
9. Optional: **Inspect sync mode / last session metrics** (checklist vs Merkle, bytes sent) and **Inspect cluster roles / membership / heartbeat** (who is coordinator).

**Say:**
- "No internet at all. The phones found each other over Bluetooth Low Energy."
- "Each phone sends a short list of what it has. The other phone asks only for what it's missing. Big stores use a Merkle tree to find the difference cheaply."
- "Two different things happened. The **alert** went only to the phone right next to A, 5 times, then stopped; B will never re-alert anyone. The **SOS record** travels much further: B passes it on in normal sync to its neighbors, and they to theirs, across the cluster and beyond."
- "Phone B is now carrying A's records, SOS included, but **B can't read them**. They're encrypted for the server and rescuers, not for B. B is just a mailbag."
- "Phone B also checked A's signature before storing anything, so nobody can inject fake records."

---

### Step 4: Phone A creates an account (2 min; can be done before step 3 if you like)
**Do (Phone A):**
1. Turn Wi-Fi on, on the same network as the laptop.
2. **Register account (links this phone, sets automatic upload)**: name, phone, email, password, and medical info (blood group, allergies...).
3. **Show session stored on this phone** -> role SURVIVOR, server address.
4. **Show this phone's engine identity (public keys)** -> the source fingerprint and `recipientFingerprint` (the app-wide public key, `0a0cba8a…` with the lab keys).

**Laptop:** `.\scripts\show-data.ps1 -What users` -> the new account, role SURVIVOR, with its medical info. The password isn't in the output at all: the database keeps only a BCrypt hash, and the API never returns it.

**Say:**
- "Sign-up sends the person's details **once**, over a separate JSON channel."
- "It also links this phone's key fingerprint to the account in the `devices` collection. Later, every anonymous record carrying that fingerprint gets matched to this person."
- "The login reply also contains the app's **public key**. The phone checks it is the same key built into the app before it starts uploading. A server with a different key is refused (`RECIPIENT_KEY_MISMATCH`), so data can't be redirected to an impostor server."
- "The role comes from the server database. The phone can't choose it."

---

### Step 5: Phone B reaches the internet and uploads everything (4 min, the main point)
**Do:**
1. **Phone B:** airplane mode OFF, Wi-Fi ON (laptop network). B must have registered or logged in **once before** (setup), then logged out: a phone only uploads after its first login gives it the upload address and token. "Save server address" alone is not enough.
2. Wait 30-90 s. **Phone B:** **Inspect delivery queue / receipts** (Phase 10 section). Press it again every ~20 s and watch the receipt count rise.
3. **Laptop:**
   - `.\scripts\show-data.ps1 -What sos` -> A's SOS with its location, battery, time, A's name, and `uploads: 1`;
   - `-What survivors` -> A shows up linked to the name from step 4.

**They see:** receipts on B for **A's** records; the SOS on the laptop. Last time: 94 receipts, 78 of them relayed, and the SOS was on the server in about 36 s.

**Say:**
- "B never logged in. Uploading doesn't need a login, because it's a safety function. B uploaded A's records for A."
- "Before uploading, B called the server's health check and checked that the reply was signed with the MRBEAN ingest key. A fake Wi-Fi or captive portal can't steal the data."
- "The server first stores the **encrypted** envelope (`envelopes`), then sends a signed receipt for each record. B checks the receipt and marks the record delivered."
- "Only then does the server decrypt it into `observations`, `sos_events` and `survivors`. The `devices` table links the fingerprint to the account, which gives the name and medical info."

---

### Step 6: Duplicates (2 min)
**Do:** Turn Wi-Fi on for Phone A too (it holds the same SOS). Wait, then **Phone A:** **Inspect delivery queue / receipts**.

**Laptop:**
- `.\scripts\show-data.ps1 -What stats` -> `totalSos` hasn't gone up;
- `-What sos` -> the same SOS now shows `uploads: 2`.

**Say:**
- "A and B both uploaded the same SOS, and the server still shows **one** SOS. The `uploads` number tells the rescuer how many phones delivered it."
- "Each record's ID is its phone plus sequence number, and that ID is the database key. A repeat upload just gets the **same receipt** back, and the upload counter goes up. A copy with the same ID but different content is refused as a conflict."
- "We tested 12 phones uploading the same records at the same instant. Still one copy, one receipt, correct counts."

---

### Step 7: Make Phone B a rescuer (2 min)
**Do:**
1. **Phone B:** **Register account ...** (as a second person).
2. **Laptop:** `.\scripts\set-role.ps1 -Email <B's email> -Role RESCUER`
3. **Phone B:** **Refresh role from server (RESCUER gets offline key)**, then **Show session stored on this phone** -> RESCUER.

**Say:**
- "Only an admin can make someone a rescuer, and it's stored in the database."
- "Becoming a rescuer delivers a *sealed grant*: the **private half of the app-wide key**, encrypted to B's hardware key. With it B can decrypt **every** survivor's records. Copying it to another phone is useless."

---

### Step 8: Rescuer views the data, online and offline (3 min)
**Do (Phone B):**
1. **Rescuer online: server SOS queue**, **Rescuer online: server survivors**, **Rescuer online: server stats**.
2. Airplane mode ON (offline again). Press **Rescuer offline: decrypt everything on this phone** -> it decrypts A's records it got over Bluetooth, with **no server** (last time 91/91).

**Say:** "Two paths, so rescuers see data as early as possible. Online, the server has already decrypted everything. In the field with no signal, the rescuer's phone uses the private key from its grant to decrypt what it picked up from nearby survivors' phones."

---

### Step 9: Access control (1 min)
**Do:**
1. **Phone A** (survivor): **Rescuer online: server SOS queue** -> refused (403, `FORBIDDEN_ROLE`).
2. **Laptop:** `.\scripts\set-role.ps1 -Email <B's email> -Role SURVIVOR`.
3. **Phone B:** **Rescuer online: server SOS queue** -> now refused too, with **the same login token**.

**Say:** "The role is re-read from the database on every request, so removing a rescuer takes effect immediately. Survivors see nothing from the server."

---

### Step 10: Wrap-up (1 min)
**Do:** **Log out (automatic upload keeps running)** on A, then show receipts still arriving.

**Say:** "Logging out stops *viewing*, never uploading."

Close with the numbers: 153 engine + 7 client unit tests, 30 backend tests, 7 on-phone tests, and the simulation results (section 6).

---

**Short on time?** Do steps 1, 3, 5, 6 and 8. That covers collect -> offline mesh -> automatic upload -> no duplicates -> rescuer decrypt.

---

## 5. Showing the server side directly

There is no MongoDB GUI installed (only `mongod.exe`). Options:

- **`.\scripts\show-data.ps1`** (backend folder): logs in as the admin from `.env` without printing the password, then prints `-What stats|sos|survivors|heatmap|users|all`. This is the easiest way to show the server side live.
- **REST API** by hand with PowerShell: log in as admin (credentials from `.env`; don't type them on screen), then call:
  - `GET /api/admin/users`
  - `GET /api/rescuer/survivors`
  - `GET /api/rescuer/sos`
  - `GET /api/rescuer/heatmap`
  - `GET /api/rescuer/stats`
- **Server log:** `online-backend\.tooling\server.log`, or the `run.ps1` window, shows each upload batch arriving.
- **MongoDB Compass or mongosh** can be installed to `F:\programs` if you want to show the collections visually: `envelopes` (encrypted) next to `observations` (decrypted) makes the encryption point well.

---

## 6. Other things worth showing (no phones needed)

| What | How | What it proves |
|---|---|---|
| Unit tests (engine) | `.\gradlew.bat :engine:test :client:test` from the engine repo (after `. .\scripts\env.ps1`) | Storage, crypto, sync, cluster logic tested on the laptop |
| Backend tests (30, including mesh-to-rescuer end-to-end and duplicate uploads) | `.\mvnw.cmd test` via the backend's env (`. .\scripts\env.ps1`) | The full chain: phone records → upload → decrypt → rescuer API |
| Instrumented phone tests (7) | Run on the connected phone (as done on 2026-10-24) | The same code passing on real Android 16 hardware |
| Evaluation / simulation | `docs/evaluation/evaluation.md` and the `fig-*.svg` charts (coverage, route, battery, storage cap, probes, role churn, sensitivity) | How the design behaves at scale (many phones), beyond what 2 phones can show |
| Phone calibration | `docs/evaluation/phone-calibration-results.md` | The simulation uses real measured phone numbers |
| Evidence files | `docs/evidence/phase-12-demo-summary.txt`, `phase-12-demo-phone.png`, `phase-12-device-tests*.txt` | A backup if the live demo fails |
| Architecture | `docs/system-architecture.md`, `docs/implemented_architecture.md`, `docs/decisions.md` | Design choices and trade-offs |

---

## 7. Likely mentor questions (short answers)

- **"Can a relay phone read other people's data?"** No. Records are encrypted to the app-wide public key, whose private half only the server and rescuers hold. Relays only store and forward them.
- **"Why does every phone have the same public key? Isn't that unsafe?"** A public key can only lock, never unlock, so sharing it is safe. The danger would be the private key, which never goes into the app; only rescuers receive it, sealed to their own phone.
- **"How does an SOS end?"** It doesn't need to. Each SOS is a snapshot (place, time, battery). The latest one shows where the person is now, and a new SOS is a new event.
- **"Why only 5 alerts?"** So a phone can't flood its neighbors or drain batteries. The SOS record itself still keeps spreading through the mesh.
- **"Can someone fake records?"** Every record is signed by its source phone's Keystore key, and phones and the server reject anything that fails verification.
- **"Can someone fake the server?"** No. The phone only uploads after a signed health reply from the ingest key.
- **"What if upload fails halfway?"** Each record is receipted individually; anything without a receipt is retried with the same ID; the server deduplicates.
- **"What if storage fills?"** It drops old routine readings first and never drops SOS records or the latest reading per survivor.
- **"Why does the server decrypt?"** So online rescuers see data instantly. The original encrypted envelope is kept as evidence.
- **"Is this production-ready?"** No. The keys are TEST_ONLY lab keys and the app is a debug harness. The Flutter UI integration is still pending: the engine bridge exists and compiles, but the screens aren't built.

---

## 8. Honest limits to state

- The two-phone offline hand-off has been tested in earlier phases, but the **combined two-phone offline → upload demo has not been rehearsed end to end** with Phase 12. The new 5-alert schedule has also not yet been seen between two real phones; it is covered by unit tests. Rehearse it once before the mentor.
- Hotspot networks are blocked by the laptop firewall profile (see setup step 1).
- The heatmap/profile data is available through the API; there is no rescuer dashboard UI yet.
- Lab keys are for testing only.

## 9. If something goes wrong live

| Symptom | Fix |
|---|---|
| Phone can't reach server | Check that both are on the same Wi-Fi, re-check the IP, and test the health URL in the phone browser |
| `run.ps1` fails to connect to Mongo | Start `run-mongo.ps1` first |
| Mongo exits immediately | Delete `F:\programs\mongodb\data\mongod.lock`, then restart |
| No receipts appearing | Wait one upload cycle; check the server log; make sure the server address was saved on the phone |
| Peers not found over BLE | Bluetooth on, permissions granted, service started on **both** phones, phones close together |
| Rescuer buttons give 403 | Run `set-role.ps1`, then **Refresh role from server** |
