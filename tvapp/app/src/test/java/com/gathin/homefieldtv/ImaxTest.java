package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.prefs.Imax;
import com.gathin.homefieldtv.prefs.Picture;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** IMAX: the crop maths, the look for bars baked into the video, the memory per film or series, the change over 300 ms. */
public class ImaxTest {
    private static final float WIDE = 16f / 9f;

    // ---- the crop maths ------------------------------------------------------------------------------------------------

    @Test public void aScopeFilmOnA169TvHasItsSidesTrimmedToTheFrame() {
        // 2.39:1 stream (the video itself is as wide as the film) on 1920 x 1080: the frame is 1.90:1, 1920 x 1011.
        Imax.Layout l = Imax.layout(false, 2.39f, 2.39f, 1920, 1080);
        assertEquals(1920, l.frameW);
        assertEquals(1011, l.frameH);
        // The film fills the frame's height; the sides past the frame are cut.
        assertEquals(1011, l.videoH, 1);
        assertEquals(2416, l.videoW, 2);
        assertEquals(1920f / 2416f, l.shownW, 0.002f);
        assertEquals(1f, l.shownH, 0.001f);
    }

    @Test public void aFilmLetterboxedInsideA169FrameIsZoomedPastItsBars() {
        // The same film with its bars baked into a 16:9 video: the video is grown so its picture (2.39) fills the frame.
        Imax.Layout l = Imax.layout(false, WIDE, 2.39f, 1920, 1080);
        assertEquals(2416, l.videoW, 2);
        assertEquals(2416 / WIDE, l.videoH, 2f);
        // Without the bars known it would only be a 16:9 picture grown to the frame's width (a little off its top and bottom).
        Imax.Layout n = Imax.layout(false, WIDE, 0f, 1920, 1080);
        assertEquals(1920, n.videoW);
        assertEquals(1011f / 1080f, n.shownH, 0.002f);
    }

    @Test public void aWideScreenFilmShownAt185LosesLittle() {
        Imax.Layout l = Imax.layout(false, 1.85f, 1.85f, 1920, 1080);
        assertEquals(1920, l.videoW);
        assertEquals(1f, l.shownW, 0.001f);
        assertEquals(1011f / (1920f / 1.85f), l.shownH, 0.002f);
        assertTrue(l.shownH > 0.97f);
    }

    @Test public void aSixteenNineProgrammeLosesAFewPercentOfItsTopAndBottom() {
        Imax.Layout l = Imax.layout(false, WIDE, WIDE, 1920, 1080);
        assertEquals(1920, l.videoW);
        assertEquals(1080, l.videoH);
        assertEquals(1011f / 1080f, l.shownH, 0.002f);
        assertEquals(1f, l.shownW, 0f);
    }

    @Test public void aFourThreeProgrammeIsLeftWhole() {
        Imax.Layout l = Imax.layout(false, 4f / 3f, 4f / 3f, 1920, 1080);
        // Fitted inside the 1.90 frame: nothing cut, bars at the sides.
        assertEquals(1011, l.videoH);
        assertEquals(1348, l.videoW, 1);
        assertEquals(1f, l.shownW, 0f);
        assertEquals(1f, l.shownH, 0f);
    }

    @Test public void imaxFullFillsTheWholeScreen() {
        Imax.Layout l = Imax.layout(true, 2.39f, 2.39f, 1920, 1080);
        assertEquals(1920, l.frameW);
        assertEquals(1080, l.frameH);
        assertEquals(1080, l.videoH);
        assertEquals(1080 * 2.39f, l.videoW, 2f);
        assertEquals(1920f / (1080 * 2.39f), l.shownW, 0.002f);
        // A 16:9 programme fills it exactly.
        Imax.Layout s = Imax.layout(true, WIDE, WIDE, 1920, 1080);
        assertEquals(1920, s.videoW);
        assertEquals(1f, s.shownH, 0.001f);
    }

    @Test public void onATwentyByNineScreen() {
        // 2400 x 1080: IMAX is 1.90:1 inside it (side bars); IMAX Full fills the screen.
        Imax.Layout l = Imax.layout(false, 2.39f, 2.39f, 2400, 1080);
        assertEquals(1080, l.frameH);
        assertEquals(2052, l.frameW);
        Imax.Layout f = Imax.layout(true, 2.39f, 2.39f, 2400, 1080);
        assertEquals(2400, f.frameW);
        // 2.39 is wider than 2.22: the film's height fills the screen, its sides are trimmed.
        assertEquals(1080, f.videoH);
        assertEquals(2400f / (1080 * 2.39f), f.shownW, 0.002f);
        // A 16:9 programme filling a 20:9 screen would lose a fifth of its height: grown only so far, side bars remain.
        Imax.Layout s = Imax.layout(true, WIDE, WIDE, 2400, 1080);
        assertEquals(1080f / (1080 * 1.15f), s.shownH, 0.002f);
        assertTrue(s.videoW < 2400);
        assertEquals(1f, s.shownW, 0f);
        // 4:3 is left whole there too.
        Imax.Layout q = Imax.layout(true, 4f / 3f, 4f / 3f, 2400, 1080);
        assertEquals(1080, q.videoH);
        assertEquals(1f, q.shownH, 0f);
    }

