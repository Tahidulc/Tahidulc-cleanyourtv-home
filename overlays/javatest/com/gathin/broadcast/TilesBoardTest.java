package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** The Tiles scoreboard's rules: the kit each tile wears, the competition's colour, and when each part moves. */
public class TilesBoardTest {
    private static final int RED = 0xFFD6202A, BLACK = 0xFF151515, WHITE = 0xFFF4F5FA, BLUE = 0xFF0F5FD3;

    @After
    public void forget() {
        Worn.forget();
    }

    // ---- the kit each tile wears ---------------------------------------------------------------------------------------

    @Test
    public void aHomeSideInItsHomeShirtWearsTheClubsPattern() {
        TilesBoard.Kit[] k = TilesBoard.choose(new String[]{"home", "home"}, RED, BLACK, BLUE, 0, "AC Milan", "Everton");
        assertEquals("home", k[0].type);
        assertEquals(TilesBoard.Pattern.STRIPES, k[0].pattern);
        assertEquals(RED, k[0].body);
        assertEquals(BLACK, k[0].second);
        assertTrue(k[0].bands % 2 == 1 && k[0].edgeSecond);
        // a club with no pattern on its home shirt: a plain tile in the kit's colour
        assertEquals(TilesBoard.Pattern.PLAIN, k[1].pattern);
        assertEquals(BLUE, k[1].body);
    }

    @Test
    public void hoopsHalvesAndASashAreTheClubsToo() {
        assertEquals(TilesBoard.Pattern.HOOPS, TilesBoard.choose(null, WHITE, 0xFF018749, BLUE, 0, "Celtic", "Rangers")[0].pattern);
        assertEquals(TilesBoard.Pattern.HOOPS, TilesBoard.choose(null, WHITE, 0, BLUE, 0, "Sporting CP", "Benfica")[0].pattern);
        assertEquals(TilesBoard.Pattern.HALVES, TilesBoard.choose(null, 0xFFB01C2E, 0, BLUE, 0, "Genoa", "Roma")[0].pattern);
        assertEquals(TilesBoard.Pattern.SASH, TilesBoard.choose(null, WHITE, 0, BLUE, 0, "Crystal Palace", "Fulham")[0].pattern);
        assertEquals(TilesBoard.Pattern.STRIPES, TilesBoard.choose(null, BLACK, WHITE, BLUE, 0, "Juventus", "Roma")[0].pattern);
        // names as the feeds spell them: accents, FC and the like
        assertTrue(TilesBoard.patterned("Atlético Madrid"));
        assertTrue(TilesBoard.patterned("Newcastle United"));
        assertTrue(TilesBoard.patterned("FC Barcelona"));
        assertFalse(TilesBoard.patterned("Real Madrid"));
        assertFalse(TilesBoard.patterned("Bayern Munich"));
        assertFalse(TilesBoard.patterned(""));
        assertFalse(TilesBoard.patterned(null));
    }

    @Test
    public void aKitThatIsNotTheHomeShirtHasNoPattern() {
        // Milan in their away or third shirt: the colour ESPN names, plain
        TilesBoard.Kit[] away = TilesBoard.choose(new String[]{"home", "away"}, RED, BLACK, 0xFFFFFFFF, 0xFFD6202A, "Everton", "AC Milan");
        assertEquals("away", away[1].type);
        assertEquals(TilesBoard.Pattern.PLAIN, away[1].pattern);
        assertEquals(0xFFFFFFFF, away[1].body);
        TilesBoard.Kit[] third = TilesBoard.choose(new String[]{"home", "third"}, BLUE, 0, 0xFFE9AF3A, 0xFF112117, "Everton", "Newcastle United");
        assertEquals("third", third[1].type);
        assertEquals(TilesBoard.Pattern.PLAIN, third[1].pattern);
        assertEquals(0xFFE9AF3A, third[1].body);
    }

