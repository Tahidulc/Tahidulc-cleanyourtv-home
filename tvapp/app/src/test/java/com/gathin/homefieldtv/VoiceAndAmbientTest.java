package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.engine.Spoken;
import com.gathin.homefieldtv.prefs.AmbientPrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.List;

/**
 * Voice search through the app's own lists (VoiceScreen.find over an invented playlist: MadeUpChannels), the
 * single-match tune and Back staying with the results, the search key opening it; and ambient mode's wait, its screen
 * taken away by any key (the key used for nothing else), and never while a channel plays full screen.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class VoiceAndAmbientTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("ambient", Context.MODE_PRIVATE).edit().clear().commit();
        ch = MadeUpChannels.load(app);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        MadeUpChannels.unload(app);
        app.getSharedPreferences("ambient", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
        Motion.force(false);
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** The idle clock set back as if nothing was pressed for these minutes, then the posted check run now. */
    private static void idleFor(TvActivity a, int minutes) {
        a.ambient().clock().touch(SystemClock.elapsedRealtime() - minutes * 60_000L);
        a.ambient().lookNow();
        // Only what is due now: with the ambient screen up, each frame draws a whole landscape.
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle(50);
    }

    private Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> find(String said) {
        return VoiceScreen.find(app, Library.get(app), Catalog.get(app), said, System.currentTimeMillis());
    }

    @Test(timeout = 60000) public void spokenNumbersFindTheChannelAndTuneToIt() {
        Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> g = find("north sports one");
        assertFalse(g.channels.isEmpty());
        assertEquals("North Sports 1", g.channels.get(0).name);
        assertSame(g.channels.get(0), g.tune);
        // Part of several channels' names: all of them, none tuned to.
        g = find("Watch North Sports");
        assertEquals(3, g.channels.size());
        assertNull(g.tune);
    }

    @Test(timeout = 60000) public void programmesOnNowAreLiveNow() {
        Spoken.Groups<Channel, SearchScreen.Airing, Catalog.Title> g = find("harbour lights");
        assertFalse(g.live.isEmpty());
        for (SearchScreen.Airing a : g.live) {
            assertEquals("Harbour Lights", a.schedule.title[a.at]);
            long now = System.currentTimeMillis();
            assertTrue(a.schedule.start[a.at] <= now && a.schedule.stop[a.at] > now);
        }
        // "Harbour" finds the channel too, but says no one channel's name alone.
        g = find("harbour");
        assertEquals("Harbour TV", g.channels.get(0).name);
        assertNull(g.tune);
    }

    @Test(timeout = 60000) public void theSearchKeyOpensVoiceAndASingleMatchTunesUnlessBack() {
        TvActivity a = tv.get();
        press(a, KeyEvent.KEYCODE_SEARCH);
        assertTrue(a.top() instanceof VoiceScreen);
        VoiceScreen v = (VoiceScreen) a.top();
        v.said("Kestrel Two", true);
        assertNotNull(v.tuning());
        // Back: stay here with the results.
        press(a, KeyEvent.KEYCODE_BACK);
        assertNull(v.tuning());
        assertSame(v, a.top());
        idle(VoiceScreen.TUNE_MS + 200);
        assertSame(v, a.top());
        // Said again and left: the channel full screen.
        v.said("kestrel two", true);
        idle(VoiceScreen.TUNE_MS + 200);
        assertTrue(a.top() instanceof LiveScreen);
        assertEquals("Kestrel Two", a.live.channel().name);
    }

    @Test(timeout = 60000) public void badgesHaveTheirNamesLetters() {
        assertEquals("S1", VoiceScreen.initials("Sports One HD"));
        assertEquals("F", VoiceScreen.initials("Field TV"));
        assertEquals("N", VoiceScreen.initials("Northline"));
    }

    @Test(timeout = 60000) public void ambientIsOffAsItComes() {
        TvActivity a = tv.get();
        idleFor(a, 40);
        assertFalse(a.ambient().showing());
    }

    @Test(timeout = 60000) public void ambientComesAfterTheWaitAndAnyKeyTakesItAway() {
        // Lite: no pan or fade, since Robolectric's frames move the clock and would play the 40 s pan out frame by frame.
        Motion.force(true);
        TvActivity a = tv.get();
        a.live.stop();
        AmbientPrefs.setMinutes(app, 5);
        a.ambient().settingsChanged();
        idle(100);
        idleFor(a, 4);
        assertFalse(a.ambient().showing());
        idleFor(a, 6);
        assertTrue(a.ambient().showing());
        Screen top = a.top();
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        assertFalse(a.ambient().showing());
        // Its key-up is swallowed too, so nothing under it is pressed.
        assertTrue(a.ambient().key(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)));
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(a.ambient().showing());
        // The key did nothing else: the same screen on top.
        assertSame(top, a.top());
        // A key starts the wait again.
        a.ambient().lookNow();
        assertFalse(a.ambient().showing());
    }

    @Test(timeout = 60000) public void neverWhileAChannelPlaysFullScreen() {
        TvActivity a = tv.get();
        AmbientPrefs.setMinutes(app, 5);
        a.ambient().settingsChanged();
        a.watch(ch.get(0));
        idle(400);
        assertTrue(a.top() instanceof LiveScreen);
        assertTrue(a.ambient().playing());
        idleFor(a, 20);
        assertFalse(a.ambient().showing());
    }
}
