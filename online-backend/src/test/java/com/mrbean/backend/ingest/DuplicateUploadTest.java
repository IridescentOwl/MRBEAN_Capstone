package com.mrbean.backend.ingest;

import com.mrbean.backend.EngineFixtures;
import com.mrbean.backend.IntegrationTestBase;
import com.mrbean.backend.ingest.entity.StoredEnvelope;
import com.mrbean.backend.ingest.repository.StoredEnvelopeRepository;
import com.mrbean.backend.ingest.service.ProjectionService;
import com.mrbean.backend.survivor.entity.SurvivorState;
import com.mrbean.backend.survivor.repository.ObservationRepository;
import com.mrbean.backend.survivor.repository.SosRecordRepository;
import com.mrbean.backend.survivor.repository.SurvivorStateRepository;
import org.junit.jupiter.api.Test;
import org.mrbean.engine.delivery.DeliveryAdapter;
import org.mrbean.engine.records.Envelope;
import org.mrbean.engine.security.Crypto;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The mesh copies every record to many phones, so the server routinely gets the same record from several uploaders,
 * sometimes at the same moment. Each record must be stored and counted once, and every uploader must get the same
 * receipt (so all relays can stop carrying it).
 */
class DuplicateUploadTest extends IntegrationTestBase {

    @Autowired
    private StoredEnvelopeRepository envelopes;

    @Autowired
    private ObservationRepository observations;

    @Autowired
    private SosRecordRepository sosRecords;

    @Autowired
    private SurvivorStateRepository survivors;

    @Autowired
    private ProjectionService projection;

    private EngineFixtures.Stream survivor() throws Exception {
        return new EngineFixtures.Stream(Crypto.rsa(), Crypto.rsa(), RECIPIENT.getPublic());
    }

    private List<Envelope> records(EngineFixtures.Stream phone, int routines) throws Exception {
        long now = System.currentTimeMillis();
        List<Envelope> batch = new ArrayList<>();
        for (int i = 1; i <= routines; i++) {
            batch.add(phone.routine(i, EngineFixtures.observation(now + i * 60000L, 90 - i, 13.08 + i * 0.001, 80.27)));
        }
        batch.add(phone.sos(routines + 1, EngineFixtures.observation(now + 600000L, 70, 13.09, 80.28)));
        return batch;
    }

    private static List<Envelope> reversed(List<Envelope> batch) {
        List<Envelope> copy = new ArrayList<>(batch);
        Collections.reverse(copy);
        return copy;
    }

    private void assertCountedOnce(EngineFixtures.Stream phone, List<Envelope> batch, int expectedUploads) {
        String source = Crypto.fingerprint(phone.signer.getPublic());
        assertThat(envelopes.count()).isEqualTo(batch.size());
        for (Envelope record : batch) {
            StoredEnvelope stored = envelopes.findById(record.id()).orElseThrow();
            assertThat(stored.getUploadCount()).as("uploadCount of %s", record.id()).isEqualTo(expectedUploads);
            assertThat(stored.getConflicts()).isZero();
            assertThat(stored.getProjection()).isEqualTo(StoredEnvelope.Projection.PROJECTED);
        }
        // One observation per record (the SOS carries one embedded observation), one SOS event.
        assertThat(observations.countBySourceFingerprint(source)).isEqualTo(batch.size());
        assertThat(sosRecords.findBySourceFingerprint(source)).hasSize(1);
        SurvivorState state = survivors.findById(source).orElseThrow();
        assertThat(state.getObservationCount()).isEqualTo(batch.size());
        assertThat(state.getSosTotal()).isEqualTo(1);
        assertThat(state.getLastSequence()).isEqualTo(batch.size());
        assertThat(survivors.count()).isEqualTo(1);
    }

    @Test
    void sameRecordsRelayedByThreePhonesAreStoredAndCountedOnceWithOneReceipt() throws Exception {
        EngineFixtures.Stream phone = survivor();
        List<Envelope> batch = records(phone, 5);
        // The survivor itself, then two relays that picked the same records up over the mesh (any order, any subset).
        List<DeliveryAdapter.Item> own = EngineFixtures.upload(port, INGEST.getPublic(), batch);
        List<DeliveryAdapter.Item> relayA = EngineFixtures.upload(port, INGEST.getPublic(), reversed(batch));
        List<DeliveryAdapter.Item> relayB = EngineFixtures.upload(port, INGEST.getPublic(), batch);
        for (int i = 0; i < batch.size(); i++) {
            byte[] receipt = own.get(i).receipt.encode();
            assertThat(own.get(i).receipt.verify(INGEST.getPublic())).isTrue();
            assertThat(relayA.get(batch.size() - 1 - i).receipt.encode()).isEqualTo(receipt);
            assertThat(relayB.get(i).receipt.encode()).isEqualTo(receipt);
        }
        assertCountedOnce(phone, batch, 3);
    }

    @Test
    void manyPhonesUploadingTheSameRecordsAtTheSameMomentStillCountOnce() throws Exception {
        EngineFixtures.Stream phone = survivor();
        List<Envelope> batch = records(phone, 7);
        int uploaders = 12;
        ExecutorService pool = Executors.newFixedThreadPool(uploaders);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<List<DeliveryAdapter.Item>>> results = new ArrayList<>();
            for (int u = 0; u < uploaders; u++) {
                Callable<List<DeliveryAdapter.Item>> upload = () -> {
                    start.await();
                    return EngineFixtures.upload(port, INGEST.getPublic(), batch);
                };
                results.add(pool.submit(upload));
            }
            start.countDown();
            List<List<DeliveryAdapter.Item>> answers = new ArrayList<>();
            for (Future<List<DeliveryAdapter.Item>> result : results) {
                answers.add(result.get());
            }
            for (int i = 0; i < batch.size(); i++) {
                byte[] receipt = answers.get(0).get(i).receipt.encode();
                for (List<DeliveryAdapter.Item> answer : answers) {
                    assertThat(answer.get(i).receipt.encode()).isEqualTo(receipt);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertCountedOnce(phone, batch, uploaders);
    }

    @Test
    void reprojectingAfterACrashDoesNotCountRecordsTwice() throws Exception {
        EngineFixtures.Stream phone = survivor();
        List<Envelope> batch = records(phone, 4);
        EngineFixtures.upload(port, INGEST.getPublic(), batch);
        // A crash after the survivor data was written but before the envelope was marked PROJECTED.
        for (Envelope record : batch) {
            StoredEnvelope stored = envelopes.findById(record.id()).orElseThrow();
            stored.setProjection(StoredEnvelope.Projection.FAILED);
            envelopes.save(stored);
        }
        projection.reprojectUnfinished();
        assertCountedOnce(phone, batch, 1);
    }

    @Test
    void sameSosRelayedByManyPhonesIsOneSosWithItsDeliveryCount() throws Exception {
        EngineFixtures.Stream phone = survivor();
        Envelope sos = phone.sos(1, EngineFixtures.observation(1000, 50, 13.0, 80.0));
        // The survivor's phone and three relays each deliver the same SOS, at different times.
        for (int uploader = 0; uploader < 4; uploader++) {
            EngineFixtures.upload(port, INGEST.getPublic(), List.of(sos));
        }
        SurvivorState state = survivors.findById(Crypto.fingerprint(phone.signer.getPublic())).orElseThrow();
        assertThat(state.getSosTotal()).isEqualTo(1);
        assertThat(sosRecords.count()).isEqualTo(1);
        assertThat(envelopes.findById(sos.id()).orElseThrow().getUploadCount()).isEqualTo(4);
    }
}
