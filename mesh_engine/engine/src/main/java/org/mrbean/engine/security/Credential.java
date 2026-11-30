package org.mrbean.engine.security;

import org.mrbean.engine.records.Bytes;
import java.security.*;
import java.io.*;

/** Device-bound, explicitly laboratory-only credential. There is deliberately no expiry field. */
public final class Credential {
    public final String grantId,deviceFingerprint,recipientFingerprint;
    private final byte[] signature;
    public Credential(String grantId,String deviceFingerprint,String recipientFingerprint,byte[] signature) {
        this.grantId=Bytes.token(grantId); this.deviceFingerprint=Bytes.token(deviceFingerprint); this.recipientFingerprint=Bytes.token(recipientFingerprint);
        if(signature==null || signature.length>512) throw new IllegalArgumentException("INVALID_CREDENTIAL"); this.signature=signature.clone();
    }
    public byte[] body() { return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-TEST_ONLY-CREDENTIAL-1"); Bytes.text(out,grantId); Bytes.text(out,deviceFingerprint); Bytes.text(out,recipientFingerprint); }); }
    public byte[] encode() { return Bytes.encode(out->{ Bytes.field(out,body()); Bytes.field(out,signature); }); }
    public boolean verified(PublicKey issuer) throws GeneralSecurityException { return Crypto.verify(issuer,body(),signature); }
    public static Credential issue(String grantId,PublicKey device,PublicKey recipient,PrivateKey issuer) throws GeneralSecurityException {
        Credential unsigned=new Credential(grantId,Crypto.fingerprint(device),Crypto.fingerprint(recipient),new byte[0]);
        return new Credential(grantId,unsigned.deviceFingerprint,unsigned.recipientFingerprint,Crypto.sign(issuer,unsigned.body()));
    }
    public static Credential decode(byte[] bytes) throws IOException {
        if(bytes.length>2048) throw new IOException("CREDENTIAL_TOO_LARGE");
        DataInputStream input=new DataInputStream(new ByteArrayInputStream(bytes)); byte[] body=Crypto.field(input,1024),signature=Crypto.field(input,512); if(input.read()!=-1) throw new IOException("TRAILING_CREDENTIAL_BYTES");
        DataInputStream fields=new DataInputStream(new ByteArrayInputStream(body)); if(!"MRBEAN-TEST_ONLY-CREDENTIAL-1".equals(Crypto.text(fields,64))) throw new IOException("UNKNOWN_CREDENTIAL_VERSION");
        Credential result=new Credential(Crypto.text(fields,128),Crypto.text(fields,64),Crypto.text(fields,64),signature); if(fields.read()!=-1) throw new IOException("TRAILING_CREDENTIAL_FIELDS"); return result;
    }
}
