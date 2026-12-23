package com.gathin.homefieldtv.engine;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PlaylistFault;
import com.gathin.broadcast.PlaylistStatus;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.GZIPInputStream;

/**
 * Streams a playlist, an API reply or a guide from the family's provider: long read timeouts for large files, gzip
 * asked for and opened whether or not the server says so, and errors that never repeat the address (it can hold the
 * login). Each error keeps its kind beside its words (PlaylistFault: no answer, the HTTP status), so a playlist's
 * state can be told from it. Each read takes its turn (ApiGate: a few at once, none while a stream starts) and, once
 * read whole, leaves its connection to be used again.
 *
 * <p>Asked again (get with conditional): the server's ETag and Last-Modified from last time are sent, and a 304 says
 * nothing changed (no body: the TV's own copy stands). Every answer's digest is worked out as it is read, so one that is
 * the same as last time (same()) needs nothing done with it. What is kept for an address (its validators and digest) is
 * kept under its hash, never the address itself.
 */
final class Fetch {
    private Fetch() {}

    static final String AGENT = "HomefieldTV/1.0";
    private static final String PREFS = "fetched";

    /** An answer: its body as it comes (null when the server said nothing changed), and what to keep of it once read. */
    static final class Answer implements Closeable {
        /** The body, decoded as it is read; null when notModified. */
        final InputStream body;
        final boolean notModified;
        /** The address's hash: what is kept for it is kept under this. */
        final String key;
        final String etag, modified;
        private final MessageDigest md;
        private final Counting counted;
        /** A guide's digest over its programmes only (GuideDigest: its head left out), once read; null: the whole body's. */
        String guideDigest;

        Answer(InputStream body, boolean notModified, String key, String etag, String modified, MessageDigest md, Counting counted) {
            this.body = body;
            this.notModified = notModified;
            this.key = key;
            this.etag = etag == null ? "" : etag;
            this.modified = modified == null ? "" : modified;
            this.md = md;
            this.counted = counted;
        }

        /** The body's digest so far (hex): the whole body's once it has been read to its end. */
        String digest() {
            if (guideDigest != null) return guideDigest;
            if (md == null) return "";
            try {
                byte[] d = ((MessageDigest) md.clone()).digest();
                StringBuilder b = new StringBuilder(d.length * 2);
                for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
                return b.toString();
            } catch (CloneNotSupportedException e) {
                return "";
            }
        }

        /** The body's bytes read so far (as decoded). */
        long bytes() {
            return counted == null ? 0 : counted.n;
        }

        @Override public void close() throws IOException {
            if (body != null) body.close();
        }
    }

    /** Counts what is read through it. */
    static final class Counting extends FilterInputStream {
        long n;

