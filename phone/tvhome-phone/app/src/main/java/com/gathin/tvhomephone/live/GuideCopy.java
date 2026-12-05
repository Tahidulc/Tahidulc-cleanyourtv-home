package com.gathin.tvhomephone.live;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The guide's disk copy in Packed's binary form (guide.bin), drawn at once as the app opens: each guide channel's programmes
 * once with every channel key showing it (shared in memory too),
 * in time order as its arrays (start, stop, title, description, picture, kind), every title and description written
 * once however many programmes share it, read straight back into the guide's arrays (no line split, no number parsed,
 * nothing sorted again), less what has ended. Nothing past WINDOW_MS ahead is kept. guide.tsv, the text copy before it,
 * is still read once when it is all there is.
 */
final class GuideCopy {
    private GuideCopy() {}

    static final int MAGIC = 0x54484732, MAGIC_V1 = 0x54484731; // "THG2"; "THG1": Packed's table before SHARE_MAX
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
        // Each schedule once (shared by the keys showing the same guide channel), with its keys.
        Map<Guide.Schedule, java.util.List<String>> keys = new java.util.IdentityHashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) keys.computeIfAbsent(e.getValue(), x -> new java.util.ArrayList<>(2)).add(e.getKey());
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.s(fingerprint);
            o.l(at);
            o.i(keys.size());
            long to = now + WINDOW_MS;
            for (Map.Entry<Guide.Schedule, java.util.List<String>> e : keys.entrySet()) {
                Guide.Schedule s = e.getKey();
                int n = 0;
                while (n < s.start.length && s.start[n] < to) n++;
                o.i(e.getValue().size());
                for (String k : e.getValue()) o.s(k);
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
            int magic = in.i();
            if (magic == MAGIC_V1) in.legacy();
            else if (magic != MAGIC) return null;
            if (!fingerprint.equals(in.s())) return null;
            long at = in.l();
            int channels = in.i();
            PicLinks.Builder links = new PicLinks.Builder();
            Map<Object[], java.util.List<String>> parts = new java.util.LinkedHashMap<>();
            for (int c = 0; c < channels; c++) {
                java.util.List<String> keyList = new java.util.ArrayList<>(2);
                if (magic == MAGIC) {
                    int kn = in.i();
                    for (int i = 0; i < kn; i++) keyList.add(in.s());
                } else {
                    keyList.add(in.s());
                }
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
                parts.put(new Object[]{java.util.Arrays.copyOf(st, k), java.util.Arrays.copyOf(en, k), java.util.Arrays.copyOf(ti, k),
                        java.util.Arrays.copyOf(de, k), pi == null ? null : java.util.Arrays.copyOf(pi, k),
                        ki == null ? null : java.util.Arrays.copyOf(ki, k)}, keyList);
            }
            PicLinks all = links.build();
            Map<String, Guide.Schedule> g = new HashMap<>(Math.max(16, parts.size() * 2));
            for (Map.Entry<Object[], java.util.List<String>> e : parts.entrySet()) {
                Object[] p = e.getKey();
                Guide.Schedule sch = new Guide.Schedule((long[]) p[0], (long[]) p[1], (String[]) p[2], (String[]) p[3], (int[]) p[4], all,
                        (byte[]) p[5]);
                for (String key : e.getValue()) g.put(key, sch);
            }
            return new Got(g, at);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
