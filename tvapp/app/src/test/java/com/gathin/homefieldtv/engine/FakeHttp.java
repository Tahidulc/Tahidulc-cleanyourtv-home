package com.gathin.homefieldtv.engine;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;

/**
 * A made-up web server on this machine for the timing tests, as slow as the family's own internet: each request waits
 * its server's time to first byte, a new connection its set-up (TCP and TLS), and the bytes come no faster than one
 * connection's speed and the line's speed shared by all. Pages by their path and query; gzip when asked for and allowed;
 * ETag and Last-Modified answered with 304 when nothing changed. Counts what was asked, how many at once, the bytes.
 * Nothing in it is real.
 */
public final class FakeHttp implements AutoCloseable {
    /** One page: its body, type, and what the server does with it. */
    public static final class Page {
        final byte[] body, gz;
        final String type, etag;
        final long modified;
        final int firstByteMs;

        Page(byte[] body, String type, boolean gzip, String etag, long modified, int firstByteMs) {
            this.body = body;
            this.gz = gzip ? gzip(body) : null;
            this.type = type;
            this.etag = etag;
            this.modified = modified;
            this.firstByteMs = firstByteMs;
        }
    }

    private final ServerSocket server;
    private final Map<String, Page> pages = new ConcurrentHashMap<>();
    /** Each request's time to first byte (ms), a new connection's set-up (ms). */
    public volatile int latencyMs, connectMs;
    /** One connection's most, the line's most shared by all (bytes a second; 0 for no limit). */
    public volatile long connBytesPerSec, lineBytesPerSec;
    private final Object line = new Object();
    private long lineFreeAt;
    public final AtomicInteger requests = new AtomicInteger(), notModified = new AtomicInteger(), connections = new AtomicInteger(),
            open = new AtomicInteger(), mostOpen = new AtomicInteger();
    public final AtomicLong bytes = new AtomicLong();
    private final Map<String, AtomicInteger> byPath = new ConcurrentHashMap<>();
    /** Told as each request starts (the tests' own watch: what overlapped with what), its path given. */
    public volatile java.util.function.Consumer<String> onRequest;
    private volatile boolean closed;

    public FakeHttp(int latencyMs, int connectMs, long connBytesPerSec, long lineBytesPerSec) throws IOException {
        this.latencyMs = latencyMs;
        this.connectMs = connectMs;
        this.connBytesPerSec = connBytesPerSec;
        this.lineBytesPerSec = lineBytesPerSec;
        server = new ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(this::accept, "fake-http");
        t.setDaemon(true);
        t.start();
    }

    /** The server's base address ("http://127.0.0.1:port"). */
    public String base() {
        return "http://127.0.0.1:" + server.getLocalPort();
    }

    /** A page at a path (with its query, as asked), served plain or gzipped, with no ETag or date. */
    public void put(String pathAndQuery, byte[] body, String type, boolean gzip) {
        put(pathAndQuery, body, type, gzip, null, 0, 0);
    }

    /** A page with its validators (null / 0 for none) and its own extra time to first byte. */
    public void put(String pathAndQuery, byte[] body, String type, boolean gzip, String etag, long modified, int extraFirstByteMs) {
        pages.put(pathAndQuery, new Page(body, type, gzip, etag, modified, extraFirstByteMs));
    }

    public void remove(String pathAndQuery) {
        pages.remove(pathAndQuery);
    }

    /** How many requests a path had (its query left out). */
    public int asked(String path) {
        AtomicInteger n = byPath.get(path);
        return n == null ? 0 : n.get();
    }

    /** The counts from nothing. */
    public void resetCounts() {
        requests.set(0);
        notModified.set(0);
        connections.set(0);
        mostOpen.set(open.get());
        bytes.set(0);
        byPath.clear();
    }

    @Override public void close() throws IOException {
        closed = true;
        server.close();
    }

