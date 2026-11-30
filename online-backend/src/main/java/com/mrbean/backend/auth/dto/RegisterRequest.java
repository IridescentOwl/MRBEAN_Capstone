package com.mrbean.backend.auth.dto;

import com.mrbean.backend.auth.entity.MedicalInfo;
import com.mrbean.backend.device.dto.DeviceLinkRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * First-time sign-up: phone number, email and password are all required. The role is never
 * chosen here; every new account is a SURVIVOR until an admin assigns another role.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterRequest {

    @NotBlank(message = "Full name is required")
    @Size(max = 100)
    private String fullName;

    @Email(message = "Invalid email")
    @NotBlank(message = "Email is required")
    private String email;

    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "\\+?[0-9 ()-]{7,20}", message = "Invalid phone number")
    private String phoneNumber;

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 128, message = "Password must contain 8 to 128 characters")
    private String password;

    @Valid
    private MedicalInfo medical;

    /** Optional: link this phone's engine keys in the same call. */
    @Valid
    private DeviceLinkRequest device;
}
