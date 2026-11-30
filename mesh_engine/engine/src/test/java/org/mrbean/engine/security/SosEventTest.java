package org.mrbean.engine.security;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.*;
import java.io.*;
import java.security.*;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
public class SosEventTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    static KeyPair issuer,a,b,origin,recipient,device;
    static SourceStream sa,sb;
    /** An SOS carries only the observation JSON (no help text). */
    static final byte[] PRIVATE="{\"schema\":1,\"batteryPercent\":41,\"location\":{\"latitude\":13.0831,\"longitude\":80.2711}}".getBytes(StandardCharsets.UTF_8);
    @BeforeClass public static void setup() throws Exception { issuer=Crypto.rsa(); a=Crypto.rsa(); b=Crypto.rsa(); origin=Crypto.rsa(); recipient=Crypto.rsa(); device=Crypto.rsa(); sa=new SourceStream("A",Crypto.fingerprint(a.getPublic()),"g"); sb=new SourceStream("B",Crypto.fingerprint(b.getPublic()),"g"); }
    Envelope create() throws Exception {return SosEvent.create(sa,1,PRIVATE,a,origin.getPublic(),recipient.getPublic());}
    void validate(Envelope r) { SosEvent.validate(r,recipient.getPublic()); }
    /** The closure layout used before 2026-10-25 (action byte 1), built by hand: must now be refused everywhere. */
    static Envelope legacyClosure(Envelope event,SourceStream actor,long sequence,KeyPair signing) throws Exception {
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(event.payload())); in.readInt(); byte[] certificate=Crypto.field(in,2560);
        Envelope inner=Crypto.seal(actor,sequence,Envelope.Kind.IMPORTANT,"TEST_ONLY CLOSED".getBytes(StandardCharsets.UTF_8),signing,origin.getPublic(),recipient.getPublic());
        byte[] payload=Bytes.encode(out->{out.writeInt(1); Bytes.field(out,certificate); out.writeBoolean(true); Bytes.field(out,new byte[0]); Bytes.field(out,inner.canonicalBytes());});
        Envelope unsigned=new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,SosEvent.PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),new byte[0]);
        return new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,SosEvent.PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),Crypto.sign(signing.getPrivate(),unsigned.signedBytes()));
    }
    @Test public void createIsEncryptedAndReadableByOwnerAndRecipientOnly() throws Exception {
        Envelope created=create(); validate(created);
        assertFalse(new String(created.canonicalBytes(),StandardCharsets.ISO_8859_1).contains("13.0831"));
        assertArrayEquals(PRIVATE,Crypto.open(created,origin.getPrivate(),origin.getPublic()));
        assertArrayEquals(PRIVATE,Crypto.open(created,recipient.getPrivate(),recipient.getPublic()));
        assertThrows(GeneralSecurityException.class,()->Crypto.open(created,b.getPrivate(),b.getPublic()));
        SosEvent event=SosEvent.parse(created); assertEquals(created.id(),event.eventId); assertEquals(sa.fingerprint,event.originFingerprint); assertEquals(Envelope.Kind.IMPORTANT,created.kind);
    }
    @Test public void retiredClosureIsRefusedAndIgnoredIfAlreadyStored() throws Exception {
        Envelope created=create(),closure=legacyClosure(created,sa,2,a);
        assertThrows(IllegalArgumentException.class,()->validate(closure)); assertFalse(SosEvent.current(closure)); assertTrue(SosEvent.current(created));
        assertEquals(1,SosEvent.events(java.util.Arrays.asList(closure,created)).size());
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) { assertFalse(repo.insert(closure).durable()); assertTrue(repo.insert(created).durable()); assertEquals(1,repo.count()); }
    }
    @Test public void sosForAnotherRecipientIsRefused() throws Exception {
        Envelope foreign=SosEvent.create(sa,1,PRIVATE,a,origin.getPublic(),b.getPublic());
        assertThrows(IllegalArgumentException.class,()->validate(foreign));
    }
    @Test public void duplicatesAreSafeAndSurviveRestart() throws Exception {
        Path path=folder.newFile().toPath(); Envelope created=create();
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(path),this::validate)) { assertTrue(repo.insert(created).durable()); assertEquals(RecordRepository.Outcome.DUPLICATE,repo.insert(created).outcome); assertTrue(SosEvent.inventory(repo.records()).contains(created.id())); }
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(path),this::validate)) { assertEquals(1,repo.count()); assertTrue(SosEvent.inventory(repo.records()).contains(created.id())); }
    }
    @Test public void protectedSaturationKeepsTheSos() throws Exception {
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) {
            repo.setLimits(1,32768,8192); Envelope created=create(); assertTrue(repo.insert(created).durable());
            assertFalse(repo.insert(Crypto.seal(sb,1,Envelope.Kind.ROUTINE,PRIVATE,b,origin.getPublic(),recipient.getPublic())).durable()); assertNotNull(repo.find(created.id()));
        }
    }
    @Test public void mutationIsRejected() throws Exception { Envelope r=create(); byte[] payload=r.payload(); payload[payload.length-1]^=1; Envelope changed=new Envelope(r.source,r.sequence,r.kind,r.profile,r.recipientId,payload,r.publicKey(),r.signature()); assertThrows(IllegalArgumentException.class,()->validate(changed)); }
    @Test public void failedSosTransactionDoesNotAdvanceCounter() throws Exception {
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),this::validate)) {
            SourceStream local=repo.localSource("A",Crypto.fingerprint(a.getPublic()));
            RecordRepository.Factory creation=(stream,n)->{try{return SosEvent.create(stream,n,PRIVATE,a,origin.getPublic(),recipient.getPublic());}catch(Exception e){throw new IllegalArgumentException(e);}};
            assertTrue(repo.generate(local,creation).durable());
            repo.failNextTransactionForDebug(); assertFalse(repo.generate(local,creation).durable()); assertEquals(1,repo.counter(local)); assertEquals(1,SosEvent.events(repo.records()).size());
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