    @Test
    public void thePatternAlwaysShowsOnItsBody() {
        // Juventus' ESPN colour is black with white trim: its black stripes would vanish, so they take the trim
        TilesBoard.Kit juve = TilesBoard.choose(null, BLACK, WHITE, BLUE, 0, "Juventus", "Roma")[0];
        assertTrue(Worn.distance(juve.body, juve.second) >= Worn.CLASH);
        // no trim known either: the club's own base colour, else a plain contrast
        TilesBoard.Kit bare = TilesBoard.choose(null, BLACK, 0, BLUE, 0, "Juventus", "Roma")[0];
        assertTrue(Worn.distance(bare.body, bare.second) >= Worn.CLASH);
        // no colour known: the club's design stands in
        TilesBoard.Kit none = TilesBoard.choose(null, 0, 0, 0, 0, "AC Milan", "Roma")[0];
        assertEquals(TilesBoard.Pattern.STRIPES, none.pattern);
        assertTrue(Worn.distance(none.body, none.second) >= Worn.CLASH);
    }

    @Test
    public void theKitNamedForTheGameBeatsTheClubsOwnColour() {
        Worn.Kit[] named = {new Worn.Kit("home", RED, 0), new Worn.Kit("third", 0xFFE9AF3A, 0xFF112117)};
        assertArrayEquals(new String[]{"home", "third"}, Worn.types(named, RED, 0, BLUE, 0));
        Worn.note("g1", named);
        assertArrayEquals(new String[]{"home", "third"}, Worn.typesOf("g1"));
    }

    @Test
    public void whenColoursClashTheAwaySideWearsItsChangeKit() {
        // nothing named, two reds: the away side changes (Worn.pick), so it is in its away kit; the home side is at home
        assertArrayEquals(new String[]{"home", "away"}, Worn.types(null, 0xFFC8102E, 0, 0xFFE70000, 0xFFFFFFFF));
        // clear colours: both at home
        assertArrayEquals(new String[]{"home", "home"}, Worn.types(null, 0xFFC8102E, 0, 0xFF144992, 0xFFFFFFFF));
        // a game's clash remembered, though the coloured game no longer shows it (Espn.wornOn gives it clubs' colours once)
        Worn.infer("clash", 0xFFC8102E, 0, 0xFFE70000, 0xFFFFFFFF);
        assertEquals("away", Worn.typesOf("clash")[1]);
        int[] worn = Worn.pick(null, 0xFFC8102E, 0, 0xFFE70000, 0xFFFFFFFF);
        Worn.infer("clash", worn[0], worn[1], worn[2], worn[3]);
        assertEquals("away", Worn.typesOf("clash")[1]);
        assertEquals("home", Worn.typesOf("clash")[0]);
        // when ESPN names the kits, its words rule
        Worn.note("clash", new Worn.Kit[]{new Worn.Kit("home", RED, 0), new Worn.Kit("home", 0xFFE70000, 0)});
        assertEquals("home", Worn.typesOf("clash")[1]);
        assertArrayEquals(new String[]{"home", "home"}, Worn.typesOf("none"));
    }

    @Test
    public void milanAtHomeToTheJuveClashesNotAndGetsStripes() {
        // the whole chain, as the apps run it: infer, pick, types, choose
        int hc = 0xFFFB090B, ac = 0xFFFFFFFF;
        Worn.infer("m", hc, BLACK, ac, BLACK);
        int[] c = Worn.pick(Worn.get("m"), hc, BLACK, ac, BLACK);
        TilesBoard.Kit[] k = TilesBoard.choose(Worn.typesOf("m"), c[0], c[1], c[2], c[3], "AC Milan", "Juventus");
        assertEquals(TilesBoard.Pattern.STRIPES, k[0].pattern);
        assertEquals(TilesBoard.Pattern.STRIPES, k[1].pattern);
    }

    // ---- the competition's colour and logo -----------------------------------------------------------------------------

