package com.mrbean.backend.device.service;

import com.mrbean.backend.common.exception.ApiException;
import com.mrbean.backend.device.dto.DeviceLinkRequest;
import com.mrbean.backend.device.entity.Device;
import com.mrbean.backend.device.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import org.mrbean.engine.security.Crypto;
import org.springframework.stereotype.Service;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DeviceService {

    private final DeviceRepository deviceRepository;

    /** Decodes a hex X.509 DER RSA public key with the engine's own checks (RSA, 2048-4096 bits). */
    public static PublicKey publicKey(String hex, String field) {
        try {
            return Crypto.publicKey(HexFormat.of().parseHex(hex));
        } catch (IllegalArgumentException | GeneralSecurityException invalid) {
            throw ApiException.badRequest("INVALID_DEVICE_KEY", field + " is not a valid RSA public key.");
        }
    }

    /** The posted fingerprints must be the SHA-256 of the posted keys, as the engine computes them. */
    public void validate(DeviceLinkRequest request) {
        if (!Crypto.fingerprint(publicKey(request.getDevicePublicKey(), "devicePublicKey")).equals(request.getDeviceFingerprint())) {
            throw ApiException.badRequest("DEVICE_FINGERPRINT_MISMATCH", "deviceFingerprint does not match devicePublicKey.");
        }
        if (!Crypto.fingerprint(publicKey(request.getOriginPublicKey(), "originPublicKey")).equals(request.getOriginFingerprint())) {
            throw ApiException.badRequest("ORIGIN_FINGERPRINT_MISMATCH", "originFingerprint does not match originPublicKey.");
        }
    }

    /**
     * Links the phone unless a different account already owns it, in which case nothing changes. Used by
     * register and login, so several accounts can use one phone while its records stay with the first owner.
     */
    public Optional<Device> linkIfUnclaimed(String userId, DeviceLinkRequest request) {
        validate(request);
        boolean claimed = deviceRepository.findById(request.getSourceFingerprint())
                .filter(existing -> !existing.getUserId().equals(userId))
                .isPresent();
        return claimed ? Optional.empty() : Optional.of(link(userId, request));
    }

    /**
     * Links the phone to the user. A source already linked to a different account is refused, so nobody
     * can attach a stranger's records to their own profile. Re-linking by the same user refreshes the keys.
     */
    public Device link(String userId, DeviceLinkRequest request) {
        validate(request);
        Device existing = deviceRepository.findById(request.getSourceFingerprint()).orElse(null);
        if (existing != null && !existing.getUserId().equals(userId)) {
            throw ApiException.conflict("DEVICE_LINKED_TO_ANOTHER_ACCOUNT", "This phone is already linked to another account.");
        }
        Instant now = Instant.now();
        Device device = existing != null ? existing : Device.builder()
                .sourceFingerprint(request.getSourceFingerprint())
                .userId(userId)
                .firstLinkedAt(now)
                .build();
        device.setSourceLabel(request.getSourceLabel());
        device.setDeviceFingerprint(request.getDeviceFingerprint());
        device.setDevicePublicKey(request.getDevicePublicKey());
        device.setOriginFingerprint(request.getOriginFingerprint());
        device.setOriginPublicKey(request.getOriginPublicKey());
        device.setDeviceModel(request.getDeviceModel());
        device.setPlatform(request.getPlatform());
        device.setAppVersion(request.getAppVersion());
        device.setLastSeenAt(now);
        return deviceRepository.save(device);
    }
}
