package com.gathin.tvhomephone.live;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The guide's disk copy in Packed's binary form (guide.bin), drawn at once as the app opens: each channel's programmes
 * in time order as its arrays (start, stop, title, description, picture, kind), every title and description written
 * once however many programmes share it, read straight back into the guide's arrays (no line split, no number parsed,
 * nothing sorted again), less what has ended. Nothing past WINDOW_MS ahead is kept. guide.tsv, the text copy before it,
 * is still read once when it is all there is.
 */
final class GuideCopy {
    private GuideCopy() {}

    static final int MAGIC = 0x54484731; // "THG1"
    static final long WINDOW_MS = 3 * 86_400_000L;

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
                    o.l(s.start[i] - last);
                    o.l(s.stop[i] - s.start[i]);
                    last = s.start[i];
                    o.s(s.title[i]);
                    o.s(s.desc[i]);
                    o.s(s.pic(i));
                    o.b(s.kindCode(i) & 0xff);
                }
            }
            o.commit();
        }
    }

    /** The copy read back for these playlists, programmes ended before from left out; null when there is none. */
    static Got read(File f, String fingerprint, long from) {
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            if (in.i() != MAGIC || !fingerprint.equals(in.s())) return null;
            long at = in.l();
            int channels = in.i();
            PicLinks.Builder links = new PicLinks.Builder();
            Map<String, Object[]> parts = new HashMap<>(Math.max(16, channels * 2));
            for (int c = 0; c < channels; c++) {
                String key = in.s();
                int n = in.i();
                long[] st = new long[n], en = new long[n];
                String[] ti = new String[n], de = new String[n];
                int[] pi = null;
                byte[] ki = null;
                int k = 0;
                long last = 0;
                for (int i = 0; i < n; i++) {
                    long start = last + in.l(), stop = start + in.l();
                    last = start;
                    String title = in.s(), desc = in.s(), pic = in.s();
                    byte kind = (byte) in.b();
                    if (stop < from) continue;
                    st[k] = start;
                    en[k] = stop;
                    ti[k] = title;
                    de[k] = desc;
                    int p = pic.isEmpty() ? -1 : links.add(pic);
                    if (p >= 0 && pi == null) {
                        pi = new int[n];
                        java.util.Arrays.fill(pi, -1);
                    }
                    if (pi != null) pi[k] = p;
                    if (kind != 0 && ki == null) ki = new byte[n];
                    if (ki != null) ki[k] = kind;
                    k++;
                }
                if (k == 0) continue;
                parts.put(key, new Object[]{java.util.Arrays.copyOf(st, k), java.util.Arrays.copyOf(en, k), java.util.Arrays.copyOf(ti, k),
                        java.util.Arrays.copyOf(de, k), pi == null ? null : java.util.Arrays.copyOf(pi, k),
                        ki == null ? null : java.util.Arrays.copyOf(ki, k)});
            }
            PicLinks all = links.build();
            Map<String, Guide.Schedule> g = new HashMap<>(Math.max(16, parts.size() * 2));
            for (Map.Entry<String, Object[]> e : parts.entrySet()) {
                Object[] p = e.getValue();
                g.put(e.getKey(), new Guide.Schedule((long[]) p[0], (long[]) p[1], (String[]) p[2], (String[]) p[3], (int[]) p[4], all,
                        (byte[]) p[5]));
            }
            return new Got(g, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
