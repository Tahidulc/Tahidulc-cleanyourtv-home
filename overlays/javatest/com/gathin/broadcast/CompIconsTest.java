package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;

/**
 * The competitions' icons (CompIcons): each competition's rule, the crop it makes, the cut on made-up pixels (no
 * competition's logo is kept here), the names it knows a competition by, and the monogram while there is no picture. Pure.
 */
public class CompIconsTest {
    /** Every competition the apps list (Espn.LEAGUES) and the ones Try scoreboards adds. */
    static final String[] SLUGS = {"eng.1", "uefa.champions", "eng.fa", "eng.league_cup", "eng.2", "uefa.europa", "uefa.europa.conf",
            "esp.1", "ita.1", "ger.1", "fra.1", "sco.1", "esp.copa_del_rey", "esp.super_cup", "uefa.nations", "fifa.worldq.uefa",
            "uefa.euroq", "fifa.friendly", "fifa.world", "uefa.euro", "eng.3", "eng.4", "ned.1", "por.1", "usa.1", "mex.1"};

    @Test public void everyCompetitionHasARuleAndAMonogram() {
        for (String s : SLUGS) {
            assertNotNull(s, CompIcons.rule(s, null));
            String m = CompIcons.monogram(s, null);
            assertTrue(s + " " + m, m.length() >= 2 && m.length() <= 4);
            // with a picture its rule cuts it; without one the monogram
            assertEquals(s, CompIcons.Source.MONOGRAM, CompIcons.source(s, null, false));
            assertFalse(s, CompIcons.source(s, null, true) == CompIcons.Source.MONOGRAM);
        }
        // a competition of no rule: CompBug's cut of its logo (else the logo), its monogram from its name
        assertEquals(CompIcons.Source.LOGO, CompIcons.source("bra.1", "Brazilian Serie A", true));
        assertFalse(CompIcons.monogram("bra.1", "Brazilian Serie A").isEmpty());
        assertNull(CompIcons.rule("bra.1", "Brazilian Serie A"));
        // the two with no icon of their own keep their wordmark; the rest are word-free
        assertEquals(CompIcons.Source.WORDMARK, CompIcons.source("fifa.friendly", null, true));
        assertEquals(CompIcons.Source.WORDMARK, CompIcons.source("usa.1", null, true));
        assertEquals(CompIcons.Source.CROP, CompIcons.source("eng.1", null, true));
        assertEquals(CompIcons.Source.CROP, CompIcons.source("uefa.champions", null, true));
    }

    @Test public void everyCropIsInsideThePictureAndNeverEmpty() {
        for (Map.Entry<String, CompIcons.Rule> e : CompIcons.RULES.entrySet()) {
            CompIcons.Rule r = e.getValue();
            assertTrue(e.getKey(), r.l >= 0 && r.t >= 0 && r.r <= 1 && r.b <= 1 && r.r > r.l && r.b > r.t);
            for (int size : new int[]{500, 256, 200, 96, 7}) {
                int[] b = CompIcons.cropBox(r, size, size);
                assertNotNull(e.getKey(), b);
                assertTrue(e.getKey() + " at " + size, b[0] >= 0 && b[1] >= 0 && b[2] <= size && b[3] <= size && b[2] > b[0] && b[3] > b[1]);
            }
        }
        assertNull(CompIcons.cropBox(CompIcons.rule("eng.1", null), 0, 0));
    }

