package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FrameCostData;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.HomeStyle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.time.Duration;

/**
 * Home style New (LoungePage): the style as it comes; the app's own top bar (07's shell, TabBar) over it as over every
 * other page, the remote starting on the bar's Home tab; Down from the bar on to the spotlight, its moves (Left and Right
 * along the spotlight, Down through the rows, Up back through them), Up past the spotlight and Back on the page up to the
 * shell's bar (as from the guide's and Movies' top), Back on the bar's Home tab leaving the app, and the bar's tabs opening
 * the other pages and coming back to Home.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LoungePageTest {
    private Context app;

    @After public void after() {
        Exec.inline = false;
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        EditorialData.clear();
        EditorialData.freshCatalog();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private TvActivity start() throws Exception {
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        FrameCostData.load(app, new File(app.getCacheDir(), "lounge"));
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        // the Cover is the style as it comes now: New chosen, as in Settings
        HomeStyle.set(RuntimeEnvironment.getApplication(), HomeStyle.NEW);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        return a;
    }

    @Test public void newIsStillAHomeStyleAndCoverTheOneAsItComes() {
        Context c = RuntimeEnvironment.getApplication();
        assertEquals(HomeStyle.COVER, HomeStyle.get(c));
        assertTrue(HomeStyle.cover(c));
        assertFalse(HomeStyle.fresh(c));
        // Movies and TV Shows keep Editorial's rows with Cover and with New.
        assertTrue(HomeStyle.editorial(c));
        HomeStyle.set(c, HomeStyle.NEW);
        assertEquals(HomeStyle.NEW, HomeStyle.get(c));
        assertTrue(HomeStyle.fresh(c));
        assertTrue(HomeStyle.editorial(c));
        HomeStyle.set(c, HomeStyle.CLASSIC);
        assertFalse(HomeStyle.fresh(c));
        assertFalse(HomeStyle.editorial(c));
        HomeStyle.set(c, HomeStyle.NEW);
    }

    /** The family asked for the Cover: shown once whatever was picked before, and their own later choice kept. */
    @Test public void theCoverIsShownOnceOverAnEarlierChoiceThenTheirOwnChoiceIsKept() {
        Context c = RuntimeEnvironment.getApplication();
        // as an earlier version left it: Classic picked, the Cover never shown
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().clear().putInt("home_style", HomeStyle.CLASSIC).commit();
        assertEquals(HomeStyle.COVER, HomeStyle.get(c));
        assertEquals("and it stays", HomeStyle.COVER, HomeStyle.get(c));
        HomeStyle.set(c, HomeStyle.CLASSIC);
        assertEquals("their own choice after that is kept", HomeStyle.CLASSIC, HomeStyle.get(c));
        assertEquals(HomeStyle.CLASSIC, HomeStyle.get(c));
        assertEquals(4, HomeStyle.NAMES.length);
        assertEquals("Cover", HomeStyle.NAMES[HomeStyle.COVER]);
        assertTrue(HomeStyle.ABOUT.startsWith("Cover: "));
    }

    @Test public void theShellsBarIsOverTheNewHomeAndTheRemoteComesDownOnToTheSpotlight() throws Exception {
        TvActivity a = start();
        HomeScreen home = a.homeScreen();
        LoungePage page = home.lounge();
        assertNotNull(page);
        LoungeView v = page.view();
        // The shell's bar is drawn over the page, as over the guide and Movies, with Home's tab its page; the app starts
        // with the remote on it, the page's ring let go.
        assertTrue(home.shell());
        assertEquals(TabBar.HOME, home.tab());
        assertTrue(a.tabs().drawn());
        assertTrue(a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().page());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertFalse(v.isActive());
        assertFalse(v.list(LoungeView.SPOT).isEmpty());
        assertFalse(v.list(LoungeView.RESUME).isEmpty());
        assertFalse(v.list(LoungeView.LIVE).isEmpty());
        assertFalse(v.list(LoungeView.RECS).isEmpty());
        // The spotlight sits under the bar, where the other pages' own start (Look07.TOP).
        assertTrue(LoungeView.PANEL_T >= Look07.TOP);
        assertTrue(LoungeView.SPOT_Y >= LoungeView.PANEL_T);

        // Down from the bar: the spotlight.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(a.tabs().active());
        assertTrue(v.isActive());
        assertEquals(LoungeView.SPOT, v.area());

        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.spotAt());
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(0, v.spotAt());

        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.RESUME, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.rowAt(LoungeView.RESUME));
        // Up from a row: the row above (the spotlight), not the bar.
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(LoungeView.SPOT, v.area());
        assertFalse(a.tabs().active());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.LIVE, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.RECS, v.area());
        // The page rises so the posters are whole above the panel's foot.
        assertTrue(v.riseFor(LoungeView.RECS) > 0f);

        // Back on the page: up to the shell's bar, on Home's tab; Back there leaves the app (the bar doesn't use it).
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertFalse(v.isActive());
        assertTrue(a.top() instanceof HomeScreen);
        assertFalse(a.tabs().back());

        // Down from the bar: the spotlight (wherever the remote was); Up past it: the shell's bar, on Home's tab.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(a.tabs().active());
        assertEquals(LoungeView.SPOT, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertFalse(v.isActive());
        // Up on the bar stays there; OK on Home's tab comes back down on to the spotlight.
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(a.tabs().active());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(a.tabs().active());
        assertTrue(v.isActive());
        assertEquals(LoungeView.SPOT, v.area());
    }

    @Test public void theShellsBarOpensTheOtherPagesAndComesBackToTheNewHome() throws Exception {
        TvActivity a = start();
        LoungeView v = a.homeScreen().lounge().view();
        assertTrue(a.tabs().active());
        // Right from Home's tab: the guide's, its page coming up under the bar once the remote rests there.
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(TabBar.GUIDE, a.tabs().focus());
        assertTrue(a.top() instanceof GuideScreen);
        assertTrue(a.tabs().active());
        assertTrue(a.tabs().drawn());
        // Back on the bar: Home again, the remote still on the bar (Home's tab), the page's ring let go.
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(a.top() instanceof HomeScreen);
        assertTrue(a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertTrue(a.tabs().drawn());
        assertFalse(v.isActive());
        // Down: into the page, on the spotlight.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(a.tabs().active());
        assertEquals(LoungeView.SPOT, v.area());
        // Left from Home's tab: the search glass; OK there opens Search.
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(TabBar.SEARCH, a.tabs().focus());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof SearchScreen);
    }
}
