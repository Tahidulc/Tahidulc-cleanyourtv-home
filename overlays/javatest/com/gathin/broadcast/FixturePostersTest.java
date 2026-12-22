package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The fixture poster's rules (FixturePoster, FixturePosters, Stadiums) without drawing: who is on it, the kits, the
 * crests' white, the ground's picture, the timeline, the middle at each moment, the fall back to the classic card, the
 * layout at 1080p and 720p.
 */
public class FixturePostersTest {

    // ---- the players ----------------------------------------------------------------------------------------------------

    private static FixturePosters.Starter st(String name, String pos, boolean starter) {
        FixturePosters.Starter s = new FixturePosters.Starter(name, pos, "G".equals(pos));
        s.starter = starter;
        return s;
    }

    private static FixturePosters.Starter ro(String name, String pos, double goals, double known) {
        FixturePosters.Starter s = new FixturePosters.Starter(name, pos, "G".equals(pos));
        s.goals = goals;
        s.known = known;
        return s;
    }

    /** Made-up names by shirt (each surname its own: the line-ups match players by their names). */
    private static final String[] SURNAMES = {"", "", "Tom Ashby", "Ben Corder", "Luke Pell", "Sam Ryland", "Joe Marsh",
            "Kit Vance", "Ollie Brandt", "Max Hollis", "Ned Quarry", "Ray Tolland"};

    /** Eleven starters (a keeper first) and two on the bench. */
    private static List<FixturePosters.Starter> eleven() {
        List<FixturePosters.Starter> l = new ArrayList<>();
        l.add(st("Keeper One", "G", true));
        for (int i = 2; i <= 11; i++) l.add(st(SURNAMES[i], i < 6 ? "D" : i < 9 ? "M" : "F", true));
        l.add(st("Bench Keeper", "G", false));
        l.add(st("Bench Star", "F", false));
        return l;
    }

    private static List<String> names(List<FixturePosters.Starter> l) {
        List<String> out = new ArrayList<>();
        for (FixturePosters.Starter s : l) out.add(s.name);
        return out;
    }

    @Test public void confirmedLineupsGiveTheTopScorerThenTheCaptainNeverTheKeeper() {
        List<FixturePosters.Starter> roster = Arrays.asList(ro("Keeper One", "G", 9, 100), ro("Max Hollis", "F", 14, 50),
                ro("Luke Pell", "D", 1, 10), ro("Bench Star", "F", 20, 99), ro("Kit Vance", "M", 3, 80));
        List<FixturePosters.Starter> got = FixturePosters.choose(eleven(), Collections.singletonList("Luke Pell"), roster, 2);
        // the bench's top scorer and the keeper (even with "goals") are never picked
        assertEquals(Arrays.asList("Max Hollis", "Luke Pell"), names(got));
    }

    @Test public void confirmedWithoutACaptainTakesTheBestKnownStarter() {
        List<FixturePosters.Starter> roster = Arrays.asList(ro("Max Hollis", "F", 14, 50), ro("Kit Vance", "M", 0, 80));
        assertEquals(Arrays.asList("Max Hollis", "Kit Vance"), names(FixturePosters.choose(eleven(), null, roster, 2)));
    }

    @Test public void beforeTheLineupsTheClubsTopScorersNeverTheKeeper() {
        List<FixturePosters.Starter> roster = Arrays.asList(ro("Keeper", "G", 30, 99), ro("Striker", "F", 12, 40),
                ro("Winger", "F", 7, 90), ro("Back", "D", 0, 95));
        List<FixturePosters.Starter> half = new ArrayList<>(eleven().subList(0, 6));
        assertFalse(FixturePosters.confirmed(half));
        assertEquals(Arrays.asList("Striker", "Winger"), names(FixturePosters.choose(half, null, roster, 2)));
        assertEquals(Arrays.asList("Striker", "Winger"), names(FixturePosters.choose(new ArrayList<>(), null, roster, 2)));
    }

    @Test public void theKeeperIsKnownByHisPositionOrHisPlace() {
        assertTrue(FixturePosters.keeper("G", ""));
        assertTrue(FixturePosters.keeper("GK", ""));
        assertTrue(FixturePosters.keeper("", "1"));
        assertFalse(FixturePosters.keeper("F", "9"));
    }

