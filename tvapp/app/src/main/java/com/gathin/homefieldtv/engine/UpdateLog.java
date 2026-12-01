package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One playlist update timed, step by step, for the memory log (MemLog: sink): its parts (the channels, the guide, the
 * films and series), each step's time and size, and when the screens had lists to show, written as one line once every
 * part has ended. Durations, sizes and counts only: never an address, a login or a channel's name.
 *
 * <pre>
 *   update total=7.2s usable=0.0s live=1.6s(get=1.4s/7.3MB group=0.11s store=0.04s swap=0.01s n=25044)
 *   guide=2.9s(get=2.6s/41.0MB store=0.18s n=4705/56460) films=6.9s(get=5.9s/63.1MB build=0.8s n=201000)
 *   unchanged=- 304=0 most=3
 * </pre>
 */
public final class UpdateLog {
    /** Where the lines go (MemLog.note on the TV; null: nowhere). */
    public static volatile java.util.function.Consumer<String> sink;
    /** The last line written (the tests). */
    static volatile String last;

    private final long t0 = StreamGate.now();
    private final boolean hadLists;
    private long usable = -1;
    private final Map<String, Long> took = new LinkedHashMap<>();
    private final Map<String, List<String>> steps = new LinkedHashMap<>();
    private final Set<String> open = new LinkedHashSet<>(), unchanged = new LinkedHashSet<>();
    private int notModified;
    private boolean written;

    /** An update starting; hadLists: the screens have the lists from before to show meanwhile (usable at once). */
    UpdateLog(boolean hadLists) {
        this.hadLists = hadLists;
        if (hadLists) usable = 0;
    }

    /** Since the update started (ms). */
    long since() {
        return StreamGate.now() - t0;
    }

    /** A part (live, guide, films) to wait for before the line is written. */
    synchronized void expect(String part) {
        if (!written) open.add(part);
    }

    /** One of a part's steps: its time (ms) and, where it has one, its size ("7.3MB", "n=25044"). */
    synchronized void step(String part, String step, long ms, String size) {
        List<String> l = steps.get(part);
        if (l == null) steps.put(part, l = new ArrayList<>());
        l.add(step + "=" + secs(ms) + (size == null || size.isEmpty() ? "" : "/" + size));
    }

    /** Something a part counted ("n=25044"). */
    synchronized void count(String part, String what) {
        List<String> l = steps.get(part);
        if (l == null) steps.put(part, l = new ArrayList<>());
        l.add(what);
    }

    /** The server said nothing changed (a 304). */
    synchronized void notModified() {
        notModified++;
    }

    /** A part found nothing changed: nothing put in place for it. */
    synchronized void unchanged(String part) {
        unchanged.add(part);
    }

    /** The screens have lists to show again (the channels swapped in, or there from before). */
    synchronized void usable() {
        if (usable < 0) usable = since();
    }

    /** A part ended (its time from the update's start); the line written once every part expected has. */
    void end(String part) {
        String line = null;
        synchronized (this) {
            took.put(part, since());
            open.remove(part);
            if (open.isEmpty() && !written) {
                written = true;
                line = line();
            }
        }
        if (line != null) {
            last = line;
            java.util.function.Consumer<String> s = sink;
            if (s != null) {
                try {
                    s.accept(line);
                } catch (RuntimeException ignored) {
                    // no line this time
                }
            }
        }
    }

    private String line() {
        StringBuilder b = new StringBuilder("update total=").append(secs(since())).append(" usable=").append(usable < 0 ? "-" : secs(usable));
        for (Map.Entry<String, Long> e : took.entrySet()) {
            b.append(' ').append(e.getKey()).append('=').append(secs(e.getValue()));
            List<String> l = steps.get(e.getKey());
            if (l != null && !l.isEmpty()) b.append('(').append(String.join(" ", l)).append(')');
        }
        b.append(" unchanged=").append(unchanged.isEmpty() ? "-" : String.join(",", unchanged)).append(" 304=").append(notModified)
                .append(" most=").append(ApiGate.takeMost()).append(hadLists ? "" : " first");
        return b.toString();
    }

    /** Pure: ms as seconds ("1.25s", "0.04s"). */
    static String secs(long ms) {
        return String.format(Locale.ROOT, ms < 10_000 ? "%.2fs" : "%.1fs", ms / 1000.0);
    }

    /** Pure: bytes as MB ("7.3MB"), KB under a megabyte ("640KB"). */
    static String size(long bytes) {
        return bytes >= 1 << 20 ? String.format(Locale.ROOT, "%.1fMB", bytes / 1048576.0) : (bytes / 1024) + "KB";
    }
}
