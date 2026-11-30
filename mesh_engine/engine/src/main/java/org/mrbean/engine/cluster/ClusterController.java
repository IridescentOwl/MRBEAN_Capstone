package org.mrbean.engine.cluster;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.transport.Peer;
import java.io.*;
import java.util.*;

/** Serial-owner affiliation lifecycle shared by all strategies: maintained-link heartbeats, local-time freshness,
 * head-loss grace, recovery jitter, settling, stability hold and generations. The strategy decides elect/maintain.
 * Role failure never owns, gates or deletes data; foreign or different-strategy clusters remain bridge contacts. */
public final class ClusterController {
    public static final long HEARTBEAT=15000,STALE=60000,GRACE=10000,SETTLE=5000,HOLD=120000,ITERATION=HEARTBEAT,MOBILITY_WINDOW=120000;
    public static final int WIRE=3;
    private final String local,incarnation=UUID.randomUUID().toString(); private final ClusterStrategy strategy;
    public interface Jitter { int millis(); }
    private final Jitter jitter;
    private final Map<String,Contact> contacts=new TreeMap<>(); private final long started; private long lastNow,lastTick;
    private String head; private long term,settleUntil,suspectAt=-1,holdUntil; private int score,headRank,mobility; private boolean electing=true;
    private Set<String> previousNeighbors=new HashSet<>(); private final ArrayDeque<long[]> churn=new ArrayDeque<>();
    private int headChanges,elections=1,heartbeats; private long heartbeatBytes,leadingMillis;
    private static final class Contact { Peer peer; String incarnation,head; long term,received,headSince=-1,since; int score,members,code; ClusterStrategy.State state=ClusterStrategy.State.HEAD; }
    /** Metadata-only evaluation counters. */
    public static final class Stats { public final int headChanges,elections,heartbeats,members; public final long heartbeatBytes,leadingMillis; public final String role;
        Stats(int headChanges,int elections,int heartbeats,long heartbeatBytes,long leadingMillis,String role,int members) { this.headChanges=headChanges; this.elections=elections; this.heartbeats=heartbeats; this.heartbeatBytes=heartbeatBytes; this.leadingMillis=leadingMillis; this.role=role; this.members=members; } }
    public ClusterController(String local,ClusterStrategy strategy,long now) {
        this(local,strategy,now,()->new java.security.SecureRandom().nextInt(5001));
    }
    public ClusterController(String local,ClusterStrategy strategy,long now,Jitter jitter) {
        if(!local.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("IDENTITY"); this.local=local; this.strategy=strategy; this.jitter=jitter; head=local; started=now; lastNow=now; lastTick=now; settleUntil=now+SETTLE;
    }
    public void connected(Peer peer) { Contact contact=new Contact(); contact.peer=peer; contact.since=lastNow; contacts.put(peer.key(),contact); }
    public void disconnected(Peer peer) { Contact existing=contacts.get(peer.key()); if(existing!=null&&existing.peer.session.equals(peer.session)) contacts.remove(peer.key()); }
    public void received(Peer peer,byte[] body,long now) throws IOException {
        Contact contact=contacts.get(peer.key()); if(contact==null||!contact.peer.session.equals(peer.session)) throw new IOException("UNCONFIRMED_CLUSTER_CONTACT");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(body)); if(in.readUnsignedByte()!=40) throw new IOException("CLUSTER_VERSION"); int version=in.readInt(); if(version!=2&&version!=WIRE) throw new IOException("CLUSTER_VERSION");
        String boot=Crypto.text(in,36),proposed=Crypto.text(in,64); long generation=in.readLong(); int rank=in.readInt(),members=in.readInt();
        int code=0,state=1; if(version==WIRE) { code=in.readInt(); state=in.readUnsignedByte(); }
        if(!boot.matches("[a-f0-9-]{36}")||!proposed.matches("[a-f0-9]{64}")||generation<0||rank<0||rank>1000||members<0||members>32||code<0||code>=ClusterStrategies.NAMES.length||state>2||in.read()!=-1) throw new IOException("CLUSTER_BOUNDS");
        // Handshake already verifies session/counter. Generations may not regress within an incarnation.
        if(boot.equals(contact.incarnation)&&generation<contact.term) throw new IOException("CLUSTER_GENERATION_REGRESSION");
        ClusterStrategy.State announced=ClusterStrategy.State.values()[state]; boolean declares=proposed.equals(peer.id)&&announced!=ClusterStrategy.State.ELECTING;
        if(!declares||!boot.equals(contact.incarnation)) contact.headSince=declares?now:-1; else if(contact.headSince<0) contact.headSince=now;
        lastNow=now; contact.incarnation=boot; contact.head=proposed; contact.term=generation; contact.score=rank; contact.members=members; contact.received=now; contact.code=code; contact.state=announced;
    }
    private boolean fresh(Contact c,long now) { return c.incarnation!=null&&c.code==strategy.code()&&now>=c.received&&now-c.received<=STALE; }
    private Contact directHead(String id,long now) {
        Contact newest=null; for(Contact c:contacts.values()) if(fresh(c,now)&&c.peer.id.equals(id)&&c.head.equals(id)&&(newest==null||c.received>newest.received)) newest=c; return newest;
    }
    private ClusterStrategy.View view(long now) {
        Map<String,Contact> newest=new TreeMap<>(); Map<String,Long> since=new HashMap<>();
        for(Contact c:contacts.values()) { if(!since.containsKey(c.peer.id)||c.since<since.get(c.peer.id)) since.put(c.peer.id,c.since); if(fresh(c,now)) { Contact n=newest.get(c.peer.id); if(n==null||c.received>n.received) newest.put(c.peer.id,c); } }
        List<ClusterStrategy.Neighbor> neighbors=new ArrayList<>();
        for(Contact c:newest.values()) neighbors.add(new ClusterStrategy.Neighbor(c.peer.id,c.head,c.score,c.members,c.state,c.headSince,since.get(c.peer.id)));
        return new ClusterStrategy.View(local,head,score,headRank,memberCount(now),leading(),now,Collections.unmodifiableList(neighbors));
    }
    private void adopt(String selected,long now) {
        if(selected.equals(local)&&(!head.equals(local)||electing)) { term++; headRank=score; }
        if(!selected.equals(head)) headChanges++; head=selected;
    }
    /** Phone mobility proxy for MOBIC: distinct direct-neighbor additions/removals over two minutes. */
    private void observeChurn(long now) {
        Set<String> current=new HashSet<>(); for(Contact c:contacts.values()) current.add(c.peer.id);
        int changes=0; for(String id:current) if(!previousNeighbors.contains(id)) changes++; for(String id:previousNeighbors) if(!current.contains(id)) changes++;
        previousNeighbors=current; if(changes>0) churn.addLast(new long[]{now,changes}); while(!churn.isEmpty()&&now-churn.peekFirst()[0]>MOBILITY_WINDOW) churn.removeFirst();
        int total=0; for(long[] c:churn) total+=c[1]; mobility=Math.min(1000,total*50);
    }
    public void tick(long now,Integer batteryBand,Integer signalQuality) { tick(now,batteryBand,signalQuality,null); }
    /** mobilityOverride lets the simulator feed MOBIC's original received-power variance (0..1000); phones pass null. */
    public void tick(long now,Integer batteryBand,Integer signalQuality,Integer mobilityOverride) {
        if(leading()&&now>lastTick) leadingMillis+=now-lastTick; lastTick=now; lastNow=now;
        observeChurn(now); score=strategy.metric(new ClusterStrategy.Inputs(batteryBand,signalQuality,now-started,mobilityOverride==null?mobility:mobilityOverride));
        if(!electing&&!head.equals(local)) {
            if(directHead(head,now)==null) {if(suspectAt<0) suspectAt=now; if(now-suspectAt>=GRACE) {int delay=jitter.millis(); if(delay<0||delay>5000) throw new IllegalArgumentException("RECOVERY_JITTER"); electing=true; elections++; settleUntil=now+SETTLE+delay;}} else suspectAt=-1;
        }
        if(electing&&now>=settleUntil) {
            String selected=strategy.elect(view(now));
            if(selected==null) settleUntil=now+ITERATION;
            else { adopt(selected,now); electing=false; suspectAt=-1; holdUntil=now+HOLD; }
        }
        if(!electing) {
            String next=strategy.maintain(view(now));
            // Stability hold: only an isolated self-elected head may re-affiliate before the hold expires.
            if(next!=null&&!next.equals(head)&&((head.equals(local)&&memberCount(now)==0)||now>=holdUntil)) { adopt(next,now); holdUntil=now+HOLD; }
        }
        // Established multi-member clusters bridge without forced merge unless the strategy's own rule resigns them.
    }
    private int memberCount(long now) {Set<String> members=new HashSet<>(); for(Contact c:contacts.values()) if(fresh(c,now)&&local.equals(c.head)) members.add(c.peer.id); return Math.min(32,members.size());}
    public byte[] heartbeat() { return heartbeat(lastNow); }
    public byte[] heartbeat(long now) {
        final int state=electing?0:head.equals(local)?1:2;
        byte[] body=Bytes.encode(out->{out.writeByte(40); out.writeInt(WIRE); Bytes.text(out,incarnation); Bytes.text(out,head); out.writeLong(term); out.writeInt(Math.max(0,Math.min(1000,!electing&&head.equals(local)?headRank:score))); out.writeInt(memberCount(now)); out.writeInt(strategy.code()); out.writeByte(state);});
        heartbeats++; heartbeatBytes+=body.length; return body;
    }
    public String head() {return head;}
    public String coordinator() {return head;}
    public boolean electing() {return electing;}
    /** G2 coupled: the healthy elected head is also the external probe coordinator. */
    public boolean leading() {return !electing&&head.equals(local);}
    public long term() {return term;}
    public String strategy() {return strategy.name();}
    public Stats stats(long now) { return new Stats(headChanges,elections,heartbeats,heartbeatBytes,leadingMillis,electing?"ELECTING":leading()?"HEAD":"MEMBER",memberCount(now)); }
    public String diagnostics(long now) {
        Contact leader=directHead(head,now); String generation=head.equals(local)?incarnation+":"+term:leader==null?"UNAVAILABLE":leader.incarnation+":"+leader.term;
        StringBuilder result=new StringBuilder("Strategy="+strategy.name()+" (wire code "+strategy.code()+")\nRole="+(electing?"ELECTING":head.equals(local)?"HEAD_AND_PROBE_COORDINATOR":"MEMBER")+"\nHead="+head+"\nCoordinator="+head+" G2=COUPLED\nAffiliation generation="+generation+"\nExternal responsibility=see probes/gateway (accepted only by a head with a configured endpoint)\nMetric="+score+" (public derived value; signal may be unavailable) mobilityProxy="+mobility+"\nSuspicion="+(suspectAt<0?"NONE":"GRACE_OR_SETTLING")+" holdRemainingMs="+Math.max(0,holdUntil-now)+"\nRole changes="+headChanges+" elections="+elections+" heartbeatsSent="+heartbeats+"\n");
        for(Contact c:contacts.values()) result.append("Contact=").append(c.peer.id).append(" transport=").append(c.peer.transport).append(" affiliation=").append(c.head==null?"UNANNOUNCED":c.head).append(c.incarnation!=null&&c.code!=strategy.code()?" STRATEGY_MISMATCH("+ClusterStrategies.name(c.code)+")":c.head!=null&&c.head.equals(head)?" SAME_AFFILIATION":" BRIDGE_CONTACT").append(" heartbeatAgeMs=").append(c.incarnation==null?-1:Math.max(0,now-c.received)).append('\n');
        return result.toString();
    }
}
