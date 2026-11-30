package com.mrbean.backend.ingest;

import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import org.junit.jupiter.api.Test;
import org.mrbean.engine.delivery.DeliveryAdapter;
import org.mrbean.engine.delivery.DeliveryRunner;
import org.mrbean.engine.delivery.HttpDeliveryAdapter;
import org.mrbean.engine.delivery.Receipt;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.records.SourceStream;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.SosEvent;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checkpoint 2: the server speaks the engine's delivery contract. Every call here goes through the ENGINE's own
 * client code (HttpDeliveryAdapter, DeliveryRunner, Receipt), so a pass means a real phone would upload.
 */
class IngestContractTest extends IntegrationTestBase {

    private static final String TOKEN = "test-upload-token";

    @Autowired
    private StoredEnvelopeRepository envelopes;

    private String base() {
        return "http://127.0.0.1:" + port + "/mrbean";
    }

    private HttpDeliveryAdapter adapter(String token, PublicKey pinnedIngest) throws Exception {
        return new HttpDeliveryAdapter(base(), token, pinnedIngest, url -> (HttpURLConnection) url.openConnection());
    }

    /** A survivor phone's stream and keys. */
    static final class Survivor {
        final KeyPair signer;
        final KeyPair origin;
        final SourceStream stream;

        Survivor() throws Exception {
            signer = Crypto.rsa();
            origin = Crypto.rsa();
            stream = new SourceStream("MRBEAN-SURVIVOR-TEST", Crypto.fingerprint(signer.getPublic()), UUID.randomUUID().toString());
        }

        Envelope routine(long sequence, String json) throws Exception {
            return Crypto.seal(stream, sequence, Envelope.Kind.ROUTINE, json.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), RECIPIENT.getPublic());
        }

