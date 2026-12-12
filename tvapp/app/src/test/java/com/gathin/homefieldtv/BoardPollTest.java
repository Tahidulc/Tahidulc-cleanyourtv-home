package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;

import com.gathin.broadcast.MatchEnd;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

/** How often Homefield TV's board reads the scores: faster near the end of a game, so full time is caught soon. */
public class BoardPollTest {
    private static Game game(int state, long kickoff) {
        Game g = new Game();
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    @Test public void fasterNearTheEnd() {
        long now = 1_800_000_000_000L;
        assertEquals(BoardLayer.POLL_LIVE_MS, BoardLayer.pollEvery(game(Game.LIVE, now), false, now));
        assertEquals(MatchEnd.FAST_POLL_MS, BoardLayer.pollEvery(game(Game.LIVE, now), true, now));
        // Over, or before kick-off: as before, whatever the clock.
        assertEquals(BoardLayer.POLL_IDLE_MS, BoardLayer.pollEvery(game(Game.POST, now), true, now));
        assertEquals(BoardLayer.POLL_SOON_MS, BoardLayer.pollEvery(game(Game.PRE, now + 10 * 60_000L), false, now));
        assertEquals(BoardLayer.POLL_IDLE_MS, BoardLayer.pollEvery(game(Game.PRE, now + 3_600_000L), false, now));
        assertEquals(BoardLayer.POLL_IDLE_MS, BoardLayer.pollEvery(null, true, now));
    }
}
