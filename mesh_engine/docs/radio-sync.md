# Radio and checklist contracts

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

## Owners and interfaces

NativeEngineService runs a HandlerThread for sampling, BLE callbacks and diffusion scheduling. DebugSecurity's single executor owns the encrypted SQLite repository, identity/key initialization, snapshot protocol and authorized reads. Network sends occur only after repository work returns; no transaction waits for radio. ChecklistSync.Store and DiffusionScheduler.RandomSource are platform-free test boundaries. The Android library owns real adapters; the harness only requests controls and renders safe state.

The original MeshEngine lifecycle facade remains a separate smoke-test API. NativeEngineService.start(Context,Profile) is the explicit native execution entrypoint; a host Application implements Provider.security(). Service is private/non-exported, START_NOT_STICKY, no boot restart. Stop closes subscriptions/scans/GATT and cancels timers, while already-submitted persistence may finish. XML's60 s baseline is used in both profiles; no accelerated DEBUG time is claimed. All production key-policy/issuer choices remain OPEN.

## BLE v1

Service UUID `8bc42dc0-621a-4b80-a647-12a880c00401`; RX write UUID ends0402; TX read ends0403. Compact service-only connectable low-power advertising. Initial120 s scan boost10 s per20 s, then5 s per30 s. A client connects directly without assuming pairing prompts absent. Both phone roles are implemented; missing advertiser/server is explicit. At most8 links; retry cooldown30 s, peer stale120 s, signed keepalive30 s. Client serializes one GATT operation, requests MTU185, uses MTU23 fallback, writes RX with response and polls TX reads (250 ms when empty; about10 ms after data). This prototype favors compatibility/visibility over measured radio/battery efficiency.

Fragment header, big-endian: magic byte0x4d, version byte1, message ID int32, fragment index uint16, fragment count uint16, total length uint16. Header12 bytes; ATT payload20–512 bytes. Logical message1–16384 bytes, ordered single assembly/link, max2048 fragments, fixed10 s assembly deadline. Reject incomplete, duplicate/reordered, inconsistent lengths/version/size. Queue bound4096 fragments/link. No legacy insecure fallback protocol.

HELLO type1: protocol1, checklist capability1, length-prefixed RSA public DER and random32-byte nonce. PROOF type2 signs domain, sender/receiver signing fingerprints and both nonces. Deadline10 s from candidate creation, including setup in this prototype. Self-link and stale/invalid proofs fail. Both sides compute an identical session ID from sorted identities and their nonce tuple. Lower signing fingerprint prefers GATT client; replace duplicate confirmed links by direction then deterministic session-ID tie. These are self-signed integrity claims, not real person/rescuer identity.

APPLICATION type3: per-direction increasing int64 counter, bounded body and signature over domain/session/sender/counter/body. Exact next counter required; signature/session mismatch or replay closes link. This authenticates commit outcomes and inventory messages to the proved peer key. Encryption is per-record, not link-level confidentiality: inventory IDs/hashes and public credential announcements are visible metadata.

Body0 is keepalive;10 manual canonical-envelope transfer;11 commit outcome (ID/hash/durable/outcome);12 public TEST_ONLY rescuer encounter credential/proof. Rescuer proof binds separate device proof key to the fresh BLE session ID, checks pinned issuer and matching public lab recipient, and never transmits recipient private material. Peers announce at connection; restart service after local grant import/removal to renegotiate. Valid encounter/new contact prompts immediate eligible sync, with bounded coalescing.

## Checklist v1

Application body types20–30: OPEN, reserved21, PAGE22, PAGE_REQUEST23, RECORD_REQUEST24, RECORD25, ACK26, TURN27, DONE28, BUSY29, SNAPSHOT_ITEM_UNAVAILABLE30. Every message has a bounded UUID session token in addition to signed BLE session binding. Big-endian integers and length-prefixed UTF-8/binary fields; record IDs/content hashes are exact64-hex strings. Unknown/trailing/malformed fields abort safely.

