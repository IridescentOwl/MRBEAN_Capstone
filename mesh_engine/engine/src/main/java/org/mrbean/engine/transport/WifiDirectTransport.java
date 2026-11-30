package org.mrbean.engine.transport;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.wifi.WpsInfo;
import android.net.wifi.p2p.*;
import android.net.wifi.p2p.nsd.*;
import org.mrbean.engine.security.Crypto;
import android.os.*;
import java.io.*;
import java.net.*;
import java.security.KeyPair;
import java.util.*;
import java.util.concurrent.*;

/** One explicit P2P group/contact at a time. Socket IO never runs on the service owner or UI. */
@SuppressLint("MissingPermission")
public final class WifiDirectTransport implements AutoCloseable {
    public static final int PORT=38471;
    private final Context context; private final Handler owner; private final KeyPair identity; private final PeerListener listener;
    private final WifiP2pManager manager; private WifiP2pManager.Channel channel;
    private volatile boolean active; private boolean registered,discovering,connecting,opening; private long nextDiscovery,started,connectDeadline; private volatile long epoch;
    private final Map<String,WifiP2pDevice> candidates=new TreeMap<>();
    private final AutomaticWifiContacts automatic; private WifiP2pDnsSdServiceInfo localService; private WifiP2pDnsSdServiceRequest serviceRequest; private boolean serviceReady,serviceAdvertised,registeringServices; private long retryServicesAt; private String selectedAddress,expectedId; private long autoResumeAt,contactSince;
    private String state="STOPPED"; private Link link; private ServerSocket server; private Socket pendingSocket;
    private final ExecutorService connector=Executors.newSingleThreadExecutor(r->new Thread(r,"mrbean-wifi-connect"));
    private final Object resources=new Object();
    private final class Link {
        final Socket socket; final Handshake handshake; final Frames.Receiver receiver=new Frames.Receiver();
        final BlockingQueue<byte[]> outgoing=new ArrayBlockingQueue<>(64); final Semaphore pendingReads=new Semaphore(64); Peer peer; volatile boolean closed;
        long lastRx=SystemClock.elapsedRealtime(),lastPing=lastRx; int messageId;
        Link(Socket socket) { this.socket=socket; handshake=new Handshake(identity,SystemClock.elapsedRealtime()); }
        void begin() throws IOException {
            socket.setSoTimeout(120000); socket.setTcpNoDelay(true);
            Thread reader=new Thread(()->{
                try { DataInputStream input=new DataInputStream(socket.getInputStream()); while(!closed) { byte[] frame=SocketFrames.read(socket,input,10000); long now=SystemClock.elapsedRealtime(); byte[] body=receiver.accept(frame,now); if(body!=null) { while(!closed&&!pendingReads.tryAcquire(1,TimeUnit.SECONDS)) { } if(closed) break; if(!owner.post(()->{try {receive(this,body);} finally {pendingReads.release();}})) {pendingReads.release(); break;} } } }
                catch(Exception failed) { owner.post(()->drop(this,"SOCKET_READ_CLOSED")); }
            },"mrbean-wifi-read");
            Thread writer=new Thread(()->{
                try { DataOutputStream output=new DataOutputStream(socket.getOutputStream()); while(!closed) { byte[] body=outgoing.poll(1,TimeUnit.SECONDS); if(body==null) continue; for(byte[] frame:Frames.split(++messageId,body,512)) SocketFrames.write(output,frame); output.flush(); } }
                catch(Exception failed) { owner.post(()->drop(this,"SOCKET_WRITE_CLOSED")); }
            },"mrbean-wifi-write");
            reader.start(); writer.start(); enqueue(handshake.hello());
        }
        void enqueue(byte[] bytes) { if(closed||!outgoing.offer(bytes)) drop(this,"SOCKET_QUEUE_FULL"); }
    }
    public WifiDirectTransport(Context context,Handler owner,KeyPair identity,PeerListener listener) {
        this.context=context.getApplicationContext(); this.owner=owner; this.identity=identity; this.listener=listener;
        manager=(WifiP2pManager)context.getSystemService(Context.WIFI_P2P_SERVICE); automatic=new AutomaticWifiContacts(Crypto.fingerprint(identity.getPublic()));
    }
    public static boolean permitted(Context context) {
        return context.checkSelfPermission(Build.VERSION.SDK_INT>=33?Manifest.permission.NEARBY_WIFI_DEVICES:Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    public void start() {
        if(active) return; active=true; started=SystemClock.elapsedRealtime();
        if(manager==null||!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) { state="WIFI_DIRECT_UNSUPPORTED; BLE available independently"; return; }
        if(!permitted(context)) { state="WIFI_PERMISSION_DENIED; grant then restart service"; return; }
        try {
            channel=manager.initialize(context,owner.getLooper(),this::channelLost);
            IntentFilter filter=new IntentFilter(); filter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION); filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION); filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
            if(Build.VERSION.SDK_INT>=33) context.registerReceiver(receiver,filter,null,owner,Context.RECEIVER_EXPORTED); else context.registerReceiver(receiver,filter,null,owner);
            registered=true;
            prepareServices();
            state="WIFI_AUTO_READY"; manager.requestConnectionInfo(channel,this::connection); owner.post(pump);
        } catch(RuntimeException denied) { state="WIFI_SETUP_DENIED_OR_UNAVAILABLE"; }
    }
    private void prepareServices() {
            final WifiP2pManager.Channel configured=channel;
            Map<String,String> record=new HashMap<>(); record.put("v","1"); record.put("id",Crypto.fingerprint(identity.getPublic()));
            localService=WifiP2pDnsSdServiceInfo.newInstance("mrbean","_mrbean._tcp",record);
            manager.setDnsSdResponseListeners(channel,(name,type,device)->{},(domain,txt,device)->{
                if(!active||channel!=configured||domain==null||!domain.toLowerCase(java.util.Locale.ROOT).startsWith("mrbean._mrbean._tcp.")||!"1".equals(txt.get("v"))) return;
                if(candidates.size()<32||candidates.containsKey(device.deviceAddress)) candidates.put(device.deviceAddress,device);
                automatic.seen(device.deviceAddress,txt.get("id"),SystemClock.elapsedRealtime());
            });
            serviceRequest=WifiP2pDnsSdServiceRequest.newInstance();
            registerServices();
    }
    private void channelLost() {
        if(!active) return; disconnect(); owner.removeCallbacks(pump); if(channel!=null&&Build.VERSION.SDK_INT>=27) channel.close(); channel=null;
        serviceReady=false; serviceAdvertised=false; registeringServices=false; state="WIFI_CHANNEL_LOST; automatic retry in30 s"; owner.postDelayed(this::recoverChannel,30000);
    }
    private void recoverChannel() {
        if(!active) return;
        try {channel=manager.initialize(context,owner.getLooper(),this::channelLost); if(channel==null) throw new IllegalStateException(); prepareServices(); manager.requestConnectionInfo(channel,this::connection); owner.post(pump); state="WIFI_CHANNEL_RECOVERED";}
        catch(RuntimeException unavailable) {channel=null; state="WIFI_CHANNEL_RETRY_PENDING"; owner.postDelayed(this::recoverChannel,30000);}
    }
    private void registerServices() {
        if(channel==null||registeringServices||!active) return; final WifiP2pManager.Channel configured=channel; registeringServices=true; retryServicesAt=SystemClock.elapsedRealtime()+30000;
        if(!serviceAdvertised) manager.addLocalService(channel,localService,new WifiP2pManager.ActionListener(){public void onSuccess(){if(active&&channel==configured) serviceAdvertised=true;} public void onFailure(int code){state="SERVICE_ADVERTISE_FAILED_"+code;}});
        if(!serviceReady) manager.addServiceRequest(channel,serviceRequest,new WifiP2pManager.ActionListener(){public void onSuccess(){if(active&&channel==configured) {serviceReady=true; registeringServices=false;}} public void onFailure(int code){registeringServices=false; state="SERVICE_REQUEST_FAILED_"+code;}}); else registeringServices=false;
    }
    private WifiP2pManager.ActionListener action(String operation) { return new WifiP2pManager.ActionListener() {
        public void onSuccess() { if(active&&link==null&&!opening) state=operation+"_REQUEST_ACCEPTED (not a confirmed application peer)"; }
        public void onFailure(int reason) { if(active&&link==null) state=operation+"_FAILED_"+reason; }
    }; }
    private final BroadcastReceiver receiver=new BroadcastReceiver() { public void onReceive(Context c,Intent intent) {
        if(!active||channel==null) return;
        try {
            if(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(intent.getAction())&&intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE,-1)!=WifiP2pManager.WIFI_P2P_STATE_ENABLED) { disconnect(); state="WIFI_OFF"; }
            else if(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(intent.getAction())) manager.requestPeers(channel,peers->{ for(WifiP2pDevice device:peers.getDeviceList()) if(candidates.size()<32) candidates.put(device.deviceAddress,device); });
            else if(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(intent.getAction())) manager.requestConnectionInfo(channel,WifiDirectTransport.this::connection);
        } catch(RuntimeException denied) { state="WIFI_CALLBACK_DENIED"; }
    }};
    private final Runnable pump=new Runnable() { public void run() {
        if(!active||channel==null) return; long now=SystemClock.elapsedRealtime();
        try {
            if((!serviceReady||!serviceAdvertised)&&now>=retryServicesAt) {registeringServices=false; registerServices();}
            if(connecting&&now>=connectDeadline) { disconnect(); state="WIFI_CONNECT_TIMEOUT"; }
            if(!connecting&&!opening&&link==null&&now>=autoResumeAt) {String address=automatic.choose(now); if(address!=null) {expectedId=automatic.expected(address); connect(address);}}
            if(link!=null&&link.peer!=null&&now-contactSince>=120000&&automatic.chooseOther(now,link.peer.id)!=null) {disconnect(); autoResumeAt=now+30000; state="AUTO_CONTACT_ROTATION";}
            if(!connecting&&!opening&&link==null&&now>=nextDiscovery) {
                discovering=true; if(serviceReady) manager.discoverServices(channel,action("AUTO_SERVICE_DISCOVERY")); else manager.discoverPeers(channel,action("DISCOVERY")); nextDiscovery=now+(now-started<120000?60000:180000);
                owner.postDelayed(()->{ if(active&&channel!=null&&discovering) { discovering=false; try {manager.stopPeerDiscovery(channel,action("DISCOVERY_STOP"));} catch(RuntimeException ignored) {} } },15000);
            }
            if(link!=null) {
                if(!link.handshake.confirmed()&&now-link.lastRx>10000||now-link.lastRx>120000) drop(link,"WIFI_PEER_TIMEOUT");
                else if(link.peer!=null&&now-link.lastPing>=30000) { link.lastPing=now; send(link.peer,new byte[]{0}); }
            }
        } catch(RuntimeException denied) { state="WIFI_OPERATION_DENIED"; }
        owner.postDelayed(this,1000);
    }};
    /** Address must come from the current discovered list; only one phone should initiate. */
    public void connect(String address) {
        if(!active||channel==null||!permitted(context)) { state="WIFI_NOT_READY"; return; }
        if(link!=null||opening||connecting) { state="WIFI_CONTACT_BUSY; disconnect first"; return; }
        WifiP2pDevice device=candidates.get(address); if(device==null) { state="WIFI_SELECT_DISCOVERED_ADDRESS"; return; }
        final long attempt=++epoch; selectedAddress=address; expectedId=automatic.expected(address); automatic.attempted(address,SystemClock.elapsedRealtime());
        WifiP2pConfig config=new WifiP2pConfig(); config.deviceAddress=device.deviceAddress; config.wps.setup=WpsInfo.PBC;
        try { discovering=false; manager.stopPeerDiscovery(channel,null); connecting=true; connectDeadline=SystemClock.elapsedRealtime()+20000; manager.connect(channel,config,new WifiP2pManager.ActionListener(){public void onSuccess(){if(active&&epoch==attempt&&connecting) state="AUTO_CONNECT_REQUEST_ACCEPTED; OS may require pairing confirmation";} public void onFailure(int code){if(!active||epoch!=attempt||!connecting) return; automatic.failed(address,SystemClock.elapsedRealtime()); disconnect(); state="AUTO_CONNECT_FAILED_"+code;}}); }
        catch(RuntimeException denied) { connecting=false; state="WIFI_CONNECT_DENIED"; }
    }
    private void connection(WifiP2pInfo info) {
        if(!active||channel==null) return;
        if(!info.groupFormed) { if(link!=null||opening) disconnect(); return; }
        if(info.groupOwnerAddress==null||opening||link!=null) return;
        connecting=false; opening=true; long token=++epoch; state="WIFI_GROUP_FORMED / SOCKET_PENDING";
        owner.postDelayed(()->{ if(active&&opening&&epoch==token) { disconnect(); state="WIFI_SOCKET_TIMEOUT"; } },20000);
        connector.execute(()->{
            Socket socket=null;
            try {
                if(info.isGroupOwner) {
                    ServerSocket listening=new ServerSocket(); synchronized(resources) { if(!active||epoch!=token) { listening.close(); return; } server=listening; }
                    listening.setReuseAddress(true); listening.bind(new InetSocketAddress(info.groupOwnerAddress,PORT)); listening.setSoTimeout(20000); socket=listening.accept(); listening.close();
                } else {
                    socket=new Socket(); synchronized(resources) { if(!active||epoch!=token) { socket.close(); return; } pendingSocket=socket; }
                    // Group owner may still be opening its listener. Bounded retries inside the 20 s window.
                    long deadline=SystemClock.elapsedRealtime()+18000;
                    while(true) { if(!active||epoch!=token) throw new IOException("WIFI_CANCELLED"); try {socket.connect(new InetSocketAddress(info.groupOwnerAddress,PORT),2000); break;} catch(IOException failed) { socket.close(); if(SystemClock.elapsedRealtime()>=deadline||epoch!=token||!active) throw failed; Thread.sleep(500); socket=new Socket(); synchronized(resources) {pendingSocket=socket;} } }
                }
                Socket connected=socket; owner.post(()->{
                    if(!active||epoch!=token) { try {connected.close();} catch(IOException ignored) {} return; }
                    synchronized(resources) { pendingSocket=null; server=null; }
                    opening=false; Link current=new Link(connected); link=current;
                    try { current.begin(); } catch(IOException failed) { drop(current,"WIFI_SOCKET_START_FAILED"); }
                });
            } catch(Exception failed) { if(socket!=null) try {socket.close();} catch(IOException ignored) {} owner.post(()->{ if(active&&epoch==token) { disconnect(); state="WIFI_SOCKET_FAILED"; } }); }
        });
    }
    private void receive(Link current,byte[] bytes) {
        if(!active||current!=link||current.closed) return;
        try {
            current.lastRx=SystemClock.elapsedRealtime();
            if(!current.handshake.confirmed()) {
                byte[] reply=current.handshake.receive(bytes,current.lastRx); if(reply!=null) current.enqueue(reply);
                if(current.handshake.confirmed()) { if(expectedId!=null&&!expectedId.equals(current.handshake.remoteId())) {drop(current,"AUTO_ADVERTISED_ID_MISMATCH"); return;} contactSince=SystemClock.elapsedRealtime(); current.peer=new Peer(current.handshake.remoteId(),current.handshake.sessionId(),true,"WIFI_DIRECT"); state="WIFI_CONFIRMED"; listener.confirmed(current.peer); }
            } else { byte[] body=current.handshake.unwrap(bytes); if(body.length!=1||body[0]!=0) listener.message(current.peer,body); }
        } catch(Exception failed) { drop(current,"WIFI_SIGNATURE_OR_PROTOCOL_REJECTED"); }
    }
    public List<Peer> peers() { return link!=null&&link.peer!=null&&!link.closed?Collections.singletonList(link.peer):Collections.emptyList(); }
    public void send(Peer peer,byte[] bytes) { Link current=link; if(current==null||current.peer!=peer||current.closed) return; try {current.enqueue(current.handshake.wrap(bytes));} catch(Exception failed) {drop(current,"WIFI_SEND_REJECTED");} }
    private void drop(Link current,String reason) {
        if(current==null||current.closed) return; current.closed=true; try { current.socket.close(); } catch(IOException ignored) {} current.outgoing.clear();
        if(current==link) {link=null; if(current.peer!=null) listener.disconnected(current.peer); state=reason; automatic.failed(selectedAddress,SystemClock.elapsedRealtime()); expectedId=null; selectedAddress=null; nextDiscovery=SystemClock.elapsedRealtime()+30000; if(manager!=null&&channel!=null) try {manager.removeGroup(channel,null);} catch(RuntimeException ignored) {} }
    }
    public void disconnect() {
        epoch++; automatic.failed(selectedAddress,SystemClock.elapsedRealtime()); selectedAddress=null; expectedId=null; connecting=false; opening=false; discovering=false; if(link!=null) drop(link,"WIFI_DISCONNECTED; stored records kept");
        synchronized(resources) { try {if(server!=null) server.close();} catch(IOException ignored) {} try {if(pendingSocket!=null) pendingSocket.close();} catch(IOException ignored) {} server=null; pendingSocket=null; }
        if(manager!=null&&channel!=null) try {manager.cancelConnect(channel,null); manager.stopPeerDiscovery(channel,null); manager.removeGroup(channel,action("GROUP_REMOVE"));} catch(RuntimeException denied) {state="WIFI_TEARDOWN_DENIED";}
        nextDiscovery=SystemClock.elapsedRealtime()+30000; autoResumeAt=nextDiscovery;
    }
    public String diagnostics() { StringBuilder text=new StringBuilder("Wi-Fi Direct "+state+"\nAutomatic MRBEAN DNS-SD selection/retry enabled; lower fingerprint initiates\nConfirmed="+peers().size()+" one-group sequential baseline\n"); for(String address:candidates.keySet()) text.append("Discovered address=").append(address).append(" (unverified)\n"); for(Peer peer:peers()) text.append("Peer=").append(peer.id).append(" transport=").append(peer.transport).append('\n'); return text.toString(); }
    @Override public void close() { active=false; owner.removeCallbacks(pump); disconnect(); if(registered) {try {context.unregisterReceiver(receiver);} catch(RuntimeException ignored) {} registered=false;} if(channel!=null) try {if(localService!=null) manager.removeLocalService(channel,localService,null); if(serviceRequest!=null) manager.removeServiceRequest(channel,serviceRequest,null);} catch(RuntimeException ignored) {} if(channel!=null&&Build.VERSION.SDK_INT>=27) channel.close(); channel=null; connector.shutdownNow(); state="STOPPED"; }
}
