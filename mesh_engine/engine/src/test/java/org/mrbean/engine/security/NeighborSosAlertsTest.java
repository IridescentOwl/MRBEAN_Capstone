package org.mrbean.engine.security;
import org.junit.*;
import static org.junit.Assert.*;
import org.mrbean.engine.records.*;
import java.security.*;
import java.util.*;
public class NeighborSosAlertsTest {
    static KeyPair signing,origin,recipient; static SourceStream source;
    static class Settings implements NeighborSosAlerts.Settings {String value; public String read(){return value;} public void write(String value){this.value=value;}}
    @BeforeClass public static void keys() throws Exception {signing=Crypto.rsa();origin=Crypto.rsa();recipient=Crypto.rsa();source=new SourceStream("TEST_ONLY_A",Crypto.fingerprint(signing.getPublic()),"g");}
    Envelope created(long sequence) throws Exception {return SosEvent.create(source,sequence,"{\"batteryPercent\":40,\"location\":{\"latitude\":13.08}}".getBytes(java.nio.charset.StandardCharsets.UTF_8),signing,origin.getPublic(),recipient.getPublic());}

    @Test public void directOriginNotifiesOnceAndCountsEveryAlertAcrossRestart() throws Exception {
        Settings inbox=new Settings(); Envelope event=created(1);
        assertTrue(NeighborSosAlerts.accept(inbox,source.fingerprint,event).notify);
        for(int i=0;i<4;i++) assertFalse(NeighborSosAlerts.accept(inbox,source.fingerprint,event).notify);
        NeighborSosAlerts.Update view=NeighborSosAlerts.inspect(inbox); assertEquals(1,view.events); assertTrue(view.summary.contains("alertsReceived=5"));
        Settings reopened=new Settings(); reopened.value=inbox.value; assertFalse(NeighborSosAlerts.accept(reopened,source.fingerprint,event).notify);
        assertFalse(inbox.value.contains("13.08")); assertFalse(view.summary.contains("13.08"));
    }
    @Test public void relayCannotClaimAnotherOriginIsNearby() throws Exception {
        Envelope event=created(1); Settings inbox=new Settings();
        assertThrows(IllegalArgumentException.class,()->NeighborSosAlerts.accept(inbox,"foreign-peer",event)); assertNull(inbox.value);
        // A relay holding someone else's SOS never alerts its own neighbors about it.
        assertTrue(NeighborSosAlerts.plan(new Settings(),"foreign-peer",Arrays.asList(event),new HashMap<>(),0).due.isEmpty());
    }
    @Test public void ownSosGetsExactlyTheFixedNumberOfAlertsAtTheFixedInterval() throws Exception {
        Settings sent=new Settings(); Envelope event=created(1); List<Envelope> records=Arrays.asList(event); Map<String,Long> nextAt=new HashMap<>();
        long now=1000; int alerts=0;
        while(true) {
            NeighborSosAlerts.Plan plan=NeighborSosAlerts.plan(sent,source.fingerprint,records,nextAt,now);
            if(plan.due.isEmpty()) { assertEquals(Long.MAX_VALUE,plan.nextCheck); break; }
            assertEquals(event.id(),plan.due.get(0).id()); alerts++;
            NeighborSosAlerts.sent(sent,Collections.singletonList(event.id())); nextAt.put(event.id(),now+NeighborSosAlerts.ALERT_INTERVAL_MS);
            // Not due again before the interval has passed.
            assertTrue(NeighborSosAlerts.plan(sent,source.fingerprint,records,nextAt,now+NeighborSosAlerts.ALERT_INTERVAL_MS-1).due.isEmpty());
            now+=NeighborSosAlerts.ALERT_INTERVAL_MS;
            assertTrue("never more than the fixed count",alerts<=NeighborSosAlerts.ALERTS);
        }
        assertEquals(NeighborSosAlerts.ALERTS,alerts); assertEquals(NeighborSosAlerts.ALERTS,NeighborSosAlerts.sentCount(sent,event.id()));
        // Extra "sent" calls cannot push the count past the limit.
        NeighborSosAlerts.sent(sent,Collections.singletonList(event.id())); assertEquals(NeighborSosAlerts.ALERTS,NeighborSosAlerts.sentCount(sent,event.id()));
    }
    @Test public void countSurvivesRestartAndEachSosHasItsOwnSchedule() throws Exception {
        Settings sent=new Settings(); Envelope first=created(1),second=created(2); List<Envelope> records=Arrays.asList(first,second);
        NeighborSosAlerts.sent(sent,Arrays.asList(first.id(),first.id(),first.id()));
        // After a restart the in-memory times are gone: both are due now, but the first only has 2 alerts left.
        NeighborSosAlerts.Plan plan=NeighborSosAlerts.plan(sent,source.fingerprint,records,new HashMap<>(),0);
        assertEquals(2,plan.due.size()); assertEquals(3,NeighborSosAlerts.sentCount(sent,first.id())); assertEquals(0,NeighborSosAlerts.sentCount(sent,second.id()));
    }
    @Test public void sqliteInboxAndCountsSurviveReopen() throws Exception {
        java.nio.file.Path path=java.nio.file.Files.createTempFile("neighbor-sos",".sqlite"); Envelope event=created(1);
        try {
            try(org.mrbean.engine.storage.RecordRepository repo=new org.mrbean.engine.storage.RecordRepository(new org.mrbean.engine.storage.JdbcDatabase(path),Crypto::validate)) {
                repo.insert(event); assertTrue(NeighborSosAlerts.accept(settings(repo,"inbox"),source.fingerprint,event).notify); NeighborSosAlerts.sent(settings(repo,"sent"),Collections.singletonList(event.id()));
            }
            try(org.mrbean.engine.storage.RecordRepository repo=new org.mrbean.engine.storage.RecordRepository(new org.mrbean.engine.storage.JdbcDatabase(path),Crypto::validate)) {
                assertFalse(NeighborSosAlerts.accept(settings(repo,"inbox"),source.fingerprint,event).notify); assertEquals(1,NeighborSosAlerts.inspect(settings(repo,"inbox")).events);
                assertEquals(1,NeighborSosAlerts.sentCount(settings(repo,"sent"),event.id()));
            }
        } finally {java.nio.file.Files.deleteIfExists(path);}
    }
    @Test public void oldInboxRowsAreIgnored() {
        Settings inbox=new Settings(); inbox.value=String.join("",Collections.nCopies(64,"a"))+" "+String.join("",Collections.nCopies(64,"b"))+" ACTIVE\n";
        assertEquals(0,NeighborSosAlerts.inspect(inbox).events);
    }
    private NeighborSosAlerts.Settings settings(org.mrbean.engine.storage.RecordRepository repo,String name) {return new NeighborSosAlerts.Settings(){public String read(){return repo.setting(name);} public void write(String value){repo.setting(name,value);}};}
}
