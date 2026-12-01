package com.gathin.tvhomephone.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One playlist update timed, step by step, for the phone's timing log (PerfLog), as Homefield TV's: its parts (the
 * channels, the guide), each step's time and size, and when the screens had lists to show, written as one line once
 * every part has ended. Durations, sizes and counts only: never an address, a login or a channel's name.
 *
 * <pre>
 *   update total=4.1s usable=0.00s live=1.6s(get=1.4s/7.3MB group=0.20s store=0.08s n=25044)
 *   guide=4.1s(get=2.9s/41.0MB store=0.2s n=4705) unchanged=- 304=0 most=3
 * </pre>
 */
final class UpdateLog {
    /** The last line written (the tests). */
    static volatile String last;

    private final Context app;
    private final long t0 = now();
    private final boolean hadLists;
    private long usable = -1;
    private final Map<String, Long> took = new LinkedHashMap<>();
    private final Map<String, List<String>> steps = new LinkedHashMap<>();
    private final Set<String> open = new LinkedHashSet<>(), unchanged = new LinkedHashSet<>();
    private int notModified;
    private boolean written;

    UpdateLog(Context app, boolean hadLists) {
        this.app = app;
        this.hadLists = hadLists;
        if (hadLists) usable = 0;
    }

    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    long since() {
        return now() - t0;
    }

    synchronized void expect(String part) {
        if (!written) open.add(part);
    }

    synchronized void step(String part, String step, long ms, String size) {
        List<String> l = steps.get(part);
        if (l == null) steps.put(part, l = new ArrayList<>());
        l.add(step + "=" + secs(ms) + (size == null || size.isEmpty() ? "" : "/" + size));
    }

    synchronized void count(String part, String what) {
        List<String> l = steps.get(part);
        if (l == null) steps.put(part, l = new ArrayList<>());
        l.add(what);
    }

    synchronized void notModified() {
        notModified++;
    }

    synchronized void unchanged(String part) {
        unchanged.add(part);
    }

    synchronized void usable() {
        if (usable < 0) usable = since();
    }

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
            PerfLog.note(app, line);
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

    static String secs(long ms) {
        return String.format(Locale.ROOT, ms < 10_000 ? "%.2fs" : "%.1fs", ms / 1000.0);
    }

    static String size(long bytes) {
        return bytes >= 1 << 20 ? String.format(Locale.ROOT, "%.1fMB", bytes / 1048576.0) : (bytes / 1024) + "KB";
    }
}
