package com.gathin.homefieldtv.engine;

import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.prefs.Shown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The lists of live channels the screens show (Library's), worked out off the main thread so that no screen and no key
 * goes through tens of thousands of channels: Settings → Categories, Parental control and the channels the family hid
 * applied (prefs.Shown), for one load and one version of what is hidden or locked; in the order Channels sorting says
 * (and each group's own Sort channels: ChannelEdits), with each channel's place in them, in its group and in its guide
 * category, the channels by number, channel up and down past those that need the PIN, and the family's own names for
 * search. Made again (by Library) whenever what is hidden, locked, named, placed or sorted changes; read at once.
 *
 * <p>One row per channel (Settings › Channels &amp; categories, on as it comes): a channel's quality versions (Versions,
 * found once a load in the Index) are one row, where its first version is in the playlist; the row is its best version
 * the family didn't hide. Every version finds that row (its place in each list, channel up and down from it), and every
 * version's number lands on it. Off, each version is a row of its own, as before.
 */
final class Lists {
    static final Lists EMPTY = new Lists(Index.EMPTY, null);

    /**
     * One load's channels and what is worked out from them once as they are read: where each is in the list, its guide
     * category (Genres), its name for search, the playlist's groups, and how many channels each group has.
     */
    static final class Index {
        static final Index EMPTY = new Index(Collections.emptyList());

        final List<Channel> channels;
        /** Each channel's place by its key (KeyTable: an int table, not a map of boxed numbers). */
        final KeyTable byKey;
        final String[] lower;
        /** The playlist's own groups, in first-seen order (channels with no group have none). */
        final List<String> groups;
        /** Each channel's guide category, as its place in Genres.ORDER. */
        final byte[] genre;
        /** How many channels each group has, hidden ones too (Settings → Categories). */
        final Map<String, Integer> sizes;
        /** Every channel by its name's key (Names.key): made the first time it is asked for, off the main thread. */
        private volatile Map<String, List<Channel>> byName;
        /** Each channel's quality versions' places, best first (one array for all of them: Versions.group), or null. */
        final int[][] versionsAt;

        Index(List<Channel> ch) {
            this(ch, null, null);
        }

        /**
         * As above; keptLower and keptGenre (when given, one for each channel): each channel's name for search and its guide
         * category as the channels' binary copy kept them (ChannelCopy), not worked out from the names again.
         */
        Index(List<Channel> ch, String[] keptLower, byte[] keptGenre) {
            channels = ch;
            int n = ch.size();
            boolean kept = keptLower != null && keptGenre != null && keptLower.length == n && keptGenre.length == n;
            lower = kept ? keptLower : new String[n];
            genre = kept ? keptGenre : new byte[n];
            byKey = new KeyTable(ch);
            Map<String, Integer> size = new HashMap<>();
            Map<String, String> groupSays = new HashMap<>();
            LinkedHashMap<String, Boolean> gs = new LinkedHashMap<>();
            for (int i = 0; i < n; i++) {
                Channel c = ch.get(i);
                if (!c.group.isEmpty()) gs.put(c.group, Boolean.TRUE);
                Integer had = size.get(c.group);
                size.put(c.group, had == null ? 1 : had + 1);
                if (kept) continue;
                lower[i] = Names.plain(c.name).toLowerCase(Locale.ROOT);
                // Genres.of: the name first, else the group, whose word is worked out once for all its channels.
                String g = Genres.byWords(c.name);
                if (g == null) {
                    g = groupSays.get(c.group);
                    if (g == null) groupSays.put(c.group, g = Genres.of(c.group, ""));
                }
                genre[i] = (byte) Genres.index(g);
            }
            groups = Collections.unmodifiableList(new ArrayList<>(gs.keySet()));
            sizes = Collections.unmodifiableMap(size);
            // A channel's FHD, HD and SD in its category: one channel's versions (shown as one row while the setting says).
            versionsAt = Versions.group(ch, lower);
        }

        /** Whether byName has been made (it is then at once). */
        boolean byNameMade() {
            return byName != null;
        }

        Map<String, List<Channel>> byName() {
            Map<String, List<Channel>> m = byName;
            if (m != null) return m;
            synchronized (this) {
                if (byName == null) {
                    Map<String, List<Channel>> made = new HashMap<>();
                    for (Channel c : channels) {
                        String k = Names.key(c.name);
                        if (k.isEmpty()) continue;
                        List<Channel> l = made.get(k);
                        if (l == null) made.put(k, l = new ArrayList<>(1));
                        l.add(c);
                    }
                    byName = made;
                }
                return byName;
            }
        }

        /** A channel's place (by its key), or -1. */
        int find(Channel c) {
            return c == null ? -1 : byKey.get(c.key);
        }

        /** The number shown for a channel: the playlist's own, else its place in the list. */
        int number(Channel c) {
            if (c.number > 0) return c.number;
            int p = find(c);
            return p < 0 ? 0 : p + 1;
        }
    }

    final Index index;
    /** What is hidden and locked as it was made for (null: nothing yet). */
    final Shown.Filter filter;
    final List<Channel> all;
    /** Each channel's place (by its place in index.channels) in all, in its group's list, in its category's; -1 if not listed. */
    final int[] at, inGroup, inGenre;
    /** Each group's listed channels, the groups in the order they first come (the unnamed group too). */
    final Map<String, List<Channel>> groups;
    final List<String> groupOrder;
    /** Each guide category's listed channels, by its place in Genres.ORDER. */
    final List<List<Channel>> genres;
    /** (number << 32 | place in all), in order: the listed channels by the number shown for them. */
    final long[] numbers;
    /** Channel up and down: the next place in all, and the one before, that needs no PIN (null when none needs one). */
    final int[] next, prev;
    /** The first and last places in all that need no PIN (-1: every one does). */
    final int first, last;

    /** The channels the family named themselves (by place in index.channels, in order) and those names for search. */
    private final int[] renamedAt;
    private final String[] renamedLower;
    /** One row per channel: a channel's quality versions listed as one row (the setting, as these lists were made for). */
    final boolean merged;
    /**
     * Each channel's row (its place in index.channels): itself, or (merged) the row its versions are shown as: the best
     * the family didn't hide (its best version when they hid them all).
     */
    final int[] rowOf;
    /** Where each row first comes in the playlist (merged: its first version's place), for the playlist's order; null: its own. */
    private final int[] firstAt;

    Lists(Index ix, Shown.Filter f) {
        index = ix;
        filter = f;
        List<Channel> ch = ix.channels;
        int n = ch.size();
        at = new int[n];
        inGroup = new int[n];
        inGenre = new int[n];
        rowOf = new int[n];
        ChannelEdits.Snapshot edits = f == null ? null : f.edits;
        merged = edits != null && edits.merge;
        firstAt = merged ? new int[n] : null;
        for (int i = 0; i < n; i++) {
            rowOf[i] = i;
            at[i] = inGroup[i] = inGenre[i] = -1;
            if (firstAt != null) firstAt[i] = i;
        }
        // The listed channels in the playlist's order; their groups in the order they first come in it.
        int[] listed = new int[n];
        int size = 0;
        LinkedHashMap<String, Ints> byGroup = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            Channel c = ch.get(i);
            int[] g = merged ? ix.versionsAt[i] : null;
            if (g != null) {
                // A channel in several qualities: one row where its first version comes, its best one not hidden.
                if (i != first(g)) continue;
                int r = -1;
                for (int m : g) {
                    if (!edits.hidden(ch.get(m).key)) {
                        r = m;
                        break;
                    }
                }
                int row = r >= 0 ? r : g[0];
                for (int m : g) rowOf[m] = row;
                firstAt[row] = i;
                if (r < 0 || !f.listed(ch.get(r))) continue;
                listed[size++] = r;
                if (!byGroup.containsKey(c.group)) byGroup.put(c.group, new Ints());
                continue;
            }
            if (f == null || !f.listed(c)) continue;
            listed[size++] = i;
            if (!byGroup.containsKey(c.group)) byGroup.put(c.group, new Ints());
        }
        // All of them in the order Appearance › TV guide › Channels sorting says (the playlist's as it comes).
        int mode = edits == null ? ChannelEdits.PLAYLIST : edits.sort;
        int[] order = Arrays.copyOf(listed, size);
        if (mode != ChannelEdits.PLAYLIST) order = sorted(order, mode, ix, edits, groupRanks(ix, edits), firstAt);
        List<Channel> shown = new ArrayList<>(size);
        List<List<Channel>> byGenre = new ArrayList<>(Genres.ORDER.size());
        for (int g = 0; g < Genres.ORDER.size(); g++) byGenre.add(new ArrayList<>());
        // Each row's number, and (merged) each of its other versions' too: typing any of them lands on the row.
        int extra = 0;
        if (merged) {
            for (int p = 0; p < size; p++) {
                int[] g = ix.versionsAt[order[p]];
                if (g != null) extra += g.length - 1;
            }
        }
        long[] nums = new long[size + extra];
        int more = size;
        boolean blocked = false;
        for (int p = 0; p < size; p++) {
            int i = order[p];
            Channel c = ch.get(i);
            at[i] = p;
            shown.add(c);
            byGroup.get(c.group).add(i);
            List<Channel> k = byGenre.get(Math.max(0, ix.genre[i]));
            inGenre[i] = k.size();
            k.add(c);
            nums[p] = (long) (c.number > 0 ? c.number : i + 1) << 32 | p;
            int[] g = merged ? ix.versionsAt[i] : null;
            if (g != null) {
                for (int m : g) {
                    if (m == i) continue;
                    Channel v = ch.get(m);
                    nums[more++] = (long) (v.number > 0 ? v.number : m + 1) << 32 | p;
                }
            }
            blocked |= f.blocks(c);
        }
        all = size == n && mode == ChannelEdits.PLAYLIST ? ch : Collections.unmodifiableList(shown);
        // Each group in its own order where it has one (Sort channels in its menu), else as all of them.
        Map<String, List<Channel>> gm = new LinkedHashMap<>();
        for (Map.Entry<String, Ints> e : byGroup.entrySet()) {
            int[] idx = e.getValue().toArray();
            int own = edits == null ? mode : edits.sortOf(e.getKey());
            if (own != mode) idx = sorted(idx, own, ix, edits, null, firstAt);
            List<Channel> l = new ArrayList<>(idx.length);
            for (int q = 0; q < idx.length; q++) {
                inGroup[idx[q]] = q;
                l.add(ch.get(idx[q]));
            }
            gm.put(e.getKey(), Collections.unmodifiableList(l));
        }
        // Every version where its row is: in all of them, in its group's list and in its category's.
        if (merged) {
            for (int i = 0; i < n; i++) {
                int r = rowOf[i];
                if (r == i || at[r] < 0) continue;
                at[i] = at[r];
                inGroup[i] = inGroup[r];
                inGenre[i] = inGenre[r];
            }
        }
        groups = Collections.unmodifiableMap(gm);
        groupOrder = Collections.unmodifiableList(new ArrayList<>(byGroup.keySet()));
        // Search finds a channel by the name the family gave it too.
        Map<Integer, String> names = new java.util.TreeMap<>();
        if (edits != null && edits.anyRenamed()) {
            for (Map.Entry<String, ChannelEdits.Rec> e : edits.recs.entrySet()) {
                if (e.getValue().name.isEmpty()) continue;
                int i = ix.byKey.get(e.getKey());
                if (i >= 0) names.put(i, Names.plain(e.getValue().name).toLowerCase(Locale.ROOT));
            }
        }
        renamedAt = new int[names.size()];
        renamedLower = new String[names.size()];
        int r = 0;
        for (Map.Entry<Integer, String> e : names.entrySet()) {
            renamedAt[r] = e.getKey();
            renamedLower[r++] = e.getValue();
        }
        List<List<Channel>> gl = new ArrayList<>(byGenre.size());
        for (List<Channel> l : byGenre) gl.add(Collections.unmodifiableList(l));
        genres = Collections.unmodifiableList(gl);
        numbers = Arrays.copyOf(nums, more);
        Arrays.sort(numbers);
        if (!blocked) {
            next = prev = null;
            first = size > 0 ? 0 : -1;
            last = size - 1;
        } else {
            next = new int[size];
            prev = new int[size];
            int f0 = -1, l0 = -1;
            for (int p = 0; p < size; p++) {
                if (f.blocks(all.get(p))) continue;
                if (f0 < 0) f0 = p;
                l0 = p;
            }
            first = f0;
            last = l0;
            // Each place's next free one after it, round at the end (-1 when none but itself is free), and the one before.
            int seen = f0;
            for (int p = size - 1; p >= 0; p--) {
                next[p] = seen == p ? -1 : seen;
                if (!f.blocks(all.get(p))) seen = p;
            }
            seen = l0;
            for (int p = 0; p < size; p++) {
                prev[p] = seen == p ? -1 : seen;
                if (!f.blocks(all.get(p))) seen = p;
            }
        }
    }

    /** Whether it still says what is hidden and locked now. */
    boolean fresh() {
        return filter != null && filter.current();
    }

    /** Pure: the first place among a channel's versions' (where it first comes in the playlist). */
    private static int first(int[] places) {
        int f = places[0];
        for (int p : places) f = Math.min(f, p);
        return f;
    }

    /** The row a channel at place e in index.channels is shown as (itself unless merged). */
    Channel row(int e) {
        return e < 0 || e >= rowOf.length ? null : index.channels.get(rowOf[e]);
    }

    /** Whether the channel at place i in index.channels has a name of the family's own with q in it. */
    boolean renamedHas(int i, String q) {
        int k = Arrays.binarySearch(renamedAt, i);
        return k >= 0 && renamedLower[k].contains(q);
    }

    // ---- the sorting (ChannelEdits: by order in playlist, by name, by number, manual) ---------------------------------

    /** A growing list of places. */
    private static final class Ints {
        int[] a = new int[8];
        int n;

        void add(int v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        int[] toArray() {
            return Arrays.copyOf(a, n);
        }
    }

    /** Each group's place in the family's order of the groups (Categories), for Manual over all the channels. */
    private static Map<String, Integer> groupRanks(Index ix, ChannelEdits.Snapshot e) {
        if (e == null || e.sort != ChannelEdits.MANUAL) return null;
        Map<String, Integer> rank = new HashMap<>();
        for (String g : e.groupOrder) if (!rank.containsKey(g)) rank.put(g, rank.size());
        for (String g : ix.groups) if (!rank.containsKey(g)) rank.put(g, rank.size());
        return rank;
    }

    /**
     * Pure: places in index.channels in a sorting's order (a new array): the playlist's, by the name shown (the family's
     * own where given), by number (the playlist's, else its place), or manual (each one's place in its group as Move
     * channel left it, the others after in the playlist's order; over all the channels, the groups in the family's order
     * first). Ties keep the playlist's order.
     */
    static int[] sorted(int[] places, int mode, Index ix, ChannelEdits.Snapshot e, Map<String, Integer> groupRank) {
        return sorted(places, mode, ix, e, groupRank, null);
    }

    /**
     * The same, each row in the playlist's order where firstAt says it first comes (a channel in several qualities:
     * where its first version is; null: each its own place), and its own name and place given to any of its versions.
     */
    static int[] sorted(int[] places, int mode, Index ix, ChannelEdits.Snapshot e, Map<String, Integer> groupRank, int[] firstAt) {
        int m = places.length;
        int[] out = new int[m];
        switch (mode) {
            case ChannelEdits.NAME: {
                String[] key = new String[m];
                Integer[] at = new Integer[m];
                int[] pos = new int[m];
                for (int q = 0; q < m; q++) {
                    int i = places[q];
                    String own = e == null ? null : e.nameOf(ix.channels.get(i));
                    key[q] = own != null ? Names.plain(own).toLowerCase(Locale.ROOT) : ix.lower[i];
                    at[q] = q;
                    pos[q] = firstAt == null ? i : firstAt[i];
                }
                Arrays.sort(at, (a, b) -> {
                    int c = key[a].compareTo(key[b]);
                    return c != 0 ? c : Integer.compare(pos[a], pos[b]);
                });
                for (int q = 0; q < m; q++) out[q] = places[at[q]];
                return out;
            }
            case ChannelEdits.NUMBER: {
                long[] k = new long[m];
                for (int q = 0; q < m; q++) {
                    int i = places[q];
                    Channel c = ix.channels.get(i);
                    k[q] = (long) (c.number > 0 ? c.number : i + 1) << 32 | i;
                }
                Arrays.sort(k);
                for (int q = 0; q < m; q++) out[q] = (int) k[q];
                return out;
            }
            case ChannelEdits.MANUAL: {
                long[] k = new long[m];
                // Ties in the playlist's order: where each first comes, then back to its own place.
                int[] back = firstAt == null ? null : new int[ix.channels.size()];
                for (int q = 0; q < m; q++) {
                    int i = places[q];
                    Channel c = ix.channels.get(i);
                    Integer r = groupRank == null ? null : groupRank.get(c.group);
                    long rank = groupRank == null ? 0 : r == null ? 0x1FFFFF : Math.min(r, 0x1FFFFE);
                    int place = e == null ? -1 : e.placeOf(c);
                    long p = place < 0 ? 0x1FFFFF : Math.min(place, 0x1FFFFE);
                    int first = firstAt == null ? i : firstAt[i];
                    if (back != null) back[first] = i;
                    k[q] = rank << 42 | p << 21 | first;
                }
                Arrays.sort(k);
                for (int q = 0; q < m; q++) {
                    int first = (int) (k[q] & 0x1FFFFF);
                    out[q] = back == null ? first : back[first];
                }
                return out;
            }
            default: {
                if (firstAt == null) {
                    System.arraycopy(places, 0, out, 0, m);
                    Arrays.sort(out);
                    return out;
                }
                long[] k = new long[m];
                for (int q = 0; q < m; q++) k[q] = (long) firstAt[places[q]] << 32 | places[q];
                Arrays.sort(k);
                for (int q = 0; q < m; q++) out[q] = (int) k[q];
                return out;
            }
        }
    }

    /** Whether any channel's number is from lo to hi (both kept). */
    boolean anyNumbered(int lo, int hi) {
        int i = Arrays.binarySearch(numbers, (long) lo << 32);
        if (i < 0) i = -i - 1;
        return i < numbers.length && (int) (numbers[i] >> 32) <= hi;
    }

    /** The first place in numbers with this number, or -1. */
    int numbered(int number) {
        long want = (long) number << 32;
        int lo = 0, hi = numbers.length - 1, found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (numbers[mid] >= want) {
                found = mid;
                hi = mid - 1;
            } else {
                lo = mid + 1;
            }
        }
        return found >= 0 && (int) (numbers[found] >> 32) == number ? found : -1;
    }

    /** Channel up or down through all, past those that need the PIN, as Shown.step goes: at once. */
    Channel step(Channel from, int dir) {
        int size = all.size();
        if (size == 0) return null;
        int e = index.find(from), p = e < 0 ? -1 : at[e];
        boolean forward = dir >= 0;
        if (p < 0) {
            if (first < 0) return all.get(0);
            return all.get(forward ? first : last);
        }
        int to;
        if (next == null) to = size == 1 ? -1 : forward ? (p + 1) % size : (p - 1 + size) % size;
        else to = forward ? next[p] : prev[p];
        return to < 0 ? from : all.get(to);
    }
}
