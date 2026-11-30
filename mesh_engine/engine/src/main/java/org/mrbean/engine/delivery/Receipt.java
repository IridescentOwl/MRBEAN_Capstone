package org.mrbean.engine.delivery;
import org.mrbean.engine.records.Bytes;
import org.mrbean.engine.security.Crypto;
import java.io.*;
import java.security.*;

/** Ingestion acceptance signed by the pinned (TEST_ONLY lab) ingest key. Proves storage acceptance only:
 * never rescue, never SOS closure. Carries no private payload. */
public final class Receipt {
    public final String recordId,contentHash,serverItem,acceptedAt; private final byte[] signature;
    private Receipt(String recordId,String contentHash,String serverItem,String acceptedAt,byte[] signature) {
        if(!recordId.matches("[0-9a-f]{64}")||!contentHash.matches("[0-9a-f]{64}")||!serverItem.matches("[A-Za-z0-9_.:-]{1,64}")||!acceptedAt.matches("[0-9A-Za-z:.+-]{1,40}")||signature.length==0||signature.length>512) throw new IllegalArgumentException("RECEIPT_FIELDS");
        this.recordId=recordId; this.contentHash=contentHash; this.serverItem=serverItem; this.acceptedAt=acceptedAt; this.signature=signature.clone();
    }
    private static byte[] body(String id,String hash,String item,String at) { return Bytes.encode(out->{ Bytes.text(out,"MRBEAN-RECEIPT-1"); Bytes.text(out,id); Bytes.text(out,hash); Bytes.text(out,item); Bytes.text(out,at); }); }
    public static Receipt issue(String id,String hash,String item,String at,PrivateKey ingest) throws GeneralSecurityException { return new Receipt(id,hash,item,at,Crypto.sign(ingest,body(id,hash,item,at))); }
    public boolean verify(PublicKey ingest) { try { return Crypto.verify(ingest,body(recordId,contentHash,serverItem,acceptedAt),signature); } catch(GeneralSecurityException|RuntimeException invalid) { return false; } }
    public byte[] encode() { return Bytes.encode(out->{ out.writeInt(1); Bytes.text(out,recordId); Bytes.text(out,contentHash); Bytes.text(out,serverItem); Bytes.text(out,acceptedAt); Bytes.field(out,signature); }); }
    public static Receipt decode(byte[] bytes) throws IOException {
        if(bytes.length>2048) throw new IOException("RECEIPT_SIZE");
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes));
        if(in.readInt()!=1) throw new IOException("RECEIPT_VERSION");
        try { Receipt receipt=new Receipt(Crypto.text(in,64),Crypto.text(in,64),Crypto.text(in,64),Crypto.text(in,40),Crypto.field(in,512)); if(in.read()!=-1) throw new IOException("TRAILING_RECEIPT"); return receipt; }
        catch(IllegalArgumentException malformed) { throw new IOException("MALFORMED_RECEIPT"); }
    }
}
