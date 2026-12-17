package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.PicLinks;

import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The guide's disk copy (guide.bin), drawn at once as the app starts: each guide channel's programmes once as its arrays
 * (start, stop, title, description, picture, kind) with every channel key that shows it (the same channel in each
 * playlist and each quality shares one schedule, in the copy and in memory), the channels watched first ahead of the
 * rest. Every string but the pictures is written once and after that as a reference to its first time (HFG4): a
 * description shown on a channel and its +1, or repeated through the week, is one string read back, as it was one string
 * read from the guide (the copies before shared only the short strings, Packed's, so every start held each description
 * again: a 30,000-channel guide 37 MB read back against 28 MB read from its servers, GuideSpeedTest). Read back it is the
 * guide as it was, less what has ended (only a channel's catch-up keeps its past), and nothing past the window kept
 * (WINDOW_MS on); what is not kept is passed over, not made (readKeys made the whole guide's strings to find a few
 * channels). Written and read with buffers of its own (Packed read a byte at a time through a synchronized stream). The
 * copies before it (HFG1 to HFG3, Packed's form) are still read; guide.tsv still read once when it is all there is.
 */
final class GuideCopy {
    private GuideCopy() {}

    static final int MAGIC = 0x48464732, MAGIC_V1 = 0x48464731; // "HFG2", "HFG1"
    /** "HFG3": as HFG2, with the channels watched first (Library.guideFirst) written ahead of the rest, and how many. */
    static final int MAGIC_V3 = 0x48464733;
    /** "HFG4": as HFG3, every string but the pictures written once (descriptions too), by GuideCopy's own writer. */
    static final int MAGIC_V4 = 0x48464734;
    /** The most of the guide kept ahead of now in the copy (a guide that gives more is cut to it). */
    static final long WINDOW_MS = 3 * 86_400_000L;
    /** A string's most bytes in the copy (as Packed's): never a huge allocation from a broken copy. */
    static final int MAX_STRING = 1 << 16;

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
        try (Out o = new Out(f)) {
            o.i(MAGIC_V4);
            o.s(fingerprint);
            o.l(at);
            o.i(keys.size());
            o.i(ahead.size());
            long to = now + WINDOW_MS;
            for (List<Map.Entry<Guide.Schedule, List<String>>> part : Arrays.asList(ahead, after)) {
                for (Map.Entry<Guide.Schedule, List<String>> e : part) {
                    o.i(e.getValue().size());
                    for (String k : e.getValue()) o.s(k);
                    programmes(o, e.getKey(), to);
                }
            }
            o.commit();
        }
    }

    private static void programmes(Out o, Guide.Schedule s, long to) throws IOException {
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
            o.s(s.pic(i), true);
            o.b(s.kind == null || i >= s.kind.length ? 0 : s.kind[i] & 0xff);
        }
    }

    /**
     * The copy read back for these playlists (null: none, or another playlists' or broken). since: how far back a
     * channel keeps its programmes (its catch-up), by key; the others from behind. Pictures kept to Guide's budget.
     */
    static Got read(File f, String fingerprint, Map<String, Long> since, long behind) {
        return scan(f, fingerprint, since, behind, false, null, 0, false, null);
    }

    /**
     * Only the copy's first part, the channels watched first (Got.rest: there is more, for readRest), or, from a copy
     * with no such part (or nothing after it), the whole of it as read() reads it.
     */
    static Got readFirst(File f, String fingerprint, Map<String, Long> since, long behind) {
        return scan(f, fingerprint, since, behind, true, null, 0, false, null);
    }

    /**
     * The rest after the first part (readFirst), into to chunk schedules at a time (each part its own pictures' table,
     * Guide's budget kept across them). False when the copy is gone, broken, another playlists', or to stopped it.
     */
    static boolean readRest(File f, String fingerprint, Map<String, Long> since, long behind, int chunk, Chunks to) {
        return readRest(f, fingerprint, since, behind, chunk, false, to);
    }

    /** As above; growing: each part twice the one before (the screens told a few times, not once every chunk). */
    static boolean readRest(File f, String fingerprint, Map<String, Long> since, long behind, int chunk, boolean growing, Chunks to) {
        return scan(f, fingerprint, since, behind, false, null, Math.max(1, chunk), growing, to) != null;
    }

    /** Only the schedules showing one of these keys (a channel a screen shows before the rest is read): as soon as all are. */
    static Got readKeys(File f, String fingerprint, Map<String, Long> since, long behind, Set<String> only) {
        return scan(f, fingerprint, since, behind, false, only, 0, false, null);
    }

    /** Stops a scan whose chunks are no longer wanted. */
    private static final class Stopped extends RuntimeException {
        Stopped() {
            super(null, null, false, false);
        }
    }

    private static Got scan(File f, String fingerprint, Map<String, Long> since, long behind, boolean firstOnly, Set<String> only,
                            int chunk, boolean growing, Chunks to) {
        if (!f.exists()) return null;
        try (In in = new In(f)) {
            int magic = in.i();
            if (magic == MAGIC_V1) in.rule = In.LEGACY;
            else if (magic == MAGIC || magic == MAGIC_V3) in.rule = In.SHORT;
            else if (magic == MAGIC_V4) in.rule = In.ALL;
            else return null;
            if (!fingerprint.equals(in.s())) return null;
            long at = in.l();
            int n = in.i();
            int first = magic == MAGIC_V3 || magic == MAGIC_V4 ? in.i() : 0;
            // The rest alone: only from a copy that has a first part read before.
            if (to != null && (first <= 0 || magic != MAGIC_V3 && magic != MAGIC_V4)) return null;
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
                    // A programme not kept passed over: its strings not made.
                    boolean want = bl != null && stop >= keepFrom;
                    String title = in.s(want, false), desc = in.s(want, false), pic = in.s(want, true);
                    byte kind = (byte) in.b();
                    if (!want) continue;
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
                    if (growing) chunk = (int) Math.min(Integer.MAX_VALUE / 2, chunk * 2L);
                    g = new HashMap<>(Math.min(chunk, n) * 2);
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

    // ---- the copy's own form: numbers as Packed writes them, every string once -------------------------------------

    /**
     * A copy being written (HFG4): to f's ".part", put in place by commit(). Numbers as Packed writes them (variable
     * length, longs zig-zag); a string "" as 0, one written before as its index (odd), else its UTF-8 bytes (even: their
     * count), every one of them kept in the table (its own: Packed keeps only the short ones).
     */
    static final class Out implements Closeable {
        private final File file, part;
        private final OutputStream out;
        private final byte[] buf = new byte[1 << 16];
        private int pos;
        private final Index seen = new Index();
        private boolean committed;

        Out(File file) throws IOException {
            this.file = file;
            this.part = new File(file.getPath() + ".part");
            this.out = new FileOutputStream(part);
        }

        private void room(int k) throws IOException {
            if (pos + k > buf.length) flush();
        }

        private void flush() throws IOException {
            out.write(buf, 0, pos);
            pos = 0;
        }

        void b(int v) throws IOException {
            room(1);
            buf[pos++] = (byte) v;
        }

        void i(int v) throws IOException {
            room(5);
            long u = v & 0xffffffffL;
            while (u >= 0x80) {
                buf[pos++] = (byte) ((u & 0x7f) | 0x80);
                u >>>= 7;
            }
            buf[pos++] = (byte) u;
        }

        void l(long v) throws IOException {
            room(10);
            long u = (v << 1) ^ (v >> 63);
            while ((u & ~0x7fL) != 0) {
                buf[pos++] = (byte) ((u & 0x7f) | 0x80);
                u >>>= 7;
            }
            buf[pos++] = (byte) u;
        }

        void s(String s) throws IOException {
            s(s, false);
        }

        /** loose: a programme's picture, written whole each time and kept out of the table (In.s's loose). */
        void s(String s, boolean loose) throws IOException {
            if (s == null || s.isEmpty()) {
                i(0);
                return;
            }
            int had = loose ? -1 : seen.get(s);
            if (had >= 0) {
                i((had << 1) | 1);
                return;
            }
            int len = s.length();
            boolean ascii = len <= MAX_STRING;
            for (int k = 0; k < len && ascii; k++) ascii = s.charAt(k) < 0x80;
            if (ascii) {
                // At most MAX_STRING bytes: the buffer's size, so it fits once flushed.
                i(len << 1);
                room(len);
                for (int k = 0; k < len; k++) buf[pos++] = (byte) s.charAt(k);
            } else {
                byte[] b = s.getBytes(StandardCharsets.UTF_8);
                int n = Math.min(b.length, MAX_STRING);
                i(n << 1);
                if (n > buf.length - pos) {
                    flush();
                    out.write(b, 0, n);
                } else {
                    System.arraycopy(b, 0, buf, pos, n);
                    pos += n;
                }
            }
            if (!loose) seen.put(s, seen.size);
        }

        /** Flushed and put in place over the old copy. */
        void commit() throws IOException {
            flush();
            out.close();
            committed = true;
            if (!part.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                if (!part.renameTo(file)) throw new IOException("copy not put in place");
            }
        }

        @Override public void close() throws IOException {
            if (committed) return;
            try {
                out.close();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
            }
        }
    }

    /** Strings to the index they were first written at (open addressing: no entry or boxed number made a string). */
    static final class Index {
        private String[] keys = new String[1 << 12];
        private int[] vals = new int[1 << 12];
        int size;

        int get(String s) {
            int mask = keys.length - 1;
            for (int h = mix(s.hashCode()) & mask; ; h = (h + 1) & mask) {
                String k = keys[h];
                if (k == null) return -1;
                if (k == s || k.equals(s)) return vals[h];
            }
        }

        void put(String s, int v) {
            if ((size + 1) * 2 > keys.length) grow();
            int mask = keys.length - 1;
            int h = mix(s.hashCode()) & mask;
            while (keys[h] != null) h = (h + 1) & mask;
            keys[h] = s;
            vals[h] = v;
            size++;
        }

        private void grow() {
            String[] ok = keys;
            int[] ov = vals;
            keys = new String[ok.length * 2];
            vals = new int[ok.length * 2];
            int mask = keys.length - 1;
            for (int j = 0; j < ok.length; j++) {
                if (ok[j] == null) continue;
                int h = mix(ok[j].hashCode()) & mask;
                while (keys[h] != null) h = (h + 1) & mask;
                keys[h] = ok[j];
                vals[h] = ov[j];
            }
        }

        private static int mix(int h) {
            h *= 0x9E3779B9;
            return h ^ (h >>> 16);
        }
    }

    /**
     * A copy being read back, any of its forms: its strings' table kept by the rule it was written with (ALL: HFG4's
     * every string but the pictures; SHORT: Packed's, up to SHARE_MAX bytes and SHARE_MOST of them; LEGACY: Packed's
     * before that). A string not wanted (a schedule not asked for, a programme ended) is passed over, not made: only
     * where it is in the file kept, read from there if one asked for later refers to it.
     */
    static final class In implements Closeable {
        static final int ALL = 0, SHORT = 1, LEGACY = 2;
        /** Packed's rule for the copies it wrote (Packed.SHARE_MAX, Packed.SHARE_MOST). */
        static final int SHARE_MAX = 80, SHARE_MOST = 1 << 18;
        int rule = ALL;
        private final File file;
        private final InputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int pos, lim;
        /** Where in the file buf starts. */
        private long base;
        /** The table: each string's place in the file, and the string once made (null: passed over so far). */
        private int[] at = new int[1024];
        private String[] strings = new String[1024];
        private int count;
        /** For a string passed over and referred to later. */
        private RandomAccessFile far;
        private byte[] farBuf;

        In(File f) throws IOException {
            this.file = f;
            this.in = new FileInputStream(f);
        }

        private boolean fill() throws IOException {
            if (pos < lim) return true;
            int r = in.read(buf, 0, buf.length);
            if (r <= 0) return false;
            base += lim;
            pos = 0;
            lim = r;
            return true;
        }

        int b() throws IOException {
            if (pos >= lim && !fill()) throw new EOFException();
            return buf[pos++] & 0xff;
        }

        int i() throws IOException {
            int v = 0, shift = 0;
            for (int k = 0; k < 5; k++) {
                int x = pos < lim ? buf[pos++] & 0xff : b();
                v |= (x & 0x7f) << shift;
                if ((x & 0x80) == 0) return v;
                shift += 7;
            }
            throw new IOException("bad number");
        }

        long l() throws IOException {
            long u = 0;
            int shift = 0;
            for (int k = 0; k < 10; k++) {
                int x = pos < lim ? buf[pos++] & 0xff : b();
                u |= (long) (x & 0x7f) << shift;
                if ((x & 0x80) == 0) return (u >>> 1) ^ -(u & 1);
                shift += 7;
            }
            throw new IOException("bad number");
        }

        String s() throws IOException {
            return s(true, false);
        }

        /**
         * The next string: want false passes it over (null back); loose, a programme's picture, which HFG4 keeps out of
         * its table (made once a programme, as from the guide: the table held every picture while written and read).
         */
        String s(boolean want, boolean loose) throws IOException {
            long head = base + pos;
            int h = i();
            if (h == 0) return "";
            if ((h & 1) != 0) {
                int k = h >>> 1;
                if (k >= count) throw new IOException("bad string");
                if (!want) return null;
                String s = strings[k];
                if (s == null) strings[k] = s = far(at[k]);
                return s;
            }
            int n = h >>> 1;
            if (n > MAX_STRING) throw new IOException("bad string");
            String s = null;
            if (want) {
                if (lim - pos >= n) {
                    s = new String(buf, pos, n, StandardCharsets.UTF_8);
                    pos += n;
                } else {
                    byte[] b = new byte[n];
                    for (int got = 0; got < n; ) {
                        if (pos >= lim && !fill()) throw new EOFException();
                        int k = Math.min(n - got, lim - pos);
                        System.arraycopy(buf, pos, b, got, k);
                        pos += k;
                        got += k;
                    }
                    s = new String(b, 0, n, StandardCharsets.UTF_8);
                }
            } else {
                for (int left = n; left > 0; ) {
                    if (pos >= lim && !fill()) throw new EOFException();
                    int k = Math.min(left, lim - pos);
                    pos += k;
                    left -= k;
                }
            }
            boolean kept = rule == ALL ? !loose : rule == SHORT ? n <= SHARE_MAX && count < SHARE_MOST : count < 1 << 22;
            if (kept) {
                if (head > Integer.MAX_VALUE) throw new IOException("copy too big");
                if (count == strings.length) {
                    strings = Arrays.copyOf(strings, count * 2);
                    at = Arrays.copyOf(at, count * 2);
                }
                at[count] = (int) head;
                strings[count++] = s;
            }
            return s;
        }

        /** A string passed over before, made from its place in the file (in the buffer still, or read from there). */
        private String far(int head) throws IOException {
            byte[] b;
            int p, end;
            if (head >= base && head + 8 <= base + lim) {
                b = buf;
                p = (int) (head - base);
                end = lim;
            } else {
                if (far == null) {
                    far = new RandomAccessFile(file, "r");
                    farBuf = new byte[1024];
                }
                far.seek(head);
                b = farBuf;
                p = 0;
                end = Math.max(0, far.read(b, 0, b.length));
            }
            int h = 0;
            for (int shift = 0; ; shift += 7) {
                if (p >= end || shift > 28) throw new IOException("bad string");
                int x = b[p++] & 0xff;
                h |= (x & 0x7f) << shift;
                if ((x & 0x80) == 0) break;
            }
            int n = h >>> 1;
            if ((h & 1) != 0 || n > MAX_STRING) throw new IOException("bad string");
            if (end - p >= n) return new String(b, p, n, StandardCharsets.UTF_8);
            // Longer than what was read: read whole.
            byte[] all = new byte[n];
            int had = end - p;
            System.arraycopy(b, p, all, 0, had);
            if (b == buf) {
                if (far == null) far = new RandomAccessFile(file, "r");
                far.seek(head + (p - (int) (head - base)) + had);
            }
            far.readFully(all, had, n - had);
            return new String(all, 0, n, StandardCharsets.UTF_8);
        }

        @Override public void close() throws IOException {
            try {
                in.close();
            } finally {
                if (far != null) far.close();
            }
        }
    }
}