    @Test public void theFrameAlone() {
        assertArrayEquals(new int[]{1920, 1011}, Imax.frame(false, 1920, 1080));
        assertArrayEquals(new int[]{1920, 1080}, Imax.frame(true, 1920, 1080));
        assertArrayEquals(new int[]{2052, 1080}, Imax.frame(false, 2400, 1080));
    }

    @Test public void theShapeNotKnownYetStaysAsItIs() {
        Imax.Layout l = Imax.layout(false, 0f, 0f, 1920, 1080);
        assertEquals(1920, l.videoW);
        assertEquals(1011, l.videoH);
        assertArrayEquals(new int[]{0, 0, 1920, 1080}, Picture.place(PlayerPrefs.IMAX, 0, 0, 0, 0, 1920, 1080));
    }

    @Test public void pictureAsksImaxForItsShapes() {
        // 1920 x 1080 video with a 2.39 picture inside: placed 2416 wide, in the middle.
        int[] p = Picture.place(PlayerPrefs.IMAX, 1920, 1080, 2.39f, 0, 0, 1920, 1080);
        assertEquals(2416, p[2], 2);
        assertEquals((1920 - p[2]) / 2, p[0]);
        assertEquals((1080 - p[3]) / 2, p[1]);
        // The other shapes are where they were.
        assertArrayEquals(new int[]{0, 131, 1920, 817}, Picture.place(PlayerPrefs.CINEMA, 1920, 1080, 2.39f, 0, 0, 1920, 1080));
        assertTrue(PlayerPrefs.isImax(PlayerPrefs.IMAX));
        assertTrue(PlayerPrefs.isImax(PlayerPrefs.IMAX_FULL));
        assertFalse(PlayerPrefs.isImax(PlayerPrefs.ZOOM));
        assertEquals("IMAX", PlayerPrefs.ASPECT_NAMES[PlayerPrefs.IMAX]);
        assertEquals("IMAX Full", PlayerPrefs.ASPECT_NAMES[PlayerPrefs.IMAX_FULL]);
        assertTrue(PlayerPrefs.ASPECT_ABOUT[PlayerPrefs.IMAX].contains("can't add picture that was never filmed"));
    }

    // ---- bars baked into the video ---------------------------------------------------------------------------------------

