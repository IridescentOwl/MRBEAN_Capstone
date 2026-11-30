package org.mrbean.engine.storage;

import org.mrbean.engine.records.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Transactional retention owner; callbacks and network operations never enter a transaction. */
public final class RecordRepository implements AutoCloseable {
    public interface Validator { void validate(Envelope record); }
    public interface Factory { Envelope create(SourceStream stream, long sequence); }
    public enum Outcome { STORED, DUPLICATE, CONFLICT, NOT_RETAINED, CAPACITY, STORAGE_FAILURE, INVALID }
    public static final class Result {
        public final Outcome outcome;
        public final String recordId;
        public Result(Outcome outcome, String recordId) { this.outcome=outcome; this.recordId=recordId; }
        public boolean durable() { return outcome==Outcome.STORED || outcome==Outcome.DUPLICATE; }
    }
    private final SqlDatabase db;
    private final Validator validator;
    private boolean failNext;
    public RecordRepository(SqlDatabase db, Validator validator) {
        this.db=db; this.validator=validator; Schema.create(db);
        if (!"1".equals(setting("schema"))) throw new IllegalStateException("UNSUPPORTED_SCHEMA");
    }
    public synchronized String setting(String name) { List<Object[]> rows=db.query("SELECT value FROM config WHERE name=?",name); return rows.isEmpty()?null:(String)rows.get(0)[0]; }
    public synchronized void setting(String name, String value) { db.execute("INSERT OR REPLACE INTO config(name,value) VALUES(?,?)",name,value); }
    public synchronized SourceStream localSource(String label, String fingerprint) {
        db.begin();
        try {
            String generation=setting("generation");
            if (generation==null) { generation=UUID.randomUUID().toString(); setting("generation",generation); setting("local_label",label); setting("local_fingerprint",fingerprint); }
            if (!label.equals(setting("local_label")) || !fingerprint.equals(setting("local_fingerprint"))) throw new IllegalStateException("LOCAL_IDENTITY_CHANGED");
            SourceStream stream=new SourceStream(label,fingerprint,generation); ensureStream(stream); db.commit(); return stream;
        } catch(RuntimeException failure) { db.rollback(); throw failure; }
    }
    private void ensureStream(SourceStream stream) { db.execute("INSERT OR IGNORE INTO streams(stream_key,label,fingerprint,generation,counter) VALUES(?,?,?,?,0)",stream.key(),stream.label,stream.fingerprint,stream.generation); }
    public synchronized long counter(SourceStream stream) { List<Object[]> rows=db.query("SELECT counter FROM streams WHERE stream_key=?",stream.key()); return rows.isEmpty()?0:((Number)rows.get(0)[0]).longValue(); }
    public synchronized Result generate(SourceStream stream, Factory factory) { return transact(stream,factory,null); }
    public synchronized Result insert(Envelope record) { return transact(null,null,record); }
    private Result transact(SourceStream local, Factory factory, Envelope incoming) {
        String id=null;
        try {
            db.begin();
            Envelope record=incoming;
            if(local!=null) {
                if (!local.key().equals(new SourceStream(setting("local_label"),setting("local_fingerprint"),setting("generation")).key())) throw new IllegalArgumentException("NOT_LOCAL_SOURCE");
                long current=counter(local); if(current==Long.MAX_VALUE) throw new IllegalArgumentException("SEQUENCE_EXHAUSTED");
                record=factory.create(local,current+1);
                if (!record.source.key().equals(local.key()) || record.sequence!=current+1) throw new IllegalArgumentException("FACTORY_IDENTITY_MISMATCH");
            }
            id=record.id(); validator.validate(record);
            int maximum=integerSetting("max_record_bytes",8192);
            if(record.encodedSize()>maximum) { db.rollback(); return new Result(Outcome.INVALID,id); }
            Envelope existing=find(id);
            if(existing!=null) {
                if(existing.contentHash().equals(record.contentHash())) { advanceOwnCounter(record); db.commit(); return new Result(Outcome.DUPLICATE,id); }
                db.execute("INSERT OR REPLACE INTO conflicts(id,retained_hash,incoming_hash) VALUES(?,?,?)",id,existing.contentHash(),record.contentHash());
                if (failNext) { failNext=false; throw new IllegalStateException("INJECTED_STORAGE_FAILURE"); }
                db.commit(); return new Result(Outcome.CONFLICT,id);
            }
            ensureStream(record.source);
            db.execute("INSERT INTO records(id,stream_key,sequence,kind,profile,recipient,payload,public_key,signature,content_hash,encoded_size) VALUES(?,?,?,?,?,?,?,?,?,?,?)",id,record.source.key(),record.sequence,record.kind.name(),record.profile,record.recipientId,record.payload(),record.publicKey(),record.signature(),record.contentHash(),record.encodedSize());
            if(local!=null) db.execute("UPDATE streams SET counter=? WHERE stream_key=?",record.sequence,local.key());
            else advanceOwnCounter(record);
            pruneHistory(record.source.key());
            if (!pruneGlobal()) { db.rollback(); return new Result(Outcome.CAPACITY,id); }
            if (failNext) { failNext=false; throw new IllegalStateException("INJECTED_STORAGE_FAILURE"); }
            boolean retained=find(id)!=null;
            if(local!=null && !retained) { db.rollback(); return new Result(Outcome.CAPACITY,id); }
            db.commit(); return new Result(retained?Outcome.STORED:Outcome.NOT_RETAINED,id);
        } catch(IllegalArgumentException failure) { db.rollback(); return new Result(Outcome.INVALID,id); }
        catch(RuntimeException failure) { db.rollback(); return new Result(Outcome.STORAGE_FAILURE,id); }
    }
    private void advanceOwnCounter(Envelope record) {
        if(record.source.label.equals(setting("local_label")) && record.source.fingerprint.equals(setting("local_fingerprint")) && record.source.generation.equals(setting("generation"))) {
            db.execute("UPDATE streams SET counter=CASE WHEN counter<? THEN ? ELSE counter END WHERE stream_key=?",record.sequence,record.sequence,record.source.key());
        }
    }
    private void pruneHistory(String key) {
        List<Object[]> rows=db.query("SELECT id FROM records WHERE stream_key=? AND kind='ROUTINE' ORDER BY sequence DESC LIMIT -1 OFFSET 10",key);
        for(Object[] row:rows) db.execute("DELETE FROM records WHERE id=?",row[0]);
    }
    /** Integration E3 (G3 decided 2026-10-24): 512 records / 4 MiB, matching sync MAX_RECORDS and the rescuer snapshot limit.
     * Was 15 / 128 KiB, which the evaluation showed drops other survivors' data in groups larger than ~15 phones. */
    public static final int DEFAULT_RECORD_CAP=512,DEFAULT_BYTE_CAP=DEFAULT_RECORD_CAP*8192;
    private boolean pruneGlobal() {
        int cap=integerSetting("record_cap",DEFAULT_RECORD_CAP), bytes=integerSetting("byte_cap",DEFAULT_BYTE_CAP);
        while(count()>cap || byteCount()>bytes) {
            List<Object[]> candidates=db.query("SELECT r.id FROM records r WHERE r.kind='ROUTINE' AND EXISTS (SELECT 1 FROM records newer WHERE newer.stream_key=r.stream_key AND newer.kind='ROUTINE' AND newer.sequence>r.sequence) ORDER BY (SELECT COUNT(*) FROM records newer WHERE newer.stream_key=r.stream_key AND newer.kind='ROUTINE' AND newer.sequence>r.sequence) DESC,r.stream_key ASC,r.sequence ASC LIMIT 1");
            if(candidates.isEmpty()) return false;
            db.execute("DELETE FROM records WHERE id=?",candidates.get(0)[0]);
        }
        return true;
    }
    public synchronized boolean setLimits(int records, int bytes, int maxRecordBytes) {
        if(records<1 || records>100000 || bytes<1024 || maxRecordBytes<512 || maxRecordBytes>65536 || bytes<maxRecordBytes) throw new IllegalArgumentException("INVALID_LIMITS");
        db.begin();
        try { setting("record_cap",Integer.toString(records)); setting("byte_cap",Integer.toString(bytes)); setting("max_record_bytes",Integer.toString(maxRecordBytes)); if(!pruneGlobal()) { db.rollback(); return false; } db.commit(); return true; }
        catch(RuntimeException failure) { db.rollback(); throw failure; }
    }
    private int integerSetting(String name,int fallback) { String value=setting(name); return value==null?fallback:Integer.parseInt(value); }
    public synchronized int count() { return ((Number)db.query("SELECT COUNT(*) FROM records").get(0)[0]).intValue(); }
    public synchronized long byteCount() { Object value=db.query("SELECT COALESCE(SUM(encoded_size),0) FROM records").get(0)[0]; return ((Number)value).longValue(); }
    public synchronized int conflictCount() { return ((Number)db.query("SELECT COUNT(*) FROM conflicts").get(0)[0]).intValue(); }
    public synchronized Envelope find(String id) {
        List<Object[]> rows=db.query("SELECT s.label,s.fingerprint,s.generation,r.sequence,r.kind,r.profile,r.recipient,r.payload,r.public_key,r.signature FROM records r JOIN streams s ON r.stream_key=s.stream_key WHERE r.id=?",id);
        if(rows.isEmpty()) return null; Object[] r=rows.get(0);
        return new Envelope(new SourceStream((String)r[0],(String)r[1],(String)r[2]),((Number)r[3]).longValue(),Envelope.Kind.valueOf((String)r[4]),(String)r[5],(String)r[6],(byte[])r[7],(byte[])r[8],(byte[])r[9]);
    }
    /** One joined query (was one query per record): every sync session snapshot calls this on the store owner. */
    public synchronized List<Envelope> records() {
        List<Envelope> records=new ArrayList<>();
        for(Object[] r:db.query("SELECT s.label,s.fingerprint,s.generation,r.sequence,r.kind,r.profile,r.recipient,r.payload,r.public_key,r.signature FROM records r JOIN streams s ON r.stream_key=s.stream_key ORDER BY r.stream_key,r.sequence"))
            records.add(new Envelope(new SourceStream((String)r[0],(String)r[1],(String)r[2]),((Number)r[3]).longValue(),Envelope.Kind.valueOf((String)r[4]),(String)r[5],(String)r[6],(byte[])r[7],(byte[])r[8],(byte[])r[9]));
        return Collections.unmodifiableList(records);
    }
    public synchronized List<String> inventory() { List<String> result=new ArrayList<>(); for(Envelope record:records()) result.add(record.id()+":"+record.contentHash()); return Collections.unmodifiableList(result); }
    public synchronized String diagnostics() {
        StringBuilder text=new StringBuilder("TEST_ONLY repository: count="+count()+" encodedBytes="+byteCount()+" cap="+integerSetting("record_cap",DEFAULT_RECORD_CAP)+" byteCap="+integerSetting("byte_cap",DEFAULT_BYTE_CAP)+" conflicts="+conflictCount()+" pendingDelivery="+pendingDeliveryCount()+" receipts="+receiptCount()+"\n");
        for(Envelope r:records()) text.append(r.source.label).append('/').append(r.source.generation).append(" seq=").append(r.sequence).append(' ').append(r.kind).append(' ').append(r.profile).append(" id=").append(r.id()).append(" hash=").append(r.contentHash()).append('\n');
        return text.toString();
    }
    public static final int RECEIPT_LIMIT=4096;
    /** Pending external delivery: protected first, then each stream's newest routine, then fewer attempts. */
    public synchronized List<Envelope> pendingDelivery(int limit) {
        List<Envelope> result=new ArrayList<>();
        for(Object[] row:db.query("SELECT r.id FROM records r LEFT JOIN receipts c ON c.id=r.id AND c.content_hash=r.content_hash WHERE c.id IS NULL ORDER BY CASE r.kind WHEN 'IMPORTANT' THEN 0 ELSE 1 END, (SELECT COUNT(*) FROM records n WHERE n.stream_key=r.stream_key AND n.kind='ROUTINE' AND n.sequence>r.sequence), COALESCE((SELECT attempts FROM delivery_attempts a WHERE a.id=r.id),0), r.id LIMIT ?",limit)) result.add(find((String)row[0]));
        return result;
    }
    public synchronized int pendingDeliveryCount() { return ((Number)db.query("SELECT COUNT(*) FROM records r LEFT JOIN receipts c ON c.id=r.id AND c.content_hash=r.content_hash WHERE c.id IS NULL").get(0)[0]).intValue(); }
    /** Caller validates the receipt signature first. Idempotent; returns true only for a new receipt. Bounded, oldest
     * receipts for records no longer retained are discarded first. A receipt never deletes or closes a record. */
    public synchronized boolean storeReceipt(String id,String contentHash,byte[] receipt) {
        db.begin();
        try {
            boolean fresh=db.query("SELECT 1 FROM receipts WHERE id=? AND content_hash=?",id,contentHash).isEmpty();
            if(fresh) { db.execute("INSERT OR REPLACE INTO receipts(id,content_hash,receipt) VALUES(?,?,?)",id,contentHash,receipt); db.execute("DELETE FROM delivery_attempts WHERE id=?",id); }
            int excess=receiptCount()-RECEIPT_LIMIT;
            if(excess>0) for(Object[] row:db.query("SELECT c.id FROM receipts c LEFT JOIN records r ON r.id=c.id ORDER BY CASE WHEN r.id IS NULL THEN 0 ELSE 1 END, c.rowid LIMIT ?",excess)) db.execute("DELETE FROM receipts WHERE id=?",row[0]);
            db.commit(); return fresh;
        } catch(RuntimeException failure) { db.rollback(); throw failure; }
    }
    public synchronized boolean hasReceipt(String id,String contentHash) { return !db.query("SELECT 1 FROM receipts WHERE id=? AND content_hash=?",id,contentHash).isEmpty(); }
    /** Portable to Android API 23 SQLite 3.8 (no UPSERT clause). */
    public synchronized void deliveryAttempt(String id,String outcome) {
        String token=Bytes.token(outcome); db.begin();
        try { db.execute("INSERT OR IGNORE INTO delivery_attempts(id,attempts,last_outcome) VALUES(?,0,?)",id,token); db.execute("UPDATE delivery_attempts SET attempts=attempts+1,last_outcome=? WHERE id=?",token,id); db.commit(); }
        catch(RuntimeException failure) { db.rollback(); throw failure; }
    }
    public synchronized int deliveryAttempts(String id) { List<Object[]> rows=db.query("SELECT attempts FROM delivery_attempts WHERE id=?",id); return rows.isEmpty()?0:((Number)rows.get(0)[0]).intValue(); }
    public synchronized int receiptCount() { return ((Number)db.query("SELECT COUNT(*) FROM receipts").get(0)[0]).intValue(); }
    /** Rotating propagation window over stored receipts (rowid order). */
    public synchronized List<byte[]> receipts(int offset,int limit) { List<byte[]> result=new ArrayList<>(); for(Object[] row:db.query("SELECT receipt FROM receipts ORDER BY rowid LIMIT ? OFFSET ?",limit,offset)) result.add((byte[])row[0]); return result; }
    public synchronized void failNextTransactionForDebug() { failNext=true; }
    @Override public synchronized void close() { db.close(); }
}
