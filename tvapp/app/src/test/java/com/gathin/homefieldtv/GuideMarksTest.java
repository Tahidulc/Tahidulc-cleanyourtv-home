package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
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
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The TV guide's programme panel with the live card's format marks (the family: "implement the same quality, HDR boxes
 * etc on the tv guide"): one mark a box, all the same size, from what the channel's name says (or what really plays on
 * the channel playing), under what the programme is about and inside the panel; and the guide's top (the family: "where
 * it has the date and time in yellow, get rid of this and just put the date and time in the top right"): no amber date
 * at the left of the times, the date beside the clock at the top right, clear of the tab bar.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GuideMarksTest {
    /** A box's width at the live card's height: 78 at 30 high, the same shape at the compact card's 26. */
    private static final float BOX_W = 78f * InfoCard.BADGE_H / 30f;

    /** Invented channels, as a playlist names them. */
    static final String[] NAMES = {"Lantern Cinema UHD HDR10", "Harbour News HD", "Meadow Sport 4K DV 50FPS Atmos", "Orchard Plain",
            "Copper Films FHD HLG 5.1"};

    private Context app;
    private org.robolectric.android.controller.ActivityController<TvActivity> tv;
    private TvActivity a;
    private View root;
    private Bitmap screen;
    private GuideScreen guide;

    @After public void after() {
        com.gathin.homefieldtv.prefs.Look.qualityNames = false;
        if (tv != null) tv.pause().stop().destroy();
        tv = null;
        Exec.inline = false;
        GuideScreen.forgetList();
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
    }

    // ---- what a channel's name says ----------------------------------------------------------------------------------

    @Test public void theQualityAsItsLinesOrItsName() {
        // Lines (as it comes): the real height, the usual one within a few lines of it, interlaced as said.
        assertEquals("1080p", FormatMarks.quality("FHD", 1080, false, false));
        assertEquals("1080p", FormatMarks.quality("FHD", 1088, false, false));
        assertEquals("1080i", FormatMarks.quality("FHD", 1080, true, false));
        assertEquals("720p", FormatMarks.quality("HD", 720, false, false));
        assertEquals("576p", FormatMarks.quality("SD", 576, false, false));
        assertEquals("480p", FormatMarks.quality("SD", 480, false, false));
        assertEquals("2160p", FormatMarks.quality("UHD", 2160, false, false));
        assertEquals("1600p", FormatMarks.quality("UHD", 1600, false, false));
        assertEquals("an odd one its own", "800p", FormatMarks.quality("HD", 800, false, false));
        assertEquals("900p", FormatMarks.quality("FHD", 900, false, false));
        // Only what's declared: FHD 1080p, HD 720p, SD 576p, UHD and 4K 2160p.
        assertEquals("1080p", FormatMarks.quality("FHD", 0, false, false));
        assertEquals("720p", FormatMarks.quality("HD", 0, false, false));
        assertEquals("576p", FormatMarks.quality("SD", 0, false, false));
        assertEquals("2160p", FormatMarks.quality("4K", 0, false, false));
        assertEquals("2160p", FormatMarks.quality("4K UHD", 0, false, false));
        // Names (one choice for all): UHD for 4K (any height from 1800), FHD, HD, SD; the film player's words too.
        assertEquals("FHD", FormatMarks.quality("FHD", 1080, false, true));
        assertEquals("SD", FormatMarks.quality("SD", 576, false, true));
        assertEquals("UHD", FormatMarks.quality("UHD", 2160, false, true));
        assertEquals("UHD", FormatMarks.quality("4K UHD", 2160, false, true));
        assertEquals("UHD", FormatMarks.quality("4K", 0, false, true));
        assertEquals("UHD", FormatMarks.quality("UHD", 1600, false, true));
        assertEquals("FHD", FormatMarks.quality("1080p", 0, false, true));
        assertEquals("HD", FormatMarks.quality("720p", 0, false, true));
        assertEquals("HD", FormatMarks.quality("HD", 720, false, true));
        // From the stream's tracks (TrackFormats) and the channel's name, as Settings has it.
        assertEquals(800, TrackFormats.lines(1422, 800));
        assertEquals(2160, TrackFormats.lines(3840, 1608));
        List<String> out = new ArrayList<>();
        com.gathin.homefieldtv.prefs.Look.qualityNames = true;
        FormatMarks.fromName("Harbour News FHD", 0, out);
        assertEquals(Arrays.asList("FHD"), out);
        FormatMarks.fromName("Lantern 4K", 0, out);
        assertEquals("a plain UHD box, as FHD's and HD's", Arrays.asList("UHD"), out);
        assertEquals("[text:UHD]", FormatMarks.pieces("UHD").toString());
        // The stream's own tracks: 3840 x 2160 UHD, 1920 x 1080 FHD with names; 2160p and 1080p with lines.
        androidx.media3.common.Format uhd = new androidx.media3.common.Format.Builder().setSampleMimeType("video/hevc").setWidth(3840)
                .setHeight(2160).build();
        androidx.media3.common.Format fhd = new androidx.media3.common.Format.Builder().setSampleMimeType("video/avc").setWidth(1920)
                .setHeight(1080).build();
        assertEquals("UHD", TrackFormats.badges(uhd, 0, 0, null, "", 0, false, false).get(0));
        assertEquals("FHD", TrackFormats.badges(fhd, 0, 0, null, "", 0, false, false).get(0));
        assertEquals("UHD", TrackFormats.read(uhd, 0, 0, null, "", 0, 0, null).quality);
        com.gathin.homefieldtv.prefs.Look.qualityNames = false;
        assertEquals("2160p", TrackFormats.badges(uhd, 0, 0, null, "", 0, false, false).get(0));
        assertEquals("1080p", TrackFormats.badges(fhd, 0, 0, null, "", 0, false, false).get(0));
        assertEquals("2160p", TrackFormats.read(uhd, 0, 0, null, "", 0, 0, null).quality);
        FormatMarks.fromName("Orchard SD", 0, out);
        assertEquals(Arrays.asList("576p"), out);
        FormatMarks.fromName("Copper 1080i", 0, out);
        assertEquals(Arrays.asList("1080i"), out);
        // Kept, and the two old choices made one: either on names, names.
        Context c = RuntimeEnvironment.getApplication();
        android.content.SharedPreferences look = c.getSharedPreferences("look", Context.MODE_PRIVATE);
        look.edit().clear().putBoolean("uhd_names", false).putBoolean("hd_names", true).apply();
        com.gathin.homefieldtv.prefs.Look.load(c);
        assertTrue("HD's names chosen before: names", com.gathin.homefieldtv.prefs.Look.qualityNames);
        look.edit().clear().putBoolean("uhd_names", true).apply();
        com.gathin.homefieldtv.prefs.Look.load(c);
        assertTrue("4K's names chosen before: names", com.gathin.homefieldtv.prefs.Look.qualityNames);
        look.edit().clear().apply();
        com.gathin.homefieldtv.prefs.Look.load(c);
        assertFalse("neither: lines", com.gathin.homefieldtv.prefs.Look.qualityNames);
        com.gathin.homefieldtv.prefs.Look.setQualityNames(c, true);
        assertFalse("the old two let go", look.contains("hd_names") || look.contains("uhd_names"));
        com.gathin.homefieldtv.prefs.Look.qualityNames = false;
        com.gathin.homefieldtv.prefs.Look.load(c);
        assertTrue(com.gathin.homefieldtv.prefs.Look.qualityNames);
        com.gathin.homefieldtv.prefs.Look.setQualityNames(c, false);
        // Every box the same tight size, 8 apart; the words fit inside it whole.
        FormatMarks.Style st = new FormatMarks.Style(InfoCard.BADGE_H, Look07.L1, InfoCard.BADGE_LINE);
        for (String w : new String[]{"2160p", "1080p", "1080i", "576p", "HDR10+", "DV", "50 FPS", "ATMOS", "DD+", "5.1", "AD", "S"}) {
            assertEquals(w, BOX_W, FormatMarks.width(FormatMarks.pieces(w).get(0), st) / Ui.s, 0.5f);
        }
        assertEquals(8f * InfoCard.BADGE_H / 30f, st.gap, 0.01f);
        assertEquals("[text:2160p]", FormatMarks.pieces("2160p").toString());
        // The long logos (over 4:1) as their mark and a word at the words' size, whole in the box: never a squashed
        // wordmark. Dolby Vision and Atmos at full size; HDR10+ at most a touch smaller.
        Context ctx = RuntimeEnvironment.getApplication();
        for (String logo : new String[]{"DOLBY VISION", "DOLBY ATMOS", "HDR10", "HDR10+"}) {
            android.graphics.Bitmap b = com.gathin.broadcast.Outfit.format(ctx, logo);
            assertTrue(logo + " is long", b.getWidth() > FormatMarks.LONG * b.getHeight());
            assertFalse(FormatMarks.word(logo).isEmpty());
        }
        assertEquals("VISION", FormatMarks.word("DOLBY VISION"));
        assertEquals("ATMOS", FormatMarks.word("DOLBY ATMOS"));
        assertEquals(null, FormatMarks.word("DOLBY"));
        float bw = 78f * Ui.s, bh = 30f * Ui.s;
        for (String logo : new String[]{"DOLBY VISION", "DOLBY ATMOS"}) {
            float[] l = FormatMarks.iconWordLayout(logo, FormatMarks.word(logo), bw, bh, st.word);
            assertEquals(logo + ": the double D 17 tall", 17f * Ui.s, l[0], 0.5f);
            assertEquals(logo + ": at full size", 1f, l[3], 0.001f);
            assertEquals(logo + ": the words' size", st.text.getTextSize(), st.word.getTextSize(), 0.01f);
        }
        float[] plus = FormatMarks.iconWordLayout("HDR10+", "HDR10+", bw, bh, st.word);
        assertTrue("HDR10+ near full size: " + plus[3], plus[3] >= 0.85f);
        assertEquals("[text:1080i]", FormatMarks.pieces("1080i").toString());
        assertTrue("50 FPS fits", st.text.measureText("50 FPS") <= (78f - 14f) * Ui.s);
        assertTrue("2160p fits", st.text.measureText("2160p") <= (78f - 14f) * Ui.s);
    }

    @Test public void theMarksAChannelsNameSays() {
        List<String> out = new ArrayList<>();
        FormatMarks.fromName("UK: Sky Cinema UHD HDR", 0, out);
        assertEquals(Arrays.asList("2160p", "HDR"), out);
        FormatMarks.fromName(NAMES[0], 0, out);
        assertEquals(Arrays.asList("2160p", "HDR10"), out);
        FormatMarks.fromName(NAMES[2], 0, out);
        assertEquals(Arrays.asList("2160p", "DV", "50 FPS", "ATMOS"), out);
        FormatMarks.fromName(NAMES[4], 25, out);
        assertEquals(Arrays.asList("1080p", "HLG", "25 FPS", "5.1"), out);
        FormatMarks.fromName("Kids HDR10+ 2160p", 0, out);
        assertEquals(Arrays.asList("2160p", "HDR10+"), out);
        FormatMarks.fromName(NAMES[1], 50, out);
        assertEquals(Arrays.asList("720p", "50 FPS"), out);
        FormatMarks.fromName(NAMES[3], 0, out);
        assertTrue(out.isEmpty());
        FormatMarks.fromName(null, 0, out);
        assertTrue(out.isEmpty());
        // Each one box (Dolby Vision's and Atmos's their logos), as the live card draws them.
        assertEquals("[logo:DOLBY VISION]", FormatMarks.pieces("DV").toString());
        assertEquals("[text:UHD]", FormatMarks.pieces("UHD").toString());
    }

    // ---- the guide -------------------------------------------------------------------------------------------------------

    private void open() {
        app = RuntimeEnvironment.getApplication();
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half - 2 * half;
        List<Channel> chans = new ArrayList<>();
        Map<String, Guide.Schedule> guideOf = new HashMap<>();
        for (int i = 0; i < NAMES.length; i++) {
            Channel ch = new Channel("m:" + (7000 + i), NAMES[i], "Entertainment", "", "http://provider.invalid/live/" + i + ".ts", "", null, null,
                    100 + i);
            chans.add(ch);
            long[] st = new long[10], en = new long[10];
            for (int k = 0; k < 10; k++) {
                st[k] = from + k * half;
                en[k] = st[k] + half;
            }
            guideOf.put(ch.key, MadeUpGuide.schedule(st, en));
        }
        Library.get(app).useForPreview(chans, guideOf);
        Exec.inline = true;
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        a = tv.get();
        idle();
        a.fromHome(new GuideScreen(a, null));
        idle();
        if (a.tabs().active()) a.tabs().leave();
        idle();
        guide = (GuideScreen) a.top();
        root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        screen = Bitmap.createBitmap(FrameMeter.W, FrameMeter.H, Bitmap.Config.ARGB_8888);
        frame();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void frame() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        FrameMeter.layout(root);
        screen.eraseColor(0xFF000000);
        root.draw(new Canvas(screen));
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 30, KeyEvent.ACTION_UP, code, 0));
    }

    /** Goes to the channel named name (Down from the top). */
    private void focus(String name) {
        for (int k = 0; k < NAMES.length && !name.equals(guide.focusedChannel().name); k++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        for (int k = 0; k < NAMES.length && !name.equals(guide.focusedChannel().name); k++) press(KeyEvent.KEYCODE_DPAD_UP);
        idle();
        frame();
        assertEquals(name, guide.focusedChannel().name);
    }

    /**
     * What the panel should show for a channel: what really plays on the one playing, else what it played as before
     * (remembered), else what its name says (ChannelMarks, the info card's rule).
     */
    private List<String> expected(Channel c) {
        Channel playing = a.live.channel();
        List<String> out = new ArrayList<>();
        if (playing != null && playing.key.equals(c.key) && a.live.formats().known()) out.addAll(a.live.badges());
        if (out.isEmpty()) out.addAll(ChannelMarks.remembered(app, c.key));
        if (out.isEmpty()) FormatMarks.fromName(c.name, FrameRates.of(app, c), out);
        return out;
    }

    @Test public void thePanelShowsTheLiveCardsMarks() {
        open();
        GuideBand band = guide.previewBand();
        for (String name : NAMES) {
            focus(name);
            Channel c = guide.focusedChannel();
            List<String> want = expected(c);
            assertEquals(name, want, band.previewMarks());
            // Worked out once: the same list, frame after frame.
            assertSame(band.previewMarks(), band.previewMarks());
            RectF m = band.marksAt;
            if (want.isEmpty()) {
                assertTrue(name + ": no row", m.isEmpty());
                continue;
            }
            assertFalse(name + ": its row drawn", m.isEmpty());
            // The live card's size and look: 30 high, smoked glass, each box as wide as what it holds, 6 apart; inside
            // the panel, from the words' left.
            assertEquals(InfoCard.BADGE_H, m.height() / Ui.s, 0.5f);
            assertEquals(GuideBand.TEXT_X, m.left / Ui.s, 0.5f);
            assertTrue(name + ": in the panel (" + m + ")", m.bottom / Ui.s <= GuideBand.CARD_B - GuideBand.MARKS_FOOT + 0.5f);
            assertTrue(name + ": under its line", m.top / Ui.s > GuideBand.TITLE_Y + 33.5f);
            FormatMarks.Style smoked = FormatMarks.Style.smoked(InfoCard.BADGE_H, Look07.L1);
            float boxes = FormatMarks.width(app, want, smoked);
            assertEquals(name, boxes, m.width(), 1f);
            // Its first pane's bright rim is on the screen (light along its top edge, past the corner), and the pane
            // under it is dark glass.
            int lit = 0, dark = 0;
            for (int x = Math.round(m.left + 12); x < Math.round(m.left + 40); x++) {
                int best = 0;
                for (int y = (int) Math.floor(m.top); y <= (int) Math.floor(m.top) + 1; y++) {
                    int p = screen.getPixel(x, y);
                    best = Math.max(best, Math.min((p >> 16) & 0xFF, Math.min((p >> 8) & 0xFF, p & 0xFF)));
                }
                if (best > 0x48) lit++;        // (the rim may fall across two rows of pixels, half its light in each)
                int q = screen.getPixel(x, Math.round(m.bottom - 4));
                if (Math.max((q >> 16) & 0xFF, Math.max((q >> 8) & 0xFF, q & 0xFF)) < 0x40) dark++;
            }
            assertTrue(name + ": the first pane's rim (" + lit + " of 28; top " + m.top + ", "
                    + Integer.toHexString(screen.getPixel(Math.round(m.left + 20), (int) Math.floor(m.top))) + " "
                    + Integer.toHexString(screen.getPixel(Math.round(m.left + 20), (int) Math.floor(m.top) + 1)) + ")", lit >= 20);
            assertTrue(name + ": the first pane's dark glass (" + dark + ")", dark >= 20);
        }
        // A channel with UHD and HDR in its name has both boxes.
        focus(NAMES[0]);
        if (!NAMES[0].equals(a.live.channel() == null ? "" : a.live.channel().name)) {
            assertEquals(Arrays.asList("2160p", "HDR10"), band.previewMarks());
        }
    }

    @Test public void noAmberDateAtTheLeftOfTheTimes() {
        open();
        int amber = 0;
        for (int y = 470; y < 520; y++) {
            for (int x = 80; x < 500; x++) {
                int p = screen.getPixel(x, y);
                int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                if (r > 180 && g > 110 && g < 210 && b < 120 && r - b > 90) amber++;
            }
        }
        assertEquals("amber pixels where the date was", 0, amber);
    }

    @Test public void theDateBesideTheClock() {
        open();
        TabBar bar = a.tabs();
        long now = System.currentTimeMillis();
        String date = bar.dateShown();
        assertFalse("a date shown", date.isEmpty());
        assertTrue(date, date.equals(Ui.shortDate(now, true)) || date.equals(Ui.shortDate(now, false)));
        String clock = Ui.cornerClock(now);
        assertTrue(bar.clockShown(), bar.clockShown().startsWith(date) && bar.clockShown().endsWith(clock));
        float[] at = bar.clockPlace();
        assertEquals("ending where the clock ends", (1920f - Look07.CLOCK_RIGHT) * Ui.s, at[1], 1f);
        assertTrue("clear of the tab bar (" + at[0] + ", " + at[2] + ")", at[0] >= at[2] + TabBar.DATE_ROOM * Ui.s - 0.5f);
        // Above the guide's own top (the shelves' header and its pills begin at 150).
        assertTrue(Look07.CLOCK_TOP + 31f < 150f);
        // Not on other pages: Home's clock alone.
        a.tabs().follow(new Screen(a) {
            @Override View build() {
                return new View(a);
            }

            @Override boolean shell() {
                return true;
            }
        });
        frame();
        assertEquals("", a.tabs().dateShown());
        assertEquals(clock, a.tabs().clockShown());
    }
}
