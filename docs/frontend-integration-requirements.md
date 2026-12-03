# MRBEAN frontend integration: requirements specification

Version 1, 30 November 2026. Audience: the team building the Flutter app in `Frontend/`.

This document says **what** the app must do to work with the mesh engine and the online backend, and to show
survivor data and SOS alerts. It does not prescribe code. Field names, method names and error codes are the real
ones from the current code, so they can be used directly.

Related documents:
- [remaining-work-requirements.md](remaining-work-requirements.md): the whole-project list (repo, backend, engine, testing). IDs `R-…` refer to it.
- [mesh_engine/docs/engine-api.md](../mesh_engine/docs/engine-api.md): engine calls and record formats.
- [mesh_engine/docs/system-architecture.md](../mesh_engine/docs/system-architecture.md): how engine, app and server fit together.
- [online-backend/docs/api-reference.md](../online-backend/docs/api-reference.md): server endpoints.

Priority: **P0** needed for the end-to-end demo, **P1** needed for a complete product, **P2** later.
"Must" = required; "should" = expected unless there is a reason not to.

---

## 1. Current state (starting point)

- `Frontend/` contains the new UI (commit `e4b3461`) but **no connection to the engine or server**. The bridge that
  existed in commit `939c252` was removed (see R-REP-3 … R-REP-5).
- All data on screen is hardcoded. Login stores whatever role the user picks. SOS only shows a dialog.
- The engine (0.12, now in `mesh_engine/`) and the backend already provide everything below except the items marked
  "needs backend" or "needs engine".

---

## 2. Architecture the app must follow

```
Screens (views/)  ──watch──>  View models (viewmodels/, Provider ChangeNotifier)
                                   │
                                   ▼
                         Repositories / services (data/, core/services/)
                     ┌─────────────┴──────────────┐
                     ▼                            ▼
            MrbeanEngine (Dart)            Local cache (Hive)
                     │  MethodChannel "org.mrbean/engine", JSON strings
                     ▼
   Android: MainActivity bridge ──> MeshApi (engine)  and  AccountManager (server login, rescuer reads)
```

| ID | Pri | Requirement |
|---|---|---|
| FE-ARC-1 | P0 | Screens must not call the MethodChannel directly. Only `lib/mrbean/mrbean_engine.dart` talks to the channel; everything else goes through view models and repositories. |
| FE-ARC-2 | P0 | All server access goes through the native `AccountManager` (via the bridge). The app must **not** add its own HTTP client for `/api/**`, so the token, server URL and device linking stay in one place. |
| FE-ARC-3 | P0 | Every bridge result is a JSON string decoded into a typed Dart model (§4). No `Map<String, dynamic>` reaches a widget. |
| FE-ARC-4 | P0 | Bridge errors arrive as `MrbeanException(code, message)`. View models must turn codes into user messages using the table in §11. |
| FE-ARC-5 | P0 | Long work (rescuer snapshot parsing, merging) runs off the UI thread (`compute`/isolate) when there are more than about 100 items. |
| FE-ARC-6 | P1 | Remove `core/services/auth_service.dart` or turn it into a thin cache of `session()`. The role must never come from user input. |

---

## 3. Bridge contract (MethodChannel `org.mrbean/engine`)

Restore the Kotlin bridge (`MainActivity.kt`, `EngineBridge.kt`, `MrbeanApplication.kt`) and the Dart wrapper
from commit `939c252` (R-REP-3, R-REP-4). The app relies on this exact contract:

| Dart call | Native target | Arguments | Result (JSON) | Typical errors |
|---|---|---|---|---|
| `requestPermissions()` | runtime permissions | none | `{granted, missing:[permission names]}` | `PERMISSION_REQUEST_REPLACED` |
| `openBatterySettings()` | system settings | none | `{opened:true}` | none |
| `start()` | `MeshApi.start` | none | `{starting:true}` | `NATIVE_START_DENIED_OR_UNAVAILABLE` |
| `stop()` | `MeshApi.stop` | none | `{stopping:true}` | none |
| `status()` | `MeshApi.status` | none | see `MeshStatus` §4.2 | none (metadata only) |
| `sos()` | `MeshApi.sos` | none | `{requested:true}` | `SOS_REQUIRES_RUNNING_SERVICE` |
| `rescuerSnapshot()` | `MeshApi.rescuerSnapshot` | none | `{total, items:[…]}` §4.4 | `RESCUER_NOT_PROVISIONED` |
| `setServer(baseUrl)` | stored in app prefs | `baseUrl` = `http(s)://host:port` | `{baseUrl}` | `SERVER_URL_INVALID` |
| `register(...)` | `AccountManager.register` | `fullName, email, phoneNumber, password, medical?` | `LoginResult` §4.1 | `EMAIL_ALREADY_REGISTERED`, `PHONE_ALREADY_REGISTERED`, `VALIDATION_FAILED`, `SERVER_UNREACHABLE`, `SERVER_URL_NOT_SET`, `RECIPIENT_KEY_MISMATCH` |
| `login(identifier, password)` | `AccountManager.login` | email **or** phone, password | `LoginResult` | `INVALID_CREDENTIALS`, `ACCOUNT_<STATUS>`, `SERVER_UNREACHABLE`, `RECIPIENT_KEY_MISMATCH` |
| `refresh()` | `AccountManager.refresh` | none | `LoginResult` | `NOT_LOGGED_IN`, `SERVER_UNREACHABLE` |
| `logout(removeAccess)` | `AccountManager.logout` | bool | `{loggedIn:false}` | none |
| `session()` | `AccountManager.sessionJson` (offline) | none | `{loggedIn, role, user, expiresAt}` | `SERVER_URL_NOT_SET` (see FE-BRG-3) |
| `rescuerSurvivors(sosOnly)` | `GET /api/rescuer/survivors[?sosOnly=true]` | bool | `[Survivor]` §4.5 | `NOT_LOGGED_IN`, `SERVER_UNREACHABLE`, 403 for survivors |
| `rescuerSurvivor(fp)` | `GET /api/rescuer/survivors/{fp}` | 64-hex fingerprint | `SurvivorDetail` | `NOT_FOUND` |
| `rescuerSos()` | `GET /api/rescuer/sos` | none | `[Sos]` newest first | as above |
| `rescuerHeatmap()` | `GET /api/rescuer/heatmap` | none | `[HeatPoint]` | as above |
| `rescuerStats()` | `GET /api/rescuer/stats` | none | `Stats` | as above |

| ID | Pri | Requirement |
|---|---|---|
| FE-BRG-1 | P0 | Restore `build.gradle.kts` (`minSdk = maxOf(23, flutter.minSdkVersion)`, `implementation(files("libs/mrbean-engine.aar"))`, `implementation(files("libs/mrbean-client.jar"))`), `AndroidManifest.xml` (`android:name=".MrbeanApplication"`, `android:networkSecurityConfig="@xml/network_security_config"`), `res/xml/network_security_config.xml` and `assets/lab/*-public.der`. |
| FE-BRG-2 | P0 | Regenerate the `.aar`, client `.jar` and public keys with `mesh_engine/scripts/export-for-flutter.ps1` from engine 0.12, using the same lab keys as the server. |
| FE-BRG-3 | P0 | `session()` must work before a server is set. Today `account()` throws `SERVER_URL_NOT_SET` when no URL is saved; the bridge must answer `session()` from `PreferencesSession` without needing the URL, returning `{loggedIn:false}` on first launch. |
| FE-BRG-4 | P1 | Add `identity()` to the Dart wrapper (the native side already supports it) so the profile can show the phone's fingerprint. |
| FE-BRG-5 | P1 | The Dart wrapper's rescuer methods must keep the path whitelist of `AccountManager.rescuer` (`survivors`, `survivors/{64 hex}`, `survivors?sosOnly=true|false`, `sos`, `heatmap`, `stats`). |
| FE-BRG-6 | P2 | Optional native-to-Dart event stream (EventChannel) for status changes instead of polling; only after R-ENG-2. |

---

## 4. Data models

All models are immutable, built with `fromJson`, and tolerate missing fields (the server omits nulls).

### 4.1 Session and account

| Model | Fields | Source |
|---|---|---|
| `LoginResult` | `loggedIn`, `role` (`SURVIVOR`/`RESCUER`/`ADMIN`), `user` (`UserSummary`), `serverConfigured`, `offlineRescuerAccess` | `login`, `register`, `refresh` |
| `Session` | `loggedIn`, `role`, `user`, `expiresAt` | `session()` (offline) |
| `UserSummary` | `id`, `fullName`, `email`, `phoneNumber`, `role`, `accountStatus`, `medical` | server user |
| `MedicalInfo` | `bloodGroup` (≤8), `conditions` (≤500), `medications` (≤500), `allergies` (≤500), `emergencyContactName` (≤100), `emergencyContactPhone` (≤20), `notes` (≤500) | sign-up and server |

A user is treated as a rescuer when `role` is `RESCUER` or `ADMIN`.

### 4.2 Mesh status (`status()`)

| Field | Type | Meaning / UI use |
|---|---|---|
| `running` | bool | Mesh on/off indicator. |
| `role` | `STOPPED` / `ELECTING` / `HEAD` / `MEMBER` | "Coordinator" / "Member" / "Joining…" label. |
| `head`, `members` | string / int | Coordinator ID and cluster size ("5 phones in your group"). |
| `directPeers` | int | "Nearby phones". |
| `records` | int | Records this phone carries. |
| `storedBytes` | int | Storage use in profile. |
| `pendingUpload` | int | "Waiting to upload". |
| `receipts` | int | Records confirmed by the server. |
| `serverConfigured` | bool | Upload set up (after first login). |
| `rescuer` | bool | Rescuer offline access ready. |
| `neighborSos` | int (count) | SOS events heard directly from neighbours (survivor alert trigger). |
| `ownSos` | int (count) | SOS events this phone raised. |
| `lastUpload` | string (may be empty/null) | Last upload description from the service; show as "Last upload …". Parse defensively. |

