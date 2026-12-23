package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The card poster's looks as kick-off and goal pop-ups (PosterPops), the same on Homefield TV and the phone: which
 * styles there are, the card's footprint (its own shape, a little taller than the other styles, always whole on the
 * screen and clear of the board), what its band says at each moment, and the picture made ahead. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PosterPopsTest {
    private static final float FOUR_FIVE = 0.8f, SOFA = 1022f / 1728f, WIDE = 16f / 9f;

    @Test public void everyCardRevealLookButTheClassicCardIsAPopUpStyle() {
        String[] s = PosterPops.styles();
        assertEquals(FixturePosters.MODES.length - 1, s.length);
        assertEquals("poster_poster", s[0]);
        assertEquals("poster_" + PosterLooks.NAMES[0], s[1]);
        assertEquals("poster_auto", s[s.length - 1]);
        for (int i = 0; i < s.length; i++) {
            assertTrue(s[i], PosterPops.isPoster(s[i]));
            // the look it stands for is the card reveal's own value, in its order
            assertEquals(FixturePosters.MODES[i], PosterPops.look(s[i]));
            assertNotNull(PosterPops.words(s[i]));
        }
        assertEquals("Fixture poster", PosterPops.words("poster_poster"));
        assertEquals("Studio sofa poster", PosterPops.words("poster_editorial_chesterfield"));
        assertEquals("Auto poster", PosterPops.words("poster_auto"));
        // the classic card is not a poster; nor are the other styles
        for (String other : new String[]{"poster_classic", "poster_", "classic", "strap", "banner", "look_angled", "off", "", null}) {
            assertFalse(String.valueOf(other), PosterPops.isPoster(other));
            assertNull(PosterPops.look(other));
            assertNull(PosterPops.words(other));
        }
    }

    @Test public void theCardKeepsThePicturesOwnShapeALittleTallerThanTheOtherStyles() {
        // four by five on a 1080p TV at the middle size: the picture whole over its band, about a third of the width at most
        int[] s = PosterPops.size(FOUR_FIVE, 1920, 1080, 1f, false);
        assertEquals(Math.round(1080 * PosterPops.TV_TALL), s[1]);
        assertEquals(Math.round(1080 * PosterPops.TV_BAND), s[2]);
        assertEquals(Math.round((s[1] - s[2]) * FOUR_FIVE), s[0]);
        assertTrue("taller than wide", s[1] > s[0]);
        // taller than the live plates, which keep under half the height
        assertTrue(s[1] > LivePopUpPlates.size(LivePopUpPlates.BANNER, 1920, 1080, false)[1]);
        // the sofa's own artwork is narrower: a little more height, so its card is not a sliver
        int[] sofa = PosterPops.size(SOFA, 1920, 1080, 1f, false);
        assertTrue(sofa[1] > s[1]);
        assertTrue(sofa[1] <= Math.round(s[1] * PosterPops.MOST_TALLER) + 1);
        assertEquals((sofa[1] - sofa[2]) * SOFA, sofa[0], 1f);
        assertTrue(sofa[0] >= 320);
        // the fixture poster's sixteen by nine: as wide as a card goes, its height from its shape
        int[] wide = PosterPops.size(WIDE, 1920, 1080, 1f, false);
        assertEquals(Math.round(1920 * PosterPops.TV_WIDE), wide[0]);
        assertEquals(Math.round(wide[0] / WIDE) + wide[2], wide[1]);
        // the Pop-up size: Board size a little smaller, twice a little bigger, never out of the safe area
        assertEquals(0.85f, PosterPops.scale(PopUps.SIZE_BOARD), 0f);
        assertEquals(1f, PosterPops.scale(PopUps.SIZE_HALF), 0f);
        assertEquals(1.18f, PosterPops.scale(PopUps.SIZE_TWICE), 0f);
        assertEquals(1f, PosterPops.scale(null), 0f);
        for (float aspect : new float[]{SOFA, 2f / 3f, FOUR_FIVE, 1f, WIDE, 0.1f, 9f, 0f}) {
            for (String size : PopUps.SIZES) {
                for (boolean phone : new boolean[]{false, true}) {
                    for (int[] screen : new int[][]{{1920, 1080}, {3840, 2160}, {1280, 720}, {1080, 608}, {2340, 1080}}) {
                        int[] c = PosterPops.size(aspect, screen[0], screen[1], PosterPops.scale(size), phone);
                        assertTrue(c[0] > 0 && c[0] <= Math.round(screen[0] * 0.9f));
                        assertTrue(c[1] > c[2] && c[1] <= Math.round(screen[1] * 0.9f) + 1);
                        assertTrue(c[2] > 0);
                    }
                }
            }
        }
        // bigger with the size, the same shape
        assertTrue(PosterPops.size(FOUR_FIVE, 1920, 1080, 1.18f, false)[1] > s[1]);
        assertTrue(PosterPops.size(FOUR_FIVE, 1920, 1080, 0.85f, false)[1] < s[1]);
        assertArrayEquals(new int[]{0, 0, 0}, PosterPops.size(FOUR_FIVE, 0, 1080, 1f, false));
    }

    /** Boards as they stand on a 1080p screen: {left, top, width, height}. */
    private static final int[][] BOARDS = {{96, 54, 520, 96}, {1304, 54, 520, 96}, {96, 930, 520, 96}, {1304, 930, 520, 96},
            {700, 54, 520, 96}, {96, 54, 1040, 192}, {96, 54, 420, 300}, {880, 834, 944, 192}, {0, 0, 0, 0}};

    @Test public void itSitsWholeOnTheScreenClearOfTheBoardAtEveryPlaceAndSize() {
        int sw = 1920, sh = 1080, mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), g = PosterPops.gap(sh);
        List<String> places = new ArrayList<>();
        for (String p : PopUps.TOP) places.add(p);
        for (String p : PopUps.BOTTOM) if (!places.contains(p)) places.add(p);
        places.add("");
        int placed = 0;
        for (int[] b : BOARDS) {
            for (String place : places) {
                for (String size : PopUps.SIZES) {
                    for (float aspect : new float[]{SOFA, FOUR_FIVE, WIDE}) {
                        int[] f = PosterPops.fit(place, aspect, sw, sh, b[0], b[1], b[2], b[3], PosterPops.scale(size), false);
                        String what = place + " " + size + " " + aspect + " board " + b[0] + "," + b[1] + " " + b[2] + "x" + b[3];
                        assertNotNull(what, f);
                        placed++;
                        assertTrue(what, f[0] >= mx && f[0] + f[2] <= sw - mx);
                        assertTrue(what, f[1] >= my && f[1] + f[3] <= sh - my);
                        if (b[2] > 0) assertFalse(what, PopUps.overlaps(f[0], f[1], f[2], f[3], b[0] - g + 1, b[1] - g + 1, b[2] + 2 * g - 2, b[3] + 2 * g - 2));
                        // the picture's shape is kept, whatever the size it ends at
                        float want = Math.max(PosterPops.NARROWEST, Math.min(PosterPops.WIDEST, aspect));
                        assertEquals(what, want, f[2] / (float) (f[3] - f[4]), 0.02f);
                    }
                }
            }
        }
        assertTrue(placed > 500);
    }

    @Test public void theFamilysPlaceIsKeptWhereThereIsRoomAndMovedOffTheBoardWhereThereIsNot() {
        int sw = 1920, sh = 1080, mx = 96, my = 54;
        int[] c = PosterPops.size(FOUR_FIVE, sw, sh, 1f, false);
        // a board top left, the pop-ups bottom right: the card in that corner, on the safe area's edge
        assertArrayEquals(new int[]{sw - mx - c[0], sh - my - c[1]}, PosterPops.at(PopUps.BOTTOM_RIGHT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(new int[]{mx, sh - my - c[1]}, PosterPops.at(PopUps.BOTTOM_LEFT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(new int[]{sw - mx - c[0], my}, PosterPops.at(PopUps.TOP_RIGHT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(new int[]{(sw - c[0]) / 2, sh - my - c[1]}, PosterPops.at(PopUps.LOWER_THIRD, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        // top left is the board's own corner: under it, a small gap between them (not a thin strip's wide one)
        int[] under = PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 520, 96, c[0], c[1]);
        assertArrayEquals(new int[]{mx, 54 + 96 + PosterPops.gap(sh)}, under);
        assertArrayEquals(under, PosterPops.at(PopUps.UNDER, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertTrue(PosterPops.gap(sh) < PopUps.gap(c[1], sh));
        // a board so tall there is no room under it: beside it
        int[] beside = PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 420, 700, c[0], c[1]);
        assertEquals(96 + 420 + PosterPops.gap(sh), beside[0]);
        // no room anywhere at this size: none (fit tries it smaller, then gives up: the Classic style plays)
        assertNull(PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 1728, 972, c[0], c[1]));
        assertNull(PosterPops.fit(PopUps.TOP_LEFT, FOUR_FIVE, sw, sh, 96, 54, 1728, 972, 1f, false));
        assertNull(PosterPops.at(PopUps.TOP_LEFT, sw, sh, 0, 0, 0, 0, 1800, 400));
        // with room only for a smaller one, it is made smaller, its shape kept
        int[] tight = PosterPops.fit(PopUps.LOWER_THIRD, FOUR_FIVE, sw, sh, 96, 54, 1728, 480, 1f, false);
        assertNotNull(tight);
        assertTrue(tight[3] < c[1]);
        assertTrue(tight[1] >= 54 + 480 + PosterPops.gap(sh));
    }

    @Test public void theBandSaysWhatTheOtherStylesSayAtEachMoment() {
        PosterPops.Words k = PosterPops.words("kickoff", "Northgate", "Harbourside", "NOR", "HAR", 0, 0, "", "", "", "Coastal League");
        assertEquals("KICK-OFF", k.chip);
        assertEquals("Northgate v Harbourside", k.main);
        assertEquals("NOR v HAR", k.brief);
        assertEquals("Coastal League", k.sub);
        // after a goal: the new score, the scorer, his mark and minute
        PosterPops.Words g = PosterPops.words("restart", "Northgate", "Harbourside", "NOR", "HAR", 2, 1, "Alex Example", "pen", "67'", "Coastal League");
        assertEquals("GOAL", g.chip);
        assertEquals("Northgate 2–1 Harbourside", g.main);
        assertEquals("NOR 2–1 HAR", g.brief);
        assertEquals("Alex Example (pen) 67'", g.sub);
        // a goal with no scorer known yet: the chip alone
        assertEquals("", PosterPops.words("restart", "Northgate", "Harbourside", "NOR", "HAR", 1, 0, "", "", "", "Coastal League").sub);
        PosterPops.Words s = PosterPops.words("second", "Northgate", "Harbourside", "NOR", "HAR", 1, 1, "", "", "", "Coastal League");
        assertEquals("2ND HALF", s.chip);
        assertEquals("NOR 1–1 HAR", s.brief);
        PosterPops.Words f = PosterPops.words("full", "Northgate", "Harbourside", "", "", 3, 1, "", "", "", "");
        assertEquals("FULL TIME", f.chip);
        // no codes: each side's three letters (as its kit's tag has them); no competition: nothing beside the chip
        assertEquals("NOR 3–1 HAR", f.brief);
        assertEquals("", f.sub);
        // a score not known: the fixture
        assertEquals("NOR v HAR", PosterPops.words("second", null, null, "NOR", "HAR", -1, -1, null, null, null, null).main);
    }

    private static PosterPops.Still still(String game, int w, int h, int colour) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return new PosterPops.Still(b, game, "editorial_chesterfield");
    }

    private static FixturePosters.Inputs inputs(String game, String look) {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = game;
        in.look = look;
        return in;
    }

    @Test public void thePictureIsMadeAheadOnceAGameAndLetGoWithIt() {
        List<PosterPops.Still> made = new ArrayList<>();
        boolean[] fail = {false};
        PosterPops.Run run = new PosterPops.Run((in, sw, sh, scale) -> {
            if (fail[0]) return null;
            PosterPops.Still s = still(in.gameId, 40, 50, 0xFF224466);
            made.add(s);
            return s;
        }, Runnable::run, Runnable::run);
        long now = 1_000_000L;
        // not wanted (another style), or nothing to make it from yet: nothing made
        run.tick(inputs("g1", "editorial_chesterfield"), false, 1920, 1080, 1f, now);
        run.tick(null, true, 1920, 1080, 1f, now);
        assertEquals(0, run.makes);
        assertNull(run.ready("g1"));
        run.tick(inputs("g1", "editorial_chesterfield"), true, 1920, 1080, 1f, now);
        assertEquals(1, run.makes);
        assertSame(made.get(0), run.ready("g1"));
        assertNull(run.ready("g2"));
        // every second after: nothing more, the same picture for each moment of the game
        for (int i = 1; i < 60; i++) run.tick(inputs("g1", "editorial_chesterfield"), true, 1920, 1080, 1f, now + i * 1000L);
        assertEquals(1, run.makes);
        // another look, another size, another game: made again, the one before let go
        run.tick(inputs("g1", "split_grunge_profile"), true, 1920, 1080, 1f, now);
        assertEquals(2, run.makes);
        assertTrue(made.get(0).picture.isRecycled());
        run.tick(inputs("g1", "split_grunge_profile"), true, 1920, 1080, 1.18f, now);
        run.tick(inputs("g2", "split_grunge_profile"), true, 1920, 1080, 1.18f, now);
        assertEquals(4, run.makes);
        assertNull(run.ready("g1"));
        assertSame(made.get(3), run.ready("g2"));
        // the style changed away, or the board gone: let go
        run.tick(null, false, 0, 0, 1f, now);
        assertNull(run.ready("g2"));
        assertTrue(made.get(3).picture.isRecycled());
        // one that cannot be made is not hammered: tried again only after a while (the Classic style plays meanwhile)
        fail[0] = true;
        run.tick(inputs("g3", "poster"), true, 1920, 1080, 1f, now);
        run.tick(inputs("g3", "poster"), true, 1920, 1080, 1f, now + 30_000L);
        assertEquals(5, run.makes);
        assertNull(run.ready("g3"));
        fail[0] = false;
        run.tick(inputs("g3", "poster"), true, 1920, 1080, 1f, now + PosterPops.Run.RETRY_MS + 1);
        assertEquals(6, run.makes);
        assertNotNull(run.ready("g3"));
    }

    @Test public void theCardIsThePictureWholeOverItsBand() {
        PosterPops.Still s = still("g1", 394, 492, 0xFF224466);
        int[] c = PosterPops.size(s.aspect(), 1920, 1080, 1f, false);
        PosterPops.Words w = PosterPops.words("restart", "Northgate", "Harbourside", "NOR", "HAR", 2, 1, "Alex Example", "", "67'", "Coastal League");
        Bitmap card = PosterPops.compose(RuntimeEnvironment.getApplication(), s.picture, w, c[0], c[1], c[2], 0xFF3DDC84);
        assertNotNull(card);
        assertEquals(c[0], card.getWidth());
        assertEquals(c[1], card.getHeight());
        // the picture in its top, the band's ground at its foot, the corners rounded off
        assertEquals(0xFF224466, card.getPixel(c[0] / 2, (c[1] - c[2]) / 2));
        assertEquals(PosterPops.GROUND, card.getPixel(4, c[1] - c[2] + c[2] / 2));
        assertEquals(0, card.getPixel(0, 0));
        assertEquals(0, card.getPixel(c[0] - 1, c[1] - 1));
        // a picture let go under it: no card, nothing thrown
        s.picture.recycle();
        assertNull(PosterPops.compose(RuntimeEnvironment.getApplication(), s.picture, w, c[0], c[1], c[2], 0xFF3DDC84));
        card.recycle();
    }
}
