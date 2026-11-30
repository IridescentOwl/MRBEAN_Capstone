package org.mrbean.engine.sim;
import org.mrbean.engine.cluster.*;
import org.mrbean.engine.delivery.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import org.mrbean.engine.storage.*;
import org.mrbean.engine.sync.*;
import org.mrbean.engine.transport.Peer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.*;

/** SIMULATION (Phase 11 evaluation). Runs the real engine classes — ClusterController with all five strategies,
 * ChecklistSync (checklist/Merkle), RecordRepository retention on SQLite, DiffusionScheduler and ProbeCoordinator —
 * over a modelled disaster area. Geography, movement, radio range, setup delay and throughput are MODEL ASSUMPTIONS
 * recorded in every report; results are functional comparisons, never phone battery or field-reliability measurements. */
public final class MeshSimulator {
    public static final class Config {
        public long seed=1; public String scenario="FLOOD"; public int survivors=30,durationMin=150,shelters=5,sosCount=6,rescuerArrivalMin=60,storeCap=512,rescuerStops=2;
        public double area=800,moverFraction=0.2,bleRange=40,wifiRange=80; public boolean wifi=true,hybrid=true,data=true,relay=true;
        public long bleSetupMs=4000,wifiSetupMs=25000; public double bleBytesPerSecond=5000,wifiBytesPerSecond=500000; public long bleOverheadMs=80,wifiOverheadMs=10; public int framingBytes=280;
        public Config copy() { Config c=new Config(); c.seed=seed; c.scenario=scenario; c.survivors=survivors; c.durationMin=durationMin; c.shelters=shelters; c.sosCount=sosCount; c.rescuerArrivalMin=rescuerArrivalMin; c.storeCap=storeCap; c.rescuerStops=rescuerStops; c.area=area; c.moverFraction=moverFraction; c.bleRange=bleRange; c.wifiRange=wifiRange; c.wifi=wifi; c.hybrid=hybrid; c.data=data; c.relay=relay; c.bleSetupMs=bleSetupMs; c.wifiSetupMs=wifiSetupMs; c.bleBytesPerSecond=bleBytesPerSecond; c.wifiBytesPerSecond=wifiBytesPerSecond; c.bleOverheadMs=bleOverheadMs; c.wifiOverheadMs=wifiOverheadMs; c.framingBytes=framingBytes; return c; }
        public String assumptions() { return "area="+(int)area+"m bleRange="+(int)bleRange+"m wifiRange="+(int)wifiRange+"m wifi="+wifi+" bleSetup="+bleSetupMs+"ms wifiSetup="+wifiSetupMs+"ms bleThroughput="+(int)bleBytesPerSecond+"B/s wifiThroughput="+(int)wifiBytesPerSecond+"B/s perMessageFraming="+framingBytes+"B shelters="+shelters+" movers="+moverFraction+" rescuerStops="+rescuerStops+"/"+shelters+" storeCap="+storeCap+" sync="+(hybrid?"HYBRID":"CHECKLIST_ONLY")+" relay="+(relay?"MESH":"DIRECT_ONLY"); }
    }
    /** Real envelope sizes measured once with the real lab crypto (RSA-2048 + AES-GCM), so synthetic records weigh the same. */
    static int routineBytes=-1,sosBytes=-1;
    static synchronized void measure() throws Exception {
        if(routineBytes>0) return; KeyPair s=Crypto.rsa(),o=Crypto.rsa(),r=Crypto.rsa(); SourceStream src=new SourceStream("MEASURE",Crypto.fingerprint(s.getPublic()),"g");
        byte[] observation=("{\"schema\":1,\"data\":\"REAL_DEVICE_OBSERVATION\",\"security\":\"TEST_ONLY_LAB_RECIPIENT\",\"createdMillis\":1760000000000,\"batteryPercent\":57,\"charging\":false,\"locationState\":\"CACHED\",\"location\":{\"latitude\":25.7616798,\"longitude\":-80.1917902,\"accuracyMeters\":18.00,\"fixTimeMillis\":1759999990000,\"fixAgeMillis\":120000}}").getBytes(StandardCharsets.UTF_8);
        routineBytes=Crypto.seal(src,1,Envelope.Kind.ROUTINE,observation,s,o.getPublic(),r.getPublic()).encodedSize();
        byte[] help=new byte[128]; Arrays.fill(help,(byte)'x'); byte[] sos=Bytes.encode(out->{ out.write("TEST_ONLY REAL SOS REQUEST\n".getBytes(StandardCharsets.UTF_8)); out.write(help); out.write(observation); });
        sosBytes=SosEvent.create(src,2,sos,s,o.getPublic(),r.getPublic()).encodedSize();
    }
    static Envelope synthetic(SourceStream stream,long sequence,Envelope.Kind kind,int target,String tag) {
        Envelope probe=Envelope.synthetic(stream,sequence,kind,tag); int pad=Math.max(0,target-probe.encodedSize());
        char[] filler=new char[pad]; Arrays.fill(filler,'.'); return Envelope.synthetic(stream,sequence,kind,tag+new String(filler));
    }
    // ---------------------------------------------------------------- world model
    final Config cfg; final Random random; final List<Node> nodes=new ArrayList<>(); final Map<String,Link> links=new TreeMap<>();
    final PriorityQueue<Event> events=new PriorityQueue<>(); long now; long eventSequence; int linkSequence;
    final Map<String,long[]> created=new HashMap<>(); // id -> {originIndex, createdAt, important}
    final Map<String,Long> rescuerGot=new HashMap<>(); final Map<String,Integer> rescuerFrom=new HashMap<>(); Node currentSender; final List<Long> sosAttempts=new ArrayList<>(),sosFailures=new ArrayList<>(); final Set<Integer> rescuerDirect=new TreeSet<>(); final Map<String,Long> sosDirect=new HashMap<>();
    final List<ChecklistSync.Report> reports=new ArrayList<>(); int capacityRejections,notRetained,invalidRejections;
    final String[] strategies=ClusterStrategies.NAMES; final StrategyMetrics[] strategyMetrics=new StrategyMetrics[strategies.length];
    double[][] shelterPoints; final Set<Integer> visitedShelters=new TreeSet<>(); List<double[]> rescuerPath=new ArrayList<>(); long rescuerArrival,rescuerDeparture=-1; double sosReplicationAtArrival=-1;
    final List<int[]> script=new ArrayList<>(); // cluster scenarios: {timeSec, op, a, b}
    static final class StrategyMetrics { long samples,heads,singletons,affiliated,headBatterySum,allBatterySum,allSamples; long probes,heartbeats,heartbeatBytes,headChanges; double nodeHours; }
    final class Node {
        final int index; final String id; final boolean rescuer; double x,y,battery; boolean present=true;
        double tx,ty,speed; long pauseUntil; int targetShelter=-1,home=-1; final boolean mover;
        RecordRepository repo; SourceStream source; ChecklistSync sync; DiffusionScheduler scheduler; boolean urgentPending; String urgentPeer; long nextRecord; long sosAt=-1; int bleLinks,wifiLinks;
        final ClusterController[] clusters=new ClusterController[strategies.length]; final ProbeCoordinator[] probes=new ProbeCoordinator[strategies.length]; long heartbeatPhase;
        final Map<String,Double> lastDistance=new HashMap<>(),relativeMobility=new HashMap<>(); long presentMillis;
        Node(int index,boolean rescuer,boolean mover) {
            this.index=index; this.rescuer=rescuer; this.mover=mover; id=Bytes.hash(("sim-node-"+cfg.seed+"-"+index).getBytes(StandardCharsets.UTF_8)); battery=30+random.nextInt(71); heartbeatPhase=random.nextInt(15)*1000L;
            for(int s=0;s<strategies.length;s++) { final Random r=new Random(random.nextLong()); clusters[s]=new ClusterController(id,ClusterStrategies.create(strategies[s],r::nextDouble),0,()->r.nextInt(5001)); ProbeCoordinator p=new ProbeCoordinator(0,null,(f,e)->{},()->r.nextInt(5001)); p.configure(true); probes[s]=p; }
        }
        String key(String transport) { return id+"@"+transport; }
        /** MOBIC aggregate mobility: variance about zero, E[Mrel^2], of Mrel=10log10(Pr_new/Pr_old) with free-space Pr~d^-2
         * (so Mrel=20log10(d_old/d_new)) between successive heartbeats from each neighbor. Scaled x20, capped at 1000. */
        int mobility() { if(relativeMobility.isEmpty()) return 0; double meanSquare=0; for(double v:relativeMobility.values()) meanSquare+=v*v; return (int)Math.min(1000,Math.round(meanSquare/relativeMobility.size()*20)); }
    }
    final class Link {
        final Node a,b; final String transport,session; final long readyAt; boolean up; long freeAt; final Peer peerOfA,peerOfB;
        Link(Node a,Node b,String transport,long readyAt) { this.a=a; this.b=b; this.transport=transport; this.readyAt=readyAt; session="sim-link-"+(++linkSequence); peerOfA=new Peer(b.id,session,true,transport); peerOfB=new Peer(a.id,session,false,transport); }
        Node other(Node n) { return n==a?b:a; } Peer peerFor(Node n) { return n==a?peerOfA:peerOfB; }
    }
    final class Event implements Comparable<Event> {
        final long time,order; final Link link; final Node from,to; final byte[] bytes; final boolean control; final int strategy;
        Event(long time,Link link,Node from,Node to,byte[] bytes,boolean control,int strategy) { this.time=time; this.order=++eventSequence; this.link=link; this.from=from; this.to=to; this.bytes=bytes; this.control=control; this.strategy=strategy; }
        public int compareTo(Event o) { return time!=o.time?Long.compare(time,o.time):Long.compare(order,o.order); }
    }
    public MeshSimulator(Config cfg) throws Exception {
        this.cfg=cfg; random=new Random(cfg.seed); if(cfg.data) measure();
        for(int s=0;s<strategies.length;s++) strategyMetrics[s]=new StrategyMetrics();
        if(cfg.scenario.equals("FLOOD")) buildFlood(); else buildClusterScenario(cfg.scenario);
    }
    private void buildFlood() {
        shelterPoints=new double[cfg.shelters][];
        for(int s=0;s<cfg.shelters;s++) { double[] p; int attempts=0; do { p=new double[]{60+random.nextDouble()*(cfg.area-120),60+random.nextDouble()*(cfg.area-120)}; attempts++; } while(tooClose(p,s,150)&&attempts<500); shelterPoints[s]=p; }
        for(int i=0;i<cfg.survivors;i++) {
            boolean mover=random.nextDouble()<cfg.moverFraction; Node n=new Node(i,false,mover); int shelter=i%cfg.shelters;
            n.x=shelterPoints[shelter][0]+(random.nextDouble()*24-12); n.y=shelterPoints[shelter][1]+(random.nextDouble()*24-12); n.tx=n.x; n.ty=n.y; n.pauseUntil=random.nextInt(300)*1000L; n.targetShelter=shelter; n.home=shelter;
            nodes.add(n);
        }
        Node rescuer=new Node(cfg.survivors,true,false); rescuer.present=false; rescuer.x=0; rescuer.y=0; nodes.add(rescuer);
        // Rescue boat: enter at a corner, visit shelters nearest-first, pause three minutes near each, leave.
        double cx=0,cy=0; boolean[] seen=new boolean[cfg.shelters]; rescuerPath.add(new double[]{0,0,0});
        for(int k=0;k<Math.min(cfg.rescuerStops,cfg.shelters);k++) { int best=-1; double bd=1e18; for(int s=0;s<cfg.shelters;s++) if(!seen[s]) { double d=Math.hypot(shelterPoints[s][0]-cx,shelterPoints[s][1]-cy); if(d<bd) { bd=d; best=s; } } seen[best]=true; visitedShelters.add(best); cx=shelterPoints[best][0]+8; cy=shelterPoints[best][1]+8; rescuerPath.add(new double[]{cx,cy,180}); }
        rescuerPath.add(new double[]{cfg.area,cfg.area,0}); rescuerArrival=cfg.rescuerArrivalMin*60000L;
        if(cfg.data) {
            List<Integer> candidates=new ArrayList<>(); for(int i=0;i<cfg.survivors;i++) candidates.add(i); Collections.shuffle(candidates,random);
            for(int k=0;k<Math.min(cfg.sosCount,cfg.survivors);k++) nodes.get(candidates.get(k)).sosAt=(5+random.nextInt(46))*60000L;
        }
        for(Node n:nodes) initData(n);
    }
    private boolean tooClose(double[] p,int count,double minimum) { for(int s=0;s<count;s++) if(Math.hypot(shelterPoints[s][0]-p[0],shelterPoints[s][1]-p[1])<minimum) return true; return false; }
    /** Scripted cluster-only scenarios (identical for all strategies): STATIC, JOIN, LEAVE, PARTITION. 12 nodes. */
    private void buildClusterScenario(String name) {
        int count=12; for(int i=0;i<count;i++) { Node n=new Node(i,false,false); nodes.add(n); }
        for(Node n:nodes) { n.tx=n.x; n.ty=n.y; }
        switch(name) {
            case "STATIC": for(Node n:nodes) { int g=n.index/4; place(n,200+g*300,200,random); } break;
            case "JOIN": for(Node n:nodes) { place(n,300,300,random); n.present=n.index<4; if(n.index>=4) script.add(new int[]{120*((n.index-4)/2+1),1,n.index,0}); } break;
            case "LEAVE": for(Node n:nodes) place(n,300,300,random); for(int k=0;k<4;k++) script.add(new int[]{600+180*k,2,k*3,0}); break;
            case "PARTITION": for(Node n:nodes) place(n,n.index<6?300:345,300,random); script.add(new int[]{600,3,0,0}); script.add(new int[]{1200,4,0,0}); break;
            default: throw new IllegalArgumentException("SCENARIO");
        }
    }
    private void place(Node n,double cx,double cy,Random r) { n.x=cx+(r.nextDouble()*16-8); n.y=cy+(r.nextDouble()*16-8); n.tx=n.x; n.ty=n.y; }
    private void initData(Node n) {
        if(!cfg.data) return;
        final String ownLabel="SIM_"+n.index; final boolean keepsForeign=cfg.relay||n.rescuer;
        // DIRECT_ONLY baseline: survivors never store other survivors' records; only the rescuer collects.
        n.repo=new RecordRepository(JdbcDatabase.memory(),r->{ if(!Envelope.SYNTHETIC.equals(r.profile)) throw new IllegalArgumentException("SIM_SYNTHETIC_ONLY"); if(!keepsForeign&&!ownLabel.equals(r.source.label)) throw new IllegalArgumentException("DIRECT_ONLY_NO_RELAY"); });
        n.repo.setLimits(cfg.storeCap,Math.max(131072,cfg.storeCap*8192),8192);
        // Seeded install generation keeps record IDs (and so Merkle buckets and tie orders) reproducible per seed.
        n.repo.setting("generation",new UUID(random.nextLong(),random.nextLong()).toString()); n.repo.setting("local_label","SIM_"+n.index); n.repo.setting("local_fingerprint","sim-key-"+n.index);
        n.source=n.repo.localSource("SIM_"+n.index,"sim-key-"+n.index); n.nextRecord=random.nextInt(60)*1000L;
        final Node owner=n;
        n.sync=new ChecklistSync(n.id,new ChecklistSync.Store() {
            // DIRECT_ONLY: the rescuer advertises nothing, so survivors only upload their own records (no wasted downloads).
            public List<Envelope> records() { return !cfg.relay&&owner.rescuer?Collections.<Envelope>emptyList():owner.repo.records(); }
            public Envelope find(String id) { return owner.repo.find(id); }
            public RecordRepository.Result insert(Envelope record) {
                RecordRepository.Result result=owner.repo.insert(record);
                if(result.outcome==RecordRepository.Outcome.CAPACITY) capacityRejections++; if(result.outcome==RecordRepository.Outcome.NOT_RETAINED) notRetained++; if(result.outcome==RecordRepository.Outcome.INVALID) invalidRejections++;
                if(result.outcome==RecordRepository.Outcome.STORED) { if(owner.rescuer&&!rescuerGot.containsKey(record.id())) { rescuerGot.put(record.id(),now); rescuerFrom.put(record.id(),currentSender==null?-1:currentSender.index); } if(record.kind==Envelope.Kind.IMPORTANT) { owner.urgentPending=true; owner.urgentPeer=null; } }
                return result;
            }
        });
        n.sync.configure(cfg.hybrid?ChecklistSync.DEFAULT_CROSSOVER_BYTES:0,cfg.hybrid); n.sync.setReporter(reports::add);
        final Random r=new Random(random.nextLong()); n.scheduler=new DiffusionScheduler(bound->r.nextInt(bound),0);
    }
    // ---------------------------------------------------------------- mechanics
    private void move(Node n) {
        if(n.rescuer) { moveRescuer(n); return; }
        if(!n.mover||shelterPoints==null) return;
        if(now<n.pauseUntil) return;
        double d=Math.hypot(n.tx-n.x,n.ty-n.y);
        if(d<1) { int next=random.nextInt(cfg.shelters); n.targetShelter=next; n.tx=shelterPoints[next][0]+(random.nextDouble()*20-10); n.ty=shelterPoints[next][1]+(random.nextDouble()*20-10); n.speed=0.6+random.nextDouble()*0.6; return; } // Pause already happened on arrival (2-5 min); now start walking.
        // Never exceed the walker's speed in one 1 s tick: arrive exactly when the remaining distance fits in one step.
        if(d<=n.speed) { n.x=n.tx; n.y=n.ty; n.pauseUntil=now+(120+random.nextInt(181))*1000L; return; }
        n.x+=(n.tx-n.x)/d*n.speed; n.y+=(n.ty-n.y)/d*n.speed;
    }
    int pathIndex=0; long pathPauseUntil=-1;
    private void moveRescuer(Node n) {
        if(now<rescuerArrival) return; if(!n.present&&rescuerDeparture<0&&pathIndex==0) { n.present=true; n.x=rescuerPath.get(0)[0]; n.y=rescuerPath.get(0)[1]; pathIndex=1; snapshotReplication(); }
        if(!n.present) return; if(pathIndex>=rescuerPath.size()) { n.present=false; rescuerDeparture=now; dropLinks(n); return; }
        if(pathPauseUntil>now) return;
        double[] target=rescuerPath.get(pathIndex); double d=Math.hypot(target[0]-n.x,target[1]-n.y), step=2.0;
        if(d<=step) { n.x=target[0]; n.y=target[1]; pathPauseUntil=now+(long)target[2]*1000; pathIndex++; } else { n.x+=(target[0]-n.x)/d*step; n.y+=(target[1]-n.y)/d*step; }
    }
    private void snapshotReplication() {
        if(!cfg.data) return; List<String> sos=new ArrayList<>(); for(Map.Entry<String,long[]> e:created.entrySet()) if(e.getValue()[2]==1) sos.add(e.getKey()); if(sos.isEmpty()) { sosReplicationAtArrival=0; return; }
        double sum=0; for(String id:sos) { int holders=0; for(Node n:nodes) if(!n.rescuer&&n.repo.find(id)!=null) holders++; sum+=holders/(double)cfg.survivors; } sosReplicationAtArrival=sum/sos.size();
    }
    private String pairKey(Node a,Node b) { return a.index<b.index?a.index+":"+b.index:b.index+":"+a.index; }
    private void dropLinks(Node n) { for(Link l:new ArrayList<>(links.values())) if(l.a==n||l.b==n) down(l); }
    private void down(Link l) {
        links.remove(pairKey(l.a,l.b)); if(l.transport.equals("BLE")) { l.a.bleLinks--; l.b.bleLinks--; } else { l.a.wifiLinks--; l.b.wifiLinks--; }
        if(!l.up) return; l.up=false;
        for(Node n:new Node[]{l.a,l.b}) { for(ClusterController c:n.clusters) c.disconnected(l.peerFor(n)); if(cfg.data) n.sync.disconnected(l.other(n).key(l.transport),now); n.relativeMobility.remove(l.other(n).id); n.lastDistance.remove(l.other(n).id); }
    }
    private void updateLinks() {
        for(int i=0;i<nodes.size();i++) for(int j=i+1;j<nodes.size();j++) {
            Node a=nodes.get(i),b=nodes.get(j); String key=pairKey(a,b); Link l=links.get(key);
            boolean both=a.present&&b.present; double d=both?Math.hypot(a.x-b.x,a.y-b.y):1e9;
            boolean ble=d<=cfg.bleRange,wifi=cfg.wifi&&d<=cfg.wifiRange;
            if(l!=null) { if((l.transport.equals("BLE")&&!ble)||(l.transport.equals("WIFI_DIRECT")&&!wifi)) down(l); else if(!l.up&&now>=l.readyAt) confirm(l); continue; }
            if(ble&&a.bleLinks<8&&b.bleLinks<8) { a.bleLinks++; b.bleLinks++; links.put(key,new Link(a,b,"BLE",now+cfg.bleSetupMs)); }
            else if(wifi&&!ble&&a.wifiLinks==0&&b.wifiLinks==0) { a.wifiLinks++; b.wifiLinks++; links.put(key,new Link(a,b,"WIFI_DIRECT",now+cfg.wifiSetupMs)); }
        }
    }
    private void confirm(Link l) {
        l.up=true; l.freeAt=now;
        for(Node n:new Node[]{l.a,l.b}) { for(ClusterController c:n.clusters) c.connected(l.peerFor(n)); }
        if(l.a.rescuer) rescuerDirect.add(l.b.index); if(l.b.rescuer) rescuerDirect.add(l.a.index);
        if(l.a.rescuer||l.b.rescuer) { Node survivor=l.a.rescuer?l.b:l.a; for(Map.Entry<String,long[]> e:created.entrySet()) if(e.getValue()[0]==survivor.index&&e.getValue()[2]==1&&!sosDirect.containsKey(e.getKey())) sosDirect.put(e.getKey(),now); }
        if(cfg.data) for(Node n:new Node[]{l.a,l.b}) requestSync(n,l.other(n).key(l.transport),true);
    }
    private Link linkFor(Node from,String peerKey) { int at=peerKey.indexOf('@'); String id=peerKey.substring(0,at),transport=peerKey.substring(at+1); for(Link l:links.values()) if(l.up&&l.transport.equals(transport)&&((l.a==from&&l.b.id.equals(id))||(l.b==from&&l.a.id.equals(id)))) return l; return null; }
    private void send(Node from,List<ChecklistSync.Outbound> outbound,long at) {
        for(ChecklistSync.Outbound o:outbound) { Link l=linkFor(from,o.peer); if(l==null) continue;
            boolean ble=l.transport.equals("BLE"); long start=Math.max(at,l.freeAt); long duration=(ble?cfg.bleOverheadMs:cfg.wifiOverheadMs)+(long)Math.ceil((o.bytes.length+cfg.framingBytes)*1000.0/(ble?cfg.bleBytesPerSecond:cfg.wifiBytesPerSecond));
            l.freeAt=start+duration; events.add(new Event(start+duration,l,from,l.other(from),o.bytes,false,-1)); }
    }
    private void requestSync(Node n,String preferred,boolean urgent) {
        List<String> ids=new ArrayList<>(); for(Link l:links.values()) if(l.up&&(l.a==n||l.b==n)) { Node other=l.other(n); if(!cfg.relay&&!n.rescuer&&!other.rescuer) continue; String key=other.key(l.transport); if(preferred==null||preferred.equals(key)) ids.add(key); }
        String selected=n.scheduler.due(now,ids,n.sync.busy(),urgent);
        if(urgent) { n.urgentPending=selected==null&&!ids.isEmpty(); n.urgentPeer=preferred; }
        if(selected!=null) send(n,n.sync.start(selected,now),now);
    }
    private void generate(Node n) {
        if(n.rescuer||!cfg.data) return;
        // SOS and the 60 s observation are independent on the phone: both are created when due in the same second.
        if(n.sosAt>=0&&now>=n.sosAt) { n.sosAt=-1; create(n,Envelope.Kind.IMPORTANT); }
        if(now>=n.nextRecord) { n.nextRecord+=60000; create(n,Envelope.Kind.ROUTINE); }
    }
    private void create(Node n,Envelope.Kind kind) {
        boolean sos=kind==Envelope.Kind.IMPORTANT; if(sos) sosAttempts.add(now);
        RecordRepository.Result result=n.repo.generate(n.source,(stream,sequence)->synthetic(stream,sequence,kind,sos?sosBytes:routineBytes,"SIMULATION node="+n.index+" t="+now));
        if(sos&&!result.durable()) sosFailures.add(now);
        if(result.durable()) { created.put(result.recordId,new long[]{n.index,now,sos?1:0}); if(sos) { n.urgentPending=true; n.urgentPeer=null; } }
    }
    private void heartbeats(Node n) {
        if(!n.present||(now-n.heartbeatPhase)%ClusterController.HEARTBEAT!=0) return;
        for(Link l:links.values()) if(l.up&&(l.a==n||l.b==n)) for(int s=0;s<strategies.length;s++) {
            ClusterController c=n.clusters[s]; byte[] beat=c.heartbeat(now),status=n.probes[s].status(now,c.leading(),c.term());
            // Control messages use a fixed 100 ms latency and do not occupy the data channel: only ONE strategy runs on a real phone.
            events.add(new Event(now+100,l,n,l.other(n),beat,true,s)); events.add(new Event(now+100,l,n,l.other(n),status,true,s));
            strategyMetrics[s].heartbeats++; strategyMetrics[s].heartbeatBytes+=beat.length+status.length;
        }
    }
    private void deliver(Event e) throws Exception {
        if(!e.link.up||!links.containsKey(pairKey(e.link.a,e.link.b))||links.get(pairKey(e.link.a,e.link.b))!=e.link) return;
        Node to=e.to; Peer peer=e.link.peerFor(to);
        if(e.control) {
            // One MOBIC sample per heartbeat ROUND: each round carries five strategy heartbeats sent at the same instant,
            // so only strategy 0's heartbeat updates the received-power history (otherwise samples 2-5 overwrite it with 0).
            if((e.bytes[0]&255)==40) { to.clusters[e.strategy].received(peer,e.bytes,e.time); if(e.strategy!=0) return; double d=Math.hypot(e.from.x-to.x,e.from.y-to.y); Double old=to.lastDistance.put(e.from.id,d); if(old!=null&&old>0.5&&d>0.5) to.relativeMobility.put(e.from.id,20*Math.log10(old/d)); }
            else if(to.clusters[e.strategy].head().equals(e.from.id)) to.probes[e.strategy].coordination(e.from.id,ProbeCoordinator.parse(e.bytes),e.time);
            return;
        }
        long saved=now; now=e.time; currentSender=e.from; try { send(to,to.sync.receive(e.from.key(e.link.transport),e.bytes,e.time),e.time); } finally { now=saved; currentSender=null; }
    }
    private void runScript(int second) {
        for(int[] op:script) if(op[0]==second) switch(op[1]) {
            case 1: nodes.get(op[2]).present=true; break;
            case 2: nodes.get(op[2]).present=false; dropLinks(nodes.get(op[2])); break;
            case 3: for(Node n:nodes) if(n.index>=6) { n.x+=300; } break;
            case 4: for(Node n:nodes) if(n.index>=6) { n.x-=300; } break;
            default: throw new IllegalStateException();
        }
    }
    private void sample() {
        for(int s=0;s<strategies.length;s++) { StrategyMetrics m=strategyMetrics[s];
            for(Node n:nodes) if(!n.rescuer&&n.present) { ClusterController c=n.clusters[s]; ClusterController.Stats st=c.stats(now); m.allSamples++; m.allBatterySum+=(long)n.battery;
                if(c.leading()) { m.heads++; m.headBatterySum+=(long)n.battery; if(st.members==0) m.singletons++; } else if(!c.electing()) m.affiliated++; }
            m.samples++; }
    }
    /** Advances the 1 s simulation clock up to and including {@code limit} ms (package-private for verification tests). */
    void advanceTo(long limit) throws Exception {
        long end=cfg.durationMin*60000L;
        for(;now<=limit;now+=1000) {
            int second=(int)(now/1000); runScript(second);
            for(Node n:nodes) move(n);
            updateLinks();
            while(!events.isEmpty()&&events.peek().time<=now) deliver(events.poll());
            for(Node n:nodes) { if(!n.present) continue; if(!n.rescuer&&now<end) n.presentMillis+=1000; n.battery=Math.max(1,n.battery-0.0025);
                Integer band=(int)Math.min(10,n.battery/10); int mobility=n.mobility();
                for(int s=0;s<strategies.length;s++) { ClusterController c=n.clusters[s]; c.tick(now,band,null,mobility);
                    if(!n.rescuer&&n.probes[s].due(now,c.leading(),c.head())) { n.probes[s].started(now); n.probes[s].completed(now,DeliveryAdapter.ProbeOutcome.NETWORK_UNAVAILABLE); strategyMetrics[s].probes++; } }
                heartbeats(n);
                if(cfg.data) { generate(n); n.sync.timeout(now); if(n.urgentPending) requestSync(n,n.urgentPeer,true); else requestSync(n,null,false); }
            }
            if(now%60000==0) sample();
        }
    }
    public void run() throws Exception {
        long end=cfg.durationMin*60000L; advanceTo(end);
        for(int s=0;s<strategies.length;s++) for(Node n:nodes) if(!n.rescuer) strategyMetrics[s].headChanges+=n.clusters[s].stats(end).headChanges;
        if(rescuerDeparture<0) rescuerDeparture=end;
    }
    // ---------------------------------------------------------------- results
    /** Median of a sorted list (mean of the two middle values for even length); NaN when empty. */
    static double median(List<Long> sorted) { int n=sorted.size(); if(n==0) return Double.NaN; return n%2==1?sorted.get(n/2):(sorted.get(n/2-1)+sorted.get(n/2))/2.0; }
    /** Nearest-rank percentile of a sorted list; NaN when empty. */
    static double percentile(List<Long> sorted,double p) { if(sorted.isEmpty()) return Double.NaN; int rank=(int)Math.ceil(p/100.0*sorted.size()); return sorted.get(Math.max(0,Math.min(sorted.size()-1,rank-1))); }
    /** Metric definitions are documented in docs/evaluation/methodology.md (section "Metrics"); keep both in sync. */
    public Map<String,Object> dataResults() {
        Map<String,Object> r=new LinkedHashMap<>(); long cutoff=rescuerDeparture;
        // Records the rescuer holds at departure, by originating survivor.
        Set<Integer> reached=new TreeSet<>(); Map<Integer,Long> newest=new HashMap<>();
        for(Map.Entry<String,Long> e:rescuerGot.entrySet()) { long[] c=created.get(e.getKey()); if(c==null||e.getValue()>cutoff) continue; int origin=(int)c[0]; reached.add(origin); if(!newest.containsKey(origin)||c[1]>newest.get(origin)) newest.put(origin,c[1]); }
        int fresh30=0; List<Long> ages=new ArrayList<>(); for(long t:newest.values()) { long age=cutoff-t; ages.add(age); if(age<=30*60000L) fresh30++; } Collections.sort(ages);
        // SOS: attempted at origin, durably stored at origin, delivered to rescuer by departure; relay = rescuer stored it from a phone other than the origin.
        int sosStored=0,sosDelivered=0,sosRelayed=0; List<Long> afterArrival=new ArrayList<>(),fromCreation=new ArrayList<>();
        for(Map.Entry<String,long[]> e:created.entrySet()) if(e.getValue()[2]==1&&e.getValue()[1]<=cutoff) { sosStored++; Long got=rescuerGot.get(e.getKey()); if(got!=null&&got<=cutoff) { sosDelivered++; fromCreation.add(got-e.getValue()[1]); afterArrival.add(got-Math.max(e.getValue()[1],rescuerArrival)); Integer sender=rescuerFrom.get(e.getKey()); if(sender!=null&&sender!=(int)e.getValue()[0]) sosRelayed++; } }
        Collections.sort(afterArrival); Collections.sort(fromCreation);
        // Same observation window for every SOS metric: SOS raised at or before the rescuer's departure.
        int sosAttempted=0,sosStoreFailures=0; for(long t:sosAttempts) if(t<=cutoff) sosAttempted++; for(long t:sosFailures) if(t<=cutoff) sosStoreFailures++;
        int unvisited=0,unvisitedReached=0; for(Node n:nodes) if(!n.rescuer&&!visitedShelters.contains(n.home)) { unvisited++; if(reached.contains(n.index)) unvisitedReached++; }
        long bytes=0,messages=0,stored=0,sessions=0,merkle=0,complete=0,skipped=0; for(ChecklistSync.Report rep:reports) { stored+=rep.storedHere; skipped+=rep.skipped; if(rep.initiator) { sessions++; bytes+=rep.bytesOut+rep.bytesIn; messages+=rep.messagesOut+rep.messagesIn; if(rep.mode==ChecklistSync.Mode.MERKLE) merkle++; if(rep.outcome.startsWith("COMPLETE")) complete++; } }
        long rescuerRecords=0; for(Map.Entry<String,Long> e:rescuerGot.entrySet()) if(e.getValue()<=cutoff) rescuerRecords++;
        r.put("survivors",cfg.survivors); r.put("rescuer_visit_min",(cutoff-rescuerArrival)/60000.0);
        r.put("coverage",reached.size()/(double)cfg.survivors); r.put("rescuer_contacted_fraction",rescuerDirect.size()/(double)cfg.survivors);
        r.put("coverage_unvisited_shelters",unvisited==0?Double.NaN:unvisitedReached/(double)unvisited); r.put("coverage_fresh_30min",fresh30/(double)cfg.survivors);
        r.put("freshness_median_min",median(ages)/60000.0); r.put("freshness_p90_min",percentile(ages,90)/60000.0);
        r.put("sos_attempted",sosAttempted); r.put("sos_stored",sosStored); r.put("sos_store_failures",sosStoreFailures); r.put("sos_delivered",sosDelivered); r.put("sos_delivered_via_relay",sosRelayed);
        r.put("sos_delivery_ratio",sosAttempted==0?Double.NaN:sosDelivered/(double)sosAttempted);
        r.put("sos_latency_after_arrival_median_min",median(afterArrival)/60000.0); r.put("sos_latency_after_arrival_p90_min",percentile(afterArrival,90)/60000.0); r.put("sos_latency_from_creation_median_min",median(fromCreation)/60000.0);
        r.put("sos_replication_at_rescuer_arrival",sosReplicationAtArrival);
        r.put("rescuer_records",rescuerRecords); r.put("sync_sessions",sessions); r.put("sync_complete_fraction",sessions==0?Double.NaN:complete/(double)sessions); r.put("sync_merkle_sessions",merkle);
        r.put("sync_bytes_total",bytes); r.put("sync_messages_total",messages); r.put("records_stored_by_sync",stored); r.put("sync_bytes_per_stored_record",stored==0?Double.NaN:bytes/(double)stored);
        r.put("capacity_rejections",capacityRejections); r.put("not_retained",notRetained); r.put("invalid_rejections",invalidRejections); r.put("skipped_unretainable",skipped); r.put("routine_record_bytes",routineBytes); r.put("sos_record_bytes",sosBytes);
        return r;
    }
    public List<Map<String,Object>> strategyResults() {
        List<Map<String,Object>> rows=new ArrayList<>(); double nodeHours=0; for(Node n:nodes) if(!n.rescuer) nodeHours+=n.presentMillis/3600000.0;
        for(int s=0;s<strategies.length;s++) { StrategyMetrics m=strategyMetrics[s]; Map<String,Object> r=new LinkedHashMap<>();
            r.put("strategy",strategies[s]); r.put("mean_heads",m.heads/(double)Math.max(1,m.samples)); r.put("mean_singleton_heads",m.singletons/(double)Math.max(1,m.samples));
            r.put("member_fraction",m.affiliated/(double)Math.max(1,m.allSamples)); r.put("mean_cluster_size",m.heads==0?Double.NaN:(m.heads+m.affiliated)/(double)m.heads);
            r.put("role_changes_per_node_hour",m.headChanges/nodeHours); r.put("head_mean_battery",m.heads==0?Double.NaN:m.headBatterySum/(double)m.heads); r.put("all_mean_battery",m.allBatterySum/(double)Math.max(1,m.allSamples));
            r.put("head_battery_advantage",m.heads==0?Double.NaN:m.headBatterySum/(double)m.heads-m.allBatterySum/(double)Math.max(1,m.allSamples));
            r.put("control_messages_per_node_hour",m.heartbeats*2/nodeHours); r.put("control_kib_per_node_hour",m.heartbeatBytes/1024.0/nodeHours);
            r.put("probes_per_node_hour",m.probes/nodeHours); r.put("node_hours",nodeHours);
            rows.add(r); }
        return rows;
    }
}
