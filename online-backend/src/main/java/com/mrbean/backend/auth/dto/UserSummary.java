package com.mrbean.backend.auth.dto;

import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.MedicalInfo;
import com.mrbean.backend.auth.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSummary {

    private String id;

    private String fullName;

    private String email;

    private String phoneNumber;

    private Role role;

    private AccountStatus accountStatus;

    private MedicalInfo medical;
}
