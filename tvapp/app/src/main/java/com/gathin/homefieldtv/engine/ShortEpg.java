package com.gathin.homefieldtv.engine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The description of what is on a channel now, from the Xtream server itself (player_api.php's get_short_epg) where the
 * guide has none for it: the family's "the information panel ... is blank when you click OK". A big XMLTV guide keeps
 * descriptions only to a budget (Guide.DESC_BUDGET), and some providers' guides have none for a channel at all; the
 * server's own short guide has them (its title and description in base64). Asked once for the channel the card is on
 * (at most every ASK_AGAIN_MS), off the main thread through ApiGate (no stream: it never takes the one connection), and
 * kept in memory by channel and programme start; nothing of it, nor the address (it holds the login), is written out.
 */
public final class ShortEpg {
    private ShortEpg() {}

    /** A channel is asked again at most this often (its descriptions kept meanwhile). */
    static final long ASK_AGAIN_MS = 20 * 60_000L;
    /** A listing counts as the guide's programme when its start is this close to the programme's. */
    static final long SAME_MS = 5 * 60_000L;
    static final int MOST_KEPT = 400;

    /** One programme from the server: its times (ms) and description. */
    static final class Item {
        final long start, stop;
        final String desc;

        Item(long start, long stop, String desc) {
            this.start = start;
            this.stop = stop;
            this.desc = desc;
        }
    }

    private static final Map<String, Item[]> KEPT = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    /** Tests: the server's answer stands in (null: the network). */
    static volatile java.util.function.Function<String, String> answer;

    /**
     * The description of the programme start..stop on channel c from the server's short guide, "" when it hasn't one (or
     * it hasn't been asked yet: ask()). Any thread.
     */
    public static String desc(Channel c, long start, long stop) {
        if (c == null) return "";
        synchronized (KEPT) {
            Item[] items = KEPT.get(c.key);
            if (items == null) return "";
            for (Item i : items) {
                if (Math.abs(i.start - start) <= SAME_MS || i.start <= start && start < i.stop && Math.abs(i.stop - stop) <= SAME_MS) {
                    return i.desc;
                }
            }
            return "";
        }
    }

    /** Whether channel c's server can be asked (an Xtream live address). */
    public static boolean can(Channel c) {
        return c != null && Catchup.xtreamParts(c.url) != null;
    }

    /**
     * The server asked for channel c's short guide (once in ASK_AGAIN_MS), then done run on the main thread: the channel
     * the card is on, asked the moment the card shows it (never more than OWN_AT_ONCE such requests at once: one more
     * is left for the card's next frame, as when the remote is held down through the channels).
     */
    public static void ask(Channel c, Runnable done) {
        if (!can(c)) return;
        // Previews and tests: only a stand-in answer, never the network.
        if (Exec.inline && answer == null) return;
        long now = System.currentTimeMillis();
        synchronized (KEPT) {
            if (own >= OWN_AT_ONCE || !mayAsk(c.key, now)) return;
            own++;
        }
        Runnable work = () -> {
            boolean got;
            try {
                got = fetch(c);
            } finally {
                synchronized (KEPT) {
                    own--;
                }
            }
            if (got && done != null) Exec.main(done);
        };
        if (Exec.inline) work.run();
        else Exec.io(work);
    }

    /** At most this many of the card's own requests, and of those read ahead, under way at once; so many each way. */
    static final int OWN_AT_ONCE = 3, AHEAD_AT_ONCE = 2, AHEAD_EACH = 2, AHEAD_QUEUE = 8;
    /** At most this many requests a minute in all. */
    static final int PER_MINUTE = 40;
    private static int own, aheadWorkers;
    private static final java.util.ArrayDeque<Channel> AHEAD = new java.util.ArrayDeque<>();
    private static final java.util.ArrayDeque<Long> SENT = new java.util.ArrayDeque<>();

    /** Under KEPT: whether key may be asked at now (not in the last ASK_AGAIN_MS, the minute not full); counted if so. */
    private static boolean mayAsk(String key, long now) {
        Long at = ASKED.get(key);
        if (at != null && now - at < ASK_AGAIN_MS) return false;
        while (!SENT.isEmpty() && now - SENT.peekFirst() >= 60_000L) SENT.pollFirst();
        if (SENT.size() >= PER_MINUTE) return false;
        SENT.addLast(now);
        ASKED.put(key, now);
        return true;
    }

    /**
     * Read ahead, so that Up, Down, CH+ and CH− show a description the moment the card gets there: channel from (when
     * self) and the AHEAD_EACH channels either side of it, each whose programme on now has no description in the guide
     * and none kept, asked of its server in the background, AHEAD_AT_ONCE at a time. Cheap when there is nothing to ask.
     */
    public static void ahead(Library lib, Channel from, boolean self, long now) {
        if (lib == null || from == null) return;
        if (Exec.inline && answer == null) return;
        if (self) aheadOne(lib, from, now);
        for (int dir = -1; dir <= 1; dir += 2) {
            Channel at = from;
            for (int k = 0; k < AHEAD_EACH; k++) {
                Channel n = lib.step(at, dir);
                if (n == null || n.key.equals(at.key) || n.key.equals(from.key)) break;
                at = n;
                aheadOne(lib, n, now);
            }
        }
    }

    private static void aheadOne(Library lib, Channel n, long now) {
        if (!can(n)) return;
        Guide.Schedule s = lib.schedule(n.key);
        int i = s == null ? -1 : s.at(now);
        if (i < 0 || !s.desc[i].isEmpty() || !desc(n, s.start[i], s.stop[i]).isEmpty()) return;
        boolean start;
        synchronized (KEPT) {
            if (!mayAsk(n.key, now)) return;
            // More waiting than can be of use: the oldest let go of (asked again when it is next wanted).
            if (AHEAD.size() >= AHEAD_QUEUE) ASKED.remove(AHEAD.pollFirst().key);
            AHEAD.addLast(n);
            start = aheadWorkers < AHEAD_AT_ONCE;
            if (start) aheadWorkers++;
        }
        if (!start) return;
        Runnable work = () -> {
            while (true) {
                Channel c;
                synchronized (KEPT) {
                    c = AHEAD.pollFirst();
                    if (c == null) {
                        aheadWorkers--;
                        return;
                    }
                }
                fetch(c);
            }
        };
        if (Exec.inline) work.run();
        else Exec.io(work);
    }

    /** Channel c's short guide read from its server and kept; whether it gave any description. Off the main thread. */
    private static boolean fetch(Channel c) {
        String[] p = Catchup.xtreamParts(c.url);
        String url = Xtream.api(p[0], p[1], p[2], "get_short_epg") + "&stream_id=" + p[3] + "&limit=6";
        String body;
        try {
            java.util.function.Function<String, String> a = answer;
            body = a != null ? a.apply(url) : read(url, c.userAgent);
        } catch (Exception e) {
            // Never the address: it holds the login.
            return false;
        }
        Item[] items = parse(body);
        if (items.length == 0) return false;
        synchronized (KEPT) {
            if (KEPT.size() >= MOST_KEPT) KEPT.clear();
            KEPT.put(c.key, items);
        }
        return true;
    }

    static String read(String url, String agent) throws java.io.IOException {
        try (InputStream in = Fetch.open(url, agent)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n, total = 0;
            while ((n = in.read(b)) > 0 && total < 512 * 1024) {
                out.write(b, 0, n);
                total += n;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Pure: the server's answer ({"epg_listings":[{start_timestamp, stop_timestamp, description (base64)}]}) read. */
    static Item[] parse(String body) {
        try {
            JSONObject o = new JSONObject(body == null ? "" : body);
            JSONArray l = o.optJSONArray("epg_listings");
            if (l == null) return new Item[0];
            java.util.List<Item> out = new java.util.ArrayList<>();
            for (int k = 0; k < l.length(); k++) {
                JSONObject e = l.optJSONObject(k);
                if (e == null) continue;
                long a = e.optLong("start_timestamp", 0) * 1000L, b = e.optLong("stop_timestamp", 0) * 1000L;
                String d = Guide.shortDesc(unbase(e.optString("description", "")));
                if (a > 0 && b > a && !d.isEmpty()) out.add(new Item(a, b, d));
            }
            return out.toArray(new Item[0]);
        } catch (Exception e) {
            return new Item[0];
        }
    }

    /** Pure: base64 as Xtream sends it, else the words as they are. */
    static String unbase(String s) {
        if (s == null || s.isEmpty()) return "";
        try {
            byte[] b = java.util.Base64.getMimeDecoder().decode(s.trim());
            return new String(b, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    /** Tests: nothing kept or asked. */
    static void reset() {
        synchronized (KEPT) {
            KEPT.clear();
            ASKED.clear();
            AHEAD.clear();
            SENT.clear();
        }
    }
}
