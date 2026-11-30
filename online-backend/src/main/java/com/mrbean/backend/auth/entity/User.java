package com.mrbean.backend.auth.entity;

import com.mrbean.backend.shared.enums.Platform;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Account created online, once, before the disaster. The phone's engine keys are linked in the
 * "devices" collection; a survivor's records are matched to this account through those keys.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "users")
public class User {

    @Id
    private String id;

    private String fullName;

    /** Stored lower-case. */
    @Indexed(unique = true)
    private String email;

    /** Stored normalized: optional leading +, digits only. */
    @Indexed(unique = true)
    private String phoneNumber;

    /** BCrypt hash. */
    private String password;

    @Builder.Default
    private Role role = Role.SURVIVOR;

    @Builder.Default
    private AccountStatus accountStatus = AccountStatus.ACTIVE;

    /** Shown to rescuers next to the survivor's location and SOS. */
    private MedicalInfo medical;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant lastLoginAt;

    private String deviceModel;

    private Platform platform;

    private String appVersion;
}
