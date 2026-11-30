package com.mrbean.backend.rescuer.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.mrbean.backend.auth.entity.MedicalInfo;
import com.mrbean.backend.survivor.entity.Observation;

import java.time.Instant;
import java.util.List;

/**
 * Read models for rescuers. Times named *Millis are the phone's clock (may drift after long outages);
 * receivedAt values are the server's clock.
 */
public final class RescuerViews {

    private RescuerViews() {
    }

    /** Account details of the person who owns the phone; null when the phone is not linked (UNLINKED). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Person(
            String userId,
            String fullName,
            String phoneNumber,
            String email,
            MedicalInfo medical) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Survivor(
            String sourceFingerprint,
            boolean linked,
            Person person,
            Integer batteryPercent,
            Boolean charging,
            String locationState,
            Double latitude,
            Double longitude,
            Double accuracyMeters,
            Long fixTimeMillis,
            Long lastCreatedMillis,
            long lastSequence,
            Instant firstReceivedAt,
            Instant lastReceivedAt,
            long observationCount,
            int sosTotal,
            Long lastSosCreatedMillis) {
    }

    /** An SOS: where and when it was raised, and the battery then. No text and no open/close. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Sos(
            String eventId,
            String sourceFingerprint,
            Person person,
            Long createdMillis,
            Double latitude,
            Double longitude,
            Double accuracyMeters,
            Integer batteryPercent,
            Instant receivedAt,
            /** How many times phones delivered this SOS to the server (the survivor's own phone and relays). */
            int uploads) {
    }

    /** One heatmap point per survivor with a known location; weight 3 if the survivor ever raised an SOS, else 1. */
    public record HeatPoint(
            String sourceFingerprint,
            double latitude,
            double longitude,
            double weight,
            boolean sos,
            Long fixTimeMillis) {
    }

    public record SurvivorDetail(
            Survivor survivor,
            List<Sos> sos,
            List<Observation> history) {
    }

    public record Stats(
            long survivors,
            long survivorsWithLocation,
            long linkedSurvivors,
            long totalSos,
            long storedRecords,
            Instant lastReceivedAt) {
    }
}
