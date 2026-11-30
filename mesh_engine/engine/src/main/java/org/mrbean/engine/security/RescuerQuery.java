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
        // Retained closures from before SOS open/close was retired (2026-10-25) are not readable SOS data.
        for(Iterator<Envelope> it=records.iterator();it.hasNext();) { Envelope r=it.next(); if(SosEvent.isEvent(r)&&!SosEvent.current(r)) it.remove(); }
        if(records.size()>512) throw new GeneralSecurityException("QUERY_SNAPSHOT_LIMIT");
        Collections.sort(records,(a,b)->{int priority=Boolean.compare(b.kind==Envelope.Kind.IMPORTANT,a.kind==Envelope.Kind.IMPORTANT); return priority==0?a.id().compareTo(b.id()):priority;});
        ids=new ArrayList<>(); for(Envelope r:records) ids.add(r.id()); cursor=0; began=now; started=true;
    }
    /** Integration E5: one decrypted item. An SOS carries its event ID; plaintext is the record's observation JSON. */
    public static final class Item {
        public final String id,sourceFingerprint,kind,profile,eventId,plaintext; public final long sequence; public final boolean sos,retained;
        Item(String id,Envelope record,String eventId,String plaintext) {
            this.id=id; this.plaintext=plaintext; this.eventId=eventId; retained=record!=null;
            sourceFingerprint=record==null?null:record.source.fingerprint; kind=record==null?null:record.kind.name(); profile=record==null?null:record.profile; sequence=record==null?0:record.sequence; sos=eventId!=null;
        }
    }
    public static final class Page { public final List<Item> items; public final int done,total; Page(List<Item> items,int done,int total) { this.items=Collections.unmodifiableList(items); this.done=done; this.total=total; } public boolean finished() { return done==total; } }
    public String next(RecordRepository repository,RescuerVault vault,long now) throws Exception {
        Page page=nextItems(repository,vault,now); StringBuilder result=new StringBuilder("AUTHORIZED TEST_ONLY LOCAL SNAPSHOT\n");
        for(Item item:page.items) result.append(item.id).append(' ').append(item.retained?item.plaintext:"NO_LONGER_RETAINED").append('\n');
        return result.append("Progress ").append(page.done).append('/').append(page.total).append(page.finished()?" DONE":" MORE").toString();
    }
    /** Same snapshot, revocation check and fresh per-item device proof as the text form. */
    public Page nextItems(RecordRepository repository,RescuerVault vault,long now) throws Exception {
        if(!vault.provisioned()) { clear(); throw new GeneralSecurityException("RESCUER_NOT_PROVISIONED"); }
        if(!started||now<began||now-began>120000) { clear(); throw new GeneralSecurityException("QUERY_RESTART_REQUIRED"); }
        int end=Math.min(cursor+8,ids.size()); List<Item> items=new ArrayList<>();
        // Advance only after a whole page succeeds. A failed page may be retried with new proofs.
        for(int i=cursor;i<end;i++) { Envelope record=repository.find(ids.get(i)); if(record==null) { items.add(new Item(ids.get(i),null,null,null)); continue; }
            RescuerVault.Challenge challenge=vault.challenge(record.id()); byte[] plain=vault.read(record,challenge,vault.deviceProof(challenge));
            try { SosEvent event=SosEvent.isEvent(record)?SosEvent.parse(record):null; items.add(new Item(record.id(),record,event==null?null:event.eventId,new String(plain,java.nio.charset.StandardCharsets.UTF_8))); } finally { Arrays.fill(plain,(byte)0); }
        }
        cursor=end; return new Page(items,cursor,ids.size());
    }
    public void clear() { ids=Collections.emptyList(); cursor=0; started=false; }
}