Types are as built in `MeshApi.status()` (`bool`/`number`/`pair` helpers): counts are numbers, `role`, `head`
and `lastUpload` are strings.

### 4.3 Observation (decrypted record plaintext)

Parsed from the `plaintext` string of a rescuer snapshot item:

```
{"schema":1,"data":"REAL_DEVICE_OBSERVATION","security":"TEST_ONLY_LAB_RECIPIENT","createdMillis":…,
 "batteryPercent":…,"charging":…,"locationState":"CACHED|UNAVAILABLE|PERMISSION_DENIED|PROVIDER_DISABLED",
 "location":null|{"latitude","longitude","accuracyMeters","fixTimeMillis","fixAgeMillis"}}
```

| ID | Pri | Requirement |
|---|---|---|
| FE-DAT-1 | P0 | If `plaintext` starts with `TEST_ONLY SYNTHETIC`, drop the item. |
| FE-DAT-2 | P0 | If it starts with `TEST_ONLY REAL SOS REQUEST` (records from before 25 Oct 2026), parse only the **last line** as the observation. |
| FE-DAT-3 | P0 | Unknown `schema` or unparseable text: keep the item as "unreadable record" for counts, never crash. |
| FE-DAT-4 | P0 | `location == null` means no position in this record; the survivor keeps the last known position (FE-MRG-3). |

### 4.4 Offline snapshot item (`rescuerSnapshot().items[]`)

`id`, `retained`, `sourceFingerprint`, `kind`, `profile`, `sequence`, `sos` (bool), `eventId` (SOS only), `plaintext`.
Items come **SOS first**; at most 512 per snapshot.

### 4.5 Server views (`/api/rescuer/*`)

| Model | Fields |
|---|---|
| `Person` | `userId`, `fullName`, `phoneNumber`, `email`, `medical` (absent when the phone is not linked to an account) |
| `Survivor` | `sourceFingerprint`, `linked`, `person`, `batteryPercent`, `charging`, `locationState`, `latitude`, `longitude`, `accuracyMeters`, `fixTimeMillis`, `lastCreatedMillis`, `lastSequence`, `firstReceivedAt`, `lastReceivedAt`, `observationCount`, `sosTotal`, `lastSosCreatedMillis` |
| `Sos` | `eventId`, `sourceFingerprint`, `person`, `createdMillis`, `latitude`, `longitude`, `accuracyMeters`, `batteryPercent`, `receivedAt`, `uploads` |
| `HeatPoint` | `sourceFingerprint`, `latitude`, `longitude`, `weight` (3 = has raised an SOS, else 1), `sos`, `fixTimeMillis` |
| `SurvivorDetail` | `survivor`, `sos` (list), `history` (observations: `recordId`, `sequence`, `kind`, `createdMillis`, `batteryPercent`, `charging`, `locationState`, `latitude`, `longitude`, `accuracyMeters`, `fixTimeMillis`, `fixAgeMillis`, `receivedAt`) |
| `Stats` | `survivors`, `survivorsWithLocation`, `linkedSurvivors`, `totalSos`, `storedRecords`, `lastReceivedAt` |

`Instant` fields arrive as ISO-8601 strings; `…Millis` fields are epoch milliseconds.

### 4.6 App-side merged models (what screens display)

| Model | Fields | Notes |
|---|---|---|
| `SurvivorView` | `fingerprint`, `displayName` (name or "Survivor ·" + first 6 hex), `person?`, `latest` observation, `lastKnownLocation?` (+ its time), `batteryTrend` (last n readings), `sosCount`, `lastSosAt?`, `sources` (`mesh`, `server`), `lastSeenAt` | One per `sourceFingerprint`. |
| `SosView` | `eventId`, `fingerprint`, `displayName`, `person?`, `raisedAt`, `location?`, `accuracyMeters?`, `batteryAtSos?`, `sources`, `uploads?`, `firstSeenByThisPhoneAt`, `triageState` | One per `eventId`. |
| `TriageState` | `OPEN`, `EN_ROUTE`, `RESCUED`, `FALSE_ALARM` + `updatedAt` | Local until the backend supports it (R-BE-1). |

---

## 5. Merge, freshness and caching rules

