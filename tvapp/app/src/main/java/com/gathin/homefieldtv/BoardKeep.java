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
     * How long after the last pop-up or page went (or after the board went away for one, if none was ever seen) the board
     * may still be away for it: past this, with nothing up, it is put back by force (BoardLayer.keepBoard).
     */
    static final long BACK_GRACE_MS = 1_500L;
    /** A pop-up or the line-ups still being made counts as up for this long at most (its making never ending, say). */
    static final long MAKING_MS = 12_000L;

    /**
     * Pure: why the board must be put back by force now, or null. awayAt: when it went away for a moment's pop-up, the
     * strap, a page or a goal (-1: it hasn't, or it is back since); pageSeenAt: when a pop-up or page was last up (-1:
     * none); pageUp: one is up now (or being made, or the goal's pop-up is due now); wanted: the board's own reasons
     * want it up (playing, plain picture, a game in play or before kick-off, switched on, not being moved); there: it is
     * up, visible, not closing, at alpha 1 and its own size. All in uptime ms.
     */
    static String forceBack(long awayAt, long pageSeenAt, long now, boolean pageUp, boolean wanted, boolean there) {
        if (awayAt < 0 || there || pageUp || !wanted) return null;
        long from = Math.max(awayAt, pageSeenAt);
        if (now - from < BACK_GRACE_MS) return null;
        return "away for a pop-up " + (now - awayAt) / 1000 + " s, nothing up for " + (now - from) + " ms";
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
