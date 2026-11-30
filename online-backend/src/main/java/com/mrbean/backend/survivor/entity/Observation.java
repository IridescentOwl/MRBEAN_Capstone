package com.mrbean.backend.survivor.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One decrypted engine observation (routine status, or the status embedded in an SOS).
 * createdMillis/fixTimeMillis are the PHONE clock; order a source's history by sequence, not by them.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "observations")
@CompoundIndex(name = "source_sequence", def = "{'sourceFingerprint': 1, 'sequence': -1}")
public class Observation {

    @Id
    private String recordId;

    private String sourceFingerprint;

    private long sequence;

    /** ROUTINE or SOS. */
    private String kind;

    private Long createdMillis;

    private Integer batteryPercent;

    private Boolean charging;

    /** CACHED, UNAVAILABLE, PERMISSION_DENIED or PROVIDER_DISABLED (engine values). */
    private String locationState;

    private Double latitude;

    private Double longitude;

    private Double accuracyMeters;

    private Long fixTimeMillis;

    private Long fixAgeMillis;

    private Instant receivedAt;

    public boolean hasLocation() {
        return latitude != null && longitude != null;
    }
}
