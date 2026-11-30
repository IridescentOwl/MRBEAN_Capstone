package com.mrbean.backend.survivor.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Latest known state per phone (engine source). "Latest" is by the source's sequence number, because phone
 * clocks drift during long outages. The last KNOWN location is kept separately: a newer observation without a
 * fix must not erase where the survivor was last seen.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "survivors")
public class SurvivorState {

    @Id
    private String sourceFingerprint;

    private String sourceLabel;

    private long lastSequence;

    private Long lastCreatedMillis;

    private Integer batteryPercent;

    private Boolean charging;

    private String locationState;

    private long locationSequence;

    private Double latitude;

    private Double longitude;

    private Double accuracyMeters;

    private Long fixTimeMillis;

    private long observationCount;

    /** SOS events raised by this phone (no open/close: every SOS counts). */
    private int sosTotal;

    private Long lastSosCreatedMillis;

    private Instant firstReceivedAt;

    private Instant lastReceivedAt;
}
