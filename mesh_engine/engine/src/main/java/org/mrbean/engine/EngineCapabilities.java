package org.mrbean.engine;

/** Hardware declarations are availability hints, not proof that a transport works. */
public final class EngineCapabilities {
    public final boolean bleHardwareDeclared;
    public final boolean wifiDirectHardwareDeclared;
    public final int androidApi;
    public EngineCapabilities(boolean bleHardwareDeclared, boolean wifiDirectHardwareDeclared, int androidApi) {
        this.bleHardwareDeclared = bleHardwareDeclared;
        this.wifiDirectHardwareDeclared = wifiDirectHardwareDeclared;
        this.androidApi = androidApi;
    }
}
