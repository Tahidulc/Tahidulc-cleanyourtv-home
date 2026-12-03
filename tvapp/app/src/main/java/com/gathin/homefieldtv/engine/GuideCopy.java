package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The guide's disk copy in Packed's binary form (guide.bin), drawn at once as the app starts: each channel's programmes
 * as its arrays (start, stop, title, description, picture, kind), every title and description written once however many
 * programmes share it. Read back it is the guide as it was, less what has ended (only a channel's catch-up keeps its
 * past), and nothing past the window kept (WINDOW_MS on). Some ten times quicker to read than the guide.tsv it replaces
 * (no line split, no number parsed); guide.tsv is still read once when it is all there is.
 */
final class GuideCopy {
    private GuideCopy() {}

    static final int MAGIC = 0x48464731; // "HFG1"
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
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.s(fingerprint);
            o.l(at);
            o.i(guide.size());
            long to = now + WINDOW_MS;
            for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) {
                Guide.Schedule s = e.getValue();
                int n = 0;
                while (n < s.start.length && s.start[n] < to) n++;
                o.s(e.getKey());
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
            o.commit();
        }
    }

    /**
     * The copy read back for these playlists (null: none, or another playlists' or broken). since: how far back a
     * channel keeps its programmes (its catch-up), by key; the others from behind. Pictures kept to Guide's budget.
     */
    static Got read(File f, String fingerprint, Map<String, Long> since, long behind) {
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            if (in.i() != MAGIC) return null;
            if (!fingerprint.equals(in.s())) return null;
            long at = in.l();
            int channels = in.i();
            Map<String, Guide.Builder> b = new HashMap<>(Math.max(16, channels * 2));
            PicLinks.Builder links = new PicLinks.Builder();
            for (int c = 0; c < channels; c++) {
                String key = in.s();
                int n = in.i();
                Long from = since.get(key);
                long keepFrom = from != null ? from : behind;
                Guide.Builder bl = null;
                long last = 0;
                for (int i = 0; i < n; i++) {
                    long start = last + in.l(), stop = start + in.l();
                    last = start;
                    String title = in.s(), desc = in.s(), pic = in.s();
                    byte kind = (byte) in.b();
                    if (stop < keepFrom) continue;
                    if (bl == null) b.put(key, bl = new Guide.Builder());
                    int p = pic.isEmpty() || links.bytes() > Guide.PIC_BUDGET ? -1 : links.add(pic);
                    bl.add(start, stop, title, desc, p, kind);
                }
            }
            PicLinks all = links.build();
            Map<String, Guide.Schedule> g = new HashMap<>(Math.max(16, b.size() * 2));
            for (Map.Entry<String, Guide.Builder> e : b.entrySet()) g.put(e.getKey(), e.getValue().build(all));
            return new Got(g, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
