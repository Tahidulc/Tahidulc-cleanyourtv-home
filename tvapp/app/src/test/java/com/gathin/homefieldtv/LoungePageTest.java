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
 * Home style New (LoungePage): the style as it comes, the remote starting on the spotlight with the shell's tab bar left
 * off, its moves (Left and Right along the spotlight, Down through the rows, Up to its own bar), Back up to the bar and
 * then out, OK on the bar's icons, and the shell's bar handing the remote back to the page's own.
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
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        return a;
    }

    @Test public void newIsTheHomeStyleAsItComes() {
        Context c = RuntimeEnvironment.getApplication();
        assertEquals(HomeStyle.NEW, HomeStyle.get(c));
        assertTrue(HomeStyle.fresh(c));
        // Movies and TV Shows keep Editorial's rows with New.
        assertTrue(HomeStyle.editorial(c));
        HomeStyle.set(c, HomeStyle.CLASSIC);
        assertFalse(HomeStyle.fresh(c));
        assertFalse(HomeStyle.editorial(c));
        HomeStyle.set(c, HomeStyle.NEW);
    }

    @Test public void theRemoteStartsOnTheSpotlightAndMoves() throws Exception {
        TvActivity a = start();
        HomeScreen home = a.homeScreen();
        LoungePage page = home.lounge();
        assertNotNull(page);
        LoungeView v = page.view();
        // The shell's tab bar is neither drawn nor holding the remote.
        assertFalse(home.shell());
        assertFalse(a.tabs().active());
        assertFalse(a.tabs().drawn());
        assertEquals(LoungeView.SPOT, v.area());
        assertFalse(v.list(LoungeView.SPOT).isEmpty());
        assertFalse(v.list(LoungeView.RESUME).isEmpty());
        assertFalse(v.list(LoungeView.LIVE).isEmpty());
        assertFalse(v.list(LoungeView.RECS).isEmpty());

        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.spotAt());
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(0, v.spotAt());

        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.RESUME, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.rowAt(LoungeView.RESUME));
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.LIVE, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.RECS, v.area());
        // The page rises so the posters are whole above the panel's foot.
        assertTrue(v.riseFor(LoungeView.RECS) > 0f);

        // Back: up to the bar's Home icon; Back there leaves the app (HomeScreen.back false).
        press(a, KeyEvent.KEYCODE_BACK);
        assertEquals(LoungeView.BAR, v.area());
        assertTrue(v.onHomeIcon());
        assertFalse(home.back());

        // Down from the bar: the spotlight; Up from it: the bar.
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(LoungeView.SPOT, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(LoungeView.BAR, v.area());
    }

    @Test public void theBarOpensTheOtherPagesAndTheShellHandsTheRemoteBack() throws Exception {
        TvActivity a = start();
        LoungeView v = a.homeScreen().lounge().view();
        press(a, KeyEvent.KEYCODE_BACK);
        // Home, Search, Live TV: OK opens the guide over Home.
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GuideScreen);
        // The guide's page up to the shell's bar, then Back there: Home again, the remote on its own bar's Home.
        a.tabs().enter();
        assertTrue(a.tabs().active());
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(a.top() instanceof HomeScreen);
        assertFalse(a.tabs().active());
        assertEquals(LoungeView.BAR, v.area());
        assertTrue(v.onHomeIcon());
        // OK on Home: into the page, on the spotlight.
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(LoungeView.SPOT, v.area());
    }
}
