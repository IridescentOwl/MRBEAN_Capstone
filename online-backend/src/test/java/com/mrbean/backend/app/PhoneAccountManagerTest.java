package com.mrbean.backend.app;

import com.mrbean.backend.EngineFixtures;
import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.rescuer.GrantFlowTest;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.mrbean.client.AccountManager;
import org.mrbean.client.AppEngine;
import org.mrbean.client.ServerClient;
import org.mrbean.client.SessionStore;
import org.mrbean.engine.delivery.DeliveryAdapter;
import org.mrbean.engine.delivery.HttpDeliveryAdapter;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.RescuerVault;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mrbean.backend.EngineFixtures.observation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checkpoint 6: the PHONE's account manager (mesh_engine/client, the "offline backend" on the phone) against this
 * real server. The engine side is the engine's own pure-Java code (RescuerVault, Crypto, HttpDeliveryAdapter),
 * wired exactly as DebugSecurity/MeshApi wire it on Android.
 */
class PhoneAccountManagerTest extends IntegrationTestBase {

    /** What MeshApi does on a phone, built from the engine's host-testable classes. */
    final class PhoneEngine implements AppEngine {
        final Phone keys;
        final RescuerVault vault;
        String url;
        String token;

        PhoneEngine() throws Exception {
            keys = new Phone();
            vault = new RescuerVault(ISSUER.getPublic(), keys.device, new GrantFlowTest.MemoryStore(), new GrantFlowTest.MemoryProtector(), () -> 1000L);
        }

        public String identityJson() {
            return new JSONObject(keys.identity()).toString();
        }

        public void configureServer(String url, String token) {
            this.url = url;
            this.token = token;
        }

        public void importGrant(byte[] grant) throws EngineException {
            try {
                byte[] bundle = RescuerVault.isSealedGrant(grant)
                        ? Crypto.openSealed(keys.origin.getPrivate(), keys.origin.getPublic(), RescuerVault.grantContext(Crypto.fingerprint(keys.device.getPublic())), grant)
                        : grant;
                vault.importGrant(bundle);
            } catch (Exception refused) {
                throw new EngineException("UNAUTHORIZED_CREDENTIAL");
            }
        }

        public void removeRescuerAccess() {
            try {
                vault.clear();
            } catch (Exception ignored) {
                // MemoryStore cannot fail.
            }
        }

        /** The engine's automatic upload, using the server settings the account manager configured. */
        void upload(List<Envelope> records) throws Exception {
            HttpDeliveryAdapter adapter = new HttpDeliveryAdapter(url.replace("test.invalid:8080", "127.0.0.1:" + port), token, INGEST.getPublic(), u -> (HttpURLConnection) u.openConnection());
            assertThat(adapter.probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.SUCCESS);
            for (DeliveryAdapter.Item item : adapter.upload(records)) {
                assertThat(item.status).isEqualTo(DeliveryAdapter.ItemStatus.ACCEPTED);
            }
        }
    }

    static final class MemorySession implements SessionStore {
        final Map<String, String> values = new HashMap<>();

        public String get(String key) {
            return values.get(key);
        }

        public void put(String key, String value) {
            if (value == null) {
                values.remove(key);
            } else {
                values.put(key, value);
            }
        }
    }

    private AccountManager manager(PhoneEngine engine) {
        return new AccountManager(new ServerClient("http://127.0.0.1:" + port), engine, new MemorySession(), "Test Phone", "0.12.0-test");
    }

