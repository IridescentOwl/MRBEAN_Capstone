# Phase 10 — optional internet path: probes, gateways and durable delivery

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

Status: IMPLEMENTED, host-tested (unit + real loopback lab server), READY_FOR_USER_CHECK on phones. Version 0.11.

## The disaster story this supports

Cell towers are down. Phones keep collecting and diffusing encrypted records offline (Phases 3–8) — none of that waits for anything here. Sometimes **one** phone reaches a working network: a survivor walks near a relief camp with a satellite/backhaul Wi-Fi, or a rescue boat carries a laptop hotspot. That phone should:

1. prove it has really reached the MRBEAN service (not a captive portal or a dead router),
2. upload what it carries — SOS first, then the newest location per survivor,
3. receive signed receipts and spread them back into the mesh so other phones stop wasting radio time on already-delivered records.

Meanwhile phones without a network should **not** all keep probing every minute forever (battery). The cluster head probes for its cluster; followers stop after ten failures *only while* the head is visibly covering them.

## Confirmed / delegated decisions

| ID | State | Choice |
|---|---|---|
| G2 | CONFIRMED (user, 2026-10-09) | Elected cluster head = probe coordinator. A follower with demonstrated access is a gateway and uploads **without** becoming head or triggering re-election. |
| G5 | CONFIRMED | Ten failed MRBEAN checks per disconnected episode for followers; no earlier delegation. |
| I3 | OPEN | Real MRBEAN URL/auth/response unknown. Implemented a **TEST_ONLY lab contract** and laptop server. Real endpoint integration remains NOT RUN. |
| Probe proof | DELEGATED_DEFAULT | Health response must be `MRBEAN-HEALTH-1:<fresh nonce>` signed by the pinned lab ingest key. Any other 200 (captive portal, wrong server, wrong key) = `SERVICE_UNAVAILABLE`. Reason: shelters often have captive Wi-Fi portals; "connected" ≠ "can deliver". |
| Outcome classes | DELEGATED_DEFAULT | `NETWORK_UNAVAILABLE` (no route/DNS/no network object), `SERVICE_UNAVAILABLE` (refused/5xx/invalid proof), `AUTH_REJECTED` (401/403), `TIMEOUT`, `NOT_CONFIGURED` (no endpoint; not counted). All except NOT_CONFIGURED count as failed checks. Ingestion rejection is per item. |
| Timing | From spec §9 | 60 s fixed start-to-start, 10 s probe budget (5 s connect + 5 s read), no overlap, no catch-up; gateway fresh 90 s and rechecked before every upload batch; 20 s upload timeout; follower recovery jitter 0–5 s; coordination stale 60 s; probe progress stale 90 s. |
| Network appearance | DELEGATED_DEFAULT | Android `NetworkCallback.onAvailable` allows **one** eligible probe even for a covered follower (so a survivor who walks into a hotspot uploads). It never resets the failure count; only a verified response does. |
| Delivery queue | DELEGATED_DEFAULT | Derived: every retained record without a validated receipt for its exact content hash is pending. Enqueueing is therefore atomic with the record commit (spec §5 transaction order) and needs no second write. Pruned records leave the queue with retention. |
| Upload order | DELEGATED_DEFAULT | Protected (SOS create/closure) first, then each source's newest routine, then fewer previous attempts. Max 8 items per batch, 8 batches per cycle. Items rejected/ambiguous in a cycle wait for the next fixed cycle. |
| Ambiguity | Spec §8 | Once bytes may have left the phone, a timeout/reset is `AMBIGUOUS`; the item stays pending and is retried with the **same record ID**. The server deduplicates by ID and returns the **same stored receipt**. |
| Receipts | DELEGATED_DEFAULT | `Receipt` = record ID, content hash, server item ID, server time, signature by ingest key. Stored in a bounded table (4096; receipts for no-longer-retained records discarded first). Propagated as body 43 (≤8 per message, rotating window) on every new contact and every 15 s heartbeat round; each one is verified before it retires work. A receipt never deletes a record and **never closes an SOS** (tested). |
| Coordination status | DELEGATED_DEFAULT | Body 42 beside each cluster heartbeat: incarnation, head term, per-incarnation counter (replay rejected), responsibility accepted (only a head *with* a configured endpoint), last outcome, probe progress age, gateway flag, failure count. Follower uses its **local** receipt time; coverage counts only from its current direct head. |
| Transport security | DELEGATED_DEFAULT | Lab HTTP is cleartext, enabled **only in the debug build** (`harness/src/debug/res/xml/network_security_config.xml`). Content stays encrypted per record; health and receipts are signed. Release keeps Android's cleartext block. |

