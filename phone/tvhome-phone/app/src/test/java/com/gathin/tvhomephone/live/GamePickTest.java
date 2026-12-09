package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Choose a game (GamePick, GamePickerSheet; the TV has the same): every game today whatever the channel shows, the channel's own first when
 * the matcher found one, each competition with its games live first then by kick-off; a search for a team; and the game
 * picked pinned through a change of channel until it has been over GamePick.KEEP_MS. Clubs as ESPN gave them for the
 * evening of 9 December 2026.
 */
public class GamePickTest {
    private static final long KO = Instant.parse("2026-12-09T20:00:00Z").toEpochMilli();
    private static final long MIN = 60_000L;

    static Game game(String id, String slug, String league, String home, String away, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = slug;
        g.leagueName = league;
        g.homeName = home;
        g.homeFull = home;
        g.home = home.substring(0, 3).toUpperCase(java.util.Locale.ROOT);
        g.awayName = away;
        g.awayFull = away;
        g.away = away.substring(0, 3).toUpperCase(java.util.Locale.ROOT);
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    static final Game BETIS = game("1", "uefa.champions", "Champions League", "Real Betis", "Como", Game.POST, KO - 135 * MIN);
    static final Game ARSENAL = game("2", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.LIVE, KO);
    static final Game LIVERPOOL = game("3", "uefa.champions", "Champions League", "Liverpool", "FC Porto", Game.LIVE, KO);
    static final Game DERBY = game("4", "eng.2", "Championship", "Derby", "Bristol City", Game.LIVE, KO - 15 * MIN);
    static final Game RAYO = game("5", "esp.1", "LaLiga", "Rayo Vallecano", "Athletic Club", Game.POST, KO - 60 * MIN);
    static final Game LATE = game("6", "eng.2", "Championship", "Watford", "Hull City", Game.PRE, KO + 45 * MIN);
    static final List<Game> TODAY = Arrays.asList(BETIS, LATE, RAYO, ARSENAL, DERBY, LIVERPOOL);

    private static List<String> shown(List<GamePick.Row> rows) {
        List<String> out = new ArrayList<>();
        for (GamePick.Row r : rows) {
            switch (r.kind) {
                case GamePick.SEARCH: out.add("search"); break;
                case GamePick.AUTO: out.add("auto"); break;
                case GamePick.CHANNEL: out.add("ON THIS CHANNEL"); break;
                case GamePick.HEADER: out.add("# " + r.title); break;
                case GamePick.GAME: out.add(r.game.homeName); break;
                default: out.add(r.title);
            }
        }
        return out;
    }

    @Test public void everyGameTodayWithNoMatchOnTheChannel() {
        // Nothing found on the channel (not a sports channel, an empty guide): every game is still there to choose.
        List<GamePick.Row> rows = GamePick.rows(TODAY, null, "");
        // Each competition where its first game falls: Derby, live since a quarter to eight, puts the Championship first.
        assertEquals(Arrays.asList("search", "auto",
                "# Championship", "Derby", "Watford",
                "# Champions League", "Arsenal", "Liverpool", "Real Betis",
                "# LaLiga", "Rayo Vallecano"), shown(rows));
    }

    @Test public void theChannelsOwnGameFirst() {
        List<GamePick.Row> rows = GamePick.rows(TODAY, LIVERPOOL, "");
        assertEquals(Arrays.asList("search", "auto", "ON THIS CHANNEL", "Liverpool", "# Championship"), shown(rows).subList(0, 5));
        assertSame(LIVERPOOL, rows.get(3).game);
    }

    @Test public void liveFirstThenByKickOffTheFinishedLast() {
        List<Game> l = new ArrayList<>(TODAY);
        l.sort(GamePick::order);
        assertEquals(Arrays.asList(DERBY, ARSENAL, LIVERPOOL, LATE, RAYO, BETIS), l);
    }

    @Test public void aTeamsNameTypedIn() {
        assertEquals(Arrays.asList("search", "auto", "# Champions League", "Arsenal"), shown(GamePick.rows(TODAY, null, "arsenal")));
        assertEquals(Arrays.asList("search", "auto", "# Champions League", "Arsenal", "Real Betis"), shown(GamePick.rows(TODAY, null, "real")));
        // Accents and capitals as they come; the competition too.
        Game bodo = game("7", "uefa.champions", "Champions League", "Lens", "Bodø/Glimt", Game.LIVE, KO);
        assertTrue(GamePick.matches(bodo, "BODO"));
        assertEquals(Arrays.asList("Derby", "Watford"), shown(GamePick.rows(TODAY, null, "championship")).subList(3, 5));
        assertEquals("No game today with \"Spurs\"", GamePick.rows(TODAY, null, "Spurs").get(2).title);
        // The channel's own game left out when the words don't name it.
        assertFalse(shown(GamePick.rows(TODAY, LIVERPOOL, "arsenal")).contains("ON THIS CHANNEL"));
    }

    @Test public void theRowsWords() {
        assertEquals("20:45", GamePick.middle(LATE, ZoneId.of("Europe/London")));
        Game on = game("9", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.LIVE, KO);
        on.homeScore = 1;
        on.detail = "43'";
        assertEquals("1 - 0", GamePick.middle(on, ZoneId.of("Europe/London")));
        assertEquals("43'", GamePick.status(on));
        assertEquals("FT", GamePick.status(BETIS));
        assertEquals("Arsenal v Real Madrid", GamePick.label(ARSENAL));
    }

    @Test public void thePinStaysThroughAChangeOfChannel() {
        GamePick.Over over = new GamePick.Over();
        boolean[] unpinned = {false};
        // On one channel the matcher finds Liverpool, on the next Derby: the board stays on Arsenal, the game picked.
        assertSame(ARSENAL, GamePick.choose("2", TODAY, () -> LIVERPOOL, over, KO + 40 * MIN, () -> unpinned[0] = true));
        assertSame(ARSENAL, GamePick.choose("2", TODAY, () -> DERBY, over, KO + 41 * MIN, () -> unpinned[0] = true));
        // A channel with nothing found at all: still the game picked.
        assertSame(ARSENAL, GamePick.choose("2", TODAY, () -> null, over, KO + 42 * MIN, () -> unpinned[0] = true));
        assertFalse(unpinned[0]);
        // The pinned game not in today's games this time (a read that failed): nothing new, the board keeps its own.
        assertNull(GamePick.choose("2", new ArrayList<>(), () -> DERBY, over, KO + 43 * MIN, () -> unpinned[0] = true));
        assertFalse(unpinned[0]);
    }

    @Test public void thePinGoesAFewMinutesAfterFullTime() {
        GamePick.Over over = new GamePick.Over();
        boolean[] unpinned = {false};
        Game done = game("8", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.POST, KO);
        List<Game> today = Arrays.asList(done, DERBY);
        long ft = KO + 112 * MIN;
        // Full time seen: kept on for its full-time board.
        assertSame(done, GamePick.choose("8", today, () -> DERBY, over, ft, () -> unpinned[0] = true));
        assertSame(done, GamePick.choose("8", today, () -> DERBY, over, ft + GamePick.KEEP_MS - 1, () -> unpinned[0] = true));
        assertFalse(unpinned[0]);
        // KEEP_MS on: let go, the channel's own game the board's.
        assertSame(DERBY, GamePick.choose("8", today, () -> DERBY, over, ft + GamePick.KEEP_MS, () -> unpinned[0] = true));
        assertTrue(unpinned[0]);
    }

    @Test public void aNewPinWatchesItsOwnFullTime() {
        GamePick.Over over = new GamePick.Over();
        Game done = game("8", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.POST, KO);
        assertFalse(over.letGo("8", done, 0));
        // Another game picked: its own count, from nothing.
        assertFalse(over.letGo("2", ARSENAL, GamePick.KEEP_MS * 2));
        assertFalse(over.letGo("8", done, GamePick.KEEP_MS * 3));
        assertTrue(over.letGo("8", done, GamePick.KEEP_MS * 4));
    }
}
