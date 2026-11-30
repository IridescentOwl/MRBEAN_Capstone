# MRBEAN native mesh engine

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

> **Audit note (2026-10-14):** the complete, code-verified description of what is built — section by section against the specification, with exact formats, parameters, deviations and verification status — is [implemented_architecture.md](implemented_architecture.md). This page is the shorter historical overview kept from the phase batches. For a plain-language tour of all phases, read [engine_walkthrough.md](engine_walkthrough.md).

Authoritative inputs: `MRBEAN_Base_Architecture_Specification.md` and `MRBEAN_Phased_Implementation_Plan.md` supplied from Downloads (version 1.0, 2026-10-08).

`engine` is an Android library with plain Java lifecycle/config/status types and a small Android factory. `harness` depends on that library and owns one process-local engine through its Application. Lifecycle requests run on one serial executor and return a request ID, immutable status and error to a callback. Status reads are immediate. Callbacks are not guaranteed to run on the UI thread; the harness marshals UI updates to it. Start/stop are idempotent, close is final. Running means lifecycle enabled only; there are no sampling/radio jobs in Phase 0.

Hardware capabilities report PackageManager declarations, not functioning radios or current permission/link state. Compiled XML configuration is validated before replacement. Two data workers own separate synthetic (Phase 1) and encrypted lab (Phase 2) databases. Private payloads never enter logs or diagnostic exports.

| Component | Current implementation | Planned phase |
|---|---|---|
| Lifecycle/config/status | Implemented Phase 0 | Native service ownership in 3 |
| Source records/repository/retention | Implemented; native SQLite + shared SQL; host-tested; Android manual checks pending | 1 |
| Crypto/credential manager | Implemented TEST_ONLY lab protocol and Keystore adapters; G1/I2/device integration open | 2 |
| Battery/cached-location sampler | Native foreground service/cache-first real observations implemented; phone execution pending | 3 |
| Discovery/peer registry/BLE frames | Native GATT client/server and signed session framing implemented; two-phone checks pending | 4 |
| Checklist/sync scheduler/durable ACK | Exact snapshot pages, two-way commit ACK/repair and independent timers implemented; real diffusion checks pending | 5 |
| SOS/authorized closure/rescuer query | Immutable encrypted events, pinned closure verification and authorized8-item local pages; phone checks pending | 6 |
| Wi-Fi Direct adapter | Native group/socket contact, same signed frames/checklist; radio checks pending | 7 |
| Strategy/coordinator baseline | Custom direct-neighbor strategy, maintained-link heartbeat, G2 coupled coordinator; phone checks pending | 8 |
| Merkle/hybrid mode | Deterministic partition tree, negotiated per session inside `ChecklistSync`, SOS-first priority, legacy fallback, per-session metrics ([contract](merkle-hybrid-sync.md)); phone checks pending | 9 |
| Gateway/delivery/receipt adapter | `ProbeCoordinator` (G2/G5), signed-proof HTTP lab adapter, derived durable queue, signed receipts propagated over the mesh, laptop lab server ([contract](delivery-gateway.md)); phone checks pending | 10 |
| Five strategies/demo package | Custom, G-DMAC, MOBIC, passive, HEED-inspired adapters on a generalised controller; evaluation simulator; final demo guide ([strategies](cluster-strategies.md), [evaluation](evaluation/evaluation.md), [demo](final-demo-guide.md); current 0.12 demo: [demo-guide.md](demo-guide.md)) | 11 |

NativeEngineService owns sampling/BLE/diffusion on its HandlerThread, and shares the one encrypted repository/security worker with lab controls. The earlier lifecycle smoke controls remain independent and do not start native execution. Platform-free sampling/timer/frame/handshake/checklist logic has deterministic tests. One serialized owner per mutable subsystem; never wait for network callbacks within a database transaction. No frontend, map or backend deployment is included.

## Data and security boundaries

`records` defines stream identity, immutable envelopes, canonical binary encoding and bounded file decoding. `storage` implements shared schema and transactional repository through a small SQL adapter. `security` implements provider crypto, issuer credentials, challenge proofs and a device-wrapped vault. `DebugFoundation` exposes synthetic storage actions; `DebugSecurity` exposes explicitly laboratory-only encrypted record/provisioning/read actions. Both facades report correlated asynchronous outcomes and run database/crypto work off the UI thread. The reusable repository/crypto types are engine components, not a production frontend or a finished mesh network.

Phase 1 fixture identity/generation is isolated from the Android-scoped label/signing key identity so unsigned test data cannot contaminate encrypted relay storage. The encrypted store now holds labelled synthetic lab samples and REAL device observations; every envelope still uses TEST_ONLY lab recipient security. Own-source data is opened with the origin wrap after an engine identity check; rescuer data requires a pinned, device-bound credential and nonce proof. BLE forwards encrypted envelopes through the same validation/transaction owner; file import/export remains a separate lab adapter. Public session-bound rescuer announcements contain no recipient private key.

See `storage.md` for SQL/retention/result contracts, `security.md` for algorithms/trust/provisioning, `radio-sync.md` for sampling/service/BLE/checklist ownership and wire contracts, `debug-app.md` for every harness control, `debugging.md` for commands/errors, and per-phase checkpoint guides/results for checks and evidence.

Detailed Phase6–8 ownership, public/private boundaries and wire contracts: [SOS/Wi-Fi/clusters](sos-wifi-clusters.md). User reports sampling and phone connections working on Android16 Nothing3a Lite and Android15 LineageOS Redmi Note12 Pro; sync/privacy/new-phase checks remain pending.

## Current0.10 feature update

See [automatic contacts and neighbor SOS](automatic-wifi-neighbor-sos.md): MRBEAN DNS-SD auto-selection/retry replaces required address entry; isolated heads now join after late contact (cluster wire2, frozen head rank/member count), while established groups bridge. Body41 carries an origin-bound one-hop encrypted SOS assertion; receiver pins authority and requires event origin=authenticated peer, commits before alert, persists deduplicated public inbox and reconciles closure. Public emergency status is intentionally shared; private help/location remain encrypted. Notification permission/channel/DND still apply. No relay-as-nearby inference or distance claim. Current host/build evidence is automatic-neighbor-summary.json; phone checks remain pending. Older Phase08 artifacts/results are historical snapshots.

## Current 0.11 update (Phases 9–11)

New owners: `MerkleTree` (pure), Merkle mode inside the existing `ChecklistSync` owner; `org.mrbean.engine.delivery` (`ProbeCoordinator`, `HttpDeliveryAdapter`, `DeliveryRunner`, `Receipt`) with `AndroidDelivery` glue running network IO on its own `mrbean-delivery` thread and all store work through the shared security owner; `ClusterStrategy`/`ClusterStrategies` with five adapters on the generalised `ClusterController`; `MetricsLog` for metadata CSVs. Application bodies now: 10–12 manual/encounter, 20–39 sync (31–39 Merkle/negotiation), 40 cluster v3, 41 neighbour SOS, 42 coordination status, 43 receipts. No new component gates sampling, diffusion or rescuer reads. Host-only evaluation simulator lives in `engine/src/test/.../sim` and never enters the APK. See [decisions](decisions.md) for every Phase 9–11 choice.
