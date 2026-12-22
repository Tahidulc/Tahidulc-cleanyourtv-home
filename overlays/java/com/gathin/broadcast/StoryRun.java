package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * When the story cards come (Stories), the same on Homefield TV and the phone: one at a time, never with anything else
 * of the board's out or due (its pop-ups, a goal's restart, the stats, an alert, the line-ups, a page over the picture:
 * the host's busy()), and everything as the picture has it, never ahead of it.
 *
 * <ul>
 *   <li>A goal's card ("How it happened"), REPLAY_AFTER_MS after the goal reached the picture (goal(), called as it does),
 *   once its pop-up and the quiet after it are over; the shot found in FotMob's map by its minute and scorer (left out when
 *   it is not there by REPLAY_WAIT_MS). A newer goal of the game takes the place of one still waiting.</li>
 *   <li>The live table, at most once a game, in a league: late on (75' to 85') when a side's place as it stands differs from
 *   before the game, or sooner after a second-half goal that moves a side two places or more (a little after it, behind
 *   its own card); never in the first half hour. The score is the board's as on the picture.</li>
 *   <li>The full-time card once the whistle reached the picture (fullTime()), after its pop-up; the full-time table and
 *   stats wait for it (holdsFullTime).</li>
 * </ul>
 *
 * <p>No reads of its own: the host hands it what it already has (Facts: ESPN's summary, FotMob's shared read at most once a
 * minute). Main thread; the decisions are plain, so the tests run it with a made-up host and clock.
 */
public final class StoryRun {
    /** What it asks of the app. */
    public interface Host {
        /** A card's switch (Stories.KEY_*), on unless off. */
        boolean on(String key);

        /** The board's own game on the picture (null: none). */
        String gameId();

        /** Something of the board's is out or due (a pop-up, a goal's restart, the stats, an alert, the line-ups, a page). */
        boolean busy();

        /** The picture can take a card now: the plain live picture; for the goal's and the table's, the board up too. */
        boolean room(boolean board);

        /** Where the picture is (AsSeen): its half, clock and score. */
        AsSeen.Picture picture();

        /** What the app has read for the game (null: nothing yet). */
        Facts facts();

        /** This card out now (made and shown by the app, off the main thread where it draws); false: it could not be. */
        boolean show(String kind, Object card);
    }

    /** What the app has read for its game, handed over as it is (nothing read for the cards alone). */
    public static final class Facts {
        public String gameId = "", homeId = "", awayId = "", homeName = "", awayName = "";
        /** Whether the competition has a league table (FullTimeFeed.hasTable). */
        public boolean league;
        /** ESPN's summary: its standings, its events ({minute, what, player, side, key, second player}), its figures. */
        public JSONObject standings;
        public List<String[]> events = new ArrayList<>(), stats = new ArrayList<>();
        /** The board's goals ({key, player, minute, side, kind, ESPN id}). */
        public List<String[]> goals = new ArrayList<>();
        /** FotMob's shots as given (content.shotmap.shots) and its home side's id; its player of the match {name, team, rating, id}. */
        public JSONArray shots;
        public int fmHome;
        public String[] potm;
    }

    private final Host host;
    private String game = "";
    /** The goal waiting for its card: the board's goal row, its side, when it reached the picture. */
    private String[] goalRow;
    private int goalSide;
    private long goalAt = -1;
    /** The live table: shown this game; a goal's big move waiting (when, and the line for it). */
    private boolean tableShown;
    private long bigAt = -1;
    private String bigNote = "";
    private int[] lastScore;
    private List<FullTime.Club> base;
    /** Full time: due since (-1: not), for which game. */
    private long ftAt = -1;
    private String ftGame = "";
    /** The card out now (null: none) and until when (its time, in and out). */
    private String out;
    private long outUntil;
    /** Checks only: what came out, in order. */
    public final List<String> shown = new ArrayList<>();

    public StoryRun(Host host) {
        this.host = host;
    }

    /** A goal of the board's game reached the picture (main thread): its card due half a minute on. */
    public void goal(String gameId, String[] goal, int side, long now) {
        if (gameId == null || goal == null) return;
        follow(gameId);
        goalRow = goal;
        goalSide = side;
        goalAt = now;
    }

    /** Full time reached the picture for the board's game: its card due after its pop-up. */
    public void fullTime(String gameId, long now) {
        if (gameId == null || !host.on(Stories.KEY_FT)) return;
        ftGame = gameId;
        ftAt = now;
    }

