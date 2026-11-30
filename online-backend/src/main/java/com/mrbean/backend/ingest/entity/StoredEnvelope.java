package com.mrbean.backend.ingest.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One uploaded engine record exactly as received (canonical, signed, still encrypted), with the signed receipt
 * the server returned for it. Stored once per record ID: a repeat upload gets the same receipt back.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "envelopes")
public class StoredEnvelope {

    /** RETIRED = a valid SOS closure record from before SOS open/close was removed (kept as evidence, not shown). */
    public enum Projection { PENDING, PROJECTED, SYNTHETIC, UNDECRYPTABLE, FAILED, RETIRED }

    /** Engine record ID (SHA-256 of source stream + sequence). */
    @Id
    private String recordId;

    private String contentHash;

    /** EnvelopeCodec canonical bytes; encrypted payload. */
    private byte[] canonical;

    private String kind;

    private String profile;

    @Indexed
    private String sourceFingerprint;

    private String sourceLabel;

    private String sourceGeneration;

    private long sequence;

    private byte[] receipt;

    private String serverItem;

    private Instant receivedAt;

    private String firstUploaderAddress;

    private int uploadCount;

    /** Uploads that carried the same ID with different content (kept out; the first copy wins). */
    private int conflicts;

    @Builder.Default
    private Projection projection = Projection.PENDING;
}
