package org.mrbean.engine.delivery;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.security.Crypto;
import java.io.*;
import java.util.UUID;

/** Platform-free probe policy (G2 coupled head=coordinator, G5 ten-failure baseline). Owned by one serial thread.
 * Head: fixed 60 s start-to-start probes while it has an endpoint, so it can accept responsibility for followers.
 * Follower: probes at the same cadence until ten failures in the current disconnected episode; then pauses only
 * while fresh accepted coordination from its current head covers it. Lost coverage resumes staggered recovery.
 * Offline collection, diffusion and rescuer reads never wait on anything here. */
public final class ProbeCoordinator {
    public static final long INTERVAL=60000,TIMEOUT=10000,GATEWAY_FRESH=90000,PROGRESS_STALE=90000,COORDINATION_STALE=60000;
    public static final int BUDGET=10,MAX_JITTER=5000;
    public interface Persistence { void save(int failures,String episode); }
    public interface Jitter { int millis(); }
    private final Persistence persistence; private final Jitter jitter; private final String incarnation=UUID.randomUUID().toString();
    private boolean configured,inFlight,wasCovered,networkHint; private int failures,probes,successes; private String episode; private long lastStart=-1,lastCompleted=-1,lastSuccess=-1,notBefore,generation;
    private DeliveryAdapter.ProbeOutcome lastOutcome;
    private String coverageHead,coverageIncarnation; private long coverageReceived=-1,coverageProgressAge=-1,coverageGeneration=-1; private boolean coverageAccepted;
    public ProbeCoordinator(int failures,String episode,Persistence persistence,Jitter jitter) {
        this.failures=Math.max(0,Math.min(BUDGET*1000,failures)); this.episode=episode==null||!episode.matches("[a-f0-9-]{36}")?UUID.randomUUID().toString():episode; this.persistence=persistence; this.jitter=jitter;
    }
    public void configure(boolean configured) { this.configured=configured; }
    public boolean configured() { return configured; }
    /** Connectivity appearance permits one eligible probe; it never resets the failure count by itself. */
    public void networkAppeared() { networkHint=true; }
    public boolean due(long now,boolean head,String currentHead) {
        if(!configured||inFlight||(lastStart>=0&&now-lastStart<INTERVAL)) return false;
        if(head) return true;
        if(failures<BUDGET) return true;
        boolean fresh=covered(now,currentHead);
        if(fresh) { wasCovered=true; if(networkHint) { networkHint=false; return true; } return false; }
        if(wasCovered) { wasCovered=false; int delay=jitter.millis(); if(delay<0||delay>MAX_JITTER) throw new IllegalArgumentException("RECOVERY_JITTER"); notBefore=now+delay; }
        return now>=notBefore;
    }
    public void started(long now) { inFlight=true; lastStart=now; probes++; generation++; }
    public void completed(long now,DeliveryAdapter.ProbeOutcome outcome) {
        if(!inFlight) return; inFlight=false; lastCompleted=now; lastOutcome=outcome;
        if(outcome==DeliveryAdapter.ProbeOutcome.SUCCESS) { failures=0; episode=UUID.randomUUID().toString(); lastSuccess=now; successes++; }
        else if(outcome!=DeliveryAdapter.ProbeOutcome.NOT_CONFIGURED) failures++;
        persistence.save(failures,episode);
    }
    public boolean gatewayAvailable(long now) { return lastSuccess>=0&&now>=lastSuccess&&now-lastSuccess<=GATEWAY_FRESH; }
    public int failures() { return failures; }
    public int probes() { return probes; }
    private boolean covered(long now,String currentHead) {
        if(coverageHead==null||!coverageHead.equals(currentHead)||!coverageAccepted||coverageReceived<0||now<coverageReceived||now-coverageReceived>COORDINATION_STALE||coverageProgressAge<0) return false;
        return coverageProgressAge+(now-coverageReceived)<=PROGRESS_STALE;
    }
    /** Wire body 42, sent beside cluster heartbeats. Responsibility is accepted only by a configured head. */
    public byte[] status(long now,boolean head,long term) {
        final boolean accepted=head&&configured; final long progress=lastCompleted<0?-1:Math.max(0,now-lastCompleted); final int outcome=lastOutcome==null?255:lastOutcome.ordinal(); final boolean gateway=gatewayAvailable(now); final long counter=generation;
        return Bytes.encode(out->{ out.writeByte(42); out.writeInt(1); Bytes.text(out,incarnation); out.writeLong(term); out.writeLong(counter); out.writeBoolean(accepted); out.writeByte(outcome); out.writeLong(progress); out.writeBoolean(gateway); out.writeInt(Math.min(failures,BUDGET*1000)); });
    }
    public static final class Status { public final String incarnation; public final long term,generation,progressAge; public final boolean accepted,gateway; public final int failures; public final DeliveryAdapter.ProbeOutcome outcome;
        Status(String incarnation,long term,long generation,boolean accepted,DeliveryAdapter.ProbeOutcome outcome,long progressAge,boolean gateway,int failures) { this.incarnation=incarnation; this.term=term; this.generation=generation; this.accepted=accepted; this.outcome=outcome; this.progressAge=progressAge; this.gateway=gateway; this.failures=failures; } }
    public static Status parse(byte[] body) throws IOException {
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(body));
        if(in.readUnsignedByte()!=42||in.readInt()!=1) throw new IOException("COORDINATION_VERSION");
        String boot=Crypto.text(in,36); long term=in.readLong(),generation=in.readLong(); boolean accepted=in.readBoolean(); int outcome=in.readUnsignedByte(); long progress=in.readLong(); boolean gateway=in.readBoolean(); int failures=in.readInt();
        if(!boot.matches("[a-f0-9-]{36}")||term<0||generation<0||progress<-1||(outcome!=255&&outcome>=DeliveryAdapter.ProbeOutcome.values().length)||failures<0||in.read()!=-1) throw new IOException("COORDINATION_BOUNDS");
        return new Status(boot,term,generation,accepted,outcome==255?null:DeliveryAdapter.ProbeOutcome.values()[outcome],progress,gateway,failures);
    }
    /** Called only for the authenticated direct contact; local receipt time anchors freshness. Generations may not regress. */
    public void coordination(String from,Status status,long now) throws IOException {
        if(from.equals(coverageHead)&&status.incarnation.equals(coverageIncarnation)&&status.generation<coverageGeneration) throw new IOException("COORDINATION_REPLAY");
        coverageHead=from; coverageIncarnation=status.incarnation; coverageGeneration=status.generation; coverageAccepted=status.accepted; coverageProgressAge=status.progressAge; coverageReceived=now;
    }
    public String diagnostics(long now,boolean head,String currentHead) {
        String role=!configured?"NOT_CONFIGURED (no lab endpoint; offline mesh unaffected)":head?"HEAD_PROBE_COORDINATOR_RESPONSIBILITY_ACCEPTED":failures<BUDGET?"FOLLOWER_INITIAL_BUDGET "+failures+"/"+BUDGET:covered(now,currentHead)?"FOLLOWER_PAUSED_COVERED_BY_HEAD":"FOLLOWER_EXHAUSTED_UNCOVERED_BOUNDED_RECOVERY";
        return "Probe role="+role+"\nEpisode failures="+failures+" (persisted; only an agreed MRBEAN response resets) episode="+episode.substring(0,8)
            +"\nLast outcome="+(lastOutcome==null?"NONE":lastOutcome)+" probes="+probes+" successes="+successes+" inFlight="+inFlight+" nextEligibleMs="+(lastStart<0?0:Math.max(0,INTERVAL-(now-lastStart)))
            +"\nGateway available="+gatewayAvailable(now)+" (fresh for 90 s after a verified probe)"+"\nHead coverage="+(covered(now,currentHead)?"FRESH from "+coverageHead.substring(0,12):"NONE_OR_STALE");
    }
}
