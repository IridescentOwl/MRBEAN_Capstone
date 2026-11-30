package org.mrbean.engine.sync;
import org.mrbean.engine.records.Bytes;
import java.util.*;

/** Tree version 1: fixed partition by record-ID hex prefix, never by each phone's sorted position.
 * Level 0 root has 16 children (first hex digit); each level-1 node has 16 leaf buckets (second digit).
 * Leaf = sorted exact ID/content-hash pairs. Same retained set gives the same root in any insertion order. */
public final class MerkleTree {
    private static final java.util.regex.Pattern HEX64=java.util.regex.Pattern.compile("[0-9a-f]{64}");
    public static final int VERSION=1,FANOUT=16,BUCKETS=FANOUT*FANOUT;
    public static final String EMPTY=Bytes.hash(Bytes.encode(out->Bytes.text(out,"MRBEAN-MERKLE-EMPTY-1")));
    public static final class Leaf { public final String id,hash; public final boolean important; public Leaf(String id,String hash,boolean important) { this.id=id; this.hash=hash; this.important=important; } }
    private final List<List<Leaf>> buckets=new ArrayList<>(); private final String[] bucketHashes=new String[BUCKETS],middle=new String[FANOUT]; private final String root;
    public MerkleTree(Collection<Leaf> leaves) {
        for(int i=0;i<BUCKETS;i++) buckets.add(new ArrayList<>());
        Set<String> ids=new HashSet<>();
        for(Leaf leaf:leaves) { if(!HEX64.matcher(leaf.id).matches()||!HEX64.matcher(leaf.hash).matches()||!ids.add(leaf.id)) throw new IllegalArgumentException("MERKLE_LEAF"); buckets.get(bucket(leaf.id)).add(leaf); }
        for(int i=0;i<BUCKETS;i++) { List<Leaf> entries=buckets.get(i); Collections.sort(entries,(a,b)->a.id.compareTo(b.id)); bucketHashes[i]=entries.isEmpty()?EMPTY:hashLeaves(entries); }
        for(int i=0;i<FANOUT;i++) middle[i]=node(1,Arrays.copyOfRange(bucketHashes,i*FANOUT,(i+1)*FANOUT));
        root=node(0,middle);
    }
    public static int bucket(String id) { return Integer.parseInt(id.substring(0,2),16); }
    private static String hashLeaves(List<Leaf> entries) { return Bytes.hash(Bytes.encode(out->{ Bytes.text(out,"MRBEAN-MERKLE-LEAF-1"); out.writeInt(entries.size()); for(Leaf e:entries) { Bytes.text(out,e.id); Bytes.text(out,e.hash); } })); }
    private static String node(int level,String[] children) { return Bytes.hash(Bytes.encode(out->{ Bytes.text(out,"MRBEAN-MERKLE-NODE-1"); out.writeInt(level); for(String child:children) Bytes.text(out,child); })); }
    public String root() { return root; }
    /** Children of root (level 0, index 0) or of one level-1 node (level 1, index 0–15). */
    public String[] children(int level,int index) {
        if(level==0&&index==0) return middle.clone();
        if(level==1&&index>=0&&index<FANOUT) return Arrays.copyOfRange(bucketHashes,index*FANOUT,(index+1)*FANOUT);
        throw new IllegalArgumentException("MERKLE_NODE");
    }
    public List<Leaf> leaves(int bucket) { if(bucket<0||bucket>=BUCKETS) throw new IllegalArgumentException("MERKLE_BUCKET"); return Collections.unmodifiableList(buckets.get(bucket)); }
    /** Recomputes a received node/leaf view so a peer cannot claim children that do not hash to its parent. */
    public static String nodeHash(int level,String[] children) { if(children.length!=FANOUT) throw new IllegalArgumentException("MERKLE_FANOUT"); return node(level,children); }
    public static String leafHash(List<Leaf> entries) { return entries.isEmpty()?EMPTY:hashLeaves(entries); }
}
