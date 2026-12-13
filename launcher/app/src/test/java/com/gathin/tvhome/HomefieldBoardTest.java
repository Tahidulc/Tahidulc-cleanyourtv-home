package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The launcher's football alerts while Homefield TV is in front (HomefieldBoard): what its scoreboard is handed is the
 * launcher's own board's drop, word for word, so a goal comes out of Homefield TV's board as it comes out of the
 * launcher's over TiviMate; the overlays' rule over TiviMate is the shared one (InChannel).
 */
public class HomefieldBoardTest {
    @Test public void theBoardsOwnWordsAreHandedOver() {
        ScoresTicker.Game g = new ScoresTicker.Game();
        g.id = "401";
        g.homeName = "Eastgate";
        g.awayName = "Westbury";
        g.homeScore = "2";
        g.awayScore = "1";
        BoardDrop.Drop d = BoardCover.dropOfLine("⚽  Alex Player  67'", g, "goal", "home");
        com.gathin.broadcast.BoardAlert a = HomefieldBoard.of(d, "goal");
        assertEquals("401", a.gameId);
        assertEquals("goal", a.kind);
        assertEquals("GOAL", a.chip);
        assertEquals("Eastgate 2–1 Westbury", a.title);
        assertEquals("Alex Player 67'", a.line);
        assertEquals("401|2–1", a.key);
        assertEquals(1, a.side);
        assertEquals(d.colour, a.colour);
        assertEquals(d.homeColour, a.homeColour);
        assertEquals(d.awayColour, a.awayColour);
        assertSame(d.what, a.what);
        assertFalse(a.lineups);
        // The line-ups go as the line-ups, whatever kind passed them.
        d.lineups = true;
        assertEquals("lineups", HomefieldBoard.of(d, "kickoff").kind);
        assertTrue(HomefieldBoard.of(d, "kickoff").lineups);
    }

    // ---- which app shows a match alert (AlertRoute: Homefield TV's claim, a lease) ------------------------------------

    /** Homefield TV's board on over a channel playing: it claims, and every alert is offered and shown there, none here. */
    @Test public void boardOnInFrontTheLauncherShowsNothing() {
        long[] now = {1_000_000L};
        HomefieldBoard.clock = () -> now[0];
        try {
            HomefieldBoard.resetClaim();
            HomefieldBoard.claim(com.gathin.broadcast.AlertRoute.LEASE_MS, "own");
            assertTrue(HomefieldBoard.claimed());
            // Offered whichever app the launcher sees in front (its own front check may be wrong or unavailable).
            assertTrue(HomefieldBoard.offers(HomefieldBoard.claimed(), false));
            // The board's own game's goal (it says it itself, the answer "taken") and another game's (out of the board):
            // taken either way, so the launcher shows nothing: one notification per event.
            assertFalse("own game: Homefield TV's", HomefieldBoard.launcherShows(true, true));
            assertFalse("other game: Homefield TV's", HomefieldBoard.launcherShows(true, true));
            // Renewed every RENEW_MS: it holds for the whole match.
            for (int i = 0; i < 30; i++) {
                now[0] += com.gathin.broadcast.AlertRoute.RENEW_MS;
                HomefieldBoard.claim(com.gathin.broadcast.AlertRoute.LEASE_MS, "own");
                assertTrue(HomefieldBoard.claimed());
            }
        } finally {
            HomefieldBoard.resetClaim();
            HomefieldBoard.clock = android.os.SystemClock::elapsedRealtime;
        }
    }

    /** The board switched off: Homefield TV lets the claim go at once and the launcher's notifications show. */
    @Test public void boardOffTheLauncherShows() {
        long[] now = {50_000L};
        HomefieldBoard.clock = () -> now[0];
        try {
            HomefieldBoard.resetClaim();
            assertFalse("never claimed", HomefieldBoard.claimed());
            assertTrue(HomefieldBoard.launcherShows(HomefieldBoard.offers(HomefieldBoard.claimed(), false), false));
            HomefieldBoard.claim(com.gathin.broadcast.AlertRoute.LEASE_MS, null);
            assertTrue("claimed with no game on its channel too", HomefieldBoard.claimed());
            now[0] += 500L;
            HomefieldBoard.claim(0L, null);
            assertFalse(HomefieldBoard.claimed());
            assertFalse(HomefieldBoard.offers(HomefieldBoard.claimed(), false));
            assertTrue(HomefieldBoard.launcherShows(false, false));
            // An older Homefield TV with no claim, in front with its board up: offered as before.
            assertTrue(HomefieldBoard.offers(false, true));
        } finally {
            HomefieldBoard.resetClaim();
            HomefieldBoard.clock = android.os.SystemClock::elapsedRealtime;
        }
    }

    /** Homefield TV closed or crashed mid-match: no renewal, the lease runs out within seconds, the launcher resumes. */
    @Test public void aLeaseNotRenewedRunsOutAndTheLauncherResumes() {
        long[] now = {200_000L};
        HomefieldBoard.clock = () -> now[0];
        try {
            HomefieldBoard.resetClaim();
            HomefieldBoard.claim(com.gathin.broadcast.AlertRoute.LEASE_MS, "own");
            now[0] += com.gathin.broadcast.AlertRoute.LEASE_MS - 1;
            assertTrue(HomefieldBoard.claimed());
            now[0] += 1;
            assertFalse("run out by itself", HomefieldBoard.claimed());
            assertTrue(HomefieldBoard.launcherShows(HomefieldBoard.offers(HomefieldBoard.claimed(), false), false));
            // A claim asking far longer is held to the longest the launcher believes.
            HomefieldBoard.claim(10 * 60_000L, "own");
            now[0] += com.gathin.broadcast.AlertRoute.LEASE_MAX_MS;
            assertFalse(HomefieldBoard.claimed());
            // Claimed, but Homefield TV gone before it answered (no answer): the launcher shows it, never nothing.
            HomefieldBoard.claim(com.gathin.broadcast.AlertRoute.LEASE_MS, "own");
            assertTrue(HomefieldBoard.launcherShows(HomefieldBoard.offers(HomefieldBoard.claimed(), false), false));
            assertFalse(HomefieldBoard.taken(null));
        } finally {
            HomefieldBoard.resetClaim();
            HomefieldBoard.clock = android.os.SystemClock::elapsedRealtime;
        }
    }

    @Test public void theOverlaysRuleOverTiviMateIsTheSharedOne() {
        assertTrue(OverlayScope.inChannel(OverlayScope.TIVIMATE, false));
        assertFalse(OverlayScope.inChannel(OverlayScope.TIVIMATE, true));
        assertFalse(OverlayScope.inChannel(OverlayScope.HOMEFIELD, false));
        assertEquals(com.gathin.broadcast.InChannel.shows(true, true, true, false), OverlayScope.inChannel(OverlayScope.KLEVA, false));
    }
}
