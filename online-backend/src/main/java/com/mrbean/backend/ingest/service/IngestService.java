package com.mrbean.backend.ingest.service;

import com.mrbean.backend.config.KeyMaterial;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mrbean.engine.delivery.HttpDeliveryAdapter;
import org.mrbean.engine.delivery.Receipt;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.records.EnvelopeCodec;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.SosEvent;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * The engine's delivery contract (mesh_engine/docs/delivery-gateway.md, reference tools/LabIngestServer.java),
 * implemented with the engine's own codec, signature checks and receipt format:
 * - health: sign "MRBEAN-HEALTH-1:"+nonce with the ingest key, so phones reject captive portals and fake servers;
 * - records: up to 8 canonical envelopes; each is verified, stored once by record ID and answered with a signed
 *   receipt. Repeat upload of the same content returns the same receipt; different content under a known ID is a
 *   CONFLICT. A receipt is only issued after the envelope is durably stored.
 * Decryption into survivor data happens after storage (ProjectionService) and never affects the receipt.
 * The mesh hands the same record to many phones, so many uploaders (often at once) send it: counters on a stored
 * envelope are changed with atomic $inc, never by saving the whole document back (that loses concurrent updates).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestService {

    public static final int MAX_REQUEST_BYTES = HttpDeliveryAdapter.MAX_BATCH * 8300 + 16;
    private static final String ZERO = "0".repeat(64);

    private final KeyMaterial keys;
    private final StoredEnvelopeRepository envelopes;
    private final ProjectionService projection;
    private final MongoTemplate mongo;

    public static class MalformedBatchException extends Exception {
        public MalformedBatchException(String message) {
            super(message);
        }
    }

    public byte[] health(String nonce) throws GeneralSecurityException {
        String body = HttpDeliveryAdapter.healthBody(nonce);
        byte[] signature = Crypto.sign(keys.getIngestPrivate(), body.getBytes(StandardCharsets.UTF_8));
        return Bytes.encode(out -> {
            Bytes.text(out, body);
            Bytes.field(out, signature);
        });
    }

    /** Parses the whole batch first: a malformed batch is refused as a whole (HTTP 400), as the engine expects. */
    public byte[] records(byte[] request, String uploader) throws MalformedBatchException {
        List<byte[]> items = new ArrayList<>();
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(request));
            int count = in.readInt();
            if (count < 1 || count > HttpDeliveryAdapter.MAX_BATCH) {
                throw new MalformedBatchException("COUNT");
            }
            for (int i = 0; i < count; i++) {
                items.add(Crypto.field(in, 8192));
            }
            if (in.read() != -1) {
                throw new MalformedBatchException("TRAILING");
            }
        } catch (IOException malformed) {
            throw new MalformedBatchException("MALFORMED");
        }
        List<byte[]> answers = new ArrayList<>();
        for (byte[] item : items) {
            answers.add(item(item, uploader));
        }
        log.info("Ingest batch from {}: {} item(s)", uploader, items.size());
        return Bytes.encode(out -> {
            out.writeInt(answers.size());
            for (byte[] answer : answers) {
                out.write(answer);
            }
        });
    }

    private byte[] item(byte[] bytes, String uploader) {
        Envelope record;
        try {
            record = EnvelopeCodec.decode(bytes);
        } catch (Exception malformed) {
            return answer(ZERO, ZERO, 1, "INVALID_ENVELOPE", new byte[0]);
        }
        String id = record.id();
        String hash = record.contentHash();
        try {
            // Signature, structure and (for SOS) the app-wide recipient key, exactly as every phone checks before storing.
            SosEvent.validate(record, keys.getRecipientPublic());
        } catch (Exception invalid) {
            log.info("Rejected invalid envelope {}", id.substring(0, 12));
            return answer(id, hash, 1, "INVALID_ENVELOPE", new byte[0]);
        }
        try {
            StoredEnvelope existing = envelopes.findById(id).orElse(null);
            if (existing == null) {
                StoredEnvelope stored = store(record, bytes, uploader);
                if (stored != null) {
                    projection.projectQuietly(stored, record);
                    return answer(id, hash, 0, "ACCEPTED", stored.getReceipt());
                }
                // Lost an insert race with a concurrent upload of the same record: answer from the winner.
                existing = envelopes.findById(id).orElseThrow();
            }
            if (!existing.getContentHash().equals(hash)) {
                increment(id, "conflicts");
                return answer(id, hash, 1, "CONFLICT", new byte[0]);
            }
            increment(id, "uploadCount");
            return answer(id, hash, 0, "ACCEPTED", existing.getReceipt());
        } catch (Exception storage) {
            // Nothing stored or unknown: the engine retries this item next cycle with the same ID.
            log.warn("Storage failure for {}: {}", id.substring(0, 12), storage.toString());
            return answer(id, hash, 1, "STORAGE_UNAVAILABLE", new byte[0]);
        }
    }

    private void increment(String id, String counter) {
        mongo.updateFirst(new Query(where("_id").is(id)), new Update().inc(counter, 1), StoredEnvelope.class);
    }

    private StoredEnvelope store(Envelope record, byte[] canonical, String uploader) throws GeneralSecurityException {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        String serverItem = "srv-" + record.id().substring(0, 16);
        byte[] receipt = Receipt.issue(record.id(), record.contentHash(), serverItem, now.toString(), keys.getIngestPrivate()).encode();
        StoredEnvelope stored = StoredEnvelope.builder()
                .recordId(record.id())
                .contentHash(record.contentHash())
                .canonical(canonical)
                .kind(record.kind.name())
                .profile(record.profile)
                .sourceFingerprint(record.source.fingerprint)
                .sourceLabel(record.source.label)
                .sourceGeneration(record.source.generation)
                .sequence(record.sequence)
                .receipt(receipt)
                .serverItem(serverItem)
                .receivedAt(now)
                .firstUploaderAddress(uploader)
                .uploadCount(1)
                .build();
        try {
            return envelopes.insert(stored);
        } catch (DuplicateKeyException race) {
            return null;
        }
    }

    private static byte[] answer(String id, String hash, int status, String reason, byte[] receipt) {
        return Bytes.encode(out -> {
            Bytes.text(out, id);
            Bytes.text(out, hash);
            out.writeByte(status);
            Bytes.text(out, reason);
            Bytes.field(out, receipt);
        });
    }
}
