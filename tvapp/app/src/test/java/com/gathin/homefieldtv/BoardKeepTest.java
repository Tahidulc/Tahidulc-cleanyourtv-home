package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.BoardLog;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.BoardTime;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

import java.util.List;

/**
 * The board shown for a live game stays for the whole match (BoardKeep, BoardLayer): a read that fails or comes back
 * empty, the guide moving on, a match finding with nothing or another game, a stream reconnecting on the same channel all
 * keep it; full time confirmed by the scores and its grace take it off; a channel with another game brings that one. The
 * launcher's card for an event of the match the board is showing is let go (BoardInbox), and each coming and going is
 * written down with its reason (BoardLog).
 */
public class BoardKeepTest {
    private static final long KICK = 1_800_000_000_000L;

    private static Game game(String id, int state) {
        Game g = new Game();
        g.id = id;
        g.homeName = "Arsenal";
        g.awayName = "Chelsea";
        g.state = state;
        g.kickoff = KICK;
        return g;
    }

    private static Game live(String id, int home, int away, double secs, String detail, int period) {
        Game g = game(id, Game.LIVE);
        g.homeScore = home;
        g.awayScore = away;
        g.clock = secs;
        g.detail = detail;
        g.period = period;
        return g;
    }

    /** The board's phase as BoardLayer works it out for what the screen shows at now. */
    private static int phase(BoardTime t, String id, long now, long ftSince) {
        BoardTime.Shown at = t.at(id, now, 0);
        return BoardClock.phase(at.r, KICK, now, -1, ftSince, false);
    }

    @Test public void aRefreshThatFailsOrComesBackEmptyKeepsTheBoard() {
        BoardTime t = new BoardTime();
        long now = KICK + 30 * 60_000L;
        t.took(live("1", 1, 0, 1800, "31'", 1), now);
        assertEquals(BoardClock.UP, phase(t, "1", now, -1));
        // No read for five minutes (ESPN down, a rate limit, the network gone): the last one shown, the clock running on.
        long later = now + 5 * 60_000L;
        BoardTime.Shown at = t.at("1", later, 0);
        assertNotNull(at.r);
        assertEquals(Game.LIVE, at.r.state);
        assertTrue(at.secs > 1800);
        assertEquals(BoardClock.UP, phase(t, "1", later, -1));
        // The match finding coming back with nothing never lets the game on go.
        assertFalse(BoardKeep.takes(null, game("1", Game.LIVE), false));
    }

    @Test public void theGuideTitleChangingMidMatchKeepsTheBoard() {
        Game on = game("1", Game.LIVE);
        // "Live: Arsenal v Chelsea" gone to the post-match show: the finding finds nothing, or the next programme's game.
        assertFalse(BoardKeep.takes(null, on, false));
        assertFalse(BoardKeep.takes(game("2", Game.PRE), on, false));
        assertFalse(BoardKeep.takes(game("1", Game.LIVE), on, false));
        // Chosen by hand: the family's choice wins.
        assertTrue(BoardKeep.takes(game("2", Game.PRE), on, true));
    }

    @Test public void aStreamReconnectOnTheSameChannelKeepsTheBoard() {
        assertTrue(BoardKeep.playing(LiveTv.PLAYING, "a:1", "a:1"));
        // a stall, a dropped stream tried again: the same channel, still the board's
        assertTrue(BoardKeep.playing(LiveTv.LOADING, "a:1", "a:1"));
        assertTrue(BoardKeep.playing(LiveTv.RETRYING, "a:1", "a:1"));
        // failed for good, or a channel never seen playing (just changed to): not
        assertFalse(BoardKeep.playing(LiveTv.FAILED, "a:1", "a:1"));
        assertFalse(BoardKeep.playing(LiveTv.LOADING, "a:2", "a:1"));
        assertFalse(BoardKeep.playing(LiveTv.LOADING, "a:1", ""));
        assertFalse(BoardKeep.playing(LiveTv.IDLE, "a:1", "a:1"));
    }

