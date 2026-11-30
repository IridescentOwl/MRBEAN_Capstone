package com.mrbean.backend.rescuer;

import com.fasterxml.jackson.databind.JsonNode;
import com.mrbean.backend.EngineFixtures;
import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import org.junit.jupiter.api.Test;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.security.Crypto;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

import static com.mrbean.backend.EngineFixtures.observation;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checkpoint 3: uploaded encrypted records become decrypted survivor data that only rescuers can read,
 * joined to the account that owns the phone. Upload order is deliberately scrambled.
 */
class RescuerViewTest extends IntegrationTestBase {

    @Autowired
    private StoredEnvelopeRepository envelopes;

    @Test
    void rescuerSeesDecryptedLinkedSurvivorsSosFirstAndSurvivorsSeeNothing() throws Exception {
        Phone asha = new Phone();
        Map<String, Object> signup = registration("Asha Rao", "asha@example.com", "+919876543210");
        signup.put("device", asha.identity());
        signup.put("medical", Map.of("bloodGroup", "B+", "conditions", "diabetic"));
        String survivorToken = body(postJson("/api/auth/register", signup, null)).at("/data/token").asText();

        EngineFixtures.Stream ashaPhone = new EngineFixtures.Stream(asha.source, asha.origin, RECIPIENT.getPublic());
        EngineFixtures.Stream stranger = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
        long t = 1_790_000_000_000L;
        Envelope sos = ashaPhone.sos(3, observation(t + 120_000, 41, 13.0831, 80.2711));
        // Uploaded by some OTHER phone (a relay), newest first: sequence decides "latest", not arrival order.
        EngineFixtures.upload(port, INGEST.getPublic(), List.of(
                sos,
                ashaPhone.routine(2, observation(t + 60_000, 45, null, null)),
                ashaPhone.routine(1, observation(t, 50, 13.0800, 80.2700)),
                stranger.routine(1, observation(t, 90, 12.9000, 80.1000))));

        String rescuer = accountWithRole(Role.RESCUER, null);
        JsonNode list = body(getJson("/api/rescuer/survivors", rescuer)).get("data");
        assertThat(list).hasSize(2);
        JsonNode first = list.get(0);
        assertThat(first.get("sourceFingerprint").asText()).isEqualTo(asha.sourceFingerprint());
        assertThat(first.get("linked").asBoolean()).isTrue();
        assertThat(first.at("/person/fullName").asText()).isEqualTo("Asha Rao");
        assertThat(first.at("/person/phoneNumber").asText()).isEqualTo("+919876543210");
        assertThat(first.at("/person/medical/conditions").asText()).isEqualTo("diabetic");
        assertThat(first.get("sosTotal").asInt()).isEqualTo(1);
        assertThat(first.get("lastSequence").asLong()).isEqualTo(3);
        assertThat(first.get("batteryPercent").asInt()).isEqualTo(41);
        // Last KNOWN location is the SOS fix (seq 3), not erased by seq 2 (no fix) nor by older seq 1.
        assertThat(first.get("latitude").asDouble()).isEqualTo(13.0831);
        assertThat(first.get("lastSosCreatedMillis").asLong()).isEqualTo(t + 120_000);
        JsonNode second = list.get(1);
        assertThat(second.get("linked").asBoolean()).isFalse();
        assertThat(second.has("person")).isFalse();

        JsonNode heat = body(getJson("/api/rescuer/heatmap", rescuer)).get("data");
        assertThat(heat).hasSize(2);
        assertThat(heat.findValues("weight").stream().map(JsonNode::asDouble).toList()).containsExactlyInAnyOrder(3.0, 1.0);

        JsonNode queue = body(getJson("/api/rescuer/sos", rescuer)).get("data");
        assertThat(queue).hasSize(1);
        assertThat(queue.get(0).get("eventId").asText()).isEqualTo(sos.id());
        assertThat(queue.get(0).get("latitude").asDouble()).isEqualTo(13.0831);
        assertThat(queue.get(0).get("batteryPercent").asInt()).isEqualTo(41);
        assertThat(queue.get(0).at("/person/fullName").asText()).isEqualTo("Asha Rao");
        assertThat(queue.get(0).get("uploads").asInt()).isEqualTo(1);
        assertThat(queue.get(0).has("help")).isFalse();
        assertThat(queue.get(0).has("closed")).isFalse();

        JsonNode detail = body(getJson("/api/rescuer/survivors/" + asha.sourceFingerprint(), rescuer)).get("data");
        assertThat(detail.get("history").findValues("sequence").stream().map(JsonNode::asLong).toList()).containsExactly(3L, 2L, 1L);
        assertThat(detail.get("sos")).hasSize(1);

        JsonNode stats = body(getJson("/api/rescuer/stats", rescuer)).get("data");
        assertThat(stats.get("survivors").asLong()).isEqualTo(2);
        assertThat(stats.get("linkedSurvivors").asLong()).isEqualTo(1);
        assertThat(stats.get("totalSos").asLong()).isEqualTo(1);
        assertThat(stats.has("activeSos")).isFalse();

        for (String path : List.of("/api/rescuer/survivors", "/api/rescuer/heatmap", "/api/rescuer/sos", "/api/rescuer/stats",
                "/api/rescuer/survivors/" + asha.sourceFingerprint())) {
            assertThat(getJson(path, survivorToken).getResponse().getStatus()).as(path).isEqualTo(403);
        }
    }

