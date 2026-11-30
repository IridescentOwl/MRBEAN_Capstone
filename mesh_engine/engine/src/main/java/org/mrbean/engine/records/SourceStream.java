package org.mrbean.engine.records;

/** Counters are ordered within this entire tuple, never across generations. */
public final class SourceStream {
    public final String label, fingerprint, generation;
    public SourceStream(String label, String fingerprint, String generation) {
        this.label = Bytes.token(label); this.fingerprint = Bytes.token(fingerprint); this.generation = Bytes.token(generation);
    }
    public String key() { return Bytes.hash(Bytes.encode(out -> { Bytes.text(out, "MRBEAN-STREAM-1"); Bytes.text(out, label); Bytes.text(out, fingerprint); Bytes.text(out, generation); })); }
    public String recordId(long sequence) { if (sequence < 1) throw new IllegalArgumentException("INVALID_SEQUENCE"); return Bytes.hash(Bytes.encode(out -> { Bytes.text(out, key()); Bytes.text(out, Long.toString(sequence)); })); }
}
