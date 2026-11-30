package com.mrbean.backend.e2e;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.mrbean.engine.delivery.DeliveryRunner;
import org.mrbean.engine.delivery.HttpDeliveryAdapter;
import org.mrbean.engine.delivery.Receipt;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.records.SourceStream;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.RescuerQuery;
import org.mrbean.engine.security.RescuerVault;
import org.mrbean.engine.security.SosEvent;
import org.mrbean.engine.storage.RecordRepository;
import org.mrbean.engine.sync.ChecklistSync;

import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static com.mrbean.backend.EngineFixtures.observation;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The paper's goal, end to end, with the ENGINE's own storage, sync, delivery, receipt, vault and query code
 * plus the phone's AccountManager, against this real server:
 *   survivor A (SOS) -> mesh -> B -> mesh -> gateway G -> internet -> server -> rescuer reads online;
 *   rescuer phone R meets B offline -> decrypts A's SOS -> later uploads the same copies -> server still shows one SOS.
 * Each simulated phone is wired as NativeEngineService/DebugSecurity wire a real one: RecordRepository on SQLite
 * with the SosEvent validator, ChecklistSync over it, DeliveryRunner + HttpDeliveryAdapter, RescuerVault.
 */
class MeshToRescuerEndToEndTest extends IntegrationTestBase {

    /** One simulated phone. */
    final class SimPhone implements AppEngine {
        final String name;
        final KeyPair signer = Crypto.rsa();
        final KeyPair origin = Crypto.rsa();
        final KeyPair device = Crypto.rsa();
        final RecordRepository repo = new RecordRepository(new SqliteMemory(), r -> SosEvent.validate(r, RECIPIENT.getPublic()));
        final SourceStream stream;
        final ChecklistSync sync;
        final RescuerVault vault = new RescuerVault(ISSUER.getPublic(), device, new GrantFlowTest.MemoryStore(), new GrantFlowTest.MemoryProtector(), () -> clock);
        final Map<String, String> session = new HashMap<>();
        final AccountManager account;
        String uploadUrl;
        String uploadToken;

        SimPhone(String name) throws Exception {
            this.name = name;
            stream = repo.localSource("MRBEAN-SURVIVOR-V1-" + name, Crypto.fingerprint(signer.getPublic()));
            sync = new ChecklistSync(stream.fingerprint, new ChecklistSync.Store() {
                public List<Envelope> records() {
                    return repo.records();
                }

                public Envelope find(String id) {
                    return repo.find(id);
                }

                public RecordRepository.Result insert(Envelope record) {
                    return repo.insert(record);
                }
            });
            SessionStore store = new SessionStore() {
                public String get(String key) {
                    return session.get(key);
                }

                public void put(String key, String value) {
                    if (value == null) {
                        session.remove(key);
                    } else {
                        session.put(key, value);
                    }
                }
            };
            account = new AccountManager(new ServerClient("http://127.0.0.1:" + port), this, store, "Sim " + name, "e2e");
        }

        // ---- AppEngine (what MeshApi does on a phone) ----
        public String identityJson() throws EngineException {
            try {
                return new JSONObject()
                    .put("sourceFingerprint", stream.fingerprint)
                    .put("sourceLabel", stream.label)
                    .put("deviceFingerprint", Crypto.fingerprint(device.getPublic()))
                    .put("devicePublicKey", HexFormat.of().formatHex(device.getPublic().getEncoded()))
                    .put("originFingerprint", Crypto.fingerprint(origin.getPublic()))
                    .put("originPublicKey", HexFormat.of().formatHex(origin.getPublic().getEncoded()))
                    .put("recipientFingerprint", Crypto.fingerprint(RECIPIENT.getPublic()))
                    .toString();
            } catch (org.json.JSONException impossible) {
                throw new EngineException("ENGINE_IDENTITY_INVALID");
            }
        }

        public void configureServer(String url, String token) {
            uploadUrl = url.replace("test.invalid:8080", "127.0.0.1:" + port);
            uploadToken = token;
        }

        public void importGrant(byte[] grant) throws EngineException {
            try {
                vault.importGrant(Crypto.openSealed(origin.getPrivate(), origin.getPublic(), RescuerVault.grantContext(Crypto.fingerprint(device.getPublic())), grant));
            } catch (Exception refused) {
                throw new EngineException("UNAUTHORIZED_CREDENTIAL");
            }
        }

        public void removeRescuerAccess() {
            try {
                vault.clear();
            } catch (Exception ignored) {
                // Memory store.
            }
        }