| ID | Pri | Requirement |
|---|---|---|
| FE-MRG-1 | P0 | Survivors are keyed by `sourceFingerprint`; SOS by `eventId` (offline `eventId` = server `eventId`). The same item from mesh and server is shown **once**, with both sources listed. |
| FE-MRG-2 | P0 | "Latest" per survivor = highest `sequence` (offline) / `lastSequence` (server). Never order by phone timestamps (phone clocks drift during outages). |
| FE-MRG-3 | P0 | Keep the last known location separately: a newer reading with no location must not erase the position. |
| FE-MRG-4 | P0 | When server data has `person`, use it for the name and medical info, also for items collected offline with the same fingerprint. |
| FE-MRG-5 | P0 | Age labels use the record's own time (`createdMillis` / `fixTimeMillis`) relative to the phone clock, e.g. "12 min ago"; show "time unknown" when missing or in the future. |
| FE-MRG-6 | P0 | Freshness classes for colours: **fresh** < 15 min, **recent** < 60 min, **stale** ≥ 60 min. |
| FE-MRG-7 | P0 | Persist the merged survivor and SOS views, the set of seen `eventId`s and triage states in Hive (box `rescuer_cache`) so the rescuer keeps the picture after a restart in the field. |
| FE-MRG-8 | P1 | Cached rescuer data contains personal and medical data: store it in an encrypted Hive box with the key in `flutter_secure_storage`, and delete it on logout with "remove offline access". |
| FE-MRG-9 | P1 | Cap the cache (e.g. 2,000 survivors, 1,000 SOS, 20 history points per survivor) to keep memory bounded. |

---

## 6. App flow

### 6.1 Start-up and session

| ID | Pri | Requirement |
|---|---|---|
| FE-FLW-1 | P0 | `main.dart` must start on a **splash/router**, not `MainShell`. The router calls `session()`: not logged in → Login; logged in → Shell for `role`. This works offline. |
| FE-FLW-2 | P0 | On every app open while logged in: `requestPermissions()` → `start()` → begin status polling (§10). |
| FE-FLW-3 | P0 | If permissions are missing, show a permission screen listing each missing permission with a one-line reason (location: "so rescuers can find you"; Bluetooth and nearby devices: "to reach phones around you"; notifications: "to warn you about nearby SOS"), and a Retry button. The app may continue in limited mode, with a persistent banner "Mesh is off". |
| FE-FLW-4 | P1 | Once per install, after the first successful start, offer `openBatterySettings()` with the explanation that battery saving can stop the mesh. |
| FE-FLW-5 | P0 | Login screen has a "Server" link opening a dialog for the server address (`http://IP:8080`), prefilled with the last value; calls `setServer`. Validate the format before calling. |

### 6.2 Sign-up and login

| ID | Pri | Requirement |
|---|---|---|
| FE-AUT-1 | P0 | Remove the role dropdown from Login and Sign-up. |
| FE-AUT-2 | P0 | Sign-up fields: full name (required, ≤100), email (required, valid), phone (required, `+?[0-9 ()-]{7,20}`), password (8–128) with confirmation, and an optional "Medical information" section with the seven `MedicalInfo` fields and their length limits. Validate on the phone with the same rules as the server. |
| FE-AUT-3 | P0 | Login field accepts email or phone ("Email or phone"). |
| FE-AUT-4 | P0 | Show a progress state and disable the button while the call runs; show the §11 message on error. |
| FE-AUT-5 | P0 | After success, route by `role`. For rescuers show the result of `offlineRescuerAccess`: "Offline access ready" or a warning. |
| FE-AUT-6 | P1 | Explain once, after sign-up, that the account is a survivor account and that rescuer access is given by an administrator. |

### 6.3 Logout and role changes

| ID | Pri | Requirement |
|---|---|---|
| FE-AUT-7 | P0 | Profile → Log out calls `logout(false)`; rescuers get a second option "Log out and remove offline access" → `logout(true)`. The dialog must say that the mesh and automatic upload keep running. |
| FE-AUT-8 | P1 | Profile → "Check my role" calls `refresh()` and re-routes if the role changed (promotion gives the rescuer shell). |
| FE-AUT-9 | P1 | If the stored session `expiresAt` has passed, keep the user in the app offline but show "Log in again when online" on actions that need the server. |

---

## 7. Survivor module

### 7.1 Screen bindings

| Screen / element | Current code | Must show / do |
|---|---|---|
| Header node/peer badge (`views/shell/app_header.dart`, `AppShellViewModel.connectedPeersCount = 4`) | hardcoded | `status.directPeers`, mesh on/off dot from `status.running`. |
| Home: alert card ("ACTIVE ALERT: SEVERE FLOODING", `HomeViewModel.loadOfflineData`) | hardcoded, uses an internet image | Hide unless real alert data exists (R-BE-6); never load remote images. |
| Home: nearest safe zone | hardcoded | Hide until a data source exists. |
| Home: BROADCAST SOS | `onPressed: () {}` / simulated | Opens SOS screen (§7.2). |
| Home: SOS status strip (new) | missing | After an SOS: "SOS sent hh:mm · reached n nearby phones · uploaded ✓/waiting" (§7.2). |
| Home: System readiness | literals ("3 Nodes Nearby", "Maps & Guides Ready") | Mesh: running/off; Nearby phones: `directPeers`; Your group: `role` + `members`; Carrying: `records`; Waiting to upload: `pendingUpload`; Last upload: `lastUpload`; Location: from own latest observation (needs R-ENG-1) or "unknown". |
| Home: First Aid, Checklists | `onTap: () {}` | Open the offline guide and checklist screens. |
| Home: Mesh Chat | `onTap: () {}` | Hide (no engine support) or show "Coming soon". |
| Guides | static content | Must work in airplane mode; fill `guide_detail_screen.dart` and `checklist_screen.dart`. |
| Profile | `NODE-8F2B`, fixed contacts, "850 MB" | Name, email, phone and medical info from `session().user`; device ID = first 12 hex of `identity().sourceFingerprint`; storage = `status.storedBytes`; mesh Start/Stop; Log out (§6.3). Editing medical info needs R-BE-4. |
| Language toggle | works | All new strings must be added to `app_en.arb` and `app_hi.arb`. |

