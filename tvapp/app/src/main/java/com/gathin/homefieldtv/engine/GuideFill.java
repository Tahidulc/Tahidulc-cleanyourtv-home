package com.gathin.homefieldtv.engine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A guide row that has run out, filled from the Xtream server's own short guide for that one channel
 * (player_api.php's get_short_epg: a few kilobytes), for the family's rows that said "No information" through an
 * afternoon: the provider's big guide held those channels only to midday when it was read in the morning, and the
 * guide's own refresh waits for the picture to stop. Asked only for a channel a screen is showing (the guide's rows on
 * screen, the channel playing) whose programmes end within SOON_MS; each channel at most every ASK_AGAIN_MS (one that
 * had nothing: EMPTY_AGAIN_MS), and at most PER_MINUTE requests a minute in all, off the main thread through ApiGate
 * (no stream: it never takes the account's connection). What came is kept in memory by channel and put after the
 * programmes the guide has (never over them); nothing of it, nor the address (it holds the login), is written out.
 */
public final class GuideFill {
    private GuideFill() {}

    /** A row has run out when its last programme ends within this long. */
    static final long SOON_MS = 30 * 60_000L;
    static final long ASK_AGAIN_MS = 20 * 60_000L, EMPTY_AGAIN_MS = 6 * 3600_000L;
    static final int PER_MINUTE = 10, LISTINGS = 12, MOST_KEPT = 256;

    /** One programme from the server. */
    static final class Item {
        final long start, stop;
        final String title, desc;

        Item(long start, long stop, String title, String desc) {
            this.start = start;
            this.stop = stop;
            this.title = title;
            this.desc = desc;
        }
    }

    private static final Map<String, Item[]> KEPT = new HashMap<>();
    /** When each channel may be asked again. */
    private static final Map<String, Long> NEXT = new HashMap<>();
    private static final ArrayDeque<Long> SENT = new ArrayDeque<>();
    /** Tests: the server's answer stands in (null: the network), and how many requests went out. */
    static volatile java.util.function.Function<String, String> answer;
    static final java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();

    /** Pure: whether schedule s (null: none) has run out at now: nothing that ends later than SOON_MS on. */
    static boolean runOut(Guide.Schedule s, long now) {
        if (s == null || s.start.length == 0) return true;
        return s.stop[s.start.length - 1] < now + SOON_MS;
    }

    /**
     * Channel c is on screen: when its guide has run out, filled from what was kept for it, else its server asked (then
     * the guide's listeners told). Cheap when there is nothing to do. The main thread.
     */
    public static void want(Library lib, Channel c, long now) {
        if (lib == null || c == null || !ShortEpg.can(c)) return;
        Guide.Schedule s = lib.schedule(c.key);
        if (!runOut(s, now)) return;
        Item[] kept;
        synchronized (KEPT) {
            kept = KEPT.get(c.key);
        }
        if (kept != null) {
            Guide.Schedule more = merge(s, kept, now);
            if (more != s) {
                lib.guideFilled(c.key, more);
                if (!runOut(more, now)) return;
            }
        }
        if (Exec.inline && answer == null) return;
        synchronized (KEPT) {
            Long next = NEXT.get(c.key);
            if (next != null && now < next) return;
            while (!SENT.isEmpty() && now - SENT.peekFirst() >= 60_000L) SENT.pollFirst();
            if (SENT.size() >= PER_MINUTE) return;
            SENT.addLast(now);
            NEXT.put(c.key, now + ASK_AGAIN_MS);
        }
        String[] p = Catchup.xtreamParts(c.url);
        String url = Xtream.api(p[0], p[1], p[2], "get_short_epg") + "&stream_id=" + p[3] + "&limit=" + LISTINGS;
        String agent = c.userAgent, key = c.key;
        Runnable work = () -> {
            asked.incrementAndGet();
            long t0 = StreamGate.now();
            String body;
            try {
                java.util.function.Function<String, String> a = answer;
                body = a != null ? a.apply(url) : ShortEpg.read(url, agent);
            } catch (Exception e) {
                // Never the address: it holds the login. Asked again in ASK_AGAIN_MS.
                return;
            }
            Item[] items = parse(body);
            long at = System.currentTimeMillis();
            Perf.ms("guide.fill", StreamGate.now() - t0, "listings=" + items.length);
            synchronized (KEPT) {
                if (items.length == 0 || items[items.length - 1].stop <= at) {
                    NEXT.put(key, at + EMPTY_AGAIN_MS);
                    return;
                }
                if (KEPT.size() >= MOST_KEPT) KEPT.clear();
                KEPT.put(key, items);
            }
            Guide.Schedule was = lib.schedule(key), more = merge(was, items, at);
            if (more != was) lib.guideFilled(key, more);
        };
        if (Exec.inline) work.run();
        else Exec.io(work);
    }

    /**
     * Pure: schedule s (null: none) with the items that start at or after its last programme's end put after it (its own
     * programmes, pictures and kinds as they were; an item that began before that end and runs on past it starts there);
     * items over by now left out. s itself when there is nothing to add.
     */
    static Guide.Schedule merge(Guide.Schedule s, Item[] items, long now) {
        int n = s == null ? 0 : s.start.length;
        long end = n == 0 ? Long.MIN_VALUE : s.stop[n - 1];
        List<Item> add = new ArrayList<>();
        for (Item i : items) {
            if (i.stop <= now - Guide.BEHIND_MS || i.stop <= end) continue;
            long a = Math.max(i.start, end);
            if (i.stop - a < 60_000L) continue;
            if (!add.isEmpty() && a < add.get(add.size() - 1).stop) continue;
            add.add(a == i.start ? i : new Item(a, i.stop, i.title, i.desc));
        }
        if (add.isEmpty()) return s;
        int m = n + add.size();
        long[] start = new long[m], stop = new long[m];
        String[] title = new String[m], desc = new String[m];
        if (n > 0) {
            System.arraycopy(s.start, 0, start, 0, n);
            System.arraycopy(s.stop, 0, stop, 0, n);
            System.arraycopy(s.title, 0, title, 0, n);
            System.arraycopy(s.desc, 0, desc, 0, n);
        }
        for (int k = 0; k < add.size(); k++) {
            Item i = add.get(k);
            start[n + k] = i.start;
            stop[n + k] = i.stop;
            title[n + k] = i.title;
            desc[n + k] = i.desc;
        }
        return s == null ? new Guide.Schedule(start, stop, title, desc) : s.with(start, stop, title, desc);
    }

    /** Pure: the server's answer ({"epg_listings":[{title, description (base64), start_timestamp, stop_timestamp}]}), by start. */
    static Item[] parse(String body) {
        try {
            JSONObject o = new JSONObject(body == null ? "" : body);
            JSONArray l = o.optJSONArray("epg_listings");
            if (l == null) return new Item[0];
            List<Item> out = new ArrayList<>();
            for (int k = 0; k < l.length(); k++) {
                JSONObject e = l.optJSONObject(k);
                if (e == null) continue;
                long a = e.optLong("start_timestamp", 0) * 1000L, b = e.optLong("stop_timestamp", 0) * 1000L;
                String t = Guide.single(ShortEpg.unbase(e.optString("title", "")));
                if (a <= 0 || b <= a || t.isEmpty()) continue;
                out.add(new Item(a, b, t, Guide.shortDesc(ShortEpg.unbase(e.optString("description", "")))));
            }
            out.sort((x, y) -> Long.compare(x.start, y.start));
            return out.toArray(new Item[0]);
        } catch (Exception e) {
            return new Item[0];
        }
    }

    /** Tests: nothing kept or asked. */
    static void reset() {
        synchronized (KEPT) {
            KEPT.clear();
            NEXT.clear();
            SENT.clear();
        }
        asked.set(0);
    }
}
