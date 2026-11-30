package org.mrbean.harness;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import android.app.Instrumentation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.mrbean.engine.EngineConfig;
import org.mrbean.engine.MeshEngine;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** On-device integration check; separate from the user's manual checkpoint. */
@RunWith(AndroidJUnit4.class)
public final class HarnessLifecycleTest {
    @Rule public ActivityScenarioRule<MainActivity> activityRule = new ActivityScenarioRule<>(MainActivity.class);
    private Instrumentation getInstrumentation() { return InstrumentationRegistry.getInstrumentation(); }
    private MainActivity activity() {
        AtomicReference<MainActivity> current = new AtomicReference<>();
        activityRule.getScenario().onActivity(current::set);
        return current.get();
    }
    @Test public void buttonsAndStartupProfiles() throws Exception {
        MainActivity activity = activity();
        HarnessApplication app = (HarnessApplication) activity.getApplication();
        assertEquals(MeshEngine.State.STOPPED, app.engine().status().state);
        assertEquals(EngineConfig.Profile.DEBUG, app.engine().status().config.profile);
        tap(activity, "Start engine"); awaitState(app, MeshEngine.State.RUNNING);
        tap(activity, "Stop engine"); awaitState(app, MeshEngine.State.STOPPED);
        tap(activity, "Use NORMAL profile");
        assertEquals(EngineConfig.Profile.NORMAL, app.engine().status().config.profile);
        tap(activity, "Start engine"); awaitState(app, MeshEngine.State.RUNNING);
        tap(activity, "Stop engine"); awaitState(app, MeshEngine.State.STOPPED);
        tap(activity, "Use DEBUG profile");
        assertEquals(EngineConfig.Profile.DEBUG, app.engine().status().config.profile);
    }
    @Test public void configurationCannotChangeWhileRunning() throws Exception {
        HarnessApplication app = (HarnessApplication) activity().getApplication();
        CountDownLatch done = new CountDownLatch(1);
        app.engine().start("instrumented", (id, status, error) -> done.countDown());
        assertTrue(done.await(5, TimeUnit.SECONDS));
        try { app.configure(EngineConfig.Profile.NORMAL); fail("Running engine configuration accepted"); }
        catch (IllegalStateException expected) { }
        CountDownLatch stopped = new CountDownLatch(1);
        app.engine().stop("cleanup", (id, status, error) -> stopped.countDown());
        assertTrue(stopped.await(5, TimeUnit.SECONDS));
    }
    private void tap(MainActivity activity, String title) throws Exception {
        getInstrumentation().waitForIdleSync();
        getInstrumentation().runOnMainSync(() -> {
            Button button = findButton(activity.getWindow().getDecorView(), title);
            assertNotNull(button); assertTrue(button.isEnabled()); button.performClick();
        });
        getInstrumentation().waitForIdleSync();
    }
    private Button findButton(View view, String title) {
        if (view instanceof Button && title.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findButton(group.getChildAt(i), title); if (found != null) return found;
            }
        }
        return null;
    }
    private void awaitState(HarnessApplication app, MeshEngine.State expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (app.engine().status().state != expected && System.nanoTime() < deadline) Thread.sleep(20);
        getInstrumentation().waitForIdleSync(); assertEquals(expected, app.engine().status().state);
    }
}
