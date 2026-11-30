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
    Envelope created() throws Exception {return SosEvent.create(source,1,"TEST_ONLY private help location".getBytes(java.nio.charset.StandardCharsets.UTF_8),signing,origin.getPublic(),recipient.getPublic());}
    Envelope closed(Envelope event) throws Exception {return SosEvent.close(event,source,2,signing,origin.getPublic(),recipient.getPublic(),null);}
    @Test public void directOriginAlertsOnceAcrossReconnectAndRestart() throws Exception {Settings store=new Settings(); Envelope event=created(); assertTrue(NeighborSosAlerts.accept(store,source.fingerprint,event,Arrays.asList(event)).notify); assertFalse(NeighborSosAlerts.accept(store,source.fingerprint,event,Arrays.asList(event)).notify); assertEquals(1,NeighborSosAlerts.inspect(store).active); assertFalse(store.value.contains("private help")); assertFalse(NeighborSosAlerts.inspect(store).summary.contains("private help location"));}
    @Test public void relayCannotClaimAnotherOriginIsNearby() throws Exception {Envelope event=created(); Settings store=new Settings(); assertThrows(IllegalArgumentException.class,()->NeighborSosAlerts.accept(store,"foreign-peer",event,Arrays.asList(event))); assertNull(store.value); assertTrue(NeighborSosAlerts.ownAnnouncements("foreign-peer",Arrays.asList(event)).isEmpty());}
    @Test public void closedBeforeActiveNeverAlertsAndOldCopyCannotReopen() throws Exception {Settings store=new Settings(); Envelope event=created(),closure=closed(event); assertFalse(NeighborSosAlerts.accept(store,source.fingerprint,closure,Arrays.asList(closure)).notify); NeighborSosAlerts.Update old=NeighborSosAlerts.accept(store,source.fingerprint,event,Arrays.asList(event)); assertFalse(old.notify); assertEquals(0,old.active);}
    @Test public void SyncedClosureCancelsExistingAlertWithoutCreatingNewOne() throws Exception {Settings store=new Settings(); Envelope event=created(),closure=closed(event); NeighborSosAlerts.accept(store,source.fingerprint,event,Arrays.asList(event)); NeighborSosAlerts.Update update=NeighborSosAlerts.reconcile(store,Arrays.asList(event,closure)); assertFalse(update.notify); assertEquals(0,update.active); assertTrue(update.summary.contains("CLOSED"));}
    @Test public void ownAnnouncementsPreferClosureAndNeverRelayForeignEvent() throws Exception {Envelope event=created(),closure=closed(event); List<Envelope> records=NeighborSosAlerts.ownAnnouncements(source.fingerprint,Arrays.asList(closure,event)); assertEquals(1,records.size()); assertTrue(SosEvent.parse(records.get(0)).closed);}
    @Test public void sqliteInboxSurvivesReopenAndClosureRemainsClosed() throws Exception {
        java.nio.file.Path path=java.nio.file.Files.createTempFile("neighbor-sos",".sqlite"); Envelope event=created(),closure=closed(event);
        try {
            try(org.mrbean.engine.storage.RecordRepository repo=new org.mrbean.engine.storage.RecordRepository(new org.mrbean.engine.storage.JdbcDatabase(path),Crypto::validate)) {
                NeighborSosAlerts.Settings settings=settings(repo); repo.insert(event); assertTrue(NeighborSosAlerts.accept(settings,source.fingerprint,event,repo.records()).notify);
                repo.insert(closure); assertEquals(0,NeighborSosAlerts.reconcile(settings,repo.records()).active);
            }
            try(org.mrbean.engine.storage.RecordRepository repo=new org.mrbean.engine.storage.RecordRepository(new org.mrbean.engine.storage.JdbcDatabase(path),Crypto::validate)) {assertFalse(NeighborSosAlerts.accept(settings(repo),source.fingerprint,event,repo.records()).notify); assertEquals(0,NeighborSosAlerts.inspect(settings(repo)).active);}
        } finally {java.nio.file.Files.deleteIfExists(path);}
    }
    private NeighborSosAlerts.Settings settings(org.mrbean.engine.storage.RecordRepository repo) {return new NeighborSosAlerts.Settings(){public String read(){return repo.setting("neighbor-test");} public void write(String value){repo.setting("neighbor-test",value);}};}
}
