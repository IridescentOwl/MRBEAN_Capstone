package org.mrbean.engine.sync;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.RecordRepository;
import org.mrbean.engine.transport.Handshake;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Serialized store-owner protocol. Both directions, one bulk session. Checklist (exact eight-entry pages) or
 * Merkle v1 (MerkleTree partition) is negotiated per session; both share the same record request/commit/ACK path. */
public final class ChecklistSync {
    public interface Store { List<Envelope> records(); Envelope find(String id); RecordRepository.Result insert(Envelope record); }
    public interface Reporter { void report(Report report); }
    public static final int PAGE_SIZE=8,MAX_RECORDS=512,TREE_PAGE=32,ENTRY_BYTES=136,DEFAULT_CROSSOVER_BYTES=4096;
    public static final int CAP_CHECKLIST=1,CAP_MERKLE=2;
    public enum Mode { CHECKLIST, MERKLE }
    private static final java.util.regex.Pattern HEX64=java.util.regex.Pattern.compile("[0-9a-f]{64}"),TOKEN=java.util.regex.Pattern.compile("[a-f0-9-]{36}");
    public static final class Outbound { public final String peer; public final byte[] bytes; Outbound(String peer,byte[] bytes) { this.peer=peer; this.bytes=bytes; } }
    /** Metadata-only session measurement. No record contents or private facts. */
    public static final class Report {
        public final String peer,outcome; public final Mode mode; public final boolean initiator; public final long durationMs;
        public final int messagesOut,messagesIn,storedHere,peerStored,rejected,inventoryEntries,treeRequests,snapshotSize,skipped; public final long bytesOut,bytesIn;
        Report(Session s,String outcome,long now) { peer=s.peer; this.outcome=outcome; mode=s.mode; initiator=s.initiator; durationMs=Math.max(0,now-s.started); messagesOut=s.messagesOut; messagesIn=s.messagesIn; bytesOut=s.bytesOut; bytesIn=s.bytesIn; storedHere=s.storedHere; peerStored=s.peerStored; rejected=s.rejected; inventoryEntries=s.inventoryEntries; treeRequests=s.treeRequests; snapshotSize=s.snapshot.size(); skipped=s.skipped; }
        public static String csvHeader() { return "outcome,mode,initiator,duration_ms,messages_out,bytes_out,messages_in,bytes_in,stored_here,peer_stored,rejected,inventory_entries,tree_requests,snapshot_size,skipped_unretainable"; }
        public String csv() { return outcome+","+mode+","+initiator+","+durationMs+","+messagesOut+","+bytesOut+","+messagesIn+","+bytesIn+","+storedHere+","+peerStored+","+rejected+","+inventoryEntries+","+treeRequests+","+snapshotSize+","+skipped; }
    }
    private final String local; private final Store store;
    private Session session; private String status="IDLE"; private long cooldownUntil;
    private int crossoverBytes=DEFAULT_CROSSOVER_BYTES; private boolean merkleEnabled=true; private Reporter reporter;
    /** Exact ID:hash pairs this store already refused as NOT_RETAINED (older than its retained latest ten) or CONFLICT.
     * Re-requesting them on every contact only burns radio time; neither outcome can change for the same bytes.
     * Bounded LRU; never treated as a deletion and never reported to the peer. */
    public static final int SKIP_LIMIT=4096;
    private final Map<String,Boolean> skip=new LinkedHashMap<String,Boolean>(64,0.75f,true) { protected boolean removeEldestEntry(Map.Entry<String,Boolean> eldest) { return size()>SKIP_LIMIT; } };
    private final Map<String,Long> legacyUntil=new HashMap<>(); public static final long LEGACY_RETRY=600000; private final ArrayDeque<Report> reports=new ArrayDeque<>();
    private static final class Entry { final String id,hash; final boolean important; Entry(String id,String hash,boolean important) { this.id=id; this.hash=hash; this.important=important; } }
    private static final class Step { final boolean leaf; final int level,index; final String expected; Step(boolean leaf,int level,int index,String expected) { this.leaf=leaf; this.level=level; this.index=index; this.expected=expected; } }
    private static final class Session {
        String peer,token; boolean initiator,fetching,awaitingMode; List<Entry> snapshot; long started,last; Mode mode=Mode.CHECKLIST;
        int page,total=-1,rejected,acks; final Set<String> seen=new HashSet<>(); final ArrayDeque<Entry> missing=new ArrayDeque<>(); Entry awaiting;
        MerkleTree tree; String remoteRoot; boolean priorityDone,traversalStarted; int priorityPage,priorityTotal=-1;
        final ArrayDeque<Step> steps=new ArrayDeque<>(); Step current; final List<MerkleTree.Leaf> leafBuffer=new ArrayList<>(); int leafTotal=-1;
        int messagesOut,messagesIn,storedHere,peerStored,inventoryEntries,treeRequests,skipped; long bytesOut,bytesIn;
    }
    public ChecklistSync(String local,Store store) { this.local=local; this.store=store; }
    /** Encoded-inventory crossover: sessions whose larger side reaches it negotiate Merkle. Configurable test value. */
    public void configure(int crossoverBytes,boolean merkleEnabled) { if(crossoverBytes<0) throw new IllegalArgumentException("CROSSOVER"); this.crossoverBytes=crossoverBytes; this.merkleEnabled=merkleEnabled; }
    public void setReporter(Reporter reporter) { this.reporter=reporter; }
    public List<Report> reports() { return new ArrayList<>(reports); }
    public boolean busy() { return session!=null; }
    public String diagnostics() {
        return "Checklist/Merkle="+status+" crossoverBytes="+crossoverBytes+" merkle="+(merkleEnabled?"ENABLED":"DISABLED")+" legacyPeers="+legacyUntil.size()
            +(session==null?"":" peer="+session.peer+" mode="+session.mode+" token="+session.token+" pages="+session.page+" treeRequests="+session.treeRequests+" durableACKs="+session.acks+" rejected="+session.rejected)
            +(reports.isEmpty()?"":"\nLast session "+reports.peekLast().mode+" "+reports.peekLast().outcome+" storedHere="+reports.peekLast().storedHere+" peerStored="+reports.peekLast().peerStored+" bytesOut="+reports.peekLast().bytesOut+" bytesIn="+reports.peekLast().bytesIn+" ms="+reports.peekLast().durationMs);
    }
    private Session create(String peer,String token,boolean initiator,long now) {
        List<Envelope> records=store.records(); if(records.size()>MAX_RECORDS) throw new IllegalArgumentException("SYNC_SNAPSHOT_TOO_LARGE");
        // IDs, hashes and stream keys are SHA-256 computations: derive each once (O(n)), never inside a nested loop
        // or comparator. Rank = number of newer ROUTINE records in the same stream (unchanged ordering contract).
        final int n=records.size(); final String[] ids=new String[n],hashes=new String[n],keys=new String[n]; final boolean[] important=new boolean[n]; final int[] rank=new int[n];
        Map<String,List<Long>> routine=new HashMap<>();
        for(int i=0;i<n;i++) { Envelope r=records.get(i); keys[i]=r.source.key(); ids[i]=r.id(); hashes[i]=r.contentHash(); important[i]=r.kind==Envelope.Kind.IMPORTANT; if(!important[i]) { List<Long> list=routine.get(keys[i]); if(list==null) routine.put(keys[i],list=new ArrayList<>()); list.add(r.sequence); } }
        for(List<Long> list:routine.values()) Collections.sort(list);
        for(int i=0;i<n;i++) { List<Long> list=routine.get(keys[i]); if(list==null) continue; long sequence=records.get(i).sequence; int lo=0,hi=list.size(); while(lo<hi) { int mid=(lo+hi)>>>1; if(list.get(mid)<=sequence) lo=mid+1; else hi=mid; } rank[i]=list.size()-lo; }
        Integer[] order=new Integer[n]; for(int i=0;i<n;i++) order[i]=i;
        Arrays.sort(order,(a,b)->{ int priority=Boolean.compare(important[b],important[a]); if(priority!=0) return priority; int byRank=Integer.compare(rank[a],rank[b]); return byRank==0?ids[a].compareTo(ids[b]):byRank; });
        Session s=new Session(); s.peer=peer; s.token=token; s.initiator=initiator; s.fetching=initiator; s.started=now; s.last=now; s.snapshot=new ArrayList<>();
        List<MerkleTree.Leaf> leaves=new ArrayList<>();
        for(int i:order) { Entry e=new Entry(ids[i],hashes[i],important[i]); s.snapshot.add(e); leaves.add(new MerkleTree.Leaf(e.id,e.hash,e.important)); }
        s.tree=new MerkleTree(leaves); return s;
    }
    public List<Outbound> start(String peer,long now) {
        List<Outbound> out=new ArrayList<>(); if(session!=null||now<cooldownUntil) return out;
        try {
            session=create(peer,UUID.randomUUID().toString(),true,now); status="FETCHING_FIRST_DIRECTION";
            Long legacy=legacyUntil.get(peer); if(legacy!=null&&now>=legacy) legacyUntil.remove(peer);
            if(merkleEnabled&&!legacyUntil.containsKey(peer)) { session.awaitingMode=true; final int inventory=session.snapshot.size()*ENTRY_BYTES; emit(out,session,31,data->{ data.writeInt(CAP_CHECKLIST|CAP_MERKLE); data.writeInt(inventory); }); }
            else emit(out,session,20,null);
        }
        catch(RuntimeException failure) { status="SYNC_SNAPSHOT_OR_STORE_UNAVAILABLE"; session=null; cooldownUntil=now+30000; }
        return out;
    }
    private interface Fields { void write(DataOutputStream out) throws IOException; }
    private void emit(List<Outbound> output,Session s,int type,Fields fields) {
        byte[] bytes=Bytes.encode(out->{ out.writeByte(type); Bytes.text(out,s.token); if(fields!=null) fields.write(out); });
        s.messagesOut++; s.bytesOut+=bytes.length; output.add(new Outbound(s.peer,bytes));
    }
    private String text(DataInputStream in,int maximum) throws IOException { return new String(Handshake.field(in,maximum),StandardCharsets.UTF_8); }
    private Entry entry(DataInputStream in) throws IOException { String id=text(in,64),hash=text(in,64); if(!HEX64.matcher(id).matches()||!HEX64.matcher(hash).matches()) throw new IOException("INVENTORY_ENTRY"); return new Entry(id,hash,false); }
    private String digest(DataInputStream in) throws IOException { String hash=text(in,64); if(!HEX64.matcher(hash).matches()) throw new IOException("MERKLE_HASH"); return hash; }
    private void end(DataInputStream in) throws IOException { if(in.read()!=-1) throw new IOException("TRAILING_MESSAGE"); }
    private void page(List<Outbound> out,Session s,int page) {
        int offset=page*PAGE_SIZE; if(page<0||offset>s.snapshot.size()||(offset==s.snapshot.size()&&offset!=0)) throw new IllegalArgumentException("PAGE_INDEX");
        int count=Math.min(PAGE_SIZE,s.snapshot.size()-offset);
        emit(out,s,22,data->{ data.writeInt(page); data.writeInt(s.snapshot.size()); data.writeInt(count); for(int i=0;i<count;i++) { Entry entry=s.snapshot.get(offset+i); Bytes.text(data,entry.id); Bytes.text(data,entry.hash); } });
    }
    private void consider(Session s,Entry e) { if(!s.seen.add(e.id)) return; s.inventoryEntries++; if(skip.containsKey(e.id+":"+e.hash)) { s.skipped++; return; } Envelope own=store.find(e.id); if(own==null||!own.contentHash().equals(e.hash)) s.missing.add(e); }
    private void finishFetching(List<Outbound> out,Session s,long now) {
        if(s.initiator) {
            s.fetching=false; s.seen.clear(); status="SERVING_SECOND_DIRECTION";
            if(s.mode==Mode.MERKLE) { final String root=s.tree.root(); emit(out,s,33,data->Bytes.text(data,root)); } else emit(out,s,27,null);
        } else { final int rejected=s.rejected; emit(out,s,28,data->data.writeInt(rejected)); finish(s.rejected==0?"COMPLETE_LOCAL_VIEW":"COMPLETE_WITH_REJECTIONS",now); }
    }
    private void advance(List<Outbound> out,Session s,long now) {
        if(!s.missing.isEmpty()) { Entry wanted=s.missing.peek(); emit(out,s,24,data->{ Bytes.text(data,wanted.id); Bytes.text(data,wanted.hash); }); return; }
        if(s.mode==Mode.CHECKLIST) {
            if((s.page+1)*PAGE_SIZE<s.total) { s.page++; emit(out,s,23,data->data.writeInt(s.page)); }
            else finishFetching(out,s,now);
            return;
        }
        // Merkle fetch: protected entries first so a short rescuer contact still carries SOS, then exact tree diff.
        if(!s.priorityDone) { final int next=s.priorityTotal<0?0:s.priorityPage+1; if(s.priorityTotal<0||next*TREE_PAGE<s.priorityTotal) { s.priorityPage=next; emit(out,s,38,data->data.writeInt(next)); return; } s.priorityDone=true; }
        if(!s.traversalStarted) { s.traversalStarted=true; if(!s.remoteRoot.equals(s.tree.root())) s.steps.add(new Step(false,0,0,s.remoteRoot)); }
        if(s.current!=null) return;
        if(!s.steps.isEmpty()) {
            Step step=s.steps.remove(); s.current=step; s.treeRequests++;
            if(step.leaf) { s.leafBuffer.clear(); s.leafTotal=-1; emit(out,s,36,data->{ data.writeInt(step.index); data.writeInt(0); }); }
            else emit(out,s,34,data->{ data.writeInt(step.level); data.writeInt(step.index); });
            return;
        }
        finishFetching(out,s,now);
    }
    private void beginMerkleFetch(List<Outbound> out,Session s,String remoteRoot,long now) {
        s.mode=Mode.MERKLE; s.fetching=true; s.remoteRoot=remoteRoot; s.priorityDone=false; s.priorityTotal=-1; s.priorityPage=0; s.traversalStarted=false; s.steps.clear(); s.current=null; s.seen.clear(); advance(out,s,now);
    }
    private void finish(String outcome,long now) {
        Session s=session; session=null; status=outcome; if(s==null) return;
        Report report=new Report(s,outcome,now); reports.addLast(report); while(reports.size()>32) reports.removeFirst();
        if(reporter!=null) try { reporter.report(report); } catch(RuntimeException ignored) { }
    }
    private Mode choose(int remoteCapabilities,int remoteInventory,Session s) {
        int larger=Math.max(remoteInventory,s.snapshot.size()*ENTRY_BYTES);
        return merkleEnabled&&(remoteCapabilities&CAP_MERKLE)!=0&&larger>=crossoverBytes?Mode.MERKLE:Mode.CHECKLIST;
    }
    public List<Outbound> receive(String peer,byte[] message,long now) {
        List<Outbound> out=new ArrayList<>();
        try {
            if(message.length>10000) throw new IOException("SYNC_SIZE");
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(message)); int type=in.readUnsignedByte(); String token=text(in,64);
            if(!TOKEN.matcher(token).matches()) throw new IOException("SYNC_TOKEN");
            if(type==20||type==31) {
                int capabilities=CAP_CHECKLIST,inventory=0; if(type==31) { capabilities=in.readInt(); inventory=in.readInt(); if(inventory<0||inventory>MAX_RECORDS*ENTRY_BYTES) throw new IOException("OPEN_BOUNDS"); } end(in);
                if(session!=null&&(!session.peer.equals(peer)||(session.initiator&&local.compareTo(peer)<0))) {
                    Session rejected=new Session(); rejected.peer=peer; rejected.token=token; emit(out,rejected,29,null); return out;
                }
                if(session!=null) finish("YIELDED_TO_PEER_INITIATOR",now);
                session=create(peer,token,false,now); session.messagesIn++; session.bytesIn+=message.length; status="SERVING_FIRST_DIRECTION";
                if(type==20) { page(out,session,0); return out; }
                Mode mode=choose(capabilities,inventory,session); session.mode=mode; final String root=session.tree.root(); final int own=session.snapshot.size()*ENTRY_BYTES;
                emit(out,session,32,data->{ data.writeByte(mode==Mode.MERKLE?1:0); data.writeInt(MerkleTree.VERSION); Bytes.text(data,root); data.writeInt(own); });
                if(mode==Mode.CHECKLIST) page(out,session,0);
                return out;
            }
            Session s=session;
            if(s==null||!s.peer.equals(peer)||!s.token.equals(token)) return out; // Late messages belong to an abandoned session.
            if(now-s.started>20000||now-s.last>10000) { timeout(now); return out; }
            s.last=now; s.messagesIn++; s.bytesIn+=message.length;
            switch(type) {
                case 32: {
                    int mode=in.readUnsignedByte(),version=in.readInt(); String root=digest(in); int inventory=in.readInt(); end(in);
                    if(!s.initiator||!s.awaitingMode||mode>1||inventory<0) throw new IOException("UNEXPECTED_MODE");
                    s.awaitingMode=false;
                    if(mode==1) { if(version!=MerkleTree.VERSION) throw new IOException("MERKLE_VERSION"); beginMerkleFetch(out,s,root,now); }
                    else s.mode=Mode.CHECKLIST; // Checklist page zero follows on the same ordered link.
                    break;
                }
                case 22: {
                    if(s.mode!=Mode.CHECKLIST||!s.fetching||!s.missing.isEmpty()) throw new IOException("UNEXPECTED_PAGE");
                    s.awaitingMode=false;
                    int index=in.readInt(),total=in.readInt(),count=in.readInt();
                    if(index!=s.page||total<0||total>MAX_RECORDS||(s.total>=0&&s.total!=total)||count!=Math.min(PAGE_SIZE,total-index*PAGE_SIZE)||count<0) throw new IOException("PAGE_BOUNDS");
                    s.total=total;
                    for(int i=0;i<count;i++) { Entry e=entry(in); if(s.seen.contains(e.id)) throw new IOException("DUPLICATE_INVENTORY_ID"); consider(s,e); }
                    end(in); advance(out,s,now); break;
                }
                case 23: { if(s.fetching||s.awaiting!=null) throw new IOException("UNEXPECTED_PAGE_REQUEST"); int index=in.readInt(); end(in); page(out,s,index); break; }
                case 24: {
                    if(s.fetching||s.awaiting!=null) throw new IOException("UNEXPECTED_RECORD_REQUEST"); Entry requested=entry(in); end(in);
                    boolean advertised=false; for(Entry e:s.snapshot) if(e.id.equals(requested.id)&&e.hash.equals(requested.hash)) advertised=true;
                    if(!advertised) throw new IOException("RECORD_OUTSIDE_SNAPSHOT");
                    Envelope record=store.find(requested.id);
                    if(record==null||!record.contentHash().equals(requested.hash)) { emit(out,s,30,data->{ Bytes.text(data,requested.id); Bytes.text(data,requested.hash); }); break; }
                    s.awaiting=requested; emit(out,s,25,data->Bytes.field(data,record.canonicalBytes())); break;
                }
                case 25: {
                    if(!s.fetching||s.missing.isEmpty()) throw new IOException("UNEXPECTED_RECORD");
                    Envelope record=EnvelopeCodec.decode(Handshake.field(in,8192)); end(in); Entry wanted=s.missing.peek();
                    if(!wanted.id.equals(record.id())||!wanted.hash.equals(record.contentHash())) throw new IOException("RECORD_ID_HASH_MISMATCH");
                    RecordRepository.Result accepted=store.insert(record); boolean durable=accepted.durable();
                    Envelope retained=store.find(record.id()); durable=durable&&retained!=null&&retained.contentHash().equals(record.contentHash());
                    if(!durable) { s.rejected++; if(accepted.outcome==RecordRepository.Outcome.NOT_RETAINED||accepted.outcome==RecordRepository.Outcome.CONFLICT) skip.put(record.id()+":"+record.contentHash(),Boolean.TRUE); } else { s.acks++; if(accepted.outcome==RecordRepository.Outcome.STORED) s.storedHere++; }
                    final boolean ack=durable; emit(out,s,26,data->{ Bytes.text(data,record.id()); Bytes.text(data,record.contentHash()); data.writeBoolean(ack); Bytes.text(data,accepted.outcome.name()); });
                    s.missing.remove(); advance(out,s,now); break;
                }
                case 26: {
                    Entry acknowledged=entry(in); boolean durable=in.readBoolean(); String outcome=text(in,32); end(in);
                    if(s.awaiting==null||!s.awaiting.id.equals(acknowledged.id)||!s.awaiting.hash.equals(acknowledged.hash)||durable!= ("STORED".equals(outcome)||"DUPLICATE".equals(outcome))) throw new IOException("UNEXPECTED_OR_FALSE_ACK");
                    if(durable) { s.acks++; if("STORED".equals(outcome)) s.peerStored++; } else s.rejected++; s.awaiting=null; break;
                }
                case 27: { end(in); if(s.initiator||s.fetching||s.awaiting!=null||s.mode!=Mode.CHECKLIST) throw new IOException("UNEXPECTED_TURN"); s.fetching=true; s.total=-1; s.page=0; status="FETCHING_SECOND_DIRECTION"; emit(out,s,23,data->data.writeInt(0)); break; }
                case 28: { int rejected=in.readInt(); end(in); if(!s.initiator||s.fetching||s.awaiting!=null||rejected<0) throw new IOException("UNEXPECTED_FINISH"); finish(s.rejected+rejected==0?"COMPLETE_LOCAL_VIEW":"COMPLETE_WITH_REJECTIONS",now); break; }
                case 29: { end(in); finish("PEER_BUSY",now); cooldownUntil=now+30000; break; }
                case 30: { Entry missing=entry(in); end(in); if(!s.fetching||s.missing.isEmpty()||!s.missing.peek().id.equals(missing.id)||!s.missing.peek().hash.equals(missing.hash)) throw new IOException("UNEXPECTED_MISSING"); s.missing.remove(); s.rejected++; advance(out,s,now); break; }
                case 33: { String root=digest(in); end(in); if(s.initiator||s.fetching||s.awaiting!=null||s.mode!=Mode.MERKLE) throw new IOException("UNEXPECTED_MERKLE_TURN"); status="FETCHING_SECOND_DIRECTION"; beginMerkleFetch(out,s,root,now); break; }
                case 34: {
                    int level=in.readInt(),index=in.readInt(); end(in); if(s.fetching||s.mode!=Mode.MERKLE) throw new IOException("UNEXPECTED_NODE_REQUEST");
                    final String[] children=s.tree.children(level,index); emit(out,s,35,data->{ data.writeInt(level); data.writeInt(index); for(String child:children) Bytes.text(data,child); }); break;
                }
                case 35: {
                    int level=in.readInt(),index=in.readInt(); String[] children=new String[MerkleTree.FANOUT]; for(int i=0;i<children.length;i++) children[i]=digest(in); end(in);
                    Step step=s.current; if(!s.fetching||step==null||step.leaf||step.level!=level||step.index!=index) throw new IOException("UNEXPECTED_NODE");
                    if(!MerkleTree.nodeHash(level,children).equals(step.expected)) throw new IOException("MERKLE_NODE_HASH_MISMATCH");
                    String[] own=s.tree.children(level,index);
                    for(int i=0;i<children.length;i++) if(!children[i].equals(own[i])) s.steps.add(level==0?new Step(false,1,i,children[i]):new Step(true,2,index*MerkleTree.FANOUT+i,children[i]));
                    s.current=null; advance(out,s,now); break;
                }
                case 36: {
                    int bucket=in.readInt(),offset=in.readInt(); end(in); if(s.fetching||s.mode!=Mode.MERKLE) throw new IOException("UNEXPECTED_LEAF_REQUEST");
                    List<MerkleTree.Leaf> leaves=s.tree.leaves(bucket); if(offset<0||offset>leaves.size()||(offset==leaves.size()&&offset!=0)) throw new IOException("LEAF_OFFSET");
                    int count=Math.min(TREE_PAGE,leaves.size()-offset);
                    emit(out,s,37,data->{ data.writeInt(bucket); data.writeInt(offset); data.writeInt(leaves.size()); data.writeInt(count); for(int i=0;i<count;i++) { MerkleTree.Leaf leaf=leaves.get(offset+i); Bytes.text(data,leaf.id); Bytes.text(data,leaf.hash); data.writeBoolean(leaf.important); } }); break;
                }
                case 37: {
                    int bucket=in.readInt(),offset=in.readInt(),total=in.readInt(),count=in.readInt(); Step step=s.current;
                    if(!s.fetching||step==null||!step.leaf||step.index!=bucket||offset!=s.leafBuffer.size()||total<0||total>MAX_RECORDS||(s.leafTotal>=0&&total!=s.leafTotal)||count!=Math.min(TREE_PAGE,total-offset)||count<0) throw new IOException("LEAF_BOUNDS");
                    s.leafTotal=total;
                    for(int i=0;i<count;i++) { Entry e=entry(in); boolean important=in.readBoolean(); if(MerkleTree.bucket(e.id)!=bucket) throw new IOException("LEAF_PARTITION"); s.leafBuffer.add(new MerkleTree.Leaf(e.id,e.hash,important)); }
                    end(in);
                    if(s.leafBuffer.size()<total) { final int next=s.leafBuffer.size(); emit(out,s,36,data->{ data.writeInt(bucket); data.writeInt(next); }); break; }
                    List<MerkleTree.Leaf> sorted=new ArrayList<>(s.leafBuffer); Collections.sort(sorted,(a,b)->a.id.compareTo(b.id));
                    for(int i=1;i<sorted.size();i++) if(sorted.get(i).id.equals(sorted.get(i-1).id)) throw new IOException("DUPLICATE_LEAF_ID");
                    if(!MerkleTree.leafHash(sorted).equals(step.expected)) throw new IOException("MERKLE_LEAF_HASH_MISMATCH");
                    for(MerkleTree.Leaf leaf:sorted) consider(s,new Entry(leaf.id,leaf.hash,leaf.important));
                    s.current=null; s.leafBuffer.clear(); advance(out,s,now); break;
                }
                case 38: {
                    int index=in.readInt(); end(in); if(s.fetching||s.mode!=Mode.MERKLE) throw new IOException("UNEXPECTED_PRIORITY_REQUEST");
                    List<Entry> important=new ArrayList<>(); for(Entry e:s.snapshot) if(e.important) important.add(e);
                    int offset=index*TREE_PAGE; if(index<0||offset>important.size()||(offset==important.size()&&offset!=0)) throw new IOException("PRIORITY_INDEX");
                    int count=Math.min(TREE_PAGE,important.size()-offset);
                    emit(out,s,39,data->{ data.writeInt(index); data.writeInt(important.size()); data.writeInt(count); for(int i=0;i<count;i++) { Entry e=important.get(offset+i); Bytes.text(data,e.id); Bytes.text(data,e.hash); } }); break;
                }
                case 39: {
                    int index=in.readInt(),total=in.readInt(),count=in.readInt();
                    if(!s.fetching||s.mode!=Mode.MERKLE||s.priorityDone||!s.missing.isEmpty()||index!=s.priorityPage||total<0||total>MAX_RECORDS||(s.priorityTotal>=0&&total!=s.priorityTotal)||count!=Math.min(TREE_PAGE,total-index*TREE_PAGE)||count<0) throw new IOException("PRIORITY_BOUNDS");
                    s.priorityTotal=total; for(int i=0;i<count;i++) { Entry e=entry(in); consider(s,new Entry(e.id,e.hash,true)); }
                    end(in); advance(out,s,now); break;
                }
                default: throw new IOException("SYNC_TYPE");
            }
        } catch(Exception failure) { if(session!=null) finish("SYNC_REJECTED_OR_STORAGE_FAILURE",now); else status="SYNC_REJECTED_OR_STORAGE_FAILURE"; cooldownUntil=now+30000; out.clear(); }
        return out;
    }
    public void timeout(long now) {
        if(session!=null&&(now-session.started>20000||now-session.last>10000)) {
            // An unanswered negotiated open may be a pre-Merkle peer: use checklist for ten minutes, then offer Merkle again.
            if(session.awaitingMode&&session.messagesIn==0) legacyUntil.put(session.peer,now+LEGACY_RETRY);
            finish("TIMED_OUT_RECONCILE_ON_NEXT_CONTACT",now); cooldownUntil=now+30000;
        }
    }
    public void disconnected(String peer) { disconnected(peer,session==null?0:session.last); }
    public void disconnected(String peer,long now) { if(session!=null&&session.peer.equals(peer)) finish("DISCONNECTED_COMMITTED_PROGRESS_KEPT",now); }
}