    @Test public void theNamesAreKnownAsTheAppsAndEspnGiveThem() {
        String[][] names = {{"English Premier League", "eng.1"}, {"Premier League", "eng.1"}, {"UEFA Champions League", "uefa.champions"},
                {"Champions League", "uefa.champions"}, {"UEFA Europa League", "uefa.europa"}, {"Conference League", "uefa.europa.conf"},
                {"English FA Cup", "eng.fa"}, {"English Carabao Cup", "eng.league_cup"}, {"EFL Cup", "eng.league_cup"},
                {"English League Championship", "eng.2"}, {"Championship", "eng.2"}, {"English League One", "eng.3"},
                {"English League Two", "eng.4"}, {"Scottish Premiership", "sco.1"}, {"Spanish LaLiga", "esp.1"},
                {"Italian Serie A", "ita.1"}, {"German Bundesliga", "ger.1"}, {"French Ligue 1", "fra.1"}, {"Dutch Eredivisie", "ned.1"},
                {"Portuguese Primeira Liga", "por.1"}, {"MLS", "usa.1"}, {"Mexican Liga MX", "mex.1"}, {"Copa del Rey", "esp.copa_del_rey"},
                {"Spanish Supercopa", "esp.super_cup"}, {"UEFA Nations League", "uefa.nations"}, {"Nations League", "uefa.nations"},
                {"FIFA World Cup Qualifying - UEFA", "fifa.worldq.uefa"}, {"World Cup qualifying", "fifa.worldq.uefa"},
                {"UEFA European Championship Qualifying", "uefa.euroq"}, {"Euro qualifying", "uefa.euroq"},
                {"International Friendly", "fifa.friendly"}, {"Friendlies", "fifa.friendly"}, {"FIFA World Cup", "fifa.world"},
                {"World Cup", "fifa.world"}, {"UEFA European Championship", "uefa.euro"}, {"Euro", "uefa.euro"}};
        for (String[] n : names) assertEquals(n[0], n[1], CompIcons.slugOf("", n[0]));
        // the slug given wins; a Scottish Championship is no EFL one (the SPFL's); the Club World Cup its trophy (fifa.cwc)
        assertEquals("ger.1", CompIcons.slugOf("ger.1", "Premier League"));
        assertEquals("sco.1", CompIcons.slugOf("", "Scottish Championship"));
        assertEquals("fifa.cwc", CompIcons.slugOf("", "FIFA Club World Cup"));
        assertNotNull(CompIcons.rule("", "FIFA Club World Cup"));
        assertNull(CompIcons.rule(null, null));
    }

