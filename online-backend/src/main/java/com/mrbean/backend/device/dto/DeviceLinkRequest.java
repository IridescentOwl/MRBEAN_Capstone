package com.mrbean.backend.device.dto;

import com.mrbean.backend.shared.enums.Platform;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The phone's engine identity exactly as MeshApi.identity() returns it, plus optional device details.
 * Public keys are lower-case hex of their X.509 DER encoding.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceLinkRequest {

    /** Fingerprint on every record this phone creates; links survivor records to the account. */
    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}", message = "must be 64 lower-case hex characters")
    private String sourceFingerprint;

    @Size(max = 128)
    private String sourceLabel;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}", message = "must be 64 lower-case hex characters")
    private String deviceFingerprint;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{100,2000}", message = "must be lower-case hex DER")
    private String devicePublicKey;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}", message = "must be 64 lower-case hex characters")
    private String originFingerprint;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{100,2000}", message = "must be lower-case hex DER")
    private String originPublicKey;

    @Size(max = 100)
    private String deviceModel;

    private Platform platform;

    @Size(max = 50)
    private String appVersion;
}