    /** Whether the full-time card for this game is due or out: the full-time table and stats wait for it. */
    public boolean holdsFullTime(String gameId, long now) {
        if (FT.equals(out) && now < outUntil) return true;
        return ftAt >= 0 && ftGame.equals(gameId) && now - ftAt <= Stories.FT_WAIT_MS && host.on(Stories.KEY_FT);
    }

    private static final String FT = Stories.FT;

    /** Whether FotMob's shared read is wanted for a card now (a goal's card or the full-time card due). */
    public boolean wantsRead() {
        return goalAt >= 0 || ftAt >= 0;
    }

    /** Whether a card is out (or being made) now. */
    public boolean out(long now) {
        return out != null && now < outUntil;
    }

    /** The card out now ("": none). */
    public String outKind(long now) {
        return out(now) ? out : "";
    }

    /** The card out went (closed with OK or Back, or its time over): the next may come. */
    public void closed() {
        out = null;
        outUntil = 0;
    }

    private void follow(String gameId) {
        if (gameId.equals(game)) return;
        game = gameId;
        goalRow = null;
        goalAt = -1;
        tableShown = false;
        bigAt = -1;
        lastScore = null;
        base = null;
    }

    /** Each second (main thread): the card whose time has come, if the picture has room for it. */
    public void tick(long now) {
        String id = host.gameId();
        if (id != null) follow(id);
        AsSeen.Picture p = host.picture();
        Facts f = host.facts();
        if (f != null && !f.gameId.equals(game)) f = null;
        watchScore(f, p, now);
        if (out(now)) return;
        out = null;
        if (host.busy()) return;
        // Full time first: the run after it waits for it.
        if (ftAt >= 0) {
            if (now - ftAt > Stories.FT_WAIT_MS || !host.on(Stories.KEY_FT)) {
                ftAt = -1;
            } else if (f != null && f.shots == null && f.potm == null && now - ftAt < Stories.FT_READ_WAIT_MS) {
                return; // FotMob's read (the man of the match) on its way: a moment for it
            } else if (host.room(false)) {
                Facts ff = f != null && f.gameId.equals(ftGame) ? f : null;
                Stories.Summary s = summary(ftGame, ff, p);
                ftAt = -1;
                if (s != null && put(Stories.FT, s, Stories.FT_MS, now)) return;
            }
            return;
        }
        if (id == null || f == null) return;
        // A goal's card.
        if (goalAt >= 0 && now - goalAt >= Stories.REPLAY_AFTER_MS) {
            if (now - goalAt > Stories.REPLAY_WAIT_MS || !host.on(Stories.KEY_REPLAY)) {
                goalAt = -1;
            } else if (host.room(true)) {
                Stories.Replay r = Stories.replay(game, goalRow, goalSide, goalSide == 2 ? f.awayName : f.homeName,
                        Stories.goals(f.shots, f.fmHome), f.events);
                if (r != null) {
                    goalAt = -1;
                    if (put(Stories.REPLAY, r, Stories.REPLAY_MS, now)) return;
                }
                // not in FotMob's map yet: tried again with its next read, until REPLAY_WAIT_MS
            }
        }
        // The live table, once a game.
        Stories.Table t = tableNow(f, p, now);
        if (t != null && host.room(true) && put(Stories.TABLE, t, Stories.TABLE_MS, now)) tableShown = true;
    }

    private boolean put(String kind, Object card, long ms, long now) {
        if (!host.show(kind, card)) return false;
        out = kind;
        // made off the main thread first (its pictures asked for): closed() when it has gone, this at the latest
        outUntil = now + ms + Stories.IN_MS + Stories.OUT_MS + Stories.MAKE_MS;
        shown.add(kind);
        return true;
    }

    /** The table before the game for the board's game (ESPN's standings, read once). */
    private List<FullTime.Club> base(Facts f) {
        if (base == null && f != null && f.standings != null) base = Stories.clubs(f.standings, f.homeId, f.awayId);
        return base;
    }

