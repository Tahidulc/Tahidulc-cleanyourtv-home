package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

/**
 * The board's game follows the channel playing (ChannelGame): a swipe from a match to another channel left the tile's
 * reads of the first channel in place, so the board kept the old game and Automatic never looked on the new channel.
 */
public class ChannelGameTest {
    private static final Channel SPORTS = channel("x:1", "Sky Sports Main Event");
    private static final Channel EVENTS = channel("x:2", "UK EVENTS 03");

    @Test
    public void theTilesGameIsTheBoardsOnlyOnItsOwnChannel() {
        Game villa = game("1", "Aston Villa", "Paris Saint-Germain");
        TileData.Info tile = tile(SPORTS, villa);
        assertSame(villa, ChannelGame.of(tile, SPORTS, null, false));
        assertSame(villa, ChannelGame.of(tile, SPORTS, null, true));
        // Swiped to another channel: the old tile's game is not this channel's, on Ask or on Automatic.
        assertNull(ChannelGame.of(tile, EVENTS, null, false));
        assertNull(ChannelGame.of(tile, EVENTS, null, true));
        assertNull(ChannelGame.tile(tile, EVENTS));
    }

    @Test
    public void automaticFindsTheNewChannelsGameDespiteTheOldTile() {
        Game villa = game("1", "Aston Villa", "Paris Saint-Germain");
        Game united = game("2", "Man United", "RB Leipzig");
        TileData.Info old = tile(SPORTS, villa);
        // The old tile no longer stops a look on the new channel (lookForMatch asks ChannelGame.tile)...
        assertNull(ChannelGame.tile(old, EVENTS));
        // ...and what Automatic finds there is the board's game, not the old tile's.
        assertSame(united, ChannelGame.of(old, EVENTS, united, true));
        // Ask: nothing found by itself is shown.
        assertNull(ChannelGame.of(old, EVENTS, united, false));
    }

    @Test
    public void theNewChannelsTileGameWinsOverOneFound() {
        Game united = game("2", "Man United", "RB Leipzig");
        Game other = game("3", "West Ham", "Middlesbrough");
        assertSame(united, ChannelGame.of(tile(EVENTS, united), EVENTS, other, true));
        // A tile for the channel but without a game: Automatic's find.
        assertSame(other, ChannelGame.of(tile(EVENTS, null), EVENTS, other, true));
    }

    @Test
    public void noTileOrNoChannel() {
        Game g = game("1", "Arsenal", "Chelsea");
        assertNull(ChannelGame.of(null, SPORTS, null, true));
        assertSame(g, ChannelGame.of(null, SPORTS, g, true));
        assertFalse(ChannelGame.forChannel(tile(SPORTS, g), null));
        assertFalse(ChannelGame.forChannel(new TileData.Info(), SPORTS));
        assertTrue(ChannelGame.forChannel(tile(channel("x:1", "renamed"), g), SPORTS));
    }

    @Test
    public void thePlayerAsksChannelGameAndReadsTheTileOnEveryChange() throws Exception {
        String src = source("PlayerActivity.java");
        // No game taken from the tile without checking its channel.
        assertFalse(src.contains("info.game"));
        // A change of channel without the tile drawn still reads the new channel's tile (its game for the board).
        int watch = src.indexOf("private void watch(Channel ch)");
        int end = src.indexOf("private void readTileQuietly()", watch);
        assertTrue(watch > 0 && end > watch);
        String body = src.substring(watch, end);
        assertTrue(body.contains("if (!same && !ChannelGame.forChannel(info, ch)) readTileQuietly();"));
        assertTrue(body.indexOf("readTileQuietly();") < body.lastIndexOf("lookForMatch();"));
        assertEquals(1, count(src, "return ChannelGame.of(info, cur, found,"));
    }

    private static int count(String s, String part) {
        int n = 0;
        for (int i = s.indexOf(part); i >= 0; i = s.indexOf(part, i + 1)) n++;
        return n;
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

    private static Game game(String id, String home, String away) {
        Game g = new Game();
        g.id = id;
        g.homeName = home;
        g.awayName = away;
        g.homeFull = home;
        g.awayFull = away;
        g.state = Game.LIVE;
        return g;
    }

    private static String source(String name) throws Exception {
        java.io.File f = new java.io.File("src/main/java/com/gathin/tvhomephone/live/" + name);
        if (!f.exists()) f = new java.io.File("app/src/main/java/com/gathin/tvhomephone/live/" + name);
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }
}
