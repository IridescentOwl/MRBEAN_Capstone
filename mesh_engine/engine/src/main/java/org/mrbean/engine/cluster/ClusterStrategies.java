package org.mrbean.engine.cluster;
import org.mrbean.engine.cluster.ClusterStrategy.Neighbor;
import org.mrbean.engine.cluster.ClusterStrategy.View;
import java.util.*;

/** The four literature-derived adapters beside the custom baseline. Each keeps its source algorithm's core rule and
 * names its phone adaptation: one-hop clusters over authenticated direct contacts, 15 s heartbeats instead of hello
 * packets, and data diffusion that never depends on affiliation. Parameters are prototype values, not tuned optima. */
public final class ClusterStrategies {
    private ClusterStrategies() { }
    public interface RandomSource { double next(); }
    public static final String[] NAMES={"CUSTOM_LOCAL_WEIGHTED_V1","G_DMAC_V1","MOBIC_V1","PASSIVE_CLUSTERING_V1","HEED_INSPIRED_V1"};
    public static ClusterStrategy create(String name,RandomSource random) {
        switch(name) {
            case "CUSTOM_LOCAL_WEIGHTED_V1": return new CustomLocalStrategy();
            case "G_DMAC_V1": return new GDmac();
            case "MOBIC_V1": return new Mobic();
            case "PASSIVE_CLUSTERING_V1": return new Passive();
            case "HEED_INSPIRED_V1": return new Heed(random);
            default: throw new IllegalArgumentException("UNKNOWN_STRATEGY");
        }
    }
    public static String name(int code) { if(code<0||code>=NAMES.length) throw new IllegalArgumentException("UNKNOWN_STRATEGY_CODE"); return NAMES[code]; }
    static boolean better(int metric,String id,int otherMetric,String otherId) { return metric>otherMetric||metric==otherMetric&&id.compareTo(otherId)<0; }
    static String bestDeclared(View v,boolean includeSelf,int selfMetric) {
        String best=includeSelf?v.local:null; int metric=selfMetric;
        for(Neighbor n:v.neighbors) if(n.declaresHead()&&(best==null||better(n.metric,n.id,metric,best))) { best=n.id; metric=n.metric; }
        return best;
    }
    static Neighbor find(View v,String id) { for(Neighbor n:v.neighbors) if(n.id.equals(id)) return n; return null; }

