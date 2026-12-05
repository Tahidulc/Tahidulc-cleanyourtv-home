package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Looper;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MemoryTier;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowActivityManager;

import java.time.Duration;

/**
 * Light on the family's TCL ("We need everything to be faster on the TCL"): the app started as on a TV like it (an app
 * memory limit of 192 MB, Android's low-RAM word) turns Light on by itself, with the player's Small buffer; the Streamer
 * (384 MB) stays Full; frames measured over 33 ms turn Automatic Light too; and Settings › Appearance › Performance forces
 * Light or Full whatever Automatic would be, and is kept.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LightTierTest {
    private ActivityController<TvActivity> tv;

    @After public void after() {
        Exec.inline = true;
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        MemoryTier.forget();
        Motion.force(false);
    }

    private static ShadowActivityManager am(Context app) {
        return shadowOf((ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE));
    }

    /** The app started as on a TV with this memory limit (MB) and Android's low-RAM word. */
    private TvActivity startAs(int memoryClassMb, boolean lowRam) {
        Context app = RuntimeEnvironment.getApplication();
        am(app).setMemoryClass(memoryClassMb);
        am(app).setIsLowRamDevice(lowRam);
        MemoryTier.forget();
        Exec.inline = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        return tv.get();
    }

    @Test public void theTclTurnsLightOnByItself() {
        Context app = RuntimeEnvironment.getApplication();
        startAs(192, true);
        assertTrue("small-memory TV", MemoryTier.small(app));
        assertTrue("Light on by itself", Motion.light());
        assertTrue("Light includes Lite", Motion.lite());
        assertEquals(Motion.AUTO, Motion.choice());
        assertEquals("Light: a low-memory TV", Motion.words());
        assertEquals("Automatic (Light)", MoreSettings.motionWords());
        assertEquals("auto-light", Motion.logWord());
        // The player's buffer: Small as it comes (the family's own choice kept over it).
        assertEquals(PlayerPrefs.SMALL, PlayerPrefs.buffer(app, true));
        assertEquals(PlayerPrefs.SMALL, PlayerPrefs.buffer(app, false));
        PlayerPrefs.setBuffer(app, true, PlayerPrefs.LARGE);
        assertEquals(PlayerPrefs.LARGE, PlayerPrefs.buffer(app, true));
        // At most a sixth of the 192 MB heap whatever is chosen (the buffer lives in it).
        assertTrue(PlayerPrefs.bufferBytes(true, PlayerPrefs.SMALL, 192L << 20) <= (192L << 20) / 6);
    }

    @Test public void aMemoryLimitOf192AloneIsEnoughAndTheStreamerStaysFull() {
        Context app = RuntimeEnvironment.getApplication();
        startAs(192, false);
        assertTrue(Motion.light());
        assertEquals("Light: a 192 MB memory limit", Motion.words());
        tv.pause().stop().destroy();
        tv = null;
        // The Streamer: 384 MB, plenty of memory: Full, the buffer Normal.
        startAs(384, false);
        assertFalse(MemoryTier.small(app));
        assertFalse(Motion.light());
        assertEquals(PlayerPrefs.NORMAL, PlayerPrefs.buffer(app, true));
        // The JVM's stand-in's 16 MB is no real TV's: not taken as small.
        assertFalse(MemoryTier.small(16, false));
        assertTrue(MemoryTier.small(128, false));
        assertTrue(MemoryTier.small(512, true));
    }

    @Test public void framesMeasuredOver33msTurnAutomaticLight() {
        Context app = RuntimeEnvironment.getApplication();
        Motion.pretend("PowerVR Rogue GE9215", 4L << 30, false);
        assertFalse(Motion.light());
        assertTrue(Motion.measured(app, 40f));
        assertTrue("over 33 ms: Light", Motion.light());
        assertTrue(Motion.lite());
        assertEquals("Light (frames measured over 33 ms)", Motion.autoWords());
    }

    @Test public void theSettingForcesLightOrFull() {
        Context app = RuntimeEnvironment.getApplication();
        // On the TCL, Full chosen: Full (no Light, no Lite), kept for the next start.
        startAs(192, true);
        assertTrue(Motion.light());
        Motion.set(app, Motion.FULL);
        assertFalse(Motion.light());
        assertFalse(Motion.lite());
        assertEquals("Full", MoreSettings.motionWords());
        Motion.load(app);
        assertEquals(Motion.FULL, Motion.choice());
        assertFalse("Full kept over Automatic's Light", Motion.light());
        // Automatic again: Light again.
        Motion.set(app, Motion.AUTO);
        assertTrue(Motion.light());
        tv.pause().stop().destroy();
        tv = null;

        // On the Streamer, Light chosen: Light.
        startAs(384, false);
        assertFalse(Motion.light());
        Motion.set(app, Motion.LIGHT);
        assertTrue(Motion.light());
        assertEquals("Light", MoreSettings.motionWords());
        assertEquals("light", Motion.logWord());
        Motion.load(app);
        assertTrue("kept", Motion.light());
        Motion.set(app, Motion.AUTO);
        assertFalse(Motion.light());

        // The setting's picker: Performance, its three choices, Automatic's verdict for this TV in its words.
        TvActivity a = tv.get();
        a.openSettings();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        SettingsScreen.Picker p = new MoreSettings(a, (SettingsScreen) a.top()).picker("motion");
        assertEquals("Performance", p.title);
        assertEquals("Automatic", p.names[Motion.AUTO]);
        assertEquals("Full", p.names[Motion.FULL]);
        assertEquals("Light", p.names[Motion.LIGHT]);
        assertEquals(Motion.AUTO, p.chosen);
        assertTrue(p.note, p.note.contains("Automatic is Full"));
    }
}
