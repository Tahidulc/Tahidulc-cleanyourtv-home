package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * T1, the channel change's colour wipe, with invented channels: one change gets the band at once, the stream started
 * first; zapping gets no band per step, only one short band where it lands; nothing drawn says the channel's number or
 * name; a frame of the band makes nothing, and the Lite tier's frames cost less than Full's.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ChannelWipeTest {
    private static final String[] NAMES = {"Kestrel One", "Harbour One", "Lumen Cinema", "Meadow Life", "Northfield News", "Orchard Comedy"};
    private ActivityController<TvActivity> tv;
    private Context made;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (made != null) MadeUpGuide.unload(made);
        tv = null;
        made = null;
        Exec.inline = false;
        Motion.force(false);
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** A key pressed (down and up) with no time passing. */
    private static void tap(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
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
        idle(2000);
        return a;
    }

    @Test public void theGateGivesOneBandThenNoneWhileZappingThenOneShortBand() {
        ChannelWipe.Gate g = new ChannelWipe.Gate();
        assertEquals(ChannelWipe.BAND, g.changed(10_000));
        assertEquals("nothing to settle after a single change", ChannelWipe.NONE, g.settled(10_000 + ChannelWipe.SETTLE_MS));
        // Zapping: the first change after a quiet spell has its band; four quick steps after it, none.
        assertEquals(ChannelWipe.BAND, g.changed(20_000));
        for (int i = 1; i <= 4; i++) assertEquals(ChannelWipe.NONE, g.changed(20_000 + i * 120));
        assertEquals(ChannelWipe.NONE, g.changed(20_000 + 5 * 120 - ChannelWipe.ZAP_GAP - 1 + ChannelWipe.ZAP_GAP));
        long last = 20_000 + 5 * 120 - 1;
        assertEquals("not settled yet", ChannelWipe.NONE, g.settled(last + ChannelWipe.SETTLE_MS - 1));
        assertEquals(ChannelWipe.SHORT, g.settled(last + ChannelWipe.SETTLE_MS));
        assertEquals("once", ChannelWipe.NONE, g.settled(last + 2 * ChannelWipe.SETTLE_MS));
        // A change long after: the whole band again.
        assertEquals(ChannelWipe.BAND, g.changed(last + 5_000));
        // The mock-up's path and timing: off the left at the start, off the right at the end, eased in and out.
        assertEquals(ChannelWipe.FROM_X, ChannelWipe.bandX(0f), 0.01f);
        assertEquals(ChannelWipe.TO_X, ChannelWipe.bandX(1f), 0.01f);
        assertEquals((ChannelWipe.FROM_X + ChannelWipe.TO_X) / 2f, ChannelWipe.bandX(0.5f), 1f);
        assertTrue("slow to start", ChannelWipe.bandX(0.1f) - ChannelWipe.FROM_X < (ChannelWipe.TO_X - ChannelWipe.FROM_X) * 0.05f);
        assertEquals(550, ChannelWipe.WIPE_MS);
        assertEquals(440, ChannelWipe.cardDelay(ChannelWipe.BAND, false));
        assertEquals(0, ChannelWipe.cardDelay(ChannelWipe.SHORT, false));
    }

    @Test public void aSingleChangeGetsTheBandTheStreamAlreadyStarted() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        assertTrue(a.top() instanceof LiveScreen);
        ChannelWipe wipe = (ChannelWipe) field(a.top(), "wipe");
        int bands = wipe.bands;
        String was = playing(a);
        tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
        // At once, before any time passes: the new channel is playing and the band has started over it.
        assertNotEquals(was, playing(a));
        assertEquals(bands + 1, wipe.bands);
        assertTrue(wipe.running());
        assertEquals(View.VISIBLE, wipe.getVisibility());
        assertEquals("the card comes up as it always does", LiveScreen.BANNER, (int) (Integer) field(a.top(), "mode"));
        idle(3000);
        assertEquals("no short band after a single change", 0, wipe.shorts);
    }

    @Test public void zappingShowsNoBandPerStepOnlyOneShortBandWhereItLands() throws Exception {
        List<Channel> ch = new ArrayList<>();
        TvActivity a = open(ch);
        ChannelWipe wipe = (ChannelWipe) field(a.top(), "wipe");
        idle(3000);
        int bands = wipe.bands, shorts = wipe.shorts;
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            tap(a, KeyEvent.KEYCODE_DPAD_DOWN);
            seen.add(playing(a));
            idle(150);
        }
        assertEquals("each step changed channel at once", 4, new java.util.HashSet<>(seen).size());
        assertEquals("only the first step's band (let go as the zapping began)", bands + 1, wipe.bands);
        assertEquals(shorts, wipe.shorts);
        idle(ChannelWipe.SETTLE_MS + 100);
        assertEquals("one short band where it landed", shorts + 1, wipe.shorts);
        assertEquals(bands + 1, wipe.bands);
        idle(3000);
        assertEquals(shorts + 1, wipe.shorts);
    }

    /** A canvas that only notes words drawn. */
    private static final class Words extends Canvas {
        int words;

        Words(Bitmap b) {
            super(b);
        }

        @Override public void drawText(String t, float x, float y, Paint p) {
            words++;
        }

        @Override public void drawText(String t, int s, int e, float x, float y, Paint p) {
            words++;
        }

        @Override public void drawText(CharSequence t, int s, int e, float x, float y, Paint p) {
            words++;
        }

        @Override public void drawText(char[] t, int i, int n, float x, float y, Paint p) {
            words++;
        }

        @Override public void drawTextRun(char[] t, int i, int n, int cs, int cc, float x, float y, boolean rtl, Paint p) {
            words++;
        }

        @Override public void drawTextRun(CharSequence t, int s, int e, int cs, int ce, float x, float y, boolean rtl, Paint p) {
            words++;
        }
    }

    private static ChannelWipe laidOut(Context c) {
        ChannelWipe w = new ChannelWipe(c);
        int bw = Math.round(Ui.f(ChannelWipe.BAND_W));
        w.measure(View.MeasureSpec.makeMeasureSpec(bw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        w.layout(0, 0, bw, 1080);
        return w;
    }

    private static Channel channel() {
        return new Channel("k:900", "Northfield News", "News", "", "http://provider.example/live/9.ts", "", null, null, 104);
    }

    @Test public void noNumberAndNoNameAreDrawn() {
        Context c = RuntimeEnvironment.getApplication();
        ChannelWipe w = laidOut(c);
        Bitmap b = Bitmap.createBitmap(w.getWidth(), 1080, Bitmap.Config.ARGB_8888);
        for (boolean lite : new boolean[]{false, true}) {
            for (long t = 0; t <= ChannelWipe.WIPE_MS; t += 110) {
                w.previewAt(channel(), t, lite);
                Words words = new Words(b);
                w.draw(words);
                assertEquals("no words at " + t + " ms (lite " + lite + ")", 0, words.words);
            }
        }
        // The band and its white tile are drawn (Full, its middle): colour at the tile's edge, white inside it.
        w.previewAt(channel(), 250, false);
        b.eraseColor(0);
        w.draw(new Canvas(b));
        int mid = b.getPixel(w.getWidth() / 2 + 80, 540);
        assertEquals("white tile", 0xFFFFFFFF, mid);
        assertTrue("the band's colour beside the tile", (b.getPixel(w.getWidth() / 2 + 170, 540) >>> 24) == 0xFF);
        assertTrue("clear at its left edge", (b.getPixel(1, 540) >>> 24) < 0x10);
        b.recycle();
    }

    @Test public void framesMakeNothingAndLiteCostsLess() {
        Context c = RuntimeEnvironment.getApplication();
        double[] perFrame = new double[2];
        int[] layered = new int[2];
        for (int tier = 0; tier < 2; tier++) {
            boolean lite = tier == 1;
            ChannelWipe w = laidOut(c);
            Channel ch = channel();
            FrameMeter.Counting canvas = new FrameMeter.Counting(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
            canvas.areas = true;
            // Warm: the first frame (its shadow and picture looked up).
            w.previewAt(ch, 0, lite);
            w.draw(canvas);
            long ms = lite ? ChannelWipe.LITE_MS : ChannelWipe.WIPE_MS;
            int frames = 0;
            double area = 0;
            long bytes = 0;
            for (long t = 16; t < ms; t += 16) {
                w.previewAt(ch, t, lite);
                canvas.reset();
                long before = FrameMeter.allocated();
                w.draw(canvas);
                bytes += FrameMeter.allocated() - before;
                // Full: the band is a layer moved (its whole size composited each frame); Lite: what is drawn.
                area += lite ? canvas.area : (double) w.getWidth() * w.getHeight();
                frames++;
            }
            assertTrue("next to nothing made a frame (lite " + lite + "): " + bytes, bytes / frames <= FrameCostTest.MEAN_BYTES);
            perFrame[tier] = area / frames / FrameMeter.SCREEN;
            layered[tier] = frames;
            System.out.println("T1 " + (lite ? "Lite" : "Full") + ": " + frames + " frames, " + String.format(java.util.Locale.UK, "%.2f", perFrame[tier])
                    + " screens of fill a frame");
        }
        assertTrue("Lite fills less a frame: " + perFrame[1] + " vs " + perFrame[0], perFrame[1] < perFrame[0] * 0.8);
        // And over the whole change, about half: no 720 x 1080 layer made and swept for it.
        assertTrue("Lite's whole fill", perFrame[1] * layered[1] < perFrame[0] * layered[0] * 0.6);
        assertTrue("and for fewer frames", layered[1] < layered[0]);
        ChannelWipe w = laidOut(c);
        w.previewAt(channel(), 100, true);
        assertFalse("Lite draws without its own layer", w.hasOverlappingRendering());
        w.previewAt(channel(), 100, false);
        assertTrue("Full's band is one layer", w.hasOverlappingRendering());
    }

    /** Previews (PREVIEW_OUT set): a few frames of the band over a made-up picture, Full and Lite. */
    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        Context c = RuntimeEnvironment.getApplication();
        ChannelWipe w = laidOut(c);
        Paint pic = new Paint();
        pic.setShader(new android.graphics.LinearGradient(0, 0, 1920, 1080, 0xFF0B1636, 0xFF2D7A44, android.graphics.Shader.TileMode.CLAMP));
        for (boolean lite : new boolean[]{false, true}) {
            for (long t : new long[]{60, 160, 260, 360, 460}) {
                Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(b);
                cv.drawRect(0, 0, 1920, 1080, pic);
                w.previewAt(channel(), t, lite);
                cv.save();
                cv.translate(w.getTranslationX(), 0);
                w.draw(cv);
                cv.restore();
                try (FileOutputStream f = new FileOutputStream(new File(out, "t1-" + (lite ? "lite" : "full") + "-" + t + "ms.png"))) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, f);
                }
                b.recycle();
            }
        }
    }
}
