package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * A match's picture (MatchArt): the kit colours either side of the split, the crests large or a featured player of each
 * club over his side, the competition's icon and the kick-off; and its address (PicSources.match). Invented clubs: plain
 * blocks of colour stand in for crests and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class MatchArtTest {
    private static Bitmap block(int w, int h, int colour) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    @Test public void playersOnlyWhenBothClubsHaveOne() {
        Bitmap p = block(40, 80, 0xFF00C000);
        assertEquals(MatchArt.PLAYERS, MatchArt.look(new MatchArt.Side(null, 0xFFC00000, p), new MatchArt.Side(null, 0xFF0000C0, p)));
        assertEquals(MatchArt.CRESTS, MatchArt.look(new MatchArt.Side(null, 0xFFC00000, p), new MatchArt.Side(null, 0xFF0000C0, null)));
        assertEquals(MatchArt.CRESTS, MatchArt.look(new MatchArt.Side(null, 0xFFC00000, null), new MatchArt.Side(null, 0xFF0000C0, null)));
    }

    @Test public void clashingKitsAreToldApart() {
        // Two reds: the away side's second colour; none given, its red darkened.
        assertArrayEquals(new int[]{0xFFDB0007, 0xFF00A398}, MatchArt.kits(0xDB0007, 0xC8102E, 0x00A398));
        int[] dark = MatchArt.kits(0xDB0007, 0xC8102E, 0);
        assertEquals(0xFFDB0007, dark[0]);
        assertTrue("darker", Color.red(dark[1]) < 0xC8);
        // Unknown: a neutral ground, never black.
        assertArrayEquals(new int[]{MatchArt.NEUTRAL, 0xFF1144AA}, MatchArt.kits(0, 0x1144AA, 0));
        // A white kit is a cool silver behind white crests; a black one a charcoal.
        assertNotEquals(0xFFFFFFFF, MatchArt.ground(0xFFFFFFFF));
        assertTrue(Color.red(MatchArt.ground(0xFFFFFFFF)) < 0xC0);
        assertTrue(Color.red(MatchArt.ground(0xFF000000)) > 0x10);
    }

    @Test public void theSidesStandEitherSideOfTheSplit() {
        for (int look : new int[]{MatchArt.CRESTS, MatchArt.PLAYERS}) {
            float[] c = MatchArt.centres(look, MatchArt.CENTRE);
            assertEquals(0.5f - c[0], c[1] - 0.5f, 1e-4f);
            assertTrue(c[0] > 0.1f && c[1] < 0.9f);
            float[] g = MatchArt.centres(look, MatchArt.GUIDE);
            assertTrue("a guide's toward the right", g[0] > c[0] && g[1] > c[1] && g[1] < 1f);
        }
    }

    @Test public void itsAddressCarriesTheCompetitionTheKickOffAndThePlayers() {
        String u = PicSources.match("https://a/h.png", "https://a/a.png", 0xFFDB0007, 0xFF1144AA, "https://a/c.png", "20:00",
                "https://a/hp.png", "https://a/ap.png");
        assertTrue(PicSources.madeUp(u));
        assertArrayEquals(new String[]{"https://a/h.png", "https://a/a.png"}, PicSources.fixtureCrests(u));
        assertArrayEquals(new int[]{0xFFDB0007, 0xFF1144AA}, PicSources.fixtureColours(u));
        assertArrayEquals(new String[]{"https://a/c.png", "20:00", "https://a/hp.png", "https://a/ap.png"}, PicSources.matchMore(u));
        // A guide's (from a programme's title) has none of it.
        assertNull(PicSources.matchMore(PicSources.fixture("https://a/h.png", "", 0xFFDB0007, 0xFF1144AA)));
        assertArrayEquals(new String[]{"", "", "", ""}, PicSources.matchMore(PicSources.match("", "", 0, 0, null, null, null, null)));
    }

    @Test public void theCrestsPictureIsInTheKitColours() {
        Bitmap home = block(60, 60, 0xFFFFFFFF), away = block(60, 60, 0xFFFFFF00);
        Bitmap b = MatchArt.draw(new MatchArt.Side(home, 0xFFC00000, null), new MatchArt.Side(away, 0xFF0030C0, null),
                block(20, 20, 0xFFFFFFFF), "20:00", MatchArt.CENTRE, false, 320, 180);
        assertEquals(320, b.getWidth());
        assertEquals(180, b.getHeight());
        // Opaque everywhere (no hole for a card's own colour to show through).
        for (int y = 0; y < 180; y += 9) for (int x = 0; x < 320; x += 9) assertEquals(0xFF, Color.alpha(b.getPixel(x, y)));
        int l = b.getPixel(16, 60), r = b.getPixel(304, 60);
        assertTrue("home's red on the left", Color.red(l) > Color.blue(l) + 40);
        assertTrue("away's blue on the right", Color.blue(r) > Color.red(r) + 40);
        // Each crest large at its side's middle.
        int hc = b.getPixel(80, 90), ac = b.getPixel(240, 90);
        assertTrue("the home crest", Color.red(hc) > 200 && Color.blue(hc) > 200);
        assertTrue("the away crest", Color.red(ac) > 200 && Color.blue(ac) < 120);
    }

    @Test public void thePlayersPictureHasEachPlayerOverHisSide() {
        Bitmap player = block(50, 100, 0xFF00D000);
        Bitmap b = MatchArt.draw(new MatchArt.Side(null, 0xFFC00000, player), new MatchArt.Side(null, 0xFF0030C0, player), null, "",
                MatchArt.CENTRE, true, 320, 180);
        float[] c = MatchArt.centres(MatchArt.PLAYERS, MatchArt.CENTRE);
        for (float x : c) {
            int px = b.getPixel(Math.round(320 * x), 60);
            assertTrue("a player at " + x, Color.green(px) > Color.red(px) + 40 && Color.green(px) > Color.blue(px) + 40);
        }
    }
}