    @Test public void lineupRowsReadAsTheAppsHaveThem() {
        // ESPN's rows: number, name, position, starter, place, ... id at 11
        String[] keeper = {"1", "Keeper One", "G", "1", "1", "", "", "", "", "", "", "111"};
        String[] striker = {"9", "Striker Nine", "F", "1", "9", "", "", "", "", "", "", "999"};
        List<FixturePosters.Starter> l = FixturePosters.lineup(Arrays.asList(keeper, striker), 1, 2, 3, 4, 11);
        assertEquals(2, l.size());
        assertTrue(l.get(0).keeper);
        assertFalse(l.get(1).keeper);
        assertEquals("999", l.get(1).id);
    }

    // ---- the kits ---------------------------------------------------------------------------------------------------------

    @Test public void unknownKitsAreTheHomeKits() {
        Object[] k = FixturePosters.kits(null, 0xFFC8102E, 0xFFFFFFFF, 0xFF1B3F8F, 0xFFFFFFFF);
        assertArrayEquals(new String[]{"home", "home"}, (String[]) k[0]);
        assertEquals(0xFFC8102E, ((int[]) k[1])[0]);
        assertEquals(0xFF1B3F8F, ((int[]) k[1])[2]);
    }

    @Test public void theNamedAwayKitIsWorn() {
        Worn.Kit[] named = {null, new Worn.Kit("away", 0xFF101010, 0xFFF0F0F0)};
        Object[] k = FixturePosters.kits(named, 0xFFC8102E, 0xFFFFFFFF, 0xFF1B3F8F, 0xFFFFFFFF);
        assertEquals("away", ((String[]) k[0])[1]);
        assertEquals(0xFF101010, ((int[]) k[1])[2]);
    }

    @Test public void aClashPutsTheAwaySideInItsChangeKit() {
        // red against red: the away side's change colour (white), its kit the away one
        Object[] k = FixturePosters.kits(null, 0xFFC8102E, 0xFFFFFFFF, 0xFFD01030, 0xFFF4F4F4);
        assertEquals("away", ((String[]) k[0])[1]);
        assertEquals(0xFFF4F4F4, ((int[]) k[1])[2]);
    }

    @Test public void photosInTheWornKitComeFirst() {
        List<String[]> found = Arrays.asList(new String[]{"a", "home"}, new String[]{"b", "away"}, new String[]{"c", "home"});
        List<String[]> got = FixturePosters.preferKit(found, "away");
        assertEquals("b", got.get(0)[0]);
        assertEquals("a", got.get(1)[0]);
        // none in it: the usual (home) photos as they were
        assertEquals("a", FixturePosters.preferKit(found, "third").get(0)[0]);
    }

    @Test public void photosAtTheirSourcesLargestSize() {
        assertEquals("https://resources.premierleague.com/premierleague25/photos/players/500x500/p1.png",
                FixturePosters.bigger("https://resources.premierleague.com/premierleague25/photos/players/110x140/p1.png"));
        assertEquals("https://x.example/cut.png", FixturePosters.bigger("https://x.example/cut.png"));
    }

    // ---- the crests' white -------------------------------------------------------------------------------------------------

    @Test public void aOneColourMarkIsSolidWhite() {
        // a dark red bird on nothing: under 5% light, every solid pixel solid white
        int[] px = new int[100];
        for (int i = 0; i < 60; i++) px[i] = 0xFFC8102E;
        for (int i = 60; i < 62; i++) px[i] = 0xFFFFFFFF;
        assertTrue(FixturePoster.lightShare(px) < FixturePoster.MARK);
        int[] w = FixturePoster.whiten(px);
        assertEquals(0xFFFFFFFF, w[0]);
        assertEquals(0x00FFFFFF, w[80]);
    }

    @Test public void aCrestWithItsOwnLightLinesKeepsThemOverASeeThroughFill() {
        int[] px = new int[100];
        for (int i = 0; i < 70; i++) px[i] = 0xFFC8102E;
        for (int i = 70; i < 90; i++) px[i] = 0xFFFFFFFF;
        assertTrue(FixturePoster.lightShare(px) >= FixturePoster.MARK);
        int[] w = FixturePoster.whiten(px);
        assertEquals(0xFFFFFFFF, w[75]);
        int fill = w[0] >>> 24;
        assertTrue("the fill see-through: " + fill, fill > 0 && fill < 128);
        for (int c : w) assertEquals(0xFFFFFF, c & 0xFFFFFF);
    }

