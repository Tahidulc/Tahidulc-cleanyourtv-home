package com.gathin.homefieldtv;

import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;

/**
 * When the scoreboard over Homefield TV's player stays (BoardLayer): a board shown for a live game stays up until the
 * game is really over (full time, confirmed by the scores, and a short grace), the channel changes to one without it,
 * or the family hides it. A read that fails or comes back empty, the guide moving on to the next programme, a match
 * finding that finds nothing or another game, or the stream reconnecting on the same channel keeps it, with what it
 * last knew. Pure, for the tests.
 */
final class BoardKeep {
    private BoardKeep() {}

    /** Full time said by one source alone (FotMob ahead of the scores) counts for hiding after this long at most. */
    static final long FT_UNCONFIRMED_MS = 15 * 60_000L;

    /**
     * Whether the board treats the channel as playing: playing, or reconnecting (a stall, a dropped stream tried again)
     * on the channel that was playing. Failed, stopped or another channel: not.
     */
    static boolean playing(int state, String key, String playedKey) {
        if (state == LiveTv.PLAYING) return true;
        return (state == LiveTv.LOADING || state == LiveTv.RETRYING) && key != null && !key.isEmpty() && key.equals(playedKey);
    }

    /**
     * Whether the game the match finding found takes the board's place: none on yet, or another game once the one on
     * is no longer live (a double-header), or chosen by hand. Nothing found never lets the game on go.
     */
    static boolean takes(Game got, Game on, boolean byHand) {
        if (got == null || got.id == null) return false;
        if (on == null || on.id == null) return true;
        return !got.id.equals(on.id) && (on.state != Game.LIVE || byHand);
    }

    /**
     * Whether full time as the board shows it (shown) starts its count to going: the scores' latest read (latest) has
     * the game over too, or one source alone has said so for FT_UNCONFIRMED_MS. Until then the board stays up with FT.
     */
    static boolean ftCounts(BoardClock.Reading shown, BoardClock.Reading latest, long unconfirmedForMs) {
        if (shown == null || shown.state != Game.POST) return false;
        return latest != null && latest.state == Game.POST || unconfirmedForMs >= FT_UNCONFIRMED_MS;
    }
}
