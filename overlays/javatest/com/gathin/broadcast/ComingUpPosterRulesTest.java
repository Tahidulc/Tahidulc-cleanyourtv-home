package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/**
 * The poster look's rules for its pictures (pure): a photo used only when his face needs no more than MAX_UP on the
 * biggest poster drawn and, a match photo, when his head and shoulders are in it; the part of it kept and how much
 * smaller; each half's place (the edge to the centre line, the top to the bar) and the photo placed in it by his eyes;
 * nothing looked for while the app opens or a channel starts; what a side is looked up by; and a crest mostly its kit's
 * own colour put on a disc. Made-up numbers.
 */
public class ComingUpPosterRulesTest {
    /** A 4K screen's Sports row: the biggest a TV draws a poster (1.56 px a design px). */
    private static final float BIG = 2160f / 1080f * 0.78f;

    @Test public void aPhotoIsUsedOnlyWhenItNeedsNoMoreThanMaxUp() {
        // His eyes 37 x 1.56 = 57.7 px apart on the poster: a photo with them 35 apart would be enlarged 1.65 times.
        assertFalse(ComingUpPhotos.fits(1000f, 800f, 35f, 3000, 2000, true, BIG));
        assertTrue("1.48 times", ComingUpPhotos.fits(1000f, 800f, 39f, 3000, 2000, true, BIG));
        assertTrue("made smaller: always", ComingUpPhotos.fits(1000f, 800f, 300f, 3000, 2000, true, BIG));
        assertEquals(1.5f, ComingUpShots.MAX_UP, 0f);
        assertEquals(37f * BIG / 39f, ComingUpShots.up(39f, BIG), 1e-4f);
        // No face found: never.
        assertFalse(ComingUpPhotos.fits(1000f, 800f, 0f, 3000, 2000, true, BIG));
    }

    @Test public void aMatchPhotoMustHaveHisHeadAndShouldersInIt() {
        // Cut off above his brow, at his chin, or at a side of his head: not a poster's.
        assertFalse(ComingUpPhotos.fits(1000f, 100f, 100f, 3000, 2000, true, 1f));
        assertFalse(ComingUpPhotos.fits(1000f, 1800f, 100f, 3000, 2000, true, 1f));
        assertFalse(ComingUpPhotos.fits(100f, 800f, 100f, 3000, 2000, true, 1f));
        assertFalse(ComingUpPhotos.fits(2900f, 800f, 100f, 3000, 2000, true, 1f));
        assertTrue(ComingUpPhotos.fits(1000f, 800f, 100f, 3000, 2000, true, 1f));
        // The top of his hair cut off by the photo's top (only 2 eye gaps above his eyes): not a poster's either.
        assertFalse(ComingUpPhotos.fits(1000f, 200f, 100f, 3000, 2000, true, 1f));
        assertTrue(ComingUpPhotos.fits(1000f, 230f, 100f, 3000, 2000, true, 1f));
        // A cut-out (its own clear ground): only sharp enough.
        assertTrue(ComingUpPhotos.fits(250f, 100f, 100f, 500, 500, false, 1f));
    }

    @Test public void thePartKeptIsWideOfHisFaceAndDownToHisWaist() {
        int[] p = ComingUpPhotos.part(2500f, 850f, 160f, 4963, 3309);
        assertArrayEquals(new int[]{2500 - 416, 850 - 432, 2500 + 416, 850 + 1696}, p);
        // Held inside the photo.
        int[] edge = ComingUpPhotos.part(300f, 200f, 160f, 1000, 1200);
        assertEquals(0, edge[0]);
        assertEquals(0, edge[1]);
        assertEquals(1200, edge[3]);
    }

    @Test public void theCopyKeptIsAbout1600PxLongYetSharpEnoughForTheBiggestPoster() {
        // An agency's original: its part 832 x 2016 kept 1600 long.
        assertEquals(1600f / 2016f, ComingUpPhotos.keepScale(832, 2016, 160f, BIG), 1e-5f);
        // Never enlarged.
        assertEquals(1f, ComingUpPhotos.keepScale(400, 900, 60f, BIG), 0f);
        // Never smaller than the biggest poster needs: his eyes there 57.7 px apart (1600 px long would leave them 18).
        float s = ComingUpPhotos.keepScale(4000, 9000, 100f, BIG);
        assertEquals(37f * BIG / 100f, s, 1e-5f);
        assertTrue(100f * s >= 37f * BIG - 1e-3f);
    }

