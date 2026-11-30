# Phase 9 — Merkle / hybrid reconciliation contract

Status: IMPLEMENTED, host-tested, READY_FOR_USER_CHECK on phones. Version 0.11.

## Why this matters for a flood/hurricane deployment

The Phase 5 checklist sends the **whole inventory** (ID + content hash per record, about 136 bytes each) on every contact, even when two phones already hold the same data. In a shelter where many phones keep meeting each other, most contacts are "nothing new" contacts. BLE in this prototype moves only a few KB per second, and each extra radio second costs battery that survivors cannot recharge. Merkle comparison lets two phones with identical stores confirm that with one hash, and lets phones with a few differences find them in a handful of small requests. A rescuer passing briefly still gets SOS records first, because protected records are exchanged *before* the tree walk.

## Design decisions (all DELEGATED_DEFAULT, reversible)

| Decision | Choice | Reason (informed by inspection) |
|---|---|---|
| Where Merkle lives | Inside the existing `ChecklistSync` session owner | The spec requires "same transfer/persistence layer as Phase 5". Record request (24), record (25), durable ACK (26), unavailable (30), timeouts, cooldown, one-bulk-session rule and conflict handling are reused unchanged. Only inventory discovery differs. |
| Partition scheme | `MerkleTree` v1: fixed hex prefix of record ID. Root → 16 nodes (first hex digit) → 256 leaf buckets (second hex digit) | Record IDs are already SHA-256 values, so prefixes are uniformly distributed and **identical on every phone**. Positional trees over each phone's own sorted list would not align (spec §7 forbids this). Depth 2 is enough for the 512-record snapshot bound (≈2 entries per bucket). |
| Hashes | SHA-256 with domain strings `MRBEAN-MERKLE-LEAF-1`, `-NODE-1`, `-EMPTY-1`; leaf entries sorted by ID; length-prefixed fields | Same set → same root regardless of insertion order (tested). Domain separation avoids a leaf being confused with a node. Empty bucket hash is a fixed constant. |
| Verification | Receiver recomputes every received node/leaf and compares to the hash its parent promised | A corrupted or lying peer cannot make us skip data or inject entries; mismatch aborts the session (no silent downgrade to checklist). |
| Mode negotiation | New OPEN_V2 (type 31) carries capability bits + initiator inventory bytes. Responder picks mode and replies MODE (32) | Responder knows both sizes, so one side decides deterministically. |
| Crossover | **Encoded inventory bytes** of the larger side ≥ `4096` bytes (≈30 records) → Merkle; else checklist. DEBUG-adjustable (`0` forces Merkle) | Spec requires a byte-based configurable crossover. 4096 was picked because below ~30 records a checklist page round trip is already cheap; host tests show Merkle moving fewer bytes for equal 300-record stores. **Not a claimed optimum** — Phase 11 simulation reports the actual byte comparison. |
| Old (0.10) peers | They reject type 31 silently. If OPEN_V2 gets no answer before the 10 s inactivity limit, that peer uses plain checklist OPEN (20) for 10 minutes, then Merkle is offered again. New phones still answer old OPEN (20) | Mixed versions can still exchange data. A peer that merely went out of range is not marked "legacy" forever. |
| SOS first | Merkle fetch starts with PRIORITY pages (38/39) listing the peer's protected (IMPORTANT) IDs, fetched before the tree walk | Spec §7: "Do not require Merkle completion before a short rescuer encounter can deliver SOS." Tested: with 60 routine + 1 SOS, the SOS is the first record stored after 6 messages. |
| Snapshot | Both sides freeze their tree at session start | New arrivals are repaired on a later contact (tested). Peer omissions are never deletions. |
| Metrics | Each finished session produces a metadata-only `Report` (mode, outcome, bytes/messages each way, records stored on each side, inventory entries, tree requests, duration) written to `metrics/sync.csv` on the phone | Lets you show real phone numbers for checklist vs Merkle in the capstone report. No payloads or locations are written. |

## Engine fixes found by the Phase 11 evaluation