    @Test
    public void theMiddlePanelTakesTheCompetitionsColour() {
        assertEquals(0xFF42125F, TilesBoard.compColour(CompBug.forGame("eng.1", "")));
        assertEquals(0xFFF0483E, TilesBoard.compColour(CompBug.forGame("esp.1", "")));
        assertEquals(0xFF17346F, TilesBoard.compColour(CompBug.forGame("ita.1", "")));
        assertEquals(0xFFD41D1D, TilesBoard.compColour(CompBug.forGame("ger.1", "")));
        // purple, coral, navy, red: each reads as it should
        int pl = TilesBoard.compColour(CompBug.Kind.PL), ll = TilesBoard.compColour(CompBug.Kind.LALIGA),
                sa = TilesBoard.compColour(CompBug.Kind.SERIEA), bl = TilesBoard.compColour(CompBug.Kind.BUNDESLIGA);
        assertTrue(red(pl) > green(pl) && blue(pl) > red(pl) && blue(pl) > 60);
        assertTrue(red(ll) > 200 && green(ll) > blue(ll) - 40 && green(ll) < 120);
        assertTrue(blue(sa) > red(sa) * 2 && blue(sa) > green(sa));
        assertTrue(red(bl) > 180 && green(bl) < 60 && blue(bl) < 60);
        // the four are four colours
        assertEquals(4, new java.util.HashSet<>(java.util.Arrays.asList(pl, ll, sa, bl)).size());
        // other competitions their own; every competition has one that is not the neutral
        for (CompBug.Kind k : CompBug.Kind.values()) {
            if (k.lab()) assertEquals(TilesBoard.NEUTRAL, TilesBoard.compColour(k));
            else assertNotEquals(k.name(), TilesBoard.NEUTRAL, TilesBoard.compColour(k));
            assertEquals(0xFF, TilesBoard.compColour(k) >>> 24);
        }
        // none, or a game with no look of its own: a neutral dark
        assertEquals(TilesBoard.NEUTRAL, TilesBoard.compColour(null));
        assertFalse(TilesBoard.light(TilesBoard.NEUTRAL));
    }

    @Test
    public void theCompetitionIsTheGamesOwnNeverALabLook() {
        assertEquals(CompBug.Kind.SERIEA, TilesBoard.compOf(CompBug.Kind.SERIEA, ""));
        // told nothing (or a Lab look picked by hand), it is the name that says
        assertEquals(CompBug.Kind.LALIGA, TilesBoard.compOf(null, "Spanish LaLiga"));
        assertEquals(CompBug.Kind.PL, TilesBoard.compOf(CompBug.Kind.TILES, "English Premier League"));
        assertEquals(CompBug.Kind.BUNDESLIGA, TilesBoard.compOf(CompBug.Kind.DUO, "German Bundesliga"));
        assertNull(TilesBoard.compOf(null, "International Friendly"));
        assertNull(TilesBoard.compOf(CompBug.Kind.TILES, ""));
        assertNull(TilesBoard.compOf(null, null));
    }

    @Test
    public void theLogoBehindTheScoreIsTheOneForThePanelsGround() {
        for (CompBug.Kind k : new CompBug.Kind[]{CompBug.Kind.PL, CompBug.Kind.LALIGA, CompBug.Kind.SERIEA, CompBug.Kind.BUNDESLIGA}) {
            assertFalse(k.name(), TilesBoard.logoOnLight(TilesBoard.compColour(k)));
        }
        assertTrue(TilesBoard.logoOnLight(0xFFF4F5FA));
        // noticeable either way: 30 to 35 % on a dark panel, about 25 % on a light one
        float dark = TilesBoard.watermark(TilesBoard.compColour(CompBug.Kind.PL)), light = TilesBoard.watermark(0xFFF4F5FA);
        assertTrue(dark >= 0.30f && dark <= 0.35f);
        assertTrue(light >= 0.23f && light <= 0.27f);
        assertTrue(TilesBoard.watermark(0xFFF4F5FA) < TilesBoard.watermark(TilesBoard.compColour(CompBug.Kind.PL)));
    }

    // ---- coming and going ----------------------------------------------------------------------------------------------

