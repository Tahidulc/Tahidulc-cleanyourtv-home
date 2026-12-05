package com.gathin.broadcast;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The apps' disk copies in a compact binary form, read back far quicker than text (no line split, no number parsed,
 * no regular expression): numbers as variable-length integers, and each short string written once and after that as a
 * reference to its first time (a guide's titles, a catalogue's categories, years and kinds repeat thousands of times),
 * so a string read again is the very one read before; the long ones (nearly all different) written whole each time. Streamed both ways, never all of a file in memory. A copy is
 * written to a part file and put in place whole (out(): close() renames it), so a copy is never half there. Shared by
 * Homefield TV and the phone app.
 */
public final class Packed {
    private Packed() {}

    /** Strings longer than this are cut (a description past a guide's budget, a broken line): never a huge allocation. */
    static final int MAX_STRING = 1 << 16;
    /**
     * Only strings this short (UTF-8 bytes) are written once and referred to after, and at most SHARE_MOST of them: the
     * ones that repeat (titles, categories, years, kinds, user agents). The long ones (addresses, plots) are nearly all
     * different, and remembering every one of them made writing a 200,000-title catalogue hold a map of millions of
     * strings (the Streamer's heap at its limit as the app started, 4 Dec).
     */
    static final int SHARE_MAX = 80, SHARE_MOST = 1 << 18;

    /** Pure: whether a string of n bytes is one the table keeps, with had in it already (writer and reader alike). */
    static boolean shared(int n, int had) {
        return n <= SHARE_MAX && had < SHARE_MOST;
    }

    /** A copy being written: to file's ".part", renamed over file by commit(); close() without commit() leaves no part. */
    public static final class Out implements Closeable {
        private final OutputStream out;
        private final File file, part;
        private final Map<String, Integer> seen = new HashMap<>();
        private boolean committed;

        public Out(File file) throws IOException {
            this.file = file;
            this.part = new File(file.getPath() + ".part");
            this.out = new BufferedOutputStream(new FileOutputStream(part), 1 << 16);
        }

        /** Pure, for the tests: into any stream (commit() only flushes). */
        public Out(OutputStream to) {
            this.file = null;
            this.part = null;
            this.out = to;
        }

        public void b(int v) throws IOException {
            out.write(v);
        }

        /** A non-negative int in 1 to 5 bytes (a negative one takes 5). */
        public void i(int v) throws IOException {
            long u = v & 0xffffffffL;
            while (u >= 0x80) {
                out.write((int) (u & 0x7f) | 0x80);
                u >>>= 7;
            }
            out.write((int) u);
        }

        /** A long, zig-zag coded (small either side of 0: few bytes). */
        public void l(long v) throws IOException {
            long u = (v << 1) ^ (v >> 63);
            while ((u & ~0x7fL) != 0) {
                out.write((int) (u & 0x7f) | 0x80);
                u >>>= 7;
            }
            out.write((int) u);
        }

        /** A string: "" as one byte, one seen before as its reference, else its UTF-8 bytes once. */
        public void s(String s) throws IOException {
            if (s == null || s.isEmpty()) {
                i(0);
                return;
            }
            Integer had = seen.get(s);
            if (had != null) {
                // Odd: a reference to the had-th string written.
                i((had << 1) | 1);
                return;
            }
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            int n = Math.min(b.length, MAX_STRING);
            i(n << 1);
            out.write(b, 0, n);
            if (shared(n, seen.size())) seen.put(s, seen.size());
        }

        /** Flushed and put in place over the old copy. */
        public void commit() throws IOException {
            out.flush();
            if (file == null) return;
            out.close();
            committed = true;
            if (!part.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                if (!part.renameTo(file)) throw new IOException("copy not put in place");
            }
        }

        @Override public void close() throws IOException {
            if (file == null) {
                out.flush();
                return;
            }
            if (!committed) {
                try {
                    out.close();
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    part.delete();
                }
            }
        }
    }

    /** A copy being read back. */
    public static final class In implements Closeable {
        private final InputStream in;
        private final List<String> strings = new ArrayList<>();
        private byte[] buf = new byte[256];
        /** A copy written before SHARE_MAX (every string in the table, up to 4M): legacy(). */
        private boolean legacy;

        public In(File f) throws IOException {
            this(new BufferedInputStream(new FileInputStream(f), 1 << 16));
        }

        public In(InputStream in) {
            this.in = in;
        }

        /** The copy was written by the Packed before SHARE_MAX (its own MAGIC says so): read with its rule. */
        public void legacy() {
            legacy = true;
        }

        public int b() throws IOException {
            int v = in.read();
            if (v < 0) throw new EOFException();
            return v;
        }

        public int i() throws IOException {
            int v = 0, shift = 0;
            for (int k = 0; k < 5; k++) {
                int x = b();
                v |= (x & 0x7f) << shift;
                if ((x & 0x80) == 0) return v;
                shift += 7;
            }
            throw new IOException("bad number");
        }

        public long l() throws IOException {
            long u = 0;
            int shift = 0;
            for (int k = 0; k < 10; k++) {
                int x = b();
                u |= (long) (x & 0x7f) << shift;
                if ((x & 0x80) == 0) return (u >>> 1) ^ -(u & 1);
                shift += 7;
            }
            throw new IOException("bad number");
        }

        public String s() throws IOException {
            int h = i();
            if (h == 0) return "";
            if ((h & 1) != 0) {
                int at = h >>> 1;
                if (at >= strings.size()) throw new IOException("bad string");
                return strings.get(at);
            }
            int n = h >>> 1;
            if (n > MAX_STRING) throw new IOException("bad string");
            if (n > buf.length) buf = new byte[Math.max(n, buf.length * 2)];
            for (int got = 0; got < n; ) {
                int r = in.read(buf, got, n - got);
                if (r < 0) throw new EOFException();
                got += r;
            }
            String s = new String(buf, 0, n, StandardCharsets.UTF_8);
            // As the writer counts them.
            if (legacy ? strings.size() < 1 << 22 : shared(n, strings.size())) strings.add(s);
            return s;
        }

        @Override public void close() throws IOException {
            in.close();
        }
    }
}
