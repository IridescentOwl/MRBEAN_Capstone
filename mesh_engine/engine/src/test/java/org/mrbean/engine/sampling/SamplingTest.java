package org.mrbean.engine.sampling;
import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
public final class SamplingTest {
    @Test public void intervalsSkipCatchupAndOverlap() { ObservationClock c=new ObservationClock(60000); c.start(0); assertFalse(c.due(59999)); assertTrue(c.due(60000)); assertFalse(c.due(120000)); c.completed(); assertTrue(c.due(300000)); c.completed(); assertFalse(c.due(300001)); assertTrue(c.due(360000)); }
    @Test public void stopAndRestart() { ObservationClock c=new ObservationClock(10); c.start(0); c.stop(); assertFalse(c.due(100)); c.start(100); assertFalse(c.due(109)); assertTrue(c.due(110)); }
    @Test public void cachedFixAgeUsesElapsedNotWall() { Observation.Fix f=new Observation.Fix(1,2,100,90000,10); assertTrue(text(new Observation(100000,100,50,false,f,"CACHED")).contains("\"fixAgeMillis\":90")); String reused=text(new Observation(1,200,50,false,f,"CACHED")); assertTrue(reused.contains("\"fixAgeMillis\":190")); assertTrue(reused.contains("\"fixTimeMillis\":90000")); }
    @Test public void unavailableIsNull() { String s=text(new Observation(0,1,null,false,null,"PERMISSION_DENIED")); assertTrue(s.contains("\"location\":null")); assertTrue(s.contains("\"batteryPercent\":null")); }
    @Test public void futureElapsedFixRejected() { assertNull(new Observation(0,1,0,false,new Observation.Fix(0,0,1,0,2),"CACHED").fix); }
    @Test(expected=IllegalArgumentException.class) public void invalidCoordinatesRejected() { new Observation.Fix(91,0,1,1,1); }
    private String text(Observation o) { return new String(o.encode(),StandardCharsets.UTF_8); }
}
