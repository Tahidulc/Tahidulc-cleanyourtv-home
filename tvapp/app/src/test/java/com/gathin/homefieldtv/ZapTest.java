package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.engine.ZapClock;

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

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The channel change made nearly instant (the family: "make sure channel switching is almost instant", and no Homefield
 * ring as it changes): the stream is prepared on the key's press before the wipe begins, on the one player; no ring
 * during the change; the wipe's ground held until the new picture's first frame, then gone; quick taps taken together
 * (one stream for the channel landed on); a channel number that can't go on tuned at once, without the remote's wait;
 * and the change timed from its key (ZapClock, printed: ZAP). Invented channels.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ZapTest {
    private static final String[] NAMES = {"Kestrel One", "Harbour One", "Lumen Cinema", "Meadow Life", "Northfield News", "Orchard Comedy"};
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) MadeUpGuide.unload(made);
        tv = null;
        made = null;
        Exec.inline = false;
        ZapClock.reset();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void down(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
    }

    private static void up(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }

    private static void tap(TvActivity a, int code) {
        down(a, code);
        up(a, code);
    }

    private static Object field(Object o, String name) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static String playing(TvActivity a) {
        return a.live.channel() == null ? "" : a.live.channel().key;
    }

    private TvActivity open(List<Channel> out) {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Map<String, Guide.Schedule> guide = new HashMap<>();
        for (int i = 0; i < NAMES.length; i++) {
            Channel c = new Channel("k:" + (800 + i), NAMES[i], "Entertainment", "", "http://provider.example/live/" + i + ".ts", "", null,
                    null, 101 + i);
            out.add(c);
            long[] st = new long[6], en = new long[6];
            for (int k = 0; k < st.length; k++) {
                st[k] = now - now % half - 2 * half + k * half;
                en[k] = st[k] + half;
            }
            guide.put(c.key, MadeUpGuide.schedule(st, en));
        }
        Library lib = Library.get(app);
        lib.useForPreview(out, guide);
        lib.setPicks(new ArrayList<>(), new ArrayList<>());
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = tv.get();
        idle(400);
        a.watch(lib.byKey(out.get(0).key));
        idle(5000);
        return a;
    }

    @Test public void aChangePreparesTheStreamWithoutWaitingForTheWipeAndShowsNoRing() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        ChannelWipe wipe = (ChannelWipe) field(a.top(), "wipe");
        ZapClock.on = true;
        int streams = a.live.streamsStarted, bands = wipe.bands;
        String was = playing(a);
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        // At once, with no time passed: the new stream prepared (the one player given it), then the wipe begun.
        assertNotEquals(was, playing(a));
        assertEquals("one stream started for the change", streams + 1, a.live.streamsStarted);
        assertEquals(bands + 1, wipe.bands);
        assertTrue(wipe.running());
        long[] t = ZapClock.last();
        assertNotNull("timed", t);
        assertTrue("prepared before the wipe began", t[ZapClock.PREPARE] >= 0 && t[ZapClock.PREPARE] <= t[ZapClock.WIPE]);
        assertTrue("prepared on the press: " + t[ZapClock.PREPARE] + " ms", t[ZapClock.PREPARE] <= 100);
        System.out.println("ZAP " + ZapClock.lastLine() + " (the JVM's main-thread path: key to prepare and the wipe)");
        // No ring through the change, however long the picture takes in its first four seconds.
        a.live.previewState(LiveTv.LOADING);
        for (int i = 0; i < 38; i++) {
            idle(100);
            assertFalse("no ring " + (i + 1) * 100 + " ms into the change", a.live.ring().up());
        }
    }

    @Test public void upAndDownTuneAsTheyGoDownAndAHeldKeyStepsAtASaneRate() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        int streams = a.live.streamsStarted;
        String was = playing(a);
        // The key down alone, not let go: the stream already prepared for the next channel.
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        assertEquals("prepared on the key going down", streams + 1, a.live.streamsStarted);
        assertNotEquals(was, playing(a));
        String first = playing(a);
        // Held: the remote repeats every 50 ms; a step every REPEAT_MS at most, taken together, the last one played.
        int repeats = 0;
        for (int i = 1; i <= 12; i++) {
            idle(50);
            a.dispatchKeyEvent(new KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, i));
            repeats++;
        }
        assertEquals("the steps while held taken together: no stream for each one passed", streams + 1, a.live.streamsStarted);
        a.dispatchKeyEvent(new KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN, 0));
        idle(LiveScreen.HELD_MS + 50);
        assertEquals("one stream for where it landed", streams + 2, a.live.streamsStarted);
        assertNotEquals("moved on while held", first, playing(a));
        assertTrue("still the live screen (no Search)", a.top() instanceof LiveScreen);
        assertTrue(repeats > 0 && LiveScreen.REPEAT_MS >= LiveScreen.COALESCE_MS);
        // Up held: no History either.
        t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 100, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP, 1));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 120, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP, 0));
        idle(400);
        assertTrue(a.top() instanceof LiveScreen);
    }

    @Test public void theWipesGroundHoldsTheScreenUntilTheFirstFrame() {
        Exec.inline = true;
        Context c = RuntimeEnvironment.getApplication();
        ChannelWipe w = new ChannelWipe(c);
        Channel ch = new Channel("k:900", "Northfield News", "News", "", "http://provider.example/live/9.ts", "", null, null, 104);
        // Changed to, its first frame not up yet: the band and its ground behind it.
        w.changed(ch, false);
        assertTrue(w.running());
        assertTrue(w.holding());
        assertEquals(View.VISIBLE, w.ground().getVisibility());
        // Its first frame: the ground goes (the picture shows).
        w.framed();
        assertFalse(w.holding());
        assertEquals(View.GONE, w.ground().getVisibility());
        // A change whose picture is already up has no ground.
        w.stop();
        w.changed(ch, true);
        assertFalse(w.holding());
        // Never held longer than the ring's quiet: then the last picture (or the ring for a real stall).
        assertEquals(LoadingRing.SWITCH_QUIET_MS, ChannelWipe.GROUND_HOLD_MS);
        // The ground's edge under the band's full colour, moved with it, the screen covered once it has left.
        assertEquals(-ChannelWipe.GROUND_W + ChannelWipe.FROM_X + ChannelWipe.REVEAL * ChannelWipe.BAND_W, ChannelWipe.groundX(ChannelWipe.FROM_X), 0.01f);
        assertEquals(0f, ChannelWipe.groundX(ChannelWipe.TO_X), 0.01f);
        // The mock-up's band: about half the screen, its sweep 450 to 600 ms.
        assertTrue(ChannelWipe.BAND_W >= 700f && ChannelWipe.BAND_W <= 900f);
        assertTrue(ChannelWipe.WIPE_MS >= 450 && ChannelWipe.WIPE_MS <= 600);
        assertTrue("Lite's shorter", ChannelWipe.LITE_MS < ChannelWipe.WIPE_MS);
        assertEquals(180f, ChannelWipe.TILE, 0f);
    }

    @Test public void quickTapsAreTakenTogetherASinglePressIsNot() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        int streams = a.live.streamsStarted;
        String start = playing(a);
        // Three taps 40 ms apart: the first at once, the next two taken together, one stream for where they land.
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(streams + 1, a.live.streamsStarted);
        assertNotEquals(start, playing(a));
        idle(40);
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        idle(40);
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("held for the window", streams + 1, a.live.streamsStarted);
        idle(LiveScreen.COALESCE_MS + 20);
        assertEquals("one stream for the two", streams + 2, a.live.streamsStarted);
        // Down goes down the numbers by default (Settings → Remote: reversed), round from the first to the last.
        assertEquals("landed three on", ch.get(3).key, playing(a));
        assertTrue(LiveScreen.COALESCE_MS <= 150);
        // A press on its own, a moment later: at once.
        idle(1000);
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(streams + 3, a.live.streamsStarted);
        assertEquals(ch.get(2).key, playing(a));
    }

    @Test public void aNumberThatCantGoOnIsTunedAtOnce() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        // 101 to 106: "1" and "10" could go on; "104" can't (no 1040 to 1049).
        assertTrue(Library.get(made).numberGoesOn("1", 4));
        assertTrue(Library.get(made).numberGoesOn("10", 4));
        assertFalse(Library.get(made).numberGoesOn("104", 4));
        assertFalse(Library.get(made).numberGoesOn("7", 4));
        assertTrue("a leading 0 always waits", Library.get(made).numberGoesOn("0", 4));
        tap(a, KeyEvent.KEYCODE_1);
        tap(a, KeyEvent.KEYCODE_0);
        assertEquals("still waiting for more", ch.get(0).key, playing(a));
        tap(a, KeyEvent.KEYCODE_4);
        assertEquals("at once, no wait", ch.get(3).key, playing(a));
    }

    @Test public void theZapLineSaysEachStepFromTheKey() {
        long[] at = new long[9];
        at[ZapClock.KEY] = 1000;
        at[ZapClock.PRESS] = 1110;
        at[ZapClock.TUNE] = 1111;
        at[ZapClock.PREPARE] = 1113;
        at[ZapClock.WIPE] = 1114;
        at[ZapClock.FIRST_FRAME] = 1650;
        assertEquals("zap: press 110 · tune 111 · prepare 113 · wipe 114 · first frame 650 ms", ZapClock.line(at));
    }
}
