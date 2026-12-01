package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * The channels last watched on this TV, newest first, for the row of recent channels in the channel banner and the
 * guide's Recently watched. Twice what the row shows is kept (KEEP), so the row still has its ten when the channel
 * playing, a channel since hidden or gone from the playlists, or two versions of one channel are left out of it. Pure: Library keeps the line in the TV's own settings, and nothing of it leaves the TV.
 */
public final class RecentChannels {
    private RecentChannels() {}

    /** The most the row shows. */
    public static final int MAX = 10;
    /** The most kept: twice the row. */
    public static final int KEEP = 2 * MAX;
    /**
     * A channel counts as watched once it has played this long (as the phone's Recently watched and the TV's History), so
     * going through channels with Up and Down doesn't fill the row with every channel passed.
     */
    public static final long COUNT_MS = 10_000L;

    /** The keys after a channel was watched: it first, once; past KEEP the oldest go. */
    public static List<String> add(List<String> keys, String key) {
        List<String> out = new ArrayList<>(KEEP);
        if (key != null && !key.isEmpty()) out.add(key);
        if (keys != null) {
            for (String k : keys) {
                if (out.size() >= KEEP) break;
                if (k == null || k.isEmpty() || out.contains(k)) continue;
                out.add(k);
            }
        }
        return out;
    }

    /** The row while a channel plays: newest first, without the one playing (null for none), MAX at most. */
    public static List<String> shown(List<String> keys, String playing) {
        List<String> out = new ArrayList<>();
        if (keys == null) return out;
        for (String k : keys) {
            if (out.size() >= MAX) break;
            if (k == null || k.isEmpty() || k.equals(playing) || out.contains(k)) continue;
            out.add(k);
        }
        return out;
    }

    /** The line as it is kept: a key a line. */
    public static List<String> parse(String line) {
        List<String> out = new ArrayList<>();
        if (line == null) return out;
        for (String k : line.split("\n")) {
            String t = k.trim();
            if (!t.isEmpty() && !out.contains(t)) out.add(t);
        }
        return out;
    }

    public static String join(List<String> keys) {
        StringBuilder b = new StringBuilder();
        if (keys == null) return "";
        for (String k : keys) {
            if (k == null || k.trim().isEmpty()) continue;
            if (b.length() > 0) b.append('\n');
            b.append(k.trim());
        }
        return b.toString();
    }
}
