package org.mrbean.engine.delivery;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.Crypto;
import java.io.*;
import java.net.*;
import java.security.PublicKey;
import java.util.*;

/** TEST_ONLY lab HTTP contract (I3 OPEN): signed health proof and binary batch upload with signed per-item receipts.
 * Envelopes stay encrypted end to end; only the holder of the recipient key can read them at the ingest side. */
public final class HttpDeliveryAdapter implements DeliveryAdapter {
    public interface Connections { HttpURLConnection open(URL url) throws IOException; }
    public static final int PROBE_TIMEOUT=10000,UPLOAD_TIMEOUT=20000,MAX_BATCH=8;
    private final URL base; private final String token; private final PublicKey ingest; private final Connections connections;
    public HttpDeliveryAdapter(String base,String token,PublicKey ingest,Connections connections) throws MalformedURLException {
        URL parsed=new URL(base.endsWith("/")?base.substring(0,base.length()-1):base);
        if(!"http".equals(parsed.getProtocol())&&!"https".equals(parsed.getProtocol())) throw new MalformedURLException("INGEST_SCHEME");
        if(token!=null&&!token.matches("[A-Za-z0-9_.-]{0,128}")) throw new IllegalArgumentException("INGEST_TOKEN");
        this.base=parsed; this.token=token==null?"":token; this.ingest=ingest; this.connections=connections;
    }
    public static String healthBody(String nonce) { return "MRBEAN-HEALTH-1:"+nonce; }
    private HttpURLConnection open(String path,int timeout) throws IOException {
        HttpURLConnection connection=connections.open(new URL(base.toString()+path)); if(connection==null) throw new NoRouteToHostException("NO_NETWORK");
        // Half for connect, half for response: the total stays inside the configured budget.
        connection.setConnectTimeout(timeout/2); connection.setReadTimeout(timeout/2); connection.setUseCaches(false); connection.setInstanceFollowRedirects(false);
        if(!token.isEmpty()) connection.setRequestProperty("X-MRBEAN-Lab-Token",token); return connection;
    }
    static ProbeOutcome classify(IOException failure) {
        if(failure instanceof SocketTimeoutException) return ProbeOutcome.TIMEOUT;
        if(failure instanceof ConnectException) return ProbeOutcome.SERVICE_UNAVAILABLE;
        return ProbeOutcome.NETWORK_UNAVAILABLE;
    }
    private static byte[] read(InputStream input,int maximum) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] block=new byte[4096]; int n;
        while((n=input.read(block))!=-1) { if(out.size()+n>maximum) throw new IOException("RESPONSE_TOO_LARGE"); out.write(block,0,n); } return out.toByteArray();
    }
    public ProbeOutcome probe() {
        String nonce=Bytes.hash(Crypto.random(32)); HttpURLConnection connection=null;
        try {
            connection=open("/v1/health?nonce="+nonce,PROBE_TIMEOUT); int code=connection.getResponseCode();
            if(code==401||code==403) return ProbeOutcome.AUTH_REJECTED;
            if(code!=200) return ProbeOutcome.SERVICE_UNAVAILABLE;
            byte[] response;
            try { response=read(connection.getInputStream(),4096); } catch(IOException tooLarge) { return tooLarge instanceof SocketTimeoutException?ProbeOutcome.TIMEOUT:ProbeOutcome.SERVICE_UNAVAILABLE; }
            // A captive portal or unrelated server returning 200 is reachable but is not a confirmed MRBEAN service.
            try {
                DataInputStream in=new DataInputStream(new ByteArrayInputStream(response)); String body=Crypto.text(in,128); byte[] signature=Crypto.field(in,512);
                return in.read()==-1&&healthBody(nonce).equals(body)&&Crypto.verify(ingest,body.getBytes(java.nio.charset.StandardCharsets.UTF_8),signature)?ProbeOutcome.SUCCESS:ProbeOutcome.SERVICE_UNAVAILABLE;
            } catch(IOException malformed) { return ProbeOutcome.SERVICE_UNAVAILABLE; }
        } catch(IOException failure) { return classify(failure); }
        catch(Exception invalid) { return ProbeOutcome.SERVICE_UNAVAILABLE; }
        finally { if(connection!=null) connection.disconnect(); }
    }
    public List<Item> upload(List<Envelope> batch) {
        List<Item> items=new ArrayList<>(); if(batch.isEmpty()) return items;
        if(batch.size()>MAX_BATCH) throw new IllegalArgumentException("BATCH_SIZE");
        HttpURLConnection connection=null; boolean sent=false;
        try {
            byte[] body=Bytes.encode(out->{ out.writeInt(batch.size()); for(Envelope e:batch) Bytes.field(out,e.canonicalBytes()); });
            connection=open("/v1/records",UPLOAD_TIMEOUT); connection.setDoOutput(true); connection.setRequestMethod("POST"); connection.setFixedLengthStreamingMode(body.length); connection.setRequestProperty("Content-Type","application/octet-stream");
            try(OutputStream out=connection.getOutputStream()) { sent=true; out.write(body); }
            int code=connection.getResponseCode();
            if(code==401||code==403) return all(batch,ItemStatus.REJECTED,"AUTH_REJECTED");
            if(code==400||code==413) return all(batch,ItemStatus.REJECTED,"INGESTION_REJECTED_HTTP_"+code);
            if(code!=200) return all(batch,ItemStatus.AMBIGUOUS,"SERVICE_HTTP_"+code);
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(read(connection.getInputStream(),65536)));
            int count=in.readInt(); if(count<0||count>MAX_BATCH) throw new IOException("RESPONSE_COUNT");
            Map<String,Item> answered=new HashMap<>();
            for(int i=0;i<count;i++) {
                String id=Crypto.text(in,64),hash=Crypto.text(in,64); int status=in.readUnsignedByte(); String reason=Crypto.text(in,64); byte[] receiptBytes=Crypto.field(in,2048);
                Envelope requested=null; for(Envelope e:batch) if(e.id().equals(id)&&e.contentHash().equals(hash)) requested=e;
                if(requested==null||answered.containsKey(id)) throw new IOException("RESPONSE_ITEM_NOT_REQUESTED");
                Item item;
                if(status==0) {
                    Receipt receipt=Receipt.decode(receiptBytes);
                    // An unverifiable or mismatched receipt cannot retire delivery work; the outcome stays ambiguous.
                    item=receipt.verify(ingest)&&receipt.recordId.equals(id)&&receipt.contentHash.equals(hash)?new Item(id,hash,ItemStatus.ACCEPTED,"ACCEPTED",receipt):new Item(id,hash,ItemStatus.AMBIGUOUS,"RECEIPT_INVALID",null);
                } else item=new Item(id,hash,ItemStatus.REJECTED,reason.matches("[A-Z0-9_]{1,64}")?reason:"INGESTION_REJECTED",null);
                answered.put(id,item);
            }
            if(in.read()!=-1) throw new IOException("TRAILING_RESPONSE");
            for(Envelope e:batch) items.add(answered.containsKey(e.id())?answered.get(e.id()):new Item(e.id(),e.contentHash(),ItemStatus.AMBIGUOUS,"NOT_ANSWERED",null));
            return items;
        } catch(IOException failure) {
            // Once bytes may have left the phone, a timeout/reset does not prove the server stored nothing.
            return all(batch,sent?ItemStatus.AMBIGUOUS:ItemStatus.REJECTED,sent?"RESPONSE_LOST_OR_INVALID":"NOT_SENT_"+classify(failure));
        } finally { if(connection!=null) connection.disconnect(); }
    }
    private static List<Item> all(List<Envelope> batch,ItemStatus status,String reason) { List<Item> items=new ArrayList<>(); for(Envelope e:batch) items.add(new Item(e.id(),e.contentHash(),status,reason,null)); return items; }
}
