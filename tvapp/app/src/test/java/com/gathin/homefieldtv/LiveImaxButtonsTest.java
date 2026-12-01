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
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * IMAX and Enhance are for films and TV shows only (the family changed their mind): live TV's settings have no IMAX or
 * Enhance pill, its Display mode no IMAX, a channel that had IMAX kept plays as Normal, and the live player (live,
 * catch-up, the archive) is never given video effects; the film player keeps both buttons. Invented channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LiveImaxButtonsTest {
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) {
            MadeUpGuide.unload(made);
            PlayerPrefs.setAspectAll(made, PlayerPrefs.FIT);
        }
        tv = null;
        made = null;
        Exec.inline = false;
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

    private static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private TvActivity open(List<Channel> out) {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Map<String, Guide.Schedule> guide = new HashMap<>();
        String[] names = {"Kestrel One", "Harbour One"};
        for (int i = 0; i < names.length; i++) {
            Channel c = new Channel("k:" + (600 + i), names[i], "Entertainment", "", "http://provider.example/live/" + i + ".ts", "", null, null, 101 + i);
            out.add(c);
            long[] st = new long[4], en = new long[4];
            for (int k = 0; k < st.length; k++) {
                st[k] = now - now % half - half + k * half;
                en[k] = st[k] + half;
            }
            guide.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library lib = Library.get(app);
        lib.useForPreview(out, guide);
        lib.setPicks(new ArrayList<>(), new ArrayList<>());
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle();
        a.watch(lib.byKey(out.get(0).key));
        idle();
        return a;
    }

    private static String source(String name) throws Exception {
        File f = new File("src/main/java/com/gathin/homefieldtv/" + name);
        if (!f.exists()) f = new File("app/src/main/java/com/gathin/homefieldtv/" + name);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void liveSettingsHaveNoImaxOrEnhance() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        press(a, KeyEvent.KEYCODE_MENU);
        PlayerBar bar = (PlayerBar) field(a.top(), "bar");
        assertTrue(bar.isOpen());
        // Two neat rows of nine, none of them IMAX or Enhance.
        assertEquals(18, PlayerBar.ORDER.length);
        assertEquals(9, PlayerBar.ROW);
        for (int k = 0; k < PlayerBar.ORDER.length; k++) {
            String n = bar.words(k)[0];
            assertFalse(n, n.contains("IMAX") || n.contains("Enhance"));
        }
        // Its Display mode: live's shapes, no IMAX.
        for (int mode : PlayerPrefs.LIVE_DISPLAY_ORDER) assertFalse(PlayerPrefs.isImax(mode));
        assertEquals(PlayerPrefs.DISPLAY_ORDER.length - 2, PlayerPrefs.LIVE_DISPLAY_ORDER.length);
        assertFalse("no Enhance row in the live Display picker", source("PlayerBar.java").contains("Enhance.TITLE"));
        assertFalse(source("PlayerBar.java").contains("enhanceChanged"));
    }

    @Test public void aChannelThatHadImaxPlaysAsNormal() {
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        PlayerPrefs.setAspectAll(app, PlayerPrefs.FIT);
        PlayerPrefs.setAspectFor(app, "k:600", PlayerPrefs.ZOOM);
        assertEquals(PlayerPrefs.ZOOM, PlayerPrefs.aspectFor(app, "k:600"));
        PlayerPrefs.setAspectFor(app, "k:601", PlayerPrefs.IMAX);
        assertFalse("never IMAX for a channel", PlayerPrefs.isImax(PlayerPrefs.aspectFor(app, "k:601")));
        assertEquals(PlayerPrefs.FIT, PlayerPrefs.aspectFor(app, "k:601"));
        PlayerPrefs.setAspectAll(app, PlayerPrefs.IMAX_FULL);
        assertEquals("nor for every channel", PlayerPrefs.FIT, PlayerPrefs.aspect(app));
        assertEquals(PlayerPrefs.FIT, PlayerPrefs.live(PlayerPrefs.IMAX));
        assertEquals(PlayerPrefs.CINEMA, PlayerPrefs.live(PlayerPrefs.CINEMA));
        // Films keep theirs.
        PlayerPrefs.setVodAspectFor(app, "t:1", PlayerPrefs.IMAX);
        assertEquals(PlayerPrefs.IMAX, PlayerPrefs.vodAspectFor(app, "t:1"));
    }

    @Test public void theLivePlayerNeverGetsVideoEffectsAndTheFilmPlayerKeepsImaxAndEnhance() throws Exception {
        // Live TV (its catch-up and archive play on the same player): no Enhance, no IMAX reframing, no effects call.
        String live = source("LiveTv.java");
        assertFalse(live.contains("setVideoEffects("));
        assertFalse(live.contains("EnhanceControl"));
        assertFalse(live.contains("ImaxScan"));
        assertFalse(live.contains("ImaxStage"));
        for (java.lang.reflect.Field f : LiveTv.class.getDeclaredFields()) {
            assertFalse(f.getName(), f.getType() == EnhanceControl.class);
        }
        // Only the film player's Enhance sets effects.
        assertTrue(source("EnhanceControl.java").contains("setVideoEffects("));
        assertTrue(source("VodActivity.java").contains("new EnhanceControl("));
        // The film player still offers both buttons and their menus.
        java.lang.reflect.Field one = VodActivity.class.getDeclaredField("ONE_COPY");
        one.setAccessible(true);
        int[] buttons = (int[]) one.get(null);
        boolean imax = false, enhance = false;
        for (int b : buttons) {
            imax |= b == VodActivity.B_IMAX;
            enhance |= b == VodActivity.B_ENHANCE;
        }
        assertTrue(imax && enhance);
        assertTrue(VodMenu.hasMenu(VodActivity.B_IMAX));
        assertTrue(VodMenu.hasMenu(VodActivity.B_ENHANCE));
        assertTrue(java.util.Arrays.stream(PlayerPrefs.DISPLAY_ORDER).anyMatch(PlayerPrefs::isImax));
    }
}
