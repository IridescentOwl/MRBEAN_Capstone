# Stage 2: the Flutter app on the engine and server

Branch `stage2-integration`, 3 December 2026.

## Status

| Check | Result |
|---|---|
| `flutter analyze` | PASS (one deprecation note on the original profile switch) |
| `flutter test` (merge rules, fake channel, language toggle) | PASS, 18 of 18 |
| `flutter build apk --debug` | PASS; the APK holds only the three public keys |
| `flutter build apk --release` | **FAIL**: R8 reports missing annotation classes referenced by Tink (`errorprone`, `javax.annotation`) |
| Main flows on a Redmi (Android 15) | see below |

Checked by hand (driven over adb) on 3 December 2026, isolated server over USB, synthetic account:

| Flow | Result |
|---|---|
| Set server address, sign up, arrive on the survivor home | PASS |
| Home shows mesh status, battery, last position with age | PASS |
| SOS by slider: engine reports it saved; reaches the server linked to the account | PASS |
| "Check my role" after promotion switches to the rescuer view, offline access ready | PASS |
| Mesh scan and server refresh merge into one row per SOS, with source and distance | PASS |
| One summary notification on first sync | PASS |
| SOS detail; triage status survives an app restart | PASS |
| Online map with a grouped marker (survivor and SOS count) and nearest-SOS card | PASS |
| Restart with the server unreachable: cached data shown, marked offline | PASS |
| Log out and remove offline access: back to login, cache file emptied | PASS |
| Login with an existing account, survivor list, map without internet | NOT TESTED |
| Neighbour SOS banner, alert for a later new SOS, permission refusal | NOT TESTED |
| Two phones both running this app, release build | NOT TESTED |

Permissions were granted over adb, so the in-app permission prompt was not exercised.
The Redmi also synced over Bluetooth with the other phone's Stage 1 harness during this run, so the rescuer
screens included records from that mesh.

## Original UI restored

The screens use the original layout again, with live data in place of the sample values. Where there is no data
source (official alerts, safe zones, chat, inventory, offline maps) the control stays and says so or does nothing.
The sign-up role dropdown is not restored: the server sets the role, and new accounts are survivors.
The guide screen is unchanged and still shows sample content.

Rechecked on the Redmi after the restore:

| Flow | Result |
|---|---|
| Wrong password message; sign up with medical details; survivor home | PASS |
| SOS by slider, then uploaded (upload counter reaches 0) | PASS |
| Profile: medical ID, emergency contact, mesh off banner and Start | PASS |
| Hindi on home and profile (tab labels stay English, as originally) | PASS |
| Role check switches to rescuer home; map, grouped marker, nearest-SOS card, detail | PASS |
| Triage queue, survivor list, map attribution position, log off, on the final build | NOT TESTED (phone was in use) |

Backend change: a second survivor account can now register and log in on a phone that already has one. The phone stays
linked to the first account, so SOS and records from it still show that person's name and medical details, and a
rescuer or admin cannot sign in on it unless it is their own. Covered by backend tests; not rechecked on a phone.

## How it fits together

`views` → view models (Provider) → `lib/mrbean/mrbean_engine.dart` → channel `org.mrbean/engine` →
`MainActivity.kt` → `MeshApi` (mesh) and `AccountManager` (server). There is no Dart HTTP client.
Merge rules are in `lib/data/rescue_data.dart`. The mesh protocol and record format are unchanged.

## Build and try it

Engine binaries in `Frontend/android/app/libs` come from `mesh_engine/`:
`gradlew :engine:assembleRelease :client:jar`, then copy `engine-release.aar` as `mrbean-engine.aar`,
`client.jar` as `mrbean-client.jar`, and the three `*-public.der` files to `app/src/main/assets/lab/`.
Rebuild them after any engine change. `mesh_engine/scripts/export-for-flutter.ps1` does this only where
`mesh_engine/.tooling` exists.

```
cd Frontend
flutter build apk --debug
```

Isolated server over USB: [lab-server.ps1](lab-server.ps1), then `adb reverse tcp:8090 tcp:8090` and set the
app's server address to `http://127.0.0.1:8090`. Its admin password is written to `admin.txt` in the run folder.
Plain HTTP works only in debug and profile builds.

Do not run the harness and the app's mesh on one phone at the same time.

## Choices made without an explicit decision

- D1: server calls through the native `AccountManager`.
- D2 (hole B2, claiming another phone's fingerprint): **not fixed**. Not safe for public use.
- D3: no offline tiles. Markers show on a plain background without internet.
- D4: backend merge behaviour unchanged, so a server position replaces a mesh one only if its GPS fix time is later.
- Survivor battery and last position come from a new bridge call (`device`), not the engine's records.
- No new Dart or Android dependencies.

## Not done

Guide and checklist content (the old static screen remains, including its fixed readiness figures); offline map
tiles; heat map; battery history; survivor history from `survivors/{fingerprint}`; sorting and filtering beyond
"open only"; shared triage state; full Hindi coverage and `.arb` strings (new text uses inline pairs, and the
rescuer detail is English only); proof that one particular SOS reached the server; release signing.
