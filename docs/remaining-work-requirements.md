# MRBEAN: remaining work and requirements

Audit date: 30 November 2026. Scope: `mesh_engine/`, `online-backend/` and `Frontend/` in this repository,
plus the standalone engine project at `F:\projects\capstone\mrbean\mesh_engine`.

Priorities: **P0** = blocks the end-to-end demo; **P1** = needed for a complete product story (report, viva);
**P2** = good to have / future work.

Each requirement has an ID so it can be assigned and ticked off.

The detailed, screen-by-screen specification for the Flutter app (bridge contract, data models, SOS alerts, map,
error messages, acceptance scenarios) is in [frontend-integration-requirements.md](frontend-integration-requirements.md).

---

## 1. What the audit found

| # | Finding | Impact |
|---|---|---|
| F1 | Commit `e4b3461` ("frontend changes") replaced `Frontend/` with the new UI and **deleted the engine glue** from the previous commit `939c252`: `EngineBridge.kt`, the `MainActivity.kt` MethodChannel bridge, `MrbeanApplication.kt`, `lib/mrbean/mrbean_engine.dart`, `android/app/libs/mrbean-engine.aar` and `mrbean-client.jar`, the public lab keys in `assets/lab/`, `network_security_config.xml`, the `minSdk 23` setting and the `dependencies { … }` block. | The app no longer talks to the engine or the server. All of it can be restored from `939c252`. |
| F2 | The UI runs on **mock data only**. `AuthService` stores whatever name and role the user typed; `HomeViewModel` has a hardcoded flood alert and safe zone; the SOS screen waits one second and shows success; `AppShellViewModel` hardcodes "4 peers"; the profile shows `NODE-8F2B` and fixed contacts. | Nothing shown is real. |
| F3 | Login and sign-up let the user **choose their own role** (survivor/rescuer). | Security bug. The role must come from the server (sign-up is always SURVIVOR; an admin promotes). |
| F4 | `main.dart` opens `MainShell` directly, so a fresh install **skips login**. | Users never register, so the phone is never linked and never gets the server address or upload token. |
| F5 | Sign-up collects name, email and password only. The backend also requires **phone number** and accepts **medical info**. | Registration will fail against the real server. |
| F6 | The rescuer map (`RescuerMapScreen`) is a **static picture** (`MapOverlay.png`). `flutter_map` and `latlong2` are in `pubspec.yaml` but unused. | No real survivor or SOS positions. |
| F7 | Many buttons have empty handlers (`onPressed: () {}`): View on Map, Start Mesh Scan, Triage, Inventory, Team Chat, First Aid, Checklists, Mesh Chat, map controls. Several files are **empty** (`map_viewmodel.dart`, `profile_viewmodel.dart`, `guide_viewmodel.dart`, `checklist_item.dart`, `guide_category.dart`, `emergency_feed_card.dart`, `safe_zone_preview_card.dart`, `shelter_detail_sheet.dart`, `checklist_screen.dart`, `guide_detail_screen.dart`). | Dead UI during a demo. |
| F8 | The repository's `mesh_engine/` copy is **older** than the standalone engine (0.12). It is missing `MeshApi.java`, `MeshApplication.java`, the whole `client/` module (`AccountManager`, `ServerClient`, …), `scripts/export-for-flutter.ps1`, `docs/checkpoints/phase-12-guide.md`, and differs in 10 more engine files. | The repo cannot rebuild the `.aar` the app needs. |
| F9 | The standalone engine has **101 uncommitted changes** (Phases 9–12 were never committed; last commit is "till phases 8"). | Work could be lost. |
| F10 | The backend builds against engine core and client **0.11.1** (`online-backend/engine-lib`), while the phones run **0.12.0**. | Must be checked for format compatibility, or rebuilt from 0.12. |
| F11 | Offline, a rescuer sees **only a device fingerprint**, location, battery and SOS. Name and medical info exist only on the server. The old workaround (SOS text with the name) was removed on 2026-10-25 when SOS text was dropped. | An offline rescuer cannot tell who needs help. |
| F12 | Phone-level checks never ran: integration-plan V4 (GPS in blackout, sealed grant import, automatic upload with receipts) and the Phase 12 phone check (**BLOCKED** by the Windows firewall on 2026-10-24). | The end-to-end flow is not proven on hardware. |
| F13 | The backend deliberately has no SOS acknowledgement/resolution, push notifications, HTTPS, rate limiting or rescuer dashboard UI (`online-backend/docs/decisions.md`, "Not built"). | Rescuers cannot mark an SOS handled; there are no alerts unless the app polls. |

