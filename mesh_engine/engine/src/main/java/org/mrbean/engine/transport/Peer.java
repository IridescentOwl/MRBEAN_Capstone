package org.mrbean.engine.transport;
/** Confirmed key possession on one particular transport/session. */
public final class Peer {
    public final String id,session,transport; public final boolean client;
    public Peer(String id,String session,boolean client) { this(id,session,client,"BLE"); }
    public Peer(String id,String session,boolean client,String transport) { this.id=id; this.session=session; this.client=client; this.transport=transport; }
    public String key() { return id+"@"+transport; }
}
