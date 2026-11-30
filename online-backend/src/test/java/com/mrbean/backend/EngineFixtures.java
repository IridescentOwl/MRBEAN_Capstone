package com.mrbean.backend;

import org.mrbean.engine.delivery.DeliveryAdapter;
import org.mrbean.engine.delivery.HttpDeliveryAdapter;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.records.SourceStream;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.SosEvent;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.List;
import java.util.UUID;

/**
 * Builds records exactly as a phone's engine does (DebugSecurity.observe / createSos / CLOSE_SOS) and uploads them
 * with the engine's own HttpDeliveryAdapter.
 */
public final class EngineFixtures {

    private EngineFixtures() {
    }

    public static final class Stream {
        public final KeyPair signer;
        public final KeyPair origin;
        public final SourceStream source;
        private final PublicKey recipient;

        public Stream(KeyPair signer, KeyPair origin, PublicKey recipient) {
            this.signer = signer;
            this.origin = origin;
            this.recipient = recipient;
            this.source = new SourceStream("MRBEAN-SURVIVOR-TEST", Crypto.fingerprint(signer.getPublic()), UUID.randomUUID().toString());
        }

        public Envelope routine(long sequence, String observationJson) throws Exception {
            return Crypto.seal(source, sequence, Envelope.Kind.ROUTINE, observationJson.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), recipient);
        }

        public Envelope text(long sequence, String text) throws Exception {
            return Crypto.seal(source, sequence, Envelope.Kind.ROUTINE, text.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), recipient);
        }

        /** An SOS as the engine makes it now: only the observation when it was raised (no text, no open/close). */
        public Envelope sos(long sequence, String observationJson) throws Exception {
            return SosEvent.create(source, sequence, observationJson.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), recipient);
        }

        /** An SOS written by an engine from before 2026-10-25: marker, free text, then the observation as the last line. */
        public Envelope legacySos(long sequence, String help, String observationJson) throws Exception {
            String text = "TEST_ONLY REAL SOS REQUEST\n" + help + "\n" + observationJson;
            return SosEvent.create(source, sequence, text.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), recipient);
        }

        /** A closure in the retired layout (action byte 1), built by hand: must be refused by the server. */
        public Envelope legacyClosure(Envelope event, long sequence) throws Exception {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.payload()));
            in.readInt();
            byte[] certificate = Crypto.field(in, 2560);
            Envelope inner = Crypto.seal(source, sequence, Envelope.Kind.IMPORTANT, "TEST_ONLY CLOSED".getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), recipient);
            byte[] payload = Bytes.encode(out -> {
                out.writeInt(1);
                Bytes.field(out, certificate);
                out.writeBoolean(true);
                Bytes.field(out, new byte[0]);
                Bytes.field(out, inner.canonicalBytes());
            });
            Envelope unsigned = new Envelope(inner.source, inner.sequence, Envelope.Kind.IMPORTANT, SosEvent.PROFILE, inner.recipientId, payload, signer.getPublic().getEncoded(), new byte[0]);
            return new Envelope(inner.source, inner.sequence, Envelope.Kind.IMPORTANT, SosEvent.PROFILE, inner.recipientId, payload, signer.getPublic().getEncoded(), Crypto.sign(signer.getPrivate(), unsigned.signedBytes()));
        }
    }

    public static String observation(long created, Integer battery, Double lat, Double lon) {
        String location = lat == null ? "null" : "{\"latitude\":" + lat + ",\"longitude\":" + lon + ",\"accuracyMeters\":12.50,\"fixTimeMillis\":" + (created - 1000) + ",\"fixAgeMillis\":1000}";
        return "{\"schema\":1,\"data\":\"REAL_DEVICE_OBSERVATION\",\"security\":\"TEST_ONLY_LAB_RECIPIENT\",\"createdMillis\":" + created
                + ",\"batteryPercent\":" + battery + ",\"charging\":false,\"locationState\":\"" + (lat == null ? "UNAVAILABLE" : "CACHED") + "\",\"location\":" + location + "}";
    }

    public static List<DeliveryAdapter.Item> upload(int port, PublicKey ingest, List<Envelope> batch) throws Exception {
        HttpDeliveryAdapter adapter = new HttpDeliveryAdapter("http://127.0.0.1:" + port + "/mrbean", "test-upload-token", ingest, url -> (HttpURLConnection) url.openConnection());
        List<DeliveryAdapter.Item> items = adapter.upload(batch);
        for (DeliveryAdapter.Item item : items) {
            if (item.status != DeliveryAdapter.ItemStatus.ACCEPTED) {
                throw new AssertionError("upload not accepted: " + item.reason);
            }
        }
        return items;
    }
}
