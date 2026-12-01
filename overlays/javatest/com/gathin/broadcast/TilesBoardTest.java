package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
        // faint either way, fainter on a light panel
        assertTrue(TilesBoard.watermark(TilesBoard.compColour(CompBug.Kind.PL)) > 0.1f && TilesBoard.watermark(TilesBoard.compColour(CompBug.Kind.PL)) < 0.25f);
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
    public void theTilesPopTogetherThenSlideApartThenTheScoreAndClockRiseInOrder() {
        // nothing at the start, everything at the end
        TilesBoard.Phase none = TilesBoard.phase(0f, false, false), all = TilesBoard.phase(1f, false, false);
        assertEquals(0f, none.tiles, 0f);
        assertEquals(0f, none.slide, 0f);
        assertEquals(0f, none.score, 0f);
        assertEquals(0f, none.clock, 0f);
        assertEquals(1f, all.tiles, 1e-4f);
        assertEquals(1f, all.slide, 1e-4f);
        assertEquals(1f, all.score, 1e-4f);
        assertEquals(1f, all.clock, 1e-4f);
        assertEquals(0f, all.scoreRise, 1e-4f);
        assertEquals(0f, all.clockRise, 1e-4f);
        // while they pop (the first 0.27 s of 0.9) they sit together: not slid, no score
        TilesBoard.Phase popping = TilesBoard.phase(TilesBoard.SLIDE_FROM * 0.8f, false, false);
        assertTrue(popping.tiles > 0.5f);
        assertEquals(0f, popping.slide, 0f);
        assertEquals(0f, popping.score, 0f);
        // the spring overshoots a little, and settles at one
        float top = 0f;
        for (float f = 0f; f <= TilesBoard.POP_END; f += 0.005f) top = Math.max(top, TilesBoard.phase(f, false, false).tiles);
        assertTrue(top > 1.03f && top < 1.15f);
        // sliding: the gap opens after the pop, before the score
        TilesBoard.Phase sliding = TilesBoard.phase((TilesBoard.SLIDE_FROM + TilesBoard.SLIDE_TO) / 2f, false, false);
        assertTrue(sliding.slide > 0.3f && sliding.slide < 1f);
        assertEquals(0f, sliding.clock, 0f);
        // the score before the clock
        float f = TilesBoard.SCORE_FROM + 0.5f * (TilesBoard.CLOCK_FROM - TilesBoard.SCORE_FROM) + 0.05f;
        TilesBoard.Phase mid = TilesBoard.phase(f, false, false);
        assertTrue(mid.score > mid.clock);
        assertTrue(mid.scoreRise < mid.clockRise);
        // the phases follow one another, in seconds of the 0.9: the order and the moments
        assertTrue(TilesBoard.POP_END <= TilesBoard.SLIDE_FROM + 0.05f);
        assertTrue(TilesBoard.SLIDE_FROM < TilesBoard.SLIDE_TO && TilesBoard.SLIDE_TO <= TilesBoard.SCORE_FROM + 0.03f);
        assertTrue(TilesBoard.SCORE_FROM < TilesBoard.CLOCK_FROM && TilesBoard.SCORE_TO < TilesBoard.CLOCK_TO);
        assertTrue(TilesBoard.CLOCK_TO <= 1f);
        assertEquals(0.24, TilesBoard.SLIDE_FROM * TilesBoard.IN_MS / 1000.0, 0.02);
        assertEquals(0.84, TilesBoard.CLOCK_TO * TilesBoard.IN_MS / 1000.0, 0.02);
    }

    @Test
    public void theSlideAndTheScoreOnlyEverMoveOneWayAsItComesIn() {
        float s = 0f, a = 0f, c = 0f;
        for (float f = 0f; f <= 1.0001f; f += 0.01f) {
            TilesBoard.Phase p = TilesBoard.phase(f, false, false);
            assertTrue(p.slide >= s - 1e-5f && p.score >= a - 1e-5f && p.clock >= c - 1e-5f);
            s = p.slide;
            a = p.score;
            c = p.clock;
        }
    }

    @Test
    public void goingOutIsTheReverseTheGapClosesFirstThenTheBoardGoesOff() {
        // the same slide as coming in, run backwards
        TilesBoard.Phase out = TilesBoard.phase(0.5f, true, false), in = TilesBoard.phase(0.5f, false, false);
        assertEquals(in.slide, out.slide, 0f);
        // the clock and the score gone before the tiles have met, the clock first
        assertEquals(0f, TilesBoard.phase(0.44f, true, false).clock, 0f);
        assertEquals(0f, TilesBoard.phase(0.36f, true, false).score, 0f);
        assertEquals(1f, TilesBoard.phase(TilesBoard.SLIDE_TO, true, false).score, 0f);
        TilesBoard.Phase some = TilesBoard.phase(0.5f, true, false);
        assertTrue(some.clock < some.score);
        assertEquals(0f, TilesBoard.phase(TilesBoard.SLIDE_FROM, true, false).slide, 0f);
        // the order, f falling from 1 in steps: the gap shrinks to 0 before the board starts to go (the tiles shrinking)
        boolean gone = false;
        float was = 1f;
        for (float f = 1f; f >= 0f; f -= 0.0025f) {
            TilesBoard.Phase p = TilesBoard.phase(f, true, false);
            assertTrue(p.slide <= was + 1e-6f);
            was = p.slide;
            if (p.tiles < 1f - 1e-6f || p.alpha < 1f - 1e-6f || p.scale < 1f - 1e-6f) {
                gone = true;
                assertEquals("the gap is shut when the board begins to go (f=" + f + ")", 0f, p.slide, 0f);
                assertEquals(0f, p.score, 0f);
                assertEquals(0f, p.clock, 0f);
            }
            // never over their size as they shrink, no spring
            assertTrue(p.tiles <= 1f + 1e-6f);
        }
        assertTrue(gone);
        // while the gap is still open the tiles are their full size
        for (float f = TilesBoard.SLIDE_FROM + 0.001f; f <= 1f; f += 0.01f) assertEquals(1f, TilesBoard.phase(f, true, false).tiles, 0f);
        assertEquals(0f, TilesBoard.phase(0f, true, false).tiles, 0f);
        // time: the gap closes in the first three quarters of the 0.6 s, the board goes in the rest; the swish as it goes
        long met = Math.round((1f - TilesBoard.SLIDE_FROM) * TilesBoard.OUT_MS);
        assertTrue(met > 380 && met < 480);
        long at = TilesBoard.outSwishAt(false);
        assertTrue(at > 250 && at <= met && at + 100 >= met);
        assertTrue(TilesBoard.outSwishAt(true) < TilesBoard.duration(false, true));
    }

    @Test
    public void liteGoingOutKeepsTheOrderTheGapClosesThenTheBoardFades() {
        boolean fading = false;
        for (float f = 1f; f >= 0f; f -= 0.005f) {
            TilesBoard.Phase p = TilesBoard.phase(f, true, true);
            if (p.alpha < 1f - 1e-6f || p.scale < 1f - 1e-6f) {
                fading = true;
                assertEquals("the gap is shut when the fade begins (f=" + f + ")", 0f, p.slide, 0f);
                assertEquals(0f, p.score, 0f);
            }
            if (p.slide > 0f) assertEquals(1f, p.alpha, 0f);
        }
        assertTrue(fading);
        assertEquals(0f, TilesBoard.phase(0f, true, true).alpha, 0f);
        assertEquals(1f, TilesBoard.phase(1f, true, true).slide, 1e-5f);
        assertTrue(TilesBoard.duration(false, true) < TilesBoard.duration(false, false));
    }

    @Test
    public void liteIsAFadeAndAScaleOfTheWholeBoard() {
        TilesBoard.Phase none = TilesBoard.phase(0f, false, true), half = TilesBoard.phase(0.5f, false, true), all = TilesBoard.phase(1f, false, true);
        assertEquals(0f, none.alpha, 0f);
        assertTrue(half.alpha > 0f && half.alpha < 1f && half.scale > 0.9f && half.scale < 1f);
        assertEquals(1f, all.alpha, 1e-5f);
        assertEquals(1f, all.scale, 1e-5f);
        // nothing else moves: tiles, panel, score and clock are all there from the first frame
        assertEquals(1f, half.slide, 0f);
        assertEquals(1f, half.tiles, 0f);
        assertEquals(1f, half.score, 0f);
        assertEquals(1f, half.clock, 0f);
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

    private static int red(int c) { return (c >> 16) & 0xFF; }
    private static int green(int c) { return (c >> 8) & 0xFF; }
    private static int blue(int c) { return c & 0xFF; }
}
