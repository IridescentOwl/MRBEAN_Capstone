package org.mrbean.harness;

import android.os.Bundle;
import android.util.Log;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mrbean.engine.MeshApi;
import java.util.concurrent.*;
import static org.junit.Assert.*;

/** Throw-away Stage 1 check: real foreground service, real sampling and real automatic upload on a phone.
 * phase=online | offline | recover (arguments: url, token). */
@RunWith(AndroidJUnit4.class)
public final class Stage1DeviceTest {
    private MeshApi api;
    private String call(java.util.function.Consumer<MeshApi.Callback> action) throws Exception {
        CountDownLatch done=new CountDownLatch(1); String[] out=new String[2];
        action.accept((json,error)->{ out[0]=json; out[1]=error; done.countDown(); });
        assertTrue(done.await(30,TimeUnit.SECONDS)); assertNull(out[1],out[1]); return out[0];
    }
    private JSONObject status(String label) throws Exception {
        String json=call(api::status); Bundle b=new Bundle(); b.putString("stream","\n"+label+" "+json);
        InstrumentationRegistry.getInstrumentation().sendStatus(0,b); return new JSONObject(json);
    }
    @Test public void run() throws Exception {
        Bundle args=InstrumentationRegistry.getArguments(); String phase=args.getString("phase");
        api=new MeshApi(InstrumentationRegistry.getInstrumentation().getTargetContext());
        try(ActivityScenario<MainActivity> screen=ActivityScenario.launch(MainActivity.class)) {
            status("before-start");
            if("online".equals(phase)) call(c->api.configureServer(args.getString("url"),args.getString("token"),c));
            call(api::start);
            JSONObject s=null; for(int i=0;i<30;i++) { Thread.sleep(1000); s=status("starting"); if(s.getBoolean("running")&&s.getInt("records")>0) break; }
            assertTrue("service running",s.getBoolean("running"));
            if(!"recover".equals(phase)) { call(api::sos); Thread.sleep(8000); s=status("after-sos"); assertTrue("sos stored",s.getInt("ownSos")>0); }
            if("offline".equals(phase)) { Thread.sleep(90000); s=status("offline-after-90s"); assertTrue("records kept pending",s.getInt("pendingUpload")>0); }
            else {
                for(int i=0;i<48;i++) { Thread.sleep(5000); s=status("waiting-upload"); if(s.getInt("pendingUpload")==0&&s.getInt("receipts")>0) break; }
                assertEquals("queue drained",0,s.getInt("pendingUpload")); assertTrue(s.getInt("receipts")>0);
            }
            call(api::stop); Thread.sleep(3000); s=status("stopped"); assertFalse(s.getBoolean("running"));
        }
    }
}
