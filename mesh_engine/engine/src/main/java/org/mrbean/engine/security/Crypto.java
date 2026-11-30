package org.mrbean.engine.security;

import org.mrbean.engine.records.*;
import java.io.*;
import java.security.*;
import java.security.interfaces.*;
import java.security.spec.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.util.Arrays;

/** TEST_ONLY hybrid encryption built exclusively from JCA provider primitives. */
public final class Crypto {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final OAEPParameterSpec OAEP=new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT);
    private Crypto() { }
    public static String fingerprint(PublicKey key) { return Bytes.hash(key.getEncoded()); }
    public static KeyPair rsa() throws GeneralSecurityException { KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); return generator.generateKeyPair(); }
    public static PublicKey publicKey(byte[] der) throws GeneralSecurityException {
        if(der.length>4096) throw new GeneralSecurityException("OVERSIZED_KEY");
        PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der)); checkKey(key); return key;
    }
    public static PrivateKey privateKey(byte[] der) throws GeneralSecurityException {
        if(der.length>4096) throw new GeneralSecurityException("OVERSIZED_KEY");
        PrivateKey key=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)); checkKey(key); return key;
    }
    public static PublicKey publicFromPrivate(PrivateKey key) throws GeneralSecurityException {
        if(!(key instanceof RSAPrivateCrtKey)) throw new GeneralSecurityException("INVALID_RECIPIENT_PRIVATE_KEY");
        RSAPrivateCrtKey rsa=(RSAPrivateCrtKey)key;
        return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(rsa.getModulus(),rsa.getPublicExponent()));
    }
    private static void checkKey(Key key) throws GeneralSecurityException {
        if(!(key instanceof RSAKey)) throw new GeneralSecurityException("RSA_KEY_REQUIRED");
        int bits=((RSAKey)key).getModulus().bitLength(); if(bits<2048 || bits>4096) throw new GeneralSecurityException("UNSUPPORTED_RSA_KEY_SIZE");
    }
    public static byte[] random(int size) { byte[] bytes=new byte[size]; RANDOM.nextBytes(bytes); return bytes; }
    public static byte[] sign(PrivateKey key,byte[] bytes) throws GeneralSecurityException { Signature s=Signature.getInstance("SHA256withRSA"); s.initSign(key); s.update(bytes); return s.sign(); }
    public static boolean verify(PublicKey key,byte[] bytes,byte[] signature) throws GeneralSecurityException { Signature s=Signature.getInstance("SHA256withRSA"); s.initVerify(key); s.update(bytes); return s.verify(signature); }
    public static void validate(Envelope record) {
        if(SosEvent.isEvent(record)) { try { SosEvent.parse(record); return; } catch(Exception failure) { throw new IllegalArgumentException("INVALID_SIGNED_SOS",failure); } }
        try {
            if(!Envelope.LAB.equals(record.profile) || record.encodedSize()>8192) throw new GeneralSecurityException("UNSUPPORTED_ENVELOPE");
            PublicKey signer=publicKey(record.publicKey());
            if(!record.source.fingerprint.equals(fingerprint(signer)) || !verify(signer,record.signedBytes(),record.signature())) throw new GeneralSecurityException("INVALID_SIGNATURE");
            Payload payload=parsePayload(record.payload());
            if(!record.recipientId.equals(payload.recipientId)) throw new GeneralSecurityException("RECIPIENT_METADATA_MISMATCH");
        } catch(GeneralSecurityException | IOException failure) { throw new IllegalArgumentException("INVALID_SIGNED_ENVELOPE"); }
    }
    public static Envelope seal(SourceStream stream,long sequence,Envelope.Kind kind,byte[] plaintext,KeyPair signer,PublicKey origin,PublicKey recipient) throws GeneralSecurityException {
        if(plaintext.length>4096 || !stream.fingerprint.equals(fingerprint(signer.getPublic())) || fingerprint(origin).equals(fingerprint(recipient))) throw new GeneralSecurityException("INVALID_SEAL_INPUT");
        checkKey(origin); checkKey(recipient);
        byte[] aes=random(32),iv=random(12);
        try {
            Envelope context=new Envelope(stream,sequence,kind,Envelope.LAB,fingerprint(recipient),new byte[0],signer.getPublic().getEncoded(),new byte[0]);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,iv)); cipher.updateAAD(context.context());
            byte[] ciphertext=cipher.doFinal(plaintext);
            byte[] originWrapped=wrap(origin,aes),recipientWrapped=wrap(recipient,aes);
            byte[] payload=Bytes.encode(out -> { out.writeInt(1); Bytes.text(out,fingerprint(origin)); Bytes.field(out,originWrapped); Bytes.text(out,fingerprint(recipient)); Bytes.field(out,recipientWrapped); Bytes.field(out,iv); Bytes.field(out,ciphertext); });
            Envelope unsigned=new Envelope(stream,sequence,kind,Envelope.LAB,fingerprint(recipient),payload,signer.getPublic().getEncoded(),new byte[0]);
            return new Envelope(stream,sequence,kind,Envelope.LAB,fingerprint(recipient),payload,signer.getPublic().getEncoded(),sign(signer.getPrivate(),unsigned.signedBytes()));
        } finally { Arrays.fill(aes,(byte)0); }
    }
    private static byte[] wrap(PublicKey key,byte[] aes) throws GeneralSecurityException { Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding"); rsa.init(Cipher.ENCRYPT_MODE,key,OAEP); return rsa.doFinal(aes); }
    public static byte[] open(Envelope record,PrivateKey privateKey,PublicKey publicKey) throws GeneralSecurityException {
        if(SosEvent.isEvent(record)) return SosEvent.open(record,privateKey,publicKey);
        validate(record); byte[] aes=null;
        try {
            Payload payload=parsePayload(record.payload()); String id=fingerprint(publicKey);
            byte[] wrapped=id.equals(payload.originId)?payload.originWrapped:(id.equals(payload.recipientId)?payload.recipientWrapped:null);
            if(wrapped==null || !record.recipientId.equals(payload.recipientId)) throw new GeneralSecurityException("RECIPIENT_MISMATCH");
            Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding"); rsa.init(Cipher.DECRYPT_MODE,privateKey,OAEP); aes=rsa.doFinal(wrapped);
            if(aes.length!=32) throw new GeneralSecurityException("INVALID_CONTENT_KEY");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,payload.iv)); cipher.updateAAD(record.context()); return cipher.doFinal(payload.ciphertext);
        } catch(IOException failure) { throw new GeneralSecurityException("INVALID_PAYLOAD"); }
        finally { if(aes!=null) Arrays.fill(aes,(byte)0); }
    }
    /** Integration E2: single-recipient box (RSA-OAEP wrapped AES-256-GCM) for material sent over untrusted links,
     * e.g. a server-issued rescuer grant sealed to the rescuer phone's hardware-backed origin key. Context is authenticated. */
    public static byte[] sealTo(PublicKey key,byte[] context,byte[] plaintext) throws GeneralSecurityException {
        checkKey(key); if(plaintext.length>16384||context.length>1024) throw new GeneralSecurityException("INVALID_SEAL_INPUT");
        byte[] aes=random(32),iv=random(12);
        try {
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,iv)); cipher.updateAAD(boxContext(key,context));
            final byte[] ciphertext=cipher.doFinal(plaintext),wrapped=wrap(key,aes);
            return Bytes.encode(out->{ Bytes.text(out,BOX); Bytes.text(out,fingerprint(key)); Bytes.field(out,wrapped); Bytes.field(out,iv); Bytes.field(out,ciphertext); });
        } finally { Arrays.fill(aes,(byte)0); }
    }
    public static byte[] openSealed(PrivateKey key,PublicKey publicKey,byte[] context,byte[] box) throws GeneralSecurityException {
        if(box.length>20480) throw new GeneralSecurityException("SEALED_TOO_LARGE"); byte[] aes=null;
        try {
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(box));
            if(!BOX.equals(text(in,64))||!fingerprint(publicKey).equals(text(in,64))) throw new GeneralSecurityException("SEALED_RECIPIENT_MISMATCH");
            byte[] wrapped=field(in,512),iv=field(in,12),ciphertext=field(in,16400); if(iv.length!=12||in.read()!=-1) throw new GeneralSecurityException("INVALID_SEALED_STRUCTURE");
            Cipher rsa=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding"); rsa.init(Cipher.DECRYPT_MODE,key,OAEP); aes=rsa.doFinal(wrapped);
            if(aes.length!=32) throw new GeneralSecurityException("INVALID_CONTENT_KEY");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(aes,"AES"),new GCMParameterSpec(128,iv)); cipher.updateAAD(boxContext(publicKey,context)); return cipher.doFinal(ciphertext);
        } catch(IOException failure) { throw new GeneralSecurityException("INVALID_SEALED_STRUCTURE"); }
        finally { if(aes!=null) Arrays.fill(aes,(byte)0); }
    }
    private static final String BOX="MRBEAN-SEALED-BOX-1";
    private static byte[] boxContext(PublicKey key,byte[] context) { return Bytes.encode(out->{ Bytes.text(out,BOX); Bytes.text(out,fingerprint(key)); Bytes.field(out,context); }); }
    public static byte[] field(DataInputStream input,int limit) throws IOException { int size=input.readInt(); if(size<0 || size>limit) throw new IOException("FIELD_TOO_LARGE"); byte[] bytes=new byte[size]; input.readFully(bytes); return bytes; }
    public static String text(DataInputStream input,int limit) throws IOException { return new String(field(input,limit),java.nio.charset.StandardCharsets.UTF_8); }
    private static Payload parsePayload(byte[] bytes) throws IOException {
        if(bytes.length>8192) throw new IOException("PAYLOAD_TOO_LARGE");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes));
        if(in.readInt()!=1) throw new IOException("UNSUPPORTED_PAYLOAD_VERSION");
        Payload p=new Payload(); p.originId=text(in,64); p.originWrapped=field(in,512); p.recipientId=text(in,64); p.recipientWrapped=field(in,512); p.iv=field(in,12); p.ciphertext=field(in,4112);
        if(!p.originId.matches("[0-9a-f]{64}") || !p.recipientId.matches("[0-9a-f]{64}") || p.originId.equals(p.recipientId) || p.originWrapped.length<256 || p.recipientWrapped.length<256 || p.iv.length!=12 || p.ciphertext.length<16 || in.read()!=-1) throw new IOException("INVALID_PAYLOAD_STRUCTURE");
        return p;
    }
    private static final class Payload { String originId,recipientId; byte[] originWrapped,recipientWrapped,iv,ciphertext; }
}
