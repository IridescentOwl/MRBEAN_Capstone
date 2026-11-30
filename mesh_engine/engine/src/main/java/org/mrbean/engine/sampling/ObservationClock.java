package org.mrbean.engine.sampling;
/** Monotonic sampling gate: skip missed ticks; never overlap observations. */
public final class ObservationClock {
    private final long interval; private boolean active,busy; private long next;
    public ObservationClock(long interval) { if(interval<1) throw new IllegalArgumentException(); this.interval=interval; }
    public synchronized void start(long now) { if(!active) { active=true; next=now+interval; } }
    public synchronized boolean due(long now) { if(!active||busy||now<next) return false; busy=true; next=now+interval; return true; }
    public synchronized void completed() { busy=false; }
    public synchronized void stop() { active=false; }
}
