package org.mrbean.engine.cluster;
import java.util.*;
/** Prototype local score: battery60, signal25, stability15; missing signal renormalizes75.
 * Election: greatest score among self and direct self-announcing heads, smallest fingerprint tie.
 * Maintenance: only an isolated self-elected head (no members) joins a direct head, preferring established ones. */
public final class CustomLocalStrategy implements ClusterStrategy {
    public String name() {return "CUSTOM_LOCAL_WEIGHTED_V1";}
    public int code() {return 0;}
    public int metric(Inputs in) {return score(in.batteryBand,in.signalQuality,in.stableMillis);}
    public String choose(List<Candidate> candidates) {
        Candidate best=null; for(Candidate next:candidates) if(best==null||next.score>best.score||next.score==best.score&&next.id.compareTo(best.id)<0) best=next;
        if(best==null) throw new IllegalArgumentException("NO_LOCAL_CANDIDATE"); return best.id;
    }
    public String elect(View v) {
        List<Candidate> candidates=new ArrayList<>(); candidates.add(new Candidate(v.local,v.metric));
        for(Neighbor n:v.neighbors) if(n.declaresHead()) candidates.add(new Candidate(n.id,n.metric)); return choose(candidates);
    }
    public String maintain(View v) {
        if(!v.leading||v.members!=0) return null;
        List<Candidate> all=new ArrayList<>(),established=new ArrayList<>(); all.add(new Candidate(v.local,v.frozenRank));
        for(Neighbor n:v.neighbors) if(n.declaresHead()) { Candidate c=new Candidate(n.id,n.metric); all.add(c); if(n.members>0) established.add(c); }
        return choose(established.isEmpty()?all:established);
    }
    /** Null battery/signal are unavailable, never fabricated sensor measurements. */
    public static int score(Integer batteryBand,Integer signalQuality,long stableMillis) {
        int weighted=0,weights=15;
        if(batteryBand!=null) {if(batteryBand<0||batteryBand>10) throw new IllegalArgumentException("BATTERY_BAND"); weighted+=60*batteryBand*100; weights+=60;}
        if(signalQuality!=null) {if(signalQuality<0||signalQuality>4) throw new IllegalArgumentException("SIGNAL_QUALITY"); weighted+=25*signalQuality*250; weights+=25;}
        weighted+=15*(int)(Math.min(4,Math.max(0,stableMillis)/30000)*250);
        return weighted/weights;
    }
}
