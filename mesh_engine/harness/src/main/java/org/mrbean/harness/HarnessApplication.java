package org.mrbean.harness;

import android.app.Application;
import org.mrbean.engine.AndroidEngineFactory;
import org.mrbean.engine.EngineConfig;
import org.mrbean.engine.MeshEngine;
import org.mrbean.engine.DebugFoundation;
import org.mrbean.engine.DebugSecurity;

public final class HarnessApplication extends Application implements org.mrbean.engine.NativeEngineService.Provider {
    private MeshEngine engine;
    private DebugFoundation foundation;
    private DebugSecurity security;
    @Override public void onCreate() { super.onCreate(); configure(EngineConfig.Profile.DEBUG); foundation=new DebugFoundation(this); security=new DebugSecurity(this); }
    public DebugFoundation foundation() { return foundation; }
    public DebugSecurity security() { return security; }
    public MeshEngine engine() { return engine; }
    public void configure(EngineConfig.Profile profile) {
        if (org.mrbean.engine.NativeEngineService.running || org.mrbean.engine.NativeEngineService.starting || (engine != null && engine.status().state == MeshEngine.State.RUNNING)) throw new IllegalStateException("Stop before changing profile");
        EngineConfig config = AndroidEngineFactory.loadConfig(this,
            profile == EngineConfig.Profile.DEBUG ? R.xml.engine_debug : R.xml.engine_normal);
        MeshEngine replacement = AndroidEngineFactory.create(this, config);
        if (engine != null) engine.close();
        engine = replacement;
    }
}
