package com.mrbean.backend.rescuer;

import com.fasterxml.jackson.databind.JsonNode;
import com.mrbean.backend.EngineFixtures;
import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.rescuer.repository.GrantRecordRepository;
import org.junit.jupiter.api.Test;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.RescuerVault;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static com.mrbean.backend.EngineFixtures.observation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checkpoint 4: a logged-in rescuer's phone downloads a sealed grant; the engine's RescuerVault on that phone
 * imports it and decrypts survivor records offline. Nobody else can open the grant.
 */
public class GrantFlowTest extends IntegrationTestBase {

    @Autowired
    private GrantRecordRepository grantLog;

    /** The engine's vault storage, in memory (AndroidVaultStore on a phone). */
    public static final class MemoryStore implements RescuerVault.Store {
        byte[] value;

        public byte[] read() {
            return value;
        }

        public void write(byte[] bytes) {
            value = bytes.clone();
        }

        public void remove() {
            value = null;
        }
    }

    /** The engine's vault protector (AndroidKeys AES-GCM on a phone). */
    public static final class MemoryProtector implements RescuerVault.Protector {
        private final SecretKey key = new SecretKeySpec(Crypto.random(32), "AES");

        public byte[] seal(byte[] plaintext, byte[] context) throws GeneralSecurityException {
            byte[] iv = Crypto.random(12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(context);
            byte[] encrypted = cipher.doFinal(plaintext);
            byte[] out = Arrays.copyOf(iv, 12 + encrypted.length);
            System.arraycopy(encrypted, 0, out, 12, encrypted.length);
            return out;
        }

        public byte[] open(byte[] encrypted, byte[] context) throws GeneralSecurityException {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Arrays.copyOf(encrypted, 12)));
            cipher.updateAAD(context);
            return cipher.doFinal(encrypted, 12, encrypted.length - 12);
        }
    }

    private byte[] requestGrant(String token, Phone phone) throws Exception {
        MvcResult result = postJson("/api/rescuer/grant", phone.identity(), token);
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(200);
        return Base64.getDecoder().decode(body(result).at("/data/grant").asText());
    }

    @Test
    void rescuerPhoneImportsSealedGrantAndDecryptsSurvivorRecordsOffline() throws Exception {
        Phone rescuerPhone = new Phone();
        String rescuer = accountWithRole(Role.RESCUER, rescuerPhone);
        byte[] sealed = requestGrant(rescuer, rescuerPhone);
        assertThat(RescuerVault.isSealedGrant(sealed)).isTrue();
        // The recipient private key must not be visible in what travelled over the network.
        assertThat(indexOf(sealed, RECIPIENT.getPrivate().getEncoded())).isNegative();

        // On the rescuer's phone: what MeshApi.importGrant does (DebugSecurity.importGrant).
        String deviceFingerprint = Crypto.fingerprint(rescuerPhone.device.getPublic());
        byte[] bundle = Crypto.openSealed(rescuerPhone.origin.getPrivate(), rescuerPhone.origin.getPublic(), RescuerVault.grantContext(deviceFingerprint), sealed);
        RescuerVault vault = new RescuerVault(ISSUER.getPublic(), rescuerPhone.device, new MemoryStore(), new MemoryProtector(), () -> 1000L);
        vault.importGrant(bundle);
        assertThat(vault.provisioned()).isTrue();

        // A survivor record collected from the mesh, decrypted offline behind a fresh device proof.
        EngineFixtures.Stream survivor = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
        Envelope sos = survivor.sos(1, observation(1_000, 22, 13.08, 80.27));
        RescuerVault.Challenge challenge = vault.challenge(sos.id());
        String plain = new String(vault.read(sos, challenge, vault.deviceProof(challenge)), StandardCharsets.UTF_8);
        assertThat(plain).contains("13.08").contains("\"batteryPercent\":22");

        // The same record also reaches the server through any gateway phone.
        EngineFixtures.upload(port, INGEST.getPublic(), List.of(sos));
        assertThat(body(getJson("/api/rescuer/sos", rescuer)).get("data").get(0).get("batteryPercent").asInt()).isEqualTo(22);

        assertThat(grantLog.findAll()).hasSize(1);
        assertThat(grantLog.findAll().get(0).getDeviceFingerprint()).isEqualTo(deviceFingerprint);
    }

    @Test
    void capturedGrantIsUselessOnAnyOtherPhone() throws Exception {
        Phone rescuerPhone = new Phone();
        String rescuer = accountWithRole(Role.RESCUER, rescuerPhone);
        byte[] sealed = requestGrant(rescuer, rescuerPhone);
        Phone attacker = new Phone();
        String deviceFingerprint = Crypto.fingerprint(rescuerPhone.device.getPublic());
        assertThatThrownBy(() -> Crypto.openSealed(attacker.origin.getPrivate(), attacker.origin.getPublic(), RescuerVault.grantContext(deviceFingerprint), sealed))
                .isInstanceOf(GeneralSecurityException.class);
        // Even with the right phone's box, a vault holding another device key refuses it.
        byte[] bundle = Crypto.openSealed(rescuerPhone.origin.getPrivate(), rescuerPhone.origin.getPublic(), RescuerVault.grantContext(deviceFingerprint), sealed);
        RescuerVault wrongDevice = new RescuerVault(ISSUER.getPublic(), attacker.device, new MemoryStore(), new MemoryProtector(), () -> 1000L);
        assertThatThrownBy(() -> wrongDevice.importGrant(bundle)).isInstanceOf(GeneralSecurityException.class);
    }

    @Test
    void survivorsCannotGetGrantsAndRescuersCannotUseSomeoneElsesPhone() throws Exception {
        Phone survivorPhone = new Phone();
        String survivor = registerSurvivor("s@example.com", "+919000000011", survivorPhone);
        MvcResult denied = postJson("/api/rescuer/grant", survivorPhone.identity(), survivor);
        assertThat(denied.getResponse().getStatus()).isEqualTo(403);

        String rescuer = accountWithRole(Role.RESCUER, null);
        MvcResult hijack = postJson("/api/rescuer/grant", survivorPhone.identity(), rescuer);
        assertThat(hijack.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(hijack).get("code").asText()).isEqualTo("DEVICE_LINKED_TO_ANOTHER_ACCOUNT");

        Phone forged = new Phone();
        Map<String, Object> identity = forged.identity();
        identity.put("originPublicKey", survivorPhone.identity().get("originPublicKey"));
        MvcResult mismatch = postJson("/api/rescuer/grant", identity, rescuer);
        assertThat(mismatch.getResponse().getStatus()).isEqualTo(400);
        JsonNode error = body(mismatch);
        assertThat(error.get("code").asText()).isEqualTo("ORIGIN_FINGERPRINT_MISMATCH");
        assertThat(grantLog.count()).isZero();
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
