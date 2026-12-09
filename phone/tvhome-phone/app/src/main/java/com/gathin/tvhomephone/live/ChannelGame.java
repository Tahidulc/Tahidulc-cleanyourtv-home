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

    /** A game kept on with nothing to say it is over goes after this long from its kick-off at most (a stale read). */
    static final long MOST_MS = 4 * 3_600_000L;
    /** Full time on the board: the game kept this long after (the board's own full time, a little under a minute, first). */
    static final long AFTER_FT_MS = 3 * 60_000L;

    /**
     * The board's game kept on the channel it was found for, so a board shown for a live game stays for the whole match:
     * the tile read again for the next programme in the guide ("Live: X v Y" moving on to the post-match show while the
     * match runs on), a read that failed or found nothing, Automatic's look finding nothing, none of them take it off.
     * It goes when the channel changes, when another game is the channel's, or once the game is over on the picture
     * (full time, and AFTER_FT_MS); one never seen over goes MOST_MS after its kick-off. One per player, main thread.
     */
    static final class Keep {
        private String key;
        private Game kept;
        private long overSince = -1;
        /** Why it was let go last ("" while kept, or none kept), for the board's log. */
        String letGo = "";

        /**
         * The board's game now on the channel playing: now's (the tile's, else Automatic's) when there is one, else the
         * one kept for this channel while it is not over. screen gives the game as the picture shows it (its state at
         * full time), or null for none.
         */
        Game of(Channel playing, Game now, java.util.function.UnaryOperator<Game> screen, long at) {
            String k = playing == null ? null : playing.key;
            if (k == null || !k.equals(key)) {
                // Another channel (or none): nothing kept from the one before.
                key = k;
                if (kept != null) letGo = "another channel";
                kept = null;
                overSince = -1;
            }
            if (k == null) return now;
            Game seen = kept == null ? null : screen == null ? null : screen.apply(kept);
            if (seen == null) seen = kept;
            if (now != null && now.id != null) {
                // Another game in the tile on the same channel (the guide's next programme naming the next match) takes
                // over only once the one on is no longer in play, as a double-header does on the TV.
                if (kept != null && !now.id.equals(kept.id) && seen.state == Game.LIVE && stays(kept, Game.LIVE, -1, at) == null) {
                    return kept;
                }
                if (kept == null || !now.id.equals(kept.id)) overSince = -1;
                kept = now;
                letGo = "";
                return now;
            }
            if (kept == null) return now;
            if (seen.state == Game.POST) {
                if (overSince < 0) overSince = at;
            } else {
                overSince = -1;
            }
            String why = stays(kept, seen.state, overSince, at);
            if (why == null) return kept;
            letGo = why;
            kept = null;
            overSince = -1;
            return now;
        }

        /** The game kept (null: none). */
        Game kept() {
            return kept;
        }
    }

    /**
     * Pure: why a kept game goes now (null: it stays): kept, its state as the picture shows it, since when it has been
     * over there (-1: not), now.
     */
    static String stays(Game kept, int state, long overSince, long now) {
        if (kept == null) return "none";
        if (state == Game.POST && overSince >= 0 && now - overSince >= AFTER_FT_MS) return "full time, its grace over";
        if (kept.kickoff > 0 && now - kept.kickoff > MOST_MS) return "kick-off long past with no full time seen";
        return null;
    }
}
