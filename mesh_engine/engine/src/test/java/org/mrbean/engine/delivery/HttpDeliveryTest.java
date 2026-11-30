package org.mrbean.engine.delivery;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import org.mrbean.engine.storage.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Real loopback HTTP + real signed envelopes + on-disk SQLite. A controlled local adapter, not the deployed MRBEAN service. */
public final class HttpDeliveryTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    static KeyPair ingest,signer,origin,recipient,issuer,impostor;
    @BeforeClass public static void keys() throws Exception { ingest=Crypto.rsa(); signer=Crypto.rsa(); origin=Crypto.rsa(); recipient=Crypto.rsa(); issuer=Crypto.rsa(); impostor=Crypto.rsa(); }
    /** Minimal raw-socket lab endpoint with fault switches; mirrors tools/LabIngestServer.java wire behavior.
     * (Android unit tests compile against android.jar, which hides the JDK HttpServer.) */
    static final class Lab implements AutoCloseable {
        final ServerSocket socket; final Map<String,byte[]> stored=new java.util.concurrent.ConcurrentHashMap<>(),receipts=new java.util.concurrent.ConcurrentHashMap<>();
        volatile String token=""; volatile boolean dropNext,captivePortal,wrongKey; final Set<String> reject=java.util.concurrent.ConcurrentHashMap.newKeySet(); volatile int uploads;
        Lab() throws IOException {
            socket=new ServerSocket(0,16,InetAddress.getLoopbackAddress());
            Thread thread=new Thread(()->{ while(!socket.isClosed()) { try(Socket client=socket.accept()) { serve(client); } catch(IOException|GeneralSecurityException ignored) { } } },"lab-ingest-test"); thread.setDaemon(true); thread.start();
        }
        private static String line(InputStream in) throws IOException { StringBuilder b=new StringBuilder(); int c; while((c=in.read())!=-1&&c!='\n') if(c!='\r') b.append((char)c); return b.toString(); }
        private static void respond(OutputStream out,int code,byte[] body) throws IOException { out.write(("HTTP/1.1 "+code+" LAB\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); out.write(body); out.flush(); }
        private void serve(Socket client) throws IOException,GeneralSecurityException {
            client.setSoTimeout(5000); InputStream raw=new BufferedInputStream(client.getInputStream()); OutputStream out=client.getOutputStream();
            String path=line(raw).split(" ")[1]; Map<String,String> headers=new HashMap<>();
            for(String header=line(raw);!header.isEmpty();header=line(raw)) { int colon=header.indexOf(':'); headers.put(header.substring(0,colon).trim().toLowerCase(Locale.ROOT),header.substring(colon+1).trim()); }
            byte[] request=new byte[Integer.parseInt(headers.containsKey("content-length")?headers.get("content-length"):"0")]; new DataInputStream(raw).readFully(request);
            if(!token.equals(headers.containsKey("x-mrbean-lab-token")?headers.get("x-mrbean-lab-token"):"")) { respond(out,401,new byte[0]); return; }
            KeyPair key=wrongKey?impostor:ingest;
            if(path.startsWith("/mrbean/v1/health?nonce=")) {
                String text=HttpDeliveryAdapter.healthBody(path.substring(path.indexOf('=')+1)); byte[] signature=Crypto.sign(key.getPrivate(),text.getBytes(StandardCharsets.UTF_8));
                respond(out,200,captivePortal?"<html>Welcome to shelter Wi-Fi</html>".getBytes(StandardCharsets.UTF_8):Bytes.encode(o->{ Bytes.text(o,text); Bytes.field(o,signature); })); return;
            }
            if(!path.equals("/mrbean/v1/records")) { respond(out,404,new byte[0]); return; }
            uploads++; DataInputStream in=new DataInputStream(new ByteArrayInputStream(request)); int count=in.readInt(); ByteArrayOutputStream answers=new ByteArrayOutputStream(); DataOutputStream answer=new DataOutputStream(answers);
            for(int i=0;i<count;i++) { byte[] bytes=Crypto.field(in,8192); Envelope record=EnvelopeCodec.decode(bytes); String id=record.id(),hash=record.contentHash(); Bytes.text(answer,id); Bytes.text(answer,hash);
                if(reject.contains(id)) { answer.writeByte(1); Bytes.text(answer,"LAB_INJECTED_REJECTION"); Bytes.field(answer,new byte[0]); continue; }
                if(!stored.containsKey(id)) { stored.put(id,bytes); receipts.put(id,Receipt.issue(id,hash,"lab-"+id.substring(0,8),"2026-10-12T00:00:00Z",key.getPrivate()).encode()); }
                answer.writeByte(0); Bytes.text(answer,"ACCEPTED"); Bytes.field(answer,receipts.get(id)); }
            if(dropNext) { dropNext=false; return; } // Stored, but the connection closes before the phone sees an answer.
            respond(out,200,Bytes.encode(o->{ o.writeInt(count); o.write(answers.toByteArray()); }));
        }
        String base() { return "http://127.0.0.1:"+socket.getLocalPort()+"/mrbean"; }
        public void close() throws IOException { socket.close(); }
    }
    HttpDeliveryAdapter adapter(String base,String token) throws Exception { return new HttpDeliveryAdapter(base,token,ingest.getPublic(),url->(HttpURLConnection)url.openConnection()); }
    RecordRepository repository() throws IOException { RecordRepository repo=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),r->SosEvent.validate(r,issuer.getPublic(),recipient.getPublic())); repo.setLimits(64,1<<20,8192); return repo; }
    SourceStream source() throws GeneralSecurityException { return new SourceStream("LAB_SURVIVOR",Crypto.fingerprint(signer.getPublic()),"g"); }
    Envelope routine(long n) throws GeneralSecurityException { return Crypto.seal(source(),n,Envelope.Kind.ROUTINE,("TEST_ONLY routine "+n).getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient.getPublic()); }
    static DeliveryRunner.Store store(RecordRepository repo,PublicKey key) { return new DeliveryRunner.Store() {
        public List<Envelope> pending(int limit) { return repo.pendingDelivery(limit); }
        public boolean receipt(Receipt r) { assertTrue(r.verify(key)); return repo.storeReceipt(r.recordId,r.contentHash,r.encode()); }
        public void attempt(String id,String outcome) { repo.deliveryAttempt(id,outcome); } }; }
    @Test public void probeAcceptsOnlySignedMrbeanHealthAndClassifiesFailures() throws Exception {
        try(Lab lab=new Lab()) {
            assertEquals(DeliveryAdapter.ProbeOutcome.SUCCESS,adapter(lab.base(),"").probe());
            lab.captivePortal=true; assertEquals("captive portal 200 is not MRBEAN",DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE,adapter(lab.base(),"").probe()); lab.captivePortal=false;
            lab.wrongKey=true; assertEquals(DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE,adapter(lab.base(),"").probe()); lab.wrongKey=false;
            lab.token="secret"; assertEquals(DeliveryAdapter.ProbeOutcome.AUTH_REJECTED,adapter(lab.base(),"").probe()); assertEquals(DeliveryAdapter.ProbeOutcome.SUCCESS,adapter(lab.base(),"secret").probe());
            assertEquals(DeliveryAdapter.ProbeOutcome.NETWORK_UNAVAILABLE,new HttpDeliveryAdapter(lab.base(),"",ingest.getPublic(),url->null).probe());
        }
        int closedPort; try(ServerSocket socket=new ServerSocket(0,1,InetAddress.getLoopbackAddress())) { closedPort=socket.getLocalPort(); }
        assertEquals(DeliveryAdapter.ProbeOutcome.SERVICE_UNAVAILABLE,adapter("http://127.0.0.1:"+closedPort+"/mrbean","").probe());
    }
    @Test public void lostResponseRetriesSameIdsToOneStoredItemAndStableReceipt() throws Exception {
        try(Lab lab=new Lab(); RecordRepository repo=repository()) {
            for(long n=1;n<=3;n++) assertTrue(repo.insert(routine(n)).durable());
            lab.dropNext=true; DeliveryRunner.Result first=DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true);
            assertEquals(3,first.ambiguous); assertEquals(3,lab.stored.size()); assertEquals("server stored, phone keeps work",3,repo.pendingDeliveryCount());
            Map<String,byte[]> receiptsBefore=new HashMap<>(lab.receipts);
            DeliveryRunner.Result retry=DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true);
            assertEquals(3,retry.newReceipts); assertEquals("one logical stored item per ID",3,lab.stored.size()); assertEquals(0,repo.pendingDeliveryCount());
            for(String id:receiptsBefore.keySet()) assertArrayEquals("stable receipt",receiptsBefore.get(id),lab.receipts.get(id));
            assertEquals(2,lab.uploads); DeliveryRunner.Result nothing=DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true); assertEquals("NOTHING_PENDING",nothing.stop); assertEquals(2,lab.uploads);
        }
    }
    @Test public void partialBatchAcceptanceKeepsRejectedItemPendingAndCountsAttempt() throws Exception {
        try(Lab lab=new Lab(); RecordRepository repo=repository()) {
            Envelope a=routine(1),b=routine(2),c=routine(3); for(Envelope e:Arrays.asList(a,b,c)) repo.insert(e); lab.reject.add(b.id());
            DeliveryRunner.Result result=DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true);
            assertEquals(2,result.newReceipts); assertEquals(1,repo.pendingDeliveryCount()); assertEquals(b.id(),repo.pendingDelivery(8).get(0).id()); assertEquals(1,repo.deliveryAttempts(b.id())); assertTrue(repo.hasReceipt(a.id(),a.contentHash()));
        }
    }
    @Test public void forgedReceiptNeverRetiresWorkAndAuthRejectionIsDistinct() throws Exception {
        try(Lab lab=new Lab(); RecordRepository repo=repository()) {
            repo.insert(routine(1)); lab.wrongKey=true;
            DeliveryRunner.Result forged=DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true); assertEquals(1,forged.ambiguous); assertEquals(1,repo.pendingDeliveryCount());
            lab.wrongKey=false; lab.token="secret"; List<DeliveryAdapter.Item> denied=adapter(lab.base(),"wrong").upload(repo.pendingDelivery(8));
            assertEquals(DeliveryAdapter.ItemStatus.REJECTED,denied.get(0).status); assertEquals("AUTH_REJECTED",denied.get(0).reason); assertEquals(1,repo.pendingDeliveryCount());
        }
    }
    @Test public void sosUploadedFirstAndBackendAcceptanceDoesNotCloseIt() throws Exception {
        try(Lab lab=new Lab(); RecordRepository repo=repository()) {
            for(long n=1;n<=9;n++) repo.insert(routine(n)); Envelope sos=SosEvent.create(source(),10,"TEST_ONLY trapped on roof".getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient.getPublic()); repo.insert(sos);
            assertEquals("protected first, then newest routine",sos.id(),repo.pendingDelivery(8).get(0).id()); assertEquals(9,repo.pendingDelivery(8).get(1).sequence);
            DeliveryRunner.upload(adapter(lab.base(),""),store(repo,ingest.getPublic()),()->true);
            assertTrue(repo.hasReceipt(sos.id(),sos.contentHash())); assertTrue(SosEvent.inventory(repo.records()).contains(" ACTIVE")); assertFalse(SosEvent.inventory(repo.records()).contains("CLOSED"));
        }
    }
    @Test public void staleGatewayStopsBeforeUploadAndReceiptsPropagateToReplicas() throws Exception {
        try(Lab lab=new Lab(); RecordRepository gateway=repository(); RecordRepository replica=repository()) {
            Envelope e=routine(1); gateway.insert(e); replica.insert(e);
            assertEquals("GATEWAY_STALE_RECHECK_NEXT_PROBE",DeliveryRunner.upload(adapter(lab.base(),""),store(gateway,ingest.getPublic()),()->false).stop); assertEquals(0,lab.uploads);
            DeliveryRunner.upload(adapter(lab.base(),""),store(gateway,ingest.getPublic()),()->true);
            // Body 43 carries the stored bytes; replicas verify under the pinned key before retiring their own copy.
            for(byte[] bytes:gateway.receipts(0,8)) { Receipt r=Receipt.decode(bytes); assertTrue(r.verify(ingest.getPublic())); assertFalse(r.verify(impostor.getPublic())); replica.storeReceipt(r.recordId,r.contentHash,r.encode()); }
            assertEquals(0,replica.pendingDeliveryCount()); assertEquals(1,replica.count()); assertFalse("receipts never duplicate",replica.storeReceipt(e.id(),e.contentHash(),gateway.receipts(0,1).get(0)));
        }
    }
}
