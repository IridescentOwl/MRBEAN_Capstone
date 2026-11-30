package com.mrbean.backend.device.entity;

import com.mrbean.backend.shared.enums.Platform;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One phone's engine identity linked to an account. An account may own several (reinstall, new phone);
 * a source belongs to exactly one account (first link wins; an admin can unlink).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "devices")
public class Device {

    /** The engine source fingerprint (records' source.fingerprint). */
    @Id
    private String sourceFingerprint;

    @Indexed
    private String userId;

    private String sourceLabel;

    @Indexed
    private String deviceFingerprint;

    private String devicePublicKey;

    private String originFingerprint;

    private String originPublicKey;

    private String deviceModel;

    private Platform platform;

    private String appVersion;

    private Instant firstLinkedAt;

    private Instant lastSeenAt;
}
