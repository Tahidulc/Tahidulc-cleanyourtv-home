package com.gathin.broadcast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The match centre in time with the picture the family is watching, not with the feed: the same on the TV and the phone.
 * The feed (MatchFeed) runs ahead of a playlist's picture by the channel's delay (InStep on the TV, LiveAlerts on the
 * phone: the scoreboard's own, set by "It's just happened", measured off the channel's scoreboard or nudged), so
 * everything it brings is held here and let out as the picture gets there:
 *
 * <ul>
 * <li>an event (a goal, a card, a substitution, VAR, half time, full time) when its moment reaches the picture: the wall
 * clock it happened at, plus the feed's own lag (learned from the events seen coming in: when each came against when it
 * happened, PictureSync.lag), plus the channel's delay; never later than the scoreboard lets it out (when it came, plus
 * the delay). Without a wall clock, when it came plus the delay. With the channel's own clock read off the picture (the
 * phone's), the picture's moment is that clock itself: the half's start on the wall clock and the seconds it shows;</li>
 * <li>the stats as the picture reaches each read of them (when it came, plus the delay), and never a read with more goals
 * than the picture has shown;</li>
 * <li>the clock, counting on smoothly from the half's start on the wall clock as the picture is at it (else from the
 * scores' last clock), standing still at half time and full time as they reach the picture, past the half's end through
 * the minutes added (their +N beside it once the half's 45 or 90 is up), and held at MatchEnd's cap when no source says the
 * half is over;</li>
 * <li>a goal taken back (gone from the feed) as the picture reaches the decision; once out, an event stays out however
 * the delay is nudged, so nothing flickers.</li>
 * </ul>
 *
 * <p>Nothing is ever shown before the picture shows it: the score is the goals the picture has reached (or, as the
 * scoreboard does, the scores' read OVERDUE_MS past the delay), and nothing the feed has next is let out early. Pure,
 * one game at a time, on one thread: the tests replay a game through it.
 */
public final class PictureSync {
    /** What the picture shows: before kick-off, play, a break (half time, before extra time), full time. */
    public static final int PRE = 0, PLAY = 1, BREAK = 2, OVER = 3;
    /** The feed's lag taken until one is learned (ESPN's events come 10 s to half a minute after they happen), and its most. */
    public static final long DEFAULT_LAG_MS = 30_000L, LAG_MOST_MS = 120_000L;
    /** How many of the lags seen are kept (their middle one is taken). */
    static final int LAG_SAMPLES = 9;
    /** Two reads further apart than this (the phone asleep, the network gone) teach no lag. */
    static final long GAP_MS = 60_000L;
    /** The channel's delay, at most (InStep.MAX_DELAY_S, LiveAlerts' too); a nudge's step. */
    public static final long MAX_DELAY_MS = 180_000L, STEP_MS = 5_000L;
    /** The channel's clock read off the picture stands for the picture's moment this long after it was read. */
    public static final long CLOCK_FRESH_MS = 5_000L;
    /** The scores' read of a goal this far past the delay is shown even when the events don't have it (OnScreen's rule). */
    public static final long OVERDUE_MS = 30_000L;

    /** An event as held: when it first came, whether it came while watched (its lag learned), when it went from the feed. */
    static final class Held {
        MatchFeed.Event e;
        long firstSeen, goneAt = -1, shownAt = -1;
        int order;
    }

    /** A read of the stats, or of the status: when it came, and its score then. */
    static final class Snap {
        final long at;
        final Map<String, String[]> stats;
        final int home, away, phase, period;
        final double clock;
        final String state;

        Snap(long at, MatchFeed.Summary s) {
            this.at = at;
            this.stats = s.stats.isEmpty() ? null : new LinkedHashMap<>(s.stats);
            this.home = s.homeScore;
            this.away = s.awayScore;
            this.phase = s.phase;
            this.period = s.period;
            this.clock = s.clock;
            this.state = s.state == null ? "" : s.state;
        }
    }

    /** One line of the timeline: the event, and the score once it had happened. */
    public static final class Line {
        public final MatchFeed.Event e;
        public final int home, away;

        Line(MatchFeed.Event e, int home, int away) {
            this.e = e;
            this.home = home;
            this.away = away;
        }
    }

    /** What the match centre shows now. */
    public static final class Shown {
        public int phase = PRE, period;
        /** The clock as shown ("47:23"; "HT", "FT"; "" before kick-off), the minutes added beside it ("+5", ""). */
        public String clock = "", added = "";
        /** The clock in seconds while it runs (-1 otherwise). */
        public double secs = -1;
        /** The score as the picture has it. */
        public int home, away;
        /** The timeline, newest first: what happened and each half's end, as the picture has reached them. */
        public final List<Line> lines = new ArrayList<>();
        /** The stats as the picture has reached them (null: not yet; statsInMs until the first read gets there). */
        public Map<String, String[]> stats;
        public long statsInMs;
        /** The channel's delay; how far the picture is behind the real game; whether its own clock sets the moment. */
        public long delayMs, behindMs;
        public boolean exact;
    }

    private String game = "";
    private long delayMs;
    private final Map<String, Held> held = new LinkedHashMap<>();
    private final ArrayDeque<Snap> snaps = new ArrayDeque<>();
    private final List<Long> lags = new ArrayList<>();
    private long lastReadAt = -1;
    private int order;
    private MatchFeed.Summary latest;
    /** The channel's clock read off the picture: its half, seconds, standing still, when (-1 none). */
    private int clockPeriod;
    private double clockSecs;
    private boolean clockStill;
    private long clockAt = -1;

    /** Everything forgotten for another game (or none). */
    public void reset(String gameId) {
        game = gameId == null ? "" : gameId;
        held.clear();
        snaps.clear();
        lags.clear();
        lastReadAt = -1;
        latest = null;
        clockAt = -1;
        order = 0;
    }

    public String game() {
        return game;
    }

    /** The channel's delay behind the scores, as the scoreboard has it (ms). */
    public void delay(long ms) {
        delayMs = Math.max(0, Math.min(MAX_DELAY_MS, ms));
    }

    public long delay() {
        return delayMs;
    }

    /** Pure: a delay nudged a step (+1 later, -1 sooner), in whole seconds, kept from 0 to the most a channel is set. */
    public static long nudged(long delayMs, int steps) {
        long s = Math.round(delayMs / 1000.0) * 1000L + steps * STEP_MS;
        return Math.max(0, Math.min(MAX_DELAY_MS, s));
    }

    /** The delay nudged (as the app keeps it for the channel); the new delay. */
    public long nudge(int steps) {
        delayMs = nudged(delayMs, steps);
        return delayMs;
    }

    /** The feed's lag as learned (the middle of the last ones seen), else DEFAULT_LAG_MS. */
    public long lag() {
        if (lags.isEmpty()) return DEFAULT_LAG_MS;
        List<Long> v = new ArrayList<>(lags);
        Collections.sort(v);
        return Math.min(LAG_MOST_MS, v.get(v.size() / 2));
    }

    /** Whether a lag has been learned from events coming in while watched. */
    public boolean lagLearned() {
        return !lags.isEmpty();
    }

    /**
     * The channel's own clock read off the picture (the phone's ChannelReader, through OnScreen): it showed secs in its
     * half, standing still or running, at at. While fresh it sets the picture's moment itself.
     */
    public void pictureClock(int period, double secs, boolean still, long at) {
        clockPeriod = period;
        clockSecs = secs;
        clockStill = still;
        clockAt = at;
    }

    /** A read of the game's summary as it came at at. */
    public void read(MatchFeed.Summary s, long at) {
        if (s == null) return;
        if (!s.gameId.equals(game)) reset(s.gameId);
        boolean first = lastReadAt < 0;
        java.util.Set<String> now = new java.util.HashSet<>();
        for (MatchFeed.Event e : s.events) {
            now.add(e.id);
            Held h = held.get(e.id);
            if (h == null) {
                h = new Held();
                h.firstSeen = at;
                h.order = order++;
                held.put(e.id, h);
                if (!first && e.wall > 0) learn(e.wall, lastReadAt, at);
            }
            h.e = e;
            h.goneAt = -1;
        }
        for (Held h : held.values()) if (!now.contains(h.e.id) && h.goneAt < 0) h.goneAt = at;
        snaps.addLast(new Snap(at, s));
        while (snaps.size() > 120) snaps.removeFirst();
        latest = s;
        lastReadAt = at;
    }

    /**
     * A lag seen: an event that happened at wall was first read at at (the read before, prev, did not have it). The read is
     * taken, not the moment between the two: the channel's delay is set against the reads (the scoreboard lets an event out
     * when it was first read, plus the delay), and a lag no shorter than the feed's own never brings anything early.
     */
    private void learn(long wall, long prev, long at) {
        if (at - prev > GAP_MS) return; // reads too far apart say little about the feed
        long lag = at - wall;
        if (lag < 0 || lag > LAG_MOST_MS) return;
        lags.add(lag);
        while (lags.size() > LAG_SAMPLES) lags.remove(0);
    }

    /** Where a half starts on the clock, in seconds. */
    static long startOf(int period) {
        return period <= 1 ? 0 : period == 2 ? 2700 : period == 3 ? 5400 : 6300;
    }

    /** The wall clock a half started at (its start's event), 0 when not known. */
    private long startWall(int period) {
        for (Held h : held.values()) {
            if (MatchFeed.START.equals(h.e.kind) && h.e.period == period && h.e.wall > 0 && h.goneAt < 0) return h.e.wall;
        }
        return 0;
    }

    /** Whether the channel's own clock read off the picture sets the picture's moment now. */
    public boolean exact(long now) {
        return clockAt >= 0 && now - clockAt <= CLOCK_FRESH_MS && !clockStill && clockPeriod >= 1 && startWall(clockPeriod) > 0;
    }

    /** The picture's moment on the real game's wall clock (ms): from the channel's clock read off it, else the delay and lag. */
    public long pictureWall(long now) {
        if (exact(now)) {
            return startWall(clockPeriod) + Math.round((clockSecs - startOf(clockPeriod)) * 1000) + (now - clockAt);
        }
        return now - delayMs - lag();
    }

    /** Whether the picture has reached what came at at (a read of the feed): when it came plus the delay. */
    private boolean reached(long at, long now, long pic, boolean exact) {
        return exact ? at <= pic + lag() : at + delayMs <= now;
    }

    /** Whether the picture has reached an event: its moment (or when it came) as above. */
    private boolean due(Held h, long now, long pic, boolean exact) {
        if (h.shownAt >= 0) return true;
        MatchFeed.Event e = h.e;
        if (exact) return e.wall > 0 ? e.wall <= pic : h.firstSeen <= pic + lag();
        if (h.firstSeen + delayMs <= now) return true;
        return e.wall > 0 && e.wall + lag() + delayMs <= now;
    }

    /** What the match centre shows at now. */
    public Shown at(long now) {
        Shown out = new Shown();
        boolean exact = exact(now);
        long pic = pictureWall(now);
        out.delayMs = delayMs;
        out.exact = exact;
        out.behindMs = Math.max(0, now - pic);
        // the events the picture has reached, in the order they happened (a goal taken back gone once it reaches the decision)
        List<Held> order = new ArrayList<>(held.values());
        order.sort((a, b) -> {
            if (a.e.period != b.e.period) return Integer.compare(a.e.period, b.e.period);
            if (a.e.wall > 0 && b.e.wall > 0 && a.e.wall != b.e.wall) return Long.compare(a.e.wall, b.e.wall);
            if (a.e.secs != b.e.secs) return Double.compare(a.e.secs, b.e.secs);
            return Integer.compare(a.order, b.order);
        });
        for (Iterator<Map.Entry<String, Held>> it = held.entrySet().iterator(); it.hasNext(); ) {
            Held h = it.next().getValue();
            if (h.goneAt >= 0 && reached(h.goneAt, now, pic, exact)) it.remove();
        }
        List<Held> seen = new ArrayList<>();
        for (Held h : order) {
            if (!held.containsKey(h.e.id)) continue;
            if (!due(h, now, pic, exact)) continue;
            if (h.shownAt < 0) h.shownAt = now;
            seen.add(h);
        }
        // the score as the picture has it: its goals; the scores' read too once OVERDUE_MS past the delay (OnScreen's rule)
        int hs = 0, as = 0;
        List<Line> lines = new ArrayList<>();
        for (Held h : seen) {
            MatchFeed.Event e = h.e;
            if (e.goal()) {
                if (e.side == MatchFeed.HOME) hs++;
                else if (e.side == MatchFeed.AWAY) as++;
            }
            if (MatchFeed.START.equals(e.kind)) continue;
            lines.add(new Line(e, hs, as));
        }
        Snap seenRead = null;
        for (Snap s : snaps) if (reached(s.at, now, pic, exact)) seenRead = s;
        Snap overdue = null;
        for (Snap s : snaps) if (exact ? s.at <= pic + lag() - OVERDUE_MS : s.at + delayMs + OVERDUE_MS <= now) overdue = s;
        if (overdue != null && !"pre".equals(overdue.state)) {
            // never more than the picture's latest read says (a goal taken back since comes off with it)
            int oh = seenRead == null ? overdue.home : Math.min(overdue.home, seenRead.home);
            int oa = seenRead == null ? overdue.away : Math.min(overdue.away, seenRead.away);
            hs = Math.max(hs, oh);
            as = Math.max(as, oa);
        }
        out.home = hs;
        out.away = as;
        Collections.reverse(lines);
        out.lines.addAll(lines);
        phase(out, seen, seenRead, now, pic);
        // the stats: the latest read the picture has reached with no goal it hasn't shown
        Snap stats = null;
        Snap firstStats = null;
        for (Snap s : snaps) {
            if (s.stats == null) continue;
            if (firstStats == null) firstStats = s;
            if (reached(s.at, now, pic, exact) && s.home <= hs && s.away <= as) stats = s;
        }
        out.stats = stats == null ? null : stats.stats;
        out.statsInMs = stats != null || firstStats == null ? 0 : Math.max(0, exact ? firstStats.at - pic - lag() : firstStats.at + delayMs - now);
        // reads the picture is long past are let go (the last one it has reached is kept)
        while (snaps.size() > 1 && snaps.peekFirst() != stats && snaps.peekFirst() != seenRead && snaps.peekFirst() != overdue
                && reached(snaps.peekFirst().at + 20 * 60_000L, now, pic, exact)) snaps.removeFirst();
        return out;
    }

    /** The phase and clock as the picture has them: the last half's start or end it has reached, else the scores' read. */
    private void phase(Shown out, List<Held> seen, Snap read, long now, long pic) {
        MatchFeed.Event mark = null;
        for (Held h : seen) if (h.e.mark()) mark = h.e;
        int phase = PRE, period = 0;
        long startWall = 0;
        if (mark != null) {
            period = mark.period;
            if (MatchFeed.START.equals(mark.kind)) {
                phase = PLAY;
                startWall = mark.wall;
            } else {
                phase = endIsOver(mark) ? OVER : BREAK;
            }
        } else if (read != null && !"pre".equals(read.state)) {
            period = read.period;
            phase = read.phase == MatchEnd.OVER ? OVER : read.phase == MatchEnd.BREAK ? BREAK : PLAY;
        }
        // the scores' own word when the events have no mark for it (a half's end the key events left out)
        if (read != null && read.phase == MatchEnd.OVER && phase != PRE) phase = OVER;
        else if (read != null && phase == PLAY && read.phase == MatchEnd.BREAK && read.period >= period) phase = BREAK;
        out.phase = phase;
        out.period = period;
        if (phase == PRE) return;
        if (phase == OVER) {
            out.clock = period >= 3 ? "AET" : "FT";
            return;
        }
        if (phase == BREAK) {
            // half time (extra time's too); the break before extra time; the one before a shootout
            out.clock = period == 1 || period == 3 ? "HT" : period == 2 ? "ET" : "PENS";
            return;
        }
        int p = Math.max(1, period);
        double secs;
        if (startWall > 0) {
            secs = startOf(p) + Math.max(0, pic - startWall) / 1000.0;
        } else if (read != null && read.phase == MatchEnd.PLAYING) {
            long since = exactSince(read, now, pic);
            secs = Math.max(startOf(p), read.clock + since / 1000.0);
        } else {
            secs = startOf(p);
        }
        int added = latest == null || p > 4 ? -1 : latest.added[p - 1];
        if (MatchEnd.stalled(p, secs, Math.max(0, added))) secs = MatchEnd.capSecs(p, Math.max(0, added));
        out.secs = secs;
        long s = (long) secs;
        out.clock = String.format(Locale.UK, "%02d:%02d", s / 60, s % 60);
        // the minutes added once the picture is past the half's 45 or 90 (the board goes up then, never before)
        if (added > 0 && secs >= Whistle.end(p)) out.added = "+" + added;
    }

    /** How long the picture has been past a read of the scores (ms). */
    private long exactSince(Snap read, long now, long pic) {
        return Math.max(0, exact(now) ? pic + lag() - read.at : now - delayMs - read.at);
    }

    /** Whether a half's end is full time: the second half's (or extra time's) with the feed over and no half after it. */
    private boolean endIsOver(MatchFeed.Event end) {
        if (latest == null || end.period < 2) return false;
        // a league game has no extra time: the second half's end is full time, whatever the status says yet
        if (!latest.over() && !(end.period == 2 && league(latest.slug))) return false;
        for (Held h : held.values()) {
            if (MatchFeed.START.equals(h.e.kind) && h.e.period > end.period && h.goneAt < 0) return false;
        }
        return true;
    }

    /** Pure: whether a competition is a league (no extra time: the second half's end is full time). */
    static boolean league(String slug) {
        return slug != null && FullTimeFeed.hasTable(slug) && !slug.startsWith("uefa.");
    }

    /** The latest summary as read (the line-ups, the table, the names): nothing of it is shown as it is but what never changes. */
    public MatchFeed.Summary latest() {
        return latest;
    }

    /** Pure: "Synced to picture · -38 s" words for a delay (ms). */
    public static String words(long delayMs, boolean exact) {
        long s = Math.round(delayMs / 1000.0);
        return (exact ? "Synced to the channel's clock" : "Synced to picture") + " · " + (s <= 0 ? "live" : "-" + s + " s");
    }

    /** The ids held (the tests). */
    List<String> ids() {
        return new ArrayList<>(held.keySet());
    }

    @Override public String toString() {
        return "PictureSync" + Arrays.asList(game, delayMs, held.size(), snaps.size());
    }
}
