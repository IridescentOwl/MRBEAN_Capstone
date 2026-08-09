package com.mrbean.backend.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import com.mrbean.backend.shared.enums.Platform;
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    @NotBlank
    private String email;

    @NotBlank
    private String password;

    @NotBlank
    private String deviceId;

    @NotBlank
    private String deviceModel;

    @NotNull
    private Platform platform;

    @NotBlank
    private String appVersion;

}