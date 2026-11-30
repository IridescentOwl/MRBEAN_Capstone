package com.mrbean.backend.rescuer.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Audit log of every offline-decryption grant issued. Grants cannot be revoked on the phone
 * (engine profile TEST_ONLY_RSA_AES_V1); this log says who holds one if a phone is lost.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "grants")
public class GrantRecord {

    @Id
    private String grantId;

    @Indexed
    private String userId;

    private String sourceFingerprint;

    private String deviceFingerprint;

    private String originFingerprint;

    private String recipientFingerprint;

    private Instant issuedAt;

    private String requestAddress;
}
