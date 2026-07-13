package com.mrbean.backend.auth.service;

import com.mrbean.backend.auth.dto.AuthResponse;
import com.mrbean.backend.auth.dto.LoginRequest;
import com.mrbean.backend.auth.dto.RegisterRequest;

public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    AuthResponse getCurrentUser();

}