| Problem found | Why it matters in a disaster | Fix (same protocol, same ordering) |
|---|---|---|
| Snapshot ranking was O(n²) and recomputed SHA-256 stream keys / IDs / content hashes inside the nested loop and the sort comparator | With a few hundred records every sync session start blocked the store owner for a long time on a phone CPU — less time for actual transfer during short contacts | Each record's key, ID and hash computed once; per-stream sorted sequences + binary search for rank (O(n log n)). Ordering unchanged; all sync tests pass. |
| `RecordRepository.records()` issued one SQL query per record | Same: every session snapshot | One joined query. |
| Receivers re-downloaded **old routine records they cannot keep** (`NOT_RETAINED`: older than the 10 newest already held) on every contact; first simulation run showed ~7 300 such wasted transfers | Pure battery and airtime waste, repeated forever | Fetcher remembers exact `ID:hash` pairs it refused as NOT_RETAINED or CONFLICT (bounded LRU, 4096) and skips them. Neither outcome can change for the same bytes; nothing is deleted or reported as deleted. `sync.csv` column `skipped_unretainable`. Test: `olderRoutineRecordsTheStoreCannotKeepAreRequestedOnlyOnce`. |

## Wire messages (application bodies, inside the signed BLE/Wi-Fi session)

All begin with type byte + the 36-character session token, as in checklist v1. Big-endian integers; text/hash fields are length-prefixed UTF-8; hashes are exactly 64 lowercase hex characters.

| Type | Name | Fields | Direction |
|---|---|---|---|
| 31 | OPEN_V2 | capabilities int (bit0 checklist, bit1 Merkle v1), inventory bytes int | initiator → responder |
| 32 | MODE | mode byte (0 checklist, 1 Merkle), tree version int, responder root, responder inventory bytes | responder → initiator. Checklist mode is followed immediately by page 0 (22). |
| 33 | MERKLE_TURN | initiator root | initiator → responder after the first direction (replaces TURN 27) |
| 34 / 35 | NODE_REQUEST / NODE | level, index / level, index, 16 child hashes | fetcher ↔ server |
| 36 / 37 | LEAF_REQUEST / LEAF | bucket, offset / bucket, offset, total, count ≤32 × (ID, hash, important flag) | fetcher ↔ server |
| 38 / 39 | PRIORITY_REQUEST / PRIORITY_PAGE | page / page, total, count ≤32 × (ID, hash) protected entries | fetcher ↔ server |

Unchanged: 20 OPEN (legacy), 22–30. Order of a Merkle session: OPEN_V2 → MODE → (priority pages → missing protected records) → if roots differ: root node → differing level‑1 nodes → differing leaves (paged) → missing records one by one with durable ACK → MERKLE_TURN → same in the other direction → DONE (28). Bounds: snapshot ≤512, message ≤10 000 bytes, session ≤20 s, inactivity 10 s, failure cooldown 30 s (all from Phase 5).

## Code map

- [`MerkleTree.java`](../engine/src/main/java/org/mrbean/engine/sync/MerkleTree.java) — deterministic tree, node/leaf hash recomputation.
- [`ChecklistSync.java`](../engine/src/main/java/org/mrbean/engine/sync/ChecklistSync.java) — negotiation, both modes, metrics `Report`, legacy fallback.
- [`MetricsLog.java`](../engine/src/main/java/org/mrbean/engine/MetricsLog.java) — bounded metadata CSV files under `Android/data/org.mrbean.harness/files/metrics/`.
- `NativeEngineService` routes bodies 20–39 to sync and applies the persisted crossover at each session start.
- `DebugSecurity` DEBUG actions: `SET_SYNC_CROSSOVER`, `SET_STORE_CAP` (15–512), `SYNTHETIC_LOAD` (1–200 encrypted records labelled `SYNTHETIC_LOAD`, one stream per 10 records so latest-ten retention keeps them).
- Tests: [`MerkleSyncTest.java`](../engine/src/test/java/org/mrbean/engine/sync/MerkleSyncTest.java) (13 cases) plus all Phase 5 `SyncTest`/`PersistentSyncTest` cases now running through the negotiated open.

## Honest limits

- Crossover 4096 bytes is a test value. Phase 11 simulation gives byte measurements; no optimal crossover is claimed.
- Merkle saves inventory bytes, not record bytes: a phone that is missing 200 records still downloads 200 records one at a time.
- Store cap is still the G3 OPEN value (DEBUG default 15). Merkle only becomes useful above ≈30 records, so on phones you must raise the cap (DEBUG action) or force Merkle with crossover 0 to see it.
- Peer durability claims in ACKs are signed claims, not proof against a dishonest phone (unchanged from Phase 5).
