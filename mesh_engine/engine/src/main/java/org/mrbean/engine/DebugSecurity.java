package org.mrbean.engine;

import android.content.Context;
import android.provider.Settings;
import android.os.SystemClock;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import org.mrbean.engine.storage.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;

/** Lab security adapter, never real enrollment or radio transfer. Public trust assets only. */
public final class DebugSecurity {
    public enum Action { INSPECT, CREATE, EXPORT_DEVICE_KEY, IMPORT_GRANT, EXPORT_RECORD, IMPORT_RECORD, READ_OWN, READ_RESCUER, REMOVE_ACCESS, EXPORT_DIAGNOSTICS, SELECT_OWN, SELECT_ID, INSPECT_SOS, CLOSE_SOS, BEGIN_QUERY, NEXT_QUERY, INSPECT_NEIGHBOR_SOS, SET_SYNC_CROSSOVER, SYNTHETIC_LOAD, SET_STORE_CAP, SET_INGEST, CLEAR_INGEST, INSPECT_DELIVERY, SET_STRATEGY }
    public interface Completion { void complete(String id,String result,String error); }
    private final Context context;
    private final ExecutorService owner=Executors.newSingleThreadExecutor(r->new Thread(r,"mrbean-lab-security"));
    private RecordRepository repo;
    private SourceStream source;
    private KeyPair signer,origin,device;
    private PublicKey recipient;
    private PublicKey trustedIssuer;
    private volatile PublicKey ingestKey;
    /** Pinned TEST_ONLY lab ingest receipt key (debug asset). Null when absent, e.g. release: delivery stays NOT_CONFIGURED. */
    public PublicKey ingestKey() { return ingestKey; }
    private RescuerVault vault;
    private final RescuerQuery query=new RescuerQuery();
    public void createSos(org.mrbean.engine.sampling.Observation observation,String help,StoreCompletion<RecordRepository.Result> completion) {
        if(help==null||help.getBytes(StandardCharsets.UTF_8).length>512) { completion.complete(null,"SOS_TEXT_LIMIT"); return; }
        withStore((repository,local,signing,originKey,target)->{
            byte[] payload=("TEST_ONLY REAL SOS REQUEST\n"+help+"\n"+new String(observation.encode(),StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
            RecordRepository.Result result=repository.generate(local,(stream,sequence)->{try {return SosEvent.create(stream,sequence,payload,signing,originKey.getPublic(),target);} catch(Exception failure) {throw new IllegalArgumentException("SOS_CREATE_FAILED",failure);}});
            if(result.durable()) { repository.setting("selected_record",result.recordId); Runnable trigger=urgentListener; if(trigger!=null) trigger.run(); } return result;
        },completion);
    }
    private NeighborSosAlerts.Settings neighborSettings() {return new NeighborSosAlerts.Settings(){public String read(){return repo.setting("direct_neighbor_sos_v1");} public void write(String value){repo.setting("direct_neighbor_sos_v1",value);}};}
    public void ownSosAnnouncements(StoreCompletion<List<Envelope>> completion) {withStore((r,s,k,o,t)->{List<Envelope> events=NeighborSosAlerts.ownAnnouncements(s.fingerprint,r.records()); String selected=r.setting("selected_record"); for(int index=0;index<events.size();index++) if(events.get(index).id().equals(selected)) {events.add(0,events.remove(index)); break;} return events;},completion);}
    public void neighborSos(String peer,Envelope record,StoreCompletion<NeighborSosAlerts.Update> completion) {
        withStore((r,s,k,o,t)->{SosEvent.validate(record,trustedIssuer,recipient); if(!SosEvent.parse(record).originFingerprint.equals(peer)) throw new GeneralSecurityException("SOS_ORIGIN_NOT_DIRECT_PEER"); RecordRepository.Result result=r.insert(record); if(!result.durable()) throw new GeneralSecurityException("NEIGHBOR_SOS_NOT_RETAINED_"+result.outcome); return NeighborSosAlerts.accept(neighborSettings(),peer,record,r.records());},completion);
    }
    public void reconcileNeighborSos(StoreCompletion<NeighborSosAlerts.Update> completion) {withStore((r,s,k,o,t)->NeighborSosAlerts.reconcile(neighborSettings(),r.records()),completion);}
    private volatile Runnable urgentListener;
    public void setUrgentListener(Runnable listener) { urgentListener=listener; }
    public void encounter(String session,StoreCompletion<byte[]> completion) { withStore((repo,source,signing,origin,target)->vault.provisioned()?vault.encounter(session):null,completion); }
    public void verifyEncounter(String session,byte[] proof,StoreCompletion<Boolean> completion) { withStore((repo,source,signing,origin,target)->RescuerEncounter.verify(trustedIssuer,target,session,proof),completion); }
    public DebugSecurity(Context context) { this.context=context.getApplicationContext(); }
    public interface StoreWork<T> { T run(RecordRepository repository,SourceStream local,KeyPair signing,KeyPair origin,PublicKey recipient) throws Exception; }
    public interface StoreCompletion<T> { void complete(T result,String error); }
    /** Single shared owner for encrypted sampling, relay persistence and authorized queries. */
    public <T> void withStore(StoreWork<T> work,StoreCompletion<T> completion) {
        owner.execute(()->{ T value=null; String error=null; try { initialize(); value=work.run(repo,source,signer,origin,recipient); } catch(Exception failure) { error="STORE_OR_SECURITY_UNAVAILABLE"; } completion.complete(value,error); });
    }
    public void observe(org.mrbean.engine.sampling.Observation observation,StoreCompletion<RecordRepository.Result> completion) {
        withStore((repository,local,signing,originKey,target)-> {
            RecordRepository.Result stored=repository.generate(local,(stream,sequence)-> {
                try { return Crypto.seal(stream,sequence,Envelope.Kind.ROUTINE,observation.encode(),signing,originKey.getPublic(),target); } catch(GeneralSecurityException failure) { throw new IllegalArgumentException("ENCRYPTION_UNAVAILABLE"); }
            });
            if(stored.durable()) repository.setting("selected_record",stored.recordId); return stored;
        },completion);
    }
    private void initialize() throws GeneralSecurityException,IOException {
        if(repo!=null) return;
        AndroidKeys keys=new AndroidKeys(); signer=keys.signing("mrbean-lab-source-v1"); origin=keys.origin(); device=keys.signing("mrbean-lab-proof-v1");
        PublicKey issuer;
        try(InputStream in=context.getAssets().open("lab/issuer-public.der")) { issuer=Crypto.publicKey(readBounded(in,4096)); trustedIssuer=issuer; }
        try(InputStream in=context.getAssets().open("lab/recipient-public.der")) { recipient=Crypto.publicKey(readBounded(in,4096)); }
        try(InputStream in=context.getAssets().open("lab/ingest-public.der")) { ingestKey=Crypto.publicKey(readBounded(in,4096)); } catch(IOException absent) { ingestKey=null; }
        RescuerVault openedVault=new RescuerVault(issuer,device,new AndroidVaultStore(context),keys,SystemClock::elapsedRealtime);
        String androidId=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ANDROID_ID);
        if(androidId==null || androidId.trim().isEmpty()) throw new GeneralSecurityException("ANDROID_ID_UNAVAILABLE");
        String label=Bytes.hash(("MRBEAN-SURVIVOR-V1:"+androidId.trim().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
        RecordRepository opened=new RecordRepository(new AndroidSqlDatabase(context,"phase2-lab-encrypted.sqlite"),record->SosEvent.validate(record,trustedIssuer,recipient));
        try { SourceStream identity=opened.localSource(label,Crypto.fingerprint(signer.getPublic())); vault=openedVault; source=identity; repo=opened; }
        catch(RuntimeException failure) { opened.close(); throw failure; }
    }
    public void request(String id,Action action,byte[] input,EngineConfig.Profile profile,Completion completion) {
        if(id==null || id.trim().isEmpty() || action==null || completion==null || (input!=null && input.length>8192)) throw new IllegalArgumentException("INVALID_SECURITY_REQUEST");
        byte[] provided=input==null?new byte[0]:input.clone();
        owner.execute(()->{
            String result=null,error=null;
            try {
                if(action!=Action.INSPECT && action!=Action.SELECT_OWN && action!=Action.READ_OWN && action!=Action.READ_RESCUER && action!=Action.INSPECT_SOS && action!=Action.CLOSE_SOS && action!=Action.BEGIN_QUERY && action!=Action.NEXT_QUERY && action!=Action.INSPECT_NEIGHBOR_SOS && action!=Action.INSPECT_DELIVERY && profile!=EngineConfig.Profile.DEBUG) throw new GeneralSecurityException("DEBUG_LAB_REQUIRED");
                initialize();
                switch(action) {
                    case INSPECT_NEIGHBOR_SOS: result=NeighborSosAlerts.inspect(neighborSettings()).summary; break;
                    case INSPECT_SOS: result=SosEvent.inventory(repo.records()); break;
                    case SET_INGEST: {
                        String[] parts=new String(provided,StandardCharsets.UTF_8).trim().split("\\s+"); String url=parts[0],token=parts.length>1?parts[1]:"";
                        if(parts.length>2||!url.matches("https?://[A-Za-z0-9.:\\[\\]-]{1,100}(/[A-Za-z0-9._~/-]{0,100})?")||!token.matches("[A-Za-z0-9_.-]{0,128}")) throw new GeneralSecurityException("INGEST_ENDPOINT_INVALID");
                        if(ingestKey==null) throw new GeneralSecurityException("INGEST_KEY_ASSET_MISSING");
                        repo.setting("ingest_url",url); repo.setting("ingest_token",token); result="TEST_ONLY lab ingest endpoint saved: "+url+" token="+(token.isEmpty()?"none":"set (hidden)")+"\nUsed only when a verified MRBEAN health proof succeeds; offline mesh unaffected."; break;
                    }
                    case SET_STRATEGY: {
                        int index=number(provided,0,org.mrbean.engine.cluster.ClusterStrategies.NAMES.length-1); String name=org.mrbean.engine.cluster.ClusterStrategies.NAMES[index];
                        repo.setting("cluster_strategy",name); result="DEBUG cluster strategy="+name+"\nStop and start the native service to apply. Use the SAME strategy on every phone; mismatched phones stay bridge contacts and data still flows."; break;
                    }
                    case CLEAR_INGEST: repo.setting("ingest_url",""); repo.setting("ingest_token",""); result="Lab ingest endpoint cleared; probes stop, receipts and pending records kept"; break;
                    case INSPECT_DELIVERY: { String url=repo.setting("ingest_url"); result="Endpoint="+(url==null||url.isEmpty()?"NOT_CONFIGURED":url)+" (token never displayed)\nPending delivery="+repo.pendingDeliveryCount()+" receipts="+repo.receiptCount()+"\nPersisted probe failures="+repo.setting("probe_failures")+"\nBackend acceptance never closes an SOS."; break; }
                    case SET_SYNC_CROSSOVER: {
                        int bytes=number(provided,0,org.mrbean.engine.sync.ChecklistSync.MAX_RECORDS*org.mrbean.engine.sync.ChecklistSync.ENTRY_BYTES+1);
                        repo.setting("merkle_crossover_bytes",Integer.toString(bytes)); result="DEBUG Merkle crossover="+bytes+" encoded inventory bytes (applies at next session; 0 forces Merkle, "+(org.mrbean.engine.sync.ChecklistSync.MAX_RECORDS*org.mrbean.engine.sync.ChecklistSync.ENTRY_BYTES+1)+" forces checklist)"; break;
                    }
                    case SET_STORE_CAP: {
                        int cap=number(provided,15,org.mrbean.engine.sync.ChecklistSync.MAX_RECORDS);
                        boolean applied=repo.setLimits(cap,Math.max(131072,cap*8192),8192); result=(applied?"DEBUG store cap applied: ":"CAP_REDUCTION_IMPOSSIBLE_PREVIOUS_KEPT: ")+cap+" records (G3 final cap remains OPEN)"; break;
                    }
                    case SYNTHETIC_LOAD: {
                        int count=number(provided,1,200); String batch=UUID.randomUUID().toString().substring(0,8); int stored=0,rejected=0;
                        for(int n=0;n<count;n++) {
                            SourceStream stream=new SourceStream("SYNTHETIC_LOAD",source.fingerprint,"synthetic-"+batch+"-"+(n/10));
                            Envelope load=Crypto.seal(stream,n%10+1,Envelope.Kind.ROUTINE,("TEST_ONLY SYNTHETIC LOAD "+batch+" "+n).getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient);
                            if(repo.insert(load).outcome==RecordRepository.Outcome.STORED) stored++; else rejected++;
                        }
                        result="SYNTHETIC_LOAD batch="+batch+" stored="+stored+" notStored="+rejected+" (encrypted, labelled synthetic, never real survivors)"; break;
                    }
                    case CLOSE_SOS:
                        Envelope event=selected(); if(!SosEvent.isEvent(event)) throw new GeneralSecurityException("SELECT_SOS_FIRST");
                        RecordRepository.Result closed=repo.generate(source,(stream,sequence)->{try { return SosEvent.close(event,stream,sequence,signer,origin.getPublic(),recipient,event.source.fingerprint.equals(source.fingerprint)?null:vault::encounter); } catch(Exception failure) { throw new IllegalArgumentException("SOS_CLOSE_DENIED",failure); }});
                        if(closed.durable()) { repo.setting("selected_record",closed.recordId); Runnable trigger=urgentListener; if(trigger!=null) trigger.run(); } result=closed.outcome+" durable="+closed.durable()+"\n"+SosEvent.inventory(repo.records()); break;
                    case BEGIN_QUERY: query.begin(repo,vault,SystemClock.elapsedRealtime()); result=query.next(repo,vault,SystemClock.elapsedRealtime()); break;
                    case NEXT_QUERY: result=query.next(repo,vault,SystemClock.elapsedRealtime()); break;
                    case SELECT_OWN:
                        Envelope latest=null; for(Envelope record:repo.records()) if(record.source.key().equals(source.key())&&(latest==null||record.sequence>latest.sequence)) latest=record;
                        if(latest==null) throw new GeneralSecurityException("NO_SELECTED_RETAINED_RECORD"); repo.setting("selected_record",latest.id()); result="Selected latest own record"; break;
                    case SELECT_ID:
                        String selectedId=new String(provided,StandardCharsets.UTF_8).trim(); if(!selectedId.matches("[0-9a-f]{64}")||repo.find(selectedId)==null) throw new GeneralSecurityException("NO_SELECTED_RETAINED_RECORD"); repo.setting("selected_record",selectedId); result="Selected retained ID"; break;
                    case CREATE:
                        RecordRepository.Result inserted=repo.generate(source,(stream,sequence)->{
                            try { return Crypto.seal(stream,sequence,Envelope.Kind.ROUTINE,"TEST_ONLY SYNTHETIC location=12.34,56.78 battery=42 help".getBytes(StandardCharsets.UTF_8),signer,origin.getPublic(),recipient); }
                            catch(GeneralSecurityException failure) { throw new IllegalArgumentException("ENCRYPTION_UNAVAILABLE"); }
                        });
                        if(inserted.durable()) repo.setting("selected_record",inserted.recordId);
                        result=inserted.outcome+" durable="+inserted.durable(); break;
                    case EXPORT_DEVICE_KEY: result=export("lab-device-public.der",device.getPublic().getEncoded()); break;
                    case IMPORT_GRANT: vault.importGrant(provided); result="TEST_ONLY rescuer provisioned; key possession verified; no credential expiry"; break;
                    case EXPORT_RECORD: result=export("lab-envelope.bin",selected().canonicalBytes()); break;
                    case IMPORT_RECORD:
                        Envelope imported=EnvelopeCodec.decode(provided); RecordRepository.Result accepted=repo.insert(imported); if(accepted.durable()) { repo.setting("selected_record",imported.id()); Runnable trigger=urgentListener; if(imported.kind==Envelope.Kind.IMPORTANT&&trigger!=null) trigger.run(); } result=accepted.outcome+" durable="+accepted.durable(); break;
                    case READ_OWN:
                        Envelope own=selected(); if(!own.source.fingerprint.equals(source.fingerprint) || !own.source.label.equals(source.label)) throw new GeneralSecurityException("FOREIGN_SOURCE_READ_DENIED");
                        result="AUTHORIZED OWN SOURCE / TEST_ONLY\n"+new String(Crypto.open(own,origin.getPrivate(),origin.getPublic()),StandardCharsets.UTF_8); break;
                    case READ_RESCUER:
                        Envelope encrypted=selected(); RescuerVault.Challenge nonce=vault.challenge(encrypted.id()); result="AUTHORIZED RESCUER / TEST_ONLY\n"+new String(vault.read(encrypted,nonce,vault.deviceProof(nonce)),StandardCharsets.UTF_8); break;
                    case REMOVE_ACCESS: vault.clear(); result="Lab access removed; records preserved"; break;
                    case EXPORT_DIAGNOSTICS: result=export("lab-diagnostics.txt",("Profile="+profile+" TEST_ONLY\nProvisioned="+vault.provisioned()+"\n"+repo.diagnostics()).getBytes(StandardCharsets.UTF_8)); break;
                    default: result="No private query performed";
                }
                result+="\nTEST_ONLY role="+(vault.provisioned()?"PROVISIONED_RESCUER":"SURVIVOR_DEFAULT")+"\nSelected="+repo.setting("selected_record")+"\n"+repo.diagnostics();
            } catch(GeneralSecurityException | IOException failure) {
                String code=failure.getMessage();
                error=code!=null&&code.startsWith("NUMBER_OUT_OF_RANGE_")?code:Arrays.asList("RESCUER_NOT_PROVISIONED","INGEST_ENDPOINT_INVALID","INGEST_KEY_ASSET_MISSING","FOREIGN_SOURCE_READ_DENIED","RECIPIENT_KEY_MISMATCH","ANDROID_ID_UNAVAILABLE","NO_SELECTED_RETAINED_RECORD","DEBUG_LAB_REQUIRED","UNAUTHORIZED_CREDENTIAL","INVALID_OR_REPLAYED_PROOF").contains(code)?code:"SECURITY_DENIED_OR_UNAVAILABLE";
            }
            catch(RuntimeException failure) { error="LAB_OPERATION_FAILED"; }
            catch(Exception failure) { error="AUTHORIZED_QUERY_FAILED"; }
            finally { Arrays.fill(provided,(byte)0); }
            completion.complete(id,result,error);
        });
    }
    private static int number(byte[] input,int minimum,int maximum) throws GeneralSecurityException {
        try { int value=Integer.parseInt(new String(input,StandardCharsets.UTF_8).trim()); if(value<minimum||value>maximum) throw new NumberFormatException(); return value; }
        catch(NumberFormatException invalid) { throw new GeneralSecurityException("NUMBER_OUT_OF_RANGE_"+minimum+"_"+maximum); }
    }
    private Envelope selected() throws GeneralSecurityException { String id=repo.setting("selected_record"); Envelope record=id==null?null:repo.find(id); if(record==null) throw new GeneralSecurityException("NO_SELECTED_RETAINED_RECORD"); return record; }
    private String export(String name,byte[] bytes) throws IOException {
        File folder=context.getExternalFilesDir(null); if(folder==null) throw new IOException("EXPORT_STORAGE_UNAVAILABLE"); File file=new File(folder,name);
        try(FileOutputStream output=new FileOutputStream(file)) { output.write(bytes); }
        return "Exported public/encrypted fixture: "+file.getAbsolutePath();
    }
    public static byte[] readBounded(InputStream input,int maximum) throws IOException {
        ByteArrayOutputStream output=new ByteArrayOutputStream(); byte[] block=new byte[1024]; int read;
        while((read=input.read(block))!=-1) { if(output.size()+read>maximum) throw new IOException("IMPORT_TOO_LARGE"); output.write(block,0,read); } return output.toByteArray();
    }
}
