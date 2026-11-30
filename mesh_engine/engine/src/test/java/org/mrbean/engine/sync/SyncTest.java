package org.mrbean.engine.sync;
import org.junit.Test;
import static org.junit.Assert.*;
import org.mrbean.engine.records.*;
import org.mrbean.engine.storage.RecordRepository;
import java.util.*;

/** Deterministic link fixtures test protocol contracts, never real BLE performance. */
public final class SyncTest {
    static final SourceStream SOURCE=new SourceStream("SYNTHETIC","key","generation");
    static Envelope record(long sequence) { return Envelope.synthetic(SOURCE,sequence,Envelope.Kind.ROUTINE,"SYNTHETIC TEST_ONLY "+sequence); }
    static final class Memory implements ChecklistSync.Store {
        final Map<String,Envelope> records=new LinkedHashMap<>(); int capacity=10000; boolean fail;
        public List<Envelope> records() { return new ArrayList<>(records.values()); }
        public Envelope find(String id) { return records.get(id); }
        public RecordRepository.Result insert(Envelope e) {
            Envelope existing=find(e.id()); RecordRepository.Outcome outcome;
            if(fail) outcome=RecordRepository.Outcome.STORAGE_FAILURE;
            else if(existing!=null) outcome=existing.contentHash().equals(e.contentHash())?RecordRepository.Outcome.DUPLICATE:RecordRepository.Outcome.CONFLICT;
            else if(records.size()>=capacity) outcome=RecordRepository.Outcome.CAPACITY;
            else { records.put(e.id(),e); outcome=RecordRepository.Outcome.STORED; }
            return new RecordRepository.Result(outcome,e.id());
        }
    }
    static final class Pair {
        final Memory aStore=new Memory(),bStore=new Memory(); final ChecklistSync a=new ChecklistSync("a",aStore),b=new ChecklistSync("b",bStore);
        final ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(); long now;
        void start() { queue.addAll(a.start("b",now)); }
        void pump() { int steps=0; while(!queue.isEmpty()) { if(++steps>10000) fail("Protocol loop"); step(false); } }
        void step(boolean drop) { ChecklistSync.Outbound next=queue.remove(); if(!drop) queue.addAll((next.peer.equals("a")?a:b).receive(next.peer.equals("a")?"b":"a",next.bytes,now)); }
        void reconnect() { a.disconnected("b"); b.disconnected("a"); queue.clear(); now+=31000; start(); pump(); }
    }
    @Test public void asymmetricPagedGappedReorderedSetsConverge() { Pair p=new Pair(); for(long n:new long[]{1,3,4,8,9,11,13,15,17,19,21}) p.aStore.insert(record(n)); for(long n:new long[]{2,3,5,6,7,12,20}) p.bStore.insert(record(n)); p.start(); p.pump(); assertEquals(p.aStore.records.keySet(),p.bStore.records.keySet()); assertEquals(17,p.aStore.records.size()); assertFalse(p.a.busy()); assertFalse(p.b.busy()); }
    @Test public void emptyAndDuplicateStoresHaveNoExtraRecords() { Pair p=new Pair(); p.start(); p.pump(); assertTrue(p.aStore.records.isEmpty()); p.aStore.insert(record(1)); p.bStore.insert(record(1)); p.reconnect(); assertEquals(1,p.bStore.records.size()); }
    @Test public void interruptedBleContactRepairsViaWifiWithoutDuplicatingRetainedRecords() {
        Memory aStore=new Memory(),bStore=new Memory(); for(int n=1;n<=12;n++) aStore.insert(record(n));
        ChecklistSync a=new ChecklistSync("a",aStore),b=new ChecklistSync("b",bStore);
        ArrayDeque<ChecklistSync.Outbound> queue=new ArrayDeque<>(a.start("b@BLE",0)); int count=0;
        while(!queue.isEmpty()&&bStore.records.size()<3) { assertTrue(++count<1000); ChecklistSync.Outbound packet=queue.remove(); boolean toB=packet.peer.startsWith("b@"); queue.addAll((toB?b:a).receive(toB?"a@BLE":"b@BLE",packet.bytes,0)); }
        assertEquals(3,bStore.records.size()); a.disconnected("b@BLE"); b.disconnected("a@BLE"); queue.clear();
        queue.addAll(a.start("b@WIFI_DIRECT",31000)); while(!queue.isEmpty()) { assertTrue(++count<1000); ChecklistSync.Outbound packet=queue.remove(); boolean toB=packet.peer.startsWith("b@"); queue.addAll((toB?b:a).receive(toB?"a@WIFI_DIRECT":"b@WIFI_DIRECT",packet.bytes,31000)); }
        assertEquals(12,bStore.records.size()); assertEquals(aStore.records.keySet(),bStore.records.keySet()); assertFalse(a.busy()); assertFalse(b.busy());
    }
    @Test public void snapshotMutationDeferredToRepair() { Pair p=new Pair(); p.aStore.insert(record(1)); p.start(); p.aStore.insert(record(2)); p.pump(); assertNull(p.bStore.find(record(2).id())); p.reconnect(); assertNotNull(p.bStore.find(record(2).id())); }
    @Test public void interruptedPageResumesFromExactRetainedView() { Pair p=new Pair(); for(int i=1;i<=20;i++) p.aStore.insert(record(i)); p.start(); p.step(false); p.reconnect(); assertEquals(20,p.bStore.records.size()); }
    @Test public void lostAckKeepsCommitAndRetryDeduplicates() {
        Pair p=new Pair(); p.bStore.insert(record(1)); p.start();
        while(!p.queue.isEmpty()&&(p.queue.peek().bytes[0]&255)!=26) p.step(false);
        assertNotNull(p.aStore.find(record(1).id())); assertFalse(p.queue.isEmpty()); p.step(true);
        p.pump(); p.now=25000; p.a.timeout(p.now); p.b.timeout(p.now); p.reconnect(); assertEquals(1,p.aStore.records.size()); assertEquals(p.aStore.records.keySet(),p.bStore.records.keySet());
    }
    @Test public void capacityAndStorageFailureNeverAckDurably() { for(boolean storageFailure:new boolean[]{false,true}) { Pair p=new Pair(); p.bStore.insert(record(1)); p.aStore.capacity=0; p.aStore.fail=storageFailure; p.start(); boolean found=false; int steps=0; while(!p.queue.isEmpty()) { assertTrue(++steps<100); ChecklistSync.Outbound packet=p.queue.peek(); if((packet.bytes[0]&255)==26) { found=true; assertFalse(p.aStore.records.containsKey(record(1).id())); } p.step(false); } assertTrue(found); assertTrue(p.a.diagnostics().contains("REJECTIONS")); } }
    @Test public void conflictsArePreservedAndFlagged() { Pair p=new Pair(); Envelope other=Envelope.synthetic(SOURCE,1,Envelope.Kind.ROUTINE,"different SYNTHETIC"); p.aStore.insert(record(1)); p.bStore.insert(other); p.start(); p.pump(); assertEquals(record(1).contentHash(),p.aStore.find(record(1).id()).contentHash()); assertEquals(other.contentHash(),p.bStore.find(other.id()).contentHash()); assertTrue(p.a.diagnostics().contains("REJECTIONS")); }
    @Test public void simultaneousInitiatorsResolveOneSession() { Pair p=new Pair(); p.aStore.insert(record(1)); p.bStore.insert(record(2)); p.queue.addAll(p.a.start("b",0)); p.queue.addAll(p.b.start("a",0)); p.pump(); assertEquals(p.aStore.records.keySet(),p.bStore.records.keySet()); assertFalse(p.a.busy()); assertFalse(p.b.busy()); }
    @Test public void noOverlapAndTimeoutAreBounded() { Pair p=new Pair(); assertEquals(1,p.a.start("b",0).size()); assertTrue(p.a.start("c",1).isEmpty()); p.a.timeout(10001); assertFalse(p.a.busy()); assertTrue(p.a.start("b",10002).isEmpty()); assertEquals(1,p.a.start("b",40001).size()); }
    @Test public void malformedPageAbortsAndRetainsStore() { Pair p=new Pair(); p.bStore.insert(record(1)); p.start(); p.step(false); while((p.queue.peek().bytes[0]&255)!=22) p.step(false); byte[] malformed=p.queue.remove().bytes; malformed[malformed.length-1]='z'; p.a.receive("b",malformed,0); assertFalse(p.a.busy()); assertEquals(0,p.aStore.records.size()); }
    @Test public void prunedSnapshotRecordIsExplicitlyUnavailable() { Pair p=new Pair(); p.bStore.insert(record(1)); p.start(); p.step(false); p.bStore.records.clear(); p.pump(); assertTrue(p.aStore.records.isEmpty()); assertTrue(p.a.diagnostics().contains("REJECTIONS")); }
    @Test public void schedulerBoundsRotationNoPeerNoCatchupAndUrgentCoalescing() {
        final int[] calls={0}; DiffusionScheduler s=new DiffusionScheduler(bound->{ assertEquals(60001,bound); return calls[0]++%2==0?0:60000; },0);
        List<String> peers=Arrays.asList("b","a"); assertNull(s.due(119999,peers,false,false)); assertEquals("a",s.due(120000,peers,false,false)); assertEquals(300000,s.nextAt()); assertEquals("b",s.due(1000000,peers,false,false)); assertNull(s.due(1000001,peers,false,false)); assertEquals("a",s.due(1000001,peers,false,true)); assertNull(s.due(1000002,peers,false,true)); assertNull(s.due(1200000,Collections.emptyList(),false,false)); assertNull(s.due(2000000,peers,true,false));
    }
}
