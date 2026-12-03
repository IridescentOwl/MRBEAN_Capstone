package com.mrbean.backend.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.device.repository.DeviceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Checkpoint 1: accounts, login, device linking, role checks, blocking.
 */
class AuthFlowTest extends IntegrationTestBase {

    @Autowired
    private DeviceRepository devices;

    @Test
    void registerNeedsPhoneEmailPasswordAndAlwaysCreatesSurvivor() throws Exception {
        Map<String, Object> body = registration("Asha Rao", "Asha@Example.com", "+91 98765-43210");
        body.put("role", "ADMIN");
        body.put("medical", Map.of("bloodGroup", "O+", "allergies", "penicillin"));
        MvcResult result = postJson("/api/auth/register", body, null);
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        JsonNode data = body(result).get("data");
        assertThat(data.at("/user/role").asText()).isEqualTo("SURVIVOR");
        assertThat(data.at("/user/email").asText()).isEqualTo("asha@example.com");
        assertThat(data.at("/user/phoneNumber").asText()).isEqualTo("+919876543210");
        assertThat(data.at("/user/medical/bloodGroup").asText()).isEqualTo("O+");
        assertThat(data.at("/token").asText()).isNotBlank();
        assertThat(data.at("/engine/serverUrl").asText()).isEqualTo("http://test.invalid:8080/mrbean");
        assertThat(data.at("/engine/uploadToken").asText()).isEqualTo("test-upload-token");
        assertThat(users.findByEmail("asha@example.com").orElseThrow().getPassword()).startsWith("$2");

        Map<String, Object> noPhone = registration("No Phone", "nophone@example.com", "");
        assertThat(postJson("/api/auth/register", noPhone, null).getResponse().getStatus()).isEqualTo(400);
        Map<String, Object> noEmail = registration("No Email", "", "+919000000001");
        assertThat(postJson("/api/auth/register", noEmail, null).getResponse().getStatus()).isEqualTo(400);
        Map<String, Object> shortPassword = registration("Short", "short@example.com", "+919000000002");
        shortPassword.put("password", "1234567");
        assertThat(postJson("/api/auth/register", shortPassword, null).getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void duplicateEmailOrPhoneIsRefused() throws Exception {
        registerSurvivor("one@example.com", "+919111111111", null);
        MvcResult sameEmail = postJson("/api/auth/register", registration("X", "ONE@example.com", "+919222222222"), null);
        assertThat(sameEmail.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(sameEmail).get("code").asText()).isEqualTo("EMAIL_ALREADY_REGISTERED");
        MvcResult samePhone = postJson("/api/auth/register", registration("Y", "two@example.com", "+91 9111 111 111"), null);
        assertThat(samePhone.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(samePhone).get("code").asText()).isEqualTo("PHONE_ALREADY_REGISTERED");
    }

    @Test
    void loginByEmailOrPhoneAndWrongPasswordIsRejected() throws Exception {
        registerSurvivor("login@example.com", "+919333333333", null);
        MvcResult byEmail = postJson("/api/auth/login", Map.of("identifier", "LOGIN@example.com", "password", "correct-horse-battery"), null);
        assertThat(byEmail.getResponse().getStatus()).isEqualTo(200);
        MvcResult byPhone = postJson("/api/auth/login", Map.of("identifier", "+91 93333-33333", "password", "correct-horse-battery"), null);
        assertThat(byPhone.getResponse().getStatus()).isEqualTo(200);
        MvcResult wrong = postJson("/api/auth/login", Map.of("identifier", "login@example.com", "password", "wrong-password"), null);
        assertThat(wrong.getResponse().getStatus()).isEqualTo(401);
        assertThat(body(wrong).get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
        MvcResult unknown = postJson("/api/auth/login", Map.of("identifier", "nobody@example.com", "password", "correct-horse-battery"), null);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(401);

        String token = body(byEmail).at("/data/token").asText();
        MvcResult me = getJson("/api/auth/me", token);
        assertThat(me.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(me).at("/data/user/email").asText()).isEqualTo("login@example.com");
        assertThat(getJson("/api/auth/me", null).getResponse().getStatus()).isEqualTo(401);
        // Tamper with the payload (appending to the signature can decode to the same bytes, so that is no test).
        String[] parts = token.split("\\.");
        char flipped = parts[1].charAt(5) == 'A' ? 'B' : 'A';
        String tampered = parts[0] + "." + parts[1].substring(0, 5) + flipped + parts[1].substring(6) + "." + parts[2];
        assertThat(getJson("/api/auth/me", tampered).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void anotherAccountCanUseALinkedPhoneButDoesNotTakeItOver() throws Exception {
        Phone phone = new Phone();
        registerSurvivor("owner@example.com", "+919444444444", phone);
        assertThat(devices.findById(phone.sourceFingerprint()).orElseThrow().getUserId())
                .isEqualTo(users.findByEmail("owner@example.com").orElseThrow().getId());

        String ownerId = users.findByEmail("owner@example.com").orElseThrow().getId();
        Map<String, Object> second = registration("Second", "second@example.com", "+919555555555");
        second.put("device", phone.identity());
        MvcResult registered = postJson("/api/auth/register", second, null);
        assertThat(registered.getResponse().getStatus()).isEqualTo(201);
        assertThat(body(registered).at("/data/token").asText()).isNotBlank();
        assertThat(body(registered).at("/data/linkedSourceFingerprint").asText()).isEmpty();
        MvcResult secondLogin = postJson("/api/auth/login", Map.of("identifier", "second@example.com", "password", "correct-horse-battery", "device", phone.identity()), null);
        assertThat(secondLogin.getResponse().getStatus()).isEqualTo(200);
        assertThat(devices.findById(phone.sourceFingerprint()).orElseThrow().getUserId()).isEqualTo(ownerId);
        users.findByEmail("second@example.com").ifPresent(user -> {
            user.setRole(com.mrbean.backend.auth.entity.Role.RESCUER);
            users.save(user);
        });
        MvcResult rescuer = postJson("/api/auth/login", Map.of("identifier", "second@example.com", "password", "correct-horse-battery", "device", phone.identity()), null);
        assertThat(rescuer.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(rescuer).get("code").asText()).isEqualTo("DEVICE_LINKED_TO_ANOTHER_ACCOUNT");

        // Same owner logging in again from the same phone is fine.
        MvcResult again = postJson("/api/auth/login", Map.of("identifier", "owner@example.com", "password", "correct-horse-battery", "device", phone.identity()), null);
        assertThat(again.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(again).at("/data/linkedSourceFingerprint").asText()).isEqualTo(phone.sourceFingerprint());
    }

    @Test
    void forgedDeviceFingerprintIsRejectedAndNoAccountIsLeftBehind() throws Exception {
        Phone phone = new Phone();
        Map<String, Object> identity = phone.identity();
        identity.put("deviceFingerprint", "0".repeat(64));
        Map<String, Object> body = registration("Forger", "forger@example.com", "+919666666666");
        body.put("device", identity);
        MvcResult result = postJson("/api/auth/register", body, null);
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(result).get("code").asText()).isEqualTo("DEVICE_FINGERPRINT_MISMATCH");
        assertThat(users.existsByEmail("forger@example.com")).isFalse();
    }

    @Test
    void rolesComeFromTheDatabaseAndTakeEffectImmediately() throws Exception {
        String survivor = registerSurvivor("future-rescuer@example.com", "+919777777777", null);
        assertThat(getJson("/api/rescuer/survivors", survivor).getResponse().getStatus()).isEqualTo(403);
        assertThat(getJson("/api/admin/users", survivor).getResponse().getStatus()).isEqualTo(403);
        assertThat(getJson("/api/rescuer/survivors", null).getResponse().getStatus()).isEqualTo(401);

        String admin = accountWithRole(Role.ADMIN, null);
        String id = users.findByEmail("future-rescuer@example.com").orElseThrow().getId();
        MvcResult promoted = mvc.perform(put("/api/admin/users/" + id + "/role")
                .header("Authorization", "Bearer " + admin)
                .contentType("application/json")
                .content("{\"role\":\"RESCUER\"}")).andReturn();
        assertThat(promoted.getResponse().getStatus()).isEqualTo(200);
        // The SAME token now passes the rescuer gate (role read from the database per request).
        assertThat(getJson("/api/rescuer/survivors", survivor).getResponse().getStatus()).isNotIn(401, 403);
        assertThat(getJson("/api/admin/users", survivor).getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void blockedAccountCannotLogInAndItsTokenStopsWorking() throws Exception {
        String token = registerSurvivor("blocked@example.com", "+919888888888", null);
        User user = users.findByEmail("blocked@example.com").orElseThrow();
        user.setAccountStatus(AccountStatus.BLOCKED);
        users.save(user);
        assertThat(getJson("/api/auth/me", token).getResponse().getStatus()).isEqualTo(401);
        MvcResult login = postJson("/api/auth/login", Map.of("identifier", "blocked@example.com", "password", "correct-horse-battery"), null);
        assertThat(login.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(login).get("code").asText()).isEqualTo("ACCOUNT_BLOCKED");
    }

    @Test
    void adminCannotChangeOwnRole() throws Exception {
        String admin = accountWithRole(Role.ADMIN, null);
        String id = users.findAll().stream().filter(u -> u.getRole() == Role.ADMIN).findFirst().orElseThrow().getId();
        MvcResult self = mvc.perform(put("/api/admin/users/" + id + "/role")
                .header("Authorization", "Bearer " + admin)
                .contentType("application/json")
                .content("{\"role\":\"SURVIVOR\"}")).andReturn();
        assertThat(self.getResponse().getStatus()).isEqualTo(400);
    }
}
