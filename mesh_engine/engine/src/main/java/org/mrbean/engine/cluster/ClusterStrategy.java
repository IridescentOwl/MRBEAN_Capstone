package org.mrbean.engine.cluster;
import java.util.List;
/** Strategy boundary (Phase 11). Inputs are fresh, authenticated, direct, same-strategy neighbors only; strategies
 * decide affiliation and head proposals but never own, gate or route data. Higher metric = better head candidate. */
public interface ClusterStrategy {
    final class Candidate {
        public final String id; public final int score;
        public Candidate(String id,int score) { this.id=id; this.score=score; }
    }
    enum State { ELECTING, HEAD, MEMBER }
    /** Local measurements. Null battery/signal mean unavailable, never fabricated. Mobility 0 (static) .. 1000 (highly mobile). */
    final class Inputs {
        public final Integer batteryBand,signalQuality; public final long stableMillis; public final int mobility;
        public Inputs(Integer batteryBand,Integer signalQuality,long stableMillis,int mobility) { this.batteryBand=batteryBand; this.signalQuality=signalQuality; this.stableMillis=stableMillis; this.mobility=Math.max(0,Math.min(1000,mobility)); }
    }
    /** A fresh direct neighbor as observed locally. headSince: local time it has continuously announced itself head (-1 if not). */
    final class Neighbor {
        public final String id,head; public final int metric,members; public final State state; public final long headSince,contactSince;
        public Neighbor(String id,String head,int metric,int members,State state,long headSince,long contactSince) { this.id=id; this.head=head; this.metric=metric; this.members=members; this.state=state; this.headSince=headSince; this.contactSince=contactSince; }
        public boolean declaresHead() { return id.equals(head); }
    }
    final class View {
        public final String local,head; public final int metric,frozenRank,members; public final boolean leading; public final long now; public final List<Neighbor> neighbors;
        public View(String local,String head,int metric,int frozenRank,int members,boolean leading,long now,List<Neighbor> neighbors) { this.local=local; this.head=head; this.metric=metric; this.frozenRank=frozenRank; this.members=members; this.leading=leading; this.now=now; this.neighbors=neighbors; }
    }
    String name();
    /** Wire code carried in cluster heartbeats so phones running different strategies never mix affiliations. */
    int code();
    int metric(Inputs inputs);
    /** Election after settling. Null means "not decided yet; ask again next iteration" (iterative strategies). */
    String elect(View view);
    /** Re-affiliation while healthy; null keeps the current head. The controller enforces the stability hold. */
    String maintain(View view);
    /** Legacy single-shot choice kept for the custom baseline and its Phase 8 tests. */
    String choose(List<Candidate> candidates);
}
