package org.mrbean.engine;

/** Immutable startup configuration. Native sampling uses the 60-second baseline in both profiles. */
public final class EngineConfig {
    public enum Profile { NORMAL, DEBUG }
    public final int schemaVersion;
    public final Profile profile;
    public final int observationSeconds;
    public final int routineHistory;

    public EngineConfig(int schemaVersion, Profile profile, int observationSeconds, int routineHistory) {
        if (schemaVersion != 1 || profile == null || observationSeconds < 1 || routineHistory != 10) {
            throw new IllegalArgumentException("Unsupported or invalid engine configuration");
        }
        if (profile == Profile.NORMAL && observationSeconds != 60) {
            throw new IllegalArgumentException("NORMAL observation interval must be 60 seconds");
        }
        this.schemaVersion = schemaVersion;
        this.profile = profile;
        this.observationSeconds = observationSeconds;
        this.routineHistory = routineHistory;
    }
}
