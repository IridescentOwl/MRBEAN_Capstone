package com.mrbean.backend.auth.service.impl;

import com.mrbean.backend.auth.dto.AuthResponse;
import com.mrbean.backend.auth.dto.LoginRequest;
import com.mrbean.backend.auth.dto.RegisterRequest;
import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.mapper.AuthMapper;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.auth.service.AuthService;
import com.mrbean.backend.common.exception.ApiException;
import com.mrbean.backend.common.exception.InvalidCredentialsException;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.common.security.SecurityUtils;
import com.mrbean.backend.config.KeyMaterial;
import com.mrbean.backend.config.MrbeanProperties;
import com.mrbean.backend.device.dto.DeviceLinkRequest;
import com.mrbean.backend.device.entity.Device;
import com.mrbean.backend.device.service.DeviceService;
import com.mrbean.backend.security.jwt.JwtService;
import com.mrbean.backend.security.principal.CustomUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthMapper authMapper;
    private final DeviceService deviceService;
    private final MrbeanProperties properties;
    private final KeyMaterial keys;

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Keeps an optional leading + and the digits; spaces, dashes and brackets are dropped. */
    public static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String trimmed = phone.trim();
        String digits = trimmed.replaceAll("[^0-9]", "");
        return (trimmed.startsWith("+") ? "+" : "") + digits;
    }

    @Override
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.getEmail());
        String phone = normalizePhone(request.getPhoneNumber());
        if (phone.replace("+", "").length() < 7 || phone.replace("+", "").length() > 15) {
            throw ApiException.badRequest("INVALID_PHONE", "Phone number must have 7 to 15 digits.");
        }
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_ALREADY_REGISTERED", "Email already registered.");
        }
        if (userRepository.existsByPhoneNumber(phone)) {
            throw ApiException.conflict("PHONE_ALREADY_REGISTERED", "Phone number already registered.");
        }
        // Validate the device before creating the account, so a bad device never leaves a half-registered user.
        if (request.getDevice() != null) {
            deviceService.validate(request.getDevice());
        }
        User user = User.builder()
                .fullName(request.getFullName().trim())
                .email(email)
                .phoneNumber(phone)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.SURVIVOR)
                .accountStatus(AccountStatus.ACTIVE)
                .medical(request.getMedical())
                .lastLoginAt(Instant.now())
                .build();
        try {
            user = userRepository.save(user);
        } catch (DuplicateKeyException race) {
            throw ApiException.conflict("ACCOUNT_ALREADY_REGISTERED", "Email or phone number already registered.");
        }
        String linked = link(user, request.getDevice());
        return response(user, linked);
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        String identifier = request.getIdentifier().trim();
        User user = (identifier.contains("@")
                ? userRepository.findByEmail(normalizeEmail(identifier))
                : userRepository.findByPhoneNumber(normalizePhone(identifier)))
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email/phone or password."));
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new InvalidCredentialsException("Invalid email/phone or password.");
        }
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_" + user.getAccountStatus().name(), "Account is " + user.getAccountStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        String linked = link(user, request.getDevice());
        user.setLastLoginAt(Instant.now());
        user = userRepository.save(user);
        return response(user, linked);
    }

    @Override
    public AuthResponse getCurrentUser() {
        CustomUserPrincipal principal = SecurityUtils.getCurrentUser();
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        return AuthResponse.builder()
                .user(authMapper.toUserSummary(user))
                .engine(engineSettings())
                .build();
    }

    private String link(User user, DeviceLinkRequest device) {
        if (device == null) {
            return null;
        }
        if (device.getDeviceModel() != null) {
            user.setDeviceModel(device.getDeviceModel());
        }
        if (device.getPlatform() != null) {
            user.setPlatform(device.getPlatform());
        }
        if (device.getAppVersion() != null) {
            user.setAppVersion(device.getAppVersion());
        }
        // Rescuers and admins still need a phone of their own: their offline grant is bound to it.
        if (user.getRole() != Role.SURVIVOR) {
            return deviceService.link(user.getId(), device).getSourceFingerprint();
        }
        // Null when another account owns this phone: the survivor is signed in, but the phone is not theirs.
        return deviceService.linkIfUnclaimed(user.getId(), device)
                .map(Device::getSourceFingerprint)
                .orElse(null);
    }

    private AuthResponse response(User user, String linkedSource) {
        JwtService.IssuedToken token = jwtService.generateToken(user);
        return AuthResponse.builder()
                .token(token.value())
                .expiresAt(token.expiresAt())
                .user(authMapper.toUserSummary(user))
                .engine(engineSettings())
                .linkedSourceFingerprint(linkedSource)
                .build();
    }

    private AuthResponse.EngineSettings engineSettings() {
        return AuthResponse.EngineSettings.builder()
                .serverUrl(properties.getPublicUrl())
                .uploadToken(properties.getUploadToken())
                .recipientPublicKey(java.util.HexFormat.of().formatHex(keys.getRecipientPublic().getEncoded()))
                .recipientFingerprint(keys.recipientFingerprint())
                .build();
    }
}
