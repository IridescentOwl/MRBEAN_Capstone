package com.mrbean.backend.auth.controller;

import com.mrbean.backend.auth.dto.AuthResponse;
import com.mrbean.backend.auth.dto.LoginRequest;
import com.mrbean.backend.auth.dto.RegisterRequest;
import com.mrbean.backend.auth.service.AuthService;
import com.mrbean.backend.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request) {

        AuthResponse response = authService.register(request);

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Registration successful.",
                        response
                )
        );
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request) {

        AuthResponse response = authService.login(request);

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Login successful.",
                        response
                )
        );
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<AuthResponse>> getCurrentUser() {

        AuthResponse response = authService.getCurrentUser();

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Current user fetched successfully.",
                        response
                )
        );
    }
}