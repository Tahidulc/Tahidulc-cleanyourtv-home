package com.gathin.homefieldtv.captions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What is on screen when: two lines at most, the newest under the one before, rolling up as broadcast live subtitles
 * do. The words come in pieces (CaptionFlow makes them): each is due at a time on the caller's clock, which may be
 * still to come (the sound read ahead of the picture) or already gone (the words came late: shown at once). A piece
 * either starts a line, rolling the one before up and the one before that away, or joins the end of the newest line
 * (the next words of the same breath). A line is the newest for a moment before the next rolls it up, however late
 * the words run (shorter when they pile up), and leaves when the talking has stopped long enough to have read it.
 * Nothing here reads a clock: the caller's milliseconds, the player's own time or the wall's. Pure Java; one thread.
 */
public final class CaptionTimeline {
    /** A line and who said it (0, 1, 2…). */
    public static final class Line {
        public final String text;
        public final int speaker;

        public Line(String text, int speaker) {
            this.text = text;
            this.speaker = speaker;
        }
    }

    /** What to show now: its lines, the newest last. */
    public static final class Frame {
        public static final Frame EMPTY = new Frame(Collections.<Line>emptyList());
        public final List<Line> lines;

        Frame(List<Line> lines) {
            this.lines = lines;
        }

        public boolean isEmpty() {
            return lines.isEmpty();
        }

        public String text() {
            StringBuilder b = new StringBuilder();
            for (Line l : lines) b.append(b.length() > 0 ? "\n" : "").append(l.text);
            return b.toString();
        }
    }

    /** Words that come on together: waiting for their time, or shown. Whoever made it may still change its words. */
    public static final class Piece {
        String text;
        int speaker;
        long due, hold;
        /** The piece it follows on the same line while that one is still the newest (null: it starts a line). */
        Piece after;
        long shownAt = -1;
        /** The line it went on, once shown. */
        private Row row;

        public boolean shown() {
            return shownAt >= 0;
        }

        /** Shown, and it was the first on its line. */
        public boolean startedLine() {
            return row != null && row.parts.get(0) == this;
        }

        /** Shown, and its line has not left the screen. */
        public boolean onScreen() {
            return row != null && !row.gone;
        }

        public String text() {
            return text;
        }

        public int speaker() {
            return speaker;
        }

        public long due() {
            return due;
        }
    }

    private static final class Row {
        final List<Piece> parts = new ArrayList<>();
        long shownAt, until;
        boolean gone;

        Row(Piece first, long now) {
            shownAt = now;
            add(first, now);
        }

        void add(Piece p, long now) {
            parts.add(p);
            p.row = this;
            p.shownAt = now;
            until = Math.max(until, now + p.hold);
        }

        Piece last() {
            return parts.get(parts.size() - 1);
        }

        String text() {
            StringBuilder b = new StringBuilder();
            for (Piece p : parts) {
                if (p.text.isEmpty()) continue;
                if (b.length() > 0) b.append(' ');
                b.append(p.text);
            }
            return b.toString();
        }
    }

    /** Pieces this many deep and the lines roll at their quickest: the words are behind, catching up. */
    static final int BACKLOG = 3;
    /** The least and the most a line is the newest before the next rolls it up; the least when the words pile up. */
    static final long GAP_LEAST_MS = 400, GAP_MOST_MS = 1_200, GAP_BACKLOG_MS = 300;
    /** The line above stays this long past its own time, while the newest is still there. */
    static final long ABOVE_MS = 3_000;

    private final ArrayDeque<Piece> queue = new ArrayDeque<>();
    private Row upper, lower;
    private double late;

    /**
     * Words due at a time on the caller's clock, held on screen at least hold after they come: joining the line
     * of the piece they follow (after) when that is still the newest thing on screen, else a new line. Pieces are
     * given in the order they are said.
     */
    public Piece add(String text, int speaker, long due, long hold, Piece after) {
        Piece p = new Piece();
        p.text = text == null ? "" : text;
        p.speaker = speaker;
        Piece last = queue.peekLast();
        p.due = last == null ? due : Math.max(due, last.due);
        p.hold = hold;
        p.after = after;
        queue.add(p);
        return p;
    }

