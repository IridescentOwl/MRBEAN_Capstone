package org.mrbean.engine.records;

import java.nio.charset.StandardCharsets;

/** Immutable relay record. Private payload and key/signature arrays are defensively copied. */
public final class Envelope {
    public enum Kind { ROUTINE, IMPORTANT }
    public static final String SYNTHETIC = "SYNTHETIC_V1";
    public static final String LAB = "TEST_ONLY_RSA_AES_V1";
    public final SourceStream source;
    public final long sequence;
    public final Kind kind;
    public final String profile, recipientId;
    private final byte[] payload, publicKey, signature;
    public Envelope(SourceStream source, long sequence, Kind kind, String profile, String recipientId, byte[] payload, byte[] publicKey, byte[] signature) {
        if (source == null || sequence < 1 || kind == null || payload == null || publicKey == null || signature == null) throw new IllegalArgumentException("INVALID_ENVELOPE");
        if (payload.length > 65536 || publicKey.length > 4096 || signature.length > 1024) throw new IllegalArgumentException("OVERSIZED_ENVELOPE");
        this.source = source; this.sequence = sequence; this.kind = kind; this.profile = Bytes.token(profile); this.recipientId = Bytes.token(recipientId);
        this.payload = payload.clone(); this.publicKey = publicKey.clone(); this.signature = signature.clone();
    }
    public byte[] payload() { return payload.clone(); }
    public byte[] publicKey() { return publicKey.clone(); }
    public byte[] signature() { return signature.clone(); }
    public String id() { return source.recordId(sequence); }
    public byte[] context() {
        return Bytes.encode(out -> { Bytes.text(out, "MRBEAN-ENVELOPE-1"); Bytes.text(out, source.label); Bytes.text(out, source.fingerprint); Bytes.text(out, source.generation); Bytes.text(out, Long.toString(sequence)); Bytes.text(out, kind.name()); Bytes.text(out, profile); Bytes.text(out, recipientId); Bytes.field(out, publicKey); });
    }
    public byte[] signedBytes() { return Bytes.encode(out -> { Bytes.field(out, context()); Bytes.field(out, payload); }); }
    public byte[] canonicalBytes() { return Bytes.encode(out -> { Bytes.field(out, signedBytes()); Bytes.field(out, signature); }); }
    public String contentHash() { return Bytes.hash(canonicalBytes()); }
    public int encodedSize() { return canonicalBytes().length; }
    public static Envelope synthetic(SourceStream source, long sequence, Kind kind, String text) {
        return new Envelope(source, sequence, kind, SYNTHETIC, "TEST_ONLY", text.getBytes(StandardCharsets.UTF_8), new byte[0], new byte[0]);
    }
}