    /** G-DMAC (Basagni 1999): weight-based; a node affiliates with the heaviest neighboring clusterhead, else heads.
     * Generalisation kept: h = re-affiliation weight hysteresis, k = tolerated neighboring heads before a head resigns.
     * Phone adaptation: weight = custom battery/stability score; k=1 (one-hop clusters), h=50 score units. */
    static final class GDmac implements ClusterStrategy {
        static final int H=50,K=1;
        public String name() { return "G_DMAC_V1"; } public int code() { return 1; }
        public int metric(Inputs in) { return CustomLocalStrategy.score(in.batteryBand,in.signalQuality,in.stableMillis); }
        public String choose(List<Candidate> c) { return new CustomLocalStrategy().choose(c); }
        public String elect(View v) { return bestDeclared(v,true,v.metric); }
        public String maintain(View v) {
            if(v.leading) {
                int heavier=0; String best=null; int bestMetric=Integer.MIN_VALUE;
                for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.metric>v.frozenRank+H) { heavier++; if(best==null||better(n.metric,n.id,bestMetric,best)) { best=n.id; bestMetric=n.metric; } }
                return heavier>=K?best:null;
            }
            Neighbor current=find(v,v.head); if(current==null||!current.declaresHead()) return null;
            String best=null; int bestMetric=current.metric+H;
            for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.metric>bestMetric) { best=n.id; bestMetric=n.metric; }
            return best;
        }
    }

    /** MOBIC (Basu, Khan, Little 2001): lowest aggregate relative mobility becomes head; members do not re-elect when
     * they hear a less mobile head; two heads in contact longer than the Cluster Contention Interval resolve, the more
     * mobile one gives up. Phone adaptation: mobility input = neighbor-set churn per minute (RSSI is not available on
     * both GATT roles or Wi-Fi Direct); the simulator can feed the original received-power variance instead. CCI=30 s. */
    static final class Mobic implements ClusterStrategy {
        static final long CCI=30000;
        public String name() { return "MOBIC_V1"; } public int code() { return 2; }
        public int metric(Inputs in) { return 1000-in.mobility; }
        public String choose(List<Candidate> c) { return new CustomLocalStrategy().choose(c); }
        public String elect(View v) { return bestDeclared(v,true,v.metric); }
        public String maintain(View v) {
            if(!v.leading) return null;
            String best=null; int metric=v.frozenRank; String bestId=v.local;
            for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.state==State.HEAD&&n.headSince>=0&&v.now-n.headSince>=CCI&&better(n.metric,n.id,metric,bestId)) { best=n.id; metric=n.metric; bestId=n.id; }
            return best;
        }
    }

    /** Passive clustering (Gerla, Kwon & Pei, IEEE WCNC 2000): no election rounds; first declaration wins, a node that hears a declared
     * head joins it, nodes hearing two heads act as gateways (shown as bridge contacts), head-head conflict resolves by
     * lowest ID. Phone adaptation: state rides on the existing heartbeat instead of data packets; conflicts wait 30 s. */
    static final class Passive implements ClusterStrategy {
        static final long CONTENTION=30000;
        public String name() { return "PASSIVE_CLUSTERING_V1"; } public int code() { return 3; }
        public int metric(Inputs in) { return 0; }
        public String choose(List<Candidate> c) { return new CustomLocalStrategy().choose(c); }
        static Neighbor firstDeclared(View v) {
            Neighbor first=null; for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.state==State.HEAD&&n.headSince>=0&&(first==null||n.headSince<first.headSince||n.headSince==first.headSince&&n.id.compareTo(first.id)<0)) first=n; return first;
        }
        public String elect(View v) { Neighbor first=firstDeclared(v); return first==null?v.local:first.id; }
        public String maintain(View v) {
            if(!v.leading) return null;
            if(v.members==0) { Neighbor joined=null; for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.state==State.HEAD&&(n.members>0||n.id.compareTo(v.local)<0)&&(joined==null||n.headSince<joined.headSince)) joined=n; return joined==null?null:joined.id; }
            String lowest=null; for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.state==State.HEAD&&n.members>0&&n.headSince>=0&&v.now-n.headSince>=CONTENTION&&n.id.compareTo(v.local)<0&&(lowest==null||n.id.compareTo(lowest)<0)) lowest=n.id;
            return lowest;
        }
    }

    /** HEED-inspired (Younis & Fahmy 2004): residual energy sets CH probability max(Cprob*E/Emax, pmin), doubled each
     * iteration until 1; nodes join the reachable head with least intra-cluster cost. Phone adaptation: one iteration
     * per heartbeat round, cost = announced member count (load distribution), Cprob=0.25, pmin=0.05, no periodic
     * re-clustering (head loss only), tentative and final heads are not distinguished on the wire. */
    static final class Heed implements ClusterStrategy {
        static final double CPROB=0.25,PMIN=0.05; private final RandomSource random; private double probability=-1; int iterations;
        Heed(RandomSource random) { if(random==null) throw new IllegalArgumentException("RANDOM"); this.random=random; }
        public String name() { return "HEED_INSPIRED_V1"; } public int code() { return 4; }
        public int metric(Inputs in) { return in.batteryBand==null?500:in.batteryBand*100; }
        public String choose(List<Candidate> c) { return new CustomLocalStrategy().choose(c); }
        static Neighbor cheapest(View v,boolean onlyPreferred) {
            Neighbor best=null; for(Neighbor n:v.neighbors) if(n.declaresHead()&&n.state==State.HEAD&&(!onlyPreferred||n.members>0||n.id.compareTo(v.local)<0)) if(best==null||n.members<best.members||n.members==best.members&&better(n.metric,n.id,best.metric,best.id)) best=n; return best;
        }
        public String elect(View v) {
            Neighbor head=cheapest(v,false); if(head!=null) { probability=-1; return head.id; }
            if(probability<0) probability=Math.max(CPROB*Math.min(1000,Math.max(0,v.metric))/1000.0,PMIN);
            iterations++;
            if(probability>=1||random.next()<probability) { probability=-1; return v.local; }
            probability=Math.min(1,probability*2); return null;
        }
        public String maintain(View v) { if(!v.leading||v.members!=0) return null; Neighbor head=cheapest(v,true); return head==null?null:head.id; }
    }
}