    /** A synthetic frame w by h: a lit picture between bars of the given height over and under (a touch of noise in them). */
    private static int[] frame(int w, int h, int bar) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (y < bar || y >= h - bar) px[y * w + x] = 0xFF000000 | ((x * 7 + y) % 5) * 0x010101;
                else px[y * w + x] = 0xFF000000 | (60 + (x * 3 + y * 5) % 150) * 0x010101;
            }
        }
        return px;
    }

    @Test public void barsAreFoundOnASyntheticFrame() {
        // 2.39:1 inside 16:9: (1 - 1.778 / 2.39) / 2 of 108 rows is about 14.
        int[] b = Imax.bars(frame(192, 108, 14), 192, 108);
        assertNotNull(b);
        assertArrayEquals(new int[]{14, 14}, b);
        assertArrayEquals(new int[]{0, 0}, Imax.bars(frame(192, 108, 0), 192, 108));
    }

    @Test public void aDarkSceneSaysNothing() {
        int[] dark = new int[192 * 108];
        java.util.Arrays.fill(dark, 0xFF040404);
        assertNull(Imax.bars(dark, 192, 108));
        // A scene lit only in a small corner is as good as dark.
        int[] corner = frame(192, 108, 14);
        for (int y = 0; y < 108; y++) for (int x = 0; x < 192; x++) if (y > 30) corner[y * 192 + x] = 0xFF050505;
        assertNull(Imax.bars(corner, 192, 108));
        assertNull(Imax.bars(null, 192, 108));
        assertNull(Imax.bars(new int[10], 192, 108));
    }

    @Test public void threeLooksThatAgreeGiveTheFilmsShape() {
        Imax.Tracker t = new Imax.Tracker(WIDE);
        assertEquals(WIDE, t.add(Imax.bars(frame(192, 108, 14), 192, 108), 108), 0.001f);
        assertEquals(WIDE, t.add(Imax.bars(frame(192, 108, 14), 192, 108), 108), 0.001f);
        assertEquals(2.39f, t.add(Imax.bars(frame(192, 108, 14), 192, 108), 108), 0.001f);
        // Layout then zooms past them to 1.90 and fills the frame.
        Imax.Layout l = Imax.layout(false, WIDE, t.shape(), 1920, 1080);
        assertEquals(1f, l.shownH, 0.001f);
        assertEquals(1920f / 2416f, l.shownW, 0.002f);
    }

    @Test public void aDarkSceneInTheMiddleDoesNotZoomTooFar() {
        // A film with 1.85 bars (2 rows each of 108) whose second look is a dark scene with 20 dark rows: the smallest counts.
        Imax.Tracker t = new Imax.Tracker(WIDE);
        t.add(Imax.bars(frame(192, 108, 2), 192, 108), 108);
        t.add(Imax.bars(frame(192, 108, 20), 192, 108), 108);
        float c = t.add(Imax.bars(frame(192, 108, 2), 192, 108), 108);
        assertEquals(1.85f, c, 0.001f);
    }

    @Test public void noBarsMeansTheVideosOwnShape() {
        Imax.Tracker t = new Imax.Tracker(WIDE);
        for (int i = 0; i < 4; i++) t.add(Imax.bars(frame(192, 108, 0), 192, 108), 108);
        assertEquals(WIDE, t.shape(), 0.0001f);
        // Looks that said nothing (dark) never count.
        Imax.Tracker d = new Imax.Tracker(WIDE);
        for (int i = 0; i < 5; i++) d.add(null, 108);
        assertEquals(WIDE, d.shape(), 0.0001f);
        // A few rows of bars (letterbox noise) are not a film shape.
        Imax.Tracker n = new Imax.Tracker(WIDE);
        for (int i = 0; i < 3; i++) n.add(new int[]{1, 1}, 108);
        assertEquals(WIDE, n.shape(), 0.0001f);
        n.reset();
        assertEquals(WIDE, n.shape(), 0.0001f);
    }

    @Test public void onlyAShapeThatCanHoldBarsIsLookedAt() {
        assertTrue(Imax.worthScanning(WIDE));
        assertTrue(Imax.worthScanning(1.85f));
        assertFalse(Imax.worthScanning(2.39f));
        assertFalse(Imax.worthScanning(4f / 3f));
        assertFalse(Imax.worthScanning(0f));
    }

    // ---- remembered per film or series -------------------------------------------------------------------------------

    private static final class MapStore implements Imax.Store {
        final Map<String, String> m = new HashMap<>();

        @Override public String get(String key) { return m.get(key); }

        @Override public void put(String key, String value) { m.put(key, value); }
    }

    @Test public void eachTitleKeepsItsOwnChoiceAndTheRestFollowTheGlobalDefault() {
        MapStore s = new MapStore();
        int off = PlayerPrefs.FIT;
        assertEquals(off, Imax.modeFor(s, "film:1", off));
        Imax.remember(s, "film:1", PlayerPrefs.IMAX, off);
        Imax.remember(s, "series:9", PlayerPrefs.IMAX_FULL, off);
        assertEquals(PlayerPrefs.IMAX, Imax.modeFor(s, "film:1", off));
        // A series has one choice for its episodes (they share its key).
        assertEquals(PlayerPrefs.IMAX_FULL, Imax.modeFor(s, "series:9", off));
        assertEquals(off, Imax.modeFor(s, "film:2", off));
        // The default is off; a global IMAX default reaches the titles with no choice of their own, not the others.
        assertEquals(PlayerPrefs.IMAX, Imax.modeFor(s, "film:2", PlayerPrefs.IMAX));
        assertEquals(PlayerPrefs.IMAX_FULL, Imax.modeFor(s, "series:9", PlayerPrefs.IMAX));
        // Back to the default: nothing kept for it.
        Imax.remember(s, "film:1", off, off);
        assertEquals(off, Imax.modeFor(s, "film:1", off));
        assertFalse(s.get("aspect.titles").contains("film:1"));
        // A title that picked Normal while the default was IMAX keeps Normal.
        Imax.remember(s, "film:3", PlayerPrefs.FIT, PlayerPrefs.IMAX);
        assertEquals(PlayerPrefs.FIT, Imax.modeFor(s, "film:3", PlayerPrefs.IMAX));
    }

    @Test public void noTitleMeansTheGlobalDefaultAndKeepsNothing() {
        MapStore s = new MapStore();
        Imax.remember(s, null, PlayerPrefs.IMAX, PlayerPrefs.FIT);
        Imax.remember(s, "", PlayerPrefs.IMAX, PlayerPrefs.FIT);
        assertTrue(s.m.isEmpty());
        assertEquals(PlayerPrefs.FIT, Imax.modeFor(s, null, PlayerPrefs.FIT));
        s.put("aspect.titles", "not json");
        assertEquals(PlayerPrefs.FIT, Imax.modeFor(s, "film:1", PlayerPrefs.FIT));
    }

    // ---- the change over 300 ms ----------------------------------------------------------------------------------------

    @Test public void theChangeRunsForAboutThreeHundredMilliseconds() {
        assertEquals(300, Imax.ANIMATE_MS);
        int[] a = {0, 0, 1920, 1080, 0, 0, 1920, 1080};
        int[] b = {-248, -140, 2416, 1359, 0, 34, 1920, 1011};
        assertTrue(Arrays.equals(a, ImaxStage.lerp(a, b, 0f)));
        assertTrue(Arrays.equals(b, ImaxStage.lerp(a, b, 1f)));
        assertArrayEquals(new int[]{-124, -70, 2168, 1220, 0, 17, 1920, 1046}, ImaxStage.lerp(a, b, 0.5f));
    }
}
