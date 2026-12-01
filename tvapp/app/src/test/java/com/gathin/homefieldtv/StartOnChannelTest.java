package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.General;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;

/**
 * The family: "the last thing I watched opens up first" (Settings › General › Start on: Last channel, as it comes): a
 * fresh start plays the channel watched last full screen, Back from it Home; Start on Home opens Home; a film or episode
 * watched since opens Home; a deep link (the launcher's channel, a card, a reminder) wins. And "when I go onto the TV
 * guide it shows the channel I was on, with its category": the guide opens on the channel playing (else the one watched
 * last), in its own playlist, its group lit in the groups column, the remote on its row at the time now.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class StartOnChannelTest {
    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        GuideScreen.forgetList();
        if (app != null) {
            General.setStart(app, General.START_DEFAULT);
            Resume.clear(app);
            GuideScreen.keepPlaylist(app, "");
            Library.get(app).clear();
            Sources.clear(app);
        }
    }

    private void start() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        GuidePlaylistsTest.load(app);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    @Test public void theRules() {
        // A deep link wins, and only a fresh start over Home opens the screen Settings say.
        assertTrue(StartUp.atStart(true, false, true));
        assertFalse("a deep link (the launcher's channel, a card, a reminder)", StartUp.atStart(true, true, true));
        assertFalse("not a fresh start", StartUp.atStart(false, false, true));
        assertFalse("over something else", StartUp.atStart(true, false, false));
        // A live channel watched last plays; a film watched since: Home.
        assertTrue(StartUp.liveWasLast(2000L, 1000L));
        assertFalse(StartUp.liveWasLast(1000L, 2000L));
        assertTrue("not known when: it plays", StartUp.liveWasLast(0L, 2000L));
        assertTrue("no film", StartUp.liveWasLast(1000L, 0L));
        assertEquals("as it comes", General.START_LIVE, General.START_DEFAULT);
    }

    @Test public void aFreshStartPlaysTheLastChannelBackGoesHome() {
        start();
        Library lib = Library.get(app);
        lib.watched(lib.byKey("r:2"));
        assertTrue(a.top() instanceof HomeScreen);
        // A fresh start: nothing playing yet (in the test Home's mini TV may have started).
        a.live.forget();
        StartUp.open(a);
        idle();
        assertTrue("full screen: " + a.top(), a.top() instanceof LiveScreen);
        assertEquals("r:2", a.live.channel().key);
        // Back from it: still in the app (the guide, as Back from any channel; Back again: Home).
        for (int i = 0; i < 3 && a.top() instanceof LiveScreen; i++) press(KeyEvent.KEYCODE_BACK);
        assertFalse(a.isFinishing());
        assertTrue("in the app: " + a.top(), a.top() instanceof GuideScreen || a.top() instanceof HomeScreen);
        for (int i = 0; i < 4 && !(a.top() instanceof HomeScreen); i++) press(KeyEvent.KEYCODE_BACK);
        assertTrue("then Home", a.top() instanceof HomeScreen);
        assertFalse(a.isFinishing());
    }

    @Test public void startOnHomeOpensHome() {
        start();
        Library lib = Library.get(app);
        lib.watched(lib.byKey("r:2"));
        General.setStart(app, General.START_HOME);
        // A fresh start: nothing playing yet (in the test Home's mini TV may have started).
        a.live.forget();
        StartUp.open(a);
        idle();
        assertTrue(a.top() instanceof HomeScreen);
    }

    @Test public void aFilmWatchedSinceOpensHome() {
        start();
        Library lib = Library.get(app);
        lib.watched(lib.byKey("r:2"));
        Resume.save(app, new Resume.Point("film:1", "", "A Quiet Coast", "", "", 10 * 60_000L, 100 * 60_000L,
                System.currentTimeMillis() + 60_000L));
        // A fresh start: nothing playing yet (in the test Home's mini TV may have started).
        a.live.forget();
        StartUp.open(a);
        idle();
        assertTrue(a.top() instanceof HomeScreen);
    }

    @Test public void theGuideOpensOnTheChannelPlaying() {
        start();
        Library lib = Library.get(app);
        // The playlist chosen last was Riverside; the channel playing is Hilltop's: Hilltop, its group, its row.
        GuideScreen.keepPlaylist(app, "p0");
        Channel meadow = null;
        for (Channel c : lib.playlist("p1").all) if (c.key.equals("p1:h:1")) meadow = c;
        a.live.play(meadow);
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        GuideScreen g = (GuideScreen) a.top();
        assertEquals("p1", g.playlistShown());
        assertEquals("group:Hilltop Sport", g.list());
        assertEquals("its group lit in the groups column", "group:Hilltop Sport", g.groupsChosen());
        assertEquals("p1:h:1", g.focusedChannel().key);
        long now = System.currentTimeMillis();
        assertTrue("at the time now", g.focusedTimes()[0] <= now && now < g.focusedTimes()[1]);

        // Nothing playing: the channel watched last, in its own playlist and group.
        a.live.stop();
        lib.watched(lib.byKey("r:3"));
        tv.pause().stop().destroy();
        GuideScreen.forgetList();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
        a.live.forget();
        a.fromHome(new GuideScreen(a, null));
        idle();
        g = (GuideScreen) a.top();
        assertEquals("p0", g.playlistShown());
        assertEquals("group:UK | Entertainment", g.list());
        assertEquals("r:3", g.focusedChannel().key);
    }
}
