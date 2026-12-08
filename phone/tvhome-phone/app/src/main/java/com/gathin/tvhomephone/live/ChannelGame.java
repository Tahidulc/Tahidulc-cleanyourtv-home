package com.gathin.tvhomephone.live;

import com.gathin.tvhomephone.sports.Game;

/**
 * The game on the board belongs to the channel playing now. The info tile's reads (TileData) are kept across a change of
 * channel when the tile is not shown (a swipe, a zap with the guide panel as the overlay), so its game is only the
 * board's while the tile is for the channel playing; one left from the channel before is never shown on this one, and it
 * never stops Automatic from looking on the new channel.
 */
final class ChannelGame {
    private ChannelGame() {}

    /** Whether the tile's reads are for the channel playing now. */
    static boolean forChannel(TileData.Info info, Channel playing) {
        return info != null && info.ch != null && playing != null && info.ch.key.equals(playing.key);
    }

    /** The tile's game, only when the tile is for the channel playing; else null. */
    static Game tile(TileData.Info info, Channel playing) {
        return forChannel(info, playing) ? info.game : null;
    }

    /**
     * The board's game: the tile's for this channel; else, on Automatic, the match found on it (found is cleared on every
     * change of channel and only set for the channel playing).
     */
    static Game of(TileData.Info info, Channel playing, Game found, boolean automatic) {
        Game g = tile(info, playing);
        if (g != null) return g;
        return automatic ? found : null;
    }
}