### 7.2 Raising an SOS

| ID | Pri | Requirement |
|---|---|---|
| FE-SOS-1 | P0 | The slider calls `sos()`. Show success **only** when it returns. On `SOS_REQUIRES_RUNNING_SERVICE` show "The mesh is off" with a "Start mesh and send" button that calls `start()` then `sos()`. |
| FE-SOS-2 | P0 | Replace the screen text with what really happens: "Your location and battery level are sent to phones near you. They pass it on until a rescuer or an internet connection is reached. Your name and medical details are attached when it reaches the rescue server." Remove "registered emergency contacts and local authorities". |
| FE-SOS-3 | P0 | After sending, show a confirmation with time, current location accuracy (if known) and the reminder "Press again to send an updated position". Each press creates a new SOS; there is no cancel (engine design since 25 Oct 2026). |
| FE-SOS-4 | P0 | Guard against accidental double-sends: ignore a second slide within 10 seconds. |
| FE-SOS-5 | P1 | SOS progress, derived from `status`: "Sent" (`ownSos` increased) → "Passed to nearby phones" (a sync happened: `directPeers > 0` after the SOS) → "Uploaded" (`receipts` increased or `lastUpload` after the SOS time). Label it as an estimate. |
| FE-SOS-6 | P1 | If location is unavailable when sending, warn: "Your position is not known. Move to open sky if you can, then send again." |

### 7.3 SOS from a nearby person (survivor side)

| ID | Pri | Requirement |
|---|---|---|
| FE-NSOS-1 | P0 | When `status.neighborSos` increases, show an in-app red banner "Someone near you has sent an SOS", with "What can I do?" linking to a short guide (stay safe, tell rescuers, help if safe). |
| FE-NSOS-2 | P0 | The engine already posts its own Android notification for neighbour SOS; the app must not post a duplicate. |
| FE-NSOS-3 | P1 | Remember the last acknowledged `neighborSos` value so the banner is not shown again after a restart. |

---

## 8. Rescuer module

### 8.1 Rescuer home bindings

| Element | Current code | Must show / do |
|---|---|---|
| "ACTIVE DISPATCH: SECTOR 4 EVAC" card | hardcoded | "n open SOS in your data" from `SosView` with `triageState == OPEN`; button "View on map". Hidden when zero. |
| START MESH SCAN | `onPressed: () {}` | Runs a mesh collection (§8.2). |
| Offline access badge (new) | missing | "Offline access ready" (`status.rescuer`) or warning "Log in online to enable offline access" (`RESCUER_NOT_PROVISIONED`). |
| Triage | `onTap: () {}` | Opens the SOS queue (§8.4). |
| Inventory, Team Chat | `onTap: () {}` | Hide or "Coming soon" (no backend). |
| Status HUD: Pending Rescues "2 High Priority" | hardcoded | Open SOS count; "high priority" = open SOS with battery ≤ 20% or raised < 15 min ago. |
| Status HUD: Team Status "4/4 Active" | hardcoded | Replace with "Survivors known: n (m with location)"; online also `Stats.survivors`. |
| Last updated line (new) | missing | "Mesh scan: hh:mm · Server: hh:mm / offline". |

### 8.2 Collecting data

| ID | Pri | Requirement |
|---|---|---|
| FE-COL-1 | P0 | **Mesh scan**: call `rescuerSnapshot()`, parse (§4.3), merge (§5), save, refresh UI. Show a progress indicator, then "n survivors, m SOS collected (k new)". |
| FE-COL-2 | P0 | Explain on the button that the scan reads what this phone has received from nearby phones; the rescuer should stay near a survivor group for about a minute first (sync runs every 2–3 minutes and immediately on new contact). |
| FE-COL-3 | P0 | **Automatic mesh refresh**: while the rescuer app is in the foreground, re-run the snapshot when `status.records` increases, at most once every 30 seconds. |
| FE-COL-4 | P0 | **Server refresh**: when online, call `rescuerSos()`, `rescuerSurvivors()`, `rescuerHeatmap()` and `rescuerStats()` on open, on pull-to-refresh and every 30 seconds in the foreground. On `SERVER_UNREACHABLE` silently switch to "offline" and keep showing cached data. |
| FE-COL-5 | P0 | `RESCUER_NOT_PROVISIONED` must not look like a crash: show the offline-access warning and keep server data working. |
| FE-COL-6 | P1 | Open a survivor's history with `rescuerSurvivor(fp)` when online; offline, show the records collected from the mesh. |

