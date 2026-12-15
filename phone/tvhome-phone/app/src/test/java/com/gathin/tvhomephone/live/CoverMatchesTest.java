package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

/** The logo cover's "only during matches" on the phone: a live match on the channel, as the picture has reached it. */
public class CoverMatchesTest {
    private static Game game(int state, boolean halftime) {
        Game g = new Game();
        g.state = state;
        g.halftime = halftime;
        return g;
    }

    @Test public void onFromKickOffToFullTimeOnTheChannelsOwnGame() {
        assertFalse(ScoreBoard.matchOn(true, null));
        assertFalse("before kick-off", ScoreBoard.matchOn(true, game(Game.PRE, false)));
        assertTrue(ScoreBoard.matchOn(true, game(Game.LIVE, false)));
        assertTrue("half time", ScoreBoard.matchOn(true, game(Game.LIVE, true)));
        assertFalse("full time", ScoreBoard.matchOn(true, game(Game.POST, false)));
        // A game elsewhere (the board up by hand for another channel's): not this channel's match.
        assertFalse(ScoreBoard.matchOn(false, game(Game.LIVE, false)));
    }
}