    // ---- the ground's picture ------------------------------------------------------------------------------------------------

    /** The network faked: bodies by address, every ask noted with its User-Agent. */
    private static final class FakeHttp implements Stadiums.Http {
        final Map<String, String> bodies = new ConcurrentHashMap<>();
        final List<String[]> asked = new ArrayList<>();
        boolean down;

        @Override public String text(String url, String ua) {
            asked.add(new String[]{url, ua});
            return down ? null : bodies.getOrDefault(url, "{\"type\":\"https://mediawiki.org/wiki/HyperSwitch/errors/not_found\"}");
        }
    }

    @Test public void theGroundFromWikipediasPageSummaryWithItsOwnUserAgent() {
        FakeHttp http = new FakeHttp();
        http.bodies.put(Stadiums.summaryUrl("Anfield"), "{\"type\":\"standard\",\"originalimage\":{\"source\":\"https://upload.wikimedia.org/a/Anfield.jpg\"},"
                + "\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/a/320px-Anfield.jpg\"}}");
        assertEquals("https://upload.wikimedia.org/a/Anfield.jpg", Stadiums.find(http, "Anfield", "Liverpool", "364"));
        assertEquals("https://en.wikipedia.org/api/rest_v1/page/summary/Anfield", http.asked.get(0)[0]);
        assertEquals("HomefieldTV/1.0 (TV app; stadium pictures)", http.asked.get(0)[1]);
    }

    @Test public void theThumbnailWhenThereIsNoOriginalAndNeverADrawing() {
        assertEquals("https://upload.wikimedia.org/t.jpg", Stadiums.pick("{\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/t.jpg\"}}"));
        assertEquals("", Stadiums.pick("{\"originalimage\":{\"source\":\"https://upload.wikimedia.org/map.svg\"}}"));
        assertEquals("", Stadiums.pick("{\"type\":\"disambiguation\",\"originalimage\":{\"source\":\"https://upload.wikimedia.org/x.jpg\"}}"));
    }

    @Test public void theSecondTitleThenTheSportsDbForTheHomeClubsGround() {
        FakeHttp http = new FakeHttp();
        http.bodies.put(Stadiums.sportsDbUrl("Northbridge"), "{\"teams\":[{\"strSport\":\"Soccer\",\"strTeam\":\"Northbridge\",\"idESPN\":\"77\","
                + "\"strGender\":\"Male\",\"strStadium\":\"Kingsway\",\"strStadiumThumb\":\"http://r2.thesportsdb.com/images/media/team/stadium/k.jpg\"}]}");
        String got = Stadiums.find(http, "Kingsway", "Northbridge", "77");
        assertEquals("https://r2.thesportsdb.com/images/media/team/stadium/k.jpg", got);
        assertEquals(Stadiums.summaryUrl("Kingsway"), http.asked.get(0)[0]);
        assertEquals(Stadiums.summaryUrl("Kingsway Stadium"), http.asked.get(1)[0]);
        assertEquals(LineupSources.GENERIC, http.asked.get(2)[1]);
    }

    @Test public void anotherGroundOnTheSportsDbIsNotTaken() {
        FakeHttp http = new FakeHttp();
        http.bodies.put(Stadiums.sportsDbUrl("Northbridge"), "{\"teams\":[{\"strSport\":\"Soccer\",\"strTeam\":\"Northbridge\",\"idESPN\":\"77\","
                + "\"strStadium\":\"Elsewhere Park\",\"strStadiumThumb\":\"https://r2.thesportsdb.com/s.jpg\"}]}");
        assertEquals("", Stadiums.find(http, "Kingsway", "Northbridge", "77"));
    }

    @Test public void noNetworkIsNotAMiss() {
        FakeHttp http = new FakeHttp();
        http.down = true;
        assertNull(Stadiums.find(http, "Anfield", "Liverpool", "364"));
    }

    // ---- the timeline ------------------------------------------------------------------------------------------------------

    @Test public void threeAndAHalfSecondsThenTheStatsStraightAfter() {
        assertEquals(3_500L, FixturePoster.DURATION_MS);
        assertEquals(12_000L + 3_500L, FixturePoster.statsAt(12_000L));
        assertEquals(2_900L, FixturePoster.OUT_MS);
        // one rush the poster's length, from its start
        assertEquals(0L, FixturePoster.SOUND_AT_MS);
    }