---

## 2. P0: restore the integration (repo and build)

| ID | Requirement | Acceptance |
|---|---|---|
| R-REP-1 | Commit the standalone engine's pending work (Phases 9–12, `MeshApi`, `client/`) in `F:\projects\capstone\mrbean\mesh_engine`. | `git status` clean there; private keys and `.tooling/` stay ignored. |
| R-REP-2 | **DONE 2026-11-30.** Copy the current engine (0.12) into `Repo/MRBEAN_Capstone/mesh_engine/`, including `client/` and `scripts/export-for-flutter.ps1`, following `docs/repository-transfer.md`. Refresh the transfer manifest. | Done: 357 files (24 added, 45 updated), hashes in `mesh_engine/docs/repository-transfer-manifest.json`; `diff -r` clean; from the repo copy `:engine:testDebugUnitTest` 153 tests (0 failed, 1 skipped by design), `:client:build` 7 tests passed, `.aar`, client jar and engine-core jar built. Not committed yet. |
| R-REP-3 | Restore the Android glue into the new UI from commit `939c252`: `MainActivity.kt` (MethodChannel `org.mrbean/engine`), `EngineBridge.kt`, `MrbeanApplication.kt`, `AndroidManifest.xml` (`android:name=".MrbeanApplication"`, `networkSecurityConfig`), `res/xml/network_security_config.xml`, `build.gradle.kts` (`minSdk = maxOf(23, …)` and the two `implementation(files(…))` lines). | `flutter build apk --debug` succeeds. |
| R-REP-4 | Restore `lib/mrbean/mrbean_engine.dart` (the Dart wrapper) and add a `status()` model class. | Dart analyzer clean. |
| R-REP-5 | Regenerate `android/app/libs/mrbean-engine.aar`, `mrbean-client.jar` and `assets/lab/*-public.der` with `export-for-flutter.ps1`, using the **same lab authority keys** as the server (`MRBEAN_KEY_DIR`). Never copy private keys. | Login does not fail with `RECIPIENT_KEY_MISMATCH`; `verify-apk.py`-style check finds no private keys in the APK. |
| R-REP-6 | Rebuild `online-backend/engine-lib` from engine 0.12 (`:engine:engineCoreJar`, client jar) or confirm 0.11.1 reads 0.12 envelopes. | Backend tests pass; a record uploaded by a 0.12 phone is stored and decrypted. |
| R-REP-7 | Decide how binaries are tracked (commit the `.aar`/`.jar` or build them in CI) and document it in the repo `README.md`. Replace the Flutter template README text. | A new team member can build the app from the README alone. |

---

## 3. P0: app flow and integration (both roles)