        Counting(InputStream in) {
            super(in);
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) n++;
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int r = super.read(b, off, len);
            if (r > 0) n += r;
            return r;
        }
    }

    /** As it always was: the body, whatever was kept (its turn taken, given back as it is closed). */
    static InputStream open(String url, String agent) throws IOException {
        return get(null, url, agent, false).body;
    }

    /**
     * The address read: with conditional (and a context), what the server said last time sent back (a 304: notModified,
     * no body). The answer must be closed.
     */
    static Answer get(Context c, String url, String agent, boolean conditional) throws IOException {
        String key = key(url);
        String[] kept = c == null ? null : kept(c, key);
        StartClock.fetched();
        RowClock.NET.incrementAndGet();
        if (RowClock.list(url)) RowClock.VOD.incrementAndGet();
        ApiGate.enter();
        HttpURLConnection h;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
        } catch (IllegalArgumentException | java.net.MalformedURLException e) {
            ApiGate.leave();
            throw new PlaylistFault("That address isn't valid", PlaylistStatus.BAD_ADDRESS);
        } catch (IOException e) {
            ApiGate.leave();
            throw new PlaylistFault("Couldn't reach the server", PlaylistStatus.NO_ANSWER);
        }
        h.setConnectTimeout(15_000);
        h.setReadTimeout(60_000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", agent == null || agent.isEmpty() ? AGENT : agent);
        h.setRequestProperty("Accept-Encoding", "gzip");
        if (conditional && kept != null) {
            if (!kept[0].isEmpty()) h.setRequestProperty("If-None-Match", kept[0]);
            if (!kept[1].isEmpty()) h.setRequestProperty("If-Modified-Since", kept[1]);
        }
        int code;
        try {
            code = h.getResponseCode();
        } catch (java.net.UnknownHostException e) {
            fail(h);
            throw new PlaylistFault("Couldn't find that server", PlaylistStatus.NO_ANSWER);
        } catch (java.net.SocketTimeoutException e) {
            fail(h);
            throw new PlaylistFault("The server didn't answer in time", PlaylistStatus.NO_ANSWER);
        } catch (IOException e) {
            fail(h);
            throw new PlaylistFault("Couldn't reach the server", PlaylistStatus.NO_ANSWER);
        }
        String etag = h.getHeaderField("ETag"), modified = h.getHeaderField("Last-Modified");
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
            com.gathin.broadcast.PicFetch.drain(h.getErrorStream());
            ApiGate.leave();
            return new Answer(null, true, key, etag, modified, null, null);
        }
        if (code >= 400) {
            fail(h);
            throw PlaylistFault.http(code == 401 || code == 403 ? "The server refused the login (HTTP " + code + ")" : "The server answered HTTP " + code, code);
        }
        InputStream raw;
        try {
            // Paced on the line's own bytes (before gzip) while a picture needs the line (Pace).
            raw = new BufferedInputStream(new Pace.Paced(h.getInputStream()), 64 * 1024);
            raw.mark(4);
            int b1 = raw.read(), b2 = raw.read();
            raw.reset();
            raw = b1 == 0x1f && b2 == 0x8b ? new GZIPInputStream(raw, 64 * 1024) : raw;
        } catch (IOException e) {
            fail(h);
            throw new PlaylistFault("Couldn't reach the server", PlaylistStatus.NO_ANSWER);
        }
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            md = null;
        }
        Counting counted = new Counting(md == null ? raw : new DigestInputStream(raw, md));
        InputStream body = new FilterInputStream(counted) {
            private boolean ended, closed;

            @Override public int read() throws IOException {
                int b = super.read();
                if (b < 0) ended = true;
                return b;
            }

            @Override public int read(byte[] b, int off, int len) throws IOException {
                int r = super.read(b, off, len);
                if (r < 0) ended = true;
                return r;
            }

            @Override public void close() throws IOException {
                if (closed) return;
                closed = true;
                try {
                    super.close();
                } finally {
                    // Read to its end: the connection is left for the next read (keep-alive); else let go of.
                    if (!ended) h.disconnect();
                    ApiGate.leave();
                }
            }
        };
        return new Answer(body, false, key, etag, modified, md, counted);
    }

    /**
     * An answer read whole into a file first (gzipped at its quickest: a 50 MB guide some 5 MB on the TV's storage), its
     * digest worked out on the way, so one the same as last time (same) is never parsed at all, and one that changed is
     * parsed from the file (open()) as often as needed. close() deletes the file.
     */
    static final class Spool implements Closeable {
        /** What to keep of the answer (keep()) once what it gave is in the TV's own copy. */
        final Answer answer;
        /** The server said nothing changed (no body, no file). */
        final boolean notModified;
        /** The body is the very one read last time (its digest the same): nothing to parse. */
        final boolean same;
        private final File file;

        Spool(Answer answer, File file, boolean same) {
            this.answer = answer;
            this.notModified = answer.notModified;
            this.file = file;
            this.same = same;
        }

        /** The body again, from the file (null when the server said nothing changed). */
        InputStream open() throws IOException {
            if (file == null) return null;
            return new GZIPInputStream(new BufferedInputStream(new java.io.FileInputStream(file), 64 * 1024), 64 * 1024);
        }

        @Override public void close() {
            //noinspection ResultOfMethodCallIgnored
            if (file != null) file.delete();
        }
    }

    /** url read whole into the file into (see Spool), asked with what the server said last time when conditional. */
    static Spool spool(Context c, String url, String agent, boolean conditional, File into) throws IOException {
        return spool(c, url, agent, conditional, into, false);
    }

    /**
     * As above; guide: an XMLTV guide, told the same as last time by its programmes alone (GuideDigest: the head its
     * server writes afresh each time, with the time it was made, left out), so an unchanged guide is never parsed again.
     */
    static Spool spool(Context c, String url, String agent, boolean conditional, File into, boolean guide) throws IOException {
        return spool(c, url, agent, conditional, into, guide, null);
    }

    /** A download let go of because its stop said so (Library: the guide read beside a picture whose buffer drained). */
    static final class Stopped extends IOException {
        Stopped() {
            super("stopped");
        }
    }

    /** As above; stop (null: never): asked at each piece read, true ends the download with Stopped (nothing kept). */
    static Spool spool(Context c, String url, String agent, boolean conditional, File into, boolean guide,
            java.util.function.BooleanSupplier stop) throws IOException {
        Answer a = get(c, url, agent, conditional);
        try {
            if (a.notModified) return new Spool(a, null, true);
            try (java.io.OutputStream o = new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(into), 64 * 1024) {
                {
                    def.setLevel(java.util.zip.Deflater.BEST_SPEED);
                }
            }) {
                GuideDigest g = null;
                if (guide) {
                    try {
                        g = new GuideDigest(MessageDigest.getInstance("MD5"));
                    } catch (NoSuchAlgorithmException e) {
                        g = null;
                    }
                }
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = a.body.read(buf)) >= 0; ) {
                    if (n <= 0) continue;
                    if (stop != null && stop.getAsBoolean()) throw new Stopped();
                    o.write(buf, 0, n);
                    if (g != null) g.update(buf, 0, n);
                }
                if (g != null) a.guideDigest = g.hex();
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                into.delete();
                throw e;
            }
            return new Spool(a, into, same(c, a));
        } finally {
            a.close();
        }
    }

    /** The rest of an answer read (a parser stops at its closing bracket): its digest whole, its connection free again. */
    static void finish(Answer a) throws IOException {
        if (a == null || a.body == null) return;
        byte[] buf = new byte[16 * 1024];
        //noinspection StatementWithEmptyBody
        while (a.body.read(buf) > 0) { }
    }

    private static void fail(HttpURLConnection h) {
        h.disconnect();
        ApiGate.leave();
    }

    // ---- what is kept of each address (its hash): the server's validators and the body's digest ---------------------

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Pure: an address's hash (SHA-1, hex): the key what is kept for it is kept under, never the address. */
    static String key(String url) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest((url == null ? "" : url).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder(d.length * 2);
            for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url == null ? 0 : url.hashCode());
        }
    }

    /** {ETag, Last-Modified, digest} kept for a key ("" each when none), or null with nothing kept. */
    static String[] kept(Context c, String key) {
        String v = prefs(c).getString(key, null);
        if (v == null) return null;
        String[] p = v.split("\t", -1);
        return p.length < 3 ? null : p;
    }

    /** What an answer read whole says, kept (once what it gave is in the TV's own copy): asked again with it next time. */
    static void keep(Context c, Answer a) {
        if (c == null || a == null || a.notModified) return;
        prefs(c).edit().putString(a.key, clean(a.etag) + "\t" + clean(a.modified) + "\t" + a.digest()).apply();
    }

    /** Whether an answer read whole is the very one read last time (its digest the same). */
    static boolean same(Context c, Answer a) {
        if (c == null || a == null || a.notModified) return a != null && a.notModified;
        String[] k = kept(c, a.key);
        String d = a.digest();
        return k != null && !d.isEmpty() && d.equals(k[2]);
    }

    /** Everything kept forgotten (the playlists removed, or their copies gone): the next reads are whole. */
    static void forget(Context c) {
        prefs(c).edit().clear().apply();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }
}
