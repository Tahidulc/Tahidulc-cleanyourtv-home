package com.gathin.homefieldtv.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What's on now's order of channels: the channels watched most lately first, by how long each was watched over the
 * days History keeps (a programme's time on screen: until the next one was watched, its end, or SPELL_MS at most),
 * each minute counting less the longer ago it was (halved every HALF_LIFE_MS); a favourite counts FAVOURITE_MS more.
 * Then the favourites not watched lately, then the channels watched last (the recent list), each once. Pure, for the
 * tests; LiveNowRow reads History off the main thread and goes by it.
 */
public final class OnNowRank {
    private OnNowRank() {}

    /** The longest one programme counts for (left on overnight counts as one evening's watching). */
    static final long SPELL_MS = 3 * 3600_000L;
    /** A minute watched counts half as much this much later. */
    static final long HALF_LIFE_MS = 3 * 24 * 3600_000L;
    /** What being a favourite counts for, as if watched this long today. */
    static final long FAVOURITE_MS = 30 * 60_000L;

    /** Pure: how long each channel was watched (ms, weighted for how long ago), from History's entries (any order). */
    public static Map<String, Double> watched(List<History.Entry> entries, long now) {
        List<History.Entry> list = new ArrayList<>(entries == null ? new ArrayList<>() : entries);
        list.sort((a, b) -> Long.compare(a.at, b.at));
        Map<String, Double> out = new HashMap<>();
        for (int i = 0; i < list.size(); i++) {
            History.Entry e = list.get(i);
            if (e.key.isEmpty() || e.at > now) continue;
            long until = i + 1 < list.size() ? Math.min(list.get(i + 1).at, now) : now;
            if (e.stop > e.at) until = Math.min(until, e.stop);
            long spell = Math.max(0, Math.min(SPELL_MS, until - e.at));
            if (spell <= 0) continue;
            double weight = Math.pow(0.5, (now - e.at) / (double) HALF_LIFE_MS);
            out.merge(e.key, spell * weight, Double::sum);
        }
        return out;
    }

    /**
     * Pure: the channels' keys in What's on now's order: those watched lately (favourites given FAVOURITE_MS more), the
     * most first; then the other favourites in their order; then the recent ones in theirs. Each once.
     */
    public static List<String> rank(List<History.Entry> entries, Collection<String> favourites, Collection<String> recent, long now) {
        Map<String, Double> score = watched(entries, now);
        Set<String> favs = new LinkedHashSet<>(favourites == null ? new ArrayList<>() : favourites);
        for (String f : favs) if (score.containsKey(f)) score.merge(f, (double) FAVOURITE_MS, Double::sum);
        List<String> top = new ArrayList<>(score.keySet());
        top.sort((a, b) -> {
            int c = Double.compare(score.get(b), score.get(a));
            return c != 0 ? c : a.compareTo(b);
        });
        Set<String> out = new LinkedHashSet<>(top);
        out.addAll(favs);
        if (recent != null) out.addAll(recent);
        out.remove("");
        return new ArrayList<>(out);
    }
}