    @Test
    public void itComesInInAboutNineTenthsOfASecondAndGoesOutInSixTenths() {
        assertEquals(900, TilesBoard.duration(true, false));
        assertEquals(600, TilesBoard.duration(false, false));
        assertTrue(TilesBoard.duration(true, true) < 500 && TilesBoard.duration(false, true) < 400);
        assertTrue(TilesBoard.duration(true, false) > TilesBoard.duration(false, false));
    }

    @Test
    public void opening_theTilesAreTogetherBeforeTheySeparateAndTheScoreWaitsForTheFullGap() {
        TilesBoard.Phase none = TilesBoard.phase(0f, false, false), all = TilesBoard.phase(1f, false, false);
        assertEquals(0f, none.tiles, 0f);
        assertEquals(0f, none.slide, 0f);
        assertEquals(0f, none.score, 0f);
        assertEquals(0f, none.clock, 0f);
        assertEquals(1f, all.tiles, 1e-4f);
        assertEquals(1f, all.slide, 1e-4f);
        assertEquals(1f, all.score, 1e-4f);
        assertEquals(1f, all.clock, 1e-4f);
        assertEquals(1f, all.alpha, 0f);
        assertEquals(1f, all.scale, 0f);
        for (boolean lite : new boolean[]{false, true}) {
            float slid = 0f, a = 0f, c = 0f;
            boolean popped = false, separated = false;
            for (float f = 0f; f <= 1.0001f; f += 0.0025f) {
                TilesBoard.Phase p = TilesBoard.phase(f, false, lite);
                // together (gap 0) while they pop, before they separate: the tiles are up before the slide begins
                if (p.slide > 0f) {
                    separated = true;
                    assertTrue("up before they separate (f=" + f + ")", p.tiles > 0.9f);
                }
                if (p.tiles > 0f && p.slide == 0f) popped = true;
                // the score's alpha stays 0 until the gap is full; the clock after the score
                if (p.slide < 1f - 1e-6f) {
                    assertEquals("score waits for the full gap (f=" + f + ")", 0f, p.score, 0f);
                    assertEquals(0f, p.clock, 0f);
                }
                if (p.score > 0f) assertEquals(1f, p.slide, 1e-6f);
                assertTrue(p.clock <= p.score + 1e-6f);
                // one way only, the board itself all there throughout
                assertTrue(p.slide >= slid - 1e-6f && p.score >= a - 1e-6f && p.clock >= c - 1e-6f);
                slid = p.slide;
                a = p.score;
                c = p.clock;
                assertEquals(1f, p.alpha, 0f);
                assertEquals(1f, p.scale, 0f);
            }
            assertTrue(popped && separated);
        }
        // the pop is quick and springs a little on the full tier (none on Lite); then the slide; then the score, the clock a beat after
        float top = 0f, liteTop = 0f;
        for (float f = 0f; f <= TilesBoard.POP_END; f += 0.005f) {
            top = Math.max(top, TilesBoard.phase(f, false, false).tiles);
            liteTop = Math.max(liteTop, TilesBoard.phase(f, false, true).tiles);
        }
        assertTrue(top > 1.03f && top < 1.15f);
        assertTrue(liteTop <= 1f);
        assertTrue(TilesBoard.POP_END <= TilesBoard.SLIDE_FROM + 0.05f);
        assertEquals(TilesBoard.SLIDE_TO, TilesBoard.SCORE_FROM, 0f);
        assertTrue(TilesBoard.SCORE_FROM < TilesBoard.CLOCK_FROM && TilesBoard.SCORE_TO < TilesBoard.CLOCK_TO && TilesBoard.CLOCK_TO <= 1f);
        assertEquals(0.24, TilesBoard.SLIDE_FROM * TilesBoard.IN_MS / 1000.0, 0.02);
        assertEquals(0.56, TilesBoard.SCORE_FROM * TilesBoard.IN_MS / 1000.0, 0.02);
    }

