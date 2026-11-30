package org.mrbean.engine.security;

import org.mrbean.engine.records.*;
import java.io.*;
import java.security.*;
import java.util.*;

/** TEST_ONLY immutable SOS: a public certificate (identity only, never location) around a private encrypted observation.
 * An SOS has no lifecycle (2026-10-25: no open/close and no help text). It spreads through the mesh like any IMPORTANT
 * record, and its origin alerts direct neighbors a fixed number of times ({@link NeighborSosAlerts}).
 * The wire format is unchanged; the retired closure action (1) is refused everywhere. */
public final class SosEvent {
    public static final String PROFILE="TEST_ONLY_SOS_V1";
    public final String eventId;
    public final String originFingerprint;
    private final Envelope inner;
    private SosEvent(byte[] certificate,Envelope inner) throws Exception {
        this.inner=inner;
        DataInputStream in=input(certificate); byte[] body=Crypto.field(in,1024); PublicKey origin=Crypto.publicKey(Crypto.field(in,1024)); byte[] signature=Crypto.field(in,512);
        if(in.read()!=-1||!Crypto.verify(origin,body,signature)) throw new GeneralSecurityException("INVALID_EVENT_CERTIFICATE");
        DataInputStream b=input(body); if(!"MRBEAN-SOS-CERT-1".equals(Crypto.text(b,32))) throw new IOException();
        SourceStream source=new SourceStream(Crypto.text(b,128),Crypto.text(b,128),Crypto.text(b,128)); long sequence=b.readLong();
        if(b.read()!=-1||!source.fingerprint.equals(Crypto.fingerprint(origin))) throw new IOException(); eventId=source.recordId(sequence); originFingerprint=source.fingerprint;
        if(!inner.id().equals(eventId)) throw new GeneralSecurityException("INVALID_CREATION");
    }
    private static DataInputStream input(byte[] bytes) { return new DataInputStream(new ByteArrayInputStream(bytes)); }
    public static boolean isEvent(Envelope record) { return PROFILE.equals(record.profile); }
    /** plaintext = the observation JSON at the moment of the SOS (battery, location, time). */
    public static Envelope create(SourceStream source,long sequence,byte[] plaintext,KeyPair signing,PublicKey origin,PublicKey recipient) throws Exception {
        byte[] body=Bytes.encode(out->{Bytes.text(out,"MRBEAN-SOS-CERT-1"); Bytes.text(out,source.label); Bytes.text(out,source.fingerprint); Bytes.text(out,source.generation); out.writeLong(sequence);});
        byte[] signature=Crypto.sign(signing.getPrivate(),body);
        byte[] certificate=Bytes.encode(out->{Bytes.field(out,body); Bytes.field(out,signing.getPublic().getEncoded()); Bytes.field(out,signature);});
        Envelope inner=Crypto.seal(source,sequence,Envelope.Kind.IMPORTANT,plaintext,signing,origin,recipient);
        // Version 1 layout: certificate, action byte (always 0 = creation), empty proof, inner envelope.
        byte[] payload=Bytes.encode(out->{out.writeInt(1); Bytes.field(out,certificate); out.writeBoolean(false); Bytes.field(out,new byte[0]); Bytes.field(out,inner.canonicalBytes());});
        Envelope unsigned=new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),new byte[0]);
        Envelope result=new Envelope(inner.source,inner.sequence,Envelope.Kind.IMPORTANT,PROFILE,inner.recipientId,payload,signing.getPublic().getEncoded(),Crypto.sign(signing.getPrivate(),unsigned.signedBytes()));
        if(result.encodedSize()>8192) throw new GeneralSecurityException("SOS_TOO_LARGE"); return result;
    }
    public static SosEvent parse(Envelope outer) throws Exception {
        if(!isEvent(outer)||outer.kind!=Envelope.Kind.IMPORTANT||outer.encodedSize()>8192) throw new GeneralSecurityException("INVALID_SOS");
        PublicKey signer=Crypto.publicKey(outer.publicKey());
        if(!outer.source.fingerprint.equals(Crypto.fingerprint(signer))||!Crypto.verify(signer,outer.signedBytes(),outer.signature())) throw new GeneralSecurityException("INVALID_SOS_SIGNATURE");
        DataInputStream in=input(outer.payload()); if(in.readInt()!=1) throw new IOException();
        byte[] certificate=Crypto.field(in,2560); int action=in.readUnsignedByte(); if(action!=0) throw new GeneralSecurityException("SOS_CLOSURE_RETIRED"); byte[] proof=Crypto.field(in,4096); Envelope inner=EnvelopeCodec.decode(Crypto.field(in,8192));
        if(in.read()!=-1||proof.length!=0||!Envelope.LAB.equals(inner.profile)||!inner.id().equals(outer.id())||inner.kind!=outer.kind||!inner.recipientId.equals(outer.recipientId)||!Arrays.equals(inner.publicKey(),outer.publicKey())) throw new IOException();
        Crypto.validate(inner); return new SosEvent(certificate,inner);
    }
    /** False for a retained record of the retired closure kind (stored before 2026-10-25); such records are ignored. */
    public static boolean current(Envelope record) { try { parse(record); return true; } catch(Exception retired) { return false; } }
    /** Required at the repository boundary: signature, structure and the recipient every phone encrypts to. */
    public static void validate(Envelope record,PublicKey recipient) {
        Crypto.validate(record);
        if(!isEvent(record)) return;
        try { parse(record); if(!record.recipientId.equals(Crypto.fingerprint(recipient))) throw new GeneralSecurityException("FOREIGN_RECIPIENT"); }
        catch(Exception failure) { throw new IllegalArgumentException("INVALID_SOS",failure); }
    }
    public static byte[] open(Envelope record,PrivateKey key,PublicKey publicKey) throws GeneralSecurityException {
        try { return Crypto.open(parse(record).inner,key,publicKey); } catch(GeneralSecurityException failure) { throw failure; } catch(Exception failure) { throw new GeneralSecurityException("INVALID_SOS",failure); }
    }
    /** Current SOS events among the given records, one per event ID (retired closures skipped). */
    public static Map<String,SosEvent> events(List<Envelope> records) {
        Map<String,SosEvent> events=new TreeMap<>();
        for(Envelope record:records) if(isEvent(record)) try { SosEvent event=parse(record); events.put(event.eventId,event); } catch(Exception retired) { }
        return events;
    }
    /** Public metadata only: event ID and origin, never location. */
    public static String inventory(List<Envelope> records) {
        Map<String,SosEvent> events=events(records); StringBuilder text=new StringBuilder("TEST_ONLY SOS events (no open/close; a new request = a new ID): ").append(events.size()).append('\n');
        for(SosEvent event:events.values()) text.append(event.eventId).append(" origin=").append(event.originFingerprint, 0, 12).append('\n');
        return text.toString();
    }
}
