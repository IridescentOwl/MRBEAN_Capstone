package org.mrbean.engine.security;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.security.*;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class SecurityTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static KeyPair issuer,signer,origin,recipient,device,foreign;
    private static final byte[] PRIVATE="TEST_ONLY private location=12.34,56.78 battery=42 help".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private SourceStream source;
    private Envelope record;
    private FileStore store;
    private Protector protector;
    private RescuerVault vault;
    private long elapsed;
    @BeforeClass public static void keys() throws Exception { issuer=Crypto.rsa(); signer=Crypto.rsa(); origin=Crypto.rsa(); recipient=Crypto.rsa(); device=Crypto.rsa(); foreign=Crypto.rsa(); }
    @Before public void setup() throws Exception {
        source=new SourceStream("TEST_ONLY-SOURCE",Crypto.fingerprint(signer.getPublic()),"test-generation");
        record=Crypto.seal(source,1,Envelope.Kind.ROUTINE,PRIVATE,signer,origin.getPublic(),recipient.getPublic());
        store=new FileStore(folder.newFolder().toPath().resolve("vault")); protector=new Protector(); vault=create(device,protector);
    }
    private RescuerVault create(KeyPair key,Protector protection) { return new RescuerVault(issuer.getPublic(),key,store,protection,()->elapsed); }
    private byte[] grant() throws Exception { return RescuerVault.bundle(Credential.issue("test-grant",device.getPublic(),recipient.getPublic(),issuer.getPrivate()),recipient.getPrivate()); }
    private byte[] read(RescuerVault access,Envelope envelope) throws Exception { RescuerVault.Challenge challenge=access.challenge(envelope.id()); return access.read(envelope,challenge,access.deviceProof(challenge)); }
    @Test public void authorizedReadAndOriginRead() throws Exception { vault.importGrant(grant()); assertArrayEquals(PRIVATE,read(vault,record)); assertArrayEquals(PRIVATE,Crypto.open(record,origin.getPrivate(),origin.getPublic())); }
    @Test public void survivorAndUiRoleFlagCannotRead() throws Exception {
        assertFalse(vault.provisioned()); assertThrows(GeneralSecurityException.class,()->read(vault,record));
        // The public read API has no caller-supplied isRescuer/role argument.
        assertThrows(GeneralSecurityException.class,()->Crypto.open(record,foreign.getPrivate(),foreign.getPublic()));
    }
    @Test public void copiedCredentialWithoutDeviceKeyIsRejected() throws Exception { assertThrows(GeneralSecurityException.class,()->create(foreign,protector).importGrant(grant())); assertNull(store.read()); }
    @Test public void mismatchedPrivateDeviceKeyFailsPossession() throws Exception { KeyPair spoof=new KeyPair(device.getPublic(),foreign.getPrivate()); assertThrows(GeneralSecurityException.class,()->create(spoof,protector).importGrant(grant())); }
    @Test public void persistentAuthorizationHasNoDateExpiryAndClearRemovesAccess() throws Exception {
        vault.importGrant(grant()); vault=create(device,protector); elapsed=Long.MAX_VALUE/4;
        assertTrue(vault.provisioned()); assertArrayEquals(PRIVATE,read(vault,record)); vault.clear(); assertFalse(vault.provisioned()); assertThrows(GeneralSecurityException.class,()->read(vault,record));
    }
    @Test public void copiedOrTamperedVaultFailsWrappingProtection() throws Exception {
        vault.importGrant(grant()); assertFalse(create(device,new Protector()).provisioned()); byte[] encrypted=store.read(); encrypted[encrypted.length-1]^=1; store.write(encrypted); assertFalse(vault.provisioned());
    }
    @Test public void issuerMismatchAndChangedCredentialDenied() throws Exception {
        Credential wrongIssuer=Credential.issue("test-grant",device.getPublic(),recipient.getPublic(),foreign.getPrivate());
        assertThrows(GeneralSecurityException.class,()->vault.importGrant(RescuerVault.bundle(wrongIssuer,recipient.getPrivate())));
        byte[] credential=Credential.issue("test-grant",device.getPublic(),recipient.getPublic(),issuer.getPrivate()).encode(); credential[credential.length-1]^=1;
        Credential changed=Credential.decode(credential); assertThrows(GeneralSecurityException.class,()->vault.importGrant(RescuerVault.bundle(changed,recipient.getPrivate())));
    }
    @Test public void recipientPrivateKeyMismatchDenied() throws Exception {
        Credential authorized=Credential.issue("test-grant",device.getPublic(),recipient.getPublic(),issuer.getPrivate()); assertThrows(GeneralSecurityException.class,()->vault.importGrant(RescuerVault.bundle(authorized,foreign.getPrivate())));
    }
    @Test public void proofsAreScopedSingleUseAndExpireIndependently() throws Exception {
        vault.importGrant(grant()); RescuerVault.Challenge challenge=vault.challenge(record.id()); byte[] proof=vault.deviceProof(challenge);
        assertArrayEquals(PRIVATE,vault.read(record,challenge,proof)); assertThrows(GeneralSecurityException.class,()->vault.read(record,challenge,proof));
        RescuerVault.Challenge stale=vault.challenge(record.id()); byte[] staleProof=vault.deviceProof(stale); elapsed+=120001; assertThrows(GeneralSecurityException.class,()->vault.read(record,stale,staleProof)); assertTrue(vault.provisioned());
        Envelope other=Crypto.seal(source,2,Envelope.Kind.ROUTINE,PRIVATE,signer,origin.getPublic(),recipient.getPublic()); RescuerVault.Challenge scoped=vault.challenge(record.id()); assertThrows(GeneralSecurityException.class,()->vault.read(other,scoped,vault.deviceProof(scoped)));
    }
    @Test public void forgedAndMissingProofDenied() throws Exception {
        vault.importGrant(grant()); RescuerVault.Challenge nonce=vault.challenge(record.id()); assertThrows(GeneralSecurityException.class,()->vault.read(record,nonce,Crypto.sign(foreign.getPrivate(),nonce.bytes()))); assertThrows(GeneralSecurityException.class,()->vault.read(record,nonce,null));
    }
    @Test public void signaturesCiphertextAndIdentityAreVerifiedBeforePersistence() throws Exception {
        byte[] bytes=record.payload(); bytes[bytes.length-1]^=1;
        Envelope tampered=new Envelope(source,1,record.kind,record.profile,record.recipientId,bytes,record.publicKey(),record.signature()); assertThrows(IllegalArgumentException.class,()->Crypto.validate(tampered));
        byte[] signature=record.signature(); signature[0]^=1; Envelope badSignature=new Envelope(source,1,record.kind,record.profile,record.recipientId,record.payload(),record.publicKey(),signature); assertThrows(IllegalArgumentException.class,()->Crypto.validate(badSignature));
        SourceStream claimed=new SourceStream("claimed","wrong-fingerprint","test-generation"); Envelope wrongId=new Envelope(claimed,1,record.kind,record.profile,record.recipientId,record.payload(),record.publicKey(),record.signature()); assertThrows(IllegalArgumentException.class,()->Crypto.validate(wrongId));
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),Crypto::validate)) { assertEquals(RecordRepository.Outcome.INVALID,repo.insert(tampered).outcome); assertEquals(0,repo.count()); }
    }
    @Test public void authenticatedCiphertextStillRejectsInvalidGcmTag() throws Exception {
        byte[] bytes=record.payload(); bytes[bytes.length-1]^=1;
        Envelope unsigned=new Envelope(source,1,record.kind,record.profile,record.recipientId,bytes,record.publicKey(),new byte[0]);
        Envelope resigned=new Envelope(source,1,record.kind,record.profile,record.recipientId,bytes,record.publicKey(),Crypto.sign(signer.getPrivate(),unsigned.signedBytes())); Crypto.validate(resigned);
        assertThrows(GeneralSecurityException.class,()->Crypto.open(resigned,recipient.getPrivate(),recipient.getPublic()));
    }
    @Test public void relayDiskAndDiagnosticsContainNoPayloadPlaintext() throws Exception {
        Path database=folder.newFile("relay.sqlite").toPath();
        try(RecordRepository repo=new RecordRepository(new JdbcDatabase(database),Crypto::validate)) {
            assertTrue(repo.insert(record).durable()); assertFalse(repo.diagnostics().contains("12.34")); assertFalse(repo.diagnostics().contains("battery=42")); assertFalse(repo.diagnostics().contains("private location"));
            assertTrue(repo.insert(record).durable()); assertEquals(1,repo.count());
        }
        assertFalse(new String(Files.readAllBytes(database),java.nio.charset.StandardCharsets.ISO_8859_1).contains("private location=12.34"));
        vault.importGrant(grant()); assertFalse(new String(store.read(),java.nio.charset.StandardCharsets.ISO_8859_1).contains("MRBEAN-TEST_ONLY-CREDENTIAL-1"));
    }
    @Test public void envelopeArraysAreDefensivelyCopiedAndMalformedPayloadRejected() {
        String hash=record.contentHash(); byte[] bytes=record.payload(); bytes[0]^=1; assertEquals(hash,record.contentHash());
        Envelope malformed=new Envelope(source,1,Envelope.Kind.ROUTINE,"UNKNOWN_VERSION","TEST_ONLY",new byte[0],record.publicKey(),record.signature()); assertThrows(IllegalArgumentException.class,()->Crypto.validate(malformed));
        assertThrows(IllegalArgumentException.class,()->new Envelope(source,1,record.kind,record.profile,record.recipientId,new byte[65537],new byte[0],new byte[0]));
    }
    @Test public void canonicalCodecRoundTripsAndRejectsTruncationOrTrailingBytes() throws Exception {
        assertEquals(record.contentHash(),EnvelopeCodec.decode(record.canonicalBytes()).contentHash());
        byte[] truncated=Arrays.copyOf(record.canonicalBytes(),record.encodedSize()-1); assertThrows(IOException.class,()->EnvelopeCodec.decode(truncated));
        byte[] trailing=Arrays.copyOf(record.canonicalBytes(),record.encodedSize()+1); assertThrows(IOException.class,()->EnvelopeCodec.decode(trailing));
        assertThrows(IOException.class,()->EnvelopeCodec.decode(new byte[8193]));
    }
    @Test public void equalPlaintextHasIndependentNoncesAndCiphertext() throws Exception {
        Envelope another=Crypto.seal(source,1,record.kind,PRIVATE,signer,origin.getPublic(),recipient.getPublic());
        assertEquals(record.id(),another.id()); assertNotEquals(record.contentHash(),another.contentHash()); assertArrayEquals(PRIVATE,Crypto.open(another,recipient.getPrivate(),recipient.getPublic()));
    }
    // Integration E2 / E5 (2026-10-24): server-issued grants travel sealed to the rescuer phone; structured rescuer pages.
    @Test public void sealedGrantOpensOnlyOnItsPhoneForItsDeviceKey() throws Exception {
        String deviceId=Crypto.fingerprint(device.getPublic()); byte[] bundle=grant(),box=RescuerVault.sealGrant(origin.getPublic(),deviceId,bundle);
        assertTrue(RescuerVault.isSealedGrant(box)); assertFalse(RescuerVault.isSealedGrant(bundle)); assertFalse(contains(box,recipient.getPrivate().getEncoded()));
        byte[] opened=Crypto.openSealed(origin.getPrivate(),origin.getPublic(),RescuerVault.grantContext(deviceId),box); assertArrayEquals(bundle,opened);
        vault.importGrant(opened); assertArrayEquals(PRIVATE,read(vault,record));
        assertThrows(GeneralSecurityException.class,()->Crypto.openSealed(foreign.getPrivate(),foreign.getPublic(),RescuerVault.grantContext(deviceId),box));
        assertThrows(GeneralSecurityException.class,()->Crypto.openSealed(origin.getPrivate(),origin.getPublic(),RescuerVault.grantContext(Crypto.fingerprint(foreign.getPublic())),box));
        byte[] tampered=box.clone(); tampered[tampered.length-1]^=1; assertThrows(GeneralSecurityException.class,()->Crypto.openSealed(origin.getPrivate(),origin.getPublic(),RescuerVault.grantContext(deviceId),tampered));
    }
    @Test public void structuredRescuerPageCarriesSosEventAndPlaintext() throws Exception {
        RecordRepository repo=new RecordRepository(JdbcDatabase.memory(),r->SosEvent.validate(r,recipient.getPublic()));
        try {
            Envelope sos=SosEvent.create(source,2,"{\"batteryPercent\":12}".getBytes(java.nio.charset.StandardCharsets.UTF_8),signer,origin.getPublic(),recipient.getPublic());
            assertTrue(repo.insert(record).durable()); assertTrue(repo.insert(sos).durable());
            RescuerQuery query=new RescuerQuery(); assertThrows(GeneralSecurityException.class,()->query.begin(repo,vault,elapsed));
            vault.importGrant(grant()); query.begin(repo,vault,elapsed); RescuerQuery.Page page=query.nextItems(repo,vault,elapsed);
            assertTrue(page.finished()); assertEquals(2,page.total); RescuerQuery.Item first=page.items.get(0),second=page.items.get(1);
            assertTrue(first.sos); assertEquals(sos.id(),first.eventId); assertEquals("{\"batteryPercent\":12}",first.plaintext); assertEquals("IMPORTANT",first.kind);
            assertFalse(second.sos); assertNull(second.eventId); assertEquals(new String(PRIVATE,java.nio.charset.StandardCharsets.UTF_8),second.plaintext); assertEquals(source.fingerprint,second.sourceFingerprint); assertEquals(1,second.sequence);
        } finally { repo.close(); }
    }
    private static boolean contains(byte[] haystack,byte[] needle) { outer: for(int i=0;i+needle.length<=haystack.length;i++) { for(int j=0;j<needle.length;j++) if(haystack[i+j]!=needle[j]) continue outer; return true; } return false; }
    private static final class FileStore implements RescuerVault.Store {
        private final Path path; FileStore(Path path) { this.path=path; }
        public byte[] read() throws IOException { return Files.exists(path)?Files.readAllBytes(path):null; }
        public void write(byte[] bytes) throws IOException { Path temp=path.resolveSibling("vault-new"); Files.write(temp,bytes); Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
        public void remove() throws IOException { Files.deleteIfExists(path); }
    }
    private static final class Protector implements RescuerVault.Protector {
        private final SecretKey key=new SecretKeySpec(Crypto.random(32),"AES");
        public byte[] seal(byte[] bytes,byte[] context) throws GeneralSecurityException { byte[] iv=Crypto.random(12); Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,iv)); c.updateAAD(context); byte[] encrypted=c.doFinal(bytes),output=new byte[12+encrypted.length]; System.arraycopy(iv,0,output,0,12); System.arraycopy(encrypted,0,output,12,encrypted.length); return output; }
        public byte[] open(byte[] bytes,byte[] context) throws GeneralSecurityException { Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOf(bytes,12))); c.updateAAD(context); return c.doFinal(bytes,12,bytes.length-12); }
    }
}
