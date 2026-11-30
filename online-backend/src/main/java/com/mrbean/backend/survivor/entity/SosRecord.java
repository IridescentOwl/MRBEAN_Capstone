package com.mrbean.backend.survivor.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One SOS event (engine SosEvent): where the survivor was and their battery when they raised it. An SOS has no
 * text and no open/close (2026-10-25); a new SOS is a new event. How often phones delivered it is the envelope's
 * uploadCount (same ID as eventId).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "sos_events")
public class SosRecord {

    @Id
    private String eventId;

    @Indexed
    private String sourceFingerprint;

    private Long sequence;

    private Long createdMillis;

    private Double latitude;

    private Double longitude;

    private Double accuracyMeters;

    private Integer batteryPercent;

    private Instant receivedAt;
}
