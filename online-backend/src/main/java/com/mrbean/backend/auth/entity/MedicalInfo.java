package com.mrbean.backend.auth.entity;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Optional medical profile entered at sign-up. Used both as request body and stored value.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MedicalInfo {

    @Size(max = 8)
    private String bloodGroup;

    @Size(max = 500)
    private String conditions;

    @Size(max = 500)
    private String medications;

    @Size(max = 500)
    private String allergies;

    @Size(max = 100)
    private String emergencyContactName;

    @Size(max = 20)
    private String emergencyContactPhone;

    @Size(max = 500)
    private String notes;
}