        Envelope sos(long sequence, String observationJson) throws Exception {
            return SosEvent.create(stream, sequence, observationJson.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), RECIPIENT.getPublic());
        }
    }

    static String observation(long created, int battery, Double lat, Double lon) {
        String location = lat == null ? "null" : "{\"latitude\":" + lat + ",\"longitude\":" + lon + ",\"accuracyMeters\":12.50,\"fixTimeMillis\":" + (created - 1000) + ",\"fixAgeMillis\":1000}";
        return "{\"schema\":1,\"data\":\"REAL_DEVICE_OBSERVATION\",\"security\":\"TEST_ONLY_LAB_RECIPIENT\",\"createdMillis\":" + created
                + ",\"batteryPercent\":" + battery + ",\"charging\":false,\"locationState\":\"" + (lat == null ? "UNAVAILABLE" : "CACHED") + "\",\"location\":" + location + "}";
    }

    @Test
    void healthProofPassesOnlyWithTheRightTokenAndPinnedKey() throws Exception {
        assertThat(adapter(TOKEN, INGEST.getPublic()).probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.SUCCESS);
        assertThat(adapter("wrong-token", INGEST.getPublic()).probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.AUTH_REJECTED);
        assertThat(adapter("", INGEST.getPublic()).probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.AUTH_REJECTED);
        // A phone pinned to a different ingest key treats this server as "not MRBEAN" (captive portal rule).
        assertThat(adapter(TOKEN, Crypto.rsa().getPublic()).probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE);
    }

    @Test
    void batchIsAcceptedWithVerifiableReceiptsAndRepeatUploadIsIdempotent() throws Exception {
        Survivor phone = new Survivor();
        long now = System.currentTimeMillis();
        List<Envelope> batch = List.of(
                phone.routine(1, observation(now, 80, 13.0827, 80.2707)),
                phone.routine(2, observation(now + 60000, 79, 13.0830, 80.2710)),
                phone.sos(3, observation(now + 90000, 78, 13.0831, 80.2711)));
        HttpDeliveryAdapter client = adapter(TOKEN, INGEST.getPublic());
        List<DeliveryAdapter.Item> first = client.upload(batch);
        List<DeliveryAdapter.Item> second = client.upload(batch);
        for (int i = 0; i < batch.size(); i++) {
            assertThat(first.get(i).status).isEqualTo(DeliveryAdapter.ItemStatus.ACCEPTED);
            assertThat(first.get(i).receipt.verify(INGEST.getPublic())).isTrue();
            assertThat(first.get(i).receipt.recordId).isEqualTo(batch.get(i).id());
            assertThat(second.get(i).status).isEqualTo(DeliveryAdapter.ItemStatus.ACCEPTED);
            assertThat(second.get(i).receipt.encode()).isEqualTo(first.get(i).receipt.encode());
        }
        assertThat(envelopes.count()).isEqualTo(3);
        StoredEnvelope stored = envelopes.findById(batch.get(2).id()).orElseThrow();
        assertThat(stored.getUploadCount()).isEqualTo(2);
        assertThat(stored.getKind()).isEqualTo("IMPORTANT");
        // Stored encrypted: the coordinates do not appear in the stored bytes.
        String raw = new String(stored.getCanonical(), StandardCharsets.ISO_8859_1);
        assertThat(raw).doesNotContain("13.0831");
    }

    @Test
    void sameIdWithDifferentContentIsAConflictAndFirstCopyWins() throws Exception {
        Survivor phone = new Survivor();
        Envelope original = phone.routine(1, observation(1000, 50, null, null));
        Envelope forged = phone.routine(1, observation(2000, 99, 1.0, 1.0));
        HttpDeliveryAdapter client = adapter(TOKEN, INGEST.getPublic());
        assertThat(client.upload(List.of(original)).get(0).status).isEqualTo(DeliveryAdapter.ItemStatus.ACCEPTED);
        DeliveryAdapter.Item conflict = client.upload(List.of(forged)).get(0);
        assertThat(conflict.status).isEqualTo(DeliveryAdapter.ItemStatus.REJECTED);
        assertThat(conflict.reason).isEqualTo("CONFLICT");
        assertThat(envelopes.findById(original.id()).orElseThrow().getContentHash()).isEqualTo(original.contentHash());
    }

    @Test
    void tamperedEnvelopeIsRejectedAndNeverStored() throws Exception {
        Survivor phone = new Survivor();
        Envelope good = phone.routine(1, observation(1000, 50, null, null));
        byte[] payload = good.payload();
        payload[payload.length - 1] ^= 1;
        Envelope tampered = new Envelope(good.source, good.sequence, good.kind, good.profile, good.recipientId, payload, good.publicKey(), good.signature());
        DeliveryAdapter.Item item = adapter(TOKEN, INGEST.getPublic()).upload(List.of(tampered)).get(0);
        assertThat(item.status).isEqualTo(DeliveryAdapter.ItemStatus.REJECTED);
        assertThat(item.reason).isEqualTo("INVALID_ENVELOPE");
        assertThat(envelopes.count()).isZero();
    }

    @Test
    void engineDeliveryRunnerDrainsTheQueueAndStopsWhenNothingIsPending() throws Exception {
        Survivor a = new Survivor();
        Survivor b = new Survivor();
        List<Envelope> queue = new ArrayList<>();
        for (int n = 1; n <= 10; n++) {
            queue.add(a.routine(n, observation(n * 60000L, 90 - n, 13.0 + n / 1000.0, 80.0)));
            queue.add(b.routine(n, observation(n * 60000L, 60 - n, 12.9, 80.1 + n / 1000.0)));
        }
        queue.add(b.sos(11, observation(11 * 60000L, 49, 12.9, 80.11)));
        Map<String, Receipt> receipts = new HashMap<>();
        DeliveryRunner.Store store = new DeliveryRunner.Store() {
            public List<Envelope> pending(int limit) {
                List<Envelope> left = new ArrayList<>();
                for (Envelope e : queue) {
                    if (!receipts.containsKey(e.id()) && left.size() < limit) {
                        left.add(e);
                    }
                }
                return left;
            }

            public boolean receipt(Receipt receipt) {
                return receipts.put(receipt.recordId, receipt) == null;
            }

            public void attempt(String id, String outcome) {
            }
        };
        HttpDeliveryAdapter client = adapter(TOKEN, INGEST.getPublic());
        DeliveryRunner.Result result = DeliveryRunner.upload(client, store, () -> true);
        assertThat(result.accepted).isEqualTo(21);
        assertThat(result.rejected + result.ambiguous).isZero();
        // The engine labels a cycle that tried items REMAINING_ITEMS_RETRY_NEXT_CYCLE even when it drained the queue.
        assertThat(store.pending(100)).isEmpty();
        assertThat(receipts).hasSize(21);
        assertThat(DeliveryRunner.upload(client, store, () -> true).stop).isEqualTo("NOTHING_PENDING");
        assertThat(envelopes.count()).isEqualTo(21);
    }

    @Test
    void malformedOrOversizedBatchesAreRefusedAsAWhole() throws Exception {
        assertThat(rawPost(new byte[] {0, 0, 0, 9})).isEqualTo(400);
        assertThat(rawPost(new byte[] {0, 0, 0, 1, 0, 0, 0, 2, 1})).isEqualTo(400);
        byte[] huge = new byte[8 * 8300 + 64];
        Arrays.fill(huge, (byte) 1);
        assertThat(rawPost(huge)).isEqualTo(413);
        URL health = new URL(base() + "/v1/health?nonce=not-hex");
        HttpURLConnection connection = (HttpURLConnection) health.openConnection();
        connection.setRequestProperty("X-MRBEAN-Lab-Token", TOKEN);
        assertThat(connection.getResponseCode()).isEqualTo(400);
    }

    private int rawPost(byte[] body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(base() + "/v1/records").openConnection();
        connection.setDoOutput(true);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("X-MRBEAN-Lab-Token", TOKEN);
        connection.setRequestProperty("Content-Type", "application/octet-stream");
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body);
        } catch (java.io.IOException serverClosedEarly) {
            // The server may stop reading an oversized body; the status is still available.
        }
        return connection.getResponseCode();
    }
}
