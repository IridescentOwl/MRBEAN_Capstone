package org.mrbean.engine.delivery;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.*;

/** G2/G5 probe policy with injected time. Deterministic; no network. */
public final class ProbeCoordinatorTest {
    static final String HEAD="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",OTHER="bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    final int[] saved={-1}; final String[] episode={null};
    ProbeCoordinator coordinator(int failures,String previous,int jitter) { ProbeCoordinator p=new ProbeCoordinator(failures,previous,(count,e)->{ saved[0]=count; episode[0]=e; },()->jitter); p.configure(true); return p; }
    long attempt(ProbeCoordinator p,long now,DeliveryAdapter.ProbeOutcome outcome) { p.started(now); p.completed(now+100,outcome); return now; }
    ProbeCoordinator.Status accepted(long progress) throws IOException { ProbeCoordinator head=coordinator(0,null,0); head.started(0); head.completed(1000,DeliveryAdapter.ProbeOutcome.TIMEOUT); return ProbeCoordinator.parse(head.status(1000+progress,true,3)); }
    @Test public void failedCountPersistsAcrossRestartAndNetworkAppearanceDoesNotReset() {
        ProbeCoordinator p=coordinator(0,null,0); long now=0;
        for(int i=0;i<4;i++) { assertTrue(p.due(now,false,HEAD)); attempt(p,now,DeliveryAdapter.ProbeOutcome.NETWORK_UNAVAILABLE); now+=ProbeCoordinator.INTERVAL; }
        assertEquals(4,saved[0]); String before=episode[0];
        ProbeCoordinator restarted=coordinator(saved[0],episode[0],0); restarted.networkAppeared(); assertEquals(4,restarted.failures());
        attempt(restarted,0,DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE); assertEquals(5,saved[0]); assertEquals(before,episode[0]);
        attempt(restarted,ProbeCoordinator.INTERVAL,DeliveryAdapter.ProbeOutcome.SUCCESS); assertEquals(0,saved[0]); assertNotEquals(before,episode[0]); assertTrue(restarted.gatewayAvailable(ProbeCoordinator.INTERVAL+100+ProbeCoordinator.GATEWAY_FRESH)); assertFalse(restarted.gatewayAvailable(ProbeCoordinator.INTERVAL+101+ProbeCoordinator.GATEWAY_FRESH));
    }
    @Test public void authAndServiceOutcomesAreClassifiedAndCountedAsFailedChecks() {
        assertEquals(DeliveryAdapter.ProbeOutcome.TIMEOUT,HttpDeliveryAdapter.classify(new java.net.SocketTimeoutException()));
        assertEquals(DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE,HttpDeliveryAdapter.classify(new java.net.ConnectException()));
        assertEquals(DeliveryAdapter.ProbeOutcome.NETWORK_UNAVAILABLE,HttpDeliveryAdapter.classify(new java.net.UnknownHostException()));
        ProbeCoordinator p=coordinator(0,null,0); attempt(p,0,DeliveryAdapter.ProbeOutcome.AUTH_REJECTED); assertEquals(1,p.failures()); assertTrue(p.diagnostics(1,false,HEAD).contains("AUTH_REJECTED"));
    }
    @Test public void fixedStartToStartCadenceNoOverlapNoCatchUpBurst() {
        ProbeCoordinator p=coordinator(0,null,0); assertTrue(p.due(0,true,HEAD)); p.started(0); assertFalse("in flight",p.due(70000,true,HEAD));
        p.completed(9000,DeliveryAdapter.ProbeOutcome.TIMEOUT); assertFalse(p.due(59999,true,HEAD)); assertTrue(p.due(60000,true,HEAD)); p.started(60000); p.completed(60100,DeliveryAdapter.ProbeOutcome.TIMEOUT);
        assertTrue(p.due(1000000,true,HEAD)); p.started(1000000); p.completed(1000100,DeliveryAdapter.ProbeOutcome.TIMEOUT); assertFalse("one probe after a long gap, no burst",p.due(1000200,true,HEAD));
    }
    @Test public void headKeepsProbingAfterTenFailures() { ProbeCoordinator p=coordinator(25,null,0); assertTrue(p.due(0,true,HEAD)); }
    @Test public void followerPausesOnlyWhileFreshAcceptedHeadCoverageThenStaggersRecovery() throws IOException {
        ProbeCoordinator p=coordinator(0,null,3000); long now=0;
        for(int i=0;i<ProbeCoordinator.BUDGET;i++) { assertTrue(p.due(now,false,HEAD)); attempt(p,now,DeliveryAdapter.ProbeOutcome.NETWORK_UNAVAILABLE); now+=ProbeCoordinator.INTERVAL; }
        assertTrue("exhausted but uncovered keeps bounded recovery",p.due(now,false,HEAD));
        p.coordination(HEAD,accepted(5000),now); assertFalse("covered by current head",p.due(now,false,HEAD)); assertTrue(p.diagnostics(now,false,HEAD).contains("PAUSED_COVERED"));
        ProbeCoordinator other=coordinator(ProbeCoordinator.BUDGET,null,0); other.coordination(HEAD,accepted(5000),0); assertTrue("coverage from a node that is not the current head does not count",other.due(0,false,OTHER));
        ProbeCoordinator lagging=coordinator(ProbeCoordinator.BUDGET,null,0); lagging.coordination(HEAD,accepted(89000),0); assertFalse(lagging.due(0,false,HEAD)); assertTrue("fresh heartbeat but stale probe progress resumes recovery",lagging.due(1001,false,HEAD));
        long stale=now+ProbeCoordinator.COORDINATION_STALE+1; assertFalse(p.due(stale-1,false,HEAD)); assertFalse("jitter staggers recovery",p.due(stale,false,HEAD)); assertTrue(p.due(stale+3000,false,HEAD));
    }
    @Test public void headWithoutEndpointCannotAcceptResponsibilityAndNetworkHintAllowsOneCoveredProbe() throws IOException {
        ProbeCoordinator unconfigured=new ProbeCoordinator(0,null,(c,e)->{},()->0); assertFalse(unconfigured.due(0,true,HEAD));
        ProbeCoordinator.Status status=ProbeCoordinator.parse(unconfigured.status(0,true,1)); assertFalse(status.accepted);
        ProbeCoordinator p=coordinator(ProbeCoordinator.BUDGET,null,0); p.coordination(HEAD,status,0); assertTrue("unaccepted coverage never pauses",p.due(0,false,HEAD));
        ProbeCoordinator covered=coordinator(ProbeCoordinator.BUDGET,null,0); covered.coordination(HEAD,accepted(0),0); assertFalse(covered.due(0,false,HEAD)); covered.networkAppeared(); assertTrue(covered.due(1,false,HEAD)); covered.started(1); covered.completed(2,DeliveryAdapter.ProbeOutcome.TIMEOUT); assertEquals(ProbeCoordinator.BUDGET+1,covered.failures());
    }
    @Test public void coordinationReplayAndMalformedStatusRejected() throws IOException {
        ProbeCoordinator head=coordinator(0,null,0); head.started(0); head.completed(10,DeliveryAdapter.ProbeOutcome.TIMEOUT); byte[] first=head.status(20,true,1); head.started(60000); head.completed(60010,DeliveryAdapter.ProbeOutcome.TIMEOUT); byte[] second=head.status(60020,true,1);
        ProbeCoordinator follower=coordinator(0,null,0); follower.coordination(HEAD,ProbeCoordinator.parse(second),60020);
        try { follower.coordination(HEAD,ProbeCoordinator.parse(first),60030); fail("replay accepted"); } catch(IOException expected) { assertEquals("COORDINATION_REPLAY",expected.getMessage()); }
        byte[] malformed=second.clone(); malformed[0]=41; assertThrows(IOException.class,()->ProbeCoordinator.parse(malformed));
        byte[] trailing=Arrays.copyOf(second,second.length+1); assertThrows(IOException.class,()->ProbeCoordinator.parse(trailing));
    }
}
