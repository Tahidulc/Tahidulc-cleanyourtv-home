package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.gathin.broadcast.MatchdayTakeover;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.GameClock;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Home style Cover's choices (Front), with made-up clubs, titles and channels: what is featured and in what order, each
 * thing's buttons, the strip's four tiles and their stand-ins, which of the family's games takes the picture, the panel's
 * words, and what the clocks show at given moments (the same figures as the scoreboard's GameClock, second by second).
 */
public class FrontTest {
    private static final long MIN = 60_000L, NOW = 1_800_000_000_000L;

    private static Front.Feature feature(int kind, String key) {
        Front.Feature f = new Front.Feature();
        f.kind = kind;
        f.key = key;
        return f;
    }

    private static Front.Tile tile(int kind, String key) {
        Front.Tile t = new Front.Tile();
        t.kind = kind;
        t.key = key;
        return t;
    }

    private static Game game(String id, String home, String away, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.homeId = home;
        g.awayId = away;
        g.homeName = "Club " + home;
        g.awayName = "Club " + away;
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    // ---- what is featured -----------------------------------------------------------------------------------------------

    @Test public void theGameLeadsThenTheSpotlightThenWhatIsOnNowFiveAtMost() {
        List<Front.Feature> picks = new ArrayList<>(), on = new ArrayList<>();
        for (int i = 0; i < 3; i++) picks.add(feature(i == 1 ? Front.SERIES : Front.FILM, "title" + i));
        for (int i = 0; i < 4; i++) on.add(feature(Front.ON_NOW, "channel" + i));
        List<Front.Feature> got = Front.featured(feature(Front.GAME, "football:1"), picks, on);
        assertEquals(Front.MOST, got.size());
        assertEquals("football:1", got.get(0).key);
        assertEquals("title0", got.get(1).key);
        assertEquals("title2", got.get(3).key);
        assertEquals("channel0", got.get(4).key);
        // no game: the spotlight first; a thing listed twice is there once
        picks.add(picks.get(0));
        got = Front.featured(null, picks, on);
        assertEquals("title0", got.get(0).key);
        assertEquals(Arrays.asList("title0", "title1", "title2", "channel0", "channel1"), keys(got));
        assertEquals(0, Front.featured(null, null, null).size());
    }

    private static List<String> keys(List<Front.Feature> list) {
        List<String> out = new ArrayList<>();
        for (Front.Feature f : list) out.add(f.key);
        return out;
    }

    @Test public void theNextGameWithinADayLeadsAndOneOnNowBeforeIt() {
        boolean[] none = {false, false, false};
        long[] start = {NOW + 30 * 60 * MIN, NOW + 3 * 60 * MIN, NOW - 10 * MIN};
        assertEquals("the soonest still to start", 1, Front.nextGame(none, start, NOW));
        assertEquals("one on now first", 2, Front.nextGame(new boolean[]{false, false, true}, start, NOW));
        assertEquals("more than a day off: none", -1, Front.nextGame(new boolean[]{false}, new long[]{NOW + 25 * 60 * MIN}, NOW));
        assertEquals("exactly a day off still counts", 0, Front.nextGame(new boolean[]{false}, new long[]{NOW + Front.DAY_MS}, NOW));
        assertEquals(-1, Front.nextGame(null, start, NOW));
    }

    @Test public void eachKindHasItsLabelAndButtons() {
        assertEquals("TONIGHT'S FILM", Front.label(Front.FILM, false, ""));
        assertEquals("NEW SERIES", Front.label(Front.SERIES, false, ""));
        assertEquals("LIVE NOW", Front.label(Front.ON_NOW, false, ""));
        assertEquals("COMING UP  ·  HARBOUR LEAGUE", Front.label(Front.GAME, false, "Harbour League"));
        assertEquals("LIVE NOW  ·  HARBOUR LEAGUE", Front.label(Front.GAME, true, "Harbour League"));
        assertEquals("COMING UP", Front.label(Front.GAME, false, null));

        Front.Feature film = feature(Front.FILM, "f");
        assertArrayEquals(new int[]{Front.PLAY, Front.LIST, Front.DETAILS}, film.buttons());
        assertEquals("Play", film.words(Front.PLAY));
        film.resume = true;
        assertEquals("Resume", film.words(Front.PLAY));
        assertArrayEquals(new int[]{Front.WATCH, Front.GUIDE}, feature(Front.ON_NOW, "c").buttons());
        Front.Feature game = feature(Front.GAME, "g");
        assertArrayEquals(new int[]{Front.REMIND, Front.MATCH_PAGE}, game.buttons());
        assertEquals("Remind me", game.words(Front.REMIND));
        game.reminded = true;
        assertEquals("Reminder set", game.words(Front.REMIND));
        game.live = true;
        assertArrayEquals(new int[]{Front.WATCH, Front.MATCH_PAGE}, game.buttons());
        assertEquals("95%", Front.percent(9.5f));
        assertEquals("", Front.percent(0f));
    }

    // ---- the strip ------------------------------------------------------------------------------------------------------

    @Test public void theFourTilesKeepTheirPlaces() {
        Front.Tile[] got = Front.tiles(tile(Front.T_LIVE, "a"), tile(Front.T_CONTINUE, "b"), tile(Front.T_COMING, "c"),
                tile(Front.T_LIST, "d"), Arrays.asList(tile(Front.T_ON_NOW, "x")));
        assertEquals(4, got.length);
        assertEquals(Front.T_LIVE, got[0].kind);
        assertEquals(Front.T_CONTINUE, got[1].kind);
        assertEquals(Front.T_COMING, got[2].kind);
        assertEquals(Front.T_LIST, got[3].kind);
    }

    @Test public void aTileWithNothingToShowGivesItsPlaceToTheNextBestThing() {
        List<Front.Tile> standIns = Arrays.asList(tile(Front.T_ON_NOW, "x"), tile(Front.T_TITLE, "y"), tile(Front.T_TITLE, "z"));
        Front.Tile[] got = Front.tiles(tile(Front.T_LIVE, "a"), null, null, tile(Front.T_LIST, "d"), standIns);
        assertEquals(4, got.length);
        assertEquals("a", got[0].key);
        assertEquals("the first stand-in where Continue watching was", "x", got[1].key);
        assertEquals("the next where Coming up was", "y", got[2].key);
        assertEquals("d", got[3].key);
        // nothing at all but stand-ins: they fill the strip in order; too few: the tiles close up, none left empty
        got = Front.tiles(null, null, null, null, standIns);
        assertEquals(3, got.length);
        assertEquals("x", got[0].key);
        assertEquals("z", got[2].key);
        assertEquals(1, Front.tiles(null, null, null, tile(Front.T_LIST, "d"), null).length);
        // a stand-in already there (the same channel as Live now) is passed over
        got = Front.tiles(tile(Front.T_ON_NOW, "x"), null, null, null, standIns);
        assertEquals(3, got.length);
        assertEquals("y", got[1].key);
    }

    @Test public void theTilesWords() {
        assertEquals("38 min left", Front.left(38 * MIN));
        assertEquals("1 h 12 min left", Front.left(72 * MIN));
        assertEquals("2 h left", Front.left(120 * MIN));
        assertEquals("1 min left", Front.left(5_000L));
        assertEquals("The Long Tide", Front.andMore("The Long Tide", 1));
        assertEquals("The Long Tide and 3 more", Front.andMore("The Long Tide", 4));
        assertEquals("1 film or show", Front.listCount(1));
        assertEquals("12 films and shows", Front.listCount(12));
    }

    // ---- Matchday -------------------------------------------------------------------------------------------------------

    @Test public void aGameBeingPlayedTakesThePictureThenTheNextThenTheOneJustEnded() {
        List<String> clubs = Arrays.asList("11", "22", "33");
        Game soon = game("a", "11", "90", Game.PRE, NOW + 40 * MIN);
        Game playing = game("b", "91", "22", Game.LIVE, NOW - 30 * MIN);
        Game ended = game("c", "33", "92", Game.POST, NOW - 120 * MIN);
        Game other = game("d", "93", "94", Game.LIVE, NOW - 30 * MIN);
        Map<String, Long> endedAt = new HashMap<>();
        endedAt.put("c", NOW - 5 * MIN);
        assertSame("the one being played", playing, Front.takeover(Arrays.asList(other, soon, playing, ended), clubs, endedAt, NOW));
        assertSame("else the next to kick off", soon, Front.takeover(Arrays.asList(other, soon, ended), clubs, endedAt, NOW));
        assertSame("else the one that ended last", ended, Front.takeover(Arrays.asList(other, ended), clubs, endedAt, NOW));
        assertNull("a game of no club of the family's never does", Front.takeover(Arrays.asList(other), clubs, endedAt, NOW));
        assertNull("no clubs followed", Front.takeover(Arrays.asList(playing), new ArrayList<>(), endedAt, NOW));
    }

    @Test public void theTakeoverRunsFromAnHourBeforeToAQuarterOfAnHourAfter() {
        List<String> clubs = Arrays.asList("11");
        Game g = game("a", "11", "90", Game.PRE, NOW + 61 * MIN);
        assertNull("more than an hour before", Front.takeover(Arrays.asList(g), clubs, null, NOW));
        g.kickoff = NOW + 60 * MIN;
        assertSame(g, Front.takeover(Arrays.asList(g), clubs, null, NOW));
        g.state = Game.POST;
        Map<String, Long> endedAt = new HashMap<>();
        endedAt.put("a", NOW - 14 * MIN);
        assertSame("the final score still on show", g, Front.takeover(Arrays.asList(g), clubs, endedAt, NOW));
        endedAt.put("a", NOW - 15 * MIN);
        assertNull("a quarter of an hour after full time: The Cover again", Front.takeover(Arrays.asList(g), clubs, endedAt, NOW));
        // its end not seen: reckoned from kick-off
        g.kickoff = NOW - MatchdayTakeover.USUAL_MS - 5 * MIN;
        assertSame(g, Front.takeover(Arrays.asList(g), clubs, null, NOW));
    }

    @Test public void twoOfTheFamilysClubsPlayingTheOneTheyFollowFirstWins() {
        Game first = game("a", "90", "22", Game.LIVE, NOW - 10 * MIN), second = game("b", "11", "91", Game.LIVE, NOW - 50 * MIN);
        assertSame(second, Front.takeover(Arrays.asList(first, second), Arrays.asList("11", "22"), null, NOW));
        assertSame(first, Front.takeover(Arrays.asList(first, second), Arrays.asList("22", "11"), null, NOW));
    }

    @Test public void thePeriodInWords() {
        Game g = game("a", "11", "90", Game.PRE, NOW);
        assertEquals("", Front.period(g));
        g.state = Game.LIVE;
        g.period = 1;
        assertEquals("First half", Front.period(g));
        g.halftime = true;
        assertEquals("Half time", Front.period(g));
        g.halftime = false;
        g.period = 2;
        assertEquals("Second half", Front.period(g));
        g.period = 3;
        assertEquals("Extra time", Front.period(g));
        g.period = 5;
        assertEquals("Penalties", Front.period(g));
        g.state = Game.POST;
        assertEquals("Full time", Front.period(g));
    }

    @Test public void eachClubsLatestThreeScorers() {
        List<String[]> goals = new ArrayList<>();
        goals.add(new String[]{"1", "Vale", "12'", "home", "", ""});
        goals.add(new String[]{"2", "Okoro", "23'", "away", "", ""});
        goals.add(new String[]{"3", "Marsh", "45'+2'", "home", "", ""});
        goals.add(new String[]{"4", "Vale", "58", "home", "pen", ""});
        goals.add(new String[]{"5", "Dunne", "71'", "home", "og", ""});
        assertArrayEquals(new String[]{"Marsh 45'+2'", "Vale 58' (pen)", "Dunne 71' (og)"}, Front.scorers(goals, "home", Front.SCORERS));
        assertArrayEquals(new String[]{"Okoro 23'"}, Front.scorers(goals, "away", Front.SCORERS));
        assertEquals(0, Front.scorers(null, "home", Front.SCORERS).length);
    }

    @Test public void theScoresLineHasTheOtherGamesBeingPlayedInCompetitionsSwitchedOn() {
        Game panel = game("a", "11", "90", Game.LIVE, NOW), on = game("b", "1", "2", Game.LIVE, NOW), off = game("c", "3", "4", Game.LIVE, NOW);
        off.slug = "fifa.friendly";
        Game over = game("d", "5", "6", Game.POST, NOW), before = game("e", "7", "8", Game.PRE, NOW);
        List<Game> got = Front.others(Arrays.asList(panel, on, off, over, before), "a", s -> !"fifa.friendly".equals(s), Front.SCORES);
        assertEquals(1, got.size());
        assertSame(on, got.get(0));
        List<Game> many = new ArrayList<>();
        for (int i = 0; i < 9; i++) many.add(game("m" + i, "x" + i, "y" + i, Game.LIVE, NOW));
        assertEquals(Front.SCORES, Front.others(many, "a", null, Front.SCORES).size());
    }

    // ---- the clocks -----------------------------------------------------------------------------------------------------

    private static String clock(long seconds) {
        char[] buf = new char[8];
        return new String(buf, 0, Front.clock(buf, seconds));
    }

    @Test public void theClockIsMinutesAndSeconds() {
        assertEquals("00:00", clock(0));
        assertEquals("00:09", clock(9));
        assertEquals("67:23", clock(67 * 60 + 23));
        assertEquals("104:05", clock(104 * 60 + 5));
    }

    @Test public void theClockTicksSecondBySecondAsTheScoreboardsDoes() {
        Game g = game("tick", "11", "90", Game.LIVE, NOW - 70 * MIN);
        g.period = 2;
        g.clock = 66 * 60;
        g.displayClock = "67'";
        g.detail = "67'";
        String[] first = GameClock.show(g, NOW);
        assertEquals("66:00", first[0]);
        for (int s : new int[]{0, 1, 23, 59, 75}) {
            long at = NOW + s * 1000L + 400;
            assertEquals(GameClock.show(g, at)[0], clock(GameClock.seconds(g, at)));
        }
        assertEquals("66:23", clock(GameClock.seconds(g, NOW + 23_000L)));
        // half time: no clock runs
        g.halftime = true;
        assertEquals(-1, GameClock.seconds(g, NOW));
    }

    @Test public void theCountToKickOffTicksInsideItsLastHour() {
        char[] buf = new char[8];
        long kick = NOW + 43 * MIN + 7_000L;
        assertEquals("43:07", new String(buf, 0, Front.countdown(buf, kick, NOW)));
        assertEquals("43:06", new String(buf, 0, Front.countdown(buf, kick, NOW + 1000)));
        assertEquals("00:01", new String(buf, 0, Front.countdown(buf, kick, kick - 400)));
        assertEquals("60:00", new String(buf, 0, Front.countdown(buf, NOW + 60 * MIN, NOW)));
        assertEquals("kicked off: nothing", 0, Front.countdown(buf, kick, kick));
        assertEquals("more than an hour off: words", 0, Front.countdown(buf, NOW + 61 * MIN, NOW));
        assertEquals("3 h 12 min", Front.until(NOW + 192 * MIN, NOW));
        assertEquals("", Front.until(NOW + 30 * MIN, NOW));
        assertEquals(43, MatchdayTakeover.minutesTo(NOW + 43 * MIN, NOW));
    }
}