        // ---- What the engine records (DebugSecurity.observe / createSos) ----
        void observe(long created, int battery, Double lat, Double lon) {
            assertThat(repo.generate(stream, (s, n) -> seal(s, n, observation(created, battery, lat, lon))).durable()).isTrue();
        }

        /** An SOS = the observation at that moment (no text, no open/close). */
        Envelope sos(long created, double lat, double lon) {
            byte[] text = observation(created, 30, lat, lon).getBytes(StandardCharsets.UTF_8);
            RecordRepository.Result result = repo.generate(stream, (s, n) -> {
                try {
                    return SosEvent.create(s, n, text, signer, origin.getPublic(), RECIPIENT.getPublic());
                } catch (Exception failure) {
                    throw new IllegalArgumentException(failure);
                }
            });
            assertThat(result.durable()).isTrue();
            return repo.find(result.recordId);
        }

        private Envelope seal(SourceStream s, long n, String json) {
            try {
                return Crypto.seal(s, n, Envelope.Kind.ROUTINE, json.getBytes(StandardCharsets.UTF_8), signer, origin.getPublic(), RECIPIENT.getPublic());
            } catch (Exception failure) {
                throw new IllegalArgumentException(failure);
            }
        }

        /** The engine's automatic upload once the gateway's health probe succeeds (AndroidDelivery.tick). */
        DeliveryRunner.Result goOnline() {
            HttpDeliveryAdapter adapter;
            try {
                adapter = new HttpDeliveryAdapter(uploadUrl, uploadToken, INGEST.getPublic(), url -> (HttpURLConnection) url.openConnection());
            } catch (Exception invalid) {
                throw new AssertionError(invalid);
            }
            assertThat(adapter.probe()).isEqualTo(DeliveryAdapter.ProbeOutcome.SUCCESS);
            return DeliveryRunner.upload(adapter, new DeliveryRunner.Store() {
                public List<Envelope> pending(int limit) {
                    return repo.pendingDelivery(limit);
                }

                public boolean receipt(Receipt receipt) {
                    return repo.storeReceipt(receipt.recordId, receipt.contentHash, receipt.encode());
                }

                public void attempt(String id, String outcome) {
                    repo.deliveryAttempt(id, outcome);
                }
            }, () -> true);
        }
    }

    long clock = 1_000;

    /** One BLE/Wi-Fi Direct encounter: one ChecklistSync session, message by message, both stores converge. */
    void meet(SimPhone a, SimPhone b) {
        ArrayDeque<Object[]> wire = new ArrayDeque<>();
        for (ChecklistSync.Outbound out : a.sync.start(b.stream.fingerprint, clock)) {
            wire.add(new Object[]{a, b, out.bytes});
        }
        int steps = 0;
        while (!wire.isEmpty()) {
            assertThat(++steps).isLessThan(20_000);
            Object[] message = wire.remove();
            SimPhone from = (SimPhone) message[0];
            SimPhone to = (SimPhone) message[1];
            for (ChecklistSync.Outbound out : to.sync.receive(from.stream.fingerprint, (byte[]) message[2], clock)) {
                wire.add(new Object[]{to, from, out.bytes});
            }
        }
        a.sync.disconnected(b.stream.fingerprint, clock);
        b.sync.disconnected(a.stream.fingerprint, clock);
        clock += 200_000;
    }

    /** Receipts travelling through the mesh (body 43): verified with the pinned ingest key, then stored. */
    static void shareReceipts(SimPhone from, SimPhone to) throws Exception {
        for (byte[] bytes : from.repo.receipts(0, 4096)) {
            Receipt receipt = Receipt.decode(bytes);
            if (receipt.verify(INGEST.getPublic())) {
                to.repo.storeReceipt(receipt.recordId, receipt.contentHash, bytes);
            }
        }
    }

    private static JSONObject signup(String name, String email, String phone) throws Exception {
        return new JSONObject().put("fullName", name).put("email", email).put("phoneNumber", phone).put("password", "correct-horse-battery")
                .put("medical", new JSONObject().put("conditions", name.equals("Ravi") ? "diabetic, needs insulin" : "none"));
    }

