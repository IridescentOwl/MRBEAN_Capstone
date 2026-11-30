package org.mrbean.client;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;

/** On-phone account manager ("offline backend", system-architecture.md section 5.1). One call does the whole
 * first-launch sequence so the UI never handles keys or grants:
 *   login/register (with this phone's engine identity) -> check the app-wide public key the server sends matches the one
 *   built into the engine -> store session -> MeshApi.configureServer(url, token)
 *   -> if the database role is RESCUER/ADMIN: download the sealed grant (the matching private key) -> MeshApi.importGrant.
 * Every method returns one JSON object string (for a Flutter MethodChannel) or throws AccountException(code).
 * Uploads never need the session: after configureServer the engine uploads on its own, even after logout. */
public final class AccountManager {
    public static final class AccountException extends Exception {
        public final String code; public final int status;
        public AccountException(String code,int status,String message) { super(message); this.code=code; this.status=status; }
    }
    static final String TOKEN="mrbean.session.token",USER="mrbean.session.user",ROLE="mrbean.session.role",EXPIRES="mrbean.session.expires";
    private final ServerClient server; private final AppEngine engine; private final SessionStore session; private final String deviceModel,appVersion;
    public AccountManager(ServerClient server,AppEngine engine,SessionStore session,String deviceModel,String appVersion) {
        this.server=server; this.engine=engine; this.session=session; this.deviceModel=deviceModel; this.appVersion=appVersion;
    }
    /** fields: fullName, email, phoneNumber, password, optional medical {bloodGroup, conditions, medications, allergies, emergencyContactName, emergencyContactPhone, notes}. */
    public synchronized String register(String fieldsJson) throws AccountException {
        JSONObject body;
        try { body=new JSONObject(fieldsJson); body.remove("role"); body.put("device",device()); } catch(JSONException invalid) { throw new AccountException("INVALID_INPUT",0,"Registration fields are not valid JSON"); }
        return complete(call("POST","/api/auth/register",null,body.toString()));
    }
    /** identifier = email or phone number. */
    public synchronized String login(String identifier,String password) throws AccountException {
        JSONObject body=new JSONObject();
        try { body.put("identifier",identifier); body.put("password",password); body.put("device",device()); } catch(JSONException invalid) { throw new AccountException("INVALID_INPUT",0,"Invalid login input"); }
        return complete(call("POST","/api/auth/login",null,body.toString()));
    }
    /** Re-reads the role from the server: a new RESCUER gets the grant, a demoted one loses offline access. */
    public synchronized String refresh() throws AccountException {
        JSONObject data=data(call("GET","/api/auth/me",token(),null));
        JSONObject user=data.optJSONObject("user"); if(user==null) throw new AccountException("UNEXPECTED_RESPONSE",200,"No user in response");
        return apply(user,data.optJSONObject("engine"),null,null);
    }
    /** Clears the session. Offline rescuer access stays unless removeAccess is true; automatic upload keeps running. */
    public synchronized String logout(boolean removeAccess) throws AccountException {
        session.put(TOKEN,null); session.put(USER,null); session.put(ROLE,null); session.put(EXPIRES,null);
        if(removeAccess) try { engine.removeRescuerAccess(); } catch(AppEngine.EngineException failed) { throw new AccountException(failed.code,0,"Engine refused"); }
        return "{\"loggedIn\":false}";
    }
    /** {"loggedIn":bool,"role":...,"user":{...},"expiresAt":...} from local storage only (works offline). */
    public synchronized String sessionJson() {
        try {
            JSONObject out=new JSONObject(); String token=session.get(TOKEN); out.put("loggedIn",token!=null);
            if(token!=null) { out.put("role",session.get(ROLE)); String user=session.get(USER); if(user!=null) out.put("user",new JSONObject(user)); out.put("expiresAt",session.get(EXPIRES)); }
            return out.toString();
        } catch(JSONException corrupt) { return "{\"loggedIn\":false}"; }
    }
    /** Rescuer views: path is one of survivors, survivors/{source}, survivors?sosOnly=true|false, sos, heatmap, stats. Returns the server's "data" JSON. */
    public String rescuer(String path) throws AccountException {
        if(path==null||!path.matches("(survivors(/[0-9a-f]{64})?|survivors\\?sosOnly=(true|false)|sos|heatmap|stats)")) throw new AccountException("INVALID_INPUT",0,"Unknown rescuer view");
        Object data=json(call("GET","/api/rescuer/"+path,token(),null)).opt("data");
        return data==null?"null":data.toString();
    }

