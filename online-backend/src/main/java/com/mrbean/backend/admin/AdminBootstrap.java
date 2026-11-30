package com.mrbean.backend.admin;

import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.auth.service.impl.AuthServiceImpl;
import com.mrbean.backend.config.MrbeanProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the first ADMIN from MRBEAN_ADMIN_EMAIL / MRBEAN_ADMIN_PHONE / MRBEAN_ADMIN_PASSWORD when that email
 * is not registered yet. Without it nobody could assign the RESCUER role (sign-up always creates SURVIVOR).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrap {

    private final MrbeanProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @EventListener(ApplicationReadyEvent.class)
    public void createFirstAdmin() {
        MrbeanProperties.BootstrapAdmin admin = properties.getBootstrapAdmin();
        if (admin.getEmail().isBlank() || admin.getPassword().isBlank() || admin.getPhoneNumber().isBlank()) {
            return;
        }
        String email = AuthServiceImpl.normalizeEmail(admin.getEmail());
        if (userRepository.existsByEmail(email)) {
            return;
        }
        if (admin.getPassword().length() < 8) {
            log.warn("MRBEAN_ADMIN_PASSWORD shorter than 8 characters; bootstrap admin not created.");
            return;
        }
        userRepository.save(User.builder()
                .fullName(admin.getFullName())
                .email(email)
                .phoneNumber(AuthServiceImpl.normalizePhone(admin.getPhoneNumber()))
                .password(passwordEncoder.encode(admin.getPassword()))
                .role(Role.ADMIN)
                .accountStatus(AccountStatus.ACTIVE)
                .build());
        log.info("Bootstrap ADMIN account created for {}", email);
    }
}
