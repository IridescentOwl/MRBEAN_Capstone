# MRBEAN Stage 1: backend validation report

Date: 2026-12-03. Flutter code was not inspected, built or changed. No application source was changed.

## 1. Verdict

**GO for frontend integration (updated 2026-12-03, after the B1 fix).** Upload, ingest, persistence, authorization
and rescuer reads behaved correctly in what was tested. Mesh sync between phones is still untested on hardware.

Stage 1 as first run was NO-GO because of B1; sections 3 and 6 record that run, and section 5 records the fix.

Public deployment is a separate gate and is **NO-GO** (section 8).

**Update (two phones):** record transfer over BLE between two real phones is now DEVICE VERIFIED, both directions,
including SOS (`evidence/two-phone-ble-sync.txt`). This supersedes the "BLE discovery" and "record transfer" rows in
section 6. Wi-Fi Direct, three-phone relay and a controlled interrupted-transfer test are still untested. With about
150 records, most sessions hit the 20 s limit and finish over later sessions. The unidentified peer seen during the
first phone run was the Nothing phone.

## 2. Baseline

- Commit `862b2ad3d1a4d1b4338212e42a011573283dd6a9` (`main`, "updated engine").
- Working tree before testing: `docs/remaining-work-requirements.md` modified, `docs/frontend-integration-requirements.md`
  untracked (both pre-existing, left alone). Stage 1 added only `docs/stage1/`.
- Tests ran on a clean clone (`F:\projects\capstone\mrbean\_stage1_verify\repo`), so uncommitted docs were not part of it.
- Toolchain: JDK 17 (Zulu), Gradle 8.11.1, MongoDB 7.0.14, borrowed from `F:\projects\capstone\mrbean\mesh_engine\.tooling`
  and `online-backend\.tooling`. That sibling engine folder has the same source as the repo (line endings differ only).

Status words: PASS, FAIL, BLOCKED, NOT TESTED, DEVICE VERIFIED (ran on real Android hardware).

## 3. Results

| Suite | Result | Passed | Failed | Skipped |
|---|---|---|---|---|
| Engine host unit tests | PASS | 152 | 0 | 1 (`SimulationReportTest`, on-demand evaluation) |
| Phone account client tests | PASS | 7 | 0 | 0 |
| Harness debug APK, test APK, lint | PASS | build ok | 0 errors | lint has 63 warnings |
| Backend `mvnw test` (embedded MongoDB) | PASS | 30 | 0 | 0 |
| Engine ↔ real server jar (host) | PASS | 59 checks | 0 | 0; plus 3 probes that found issues |
| Instrumented tests on phone | DEVICE VERIFIED | 7 | 0 | 0 |
| Phone → server flow (online, offline, recover) | upload DEVICE VERIFIED; **service stop FAIL** | uploads and recovery | crash on stop, 3 of 3 | 0 |

Not run: `:harness:connectedDebugAndroidTest` (it uninstalls the app and would have wiped data on the phone; the same
tests were run with `adb shell am instrument`), release build, evaluation rerun.

Phone: Redmi Note 12 Pro, Android 15.

## 4. Commands

```powershell
# clean clone, then toolchain variables (docs/stage1/harness/env-engine.ps1)
git clone <repo> F:\projects\capstone\mrbean\_stage1_verify\repo
# engine (in repo\mesh_engine)
.\gradlew.bat --no-daemon :engine:testDebugUnitTest :client:test :engine:engineCoreJar :client:jar :harness:assembleDebug :harness:assembleDebugAndroidTest :harness:lintDebug --continue
# backend (in repo\online-backend)
.\mvnw.cmd -B -Dmaven.repo.local=<online-backend>\.tooling\m2 test
# integration, and phone flow
powershell -File F:\projects\capstone\mrbean\_stage1_verify\it\run.ps1
powershell -File F:\projects\capstone\mrbean\_stage1_verify\it\device.ps1 -Run <run folder>
# phone instrumented tests
adb install -r -t harness-debug-androidTest.apk
adb shell am instrument -w -r org.mrbean.harness.test/androidx.test.runner.AndroidJUnitRunner
```

`mesh_engine\scripts\build.ps1` was not used: it needs `.tooling` inside the repo, creates lab keys, and does not run
the client tests.

## 5. Bugs and findings

### B1. Stopping the mesh service crashes the app (HIGH, blocker)

- Seen: `java.lang.NullPointerException` on thread `mrbean-native` at every service stop on the phone (3 of 3).
  Trace: `evidence/device-crash-trace.txt`.
- Cause: `WifiDirectTransport.disconnect()` calls `automatic.failed(selectedAddress, …)` with `selectedAddress == null`
  (`WifiDirectTransport.java:179`, and again through `drop` at `:176`). `AutomaticWifiContacts.failed` (`:22`) calls
  `TreeMap.get(null)`.
