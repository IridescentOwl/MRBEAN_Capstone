# Records, ordering and storage contract

> **Update 2026-10-25:** SOS no longer has open/close or help text. An SOS is one record with the current observation. It spreads through the mesh, and the origin alerts its direct neighbors 5 times, 60 s apart. Closures (`SosEvent.close`, `closeSos`, `CLOSE_SOS`) were removed and are refused. The app-wide public key is also returned at login and checked against the built-in key. Text below that describes SOS closure, help text or repeated alerts is historical. Current behaviour: [engine-api.md](engine-api.md), [decisions.md](decisions.md) ("SOS without open/close or text").

## Interfaces and ownership

`SourceStream(label,fingerprint,generation)` identifies a stream; `Envelope` owns immutable metadata and defensive byte-array copies. IDs are SHA-256 over versioned, length-prefixed stream encoding and the exact decimal sequence. No floating-point conversion occurs. Generations/key fingerprints are separate streams and never compared as chronological generations.

`SqlDatabase` supplies execute/query/begin/commit/rollback/close. Android uses `AndroidSqlDatabase`/SQLiteOpenHelper; tests use `JdbcDatabase` against actual on-disk SQLite. Schema and transaction/pruning SQL are shared. JDBC and its Windows native library are test dependencies only. This validates domain/SQL behavior, not Android provider/OEM behavior.

`RecordRepository` is the synchronized persistence primitive. The native debug facades additionally serialize all database work on their own worker; no database open, SQL or key operation runs on the main thread. Phase 1 and Phase 2 use different databases, preventing an unsigned synthetic fixture from being treated as a verified encrypted record. Repository callers must inject a validator; this is not an authorization/read API for private data.

## Transaction and result contract

`localSource` atomically persists one random generation and pins label/fingerprint. A changed local identity is rejected, not silently adopted. `generate` accepts only that local tuple and allocates counter+1 in the same transaction as insertion. Factory output must match the allocated tuple/sequence. Long.MAX_VALUE fails without wrapping. Valid returned own-source records advance the counter monotonically so a later local write cannot reuse their IDs.

Insert flow: validate → size check → exact duplicate/conflict check → insert → routine history pruning → global pruning → simulated-failure hook → retention check → commit. Failure rolls back counter, insertion, pruning and configuration changes. There are no delivery-queue requirements yet; external delivery is Phase 10.

| Outcome | Meaning | Durable acknowledgement allowed |
|---|---|---|
| STORED | Committed and retained | Yes |
| DUPLICATE | Identical canonical bytes already retained | Yes |
| CONFLICT | Same identity, different valid content; original preserved, hashes flagged | No |
| NOT_RETAINED | Old incoming routine lost latest-ten/global retention | No |
| CAPACITY | No permitted eviction; transaction rolled back | No |
| INVALID | Version/signature/shape/size/factory/sequence policy rejected | No |
| STORAGE_FAILURE | Transaction failed before confirmed durable success | No |

Same-ID conflict rows reference retained records and cascade when those routines are pruned. Different keys claiming the same label remain distinct visible stream rows; no owner is silently selected. `records()`/`inventory()` return exact retained identities/content hashes, including sparse gaps. They are full local snapshots under the repository lock; protocol paging/session snapshots arrive in Phase 5.

## Retention and capacity

Keep greatest ten ROUTINE sequences per stream; IMPORTANT records do not consume the routine ten. Under pressure, discard older routine history first, ranked by how many newer routines exist in that stream, then stream-key/sequence for deterministic ties. Never compare wall clocks or random generation IDs to order records globally. The latest routine in each represented stream and every important fixture are protected from this prototype eviction policy.

If only protected/latest records remain, reject rather than invent a G3 policy. This does not promise accepting one latest record for every arbitrary number of survivors: a new source can be rejected once protected/latest data saturates capacity. Limits apply atomically; an impossible reduction preserves the previous settings/store.

Defaults are 512 records, 4194304 retained canonical-envelope bytes, 8192 per record (integration E3, 2026-10-24; previously 15 records and 131072 bytes). Configuration is persisted in schema-1 SQLite. Encoded bytes exclude database pages, indexes, source metadata, vault files and keys; no physical disk bound is claimed. Reject malformed/oversized inputs before record persistence. The input constructor additionally bounds payload/public-key/signature allocation. Schema migration beyond version 1 is deliberately unsupported; no destructive migration or data deletion is used as repair.

## Debug operations

`DebugFoundation.request(id,action,value,profile,completion)` is explicitly SYNTHETIC/TEST_ONLY. Actions cover generation, metadata inspection, duplicate/conflict injection, 103/101 gap plus 102 repair, atomic cap override, protected generation and failure before commit. Only inspection is allowed with NORMAL. Callbacks report correlation ID/result/error from the worker; consumers marshal UI changes to the main thread.

Failure injection is process-local and arms the next eligible mutating transaction; capacity/validation rejection can leave it armed. It proves rollback at the selected hook, not filesystem exhaustion or kernel durability guarantees. Never delete app data first when diagnosing persistence.

## Evidence

The repository test suite covers normal restart, greatest-ten retention, duplicates/conflicts/gaps, sequence ordering with reversed timestamp-like payloads, long precision/overflow, record and aggregate-byte caps, protected/latest preservation, rollback after pruning, counter recovery from returned own records, bounded conflict metadata and concurrent allocation. The earlier user's foundation phone test now passes native adapter reopen/retention/counter/rollback on A001T - 16 (preserved foundation-phone-results). Phase5 adds real signed/encrypted envelope exchange through host disk SQLite, injected commit failure and restart repair. Real-radio persistence remains pending separate device checks.

Phase6 SOS creation and every authorized closure use IMPORTANT and share the existing encrypted repository/atomic sequence path. Both are retained as evidence, including closure before creation. No closure-driven deletion or compaction is applied while G3 is open. Protected saturation visibly rejects a new closure without acknowledging it or advancing its local counter. State is derived from retained verified immutable facts, not an extra mutable event row.

## 0.11 additions

- `records()` now loads the retained view with one joined query instead of one query per record (same rows, same order: stream key, sequence).
- Additive tables (schema stays 1; older code ignores them): `receipts(id, content_hash, receipt)` — validated ingest receipts, bounded to 4096 with receipts for no-longer-retained records discarded first; `delivery_attempts(id, attempts, last_outcome)`.
- The external delivery queue is **derived**: a retained record is pending when no receipt matches its exact content hash. It therefore commits atomically with the record itself and disappears naturally when retention prunes the record. Order: IMPORTANT first, then newest routine per stream, then fewer attempts.
- `deliveryAttempt` uses INSERT OR IGNORE + UPDATE in one transaction (Android 6's SQLite 3.8 has no UPSERT).
- New config keys in the encrypted store: `merkle_crossover_bytes`, `merkle_enabled`, `ingest_url`, `ingest_token` (never displayed/exported), `probe_failures`, `probe_episode`, `cluster_strategy`.