    private String complete(ServerClient.Response response) throws AccountException {
        JSONObject data=data(response); JSONObject user=data.optJSONObject("user"); String token=data.optString("token",null);
        if(user==null||token==null) throw new AccountException("UNEXPECTED_RESPONSE",response.status,"No token or user in response");
        return apply(user,data.optJSONObject("engine"),token,data.optString("expiresAt",null));
    }
    private String apply(JSONObject user,JSONObject engineSettings,String token,String expires) throws AccountException {
        try {
            String role=user.optString("role","SURVIVOR");
            String url=engineSettings==null?"":engineSettings.optString("serverUrl","");
            // One app-wide public key: every phone encrypts to it, only the server and granted rescuers hold the private half.
            // A server handing out a different key is not this deployment, so nothing is stored and nothing is uploaded to it.
            if(!url.isEmpty()&&!engineSettings.optString("recipientFingerprint","").equals(new JSONObject(engine.identityJson()).optString("recipientFingerprint","")))
                throw new AccountException("RECIPIENT_KEY_MISMATCH",0,"The server's public key is not the one built into this app");
            if(token!=null) { session.put(TOKEN,token); session.put(EXPIRES,expires); }
            session.put(USER,user.toString()); session.put(ROLE,role);
            boolean serverConfigured=false;
            if(!url.isEmpty()) { engine.configureServer(url,engineSettings.optString("uploadToken","")); serverConfigured=true; }
            boolean rescuer="RESCUER".equals(role)||"ADMIN".equals(role); boolean offlineAccess=false;
            if(rescuer) { importGrant(); offlineAccess=true; } else engine.removeRescuerAccess();
            JSONObject out=new JSONObject(); out.put("loggedIn",true); out.put("role",role); out.put("user",user); out.put("serverConfigured",serverConfigured); out.put("offlineRescuerAccess",offlineAccess);
            return out.toString();
        } catch(AppEngine.EngineException failed) { throw new AccountException(failed.code,0,"Engine refused: "+failed.code); }
        catch(JSONException impossible) { throw new AccountException("UNEXPECTED_RESPONSE",0,"Bad JSON"); }
    }
    private void importGrant() throws AccountException, AppEngine.EngineException {
        JSONObject data=data(call("POST","/api/rescuer/grant",token(),device().toString()));
        String grant=data.optString("grant",null); if(grant==null) throw new AccountException("UNEXPECTED_RESPONSE",200,"No grant in response");
        byte[] bytes=Base64Decoder.decode(grant);
        try { engine.importGrant(bytes); } finally { java.util.Arrays.fill(bytes,(byte)0); }
    }
    private JSONObject device() throws AccountException {
        try {
            JSONObject identity=new JSONObject(engine.identityJson()); identity.put("platform","ANDROID");
            if(deviceModel!=null) identity.put("deviceModel",deviceModel.length()>100?deviceModel.substring(0,100):deviceModel);
            if(appVersion!=null) identity.put("appVersion",appVersion); return identity;
        } catch(AppEngine.EngineException failed) { throw new AccountException(failed.code,0,"Engine identity unavailable"); }
        catch(JSONException invalid) { throw new AccountException("ENGINE_IDENTITY_INVALID",0,"Engine identity is not JSON"); }
    }
    private String token() throws AccountException { String token=session.get(TOKEN); if(token==null) throw new AccountException("NOT_LOGGED_IN",401,"Log in first"); return token; }
    private ServerClient.Response call(String method,String path,String bearer,String body) throws AccountException {
        try { return "POST".equals(method)?server.post(path,bearer,body):server.get(path,bearer); }
        catch(IOException offline) { throw new AccountException("SERVER_UNREACHABLE",0,"Server unreachable: "+offline.getClass().getSimpleName()); }
    }
    private static JSONObject json(ServerClient.Response response) throws AccountException {
        JSONObject body;
        try { body=new JSONObject(response.body); } catch(JSONException notJson) { throw new AccountException(response.ok()?"UNEXPECTED_RESPONSE":"HTTP_"+response.status,response.status,"Server answered HTTP "+response.status); }
        if(!response.ok()||!body.optBoolean("success",false)) throw new AccountException(body.optString("code","HTTP_"+response.status),response.status,body.optString("message",""));
        return body;
    }
    private static JSONObject data(ServerClient.Response response) throws AccountException {
        JSONObject data=json(response).optJSONObject("data"); if(data==null) throw new AccountException("UNEXPECTED_RESPONSE",response.status,"No data"); return data;
    }
}
