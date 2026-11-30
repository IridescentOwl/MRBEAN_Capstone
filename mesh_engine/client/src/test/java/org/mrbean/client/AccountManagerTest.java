package org.mrbean.client;

import org.json.JSONObject;
import org.junit.Test;
import java.io.IOException;
import java.util.*;
import static org.junit.Assert.*;

/** Host tests with a scripted server and a fake engine. The real-server version lives in the backend test suite. */
public class AccountManagerTest {
    static final class FakeEngine implements AppEngine {
        String url,token; byte[] grant; boolean removed; String identity="{\"sourceFingerprint\":\""+repeat('a')+"\",\"deviceFingerprint\":\""+repeat('b')+"\",\"recipientFingerprint\":\""+repeat('c')+"\"}";
        public String identityJson() { return identity; }
        public void configureServer(String url,String token) { this.url=url; this.token=token; }
        public void importGrant(byte[] grant) throws EngineException { if(grant.length==0) throw new EngineException("UNAUTHORIZED_CREDENTIAL"); this.grant=grant.clone(); removed=false; }
        public void removeRescuerAccess() { removed=true; grant=null; }
    }
    static final class MemorySession implements SessionStore {
        final Map<String,String> values=new HashMap<>();
        public String get(String key) { return values.get(key); }
        public void put(String key,String value) { if(value==null) values.remove(key); else values.put(key,value); }
    }
    static final class Script implements ServerClient.Transport {
        final Map<String,ServerClient.Response> answers=new HashMap<>(); final List<String> calls=new ArrayList<>(); final List<String> bodies=new ArrayList<>(); boolean offline;
        void on(String key,int status,String body) { answers.put(key,new ServerClient.Response(status,body)); }
        public ServerClient.Response send(String method,String url,String bearer,String json) throws IOException {
            if(offline) throw new java.net.ConnectException("refused");
            String key=method+" "+url.substring(url.indexOf("/api")); calls.add(key+(bearer==null?"":" auth")); bodies.add(json);
            ServerClient.Response answer=answers.get(key); if(answer==null) throw new AssertionError("unexpected "+key); return answer;
        }
    }
    static String repeat(char c) { char[] a=new char[64]; Arrays.fill(a,c); return new String(a); }
    static String auth(String role) { return auth(role,repeat('c')); }
    static String auth(String role,String recipient) { return "{\"success\":true,\"data\":{\"token\":\"jwt-1\",\"expiresAt\":\"2026-11-23T00:00:00Z\",\"user\":{\"id\":\"u1\",\"fullName\":\"Asha\",\"role\":\""+role+"\"},\"engine\":{\"serverUrl\":\"http://10.0.0.2:8080/mrbean\",\"uploadToken\":\"tok\",\"recipientFingerprint\":\""+recipient+"\"}}}"; }
    Script server=new Script(); FakeEngine engine=new FakeEngine(); MemorySession session=new MemorySession();
    AccountManager manager=new AccountManager(new ServerClient("http://10.0.0.2:8080",server),engine,session,"Pixel 7","0.12.0");