    @Test
    void survivorDataReachesTheRescuerThroughTheMeshAndTheServerAndRelayedCopiesCountOnce() throws Exception {
        // Before the disaster (online, once): everyone signs up from their own phone; one account is a rescuer.
        SimPhone ravi = new SimPhone("A");
        SimPhone asha = new SimPhone("B");
        SimPhone gateway = new SimPhone("G");
        SimPhone rescuer = new SimPhone("R");
        ravi.account.register(signup("Ravi", "ravi@example.com", "+919810000001").toString());
        asha.account.register(signup("Asha", "asha@example.com", "+919810000002").toString());
        gateway.account.register(signup("Gita", "gita@example.com", "+919810000003").toString());
        rescuer.account.register(signup("Officer Rao", "rao@ndrf.example", "+919810000004").toString());
        User officer = users.findByEmail("rao@ndrf.example").orElseThrow();
        officer.setRole(Role.RESCUER);
        users.save(officer);
        assertThat(new JSONObject(rescuer.account.refresh()).getBoolean("offlineRescuerAccess")).isTrue();
        assertThat(ravi.uploadUrl).isNotNull();

        // Disaster: no network. Ravi records his status and sends an SOS; the others record theirs.
        ravi.observe(10_000, 55, 13.0400, 80.2300);
        Envelope sos = ravi.sos(70_000, 13.0401, 80.2301);
        asha.observe(10_000, 80, 13.0410, 80.2310);
        gateway.observe(10_000, 90, 13.0500, 80.2400);

        // Diffusion: Ravi meets Asha, later Asha meets Gita. Gita never met Ravi but now carries his SOS.
        meet(ravi, asha);
        meet(asha, gateway);
        assertThat(gateway.repo.find(sos.id())).isNotNull();
        assertThat(gateway.repo.count()).isEqualTo(4);

        // Gita reaches a working network: everything she holds is uploaded automatically and receipted.
        DeliveryRunner.Result upload = gateway.goOnline();
        assertThat(upload.accepted).isEqualTo(4);
        assertThat(gateway.repo.pendingDeliveryCount()).isZero();
        // Receipts spread back through the mesh so other phones stop re-uploading the same records.
        shareReceipts(gateway, asha);
        assertThat(asha.repo.pendingDeliveryCount()).isZero();
        assertThat(asha.repo.count()).isEqualTo(4);

        // Online rescuer view: Ravi's SOS, with his name and medical note, though his own phone never got online.
        JSONArray queue = new JSONArray(rescuer.account.rescuer("sos"));
        assertThat(queue.length()).isEqualTo(1);
        assertThat(queue.getJSONObject(0).getDouble("latitude")).isEqualTo(13.0401);
        assertThat(queue.getJSONObject(0).has("help")).isFalse();
        assertThat(queue.getJSONObject(0).getJSONObject("person").getString("fullName")).isEqualTo("Ravi");
        assertThat(queue.getJSONObject(0).getJSONObject("person").getJSONObject("medical").getString("conditions")).contains("insulin");
        JSONArray survivors = new JSONArray(rescuer.account.rescuer("survivors"));
        assertThat(survivors.length()).isEqualTo(3);
        assertThat(new JSONArray(rescuer.account.rescuer("heatmap")).length()).isEqualTo(3);

        // Offline rescuer path: the rescuer meets Asha only, and decrypts Ravi's SOS on the phone.
        meet(rescuer, asha);
        RescuerQuery query = new RescuerQuery();
        query.begin(rescuer.repo, rescuer.vault, clock);
        RescuerQuery.Page page = query.nextItems(rescuer.repo, rescuer.vault, clock);
        assertThat(page.items.get(0).sos).isTrue();
        assertThat(page.items.get(0).plaintext).contains("13.0401");
        int collected = page.total;
        assertThat(collected).isEqualTo(4);

        // The rescuer later gets online and uploads the same copies again: the server still shows ONE SOS,
        // delivered twice (gateway + rescuer), with the same receipts.
        DeliveryRunner.Result rescuerUpload = rescuer.goOnline();
        assertThat(rescuerUpload.rejected).isZero();
        assertThat(rescuerUpload.accepted).isEqualTo(4);
        JSONArray after = new JSONArray(rescuer.account.rescuer("sos"));
        assertThat(after.length()).isEqualTo(1);
        assertThat(after.getJSONObject(0).getInt("uploads")).isEqualTo(2);
        assertThat(new JSONArray(rescuer.account.rescuer("survivors")).length()).isEqualTo(3);

        // Survivors never read the server.
        JsonNode denied = body(getJson("/api/rescuer/sos", ravi.session.get("mrbean.session.token")));
        assertThat(denied.get("code").asText()).isEqualTo("FORBIDDEN_ROLE");
    }
}
