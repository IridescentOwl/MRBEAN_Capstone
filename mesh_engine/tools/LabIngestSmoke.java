import org.mrbean.engine.delivery.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Desktop smoke check: real HttpDeliveryAdapter against a running tools/LabIngestServer. Synthetic TEST_ONLY data. */
public final class LabIngestSmoke {
    public static void main(String[] args) throws Exception {
        Path root=Paths.get(args[0]).toAbsolutePath(); String base=args[1];
        PublicKey ingest=Crypto.publicKey(Files.readAllBytes(root.resolve("harness/src/debug/assets/lab/ingest-public.der")));
        PublicKey recipient=Crypto.publicKey(Files.readAllBytes(root.resolve("harness/src/debug/assets/lab/recipient-public.der")));
        HttpDeliveryAdapter adapter=new HttpDeliveryAdapter(base,args.length>2?args[2]:"",ingest,url->(HttpURLConnection)url.openConnection());
        System.out.println("probe="+adapter.probe());
        KeyPair signer=Crypto.rsa(),origin=Crypto.rsa(); SourceStream source=new SourceStream("SMOKE_SYNTHETIC",Crypto.fingerprint(signer.getPublic()),UUID.randomUUID().toString());
        List<Envelope> batch=new ArrayList<>();
        for(int n=1;n<=2;n++) batch.add(Crypto.seal(source,n,Envelope.Kind.ROUTINE,("TEST_ONLY SYNTHETIC smoke "+n).getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient));
        batch.add(SosEvent.create(source,3,"TEST_ONLY SYNTHETIC smoke SOS".getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient));
        List<DeliveryAdapter.Item> first=adapter.upload(batch),second=adapter.upload(batch);
        for(int i=0;i<first.size();i++) {
            DeliveryAdapter.Item a=first.get(i),b=second.get(i);
            System.out.println("item="+a.recordId.substring(0,12)+" first="+a.status+" retry="+b.status+" stableReceipt="+(a.receipt!=null&&b.receipt!=null&&Arrays.equals(a.receipt.encode(),b.receipt.encode())));
        }
    }
}
