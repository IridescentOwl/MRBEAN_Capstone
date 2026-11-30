package org.mrbean.engine;

import org.junit.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public final class MeshEngineTest {
    private MeshEngine create() {
        return new MeshEngine(new EngineConfig(1, EngineConfig.Profile.DEBUG, 60, 10), new EngineCapabilities(false, false, 35));
    }
    @Test public void orderedLifecycleAndIdempotence() throws Exception {
        try (MeshEngine engine = create()) {
            assertEquals(MeshEngine.State.STOPPED, engine.status().state);
            CountDownLatch completed = new CountDownLatch(4);
            StringBuilder events = new StringBuilder();
            MeshEngine.Completion callback = (id, status, error) -> {
                synchronized (events) { events.append(id).append(':').append(status.state).append(':').append(error).append(';'); }
                completed.countDown();
            };
            engine.start("1", callback); engine.start("2", callback); engine.stop("3", callback); engine.stop("4", callback);
            assertTrue(completed.await(5, TimeUnit.SECONDS));
            assertEquals("1:RUNNING:null;2:RUNNING:null;3:STOPPED:null;4:STOPPED:null;", events.toString());
            assertEquals(MeshEngine.State.STOPPED, engine.status().state);
        }
    }
    @Test public void closedEngineRejectsRestart() throws Exception {
        MeshEngine engine = create(); engine.close(); engine.close();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> error = new AtomicReference<>();
        engine.start("closed", (id, status, result) -> { error.set(result); done.countDown(); });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals("ENGINE_CLOSED", error.get());
        assertEquals(MeshEngine.State.CLOSED, engine.status().state);
    }
    @Test public void recreatedEngineStartsStopped() throws Exception {
        MeshEngine previous = create(); CountDownLatch done = new CountDownLatch(1);
        previous.start("start", (id, status, error) -> done.countDown());
        assertTrue(done.await(5, TimeUnit.SECONDS)); previous.close();
        try (MeshEngine reopened = create()) { assertEquals(MeshEngine.State.STOPPED, reopened.status().state); }
    }
    @Test public void configurationRejectsUnsupportedSettings() {
        assertThrows(IllegalArgumentException.class, () -> new EngineConfig(2, EngineConfig.Profile.DEBUG, 60, 10));
        assertThrows(IllegalArgumentException.class, () -> new EngineConfig(1, EngineConfig.Profile.NORMAL, 5, 10));
        assertThrows(IllegalArgumentException.class, () -> new EngineConfig(1, EngineConfig.Profile.DEBUG, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> new EngineConfig(1, EngineConfig.Profile.DEBUG, 60, 9));
    }
    @Test public void configurationAndCapabilitiesSurviveTransitions() throws Exception {
        try (MeshEngine engine = create()) {
            CountDownLatch done = new CountDownLatch(1);
            engine.start("profile", (id, status, error) -> done.countDown());
            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertEquals(EngineConfig.Profile.DEBUG, engine.status().config.profile);
            assertFalse(engine.status().capabilities.bleHardwareDeclared);
        }
    }
    @Test public void missingCorrelationIdRejected() {
        try (MeshEngine engine = create()) { assertThrows(IllegalArgumentException.class, () -> engine.start("", (id, status, error) -> {})); }
    }
}