    @Test public void fullTimeHidesTheBoardAfterItsGrace() {
        BoardTime t = new BoardTime();
        long now = KICK + 115 * 60_000L;
        t.took(live("1", 2, 1, 5640, "90'+4'", 2), now);
        Game over = game("1", Game.POST);
        over.homeScore = 2;
        over.awayScore = 1;
        over.detail = "FT";
        t.took(over, now + 20_000L);
        BoardClock.Reading ft = t.at("1", now + 21_000L, 0).r;
        assertEquals(Game.POST, ft.state);
        // Confirmed by the scores: full time shown a little, then away, then let go after its grace.
        assertTrue(BoardKeep.ftCounts(ft, t.readings.peekLast(), 0));
        long since = now + 21_000L;
        assertEquals(BoardClock.UP, BoardClock.phase(ft, KICK, since + 10_000L, -1, 10_000L, false));
        assertEquals(BoardClock.REST, BoardClock.phase(ft, KICK, since + 60_000L, -1, 60_000L, false));
        assertEquals(BoardClock.AWAY, BoardClock.phase(ft, KICK, since + BoardClock.AFTER_FT_MS + 1, -1, BoardClock.AFTER_FT_MS + 1, false));
    }

    @Test public void fullTimeFromOneSourceAloneKeepsTheBoardUntilTheScoresHaveIt() {
        BoardClock.Reading whistled = new BoardClock.Reading(0, 2, 1, Game.POST, false, 5400, "90'+3'");
        BoardClock.Reading scoresLive = new BoardClock.Reading(0, 2, 1, Game.LIVE, false, 5580, "90'+3'");
        assertFalse(BoardKeep.ftCounts(whistled, scoresLive, 60_000L));
        assertFalse(BoardKeep.ftCounts(whistled, null, 60_000L));
        // one source alone, a long while: counts in the end
        assertTrue(BoardKeep.ftCounts(whistled, scoresLive, BoardKeep.FT_UNCONFIRMED_MS));
        assertFalse(BoardKeep.ftCounts(scoresLive, scoresLive, BoardKeep.FT_UNCONFIRMED_MS));
        assertFalse(BoardKeep.ftCounts(null, scoresLive, BoardKeep.FT_UNCONFIRMED_MS));
    }

    @Test public void aChannelChangeToAnotherGameUpdatesIt() {
        // Another channel lets the game go (BoardLayer.channelChanged): what is found there is taken.
        assertTrue(BoardKeep.takes(game("2", Game.LIVE), null, false));
        // A double-header: the next game once the one on is over.
        assertTrue(BoardKeep.takes(game("2", Game.PRE), game("1", Game.POST), false));
    }

    @Test public void theLaunchersCardForTheBoardsOwnMatchIsLetGo() {
        long now = KICK + 60 * 60_000L;
        // The board showed game 1 a moment ago (away now for its own goal pop-up): it is showing that match still.
        String f = BoardLayer.following(true, "1", "1", now - 20_000L, now);
        assertEquals("1", f);
        for (String kind : new String[]{"goal", "red", "var", "ht", "ft", "sub"}) assertTrue(kind, BoardInbox.saidByBoard(f, "1", kind));
        // Another match's goal still comes as the launcher's card.
        assertFalse(BoardInbox.saidByBoard(f, "2", "goal"));
        // The weather, the ratings: not the board's to say.
        assertFalse(BoardInbox.saidByBoard(f, "1", "weather"));
        // Switched off, another game on it, or shown long ago: not showing it.
        assertNull(BoardLayer.following(false, "1", "1", now - 20_000L, now));
        assertNull(BoardLayer.following(true, "1", "2", now - 20_000L, now));
        assertNull(BoardLayer.following(true, "1", "1", now - BoardLayer.FOLLOWING_MS - 1, now));
        assertFalse(BoardInbox.saidByBoard(null, "1", "goal"));
    }

    @Test public void eachComingAndGoingIsWrittenDownWithItsReason() {
        BoardLog.Ring r = new BoardLog.Ring(BoardLog.KEEP);
        assertTrue(r.add(KICK, "show", "game 1 live"));
        assertTrue(r.add(KICK + 1000, "hide", "a moment's pop-up"));
        // the same twice running: once
        assertFalse(r.add(KICK + 2000, "hide", "a moment's pop-up"));
        assertTrue(r.add(KICK + 3000, "show", "game 1 live"));
        for (int i = 0; i < 60; i++) r.add(KICK + i, i % 2 == 0 ? "hide" : "show", "n" + i);
        List<String> lines = r.lines();
        assertEquals(BoardLog.KEEP, lines.size());
        assertTrue(lines.get(lines.size() - 1).endsWith("show n59"));
        // no addresses kept
        assertEquals("stream <address> dropped", BoardLog.clean("stream http://host.invalid/live/user/pass/1.ts dropped"));
    }
}
