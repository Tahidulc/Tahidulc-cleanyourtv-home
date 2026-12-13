package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Continue watching's choice from the resume points (this TV's own and those the family's other devices synced in,
 * Resume.adopt): one card a title, the last watched first, without a film or episode watched past FINISHED (it is done:
 * the player forgets those it plays to the end, but one finished on the phone can come in through the sync). Pure, for
 * the tests; Shelves' Continue Watching row goes by it.
 */
public final class Continuing {
    private Continuing() {}

    /** Past this far through, it was watched (the row lets it go). */
    public static final float FINISHED = Resume.FINISHED;

    /** Pure: whether a point belongs in Continue watching: not finished (its length known and past FINISHED). */
    public static boolean keep(Resume.Point p) {
        if (p == null || p.title.isEmpty()) return false;
        return p.duration <= 0 || p.position < p.duration * FINISHED;
    }

    /** Pure: the points to show, the last watched first, one a title, at most max. */
    public static List<Resume.Point> order(List<Resume.Point> points, int max) {
        List<Resume.Point> sorted = new ArrayList<>();
        if (points != null) for (Resume.Point p : points) if (keep(p)) sorted.add(p);
        // Stable: points watched at the same moment keep their order.
        sorted.sort((a, b) -> Long.compare(b.at, a.at));
        List<Resume.Point> out = new ArrayList<>();
        Set<String> once = new HashSet<>();
        for (Resume.Point p : sorted) {
            if (out.size() >= max) break;
            if (once.add(p.title)) out.add(p);
        }
        return out;
    }
}