- Also reachable from the connect and socket timeouts and from the Wi-Fi state receiver (`:82`, `:111`, `:137`, `:140`),
  so a crash while running is likely too. Only the stop path was reproduced.
- **FIXED 2026-12-03** (owner approved): `expected`, `attempted` and `failed` now ignore a null address.
  New test `AutomaticWifiContactsTest.missingAddressIsIgnored` failed before the fix and passes after. Engine host
  tests: 153 pass, 1 skipped, 0 fail; client tests, APK builds and lint pass. Phone flow repeated: service stop
  clean in 3 of 3 phases, upload and recovery as before (`evidence/device-*-after-fix.txt`). Foreground service stop
  is now DEVICE VERIFIED. The timeout and Wi-Fi state paths were not triggered on hardware.
- Effect before the fix: committed records survived, but the app process dies, and cleanup after `wifi.close()` is skipped.
- Why tests missed it: no host test passes a null address; the instrumented lifecycle test uses `MeshEngine`, not the
  foreground service.

### B2. Any account can claim an unlinked phone's records (HIGH for public use)

- Reproduced: a new account sent another phone's `sourceFingerprint` with its own keys. HTTP 201. The victim's records
  then appeared under the attacker's name, and the real owner got HTTP 409.
- Cause: `DeviceService.validate` checks the device and origin keys but never proves possession of the signing key
  behind `sourceFingerprint`. Fingerprints travel openly in mesh records.
- Effect: wrong name, phone number and medical information shown to rescuers.
- Fix direction: require the signing public key plus a signature over a server challenge. Needs an engine API addition,
  so decide before the Flutter bridge freezes. An admin can unlink a device today.

### B3. Permanently rejected records can stall the upload queue (LOW to MEDIUM)

- Reproduced: 8 SOS records rejected as `CONFLICT` stayed first in the queue; a routine record behind them was never
  uploaded over 3 cycles (`DeliveryRunner` stops when a batch makes no progress).
- Needs 8 or more permanently rejected records at the head, so it is unlikely in normal use.

### B4. Failed projections are retried only at server restart (LOW)

The phone gets a receipt, the envelope is stored, and the projection is `FAILED` until the next startup. Rescuers do
not see that record meanwhile, and nothing alerts an operator.

### B5. Committed engine jar is stale (LOW)

`online-backend/engine-lib` core jar differs from a fresh build in one class, `RescuerQuery` (the fresh one adds a sort
step). The client jar matches. The B1 fix adds a second difference (`AutomaticWifiContacts`, not used by the server). Run `scripts/update-engine-core.ps1` and rerun backend tests.

### Observations that affect integration design

- The server `Survivor` view has `lastSequence` and `fixTimeMillis` but not the sequence number of the location it
  shows. Merging with offline data needs history or a new field.
- Rescuer list endpoints return everything: no paging, no "changed since".
- Only the newest 10 routine records per source are kept on a phone, so long offline periods lose older routine history.
  SOS records are protected.
- `docs/frontend-integration-requirements.md` FE-ARC-2 says all server calls go through the native `AccountManager`,
  with no Dart HTTP client. Your plan says Flutter has its own HTTPS client. **Pick one** (see roadmap, Gate 2).
- The same document says the Flutter bridge from commit `939c252` was later removed (not checked, Flutter excluded).

## 6. What was verified, by feature

"Host" means JVM tests with real SQLite and the real protocol code, without radios.

| Feature | Status | Evidence |
|---|---|---|
| Routine observation, sequence, source identity | PASS (host), DEVICE VERIFIED | `RepositoryTest`, `SamplingTest`, phone flow |
| Battery and charging | DEVICE VERIFIED | server showed battery and charging=true |
| Location with accuracy | DEVICE VERIFIED once | `CACHED`, 13.5 m; GPS versus network source not separated |
| Location age, unavailable states | PASS (host) | `SamplingTest`; missing data stayed null on the server |
| SQLite persistence, caps, protected retention | PASS (host); persistence DEVICE VERIFIED | `RepositoryTest`, restart between phone phases |
| SOS creation, encryption, signature, priority, duplicates | PASS (host); creation and upload DEVICE VERIFIED | `SosEventTest`, `HttpDeliveryTest`, integration |
| Signed handshake, fragmentation, replay protection | PASS (host) | `TransportTest` |
| BLE discovery | NOT TESTED as a check | one direct peer appeared in `status()` during the phone run; peer unidentified, no record transfer checked |
| Record transfer, duplicate suppression, store-and-forward, resume | PASS (host only) | `SyncTest`, `PersistentSyncTest`, `MerkleSyncTest`, backend e2e |
| Wi-Fi Direct bulk transfer | PASS (host framing only); radio NOT TESTED | `SocketFramesTest`, `AutomaticWifiContactsTest` |
| Heartbeat, election, head loss, battery weighting, roles | PASS (host only) | `ClusterTest`, `StrategyTest` |
| Probe coordination | PASS (host) | `ProbeCoordinatorTest` |
| Credential, grant, device binding, unauthorized denial | PASS (host); sealed grant refusal paths DEVICE VERIFIED | `SecurityTest`, `GrantFlowTest`, `BackendIntegrationTest` |
| Successful grant import and rescuer decrypt on this phone | NOT TESTED now | earlier repo evidence only (`phase-12-demo-summary.txt`, other phone) |
| Server config, health proof, batches, receipts, retry | PASS; DEVICE VERIFIED for upload and retry | integration, phone flow |
| Relay uploads another phone's records | PASS (host) | integration; earlier repo evidence on hardware |
| Foreground service start | DEVICE VERIFIED | phone flow |
| Foreground service stop | **FAIL** | B1 |
| Runtime permission prompts, notification, background, screen lock, reboot | NOT TESTED | permissions were granted by `adb` |

