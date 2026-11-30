package org.mrbean.engine;
import android.content.Context;
import android.net.*;
import android.os.Handler;
import android.os.SystemClock;
import org.mrbean.engine.delivery.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.transport.Handshake;
import org.mrbean.engine.transport.Peer;
import java.io.*;
import java.net.HttpURLConnection;
import java.security.PublicKey;
import java.util.*;
import java.util.concurrent.*;

/** Phase 10 Android glue owned by the native service HandlerThread. Network IO runs on its own single delivery
 * thread; store work goes through the shared security owner; nothing here gates sampling, diffusion or rescue reads. */
final class AndroidDelivery {
    interface Contacts { List<Peer> all(); void send(Peer peer,byte[] body); }
    private final Context context; private final Handler worker; private final DebugSecurity security; private final MetricsLog metrics; private final Contacts contacts;
    private final ExecutorService network=Executors.newSingleThreadExecutor(r->new Thread(r,"mrbean-delivery"));
    private ProbeCoordinator probes; private volatile DeliveryAdapter adapter; private String endpoint=""; private int receiptCursor; private boolean closed;
    private String lastUpload="No upload yet"; private final Map<String,Long> gateways=new TreeMap<>();
    private ConnectivityManager.NetworkCallback callback;
    static volatile String diagnostics="Delivery STOPPED";
    AndroidDelivery(Context context,Handler worker,DebugSecurity security,MetricsLog metrics,Contacts contacts) { this.context=context; this.worker=worker; this.security=security; this.metrics=metrics; this.contacts=contacts; }
    void start() {
        security.withStore((repo,source,signing,origin,recipient)->new String[]{repo.setting("probe_failures"),repo.setting("probe_episode")},(saved,error)->worker.post(()->{
            if(closed) return; int failures=0; try { if(saved!=null&&saved[0]!=null) failures=Integer.parseInt(saved[0]); } catch(NumberFormatException ignored) { }
            probes=new ProbeCoordinator(failures,saved==null?null:saved[1],(count,episode)->security.withStore((repo,s,k,o,t)->{ repo.setting("probe_failures",Integer.toString(count)); repo.setting("probe_episode",episode); return null; },(ignored,failed)->{ }),()->new java.security.SecureRandom().nextInt(ProbeCoordinator.MAX_JITTER+1));
            refreshConfiguration();
        }));
        try {
            ConnectivityManager manager=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
            callback=new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(Network network) { worker.post(()->{ if(probes!=null) probes.networkAppeared(); }); } };
            manager.registerNetworkCallback(new NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),callback);
        } catch(RuntimeException unavailable) { callback=null; }
    }
    /** Re-read the DEBUG lab endpoint every heartbeat round; token never leaves the store except in the request header. */
    void refreshConfiguration() {
        security.withStore((repo,source,signing,origin,recipient)->new String[]{repo.setting("ingest_url"),repo.setting("ingest_token")},(config,error)->worker.post(()->{
            if(closed||probes==null) return; String url=config==null||config[0]==null?"":config[0],token=config==null||config[1]==null?"":config[1]; PublicKey key=security.ingestKey();
            if(url.equals(endpoint)&&(adapter!=null)==(!url.isEmpty()&&key!=null)) return;
            endpoint=url; DeliveryAdapter next=null;
            if(!url.isEmpty()&&key!=null) try { next=new HttpDeliveryAdapter(url,token,key,this::open); } catch(IOException|RuntimeException invalid) { next=null; }
            adapter=next; probes.configure(next!=null);
        }));
    }
    private HttpURLConnection open(java.net.URL url) throws IOException {
        ConnectivityManager manager=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE); Network chosen=manager.getActiveNetwork();
        if(chosen==null) for(Network candidate:manager.getAllNetworks()) { NetworkCapabilities c=manager.getNetworkCapabilities(candidate); if(c!=null&&(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)||c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))) { chosen=candidate; break; } }
        return chosen==null?null:(HttpURLConnection)chosen.openConnection(url);
    }
    void tick(long now,boolean leading,String head,long term) {
        if(probes==null||closed) return;
        if(probes.due(now,leading,head)) {
            probes.started(now); final DeliveryAdapter current=adapter; final boolean wasLeading=leading;
            network.execute(()->{
                DeliveryAdapter.ProbeOutcome outcome=current==null?DeliveryAdapter.ProbeOutcome.NOT_CONFIGURED:current.probe(); final long verified=SystemClock.elapsedRealtime();
                DeliveryRunner.Result result=outcome==DeliveryAdapter.ProbeOutcome.SUCCESS?DeliveryRunner.upload(current,store(),()->SystemClock.elapsedRealtime()-verified<=ProbeCoordinator.GATEWAY_FRESH):null;
                worker.post(()->{
                    if(closed) return; probes.completed(SystemClock.elapsedRealtime(),outcome);
                    metrics.append("probes","role,outcome,failures,gateway",(wasLeading?"HEAD":"FOLLOWER")+","+outcome+","+probes.failures()+","+probes.gatewayAvailable(SystemClock.elapsedRealtime()));
                    if(result!=null) { lastUpload=result.summary(); NativeEngineService.lastUpload=lastUpload; metrics.append("delivery","batches,accepted,new_receipts,rejected,ambiguous,stop",result.batches+","+result.accepted+","+result.newReceipts+","+result.rejected+","+result.ambiguous+","+result.stop); if(result.newReceipts>0) announceReceipts(); }
                });
            });
        }
        diagnostics=probes.diagnostics(now,leading,head)+"\nLast upload "+lastUpload+"\nGateway peers (direct contacts reporting a verified probe)="+gatewayPeers(now)+"\nG2 head=coordinator; follower gateways upload without re-election. I3 OPEN: TEST_ONLY lab endpoint.";
    }
    private String gatewayPeers(long now) { StringBuilder b=new StringBuilder(); for(Map.Entry<String,Long> e:gateways.entrySet()) if(now-e.getValue()<=ProbeCoordinator.COORDINATION_STALE) b.append(e.getKey(),0,12).append(' '); return b.length()==0?"NONE":b.toString().trim(); }
    /** Synchronous store adapter for the delivery thread; bounded wait, never inside a transaction. */
    private DeliveryRunner.Store store() {
        return new DeliveryRunner.Store() {
            public List<Envelope> pending(int limit) { List<Envelope> result=await((repo,s,k,o,t)->repo.pendingDelivery(limit)); return result==null?Collections.<Envelope>emptyList():result; }
            public boolean receipt(Receipt receipt) { Boolean stored=await((repo,s,k,o,t)->repo.storeReceipt(receipt.recordId,receipt.contentHash,receipt.encode())); return Boolean.TRUE.equals(stored); }
            public void attempt(String id,String outcome) { await((repo,s,k,o,t)->{ repo.deliveryAttempt(id,outcome); return null; }); }
        };
    }
    private <T> T await(DebugSecurity.StoreWork<T> work) {
        CountDownLatch done=new CountDownLatch(1); List<T> value=new ArrayList<>(1);
        security.withStore(work,(result,error)->{ if(error==null) value.add(result); done.countDown(); });
        try { return done.await(30,TimeUnit.SECONDS)&&!value.isEmpty()?value.get(0):null; } catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); return null; }
    }
    byte[] status(long now,boolean leading,long term) { return probes==null?null:probes.status(now,leading,term); }
    /** Body 42 from an authenticated direct contact. Only the current head's accepted responsibility covers followers. */
    void coordination(Peer peer,byte[] body,String head,long now) throws IOException {
        ProbeCoordinator.Status status=ProbeCoordinator.parse(body); if(status.gateway) gateways.put(peer.id,now); else gateways.remove(peer.id);
        if(probes!=null&&peer.id.equals(head)) probes.coordination(peer.id,status,now);
    }
    /** Body 43: up to eight server receipts. Each must verify under the pinned ingest key before it retires delivery work. */
    void receipts(byte[] body) throws IOException {
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(body)); if(in.readUnsignedByte()!=43) throw new IOException("RECEIPT_BATCH"); int count=in.readInt(); if(count<1||count>8) throw new IOException("RECEIPT_COUNT");
        PublicKey key=security.ingestKey(); List<Receipt> valid=new ArrayList<>();
        for(int i=0;i<count;i++) { Receipt receipt=Receipt.decode(Handshake.field(in,2048)); if(key!=null&&receipt.verify(key)) valid.add(receipt); }
        if(in.read()!=-1) throw new IOException("TRAILING_RECEIPTS"); if(valid.isEmpty()) return;
        security.withStore((repo,s,k,o,t)->{ int fresh=0; for(Receipt r:valid) if(repo.storeReceipt(r.recordId,r.contentHash,r.encode())) fresh++; return fresh; },(fresh,error)->{ });
    }
    /** Rotating eight-receipt window to every direct contact, beside heartbeats and on new contact. */
    void announceReceipts() {
        if(closed) return; final int cursor=receiptCursor;
        security.withStore((repo,s,k,o,t)->repo.receipts(cursor,8),(batch,error)->worker.post(()->{
            if(closed||error!=null||batch==null) return; receiptCursor=batch.size()<8?0:cursor+8; if(batch.isEmpty()) return;
            byte[] body=Bytes.encode(out->{ out.writeByte(43); out.writeInt(batch.size()); for(byte[] r:batch) Bytes.field(out,r); });
            for(Peer peer:contacts.all()) contacts.send(peer,body);
        }));
    }
    void close() {
        closed=true; network.shutdownNow(); diagnostics="Delivery STOPPED; pending records and receipts kept";
        if(callback!=null) try { ((ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE)).unregisterNetworkCallback(callback); } catch(RuntimeException ignored) { }
    }
}
