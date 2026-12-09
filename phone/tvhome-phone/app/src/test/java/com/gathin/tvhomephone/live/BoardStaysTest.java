package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

/**
 * The phone's board shown for a live game stays for the whole match (ChannelGame.Keep, ScoreBoard): the tile read again
 * for the guide's next programme, a read that fails or finds nothing, Automatic finding nothing, a stream reconnecting on
 * the same channel all keep it; full time confirmed by the data and its grace take it off; another channel brings its own
 * game. A replay never keeps it away for long, a page over the picture never for good, and an alert the board says
 * itself is not notified over other apps as well.
 */
public class BoardStaysTest {
    private static final Channel SPORTS = channel("x:1", "Sky Sports Main Event");
    private static final Channel OTHER = channel("x:2", "UK EVENTS 03");
    private static final long KICK = 1_800_000_000_000L;

    @Test public void aRefreshThatFailsOrComesBackEmptyKeepsTheBoard() {
        ChannelGame.Keep k = new ChannelGame.Keep();
        Game g = game("1", Game.LIVE);
        long now = KICK + 30 * 60_000L;
        assertSame(g, k.of(SPORTS, g, null, now));
        // The tile's read failed, or found no game this time: the game on stays, with what it last knew.
        assertSame(g, k.of(SPORTS, null, x -> x, now + 15_000L));
        assertSame(g, k.of(SPORTS, null, x -> null, now + 30 * 60_000L));
    }

    @Test public void aGuideTitleChangingMidMatchKeepsTheBoard() {
        ChannelGame.Keep k = new ChannelGame.Keep();
        Game g = game("1", Game.LIVE);
        long now = KICK + 100 * 60_000L;
        TileData.Info live = tile(SPORTS, g);
        assertSame(g, k.of(SPORTS, ChannelGame.of(live, SPORTS, null, false), x -> x, now));
        // "Live: Arsenal v Chelsea" ends in the guide while the match runs on: the post-match show's tile has no game...
        TileData.Info after = tile(SPORTS, null);
        assertSame(g, k.of(SPORTS, ChannelGame.of(after, SPORTS, null, false), x -> x, now + 60_000L));
        // ...or the next programme names the next match: the one in play stays until it is over.
        Game next = game("2", Game.PRE);
        assertSame(g, k.of(SPORTS, ChannelGame.of(tile(SPORTS, next), SPORTS, null, false), x -> x, now + 120_000L));
        assertEquals("", k.letGo);
    }

    @Test public void aStreamReconnectOnTheSameChannelKeepsTheBoard() {
        ChannelGame.Keep k = new ChannelGame.Keep();
        Game g = game("1", Game.LIVE);
        long now = KICK + 50 * 60_000L;
        k.of(SPORTS, g, x -> x, now);
        // The same channel played again (a reconnect: the same key, the tile read afresh with nothing yet).
        Channel again = channel("x:1", "Sky Sports Main Event");
        assertSame(g, k.of(again, null, x -> x, now + 5_000L));
    }

    @Test public void fullTimeHidesTheBoardAfterTheGrace() {
        ChannelGame.Keep k = new ChannelGame.Keep();
        Game g = game("1", Game.LIVE);
        long now = KICK + 115 * 60_000L;
        k.of(SPORTS, g, x -> x, now);
        Game over = game("1", Game.POST);
        // Over on the picture: kept a little (the board's own full time first), then let go.
        assertSame(g, k.of(SPORTS, null, x -> over, now));
        assertSame(g, k.of(SPORTS, null, x -> over, now + ChannelGame.AFTER_FT_MS - 1));
        assertNull(k.of(SPORTS, null, x -> over, now + ChannelGame.AFTER_FT_MS));
        assertEquals("full time, its grace over", k.letGo);
        // The board's own full time: away only once the data has it too.
        Game latest = game("1", Game.LIVE);
        assertFalse(ScoreBoard.ftConfirmed(latest, "1", 60_000L));
        assertFalse(ScoreBoard.ftConfirmed(null, "1", 60_000L));
        assertTrue(ScoreBoard.ftConfirmed(game("1", Game.POST), "1", 60_000L));
        assertFalse(ScoreBoard.ftConfirmed(game("2", Game.POST), "1", 60_000L));
        assertTrue(ScoreBoard.ftConfirmed(latest, "1", ScoreBoard.FT_UNCONFIRMED_MS));
        // Never seen over at all: gone long after the kick-off.
        assertNotNull(ChannelGame.stays(g, Game.LIVE, -1, KICK + ChannelGame.MOST_MS + 1));
        assertNull(ChannelGame.stays(g, Game.LIVE, -1, KICK + 3 * 3_600_000L));
    }

