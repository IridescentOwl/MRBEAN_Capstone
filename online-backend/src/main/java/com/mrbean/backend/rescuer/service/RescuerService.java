package com.mrbean.backend.rescuer.service;

import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.device.entity.Device;
import com.mrbean.backend.device.repository.DeviceRepository;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import com.mrbean.backend.rescuer.dto.RescuerViews;
import com.mrbean.backend.survivor.entity.SosRecord;
import com.mrbean.backend.survivor.entity.SurvivorState;
import com.mrbean.backend.survivor.repository.ObservationRepository;
import com.mrbean.backend.survivor.repository.SosRecordRepository;
import com.mrbean.backend.survivor.repository.SurvivorStateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Rescuer views over the decrypted data, joined to the account that owns each phone. SOS first everywhere.
 */
@Service
@RequiredArgsConstructor
public class RescuerService {

    public static final int HISTORY_LIMIT = 100;

    private final SurvivorStateRepository survivors;
    private final SosRecordRepository sosRecords;
    private final ObservationRepository observations;
    private final DeviceRepository devices;
    private final UserRepository users;
    private final StoredEnvelopeRepository envelopes;

    /** Survivors who raised an SOS first (sosOnly keeps only them), then most recently heard from. */
    public List<RescuerViews.Survivor> survivors(boolean sosOnly) {
        List<SurvivorState> states = survivors.findAll().stream()
                .filter(s -> !sosOnly || s.getSosTotal() > 0)
                .toList();
        Map<String, RescuerViews.Person> people = people(states.stream().map(SurvivorState::getSourceFingerprint).collect(Collectors.toSet()));
        return states.stream()
                .sorted(Comparator.comparing((SurvivorState s) -> s.getSosTotal() > 0).reversed()
                        .thenComparing(SurvivorState::getLastReceivedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(s -> view(s, people.get(s.getSourceFingerprint())))
                .toList();
    }

    public RescuerViews.SurvivorDetail survivor(String sourceFingerprint) {
        SurvivorState state = survivors.findById(sourceFingerprint)
                .orElseThrow(() -> new ResourceNotFoundException("Survivor not found."));
        Map<String, RescuerViews.Person> people = people(Set.of(sourceFingerprint));
        List<RescuerViews.Sos> sos = sosRecords.findBySourceFingerprint(sourceFingerprint).stream()
                .sorted(sosOrder())
                .map(r -> view(r, people.get(sourceFingerprint), uploads(r)))
                .toList();
        return new RescuerViews.SurvivorDetail(
                view(state, people.get(sourceFingerprint)),
                sos,
                observations.findBySourceFingerprintOrderBySequenceDesc(sourceFingerprint, PageRequest.of(0, HISTORY_LIMIT)));
    }

    /** Every SOS, newest first (by phone time, then server time). */
    public List<RescuerViews.Sos> sos() {
        List<SosRecord> records = sosRecords.findAll();
        Map<String, RescuerViews.Person> people = people(records.stream().map(SosRecord::getSourceFingerprint).collect(Collectors.toSet()));
        return records.stream()
                .sorted(sosOrder())
                .map(r -> view(r, people.get(r.getSourceFingerprint()), uploads(r)))
                .toList();
    }

    /** Times phones delivered this SOS (its envelope has the same ID). */
    private int uploads(SosRecord sos) {
        return envelopes.findById(sos.getEventId()).map(StoredEnvelope::getUploadCount).orElse(0);
    }

    public List<RescuerViews.HeatPoint> heatmap() {
        return survivors.findAll().stream()
                .filter(s -> s.getLatitude() != null && s.getLongitude() != null)
                .map(s -> new RescuerViews.HeatPoint(
                        s.getSourceFingerprint(),
                        s.getLatitude(),
                        s.getLongitude(),
                        s.getSosTotal() > 0 ? 3.0 : 1.0,
                        s.getSosTotal() > 0,
                        s.getFixTimeMillis()))
                .toList();
    }

    public RescuerViews.Stats stats() {
        List<SurvivorState> all = survivors.findAll();
        Set<String> linked = devices.findBySourceFingerprintIn(all.stream().map(SurvivorState::getSourceFingerprint).toList())
                .stream().map(Device::getSourceFingerprint).collect(Collectors.toSet());
        long sos = sosRecords.count();
        Instant last = all.stream().map(SurvivorState::getLastReceivedAt).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        return new RescuerViews.Stats(
                all.size(),
                all.stream().filter(s -> s.getLatitude() != null).count(),
                linked.size(),
                sos,
                envelopes.count(),
                last);
    }

    private static Comparator<SosRecord> sosOrder() {
        return Comparator.comparing(SosRecord::getCreatedMillis, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(SosRecord::getReceivedAt, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    private Map<String, RescuerViews.Person> people(Collection<String> sources) {
        List<Device> linked = devices.findBySourceFingerprintIn(sources);
        Map<String, User> byId = users.findByIdIn(linked.stream().map(Device::getUserId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        Map<String, RescuerViews.Person> result = new HashMap<>();
        for (Device device : linked) {
            User user = byId.get(device.getUserId());
            if (user != null) {
                result.put(device.getSourceFingerprint(), new RescuerViews.Person(
                        user.getId(), user.getFullName(), user.getPhoneNumber(), user.getEmail(), user.getMedical()));
            }
        }
        return result;
    }

    private static RescuerViews.Survivor view(SurvivorState s, RescuerViews.Person person) {
        return new RescuerViews.Survivor(
                s.getSourceFingerprint(),
                person != null,
                person,
                s.getBatteryPercent(),
                s.getCharging(),
                s.getLocationState(),
                s.getLatitude(),
                s.getLongitude(),
                s.getAccuracyMeters(),
                s.getFixTimeMillis(),
                s.getLastCreatedMillis(),
                s.getLastSequence(),
                s.getFirstReceivedAt(),
                s.getLastReceivedAt(),
                s.getObservationCount(),
                s.getSosTotal(),
                s.getLastSosCreatedMillis());
    }

    private static RescuerViews.Sos view(SosRecord r, RescuerViews.Person person, int uploads) {
        return new RescuerViews.Sos(
                r.getEventId(),
                r.getSourceFingerprint(),
                person,
                r.getCreatedMillis(),
                r.getLatitude(),
                r.getLongitude(),
                r.getAccuracyMeters(),
                r.getBatteryPercent(),
                r.getReceivedAt(),
                uploads);
    }
}