    @Test
    public void closing_theGapReachesZeroBeforeTheBoardFadesAndTheScaleStaysOne() {
        for (boolean lite : new boolean[]{false, true}) {
            boolean fading = false, scoreGone = false;
            float slide = 1f;
            for (float f = 1f; f >= 0f; f -= 0.0025f) {
                TilesBoard.Phase p = TilesBoard.phase(f, true, lite);
                // the scale stays one throughout, to the very end: nothing shrinks
                assertEquals("scale (f=" + f + ")", 1f, p.scale, 0f);
                assertEquals("tiles (f=" + f + ")", 1f, p.tiles, 0f);
                assertTrue(p.slide <= slide + 1e-6f);
                slide = p.slide;
                // the score and clock are gone before the tiles start to slide together
                if (p.slide < 1f - 1e-6f) {
                    assertEquals(0f, p.score, 0f);
                    assertEquals(0f, p.clock, 0f);
                }
                if (p.score < 1f) scoreGone = true;
                if (p.score > 0f) assertEquals("the tiles stay apart while the score fades", 1f, p.slide, 1e-6f);
                // the board's alpha begins to drop only when the gap has reached 0
                if (p.alpha < 1f - 1e-6f) {
                    fading = true;
                    assertEquals("the gap is shut when the board begins to fade (f=" + f + ")", 0f, p.slide, 0f);
                }
                if (p.slide > 0f) assertEquals(1f, p.alpha, 0f);
            }
            assertTrue(fading && scoreGone);
            assertEquals(0f, TilesBoard.phase(0f, true, lite).alpha, 0f);
            assertEquals(1f, TilesBoard.phase(1f, true, lite).alpha, 0f);
            assertEquals(1f, TilesBoard.phase(1f, true, lite).score, 1e-5f);
        }
        // the order in time on the full tier: score and clock out, the tiles together, then the board fades
        long met = Math.round((1f - TilesBoard.SLIDE_FROM) * TilesBoard.OUT_MS);
        assertTrue(met > 380 && met < 480);
        long at = TilesBoard.outSwishAt(false);
        assertTrue(at > 250 && at <= met && at + 100 >= met);
        assertTrue(TilesBoard.outSwishAt(true) < TilesBoard.duration(false, true));
        assertTrue(TilesBoard.duration(false, true) < TilesBoard.duration(false, false));
        assertTrue(TilesBoard.duration(true, true) < TilesBoard.duration(true, false));
    }

    @Test
    public void goingOutIsTheOpeningBackwardsTheSameSlideAndFades() {
        for (float f = 0f; f <= 1f; f += 0.01f) {
            TilesBoard.Phase out = TilesBoard.phase(f, true, false), in = TilesBoard.phase(f, false, false);
            assertEquals(in.slide, out.slide, 0f);
            assertEquals(in.score, out.score, 0f);
            assertEquals(in.clock, out.clock, 0f);
        }
    }

    @Test
    public void theSwishesAreTheFamilysOwnAndSoft() {
        assertEquals("tiles-in", Sfx.TILES_IN);
        assertEquals("tiles-out", Sfx.TILES_OUT);
        // its loudest moment in the middle of the slide
        float peak = Sfx.TILES_IN_PEAK_MS / (float) TilesBoard.IN_MS;
        assertTrue(peak >= TilesBoard.SLIDE_FROM && peak <= TilesBoard.SLIDE_TO + 0.05f);
        // under the programme: the board level the TV sets is a gain below one
        assertTrue(Sfx.UNDER_PROGRAMME < 0.5f);
    }

    @Test
    public void aPopOutIsJoinedToTheBoardAsHighAsTheMiddlePanelWithTheTilesCorners() {
        for (float u : new float[]{24f, 48f, 96f, 150f}) {
            TilesBoard.Join j = TilesBoard.join(u);
            // as high as the middle panel, in line with it
            assertEquals(TilesBoard.PANEL_TOP * u, j.top, 1e-3f);
            assertEquals((TilesBoard.PANEL_FOOT - TilesBoard.PANEL_TOP) * u, j.height, 1e-3f);
            // its outer corners the tiles' radius, as a share of its own height
            assertEquals(TilesBoard.RADIUS * u, j.radius, 1e-3f);
            assertEquals(j.radius, j.round() * j.height, 1e-3f);
            // flush with the tile: its visible left edge is the tile's right edge (within a pixel); it runs on under the tile
            float boardRight = 500f;
            assertEquals(boardRight - j.tileInset, TilesBoard.stripLeft(boardRight, u), 1f);
            assertTrue(j.plug > j.radius * 0.5f && j.plug < u);
            // within the board: inside the tiles' height
            assertTrue(j.top > 0 && j.top + j.height < u);
        }
        // the board stands as high as the Card look; its tiles and the tab's room are TALL rows of it
        assertEquals(1.6f * TilesBoard.TALL, CompBug.Kind.TILES.tall, 1e-4f);
        assertTrue(CompBug.Kind.TILES.tall >= TilesBoard.TALL);
    }