    @Test
    void olderSosTextIsIgnoredAndRetiredClosuresAreRefused() throws Exception {
        EngineFixtures.Stream phone = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
        // An SOS from an older app: marker, free text, observation. Location is used, the text never shown.
        Envelope old = phone.legacySos(1, "Help, private text", observation(1_000, 30, 10.0, 20.0));
        EngineFixtures.upload(port, INGEST.getPublic(), List.of(old));
        try {
            EngineFixtures.upload(port, INGEST.getPublic(), List.of(phone.legacyClosure(old, 2)));
            throw new IllegalStateException("closure accepted");
        } catch (AssertionError refused) {
            assertThat(refused.getMessage()).contains("INVALID_ENVELOPE");
        }
        String rescuer = accountWithRole(Role.RESCUER, null);
        JsonNode queue = body(getJson("/api/rescuer/sos", rescuer)).get("data");
        assertThat(queue).hasSize(1);
        assertThat(queue.get(0).get("latitude").asDouble()).isEqualTo(10.0);
        assertThat(queue.toString()).doesNotContain("private text");
        JsonNode survivor = body(getJson("/api/rescuer/survivors?sosOnly=true", rescuer)).get("data").get(0);
        assertThat(survivor.get("sosTotal").asInt()).isEqualTo(1);
        assertThat(survivor.toString()).doesNotContain("private text");
    }

    @Test
    void syntheticAndForeignRecipientRecordsAreStoredButNeverShown() throws Exception {
        EngineFixtures.Stream harness = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
        EngineFixtures.Stream otherDeployment = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), Crypto.rsa().getPublic());
        Envelope synthetic = harness.text(1, "TEST_ONLY SYNTHETIC LOAD abc 1");
        Envelope foreign = otherDeployment.routine(1, observation(1_000, 50, 1.0, 2.0));
        EngineFixtures.upload(port, INGEST.getPublic(), List.of(synthetic, foreign));
        assertThat(envelopes.findById(synthetic.id()).orElseThrow().getProjection()).isEqualTo(StoredEnvelope.Projection.SYNTHETIC);
        assertThat(envelopes.findById(foreign.id()).orElseThrow().getProjection()).isEqualTo(StoredEnvelope.Projection.UNDECRYPTABLE);
        String rescuer = accountWithRole(Role.RESCUER, null);
        assertThat(body(getJson("/api/rescuer/survivors", rescuer)).get("data")).isEmpty();
    }

    @Test
    void adminCanAlsoReadRescuerViews() throws Exception {
        String admin = accountWithRole(Role.ADMIN, null);
        assertThat(getJson("/api/rescuer/survivors", admin).getResponse().getStatus()).isEqualTo(200);
    }
}
