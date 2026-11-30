import com.sun.net.httpserver.*;
import org.mrbean.engine.delivery.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;

/** TEST_ONLY laptop ingest endpoint for Phase 10 (I3 OPEN). Not the deployed MRBEAN backend, no dispatch.
 * Stores encrypted envelopes idempotently by record ID and returns receipts signed with the lab ingest key.
 * Optional --decrypt shows a loopback-only lab "HQ" summary using the desktop lab recipient key. */
public final class LabIngestServer {
    private final Path store; private final PrivateKey ingest; private final PublicKey issuer,recipient; private final String token;
    private final int rejectEvery,dropEvery; private final KeyPair hq; private int newItems,requests;
    private LabIngestServer(Path root,String token,int rejectEvery,int dropEvery,boolean decrypt) throws Exception {
        Path keys=root.resolve(".tooling/lab-authority"); store=root.resolve(".tooling/lab-ingest"); Files.createDirectories(store.resolve("records")); Files.createDirectories(store.resolve("receipts"));
        ingest=Crypto.privateKey(Files.readAllBytes(keys.resolve("ingest-private.der"))); issuer=Crypto.publicKey(Files.readAllBytes(keys.resolve("issuer-public.der"))); recipient=Crypto.publicKey(Files.readAllBytes(keys.resolve("recipient-public.der")));
        hq=decrypt?new KeyPair(recipient,Crypto.privateKey(Files.readAllBytes(keys.resolve("recipient-private.der")))):null;
        this.token=token; this.rejectEvery=rejectEvery; this.dropEvery=dropEvery;
    }
    public static void main(String[] args) throws Exception {
        if(args.length<1) throw new IllegalArgumentException("Use ROOT [--port 8080] [--token TOKEN] [--reject-every N] [--drop-response-every N] [--decrypt]");
        Path root=Paths.get(args[0]).toAbsolutePath().normalize(); int port=8080,reject=0,drop=0; String token=""; boolean decrypt=false;
        for(int i=1;i<args.length;i++) switch(args[i]) {
            case "--port": port=Integer.parseInt(args[++i]); break; case "--token": token=args[++i]; break;
            case "--reject-every": reject=Integer.parseInt(args[++i]); break; case "--drop-response-every": drop=Integer.parseInt(args[++i]); break;
            case "--decrypt": decrypt=true; break; default: throw new IllegalArgumentException("UNKNOWN_OPTION "+args[i]);
        }
        LabIngestServer lab=new LabIngestServer(root,token,reject,drop,decrypt);
        HttpServer server=HttpServer.create(new InetSocketAddress(port),0);
        server.createContext("/mrbean/v1/health",lab::health); server.createContext("/mrbean/v1/records",lab::records); server.createContext("/mrbean/v1/lab/summary",lab::summary);
        server.setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor()); server.start();
        System.out.println("TEST_ONLY MRBEAN lab ingest listening on port "+port+" base path /mrbean (phone URL: http://<this-laptop-LAN-IP>:"+port+"/mrbean)");
        System.out.println("Token required="+(!token.isEmpty())+" rejectEvery="+reject+" dropResponseEvery="+drop+" decryptSummary="+decrypt+" store="+lab.store);
    }
    private boolean authorized(HttpExchange exchange) throws IOException {
        if(token.isEmpty()||token.equals(exchange.getRequestHeaders().getFirst("X-MRBEAN-Lab-Token"))) return true;
        respond(exchange,401,"UNAUTHORIZED".getBytes(StandardCharsets.UTF_8)); log("AUTH_REJECTED from "+exchange.getRemoteAddress()); return false;
    }
    private static void respond(HttpExchange exchange,int code,byte[] body) throws IOException { exchange.sendResponseHeaders(code,body.length); try(OutputStream out=exchange.getResponseBody()) { out.write(body); } }
    private static void log(String line) { System.out.println(Instant.now()+" "+line); }
    private synchronized void health(HttpExchange exchange) throws IOException {
        try {
            if(!authorized(exchange)) return; String query=exchange.getRequestURI().getQuery(); String nonce=query==null||!query.startsWith("nonce=")?"":query.substring(6);
            if(!nonce.matches("[0-9a-f]{64}")) { respond(exchange,400,new byte[0]); return; }
            String body=HttpDeliveryAdapter.healthBody(nonce); byte[] signature=Crypto.sign(ingest,body.getBytes(StandardCharsets.UTF_8));
            respond(exchange,200,Bytes.encode(out->{ Bytes.text(out,body); Bytes.field(out,signature); })); log("HEALTH ok from "+exchange.getRemoteAddress());
        } catch(GeneralSecurityException failure) { respond(exchange,500,new byte[0]); }
    }
    private synchronized void records(HttpExchange exchange) throws IOException {
        if(!"POST".equals(exchange.getRequestMethod())) { respond(exchange,405,new byte[0]); return; }
        if(!authorized(exchange)) return; requests++;
        byte[] request; try(InputStream in=exchange.getRequestBody()) { request=DebugReader.read(in,8*8300+16); } catch(IOException tooLarge) { respond(exchange,413,new byte[0]); return; }
        List<byte[]> answers=new ArrayList<>();
        try {
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(request)); int count=in.readInt(); if(count<1||count>HttpDeliveryAdapter.MAX_BATCH) throw new IOException("COUNT");
            for(int i=0;i<count;i++) answers.add(item(Crypto.field(in,8192))); if(in.read()!=-1) throw new IOException("TRAILING");
        } catch(IOException malformed) { respond(exchange,400,new byte[0]); log("INGESTION_REJECTED malformed batch"); return; }
        if(dropEvery>0&&requests%dropEvery==0) { log("LAB_FAULT stored batch but dropped the response (client must treat as ambiguous)"); exchange.close(); return; }
        byte[] response=Bytes.encode(out->{ out.writeInt(answers.size()); for(byte[] answer:answers) out.write(answer); });
        respond(exchange,200,response);
    }
    private byte[] item(byte[] bytes) {
        String id="0000000000000000000000000000000000000000000000000000000000000000",hash=id;
        try {
            Envelope record=EnvelopeCodec.decode(bytes); id=record.id(); hash=record.contentHash(); SosEvent.validate(record,issuer,recipient);
            Path saved=store.resolve("records").resolve(id+".bin"),receiptFile=store.resolve("receipts").resolve(id+".bin");
            if(Files.exists(saved)) {
                if(!Bytes.hash(Files.readAllBytes(saved)).equals(hash)) return answer(id,hash,1,"CONFLICT",new byte[0]);
                log("DUPLICATE id="+id.substring(0,12)+" -> same stored receipt"); return answer(id,hash,0,"ACCEPTED",Files.readAllBytes(receiptFile));
            }
            newItems++;
            if(rejectEvery>0&&newItems%rejectEvery==0) { log("LAB_FAULT injected rejection id="+id.substring(0,12)); return answer(id,hash,1,"LAB_INJECTED_REJECTION",new byte[0]); }
            byte[] receipt=Receipt.issue(id,hash,"lab-"+id.substring(0,16),Instant.now().toString(),ingest).encode();
            Files.write(receiptFile,receipt); Files.write(saved,bytes);
            log("STORED "+record.kind+" profile="+record.profile+" id="+id.substring(0,12)); return answer(id,hash,0,"ACCEPTED",receipt);
        } catch(Exception invalid) { log("REJECTED invalid envelope"); return answer(id,hash,1,"INVALID_ENVELOPE",new byte[0]); }
    }
    private static byte[] answer(String id,String hash,int status,String reason,byte[] receipt) { return Bytes.encode(out->{ Bytes.text(out,id); Bytes.text(out,hash); out.writeByte(status); Bytes.text(out,reason); Bytes.field(out,receipt); }); }
    private synchronized void summary(HttpExchange exchange) throws IOException {
        if(!exchange.getRemoteAddress().getAddress().isLoopbackAddress()) { respond(exchange,403,new byte[0]); return; }
        List<Envelope> records=new ArrayList<>();
        try(DirectoryStream<Path> files=Files.newDirectoryStream(store.resolve("records"))) { for(Path file:files) records.add(EnvelopeCodec.decode(Files.readAllBytes(file))); }
        StringBuilder text=new StringBuilder("TEST_ONLY MRBEAN LAB INGEST - not a rescue dispatch system\nStored encrypted records="+records.size()+"\n");
        int important=0; for(Envelope r:records) if(r.kind==Envelope.Kind.IMPORTANT) important++; text.append("Protected (SOS create/close)=").append(important).append('\n');
        try { text.append(SosEvent.inventory(records)); } catch(RuntimeException invalid) { text.append("SOS inventory unavailable\n"); }
        if(hq!=null) {
            text.append("\n--- LAB HQ DECRYPTED VIEW (loopback only; synthetic/lab data) ---\n");
            Map<String,Envelope> latest=new TreeMap<>();
            for(Envelope r:records) { if(r.kind==Envelope.Kind.IMPORTANT) { try { text.append("SOS/closure ").append(r.id().substring(0,12)).append(" source=").append(r.source.label.substring(0,Math.min(12,r.source.label.length()))).append(": ").append(new String(Crypto.open(r,hq.getPrivate(),hq.getPublic()),StandardCharsets.UTF_8).replace('\n',' ')).append('\n'); } catch(GeneralSecurityException e) { text.append("SOS ").append(r.id().substring(0,12)).append(" NOT_DECRYPTABLE\n"); } }
                else { String key=r.source.key(); Envelope current=latest.get(key); if(current==null||r.sequence>current.sequence) latest.put(key,r); } }
            for(Envelope r:latest.values()) try { text.append("Latest routine source=").append(r.source.label.substring(0,Math.min(12,r.source.label.length()))).append(" seq=").append(r.sequence).append(": ").append(new String(Crypto.open(r,hq.getPrivate(),hq.getPublic()),StandardCharsets.UTF_8)).append('\n'); } catch(GeneralSecurityException e) { text.append("Routine NOT_DECRYPTABLE\n"); }
        }
        exchange.getResponseHeaders().set("Content-Type","text/plain; charset=utf-8"); respond(exchange,200,text.toString().getBytes(StandardCharsets.UTF_8));
    }
    private static final class DebugReader { static byte[] read(InputStream in,int maximum) throws IOException { ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] b=new byte[4096]; int n; while((n=in.read(b))!=-1) { if(out.size()+n>maximum) throw new IOException("TOO_LARGE"); out.write(b,0,n); } return out.toByteArray(); } }
}