    @Test
    public void theAddedTimeTabIsTheBoardsWholeWidthAndAboutFortyPercentOfThePanelsHeight() {
        float u = 100f, panelH = (TilesBoard.PANEL_FOOT - TilesBoard.PANEL_TOP) * u;
        float share = TilesBoard.TAB_H * u / panelH;
        assertTrue("height share " + share, share >= 0.40f && share <= 0.46f);
        // the whole board is tall enough for the tab and its shadow under the panel
        assertTrue(TilesBoard.TALL * u >= TilesBoard.PANEL_FOOT * u + TilesBoard.TAB_H * u + 0.02f * u);
        // the board's whole width: from the left tile's outer edge to the right tile's
        for (float boardW : new float[]{300f, 433f, 900f}) assertEquals(boardW, TilesBoard.tabWidth(boardW), 1f);
        // deeper than the panel, so it reads as hanging from it
        int panel = TilesBoard.compColour(TilesBoard.compOf(CompBug.Kind.PL, "Premier League"));
        assertTrue(BoardColours.luminance(TilesBoard.addedTabColour(panel)) < BoardColours.luminance(panel));
    }

    @Test
    public void theAddedTimeTabSlidesDownWhenAnnouncedAndBackUpWhenItEnds() {
        TilesBoard.TabState t = new TilesBoard.TabState();
        // a board that is already in added time when first seen shows the tab out
        assertFalse(t.set("", 1000));
        assertEquals(0f, t.slide(1000), 0f);
        assertTrue(t.set("+4", 2000));
        assertEquals("+4", t.text);
        assertEquals(0f, t.slide(2000), 1e-3f);
        float mid = t.slide(2000 + TilesBoard.TAB_MS / 3);
        assertTrue(mid > 0.2f && mid < 0.95f);
        assertEquals(1f, t.slide(2000 + TilesBoard.TAB_MS), 1e-3f);
        assertFalse(t.set("+4", 2000 + TilesBoard.TAB_MS + 5000));
        // half time or full time: it goes back up under the panel, its text kept while it does
        assertTrue(t.set("", 9000));
        assertEquals("+4", t.text);
        assertEquals(1f, t.slide(9000), 1e-3f);
        assertTrue(t.slide(9000 + TilesBoard.TAB_MS / 2) < 1f && t.slide(9000 + TilesBoard.TAB_MS / 2) > 0f);
        assertEquals(0f, t.slide(9000 + TilesBoard.TAB_MS), 1e-3f);
        // first seen already in added time: out at once, no slide
        TilesBoard.TabState late = new TilesBoard.TabState();
        assertFalse(late.set("+2", 5000));
        assertEquals(1f, late.slide(5000), 1e-3f);
    }