    private void accept() {
        while (!closed) {
            try {
                Socket s = server.accept();
                connections.incrementAndGet();
                Thread t = new Thread(() -> serve(s), "fake-http-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket s) {
        try (Socket sock = s) {
            sock.setTcpNoDelay(true);
            sleep(connectMs);
            InputStream in = new BufferedInputStream(sock.getInputStream());
            OutputStream out = sock.getOutputStream();
            while (true) {
                String request = readLine(in);
                if (request == null || request.isEmpty()) return;
                Map<String, String> h = new HashMap<>();
                for (String l; (l = readLine(in)) != null && !l.isEmpty(); ) {
                    int c = l.indexOf(':');
                    if (c > 0) h.put(l.substring(0, c).trim().toLowerCase(Locale.ROOT), l.substring(c + 1).trim());
                }
                String[] parts = request.split(" ");
                if (parts.length < 2) return;
                boolean keep = !"close".equalsIgnoreCase(h.get("connection"));
                answer(parts[0], parts[1], h, out, keep);
                if (!keep) return;
            }
        } catch (IOException ignored) {
            // the client went
        }
    }

    private void answer(String method, String target, Map<String, String> h, OutputStream out, boolean keep) throws IOException {
        requests.incrementAndGet();
        int now = open.incrementAndGet();
        mostOpen.accumulateAndGet(now, Math::max);
        String path = target.contains("?") ? target.substring(0, target.indexOf('?')) : target;
        byPath.computeIfAbsent(path, k -> new AtomicInteger()).incrementAndGet();
        try {
            java.util.function.Consumer<String> tell = onRequest;
            if (tell != null) tell.accept(target);
            Page p = pages.get(target);
            if (p == null) p = pages.get(path);
            sleep(latencyMs + (p == null ? 0 : p.firstByteMs));
            String conn = keep ? "keep-alive" : "close";
            if (p == null) {
                head(out, "404 Not Found", "text/plain", 0, null, conn, null, 0);
                return;
            }
            boolean same = p.etag != null && p.etag.equals(h.get("if-none-match"))
                    || p.modified > 0 && h.containsKey("if-modified-since") && !h.containsKey("if-none-match")
                    && p.modified / 1000 <= since(h.get("if-modified-since")) / 1000;
            if (same) {
                notModified.incrementAndGet();
                head(out, "304 Not Modified", null, -1, null, conn, p.etag, p.modified);
                return;
            }
            String ae = h.get("accept-encoding");
            boolean gz = p.gz != null && ae != null && ae.toLowerCase(Locale.ROOT).contains("gzip");
            byte[] b = gz ? p.gz : p.body;
            head(out, "200 OK", p.type, b.length, gz ? "gzip" : null, conn, p.etag, p.modified);
            if (!"HEAD".equals(method)) send(out, b);
        } finally {
            open.decrementAndGet();
        }
    }

    private static long since(String httpDate) {
        try {
            return java.time.ZonedDateTime.parse(httpDate, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static void head(OutputStream out, String status, String type, long length, String encoding, String conn, String etag,
                             long modified) throws IOException {
        StringBuilder b = new StringBuilder("HTTP/1.1 ").append(status).append("\r\n");
        if (type != null) b.append("Content-Type: ").append(type).append("\r\n");
        if (length >= 0) b.append("Content-Length: ").append(length).append("\r\n");
        if (encoding != null) b.append("Content-Encoding: ").append(encoding).append("\r\n");
        if (etag != null) b.append("ETag: ").append(etag).append("\r\n");
        if (modified > 0) {
            b.append("Last-Modified: ").append(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
                    .format(java.time.Instant.ofEpochMilli(modified).atZone(java.time.ZoneOffset.UTC))).append("\r\n");
        }
        b.append("Connection: ").append(conn).append("\r\n\r\n");
        out.write(b.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    /** The body at the connection's and the line's speed, in slices. */
    private void send(OutputStream out, byte[] b) throws IOException {
        int slice = 16 * 1024;
        long start = System.nanoTime();
        for (int at = 0; at < b.length; at += slice) {
            int n = Math.min(slice, b.length - at);
            long conn = connBytesPerSec, lineRate = lineBytesPerSec;
            long dueConn = conn <= 0 ? 0 : start + (long) ((at + n) * 1e9 / conn);
            long dueLine = 0;
            if (lineRate > 0) {
                synchronized (line) {
                    long t = Math.max(System.nanoTime(), lineFreeAt);
                    lineFreeAt = t + (long) (n * 1e9 / lineRate);
                    dueLine = lineFreeAt;
                }
            }
            long wait = Math.max(dueConn, dueLine) - System.nanoTime();
            if (wait > 0) sleepNanos(wait);
            out.write(b, at, n);
            bytes.addAndGet(n);
        }
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        for (int c; (c = in.read()) >= 0; ) {
            if (c == '\n') {
                byte[] a = b.toByteArray();
                int n = a.length > 0 && a[a.length - 1] == '\r' ? a.length - 1 : a.length;
                return new String(a, 0, n, StandardCharsets.ISO_8859_1);
            }
            b.write(c);
        }
        return b.size() == 0 ? null : b.toString("ISO-8859-1");
    }

    static byte[] gzip(byte[] b) {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream(Math.max(64, b.length / 6));
            try (GZIPOutputStream g = new GZIPOutputStream(o, 64 * 1024)) {
                g.write(b);
            }
            return o.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void sleep(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepNanos(long ns) {
        try {
            Thread.sleep(ns / 1_000_000L, (int) (ns % 1_000_000L));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
