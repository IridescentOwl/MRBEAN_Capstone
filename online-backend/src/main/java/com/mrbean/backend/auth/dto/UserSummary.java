package com.mrbean.backend.auth.dto;

import com.mrbean.backend.auth.entity.Role;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSummary {

    private String id;

    private String fullName;

    private String email;

    private Role role;

}