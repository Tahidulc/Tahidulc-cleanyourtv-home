package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Text that reads on any ground: Tiles' panel and tiles, and the full-time page's lit rows and bars (WCAG 4.5:1). */
public class InkTest {
    private static final int WHITE = 0xFFFFFFFF, YELLOW = 0xFFFFD21E, LIGHT_BLUE = 0xFF9FD3F2, MID_RED = 0xFFC0392B, PURPLE = 0xFF42125F,
            NAVY = 0xFF17346F, BLACK = 0xFF000000;
    private static final int[] GROUNDS = {WHITE, YELLOW, LIGHT_BLUE, MID_RED, PURPLE, NAVY, BLACK};

    /** The contrast the chosen ink really has on a ground, the shade behind it counted. */
    private static double shown(int ground) {
        TextInk.Pick p = TextInk.pick(ground);
        return BoardColours.contrast(p.ink, TextInk.under(ground, p.scrim));
    }

    @Test
    public void whiteOnDarkAndNearBlackOnLight() {
        assertEquals(TextInk.NEAR_BLACK, TextInk.pick(WHITE).ink);
        assertEquals(TextInk.NEAR_BLACK, TextInk.pick(YELLOW).ink);
        assertEquals(TextInk.NEAR_BLACK, TextInk.pick(LIGHT_BLUE).ink);
        assertEquals(TextInk.WHITE, TextInk.pick(PURPLE).ink);
        assertEquals(TextInk.WHITE, TextInk.pick(NAVY).ink);
        assertEquals(TextInk.WHITE, TextInk.pick(BLACK).ink);
        // clear grounds need no shade
        for (int g : new int[]{WHITE, YELLOW, LIGHT_BLUE, PURPLE, NAVY, BLACK}) assertEquals(Integer.toHexString(g), 0, TextInk.pick(g).scrim);
    }

    @Test
    public void everyGroundReachesFourPointFiveWithTheShadeCounted() {
        for (int g : GROUNDS) assertTrue(Integer.toHexString(g) + " " + shown(g), shown(g) >= TextInk.MIN);
        // the whole colour cube in steps: no ground, mid-tones included, is left under 4.5:1
        int n = 0;
        for (int r = 0; r <= 255; r += 17) {
            for (int g = 0; g <= 255; g += 17) {
                for (int b = 0; b <= 255; b += 17) {
                    int c = 0xFF000000 | r << 16 | g << 8 | b;
                    assertTrue(Integer.toHexString(c) + " " + shown(c), shown(c) >= TextInk.MIN);
                    n++;
                }
            }
        }
        assertEquals(16 * 16 * 16, n);
    }

    @Test
    public void aMidToneGetsASoftShadeBehindTheTextNotAChangedGround() {
        // mid red and a mid grey: neither white nor near-black reaches 4.5, so a shade is put behind the text
        for (int g : new int[]{MID_RED, 0xFF808080, 0xFF7A7A7A}) {
            TextInk.Pick p = TextInk.pick(g);
            assertTrue(Integer.toHexString(g), Math.max(BoardColours.contrast(TextInk.WHITE, g), BoardColours.contrast(TextInk.NEAR_BLACK, g)) < TextInk.MIN
                    || p.scrim == 0);
            if (p.scrim != 0) {
                assertTrue(Integer.toHexString(g), (p.scrim >>> 24) > 0 && (p.scrim >>> 24) <= 0xE6);
                // a black shade behind white text, a white one behind near-black
                assertEquals(p.ink == TextInk.WHITE ? 0 : 0xFFFFFF, p.scrim & 0xFFFFFF);
            }
        }
        assertNotEquals("a mid grey needs a shade", 0, TextInk.pick(0xFF7A7A7A).scrim);
        // the lightest shade that does it
        TextInk.Pick grey = TextInk.pick(0xFF7A7A7A);
        int a = grey.scrim >>> 24;
        assertTrue(a < 0xE6);
    }

    @Test
    public void textOnGroundsThatVaryReadsOnEveryOne() {
        // a panel's lit top and its foot: the worst of them counts
        TextInk.Pick p = TextInk.pick(0xFF9A3A4A, 0xFF7A2A3A, 0xFFB04A5A);
        for (int g : new int[]{0xFF9A3A4A, 0xFF7A2A3A, 0xFFB04A5A}) {
            assertTrue(BoardColours.contrast(p.ink, TextInk.under(g, p.scrim)) >= TextInk.MIN);
        }
    }

