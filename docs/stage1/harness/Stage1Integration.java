import com.mongodb.client.*;
import com.sun.net.httpserver.HttpServer;
import org.bson.Document;
import org.json.*;
import org.mrbean.client.*;
import org.mrbean.engine.delivery.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.sampling.Observation;
import org.mrbean.engine.security.*;
import org.mrbean.engine.storage.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Stage 1 gate 1C: engine code (record store, delivery runner, HTTP adapter, account manager) against the real
 * packaged Spring Boot jar and an isolated mongod. Host JVM only: no phone, no radio.
 * Args: backendJar keysDir workDir. Env: MONGO_PORT. All data is synthetic; keys are throw-away.
 */
public final class Stage1Integration {
    static final int PORT = 8090, PROXY = 8091;
    static final String DB = "mrbean_stage1";
    static final String BASE = "http://127.0.0.1:" + PORT, ENGINE_URL = BASE + "/mrbean", PROXY_URL = "http://127.0.0.1:" + PROXY + "/mrbean";
    static final String UPLOAD_TOKEN = UUID.randomUUID().toString().replace("-", "");
    static final String JWT_SECRET = UUID.randomUUID().toString() + UUID.randomUUID();
    static final String ADMIN_PASSWORD = "T-" + UUID.randomUUID();
    static final String PASSWORD = "T-" + UUID.randomUUID();
    static int passed, failed;
    static Path jar, keys, work;
    static Process server;
    static PublicKey ingest, recipient, issuer;
    static volatile String fault = "none";
    static MongoDatabase mongo;

