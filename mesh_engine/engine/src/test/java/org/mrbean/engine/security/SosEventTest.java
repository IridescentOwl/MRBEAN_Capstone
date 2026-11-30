package org.mrbean.engine.security;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.*;
import java.security.*;
import java.nio.file.Path;
import static org.junit.Assert.*;
public class SosEventTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    static KeyPair issuer,a,b,origin,recipient,device;
    static SourceStream sa,sb;
    static final byte[] PRIVATE="TEST_ONLY help at private location".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    @BeforeClass public static void setup() throws Exception { issuer=Crypto.rsa(); a=Crypto.rsa(); b=Crypto.rsa(); origin=Crypto.rsa(); recipient=Crypto.rsa(); device=Crypto.rsa(); sa=new SourceStream("A",Crypto.fingerprint(a.getPublic()),"g"); sb=new SourceStream("B",Crypto.fingerprint(b.getPublic()),"g"); }
    Envelope create() throws Exception {return SosEvent.create(sa,1,PRIVATE,a,origin.getPublic(),recipient.getPublic());}
    void validate(Envelope r) { SosEvent.validate(r,issuer.getPublic(),recipient.getPublic()); }
    @Test public void createIsEncryptedAndOriginCloses() throws Exception {
        Envelope created=create(); validate(created); assertFalse(new String(created.canonicalBytes(),java.nio.charset.StandardCharsets.UTF_8).contains("private location")); assertArrayEquals(PRIVATE,Crypto.open(created,origin.getPrivate(),origin.getPublic()));
        Envelope closed=SosEvent.close(created,sa,2,a,origin.getPublic(),recipient.getPublic(),null); validate(closed); assertEquals(created.id(),SosEvent.parse(closed).eventId); assertTrue(SosEvent.parse(closed).closed);
    }
    @Test public void unrelatedSurvivorCannotClose() throws Exception { assertThrows(GeneralSecurityException.class,()->SosEvent.close(create(),sb,1,b,origin.getPublic(),recipient.getPublic(),null)); }
    @Test public void validRescuerClosesButWrongIssuerAndReplayFail() throws Exception {
        Credential grant=Credential.issue("test",device.getPublic(),recipient.getPublic(),issuer.getPrivate());
        Envelope closed=SosEvent.close(create(),sb,1,b,origin.getPublic(),recipient.getPublic(),scope->RescuerEncounter.issue(grant,device,scope)); validate(closed);
        Credential wrong=Credential.issue("test",device.getPublic(),recipient.getPublic(),b.getPrivate()); Envelope forged=SosEvent.close(create(),sb,2,b,origin.getPublic(),recipient.getPublic(),scope->RescuerEncounter.issue(wrong,device,scope)); assertThrows(IllegalArgumentException.class,()->validate(forged));
        byte[] replay=RescuerEncounter.issue(grant,device,SosEvent.closureScope(create().id(),sb,1)); Envelope reused=SosEvent.close(create(),sb,2,b,origin.getPublic(),recipient.getPublic(),scope->replay); assertThrows(IllegalArgumentException.class,()->validate(reused));
    }
    @Test public void closureBeforeCreationAndRestartCannotReopenAndDuplicatesAreSafe() throws Exception {
        Path path=folder.newFile().toPath(); Envelope created=create(),closed=SosEvent.close(created,sa,2,a,origin.getPublic(),recipient.getPublic(),null);
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(path),this::validate)) { assertTrue(repo.insert(closed).durable()); assertTrue(repo.insert(created).durable()); assertEquals(RecordRepository.Outcome.DUPLICATE,repo.insert(closed).outcome); assertTrue(SosEvent.inventory(repo.records()).contains("CLOSED")); assertEquals(2,repo.count()); }
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(path),this::validate)) { assertTrue(SosEvent.inventory(repo.records()).contains("CLOSED")); assertEquals(2,repo.count()); }
    }
    @Test public void protectedSaturationCannotAcknowledgeClosureOrPruneCreation() throws Exception {
        Path path=folder.newFile().toPath(); Envelope created=create(),closed=SosEvent.close(created,sa,2,a,origin.getPublic(),recipient.getPublic(),null);
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(path),this::validate)) { repo.setLimits(1,32768,8192); assertTrue(repo.insert(created).durable()); assertFalse(repo.insert(closed).durable()); assertNotNull(repo.find(created.id())); assertFalse(SosEvent.inventory(repo.records()).contains("CLOSED")); }
    }
    @Test public void mutationIsRejected() throws Exception { Envelope r=create(); byte[] payload=r.payload(); payload[payload.length-1]^=1; Envelope changed=new Envelope(r.source,r.sequence,r.kind,r.profile,r.recipientId,payload,r.publicKey(),r.signature()); assertThrows(IllegalArgumentException.class,()->validate(changed)); }
    @Test public void failedClosureTransactionDoesNotAdvanceCounterOrCloseEvent() throws Exception {
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) {
            SourceStream local=repo.localSource("A",Crypto.fingerprint(a.getPublic()));
            RecordRepository.Factory creation=(stream,n)->{try{return SosEvent.create(stream,n,PRIVATE,a,origin.getPublic(),recipient.getPublic());}catch(Exception e){throw new IllegalArgumentException(e);}};
            RecordRepository.Result result=repo.generate(local,creation); assertTrue(result.durable()); Envelope event=repo.find(result.recordId);
            repo.failNextTransactionForDebug(); RecordRepository.Result closed=repo.generate(local,(stream,n)->{try{return SosEvent.close(event,stream,n,a,origin.getPublic(),recipient.getPublic(),null);}catch(Exception e){throw new IllegalArgumentException(e);}});
            assertFalse(closed.durable()); assertEquals(1,repo.counter(local)); assertFalse(SosEvent.inventory(repo.records()).contains("CLOSED")); assertNotNull(repo.find(event.id()));
        }
    }
    private RescuerVault vault() throws Exception {
        RescuerVault.Store store=new RescuerVault.Store() { byte[] bytes; public byte[] read(){return bytes;} public void write(byte[] value){bytes=value.clone();} public void remove(){bytes=null;} };
        // Test-only identity protector isolates query authorization; real vault encryption has separate tests.
        RescuerVault.Protector protector=new RescuerVault.Protector() { public byte[] seal(byte[] b,byte[] c){return b.clone();} public byte[] open(byte[] b,byte[] c){return b.clone();} };
        RescuerVault vault=new RescuerVault(issuer.getPublic(),device,store,protector,()->0);
        vault.importGrant(RescuerVault.bundle(Credential.issue("test",device.getPublic(),recipient.getPublic(),issuer.getPrivate()),recipient.getPrivate())); return vault;
    }
    @Test public void progressiveQueryIsBoundedStableAndChecksRevocation() throws Exception {
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) {
            for(int n=1;n<=10;n++) repo.insert(Crypto.seal(sa,n,Envelope.Kind.ROUTINE,PRIVATE,a,origin.getPublic(),recipient.getPublic()));
            RescuerVault vault=vault(); RescuerQuery query=new RescuerQuery(); query.begin(repo,vault,0);
            repo.insert(Crypto.seal(sb,1,Envelope.Kind.ROUTINE,PRIVATE,b,origin.getPublic(),recipient.getPublic()));
            assertTrue(query.next(repo,vault,1).contains("Progress 8/10 MORE")); assertTrue(query.next(repo,vault,2).contains("Progress 10/10 DONE"));
            query.begin(repo,vault,3); vault.clear(); assertThrows(GeneralSecurityException.class,()->query.next(repo,vault,4));
        }
    }
    @Test public void queryDeadlineDoesNotExpireCredential() throws Exception {
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) { RescuerVault vault=vault(); RescuerQuery query=new RescuerQuery(); query.begin(repo,vault,0); assertThrows(GeneralSecurityException.class,()->query.next(repo,vault,120001)); assertTrue(vault.provisioned()); }
    }
}