    @Test public void thePosterAsksForItsRushAndTheCardForItsSwish() {
        assertEquals("poster-rush", FixturePoster.SOUND);
        assertEquals("poster-rush", FixturePosters.revealSound(true));
        assertEquals(Sfx.SWISH, FixturePosters.revealSound(false));
        assertFalse("poster-rush".equals(FixturePosters.revealSound(false)));
    }

    @Test public void everythingIsThereByOneAndAHalfSeconds() {
        float t = 1.5f;
        assertEquals(1f, FixturePoster.backdrop(t), 1e-3);
        assertEquals(1f, FixturePoster.columnDown(t), 1e-3);
        for (int i = 0; i < 4; i++) {
            assertEquals("strip " + i, 0f, FixturePoster.stripOffset(i, t), 1e-3);
            assertEquals(1f, FixturePoster.stripAlpha(i, t), 1e-3);
        }
        assertEquals(1f, FixturePoster.crestPop(true, t), 1e-3);
        assertEquals(1f, FixturePoster.crestPop(false, t), 1e-3);
        assertEquals(1f, FixturePoster.middlePop(t), 1e-3);
        assertEquals(1f, FixturePoster.logoIn(t), 1e-3);
        assertEquals(1f, FixturePoster.wordsIn(t), 1e-3);
    }

    @Test public void theOwnersTimings() {
        // the column 0.1 to 0.6, the strips 0.25 (inner) to 0.8 (outer)
        assertEquals(0f, FixturePoster.columnDown(0.1f), 1e-3);
        assertEquals(1f, FixturePoster.columnDown(0.6f), 1e-3);
        assertEquals(0f, FixturePoster.stripAlpha(1, 0.24f), 1e-3);
        assertTrue(FixturePoster.stripAlpha(1, 0.3f) > 0f);
        assertEquals(0f, FixturePoster.stripOffset(0, 0.8f), 1e-3);
        // the crests over half a second each from 0.6 and 0.7, the middle from 0.8 over 0.45, the logo from 0.95 over 0.45
        assertEquals(0f, FixturePoster.crestPop(true, 0.6f), 1e-3);
        assertEquals(1f, FixturePoster.crestPop(true, 1.1f), 1e-3);
        assertEquals(0f, FixturePoster.crestPop(false, 0.7f), 1e-3);
        assertEquals(1f, FixturePoster.crestPop(false, 1.2f), 1e-3);
        assertEquals(0f, FixturePoster.middlePop(0.8f), 1e-3);
        assertEquals(1f, FixturePoster.middlePop(1.25f), 1e-3);
        assertEquals(0f, FixturePoster.logoIn(0.95f), 1e-3);
        assertEquals(1f, FixturePoster.logoIn(1.4f), 1e-3);
        assertEquals(0f, FixturePoster.wordsIn(1.05f), 1e-3);
        // a gentle overshoot: over 1 on the way, but not by much
        float most = 0f;
        for (float t = 0.6f; t <= 1.1f; t += 0.01f) most = Math.max(most, FixturePoster.crestPop(true, t));
        assertTrue("overshoots: " + most, most > 1.02f && most < 1.12f);
    }

    @Test public void goneByThreeAndAHalfSeconds() {
        assertEquals(1f, FixturePoster.outK(2.9f + 0.6f), 1e-3);
        assertEquals(0f, FixturePoster.outK(2.89f), 1e-3);
        assertEquals(0f, FixturePoster.columnDown(3.45f), 1e-3);
        assertEquals(0f, FixturePoster.backdrop(3.5f), 1e-3);
        for (int i = 0; i < 4; i++) assertTrue(Math.abs(FixturePoster.stripOffset(i, 3.45f)) >= 1f - 1e-3);
    }

    @Test public void softerSlowerArrows() {
        assertEquals(70f, FixturePoster.DRIFT, 0f);
        assertEquals(Math.round(70 * 0.55f), FixturePoster.ARROW_LIGHT, 1);
        assertEquals(Math.round(56 * 0.6f), FixturePoster.ARROW_DARK, 1);
    }

    // ---- the middle at each moment --------------------------------------------------------------------------------------------

    @Test public void beforeKickOffVs() {
        assertArrayEquals(new String[]{null, null}, FixturePoster.middle(FixturePosters.PRE, 0, 0));
    }

