package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpGuide;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.List;

/**
 * Back from a channel goes back to the page its link was followed on (the family: "if I click on a link from the home
 * section and it takes me to another section, I should be able to click back and it will take me back to the home
 * section. The same with the search section too. Make sure the same logic is followed for every section"): Home, Search,
 * Sports, My list kept under the picture as they were. A channel no page asked for (the start, the launcher's: tune),
 * one from the guide, or one opened with a picture already under the page: Back is the TV guide, as before. Invented
 * channels (MadeUpGuide).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BackToLinkTest {
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private Context made;
    private TvActivity a;
    private List<Channel> ch;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) {
            MadeUpGuide.unload(made);
            GuideSpot.forget(made);
            com.gathin.homefieldtv.engine.Catalog.get(made).clear();
        }
        // The next test's catalogue is made for its own Application (this one's would read this test's playlists).
        com.gathin.homefieldtv.engine.EditorialData.freshCatalog();
        GuideScreen.forgetList();
        tv = null;
        made = null;
        Exec.inline = false;
    }

    private void start() {
        Exec.inline = true;
        made = RuntimeEnvironment.getApplication();
        ch = MadeUpGuide.load(made);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    /** Back until the picture is left (its card and panels first). */
    private void backFromThePicture() {
        assertTrue("full screen: " + a.top(), a.top() instanceof LiveScreen);
        for (int i = 0; i < 4 && a.top() instanceof LiveScreen; i++) press(KeyEvent.KEYCODE_BACK);
        assertFalse(a.top() instanceof LiveScreen);
    }

    @Test public void fromSearchBackIsSearchAgainAsItWasThenHome() {
        start();
        a.openSearch();
        idle();
        Screen search = a.top();
        assertTrue(search instanceof SearchScreen);
        a.watch(ch.get(1));
        idle();
        assertTrue(a.top() instanceof LiveScreen);
        assertTrue(((LiveScreen) a.top()).linked);
        assertSame("Search kept under the picture", search, a.below(a.top()));
        assertEquals(ch.get(1).key, a.live.channel().key);
        backFromThePicture();
        assertSame("the same Search page, not a new one", search, a.top());
        assertTrue("its picture put away", a.live.where() == null || a.live.where().isEmpty());
        // Back from Search itself: as it always was (its bar, then Home's tab).
        for (int i = 0; i < 4 && !(a.top() instanceof HomeScreen); i++) press(KeyEvent.KEYCODE_BACK);
        assertTrue("then Home: " + a.top(), a.top() instanceof HomeScreen);
    }

    @Test public void fromSportsAndMyListBackIsThatPage() {
        start();
        a.fromHome(new SportsScreen(a));
        idle();
        Screen sports = a.top();
        a.watch(ch.get(0));
        idle();
        backFromThePicture();
        assertSame(sports, a.top());
        a.fromHome(new MyListScreen(a));
        idle();
        Screen list = a.top();
        a.watch(ch.get(2));
        idle();
        assertSame(list, a.below(a.top()));
        backFromThePicture();
        assertSame(list, a.top());
    }

    @Test public void fromHomeBackIsHome() {
        start();
        assertTrue(a.top() instanceof HomeScreen);
        a.watch(ch.get(2));
        idle();
        assertTrue(((LiveScreen) a.top()).linked);
        backFromThePicture();
        assertTrue("Home again: " + a.top(), a.top() instanceof HomeScreen);
    }

    @Test public void aChannelNoPageAskedForAndOneFromTheGuideGoBackToTheGuide() {
        start();
        // The start's (or the launcher's) channel.
        a.tune(ch.get(2));
        idle();
        assertFalse(((LiveScreen) a.top()).linked);
        backFromThePicture();
        assertTrue("the TV guide, as TiviMate's: " + a.top(), a.top() instanceof GuideScreen);
        // From the guide: over Home, Back the guide again (a new one, where it was left).
        Screen guide = a.top();
        a.watch(ch.get(1));
        idle();
        assertFalse(((LiveScreen) a.top()).linked);
        assertTrue("nothing of the guide kept under the picture", a.below(a.top()) instanceof HomeScreen);
        backFromThePicture();
        assertTrue(a.top() instanceof GuideScreen);
        assertTrue(a.top() != guide);
        assertEquals(ch.get(1).key, ((GuideScreen) a.top()).focusedChannel().key);
    }

    @Test public void withAPictureAlreadyUnderThePageItIsOnePictureOverHome() {
        start();
        a.tune(ch.get(0));
        idle();
        // Search opened from the player, a channel chosen there.
        a.openSearch();
        idle();
        assertTrue(a.top() instanceof SearchScreen);
        a.watch(ch.get(1));
        idle();
        assertTrue(a.top() instanceof LiveScreen);
        assertFalse("one picture at a time", ((LiveScreen) a.top()).linked);
        assertTrue(a.below(a.top()) instanceof HomeScreen);
        assertEquals(ch.get(1).key, a.live.channel().key);
    }
}
