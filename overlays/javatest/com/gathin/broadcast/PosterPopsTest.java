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
 * styles there are, the card's footprint (wide by its cut's shape, never too tall, where the Classic pop-up sits, always
 * whole on the screen and clear of the board), each look's cut and way in, what its bar says at each moment, and the
 * picture made ahead. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PosterPopsTest {
    /** Cuts' shapes (width over height): the six slices', the sofa's, the fixture poster's sixteen by nine, the split panels'. */
    private static final float SIX_CUT = 1.04f, SOFA_CUT = 1.36f, SIXTEEN_NINE = 16f / 9f, WIDE_CUT = 2.03f;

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

    @Test public void theCardIsWideByItsCutsShapeAndNeverTooTall() {
        // the sofa's cut on a 1080p TV at the middle size: the picture as wide as the card, the bar under it
        int[] s = PosterPops.size(SOFA_CUT, 1920, 1080, 1f, false);
        assertEquals(Math.round(1080 * PosterPops.BAND), s[2]);
        assertEquals(Math.round(1080 * PosterPops.tall(SOFA_CUT)), s[1] - s[2]);
        assertEquals(Math.round((s[1] - s[2]) * SOFA_CUT), s[0]);
        assertTrue("wider than tall", s[0] > s[1]);
        // a wider cut is given less of the height, a squarer one more: never under the least nor over the most
        assertEquals(PosterPops.TALL_LEAST, PosterPops.tall(WIDE_CUT), 0f);
        assertEquals(PosterPops.TALL_MOST, PosterPops.tall(0.8f), 0f);
        assertTrue(PosterPops.tall(SIX_CUT) > PosterPops.tall(SOFA_CUT));
        assertTrue(PosterPops.tall(SOFA_CUT) > PosterPops.tall(SIXTEEN_NINE));
        // never more than the width it is given: its height from its shape then
        int[] wide = PosterPops.size(2.4f, 1920, 1080, 1f, false);
        assertEquals(Math.round(1920 * PosterPops.WIDE), wide[0]);
        assertEquals(Math.round(wide[0] / 2.4f) + wide[2], wide[1]);
        // with its bar it keeps well under the screen's middle: the picture stays in sight over it
        for (float cut : new float[]{SIX_CUT, SOFA_CUT, SIXTEEN_NINE, WIDE_CUT}) assertTrue(PosterPops.size(cut, 1920, 1080, 1f, false)[1] <= Math.round(1080 * 0.52f));
        // the Pop-up size: Board size a little smaller, twice a little bigger, never out of the safe area
        assertEquals(0.85f, PosterPops.scale(PopUps.SIZE_BOARD), 0f);
        assertEquals(1f, PosterPops.scale(PopUps.SIZE_HALF), 0f);
        assertEquals(1.18f, PosterPops.scale(PopUps.SIZE_TWICE), 0f);
        assertEquals(1f, PosterPops.scale(null), 0f);
        for (float aspect : new float[]{SIX_CUT, SOFA_CUT, SIXTEEN_NINE, WIDE_CUT, 0.1f, 9f, 0f}) {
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
        // bigger with the size, and on the phone's smaller picture
        assertTrue(PosterPops.size(SOFA_CUT, 1920, 1080, 1.18f, false)[1] > s[1]);
        assertTrue(PosterPops.size(SOFA_CUT, 1920, 1080, 0.85f, false)[1] < s[1]);
        assertTrue(PosterPops.size(SOFA_CUT, 1920, 1080, 1f, true)[1] > s[1]);
        assertArrayEquals(new int[]{0, 0, 0}, PosterPops.size(SOFA_CUT, 0, 1080, 1f, false));
    }

    @Test public void eachLooksCutIsItsPlayersNeverItsLettering() {
        // the household's own pictures: where their players are
        assertArrayEquals(new float[]{0.47f, 0.905f}, PosterPops.cut(PosterTheme.EDITORIAL_CHESTERFIELD, true, false), 0f);
        assertArrayEquals(new float[]{0.03f, 0.80f}, PosterPops.cut(PosterTheme.DIAGONAL_SIX_SLICE, true, false), 0f);
        // the poster service's sofa: the two players and the whole sofa
        assertArrayEquals(new float[]{0.34f, 0.93f}, PosterPops.cut(PosterTheme.EDITORIAL_CHESTERFIELD, true, true), 0f);
        // every look, however its picture came: a part of it, top over bottom, and no sliver
        for (PosterTheme t : PosterTheme.POSTERS) {
            for (boolean art : new boolean[]{false, true}) {
                for (boolean service : new boolean[]{false, true}) {
                    float[] c = PosterPops.cut(t, art, service);
                    String what = t + " " + art + " " + service;
                    assertTrue(what, c[0] >= 0f && c[1] <= 1f && c[1] - c[0] >= 0.3f);
                    float shape = t.aspectW / (float) t.aspectH / (c[1] - c[0]);
                    assertTrue(what + " " + shape, shape >= 0.95f);
                }
            }
            // drawn from photos: every player's place is in it from its top
            float[] drawn = PosterPops.cut(t, false, false);
            for (int side = 0; side < 2; side++) {
                for (int i = 0; i < t.perSide; i++) assertTrue(t + " " + i, t.slot(side, i)[1] >= drawn[0] - 0.001f || t.slot(side, i)[3] > drawn[0]);
            }
        }
        assertArrayEquals(new float[]{0f, 1f}, PosterPops.cut(null, true, false), 0f);
    }

    @Test public void eachLookComesInItsOwnWay() {
        assertEquals(LivePopUpView.RISE, PosterPops.motion(PosterLooks.name(PosterTheme.EDITORIAL_CHESTERFIELD)));
        assertEquals(LivePopUpView.STRIPS, PosterPops.motion(PosterLooks.name(PosterTheme.SPLIT_PANEL_CHIAROSCURO)));
        assertEquals(LivePopUpView.MEET, PosterPops.motion(PosterLooks.name(PosterTheme.MATCHDAY_GLOW_SPLIT)));
        assertEquals(LivePopUpView.SLAM, PosterPops.motion(PosterLooks.name(PosterTheme.SPLIT_GRUNGE_PROFILE)));
        assertEquals(LivePopUpView.FADE, PosterPops.motion(PosterLooks.name(PosterTheme.MONOCHROME_FACEOFF)));
        assertEquals(LivePopUpView.SLICES, PosterPops.motion(PosterLooks.name(PosterTheme.DIAGONAL_SIX_SLICE)));
        assertEquals(LivePopUpView.STRIPS, PosterPops.motion(FixturePosters.POSTER));
        // every look has one of its own kind; one not known rises
        for (PosterTheme t : PosterTheme.POSTERS) assertTrue(t.name(), PosterPops.motion(PosterLooks.name(t)) != LivePopUpView.SPRING);
        assertEquals(LivePopUpView.RISE, PosterPops.motion(""));
        assertEquals(LivePopUpView.RISE, PosterPops.motion(null));
        // the pieces come one after another, each all the way in by the end
        assertEquals(0f, LivePopUpView.piece(0f, 0, 4, 0.55f), 0f);
        assertEquals(0f, LivePopUpView.piece(0.1f, 3, 4, 0.55f), 0f);
        assertTrue(LivePopUpView.piece(0.3f, 0, 4, 0.55f) > LivePopUpView.piece(0.3f, 1, 4, 0.55f));
        for (int i = 0; i < 4; i++) assertEquals(1f, LivePopUpView.piece(1f, i, 4, 0.55f), 0.0001f);
        assertEquals(0f, LivePopUpView.ease(-1f), 0f);
        assertEquals(1f, LivePopUpView.ease(2f), 0f);
        assertTrue(LivePopUpView.ease(0.5f) > 0.5f);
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
                    for (float aspect : new float[]{SIX_CUT, SOFA_CUT, SIXTEEN_NINE, WIDE_CUT}) {
                        int[] f = PosterPops.fit(place, aspect, sw, sh, b[0], b[1], b[2], b[3], PosterPops.scale(size), false);
                        String what = place + " " + size + " " + aspect + " board " + b[0] + "," + b[1] + " " + b[2] + "x" + b[3];
                        assertNotNull(what, f);
                        placed++;
                        assertTrue(what, f[0] >= mx && f[0] + f[2] <= sw - mx);
                        assertTrue(what, f[1] >= my && f[1] + f[3] <= sh - my);
                        if (b[2] > 0) assertFalse(what, PopUps.overlaps(f[0], f[1], f[2], f[3], b[0] - g + 1, b[1] - g + 1, b[2] + 2 * g - 2, b[3] + 2 * g - 2));
                        // the cut's shape is kept, whatever the size it ends at
                        float want = Math.max(PosterPops.NARROWEST, Math.min(PosterPops.WIDEST, aspect));
                        assertEquals(what, want, f[2] / (float) (f[3] - f[4]), 0.02f);
                    }
                }
            }
        }
        assertTrue(placed > 500);
    }

    @Test public void itSitsWhereTheClassicPopUpDoesUnlessTheFamilyChoseACorner() {
        // a place by the board, the lower third, none: low in the middle; a corner of the screen: kept
        for (String byBoard : new String[]{PopUps.UNDER, PopUps.ABOVE, PopUps.BANNER, PopUps.CORNER, PopUps.LOWER_THIRD, "", null}) {
            assertEquals(String.valueOf(byBoard), PopUps.LOWER_THIRD, PosterPops.place(byBoard, true));
            assertEquals(String.valueOf(byBoard), PopUps.LOWER_THIRD, PosterPops.place(byBoard, false));
        }
        for (String corner : new String[]{PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_LEFT, PopUps.TOP_RIGHT}) assertEquals(corner, PosterPops.place(corner, true));
        int sw = 1920, sh = 1080, mx = 96, my = 54;
        int[] c = PosterPops.size(SOFA_CUT, sw, sh, 1f, false);
        int[] low = {(sw - c[0]) / 2, sh - my - c[1]};
        assertArrayEquals(low, PosterPops.at(PopUps.LOWER_THIRD, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(low, PosterPops.at(PopUps.UNDER, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(low, PosterPops.at(null, sw, sh, 0, 0, 0, 0, c[0], c[1]));
        // a board top left, the pop-ups in a corner: the card in that corner, on the safe area's edge
        assertArrayEquals(new int[]{sw - mx - c[0], sh - my - c[1]}, PosterPops.at(PopUps.BOTTOM_RIGHT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(new int[]{mx, sh - my - c[1]}, PosterPops.at(PopUps.BOTTOM_LEFT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        assertArrayEquals(new int[]{sw - mx - c[0], my}, PosterPops.at(PopUps.TOP_RIGHT, sw, sh, 96, 54, 520, 96, c[0], c[1]));
        // top left is the board's own corner: under it, a small gap between them (not a thin strip's wide one)
        int[] under = PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 520, 96, c[0], c[1]);
        assertArrayEquals(new int[]{mx, 54 + 96 + PosterPops.gap(sh)}, under);
        assertTrue(PosterPops.gap(sh) < PopUps.gap(c[1], sh));
        // a board along the bottom where the card would sit: the card over it
        int[] over = PosterPops.at(PopUps.LOWER_THIRD, sw, sh, 700, 930, 520, 96, c[0], c[1]);
        assertArrayEquals(new int[]{low[0], 930 - PosterPops.gap(sh) - c[1]}, over);
        // a board so tall there is no room under it: beside it
        int[] beside = PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 420, 700, c[0], c[1]);
        assertEquals(96 + 420 + PosterPops.gap(sh), beside[0]);
        // no room anywhere at this size: none (fit tries it smaller, then gives up: the Classic style plays)
        assertNull(PosterPops.at(PopUps.TOP_LEFT, sw, sh, 96, 54, 1728, 972, c[0], c[1]));
        assertNull(PosterPops.fit(PopUps.TOP_LEFT, SOFA_CUT, sw, sh, 96, 54, 1728, 972, 1f, false));
        assertNull(PosterPops.at(PopUps.TOP_LEFT, sw, sh, 0, 0, 0, 0, 1800, 400));
        // with room only for a smaller one, it is made smaller, its shape kept
        int[] tight = PosterPops.fit(PopUps.LOWER_THIRD, SOFA_CUT, sw, sh, 96, 54, 1728, 480, 1f, false);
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

    @Test public void theCardIsThePictureEdgeToEdgeOverItsBar() {
        PosterPops.Still s = still("g1", 544, 400, 0xFF224466);
        int[] c = PosterPops.size(s.aspect(), 1920, 1080, 1f, false);
        int cw = c[0], ch = c[1], band = c[2], ph = ch - band;
        PosterPops.Words w = PosterPops.words("restart", "Northgate", "Harbourside", "NOR", "HAR", 2, 1, "Alex Example", "", "67'", "Coastal League");
        assertEquals("2 – 1", w.mid);
        assertEquals("NOR", w.home);
        assertEquals("HAR", w.away);
        assertEquals("GOAL  Alex Example 67'", w.tab());
        PosterPops.Words k = PosterPops.words("kickoff", "Northgate", "Harbourside", "", "", 0, 0, "", "", "", "Coastal League");
        assertEquals("v", k.mid);
        assertEquals("KICK-OFF", k.tab());
        assertEquals("NOR", k.home);
        // two made-up crests, a see-through margin round each
        Bitmap home = crest(0xFFAA2222), away = crest(0xFF22AA44);
        int[] shades = {0xFF1038A8, 0xFF081442};
        Bitmap card = PosterPops.compose(RuntimeEnvironment.getApplication(), s.picture, w, home, away, shades, cw, ch, band);
        assertNotNull(card);
        assertEquals(cw, card.getWidth());
        assertEquals(ch, card.getHeight());
        // the picture to both edges of its room, the corners rounded off
        assertEquals(0xFF224466, card.getPixel(cw / 2, ph / 3));
        assertEquals(0xFF224466, card.getPixel(3, ph / 2));
        assertEquals(0xFF224466, card.getPixel(cw - 4, ph / 2));
        assertEquals(0, card.getPixel(0, 0));
        assertEquals(0, card.getPixel(cw - 1, ch - 1));
        // the bar: the line over it, the plate in its middle, each crest in the middle of its half (its drawn part, not its margin)
        assertEquals(PosterPops.LINE, card.getPixel(cw / 4, ph + 1));
        float lineH = Math.max(2f, band * PosterPops.LINE_H);
        int cy = Math.round(ph + lineH + (band - lineH) / 2f);
        int half = Math.round(Math.min(band * PosterPops.PLATE_HALF_W, cw / 2f - band * PosterPops.CREST - band * 0.2f));
        assertEquals(PosterPops.PLATE, card.getPixel(cw / 2 - half + 4, cy));
        int lx = Math.round((cw / 2f - half) / 2f);
        assertEquals(0xFFAA2222, card.getPixel(lx, cy));
        assertEquals(0xFF22AA44, card.getPixel(cw - lx, cy));
        // the bar's own ground between them: its shades, deeper to its foot
        int upper = card.getPixel(lx + Math.round(band * 0.62f), ph + Math.round(band * 0.2f)), lower = card.getPixel(lx + Math.round(band * 0.62f), ch - 4);
        assertEquals(0xFF, upper >>> 24);
        assertTrue((upper & 0xFF) > (lower & 0xFF));
        // no crests to be had: the codes lettered in their places, in the app's blue
        Bitmap plain = PosterPops.compose(RuntimeEnvironment.getApplication(), s.picture, w, cw, ch, band, 0xFF3DDC84);
        assertNotNull(plain);
        assertEquals(PosterPops.PLATE, plain.getPixel(cw / 2 - half + 4, cy));
        plain.recycle();
        // a picture let go under it: no card, nothing thrown
        s.picture.recycle();
        assertNull(PosterPops.compose(RuntimeEnvironment.getApplication(), s.picture, w, home, away, shades, cw, ch, band));
        card.recycle();
    }

    /** A made-up crest: a square of one colour in the middle of a see-through bitmap. */
    private static Bitmap crest(int colour) {
        Bitmap b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        new android.graphics.Canvas(b).drawRect(30, 30, 90, 90, paint(colour));
        return b;
    }

    private static android.graphics.Paint paint(int colour) {
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(colour);
        return p;
    }

    @Test public void aPicturesCutIsItsRowsNeverStretched() {
        // a poster four by five, its top half one colour and its foot another: the cut from 0.5 down is all the foot's
        Bitmap poster = Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(poster);
        cv.drawRect(0, 0, 400, 250, paint(0xFF112233));
        cv.drawRect(0, 250, 400, 500, paint(0xFF445566));
        Bitmap cut = PosterPops.slice(poster, new float[]{0.5f, 1f}, 320, 200);
        assertEquals(320, cut.getWidth());
        assertEquals(200, cut.getHeight());
        assertEquals(0xFF445566, cut.getPixel(160, 4));
        assertEquals(0xFF445566, cut.getPixel(4, 196));
        // the top half's cut is all the top's
        Bitmap head = PosterPops.slice(poster, new float[]{0f, 0.5f}, 320, 200);
        assertEquals(0xFF112233, head.getPixel(160, 196));
        assertNull(PosterPops.slice(null, new float[]{0f, 1f}, 10, 10));
        cut.recycle();
        head.recycle();
        poster.recycle();
    }
}