    @Test public void aChannelChangeToAnotherGameUpdatesIt() {
        ChannelGame.Keep k = new ChannelGame.Keep();
        Game g = game("1", Game.LIVE), other = game("2", Game.LIVE);
        long now = KICK + 20 * 60_000L;
        k.of(SPORTS, g, x -> x, now);
        // Another channel: nothing kept from the one before, its own game on the board.
        assertNull(k.of(OTHER, null, x -> x, now + 1_000L));
        assertEquals("another channel", k.letGo);
        assertSame(other, k.of(OTHER, other, x -> x, now + 2_000L));
        // The same channel's next game once the one on is over (a double-header).
        ChannelGame.Keep d = new ChannelGame.Keep();
        d.of(SPORTS, g, x -> x, now);
        Game next = game("3", Game.PRE);
        assertSame(next, d.of(SPORTS, next, x -> game("1", Game.POST), now + 1_000L));
    }

    @Test public void aReplayNeverKeepsTheBoardAwayLong() {
        assertTrue(ScoreBoard.REPLAY_MOST_MS <= 120_000L);
    }

    @Test public void theBoardComesBackOnceAPageOverThePictureHasGone() throws Exception {
        String board = source("ScoreBoard.java"), overlay = source("ScoreOverlay.java"), intro = source("PlayerIntro.java");
        // Each tick: put out of the way by a page, back by itself once none is up.
        assertTrue(board.contains("if (view.getAlpha() < 1f && !pageUp.getAsBoolean()) {"));
        assertTrue(overlay.contains("board.pageUp(intro::hidesBoardNow);"));
        // One page at a time: one still up is taken down first, so its going is said (and the board brought back).
        assertTrue(intro.contains("if (was != null && was != v && !was.isOver()) was.stop();"));
    }

    @Test public void anAlertTheBoardSaysIsNotNotifiedOverOtherAppsToo() {
        long now = KICK + 60 * 60_000L;
        // The board showed the match a moment ago (away now for its own goal pop-up, say): it says it.
        assertTrue(ScoreBoard.saysItself(now - 20_000L, now, true));
        // Its drops of that kind switched off, never shown, or long ago: the notification as ever.
        assertFalse(ScoreBoard.saysItself(now - 20_000L, now, false));
        assertFalse(ScoreBoard.saysItself(null, now, true));
        assertFalse(ScoreBoard.saysItself(now - ScoreBoard.SHOWING_MS - 1, now, true));
        // Keyed by the match: another match's goal still notifies.
        ScoreBoard.SHOWING.clear();
        ScoreBoard.SHOWING.put("1", now);
        assertNotNull(ScoreBoard.SHOWING.get("1"));
        assertNull(ScoreBoard.SHOWING.get("2"));
        ScoreBoard.SHOWING.clear();
    }

    private static TileData.Info tile(Channel ch, Game g) {
        TileData.Info i = new TileData.Info();
        i.ch = ch;
        i.game = g;
        i.enriched = true;
        return i;
    }

    private static Channel channel(String key, String name) {
        return new Channel(key, name, "UK | Sports", "", "http://provider.invalid/live/1.ts", "", null, null, 0);
    }

    private static Game game(String id, int state) {
        Game g = new Game();
        g.id = id;
        g.homeName = "Arsenal";
        g.awayName = "Chelsea";
        g.state = state;
        g.kickoff = KICK;
        return g;
    }

    private static String source(String name) throws Exception {
        java.io.File f = new java.io.File("src/main/java/com/gathin/tvhomephone/live/" + name);
        if (!f.exists()) f = new java.io.File("app/src/main/java/com/gathin/tvhomephone/live/" + name);
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }
}
