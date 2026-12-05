package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    /** The most of the guide kept ahead of now in the copy (a guide that gives more is cut to it). */
    static final long WINDOW_MS = 3 * 86_400_000L;

    /** A copy read back: the guide and when it was read from its servers. */
    static final class Got {
        final Map<String, Guide.Schedule> guide;
        final long at;

        Got(Map<String, Guide.Schedule> guide, long at) {
            this.guide = guide;
            this.at = at;
        }
    }

    static void write(File f, String fingerprint, long at, Map<String, Guide.Schedule> guide, long now) throws IOException {
        // Each schedule once, with every key showing it.
        Map<Guide.Schedule, List<String>> keys = new IdentityHashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) {
            List<String> l = keys.get(e.getValue());
            if (l == null) keys.put(e.getValue(), l = new ArrayList<>(2));
            l.add(e.getKey());
        }
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.s(fingerprint);
            o.l(at);
            o.i(keys.size());
            long to = now + WINDOW_MS;
            for (Map.Entry<Guide.Schedule, List<String>> e : keys.entrySet()) {
                Guide.Schedule s = e.getKey();
                o.i(e.getValue().size());
                for (String k : e.getValue()) o.s(k);
                programmes(o, s, to);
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
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            int magic = in.i();
            if (magic == MAGIC_V1) in.legacy();
            else if (magic != MAGIC) return null;
            if (!fingerprint.equals(in.s())) return null;
            long at = in.l();
            int n = in.i();
            PicLinks.Builder links = new PicLinks.Builder();
            // Each schedule's builder with the keys showing it; a v1 copy's same schedules (same programmes) made one.
            LinkedHashMap<Guide.Builder, List<String>> built = new LinkedHashMap<>();
            Map<String, Guide.Builder> sameAs = new HashMap<>();
            for (int c = 0; c < n; c++) {
                List<String> keys = new ArrayList<>(2);
                if (magic == MAGIC) {
                    int k = in.i();
                    for (int i = 0; i < k; i++) keys.add(in.s());
                } else {
                    keys.add(in.s());
                }
                long keepFrom = Long.MAX_VALUE;
                for (String k : keys) {
                    Long from = since.get(k);
                    keepFrom = Math.min(keepFrom, from != null ? from : behind);
                }
                int m = in.i();
                Guide.Builder bl = new Guide.Builder();
                StringBuilder sig = magic == MAGIC ? null : new StringBuilder();
                long last = 0;
                int kept = 0;
                for (int i = 0; i < m; i++) {
                    long start = last + in.l(), stop = start + in.l();
                    last = start;
                    String title = in.s(), desc = in.s(), pic = in.s();
                    byte kind = (byte) in.b();
                    if (stop < keepFrom) continue;
                    int p = pic.isEmpty() || links.bytes() > Guide.PIC_BUDGET ? -1 : links.add(pic);
                    bl.add(start, stop, title, desc, p, kind);
                    kept++;
                    // Strings read back are the very ones before (Packed): their identity is the programme's.
                    if (sig != null) sig.append(start).append(':').append(System.identityHashCode(title)).append(';');
                }
                if (kept == 0) continue;
                if (sig != null) {
                    Guide.Builder had = sameAs.get(sig.toString());
                    if (had != null) {
                        built.get(had).addAll(keys);
                        continue;
                    }
                    sameAs.put(sig.toString(), bl);
                }
                built.put(bl, keys);
            }
            PicLinks all = links.build();
            Map<String, Guide.Schedule> g = new HashMap<>(Math.max(16, built.size() * 2));
            for (Map.Entry<Guide.Builder, List<String>> e : built.entrySet()) {
                Guide.Schedule s = e.getKey().build(all);
                for (String k : e.getValue()) g.put(k, s);
            }
            return new Got(g, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
