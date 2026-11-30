package com.mrbean.backend.rescuer.service;

import com.mrbean.backend.config.KeyMaterial;
import com.mrbean.backend.device.dto.DeviceLinkRequest;
import com.mrbean.backend.device.entity.Device;
import com.mrbean.backend.device.service.DeviceService;
import com.mrbean.backend.rescuer.entity.GrantRecord;
import com.mrbean.backend.rescuer.repository.GrantRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mrbean.engine.security.Credential;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.RescuerVault;
import org.springframework.stereotype.Service;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

/**
 * Issues the rescuer's offline-decryption grant (engine change E2; system-architecture.md section 5.1):
 * an issuer-signed credential bound to the phone's device key, bundled with the recipient private key, and the
 * whole bundle SEALED to the phone's hardware-backed origin key. Only that phone can open it, so a response
 * captured on plain HTTP is useless. The phone imports it with MeshApi.importGrant(bytes).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GrantService {

    private final KeyMaterial keys;
    private final DeviceService deviceService;
    private final GrantRecordRepository grants;

    public record IssuedGrant(
            String grantId,
            String grant,
            String deviceFingerprint,
            String recipientFingerprint,
            Instant issuedAt) {
    }

    public IssuedGrant issue(String userId, DeviceLinkRequest phone, String address) throws GeneralSecurityException {
        // Links (or confirms) the phone to THIS rescuer; a phone owned by another account is refused (409).
        Device device = deviceService.link(userId, phone);
        PublicKey devicePublic = DeviceService.publicKey(device.getDevicePublicKey(), "devicePublicKey");
        PublicKey originPublic = DeviceService.publicKey(device.getOriginPublicKey(), "originPublicKey");
        String grantId = UUID.randomUUID().toString();
        Credential credential = Credential.issue(grantId, devicePublic, keys.getRecipientPublic(), keys.getIssuerPrivate());
        byte[] bundle = RescuerVault.bundle(credential, keys.getRecipientPrivate());
        byte[] sealed;
        try {
            sealed = RescuerVault.sealGrant(originPublic, Crypto.fingerprint(devicePublic), bundle);
        } finally {
            Arrays.fill(bundle, (byte) 0);
        }
        Instant now = Instant.now();
        grants.save(GrantRecord.builder()
                .grantId(grantId)
                .userId(userId)
                .sourceFingerprint(device.getSourceFingerprint())
                .deviceFingerprint(device.getDeviceFingerprint())
                .originFingerprint(device.getOriginFingerprint())
                .recipientFingerprint(keys.recipientFingerprint())
                .issuedAt(now)
                .requestAddress(address)
                .build());
        log.info("Rescuer grant {} issued to user {} for device {}", grantId, userId, device.getDeviceFingerprint().substring(0, 12));
        return new IssuedGrant(grantId, Base64.getEncoder().encodeToString(sealed), device.getDeviceFingerprint(), keys.recipientFingerprint(), now);
    }
}