| ID | Requirement | Acceptance |
|---|---|---|
| R-APP-1 | **Start-up router**: on launch call `MrbeanEngine.session()`. Not logged in → login screen; logged in → shell for the role returned by the session. Remove `AuthService`'s fake storage (or make it a thin cache of the session). | A fresh install shows login; a logged-in user goes straight to their home screen, offline too. |
| R-APP-2 | **Server address setting**: a field (on the login screen behind "Server settings", or in debug settings) that calls `setServer('http://IP:8080')`. Remember the last value. | Changing it and logging in works against a laptop on the same Wi-Fi. |
| R-APP-3 | **Login** calls `MrbeanEngine.login(identifier, password)`; the identifier may be email or phone. Remove the role dropdown. Show server error codes as readable messages (`INVALID_CREDENTIALS`, `SERVER_UNREACHABLE`, `RECIPIENT_KEY_MISMATCH`, `SERVER_URL_NOT_SET`). | Wrong password shows a message; correct login lands on the right home screen. |
| R-APP-4 | **Sign-up** calls `register(fullName, email, phoneNumber, password, medical)`. Add phone number and medical fields (blood group, conditions, allergies, medications, emergency contact; match `MedicalInfo` on the server). Remove the role dropdown. | New account appears in MongoDB as SURVIVOR with medical info; phone is linked in `devices`. |
| R-APP-5 | **Permissions and engine start**: after login (and on every app open) call `requestPermissions()`, then `start()`. If anything is missing, show which permission and why, with a retry button. Offer `openBatterySettings()` once. | Foreground notification appears; status `running = true`. |
| R-APP-6 | **Status service**: one `ChangeNotifier` (e.g. `MeshStatusViewModel`) polls `status()` every 2 s while the app is in the foreground and exposes `running`, `role` (HEAD/MEMBER/ELECTING/STOPPED), `directPeers`, `records`, `pendingUpload`, `receipts`, `serverConfigured`, `rescuer`, `neighborSos`, `ownSos`, `lastUpload`. Replace the hardcoded `connectedPeersCount = 4`. | Header and readiness panels show live numbers that change when a second phone comes near. |
| R-APP-7 | **Rescuer readiness**: after a rescuer logs in, show "Offline access ready" when `status.rescuer == true`; otherwise a warning that they must log in online before going into the field (integration plan H11). Add a "Refresh role" action (`refresh()`). | A promoted user gets offline access after Refresh without reinstalling. |
| R-APP-8 | **Logout** calls `logout()`. Tell the user that automatic upload continues after logout (by design). Rescuers get an option to remove offline access (`removeAccess: true`). | After logout the login screen shows; the engine keeps running. |
| R-APP-9 | Keep the engine stop control reachable (profile or settings) and show clearly when the mesh is off. | Stop → status `STOPPED`; Start → running again. |

---

## 4. P0: survivor module

| ID | Requirement | Acceptance |
|---|---|---|
| R-SUR-1 | **SOS button and slider** call `MrbeanEngine.sos()`. Show success only after the call returns; show `SOS_REQUIRES_RUNNING_SERVICE` as "Start the mesh first" with a start button. Change the screen text to what actually happens: location and battery go to nearby phones and rescuers through the mesh (not "registered emergency contacts and local authorities"). | `status.ownSos` increases; a nearby phone's `neighborSos` increases; the SOS appears on the server after any phone uploads. |
| R-SUR-2 | **SOS state on home**: show "SOS sent at hh:mm, n times" from `ownSos`, and whether it has reached a rescuer or the server (receipts / `lastUpload`). Allow sending again (each press is a new SOS). | Visible confirmation after pressing. |
| R-SUR-3 | **Neighbour SOS alert**: when `neighborSos` increases, show an in-app banner and a local notification ("A nearby person needs help"). The engine notification already fires; the app should not duplicate it, only show it in the UI. | Phone B sees the alert within a minute of A's SOS. |
| R-SUR-4 | **System readiness panel**: mesh on/off, nearby phones (`directPeers`), records carried, waiting to upload (`pendingUpload`), location state (GPS/stale/unavailable), last upload time. Replace "3 Nodes Nearby" and "Maps & Guides Ready" literals. | All values come from the engine. |
| R-SUR-5 | **Profile** shows the real user (name, phone, email, medical info from the session) and the phone's source fingerprint instead of `NODE-8F2B`. Editing medical info needs a backend endpoint (R-BE-4). | Profile matches the server account. |
| R-SUR-6 | Remove or clearly label content that has no data source: the government flood alert, nearest safe zone (Community Hall, Sector 4) and the Unsplash image (which also needs internet). Either load them from the server when online and cache them (R-BE-6), or show them as sample content. | No invented alerts shown as real during the demo. |
| R-SUR-7 | **Guides and checklists** work fully offline (bundled content); fill the empty `guide_detail_screen.dart` and `checklist_screen.dart`. Checklist ticks persist (already in `LocalStorageService`). | Guides open in airplane mode. |

---