    private static void box(int[] px, int w, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) px[y * w + x] = 0xFFFFFFFF;
    }

    @Test
    public void aLogosIconIsItsTallPieceAtOneEndAndNeverALetter() {
        int w = 600, h = 100;
        // a ball (pieces inside it, a dotted edge) at the left, then letters just over half its height
        int[] left = new int[w * h];
        box(left, w, 2, 2, 90, 98);
        for (int y = 30; y < 70; y += 20) for (int x = 20; x < 70; x += 20) { box(left, w, x, y, x + 6, y + 6); }
        for (int k = 0; k < 8; k++) box(left, w, 130 + k * 55, 22, 130 + k * 55 + 40, 78);
        int[] a = CompBug.iconBox(left, w, h);
        assertNotNull(a);
        assertEquals(2, a[0]);
        assertTrue(a[2] <= 92);
        // a shield at the right end, the word before it
        int[] right = new int[w * h];
        for (int k = 0; k < 4; k++) box(right, w, 5 + k * 50, 30, 5 + k * 50 + 35, 70);
        box(right, w, 300, 5, 370, 95);
        int[] b = CompBug.iconBox(right, w, h);
        assertNotNull(b);
        assertEquals(300, b[0]);
        // horns wider than the badge are still an icon (a little wider than high); a whole word is not
        int[] horns = new int[w * h];
        box(horns, w, 2, 2, 155, 96);
        box(horns, w, 200, 22, 560, 76);
        assertNotNull(CompBug.iconBox(horns, w, h));
        int[] word = new int[w * h];
        for (int k = 0; k < 8; k++) box(word, w, 10 + k * 70, 20, 10 + k * 70 + 50, 80);
        assertNull(CompBug.iconBox(word, w, h));
        assertNull(CompBug.iconBox(new int[w * h], w, h));
    }

    @Test
    public void aSquareLogoWithItsNameUnderItIsCutToItsIconAlone() {
        // ESPN's Premier League logo as the TV gets it: a square, the lion (a crown over a head) above "Premier / League"
        int w = 500, h = 500;
        int[] px = new int[w * h];
        box(px, w, 150, 80, 360, 300);        // the head
        for (int k = 0; k < 5; k++) box(px, w, 185 + k * 40, 20, 205 + k * 40, 70);   // the crown's points, a little above it
        for (int k = 0; k < 7; k++) box(px, w, 118 + k * 38, 340, 118 + k * 38 + 30, 400);   // "Premier"
        for (int k = 0; k < 6; k++) box(px, w, 118 + k * 45, 425, 118 + k * 45 + 36, 485);   // "League"
        int[] b = CompBug.iconBox(px, w, h);
        assertNotNull(b);
        // the lion with its crown, from the crown's top to the head's foot, and nothing of the letters under it
        assertEquals(20, b[1]);
        assertEquals(300, b[3]);
        assertTrue("x " + b[0] + ".." + b[2], b[0] >= 149 && b[2] <= 367);
        // and a picture of the name alone has no icon at all
        int[] words = new int[w * h];
        for (int k = 0; k < 7; k++) box(words, w, 118 + k * 38, 340, 118 + k * 38 + 30, 400);
        for (int k = 0; k < 6; k++) box(words, w, 118 + k * 45, 425, 118 + k * 45 + 36, 485);
        assertNull(CompBug.iconBox(words, w, h));
    }

    // ---- one kit rule for every look ---------------------------------------------------------------------------------

    @Test
    public void aBoardToldNoKitsWearsAPlainOneInItsClubsColourAsTilesDoes() {
        TilesBoard.Kit chosen = new TilesBoard.Kit("away", RED, WHITE, TilesBoard.Pattern.PLAIN, 0, false);
        assertTrue(chosen == TilesBoard.orPlain(chosen, BLUE, true));
        TilesBoard.Kit plain = TilesBoard.orPlain(null, 0x0F5FD3, false);
        assertEquals("away", plain.type);
        assertEquals(BLUE, plain.body);
        assertEquals(BLUE, plain.second);
        assertEquals(TilesBoard.Pattern.PLAIN, plain.pattern);
        // no colour at all: the tiles' own navy
        assertEquals(0xFF2A3350, TilesBoard.orPlain(null, 0, true).body);
    }

    @Test
    public void onASquareThePatternIsTheTilesOwn() {
        // seven stripes, the edges in the second colour: the 1st, 3rd, 5th and 7th of seven bands across
        TilesBoard.Kit stripes = new TilesBoard.Kit("home", WHITE, RED, TilesBoard.Pattern.STRIPES, 7, true);
        float[][] p = TilesBoard.pieces(stripes, 10, 20, 80, 90);
        assertEquals(4, p.length);
        for (int i = 0; i < 4; i++) {
            assertEquals(10 + 70f * (2 * i) / 7, p[i][0], 1e-3);
            assertEquals(10 + 70f * (2 * i + 1) / 7, p[i][2], 1e-3);
            assertEquals(20, p[i][1], 1e-3);
            assertEquals(90, p[i][5], 1e-3);
        }
        // hoops the same down the tile; fifteen thin hoops, the edges the body (Leeds-like): the even bands
        TilesBoard.Kit hoops = new TilesBoard.Kit("home", WHITE, BLUE, TilesBoard.Pattern.HOOPS, 15, false);
        float[][] h = TilesBoard.pieces(hoops, 0, 0, 150, 150);
        assertEquals(7, h.length);
        assertEquals(10, h[0][1], 1e-3);
        assertEquals(20, h[0][5], 1e-3);
        // halves: its right half; a sash: the tile's band from top right to foot left
        TilesBoard.Kit halves = new TilesBoard.Kit("home", BLUE, WHITE, TilesBoard.Pattern.HALVES, 0, false);
        assertArrayEquals(new float[]{50, 0, 100, 0, 100, 100, 50, 100}, TilesBoard.pieces(halves, 0, 0, 100, 100)[0], 1e-3f);
        TilesBoard.Kit sash = new TilesBoard.Kit("home", WHITE, RED, TilesBoard.Pattern.SASH, 0, false);
        assertArrayEquals(new float[]{58, 0, 105, 0, 42, 100, -5, 100}, TilesBoard.pieces(sash, 0, 0, 100, 100)[0], 1e-3f);
        // a plain kit, or one whose pattern is in its own body's colour: nothing over the body
        assertEquals(0, TilesBoard.pieces(new TilesBoard.Kit("home", RED, WHITE, TilesBoard.Pattern.PLAIN, 0, false), 0, 0, 9, 9).length);
        assertEquals(0, TilesBoard.pieces(new TilesBoard.Kit("home", RED, RED, TilesBoard.Pattern.STRIPES, 7, true), 0, 0, 9, 9).length);
    }

    @Test
    public void onAStripThePatternIsScaledToItAndStillReads() {
        TilesBoard.Kit stripes = new TilesBoard.Kit("home", WHITE, RED, TilesBoard.Pattern.STRIPES, 7, true);
        // a narrow strip down a row (the Broadcast Bar's, 0.28 of a row wide): never thinner than three across, the
        // edges still the second colour, all inside the strip
        float[][] p = TilesBoard.pieces(stripes, 0, 0, 28, 100);
        assertEquals(2, p.length);
        assertEquals(0, p[0][0], 1e-3);
        assertEquals(28f / 3, p[0][2], 1e-3);
        assertEquals(28f * 2 / 3, p[1][0], 1e-3);
        assertEquals(28, p[1][2], 1e-3);
        // a wide wing (Team Capsule's, Tiles V2's): the seven stripes across it, as on the tile
        assertEquals(4, TilesBoard.pieces(stripes, 0, 0, 170, 100).length);
        assertEquals(170f / 7, TilesBoard.pieces(stripes, 0, 0, 170, 100)[0][2], 1e-3);
        // hoops down a narrow strip keep the tile's seven, and never run past the strip
        TilesBoard.Kit hoops = new TilesBoard.Kit("home", WHITE, 0xFF0B7A3E, TilesBoard.Pattern.HOOPS, 7, true);
        float[][] h = TilesBoard.pieces(hoops, 5, 0, 33, 100);
        assertEquals(4, h.length);
        assertEquals(100f / 7, h[0][5], 1e-3);
        for (float[] q : h) assertTrue(q[5] <= 100 + 1e-3);
        // a thin line along a crest's foot (Crests and time, Floodlight): three hoops down it, no more than fit
        assertEquals(2, TilesBoard.pieces(hoops, 0, 0, 120, 6).length);
    }

    private static int red(int c) { return (c >> 16) & 0xFF; }
    private static int green(int c) { return (c >> 8) & 0xFF; }
    private static int blue(int c) { return c & 0xFF; }
}
