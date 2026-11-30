package org.mrbean.engine.transport;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.records.Bytes;
import java.io.*;
import java.security.*;
import java.util.Arrays;
/** Signed fresh challenge exchange. Key possession is not rescuer authorization/person identity. */
public final class Handshake {
    private final KeyPair local; private final byte[] nonce=Crypto.random(32); private final long deadline;
    private PublicKey remote; private byte[] remoteNonce; private boolean proofSent,verified;
    private long sent,received;
    public Handshake(KeyPair local,long now) { this.local=local; deadline=now+10000; }
    public byte[] hello() { return Bytes.encode(out->{ out.writeByte(1); out.writeInt(1); out.writeInt(1); Bytes.field(out,local.getPublic().getEncoded()); Bytes.field(out,nonce); }); }
    public byte[] receive(byte[] message,long now) throws GeneralSecurityException,IOException {
        if(now>deadline&&!confirmed()) throw new GeneralSecurityException("HANDSHAKE_TIMEOUT");
        if(message.length>2048) throw new IOException("HANDSHAKE_SIZE");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(message)); int type=in.readUnsignedByte();
        if(type==1) {
            if(remote!=null||in.readInt()!=1||in.readInt()!=1) throw new IOException("HANDSHAKE_VERSION_OR_REPLAY");
            PublicKey key=Crypto.publicKey(field(in,1024)); byte[] challenge=field(in,32);
            if(challenge.length!=32||in.read()!=-1||Crypto.fingerprint(key).equals(localId())) throw new IOException("HANDSHAKE_IDENTITY");
            remote=key; remoteNonce=challenge; proofSent=true;
            byte[] signature=Crypto.sign(local.getPrivate(),proof(localId(),remoteId(),nonce,remoteNonce));
            return Bytes.encode(out->{ out.writeByte(2); Bytes.field(out,signature); });
        }
        if(type==2) {
            if(remote==null||verified) throw new IOException("HANDSHAKE_ORDER_OR_REPLAY");
            byte[] signature=field(in,512);
            if(in.read()!=-1||!Crypto.verify(remote,proof(remoteId(),localId(),remoteNonce,nonce),signature)) throw new GeneralSecurityException("HANDSHAKE_PROOF");
            verified=true; return null;
        }
        throw new IOException("HANDSHAKE_TYPE");
    }
    private byte[] proof(String from,String to,byte[] first,byte[] second) { return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-BLE-HANDSHAKE-V1-CHECKLIST"); Bytes.text(out,from); Bytes.text(out,to); Bytes.field(out,first); Bytes.field(out,second); }); }
    public boolean confirmed() { return proofSent&&verified; }
    public String localId() { return Crypto.fingerprint(local.getPublic()); }
    public String remoteId() { return remote==null?null:Crypto.fingerprint(remote); }
    public String sessionId() {
        if(!confirmed()) throw new IllegalStateException("NOT_CONFIRMED");
        boolean first=localId().compareTo(remoteId())<0;
        return Bytes.hash(proof(first?localId():remoteId(),first?remoteId():localId(),first?nonce:remoteNonce,first?remoteNonce:nonce));
    }
    public static boolean preferClient(String local,String remote) { return local.compareTo(remote)<0; }
    private byte[] application(String from,long counter,byte[] body) { return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-BLE-MESSAGE-V1"); Bytes.text(out,sessionId()); Bytes.text(out,from); out.writeLong(counter); Bytes.field(out,body); }); }
    public byte[] wrap(byte[] body) throws GeneralSecurityException {
        if(!confirmed()||body.length>14000||sent==Long.MAX_VALUE) throw new GeneralSecurityException("SESSION_NOT_READY_OR_SIZE");
        long sequence=++sent; byte[] signature=Crypto.sign(local.getPrivate(),application(localId(),sequence,body));
        return Bytes.encode(out->{ out.writeByte(3); out.writeLong(sequence); Bytes.field(out,body); Bytes.field(out,signature); });
    }
    public byte[] unwrap(byte[] message) throws GeneralSecurityException,IOException {
        if(!confirmed()) throw new GeneralSecurityException("NOT_CONFIRMED");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(message));
        if(in.readUnsignedByte()!=3) throw new IOException("MESSAGE_TYPE"); long sequence=in.readLong(); byte[] body=field(in,14000),signature=field(in,512);
        if(in.read()!=-1||sequence!=received+1||!Crypto.verify(remote,application(remoteId(),sequence,body),signature)) throw new GeneralSecurityException("MESSAGE_PROOF_OR_REPLAY");
        received=sequence; return body;
    }
    public static byte[] field(DataInputStream in,int maximum) throws IOException { int length=in.readInt(); if(length<0||length>maximum||length>in.available()) throw new IOException("FIELD_BOUNDS"); byte[] bytes=new byte[length]; in.readFully(bytes); return bytes; }
}
