# Automatic contacts and direct-neighbor SOS — 0.10

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

## What an SOS means

An SOS is a persistent emergency request, not a chat message or an automatic call to emergency services. On survivor A, type test help text and press **Create SOS with current real observation**. The engine stores a protected signed/encrypted event containing the text and current battery/cached-location observation. Require `STORED durable=true` before treating it as saved. Missing location stays unavailable. A new request gets a new event ID.

Phones carry encrypted copies so an authorized rescuer can later collect them even after A disconnects. Copying/uploading does not resolve the emergency. A or a provisioned lab rescuer explicitly closes the selected event after resolution. Verified closure is another protected record, propagates, and prevents old active copies from reopening it. Select the creation record ID before closing; default foreign survivors cannot close or read private details. Security remains TEST_ONLY lab provisioning; no public emergency-service backend is integrated.

## Direct-neighbor awareness feature

**Implemented feature: immediate neighbors can learn that a directly connected survivor has reported an emergency.** When A creates a durably saved SOS, it announces the signed encrypted event on its authenticated direct BLE/Wi-Fi contacts. B verifies signature/authority and that the event certificate's origin fingerprint equals the connected peer's fingerprint, retains the event, then posts a normal Android notification and records a persistent public inbox entry.

- B sees **Direct neighbor reported an SOS**, event ID/origin fingerprint and last-known ACTIVE/CLOSED status. No private help text, exact location or battery reading is disclosed. These require own-source or authorized rescuer read.
- Direct neighbor means an authenticated one-hop application contact, not a measured distance or proof that a person is physically in sight. IDs identify installations, not named people. Disconnection does not mean resolved; inbox status is last observed.
- Relayed A→B→C records remain encrypted and useful for rescue, but C does not get a “nearby A” alert unless C directly contacts A. B never announces A as B's own emergency.
- Repeated announcements, both radios, reconnection and restart do not repeatedly notify the same event. Verified closure updates inbox and clears the summary notification when no known active alerts remain. Closure arriving before creation suppresses old-active alerts. Multiple active events share one Android summary notification; all IDs remain visible in the inbox.
- Notifications require Android permission and an enabled **Direct-neighbor SOS alerts** channel. System DND/OEM restrictions are respected. Denied notification permission still leaves **Inspect direct-neighbor SOS alerts** available. Tapping a notification opens the harness; use that inbox button for IDs/status. Stop native service stops monitoring; this is not a boot/background restart service.
- One retained own-event assertion is sent per15 s periodic round, rotating historical events. New local SOS/closure and contact confirmation request immediate eligible announcements; current selection is preferred. Transmission can be delayed by radio setup, congestion or failure. No instant-delivery guarantee is claimed. Protected-cap rejection shows failure and does not claim a saved alert/record. Inbox bound128 event IDs; no silent eviction of closure history.

Public awareness is intentional user-authorized disclosure of SOS existence/status to direct contacts, extending the earlier relay-only private-read policy. It does not grant decryption or closure permission. Never place private help/location in notification text or diagnostic exports.

## Automatic Wi-Fi Direct

Start native service with Wi-Fi enabled and required nearby/location permissions. **No address entry or Connect tap is needed for normal operation.** The engine advertises/discovers the `mrbean._mrbean._tcp` DNS-SD service and automatically selects fresh MRBEAN candidates. Lower signing fingerprint initiates, reducing simultaneous invites. Advertised identity is only a hint: the authenticated socket handshake must match it. Unknown Wi-Fi devices are not automatic candidates. Manual address controls remain optional debug fallback.

Discovery windows15 s, every60 s for first2 min then180 s. Hints expire180 s; cache32 addresses; least-recently-served candidate rotation. Attempts have30 s floor and bounded failure backoff60/120/180 s. Only one P2P group/contact at once. After120 s, an eligible different contact may trigger group teardown/rotation. Socket/group cancellation retains committed records; exact checklist repairs after reconnect. A manual Disconnect is temporary: automation resumes after cooldown. Stop native service to stop all automation.

Local-service registration/channel loss retries automatically. Android controls radio enablement, runtime permissions and pairing invitations: the engine cannot bypass an OS confirmation dialog. Grant/enable prerequisites once, accept any system pairing prompt, then selection/retry/sync run in the engine. Vendor DNS-SD support and prompts need real checks. BLE remains independently automatic when permitted. Internet is not required.

Implementation uses Android's [Wi-Fi Direct service discovery API](https://developer.android.com/develop/connectivity/wifi/nsd-wifi-direct), checked2026-10-10; no external lookup service is used on the phone.

## Why the phones had different heads

Version0.9 elected each phone before a connection existed and then froze both self-affiliations. Thus head=coordinator was true on each phone while the two phones still had different leaders. Version0.10 allows **self-elected singletons to join after late contact**. With two connected current-version phones and fresh controls, the head/coordinator pair should converge across both within a few15 s heartbeat rounds.

Head election rank is frozen for its head generation, avoiding opposing decisions from continuously changing uptime scores. Singletons prefer a direct established head, otherwise the greatest frozen rank with smallest-fingerprint ties. Actual multi-member clusters keep healthy affiliations and bridge without forced merge. A returning isolated old head can rejoin; an established group can remain a bridge. No indirect/unreachable head is accepted. Failure grace/jitter/settling and offline data independence remain unchanged. Cluster wire version2 adds direct-member count; **upgrade both phones**.

## Phone checks for this update

1. Install the new APK on both phones using `adb -s SERIAL install -r artifacts\mrbean-foundations-debug.apk`. Preserve data/authority. Start services after location/nearby/notification permissions; keep Wi-Fi on and internet off. Turn Bluetooth off for a Wi-Fi-only run. Do not enter addresses. Wait through discovery/backoff and accept any Android prompt; require WIFI_CONFIRMED and verify matching record IDs/hash after automatic sync. Test Wi-Fi off/on and reconnection without touching Connect. Record vendor prompts/timing.
2. Let each service run alone for more than5 s, then bring phones into contact. After a few heartbeat rounds, compare full Head and Coordinator IDs across phones. With only these two nodes they should agree. Confirm controls show fresh heartbeat ages. Stop head service and check recovery/continued sampling; reconnect and check singleton rejoin.
3. Keep B unprovisioned. Enable its SOS notification channel. On A create a fresh test SOS and require durable=true. B should notify and list the ID in **Inspect direct-neighbor SOS alerts**. Own-source/rescuer private reads on B must still deny. Reconnect/restart B: no repeated notification for that same event. A creates a different SOS: a new alert is expected.
4. Close A's selected SOS, synchronize and inspect B's CLOSED state. Replay old creation: no new alert/reopen. Deny B's notification permission on a separate run: inbox must still record the event. Do not clear app data as a repair step.
5. With a third phone, disconnect A after B receives its event, then connect B→C. C can replicate it but must not label A as a direct-neighbor SOS. Later C directly connects to A: A can announce its own still-active event and trigger one alert.

Host tests/build results are separate from these phone checks. User reported manual Wi-Fi connection and differing head IDs on the previous version2026-10-10; automatic contacts, repaired head convergence and Android SOS notifications remain READY_FOR_USER_CHECK until observed on phones.
