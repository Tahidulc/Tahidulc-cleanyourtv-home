package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Champions League night of 9 December 2026 as ESPN gave it, through the phone's matcher (OverMatches): event
 * channels as UK playlists name the clubs ("LASK", "Inter", "Bodø"), a guide an hour out, a game Sky shows on two of its
 * channels at once, and the phone's day in a far time zone. Channel names and guide titles invented in their style.
 */
public class TonightMatchingTest {
    private static final long KO = Instant.parse("2026-12-09T20:00:00Z").toEpochMilli();
    private static final long MIN = 60_000L;

    private static Game game(String id, String homeShort, String homeFull, String home, String awayShort, String awayFull, String away) {
        Game g = new Game();
        g.id = id;
        g.homeName = homeShort;
        g.homeFull = homeFull;
        g.home = home;
        g.awayName = awayShort;
        g.awayFull = awayFull;
        g.away = away;
        g.state = Game.LIVE;
        g.kickoff = KO;
        return g;
    }

    private static final Game ARSENAL = game("1", "Arsenal", "Arsenal", "ARS", "Real Madrid", "Real Madrid", "RMA");
    private static final Game DORTMUND = game("2", "Dortmund", "Borussia Dortmund", "DOR", "Inter Milan", "Internazionale", "INT");
    private static final Game LASK = game("3", "LASK Linz", "LASK Linz", "LAS", "Fenerbahce", "Fenerbahce", "FEN");
    private static final Game LENS = game("4", "Lens", "Lens", "RCL", "Bodo/Glimt", "Bodo/Glimt", "BODO");
    private static final Game SAINTS = game("6", "Southampton", "Southampton", "SOU", "Burnley", "Burnley", "BUR");
    private static final List<Game> TONIGHT = Arrays.asList(ARSENAL, DORTMUND, LASK, LENS, SAINTS);
    private static final List<OverMatches.Programme> NO_GUIDE = Collections.emptyList();

    private static Game named(String channel) {
        return OverMatches.recogniseAmong(channel, NO_GUIDE, TONIGHT, null, null);
    }

    @Test
    public void eventChannelsAsUkPlaylistsNameTheClubs() {
        assertSame(LASK, named("UK EVENTS 12: LASK v Fenerbahçe"));
        assertSame(DORTMUND, named("UK EVENTS 13: Borussia Dortmund - Inter"));
        assertSame(LENS, named("UK EVENTS 09: Lens vs Bodø/Glimt"));
        assertSame(ARSENAL, named("UK EVENTS 05: Arsenal vs Real Madrid"));
        assertNull(named("UK EVENTS 15: Arsenal TV"));
    }

    @Test
    public void aGuideAnHourOutStillHasItsGame() {
        // A programme on now from 20:30 (the guide out by half an hour more than the build-up): the 20:00 game.
        List<OverMatches.Programme> late = Collections.singletonList(
                new OverMatches.Programme("Arsenal v Real Madrid", "", KO + 60 * MIN, KO + 180 * MIN));
        assertSame(ARSENAL, OverMatches.recogniseAmong("UEFA CL 1", late, TONIGHT, null, null));
        List<OverMatches.Programme> later = Collections.singletonList(
                new OverMatches.Programme("Arsenal v Real Madrid", "", KO + 120 * MIN, KO + 240 * MIN));
        assertNull(OverMatches.recogniseAmong("UEFA CL 1", later, TONIGHT, null, null));
    }

    @Test
    public void aGameSkyShowsOnTwoChannelsIsOnBoth() {
        // Sky's guide has the EFL game on Main Event and Football at once (Channels.ukAll): either channel has it.
        Map<String, List<String>> own = new HashMap<>();
        own.put(SAINTS.id, Arrays.asList("Sky Sports Main Event", "Sky Sports Football"));
        own.put(ARSENAL.id, Collections.singletonList("TNT Sports 1"));
        assertSame(SAINTS, OverMatches.recogniseAmong("Sky Sports Football UHD", NO_GUIDE, TONIGHT, own, null));
        assertSame(SAINTS, OverMatches.recogniseAmong("UK| Sky Sports Main Event 4K", NO_GUIDE, TONIGHT, own, null));
        assertSame(ARSENAL, OverMatches.recogniseAmong("UK: TNT Sports 1 FHD", NO_GUIDE, TONIGHT, own, null));
    }

    @Test
    public void aPhoneInAFarTimeZoneReadsBritainsDayToo() {
        assertEquals(Collections.singletonList(LocalDate.of(2026, 12, 9)),
                com.gathin.tvhomephone.sports.OnAir.days(KO, ZoneId.of("Europe/London"), false));
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9)),
                com.gathin.tvhomephone.sports.OnAir.days(KO, ZoneId.of("Asia/Singapore"), false));
        assertEquals("bodo/glimt", com.gathin.tvhomephone.sports.OnAir.fold("Bodø/Glimt"));
    }
}
