package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.LibraryLoading;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.engine.PlayRequest;
import com.gathin.homefieldtv.prefs.General;
import com.gathin.homefieldtv.prefs.Kids;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Profiles;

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

/**
 * The last channel's picture first (QuickStart, Start on: Last channel): a fresh start asks the player for the channel
 * watched last before the channels are read, then checks it quietly once they are (the same channel: nothing starts
 * again; its stream changed: the new one; gone: the one Start on would play). Never a locked channel, a Kids profile, a
 * deep link or Start on Home. Invented channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class QuickStartTest {
    private static final String[] FILES = {"profiles", "parental", "live_tv", "history", "resume", "my_list", QuickStart.PREFS};
    private Context app;
    private ActivityController<TvActivity> tv;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        MadeUpChannels.load(app);
        QuickStart.inTests = true;
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        QuickStart.inTests = false;
        General.setStart(app, General.START_DEFAULT);
        MadeUpChannels.unload(app);
        clear();
        Exec.inline = false;
    }

    private void clear() {
        for (String f : FILES) app.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
        Profiles.forget();
        Kids.forget();
        Parental.forget();
        ProfileFlow.parentHere = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** c watched last on this TV, as LiveTv keeps it (the last channel, and its stream for the next start). */
    private void watchedLast(Channel c) {
        Library lib = Library.get(app);
        QuickStart.remember(app, c, c);
        lib.tuned(c);
        lib.watched(c);
    }

    private TvActivity start(Intent i) {
        tv = i == null ? Robolectric.buildActivity(TvActivity.class) : Robolectric.buildActivity(TvActivity.class, i);
        tv.setup();
        idle();
        return tv.get();
    }

    private static String playing(TvActivity a) {
        Channel c = a.live.channel();
        return c == null ? "" : c.key;
    }

    @Test public void theRules() {
        int live = General.START_LIVE;
        assertTrue(QuickStart.plays(true, false, live, true, false, false, false, true, true, true, false, false, true));
        assertFalse("not afresh", QuickStart.plays(false, false, live, true, false, false, false, true, true, true, false, false, true));
        assertFalse("a deep link", QuickStart.plays(true, true, live, true, false, false, false, true, true, true, false, false, true));
        assertFalse("Start on Home", QuickStart.plays(true, false, General.START_HOME, true, false, false, false, true, true, true, false, false, true));
        assertFalse("a film since", QuickStart.plays(true, false, live, false, false, false, false, true, true, true, false, false, true));
        assertFalse("Kids", QuickStart.plays(true, false, live, true, true, false, false, true, true, true, false, false, true));
        assertFalse("Who's watching?", QuickStart.plays(true, false, live, true, false, true, false, true, true, true, false, false, true));
        assertFalse("What's new", QuickStart.plays(true, false, live, true, false, false, true, true, true, true, false, false, true));
        assertFalse("another profile's", QuickStart.plays(true, false, live, true, false, false, false, false, true, true, false, false, true));
        assertFalse("not the last channel", QuickStart.plays(true, false, live, true, false, false, false, true, false, true, false, false, true));
        assertFalse("its playlist gone", QuickStart.plays(true, false, live, true, false, false, false, true, true, false, false, false, true));
        assertFalse("locked then", QuickStart.plays(true, false, live, true, false, false, false, true, true, true, true, false, true));
        assertFalse("locked now", QuickStart.plays(true, false, live, true, false, false, false, true, true, true, false, true, true));
        assertFalse("hidden now", QuickStart.plays(true, false, live, true, false, false, false, true, true, true, false, false, false));
        assertTrue(QuickStart.deepLink(new Intent(PlayRequest.ACTION)));
        assertTrue(QuickStart.deepLink(new Intent(Intent.ACTION_MAIN).putExtra(ReminderCard.EXTRA_KEY, "t:3001")));
        assertFalse(QuickStart.deepLink(new Intent(Intent.ACTION_MAIN)));
    }

    @Test public void thePlayerIsAskedForTheLastChannelBeforeTheChannelsAreRead() {
        Library lib = Library.get(app);
        watchedLast(lib.byKey("t:3002"));
        // A cold start: the channels still being read when the app opens.
        LibraryLoading.begin(app);
        TvActivity a = start(null);
        assertFalse("the channels not read yet", lib.ready());
        assertTrue("full screen at once: " + a.top(), a.top() instanceof LiveScreen);
        assertEquals("the channel watched last, playing", "t:3002", playing(a));
        Channel kept = a.live.channel();
        // The channels in: the very same channel and stream, nothing started again; now the library's copy.
        LibraryLoading.done(app);
        idle();
        assertSame("the library's own channel plays", lib.byKey("t:3002"), a.live.channel());
        assertTrue(kept != a.live.channel());
        assertEquals(lib.byKey("t:3002").url, a.live.stream().url);
        assertTrue(a.top() instanceof LiveScreen);
    }

    @Test public void aStreamChangedInThePlaylistIsPutRightQuietly() {
        Library lib = Library.get(app);
        Channel c = lib.byKey("t:3002");
        lib.tuned(c);
        lib.watched(c);
        QuickStart.remember(app, c, new Channel(c.key, c.name, c.group, c.logo, "http://provider.example/live/old.ts", c.tvgId, null, null,
                c.number));
        LibraryLoading.begin(app);
        TvActivity a = start(null);
        assertEquals("http://provider.example/live/old.ts", a.live.stream().url);
        LibraryLoading.done(app);
        idle();
        assertEquals("t:3002", playing(a));
        assertEquals("the playlist's stream now", c.url, a.live.stream().url);
        assertEquals("kept so for the next start", c.url, QuickStart.kept(app).channel.url);
    }

    @Test public void aChannelGoneFromThePlaylistGivesWayToTheOneStartOnWouldPlay() {
        Library lib = Library.get(app);
        Channel gone = new Channel("t:3999", "Lantern Gone", "Entertainment", "", "http://provider.example/live/gone.ts", "", null, null, 199);
        watchedLast(gone);
        LibraryLoading.begin(app);
        TvActivity a = start(null);
        assertEquals("t:3999", playing(a));
        LibraryLoading.done(app);
        idle();
        assertNotNull(a.live.channel());
        assertFalse("not the channel that is gone", "t:3999".equals(playing(a)));
        assertSame(lib.byKey(playing(a)), a.live.channel());
    }

    @Test public void aLockedChannelIsNeverPlayedBeforeItsPin() {
        Library lib = Library.get(app);
        Parental.setPin(app, "2468");
        Parental.relock();
        Channel c = lib.byKey("t:3002");
        // Locked when it was watched: nothing kept for the next start.
        Parental.lockChannel(app, c, true);
        QuickStart.remember(app, c, c);
        assertNull(QuickStart.kept(app));
        // Kept before it was locked: not played at the start all the same.
        Parental.lockChannel(app, c, false);
        watchedLast(c);
        assertNotNull(QuickStart.kept(app));
        Parental.lockChannel(app, c, true);
        LibraryLoading.begin(app);
        TvActivity a = start(null);
        assertFalse("no picture before the channels and its PIN", a.top() instanceof LiveScreen);
        assertFalse("t:3002".equals(playing(a)));
    }

    @Test public void aKidsProfileNeverPlaysItAtTheStart() {
        Library lib = Library.get(app);
        watchedLast(lib.byKey("t:3005"));
        Parental.setPin(app, "2468");
        Profiles.Profile k = Profiles.add(app, "Kids", 3, Profiles.KITE, true);
        Profiles.use(app, k.id);
        assertTrue(Profiles.kids(app));
        // Nothing kept from a Kids profile either.
        QuickStart.remember(app, lib.byKey("t:3001"), lib.byKey("t:3001"));
        assertNull(QuickStart.kept(app));
        // Watched by the parents' profile before: never auto-played in the Kids one.
        Profiles.use(app, Profiles.DEFAULT);
        watchedLast(lib.byKey("t:3005"));
        Profiles.use(app, k.id);
        LibraryLoading.begin(app);
        TvActivity a = start(null);
        assertFalse("t:3005".equals(playing(a)));
        assertFalse(a.top() instanceof LiveScreen);
    }

    @Test public void startOnHomeAndDeepLinksStartAsBefore() {
        Library lib = Library.get(app);
        watchedLast(lib.byKey("t:3002"));
        General.setStart(app, General.START_HOME);
        assertNull(QuickStart.atStart(app, new Intent(Intent.ACTION_MAIN), true, false));
        General.setStart(app, General.START_LIVE);
        assertNotNull(QuickStart.atStart(app, new Intent(Intent.ACTION_MAIN), true, false));
        assertNull("not afresh", QuickStart.atStart(app, new Intent(Intent.ACTION_MAIN), false, false));
        assertNull("What's new", QuickStart.atStart(app, new Intent(Intent.ACTION_MAIN), true, true));
        assertNull("the launcher's channel", QuickStart.atStart(app, new Intent(PlayRequest.ACTION), true, false));
    }

    @Test public void aChannelTunedToIsKeptForTheNextStart() {
        Library lib = Library.get(app);
        TvActivity a = start(null);
        a.live.play(lib.byKey("t:3004"));
        idle();
        QuickStart.Kept k = QuickStart.kept(app);
        assertNotNull(k);
        assertEquals("t:3004", k.channel.key);
        assertEquals(lib.byKey("t:3004").url, k.channel.url);
        assertEquals(Profiles.activeId(app), k.profile);
    }
}
