package com.mrbean.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mrbean.backend.auth.entity.AccountStatus;
import com.mrbean.backend.auth.entity.Role;
import com.mrbean.backend.auth.entity.User;
import com.mrbean.backend.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.mrbean.engine.security.Crypto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * One Spring context + embedded MongoDB for every test class. The engine key pairs are generated once per run
 * into a temp folder (same file names as tools/LabAuthorityTool.java), so tests also prove the server works
 * with keys it has never seen before. Every collection is emptied (indexes kept) before each test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {

    protected static final KeyPair ISSUER;
    protected static final KeyPair RECIPIENT;
    protected static final KeyPair INGEST;
    protected static final Path KEY_DIR;

    static {
        try {
            ISSUER = Crypto.rsa();
            RECIPIENT = Crypto.rsa();
            INGEST = Crypto.rsa();
            KEY_DIR = Files.createTempDirectory("mrbean-test-keys");
            write("issuer", ISSUER);
            write("recipient", RECIPIENT);
            write("ingest", INGEST);
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static void write(String name, KeyPair pair) throws Exception {
        Files.write(KEY_DIR.resolve(name + "-private.der"), pair.getPrivate().getEncoded());
        Files.write(KEY_DIR.resolve(name + "-public.der"), pair.getPublic().getEncoded());
    }

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        registry.add("mrbean.keys-dir", KEY_DIR::toString);
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    @Autowired
    protected MongoTemplate mongo;

    @Autowired
    protected UserRepository users;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @LocalServerPort
    protected int port;

    @BeforeEach
    void emptyDatabase() {
        for (String collection : mongo.getCollectionNames()) {
            mongo.remove(new Query(), collection);
        }
    }

    /** A phone's engine keys, as the engine would hold them in its keystore. */
    protected static final class Phone {
        public final KeyPair source;
        public final KeyPair device;
        public final KeyPair origin;

        public Phone() throws Exception {
            source = Crypto.rsa();
            device = Crypto.rsa();
            origin = Crypto.rsa();
        }

        public String sourceFingerprint() {
            return Crypto.fingerprint(source.getPublic());
        }

        /** Same shape as MeshApi.identity() plus device details. */
        public Map<String, Object> identity() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("sourceFingerprint", sourceFingerprint());
            map.put("sourceLabel", "label-" + sourceFingerprint().substring(0, 8));
            map.put("deviceFingerprint", Crypto.fingerprint(device.getPublic()));
            map.put("devicePublicKey", HexFormat.of().formatHex(device.getPublic().getEncoded()));
            map.put("originFingerprint", Crypto.fingerprint(origin.getPublic()));
            map.put("originPublicKey", HexFormat.of().formatHex(origin.getPublic().getEncoded()));
            map.put("recipientFingerprint", Crypto.fingerprint(RECIPIENT.getPublic()));
            map.put("deviceModel", "Test Phone");
            map.put("platform", "ANDROID");
            map.put("appVersion", "0.12.0-test");
            return map;
        }
    }

    protected Map<String, Object> registration(String name, String email, String phone) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fullName", name);
        body.put("email", email);
        body.put("phoneNumber", phone);
        body.put("password", "correct-horse-battery");
        return body;
    }

    protected MvcResult postJson(String path, Object body, String token) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request).andReturn();
    }

    protected MvcResult getJson(String path, String token) throws Exception {
        var request = get(path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request).andReturn();
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    /** Registers a survivor and returns the login token. */
    protected String registerSurvivor(String email, String phone, Phone phoneKeys) throws Exception {
        Map<String, Object> body = registration("Survivor " + email, email, phone);
        if (phoneKeys != null) {
            body.put("device", phoneKeys.identity());
        }
        MvcResult result = postJson("/api/auth/register", body, null);
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("register failed: " + result.getResponse().getContentAsString());
        }
        return body(result).at("/data/token").asText();
    }

    /** Creates an account with the given role directly (as an admin would) and logs it in. */
    protected String accountWithRole(Role role, Phone phoneKeys) throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        users.save(User.builder()
                .fullName(role + " " + unique)
                .email(unique + "@" + role.name().toLowerCase() + ".test")
                .phoneNumber("+91" + (long) (Math.random() * 1_000_000_0000L))
                .password(passwordEncoder.encode("correct-horse-battery"))
                .role(role)
                .accountStatus(AccountStatus.ACTIVE)
                .build());
        Map<String, Object> login = new LinkedHashMap<>();
        login.put("identifier", unique + "@" + role.name().toLowerCase() + ".test");
        login.put("password", "correct-horse-battery");
        if (phoneKeys != null) {
            login.put("device", phoneKeys.identity());
        }
        MvcResult result = postJson("/api/auth/login", login, null);
        if (result.getResponse().getStatus() != 200) {
            throw new AssertionError("login failed: " + result.getResponse().getContentAsString());
        }
        return body(result).at("/data/token").asText();
    }
}
