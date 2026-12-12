package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The guide's disk copy in Packed's binary form (guide.bin), drawn at once as the app starts: each guide channel's
 * programmes once as its arrays (start, stop, title, description, picture, kind) with every channel key that shows it
 * (the same channel in each playlist and each quality shares one schedule, in the copy and in memory), every title and
 * description written once however many programmes share it. Read back it is the guide as it was, less what has ended
 * (only a channel's catch-up keeps its past), and nothing past the window kept (WINDOW_MS on). The copy before it (one
 * schedule a key, "HFG1") is still read, its schedules shared again where they are the same; guide.tsv still read once
 * when it is all there is.
 */
final class GuideCopy {
    private GuideCopy() {}

    static final int MAGIC = 0x48464732, MAGIC_V1 = 0x48464731; // "HFG2", "HFG1"
    /** "HFG3": as HFG2, with the channels watched first (Library.guideFirst) written ahead of the rest, and how many. */
    static final int MAGIC_V3 = 0x48464733;
    /** The most of the guide kept ahead of now in the copy (a guide that gives more is cut to it). */
    static final long WINDOW_MS = 3 * 86_400_000L;

    /** A copy read back: the guide and when it was read from its servers. */
    static final class Got {
        final Map<String, Guide.Schedule> guide;
        final long at;
        /** Read only up to its first part (readFirst): the rest is still in the copy, for readRest. */
        final boolean rest;

        Got(Map<String, Guide.Schedule> guide, long at) {
            this(guide, at, false);
        }

        Got(Map<String, Guide.Schedule> guide, long at, boolean rest) {
            this.guide = guide;
            this.at = at;
            this.rest = rest;
        }
    }

    /** Where readRest puts each part of the guide as it is read; false stops it (the guide was replaced meanwhile). */
    interface Chunks {
        boolean take(Map<String, Guide.Schedule> part);
    }

    static void write(File f, String fingerprint, long at, Map<String, Guide.Schedule> guide, long now) throws IOException {
        write(f, fingerprint, at, guide, now, java.util.Collections.emptySet());
    }