### 8.3 SOS alerts (rescuer side)

| ID | Pri | Requirement |
|---|---|---|
| FE-ALR-1 | P0 | A "new SOS" is an `eventId` not in the persisted seen-set (FE-MRG-7), from either the mesh or the server. |
| FE-ALR-2 | P0 | For each new SOS: post a high-priority local notification (channel "SOS alerts", sound and vibration, shown on the lock screen) with the name or short ID, age and distance if known; tapping it opens that SOS on the map. Needs a notification package (e.g. `flutter_local_notifications`) and `POST_NOTIFICATIONS` on Android 13+. |
| FE-ALR-3 | P0 | Inside the app, also show a red banner at the top with "View" and "Dismiss". Several new SOS at once collapse to "n new SOS". |
| FE-ALR-4 | P0 | No repeat alerts for the same `eventId`, including after restarts and when the same SOS later arrives from the server. |
| FE-ALR-5 | P0 | On the very first sync after login, do not alert for every historical SOS: mark them seen and show one summary "n SOS already in the system". |
| FE-ALR-6 | P1 | SOS raised more than 24 hours ago do not trigger a notification; they still appear in the queue. |
| FE-ALR-7 | P2 | Server push (R-BE-5) so alerts arrive when the app is in the background and online. Until then, alerts only fire while the app runs. State this in the demo guide. |

### 8.4 SOS queue (Triage screen)

| ID | Pri | Requirement |
|---|---|---|
| FE-QUE-1 | P0 | List of `SosView`, filter **Open** (default) / **All**, sort **Newest** (default) / **Nearest** / **Lowest battery**. |
| FE-QUE-2 | P0 | Each row: name or short ID, "raised n min ago", battery at SOS, distance and direction from the rescuer (when both positions are known), location accuracy (±m), freshness colour, source icons (mesh / server), triage state chip. |
| FE-QUE-3 | P0 | Tap opens the SOS detail sheet (§8.5). Long-press or swipe sets the triage state. |
| FE-QUE-4 | P0 | Empty state: "No SOS yet. Run a mesh scan near survivors or connect to the server." |
| FE-QUE-5 | P1 | Triage state is local (Hive) until R-BE-1; then it syncs and shows who set it. |

### 8.5 SOS and survivor detail sheet

| ID | Pri | Requirement |
|---|---|---|
| FE-DET-1 | P0 | Shows: name or "Unknown survivor" + short ID, raised time and age, coordinates (copy button), accuracy, battery at SOS and latest battery, last seen, distance and bearing, triage buttons. |
| FE-DET-2 | P0 | When `person` is known: phone number (tap to call; works when cellular is back), blood group, conditions, allergies, medications, emergency contact, notes. Label medical data "Confidential". |
| FE-DET-3 | P1 | Small map of the survivor's last positions (history) and a battery trend line. |
| FE-DET-4 | P1 | "Open in Maps" (geo: intent) when the phone has internet, for navigation by an external app. |

### 8.6 Rescuer map (replace `RescuerMapScreen` placeholder)

| ID | Pri | Requirement |
|---|---|---|
| FE-MAP-1 | P0 | Use `flutter_map` 8 with `latlong2` (already in `pubspec.yaml`). Remove the static `MapOverlay.png` placeholder. |
| FE-MAP-2 | P0 | Initial view: fit all known SOS and survivors; if none, centre on the rescuer; if that is unknown, a configurable default (demo area). |
| FE-MAP-3 | P0 | Layers, in drawing order: tiles → heat layer → survivor markers → accuracy circles (for the selected item) → SOS markers → rescuer position. |
| FE-MAP-4 | P0 | Survivor marker colour by freshness (FE-MRG-6); SOS markers red with an "SOS" badge, open ones pulsing, handled ones grey. Overlapping markers cluster with a count. |
| FE-MAP-5 | P0 | Map control buttons (currently empty) toggle: SOS, Survivors, Heatmap; plus "Centre on me" and "Fit all". |
| FE-MAP-6 | P0 | Heat layer from `rescuerHeatmap()` when online (weight 3 for SOS); offline, build it from cached survivor positions. |
| FE-MAP-7 | P0 | Bottom card: nearest open SOS with name, age, distance and compass direction from the rescuer, updated as the rescuer moves; "Next" cycles by distance; "Details" opens §8.5. |
| FE-MAP-8 | P0 | Tapping a marker selects it, shows its accuracy circle and the bottom card for it. |
| FE-MAP-9 | P0 | **Offline tiles**: the map must render with no internet. Required behaviour: markers always render on a plain background grid; tiles come from a pre-packaged file for the demo area (MBTiles/PMTiles) or a cache filled while online with a provider whose terms allow caching. The public OpenStreetMap tile servers must not be bulk-downloaded and need an identifying User-Agent and attribution. Show the attribution on screen. |
| FE-MAP-10 | P0 | Wording: show **"distance and direction"**, not routes. MRBEAN provides locations, not routing (decision R-MAP-6). |
| FE-MAP-11 | P1 | Legend explaining colours and the freshness classes. |
| FE-MAP-12 | P1 | Rescuer position: from the engine's own latest observation (needs R-ENG-1) or a location plugin; show heading when available. |