    @Test public void eachHalfIsItsEdgeToTheCentreLineAndItsTopToTheBar() {
        float k = 1.16f, pad = ComingUpArt.RING * k;
        int[] home = ComingUpPhotos.halfAt(false, k, pad), away = ComingUpPhotos.halfAt(true, k, pad);
        assertArrayEquals(new int[]{Math.round(pad), Math.round(pad)}, home);
        assertEquals(Math.round(pad + ComingUpPoster.CX * k), away[0]);
        int[] hs = ComingUpPhotos.halfSize(false, k, pad), as = ComingUpPhotos.halfSize(true, k, pad);
        assertEquals("the home half ends where the away half starts", away[0], home[0] + hs[0]);
        assertEquals(Math.round(pad + ComingUpPoster.W * k), away[0] + as[0]);
        assertEquals(Math.round(pad + ComingUpPoster.BAR_TOP * k), home[1] + hs[1]);
    }

    @Test public void hisWholeHeadFitsUnderThePostersTopAndHisChinAboveTheColumn() {
        // the top of his hair at most HEAD_UP eye gaps above his eyes: still inside the poster, with a little room
        assertTrue(ComingUpPoster.EYE_Y - ComingUpShots.HEAD_UP * ComingUpShots.EYE_GAP >= 6f);
        // his chin (about 1.6 eye gaps below his eyes) above the column's top part, which starts below 160
        assertTrue(ComingUpPoster.EYE_Y + 1.6f * ComingUpShots.EYE_GAP <= 160f);
        // and the part of a photo kept reaches above his hair (so nothing is missing between it and the poster's top)
        int[] p = ComingUpPhotos.part(1000f, 1000f, 100f, 3000, 3000);
        assertTrue(1000 - p[1] >= ComingUpPoster.EYE_Y / ComingUpShots.EYE_GAP * 100f);
    }

    @Test public void thePhotoIsPlacedByHisEyes() {
        // A copy 600 x 1500 with his eyes 120 px apart, their middle at 300, 250.
        ComingUpPhotos.Found f = new ComingUpPhotos.Found("x.jpg", "https://example.invalid/x.jpg", "Made Up", "test", 300f, 250f, 120f,
                600, 1500, true, 0L);
        float k = 2f, pad = 0f;
        for (boolean away : new boolean[]{false, true}) {
            float[] at = ComingUpPhotos.place(f, away, k, pad);
            int[] origin = ComingUpPhotos.halfAt(away, k, pad);
            float s = at[2] / f.w;
            assertEquals("the gap between his eyes", ComingUpShots.EYE_GAP * k, f.ed * s, 1e-3f);
            assertEquals((away ? ComingUpPoster.EYE_AWAY : ComingUpPoster.EYE_HOME) * k, origin[0] + at[0] + f.cx * s, 1e-3f);
            assertEquals(ComingUpPoster.EYE_Y * k, origin[1] + at[1] + f.cy * s, 1e-3f);
            assertEquals(f.h * s, at[3], 1e-3f);
        }
    }

    @Test public void nothingIsLookedForWhileTheAppOpensOrAChannelStarts() {
        assertTrue(ComingUpPhotos.quietNow(5_000L, false));
        assertTrue(ComingUpPhotos.quietNow(ComingUpPhotos.OPENING_MS - 1, false));
        assertTrue("a channel starting", ComingUpPhotos.quietNow(600_000L, true));
        assertFalse(ComingUpPhotos.quietNow(ComingUpPhotos.OPENING_MS, false));
        assertEquals("each side looked at again a day on", 24 * 3_600_000L, ComingUpPhotos.DAY_MS);
    }