    @Test
    public void tilesScoreAndClockReadOnEveryCompetitionAndOnTheRangeOfGrounds() {
        java.util.List<Integer> panels = new java.util.ArrayList<>();
        for (CompBug.Kind k : CompBug.Kind.values()) panels.add(TilesBoard.compColour(k));
        for (int g : GROUNDS) panels.add(g);
        for (int panel : panels) {
            // the grounds the score stands on (gloss and faint logo laid over), and the clock's
            int[] score = {BoardColours.mix(panel | 0xFF000000, WHITE, 0.36f), BoardColours.mix(panel | 0xFF000000, BLACK, 0.27f), panel, BoardColours.mix(panel | 0xFF000000, WHITE, 0.10f)};
            int[] clock = {BoardColours.mix(panel | 0xFF000000, WHITE, 0.33f), BoardColours.mix(panel | 0xFF000000, BLACK, 0.27f), BoardColours.mix(panel | 0xFF000000, BLACK, 0.13f), panel};
            TextInk.Pick s = TilesBoard.scoreInk(panel), c = TilesBoard.clockInk(panel);
            for (int g : score) assertTrue(Integer.toHexString(panel) + " score on " + Integer.toHexString(g),
                    BoardColours.contrast(s.ink, TextInk.under(g, s.scrim)) >= TextInk.MIN);
            for (int g : clock) assertTrue(Integer.toHexString(panel) + " clock on " + Integer.toHexString(g),
                    BoardColours.contrast(c.ink, TextInk.under(g, c.scrim)) >= TextInk.MIN);
        }
        // the four named: purple and red and navy take white, coral does not take white blindly
        assertEquals(TextInk.WHITE, TilesBoard.scoreInk(TilesBoard.compColour(CompBug.Kind.PL)).ink);
        assertEquals(TextInk.WHITE, TilesBoard.scoreInk(TilesBoard.compColour(CompBug.Kind.SERIEA)).ink);
        assertEquals(TextInk.WHITE, TilesBoard.scoreInk(TilesBoard.compColour(CompBug.Kind.BUNDESLIGA)).ink);
        // the stoppage pill (the family's added-time red) carries white
        assertTrue(BoardColours.contrast(TextInk.WHITE, AddedTime.RED) >= TextInk.MIN);
    }

    @Test
    public void aCodeOnAStripedTileReadsOnBothStripes() {
        for (String club : new String[]{"AC Milan", "Juventus", "Newcastle United", "Leeds United", "Barcelona", "Celtic"}) {
            TilesBoard.Kit k = TilesBoard.choose(null, 0xFFFB090B, 0xFF151515, 0xFF0F5FD3, 0, club, "Roma")[0];
            for (int g : new int[]{k.body, k.second}) {
                TextInk.Pick p = TilesBoard.codeInk(k);
                assertTrue(club + " on " + Integer.toHexString(g), BoardColours.contrast(p.ink, TextInk.under(g, p.scrim)) >= TextInk.MIN);
            }
        }
    }

