package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Champions League night of 9 December 2026 as ESPN's scoreboards and Sky's guide gave it, through the board's
 * matcher (Matching.gameOn): a broadcaster's channel whose own guide says only "Live: UEFA Champions League" (or nothing)
 * found by the game Sky's guide lists on it; a guide an hour out; the clubs as event channels name them (four-letter
 * names, "Inter", "Bodø"); the TV's day in a far time zone; and why nothing was found, in the log (MatchLog). Channel
 * names and guide titles as UK playlists give them; nothing else real.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TonightMatchingTest {
    private static final long KO = Instant.parse("2026-12-09T20:00:00Z").toEpochMilli();
    private static final long NOW = KO + 43 * 60_000L;
    private static final long MIN = 60_000L;

    private static Game game(String id, String homeShort, String homeFull, String home, String awayShort, String awayFull,
                             String away, long kickoff, String slug) {
        Game g = new Game();
        g.id = id;
        g.homeName = homeShort;
        g.homeFull = homeFull;
        g.home = home;
        g.awayName = awayShort;
        g.awayFull = awayFull;
        g.away = away;
        g.state = Game.LIVE;
        g.kickoff = kickoff;
        g.slug = slug;
        return g;
    }

    private static final Game ARSENAL = game("1", "Arsenal", "Arsenal", "ARS", "Real Madrid", "Real Madrid", "RMA", KO, "uefa.champions");
    private static final Game DORTMUND = game("2", "Dortmund", "Borussia Dortmund", "DOR", "Inter Milan", "Internazionale", "INT", KO, "uefa.champions");
    private static final Game LASK = game("3", "LASK Linz", "LASK Linz", "LAS", "Fenerbahce", "Fenerbahce", "FEN", KO, "uefa.champions");
    private static final Game LENS = game("4", "Lens", "Lens", "RCL", "Bodo/Glimt", "Bodo/Glimt", "BODO", KO, "uefa.champions");
    private static final Game LIVERPOOL = game("5", "Liverpool", "Liverpool", "LIV", "FC Porto", "FC Porto", "FCP", KO, "uefa.champions");
    private static final Game SAINTS = game("6", "Southampton", "Southampton", "SOU", "Burnley", "Burnley", "BUR", KO, "eng.2");
    private static final List<Game> TONIGHT = Arrays.asList(ARSENAL, DORTMUND, LASK, LENS, LIVERPOOL, SAINTS);

    /** Sky's schedule feed as it answered: TNT Sports 1 and 2's games, the EFL's on Main Event and Football at once. */
    private static String sky() {
        long st = KO / 1000 - 3600, efl = KO / 1000 - 1800;
        return "{\"schedule\":["
                + "{\"sid\":\"4002\",\"events\":[{\"st\":" + efl + ",\"d\":10800,\"t\":\"Live EFL: Southampton v Burnley\"}]},"
                + "{\"sid\":\"3625\",\"events\":[{\"st\":" + st + ",\"d\":12600,\"t\":\"Live UCL: Arsenal v Real Madrid\"}]},"
                + "{\"sid\":\"3939\",\"events\":[{\"st\":" + efl + ",\"d\":10800,\"t\":\"Live EFL: Southampton v Burnley\"}]},"
                + "{\"sid\":\"3627\",\"events\":[{\"st\":" + st + ",\"d\":12600,\"t\":\"Live UCL: Liverpool v Porto\"}]},"
                + "{\"sid\":\"4040\",\"events\":[{\"st\":" + st + ",\"d\":14400,\"t\":\"Live Snooker: Shoot Out\"}]}]}";
    }

    private Context app;
    private int asked;

    @Before public void fresh() {
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        Channels.forget();
        MatchLog.forget();
        asked = 0;
        Channels.answer = url -> {
            asked++;
            return sky();
        };
    }

    @After public void after() {
        Channels.answer = null;
        Channels.forget();
        MatchLog.forget();
        Library.get(app).clear();
        Sources.clear(app);
        Exec.inline = false;
    }

    /** One channel in the library, with its programme (title null: no guide for it). */
    private Library one(String name, String title, String desc, long start, long stop) {
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.M3U, "http://provider.invalid/r.m3u", null, null, null, null));
        Channel c = new Channel("x:1", name, "UK | Sports", "", "http://provider.invalid/live/1.ts", "", null, null, 0);
        Map<String, Guide.Schedule> g = new HashMap<>();
        if (title != null) g.put(c.key, MadeUpGuide.described(new long[]{start}, new long[]{stop}, new String[]{title}, new String[]{desc}));
        Library lib = Library.get(app);
        lib.useForPreview(Collections.singletonList(c), g);
        return lib;
    }

    private static Game on(Library lib) {
        return Matching.gameOn(lib, lib.byKey("x:1"), NOW, TONIGHT);
    }

    @Test public void aBroadcastersChannelWithAGuideNamingNoClubsHasTheGameSkyListsOnIt() {
        // The guide says only what the competition is: Sky's listing for TNT Sports 1 says which game.
        assertSame(ARSENAL, on(one("UK: TNT Sports 1 FHD", "Live: UEFA Champions League", "Coverage of tonight's match.", KO - 60 * MIN, KO + 150 * MIN)));
        assertSame(LIVERPOOL, on(one("TNT SPORTS 2 HD", "Champions League Live", "", KO - 60 * MIN, KO + 150 * MIN)));
        assertSame(ARSENAL, on(one("UK: TNT Sports 1 FHD", "Live Football", "", KO - 60 * MIN, KO + 150 * MIN)));
        assertTrue(MatchLog.last, MatchLog.last.contains("found by Sky's guide: live on TNT Sports 1"));
    }

    @Test public void aBroadcastersChannelWithNoGuideAtAll() {
        // Sky shows the EFL game on Main Event and Football at once: either channel has it, in 4K too.
        assertSame(SAINTS, on(one("Sky Sports Football UHD", null, null, 0, 0)));
        assertSame(SAINTS, on(one("UK| Sky Sports Main Event 4K", null, null, 0, 0)));
        assertEquals(Arrays.asList("Sky Sports Main Event", "Sky Sports Football"), Channels.ukAll(SAINTS));
    }

    @Test public void skysListingsAreNotTakenOverTheChannelsOwnFixtureNorForAnotherSport() {
        // Its own guide names another fixture: that, not Sky's listing (a provider's channel showing something else).
        assertNull(on(one("UK: TNT Sports 1 FHD", "Live Rugby: Gloucester v Newcastle", "", KO - 60 * MIN, KO + 150 * MIN)));
        assertTrue(MatchLog.last.contains("its guide shows another fixture"));
        // Snooker on TNT Sports 4 in Sky's guide: no game.
        assertNull(on(one("TNT Sports 4 HD", "Live Snooker", "", KO - 60 * MIN, KO + 150 * MIN)));
        // Not one of Sky's channels: Sky's guide is not read at all.
        int before = asked;
        assertNull(on(one("UEFA CL 10", "UEFA Champions League", "", KO - 15 * MIN, KO + 135 * MIN)));
        assertEquals(before, asked);
    }

    @Test public void aGuideAnHourOutStillHasItsGame() {
        // A provider's guide given in CET as GMT: the programme from 21:00 to 23:00 for a game kicking off at 20:00.
        assertSame(ARSENAL, on(one("UEFA CL 1", "Arsenal v Real Madrid", "", KO + 60 * MIN, KO + 180 * MIN)));
        // Two hours out is not this game.
        assertNull(on(one("UEFA CL 1", "Arsenal v Real Madrid", "", KO + 120 * MIN, KO + 240 * MIN)));
    }

    @Test public void eventChannelsAsUkPlaylistsNameTheClubs() {
        assertSame(LASK, Matching.gameOn(null, channel("UK EVENTS 12: LASK v Fenerbahçe"), NOW, TONIGHT));
        assertSame(DORTMUND, Matching.gameOn(null, channel("UK EVENTS 13: Borussia Dortmund - Inter"), NOW, TONIGHT));
        assertSame(LENS, Matching.gameOn(null, channel("UK EVENTS 09: Lens vs Bodø/Glimt"), NOW, TONIGHT));
        assertSame(ARSENAL, Matching.gameOn(null, channel("UK EVENTS 05: Arsenal vs Real Madrid"), NOW, TONIGHT));
        assertSame(LIVERPOOL, Matching.gameOn(null, channel("UK EVENTS 14: Liverpool vs FC Porto"), NOW, TONIGHT));
        // One club alone never does.
        assertNull(Matching.gameOn(null, channel("UK EVENTS 15: Arsenal TV"), NOW, TONIGHT));
    }

    @Test public void lettersNoAccentMakesReadAsPlainOnes() {
        assertEquals("bodo/glimt", OnAir.fold("Bodø/Glimt"));
        assertEquals("besiktas", OnAir.fold("Beşiktaş"));
        assertEquals("lodz", OnAir.fold("Łódź"));
        assertEquals("fenerbahce", OnAir.fold("FENERBAHÇE"));
        assertTrue(OnAir.match("Lens v Bodø/Glimt", "", KO - 15 * MIN, KO + 135 * MIN, TONIGHT) == LENS);
    }

    @Test public void whyNoGameIsLoggedStepByStep() {
        assertNull(on(one("UEFA CL 10", "UEFA Champions League", "", KO - 15 * MIN, KO + 135 * MIN)));
        String why = MatchLog.last;
        assertTrue(why, why.startsWith("channel \"UEFA CL 10\" at 20:43Z"));
        assertTrue(why, why.contains("no game"));
        assertTrue(why, why.contains("guide: \"UEFA Champions League\" 19:45Z-22:15Z"));
        assertTrue(why, why.contains("Arsenal v Real Madrid 20:00Z uefa.champions: neither club named"));
        assertTrue(why, why.contains("broadcaster: not one of Sky's guide's football channels"));
        assertNull(Matching.gameOn(null, channel("UK: TNT Sports 1 FHD"), NOW, Collections.emptyList()));
        assertTrue(MatchLog.last.contains("no games live or kicking off soon"));
        // Only names and titles: no address.
        assertFalse(why.contains("http"));
    }

    @Test public void aTvInAFarTimeZoneReadsBritainsDayToo() {
        long night = Instant.parse("2026-12-09T20:00:00Z").toEpochMilli();
        assertEquals(Collections.singletonList(LocalDate.of(2026, 12, 9)), SportsData.days(night, ZoneId.of("Europe/London")));
        // A TV left on Singapore's time: its day is already the 10th, the evening's games are the 9th's.
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9)), SportsData.days(night, ZoneId.of("Asia/Singapore")));
    }

    private static Channel channel(String name) {
        return new Channel("x:9", name, "UK | Events", "", "http://provider.invalid/live/9.ts", "", null, null, 0);
    }
}
