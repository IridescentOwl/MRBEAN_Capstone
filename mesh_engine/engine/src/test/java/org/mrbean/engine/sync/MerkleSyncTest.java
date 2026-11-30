package org.mrbean.engine.sync;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.Crypto;
import org.mrbean.engine.storage.*;
import java.security.*;
import java.util.*;

/** Phase 9 host contracts for negotiated Merkle/checklist sessions. Fixtures, not radio evidence. */
public final class MerkleSyncTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    static Envelope record(String stream,long sequence,Envelope.Kind kind) { return Envelope.synthetic(new SourceStream("SYNTHETIC_"+stream,"key","generation"),sequence,kind,"SYNTHETIC TEST_ONLY "+stream+" "+sequence); }
    static Envelope routine(int n) { return record("S"+(n%40),n,Envelope.Kind.ROUTINE); }
    static MerkleTree tree(Collection<Envelope> records) { List<MerkleTree.Leaf> leaves=new ArrayList<>(); for(Envelope e:records) leaves.add(new MerkleTree.Leaf(e.id(),e.contentHash(),e.kind==Envelope.Kind.IMPORTANT)); return new MerkleTree(leaves); }
    static final class Link {
        final SyncTest.Memory aStore=new SyncTest.Memory(),bStore=new SyncTest.Memory(); final ChecklistSync a=new ChecklistSync("a",aStore),b=new ChecklistSync("b",bStore);
        final ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(); long now; int delivered;
        void run() { queue.addAll(a.start("b",now)); pump(-1); }
        /** Delivers until `limit` messages (negative=unbounded). Returns false when interrupted early. */
        boolean pump(int limit) { int steps=0; while(!queue.isEmpty()) { assertTrue(++steps<20000); if(limit>=0&&delivered>=limit) return false; ChecklistSync.Outbound next=queue.remove(); delivered++; boolean toA=next.peer.equals("a"); queue.addAll((toA?a:b).receive(toA?"b":"a",next.bytes,now)); } return true; }
        void interrupt() { queue.clear(); a.disconnected("b",now); b.disconnected("a",now); now+=31000; delivered=0; }
        ChecklistSync.Report last(ChecklistSync side) { List<ChecklistSync.Report> r=side.reports(); return r.get(r.size()-1); }
    }
    @Test public void equalSetsInDifferentInsertionOrderGiveEqualRootAndDifferentSetsDiffer() {
        List<Envelope> records=new ArrayList<>(); for(int n=1;n<=200;n++) records.add(routine(n));
        List<Envelope> shuffled=new ArrayList<>(records); Collections.shuffle(shuffled,new Random(7));
        assertEquals(tree(records).root(),tree(shuffled).root());
        assertEquals(MerkleTree.EMPTY,MerkleTree.leafHash(Collections.<MerkleTree.Leaf>emptyList()));
        assertEquals(tree(Collections.<Envelope>emptyList()).root(),tree(Collections.<Envelope>emptyList()).root());
        List<Envelope> gap=new ArrayList<>(records); gap.remove(100); assertNotEquals(tree(records).root(),tree(gap).root());
        List<Envelope> changed=new ArrayList<>(records); changed.set(5,Envelope.synthetic(records.get(5).source,records.get(5).sequence,Envelope.Kind.ROUTINE,"different SYNTHETIC")); assertNotEquals(tree(records).root(),tree(changed).root());
        assertThrows(IllegalArgumentException.class,()->tree(Arrays.asList(routine(1),routine(1))));
    }
    @Test public void largeAsymmetricStoresNegotiateMerkleAndConvergeBothDirections() {
        Link l=new Link(); for(int n=1;n<=300;n++) { if(n%7!=0) l.aStore.insert(routine(n)); if(n%5!=0) l.bStore.insert(routine(n)); }
        Set<String> union=new HashSet<>(l.aStore.records.keySet()); union.addAll(l.bStore.records.keySet());
        l.run(); l.now+=31000; l.run(); // 20 s session budget may need one resume on the second direction.
        assertEquals(union,l.aStore.records.keySet()); assertEquals(union,l.bStore.records.keySet());
        assertEquals(ChecklistSync.Mode.MERKLE,l.last(l.a).mode); assertEquals(ChecklistSync.Mode.MERKLE,l.last(l.b).mode);
        assertEquals(tree(l.aStore.records.values()).root(),tree(l.bStore.records.values()).root());
    }
    @Test public void identicalLargeStoresExchangeOnlyRootLevelAndNoInventory() {
        Link l=new Link(); for(int n=1;n<=300;n++) { l.aStore.insert(routine(n)); l.bStore.insert(routine(n)); }
        l.run(); ChecklistSync.Report report=l.last(l.a);
        assertEquals("COMPLETE_LOCAL_VIEW",report.outcome); assertEquals(ChecklistSync.Mode.MERKLE,report.mode); assertEquals(0,report.treeRequests); assertEquals(0,report.inventoryEntries);
        Link c=new Link(); c.a.configure(0,false); for(int n=1;n<=300;n++) { c.aStore.insert(routine(n)); c.bStore.insert(routine(n)); }
        c.run(); c.now+=31000; c.run(); ChecklistSync.Report checklist=c.last(c.a); assertEquals(ChecklistSync.Mode.CHECKLIST,checklist.mode);
        assertTrue("Merkle should move fewer bytes than full checklist inventory for equal stores",report.bytesIn+report.bytesOut<checklist.bytesIn+checklist.bytesOut);
    }
    @Test public void smallStoresAndDisabledCapabilityUseChecklist() {
        Link l=new Link(); for(int n=1;n<=10;n++) l.aStore.insert(routine(n)); l.run(); assertEquals(ChecklistSync.Mode.CHECKLIST,l.last(l.a).mode); assertEquals(10,l.bStore.records.size());
        Link forced=new Link(); forced.b.configure(0,true); forced.aStore.insert(routine(1)); forced.run(); assertEquals(ChecklistSync.Mode.MERKLE,forced.last(forced.a).mode); assertEquals(1,forced.bStore.records.size());
        Link disabled=new Link(); disabled.a.configure(0,false); disabled.b.configure(0,true); disabled.aStore.insert(routine(1)); disabled.run(); assertEquals(ChecklistSync.Mode.CHECKLIST,disabled.last(disabled.a).mode);
    }
    @Test public void prePhase9PeerTimesOutThenChecklistFallbackThenRetriesLater() {
        SyncTest.Memory aStore=new SyncTest.Memory(); aStore.insert(routine(1)); ChecklistSync a=new ChecklistSync("a",aStore);
        List<ChecklistSync.Outbound> open=a.start("legacy",0); assertEquals(31,open.get(0).bytes[0]&255);
        a.timeout(10001); assertFalse(a.busy()); assertTrue(a.diagnostics().contains("legacyPeers=1"));
        List<ChecklistSync.Outbound> fallback=a.start("legacy",40001); assertEquals(20,fallback.get(0).bytes[0]&255); a.disconnected("legacy",40002);
        assertEquals(31,a.start("legacy",40001+ChecklistSync.LEGACY_RETRY+31000).get(0).bytes[0]&255);
    }
    @Test public void newInitiatorStillServesLegacyOpen() {
        SyncTest.Memory store=new SyncTest.Memory(); store.insert(routine(1)); ChecklistSync b=new ChecklistSync("b",store);
        ChecklistSync legacy=new ChecklistSync("a",new SyncTest.Memory()); legacy.configure(0,false);
        ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(legacy.start("b",0)); assertEquals(20,queue.peek().bytes[0]&255);
        while(!queue.isEmpty()) { ChecklistSync.Outbound next=queue.remove(); boolean toB=next.peer.equals("b"); queue.addAll((toB?b:legacy).receive(toB?"a":"b",next.bytes,0)); }
        assertFalse(b.busy()); assertFalse(legacy.busy()); assertTrue(legacy.reports().get(0).outcome.startsWith("COMPLETE"));
    }
    @Test public void protectedRecordsTransferBeforeTreeTraversalOnShortContact() {
        Link l=new Link(); l.b.configure(0,true); for(int n=1;n<=60;n++) l.bStore.insert(routine(n)); Envelope sos=record("SOS",1,Envelope.Kind.IMPORTANT); l.bStore.insert(sos);
        l.queue.addAll(l.a.start("b",0)); l.pump(6); // OPEN, MODE, PRIORITY_REQUEST, PRIORITY_PAGE, RECORD_REQUEST, RECORD.
        assertEquals(1,l.aStore.records.size()); assertNotNull(l.aStore.find(sos.id()));
        l.interrupt(); l.run(); assertEquals(61,l.aStore.records.size());
    }
    @Test public void interruptedMerkleTraversalKeepsCommittedRecordsAndResumesWithoutDuplicates() {
        Link l=new Link(); l.b.configure(0,true); for(int n=1;n<=120;n++) l.bStore.insert(routine(n));
        l.queue.addAll(l.a.start("b",0)); assertFalse(l.pump(60)); int kept=l.aStore.records.size(); assertTrue(kept>0&&kept<120);
        l.interrupt(); assertEquals("DISCONNECTED_COMMITTED_PROGRESS_KEPT",l.last(l.a).outcome);
        l.run(); l.now+=31000; l.run(); assertEquals(l.bStore.records.keySet(),l.aStore.records.keySet());
    }
    @Test public void newArrivalDuringTraversalIsDeferredToLaterRepair() {
        Link l=new Link(); l.b.configure(0,true); for(int n=1;n<=40;n++) l.bStore.insert(routine(n));
        l.queue.addAll(l.a.start("b",0)); l.pump(3); Envelope late=routine(999); l.bStore.insert(late); l.pump(-1);
        assertNull(l.aStore.find(late.id())); l.now+=31000; l.run(); assertNotNull(l.aStore.find(late.id()));
    }
    @Test public void conflictingContentIsRequestedFlaggedAndNeverOverwritten() {
        Link l=new Link(); l.b.configure(0,true); Envelope mine=routine(1),theirs=Envelope.synthetic(mine.source,1,Envelope.Kind.ROUTINE,"different SYNTHETIC");
        l.aStore.insert(mine); l.bStore.insert(theirs); for(int n=2;n<=50;n++) { l.aStore.insert(routine(n)); l.bStore.insert(routine(n)); }
        l.run(); assertEquals(mine.contentHash(),l.aStore.find(mine.id()).contentHash()); assertEquals(theirs.contentHash(),l.bStore.find(mine.id()).contentHash());
        assertTrue(l.last(l.a).rejected>0); assertEquals(ChecklistSync.Mode.MERKLE,l.last(l.a).mode);
    }
    @Test public void tamperedNodeOrLeafAbortsWithoutDowngradeOrStoreChange() {
        for(int target:new int[]{35,37}) {
            Link l=new Link(); l.b.configure(0,true); for(int n=1;n<=40;n++) l.bStore.insert(routine(n));
            l.queue.addAll(l.a.start("b",0)); int steps=0;
            while(!l.queue.isEmpty()) { assertTrue(++steps<1000); ChecklistSync.Outbound next=l.queue.remove(); byte[] bytes=next.bytes;
                if(next.peer.equals("a")&&(bytes[0]&255)==target) { bytes=bytes.clone(); int at=bytes.length-(target==37?2:5); bytes[at]=(byte)(bytes[at]=='a'?'b':'a'); }
                boolean toA=next.peer.equals("a"); l.queue.addAll((toA?l.a:l.b).receive(toA?"b":"a",bytes,0)); }
            assertTrue(l.aStore.records.isEmpty()); assertEquals("SYNC_REJECTED_OR_STORAGE_FAILURE",l.last(l.a).outcome); assertFalse(l.a.busy());
        }
    }
    @Test public void wrongTreeVersionIsRejectedNotSilentlyDowngraded() {
        Link l=new Link(); l.b.configure(0,true); l.bStore.insert(routine(1)); l.queue.addAll(l.a.start("b",0));
        ChecklistSync.Outbound open=l.queue.remove(); List<ChecklistSync.Outbound> mode=l.b.receive("a",open.bytes,0); byte[] bytes=mode.get(0).bytes.clone();
        int versionOffset=1+4+36+1; bytes[versionOffset+3]=2; assertTrue(l.a.receive("b",bytes,0).isEmpty()); assertFalse(l.a.busy()); assertTrue(l.aStore.records.isEmpty());
    }
    @Test public void olderRoutineRecordsTheStoreCannotKeepAreRequestedOnlyOnce() throws Exception {
        try(RecordRepository repository=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),r->{ if(!Envelope.SYNTHETIC.equals(r.profile)) throw new IllegalArgumentException(); })) {
            SourceStream stream=new SourceStream("SYNTHETIC_OLD","key","generation"); for(long n=11;n<=20;n++) assertTrue(repository.insert(Envelope.synthetic(stream,n,Envelope.Kind.ROUTINE,"new "+n)).durable());
            ChecklistSync.Store store=new ChecklistSync.Store() { public List<Envelope> records() { return repository.records(); } public Envelope find(String id) { return repository.find(id); } public RecordRepository.Result insert(Envelope e) { return repository.insert(e); } };
            SyncTest.Memory lagging=new SyncTest.Memory(); for(long n=1;n<=10;n++) lagging.insert(Envelope.synthetic(stream,n,Envelope.Kind.ROUTINE,"old "+n));
            ChecklistSync b=new ChecklistSync("b",store),a=new ChecklistSync("a",lagging); long now=0;
            for(int session=0;session<2;session++) { ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(b.start("a",now)); int steps=0; while(!queue.isEmpty()) { assertTrue(++steps<1000); ChecklistSync.Outbound next=queue.remove(); boolean toB=next.peer.equals("b"); queue.addAll((toB?b:a).receive(toB?"a":"b",next.bytes,now)); } now+=31000; }
            List<ChecklistSync.Report> reports=b.reports(); assertEquals(10,reports.get(0).rejected); assertEquals(0,reports.get(1).rejected); assertEquals(10,reports.get(1).skipped);
            assertTrue("second session moves fewer bytes",reports.get(1).bytesIn<reports.get(0).bytesIn); assertEquals(10,repository.count());
        }
    }
    @Test public void forgedSignatureRejectedByRealRepositoryThroughMerklePath() throws Exception {
        KeyPair signer=Crypto.rsa(),origin=Crypto.rsa(),recipient=Crypto.rsa(); SourceStream source=new SourceStream("LAB_SRC",Crypto.fingerprint(signer.getPublic()),"g");
        Envelope good=Crypto.seal(source,1,Envelope.Kind.ROUTINE,new byte[]{1},signer,origin.getPublic(),recipient.getPublic());
        Envelope forged=new Envelope(source,2,Envelope.Kind.ROUTINE,good.profile,good.recipientId,good.payload(),good.publicKey(),good.signature());
        SyncTest.Memory relay=new SyncTest.Memory(); relay.insert(good); relay.insert(forged);
        try(RecordRepository repository=new RecordRepository(new JdbcDatabase(folder.newFile().toPath()),Crypto::validate)) {
            ChecklistSync.Store store=new ChecklistSync.Store() { public List<Envelope> records() { return repository.records(); } public Envelope find(String id) { return repository.find(id); } public RecordRepository.Result insert(Envelope e) { return repository.insert(e); } };
            ChecklistSync a=new ChecklistSync("a",store),b=new ChecklistSync("b",relay); b.configure(0,true);
            ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(a.start("b",0)); int steps=0;
            while(!queue.isEmpty()) { assertTrue(++steps<1000); ChecklistSync.Outbound next=queue.remove(); boolean toA=next.peer.equals("a"); queue.addAll((toA?a:b).receive(toA?"b":"a",next.bytes,0)); }
            assertEquals(1,repository.count()); assertNotNull(repository.find(good.id())); assertNull(repository.find(forged.id()));
            assertEquals(ChecklistSync.Mode.MERKLE,a.reports().get(0).mode); assertEquals(1,a.reports().get(0).rejected);
        }
    }
}