    @Test public void halfTimeAndFullTimeWithTheScoreAsThePictureShowsItHomeFirst() {
        assertArrayEquals(new String[]{"HALF TIME", "1 – 0"}, FixturePoster.middle(FixturePosters.HT, 1, 0));
        assertArrayEquals(new String[]{"FULL TIME", "2 – 3"}, FixturePoster.middle(FixturePosters.FT, 2, 3));
    }

    @Test public void theScoreIsThePicturesNotTheLiveData() {
        // the live data has a goal the picture has not shown: the poster says the board's (AsSeen) score
        AsSeen.Picture seen = new AsSeen.Picture();
        seen.home = 1;
        seen.away = 0;
        int liveHome = 2;
        assertTrue(liveHome != seen.home);
        assertEquals("1 – 0", FixturePoster.middle(FixturePosters.HT, seen.home, seen.away)[1]);
        // not known: the label alone, never a guessed score
        assertArrayEquals(new String[]{"FULL TIME", null}, FixturePoster.middle(FixturePosters.FT, -1, -1));
    }

    // ---- the moments and the fall back ----------------------------------------------------------------------------------------

    @Test public void theSettingDefaultsToThePoster() {
        assertEquals(FixturePosters.POSTER, FixturePosters.of(null));
        assertEquals(FixturePosters.POSTER, FixturePosters.of("nonsense"));
        assertEquals(FixturePosters.CLASSIC, FixturePosters.of("classic"));
        assertEquals("diagonal_six_slice", FixturePosters.of("diagonal_six_slice"));
        assertEquals(PosterLooks.AUTO, FixturePosters.of("auto"));
        assertEquals("Fixture poster", FixturePosters.words(FixturePosters.POSTER));
        assertEquals("Classic card", FixturePosters.words(FixturePosters.CLASSIC));
        assertEquals("Studio sofa", FixturePosters.words("editorial_chesterfield"));
        assertEquals("Auto", FixturePosters.words("auto"));
        assertEquals("board.card_reveal", FixturePosters.SYNC);
        // the fixture poster, the eleven looks in the family's order, Auto, the classic card
        assertEquals(14, FixturePosters.MODES.length);
        assertEquals(FixturePosters.POSTER, FixturePosters.MODES[0]);
        assertEquals("editorial_chesterfield", FixturePosters.MODES[1]);
        assertEquals("diagonal_six_slice", FixturePosters.MODES[6]);
        assertEquals("arena_spotlight_duel", FixturePosters.MODES[11]);
        assertEquals(PosterLooks.AUTO, FixturePosters.MODES[12]);
        assertEquals(FixturePosters.CLASSIC, FixturePosters.MODES[13]);
    }

    @Test public void leftAndRightCycleEveryStyle() {
        // no longer a two-way toggle: every style in turn, round from the last to the first, either way
        assertEquals("editorial_chesterfield", FixturePosters.step(FixturePosters.POSTER, 1));
        assertEquals(FixturePosters.CLASSIC, FixturePosters.step(FixturePosters.POSTER, -1));
        assertEquals(FixturePosters.POSTER, FixturePosters.step(FixturePosters.CLASSIC, 1));
        assertEquals(PosterLooks.AUTO, FixturePosters.step(FixturePosters.CLASSIC, -1));
        assertEquals("split_panel_chiaroscuro", FixturePosters.step(null, 2));
        String v = FixturePosters.POSTER;
        for (int i = 0; i < FixturePosters.MODES.length; i++) v = FixturePosters.step(v, 1);
        assertEquals(FixturePosters.POSTER, v);
    }

    @Test public void theClassicCardAtOnceWhenNotReadyOrNotChosen() {
        assertTrue(FixturePosters.usePoster(FixturePosters.POSTER, FixturePosters.HT, true));
        assertFalse(FixturePosters.usePoster(FixturePosters.POSTER, FixturePosters.HT, false));
        assertFalse(FixturePosters.usePoster(FixturePosters.CLASSIC, FixturePosters.HT, true));
        assertFalse(FixturePosters.usePoster(FixturePosters.POSTER, "goal", true));
        // a matchday look is a poster too (its own, else the fixture poster's)
        assertTrue(FixturePosters.usePoster("monochrome_faceoff", FixturePosters.FT, true));
        assertTrue(FixturePosters.poster("auto"));
        assertFalse(FixturePosters.poster(FixturePosters.CLASSIC));
    }