    @Test
    void survivorSignsUpOncePhoneUploadsAutomaticallyAndRecordsAreMatchedToTheAccount() throws Exception {
        PhoneEngine phone = new PhoneEngine();
        AccountManager app = manager(phone);
        JSONObject signup = new JSONObject()
                .put("fullName", "Ravi Kumar")
                .put("email", "ravi@example.com")
                .put("phoneNumber", "+91 99887 76655")
                .put("password", "correct-horse-battery")
                .put("medical", new JSONObject().put("conditions", "asthma"));
        JSONObject result = new JSONObject(app.register(signup.toString()));
        assertThat(result.getString("role")).isEqualTo("SURVIVOR");
        assertThat(result.getBoolean("serverConfigured")).isTrue();
        assertThat(result.getBoolean("offlineRescuerAccess")).isFalse();
        assertThat(phone.url).isEqualTo("http://test.invalid:8080/mrbean");
        assertThat(phone.token).isEqualTo("test-upload-token");

        // Disaster: the engine records and later uploads on its own (no login involved).
        EngineFixtures.Stream stream = new EngineFixtures.Stream(phone.keys.source, phone.keys.origin, RECIPIENT.getPublic());
        phone.upload(List.of(stream.routine(1, observation(5_000, 64, 13.05, 80.25)), stream.sos(2, observation(9_000, 63, 13.051, 80.251))));

        String rescuer = accountWithRole(Role.RESCUER, null);
        var survivors = body(getJson("/api/rescuer/survivors", rescuer)).get("data");
        assertThat(survivors).hasSize(1);
        assertThat(survivors.get(0).at("/person/fullName").asText()).isEqualTo("Ravi Kumar");
        assertThat(survivors.get(0).at("/person/medical/conditions").asText()).isEqualTo("asthma");
        assertThatThrownBy(() -> app.rescuer("sos")).isInstanceOf(AccountManager.AccountException.class)
                .extracting("code").isEqualTo("FORBIDDEN_ROLE");
    }

    @Test
    void promotedRescuerGetsOfflineAccessOnRefreshReadsTheServerAndLosesAccessWhenDemoted() throws Exception {
        PhoneEngine phone = new PhoneEngine();
        AccountManager app = manager(phone);
        app.register(new JSONObject().put("fullName", "Meera").put("email", "meera@example.com").put("phoneNumber", "+919123456789").put("password", "correct-horse-battery").toString());
        assertThat(phone.vault.provisioned()).isFalse();

        User user = users.findByEmail("meera@example.com").orElseThrow();
        user.setRole(Role.RESCUER);
        users.save(user);
        JSONObject refreshed = new JSONObject(app.refresh());
        assertThat(refreshed.getBoolean("offlineRescuerAccess")).isTrue();
        assertThat(phone.vault.provisioned()).isTrue();

        // Offline: a survivor record collected from the mesh opens on this phone.
        EngineFixtures.Stream survivor = new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
        Envelope sos = survivor.sos(1, observation(1_000, 15, 13.1, 80.3));
        RescuerVault.Challenge challenge = phone.vault.challenge(sos.id());
        assertThat(new String(phone.vault.read(sos, challenge, phone.vault.deviceProof(challenge)), StandardCharsets.UTF_8)).contains("13.1");

        // Online: the same SOS arrives through any gateway phone and the rescuer app reads the server.
        EngineFixtures.upload(port, INGEST.getPublic(), List.of(sos));
        JSONArray queue = new JSONArray(app.rescuer("sos"));
        assertThat(queue.length()).isEqualTo(1);
        assertThat(queue.getJSONObject(0).getInt("batteryPercent")).isEqualTo(15);
        assertThat(new JSONArray(app.rescuer("heatmap")).length()).isEqualTo(1);

        user.setRole(Role.SURVIVOR);
        users.save(user);
        assertThat(new JSONObject(app.refresh()).getBoolean("offlineRescuerAccess")).isFalse();
        assertThat(phone.vault.provisioned()).isFalse();
    }

    @Test
    void loginByPhoneNumberFromANewPhoneLinksTheNewPhoneToo() throws Exception {
        PhoneEngine first = new PhoneEngine();
        manager(first).register(new JSONObject().put("fullName", "Kiran").put("email", "kiran@example.com").put("phoneNumber", "+919000011111").put("password", "correct-horse-battery").toString());
        PhoneEngine second = new PhoneEngine();
        JSONObject login = new JSONObject(manager(second).login("+91 90000 11111", "correct-horse-battery"));
        assertThat(login.getBoolean("loggedIn")).isTrue();
        String id = users.findByEmail("kiran@example.com").orElseThrow().getId();
        assertThat(mongo.getCollection("devices").countDocuments(new org.bson.Document("userId", id))).isEqualTo(2);
        assertThatThrownBy(() -> manager(new PhoneEngine()).login("kiran@example.com", "wrong-password"))
                .isInstanceOf(AccountManager.AccountException.class).extracting("code").isEqualTo("INVALID_CREDENTIALS");
    }
}
