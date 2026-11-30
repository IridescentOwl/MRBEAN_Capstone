package org.mrbean.engine.storage;

public final class Schema {
    private Schema() { }
    public static void create(SqlDatabase db) {
        db.execute("CREATE TABLE IF NOT EXISTS streams (stream_key TEXT PRIMARY KEY, label TEXT NOT NULL, fingerprint TEXT NOT NULL, generation TEXT NOT NULL, counter INTEGER NOT NULL CHECK(counter>=0))");
        db.execute("CREATE TABLE IF NOT EXISTS records (id TEXT PRIMARY KEY, stream_key TEXT NOT NULL, sequence INTEGER NOT NULL CHECK(sequence>0), kind TEXT NOT NULL, profile TEXT NOT NULL, recipient TEXT NOT NULL, payload BLOB NOT NULL, public_key BLOB NOT NULL, signature BLOB NOT NULL, content_hash TEXT NOT NULL, encoded_size INTEGER NOT NULL, UNIQUE(stream_key,sequence), FOREIGN KEY(stream_key) REFERENCES streams(stream_key))");
        db.execute("CREATE INDEX IF NOT EXISTS record_stream_sequence ON records(stream_key,sequence)");
        db.execute("CREATE TABLE IF NOT EXISTS config (name TEXT PRIMARY KEY, value TEXT NOT NULL)");
        db.execute("INSERT OR IGNORE INTO config(name,value) VALUES('schema','1')");
        db.execute("CREATE TABLE IF NOT EXISTS conflicts (id TEXT PRIMARY KEY, retained_hash TEXT NOT NULL, incoming_hash TEXT NOT NULL, FOREIGN KEY(id) REFERENCES records(id) ON DELETE CASCADE)");
        // Phase 10 additive tables (schema 1 stays readable by older code). The delivery queue is derived:
        // every retained record without a validated receipt for its exact content hash is pending.
        db.execute("CREATE TABLE IF NOT EXISTS receipts (id TEXT PRIMARY KEY, content_hash TEXT NOT NULL, receipt BLOB NOT NULL)");
        db.execute("CREATE TABLE IF NOT EXISTS delivery_attempts (id TEXT PRIMARY KEY, attempts INTEGER NOT NULL, last_outcome TEXT NOT NULL)");
    }
}
