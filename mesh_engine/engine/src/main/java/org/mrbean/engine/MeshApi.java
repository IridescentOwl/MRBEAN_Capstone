package org.mrbean.engine;

import android.content.Context;
import org.mrbean.engine.security.RescuerQuery;
import java.util.Locale;

/** Integration E1: typed app API (spec section 8 "Frontend I/O"; closes deviation D8). Every result is one small JSON object
 * so a Flutter MethodChannel can pass it through unchanged; errors are upper-case engine codes. Callbacks arrive on an
 * engine thread, so callers post to their UI thread. Works in NORMAL and DEBUG: authorization lives in the vault and the
 * pinned keys, never in the profile or a UI flag. Never returns private keys or another source's plaintext without a grant.
 * Reference: docs/engine-api.md. */
public final class MeshApi {
    public interface Callback { void done(String json,String error); }
    private final Context context; private final DebugSecurity security;
    public MeshApi(Context context) {
        this.context=context.getApplicationContext();
        if(!(this.context instanceof NativeEngineService.Provider)) throw new IllegalStateException("APPLICATION_MUST_PROVIDE_ENGINE");
        security=((NativeEngineService.Provider)this.context).security();
    }
    /** Starts the foreground engine (NORMAL profile). Runtime permissions must already be granted by the app. */
    public void start(Callback callback) {
        try { NativeEngineService.start(context,EngineConfig.Profile.NORMAL); callback.done(object("starting",true),null); }
        catch(RuntimeException denied) { callback.done(null,"NATIVE_START_DENIED_OR_UNAVAILABLE"); }
    }
    public void stop(Callback callback) {
        try { if(NativeEngineService.running||NativeEngineService.starting) NativeEngineService.stop(context); callback.done(object("stopping",true),null); }
        catch(RuntimeException denied) { callback.done(null,"NATIVE_STOP_UNAVAILABLE"); }
    }
    /** Keys the server needs at login: sourceFingerprint links records to the account; device/origin keys let it issue a sealed grant.
     * recipientFingerprint = the app-wide public key this phone encrypts to; compare it with the key the server returns at login. */
    public void identity(Callback callback) {
        security.identity((id,error)->callback.done(error!=null?null:"{"+pair("sourceFingerprint",id.sourceFingerprint)+","+pair("sourceLabel",id.sourceLabel)+","+pair("deviceFingerprint",id.deviceFingerprint)+","+pair("devicePublicKey",id.devicePublicKey)+","+pair("originFingerprint",id.originFingerprint)+","+pair("originPublicKey",id.originPublicKey)+","+pair("recipientFingerprint",id.recipientFingerprint)+"}",error));
    }
    /** Server base URL (e.g. http://192.168.1.20:8080/mrbean) and app upload token. Upload then runs automatically. */
    public void configureServer(String url,String token,Callback callback) { security.configureServer(url,token,(ok,error)->callback.done(error==null?object("serverConfigured",true):null,error)); }
    public void clearServer(Callback callback) { security.clearServer((ok,error)->callback.done(error==null?object("serverConfigured",false):null,error)); }
    /** Grant bytes from the server (sealed to this phone) or a lab grant file. Verified against the pinned issuer and this device. */
    public void importGrant(byte[] grant,Callback callback) { security.importGrant(grant,(ok,error)->callback.done(error==null?object("rescuer",true):null,error)); }
    public void removeRescuerAccess(Callback callback) { security.removeRescuerAccess((ok,error)->callback.done(error==null?object("rescuer",false):null,error)); }
    /** Metadata only: service state, role, counts, upload progress. Safe to poll every second or two. */
    public void status(Callback callback) {
        security.summary((s,error)->{
            if(error!=null) { callback.done(null,error); return; }
            callback.done("{"+bool("running",NativeEngineService.running)+","+pair("role",NativeEngineService.clusterRole)+","+pair("head",NativeEngineService.clusterHead)+","+number("members",NativeEngineService.clusterMembers)+","+number("directPeers",NativeEngineService.directPeers)
                +","+number("records",s.records)+","+number("storedBytes",s.storedBytes)+","+number("pendingUpload",s.pendingUpload)+","+number("receipts",s.receipts)+","+bool("serverConfigured",s.serverConfigured)+","+bool("rescuer",s.rescuer)
                +","+number("neighborSos",s.neighborSos)+","+number("ownSos",s.ownSos)+","+pair("lastUpload",NativeEngineService.lastUpload)+"}",null);
        });
    }
    /** Own SOS: the current observation only (no text, no open/close). It spreads through the mesh, and direct neighbors
     * are alerted a fixed number of times. Requires the running service. */
    public void sos(Callback callback) {
        if(!NativeEngineService.running) { callback.done(null,"SOS_REQUIRES_RUNNING_SERVICE"); return; }
        try { NativeEngineService.sos(context); callback.done(object("requested",true),null); } catch(RuntimeException denied) { callback.done(null,"SOS_REQUEST_UNAVAILABLE"); }
    }
    /** Rescuer offline read of the whole local store (SOS first), every item behind a fresh device proof; needs a grant. */
    public void rescuerSnapshot(Callback callback) { security.beginRescuerRead((page,error)->collect(new StringBuilder(),page,error,callback)); }
    private void collect(StringBuilder items,RescuerQuery.Page page,String error,Callback callback) {
        if(error!=null) { callback.done(null,error); return; }
        for(RescuerQuery.Item item:page.items) items.append(items.length()==0?"":",").append(item(item));
        if(page.finished()) callback.done("{"+number("total",page.total)+",\"items\":["+items+"]}",null);
        else security.nextRescuerRead((next,failed)->collect(items,next,failed,callback));
    }
    static String item(RescuerQuery.Item item) {
        return "{"+pair("id",item.id)+","+bool("retained",item.retained)+","+pair("sourceFingerprint",item.sourceFingerprint)+","+pair("kind",item.kind)+","+pair("profile",item.profile)+","+number("sequence",item.sequence)
            +","+bool("sos",item.sos)+","+pair("eventId",item.eventId)+","+pair("plaintext",item.plaintext)+"}";
    }
    static String object(String name,boolean value) { return "{"+bool(name,value)+"}"; }
    static String bool(String name,boolean value) { return quote(name)+":"+value; }
    static String number(String name,long value) { return quote(name)+":"+value; }
    static String pair(String name,String value) { return quote(name)+":"+(value==null?"null":quote(value)); }
    /** Minimal RFC 8259 string escaping (org.json is a stub in host unit tests). */
    static String quote(String value) {
        StringBuilder out=new StringBuilder(value.length()+2).append('"');
        for(int i=0;i<value.length();i++) { char c=value.charAt(i);
            if(c=='"'||c=='\\') out.append('\\').append(c); else if(c=='\n') out.append("\\n"); else if(c=='\r') out.append("\\r"); else if(c=='\t') out.append("\\t");
            else if(c<0x20||c==0x2028||c==0x2029) out.append(String.format(Locale.ROOT,"\\u%04x",(int)c)); else out.append(c); }
        return out.append('"').toString();
    }
}
