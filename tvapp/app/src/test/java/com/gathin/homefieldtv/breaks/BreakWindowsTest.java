package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** When a break intro may play: the build-up, half time and full time, in the picture's time; never in play. */
public class BreakWindowsTest {
    private static final long MIN = 60_000L;
    private static final long KO = 1_800_000_000_000L;
    /** The channel's picture a minute behind live. */
    private static final long DELAY = MIN;

    private static BreakWindows.Seen board(int state, boolean halftime, long ftAt) {
        return new BreakWindows.Seen("g1", "eng.1", "English Premier League", KO, state, halftime, ftAt);
    }

    private static BreakWindows.Open at(BreakWindows w, BreakWindows.Seen b, long pictureNow) {
        return w.at(b, null, pictureNow + DELAY, pictureNow);
    }

    @Test public void theBuildUpIsTheNinetyMinutesBeforeKickOffOnThePicture() {
        BreakWindows w = new BreakWindows();
        assertEquals(BreakWindows.NONE, at(w, board(Game.PRE, false, -1), KO - 91 * MIN).which);
        BreakWindows.Open o = at(w, board(Game.PRE, false, -1), KO - 90 * MIN);
        assertEquals(BreakWindows.BUILD_UP, o.which);
        assertEquals("pl", o.key);
        assertEquals("g1", o.gameId);
        assertEquals(BreakWindows.BUILD_UP, at(w, board(Game.PRE, false, -1), KO - MIN).which);
        // not read yet, the kick-off still to come on the picture
        assertEquals(BreakWindows.BUILD_UP, at(w, board(BreakWindows.UNREAD, false, -1), KO - 10 * MIN).which);
        // the kick-off late: the build-up goes on until the match is read as started
        assertEquals(BreakWindows.BUILD_UP, at(w, board(Game.PRE, false, -1), KO + 5 * MIN).which);
        // but not for ever (put off, or the scores stuck)
        assertEquals(BreakWindows.NONE, at(w, board(Game.PRE, false, -1), KO + 31 * MIN).which);
    }

    @Test public void thePicturesTimeNotTheWallClocks() {
        BreakWindows w = new BreakWindows();
        // the wall clock past kick-off, the picture (ten minutes behind) not: still the build-up
        BreakWindows.Open o = w.at(board(BreakWindows.UNREAD, false, -1), null, KO + 5 * MIN, KO - 5 * MIN);
        assertEquals(BreakWindows.BUILD_UP, o.which);
        // and the build-up opens by the picture's time too
        assertEquals(BreakWindows.NONE, w.at(board(Game.PRE, false, -1), null, KO - 85 * MIN, KO - 95 * MIN).which);
    }

    @Test public void neverInPlay() {
        BreakWindows w = new BreakWindows();
        assertEquals(BreakWindows.NONE, at(w, board(Game.LIVE, false, -1), KO + 20 * MIN).which);
        assertEquals(BreakWindows.NONE, at(w, board(Game.LIVE, false, -1), KO + 80 * MIN).which);
        // the reading not there, the kick-off gone by on the picture: not known, so not open
        assertEquals(BreakWindows.NONE, at(w, board(BreakWindows.UNREAD, false, -1), KO + 2 * MIN).which);
    }

    @Test public void halfTimeFromItsWhistleShownUntilTheSecondHalf() {
        BreakWindows w = new BreakWindows();
        assertEquals(BreakWindows.NONE, at(w, board(Game.LIVE, false, -1), KO + 47 * MIN).which);
        assertEquals(BreakWindows.HALF_TIME, at(w, board(Game.LIVE, true, -1), KO + 48 * MIN).which);
        assertEquals(BreakWindows.HALF_TIME, at(w, board(Game.LIVE, true, -1), KO + 62 * MIN).which);
        assertEquals(BreakWindows.NONE, at(w, board(Game.LIVE, false, -1), KO + 64 * MIN).which);
    }

    @Test public void fullTimeFromItsWhistleShownForFortyFiveMinutes() {
        BreakWindows w = new BreakWindows();
        long ft = KO + 112 * MIN;
        // the scores say full time but the board hasn't confirmed it yet
        assertEquals(BreakWindows.NONE, w.at(board(Game.POST, false, -1), null, ft, ft - DELAY).which);
        assertEquals(BreakWindows.FULL_TIME, w.at(board(Game.POST, false, ft), null, ft, ft - DELAY).which);
        assertEquals(BreakWindows.FULL_TIME, w.at(board(Game.POST, false, ft), null, ft + 44 * MIN, ft + 43 * MIN).which);
        assertEquals(BreakWindows.NONE, w.at(board(Game.POST, false, ft), null, ft + 45 * MIN, ft + 44 * MIN).which);
    }

    @Test public void fullTimeIsRememberedAfterTheBoardLetsTheGameGo() {
        BreakWindows w = new BreakWindows();
        long ft = KO + 112 * MIN;
        w.at(board(Game.POST, false, ft), null, ft, ft - DELAY);
        BreakWindows.Open o = w.at(null, null, ft + 20 * MIN, ft + 19 * MIN);
        assertEquals(BreakWindows.FULL_TIME, o.which);
        assertEquals("pl", o.key);
        assertEquals("g1", o.gameId);
        assertEquals(BreakWindows.NONE, w.at(null, null, ft + 46 * MIN, ft + 45 * MIN).which);
        // another channel: nothing remembered
        w.at(board(Game.POST, false, ft), null, ft, ft - DELAY);
        w.reset();
        assertEquals(BreakWindows.NONE, w.at(null, null, ft + 20 * MIN, ft + 19 * MIN).which);
    }

    @Test public void theBuildUpBeforeTheBoardHasTheGame() {
        BreakWindows w = new BreakWindows();
        Game g = game("g2", "uefa.champions", "UEFA Champions League", KO);
        BreakWindows.Open o = w.at(null, g, KO - 59 * MIN, KO - 60 * MIN);
        assertEquals(BreakWindows.BUILD_UP, o.which);
        assertEquals("ucl", o.key);
        assertEquals(BreakWindows.NONE, w.at(null, g, KO - 99 * MIN, KO - 100 * MIN).which);
        assertEquals(BreakWindows.NONE, w.at(null, null, KO - 59 * MIN, KO - 60 * MIN).which);
    }

    @Test public void aCompetitionWithNoIntroOpensTheWindowWithNoKey() {
        BreakWindows w = new BreakWindows();
        BreakWindows.Seen b = new BreakWindows.Seen("g3", "fra.1", "French Ligue 1", KO, Game.LIVE, true, -1);
        BreakWindows.Open o = at(w, b, KO + 50 * MIN);
        assertTrue(o.open());
        assertNull(o.key);
    }

    @Test public void todaysGamesKickingOffWithinTheBuildUp() {
        Game soon = game("a", "eng.1", "", KO), later = game("b", "eng.1", "", KO + 120 * MIN), started = game("c", "eng.1", "", KO - MIN);
        started.state = Game.LIVE;
        List<Game> found = BreakWindows.soon(Arrays.asList(soon, later, started, null), KO - 30 * MIN);
        assertEquals(1, found.size());
        assertEquals("a", found.get(0).id);
        assertTrue(BreakWindows.soon(null, KO).isEmpty());
        assertFalse(BreakWindows.soon(Arrays.asList(soon), KO - 30 * MIN).isEmpty());
    }

    private static Game game(String id, String slug, String name, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = slug;
        g.leagueName = name;
        g.league = name;
        g.kickoff = kickoff;
        g.state = Game.PRE;
        return g;
    }
}
