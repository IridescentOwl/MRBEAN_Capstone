# Debugging and test commands

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

Start with [the complete app/control reference](debug-app.md). Keep initial store metadata and the failing step; do not clear data as a first repair.

## Build and automated tests

```powershell
cd F:\projects\capstone\mrbean\mesh_engine
. .\scripts\env.ps1
.\scripts\build.ps1
.\gradlew.bat --no-daemon :engine:assembleDebug
python scripts\verify-apk.py
```

Build runs host tests, app/test APK assembly and lint. It preserves/initializes the desktop lab authority; only public assets enter DEBUG. Python packaging check verifies actual private DER keys and JDBC native binaries are absent. SDK/JDK/Gradle caches are local and ignored. A network is needed only for missing build dependencies, not offline operation. Do not delete the lab authority to resolve a build failure: that changes trust and breaks existing provisioning.

With only the intended test phone connected/unlocked and USB debugging authorized:

```powershell
adb devices -l
.\gradlew.bat --no-daemon :engine:testDebugUnitTest :harness:connectedDebugAndroidTest
```

Four instrumentation tests exercise lifecycle/profile buttons, disposable native SQLite restart/rollback and isolated Android Keystore aliases. They do not exercise real sensor/background behavior or two-phone BLE. Run the Phase3–5 manual guides afterward. Host reports: `engine/build/reports/tests/testDebugUnitTest/index.html`; device reports: `harness/build/reports/androidTests/connected/debug/index.html`; device XML: `harness/build/outputs/androidTest-results/connected/debug/`. Lint reports: `harness/build/reports/lint-results-debug.html` and release counterpart. Preserve XML before a later Gradle run overwrites it. `--rerun-tasks` can explicitly force a fresh host run when needed; avoid unnecessary clean/cache deletion.

## Install, inspect and collect safe evidence

```powershell
$phoneSerial='ACTUAL_ADB_SERIAL'
adb -s $phoneSerial install -r artifacts\mrbean-foundations-debug.apk
adb -s $phoneSerial shell am start -n org.mrbean.harness/.MainActivity
adb -s $phoneSerial shell getprop ro.product.model
adb -s $phoneSerial shell getprop ro.build.version.release
adb -s $phoneSerial shell getprop ro.build.version.sdk
adb -s $phoneSerial shell dumpsys activity services org.mrbean.harness
```

Tap Export native / BLE / sync diagnostics, then:

```powershell
adb -s $phoneSerial pull /sdcard/Android/data/org.mrbean.harness/files/runtime-diagnostics.txt docs/evidence/phone-runtime-diagnostics.txt
adb -s $phoneSerial logcat -d -v threadtime -s MRBEAN AndroidRuntime > docs/evidence/phone-app-logcat.txt
```

Log filters collect engine lifecycle and crashes; add specific Bluetooth system tags only when diagnosing a radio failure and review them before sharing. Diagnostics contain peer/source IDs but no private payload. Avoid dumping unrelated apps' logs or private databases. Record app version, model/OS/API, profile, permissions/toggles, both phone inventories and timing. Give each phone a distinct filename. The activity doesn't auto-refresh every result; Inspect buttons capture current snapshots.

To test ordinary restart, stop native service, then `adb -s $phoneSerial shell am force-stop org.mrbean.harness` and reopen. No automatic collection restart is expected. Do not use `pm clear` or uninstall during persistence checks. Phase2 explicitly permits a destructive clear only on a deliberately disposable revocation-test installation.

## Outcome reference

| Outcome/state | Meaning / next useful action |
|---|---|
| unauthorized/offline ADB | Unlock/accept RSA USB prompt, reconnect a data-capable cable; then re-list devices. |
| STOPPED lifecycle vs native service | Independent controls: native service owns actual sampling/BLE. Stop both before profile changes. |
| NATIVE_START_DENIED_OR_UNAVAILABLE | Start from visible app; check permissions/service prerequisites and crash log. Stop/start after permission/toggle changes. |
| PERMISSION_DENIED/PROVIDER_DISABLED/UNAVAILABLE/CACHED | Honest location availability; inspect own encrypted record privately for age. Cached is not a fresh fix. |
| STORED / DUPLICATE, durable=true | Exact validated content committed and retained at that transaction. It may later be pruned under documented policy. |
| CONFLICT, durable=false | Same ID/different content; retained original and metadata conflict. Never replace silently. |
| CAPACITY / NOT_RETAINED, durable=false | Can't retain under latest/protected/cap rules, or older routine pruned. Check starting inventory and cap; no false ACK. |
| STORAGE_FAILURE, durable=false | Transaction rolled back; inspect stable counter/inventory. Fixture failure injection is not real disk failure. |
| DEBUG_REQUIRED / DEBUG_LAB_REQUIRED | Mutation/manual protocol tool requires DEBUG; stop both engines then switch. Private reads remain engine-authorized in NORMAL. |
| NO_SELECTED_RETAINED_RECORD | Selection absent/pruned. Select latest own or a retained ID from metadata; not a key/grant failure. |
| FOREIGN_SOURCE_READ_DENIED | Expected survivor privacy. Own signing identity doesn't own foreign replicas. |
| RESCUER_NOT_PROVISIONED / UNAUTHORIZED_CREDENTIAL | Default survivor, wrong issuer/device or cleared/replaced identity. Provision intended lab R only, using its current exported public proof key. |
| SECURITY_DENIED_OR_UNAVAILABLE / STORE_OR_SECURITY_UNAVAILABLE | Provider/key/storage or malformed input; inspect safe logs. Release variant intentionally lacks debug trust assets. Don't bypass validation. |
| BLE_PERMISSION_DENIED / BLUETOOTH_OFF / BLE_UNSUPPORTED | Grant correct OS-specific permissions, enable Bluetooth or test supported hardware. Native sampler can still run degraded. |
| GATT_SERVER_UNAVAILABLE / ADVERTISE_FAILED_N / SCAN_FAILED_N | System/OEM radio capability/failure; record numeric code/device, stop/start and retry. Host tests don't prove support. |
| DISCOVERED / HANDSHAKE_PENDING | Not yet an application peer. Allow up to10 s handshake inside scan/retry windows. |
| BLE_PROTOCOL_REJECTED / BLE_BACKPRESSURE | Bounds/version/order/signature/replay/timeout rejected or queue saturated. Connection closes; retain metadata and reconnect. |
| NO_CONFIRMED_PEER | Start both native services, inspect permissions/advertiser/scanner and scan window; discovery isn't confirmation. |
| PEER_BUSY / TIMED_OUT_RECONCILE_ON_NEXT_CONTACT | Bounded bulk session ended/deferred. Commits remain; wait cooldown/routine interval or DEBUG sync. |
| SYNC_REJECTED_OR_STORAGE_FAILURE | Malformed/state-invalid protocol or store error. Compare metadata/logs; reconnect and reconcile, never delete data to hide it. |
| SYNC_SNAPSHOT_OR_STORE_UNAVAILABLE | Snapshot bound512 exceeded or repository unavailable; reduce controlled fixture load/cap through deliberate policy, not silent truncation. |
| COMPLETE_LOCAL_VIEW / COMPLETE_WITH_REJECTIONS | Comparison finished, with or without explicit local rejections. Neither promises whole-cluster completeness or absence of new arrivals. |
| VERIFIED_TEST_ONLY_RESCUER | Fresh session-bound issuer/device proof verified. Lab-only; progressive private read still requires engine authorization. |

