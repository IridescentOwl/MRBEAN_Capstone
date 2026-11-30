package org.mrbean.engine.sim;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

/** Model verification (docs/evaluation/methodology.md, "Verification"): each test checks one stated property of the
 * simulator against a hand-computed expectation on a tiny controlled topology. */
public final class SimulatorVerificationTest {
    /** Tiny flood instance with everything static and the rescuer parked far away unless a test moves it. */
    static MeshSimulator.Config tiny(int survivors) {
        MeshSimulator.Config c=new MeshSimulator.Config(); c.seed=11; c.survivors=survivors; c.shelters=1; c.moverFraction=0; c.sosCount=0; c.durationMin=20; c.rescuerArrivalMin=1000; c.wifi=false; c.area=400; return c;
    }
    static void place(MeshSimulator sim,int index,double x,double y) { MeshSimulator.Node n=sim.nodes.get(index); n.x=x; n.y=y; n.tx=x; n.ty=y; }
    static MeshSimulator.Link link(MeshSimulator sim,int a,int b) { return sim.links.get(Math.min(a,b)+":"+Math.max(a,b)); }

    @Test public void linkExistsExactlyWithinRangeAndConfirmsAfterSetupDelay() throws Exception {
        MeshSimulator sim=new MeshSimulator(tiny(3)); place(sim,0,100,100); place(sim,1,139,100); place(sim,2,100,141);
        sim.advanceTo(0); assertNotNull("39 m <= 40 m BLE range",link(sim,0,1)); assertNull("41 m > 40 m",link(sim,0,2)); assertFalse(link(sim,0,1).up);
        sim.advanceTo(sim.cfg.bleSetupMs-1000); assertFalse("not before setup delay",link(sim,0,1).up);
        sim.advanceTo(sim.cfg.bleSetupMs); assertTrue("confirmed exactly at setup delay",link(sim,0,1).up);
        place(sim,1,141,100); sim.advanceTo(sim.cfg.bleSetupMs+1000); assertNull("moving out of range tears the link down",link(sim,0,1));
    }
    @Test public void wifiDirectOnlyBeyondBleRangeAndOneGroupPerPhone() throws Exception {
        MeshSimulator.Config c=tiny(3); c.wifi=true; MeshSimulator sim=new MeshSimulator(c); place(sim,0,100,100); place(sim,1,160,100); place(sim,2,40,100);
        sim.advanceTo(0); assertEquals("WIFI_DIRECT",link(sim,0,1).transport); assertNull("phone 0 already in a Wi-Fi Direct group",link(sim,0,2));
    }
    @Test public void transferTimeFollowsTheStatedLinkModel() throws Exception {
        MeshSimulator sim=new MeshSimulator(tiny(2)); place(sim,0,100,100); place(sim,1,120,100);
        sim.advanceTo(sim.cfg.bleSetupMs); MeshSimulator.Link l=link(sim,0,1); assertTrue(l.up);
        // The confirmation triggers an urgent sync: the first event on the link is an OPEN of known size.
        MeshSimulator.Event first=null; for(MeshSimulator.Event e:sim.events) if(!e.control&&(first==null||e.compareTo(first)<0)) first=e;
        assertNotNull(first); long expected=sim.cfg.bleSetupMs+sim.cfg.bleOverheadMs+(long)Math.ceil((first.bytes.length+sim.cfg.framingBytes)*1000.0/sim.cfg.bleBytesPerSecond);
        assertEquals(expected,first.time);
    }
    @Test public void moversRespectSpeedAndStaticSurvivorsNeverMove() throws Exception {
        MeshSimulator.Config c=tiny(20); c.shelters=4; c.moverFraction=0.5; c.data=false; c.area=800; MeshSimulator sim=new MeshSimulator(c);
        double[][] last=new double[sim.nodes.size()][]; for(MeshSimulator.Node n:sim.nodes) last[n.index]=new double[]{n.x,n.y};
        for(long t=0;t<=600000;t+=1000) { sim.advanceTo(t);
            for(MeshSimulator.Node n:sim.nodes) { if(n.rescuer) continue; double step=Math.hypot(n.x-last[n.index][0],n.y-last[n.index][1]);
                if(n.mover) assertTrue("speed <= 1.2 m/s",step<=1.2+1e-9); else assertEquals(0,step,0); last[n.index]=new double[]{n.x,n.y}; } }
    }
    /** A (origin) -- 30 m -- B -- 30 m -- rescuer stop; A is 60 m from the rescuer (beyond 40 m BLE, Wi-Fi off). */
    MeshSimulator relayLine(boolean relay) throws Exception {
        MeshSimulator.Config c=tiny(2); c.relay=relay; c.sosCount=1; c.rescuerArrivalMin=6; c.durationMin=20; MeshSimulator sim=new MeshSimulator(c);
        place(sim,0,100,100); place(sim,1,130,100); sim.nodes.get(0).sosAt=60000; sim.nodes.get(1).sosAt=-1;
        sim.rescuerPath.clear(); sim.rescuerPath.add(new double[]{160,100,0}); sim.rescuerPath.add(new double[]{160,100,600}); sim.rescuerPath.add(new double[]{400,400,0});
        sim.run(); return sim;
    }
    @Test public void storeCarryForwardDeliversOriginSosThroughRelayWithExactSender() throws Exception {
        MeshSimulator sim=relayLine(true); Map<String,Object> r=sim.dataResults();
        assertEquals(1,r.get("sos_attempted")); assertEquals(1,r.get("sos_delivered")); assertEquals("rescuer stored it from B, not from A",1,r.get("sos_delivered_via_relay"));
        assertEquals("both survivors reached",1.0,(Double)r.get("coverage"),0); assertEquals("rescuer met only B",0.5,(Double)r.get("rescuer_contacted_fraction"),0);
    }
    @Test public void directOnlyBaselineNeverRelaysAndCannotReachTheFarOrigin() throws Exception {
        MeshSimulator sim=relayLine(false); Map<String,Object> r=sim.dataResults();
        assertEquals(0,r.get("sos_delivered")); assertEquals(0.5,(Double)r.get("coverage"),0);
        for(MeshSimulator.Node n:sim.nodes) if(!n.rescuer) for(org.mrbean.engine.records.Envelope e:n.repo.records()) assertEquals("survivor stores only its own records","SIM_"+n.index,e.source.label);
        assertEquals("no survivor downloads records it must reject (fair baseline)",0,r.get("invalid_rejections"));
        MeshSimulator.Config full=SimulationSmokeTest.small(4); full.relay=false; MeshSimulator big=new MeshSimulator(full); big.run(); assertEquals(0,big.dataResults().get("invalid_rejections"));
    }
    @Test public void metricsAreBoundedAndOrderedOnAFullScenario() throws Exception {
        MeshSimulator.Config c=SimulationSmokeTest.small(5); MeshSimulator sim=new MeshSimulator(c); sim.run(); Map<String,Object> r=sim.dataResults();
        for(String k:new String[]{"coverage","rescuer_contacted_fraction","coverage_fresh_30min","sos_delivery_ratio","sync_complete_fraction"}) { double v=(Double)r.get(k); assertTrue(k+"="+v,Double.isNaN(v)||v>=0&&v<=1); }
        int attempted=(Integer)r.get("sos_attempted"),stored=(Integer)r.get("sos_stored"),delivered=(Integer)r.get("sos_delivered"),relayed=(Integer)r.get("sos_delivered_via_relay");
        assertTrue(r.toString(),relayed<=delivered&&delivered<=stored&&stored<=attempted); assertEquals(attempted,stored+(Integer)r.get("sos_store_failures"));
        assertTrue((Double)r.get("coverage")>=(Double)r.get("coverage_fresh_30min"));
        for(Map<String,Object> s:sim.strategyResults()) assertEquals("presence-based node-hours",c.survivors*c.durationMin/60.0,(Double)s.get("node_hours"),1e-9);
    }
    /** Paired analysis relies on common random numbers: protocol variants must not change geography or movement. */
    @Test public void protocolVariantsShareIdenticalGeographyAndMovementPerSeed() throws Exception {
        MeshSimulator.Config base=SimulationSmokeTest.small(9); base.moverFraction=0.4; base.durationMin=30;
        List<MeshSimulator.Config> variants=new ArrayList<>(); variants.add(base);
        MeshSimulator.Config c=base.copy(); c.relay=false; variants.add(c); c=base.copy(); c.hybrid=false; variants.add(c); c=base.copy(); c.storeCap=15; variants.add(c); c=base.copy(); c.wifi=false; variants.add(c); c=base.copy(); c.rescuerStops=3; variants.add(c);
        List<String> traces=new ArrayList<>();
        for(MeshSimulator.Config v:variants) { MeshSimulator sim=new MeshSimulator(v); StringBuilder trace=new StringBuilder();
            for(long t=0;t<=v.durationMin*60000L;t+=60000) { sim.advanceTo(t); for(MeshSimulator.Node n:sim.nodes) if(!n.rescuer) trace.append(String.format(Locale.ROOT,"%.3f,%.3f;",n.x,n.y)); }
            traces.add(trace.toString()); }
        for(int i=1;i<traces.size();i++) assertEquals("variant "+i+" changed survivor trajectories",traces.get(0),traces.get(i));
    }
    /** MOBIC input: one sample per heartbeat round, Mrel = 20 log10(d_old/d_new); mobility = round(E[Mrel^2] * 20). */
    @Test public void mobicMobilitySampleMatchesHandComputedReceivedPowerRatio() throws Exception {
        MeshSimulator.Config c=tiny(2); c.data=false; MeshSimulator sim=new MeshSimulator(c); place(sim,0,100,100); place(sim,1,110,100);
        sim.advanceTo(60000); MeshSimulator.Node a=sim.nodes.get(0); assertEquals("static neighbours: no relative mobility",0,a.mobility());
        place(sim,1,120,100); // distance 10 m -> 20 m: Mrel = 20 log10(10/20) = -6.0206 dB, mobility = round(36.248 * 20) = 725
        int observed=0; for(long t=61000;t<=61000+ClusterController_HEARTBEAT;t+=1000) { sim.advanceTo(t); observed=Math.max(observed,a.mobility()); }
        assertEquals(725,observed);
        int after=0; for(long t=62000+ClusterController_HEARTBEAT;t<=62000+3*ClusterController_HEARTBEAT;t+=1000) { sim.advanceTo(t); after=a.mobility(); }
        assertEquals("no further movement: next round's sample is 0",0,after);
    }
    static final long ClusterController_HEARTBEAT=org.mrbean.engine.cluster.ClusterController.HEARTBEAT;
    @Test public void medianAndPercentileHelpers() {
        assertEquals(2.5,MeshSimulator.median(Arrays.asList(1L,2L,3L,4L)),0); assertEquals(3,MeshSimulator.median(Arrays.asList(1L,3L,9L)),0); assertTrue(Double.isNaN(MeshSimulator.median(Collections.<Long>emptyList())));
        List<Long> ten=new ArrayList<>(); for(long i=1;i<=10;i++) ten.add(i); assertEquals(9,MeshSimulator.percentile(ten,90),0); assertEquals(10,MeshSimulator.percentile(ten,100),0); assertEquals(1,MeshSimulator.percentile(ten,1),0);
    }
}