    static void check(String name, boolean ok, Object evidence) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + " | " + evidence);
    }
    static void note(String text) { System.out.println("NOTE " + text); }
    static void section(String text) { System.out.println("\n== " + text); }

    // ---- simulated phone: real engine store + signing keys ----
    static final class Phone implements DeliveryRunner.Store {
        final KeyPair signing, origin, device;
        final SourceStream stream;
        final Path file;
        RecordRepository repo;
        long clock = 1000;
        Phone(String name) throws Exception {
            signing = Crypto.rsa(); origin = Crypto.rsa(); device = Crypto.rsa();
            file = work.resolve(name + "-" + UUID.randomUUID() + ".sqlite");
            open();
            stream = repo.localSource("STAGE1-" + name, Crypto.fingerprint(signing.getPublic()));
        }
        void open() { repo = new RecordRepository(new JdbcDatabase(file), r -> SosEvent.validate(r, recipient)); }
        void restart() { repo.close(); open(); }
        byte[] observation(Integer battery, double lat) {
            long now = System.currentTimeMillis(); clock += 1000;
            Observation.Fix fix = new Observation.Fix(lat, 77.5946, 12f, now - 5000, clock - 500);
            return new Observation(now, clock, battery, false, fix, "CACHED").encode();
        }
        Envelope add(boolean sos, byte[] plain) {
            RecordRepository.Result result = repo.generate(stream, (s, n) -> {
                try {
                    return sos ? SosEvent.create(s, n, plain, signing, origin.getPublic(), recipient)
                            : Crypto.seal(s, n, Envelope.Kind.ROUTINE, plain, signing, origin.getPublic(), recipient);
                } catch (Exception e) { throw new IllegalStateException(e); }
            });
            if (!result.durable()) throw new IllegalStateException("NOT_STORED " + result.outcome);
            return repo.find(result.recordId);
        }
        Envelope routine(int battery) { return add(false, observation(battery, 12.9716)); }
        Envelope sos(int battery) { return add(true, observation(battery, 12.9716)); }
        public List<Envelope> pending(int limit) { return repo.pendingDelivery(limit); }
        public boolean receipt(Receipt r) { return repo.storeReceipt(r.recordId, r.contentHash, r.encode()); }
        public void attempt(String id, String outcome) { repo.deliveryAttempt(id, outcome); }
        String identity() {
            return new JSONObject(Map.of("sourceFingerprint", stream.fingerprint, "sourceLabel", stream.label,
                    "deviceFingerprint", Crypto.fingerprint(device.getPublic()), "devicePublicKey", hex(device.getPublic().getEncoded()),
                    "originFingerprint", Crypto.fingerprint(origin.getPublic()), "originPublicKey", hex(origin.getPublic().getEncoded()),
                    "recipientFingerprint", Crypto.fingerprint(recipient))).toString();
        }
    }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    static HttpDeliveryAdapter adapter(String url, String token) throws Exception {
        return new HttpDeliveryAdapter(url, token, ingest, u -> (HttpURLConnection) u.openConnection());
    }
    static DeliveryRunner.Result upload(Phone p, String url) throws Exception { return DeliveryRunner.upload(adapter(url, UPLOAD_TOKEN), p, () -> true); }
    static Document envelope(Envelope e) { return mongo.getCollection("envelopes").find(new Document("_id", e.id())).first(); }
    static long count(String c) { return mongo.getCollection(c).countDocuments(); }

    // ---- server process ----
    static void startServer() throws Exception {
        ProcessBuilder b = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-jar", jar.toString());
        Map<String, String> env = b.environment();
        env.put("MONGODB_URI", "mongodb://127.0.0.1:" + System.getenv("MONGO_PORT") + "/" + DB);
        env.put("PORT", String.valueOf(PORT)); env.put("BIND_ADDRESS", "127.0.0.1");
        env.put("JWT_SECRET", JWT_SECRET); env.put("MRBEAN_KEY_DIR", keys.toString());
        env.put("MRBEAN_UPLOAD_TOKEN", UPLOAD_TOKEN); env.put("MRBEAN_PUBLIC_URL", ENGINE_URL);
        env.put("MRBEAN_ADMIN_NAME", "Stage1 Admin"); env.put("MRBEAN_ADMIN_EMAIL", "admin@stage1.test");
        env.put("MRBEAN_ADMIN_PHONE", "+910000000001"); env.put("MRBEAN_ADMIN_PASSWORD", ADMIN_PASSWORD);
        b.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(work.resolve("server.log").toFile()));
        server = b.start();
        for (int i = 0; i < 240; i++) {
            if (!server.isAlive()) throw new IllegalStateException("server exited, see server.log");
            try { if (adapter(ENGINE_URL, UPLOAD_TOKEN).probe() == DeliveryAdapter.ProbeOutcome.SUCCESS) return; } catch (Exception ignored) { }
            Thread.sleep(500);
        }
        throw new IllegalStateException("server did not start");
    }
    static void stopServer() throws Exception { if (server != null) { server.destroy(); server.waitFor(20, TimeUnit.SECONDS); server = null; } }

    // ---- fault-injecting proxy ----
    static HttpServer proxy() throws IOException {
        HttpServer p = HttpServer.create(new InetSocketAddress("127.0.0.1", PROXY), 0);
        p.createContext("/", x -> {
            try {
                boolean records = x.getRequestURI().getPath().endsWith("/records");
                byte[] body = x.getRequestBody().readAllBytes();
                if (records && fault.equals("http500")) { x.sendResponseHeaders(500, -1); x.close(); return; }
                HttpURLConnection c = (HttpURLConnection) new URL(BASE + x.getRequestURI()).openConnection();
                String token = x.getRequestHeaders().getFirst("X-MRBEAN-Lab-Token");
                if (token != null) c.setRequestProperty("X-MRBEAN-Lab-Token", token);
                if (records) { c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/octet-stream"); c.getOutputStream().write(body); }
                int code = c.getResponseCode();
                byte[] answer = code < 400 ? c.getInputStream().readAllBytes() : new byte[0];
                if (records && fault.equals("drop")) { x.close(); return; }
                if (records && fault.equals("badReceipt")) answer[answer.length - 1] ^= 1;
                if (records && fault.equals("garbage")) answer = "<html>captive portal</html>".getBytes(StandardCharsets.UTF_8);
                x.sendResponseHeaders(code, answer.length == 0 ? -1 : answer.length);
                if (answer.length > 0) x.getResponseBody().write(answer);
                x.close();
            } catch (Exception e) { x.close(); }
        });
        p.start();
        return p;
    }

    // ---- REST helpers ----
    static ServerClient rest = new ServerClient(BASE);
    static ServerClient.Response get(String path, String token) throws IOException { return rest.get(path, token); }
    static JSONObject json(ServerClient.Response r) { return new JSONObject(r.body); }
    static final class Engine implements AppEngine {
        final Phone phone; String url = "", token = ""; byte[] grant; int removed;
        Engine(Phone p) { phone = p; }
        public String identityJson() { return phone.identity(); }
        public void configureServer(String u, String t) { url = u; token = t; }
        public void importGrant(byte[] g) { grant = g.clone(); }
        public void removeRescuerAccess() { removed++; }
    }
    static final class Session implements SessionStore {
        final Map<String, String> m = new HashMap<>();
        public String get(String k) { return m.get(k); }
        public void put(String k, String v) { if (v == null) m.remove(k); else m.put(k, v); }
    }

    public static void main(String[] args) throws Exception {
        jar = Paths.get(args[0]); keys = Paths.get(args[1]); work = Paths.get(args[2]); Files.createDirectories(work);
        ingest = Crypto.publicKey(Files.readAllBytes(keys.resolve("ingest-public.der")));
        recipient = Crypto.publicKey(Files.readAllBytes(keys.resolve("recipient-public.der")));
        issuer = Crypto.publicKey(Files.readAllBytes(keys.resolve("issuer-public.der")));
        MongoClient client = MongoClients.create("mongodb://127.0.0.1:" + System.getenv("MONGO_PORT"));
        mongo = client.getDatabase(DB);
        if (mongo.listCollectionNames().first() != null) throw new IllegalStateException("test database not empty; use a fresh dbpath");
        HttpServer proxy = proxy();
        try { startServer(); run(); }
        finally { stopServer(); proxy.stop(0); client.close(); }
        System.out.println("\nSUMMARY passed=" + passed + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    static void run() throws Exception {
        section("health proof and upload token");
        check("probe succeeds with signed health reply", adapter(ENGINE_URL, UPLOAD_TOKEN).probe() == DeliveryAdapter.ProbeOutcome.SUCCESS, "SUCCESS");
        DeliveryAdapter.ProbeOutcome wrong = adapter(ENGINE_URL, "wrongtoken").probe();
        check("wrong upload token refused", wrong == DeliveryAdapter.ProbeOutcome.AUTH_REJECTED, wrong);
        PublicKey real = ingest; ingest = Crypto.rsa().getPublic();
        DeliveryAdapter.ProbeOutcome fake = adapter(ENGINE_URL, UPLOAD_TOKEN).probe();
        ingest = real;
        check("server with unpinned ingest key refused", fake == DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE, fake);

        section("account registration, device link, provisioning");
        Phone a = new Phone("A");
        Engine engineA = new Engine(a); Session sessionA = new Session();
        AccountManager accounts = new AccountManager(rest, engineA, sessionA, "host-sim", "stage1");
        JSONObject registered = new JSONObject(accounts.register(new JSONObject(Map.of("fullName", "Test Survivor", "email", "a@stage1.test",
                "phoneNumber", "+910000000002", "password", PASSWORD, "role", "ADMIN")).toString()));
        check("register gives SURVIVOR even if client asks ADMIN", registered.getString("role").equals("SURVIVOR"), registered.getString("role"));
        check("login response provisions engine URL and token", engineA.url.equals(ENGINE_URL) && engineA.token.equals(UPLOAD_TOKEN), engineA.url);
        String survivorJwt = sessionA.m.get("mrbean.session.token");
        check("device document linked", count("devices") == 1, "devices=" + count("devices"));

        section("auth negatives");
        String forged = "{\"fullName\":\"X\",\"email\":\"x@stage1.test\",\"phoneNumber\":\"+910000000009\",\"password\":\"" + PASSWORD + "\",\"role\":\"ADMIN\"}";
        ServerClient.Response raw = rest.post("/api/auth/register?role=ADMIN", null, forged);
        check("raw register with role field/param stays SURVIVOR", raw.body.contains("\"SURVIVOR\"") && !raw.body.contains("\"ADMIN\""), "HTTP " + raw.status);
        check("short password refused", rest.post("/api/auth/register", null, forged.replace(PASSWORD, "short").replace("x@", "y@").replace("09", "08")).status == 400, "400");
        check("wrong password 401", rest.post("/api/auth/login", null, "{\"identifier\":\"a@stage1.test\",\"password\":\"nope-nope-nope\"}").status == 401, "401");
        for (String path : new String[]{"/api/rescuer/survivors", "/api/rescuer/survivors/" + a.stream.fingerprint, "/api/rescuer/sos", "/api/rescuer/heatmap", "/api/rescuer/stats"}) {
            int none = get(path, null).status, mine = get(path, survivorJwt).status;
            check("protected " + path.replace(a.stream.fingerprint, "{fp}"), none == 401 && mine == 403, "anon=" + none + " survivor=" + mine);
        }
        int grantStatus = rest.post("/api/rescuer/grant", survivorJwt, a.identity()).status;
        check("survivor cannot get a grant", grantStatus == 403, grantStatus);
        check("survivor cannot call admin", get("/api/admin/users", survivorJwt).status == 403, "403");
        String tampered = survivorJwt.substring(0, survivorJwt.length() - 4) + (survivorJwt.endsWith("AAAA") ? "BBBB" : "AAAA");
        check("tampered JWT refused", get("/api/auth/me", tampered).status == 401, "401");
        String[] part = survivorJwt.split("\\.");
        JSONObject claims = new JSONObject(new String(Base64.getUrlDecoder().decode(part[1]), StandardCharsets.UTF_8));
        long past = System.currentTimeMillis() / 1000 - 3600;
        claims.put("iat", past - 3600); claims.put("exp", past);
        String head = part[0] + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toString().getBytes(StandardCharsets.UTF_8));
        String alg = new JSONObject(new String(Base64.getUrlDecoder().decode(part[0]), StandardCharsets.UTF_8)).getString("alg").replace("HS", "HmacSHA");
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance(alg);
        mac.init(new javax.crypto.spec.SecretKeySpec(JWT_SECRET.getBytes(StandardCharsets.UTF_8), alg));
        String expired = head + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(head.getBytes(StandardCharsets.UTF_8)));
        int expiredStatus = get("/api/auth/me", expired).status;
        check("expired (correctly signed) JWT refused", expiredStatus == 401, expiredStatus);
        Engine other = new Engine(a);
        try {
            new AccountManager(rest, other, new Session(), "host-sim", "stage1").register(new JSONObject(Map.of("fullName", "Thief", "email", "t@stage1.test",
                    "phoneNumber", "+910000000003", "password", PASSWORD)).toString());
            check("linked device cannot be claimed by a second account", false, "accepted");
        } catch (AccountManager.AccountException e) { check("linked device cannot be claimed by a second account", e.status == 409, e.status + " " + e.code); }

        section("automatic upload: routine + SOS, after logout");
        accounts.logout(false);
        check("logout keeps engine upload configuration", engineA.url.equals(ENGINE_URL) && engineA.removed == 1, "removeRescuerAccess calls=" + engineA.removed + " (from survivor login)");
        Envelope r1 = a.routine(81), s1 = a.sos(80), r2 = a.routine(79);
        List<Envelope> order = a.pending(8);
        check("SOS is first in pending queue", order.get(0).id().equals(s1.id()), order.get(0).kind);
        DeliveryRunner.Result result = upload(a, ENGINE_URL);
        check("3 records uploaded with verified receipts, queue empty", result.accepted == 3 && result.newReceipts == 3 && a.repo.pendingDeliveryCount() == 0 && a.repo.receiptCount() == 3, result.summary());
        for (Envelope e : List.of(r1, s1, r2)) {
            Document d = envelope(e);
            check("mongo envelope " + e.kind + " seq=" + e.sequence, d != null && d.getString("contentHash").equals(e.contentHash()) && d.getString("sourceFingerprint").equals(a.stream.fingerprint)
                    && ((Number) d.get("sequence")).longValue() == e.sequence && d.getInteger("uploadCount") == 1 && "PROJECTED".equals(d.getString("projection"))
                    && d.get("receipt") != null && Arrays.equals(((org.bson.types.Binary) d.get("canonical")).getData(), e.canonicalBytes()),
                    d == null ? "missing" : "projection=" + d.getString("projection") + " uploadCount=" + d.getInteger("uploadCount"));
        }
        check("observations projected (incl. SOS observation)", count("observations") == 3, "observations=" + count("observations"));
        String collections = String.join(",", mongo.listCollectionNames().into(new ArrayList<>()));
        note("collections: " + collections);
        for (String c : mongo.listCollectionNames()) {
            List<String> idx = new ArrayList<>();
            for (Document i : mongo.getCollection(c).listIndexes()) idx.add(((Document) i.get("key")).toJson() + (Boolean.TRUE.equals(i.getBoolean("unique")) ? " unique" : ""));
            note("indexes " + c + " " + count(c) + " docs: " + idx);
        }

        section("rescuer APIs");
        String adminJwt = json(rest.post("/api/auth/login", null, new JSONObject(Map.of("identifier", "admin@stage1.test", "password", ADMIN_PASSWORD)).toString())).getJSONObject("data").getString("token");
        JSONArray list = json(get("/api/rescuer/survivors", adminJwt)).getJSONArray("data");
        check("survivors list has the survivor", list.length() == 1 && list.toString().contains(a.stream.fingerprint) && list.toString().contains("Test Survivor"), "n=" + list.length());
        note("survivor view: " + list);
        ServerClient.Response detail = get("/api/rescuer/survivors/" + a.stream.fingerprint, adminJwt);
        check("survivor detail", detail.status == 200, detail.status);
        check("unknown fingerprint 404", get("/api/rescuer/survivors/" + "0".repeat(64), adminJwt).status == 404, get("/api/rescuer/survivors/" + "0".repeat(64), adminJwt).status);
        JSONArray sosList = json(get("/api/rescuer/sos", adminJwt)).getJSONArray("data");
        check("sos list has one event", sosList.length() == 1, sosList);
        note("heatmap: " + get("/api/rescuer/heatmap", adminJwt).body);
        note("stats: " + get("/api/rescuer/stats", adminJwt).body);
        check("sosOnly filter", json(get("/api/rescuer/survivors?sosOnly=true", adminJwt)).getJSONArray("data").length() == 1, "1");

        section("duplicates, relay, ordering");
        List<DeliveryAdapter.Item> again = adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(r1, s1));
        check("repeat upload accepted with identical stored receipt", again.stream().allMatch(i -> i.status == DeliveryAdapter.ItemStatus.ACCEPTED && Arrays.equals(i.receipt.encode(), ((org.bson.types.Binary) envelope(i.recordId.equals(r1.id()) ? r1 : s1).get("receipt")).getData())), "2 items");
        check("no duplicate documents; uploadCount=2", count("envelopes") == 3 && envelope(r1).getInteger("uploadCount") == 2 && count("observations") == 3, "envelopes=" + count("envelopes"));
        check("SOS not duplicated", json(get("/api/rescuer/sos", adminJwt)).getJSONArray("data").length() == 1, "1");
        Phone b = new Phone("B"), relay = new Phone("RELAY");
        Envelope br = b.routine(50), bs = b.sos(49);
        relay.repo.insert(br); relay.repo.insert(bs);
        DeliveryRunner.Result relayed = upload(relay, ENGINE_URL);
        check("relay phone uploads another survivor's records", relayed.accepted == 2 && envelope(bs).getString("sourceFingerprint").equals(b.stream.fingerprint), relayed.summary());
        DeliveryRunner.Result origin = upload(b, ENGINE_URL);
        check("origin uploading later gets receipt, not a second copy", origin.accepted == 2 && count("envelopes") == 5 && envelope(bs).getInteger("uploadCount") == 2, origin.summary());
        Phone c = new Phone("C");
        Envelope older = c.routine(90), newer = c.routine(20);
        adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(newer));
        adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(older));
        Document state = mongo.getCollection("survivor_states").find(new Document("_id", c.stream.fingerprint)).first();
        if (state == null) for (String n : mongo.listCollectionNames()) if (n.toLowerCase().contains("survivor")) state = mongo.getCollection(n).find(new Document("_id", c.stream.fingerprint)).first();
        check("late-arriving older sequence does not replace newer state", state != null && state.getInteger("batteryPercent") == 20, state == null ? "no state" : "battery=" + state.get("batteryPercent"));
        Phone u = new Phone("NOFIX");
        Envelope noFix = u.add(false, new Observation(System.currentTimeMillis(), 5000, null, false, null, "PERMISSION_DENIED").encode());
        adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(noFix));
        String noFixView = get("/api/rescuer/survivors/" + u.stream.fingerprint, adminJwt).body;
        note("missing-data view: " + noFixView);
        check("missing battery/location is not reported as zero", !noFixView.contains("\"batteryPercent\":0") && !noFixView.contains("\"latitude\":0"), "no zero substitution");

        section("probe: claiming a stranger's source fingerprint");
        Phone attacker = new Phone("ATTACKER");
        JSONObject claim = new JSONObject(attacker.identity()).put("sourceFingerprint", b.stream.fingerprint).put("platform", "ANDROID");
        JSONObject thief = new JSONObject(Map.of("fullName", "Impostor", "email", "imp@stage1.test", "phoneNumber", "+910000000004", "password", PASSWORD)).put("device", claim);
        ServerClient.Response claimed = rest.post("/api/auth/register", null, thief.toString());
        String victimView = get("/api/rescuer/survivors/" + b.stream.fingerprint, adminJwt).body;
        note("account with no proof of the signing key claims an unlinked source: HTTP " + claimed.status + ", victim records now shown as Impostor=" + victimView.contains("Impostor"));
        ServerClient.Response owner = rest.post("/api/auth/register", null, new JSONObject(Map.of("fullName", "Real Owner", "email", "own@stage1.test", "phoneNumber", "+910000000005", "password", PASSWORD))
                .put("device", new JSONObject(b.identity()).put("platform", "ANDROID")).toString());
        note("real owner linking afterwards: HTTP " + owner.status);

        section("invalid envelopes and conflicts");
        Phone d = new Phone("D");
        Envelope good = d.routine(60);
        byte[] sig = good.signature(); sig[0] ^= 1;
        Envelope badSig = new Envelope(good.source, good.sequence, good.kind, good.profile, good.recipientId, good.payload(), good.publicKey(), sig);
        DeliveryAdapter.Item bad = adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(badSig)).get(0);
        check("bad signature rejected and not stored", bad.status == DeliveryAdapter.ItemStatus.REJECTED && envelope(good) == null, bad.reason);
        SourceStream spoof = new SourceStream(good.source.label, a.stream.fingerprint, good.source.generation);
        Envelope spoofed = new Envelope(spoof, 99, good.kind, good.profile, good.recipientId, good.payload(), good.publicKey(), good.signature());
        DeliveryAdapter.Item sp = adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(spoofed)).get(0);
        check("spoofed source fingerprint rejected", sp.status == DeliveryAdapter.ItemStatus.REJECTED && envelope(spoofed) == null, sp.reason);
        Envelope reseq = new Envelope(good.source, good.sequence + 7, good.kind, good.profile, good.recipientId, good.payload(), good.publicKey(), good.signature());
        DeliveryAdapter.Item rs = adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(reseq)).get(0);
        check("altered sequence rejected", rs.status == DeliveryAdapter.ItemStatus.REJECTED && envelope(reseq) == null, rs.reason);
        adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(good));
        Envelope twin = Crypto.seal(good.source, good.sequence, good.kind, d.observation(1, 1.0), d.signing, d.origin.getPublic(), recipient);
        DeliveryAdapter.Item conflict = adapter(ENGINE_URL, UPLOAD_TOKEN).upload(List.of(twin)).get(0);
        check("same id, different content = CONFLICT, first copy kept", conflict.status == DeliveryAdapter.ItemStatus.REJECTED && envelope(good).getString("contentHash").equals(good.contentHash()), conflict.reason + " conflicts=" + envelope(good).getInteger("conflicts"));
        Phone j = new Phone("JUNK");
        Envelope junk = j.add(false, "not json at all".getBytes(StandardCharsets.UTF_8));
        DeliveryRunner.Result junkResult = upload(j, ENGINE_URL);
        check("undecodable plaintext: stored and receipted, projection marked FAILED", junkResult.accepted == 1 && "FAILED".equals(envelope(junk).getString("projection")), envelope(junk).getString("projection"));

        section("failure and recovery");
        Phone f = new Phone("F");
        Envelope fr = f.routine(70), fs = f.sos(69);
        stopServer();
        DeliveryAdapter.ProbeOutcome down = adapter(ENGINE_URL, UPLOAD_TOKEN).probe();
        DeliveryRunner.Result offline = upload(f, ENGINE_URL);
        check("backend down: probe fails, records stay pending", down != DeliveryAdapter.ProbeOutcome.SUCCESS && f.repo.pendingDeliveryCount() == 2 && offline.accepted == 0, down + " " + offline.summary());
        f.restart();
        check("pending records survive engine store reopen", f.repo.pendingDeliveryCount() == 2 && f.repo.pendingDelivery(8).get(0).id().equals(fs.id()), "pending=2, SOS first");
        Envelope later = f.routine(68);
        startServer();
        check("server data survives restart", count("envelopes") >= 9 && envelope(r1) != null, "envelopes=" + count("envelopes"));
        check("accounts survive restart (JWT still valid)", get("/api/rescuer/survivors", adminJwt).status == 200, "200");
        fault = "http500";
        DeliveryRunner.Result e500 = upload(f, PROXY_URL);
        check("HTTP 500: ambiguous, nothing lost", e500.accepted == 0 && e500.ambiguous == 3 && f.repo.pendingDeliveryCount() == 3, e500.summary());
        fault = "garbage";
        DeliveryRunner.Result garbage = upload(f, PROXY_URL);
        check("garbage 200 body: not treated as success", garbage.accepted == 0 && f.repo.pendingDeliveryCount() == 3, garbage.summary());
        fault = "drop";
        DeliveryRunner.Result dropped = upload(f, PROXY_URL);
        check("connection lost after server stored: still pending on phone", dropped.accepted == 0 && f.repo.pendingDeliveryCount() == 3 && envelope(fs) != null, dropped.summary());
        byte[] firstReceipt = ((org.bson.types.Binary) envelope(fs).get("receipt")).getData();
        fault = "badReceipt";
        DeliveryRunner.Result badReceipt = upload(f, PROXY_URL);
        check("tampered receipt not accepted (the other items are)", f.repo.pendingDeliveryCount() == 1 && badReceipt.ambiguous == 1, badReceipt.summary());
        fault = "none";
        DeliveryRunner.Result recovered = upload(f, PROXY_URL);
        check("recovery drains queue without duplicates", f.repo.pendingDeliveryCount() == 0 && mongo.getCollection("envelopes").countDocuments(new Document("sourceFingerprint", f.stream.fingerprint)) == 3, recovered.summary());
        check("retried record keeps its original receipt", Arrays.equals(firstReceipt, ((org.bson.types.Binary) envelope(fs).get("receipt")).getData()), "uploadCount=" + envelope(fs).getInteger("uploadCount"));
        int uploads = envelope(fr).getInteger("uploadCount");
        DeliveryRunner.Result idle = upload(f, ENGINE_URL);
        check("receipted records are not sent again", idle.batches == 0 && envelope(fr).getInteger("uploadCount") == uploads, idle.summary());
        f.routine(60);
        check("device reconnecting later uploads only the new record", upload(f, ENGINE_URL).accepted == 1, "1");

        section("probe: queue blocked by permanently rejected records");
        Phone q = new Phone("Q");
        List<Envelope> stuck = new ArrayList<>();
        for (int i = 0; i < 8; i++) stuck.add(q.sos(40));
        List<Envelope> twins = new ArrayList<>();
        for (Envelope e : stuck) twins.add(SosEvent.create(e.source, e.sequence, q.observation(1, 1.0), q.signing, q.origin.getPublic(), recipient));
        adapter(ENGINE_URL, UPLOAD_TOKEN).upload(twins);
        Envelope waiting = q.routine(39);
        DeliveryRunner.Result last = null;
        for (int cycle = 0; cycle < 3; cycle++) last = upload(q, ENGINE_URL);
        note("8 conflicting SOS ahead of 1 routine record, 3 cycles: uploaded routine=" + (envelope(waiting) != null) + " | " + last.summary());

        section("grant");
        JSONArray users = json(get("/api/admin/users", adminJwt)).getJSONArray("data");
        String id = null;
        for (int i = 0; i < users.length(); i++) if (users.getJSONObject(i).getString("email").equals("a@stage1.test")) id = users.getJSONObject(i).getString("id");
        rest.put("/api/admin/users/" + id + "/role", adminJwt, "{\"role\":\"RESCUER\"}");
        JSONObject promoted = new JSONObject(accounts.login("a@stage1.test", PASSWORD));
        check("promoted rescuer receives sealed grant", promoted.getBoolean("offlineRescuerAccess") && engineA.grant != null && engineA.grant.length > 100, "bytes=" + (engineA.grant == null ? 0 : engineA.grant.length));
        check("rescuer reads server views", get("/api/rescuer/stats", sessionA.m.get("mrbean.session.token")).status == 200, "200");

        section("log privacy");
        String log = new String(Files.readAllBytes(work.resolve("server.log")), StandardCharsets.UTF_8);
        check("no secrets or survivor data in server log", !log.contains(PASSWORD) && !log.contains(ADMIN_PASSWORD) && !log.contains(JWT_SECRET) && !log.contains(UPLOAD_TOKEN)
                && !log.contains("12.9716") && !log.contains("a@stage1.test") && !log.contains(survivorJwt), "searched passwords, JWT, secrets, token, latitude, email");
        check("canonical envelope holds no plaintext", !new String(((org.bson.types.Binary) envelope(r1).get("canonical")).getData(), StandardCharsets.ISO_8859_1).contains("batteryPercent"), "ciphertext only");
    }
}
