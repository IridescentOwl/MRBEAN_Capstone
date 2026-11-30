package org.mrbean.engine;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import org.mrbean.engine.sampling.*;
import org.mrbean.engine.transport.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.RecordRepository;
import org.mrbean.engine.sync.*;
import org.mrbean.engine.cluster.*;
import org.mrbean.engine.security.NeighborSosAlerts;
import java.util.*;
/** User-started service. Process death never silently restarts collection. */
public final class NativeEngineService extends Service {
    public static final String STOP="org.mrbean.engine.STOP",CHANNEL="mrbean-native-engine";
    public interface Provider { DebugSecurity security(); }
    public static volatile String diagnostics="Native service STOPPED"; public static volatile boolean running,starting;
    public static volatile String radioDiagnostics="BLE STOPPED";
    public static final String SEND="org.mrbean.engine.DEBUG_SEND";
    public static final String SOS="org.mrbean.engine.SOS";
    public static final String SYNC="org.mrbean.engine.DEBUG_SYNC";
    public static volatile String syncDiagnostics="Checklist STOPPED";
    public static volatile String metricsLocation="Start native service to create metrics folder";
    private BleTransport ble;
    private WifiDirectTransport wifi;
    public static volatile String wifiDiagnostics="Wi-Fi Direct STOPPED";
    public static final String WIFI_CONNECT="org.mrbean.engine.WIFI_CONNECT", WIFI_DISCONNECT="org.mrbean.engine.WIFI_DISCONNECT", WIFI_SYNC="org.mrbean.engine.WIFI_SYNC";
    private ClusterController cluster; private Integer latestBattery; private long nextHeartbeat;
    public static volatile String clusterDiagnostics="Cluster STOPPED";
    public static volatile String neighborSosDiagnostics="No direct-neighbor SOS observed";
    /** Own SOS alerts to direct neighbors: fixed count and interval (NeighborSosAlerts); due times kept in memory. */
    public static volatile String sosAlertDiagnostics="No own SOS alert sent";
    private boolean alertingSos; private long nextSosAlertCheck; private final Map<String,Long> sosAlertNext=new HashMap<>();
    private ChecklistSync sync; private MetricsLog metrics; private AndroidDelivery delivery; private volatile String strategyName=ClusterStrategies.NAMES[0]; private String lastRole="";
    public static String deliveryDiagnostics() { return AndroidDelivery.diagnostics; }
    /** Integration E7: live metadata for MeshApi.status() (no private facts); updated every service tick. */
    public static volatile String clusterRole="STOPPED",clusterHead="",lastUpload="No upload yet"; public static volatile int clusterMembers,directPeers;
    public static void stop(Context context) { context.startService(new Intent(context,NativeEngineService.class).setAction(STOP)); }
    /** SOS needs the running service (it owns the location sampler); the caller checks {@link #running} first. */
    public static void sos(Context context) { context.startService(new Intent(context,NativeEngineService.class).setAction(SOS)); }
    private DiffusionScheduler scheduler;
    private boolean syncBusy,syncPending;
    private boolean urgentPending;
    private String urgentPeer;
    private final Set<String> verifiedSessions=new HashSet<>();
    private String transfer="No application transfer yet";
    private HandlerThread thread; private Handler worker; private AndroidSampler sampler; private ObservationClock clock;
    private boolean active; private long epoch; private EngineConfig.Profile profile;
    private final Runnable tick=new Runnable() { @Override public void run() {
        if(!active) return;
        if(ble!=null) radioDiagnostics=ble.diagnostics()+"\n"+transfer;
        if(wifi!=null) wifiDiagnostics=wifi.diagnostics();
        if(cluster!=null) {
            long now=SystemClock.elapsedRealtime(); cluster.tick(now,latestBattery==null?null:latestBattery/10,null);
            if(delivery!=null) delivery.tick(now,cluster.leading(),cluster.head(),cluster.term());
            ClusterController.Stats roleStats=cluster.stats(now); String role=roleStats.role+":"+cluster.head()+":"+roleStats.members;
            clusterRole=roleStats.role; clusterHead=shortPeer(cluster.head()); clusterMembers=roleStats.members; directPeers=contacts().size();
            if(!role.equals(lastRole)) { lastRole=role; metrics.append("roles","strategy,role,head,members,head_changes,elections,heartbeats",cluster.strategy()+","+roleStats.role+","+shortPeer(cluster.head())+","+roleStats.members+","+roleStats.headChanges+","+roleStats.elections+","+roleStats.heartbeats); }
            if(now>=nextHeartbeat) {
                nextHeartbeat=now+ClusterController.HEARTBEAT; byte[] coordination=delivery==null?null:delivery.status(now,cluster.leading(),cluster.term());
                for(Peer peer:contacts()) { send(peer,cluster.heartbeat(SystemClock.elapsedRealtime())); if(coordination!=null) send(peer,coordination); }
                if(delivery!=null) { delivery.announceReceipts(); delivery.refreshConfiguration(); }
            }
            clusterDiagnostics=cluster.diagnostics(now);
        }
        syncTick(); alertNeighbors();
        if(clock.due(SystemClock.elapsedRealtime())) {
            Observation observation;
            try { observation=sampler.sample(); latestBattery=observation.battery; } catch(RuntimeException unavailable) { clock.completed(); diagnostics="SAMPLER_UNAVAILABLE; retry at next interval"; worker.postDelayed(this,1000); return; }
            long token=epoch;
            ((Provider)getApplication()).security().observe(observation,(result,error)->worker.post(()->{
                if(!active||epoch!=token) return; clock.completed(); diagnostics="Service RUNNING profile="+profile+"\nLast write="+(error==null?result.outcome+" durable="+result.durable():error)+"\nLocation="+observation.locationState+" (private facts encrypted)";
            }));
        }
        worker.postDelayed(this,1000);
    }};
    public static void start(Context context,EngineConfig.Profile profile) {
        if(running||starting) return; starting=true;
        try { Intent intent=new Intent(context,NativeEngineService.class).putExtra("profile",profile.name()); if(Build.VERSION.SDK_INT>=26) context.startForegroundService(intent); else context.startService(intent); }
        catch(RuntimeException failure) { starting=false; throw failure; }
    }
    @Override public void onCreate() { super.onCreate(); metrics=new MetricsLog(this); metricsLocation=metrics.location(); thread=new HandlerThread("mrbean-native"); thread.start(); worker=new Handler(thread.getLooper()); }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if(intent==null||STOP.equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        if(WIFI_CONNECT.equals(intent.getAction())||WIFI_DISCONNECT.equals(intent.getAction())||WIFI_SYNC.equals(intent.getAction())) {
            String action=intent.getAction(),address=intent.getStringExtra("address");
            if(running) worker.post(()->{ if(!active||wifi==null) return; if(WIFI_CONNECT.equals(action)) wifi.connect(address); else if(WIFI_DISCONNECT.equals(action)) wifi.disconnect(); else if(profile!=EngineConfig.Profile.DEBUG) syncDiagnostics="DEBUG_REQUIRED"; else if(wifi.peers().isEmpty()) syncDiagnostics="NO_CONFIRMED_WIFI_PEER"; else requestSync(wifi.peers().get(0).key(),true); });
            else stopSelf(); return START_NOT_STICKY;
        }
        if(SEND.equals(intent.getAction())) { if(running) worker.post(this::sendSelected); else stopSelf(); return START_NOT_STICKY; }
        if(SOS.equals(intent.getAction())) {
            if(running) worker.post(()->{
                if(!active||sampler==null) return;
                try { ((Provider)getApplication()).security().createSos(sampler.sample(),(result,error)->worker.post(()->{ if(active) diagnostics="SOS "+(error==null?result.outcome+" durable="+result.durable()+" id="+result.recordId:error); })); }
                catch(RuntimeException failed) { diagnostics="SOS_SAMPLER_UNAVAILABLE"; }
            }); else { diagnostics="SOS_REQUIRES_RUNNING_SERVICE"; stopSelf(); } return START_NOT_STICKY;
        }
        if(SYNC.equals(intent.getAction())) { if(running) worker.post(()->{ if(profile==EngineConfig.Profile.DEBUG) requestSync(null,true); else syncDiagnostics="DEBUG_REQUIRED"; }); else stopSelf(); return START_NOT_STICKY; }
        if(running) return START_NOT_STICKY;
        try {
            profile=EngineConfig.Profile.valueOf(intent.getStringExtra("profile")); NotificationManager notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if(Build.VERSION.SDK_INT>=26) notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"MRBEAN engine",NotificationManager.IMPORTANCE_LOW));
            PendingIntent action=PendingIntent.getService(this,1,new Intent(this,NativeEngineService.class).setAction(STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
            builder.setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("MRBEAN native engine · "+profile).setContentText("Encrypted observations / TEST_ONLY lab recipient").setOngoing(true).addAction(android.R.drawable.ic_media_pause,"Stop",action);
            Intent open=getPackageManager().getLaunchIntentForPackage(getPackageName()); if(open!=null) builder.setContentIntent(PendingIntent.getActivity(this,2,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
            if(Build.VERSION.SDK_INT>=34) {
                int type=0;
                if(AndroidSampler.permitted(this)&&AndroidSampler.enabled(this)) type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                if(BleTransport.permitted(this)) type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
                if(type==0) type=ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
                startForeground(41,builder.build(),type);
            } else startForeground(41,builder.build());
            running=true; starting=false; diagnostics="Service RUNNING profile="+profile+"; first observation in 60 s";
            worker.post(()->{ active=true; epoch++; sampler=new AndroidSampler(this,worker); clock=new ObservationClock(60000); clock.start(SystemClock.elapsedRealtime()); try { latestBattery=sampler.sample().battery; } catch(RuntimeException ignored) {} worker.post(tick); openRadio(); });
        } catch(RuntimeException failure) { starting=false; diagnostics="NATIVE_START_DENIED_OR_UNAVAILABLE"; stopSelf(); }
        return START_NOT_STICKY;
    }
    private void openRadio() {
        ((Provider)getApplication()).security().withStore((repo,source,signing,origin,recipient)->{
            sync=new ChecklistSync(source.fingerprint,new ChecklistSync.Store() {
                public List<Envelope> records() { return repo.records(); }
                public Envelope find(String id) { return repo.find(id); }
                public RecordRepository.Result insert(Envelope record) { RecordRepository.Result accepted=repo.insert(record); if(accepted.durable()) { repo.setting("selected_record",record.id()); if(record.kind==Envelope.Kind.IMPORTANT&&accepted.outcome==RecordRepository.Outcome.STORED) worker.post(()->{ urgentPending=true; urgentPeer=null; }); } return accepted; }
            });
            sync.setReporter(report->metrics.append("sync","peer,transport,"+ChecklistSync.Report.csvHeader(),shortPeer(report.peer)+","+transportOf(report.peer)+","+report.csv()));
            applySyncPolicy(repo); String strategy=repo.setting("cluster_strategy"); strategyName=strategy==null?ClusterStrategies.NAMES[0]:strategy;
            return signing;
        },(key,error)->worker.post(()->{
            if(!active) return;
            if(error!=null) { radioDiagnostics=error; return; }
            ClusterStrategy selected; try { selected=ClusterStrategies.create(strategyName,()->new java.security.SecureRandom().nextDouble()); } catch(IllegalArgumentException unknown) { selected=new CustomLocalStrategy(); }
            cluster=new ClusterController(org.mrbean.engine.security.Crypto.fingerprint(key.getPublic()),selected,SystemClock.elapsedRealtime());
            delivery=new AndroidDelivery(this,worker,((Provider)getApplication()).security(),metrics,new AndroidDelivery.Contacts() { public List<Peer> all() { return contacts(); } public void send(Peer peer,byte[] body) { NativeEngineService.this.send(peer,body); } }); delivery.start();
            PeerListener listener=new PeerListener() {
                public void confirmed(Peer peer) {
                    cluster.connected(peer); send(peer,cluster.heartbeat(SystemClock.elapsedRealtime()));
                    if(delivery!=null) { byte[] coordination=delivery.status(SystemClock.elapsedRealtime(),cluster.leading(),cluster.term()); if(coordination!=null) send(peer,coordination); delivery.announceReceipts(); }
                    transfer="Confirmed signed application peer "+peer.id; requestSync(peer.key(),true);
                    ((Provider)getApplication()).security().encounter(peer.session,(proof,denied)->worker.post(()->{ if(active&&proof!=null&&denied==null) send(peer,Bytes.encode(out->{out.writeByte(12); Bytes.field(out,proof);})); }));
                }
                public void disconnected(Peer peer) { cluster.disconnected(peer); verifiedSessions.remove(peer.session); transfer="Peer disconnected; stored records kept"; updateSync((repository)->{ sync.disconnected(peer.key(),SystemClock.elapsedRealtime()); return Collections.emptyList(); }); }
                public void message(Peer peer,byte[] bytes) { received(peer,bytes); }
            }; ble=new BleTransport(this,worker,key,listener); wifi=new WifiDirectTransport(this,worker,key,listener); wifi.start(); scheduler=new DiffusionScheduler(bound->new java.security.SecureRandom().nextInt(bound),SystemClock.elapsedRealtime()); ble.start();
            ((Provider)getApplication()).security().setUrgentListener(()->worker.post(()->{requestSync(null,true); nextSosAlertCheck=0;}));
        }));
    }
    /** Every tick: when an own SOS is due an alert and a direct neighbor is connected, send it to all of them and count one alert.
     * Without neighbors the alert waits (not counted), so each SOS reaches neighbors exactly ALERTS times, ALERT_INTERVAL_MS apart. */
    private void alertNeighbors() {
        long now=SystemClock.elapsedRealtime();
        if(!active||alertingSos||now<nextSosAlertCheck||contacts().isEmpty()) return; alertingSos=true;
        ((Provider)getApplication()).security().sosAlertPlan(new HashMap<>(sosAlertNext),now,(plan,error)->worker.post(()->{
            alertingSos=false; if(!active) return;
            if(error!=null) { sosAlertDiagnostics="SOS_ALERT_PLAN_UNAVAILABLE"; nextSosAlertCheck=now+NeighborSosAlerts.ALERT_INTERVAL_MS; return; }
            List<Peer> peers=contacts(); if(plan.due.isEmpty()||peers.isEmpty()) { nextSosAlertCheck=plan.due.isEmpty()?plan.nextCheck:0; return; }
            List<String> ids=new ArrayList<>();
            for(Envelope record:plan.due) { for(Peer peer:peers) send(peer,Bytes.encode(out->{out.writeByte(41); Bytes.field(out,record.canonicalBytes());})); ids.add(record.id()); sosAlertNext.put(record.id(),now+NeighborSosAlerts.ALERT_INTERVAL_MS); }
            nextSosAlertCheck=plan.nextCheck;
            ((Provider)getApplication()).security().sosAlertsSent(ids,(counts,failed)->worker.post(()->{ if(active) sosAlertDiagnostics=failed!=null?"SOS_ALERT_COUNT_UNAVAILABLE":"SOS alert sent to "+peers.size()+" direct neighbor(s); alerts per SOS so far="+counts+" of "+NeighborSosAlerts.ALERTS; }));
        }));
    }
    private void showNeighborAlert(NeighborSosAlerts.Update update) {
        neighborSosDiagnostics=update.summary; NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(!update.notify) return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {neighborSosDiagnostics+="\nNOTIFICATION_PERMISSION_DENIED; inbox remains available"; return;}
        try {
            String channel="mrbean-neighbor-sos"; if(Build.VERSION.SDK_INT>=26) manager.createNotificationChannel(new NotificationChannel(channel,"Direct-neighbor SOS alerts",NotificationManager.IMPORTANCE_HIGH));
            Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,channel):new Notification.Builder(this);
            builder.setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("Direct neighbor raised an SOS").setContentText("Emergency from a directly connected phone. Open MRBEAN for details.").setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND);
            Intent open=getPackageManager().getLaunchIntentForPackage(getPackageName()); if(open!=null) {open.putExtra("neighbor_sos",true); builder.setContentIntent(PendingIntent.getActivity(this,42,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));}
            manager.notify(42,builder.build());
        } catch(RuntimeException denied) {neighborSosDiagnostics+="\nNOTIFICATION_UNAVAILABLE; inbox remains available";}
    }
    private List<Peer> contacts() { List<Peer> peers=new ArrayList<>(); if(ble!=null) peers.addAll(ble.peers()); if(wifi!=null) peers.addAll(wifi.peers()); return peers; }
    private void send(Peer peer,byte[] bytes) { if("WIFI_DIRECT".equals(peer.transport)) { if(wifi!=null) wifi.send(peer,bytes); } else if(ble!=null) ble.send(peer,bytes); }
    private void sendSelected() {
        if(profile!=EngineConfig.Profile.DEBUG) { transfer="DEBUG_REQUIRED"; return; }
        if(ble==null||ble.peers().isEmpty()) { transfer="NO_CONFIRMED_PEER"; return; }
        Peer peer=ble.peers().get(0);
        ((Provider)getApplication()).security().withStore((repo,source,signing,origin,recipient)->{
            if(sync!=null&&sync.busy()) throw new IllegalStateException("BULK_SESSION_BUSY");
            String selected=repo.setting("selected_record"); Envelope record=selected==null?null:repo.find(selected); if(record==null) throw new IllegalStateException("NO_SELECTED_RECORD"); return record;
        },(record,error)->worker.post(()->{ if(!active) return; if(error!=null) { transfer=error; return; } send(peer,Bytes.encode(out->{out.writeByte(10); Bytes.field(out,record.canonicalBytes());})); transfer="Manual encrypted send id="+record.id()+" hash="+record.contentHash()+"; awaiting commit outcome"; }));
    }
    private void received(Peer peer,byte[] bytes) {
        if(bytes.length>0&&(bytes[0]&255)==41) {
            try {java.io.DataInputStream in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes)); in.readUnsignedByte(); Envelope event=EnvelopeCodec.decode(Handshake.field(in,8192)); if(in.read()!=-1) throw new java.io.IOException();
                ((Provider)getApplication()).security().neighborSos(peer.id,event,(update,error)->worker.post(()->{if(!active) return; if(error==null) showNeighborAlert(update); else neighborSosDiagnostics="DIRECT_SOS_REJECTED_OR_STORAGE_UNAVAILABLE";}));
            } catch(Exception rejected) {neighborSosDiagnostics="DIRECT_SOS_MESSAGE_REJECTED";} return;
        }
        if(bytes.length>0&&(bytes[0]&255)==40) { try { if(cluster!=null) cluster.received(peer,bytes,SystemClock.elapsedRealtime()); } catch(java.io.IOException rejected) {clusterDiagnostics="CLUSTER_CONTROL_REJECTED";} return; }
        if(bytes.length>0&&(bytes[0]&255)==42) { try { if(delivery!=null&&cluster!=null) delivery.coordination(peer,bytes,cluster.head(),SystemClock.elapsedRealtime()); } catch(java.io.IOException rejected) {clusterDiagnostics="COORDINATION_STATUS_REJECTED";} return; }
        if(bytes.length>0&&(bytes[0]&255)==43) { try { if(delivery!=null) delivery.receipts(bytes); } catch(java.io.IOException rejected) {transfer="RECEIPT_BATCH_REJECTED";} return; }
        if(bytes.length>0&&(bytes[0]&255)>=20&&(bytes[0]&255)<=39) { updateSync(repository->sync.receive(peer.key(),bytes,SystemClock.elapsedRealtime())); return; }
        try {
            java.io.DataInputStream in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes)); int type=in.readUnsignedByte();
            if(type==10) {
                Envelope record=EnvelopeCodec.decode(Handshake.field(in,8192)); if(in.read()!=-1) throw new java.io.IOException();
                ((Provider)getApplication()).security().withStore((repo,source,signing,origin,recipient)->{ RecordRepository.Result result=repo.insert(record); if(result.durable()) repo.setting("selected_record",record.id()); return result; },(result,error)->worker.post(()->{
                    if(!active) return; String outcome=error==null?result.outcome.name():error; boolean durable=error==null&&result.durable();
                    transfer="Received id="+record.id()+" hash="+record.contentHash()+" outcome="+outcome+" durable="+durable;
                    if(durable&&record.kind==Envelope.Kind.IMPORTANT&&result.outcome==RecordRepository.Outcome.STORED) { urgentPending=true; urgentPeer=null; }
                    send(peer,Bytes.encode(out->{ out.writeByte(11); Bytes.text(out,record.id()); Bytes.text(out,record.contentHash()); out.writeBoolean(durable); Bytes.text(out,outcome); }));
                }));
            } else if(type==12) {
                byte[] proof=Handshake.field(in,4096); if(in.read()!=-1) throw new java.io.IOException();
                ((Provider)getApplication()).security().verifyEncounter(peer.session,proof,(valid,error)->worker.post(()->{
                    if(!active) return; boolean connected=false; for(Peer current:contacts()) if(current.session.equals(peer.session)) connected=true;
                    if(connected&&error==null&&Boolean.TRUE.equals(valid)&&verifiedSessions.add(peer.session)) { transfer="VERIFIED_TEST_ONLY_RESCUER peer="+peer.id; requestSync(peer.key(),true); }
                    else transfer="RESCUER_ENCOUNTER_DENIED_OR_STALE";
                }));
            } else if(type==11) {
                String id=new String(Handshake.field(in,64),java.nio.charset.StandardCharsets.UTF_8),hash=new String(Handshake.field(in,64),java.nio.charset.StandardCharsets.UTF_8); boolean durable=in.readBoolean(); String outcome=new String(Handshake.field(in,128),java.nio.charset.StandardCharsets.UTF_8); if(in.read()!=-1) throw new java.io.IOException(); transfer="Remote commit id="+id+" hash="+hash+" durable="+durable+" outcome="+outcome;
            } else transfer="UNSUPPORTED_APPLICATION_MESSAGE";
        } catch(Exception rejected) { transfer="APPLICATION_MESSAGE_REJECTED"; }
    }
    /** DEBUG-adjustable hybrid policy persisted in the encrypted store's config table; applied at the next session start. */
    private void applySyncPolicy(RecordRepository repository) {
        int crossover=ChecklistSync.DEFAULT_CROSSOVER_BYTES; try { String value=repository.setting("merkle_crossover_bytes"); if(value!=null) crossover=Integer.parseInt(value); } catch(RuntimeException ignored) { }
        sync.configure(crossover,!"false".equals(repository.setting("merkle_enabled")));
    }
    static String shortPeer(String key) { return key==null||key.length()<12?"unknown":key.substring(0,12); }
    static String transportOf(String key) { int at=key==null?-1:key.indexOf('@'); return at<0?"UNKNOWN":key.substring(at+1); }
    private interface SyncWork { List<ChecklistSync.Outbound> run(RecordRepository repo); }
    private static final class SyncUpdate { List<ChecklistSync.Outbound> out; boolean busy; String diagnostics; }
    private void updateSync(SyncWork action) {
        if(!active||sync==null) return;
        ((Provider)getApplication()).security().withStore((repo,source,signing,origin,recipient)->{
            SyncUpdate update=new SyncUpdate(); update.out=action.run(repo); update.busy=sync.busy(); update.diagnostics=sync.diagnostics(); return update;
        },(update,error)->worker.post(()->{
            syncPending=false; if(!active) return;
            if(error!=null) { syncDiagnostics=error; return; }
            syncBusy=update.busy; syncDiagnostics=update.diagnostics+"\nNext routine delay remaining ms="+(scheduler==null?0:Math.max(0,scheduler.nextAt()-SystemClock.elapsedRealtime()));
            for(ChecklistSync.Outbound outgoing:update.out) for(Peer peer:contacts()) if(peer.key().equals(outgoing.peer)) send(peer,outgoing.bytes);
        }));
    }
    private void syncTick() {
        if(sync==null||scheduler==null||syncPending) return;
        syncPending=true;
        updateSync(repository->{ sync.timeout(SystemClock.elapsedRealtime()); return Collections.emptyList(); });
        if(urgentPending) requestSync(urgentPeer,true); else requestSync(null,false);
    }
    private void requestSync(String preferred,boolean urgent) {
        if(!active||ble==null||scheduler==null) return;
        List<String> ids=new ArrayList<>(); for(Peer peer:contacts()) if(preferred==null||preferred.equals(peer.key())) ids.add(peer.key());
        String selected=scheduler.due(SystemClock.elapsedRealtime(),ids,syncBusy,urgent);
        if(urgent) { urgentPending=selected==null&&!ids.isEmpty(); urgentPeer=preferred; }
        if(selected!=null) updateSync(repository->{ applySyncPolicy(repository); return sync.start(selected,SystemClock.elapsedRealtime()); });
    }
    @Override public void onDestroy() { running=false; starting=false; ((Provider)getApplication()).security().setUrgentListener(null); worker.post(()->{ active=false; epoch++; if(clock!=null) clock.stop(); worker.removeCallbacks(tick); if(sampler!=null) sampler.close(); if(ble!=null) ble.close(); if(wifi!=null) wifi.close(); if(delivery!=null) delivery.close(); wifiDiagnostics="Wi-Fi Direct STOPPED"; radioDiagnostics="BLE STOPPED"; clusterRole="STOPPED"; clusterHead=""; clusterMembers=0; directPeers=0; syncDiagnostics="Checklist STOPPED; committed records kept"; clusterDiagnostics="Cluster STOPPED; committed records kept"; thread.quitSafely(); }); if(!diagnostics.startsWith("NATIVE_START_DENIED")) diagnostics="Native service STOPPED; committed records kept"; stopForeground(true); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
