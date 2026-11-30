# Engine app API (`org.mrbean.engine.MeshApi`)

This is the integration E1 API, added 2026-10-24. It is the one surface an app, such as the Flutter Android bridge, uses to drive the engine. It replaces the debug-only `DebugSecurity.Action` strings for production use. The debug harness keeps its own debug actions.

## Setup

1. Declare the application class. Use `org.mrbean.engine.MeshApplication` or a subclass; a Flutter app can use `class App extends MeshApplication`. It must be the `android:name` of `<application>`.
2. Add the public key assets to the app's assets as `lab/issuer-public.der`, `lab/recipient-public.der` and `lab/ingest-public.der`. Use the same files as `harness/src/debug/assets/lab/`. **Never** put private keys there.
3. Ask for runtime permissions before `start`:
   - location (fine for GPS);
   - Bluetooth scan/connect/advertise;
   - nearby Wi-Fi devices;
   - notifications.

   Also ask for the battery-optimisation exemption.
4. For HTTP to a laptop, add a network security config that permits cleartext to that host, as the harness debug build does.
5. Create the API: `MeshApi api = new MeshApi(context)`. Every call takes a `Callback(json, error)`:
   - exactly one of `json` or `error` is non-null;
   - `error` is an upper-case code;
   - callbacks run on an engine thread, so post to the UI thread.

## Calls

| Call | Result JSON | Notes / errors |
|---|---|---|
| `start(cb)` | `{"starting":true}` | NORMAL profile foreground service. `NATIVE_START_DENIED_OR_UNAVAILABLE` |
| `stop(cb)` | `{"stopping":true}` | Records are kept |
| `identity(cb)` | `{"sourceFingerprint","sourceLabel","deviceFingerprint","devicePublicKey","originFingerprint","originPublicKey","recipientFingerprint"}` | Public keys are hex of X.509 DER. Send with login. `recipientFingerprint` = the one app-wide public key this phone encrypts to; the login response carries the server's, and `AccountManager` refuses a server whose key differs (`RECIPIENT_KEY_MISMATCH`) |
| `configureServer(url, token, cb)` | `{"serverConfigured":true}` | `url` like `http://192.168.1.20:8080/mrbean`; token `[A-Za-z0-9_.-]{0,128}`. `INGEST_ENDPOINT_INVALID`, `INGEST_KEY_ASSET_MISSING`. Upload is automatic from then on |
| `clearServer(cb)` | `{"serverConfigured":false}` | Probes stop; pending records kept |
| `importGrant(bytes, cb)` | `{"rescuer":true}` | Sealed grant from the server, or a lab grant file. `UNAUTHORIZED_CREDENTIAL`, `SEALED_RECIPIENT_MISMATCH`, `DEVICE_KEY_POSSESSION_FAILED` |
| `removeRescuerAccess(cb)` | `{"rescuer":false}` | Records kept |
| `status(cb)` | `{"running","role","head","members","directPeers","records","storedBytes","pendingUpload","receipts","serverConfigured","rescuer","neighborSos","ownSos","lastUpload"}` | Metadata only; poll every 1–2 s. `role` ∈ STOPPED/ELECTING/HEAD/MEMBER. `neighborSos` = SOS events heard directly from a neighbor; `ownSos` = SOS events this phone raised |
| `sos(cb)` | `{"requested":true}` | No text, no open/close (2026-10-25): one IMPORTANT record with the current observation. It spreads through the whole mesh by sync; the phone also alerts its **directly connected** phones `NeighborSosAlerts.ALERTS` = 5 times, `ALERT_INTERVAL_MS` = 60 s apart (an alert waits until a neighbor is connected and only then counts). Press again for a new SOS. `SOS_REQUIRES_RUNNING_SERVICE` |
| `rescuerSnapshot(cb)` | `{"total":N,"items":[{"id","retained","sourceFingerprint","kind","profile","sequence","sos","eventId","plaintext"}]}` | Needs a grant: `RESCUER_NOT_PROVISIONED`. SOS first. Reads all pages at once (snapshot ≤ 512, 120 s window) |

## Decrypted text formats (the `plaintext` field, and what the server parses)

- **Routine observation** (one line of JSON):

  ```json
  {"schema":1,"data":"REAL_DEVICE_OBSERVATION","security":"TEST_ONLY_LAB_RECIPIENT","createdMillis":…,"batteryPercent":…,"charging":…,"locationState":"CACHED|UNAVAILABLE|PERMISSION_DENIED|PROVIDER_DISABLED","location":null|{"latitude","longitude","accuracyMeters","fixTimeMillis","fixAgeMillis"}}
  ```
- **SOS** (`sos:true`): the same observation JSON, taken when the SOS was raised. `eventId` = the record ID.
  SOS records from before 2026-10-25 read `TEST_ONLY REAL SOS REQUEST\n<text>\n<observation JSON>`: use the last line and ignore the text. SOS closures were retired on that date; every phone and the server now refuse them, and retained ones are skipped.
- **Harness synthetic loads** start with `TEST_ONLY SYNTHETIC`. Ignore them for real views.

The phone clock (`createdMillis`) can be wrong after long outages. Order one source's records by `sequence`.

## Server-side helpers (from `mrbean-engine-core.jar`, `gradlew :engine:engineCoreJar`)

| Purpose | Code |
|---|---|
| Decode an uploaded envelope | `EnvelopeCodec.decode(bytes)` |
| Validate an envelope | `SosEvent.validate(envelope, recipientPublic)` (signature, structure, and for SOS the app-wide recipient key) |
| Decrypt (routine or SOS) | `Crypto.open(envelope, recipientPrivate, recipientPublic)` |
| Check SOS details | `SosEvent.isEvent(e)`, `SosEvent.parse(e).eventId / .originFingerprint`, `SosEvent.current(e)` (false for a retired closure) |
| Receipt | `Receipt.issue(id, contentHash, serverItemId, serverTime, ingestPrivate).encode()` |
| Health reply body | `HttpDeliveryAdapter.healthBody(nonce)`, signed with `Crypto.sign(ingestPrivate, …)` |
| Wire formats | `tools/LabIngestServer.java`, the reference implementation |
| Rescuer grant | `RescuerVault.sealGrant(originPublic, Crypto.fingerprint(devicePublic), RescuerVault.bundle(Credential.issue(grantId, devicePublic, recipientPublic, issuerPrivate), recipientPrivate))` |
