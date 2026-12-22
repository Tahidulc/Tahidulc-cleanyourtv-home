package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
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
 * The guide opens where it was left (GuideSpot; the family: "if I'm on another section and then go back to the tv guide
 * section, it should be on the last channel I was on with the same category I'm on in the same playlist"), and Start
 * on: TV guide makes it the first page, and the page again on coming back (StartUp). Every name invented
 * (GuidePlaylistsTest's two playlists).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GuideSpotTest {
    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        StartUp.inTests = false;
        GuideScreen.forgetList();
        if (app != null) {
            General.setStart(app, General.START_DEFAULT);
            GuideSpot.forget(app);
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

    private GuideScreen guide() {
        a.fromHome(new GuideScreen(a, null));
        idle();
        if (a.tabs().active()) a.tabs().leave();
        idle();
        return (GuideScreen) a.top();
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

    /** The groups column moved to the list tagged tag (its inner tag, of the playlist shown), then back to its rows. */
    private void toList(GuideScreen g, String tag) {
        if (g.area() != 1) press(KeyEvent.KEYCODE_DPAD_LEFT);
        for (int k = 0; k < 14 && !tag.equals(g.list()); k++) press(KeyEvent.KEYCODE_DPAD_UP);
        for (int k = 0; k < 28 && !tag.equals(g.list()); k++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(tag, g.list());
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(0, g.area());
    }

    @Test public void theRules() {
        GuideSpot s = new GuideSpot("p1", "group:Hilltop Sport", "p1:h:1", "r:1");
        assertTrue("the same channel still in the picture", s.untouched("r:1"));
        assertFalse("another put on since", s.untouched("r:2"));
        assertFalse(s.untouched(null));
        assertTrue(new GuideSpot(null, "all", "r:1", null).untouched(null));
        assertTrue(s.inPlaylist("p1"));
        assertFalse(s.inPlaylist("p0"));
        assertTrue("one playlist in use", new GuideSpot(null, "all", "r:1", "").inPlaylist(null));
        // Start on: TV guide.
        int guide = General.START_GUIDE;
        assertTrue(StartUp.guideFirst(true, false, false, guide));
        assertFalse("not afresh", StartUp.guideFirst(false, false, false, guide));
        assertFalse("a channel first", StartUp.guideFirst(true, true, false, guide));
        assertFalse("What's new", StartUp.guideFirst(true, false, true, guide));
        assertFalse(StartUp.guideFirst(true, false, false, General.START_HOME));
        assertTrue("opened again from the TV's Home", StartUp.guideOnReturn(guide, true, 0, false));
        assertTrue("a while away", StartUp.guideOnReturn(guide, false, StartUp.AWAY_MS, false));
        assertFalse("a moment away", StartUp.guideOnReturn(guide, false, StartUp.AWAY_MS - 1, false));
        assertFalse("away in one of its own screens", StartUp.guideOnReturn(guide, false, StartUp.AWAY_MS * 2, true));
        assertFalse(StartUp.guideOnReturn(General.START_LIVE, true, 0, false));
    }

    @Test public void nothingKeptOpensOnTheChannelPlayingInItsGroupAsBefore() {
        start();
        assertNull(GuideSpot.kept(app));
        GuideScreen g = guide();
        Channel on = a.live.channel();
        assertNotNull(on);
        assertEquals("group:" + on.group, g.list());
        assertEquals(on.key, g.focusedChannel().key);
    }

    @Test public void leftOnAnotherPlaylistsListAndRowItOpensThereAgain() {
        start();
        GuideScreen g = guide();
        String first = g.playlistShown();
        assertNotNull("two playlists in use", first);
        String other = "p0".equals(first) ? "p1" : "p0";
        // The other playlist put on show, its All channels, the remote down a row: never tuned to.
        g.showPlaylist(other);
        idle();
        assertEquals(other, g.playlistShown());
        toList(g, "all");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        Channel row = g.focusedChannel();
        Channel playing = a.live.channel();
        assertNotNull(row);
        assertFalse("the remote is not on the channel in the picture", playing != null && row.key.equals(playing.key));
        // Off to another section, and back.
        a.fromHome(new SportsScreen(a));
        idle();
        GuideSpot kept = GuideSpot.kept(app);
        assertNotNull(kept);
        assertEquals(other, kept.playlist);
        assertEquals("all", kept.shown);
        assertEquals(row.key, kept.channel);
        GuideScreen again = guide();
        assertTrue(again != g);
        assertEquals("the same playlist", other, again.playlistShown());
        assertEquals("the same list", "all", again.list());
        assertEquals("the same row", row.key, again.focusedChannel().key);
    }

    @Test public void anotherChannelPutOnSinceOpensOnItInTheListItWasLeftOnWhileItIsThere() {
        start();
        GuideScreen g = guide();
        Library lib = Library.get(app);
        String id = g.playlistShown();
        toList(g, "all");
        Channel left = g.focusedChannel();
        // Another channel of the same playlist put on from elsewhere (the player, Home, Search).
        Channel next = null;
        for (Channel c : lib.playlist(id).all) if (!c.key.equals(left.key) && (a.live.channel() == null || !c.key.equals(a.live.channel().key))) next = c;
        assertNotNull(next);
        a.watch(next);
        idle();
        assertTrue(a.top() instanceof LiveScreen);
        a.toGuide();
        idle();
        if (a.tabs().active()) a.tabs().leave();
        GuideScreen again = (GuideScreen) a.top();
        assertEquals("its playlist", id, again.playlistShown());
        assertEquals("the list it was left on: the channel is in it", "all", again.list());
        assertEquals("on the channel put on", next.key, again.focusedChannel().key);
    }

    @Test public void startOnTheGuideMakesItTheFirstPageWithHomeUnbuiltAndAgainOnComingBack() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        GuidePlaylistsTest.load(app);
        General.setStart(app, General.START_GUIDE);
        StartUp.inTests = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
        assertTrue("the guide first: " + a.top(), a.top() instanceof GuideScreen);
        assertFalse("Home not made under it yet", a.homeScreen().built());
        // Settled: Home made out of sight, the guide still what shows.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(TvActivity.AFTER_CHANNEL_MS + 100));
        idle();
        assertTrue(a.homeScreen().built());
        assertTrue(a.top() instanceof GuideScreen);
        // Off to Sports, the app put away and opened again from the TV's Home: the guide.
        a.fromHome(new SportsScreen(a));
        idle();
        assertTrue(a.top() instanceof SportsScreen);
        tv.pause().stop();
        a.onNewIntent(new android.content.Intent(android.content.Intent.ACTION_MAIN));
        tv.start().resume();
        idle();
        assertTrue("the guide on coming back: " + a.top(), a.top() instanceof GuideScreen);
    }
}