## Git/checkpoint handling

Source, guides and sanitized evidence belong in Git. `.tooling`, private authority files, grant bundles, build output and machine-specific local.properties stay ignored. The user committed the original Phases0–2 baseline as `5823aab`. This environment still cannot write `.git/index.lock` despite granted directory permissions; later changes are saved but no new commit is falsely claimed. After review, commit the Phase3–5 work locally with an accurate message. Historical phase separation cannot be recreated merely by assigning different messages to the final shared files.

When phone testing ends, fill each checkpoint's manual table with actual outcome/evidence, preserve the corresponding XML/metadata, and commit the evidence separately. A failing sensing/radio/privacy/retention check blocks claiming that phase PASS even if the APK compiles.

## SOS/Wi-Fi/cluster troubleshooting

Use Phase06–08 guides and the combined batch guide. Install the same0.9 APK everywhere: older0.6 peers reject SOS profiles. SOS requires native service; select the creation ID from encrypted metadata before closing. INVALID/durable=false is a rejected closure, not a stored state change. Ordinary foreign survivors must fail. Protected saturation cannot be fixed by retrying without a safe capacity decision; do not delete proof silently. Query requires provisioned rescuer, fresh page proof and a snapshot younger than120 s; restart query for later arrivals. Credential itself does not expire. Authorized text is only on screen; omit it from bug reports.

Wi-Fi: enable Wi-Fi and required nearby/fine-location permission, restart service, discover, type a listed address, initiate from one side, accept system prompt. CONNECT_REQUEST_ACCEPTED is not WIFI_CONFIRMED. Android busy/failure codes are preserved; wait for asynchronous group removal or remove stale group in system Settings before retry. BLE remains independent. Disable BLE to prove Wi-Fi-only transfer. SOCKET_READ_CLOSED/WRITE_CLOSED, timeout or queue-full closes contact without deleting commits; reconnect/sync repairs exact gaps. Discovery windows/cooldown can mean waiting before a new address appears.

Cluster: ELECTING is a temporary role state, not collection failure. Initial settle5 s; stale60 s, grace10 s, jitter0–5 s, settle5 s on failure. Current adapter uses unavailable-signal battery fallback and publishes derived score. Stable foreign heads remain bridge contacts intentionally. Wi-Fi group owner need not match head. G2 head/coordinator IDs match; external responsibility remains NOT_IMPLEMENTED_PHASE_10. Capture metadata snapshots on each phone before/after loss/return plus exact Android/model/profile. No hardware success is inferred from simulations.

Git: user committed Phases3–5 as b88fd13. This session cannot create .git/index.lock; Phase6–8 source/docs/evidence remain uncommitted. Run ordinary Git from an authorized local terminal to review/commit. Never include ignored .tooling private keys or lab grants.

## Current0.10 feature update

See [automatic contacts and neighbor SOS](automatic-wifi-neighbor-sos.md): MRBEAN DNS-SD auto-selection/retry replaces required address entry; isolated heads now join after late contact (cluster wire2, frozen head rank/member count), while established groups bridge. Body41 carries an origin-bound one-hop encrypted SOS assertion; receiver pins authority and requires event origin=authenticated peer, commits before alert, persists deduplicated public inbox and reconciles closure. Public emergency status is intentionally shared; private help/location remain encrypted. Notification permission/channel/DND still apply. No relay-as-nearby inference or distance claim. Current host/build evidence is automatic-neighbor-summary.json; phone checks remain pending. Older Phase08 artifacts/results are historical snapshots.