    @Test public void aSideIsLookedUpByItsClubOrItsDriver() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.sport = ComingUp.FOOTBALL;
        p.compSlug = "eng.1";
        p.homeTeam = "9001";
        p.awayTeam = "";
        assertEquals("club|9001", ComingUpPhotos.sideKey(p, false));
        assertNull("no club number: nothing to look for", ComingUpPhotos.sideKey(p, true));
        p.compSlug = "";
        assertNull("no competition: nothing", ComingUpPhotos.sideKey(p, false));
        ComingUp.Panel race = new ComingUp.Panel();
        race.sport = ComingUp.F1;
        race.homeWho = "Made Up Driver";
        race.homeOwn.add("https://example.invalid/driver.png");
        assertEquals("who|" + LineupSources.plain("Made Up Driver"), ComingUpPhotos.sideKey(race, false));
        assertNull(ComingUpPhotos.sideKey(race, true));
        assertNull(ComingUpPhotos.sideKey(null, false));
    }

    @Test public void aClubIsShownOnlyByAMatchPhotoNeverAnOfficialOne() {
        ComingUpPhotos.Found match = new ComingUpPhotos.Found("m.jpg", "https://example.invalid/m.jpg", "Made Up", ComingUpPhotos.MATCH,
                300f, 250f, 120f, 600, 1500, true, 1L);
        ComingUpPhotos.Found official = new ComingUpPhotos.Found("o.png", "https://example.invalid/o.png", "Made Up",
                ComingUpPhotos.OFFICIAL, 250f, 200f, 90f, 500, 500, false, 0L);
        assertTrue(ComingUpPhotos.usable("club|9001", match));
        assertFalse("a club's official photo kept from before: looked for again", ComingUpPhotos.usable("club|9001", official));
        assertTrue("a driver's own cut-out", ComingUpPhotos.usable("who|made up driver", official));
        assertFalse(ComingUpPhotos.usable("club|9001", null));
        // A football game needs both its players' photos before it is on a poster; a race doesn't.
        ComingUp.Panel game = new ComingUp.Panel();
        game.sport = ComingUp.FOOTBALL;
        game.compSlug = "eng.1";
        game.homeTeam = "9001";
        game.awayTeam = "9002";
        game.homePhoto = match;
        ComingUp.Panel race = new ComingUp.Panel();
        race.sport = ComingUp.F1;
        assertTrue(ComingUpPhotos.clubs(game));
        assertFalse(ComingUpPhotos.clubs(race));
        assertEquals(Arrays.asList(race), ComingUpPhotos.withPhotos(Arrays.asList(game, race)));
        game.awayPhoto = match;
        assertEquals(Arrays.asList(game, race), ComingUpPhotos.withPhotos(Arrays.asList(game, race)));
        assertEquals("a side's photo fetched at most TRIES times a player", 6, ComingUpPhotos.TRIES);
        assertTrue(ComingUpPhotos.FETCHES >= 2 * ComingUpPhotos.TRIES);
    }

    @Test public void aCrestMostlyItsKitsOwnColourIsLost() {
        int kit = 0xFFD11317, red = 0xFFC8102E, white = 0xFFFFFFFF, gold = 0xFFDBA111, navy = 0xFF061922;
        int[] bird = new int[100];
        Arrays.fill(bird, 0x00000000);
        for (int i = 0; i < 40; i++) bird[i] = red;
        assertTrue("a red crest on red (its clear ground aside)", ComingUpPoster.lost(bird, kit));
        // A red crest with a white and gold border and a navy band: its own colours show.
        int[] shield = new int[100];
        for (int i = 0; i < 100; i++) shield[i] = i < 45 ? red : i < 75 ? white : i < 90 ? gold : navy;
        assertFalse(ComingUpPoster.lost(shield, kit));
        // A navy crest on white, a red one on blue: never.
        int[] cockerel = new int[50];
        Arrays.fill(cockerel, navy);
        assertFalse(ComingUpPoster.lost(cockerel, 0xFFFFFFFF));
        assertFalse(ComingUpPoster.lost(bird, 0xFF1B3F8F));
        assertFalse("nothing solid", ComingUpPoster.lost(new int[20], kit));
    }
}