    /**
     * The guide written, the schedules of the channels in first (favourites, recent ones, the last channel, the guide's
     * first rows: Library.guideFirst) ahead of the rest, so a start reads those alone first (readFirst).
     */
    static void write(File f, String fingerprint, long at, Map<String, Guide.Schedule> guide, long now, Set<String> first)
            throws IOException {
        // Each schedule once, with every key showing it.
        Map<Guide.Schedule, List<String>> keys = new IdentityHashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) {
            List<String> l = keys.get(e.getValue());
            if (l == null) keys.put(e.getValue(), l = new ArrayList<>(2));
            l.add(e.getKey());
        }
        List<Map.Entry<Guide.Schedule, List<String>>> ahead = new ArrayList<>(), after = new ArrayList<>(keys.size());
        for (Map.Entry<Guide.Schedule, List<String>> e : keys.entrySet()) {
            boolean wanted = false;
            if (!first.isEmpty()) for (String k : e.getValue()) if (first.contains(k)) wanted = true;
            (wanted ? ahead : after).add(e);
        }
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC_V3);
            o.s(fingerprint);
            o.l(at);
            o.i(keys.size());
            o.i(ahead.size());
            long to = now + WINDOW_MS;
            for (List<Map.Entry<Guide.Schedule, List<String>>> part : java.util.Arrays.asList(ahead, after)) {
                for (Map.Entry<Guide.Schedule, List<String>> e : part) {
                    o.i(e.getValue().size());
                    for (String k : e.getValue()) o.s(k);
                    programmes(o, e.getKey(), to);
                }
            }
            o.commit();
        }
    }

    private static void programmes(Packed.Out o, Guide.Schedule s, long to) throws IOException {
        int n = 0;
        while (n < s.start.length && s.start[n] < to) n++;
        o.i(n);
        long last = 0;
        for (int i = 0; i < n; i++) {
            // Times as steps from the one before (a few bytes each, not eight).
            o.l(s.start[i] - last);
            o.l(s.stop[i] - s.start[i]);
            last = s.start[i];
            o.s(s.title[i]);
            o.s(s.desc[i]);
            o.s(s.pic(i));
            o.b(s.kind == null || i >= s.kind.length ? 0 : s.kind[i] & 0xff);
        }
    }

    /**
     * The copy read back for these playlists (null: none, or another playlists' or broken). since: how far back a
     * channel keeps its programmes (its catch-up), by key; the others from behind. Pictures kept to Guide's budget.
     */
    static Got read(File f, String fingerprint, Map<String, Long> since, long behind) {
        return scan(f, fingerprint, since, behind, false, null, 0, null);
    }

    /**
     * Only the copy's first part, the channels watched first (Got.rest: there is more, for readRest), or, from a copy
     * with no such part (or nothing after it), the whole of it as read() reads it.
     */
    static Got readFirst(File f, String fingerprint, Map<String, Long> since, long behind) {
        return scan(f, fingerprint, since, behind, true, null, 0, null);
    }

    /**
     * The rest after the first part (readFirst), into to chunk schedules at a time (each part its own pictures' table,
     * Guide's budget kept across them). False when the copy is gone, broken, another playlists', or to stopped it.
     */
    static boolean readRest(File f, String fingerprint, Map<String, Long> since, long behind, int chunk, Chunks to) {
        return scan(f, fingerprint, since, behind, false, null, Math.max(1, chunk), to) != null;
    }

    /** Only the schedules showing one of these keys (a channel a screen shows before the rest is read): as soon as all are. */
    static Got readKeys(File f, String fingerprint, Map<String, Long> since, long behind, Set<String> only) {
        return scan(f, fingerprint, since, behind, false, only, 0, null);
    }

    /** Stops a scan whose chunks are no longer wanted. */
    private static final class Stopped extends RuntimeException {
        Stopped() {
            super(null, null, false, false);
        }
    }

    private static Got scan(File f, String fingerprint, Map<String, Long> since, long behind, boolean firstOnly, Set<String> only,
                            int chunk, Chunks to) {
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            int magic = in.i();
            if (magic == MAGIC_V1) in.legacy();
            else if (magic != MAGIC && magic != MAGIC_V3) return null;
            if (!fingerprint.equals(in.s())) return null;
            long at = in.l();
            int n = in.i();
            int first = magic == MAGIC_V3 ? in.i() : 0;
            // The rest alone: only from a copy that has a first part read before.
            if (to != null && (magic != MAGIC_V3 || first <= 0)) return null;
            boolean stopAtFirst = firstOnly && first > 0 && first < n;
            Set<String> left = only == null ? null : new HashSet<>(only);
            PicLinks.Builder links = new PicLinks.Builder();
            int picUsed = 0;
            // Each schedule's builder with the keys showing it; a v1 copy's same schedules (same programmes) made one.
            LinkedHashMap<Guide.Builder, List<String>> built = new LinkedHashMap<>();
            Map<String, Guide.Builder> sameAs = new HashMap<>();
            Map<String, Guide.Schedule> g = new HashMap<>(to != null ? chunk * 2 : 16);
            for (int c = 0; c < n; c++) {
                List<String> keys = new ArrayList<>(2);
                if (magic != MAGIC_V1) {
                    int k = in.i();
                    for (int i = 0; i < k; i++) keys.add(in.s());
                } else {
                    keys.add(in.s());
                }
                // Read through (the strings' table needs it) without keeping: the first part when the rest is asked
                // for, and every schedule but those asked for.
                boolean keep = to == null || c >= first;
                if (keep && left != null) {
                    keep = false;
                    for (String k : keys) if (left.remove(k)) keep = true;
                }
                long keepFrom = Long.MAX_VALUE;
                for (String k : keys) {
                    Long from = since.get(k);
                    keepFrom = Math.min(keepFrom, from != null ? from : behind);
                }
                int m = in.i();
                Guide.Builder bl = keep ? new Guide.Builder() : null;
                StringBuilder sig = keep && magic == MAGIC_V1 ? new StringBuilder() : null;
                long last = 0;
                int kept = 0;
                for (int i = 0; i < m; i++) {
                    long start = last + in.l(), stop = start + in.l();
                    last = start;
                    String title = in.s(), desc = in.s(), pic = in.s();
                    byte kind = (byte) in.b();
                    if (bl == null || stop < keepFrom) continue;
                    int p = pic.isEmpty() || picUsed + links.bytes() > Guide.PIC_BUDGET ? -1 : links.add(pic);
                    bl.add(start, stop, title, desc, p, kind);
                    kept++;
                    // Strings read back are the very ones before (Packed): their identity is the programme's.
                    if (sig != null) sig.append(start).append(':').append(System.identityHashCode(title)).append(';');
                }
                if (kept > 0) {
                    Guide.Builder had = sig == null ? null : sameAs.get(sig.toString());
                    if (had != null) built.get(had).addAll(keys);
                    else {
                        if (sig != null) sameAs.put(sig.toString(), bl);
                        built.put(bl, keys);
                    }
                }
                if (stopAtFirst && c + 1 == first) {
                    done(built, links, g);
                    return new Got(g, at, true);
                }
                if (to != null && built.size() >= chunk) {
                    picUsed += links.bytes();
                    done(built, links, g);
                    if (!to.take(g)) throw new Stopped();
                    built.clear();
                    links = new PicLinks.Builder();
                    g = new HashMap<>(chunk * 2);
                }
                if (left != null && left.isEmpty()) break;
            }
            done(built, links, g);
            if (to != null) {
                if (!g.isEmpty() && !to.take(g)) return null;
                return new Got(java.util.Collections.emptyMap(), at);
            }
            return new Got(g, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The schedules built (one pictures' table for them all), each under every key showing it, into g. */
    private static void done(Map<Guide.Builder, List<String>> built, PicLinks.Builder links, Map<String, Guide.Schedule> g) {
        PicLinks all = links.build();
        for (Map.Entry<Guide.Builder, List<String>> e : built.entrySet()) {
            Guide.Schedule s = e.getKey().build(all);
            for (String k : e.getValue()) g.put(k, s);
        }
    }
}
