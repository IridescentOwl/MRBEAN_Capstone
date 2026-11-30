package org.mrbean.engine;

import android.app.Application;

/** Integration E6: the single engine owner per process. An app (e.g. the Flutter app) declares this class, or a subclass,
 * as {@code android:name} of its {@code <application>} so the service and {@link MeshApi} share one encrypted store. */
public class MeshApplication extends Application implements NativeEngineService.Provider {
    private DebugSecurity security;
    @Override public synchronized DebugSecurity security() { if(security==null) security=new DebugSecurity(this); return security; }
}
