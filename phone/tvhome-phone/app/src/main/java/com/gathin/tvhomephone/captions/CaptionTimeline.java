package com.gathin.tvhomephone.captions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What is on screen when. Pages (two lines at most, each line one speaker's) are due at a time on the player's clock
 * and wait their turn: a page stays at least 1.2 s (CaptionLines.MIN_MS) and at most 6 s, a page that was due while
 * the last still showed waits for it to be read (unless the queue has piled up), and one that comes due in time
 * for the speech replaces it once it has had its 1.2 s. Two short one-line pages close together become one page of two
 * lines. While nothing committed shows, the words still being said (a partial) do, when they are due. Times are the
 * caller's millisecond clock; nothing here reads a clock. Pure Java; the main thread.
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

    /** What to show now: its lines, and whether they are still being said. */
    public static final class Frame {
        public static final Frame EMPTY = new Frame(Collections.<Line>emptyList(), false);
        public final List<Line> lines;
        public final boolean partial;

        Frame(List<Line> lines, boolean partial) {
            this.lines = lines;
            this.partial = partial;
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

    private static final class Page {
        final List<Line> lines;
        long due, shownAt = -1;
        long hold;

        Page(List<Line> lines, long due) {
            this.lines = lines;
            this.due = due;
            this.hold = holdOf(lines);
        }
    }

    /** Pages this many deep and the one showing goes at its shortest: the words are behind, catching up. */
    static final int BACKLOG = 3;
    /** Two one-line pages due within this of each other become one page. */
    static final long MERGE_MS = 1_500;

    private final ArrayDeque<Page> queue = new ArrayDeque<>();
    private Page current;
    private List<Line> partial;
    private long partialDue;

    private static long holdOf(List<Line> lines) {
        int n = 0;
        for (Line l : lines) n += l.text.length() + 1;
        return CaptionLines.holdMs(Math.max(0, n - 1));
    }

    /** A finished page, due at this time (the player's clock): it waits its turn. */
    public void add(List<Line> lines, long due) {
        if (lines.isEmpty()) return;
        Page last = queue.peekLast();
        if (last != null && last.lines.size() == 1 && lines.size() == 1 && due - last.due <= MERGE_MS) {
            Line a = last.lines.get(0), b = lines.get(0);
            List<Line> two = new ArrayList<>();
            boolean change = a.speaker != b.speaker;
            two.add(change ? dashed(a) : a);
            two.add(change ? dashed(b) : b);
            queue.pollLast();
            Page p = new Page(two, last.due);
            queue.add(p);
            return;
        }
        queue.add(new Page(new ArrayList<>(lines), due));
    }

    private static Line dashed(Line l) {
        return l.text.startsWith("- ") ? l : new Line("- " + l.text, l.speaker);
    }

    /** The words being said now (not final), to show from this time when nothing committed does. */
    public void partial(List<Line> lines, long due) {
        partial = lines.isEmpty() ? null : lines;
        partialDue = due;
    }

    public void clearPartial() {
        partial = null;
    }

    /** Everything goes (another channel). */
    public void clear() {
        queue.clear();
        current = null;
        partial = null;
    }

    /** Pages waiting, and the one showing. */
    public int pending() {
        return queue.size() + (current != null ? 1 : 0);
    }

    /** What is on screen at this time. Call with times that only go forward. */
    public Frame at(long now) {
        advance(now);
        if (current != null) return new Frame(current.lines, false);
        if (partial != null && partialDue <= now) return new Frame(partial, true);
        return Frame.EMPTY;
    }

    private long ends(Page p) {
        return p.shownAt + (queue.size() >= BACKLOG ? CaptionLines.MIN_MS : p.hold);
    }

    /** When the one showing may be replaced by the next, which is due at head.due. */
    private long mayGo(Page cur, Page head) {
        long need = queue.size() >= BACKLOG ? CaptionLines.MIN_MS
                : head.due <= cur.shownAt ? cur.hold : Math.min(cur.hold, CaptionLines.MIN_MS);
        return cur.shownAt + need;
    }

    private void advance(long now) {
        while (true) {
            if (current != null && now >= ends(current)) current = null;
            Page head = queue.peek();
            if (head == null || head.due > now) return;
            if (current != null && now < mayGo(current, head)) return;
            current = queue.poll();
            current.shownAt = now;
        }
    }

    /** The next time the picture of the words changes (after the last at()), or -1 when it will not. */
    public long nextChange(long now) {
        long next = Long.MAX_VALUE;
        Page head = queue.peek();
        if (current != null) {
            next = ends(current);
            if (head != null) next = Math.min(next, Math.max(head.due, mayGo(current, head)));
        } else {
            if (head != null) next = head.due;
            if (partial != null && partialDue > now) next = Math.min(next, partialDue);
        }
        if (next == Long.MAX_VALUE) return -1;
        return Math.max(next, now + 1);
    }
}
