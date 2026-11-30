package org.mrbean.engine.storage;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.mrbean.engine.records.*;
import java.nio.file.Path;
import java.util.*;
import static org.junit.Assert.*;

public class RepositoryTest {
    @Rule public TemporaryFolder temporary=new TemporaryFolder();
    private Path path;
    private RecordRepository repo;
    private SourceStream source;
    @Before public void setup() throws Exception { path=temporary.newFile("records.sqlite").toPath(); repo=open(); source=repo.localSource("sourceA","fixture-key"); }
    private RecordRepository open() { return new RecordRepository(new JdbcDatabase(path), r -> { if(!Envelope.SYNTHETIC.equals(r.profile)) throw new IllegalArgumentException("NOT_SYNTHETIC"); }); }
    @After public void close() { if(repo!=null) repo.close(); }
    private RecordRepository.Result generate(Envelope.Kind kind) { return repo.generate(source,(s,n)->Envelope.synthetic(s,n,kind,"TEST_ONLY synthetic")); }
    private Envelope record(SourceStream stream,long sequence) { return Envelope.synthetic(stream,sequence,Envelope.Kind.ROUTINE,"TEST_ONLY clock="+(1000-sequence)); }
    @Test public void restartPersistsCounterGenerationAndLatestTen() {
        for(int i=0;i<12;i++) assertTrue(generate(Envelope.Kind.ROUTINE).durable());
        assertEquals(10,repo.count()); assertEquals(3,repo.records().get(0).sequence); assertEquals(12,repo.records().get(9).sequence);
        String generation=source.generation; repo.close(); repo=open(); source=repo.localSource("sourceA","fixture-key");
        assertEquals(generation,source.generation); assertEquals(12,repo.counter(source)); assertTrue(generate(Envelope.Kind.ROUTINE).durable()); assertEquals(13,repo.counter(source));
    }
    /** Integration E3: the default cap no longer drops other survivors' records in groups larger than 15. */
    @Test public void defaultCapKeepsAFortyPhoneGroup() {
        assertEquals(512,RecordRepository.DEFAULT_RECORD_CAP);
        for(int n=0;n<40;n++) assertEquals(RecordRepository.Outcome.STORED,repo.insert(record(new SourceStream("peer"+n,"fixture-peer"+n,"g"),1)).outcome);
        assertEquals(40,repo.count()); assertTrue(repo.diagnostics().contains("cap=512"));
    }
    @Test public void duplicatesAndConflictsAreDifferent() {
        Envelope r=record(source,1); assertTrue(repo.insert(r).durable()); assertEquals(RecordRepository.Outcome.DUPLICATE,repo.insert(r).outcome); assertEquals(1,repo.count());
        Envelope changed=Envelope.synthetic(source,1,Envelope.Kind.ROUTINE,"changed"); assertEquals(RecordRepository.Outcome.CONFLICT,repo.insert(changed).outcome); assertEquals(1,repo.conflictCount()); assertEquals(r.contentHash(),repo.find(r.id()).contentHash());
    }
    @Test public void sparseInventoryAndClockReversalDoNotHideGaps() {
        assertTrue(repo.insert(record(source,103)).durable()); assertTrue(repo.insert(record(source,101)).durable());
        assertEquals(2,repo.inventory().size()); assertNull(repo.find(source.recordId(102))); assertEquals(101,repo.records().get(0).sequence);
        assertTrue(repo.insert(record(source,102)).durable()); assertEquals(3,repo.inventory().size());
    }
    @Test public void oldArrivalGetsNoFalseDurableAck() {
        for(int i=3;i<=12;i++) repo.insert(record(source,i));
        RecordRepository.Result result=repo.insert(record(source,1)); assertEquals(RecordRepository.Outcome.NOT_RETAINED,result.outcome); assertFalse(result.durable()); assertEquals(10,repo.count());
    }
    @Test public void cappedPruningProtectsLatestAndImportant() {
        repo.setLimits(4,32768,8192); generate(Envelope.Kind.IMPORTANT);
        for(int i=0;i<8;i++) assertTrue(generate(Envelope.Kind.ROUTINE).durable());
        assertEquals(4,repo.count()); assertNotNull(repo.find(source.recordId(1))); assertNotNull(repo.find(source.recordId(9)));
        SourceStream b=new SourceStream("sourceB","fixture-key-b","new-generation"); assertTrue(repo.insert(record(b,1)).durable()); assertEquals(4,repo.count()); assertNotNull(repo.find(source.recordId(9)));
    }
    @Test public void protectedOnlySaturationRollsBackSequenceAndNoAck() {
        repo.setLimits(2,32768,8192); assertTrue(generate(Envelope.Kind.IMPORTANT).durable()); assertTrue(generate(Envelope.Kind.IMPORTANT).durable());
        RecordRepository.Result rejected=generate(Envelope.Kind.IMPORTANT); assertEquals(RecordRepository.Outcome.CAPACITY,rejected.outcome); assertFalse(rejected.durable()); assertEquals(2,repo.count()); assertEquals(2,repo.counter(source));
    }
    @Test public void latestOnlySaturationRejectsNewSourceInsteadOfEvicting() {
        repo.setLimits(1,32768,8192); generate(Envelope.Kind.ROUTINE);
        RecordRepository.Result result=repo.insert(record(new SourceStream("b","key-b","g-b"),1)); assertEquals(RecordRepository.Outcome.CAPACITY,result.outcome); assertFalse(result.durable()); assertNotNull(repo.find(source.recordId(1)));
    }
    @Test public void failureAfterInsertRollsBackPruningAndCounterOnDisk() {
        for(int i=0;i<10;i++) generate(Envelope.Kind.ROUTINE); String before=repo.diagnostics(); repo.failNextTransactionForDebug();
        RecordRepository.Result result=generate(Envelope.Kind.ROUTINE); assertEquals(RecordRepository.Outcome.STORAGE_FAILURE,result.outcome); assertFalse(result.durable()); assertEquals(before,repo.diagnostics());
        repo.close(); repo=open(); assertEquals(10,repo.counter(source)); assertNotNull(repo.find(source.recordId(1))); assertNull(repo.find(source.recordId(11)));
    }
    @Test public void lowerCapAndByteCapAreAtomic() {
        repo.setLimits(2,1500,1024); assertTrue(generate(Envelope.Kind.IMPORTANT).durable());
        byte[] large=new byte[1000]; Envelope oversized=new Envelope(source,2,Envelope.Kind.IMPORTANT,Envelope.SYNTHETIC,"TEST_ONLY",large,new byte[0],new byte[0]);
        assertEquals(RecordRepository.Outcome.INVALID,repo.insert(oversized).outcome);
        generate(Envelope.Kind.IMPORTANT); assertFalse(repo.setLimits(1,1500,1024)); assertEquals(2,repo.count());
    }
    @Test public void generationsAndFingerprintsStaySeparate() {
        repo.insert(record(source,101)); SourceStream other=new SourceStream(source.label,"other-key","other-generation"); repo.insert(record(other,1)); assertEquals(2,repo.count()); assertNotEquals(source.key(),other.key());
        try { repo.localSource("sourceA","changed-key"); fail("Identity silently changed"); } catch(IllegalStateException expected) { }
    }
    @Test public void longSequencesHaveNoDoublePrecisionRounding() {
        long sequence=9007199254740993L; repo.insert(record(source,sequence)); assertEquals(sequence,repo.find(source.recordId(sequence)).sequence); assertNotEquals(source.recordId(sequence),source.recordId(sequence-1));
    }
    @Test public void sequenceExhaustionFailsWithoutWrapping() {
        JdbcDatabase injected=new JdbcDatabase(path); injected.execute("UPDATE streams SET counter=? WHERE stream_key=?",Long.MAX_VALUE,source.key()); injected.close();
        assertEquals(RecordRepository.Outcome.INVALID,generate(Envelope.Kind.ROUTINE).outcome); assertEquals(Long.MAX_VALUE,repo.counter(source)); assertEquals(0,repo.count());
    }
    @Test public void returnedOwnRecordCannotMakeLocalCounterReuseAnId() {
        assertTrue(repo.insert(record(source,103)).durable()); assertEquals(103,repo.counter(source));
        assertTrue(generate(Envelope.Kind.ROUTINE).durable()); assertEquals(104,repo.counter(source));
    }
    @Test public void byteOnlySaturationRejectsAtomically() {
        repo.setLimits(20,2000,1024); boolean rejected=false;
        for(int i=0;i<20;i++) {
            long before=repo.counter(source);
            RecordRepository.Result result=repo.generate(source,(s,n)->Envelope.synthetic(s,n,Envelope.Kind.IMPORTANT,new String(new char[300]).replace('\0','x')));
            assertTrue(repo.byteCount()<=2000);
            if(!result.durable()) { assertEquals(RecordRepository.Outcome.CAPACITY,result.outcome); assertEquals(before,repo.counter(source)); rejected=true; break; }
        }
        assertTrue(rejected); assertTrue(repo.count()<20);
    }
    @Test public void conflictMetadataIsBoundedByRetainedRecords() {
        generate(Envelope.Kind.ROUTINE); Envelope first=repo.find(source.recordId(1)); repo.insert(Envelope.synthetic(source,1,first.kind,"different")); assertEquals(1,repo.conflictCount());
        for(int i=0;i<11;i++) generate(Envelope.Kind.ROUTINE); assertNull(repo.find(source.recordId(1))); assertEquals(0,repo.conflictCount());
    }
    @Test public void concurrentAllocationKeepsOneMonotonicCounter() throws Exception {
        java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            java.util.List<java.util.concurrent.Future<Boolean>> tasks=new java.util.ArrayList<>();
            for(int i=0;i<40;i++) tasks.add(workers.submit(()->generate(Envelope.Kind.ROUTINE).durable()));
            for(java.util.concurrent.Future<Boolean> task:tasks) assertTrue(task.get(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(40,repo.counter(source)); assertEquals(10,repo.count()); assertEquals(31,repo.records().get(0).sequence);
        } finally { workers.shutdownNow(); }
    }
}