## 7. Backend and integration detail

### Laboratory server versus Spring ingest

| | `LabIngestServer` | Spring `/mrbean/v1` |
|---|---|---|
| Paths, binary format, token header | same | same |
| Verification | `SosEvent.validate` | same |
| Receipt signature | ingest key | same format |
| Storage | files | MongoDB `envelopes`, then projection |
| Per-item failure reasons | `CONFLICT`, `INVALID_ENVELOPE` | adds `STORAGE_UNAVAILABLE` |
| Duplicates | same receipt | same receipt, atomic `uploadCount` |

### Verified against the real server

- Health proof; wrong token and unpinned key refused.
- Register, login, device link; client-supplied `ADMIN` role ignored.
- 401 without token and 403 for survivors on rescuer routes; grant and admin routes refused to survivors; tampered and
  expired JWTs refused. Duplicate device link refused (but see B2).
- MongoDB: canonical envelope, content hash, source, sequence, receipt, upload count, projection, SOS event, survivor
  state; data and accounts survive restart; unique indexes on email and phone.
- Backend down, HTTP 500, non-MRBEAN 200 body, connection dropped after storing, tampered receipt: records stayed
  pending, then drained without duplicates.
- Invalid signature, spoofed fingerprint, altered sequence, conflicting content: refused.
- Logout kept the upload configuration; upload needs no JWT.
- Server log held no password, JWT, secret, upload token, latitude or survivor test email.

Not covered: MongoDB down while the server stays up, large data volumes, load, rate limits, concurrent logins.
The Android upload glue (`AndroidDelivery`) is covered only by the phone flow.

## 8. Security changes needed before public deployment

None were changed.

1. Fix B2 (source ownership proof).
2. HTTPS only; remove the cleartext allowance from any non-lab build.
3. Replace `TEST_ONLY_RSA_AES_V1`: one shared recipient private key decrypts every survivor. It sits unencrypted on the
   server disk and is copied into every rescuer grant.
4. Grants never expire and cannot be revoked on a phone that stays offline. Plan expiry and key rotation.
5. Upload token is one shared value given to every account; treat it as public. Add rate and size limits on ingest.
6. No login rate limit or lockout.
7. JWT lifetime is 30 days with no server-side logout (role and block changes do apply immediately).
8. Disable public Swagger; review CORS.
9. Keys and secrets from a secret store; generate new issuer, recipient and ingest keys for production.
10. Logs include the bootstrap admin email and user and device identifiers.
11. Protect MongoDB with authentication, encryption at rest and backups; decrypted survivor data is stored in it.

No private key, `.env` or password was found tracked in git; only the three public lab keys.

## 9. Physical tests still required

Two phones: BLE discovery and sync, SOS transfer, Wi-Fi Direct, interrupted transfer, head loss.
Three phones: relay from A to C through B; battery-weighted election.
One phone: permission prompts, notification, screen off for 30 minutes or more, Bluetooth off, location revoked, force
stop, reboot, low battery, outdoor GPS with network location off, upload over real Wi-Fi and mobile data, grant import
and offline decrypt.

## 10. Effect on your phone

- After the B1 fix your harness app (`org.mrbean.harness`) was updated in place on 2026-12-03; records and receipts
  were unchanged. During testing it was not reinstalled. Instrumented tests ran in it; they use their own test
  database and keys and change no server settings.
- A copy of its database was saved first: `_stage1_verify\phone-db-backup.sqlite` (encrypted records, 150 records).
  Delete it when you no longer want it.
- Temporary apps `org.mrbean.stage1` and both test APKs were uninstalled. The USB port forward was removed.
- During the temporary run another MRBEAN peer was nearby and may have been offered throwaway test records; it should
  refuse them (different keys). Not checked.
