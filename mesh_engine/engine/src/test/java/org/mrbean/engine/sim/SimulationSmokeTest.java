package org.mrbean.engine.sim;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

/** Fast always-on checks that the evaluation simulator is deterministic and its invariants hold. */
public final class SimulationSmokeTest {
    static MeshSimulator.Config small(long seed) { MeshSimulator.Config c=new MeshSimulator.Config(); c.seed=seed; c.survivors=10; c.shelters=3; c.durationMin=50; c.rescuerArrivalMin=15; c.sosCount=2; c.area=400; return c; }
    @Test public void sameSeedSameResultsAndMeshNeverWorseThanDirectOnlyBaseline() throws Exception {
        MeshSimulator a=new MeshSimulator(small(7)),b=new MeshSimulator(small(7)); a.run(); b.run();
        Map<String,Object> ra=a.dataResults(),rb=b.dataResults(); assertEquals(ra.toString(),rb.toString());
        MeshSimulator.Config direct=small(7); direct.relay=false; MeshSimulator d=new MeshSimulator(direct); d.run(); Map<String,Object> rd=d.dataResults();
        assertTrue(ra+" vs "+rd,(Double)ra.get("coverage")>=(Double)rd.get("coverage")); assertTrue((Double)ra.get("coverage")>0); assertTrue((Long)ra.get("sync_sessions")>0);
    }
    @Test public void everyStrategyFormsHeadsAndCoordinationNeverIncreasesProbesAboveBaseline() throws Exception {
        MeshSimulator.Config c=small(3); c.data=false; c.scenario="PARTITION"; c.durationMin=30; MeshSimulator sim=new MeshSimulator(c); sim.run();
        for(Map<String,Object> s:sim.strategyResults()) { assertTrue(s.toString(),(Double)s.get("mean_heads")>0); assertTrue(s.toString(),(Double)s.get("probes_per_node_hour")<=60.5); }
    }
}