### 8.7 Survivor list (rescuer)

| ID | Pri | Requirement |
|---|---|---|
| FE-LST-1 | P1 | A list of all `SurvivorView` with search by name or ID, filter "has SOS", sort by last seen / distance / battery. |
| FE-LST-2 | P1 | Unlinked survivors (`linked:false` or no `person`) are shown, never hidden, labelled "Not registered". |

---

## 9. Shared behaviour

| ID | Pri | Requirement |
|---|---|---|
| FE-SHR-1 | P0 | A global "Mesh off" banner whenever `status.running == false`, with a Start button. |
| FE-SHR-2 | P0 | A global "Offline" indicator when server calls fail; never block screens that work offline. |
| FE-SHR-3 | P0 | No screen may show invented numbers or names. Placeholder features are hidden or labelled "Coming soon". |
| FE-SHR-4 | P1 | All new text in English and Hindi. |
| FE-SHR-5 | P1 | Accessibility: SOS controls ≥ 48 dp, colour is never the only signal (icons/labels too), text scales with system font size. |
| FE-SHR-6 | P1 | Never log decrypted plaintext, names or medical data (`print`, `debugPrint`, crash reports). |

---

## 10. Refresh and polling schedule

| What | When | Notes |
|---|---|---|
| `status()` | every 2 s in foreground; stop in background | Drives badges, banners, SOS progress, neighbour alerts. |
| `rescuerSnapshot()` | on Mesh Scan; automatically when `status.records` grows, ≤ 1 per 30 s | Rescuer only, needs offline access. |
| Server views | on open, pull-to-refresh, every 30 s in foreground when online | Use `since` parameter once R-BE-2 exists. |
| `session()` | app start; after login/logout/refresh | Offline. |
| `refresh()` | manual ("Check my role"); optionally once a day when online | |

---

## 11. Error messages

| Code | Message to show |
|---|---|
| `SERVER_URL_NOT_SET` | "Set the server address first (Server link on the login screen)." |
| `SERVER_URL_INVALID` | "Use an address like http://192.168.1.20:8080" |
| `SERVER_UNREACHABLE` | "Can't reach the server. Check that you are on the same Wi-Fi, or try later. Offline features still work." |
| `INVALID_CREDENTIALS` | "Wrong email/phone or password." |
| `EMAIL_ALREADY_REGISTERED` / `PHONE_ALREADY_REGISTERED` | "This email / phone number already has an account. Log in instead." |
| `VALIDATION_FAILED` | Show the server message next to the field. |
| `ACCOUNT_<STATUS>` | "This account is <status>. Contact an administrator." |
| `RECIPIENT_KEY_MISMATCH` | "This app does not match this server (different keys). Ask the team for the matching app build." |
| `NOT_LOGGED_IN` | "Please log in again." |
| `RESCUER_NOT_PROVISIONED` | "Offline rescuer access is not set up. Log in once while online." |
| `SOS_REQUIRES_RUNNING_SERVICE` | "The mesh is off. Start it to send an SOS." |
| `NATIVE_START_DENIED_OR_UNAVAILABLE` | "The mesh could not start. Check permissions and battery settings." |
| `ENGINE_TIMEOUT`, `UNEXPECTED_RESPONSE`, other | "Something went wrong (code). Try again." |

---

## 12. Non-functional requirements

| ID | Pri | Requirement |
|---|---|---|
| FE-NFR-1 | P0 | Offline-first: every survivor screen and the rescuer queue/map work in airplane mode with cached data. |
| FE-NFR-2 | P0 | Merging a full 512-item snapshot must not freeze the UI (target < 500 ms off the UI thread on the test phones). |
| FE-NFR-3 | P0 | Android only for now (the engine is an Android library). iOS builds must not crash at start; they may show "This device is not supported for the mesh". |
| FE-NFR-4 | P1 | Polling stops in the background to save battery; the engine keeps working in its own service. |
| FE-NFR-5 | P1 | Cached rescuer data is encrypted at rest (FE-MRG-8). |

---

## 13. Acceptance scenarios

Run with the laptop server, phone **A** (survivor), phone **B** (rescuer) and, for S6, phone **C** (survivor who walks).

