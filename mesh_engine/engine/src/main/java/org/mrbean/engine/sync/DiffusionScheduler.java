package org.mrbean.engine.sync;
import java.util.*;
/** Fresh independent delay per cycle; no backlog/catch-up; sorted round-robin peer rotation. */
public final class DiffusionScheduler {
    public interface RandomSource { int below(int exclusive); }
    private final RandomSource random; private long next,urgentAfter; private String previous;
    public DiffusionScheduler(RandomSource random,long now) { this.random=random; next=now+delay(); }
    private long delay() { int value=random.below(60001); if(value<0||value>60000) throw new IllegalArgumentException("RANDOM_BOUNDS"); return 120000L+value; }
    public String due(long now,Collection<String> available,boolean busy,boolean urgent) {
        if(urgent) { if(now<urgentAfter||busy) return null; urgentAfter=now+5000; }
        else { if(now<next) return null; next=now+delay(); if(busy) return null; }
        if(available.isEmpty()) return null;
        List<String> peers=new ArrayList<>(available); Collections.sort(peers); String chosen=peers.get(0);
        if(previous!=null) for(String peer:peers) if(peer.compareTo(previous)>0) { chosen=peer; break; }
        previous=chosen; return chosen;
    }
    public long nextAt() { return next; }
}
