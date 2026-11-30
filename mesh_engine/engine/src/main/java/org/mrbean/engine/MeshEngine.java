package org.mrbean.engine;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Phase 0 lifecycle owner. Future repositories/transports plug into this library. */
public final class MeshEngine implements AutoCloseable {
    public enum State { STOPPED, RUNNING, CLOSED }
    public interface Completion { void complete(String requestId, Status status, String error); }
    public static final class Status {
        public final State state;
        public final EngineConfig config;
        public final EngineCapabilities capabilities;
        private Status(State state, EngineConfig config, EngineCapabilities capabilities) {
            this.state = state; this.config = config; this.capabilities = capabilities;
        }
    }
    private final EngineConfig config;
    private final EngineCapabilities capabilities;
    private final ExecutorService owner = Executors.newSingleThreadExecutor(r -> new Thread(r, "mrbean-engine"));
    private volatile State state = State.STOPPED;

    public MeshEngine(EngineConfig config, EngineCapabilities capabilities) {
        if (config == null || capabilities == null) throw new IllegalArgumentException("Engine dependencies required");
        this.config = config; this.capabilities = capabilities;
    }
    public Status status() { return new Status(state, config, capabilities); }
    public void start(String requestId, Completion completion) { submit(requestId, completion, State.RUNNING); }
    public void stop(String requestId, Completion completion) { submit(requestId, completion, State.STOPPED); }
    private void submit(String requestId, Completion completion, State target) {
        if (requestId == null || requestId.trim().isEmpty() || completion == null) {
            throw new IllegalArgumentException("Correlation ID and completion callback required");
        }
        try {
            owner.execute(() -> {
                final Status result;
                final String error;
                synchronized (this) {
                    error = state == State.CLOSED ? "ENGINE_CLOSED" : null;
                    if (error == null) state = target;
                    result = status();
                }
                completion.complete(requestId, result, error);
            });
        } catch (RejectedExecutionException rejected) {
            completion.complete(requestId, status(), "ENGINE_CLOSED");
        }
    }
    @Override public synchronized void close() { state = State.CLOSED; owner.shutdown(); }
}
