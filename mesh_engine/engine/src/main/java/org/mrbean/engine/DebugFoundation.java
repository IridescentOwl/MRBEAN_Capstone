package org.mrbean.engine;

import android.content.Context;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicit TEST_ONLY fixture API; production source sampling is not implemented. */
public final class DebugFoundation {
    public enum Action { INSPECT, GENERATE, DUPLICATE, OUT_OF_ORDER, GAP_REPAIR, CONFLICT, SET_CAP, FAIL_NEXT, PROTECTED }
    public interface Completion { void complete(String requestId,String result,String error); }
    private final Context context;
    private final ExecutorService owner=Executors.newSingleThreadExecutor(r -> new Thread(r,"mrbean-repository"));
    private RecordRepository repo;
    private SourceStream source;
    public DebugFoundation(Context context) { this.context=context.getApplicationContext(); }
    private void initialize() {
        if(repo!=null) return;
        RecordRepository opened=new RecordRepository(new AndroidSqlDatabase(context,"phase1-synthetic.sqlite"), record -> {
            if(!Envelope.SYNTHETIC.equals(record.profile) || record.signature().length!=0 || record.publicKey().length!=0) throw new IllegalArgumentException("SYNTHETIC_PROFILE_ONLY");
        });
        try { SourceStream identity=opened.localSource("SYNTHETIC-A","TEST_ONLY-fixture-key"); source=identity; repo=opened; }
        catch(RuntimeException failure) { opened.close(); throw failure; }
    }
    public void request(String id,Action action,int value,EngineConfig.Profile profile,Completion completion) {
        if(id==null || id.isEmpty() || action==null || completion==null) throw new IllegalArgumentException("INVALID_REQUEST");
        owner.execute(() -> {
            String result=null,error=null;
            try {
                if(action!=Action.INSPECT && profile!=EngineConfig.Profile.DEBUG) throw new IllegalArgumentException("DEBUG_REQUIRED");
                initialize();
                String message="";
                SourceStream remote=new SourceStream("SYNTHETIC-B","TEST_ONLY-remote-key","synthetic-gap-generation");
                switch(action) {
                    case GENERATE:
                        if(value<1 || value>1000) throw new IllegalArgumentException("N_MUST_BE_1_TO_1000");
                        for(int i=0;i<value;i++) { RecordRepository.Result inserted=repo.generate(source,(s,n)->Envelope.synthetic(s,n,Envelope.Kind.ROUTINE,"SYNTHETIC TEST_ONLY sequence="+n)); message=inserted.outcome+" durable="+inserted.durable(); if(!inserted.durable()) break; } break;
                    case DUPLICATE:
                        List<Envelope> records=repo.records(); if(records.isEmpty()) throw new IllegalArgumentException("GENERATE_FIRST"); message=format(repo.insert(records.get(records.size()-1))); break;
                    case OUT_OF_ORDER:
                        message="103: "+format(repo.insert(Envelope.synthetic(remote,103,Envelope.Kind.ROUTINE,"SYNTHETIC 103")))+"\n101: "+format(repo.insert(Envelope.synthetic(remote,101,Envelope.Kind.ROUTINE,"SYNTHETIC 101")))+"\n102 is missing"; break;
                    case GAP_REPAIR: message=format(repo.insert(Envelope.synthetic(remote,102,Envelope.Kind.ROUTINE,"SYNTHETIC 102"))); break;
                    case CONFLICT:
                        List<Envelope> stored=repo.records(); if(stored.isEmpty()) throw new IllegalArgumentException("GENERATE_FIRST"); Envelope first=stored.get(0); message=format(repo.insert(Envelope.synthetic(first.source,first.sequence,first.kind,"SYNTHETIC CONFLICT"))); break;
                    case SET_CAP: message=repo.setLimits(value,131072,8192)?"Cap applied atomically":"CAPACITY: cap unchanged; latest/protected records preserved"; break;
                    case FAIL_NEXT: repo.failNextTransactionForDebug(); message="Next valid new-record write will fail before commit; restart test does not delete data"; break;
                    case PROTECTED: message=format(repo.generate(source,(s,n)->Envelope.synthetic(s,n,Envelope.Kind.IMPORTANT,"SYNTHETIC protected fixture"))); break;
                    default: break;
                }
                result=message+"\nLocal counter="+repo.counter(source)+"\n"+repo.diagnostics();
            } catch(RuntimeException failure) { error=failure instanceof IllegalArgumentException?failure.getMessage():"REPOSITORY_UNAVAILABLE"; }
            completion.complete(id,result,error);
        });
    }
    private String format(RecordRepository.Result result) { return result.outcome+" durable="+result.durable(); }
}