    /** A made-up square logo: an icon (a filled disc) in the top half, a bar of "words" under it. */
    private static int[] logo(int s, int icon, int words) {
        int[] px = new int[s * s];
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float dx = x - s * 0.5f, dy = y - s * 0.26f;
                if (dx * dx + dy * dy < s * s * 0.04f) px[y * s + x] = icon;
                else if (y > s * 0.7f && y < s * 0.85f && x > s * 0.1f && x < s * 0.9f) px[y * s + x] = words;
            }
        }
        return px;
    }

    @Test public void theCutKeepsTheIconAloneAndTrimsIt() {
        int s = 200;
        int[] got = CompIcons.cut(logo(s, 0xFFFFFFFF, 0xFFFFFFFF), s, s, CompIcons.rule("uefa.champions", null));
        assertNotNull(got);
        // the disc alone (80 across), none of the bar under it
        assertTrue(got[0] + "x" + got[1], Math.abs(got[0] - 80) <= 3 && Math.abs(got[1] - 80) <= 3);
        int a = got[2 + (got[1] / 2) * got[0] + got[0] / 2];
        assertEquals(0xFF, a >>> 24);
        // a rule that keeps the white alone leaves a coloured disc out: nothing left, the rule does not fit
        assertNull(CompIcons.cut(logo(s, 0xFFC8102E, 0xFFFFFFFF), s, s, CompIcons.rule("eng.fa", null)));
        // nor does it fit a picture of another shape, or an empty one
        assertNull(CompIcons.cut(new int[400 * 100], 400, 100, CompIcons.rule("uefa.champions", null)));
        assertNull(CompIcons.cut(new int[s * s], s, s, CompIcons.rule("uefa.champions", null)));
    }

    @Test public void theModesPickTheirPixels() {
        assertEquals(0, CompIcons.alpha(0xFFC8102E, CompIcons.WHITE));
        assertTrue(CompIcons.alpha(0xFFFFFFFF, CompIcons.WHITE) > 200);
        assertEquals(0, CompIcons.alpha(0xFFFFFFFF, CompIcons.COLOUR));
        assertEquals(255, CompIcons.alpha(0xFF1D4F9C, CompIcons.COLOUR));
        assertEquals(0, CompIcons.alpha(0xFFFFFFFF, CompIcons.INK));
        assertEquals(255, CompIcons.alpha(0xFF888888, CompIcons.INK));
        assertTrue(CompIcons.alpha(0xFFFFFFFF, CompIcons.LUMA) > CompIcons.alpha(0xFF404040, CompIcons.LUMA));
        assertEquals(0, CompIcons.alpha(0x00FFFFFF, CompIcons.ALL));
    }

    @Test public void onlyTheLargerPiecesAreKept() {
        int w = 20, h = 10;
        int[] a = new int[w * h];
        for (int y = 1; y < 9; y++) for (int x = 1; x < 9; x++) a[y * w + x] = 255;   // 64
        a[5 * w + 15] = 255;                                                          // a speck
        a[0 * w + 4] = 255;                                                           // a crown on top of it
        CompIcons.keepLargest(a, w, h, 0.25f);
        assertEquals(255, a[2 * w + 2]);
        assertEquals(0, a[5 * w + 15]);
        assertEquals(255, a[4]);
    }

    /**
     * A made-up two-tone logo, 200 square (none of any competition's): a head about (100, 64) of radius 46 over a word bar
     * at its foot, solid in ink with a thin line cut across it (as on a logo for light grounds); else the head's outline
     * alone in white (as on the Premier League's logo for dark grounds).
     */
    private static int[] twoTone(boolean solid) {
        int n = 200;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                double d = Math.hypot(x - 100, y - 64);
                boolean on = solid ? d <= 46 && Math.abs(y - 70) > 1 : d <= 46 && d >= 41;
                if (solid && y >= 140 && y < 180 && x >= 30 && x < 170) on = true;          // the words under it
                if (on) px[y * n + x] = solid ? 0xFF38003C : 0xFFFFFFFF;
            }
        }
        return px;
    }

    /** How much of the cut icon's own box it fills (its see-through left out). */
    private static float filled(int[] cut) {
        int w = cut[0], h = cut[1], on = 0;
        for (int i = 0; i < w * h; i++) if ((cut[2 + i] >>> 24) > 127) on++;
        return on / (float) (w * h);
    }

    @Test public void thePremierLeaguesLionIsSolidFromItsLogoForLightGrounds() {
        assertTrue(CompIcons.wantsLight("eng.1", null));
        assertTrue(CompIcons.wantsLight(null, "Premier League"));
        assertFalse(CompIcons.wantsLight("uefa.champions", null));
        assertEquals("https://a.espncdn.com/i/leaguelogos/soccer/500/23.png",
                CompIcons.lightUrl("https://a.espncdn.com/i/leaguelogos/soccer/500-dark/23.png"));
        assertNull(CompIcons.lightUrl("https://example.com/logo.png"));
        CompIcons.Rule light = CompIcons.LIGHT_RULES.get("eng.1");
        assertNotNull(light);
        assertTrue(light.l >= 0f && light.t >= 0f && light.r <= 1f && light.b <= 1f && light.l < light.r && light.t < light.b);
        // from the logo for light grounds: the head solid (its line cut across it kept), the words at its foot left out
        int[] solid = CompIcons.cut(twoTone(true), 200, 200, light);
        assertNotNull(solid);
        assertTrue("solid: " + filled(solid), filled(solid) > 0.6f);
        assertTrue("no words: " + solid[1], solid[1] < 100);
        // the one for dark grounds gives an outline only: why the light one is taken where there is one
        int[] outline = CompIcons.cut(twoTone(false), 200, 200, CompIcons.RULES.get("eng.1"));
        assertNotNull(outline);
        assertTrue("outline: " + filled(outline), filled(outline) < 0.4f);
    }
}
