package com.mrbean.backend.auth.dto;

import com.mrbean.backend.device.dto.DeviceLinkRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    /** Email address or phone number. */
    @NotBlank(message = "Email or phone number is required")
    private String identifier;

    @NotBlank(message = "Password is required")
    private String password;

    /** Optional: link (or re-confirm) this phone's engine keys. */
    @Valid
    private DeviceLinkRequest device;
}
