package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.OnAir;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A game in a competition the app does not read all day (League One, the Women's Super League), found for the channel
 * showing it and for Choose a game from the scores' list of every game of the day (Espn.world, OnAir.world,
 * OverMatches.recogniseAmong): "Broaden the search so it always comes up through both ways. Either automatically or if
 * I select it." The clubs are made up; the list is in the shape ESPN gives it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WorldGamesTest {
    private static final long MIN = 60_000L;
    private long now, ko;
    private int reads;
    private boolean answers;

    private static String event(String id, String league, String home, String away, long kickoff, String state) {
        return "{\"id\":\"" + id + "\",\"uid\":\"s:600~l:" + league + "~e:" + id + "\",\"date\":\"" + Instant.ofEpochMilli(kickoff) + "\","
                + "\"competitions\":[{\"date\":\"" + Instant.ofEpochMilli(kickoff) + "\",\"status\":{\"clock\":1200,\"displayClock\":\"20'\",\"period\":1,"
                + "\"type\":{\"state\":\"" + state + "\",\"completed\":false,\"detail\":\"20'\",\"shortDetail\":\"20'\",\"name\":\"STATUS_FIRST_HALF\"}},"
                + "\"competitors\":[{\"homeAway\":\"home\",\"score\":\"1\",\"team\":{\"id\":\"9001\",\"abbreviation\":\"HOM\",\"shortDisplayName\":\""
                + home + "\",\"displayName\":\"" + home + "\"}},{\"homeAway\":\"away\",\"score\":\"0\",\"team\":{\"id\":\"9002\","
                + "\"abbreviation\":\"AWY\",\"shortDisplayName\":\"" + away + "\",\"displayName\":\"" + away + "\"}}]}]}";
    }

    private String world() {
        return "{\"events\":[" + event("7001", "3915", "Harbour Town", "Millfield Rovers", ko, "in") + ","
                + event("7002", "8097", "Kestrel Women", "Oakham Women", ko, "in") + ","
                + event("7003", "99999999", "Nowhere", "Nobody", ko, "in") + "]}";
    }

    @Before public void fresh() {
        now = System.currentTimeMillis();
        ko = now - 20 * MIN;
        reads = 0;
        answers = true;
        Espn.forgetWorld();
        Espn.worldGetter = url -> {
            reads++;
            if (!answers) throw new java.io.IOException("no answer");
            return world();
        };
    }

    @After public void after() {
        Espn.worldGetter = com.gathin.tvhomephone.Net::get;
        Espn.forgetWorld();
    }

    @Test public void theWholeListIsItsGamesEachWithItsCompetition() throws Exception {
        List<Game> got = Espn.worldBoard(new JSONObject(world()), ZoneId.of("UTC"));
        assertEquals("the game in a competition not known is left out", 2, got.size());
        assertEquals("7001", got.get(0).id);
        assertEquals("eng.3", got.get(0).slug);
        assertEquals("English League One", got.get(0).leagueName);
        assertEquals("LEAGUE ONE", got.get(0).league);
        assertEquals(Game.LIVE, got.get(0).state);
        assertEquals("eng.w.1", got.get(1).slug);
        assertEquals("WSL", got.get(1).league);
        assertNotNull(got.get(0).leagueLogo);
    }

    /**
     * The list as ESPN really gave it, when a copy is at hand (preview.out/data/all-*.json; never in the repository):
     * nearly every game read, each with its clubs and its competition; what was read written beside it to look at.
     */
    @Test public void theRealListWhenACopyIsAtHand() throws Exception {
        String out = System.getProperty("preview.out");
        java.io.File dir = out == null ? null : new java.io.File(out, "data");
        java.io.File[] files = dir == null ? null : dir.listFiles((d, n) -> n.startsWith("all-") && n.endsWith(".json"));
        org.junit.Assume.assumeTrue(files != null && files.length > 0);
        StringBuilder report = new StringBuilder();
        for (java.io.File f : files) {
            JSONObject root = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
            int events = root.getJSONArray("events").length();
            List<Game> got = Espn.worldBoard(root, ZoneId.of("UTC"));
            assertTrue(f.getName() + ": " + got.size() + " of " + events, got.size() >= events * 0.95);
            java.util.Map<String, Integer> by = new java.util.TreeMap<>();
            for (Game g : got) {
                assertFalse(g.id.isEmpty());
                assertFalse(g.homeName.isEmpty());
                assertFalse(g.awayName.isEmpty());
                assertTrue(g.kickoff > 0);
                assertNotNull(g.slug);
                assertFalse(g.league.isEmpty());
                assertTrue(g.league, g.league.length() <= 16);
                by.merge(g.league + " | " + g.leagueName + " | " + g.slug, 1, Integer::sum);
            }
            report.append(f.getName()).append(": ").append(got.size()).append(" of ").append(events).append(" games\n");
            for (Map.Entry<String, Integer> e : by.entrySet()) report.append("   ").append(e.getValue()).append("  ").append(e.getKey()).append('\n');
            Game first = got.get(0);
            report.append("   first: ").append(first.homeName).append(" v ").append(first.awayName).append(" ").append(first.homeScore).append('-')
                    .append(first.awayScore).append(" state ").append(first.state).append(" ").append(Instant.ofEpochMilli(first.kickoff)).append('\n');
        }
        java.nio.file.Files.write(new java.io.File(out, "world-read.txt").toPath(), report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test public void theWholeListIsReadOnceAndKept() {
        LocalDate day = LocalDate.of(2026, 12, 19);
        assertEquals(2, Espn.world(day, 10 * MIN).size());
        assertEquals(2, Espn.world(day, 10 * MIN).size());
        assertEquals(1, reads);
        answers = false;
        assertEquals("what was read before when ESPN does not answer", 2, Espn.world(day, 0).size());
        int was = reads;
        Espn.world(day, 10 * MIN);
        assertEquals("not asked again at once after a read that failed", was, reads);
    }

    @Test public void onlyACompetitionNotReadAllDayIsFollowed() {
        Espn.follow("eng.1");
        Espn.follow("no.such.competition");
        Espn.follow(null);
        assertTrue(Espn.followed().isEmpty());
        Espn.follow("eng.3");
        assertEquals(Arrays.asList("eng.3"), Espn.followed());
        assertTrue(Espn.listed("eng.1"));
        assertFalse(Espn.listed("eng.3"));
        assertEquals("LEAGUE ONE", Espn.tag("eng.3"));
        assertEquals("English League One", Espn.name("eng.3"));
        assertEquals("PL", Espn.tag("eng.1"));
    }

    @Test public void theRestOfTheDaysGamesLeaveOutTheOnesKnown() {
        Game known = new Game();
        known.id = "7002";
        List<String> ids = new ArrayList<>();
        for (Game g : OnAir.world(Arrays.asList(known), 10 * MIN)) if (!ids.contains(g.id)) ids.add(g.id);
        assertEquals(Arrays.asList("7001"), ids);
    }

    @Test public void onNowIsNotOverAndLiveOrAroundItsKickOff() {
        Game live = game("1", Game.LIVE, now - 200 * MIN), soon = game("2", Game.PRE, now + 10 * MIN), later = game("3", Game.PRE, now + 120 * MIN),
                over = game("4", Game.POST, now - 30 * MIN), stale = game("5", Game.PRE, now - 60 * MIN), old = game("6", Game.PRE, now - 300 * MIN);
        List<String> ids = new ArrayList<>();
        for (Game g : OnAir.onNow(Arrays.asList(live, soon, later, over, stale, old), now, 15 * MIN)) ids.add(g.id);
        assertEquals(Arrays.asList("1", "2", "5"), ids);
    }

    private static Game game(String id, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.state = state;
        g.kickoff = kickoff;
        g.homeName = g.homeFull = "Home " + id;
        g.awayName = g.awayFull = "Away " + id;
        return g;
    }

    @Test public void aGameOfTheWholeListIsRecognisedByTheGuideAndByTheChannelsName() {
        List<Game> on = OnAir.onNow(OnAir.world(new ArrayList<Game>(), 10 * MIN), now, 15 * MIN);
        Map<String, List<String>> none = Collections.emptyMap();
        List<OverMatches.Programme> guide = Collections.singletonList(
                new OverMatches.Programme("Live EFL: Harbour Town v Millfield", "", ko - 30 * MIN, ko + 130 * MIN));
        Game g = OverMatches.recogniseAmong("UK: Kestrel Sports+ 4 FHD", guide, on, none, none);
        assertNotNull(g);
        assertEquals("7001", g.id);
        assertEquals("eng.3", g.slug);
        Game named = OverMatches.recogniseAmong("WSL 02: Kestrel Women v Oakham Women", new ArrayList<OverMatches.Programme>(), on, none, none);
        assertNotNull(named);
        assertEquals("7002", named.id);
        assertNull(OverMatches.recogniseAmong("UK: Kestrel Sports+ 4 FHD", new ArrayList<OverMatches.Programme>(), on, none, none));
    }

    @Test public void aCompetitionNamedLiveWithOneOfItsGamesOn() {
        Game one = game("1", Game.LIVE, ko), other = game("2", Game.LIVE, ko), two = game("3", Game.LIVE, ko);
        one.slug = "eng.3";
        other.slug = "eng.2";
        two.slug = "eng.3";
        long start = ko - 30 * MIN, stop = ko + 130 * MIN;
        assertEquals(one, OnAir.liveCompetitionGame("Live: EFL League One", start, stop, Arrays.asList(other, one)));
        assertNull("two of its games on: not guessed", OnAir.liveCompetitionGame("Live: EFL League One", start, stop, Arrays.asList(other, one, two)));
        assertNull("a review is not a game on now", OnAir.liveCompetitionGame("EFL League One Highlights", start, stop, Arrays.asList(other, one)));
        assertNull("its kick-off outside the programme", OnAir.liveCompetitionGame("Live: EFL League One", ko + 300 * MIN, ko + 400 * MIN, Arrays.asList(one)));
        Map<String, List<String>> none = Collections.emptyMap();
        List<OverMatches.Programme> guide = Collections.singletonList(new OverMatches.Programme("Live: EFL League One", "", start, stop));
        assertEquals(one, OverMatches.recogniseAmong("Kestrel Sport 2 HD", guide, Arrays.asList(other, one), none, none));
    }

    @Test public void chooseAGameListsTheCompetitionsReadAllDayFirstThenTheRestByName() {
        Game pl = game("1", Game.LIVE, ko), wsl = game("2", Game.LIVE, ko), l1 = game("3", Game.LIVE, ko), cup = game("4", Game.PRE, ko + 60 * MIN);
        pl.slug = "eng.1"; pl.leagueName = "Premier League";
        wsl.slug = "eng.w.1"; wsl.leagueName = "English Women's Super League";
        l1.slug = "eng.3"; l1.leagueName = "English League One";
        cup.slug = "eng.fa"; cup.leagueName = "FA Cup";
        List<String> heads = new ArrayList<>();
        for (GamePick.Row r : GamePick.rows(Arrays.asList(wsl, l1, cup, pl), null, "")) if (r.kind == GamePick.HEADER) heads.add(r.title);
        assertEquals(Arrays.asList("Premier League", "FA Cup", "English League One", "English Women's Super League"), heads);
        // A club's name typed finds a game of any competition.
        int games = 0;
        for (GamePick.Row r : GamePick.rows(Arrays.asList(wsl, l1, cup, pl), null, "home 3")) if (r.kind == GamePick.GAME) games++;
        assertEquals(1, games);
    }
}
