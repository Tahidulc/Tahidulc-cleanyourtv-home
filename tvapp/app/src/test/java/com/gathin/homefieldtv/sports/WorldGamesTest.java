package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A game in a competition the app does not read all day (League One, the Women's Super League), found for the channel
 * showing it and for Choose a game from the scores' list of every game of the day (Espn.world, SportsData.world,
 * Matching.worldGameOn): "Broaden the search so it always comes up through both ways. Either automatically or if I
 * select it." The clubs are made up; the list is in the shape ESPN gives it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WorldGamesTest {
    private static final long MIN = 60_000L;
    private Context app;
    private long now, ko;
    private final List<String> asked = new ArrayList<>();
    private boolean answers = true;

    private static String event(String id, String league, String homeShort, String homeFull, String awayShort, String awayFull,
                                long kickoff, String state) {
        return "{\"id\":\"" + id + "\",\"uid\":\"s:600~l:" + league + "~e:" + id + "\",\"date\":\"" + Instant.ofEpochMilli(kickoff) + "\","
                + "\"competitions\":[{\"date\":\"" + Instant.ofEpochMilli(kickoff) + "\",\"status\":{\"clock\":1200,\"displayClock\":\"20'\",\"period\":1,"
                + "\"type\":{\"state\":\"" + state + "\",\"completed\":false,\"detail\":\"20'\",\"shortDetail\":\"20'\",\"name\":\"STATUS_FIRST_HALF\"}},"
                + "\"competitors\":[{\"homeAway\":\"home\",\"score\":\"1\",\"team\":{\"id\":\"9001\",\"abbreviation\":\"HOM\",\"shortDisplayName\":\""
                + homeShort + "\",\"displayName\":\"" + homeFull + "\"}},{\"homeAway\":\"away\",\"score\":\"0\",\"team\":{\"id\":\"9002\","
                + "\"abbreviation\":\"AWY\",\"shortDisplayName\":\"" + awayShort + "\",\"displayName\":\"" + awayFull + "\"}}]}]}";
    }

    /** The day's whole list: a League One game, a Women's Super League one, one in a competition not known, one over. */
    private String world() {
        return "{\"events\":[" + event("7001", "3915", "Harbour Town", "Harbour Town", "Millfield", "Millfield Rovers", ko, "in") + ","
                + event("7002", "8097", "Kestrel Women", "Kestrel Women", "Oakham Women", "Oakham Women", ko, "in") + ","
                + event("7003", "99999999", "Nowhere", "Nowhere", "Nobody", "Nobody", ko, "in") + ","
                + event("7004", "3916", "Quarry Lane", "Quarry Lane", "Saltmarsh", "Saltmarsh", ko - 600 * MIN, "post") + "]}";
    }

    @Before public void fresh() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        now = System.currentTimeMillis();
        ko = now - 20 * MIN;
        Espn.forget();
        Espn.forgetWorld();
        MatchLog.forget();
        Channels.forget();
        Channels.answer = url -> "{\"schedule\":[]}";
        asked.clear();
        answers = true;
        Espn.getter = url -> {
            asked.add(url);
            if (!answers) throw new java.io.IOException("no answer");
            if (url.contains("/all/scoreboard")) return world();
            if (url.contains("/eng.3/scoreboard")) return "{\"events\":[" + event("7001", "3915", "Harbour Town", "Harbour Town", "Millfield", "Millfield Rovers", ko, "in") + "]}";
            return "{\"events\":[]}";
        };
    }

    @After public void after() {
        Espn.getter = Net::get;
        Espn.forget();
        Espn.forgetWorld();
        Channels.answer = null;
        Channels.forget();
        MatchLog.forget();
        Library.get(app).clear();
        Sources.clear(app);
        Exec.inline = false;
    }

    private int worldReads() {
        int n = 0;
        for (String u : asked) if (u.contains("/all/scoreboard")) n++;
        return n;
    }

    private Library one(String name, String title, long start, long stop) {
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.M3U, "http://provider.invalid/r.m3u", null, null, null, null));
        Channel c = new Channel("x:1", name, name.contains("Movies") ? "UK | Films" : "UK | Sports", "", "http://provider.invalid/live/1.ts", "", null, null, 0);
        Map<String, Guide.Schedule> g = new HashMap<>();
        if (title != null) g.put(c.key, MadeUpGuide.described(new long[]{start}, new long[]{stop}, new String[]{title}, new String[]{""}));
        Library lib = Library.get(app);
        lib.useForPreview(java.util.Collections.singletonList(c), g);
        return lib;
    }

    @Test public void theWholeListIsItsGamesEachWithItsCompetition() throws Exception {
        List<Game> got = Espn.worldBoard(new JSONObject(world()), ZoneId.of("UTC"));
        assertEquals("the game in a competition not known is left out", 3, got.size());
        Game one = got.get(0);
        assertEquals("7001", one.id);
        assertEquals("eng.3", one.slug);
        assertEquals("English League One", one.leagueName);
        assertEquals("LEAGUE ONE", one.league);
        assertEquals("Harbour Town", one.homeName);
        assertEquals(Game.LIVE, one.state);
        assertEquals("eng.w.1", got.get(1).slug);
        assertEquals("WSL", got.get(1).league);
        assertNotNull("its logo as the scores' list names it", one.leagueLogo);
    }

    @Test public void theWholeListIsReadOnceAndKeptAsItsGames() {
        LocalDate day = LocalDate.of(2026, 12, 19);
        assertEquals(3, Espn.world(day, 10 * MIN).size());
        assertEquals(3, Espn.world(day, 10 * MIN).size());
        assertEquals("read once while fresh", 1, worldReads());
        assertEquals("the megabyte itself is not kept", 0, Espn.cacheChars());
        answers = false;
        assertEquals("what was read before when ESPN does not answer", 3, Espn.world(day, 0).size());
        int reads = worldReads();
        Espn.world(day, 10 * MIN);
        assertEquals("not asked again at once after a read that failed", reads, worldReads());
    }

    @Test public void aCompetitionFollowedIsReadWithTheRest() {
        assertTrue(Espn.followed().isEmpty());
        Espn.follow("eng.1");
        Espn.follow("no.such.competition");
        Espn.follow(null);
        assertTrue("one read all day, or not known: nothing to follow", Espn.followed().isEmpty());
        Espn.follow("eng.3");
        assertEquals(Arrays.asList("eng.3"), Espn.followed());
        Game found = null;
        for (Game g : SportsData.football(0)) if ("7001".equals(g.id)) found = g;
        assertNotNull("its own scoreboard read with the rest", found);
        assertEquals("eng.3", found.slug);
        assertEquals("LEAGUE ONE", found.league);
        assertEquals("English League One", found.leagueName);
    }

    @Test public void theRestOfTheDaysGamesLeaveOutTheOnesKnown() {
        Game known = new Game();
        known.id = "7002";
        List<Game> rest = SportsData.world(Arrays.asList(known), 10 * MIN);
        List<String> ids = new ArrayList<>();
        for (Game g : rest) if (!ids.contains(g.id)) ids.add(g.id);
        assertTrue(ids.contains("7001"));
        assertFalse(ids.contains("7002"));
    }

    @Test public void onNowIsNotOverAndLiveOrAroundItsKickOff() {
        Game live = new Game(), soon = new Game(), later = new Game(), over = new Game(), stale = new Game(), old = new Game();
        live.id = "1"; live.state = Game.LIVE; live.kickoff = now - 200 * MIN;
        soon.id = "2"; soon.state = Game.PRE; soon.kickoff = now + 10 * MIN;
        later.id = "3"; later.state = Game.PRE; later.kickoff = now + 120 * MIN;
        over.id = "4"; over.state = Game.POST; over.kickoff = now - 30 * MIN;
        stale.id = "5"; stale.state = Game.PRE; stale.kickoff = now - 60 * MIN;
        old.id = "6"; old.state = Game.PRE; old.kickoff = now - 300 * MIN;
        List<String> ids = new ArrayList<>();
        for (Game g : Matching.onNow(Arrays.asList(live, soon, later, over, stale, old), now)) ids.add(g.id);
        assertEquals("a game the list still has as not started an hour after its kick-off is on", Arrays.asList("1", "2", "5"), ids);
    }

    @Test public void aGameInACompetitionNotReadAllDayIsFoundForItsChannel() {
        Library lib = one("UK: Kestrel Sports+ 4 FHD", "Live EFL: Harbour Town v Millfield", ko - 30 * MIN, ko + 130 * MIN);
        Channel ch = lib.byKey("x:1");
        assertNull("none of the competitions read all day has it", Matching.gameOn(lib, ch, now, new ArrayList<>()));
        Game g = Matching.worldGameOn(lib, ch, now, new ArrayList<>());
        assertNotNull(g);
        assertEquals("7001", g.id);
        assertEquals("eng.3", g.slug);
        assertEquals("its competition is followed from then on", Arrays.asList("eng.3"), Espn.followed());
        assertTrue(MatchLog.last, MatchLog.last.contains("every game"));
        // From then on it is among today's games, found as any other.
        Game again = Matching.gameOn(lib, ch, now, SportsData.football(0));
        assertNotNull(again);
        assertEquals("7001", again.id);
    }

    @Test public void anEventChannelNamedForTheGameWithNoGuide() {
        Library lib = one("EFL 07: Harbour Town v Millfield Rovers", null, 0, 0);
        Game g = Matching.worldGameOn(lib, lib.byKey("x:1"), now, new ArrayList<>());
        assertNotNull(g);
        assertEquals("7001", g.id);
    }

    @Test public void theWholeListIsNotReadForAChannelThatIsNotSport() {
        Library lib = one("UK: Riverside Movies HD", "The Long Afternoon", now - 30 * MIN, now + 60 * MIN);
        assertNull(Matching.worldGameOn(lib, lib.byKey("x:1"), now, new ArrayList<>()));
        assertEquals(0, worldReads());
    }

    @Test public void aGameAlreadyKnownIsNotFoundTwice() {
        Library lib = one("UK: Kestrel Sports+ 4 FHD", "Live EFL: Harbour Town v Millfield", ko - 30 * MIN, ko + 130 * MIN);
        Game known = new Game();
        known.id = "7001";
        assertNull(Matching.worldGameOn(lib, lib.byKey("x:1"), now, Arrays.asList(known)));
    }

    @Test public void aCompetitionNamedLiveWithOneOfItsGamesOn() {
        Game one = new Game(), other = new Game();
        one.id = "1"; one.slug = "eng.3"; one.homeName = one.homeFull = "Harbour Town"; one.awayName = one.awayFull = "Millfield";
        one.state = Game.LIVE; one.kickoff = ko;
        other.id = "2"; other.slug = "eng.2"; other.homeName = other.homeFull = "Quarry Lane"; other.awayName = other.awayFull = "Saltmarsh";
        other.state = Game.LIVE; other.kickoff = ko;
        Library lib = one("Kestrel Sport 2 HD", "Live: EFL League One", ko - 30 * MIN, ko + 130 * MIN);
        Game g = Matching.gameOn(lib, lib.byKey("x:1"), now, Arrays.asList(other, one));
        assertNotNull(g);
        assertEquals("1", g.id);
        assertTrue(MatchLog.last, MatchLog.last.contains("found by the competition the guide names live"));
        // Two of its games on: not guessed.
        Game two = new Game();
        two.id = "3"; two.slug = "eng.3"; two.homeName = two.homeFull = "Orchard Vale"; two.awayName = two.awayFull = "Pinewood";
        two.state = Game.LIVE; two.kickoff = ko;
        assertNull(Matching.gameOn(lib, lib.byKey("x:1"), now, Arrays.asList(other, one, two)));
        // A review of it is not a game on now.
        lib = one("Kestrel Sport 2 HD", "EFL League One Highlights", ko - 30 * MIN, ko + 130 * MIN);
        assertNull(Matching.gameOn(lib, lib.byKey("x:1"), now, Arrays.asList(other, one)));
    }
}