## 5. P0: rescuer module: data, SOS alerts and maps

### 5.1 Data layer

| ID | Requirement | Acceptance |
|---|---|---|
| R-RES-1 | **Rescuer data repository** (`RescuerRepository`) with two sources: (a) offline `rescuerSnapshot()`; (b) online `rescuerSurvivors()`, `rescuerSos()`, `rescuerHeatmap()`, `rescuerStats()`, `rescuerSurvivor(fp)`. | Works with internet off (offline source only) and on (both). |
| R-RES-2 | **Parse offline items**: `plaintext` is observation JSON (`createdMillis`, `batteryPercent`, `charging`, `locationState`, `location{latitude, longitude, accuracyMeters, fixTimeMillis, fixAgeMillis}`). For pre-2026-10-25 SOS use the last line. **Skip** items whose plaintext starts with `TEST_ONLY SYNTHETIC`. | Unit test with sample items from `engine-api.md`. |
| R-RES-3 | **Merge rules**: survivors keyed by `sourceFingerprint`; latest record per survivor by highest `sequence` (not the phone clock, decision B7); keep the last known location if the newest reading has none; SOS keyed by `eventId` so offline and online copies are shown once. Attach name and medical info from the server when available, otherwise show "Unknown survivor" plus a short fingerprint. | The same SOS collected offline and later online appears once. |
| R-RES-4 | **Local cache**: store the merged view (Hive) so the rescuer still sees the last picture after an app restart in the field. Show the time of the last mesh scan and the last server sync. | Restart in airplane mode keeps the list and map. |
| R-RES-5 | **Refresh**: "Start Mesh Scan" runs `rescuerSnapshot()` and merges; pull-to-refresh on lists; automatic refresh every 30 s while online, and whenever `status.records` grows. Show `RESCUER_NOT_PROVISIONED` as "Log in online once to enable offline access". | New survivor appears after a scan near a survivor phone. |

### 5.2 SOS alerts

| ID | Requirement | Acceptance |
|---|---|---|
| R-RES-6 | **SOS queue screen** (wire the "Triage" button and "Pending Rescues"): list every SOS, newest first by default, with name or fingerprint, time raised ("12 min ago"), battery at SOS, distance and direction from the rescuer, location accuracy and age, source (mesh / server) and how many times it was uploaded. Sort options: newest, nearest, lowest battery. | Matches the server `/api/rescuer/sos` data plus offline-only SOS. |
| R-RES-7 | **New-SOS alert**: when the merged data contains an `eventId` not seen before, raise a high-priority local notification and an in-app red banner with "View on map". | A test SOS triggers exactly one alert on the rescuer phone. |
| R-RES-8 | **SOS detail sheet**: map pin, coordinates (copyable), accuracy, time, battery trend from that survivor's records, medical info and phone number when known (tap to call when the network is back), and the survivor's other recent positions. | Opening an SOS shows all fields that exist. |
| R-RES-9 | **Handled state** (local first): rescuer can mark an SOS "En route" / "Rescued" / "False alarm" on the phone; stored locally and synced to the server when R-BE-1 exists. A survivor raising a *new* SOS later shows as a new item. | State survives restart; filter "Open only". |
| R-RES-10 | Replace the hardcoded "ACTIVE DISPATCH: SECTOR 4 EVAC", "3 pending SOS", "2 High Priority" and "4/4 Active" with counts from the data (`rescuerStats()` online, local counts offline). Hide "Inventory" and "Team Chat" or mark them "coming soon" (no backend). | Rescuer home has no fixed numbers. |

### 5.3 Maps

