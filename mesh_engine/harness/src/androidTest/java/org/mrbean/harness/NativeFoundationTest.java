package org.mrbean.harness;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mrbean.engine.records.*;
import org.mrbean.engine.security.*;
import org.mrbean.engine.storage.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.Assert.*;

/** Compiled device checks. Not a phone PASS until connectedDebugAndroidTest executes. */
@RunWith(AndroidJUnit4.class)
public final class NativeFoundationTest {
    @Test public void sqliteRestartAndFailureKeepCountersAndRetainedRecords() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name="instrument-only-"+UUID.randomUUID()+".sqlite";
        RecordRepository repo=null;
        try {
            repo=open(context,name); SourceStream source=repo.localSource("INSTRUMENT-SYNTHETIC","fixture-key");
            for(int i=0;i<12;i++) assertTrue(repo.generate(source,(s,n)->Envelope.synthetic(s,n,Envelope.Kind.ROUTINE,"SYNTHETIC TEST_ONLY")).durable());
            assertEquals(10,repo.count()); assertEquals(3,repo.records().get(0).sequence); repo.close(); repo=open(context,name);
            assertEquals(12,repo.counter(source)); assertEquals(source.generation,repo.localSource("INSTRUMENT-SYNTHETIC","fixture-key").generation);
            String before=repo.diagnostics(); repo.failNextTransactionForDebug(); assertFalse(repo.generate(source,(s,n)->Envelope.synthetic(s,n,Envelope.Kind.ROUTINE,"failed fixture")).durable()); assertEquals(before,repo.diagnostics());
        } finally { if(repo!=null) repo.close(); context.deleteDatabase(name); }
    }
    private RecordRepository open(Context context,String name) { return new RecordRepository(new AndroidSqlDatabase(context,name),r->{ if(!Envelope.SYNTHETIC.equals(r.profile)) throw new IllegalArgumentException(); }); }
    @Test public void androidKeystoreSignOaepAndGcmInteroperateWithEnvelope() throws Exception {
        String suffix=UUID.randomUUID().toString(),signAlias="mrbean-instrument-sign-"+suffix,originAlias="mrbean-instrument-origin-"+suffix,wrapAlias="mrbean-instrument-wrap-"+suffix;
        AndroidKeys keys=new AndroidKeys(wrapAlias);
        try {
            KeyPair signer=keys.signing(signAlias),origin=keys.origin(originAlias),recipient=Crypto.rsa(); SourceStream source=new SourceStream("INSTRUMENT-LAB",Crypto.fingerprint(signer.getPublic()),"generation");
            byte[] plaintext="TEST_ONLY private synthetic sample".getBytes(StandardCharsets.UTF_8);
            Envelope record=Crypto.seal(source,1,Envelope.Kind.ROUTINE,plaintext,signer,origin.getPublic(),recipient.getPublic()); Crypto.validate(record);
            assertArrayEquals(plaintext,Crypto.open(record,origin.getPrivate(),origin.getPublic())); assertArrayEquals(plaintext,Crypto.open(record,recipient.getPrivate(),recipient.getPublic()));
            byte[] context="TEST_ONLY wrap context".getBytes(StandardCharsets.UTF_8),encrypted=keys.seal(plaintext,context); assertArrayEquals(plaintext,keys.open(encrypted,context));
            encrypted[encrypted.length-1]^=1;
            try { keys.open(encrypted,context); fail("Tampered AES vault accepted"); } catch(GeneralSecurityException expected) { }
        } finally {
            KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null); store.deleteEntry(signAlias); store.deleteEntry(originAlias); store.deleteEntry(wrapAlias);
        }
    }
}