    /** A goal on the picture in the second half that moves a side two places or more: the table due a little after it. */
    private void watchScore(Facts f, AsSeen.Picture p, long now) {
        if (p == null || p.home < 0 || p.away < 0) return;
        int[] score = {p.home, p.away};
        int[] was = lastScore;
        lastScore = score;
        if (was == null || was[0] == score[0] && was[1] == score[1] || f == null || !f.league) return;
        List<FullTime.Club> b = base(f);
        int[] before = Stories.places(b, f.homeId, f.awayId, was[0], was[1]);
        int[] after = Stories.places(b, f.homeId, f.awayId, score[0], score[1]);
        if (p.period >= 2 && Stories.bigMove(before, after)) {
            bigAt = now;
            int side = score[0] > was[0] ? 1 : 2;
            String[] g = Moments.lastGoal(f.goals, side);
            int[] m = g == null || g.length < 3 ? null : Stories.minute(g[2]);
            String who = g == null || g.length < 2 ? "" : Stories.surname(Stories.stripMarks(g[1]));
            bigNote = who.isEmpty() || m == null ? "" : "after " + who + " " + (m[1] > 0 ? m[0] + "'+" + m[1] : m[0] + "'");
        }
    }

    /** The live table if now is its moment (Stories.tableDue), else null. */
    private Stories.Table tableNow(Facts f, AsSeen.Picture p, long now) {
        if (tableShown || p == null || p.state != AsSeen.PLAY || p.secs < 0 || p.home < 0 || p.away < 0) return null;
        if (!host.on(Stories.KEY_TABLE) || !f.league) return null;
        int minute = p.secs / 60;
        if (minute < Stories.NEVER_BEFORE) return null;
        List<FullTime.Club> b = base(f);
        List<FullTime.Club> now0 = Stories.asItStands(b, f.homeId, f.awayId, p.home, p.away);
        if (now0 == null) return null;
        boolean big = bigAt >= 0 && now - bigAt >= Stories.TABLE_AFTER_GOAL_MS && now - bigAt <= Stories.TABLE_GOAL_WAIT_MS;
        // a goal's own card first, while it is still to come
        if (big && goalAt >= 0 && host.on(Stories.KEY_REPLAY) && now - goalAt <= Stories.REPLAY_WAIT_MS) return null;
        String why = Stories.tableDue(true, true, false, p.period, minute, big, Stories.moved(now0, f.homeId, f.awayId));
        if (why == null) return null;
        Stories.Table t = new Stories.Table();
        t.gameId = f.gameId;
        t.homeId = f.homeId;
        t.awayId = f.awayId;
        t.rows = Stories.slice(now0, f.homeId, f.awayId);
        if (t.rows == null) return null;
        t.all = new java.util.ArrayList<>(now0);
        t.note = "goal".equals(why) && !bigNote.isEmpty() ? bigNote : minute + "'";
        return t;
    }

    /** The full-time card from what there is: the final score on the picture always, the rest when it was read. */
    static Stories.Summary summary(String gameId, Facts f, AsSeen.Picture p) {
        if (f == null) return null;
        int hs = p != null && p.home >= 0 ? p.home : -1, as = p != null && p.away >= 0 ? p.away : -1;
        if (hs < 0 || as < 0) return null;
        Stories.Summary s = new Stories.Summary();
        s.gameId = gameId;
        s.home = f.homeName;
        s.away = f.awayName;
        s.homeGoals = hs;
        s.awayGoals = as;
        s.homeScorers = Stories.scorers(f.goals, true);
        s.awayScorers = Stories.scorers(f.goals, false);
        s.figures = Stories.figures(f.stats);
        if (f.potm != null && f.potm.length >= 3 && f.potm[0] != null && !f.potm[0].isEmpty()) {
            s.motm = f.potm[0];
            s.motmHome = f.potm[1] != null && Stories.sameClub(f.potm[1], f.homeName);
            String club = s.motmHome ? f.homeName : Stories.sameClub(f.potm[1], f.awayName) ? f.awayName : f.potm[1] == null ? "" : f.potm[1];
            s.motmLine = Stories.motmLine(club, s.motm, f.goals, f.events);
            s.rating = Stories.rating(f.potm[2]);
            try {
                s.motmId = f.potm.length > 3 && f.potm[3] != null ? Integer.parseInt(f.potm[3]) : 0;
            } catch (NumberFormatException e) {
                s.motmId = 0;
            }
        }
        if (f.league && f.standings != null) {
            s.table = Stories.tableNow(Stories.clubs(f.standings, f.homeId, f.awayId), f.homeId, f.awayId, hs, as);
        }
        return s;
    }

    /** Pure: whether a stat page beside the board still shows: the table as it stands is this card's when it is on (once a game). */
    public static boolean keepStat(String name, boolean tableOn) {
        return !(tableOn && "As it stands".equals(name));
    }
}
