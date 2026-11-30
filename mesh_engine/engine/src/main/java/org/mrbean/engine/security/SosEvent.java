package org.mrbean.engine.security;

import org.mrbean.engine.records.*;
import java.io.*;
import java.security.*;
import java.util.*;

/** TEST_ONLY immutable public closure evidence surrounding a private encrypted observation.
 * Public certificates contain identity/action only, never help text or location. */
public final class SosEvent {
    public static final String PROFILE="TEST_ONLY_SOS_V1";
    public interface Proof { byte[] issue(String scope) throws Exception; }
    public final String eventId;
    public final String originFingerprint;
    public final boolean closed;
    private final byte[] certificate,proof;
    private final Envelope inner;
    private SosEvent(byte[] certificate,boolean closed,byte[] proof,Envelope inner) throws Exception {
        this.certificate=certificate; this.closed=closed; this.proof=proof; this.inner=inner;
        DataInputStream in=input(certificate); byte[] body=Crypto.field(in,1024); PublicKey origin=Crypto.publicKey(Crypto.field(in,1024)); byte[] signature=Crypto.field(in,512);
        if(in.read()!=-1||!Crypto.verify(origin,body,signature)) throw new GeneralSecurityException("INVALID_EVENT_CERTIFICATE");
        DataInputStream b=input(body); if(!"MRBEAN-SOS-CERT-1".equals(Crypto.text(b,32))) throw new IOException();
        SourceStream source=new SourceStream(Crypto.text(b,128),Crypto.text(b,128),Crypto.text(b,128)); long sequence=b.readLong();
        if(b.read()!=-1||!source.fingerprint.equals(Crypto.fingerprint(origin))) throw new IOException(); eventId=source.recordId(sequence); originFingerprint=source.fingerprint;
        if(!closed&&(!inner.id().equals(eventId)||proof.length!=0)) throw new GeneralSecurityException("INVALID_CREATION");
        if(closed&&proof.length==0&&!inner.source.fingerprint.equals(source.fingerprint)) throw new GeneralSecurityException("FOREIGN_CLOSURE_DENIED");
    }
    private static DataInputStream input(byte[] bytes) { return new DataInputStream(new ByteArrayInputStream(bytes)); }
    public static boolean isEvent(Envelope record) { return PROFILE.equals(record.profile); }
    public static Envelope create(SourceStream source,long sequence,byte[] plaintext,KeyPair signing,PublicKey origin,PublicKey recipient) throws Exception {
        byte[] body=Bytes.encode(out->{Bytes.text(out,"MRBEAN-SOS-CERT-1"); Bytes.text(out,source.label); Bytes.text(out,source.fingerprint); Bytes.text(out,source.generation); out.writeLong(sequence);});
        byte[] signature=Crypto.sign(signing.getPrivate(),body);
        byte[] certificate=Bytes.encode(out->{Bytes.field(out,body); Bytes.field(out,signing.getPublic().getEncoded()); Bytes.field(out,signature);});
        return wrap(certificate,false,new byte[0],Crypto.seal(source,sequence,Envelope.Kind.IMPORTANT,plaintext,signing,origin,recipient),signing);
    }
    public static String closureScope(String eventId,SourceStream actor,long sequence) { return Bytes.hash(Bytes.encode(out->{Bytes.text(out,"MRBEAN-SOS-CLOSE-1"); Bytes.text(out,eventId); Bytes.text(out,actor.recordId(sequence));})); }
    public static Envelope close(Envelope event,SourceStream actor,long sequence,KeyPair signing,PublicKey origin,PublicKey recipient,Proof rescuer) throws Exception {
        SosEvent previous=parse(event); byte[] proof=rescuer==null?new byte[0]:rescuer.issue(closureScope(previous.eventId,actor,sequence));
        Envelope inner=Crypto.seal(actor,sequence,Envelope.Kind.IMPORTANT,"TEST_ONLY CLOSED".getBytes(java.nio.charset.StandardCharsets.UTF_8),signing,origin,recipient);
        // Validate even locally: a caller cannot close another source by omitting its proof.
        new SosEvent(previous.certificate,true,proof,inner);
        return wrap(previous.certificate,true,proof,inner,signing);
    }
    private static Envelope wrap(byte[] certificate,boolean closed,byte[] proof,Envelope inner,KeyPair signing) throws Exception {
        byte[] payload=Bytes.encode(out->{out.writeInt(1); Bytes.field(out,certificate); out.writeBoolean(closed); Bytes.field(out,proof); Bytes.field(out,inner.canonicalBytes());});
        Envelope unsigned=new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),new byte[0]);
        Envelope result=new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),Crypto.sign(signing.getPrivate(),unsigned.signedBytes()));
        if(result.encodedSize()>8192) throw new GeneralSecurityException("SOS_TOO_LARGE"); return result;
    }
    public static SosEvent parse(Envelope outer) throws Exception {
        if(!isEvent(outer)||outer.kind!=Envelope.Kind.IMPORTANT||outer.encodedSize()>8192) throw new GeneralSecurityException("INVALID_SOS");
        PublicKey signer=Crypto.publicKey(outer.publicKey());
        if(!outer.source.fingerprint.equals(Crypto.fingerprint(signer))||!Crypto.verify(signer,outer.signedBytes(),outer.signature())) throw new GeneralSecurityException("INVALID_SOS_SIGNATURE");
        DataInputStream in=input(outer.payload()); if(in.readInt()!=1) throw new IOException();
        byte[] certificate=Crypto.field(in,2560); int action=in.readUnsignedByte(); if(action>1) throw new IOException("SOS_ACTION"); boolean closed=action==1; byte[] proof=Crypto.field(in,4096); Envelope inner=EnvelopeCodec.decode(Crypto.field(in,8192));
        if(in.read()!=-1||!Envelope.LAB.equals(inner.profile)||!inner.id().equals(outer.id())||inner.kind!=outer.kind||!inner.recipientId.equals(outer.recipientId)||!Arrays.equals(inner.publicKey(),outer.publicKey())) throw new IOException();
        Crypto.validate(inner); return new SosEvent(certificate,closed,proof,inner);
    }
    /** Required at the repository boundary, including relayed closures. */
    public static void validate(Envelope record,PublicKey issuer,PublicKey recipient) {
        Crypto.validate(record);
        if(!isEvent(record)) return;
        try { SosEvent event=parse(record); if(!record.recipientId.equals(Crypto.fingerprint(recipient))||(event.closed&&event.proof.length>0&&!RescuerEncounter.verify(issuer,recipient,closureScope(event.eventId,record.source,record.sequence),event.proof))) throw new GeneralSecurityException("UNAUTHORIZED_CLOSURE"); }
        catch(Exception failure) { throw new IllegalArgumentException("INVALID_SOS_AUTHORITY",failure); }
    }
    public static byte[] open(Envelope record,PrivateKey key,PublicKey publicKey) throws GeneralSecurityException {
        try { return Crypto.open(parse(record).inner,key,publicKey); } catch(GeneralSecurityException failure) { throw failure; } catch(Exception failure) { throw new GeneralSecurityException("INVALID_SOS",failure); }
    }
    /** Closure wins over any old creation copy. Multiple assertions remain retained, never overwritten. */
    public static String inventory(List<Envelope> records) {
        Map<String,Boolean> states=new TreeMap<>(); Map<String,Integer> closures=new HashMap<>();
        for(Envelope record:records) if(isEvent(record)) try { SosEvent event=parse(record); states.put(event.eventId,Boolean.TRUE.equals(states.get(event.eventId))||event.closed); if(event.closed) closures.put(event.eventId,(closures.containsKey(event.eventId)?closures.get(event.eventId):0)+1); } catch(Exception failure) { throw new IllegalArgumentException("INVALID_STORED_EVENT",failure); }
        StringBuilder text=new StringBuilder("TEST_ONLY event metadata / G4 new request = new ID\n");
        for(Map.Entry<String,Boolean> state:states.entrySet()) text.append(state.getKey()).append(state.getValue()?" CLOSED":" ACTIVE").append(" closureAssertions=").append((closures.containsKey(state.getKey())?closures.get(state.getKey()):0)).append('\n');
        return text.toString();
    }
}
