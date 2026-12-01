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
    static final int MOST_KEPT = 64;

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

    /** The server asked for channel c's short guide (once in ASK_AGAIN_MS), then done run on the main thread. */
    public static void ask(Channel c, Runnable done) {
        if (!can(c)) return;
        // Previews and tests: only a stand-in answer, never the network.
        if (Exec.inline && answer == null) return;
        long now = System.currentTimeMillis();
        synchronized (KEPT) {
            Long at = ASKED.get(c.key);
            if (at != null && now - at < ASK_AGAIN_MS) return;
            ASKED.put(c.key, now);
        }
        String[] p = Catchup.xtreamParts(c.url);
        String url = Xtream.api(p[0], p[1], p[2], "get_short_epg") + "&stream_id=" + p[3] + "&limit=6";
        String agent = c.userAgent;
        Runnable work = () -> {
            String body;
            try {
                java.util.function.Function<String, String> a = answer;
                body = a != null ? a.apply(url) : read(url, agent);
            } catch (Exception e) {
                // Never the address: it holds the login.
                return;
            }
            Item[] items = parse(body);
            if (items.length == 0) return;
            synchronized (KEPT) {
                if (KEPT.size() >= MOST_KEPT) KEPT.clear();
                KEPT.put(c.key, items);
            }
            if (done != null) Exec.main(done);
        };
        if (Exec.inline) work.run();
        else Exec.io(work);
    }

    private static String read(String url, String agent) throws java.io.IOException {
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
        }
    }
}