    @Test public void builtAheadOfTheMatchCardsMomentAndMadeAroundEachMoment() {
        // the match card can come from 20 minutes before kick-off: the poster is fetched and made from 30
        assertTrue(FixturePosters.BUILD_MS > MatchCard.PRE_WINDOW_MS);
        // the poster's moments are the match card's
        assertEquals(MatchCard.PRE, FixturePosters.PRE);
        assertEquals(MatchCard.HT, FixturePosters.HT);
        assertEquals(MatchCard.FT, FixturePosters.FT);
        assertFalse(FixturePosters.buildDue(true, 35 * 60_000L));
        assertTrue(FixturePosters.buildDue(true, 29 * 60_000L));
        assertEquals(FixturePosters.PRE, FixturePosters.renderWindow(true, MatchCard.PRE_WINDOW_MS, false, false, 0, -1));
        assertTrue(FixturePosters.buildDue(false, -60 * 60_000L));
        assertEquals(FixturePosters.PRE, FixturePosters.renderWindow(true, 15 * 60_000L, false, false, 0, -1));
        assertNull(FixturePosters.renderWindow(false, 0, false, false, 1, 20));
        assertEquals(FixturePosters.HT, FixturePosters.renderWindow(false, 0, false, false, 1, 40));
        assertEquals(FixturePosters.HT, FixturePosters.renderWindow(false, 0, true, false, 1, 45));
        assertEquals(FixturePosters.FT, FixturePosters.renderWindow(false, 0, false, false, 2, 85));
        assertEquals(FixturePosters.FT, FixturePosters.renderWindow(false, 0, false, true, 2, 90));
    }

    // ---- the layout -------------------------------------------------------------------------------------------------------------

    @Test public void theLayoutAt1080p() {
        FixturePoster.Layout l = FixturePoster.layout(1920, 1080);
        assertEquals(300, l.cw);
        assertEquals(405, l.sw);
        assertArrayEquals(new int[]{0, 405, 1110, 1515}, l.xs);
        assertEquals(810, l.cx);
        assertEquals(940, l.stripH);
        assertEquals(980, l.colH);
        assertEquals(1920, l.xs[3] + l.sw);
    }

    @Test public void theLayoutAt720pScaled() {
        FixturePoster.Layout l = FixturePoster.layout(1280, 720);
        assertEquals(200, l.cw);
        assertEquals(270, l.sw);
        assertArrayEquals(new int[]{0, 270, 740, 1010}, l.xs);
        assertEquals(Math.round(940 * 720 / 1080f), l.stripH);
        assertEquals(1280, l.xs[3] + l.sw);
    }

    @Test public void placedByTheEyesTheSameLineAndGapForEveryPhotoSize() {
        FixturePoster.Layout l = FixturePoster.layout(1920, 1080);
        // the same face in a 500 and a 700 cut-out: its eyes in each one's own pixels
        float[][] photos = {{250, 170, 100}, {350, 238, 140}, {300, 260, 112}};
        for (float[] e : photos) {
            for (boolean home : new boolean[]{true, false}) {
                float[] c = FixturePoster.place(e, l.sw, l.stripH, home);
                // the eyes half a strip apart, their middle 26% down, on the strip's edge nearest the column
                assertEquals(l.sw * 0.5f, e[2] * c[0], 1e-3);
                assertEquals(l.stripH * 0.26f, c[2] + e[1] * c[0], 1e-3);
                assertEquals(home ? l.sw : 0f, c[1] + e[0] * c[0], 1e-3);
            }
        }
        // and at 720p, scaled
        FixturePoster.Layout s = FixturePoster.layout(1280, 720);
        float[] c = FixturePoster.place(photos[1], s.sw, s.stripH, true);
        assertEquals(s.sw * 0.5f, photos[1][2] * c[0], 1e-3);
        assertEquals(s.stripH * 0.26f, c[2] + photos[1][1] * c[0], 1e-3);
    }

