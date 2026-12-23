package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PlaylistFault;
import com.gathin.broadcast.PlaylistStatus;

import java.io.BufferedInputStream;
import java.io.Closeable;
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
 * nothing changed (no body: the phone's own copy stands). Every answer's digest is worked out as it is read, so one the
 * same as last time (same()) needs nothing done with it. What is kept for an address is kept under its hash, never the
 * address itself. As Homefield TV's.
 */
final class Fetch {
    private Fetch() {}

    static final String AGENT = "TVHome-phone/1.0";
    private static final String PREFS = "fetched";

    /** An answer: its body as it comes (null when the server said nothing changed), and what to keep of it once read. */
    static final class Answer implements Closeable {
        final InputStream body;
        final boolean notModified;
        final String key, etag, modified;
        private final MessageDigest md;
        private final Counting counted;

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
            if (md == null) return "";
            try {
                return hex(((MessageDigest) md.clone()).digest());
            } catch (CloneNotSupportedException e) {
                return "";
            }
        }

        long bytes() {
            return counted == null ? 0 : counted.n;
        }

        @Override public void close() throws IOException {
            if (body != null) body.close();
        }
    }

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

    /** The address read: with conditional (and a context), what the server said last time sent back (a 304: no body). */
    static Answer get(Context c, String url, String agent, boolean conditional) throws IOException {
        String key = key(url);
        String[] kept = c == null ? null : kept(c, key);
        StartClock.fetched();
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
            raw = new BufferedInputStream(h.getInputStream(), 64 * 1024);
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

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String hex(byte[] d) {
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return b.toString();
    }

    /** Pure: an address's hash (SHA-1, hex): the key what is kept for it is kept under, never the address. */
    static String key(String url) {
        try {
            return hex(MessageDigest.getInstance("SHA-1").digest((url == null ? "" : url).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url == null ? 0 : url.hashCode());
        }
    }

    static String[] kept(Context c, String key) {
        String v = prefs(c).getString(key, null);
        if (v == null) return null;
        String[] p = v.split("\t", -1);
        return p.length < 3 ? null : p;
    }

    /** What an answer read whole says, kept (once what it gave is in the phone's own copy). */
    static void keep(Context c, Answer a) {
        if (c == null || a == null || a.notModified) return;
        prefs(c).edit().putString(a.key, clean(a.etag) + "\t" + clean(a.modified) + "\t" + a.digest()).apply();
    }

    /** Whether an answer is the very one read last time (the server said so, or its digest is the same). */
    static boolean same(Context c, Answer a) {
        if (c == null || a == null || a.notModified) return a != null && a.notModified;
        String[] k = kept(c, a.key);
        String d = a.digest();
        return k != null && !d.isEmpty() && d.equals(k[2]);
    }

    static void forget(Context c) {
        prefs(c).edit().clear().apply();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }
}