| ID | Requirement | Acceptance |
|---|---|---|
| R-MAP-1 | Replace `_buildMapPlaceholder` with a real `FlutterMap` (`flutter_map` 8 + `latlong2`, already in `pubspec.yaml`), centred on the rescuer's location (from the engine's latest own observation or the platform location). | Map pans and zooms; rescuer position shown. |
| R-MAP-2 | **Layers**: survivor markers (colour by freshness: <15 min, <60 min, older), SOS markers (red, pulsing, on top), accuracy circles, and a heat layer from `/api/rescuer/heatmap` (weight 3 for SOS). Toggle buttons for each layer (wire the existing map controls). | Each toggle hides/shows its layer. |
| R-MAP-3 | **Marker tap** opens the survivor/SOS detail sheet (R-RES-8); fill the empty `shelter_detail_sheet.dart` or replace it with this sheet. | Tap on an SOS pin shows its details. |
| R-MAP-4 | **Bottom target card**: nearest open SOS with distance and compass bearing from the rescuer, updated as the rescuer moves; "Next" cycles through SOS by distance. | Distance changes while walking. |
| R-MAP-5 | **Offline map tiles**: the disaster area has no internet, so tiles must be available offline. Options: (a) a pre-packaged MBTiles/PMTiles file for the demo area loaded from assets or storage; (b) a tile cache filled while online (e.g. `flutter_map_tile_caching`), using a provider whose terms allow it (the public OpenStreetMap tile servers forbid bulk prefetching and require an identifying User-Agent). Always fall back to a plain grid with markers if no tile is available. | In airplane mode the map still shows markers, and tiles for the demo area. |
| R-MAP-6 | **Routing decision** (open question from the paper notes, `pasteBin.tex`): the current system **provides locations only**; it does not route the rescuer. Recommended for the capstone: straight-line distance and bearing (R-MAP-4) plus an "Open in Maps" hand-off when internet is available. Turn-by-turn offline routing needs road data and a routing engine and is future work. Make the report and UI wording match ("route estimations" on screen should become "distance and direction"). | UI, report and paper describe the same behaviour. |
| R-MAP-7 | Survivor side (optional): a small map of the survivor's own position and nearby safe zones when known. | Shown only when data exists. |

---

## 6. Backend requirements

| ID | Priority | Requirement | Acceptance |
|---|---|---|---|
| R-BE-1 | P1 | **SOS status**: `PUT /api/rescuer/sos/{eventId}/status` with `OPEN / EN_ROUTE / RESCUED / FALSE_ALARM`, who set it and when; include it in `GET /api/rescuer/sos`. This is rescuer-side triage state, separate from the retired engine SOS closures. | Two rescuer phones see the same status. |
| R-BE-2 | P1 | **Incremental reads**: `since` parameter (server receive time) on `/survivors`, `/sos` and `/heatmap`, so the app can poll every 30 s cheaply. | A poll with no new data returns an empty list. |
| R-BE-3 | P1 | **Offline identity for rescuers**: an endpoint that returns a compact directory `{sourceFingerprint → name, phone, medical}` of linked survivors, downloaded by rescuers at login and cached, so names show offline (finding F11). Only for RESCUER/ADMIN; cache encrypted on the phone. | Offline rescuer list shows names for registered survivors. |
| R-BE-4 | P1 | **Profile update**: `PUT /api/auth/me` for name, phone and medical info, with the client method in `AccountManager` and the bridge. | Edit in the app shows on the server. |
| R-BE-5 | P2 | **Push alerts** (FCM or similar) to logged-in rescuers when a new SOS is ingested, for rescuers who are online away from the mesh. | Notification within seconds of an upload. |
| R-BE-6 | P2 | **Alerts and safe zones**: admin-managed official alerts and shelters (`/api/alerts`, `/api/safe-zones`), cached by survivor phones while online, to replace the mock home content. | Home shows the cached official alert offline. |
| R-BE-7 | P2 | **Admin web page** (or Swagger-only procedure documented) to promote rescuers and view grants. | A mentor can promote a user during the demo. |
| R-BE-8 | P2 | Deployment hardening listed in `docs/security.md` §6: HTTPS, rate limits on `/mrbean/v1/records`, key rotation and grant revocation. | Documented as future work if not done. |

---

## 7. Engine requirements