    @Test public void onlyAPerfectPhotoPasses() {
        int sw = FixturePoster.layout(1920, 1080).sw;
        float[] one = {250, 170, 100, 0.55f, 1};
        assertTrue(FixturePoster.passes(true, 500, one, sw));
        // a photo on a background
        assertFalse(FixturePoster.passes(false, 500, one, sw));
        // under 400 across
        assertFalse(FixturePoster.passes(true, 399, one, sw));
        assertTrue(FixturePoster.passes(true, 400, one, sw));
        // no face, two faces, a face found with too little confidence, not looked at
        assertFalse(FixturePoster.passes(true, 500, new float[]{0, 0, 0, 0, 0}, sw));
        assertFalse(FixturePoster.passes(true, 500, new float[]{250, 170, 100, 0.55f, 2}, sw));
        assertFalse(FixturePoster.passes(true, 500, new float[]{250, 170, 100, 0.39f, 1}, sw));
        assertTrue(FixturePoster.passes(true, 500, new float[]{250, 170, 100, 0.4f, 1}, sw));
        assertFalse(FixturePoster.passes(true, 500, null, sw));
        // blown up more than 2.2 times: eyes too close together for the strip
        float apart = sw * 0.5f / 2.2f;
        assertTrue(FixturePoster.passes(true, 500, new float[]{250, 170, apart + 0.01f, 0.5f, 1}, sw));
        assertFalse(FixturePoster.passes(true, 500, new float[]{250, 170, apart - 1f, 0.5f, 1}, sw));
        assertEquals(2.2f, FixturePoster.scaleFor(apart, sw), 1e-4);
    }

    @Test public void aCutOutIsSeeThroughRoundHim() {
        int[] cut = new int[100];
        for (int i = 0; i < 100; i++) cut[i] = i < 40 ? 0x00000000 : 0xFF884422;
        assertTrue(FixturePoster.seeThrough(cut));
        int[] studio = new int[100];
        java.util.Arrays.fill(studio, 0xFFEEEEEE);
        assertFalse(FixturePoster.seeThrough(studio));
        assertFalse(FixturePoster.seeThrough(null));
    }

    @Test public void theSportsDbCutOutOnlyForAPlayerOfThatClub() {
        assertEquals("https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p=Jude_Bellingham",
                FixturePosters.sportsDbSearch("Jude  Bellingham"));
        assertEquals("https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p=Vin%C3%ADcius_J%C3%BAnior",
                FixturePosters.sportsDbSearch("Vinícius Júnior"));
        String json = "{\"player\":[{\"strPlayer\":\"Jude Bellingham\",\"strTeam\":\"Borussia Dortmund\",\"strSport\":\"Soccer\","
                + "\"strCutout\":\"https://x.example/old.png\"},{\"strPlayer\":\"Jude Bellingham\",\"strTeam\":\"Real Madrid\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x.example/cut.png\"}]}";
        assertEquals("https://x.example/cut.png", FixturePosters.sportsDbCutout(json, "Jude Bellingham", "Real Madrid"));
        // another club's namesake is never taken
        assertEquals("", FixturePosters.sportsDbCutout(json, "Jude Bellingham", "Arsenal"));
        assertEquals("", FixturePosters.sportsDbCutout("{\"player\":null}", "Jude Bellingham", "Real Madrid"));
        // never a team-mate the search also found ("Gabriel" finds three at Arsenal)
        String gabriels = "{\"player\":[{\"strPlayer\":\"Gabriel Jesus\",\"strTeam\":\"Arsenal\",\"strSport\":\"Soccer\","
                + "\"strCutout\":\"https://x.example/jesus.png\"},{\"strPlayer\":\"Gabriel Magalh\u00e3es\",\"strTeam\":\"Arsenal\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x.example/magalhaes.png\"}]}";
        assertEquals("https://x.example/magalhaes.png", FixturePosters.sportsDbCutout(gabriels, "Gabriel Magalhaes", "Arsenal"));
        assertEquals("", FixturePosters.sportsDbCutout(gabriels, "Gabriel Martinelli", "Arsenal"));
        assertEquals("", FixturePosters.sportsDbCutout(
                "{\"player\":[{\"strPlayer\":\"Jude Bellingham\",\"strTeam\":\"Real Madrid\",\"strSport\":\"Soccer\",\"strCutout\":null}]}",
                "Jude Bellingham", "Real Madrid"));
    }

    @Test public void theWordsAtTheFoot() {
        assertEquals("ANFIELD STADIUM", FixturePoster.venueWords("Anfield"));
        assertEquals("EMIRATES STADIUM", FixturePoster.venueWords("Emirates Stadium"));
        assertEquals("NORTHBRIDGE V SOUTHGATE", FixturePoster.fixtureWords("Northbridge", "Southgate"));
    }
}
