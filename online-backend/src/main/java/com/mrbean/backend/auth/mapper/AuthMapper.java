package com.mrbean.backend.auth.mapper;

import com.mrbean.backend.auth.dto.AuthResponse;
import com.mrbean.backend.auth.dto.RegisterRequest;
import com.mrbean.backend.auth.dto.UserSummary;
import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import org.springframework.stereotype.Component;

@Component
public class AuthMapper {

    public User toUser(RegisterRequest request, String encodedPassword) {

        return User.builder()
                .Fullname(request.getFullName())
                .email(request.getEmail())
                .password(encodedPassword)
                .role(Role.SURVIVOR)
                .Accountstatus(AccountStatus.ACTIVE)
//                .emailVerified(false)
                .build();

    }

    public UserSummary toUserSummary(User user) {

        return UserSummary.builder()
                .id(user.getId())
                .fullName(user.getFullname())
                .email(user.getEmail())
                .role(user.getRole())
                .build();

    }

    public AuthResponse toAuthResponse(
            String token,
            User user
    ) {

        return AuthResponse.builder()
                .token(token)
                .user(toUserSummary(user))
                .build();

    }

}