| ID | Priority | Requirement | Acceptance |
|---|---|---|---|
| R-ENG-1 | P1 | **Status fields for the UI**: add `lastSosMillis` (own), `lastNeighborSosMillis`, the phone's own latest location (`latitude`, `longitude`, `fixAgeMillis`) and `lastRescuerContactMillis` to `MeshApi.status()`, so the app does not need its own location plugin. | Fields present; host test updated. |
| R-ENG-2 | P1 | **Change notification**: a way for the app to learn about new records/SOS without polling the full snapshot (e.g. a `recordsChangedSeq` counter in `status`, or an event channel). | Rescuer UI refreshes only when something changed. |
| R-ENG-3 | P2 | **Profile record** (optional alternative to R-BE-3): a small encrypted record with name and key medical info that travels with the survivor's records, so a rescuer who never got the directory still sees who it is. Needs a new record kind and server parsing. | Offline rescuer sees name from the mesh. |
| R-ENG-4 | P2 | Boot auto-start (deferred, H9) once tested against Android 14/15 foreground-service rules. | Service resumes after reboot where allowed. |
| R-ENG-5 | P2 | Decide the Merkle crossover default (H13): keep hybrid, or checklist-only for freshness, based on the evaluation. | Decision recorded in `docs/decisions.md`. |
| R-ENG-6 | P2 | Edge-AI severity tag (report objective 3): attach a small disaster-type/severity value to an observation from an on-device TFLite model. | Tag visible in rescuer detail. |
| R-ENG-7 | P2 | Coded PHY extended-range support and measurement (report future work). | Measured range on test phones. |

---

## 8. Testing and demo

| ID | Priority | Requirement | Acceptance |
|---|---|---|---|
| R-TST-1 | P0 | Unit tests for the Dart parsing and merge logic (R-RES-2, R-RES-3) and a widget test for login routing; delete the template counter test in `test/widget_test.dart`. | `flutter test` passes. |
| R-TST-2 | P0 | Allow Java through the Windows firewall on Private networks (Phase 12 guide step 0), then run the Phase 12 phone check end to end with the **new app**: register A and B, promote B, offline SOS from A, B collects it offline, B (or A) uploads when online. | Evidence (screens, server rows) saved in `mesh_engine/docs/checkpoints/phase-12-guide.md` results table. |
| R-TST-3 | P0 | Integration-plan V4 on phones: GPS fix outdoors with network location off; sealed grant import; automatic upload with receipts. | V4 marked PASS with evidence. |
| R-TST-4 | P1 | Three-phone relay test: A (SOS, offline) meets C (walker), C meets rescuer B elsewhere; B sees A's SOS. This shows store-carry-forward, the main result of the paper. | Screenshot of B's queue with A's SOS. |
| R-TST-5 | P1 | Update the demo guide (`mesh_engine/docs/demo-guide.md`, `online-backend/docs/demo-guide.md`) for the new Flutter app instead of the debug harness. | A teammate can run the demo from the guide. |
| R-TST-6 | P1 | The engine manifest already declares the foreground service types (`location|connectedDevice|specialUse`); check they survive the manifest merge into the Flutter app, and test service start on both team phones (Redmi Note 12 Pro, Nothing Phone 3a Lite). | Service starts without crash on both. |

---

## 9. Decisions needed from the team

1. **Routing vs locations** (R-MAP-6): locations plus distance/bearing only (recommended), or attempt online routing hand-off?
2. **Offline names** (R-BE-3 vs R-ENG-3): rescuer directory download (smaller change, recommended) or a profile record in the mesh?
3. **Mock features** (Inventory, Team Chat, Mesh Chat, voice assistant, emergency contacts): hide for the demo, or build? None has engine or backend support today.
4. **Map tiles source** for offline use (R-MAP-5).
5. **Binary tracking** for the `.aar`/`.jar` (R-REP-7).

## 10. Suggested order

1. R-REP-1 … R-REP-6 (restore and rebuild; nothing else works without it).
2. R-APP-1 … R-APP-6 and R-SUR-1 … R-SUR-4 (real login, engine start, real SOS).
3. R-RES-1 … R-RES-7 and R-MAP-1 … R-MAP-5 (rescuer data, SOS alerts, map).
4. R-TST-1 … R-TST-3 (prove it on phones).
5. P1 backend items (R-BE-1 … R-BE-4), then the rest.
