package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
import com.gathin.homefieldtv.prefs.Enhance;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * IMAX and Enhance on live TV (the family said yes): in the settings' pills with the picture and sound, as the Glass film
 * player has them (GlassMarks, its frosted VodMenu): IMAX's OK Normal and IMAX in turn, kept for the channel, IMAX Full
 * from its menu (OK held); Enhance's OK Off, Auto, Strong in turn, its menu too; over HDR it says why. Invented channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LiveImaxButtonsTest {
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) MadeUpGuide.unload(made);
        if (made != null) {
            PlayerPrefs.setAspectAll(made, PlayerPrefs.FIT);
            PlayerPrefs.setEnhance(made, Enhance.OFF);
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

    private static void holdOk(TvActivity a) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 700, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1));
        a.dispatchKeyEvent(new KeyEvent(t, t + 720, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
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
        PlayerPrefs.setAspectAll(app, PlayerPrefs.FIT);
        PlayerPrefs.setEnhance(app, Enhance.OFF);
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Map<String, Guide.Schedule> guide = new HashMap<>();
        String[] names = {"Kestrel One", "Harbour One", "Lumen Cinema"};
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

    /** MENU, then the remote along to the pill for item. */
    private static PlayerBar toPill(TvActivity a, int item) throws Exception {
        press(a, KeyEvent.KEYCODE_MENU);
        PlayerBar bar = (PlayerBar) field(a.top(), "bar");
        assertTrue(bar.isOpen());
        int at = -1;
        for (int k = 0; k < PlayerBar.ORDER.length; k++) if (PlayerBar.ORDER[k] == item) at = k;
        assertTrue("the pill is there", at >= 0);
        for (int r = 0; r < at / PlayerBar.ROW; r++) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        for (int c = 0; c < at % PlayerBar.ROW; c++) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(item, bar.focusedItem());
        return bar;
    }

    @Test public void imaxTogglesForTheChannelAndItsMenuHasImaxFull() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        // Both buttons with the picture and sound, side by side.
        int imax = -1, enhance = -1, display = -1;
        for (int k = 0; k < PlayerBar.ORDER.length; k++) {
            if (PlayerBar.ORDER[k] == PlayerBar.IMAX) imax = k;
            if (PlayerBar.ORDER[k] == PlayerBar.ENHANCE) enhance = k;
            if (PlayerBar.ORDER[k] == PlayerBar.DISPLAY) display = k;
        }
        assertEquals(display + 1, imax);
        assertEquals(imax + 1, enhance);
        assertEquals("the same row", display / PlayerBar.ROW, enhance / PlayerBar.ROW);

        PlayerBar bar = toPill(a, PlayerBar.IMAX);
        assertEquals("IMAX", bar.words(imax)[0]);
        assertEquals("Off", bar.words(imax)[1]);
        // OK: IMAX, for this channel only.
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PlayerPrefs.IMAX, PlayerPrefs.aspectFor(a, ch.get(0).key));
        assertEquals("IMAX on", bar.said);
        assertEquals("IMAX", bar.words(imax)[1]);
        assertFalse("another channel keeps its own", PlayerPrefs.isImax(PlayerPrefs.aspectFor(a, ch.get(1).key)));
        // OK again: back to Normal.
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PlayerPrefs.FIT, PlayerPrefs.aspectFor(a, ch.get(0).key));
        assertEquals("IMAX off", bar.said);
        // OK held: its frosted menu (the film player's), IMAX Full chosen from it.
        holdOk(a);
        VodMenu menu = bar.menu();
        assertTrue(menu.inside());
        assertEquals("IMAX", menu.head());
        List<String> rows = new ArrayList<>();
        for (VodMenu.Row r : menu.rows()) rows.add(r.words);
        assertEquals(java.util.Arrays.asList("Off", "IMAX", "IMAX Full"), rows);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PlayerPrefs.IMAX_FULL, PlayerPrefs.aspectFor(a, ch.get(0).key));
        assertEquals("IMAX Full on", bar.said);
        // Back: the menu first, the pills staying.
        press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(menu.showing());
        assertTrue(bar.isOpen());
        // Kept for the channel: changed away and back, still IMAX Full.
        press(a, KeyEvent.KEYCODE_BACK);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertNotEquals(ch.get(0).key, a.live.channel().key);
        assertFalse(PlayerPrefs.isImax(PlayerPrefs.aspectFor(a, a.live.channel().key)));
        assertEquals(PlayerPrefs.IMAX_FULL, PlayerPrefs.aspectFor(a, ch.get(0).key));
    }

    @Test public void enhanceCyclesWithItsMenuAndHdrSaysWhy() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        PlayerBar bar = toPill(a, PlayerBar.ENHANCE);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.AUTO, PlayerPrefs.enhance(a));
        assertTrue(bar.said, bar.said.startsWith("Enhance"));
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.STRONG, PlayerPrefs.enhance(a));
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Enhance.OFF, PlayerPrefs.enhance(a));
        assertEquals("Enhance: Off", bar.said);
        holdOk(a);
        VodMenu menu = bar.menu();
        assertTrue(menu.inside());
        assertEquals("ENHANCE", menu.head());
        assertEquals(3, menu.rows().size());
        // Over HDR: the film player's message, never "Enhance: Auto".
        String why = GlassMarks.whyFor(Enhance.AUTO, true);
        assertFalse(why.isEmpty());
        assertEquals(why, GlassMarks.enhanceWords(Enhance.AUTO, why));
        // The toggle and the cycle, the same pure rules as the film player's.
        assertEquals(PlayerPrefs.IMAX, GlassMarks.imaxToggled(PlayerPrefs.FIT, PlayerPrefs.FIT));
        assertEquals(PlayerPrefs.ZOOM, GlassMarks.imaxToggled(PlayerPrefs.IMAX, PlayerPrefs.ZOOM));
        assertEquals(PlayerPrefs.FIT, GlassMarks.imaxToggled(PlayerPrefs.IMAX_FULL, PlayerPrefs.IMAX));
        assertEquals(Enhance.OFF, GlassMarks.enhanceNext(Enhance.STRONG));
    }
}
