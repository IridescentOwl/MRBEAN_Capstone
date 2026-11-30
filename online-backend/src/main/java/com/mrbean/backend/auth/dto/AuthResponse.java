package com.mrbean.backend.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthResponse {

    private String token;

    private Instant expiresAt;

    private UserSummary user;

    /** Values the app passes to MeshApi.configureServer so upload runs automatically. */
    private EngineSettings engine;

    /** Source fingerprint linked by this call, if a device was sent. */
    private String linkedSourceFingerprint;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EngineSettings {
        private String serverUrl;
        private String uploadToken;
        /** The one app-wide public key every phone encrypts to (X.509 DER, lower-case hex) and its fingerprint. The
         * app checks it matches the key built into the engine before it uploads; rescuers get the private half as a grant. */
        private String recipientPublicKey;
        private String recipientFingerprint;
    }
}