    @Test
    public void aCrestThatWouldNotStandOutGetsASoftGlowRoundItsShapeNeverADisc() {
        TilesBoard.Kit plainBlue = new TilesBoard.Kit("home", 0xFF0F5FD3, 0, TilesBoard.Pattern.PLAIN, 0, false);
        TilesBoard.Kit stripes = new TilesBoard.Kit("home", 0xFF151515, 0xFFFFFFFF, TilesBoard.Pattern.STRIPES, 7, true);
        TilesBoard.Kit white = new TilesBoard.Kit("home", 0xFFFFFFFF, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        // not known: none; a crest that reads on its kit: none
        assertEquals(0, TilesBoard.crestGlow(plainBlue, 0));
        assertEquals(0, TilesBoard.crestGlow(white, 0xFFC8102E));
        assertEquals(0, TilesBoard.crestGlow(plainBlue, 0xFFFFD400));
        // a blue crest on a blue kit: it sinks, so a light glow round it (a dark kit)
        assertEquals(TilesBoard.GLOW_LIGHT, TilesBoard.crestGlow(plainBlue, 0xFF1060D0));
        // a pale crest on a white kit: a dark glow
        assertEquals(TilesBoard.GLOW_DARK, TilesBoard.crestGlow(white, 0xFFF0F0F0));
        // across black and white stripes a near-black one is lost on the black ones: a glow, light or dark by how light the kit is on the whole
        assertNotEquals(0, TilesBoard.crestGlow(stripes, 0xFF303030));
        // a glow is a colour with no alpha of its own (the board draws it faint), light or dark: never a soft translucent disc
        assertEquals(0xFF, TilesBoard.GLOW_LIGHT >>> 24);
        assertEquals(0xFF, TilesBoard.GLOW_DARK >>> 24);
    }

    // ---- the full-time page --------------------------------------------------------------------------------------------

    @Test
    public void theFullTimePagesFixedGroundsAreReadable() {
        // the page's own navy, rows, and quieter inks (fulltime.html): each at 4.5 or more
        int navy = 0xFF0B1736, row = 0xFF16295A;
        for (int[] p : new int[][]{{0xFFFFFFFF, navy}, {0xFFFFFFFF, row}, {0xFFC9D3EC, navy}, {0xFF8FA0C8, navy}, {0xFFAEBBD8, row},
                {0xFF3DDC84, navy}, {0xFFFF6B6B, navy}, {0xFF101A33, 0xFFFFD43B}}) {
            assertTrue(Integer.toHexString(p[0]) + " on " + Integer.toHexString(p[1]), BoardColours.contrast(p[0], p[1]) >= TextInk.MIN);
        }
    }

    @Test
    public void theFullTimePageChoosesTheSameInkAsTheJava() throws Exception {
        File js = StrapLooksTest.overlays("src/host/ink.js");
        // the page it is loaded by, and the copy the apps package
        assertTrue(java.util.Arrays.equals(Files.readAllBytes(js.toPath()), Files.readAllBytes(StrapLooksTest.overlays("assets/broadcast/ink.js").toPath())));
        assertTrue(new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.html").toPath()), StandardCharsets.UTF_8).contains("src=\"ink.js\""));
        assertTrue(java.util.Arrays.equals(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.js").toPath()),
                Files.readAllBytes(StrapLooksTest.overlays("assets/broadcast/fulltime.js").toPath())));
        Process probe;
        try {
            probe = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
        } catch (IOException e) {
            Assume.assumeNoException("no Node to run the page's own sums", e);
            return;
        }
        probe.waitFor();
        int[] grounds = {WHITE, YELLOW, LIGHT_BLUE, MID_RED, PURPLE, NAVY, BLACK, 0xFF808080, 0xFF7A7A7A, 0xFFF0483E, 0xFFE8650F, 0xFF16A34A,
                0xFFD41D1D, 0xFFFDE100, 0xFF9A3A4A, 0xFF5AAEE5};
        StringBuilder list = new StringBuilder();
        for (int g : grounds) list.append(list.length() == 0 ? "" : ",").append("'#").append(String.format("%06X", g & 0xFFFFFF)).append("'");
        String script = "const I=require(process.argv[1]);for(const g of [" + list + "]){const p=I.pick(g);"
                + "console.log(g+' '+p.ink+' '+(p.scrim?p.scrim.colour+' '+Math.round(p.scrim.alpha*255):'-'))}";
        Process p = new ProcessBuilder("node", "-e", script, js.getAbsolutePath()).redirectErrorStream(true).start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (int g : grounds) {
                String line = r.readLine();
                TextInk.Pick j = TextInk.pick(g);
                String ink = String.format("#%06X", j.ink & 0xFFFFFF);
                String shade = j.scrim == 0 ? "-" : String.format("#%06X %d", j.scrim & 0xFFFFFF, j.scrim >>> 24);
                assertEquals(String.format("#%06X ", g & 0xFFFFFF) + ink + " " + shade, line);
            }
        }
        assertEquals(0, p.waitFor());
    }

    @Test
    public void theFullTimePageUsesTheInkNotAGuess() throws IOException {
        String js = new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.js").toPath()), StandardCharsets.UTF_8);
        assertTrue(js.contains("INK.pick"));
        // the old guess at dark and light is gone
        assertTrue(!js.contains("lum(bg) > 0.4"));
        // every lit row's cells, and the stats' club blocks, take it
        assertTrue(js.contains("shade(nm, colours[p[0]])"));
        assertTrue(js.contains("cell(el('div', 'nm', r.name))"));
    }
}
