package org.mrbean.harness;

import android.content.Context;
import android.content.SharedPreferences;
import org.mrbean.client.AccountManager;
import org.mrbean.client.AppEngine;
import org.mrbean.client.ServerClient;
import org.mrbean.client.SessionStore;
import org.mrbean.engine.MeshApi;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Phase 12 integration: the same MeshApi + AccountManager wiring the Flutter app uses (Frontend EngineBridge.kt),
 * so the real server can be exercised from this debug app on phones. Call only from a background thread. */
final class BackendBridge {
    static final String SERVER="mrbean.server.baseUrl";
    private BackendBridge() { }
    /** MeshApi seen synchronously (its callbacks arrive on engine threads). */
    static final class MeshApiEngine implements AppEngine {
        private final MeshApi api;
        MeshApiEngine(MeshApi api) { this.api=api; }
        private interface Call { void run(MeshApi.Callback callback); }
        private String call(Call call) throws EngineException {
            CountDownLatch done=new CountDownLatch(1); String[] out=new String[2];
            call.run((json,error)->{ out[0]=json; out[1]=error; done.countDown(); });
            try { if(!done.await(30,TimeUnit.SECONDS)) throw new EngineException("ENGINE_TIMEOUT"); }
            catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new EngineException("ENGINE_INTERRUPTED"); }
            if(out[1]!=null) throw new EngineException(out[1]); return out[0]==null?"{}":out[0];
        }
        public String identityJson() throws EngineException { return call(api::identity); }
        public void configureServer(String url,String token) throws EngineException { call(callback->api.configureServer(url,token,callback)); }
        public void importGrant(byte[] grant) throws EngineException { call(callback->api.importGrant(grant,callback)); }
        public void removeRescuerAccess() throws EngineException { call(api::removeRescuerAccess); }
    }
    /** App-private session storage (debug app; not hardware-encrypted). */
    static final class PreferencesSession implements SessionStore {
        private final SharedPreferences prefs;
        PreferencesSession(Context context) { prefs=context.getSharedPreferences("mrbean-session",Context.MODE_PRIVATE); }
        public String get(String key) { return prefs.getString(key,null); }
        public void put(String key,String value) { SharedPreferences.Editor edit=prefs.edit(); if(value==null) edit.remove(key); else edit.putString(key,value); edit.apply(); }
    }
    static AccountManager accounts(Context context,MeshApi api) {
        PreferencesSession session=new PreferencesSession(context); String base=session.get(SERVER);
        if(base==null) throw new IllegalStateException("SERVER_URL_NOT_SET");
        String version; try { version=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName; } catch(android.content.pm.PackageManager.NameNotFoundException missing) { version="unknown"; }
        return new AccountManager(new ServerClient(base),new MeshApiEngine(api),session,android.os.Build.MANUFACTURER+" "+android.os.Build.MODEL,version);
    }
}
