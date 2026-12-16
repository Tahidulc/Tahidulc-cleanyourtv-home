package com.gathin.homefieldtv.breaks;

import com.gathin.homefieldtv.sports.Game;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure: when a break intro may play (BreakIntros), all in the picture's time (the board's clock follows the picture, so
 * a channel behind live has its half time later too): the build-up, from 90 minutes before kick-off until the kick-off
 * shows; half time, from the whistle shown until the second half starts; full time, from the whistle shown until 45
 * minutes after. Never in play. The board picks a game up only 25 minutes before kick-off, so before that the build-up
 * is the game found for the channel by its own quiet look (soon); and it lets a game go ten minutes after full time, so
 * full time is remembered here (for the channel it was seen on) for its 45 minutes.
 */
public final class BreakWindows {
    /** The windows. */
    public static final int NONE = 0, BUILD_UP = 1, HALF_TIME = 2, FULL_TIME = 3;
    /** The build-up's start before kick-off, full time's length after the whistle. */
    public static final long BUILD_UP_MS = 90 * 60_000L, AFTER_FT_MS = 45 * 60_000L;
    /** A kick-off this long past with the match still not read as started (put off, or its scores stuck): no build-up. */
    public static final long LATE_MS = 30 * 60_000L;
    /** The reading's state when there is none yet (else Game.PRE, LIVE or POST). */
    public static final int UNREAD = -1;

    /** The board's game as the picture has it, each second (BoardLayer.show). */
    public static final class Seen {
        public final String id, slug, comp;
        public final long kickoff;
        /** The reading's state (Game.PRE, LIVE or POST; UNREAD before the first), half time shown. */
        public final int state;
        public final boolean halftime;
        /** When full time counted on the board (wall clock, ms; -1 before): BoardLayer's ftSince. */
        public final long ftAt;

        public Seen(String id, String slug, String comp, long kickoff, int state, boolean halftime, long ftAt) {
            this.id = id;
            this.slug = slug;
            this.comp = comp;
            this.kickoff = kickoff;
            this.state = state;
            this.halftime = halftime;
            this.ftAt = ftAt;
        }
    }

    /** The window open now: which, for which game and competition (key null: one with no intro of its own). */
    public static final class Open {
        public final int which;
        public final String gameId, key;
        /** In words, for the log. */
        public final String why;

        Open(int which, String gameId, String key, String why) {
            this.which = which;
            this.gameId = gameId;
            this.key = key;
            this.why = why;
        }

        public boolean open() {
            return which != NONE;
        }

        /** The same window as another (the same game's same break). */
        public boolean same(Open o) {
            return o != null && o.which == which && eq(o.gameId, gameId);
        }
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** A window's name. */
    public static String name(int which) {
        switch (which) {
            case BUILD_UP: return "build-up";
            case HALF_TIME: return "half time";
            case FULL_TIME: return "full time";
            default: return "none";
        }
    }

    // Full time remembered after the board lets its game go: the game, its intro's name, when its whistle counted.
    private String ftGame, ftKey;
    private long ftAt = -1;

    /** Another channel: nothing remembered goes with it. */
    public void reset() {
        ftGame = ftKey = null;
        ftAt = -1;
    }

    /**
     * The window open now: board the board's game as the picture has it (null: none on the channel); soon the game kicking
     * off within the build-up found for the channel (null: none); now the wall clock, pictureNow the picture's time (now
     * less the channel's delay).
     */
    public Open at(Seen board, Game soon, long now, long pictureNow) {
        if (board != null) {
            String key = IntroKeys.of(board.slug, board.comp);
            if (board.state == Game.POST) {
                if (board.ftAt >= 0) {
                    ftGame = board.id;
                    ftKey = key;
                    ftAt = board.ftAt;
                    if (now - board.ftAt < AFTER_FT_MS) return new Open(FULL_TIME, board.id, key, "full time shown");
                    return new Open(NONE, board.id, key, "over 45 minutes after full time");
                }
                return new Open(NONE, board.id, key, "full time not yet confirmed");
            }
            if (board.halftime) return new Open(HALF_TIME, board.id, key, "half time shown");
            if (board.state == Game.LIVE) return new Open(NONE, board.id, key, "in play");
            // Before kick-off on the picture (or not read yet, while the kick-off is still to come).
            if (board.kickoff > 0 && (board.state == Game.PRE || pictureNow < board.kickoff)) {
                if (pictureNow >= board.kickoff + LATE_MS) return new Open(NONE, board.id, key, "the kick-off long past, the match not read as started");
                if (pictureNow >= board.kickoff - BUILD_UP_MS) return new Open(BUILD_UP, board.id, key, "the build-up");
                return new Open(NONE, board.id, key, "over 90 minutes before kick-off");
            }
            return new Open(NONE, board.id, key, "the match's state not read yet");
        }
        if (ftGame != null && ftAt >= 0) {
            if (now - ftAt < AFTER_FT_MS) return new Open(FULL_TIME, ftGame, ftKey, "full time shown (the board has let the game go)");
            reset();
        }
        if (soon != null && soon.kickoff > 0 && pictureNow < soon.kickoff && pictureNow >= soon.kickoff - BUILD_UP_MS) {
            return new Open(BUILD_UP, soon.id, IntroKeys.of(soon.slug, full(soon.leagueName, soon.league)),
                    "the build-up (found before the board picks the game up)");
        }
        return new Open(NONE, null, null, "no match on the channel");
    }

    /** Pure: today's games not yet started that kick off within the build-up of now (the picture's time). */
    public static List<Game> soon(List<Game> games, long pictureNow) {
        List<Game> out = new ArrayList<>();
        if (games == null) return out;
        for (Game g : games) {
            if (g == null || g.id == null || g.state != Game.PRE || g.kickoff <= 0) continue;
            if (g.kickoff > pictureNow && g.kickoff - pictureNow <= BUILD_UP_MS) out.add(g);
        }
        return out;
    }

    private static String full(String a, String b) {
        return a != null && !a.isEmpty() ? a : b == null ? "" : b;
    }
}
