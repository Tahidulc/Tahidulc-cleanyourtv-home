package com.gathin.homefieldtv.engine;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.UriUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * The channels either side of the one playing made ready ahead, so a change to them starts sooner, without a second
 * picture decoder (these TVs have few): their streams' hosts looked up (DNS) and, over https, a TLS session made that
 * the player's own connection resumes; and where the provider allows another connection at once, an HLS stream's
 * playlists (the multivariant one and its first variant's media playlist) fetched into a small in-memory store
 * (AheadCache) that the live player's data source reads first (Streams), so the change saves those round trips. No
 * segment is fetched (that would be a second stream's worth of bytes), no stream is opened, and nothing goes through
 * StreamGate (a fetch here never closes the stream playing).
 *
 * <p>Kept small, so it never starves the live picture: one fetch at a time on its own background-priority thread,
 * playlists a few KB every REFRESH_MS; nothing at all while the app's start is held (StartQuiet), while a stream is
 * starting (StreamGate.starting) or while the picture isn't playing (buffering, a stall, between tries: a fetch under
 * way is cut off), and nothing ACTIVE_MS after the last change or channel key (a channel watched a while needs nothing
 * kept ready). A provider that allows one connection (an Xtream account's max_connections) or an M3U whose streams come
 * from the same server as the one playing gets the look-ups only, never a playlist fetch. Nothing of an address is ever
 * logged: it can hold the login.
 */
@OptIn(markerClass = UnstableApi.class)
public final class ZapAhead {
    private ZapAhead() {}

    /** What was fetched ahead, for the live player's data source (Streams). */
    public static final AheadCache CACHE = new AheadCache();

    /** A multivariant playlist kept this long (its variants' addresses can carry a token that runs out). */
    public static final long MASTER_TTL_MS = 30_000L;
    /** A live media playlist kept this long at most (its target duration's worth and a half, if less). */
    public static final long MEDIA_TTL_MS = 8_000L;
    /** How often the playlists kept are fetched again while the remote is active. */
    public static final long REFRESH_MS = 5_000L;
    /** The channels either side are kept ready this long after the last change or channel key. */
    public static final long ACTIVE_MS = 120_000L;
    /** While held (the start, a stream starting, not playing): looked at again this often. */
    static final long HELD_LOOK_MS = 500L;
    /** A host's TLS session made again at most this often. */
    static final long TLS_EVERY_MS = 5 * 60_000L;
    static final int CONNECT_MS = 4_000, READ_MS = 4_000, REDIRECTS = 5;
    /** The thread's name and Java priority (it also asks Android for its background priority). */
    public static final String THREAD_NAME = "homefield-ahead";
    public static final int THREAD_PRIORITY = Thread.MIN_PRIORITY;

    /** A channel to make ready: its stream's address as the player would ask for it, and how it is asked for. */
    public static final class Target {
        final String url, agent, referrer;
        final boolean hls, playlists;

        /** playlists: its HLS playlists may be fetched (the provider allows another connection); else look-ups only. */
        public Target(String url, String agent, String referrer, boolean hls, boolean playlists) {
            this.url = url;
            this.agent = agent == null || agent.isEmpty() ? Fetch.AGENT : agent;
            this.referrer = referrer;
            this.hls = hls;
            this.playlists = playlists && hls;
        }
    }

    private static final Object LOCK = new Object();
    private static List<Target> targets = Collections.emptyList();
    private static long version;
    private static Thread worker;
    private static volatile boolean playing;
    private static volatile long activeAt;
    private static volatile HttpURLConnection inFlight;
    /** Each media playlist's address found in its multivariant one (the worker's own). */
    private static final Map<String, String> VARIANT = new HashMap<>();
    private static final Map<String, Long> TLS_AT = new HashMap<>();
    /** Tests: the fetches made, the look-ups made, since reset. */
    static volatile int fetches, lookups;

    // ---- pure ----------------------------------------------------------------------------------------------------

    /**
     * Pure: the channels to make ready, most likely first: the one the last change went towards (lastDir +1: next, -1:
     * previous), then the other; none twice, never the one playing, never null.
     */
    public static <T> List<T> pick(T cur, T next, T prev, int lastDir, Function<T, String> key) {
        List<T> out = new ArrayList<>(2);
        String at = cur == null ? null : key.apply(cur);
        @SuppressWarnings("unchecked") T[] order = (T[]) new Object[]{lastDir < 0 ? prev : next, lastDir < 0 ? next : prev};
        for (T t : order) {
            if (t == null) continue;
            String k = key.apply(t);
            if (k == null || k.equals(at)) continue;
            boolean seen = false;
            for (T o : out) seen |= k.equals(key.apply(o));
            if (!seen) out.add(t);
        }
        return out;
    }

    /**
     * Pure: how many of the channels either side may have their playlists fetched at once with the one playing.
     * known: the provider said its connections (an Xtream account): max less the ones in use when it last said and this
     * one's, at most two (0 for max 0 or 1). Not known (a plain M3U): both, unless its streams come from the same server as
     * the one playing (then none: such a provider may allow one connection).
     */
    public static int playlistSlots(boolean known, int max, int active, boolean sameHost) {
        if (!known) return sameHost ? 0 : 2;
        if (max <= 1) return 0;
        return Math.max(0, Math.min(2, max - Math.max(0, active) - 1));
    }

    /**
     * Pure: whether anything may be fetched or looked up now: switched on, the app's start not held, no stream starting,
     * the picture playing, and a change or a channel key within ACTIVE_MS.
     */
    public static boolean may(boolean on, boolean startHeld, boolean streamStarting, boolean playing, long sinceActiveMs) {
        return on && !startHeld && !streamStarting && playing && sinceActiveMs >= 0 && sinceActiveMs <= ACTIVE_MS;
    }

    /** Pure: whether a playlist is a multivariant one (its variants' streams listed). */
    public static boolean isMaster(String body) {
        return body != null && body.contains("#EXT-X-STREAM-INF");
    }

    /**
     * Pure: a multivariant playlist's first variant's address (the one Media3 loads first), resolved against base (the
     * address it was read from, after redirects) as Media3 resolves it; null when it has none.
     */
    public static String firstVariant(String body, String base) {
        if (!isMaster(body)) return null;
        boolean next = false;
        for (String raw : body.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                next = true;
                continue;
            }
            if (line.startsWith("#")) continue;
            if (next) return UriUtil.resolve(base, line);
        }
        return null;
    }

    /** Pure: how long a media playlist is kept: half as long again as its target duration, MEDIA_TTL_MS at most. */
    public static long mediaTtl(String body) {
        long target = 0;
        if (body != null) {
            int at = body.indexOf("#EXT-X-TARGETDURATION:");
            if (at >= 0) {
                int s = at + "#EXT-X-TARGETDURATION:".length(), e = s;
                while (e < body.length() && Character.isDigit(body.charAt(e))) e++;
                try {
                    target = e > s ? Long.parseLong(body.substring(s, e)) * 1000L : 0;
                } catch (NumberFormatException ignored) {
                    target = 0;
                }
            }
        }
        return target <= 0 ? MEDIA_TTL_MS : Math.min(MEDIA_TTL_MS, target * 3 / 2);
    }

    /** Pure: an address's host, lower case ("" when none). */
    public static String host(String url) {
        if (url == null) return "";
        int s = url.indexOf("://");
        if (s < 0) return "";
        s += 3;
        int e = s;
        while (e < url.length() && "/?#".indexOf(url.charAt(e)) < 0) e++;
        String h = url.substring(s, e);
        int user = h.lastIndexOf('@');
        if (user >= 0) h = h.substring(user + 1);
        int colon = h.startsWith("[") ? h.indexOf("]:") + 1 : h.lastIndexOf(':');
        if (colon > 0) h = h.substring(0, colon);
        return h.toLowerCase(Locale.ROOT);
    }

    // ---- what LiveTv says ----------------------------------------------------------------------------------------

    /** The channels either side of the one playing now (empty: none; what was kept for the last ones let go). */
    public static void set(List<Target> list) {
        synchronized (LOCK) {
            targets = list == null ? Collections.<Target>emptyList() : new ArrayList<>(list);
            version++;
            activeAt = StreamGate.now();
            if (!targets.isEmpty()) start();
            LOCK.notifyAll();
        }
        abort();
    }

    /** Whether the live picture is playing (a stall, a start or a try again pauses everything here). */
    public static void playing(boolean on) {
        if (playing == on) return;
        playing = on;
        if (!on) abort();
        else {
            synchronized (LOCK) {
                LOCK.notifyAll();
            }
        }
    }

    /** A channel key went down: the channels either side kept ready a while longer. */
    public static void active() {
        activeAt = StreamGate.now();
        synchronized (LOCK) {
            LOCK.notifyAll();
        }
    }

    /** Nothing plays live any more (a film, another screen, the app left): nothing kept ready. */
    public static void stop() {
        playing = false;
        set(null);
        CACHE.clear();
    }

    /** Whether the worker may go on now. */
    private static boolean mayNow() {
        return may(true, StartQuiet.holding(), StreamGate.starting(), playing, StreamGate.now() - activeAt);
    }

    /** Tests: whether the worker would go on now (its targets set, and may()). */
    static boolean ready() {
        synchronized (LOCK) {
            return !targets.isEmpty() && mayNow();
        }
    }

    private static void abort() {
        HttpURLConnection c = inFlight;
        if (c == null) return;
        try {
            c.disconnect();
        } catch (RuntimeException ignored) {
            // gone already
        }
    }

    // ---- the worker ----------------------------------------------------------------------------------------------

    private static void start() {
        if (worker != null || Exec.inline) return;
        worker = new Thread(ZapAhead::run, THREAD_NAME);
        worker.setDaemon(true);
        worker.setPriority(THREAD_PRIORITY);
        worker.start();
    }

    private static void run() {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        } catch (RuntimeException ignored) {
            // Java's lowest priority stands
        }
        long doneVersion = -1;
        while (true) {
            List<Target> list;
            long ver;
            try {
                synchronized (LOCK) {
                    while (true) {
                        boolean any = !targets.isEmpty();
                        if (any && mayNow()) break;
                        // Held: looked at again now and then (nothing tells it when the start's hold ends); nothing to do,
                        // or the remote left alone ACTIVE_MS: until told (a change, a channel key, playing again).
                        boolean idle = !any || StreamGate.now() - activeAt > ACTIVE_MS || !playing;
                        LOCK.wait(idle ? 0 : HELD_LOOK_MS);
                    }
                    list = targets;
                    ver = version;
                }
            } catch (InterruptedException e) {
                return;
            }
            boolean refresh = false;
            for (Target t : list) {
                if (!current(ver)) break;
                try {
                    if (ver != doneVersion) warm(t);
                    if (t.playlists && current(ver)) {
                        playlists(t, ver);
                        refresh = true;
                    }
                } catch (RuntimeException | IOException ignored) {
                    // not ready ahead: the change goes as it always has
                }
            }
            CACHE.prune(StreamGate.now());
            // Cut short (a stall, a new stream starting, the channels either side changed): round again once it may.
            if (!current(ver)) continue;
            doneVersion = ver;
            try {
                synchronized (LOCK) {
                    // The playlists again in a while; look-ups only: done until the channels either side change.
                    if (refresh) {
                        if (version == ver) LOCK.wait(REFRESH_MS);
                    } else {
                        while (version == ver) LOCK.wait();
                    }
                }
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static boolean current(long ver) {
        synchronized (LOCK) {
            return version == ver && mayNow();
        }
    }

    /** The stream's host looked up, and over https a TLS session made with it (resumed by the player's connection). */
    private static void warm(Target t) throws IOException {
        String host = host(t.url);
        if (host.isEmpty()) return;
        InetAddress.getAllByName(host);
        lookups++;
        if (!t.url.regionMatches(true, 0, "https:", 0, 6)) return;
        long now = StreamGate.now();
        Long at = TLS_AT.get(host);
        if (at != null && now - at < TLS_EVERY_MS) return;
        TLS_AT.put(host, now);
        int port = 443;
        try {
            int p = new URL(t.url).getPort();
            if (p > 0) port = p;
        } catch (java.net.MalformedURLException e) {
            return;
        }
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(host, port), CONNECT_MS);
            plain.setSoTimeout(READ_MS);
            javax.net.ssl.SSLSocket s = (javax.net.ssl.SSLSocket) javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory()
                    .createSocket(plain, host, port, true);
            s.startHandshake();
            s.close();
        } finally {
            try {
                plain.close();
            } catch (IOException ignored) {
                // closed already
            }
        }
    }

    /** An HLS stream's playlists into the store: its multivariant one (when about to run out) and its first variant's. */
    private static void playlists(Target t, long ver) throws IOException {
        long now = StreamGate.now();
        String media = VARIANT.get(t.url);
        long age = CACHE.age(t.url, now);
        // The multivariant playlist again when about to run out; a stream whose address is a media playlist each time.
        if (age < 0 || media == null || age > MASTER_TTL_MS - REFRESH_MS - 1_000L) {
            String[] got = new String[1];
            byte[] body = get(t.url, t, got);
            if (body == null || !current(ver)) return;
            String text = new String(body, StandardCharsets.UTF_8);
            if (!text.startsWith("#EXTM3U")) return;
            if (isMaster(text)) {
                CACHE.put(t.url, got[0], body, StreamGate.now(), MASTER_TTL_MS);
                media = firstVariant(text, got[0]);
                if (media != null) VARIANT.put(t.url, media);
            } else {
                // A media playlist straight away: kept for its own short time.
                CACHE.put(t.url, got[0], body, StreamGate.now(), mediaTtl(text));
                VARIANT.remove(t.url);
                return;
            }
        }
        if (media == null || !current(ver)) return;
        String[] got = new String[1];
        byte[] body = get(media, t, got);
        if (body == null || !current(ver)) return;
        String text = new String(body, StandardCharsets.UTF_8);
        if (text.startsWith("#EXTM3U")) CACHE.put(media, got[0], body, StreamGate.now(), mediaTtl(text));
    }

    /** One playlist read whole (redirects followed across http and https), its final address in finalUrl[0]; null: none. */
    private static byte[] get(String url, Target t, String[] finalUrl) throws IOException {
        String u = url;
        for (int hop = 0; hop <= REDIRECTS; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            inFlight = c;
            boolean keep = false;
            try {
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent", t.agent);
                c.setRequestProperty("Accept-Encoding", "identity");
                if (t.referrer != null && !t.referrer.isEmpty()) c.setRequestProperty("Referer", t.referrer);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = c.getHeaderField("Location");
                    if (next == null) return null;
                    u = new URL(new URL(u), next).toString();
                    continue;
                }
                if (code != 200) return null;
                ByteArrayOutputStream out = new ByteArrayOutputStream(8 * 1024);
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[8 * 1024];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        out.write(buf, 0, n);
                        if (out.size() > AheadCache.MAX_ENTRY) return null;
                    }
                }
                fetches++;
                keep = true;
                finalUrl[0] = u;
                return out.toByteArray();
            } finally {
                inFlight = null;
                // Read whole: its connection kept alive for the player's own next ask of the same server.
                if (!keep) c.disconnect();
            }
        }
        return null;
    }

    /** Tests: nothing kept, nothing asked. */
    static void reset() {
        synchronized (LOCK) {
            targets = Collections.emptyList();
            version++;
            LOCK.notifyAll();
        }
        playing = false;
        activeAt = 0;
        CACHE.clear();
        VARIANT.clear();
        TLS_AT.clear();
        fetches = lookups = 0;
    }
}
