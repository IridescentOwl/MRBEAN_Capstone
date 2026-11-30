package com.mrbean.backend.admin;

import com.mrbean.backend.auth.dto.UserSummary;
import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.mapper.AuthMapper;
import com.mrbean.backend.auth.repository.UserRepository;
import com.mrbean.backend.common.exception.ApiException;
import com.mrbean.backend.common.exception.ResourceNotFoundException;
import com.mrbean.backend.common.response.ApiResponse;
import com.mrbean.backend.common.security.SecurityUtils;
import com.mrbean.backend.device.entity.Device;
import com.mrbean.backend.device.repository.DeviceRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * ADMIN only (SecurityConfig). Roles live only in this database: an admin turns an account into a RESCUER here,
 * and the rescuer's phone can then download its offline decryption grant.
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepository;
    private final DeviceRepository deviceRepository;
    private final AuthMapper authMapper;

    public record RoleChange(@NotNull Role role) {
    }

    public record StatusChange(@NotNull AccountStatus status) {
    }

    @GetMapping("/users")
    public ApiResponse<List<UserSummary>> users() {
        return ApiResponse.success("Users fetched.", userRepository.findAll().stream().map(authMapper::toUserSummary).toList());
    }

    @PutMapping("/users/{id}/role")
    public ApiResponse<UserSummary> role(@PathVariable String id, @Valid @RequestBody RoleChange change) {
        User user = notSelf(id);
        user.setRole(change.role());
        return ApiResponse.success("Role updated.", authMapper.toUserSummary(userRepository.save(user)));
    }

    @PutMapping("/users/{id}/status")
    public ApiResponse<UserSummary> status(@PathVariable String id, @Valid @RequestBody StatusChange change) {
        User user = notSelf(id);
        user.setAccountStatus(change.status());
        return ApiResponse.success("Status updated.", authMapper.toUserSummary(userRepository.save(user)));
    }

    @GetMapping("/users/{id}/devices")
    public ApiResponse<List<Device>> devices(@PathVariable String id) {
        return ApiResponse.success("Devices fetched.", deviceRepository.findByUserId(id));
    }

    /** Unlinks a phone from its account (e.g. a shared or sold phone); its records become UNLINKED. */
    @DeleteMapping("/devices/{sourceFingerprint}")
    public ApiResponse<Void> unlink(@PathVariable String sourceFingerprint) {
        if (!deviceRepository.existsById(sourceFingerprint)) {
            throw new ResourceNotFoundException("Device not found.");
        }
        deviceRepository.deleteById(sourceFingerprint);
        return ApiResponse.success("Device unlinked.", null);
    }

    private User notSelf(String id) {
        if (id.equals(SecurityUtils.getCurrentUser().getUserId())) {
            throw ApiException.badRequest("CANNOT_CHANGE_OWN_ACCOUNT", "Admins cannot change their own role or status.");
        }
        return userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User not found."));
    }
}
