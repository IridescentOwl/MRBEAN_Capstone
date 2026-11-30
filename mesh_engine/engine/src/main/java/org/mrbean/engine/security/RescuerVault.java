package org.mrbean.engine.security;

import org.mrbean.engine.records.*;
import java.security.*;
import java.io.*;
import java.util.*;

/** Authorization is enforced here, independently of any caller UI role flag. */
public final class RescuerVault {
    public interface Store { byte[] read() throws IOException; void write(byte[] bytes) throws IOException; void remove() throws IOException; }
    public interface Protector { byte[] seal(byte[] plaintext,byte[] context) throws GeneralSecurityException; byte[] open(byte[] encrypted,byte[] context) throws GeneralSecurityException; }
    public interface Clock { long elapsedMillis(); }
    public static final class Challenge {
        public final String id;
        private final byte[] bytes;
        private Challenge(String id,byte[] bytes) { this.id=id; this.bytes=bytes.clone(); }
        public byte[] bytes() { return bytes.clone(); }
    }
    private static final class Pending { String recordId; byte[] bytes; long issued; }
    private final PublicKey issuer;
    private final KeyPair device;
    private final Store store;
    private final Protector protector;
    private final Clock clock;
    private final Map<String,Pending> challenges=new LinkedHashMap<>();
    public RescuerVault(PublicKey issuer,KeyPair device,Store store,Protector protector,Clock clock) { this.issuer=issuer; this.device=device; this.store=store; this.protector=protector; this.clock=clock; }
    private byte[] context() { return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-TEST_ONLY-VAULT-1"); Bytes.text(out,Crypto.fingerprint(issuer)); Bytes.text(out,Crypto.fingerprint(device.getPublic())); }); }
    public synchronized void importGrant(byte[] provisioning) throws GeneralSecurityException,IOException {
        if(provisioning.length>8192) throw new GeneralSecurityException("GRANT_TOO_LARGE");
        byte[] privateBytes=null;
        try {
            DataInputStream input=new DataInputStream(new ByteArrayInputStream(provisioning)); Credential credential=Credential.decode(Crypto.field(input,2048)); privateBytes=Crypto.field(input,4096); if(input.read()!=-1) throw new IOException("TRAILING_GRANT_BYTES");
            validateCredential(credential); PrivateKey recipient=Crypto.privateKey(privateBytes);
            if(!credential.recipientFingerprint.equals(Crypto.fingerprint(Crypto.publicFromPrivate(recipient)))) throw new GeneralSecurityException("RECIPIENT_KEY_MISMATCH");
            byte[] nonce=Crypto.random(32); if(!Crypto.verify(device.getPublic(),nonce,Crypto.sign(device.getPrivate(),nonce))) throw new GeneralSecurityException("DEVICE_KEY_POSSESSION_FAILED");
            store.write(protector.seal(provisioning,context())); challenges.clear();
        } finally { if(privateBytes!=null) Arrays.fill(privateBytes,(byte)0); }
    }
    private void validateCredential(Credential credential) throws GeneralSecurityException {
        if(!credential.verified(issuer) || !credential.deviceFingerprint.equals(Crypto.fingerprint(device.getPublic()))) throw new GeneralSecurityException("UNAUTHORIZED_CREDENTIAL");
    }
    private PrivateKey recipient() throws GeneralSecurityException,IOException {
        byte[] encrypted=store.read(); if(encrypted==null) throw new GeneralSecurityException("RESCUER_NOT_PROVISIONED");
        byte[] provisioning=protector.open(encrypted,context()),privateBytes=null;
        try {
            DataInputStream input=new DataInputStream(new ByteArrayInputStream(provisioning)); Credential credential=Credential.decode(Crypto.field(input,2048)); validateCredential(credential); privateBytes=Crypto.field(input,4096); if(input.read()!=-1) throw new IOException("TRAILING_GRANT_BYTES");
            PrivateKey key=Crypto.privateKey(privateBytes); if(!credential.recipientFingerprint.equals(Crypto.fingerprint(Crypto.publicFromPrivate(key)))) throw new GeneralSecurityException("RECIPIENT_KEY_MISMATCH"); return key;
        } finally { Arrays.fill(provisioning,(byte)0); if(privateBytes!=null) Arrays.fill(privateBytes,(byte)0); }
    }
    public synchronized boolean provisioned() { try { recipient(); return true; } catch(GeneralSecurityException | IOException | IllegalArgumentException denied) { return false; } }
    public synchronized Challenge challenge(String recordId) throws GeneralSecurityException {
        Bytes.token(recordId); if(challenges.size()>=32) challenges.remove(challenges.keySet().iterator().next());
        String id=UUID.randomUUID().toString(); byte[] bytes=Bytes.encode(out->{ Bytes.text(out,"MRBEAN-READ-PROOF-1"); Bytes.text(out,id); Bytes.text(out,recordId); Bytes.field(out,Crypto.random(32)); });
        Pending pending=new Pending(); pending.recordId=recordId; pending.bytes=bytes; pending.issued=clock.elapsedMillis(); challenges.put(id,pending); return new Challenge(id,bytes);
    }
    public byte[] deviceProof(Challenge challenge) throws GeneralSecurityException { return Crypto.sign(device.getPrivate(),challenge.bytes()); }
    public synchronized byte[] read(Envelope record,Challenge challenge,byte[] proof) throws GeneralSecurityException,IOException {
        if(record==null || challenge==null || proof==null || proof.length>512) throw new GeneralSecurityException("INVALID_PROOF_INPUT");
        Pending pending=challenges.remove(challenge.id);
        if(pending==null || !pending.recordId.equals(record.id()) || clock.elapsedMillis()<pending.issued || clock.elapsedMillis()-pending.issued>120000 || !MessageDigest.isEqual(pending.bytes,challenge.bytes()) || !Crypto.verify(device.getPublic(),pending.bytes,proof)) throw new GeneralSecurityException("INVALID_OR_REPLAYED_PROOF");
        PrivateKey key=recipient(); PublicKey publicKey=Crypto.publicFromPrivate(key);
        if(!record.recipientId.equals(Crypto.fingerprint(publicKey))) throw new GeneralSecurityException("RECIPIENT_MISMATCH");
        return Crypto.open(record,key,publicKey);
    }
    public synchronized void clear() throws IOException { store.remove(); challenges.clear(); }
    public synchronized byte[] encounter(String session) throws GeneralSecurityException,IOException {
        recipient();
        byte[] encrypted=store.read(); if(encrypted==null) throw new GeneralSecurityException("RESCUER_NOT_PROVISIONED");
        byte[] provisioning=protector.open(encrypted,context());
        try { DataInputStream input=new DataInputStream(new ByteArrayInputStream(provisioning)); Credential credential=Credential.decode(Crypto.field(input,2048)); validateCredential(credential); return RescuerEncounter.issue(credential,device,session); }
        finally { Arrays.fill(provisioning,(byte)0); }
    }
    public static byte[] bundle(Credential credential,PrivateKey recipient) { return Bytes.encode(out->{ Bytes.field(out,credential.encode()); Bytes.field(out,recipient.getEncoded()); }); }
    /** Integration E2: a grant carries the recipient private key, so the server seals it to the rescuer phone's origin key
     * before sending it over any link. Context binds the box to the grant's device key. Used by the server and the phone. */
    public static byte[] grantContext(String deviceFingerprint) { Bytes.token(deviceFingerprint); return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-GRANT-BOX-1"); Bytes.text(out,deviceFingerprint); }); }
    public static byte[] sealGrant(PublicKey origin,String deviceFingerprint,byte[] bundle) throws GeneralSecurityException { return Crypto.sealTo(origin,grantContext(deviceFingerprint),bundle); }
    public static boolean isSealedGrant(byte[] bytes) {
        try { DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes)); return "MRBEAN-SEALED-BOX-1".equals(Crypto.text(in,64)); } catch(IOException | RuntimeException notBox) { return false; }
    }
}