    /** A piece's words and hold changed (more of them, a word put right): on screen at once when it is there. */
    public void set(Piece p, String text, long hold) {
        p.text = text == null ? "" : text;
        p.hold = hold;
        if (p.row != null) p.row.until = Math.max(p.row.until, p.shownAt + hold);
    }

    /** A piece not shown yet is taken back (its words are being laid out again). */
    public void remove(Piece p) {
        if (p.shown()) return;
        queue.remove(p);
    }

    /** Whether a piece is the last thing on the newest line (so another may join it, or its words still change). */
    public boolean newest(Piece p) {
        return p != null && lower != null && !lower.gone && lower.last() == p;
    }

    /** Everything goes (another channel, a jump in the programme). */
    public void clear() {
        queue.clear();
        gone(upper);
        gone(lower);
        upper = lower = null;
    }

    /** What was waiting for its time is dropped; what is on screen stays until its own time is up. */
    public void dropWaiting() {
        queue.clear();
    }

    private static void gone(Row r) {
        if (r != null) r.gone = true;
    }

    /** Every time moved on by this much: the caller's clock changed (the wall's for the player's, or back). */
    public void shift(long by) {
        for (Piece p : queue) p.due += by;
        for (Row r : new Row[]{upper, lower}) {
            if (r == null) continue;
            r.shownAt += by;
            r.until += by;
            for (Piece p : r.parts) p.shownAt += by;
        }
    }

    /** Pieces waiting, and lines showing. */
    public int pending() {
        return queue.size() + (upper != null ? 1 : 0) + (lower != null ? 1 : 0);
    }

    public int waiting() {
        return queue.size();
    }

    /** How late pieces have come on against their time, smoothed (ms; 0 when they are in time). */
    public long lateMs() {
        return Math.round(late);
    }

    /** What is on screen at this time. */
    public Frame at(long now) {
        advance(now);
        if (lower == null) return Frame.EMPTY;
        List<Line> out = new ArrayList<>(2);
        line(upper, out);
        line(lower, out);
        return out.isEmpty() ? Frame.EMPTY : new Frame(out);
    }

    private static void line(Row r, List<Line> out) {
        if (r == null) return;
        String t = r.text();
        if (!t.isEmpty()) out.add(new Line(t, r.parts.get(0).speaker));
    }

    /** How long a line is the newest before the next may roll it up. */
    private long gap(Row r) {
        if (queue.size() >= BACKLOG) return GAP_BACKLOG_MS;
        int letters = r.text().length();
        return Math.max(GAP_LEAST_MS, Math.min(GAP_MOST_MS, letters * 500L / CaptionLines.CPS));
    }

    private boolean joins(Piece p) {
        return p.after != null && lower != null && lower.last() == p.after;
    }

    private void advance(long now) {
        while (true) {
            if (lower != null && now >= lower.until) {
                gone(lower);
                gone(upper);
                upper = lower = null;
            }
            if (upper != null && now >= upper.until + ABOVE_MS) {
                gone(upper);
                upper = null;
            }
            Piece p = queue.peek();
            if (p == null || p.due > now) return;
            if (joins(p)) {
                queue.poll();
                lower.add(p, now);
            } else {
                if (lower != null && now < lower.shownAt + gap(lower)) return;
                queue.poll();
                gone(upper);
                upper = lower;
                lower = new Row(p, now);
            }
            if (now - p.due < 10_000) late += (Math.max(0, now - p.due) - late) * 0.2;
        }
    }

    /** The next time the picture of the words changes (after the last at()), or -1 when it will not. */
    public long nextChange(long now) {
        long next = Long.MAX_VALUE;
        if (lower != null) next = lower.until;
        if (upper != null) next = Math.min(next, upper.until + ABOVE_MS);
        Piece p = queue.peek();
        if (p != null) {
            long when = p.due;
            if (!joins(p) && lower != null) when = Math.max(when, lower.shownAt + gap(lower));
            next = Math.min(next, when);
        }
        if (next == Long.MAX_VALUE) return -1;
        return Math.max(next, now + 1);
    }
}
