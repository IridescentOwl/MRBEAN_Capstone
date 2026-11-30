package org.mrbean.engine.security;
import org.mrbean.engine.records.Bytes;
import java.security.*;
import java.io.*;
/** Public lab grant and session-bound proof. Never contains decryption material. */
public final class RescuerEncounter {
    private static byte[] context(String session) { if(session==null||!session.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("SESSION_ID"); return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-TEST_ONLY-ENCOUNTER-1"); Bytes.text(out,session); }); }
    public static byte[] issue(Credential credential,KeyPair device,String session) throws GeneralSecurityException { byte[] proof=Crypto.sign(device.getPrivate(),context(session)); return Bytes.encode(out->{ Bytes.field(out,credential.encode()); Bytes.field(out,device.getPublic().getEncoded()); Bytes.field(out,proof); }); }
    public static boolean verify(PublicKey issuer,PublicKey recipient,String session,byte[] bytes) throws GeneralSecurityException,IOException {
        if(bytes.length>4096) return false; DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes)); Credential grant=Credential.decode(Crypto.field(in,2048)); PublicKey device=Crypto.publicKey(Crypto.field(in,1024)); byte[] proof=Crypto.field(in,512);
        return in.read()==-1&&grant.verified(issuer)&&grant.deviceFingerprint.equals(Crypto.fingerprint(device))&&grant.recipientFingerprint.equals(Crypto.fingerprint(recipient))&&Crypto.verify(device,context(session),proof);
    }
}