    @Test public void survivorLoginConfiguresAutomaticUploadAndGetsNoGrant() throws Exception {
        server.on("POST /api/auth/login",200,auth("SURVIVOR"));
        JSONObject result=new JSONObject(manager.login("asha@example.com","secret-123"));
        assertEquals("SURVIVOR",result.getString("role")); assertTrue(result.getBoolean("serverConfigured")); assertFalse(result.getBoolean("offlineRescuerAccess"));
        assertEquals("http://10.0.0.2:8080/mrbean",engine.url); assertEquals("tok",engine.token); assertNull(engine.grant); assertTrue(engine.removed);
        JSONObject sent=new JSONObject(server.bodies.get(0)); assertEquals(repeat('a'),sent.getJSONObject("device").getString("sourceFingerprint")); assertEquals("ANDROID",sent.getJSONObject("device").getString("platform"));
        assertEquals(Collections.singletonList("POST /api/auth/login"),server.calls);
        assertTrue(new JSONObject(manager.sessionJson()).getBoolean("loggedIn"));
    }
    @Test public void rescuerLoginDownloadsAndImportsTheSealedGrant() throws Exception {
        server.on("POST /api/auth/login",200,auth("RESCUER"));
        server.on("POST /api/rescuer/grant",200,"{\"success\":true,\"data\":{\"grantId\":\"g\",\"grant\":\"AAECAwQ=\"}}");
        JSONObject result=new JSONObject(manager.login("+91 98765 43210","secret-123"));
        assertTrue(result.getBoolean("offlineRescuerAccess")); assertArrayEquals(new byte[]{0,1,2,3,4},engine.grant);
        assertEquals("POST /api/rescuer/grant auth",server.calls.get(1));
    }
    @Test public void refreshAfterDemotionRemovesOfflineAccess() throws Exception {
        server.on("POST /api/auth/login",200,auth("RESCUER")); server.on("POST /api/rescuer/grant",200,"{\"success\":true,\"data\":{\"grant\":\"AQID\"}}");
        manager.login("a@b.c","secret-123"); assertNotNull(engine.grant);
        server.on("GET /api/auth/me",200,"{\"success\":true,\"data\":{\"user\":{\"id\":\"u1\",\"role\":\"SURVIVOR\"},\"engine\":{\"serverUrl\":\"http://10.0.0.2:8080/mrbean\",\"uploadToken\":\"tok\",\"recipientFingerprint\":\""+repeat('c')+"\"}}}");
        assertFalse(new JSONObject(manager.refresh()).getBoolean("offlineRescuerAccess")); assertNull(engine.grant); assertEquals("SURVIVOR",session.get(AccountManager.ROLE));
    }
    @Test public void serverWithADifferentPublicKeyIsRefusedAndNothingIsStoredOrUploaded() {
        server.on("POST /api/auth/login",200,auth("SURVIVOR",repeat('d')));
        try { manager.login("a@b.c","secret-123"); fail(); } catch(AccountManager.AccountException e) { assertEquals("RECIPIENT_KEY_MISMATCH",e.code); }
        assertNull(session.get(AccountManager.TOKEN)); assertNull(engine.url);
        server.on("POST /api/auth/login",200,auth("SURVIVOR",""));
        try { manager.login("a@b.c","secret-123"); fail(); } catch(AccountManager.AccountException e) { assertEquals("RECIPIENT_KEY_MISMATCH",e.code); }
    }
    @Test public void serverErrorsKeepTheirCodesAndNothingIsStored() {
        server.on("POST /api/auth/login",401,"{\"success\":false,\"code\":\"INVALID_CREDENTIALS\",\"message\":\"Invalid\"}");
        try { manager.login("a@b.c","wrong-pass"); fail(); } catch(AccountManager.AccountException e) { assertEquals("INVALID_CREDENTIALS",e.code); assertEquals(401,e.status); }
        assertNull(session.get(AccountManager.TOKEN)); assertNull(engine.url);
        server.offline=true;
        try { manager.login("a@b.c","secret-123"); fail(); } catch(AccountManager.AccountException e) { assertEquals("SERVER_UNREACHABLE",e.code); }
        try { manager.rescuer("heatmap"); fail(); } catch(AccountManager.AccountException e) { assertEquals("NOT_LOGGED_IN",e.code); }
    }
    @Test public void registerNeverSendsARoleAndRescuerPathsAreWhitelisted() throws Exception {
        server.on("POST /api/auth/register",201,auth("SURVIVOR"));
        manager.register("{\"fullName\":\"A\",\"email\":\"a@b.c\",\"phoneNumber\":\"+919000000000\",\"password\":\"secret-123\",\"role\":\"ADMIN\"}");
        assertFalse(new JSONObject(server.bodies.get(0)).has("role"));
        try { manager.rescuer("../admin/users"); fail(); } catch(AccountManager.AccountException e) { assertEquals("INVALID_INPUT",e.code); }
        server.on("GET /api/rescuer/heatmap",200,"{\"success\":true,\"data\":[{\"latitude\":1.0}]}");
        assertEquals("[{\"latitude\":1}]",manager.rescuer("heatmap"));
        assertEquals("{\"loggedIn\":false}",manager.logout(false)); assertNull(session.get(AccountManager.TOKEN)); assertEquals("tok",engine.token);
    }
    @Test public void base64MatchesTheJdkDecoder() {
        Random random=new Random(7);
        for(int size=0;size<200;size++) { byte[] data=new byte[size]; random.nextBytes(data); assertArrayEquals(data,Base64Decoder.decode(java.util.Base64.getEncoder().encodeToString(data))); }
        try { Base64Decoder.decode("AB=C"); fail(); } catch(IllegalArgumentException expected) { }
    }
}
