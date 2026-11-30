# Phase 7 guide — real Wi-Fi Direct

Status: READY_FOR_USER_CHECK. One P2P group/contact at a time. Wi-Fi group owner is an Android radio role, independent of the MRBEAN head.

Current0.10 update: Wi-Fi service discovery, selection and retries are now automatic. Follow [the updated guide](../automatic-wifi-neighbor-sos.md) without typing addresses. The manual address steps below remain optional debug fallback for the original0.9 checkpoint.

1. Install the same new APK on both phones. Turn mobile data/internet off; keep Wi-Fi on. Grant **Request Wi-Fi Direct permissions** (Nearby Wi-Fi on Android13+, fine location on older phones). OEMs may also require the system Location switch. Restart native service after granting permissions.
2. Start native service on both. Inspect **Wi-Fi Direct peers / discovered addresses**. Discovery runs15 s windows every60 s initially, then every180 s after2 min. Type a currently listed address and press **Connect selected Wi-Fi Direct address** on ONE phone. Accept Android pairing prompts on the other. Addresses are unverified and may be randomized. Record any vendor Settings steps actually needed.
3. Require WIFI_CONFIRMED and signed peer fingerprint, not CONNECT_REQUEST_ACCEPTED or GROUP_FORMED. Disable Bluetooth for a Wi-Fi-only test. Create an encrypted routine or SOS on A; press **DEBUG sync over confirmed Wi-Fi Direct**; inspect checklist and encrypted metadata on both until complete. Busy/cooldown can delay triggers. A normal automatic120–180 s run is separate evidence.
4. Record ID/hash/count; connect the same phones over BLE and sync. Same envelope must deduplicate. Interrupt Wi-Fi and reconnect: committed records remain; retry repairs missing records. Record failures rather than inferring success from a connection.
5. Three-phone sequential bridge: A→B; **Disconnect Wi-Fi Direct group**; wait for group removal; B→C. C must retain identical A IDs. Also test BLE A→B then Wi-Fi B→C. Two phones cannot prove the full three-role bridge. Simultaneous groups are not assumed.
6. Stop service, disable Wi-Fi, deny permission, cancel pairing and test20 s timeout on separate runs. Stored records remain; BLE works independently where permitted. Inspect group removal before reconnecting; it is asynchronous. If vendor cleanup fails, remove stale group in system Settings and restart service.

The adapter uses a local group-owner socket on38471, fresh signed handshake and existing12-byte framing/record/checklist/ACK formats. INTERNET permission permits local sockets; no external probes/uploads exist yet. Limits:512-byte frames,16 KiB logical messages,64 queued messages,10 s handshake,20 s connection/socket setup,120 s receive idle and30 s keepalive. Reader/writer threads keep IO off the UI/repository owner. Separate transport contact keys prevent sending a Wi-Fi response over BLE; envelope IDs exclude transport.

Android references checked2026-10-09: [Wi-Fi P2P overview](https://developer.android.com/develop/connectivity/wifi/wifip2p), [P2P connections](https://developer.android.com/develop/connectivity/wifi/wifi-direct). Hardware behavior remains pending vendor checks.