OPEN freezes each participant's retained inventory (max512 entries); initiator fetches remote pages first, then TURN lets the peer fetch initiator pages. Pages have index,total,count and at most8 exact ID/hash entries; duplicate IDs or inconsistent totals reject. Priority: protected first, then within-stream rank of routine recency, stable record-ID tie. Cross-generation counters never merge identities. Same-ID/different-hash is requested and flagged by repository, never overwritten as an ordinary duplicate.

Each missing entry is requested individually (bounded one-record batch). Sender checks snapshot membership and current retained content; a pruned item returns explicit unavailable. Receiver decodes bounded canonical envelope, validates signature/profile through repository, inserts/prunes/commits and rechecks exact retained hash before durable ACK. Failure/conflict/capacity reports durable=false. Sender verifies ACK identity/hash/outcome consistency; it does not delete local data on remote ACK. Statements of peer durability are signed peer claims, not proof against a dishonest phone.

One bulk session across peers, simultaneous initiators use signing-ID priority. Session20 s maximum, inactivity10 s, failed cooldown30 s. A timeout/drop does not roll back already committed independent records. Resume uses fresh exact inventories, not a fragile in-memory cursor or maximum sequence. ACK loss can cause duplicate retry; exact identity deduplication keeps one stored item. New arrivals/snapshot mutations enter a later repair; peer omission never requests deletion. Retention/global cap can make full inventory equality impossible, so completion/rejection metrics are explicit and not a world-completeness claim.

Diffusion samples an independent uniform integer delay120000–180000 ms each cycle, skips missed cycles and rotates sorted confirmed peers. Urgent eligibility has a5 s gap and is deferred while busy; routine work cannot overlap. No peer means no data loss. Real SOS generation, Merkle, Wi-Fi, strategy/coordinator routing and delivery adapters are later phases.

## Evidence and primary references

Frame/handshake/nonce/message proofs, protocol paging/gaps/interruptions/ACK loss/capacity and injected timing use host fixtures; real Android adapters only have compilation/lint until Phase3–5 device checks. Foundation device XML is separate and cannot prove this radio path. No throughput/battery/vendor coverage claim.

- [Foreground service types and prerequisites](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Bluetooth permission differences](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)
- [BluetoothGatt](https://developer.android.com/reference/android/bluetooth/BluetoothGatt)
- [BluetoothGattServer](https://developer.android.com/reference/android/bluetooth/BluetoothGattServer)
- [BluetoothLeAdvertiser](https://developer.android.com/reference/android/bluetooth/le/BluetoothLeAdvertiser)
- [LocationManager cache and updates](https://developer.android.com/reference/android/location/LocationManager)

## Phases6–8 extension

Native service now also owns Wi-Fi Direct contacts and cluster controls. Both radios use Peer/PeerListener, signed session messages and exact shared checklist; contact routing includes transport, stored identity does not. Body40 is a versioned signed cluster heartbeat, scheduled15 s on maintained links. Radio congestion can delay receipt; local60 s freshness/10 s grace handles uncertainty. The test guide requires observing actual receipt/recovery. P2P discovery windows alone do not justify heartbeat timing. Wi-Fi socket IO uses separate threads and bounded64-message transmit/incoming callback queues; one group/contact baseline. Setup/permission/timeout states remain explicit. No probes/server requests exist yet despite local-socket INTERNET permission. See [SOS/Wi-Fi/cluster contracts](sos-wifi-clusters.md) and Phase06–08 guides for complete new controls, framing, authority, role and failure behavior.

## Current0.10 feature update

See [automatic contacts and neighbor SOS](automatic-wifi-neighbor-sos.md): MRBEAN DNS-SD auto-selection/retry replaces required address entry; isolated heads now join after late contact (cluster wire2, frozen head rank/member count), while established groups bridge. Body41 carries an origin-bound one-hop encrypted SOS assertion; receiver pins authority and requires event origin=authenticated peer, commits before alert, persists deduplicated public inbox and reconciles closure. Public emergency status is intentionally shared; private help/location remain encrypted. Notification permission/channel/DND still apply. No relay-as-nearby inference or distance claim. Current host/build evidence is automatic-neighbor-summary.json; phone checks remain pending. Older Phase08 artifacts/results are historical snapshots.
