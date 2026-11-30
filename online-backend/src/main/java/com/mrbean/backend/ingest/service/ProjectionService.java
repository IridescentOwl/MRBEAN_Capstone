package com.mrbean.backend.ingest.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mrbean.backend.config.KeyMaterial;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import com.mrbean.backend.survivor.entity.Observation;
import com.mrbean.backend.survivor.entity.SosRecord;
import com.mrbean.backend.survivor.entity.SurvivorState;
import com.mrbean.backend.survivor.repository.ObservationRepository;
import com.mrbean.backend.survivor.repository.SosRecordRepository;
import com.mrbean.backend.survivor.repository.SurvivorStateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.records.EnvelopeCodec;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.SosEvent;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * Decrypts stored envelopes with the recipient key and turns them into survivor data
 * (mesh_engine/docs/engine-api.md "Decrypted text formats"):
 * - routine observation: one JSON line (battery, charging, location);
 * - SOS: the same observation JSON, taken when the survivor raised it (no text, no open/close since 2026-10-25).
 *   Older SOS records ("TEST_ONLY REAL SOS REQUEST\n" + text + "\n" + observation JSON) are read by their last line,
 *   and their text is ignored; retired closure records are kept as evidence but marked RETIRED;
 * - harness synthetic loads ("TEST_ONLY SYNTHETIC ...") are stored but never shown as survivors.
 * Plaintext is never logged. Serialized per server instance so per-survivor state updates cannot interleave.
 * Projecting the same envelope again (startup retry after a crash) changes nothing: observations and SOS events are
 * keyed by record/event ID and counts are recomputed from them, never incremented.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectionService {

    /** Marker of SOS records written before 2026-10-25 (text then observation). */
    static final String LEGACY_SOS_MARKER = "TEST_ONLY REAL SOS REQUEST";
    static final String SYNTHETIC_MARKER = "TEST_ONLY SYNTHETIC";

    private final KeyMaterial keys;
    private final ObjectMapper json;
    private final StoredEnvelopeRepository envelopes;
    private final ObservationRepository observations;
    private final SosRecordRepository sosRecords;
    private final SurvivorStateRepository survivors;
    private final MongoTemplate mongo;

    /** Never throws: a projection problem must not cost the phone its receipt (the envelope is already stored). */
    public void projectQuietly(StoredEnvelope stored, Envelope record) {
        StoredEnvelope.Projection outcome;
        try {
            outcome = project(stored, record);
        } catch (Exception failure) {
            log.warn("Projection failed for {}: {}", stored.getRecordId().substring(0, 12), failure.getClass().getSimpleName());
            outcome = StoredEnvelope.Projection.FAILED;
        }
        stored.setProjection(outcome);
        // Only this field: a whole-document save would undo upload counts added meanwhile by other uploaders.
        mongo.updateFirst(new Query(where("_id").is(stored.getRecordId())), new Update().set("projection", outcome), StoredEnvelope.class);
    }

    /** Retries anything left PENDING or FAILED by a crash or an earlier bug, once at startup. */
    @EventListener(ApplicationReadyEvent.class)
    public void reprojectUnfinished() {
        List<StoredEnvelope> unfinished = new java.util.ArrayList<>(envelopes.findByProjection(StoredEnvelope.Projection.PENDING));
        unfinished.addAll(envelopes.findByProjection(StoredEnvelope.Projection.FAILED));
        for (StoredEnvelope stored : unfinished) {
            try {
                projectQuietly(stored, EnvelopeCodec.decode(stored.getCanonical()));
            } catch (Exception undecodable) {
                log.warn("Stored envelope {} cannot be decoded", stored.getRecordId().substring(0, 12));
            }
        }
        if (!unfinished.isEmpty()) {
            log.info("Re-projected {} stored envelope(s)", unfinished.size());
        }
    }

    synchronized StoredEnvelope.Projection project(StoredEnvelope stored, Envelope record) throws Exception {
        if (SosEvent.isEvent(record) && !SosEvent.current(record)) {
            return StoredEnvelope.Projection.RETIRED;
        }
        byte[] plain;
        try {
            plain = Crypto.open(record, keys.getRecipientPrivate(), keys.getRecipientPublic());
        } catch (GeneralSecurityException notForUs) {
            // Valid record encrypted for another recipient key (another deployment): kept, not readable here.
            return StoredEnvelope.Projection.UNDECRYPTABLE;
        }
        String text;
        try {
            text = new String(plain, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
        if (text.startsWith(SYNTHETIC_MARKER)) {
            return StoredEnvelope.Projection.SYNTHETIC;
        }
        Instant now = stored.getReceivedAt();
        if (SosEvent.isEvent(record)) {
            SosEvent event = SosEvent.parse(record);
            String observationJson = sosObservation(text);
            Observation observation = observationJson == null ? null : observation(record, json.readTree(observationJson), "SOS", now);
            saveSos(event, record, observation, now);
            if (observation != null) {
                observations.save(observation);
                updateState(record, observation, now);
            }
            refreshSosCounts(record, now);
            return StoredEnvelope.Projection.PROJECTED;
        }
        Observation observation = observation(record, json.readTree(text), "ROUTINE", now);
        observations.save(observation);
        updateState(record, observation, now);
        return StoredEnvelope.Projection.PROJECTED;
    }

    /** The observation JSON of an SOS; for an older SOS, its last line (its text is ignored). Null if there is none. */
    static String sosObservation(String text) {
        String tail = text;
        if (text.startsWith(LEGACY_SOS_MARKER + "\n")) {
            int lastLine = text.lastIndexOf('\n');
            tail = text.substring(lastLine + 1);
        }
        return tail.startsWith("{") ? tail : null;
    }

    private void saveSos(SosEvent event, Envelope record, Observation observation, Instant now) {
        SosRecord sos = sosRecords.findById(event.eventId).orElseGet(() -> SosRecord.builder().eventId(event.eventId).receivedAt(now).build());
        sos.setSourceFingerprint(event.originFingerprint);
        sos.setSequence(record.sequence);
        if (observation != null) {
            sos.setCreatedMillis(observation.getCreatedMillis());
            sos.setLatitude(observation.getLatitude());
            sos.setLongitude(observation.getLongitude());
            sos.setAccuracyMeters(observation.getAccuracyMeters());
            sos.setBatteryPercent(observation.getBatteryPercent());
        }
        sosRecords.save(sos);
    }

    private void refreshSosCounts(Envelope record, Instant now) {
        String origin = record.source.fingerprint;
        SurvivorState state = state(origin, record, now);
        List<SosRecord> events = sosRecords.findBySourceFingerprint(origin);
        state.setSosTotal(events.size());
        events.stream()
                .max((a, b) -> Long.compare(a.getSequence() == null ? 0 : a.getSequence(), b.getSequence() == null ? 0 : b.getSequence()))
                .ifPresent(latest -> state.setLastSosCreatedMillis(latest.getCreatedMillis()));
        survivors.save(state);
    }

    private Observation observation(Envelope record, JsonNode node, String kind, Instant now) {
        JsonNode location = node.path("location");
        boolean fix = location.isObject();
        return Observation.builder()
                .recordId(record.id())
                .sourceFingerprint(record.source.fingerprint)
                .sequence(record.sequence)
                .kind(kind)
                .createdMillis(number(node.path("createdMillis")))
                .batteryPercent(node.path("batteryPercent").isNumber() ? node.path("batteryPercent").asInt() : null)
                .charging(node.path("charging").isBoolean() ? node.path("charging").asBoolean() : null)
                .locationState(node.path("locationState").isTextual() ? node.path("locationState").asText() : null)
                .latitude(fix && location.path("latitude").isNumber() ? location.path("latitude").asDouble() : null)
                .longitude(fix && location.path("longitude").isNumber() ? location.path("longitude").asDouble() : null)
                .accuracyMeters(fix && location.path("accuracyMeters").isNumber() ? location.path("accuracyMeters").asDouble() : null)
                .fixTimeMillis(fix ? number(location.path("fixTimeMillis")) : null)
                .fixAgeMillis(fix ? number(location.path("fixAgeMillis")) : null)
                .receivedAt(now)
                .build();
    }

    private static Long number(JsonNode node) {
        return node.isNumber() ? node.asLong() : null;
    }

    private void updateState(Envelope record, Observation observation, Instant now) {
        SurvivorState state = state(record.source.fingerprint, record, now);
        state.setObservationCount(observations.countBySourceFingerprint(record.source.fingerprint));
        if (record.sequence >= state.getLastSequence()) {
            state.setLastSequence(record.sequence);
            state.setLastCreatedMillis(observation.getCreatedMillis());
            state.setBatteryPercent(observation.getBatteryPercent());
            state.setCharging(observation.getCharging());
            state.setLocationState(observation.getLocationState());
        }
        if (observation.hasLocation() && record.sequence >= state.getLocationSequence()) {
            state.setLocationSequence(record.sequence);
            state.setLatitude(observation.getLatitude());
            state.setLongitude(observation.getLongitude());
            state.setAccuracyMeters(observation.getAccuracyMeters());
            state.setFixTimeMillis(observation.getFixTimeMillis());
        }
        survivors.save(state);
    }

    private SurvivorState state(String source, Envelope record, Instant now) {
        SurvivorState state = survivors.findById(source).orElseGet(() -> SurvivorState.builder()
                .sourceFingerprint(source)
                .firstReceivedAt(now)
                .build());
        if (source.equals(record.source.fingerprint)) {
            state.setSourceLabel(record.source.label);
        }
        state.setLastReceivedAt(now);
        return state;
    }
}