| # | Scenario | Pass when |
|---|---|---|
| S1 | Fresh install on A → login screen → set server → sign up with medical info | A lands on survivor home; MongoDB `users` has A as SURVIVOR with medical info; `devices` has A's fingerprint. |
| S2 | B signs up, admin promotes B, B logs in | B lands on rescuer home with "Offline access ready". |
| S3 | Both phones start the mesh | Each shows Nearby phones = 1 within about a minute. |
| S4 | Turn off laptop Wi-Fi for both; A sends SOS | A shows "SOS sent"; within about 2 minutes B gets one notification and banner; B's queue and map show A's SOS with location, battery and age. Without server data B shows "Unknown survivor · <id>". |
| S5 | Reconnect one phone to the server Wi-Fi | Server shows the SOS once (`uploads` ≥ 1); B's entry gains A's name and medical info; no second alert. |
| S6 | Relay: A (SOS) meets C; C walks to B, who never met A | B's queue shows A's SOS; source = mesh. |
| S7 | Restart B in airplane mode | Queue, map, triage states and seen-set are still there; no repeat alerts. |
| S8 | A logs out | Login screen shows; A's mesh keeps running and records keep uploading. |
| S9 | Wrong password, server off, wrong server URL | The §11 messages appear; nothing crashes. |
| S10 | Rescuer map with no internet | Markers render; tiles for the demo area render if a tile pack is installed. |

---

## 14. Placeholders to remove (current code)

| File | Lines (approx.) | Placeholder |
|---|---|---|
| `lib/main.dart` | 63 | `home: const MainShell()` (skips login) |
| `lib/core/services/auth_service.dart` | all | fake login storing user-chosen role |
| `lib/views/auth/login_screen.dart`, `signup_screen.dart` | 19–31, 89–123 / 20–31, 97–129 | role dropdown, fake login |
| `lib/viewmodels/app_shell_viewmodel.dart` | 22–26 | `_isMeshActive = true`, `_connectedPeersCount = 4` |
| `lib/viewmodels/home_viewmodel.dart` | 21–57 | hardcoded alert and safe zone; simulated SOS |
| `lib/views/sos/sos_screen.dart` | 147, 159 | inaccurate text; `Future.delayed` instead of `sos()` |
| `lib/views/home/home_screen.dart` | 163, 201, 253 | empty handlers |
| `lib/views/home/rescuer_home_screen.dart` | 176, 221, 293 + literals | empty handlers; "SECTOR 4 EVAC", "2 High Priority", "4/4 Active" |
| `lib/views/map/map_screen.dart` | 60–70, 162–175, 306 | static map image; empty controls |
| `lib/views/profile/profile_screen.dart` | 192, 286–288, 323, 355–371, 391 | empty handlers; `NODE-8F2B`; fixed contacts; "850 MB" |
| empty files | — | `map_viewmodel.dart`, `profile_viewmodel.dart`, `guide_viewmodel.dart`, `checklist_item.dart`, `guide_category.dart`, `emergency_feed_card.dart`, `safe_zone_preview_card.dart`, `shelter_detail_sheet.dart`, `checklist_screen.dart`, `guide_detail_screen.dart` |
| `test/widget_test.dart` | all | Flutter template counter test |

---

## 15. Other work left outside the app

Details and acceptance criteria are in [remaining-work-requirements.md](remaining-work-requirements.md).

| Area | Items | Status |
|---|---|---|
| Repository | R-REP-1 commit the standalone engine's 101 pending changes; R-REP-2 engine 0.12 in repo | R-REP-2 **done**; R-REP-1 open |
| Repository | R-REP-6 rebuild `online-backend/engine-lib` from engine 0.12 (backend still uses 0.11.1) | open |
| Repository | R-REP-7 decide how `.aar`/`.jar` are tracked; replace the Flutter template text in `Frontend/README.md` | open |
| Backend | R-BE-1 SOS triage state endpoint; R-BE-2 `since` parameter; R-BE-3 survivor directory for offline names; R-BE-4 profile update | open (P1) |
| Backend | R-BE-5 push alerts; R-BE-6 official alerts and safe zones; R-BE-7 admin page; R-BE-8 HTTPS, rate limits, key rotation | open (P2) |
| Engine | R-ENG-1 own location and SOS times in `status()`; R-ENG-2 change counter | open (P1) |
| Engine | R-ENG-3 profile record in the mesh; R-ENG-4 boot start; R-ENG-5 Merkle default; R-ENG-6 edge-AI tag; R-ENG-7 Coded PHY | open (P2) |
| Testing | R-TST-2 Phase 12 phone check (was blocked by the Windows firewall); R-TST-3 integration V4 on phones; R-TST-4 three-phone relay; R-TST-5 demo guide for the new app | open |
| Report/paper | Paper says leader score 70/30 and 10 s heartbeats; engine uses 60/25/15 and 15 s. UI and paper should say "distance and direction", not routing | open |

## 16. Decisions needed

1. Offline names: survivor directory download (R-BE-3, recommended) or profile record in the mesh (R-ENG-3).
2. Map tiles for offline use: which provider or pre-packaged file, and which demo area.
3. Hide or keep "Coming soon" for Inventory, Team Chat, Mesh Chat and the voice assistant.
4. Whether to add a location plugin to the app now, or wait for R-ENG-1.
