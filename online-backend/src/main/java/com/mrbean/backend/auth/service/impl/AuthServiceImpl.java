package com.mrbean.backend.auth.service.impl;

import com.mrbean.backend.auth.dto.AuthResponse;
import com.mrbean.backend.auth.dto.LoginRequest;
import com.mrbean.backend.auth.dto.RegisterRequest;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.mapper.AuthMapper;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.auth.service.AuthService;
import com.mrbean.backend.common.exception.EmailAlreadyExistsException;
import com.mrbean.backend.common.exception.InvalidCredentialsException;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.common.security.SecurityUtils;
import com.mrbean.backend.security.jwt.JwtService;
import com.mrbean.backend.security.principal.CustomUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final AuthMapper authMapper;

    @Override
    public AuthResponse register(RegisterRequest request) {

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException(
                    "Email already registered."
            );
        }

        User user = authMapper.toUser(
                request,
                passwordEncoder.encode(request.getPassword())
        );

        user = userRepository.save(user);

        String token = jwtService.generateToken(
                user,
                "UNKNOWN"
        );

        return authMapper.toAuthResponse(
                token,
                user
        );
    }

    @Override
    public AuthResponse login(LoginRequest request) {

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() ->
                        new InvalidCredentialsException(
                                "Invalid email or password."
                        )
                );

        if (!passwordEncoder.matches(
                request.getPassword(),
                user.getPassword()
        )) {
            throw new InvalidCredentialsException(
                    "Invalid email or password."
            );
        }

        // Update device information only after successful authentication
        user.setDeviceId(request.getDeviceId());
        user.setDeviceModel(request.getDeviceModel());
        user.setPlatform(request.getPlatform());
        user.setAppVersion(request.getAppVersion());
        user.setLastSeen(LocalDateTime.now());

        userRepository.save(user);

        String token = jwtService.generateToken(
                user,
                request.getDeviceId()
        );

        return authMapper.toAuthResponse(
                token,
                user
        );
    }

    @Override
    public AuthResponse getCurrentUser() {

        CustomUserPrincipal principal =
                SecurityUtils.getCurrentUser();

        User user = userRepository.findById(
                        principal.getUserId()
                )
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User not found."
                        )
                );

        return authMapper.toAuthResponse(
                null,
                user
        );
    }


}