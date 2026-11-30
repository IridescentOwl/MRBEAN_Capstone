package com.mrbean.backend.auth.mapper;

import com.mrbean.backend.auth.dto.UserSummary;
import com.mrbean.backend.auth.entity.User;
import org.springframework.stereotype.Component;

@Component
public class AuthMapper {

    public UserSummary toUserSummary(User user) {
        return UserSummary.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phoneNumber(user.getPhoneNumber())
                .role(user.getRole())
                .accountStatus(user.getAccountStatus())
                .medical(user.getMedical())
                .build();
    }
}