## Components

| File | Role |
|---|---|
| [`DeliveryAdapter`](../engine/src/main/java/org/mrbean/engine/delivery/DeliveryAdapter.java) | Boundary for any future real endpoint (probe, batch upload, per-item status). |
| [`HttpDeliveryAdapter`](../engine/src/main/java/org/mrbean/engine/delivery/HttpDeliveryAdapter.java) | Lab wire contract over `HttpURLConnection` (Android binds it to the active/any Wi-Fi/cellular `Network`). |
| [`ProbeCoordinator`](../engine/src/main/java/org/mrbean/engine/delivery/ProbeCoordinator.java) | Pure policy: cadence, ten-failure budget, persisted count/episode, coverage, jitter, gateway freshness, body 42. |
| [`DeliveryRunner`](../engine/src/main/java/org/mrbean/engine/delivery/DeliveryRunner.java) | One upload pass on the delivery thread; partial acceptance retires only receipted items. |
| [`Receipt`](../engine/src/main/java/org/mrbean/engine/delivery/Receipt.java) | Signed receipt encode/verify. |
| `RecordRepository` | `pendingDelivery`, `storeReceipt`, `deliveryAttempt` (portable to Android 6 SQLite, no UPSERT), `receipts`. Additive tables `receipts`, `delivery_attempts`. |
| [`AndroidDelivery`](../engine/src/main/java/org/mrbean/engine/AndroidDelivery.java) | Android glue: separate `mrbean-delivery` thread, network callback, endpoint refresh every heartbeat, body 42/43 handling, metrics `probes.csv` / `delivery.csv`. |
| [`tools/LabIngestServer.java`](../tools/LabIngestServer.java) + [`scripts/lab-ingest.ps1`](../scripts/lab-ingest.ps1) | TEST_ONLY laptop endpoint: idempotent store by ID, signed receipts, token option, fault injection (`-RejectEvery N`, `-DropResponseEvery N`), loopback-only decrypted "HQ" summary (`-Decrypt`). |
| [`tools/LabIngestSmoke.java`](../tools/LabIngestSmoke.java) | Desktop smoke client; evidence in `docs/evidence/phase-10-lab-ingest-smoke.txt`. |

Threads: the service HandlerThread owns `ProbeCoordinator`; network IO only on `mrbean-delivery`; database work only on the security owner (the delivery thread waits ≤30 s for short owner operations and never holds a transaction across IO).

## Tests (host)

`ProbeCoordinatorTest` (7): persisted count across restart, network appearance no reset, success resets/new episode/90 s gateway window, outcome classes, fixed cadence/no overlap/no burst, head keeps probing, follower pauses only under fresh accepted current-head coverage, stale heartbeat or stale progress resumes with jitter, unconfigured head cannot accept responsibility, one network-hint probe, replay/malformed status rejected.

`HttpDeliveryTest` (6, real loopback HTTP + SQLite + RSA envelopes): signed health only (captive portal/wrong key rejected), auth vs service vs network classes, **stored-but-response-lost → retry same IDs → one stored item, identical receipt**, partial batch keeps rejected item pending with attempt count, forged receipt never retires work, SOS uploaded first and stays ACTIVE after acceptance, stale gateway uploads nothing, receipts verify and retire replicas' work without deleting records.

Bug found and fixed by these tests: a captive-portal HTML 200 had been misclassified as *network unavailable*; a rejected item was re-sent in the same cycle.

## Honest limits

- Lab server ≠ deployed MRBEAN backend; receipts prove lab ingestion only.
- Android may route the request over whichever network it considers active; vendor behavior with Wi-Fi Direct + infrastructure Wi-Fi simultaneously needs the phone check.
- Head coverage needs the 15 s maintained-link heartbeat (Phase 8); if links drop, followers resume probing after jitter, by design.
- No production dispatch, no notification to authorities, no claim that a receipt means anyone was rescued.
