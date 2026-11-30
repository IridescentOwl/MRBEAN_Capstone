package org.mrbean.engine.sync;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.security.SosEvent;
import org.mrbean.engine.storage.*;
import java.security.*;
import java.nio.file.Path;
import java.util.*;
/** Real signed envelopes + on-disk transactional SQLite, not Android hardware evidence. */
public final class PersistentSyncTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private ChecklistSync.Store store(RecordRepository repo) { return new ChecklistSync.Store() {
        public List<Envelope> records() { return repo.records(); } public Envelope find(String id) { return repo.find(id); } public RecordRepository.Result insert(Envelope record) { return repo.insert(record); }
    }; }
    private void exchange(ChecklistSync a,ChecklistSync b,long now) {
        ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(a.start("b",now)); int operations=0;
        while(!queue.isEmpty()) { assertTrue(++operations<1000); ChecklistSync.Outbound packet=queue.remove(); queue.addAll(packet.peer.equals("b")?b.receive("a",packet.bytes,now):a.receive("b",packet.bytes,now)); }
        assertFalse(a.busy()); assertFalse(b.busy());
    }
    @Test public void protectedSosAndStandaloneClosurePropagateAcrossPersistentRelays() throws Exception {
        KeyPair signer=Crypto.rsa(),origin=Crypto.rsa(),recipient=Crypto.rsa(),issuer=Crypto.rsa(); SourceStream source=new SourceStream("SOS_A",Crypto.fingerprint(signer.getPublic()),"g");
        Envelope created=SosEvent.create(source,1,"TEST_ONLY private help".getBytes(java.nio.charset.StandardCharsets.UTF_8),signer,origin.getPublic(),recipient.getPublic());
        Envelope closed=SosEvent.close(created,source,2,signer,origin.getPublic(),recipient.getPublic(),null);
        Path path=folder.newFile("relay-sos.sqlite").toPath();
        try(RecordRepository a=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),r->SosEvent.validate(r,issuer.getPublic(),recipient.getPublic())); RecordRepository b=new RecordRepository(new JdbcDatabase(path),r->SosEvent.validate(r,issuer.getPublic(),recipient.getPublic()))) {
            assertTrue(a.insert(closed).durable()); exchange(new ChecklistSync("a",store(a)),new ChecklistSync("b",store(b)),0); assertTrue(SosEvent.inventory(b.records()).contains("CLOSED"));
            assertTrue(a.insert(created).durable()); exchange(new ChecklistSync("a",store(a)),new ChecklistSync("b",store(b)),31000); assertEquals(2,b.count()); assertTrue(SosEvent.inventory(b.records()).contains("CLOSED")); assertFalse(b.diagnostics().contains("private help"));
        }
        try(RecordRepository b=new RecordRepository(new JdbcDatabase(path),r->SosEvent.validate(r,issuer.getPublic(),recipient.getPublic()))) {assertEquals(2,b.count()); assertTrue(SosEvent.inventory(b.records()).contains("CLOSED"));}
    }
    @Test public void encryptedSqliteCommitFailureAndRestartRepairPreserveIdsAndCounters() throws Exception {
        Path aPath=folder.newFile("a.sqlite").toPath(),bPath=folder.newFile("b.sqlite").toPath(); KeyPair signerA=Crypto.rsa(),signerB=Crypto.rsa(),origin=Crypto.rsa(),recipient=Crypto.rsa();
        List<String> expected;
        try(RecordRepository a=new RecordRepository(new JdbcDatabase(aPath),Crypto::validate); RecordRepository b=new RecordRepository(new JdbcDatabase(bPath),Crypto::validate)) {
            SourceStream sourceA=a.localSource("LAB_A",Crypto.fingerprint(signerA.getPublic())),sourceB=b.localSource("LAB_B",Crypto.fingerprint(signerB.getPublic()));
            for(int n=0;n<12;n++) assertTrue(a.generate(sourceA,(stream,sequence)->{ try { return Crypto.seal(stream,sequence,Envelope.Kind.ROUTINE,new byte[]{1,2,3},signerA,origin.getPublic(),recipient.getPublic()); } catch(GeneralSecurityException failure) { throw new IllegalArgumentException(failure); } }).durable());
            assertTrue(b.insert(Crypto.seal(sourceB,103,Envelope.Kind.ROUTINE,new byte[]{4},signerB,origin.getPublic(),recipient.getPublic())).durable()); assertTrue(b.insert(Crypto.seal(sourceB,101,Envelope.Kind.ROUTINE,new byte[]{5},signerB,origin.getPublic(),recipient.getPublic())).durable());
            a.failNextTransactionForDebug(); ChecklistSync syncA=new ChecklistSync("a",store(a)),syncB=new ChecklistSync("b",store(b)); exchange(syncA,syncB,0); assertTrue(syncA.diagnostics().contains("REJECTIONS"));
            exchange(new ChecklistSync("a",store(a)),new ChecklistSync("b",store(b)),31000); assertEquals(a.inventory(),b.inventory()); assertEquals(12,a.count()); assertEquals(12,a.counter(sourceA)); assertEquals(103,b.counter(sourceB)); assertNull(a.find(sourceB.recordId(102))); expected=a.inventory();
        }
        try(RecordRepository reopened=new RecordRepository(new JdbcDatabase(aPath),Crypto::validate)) { assertEquals(expected,reopened.inventory()); }
    }
}
