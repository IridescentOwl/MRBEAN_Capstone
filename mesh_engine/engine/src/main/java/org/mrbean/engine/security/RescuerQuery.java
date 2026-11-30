package org.mrbean.engine.security;

import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.RecordRepository;
import java.util.*;
import java.security.GeneralSecurityException;

/** One bounded local snapshot per owner. Revocation and fresh proof are checked for every item. */
public final class RescuerQuery {
    private List<String> ids=Collections.emptyList(); private int cursor; private long began;
    private boolean started;
    public void begin(RecordRepository repository,RescuerVault vault,long now) throws GeneralSecurityException {
        if(!vault.provisioned()) throw new GeneralSecurityException("RESCUER_NOT_PROVISIONED");
        List<Envelope> records=new ArrayList<>(repository.records());
        if(records.size()>512) throw new GeneralSecurityException("QUERY_SNAPSHOT_LIMIT");
        records.sort((a,b)->{int priority=Boolean.compare(b.kind==Envelope.Kind.IMPORTANT,a.kind==Envelope.Kind.IMPORTANT); return priority==0?a.id().compareTo(b.id()):priority;});
        ids=new ArrayList<>(); for(Envelope r:records) ids.add(r.id()); cursor=0; began=now; started=true;
    }
    public String next(RecordRepository repository,RescuerVault vault,long now) throws Exception {
        if(!vault.provisioned()) { clear(); throw new GeneralSecurityException("RESCUER_NOT_PROVISIONED"); }
        if(!started||now<began||now-began>120000) { clear(); throw new GeneralSecurityException("QUERY_RESTART_REQUIRED"); }
        int end=Math.min(cursor+8,ids.size()); StringBuilder result=new StringBuilder("AUTHORIZED TEST_ONLY LOCAL SNAPSHOT\n");
        // Advance only after a whole page succeeds. A failed page may be retried with new proofs.
        for(int i=cursor;i<end;i++) { Envelope record=repository.find(ids.get(i)); if(record==null) { result.append(ids.get(i)).append(" NO_LONGER_RETAINED\n"); continue; }
            RescuerVault.Challenge challenge=vault.challenge(record.id()); byte[] plain=vault.read(record,challenge,vault.deviceProof(challenge));
            try { result.append(record.id()).append(' ').append(new String(plain,java.nio.charset.StandardCharsets.UTF_8)).append('\n'); } finally { Arrays.fill(plain,(byte)0); }
        }
        cursor=end; return result.append("Progress ").append(cursor).append('/').append(ids.size()).append(cursor==ids.size()?" DONE":" MORE").toString();
    }
    public void clear() { ids=Collections.emptyList(); cursor=0; started=false; }
}
