package com.gathin.homefieldtv.engine;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The small in-memory store of what ZapAhead fetched for the channels either side of the one playing (an HLS stream's
 * multivariant and media playlists), read by the live player's data source (Streams) when a change of channel asks for
 * exactly that address. Bounded in bytes (MAX_BYTES, the oldest let go first; one entry at most MAX_ENTRY), each entry
 * good for its own time only (a live playlist goes stale in seconds), and taken once: the player's next look at the same
 * address (its playlist's refresh) goes to the network. Nothing here is logged: the addresses can hold a login. Any thread.
 */
public final class AheadCache {
    /** All entries together at most this many bytes (a few playlists; never a segment's worth). */
    public static final int MAX_BYTES = 256 * 1024;
    /** One entry at most this many bytes (a playlist larger than that is no live channel's). */
    public static final int MAX_ENTRY = 128 * 1024;

    /** What was fetched: the address it ended at (after redirects: relative addresses in it resolve against that). */
    public static final class Entry {
        public final String finalUrl;
        public final byte[] bytes;
        final long at, ttl;

        Entry(String finalUrl, byte[] bytes, long at, long ttl) {
            this.finalUrl = finalUrl;
            this.bytes = bytes;
            this.at = at;
            this.ttl = ttl;
        }

        boolean fresh(long now) {
            return now >= at && now - at <= ttl;
        }
    }

    private final int maxBytes, maxEntry;
    private final LinkedHashMap<String, Entry> map = new LinkedHashMap<>(16, 0.75f, true);
    private int bytes;
    /** Taken by the player (hits) since made: the play log's and HFPerf's. */
    private int hits;

    public AheadCache() {
        this(MAX_BYTES, MAX_ENTRY);
    }

    AheadCache(int maxBytes, int maxEntry) {
        this.maxBytes = maxBytes;
        this.maxEntry = maxEntry;
    }

    /** Kept for url (fetched at now, good for ttl ms); false when too large to keep. The oldest go to make room. */
    public synchronized boolean put(String url, String finalUrl, byte[] body, long now, long ttl) {
        if (url == null || body == null || body.length > maxEntry || ttl <= 0) return false;
        Entry old = map.remove(url);
        if (old != null) bytes -= old.bytes.length;
        map.put(url, new Entry(finalUrl == null ? url : finalUrl, body, now, ttl));
        bytes += body.length;
        Iterator<Map.Entry<String, Entry>> it = map.entrySet().iterator();
        while (bytes > maxBytes && it.hasNext()) {
            Entry e = it.next().getValue();
            it.remove();
            bytes -= e.bytes.length;
        }
        return true;
    }

    /** What was kept for url, if still fresh at now; taken out either way (one use: the next ask goes to the network). */
    public synchronized Entry take(String url, long now) {
        if (url == null || map.isEmpty()) return null;
        Entry e = map.remove(url);
        if (e == null) return null;
        bytes -= e.bytes.length;
        if (!e.fresh(now)) return null;
        hits++;
        return e;
    }

    /** Whether url is kept and still fresh at now (not taken). */
    public synchronized boolean has(String url, long now) {
        Entry e = url == null ? null : map.get(url);
        return e != null && e.fresh(now);
    }

    /** How old the entry for url is at now (ms), or -1 when there is none. */
    public synchronized long age(String url, long now) {
        Entry e = url == null ? null : map.get(url);
        return e == null ? -1 : now - e.at;
    }

    /** The stale entries let go. */
    public synchronized void prune(long now) {
        Iterator<Map.Entry<String, Entry>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            if (!e.fresh(now)) {
                it.remove();
                bytes -= e.bytes.length;
            }
        }
    }

    public synchronized void clear() {
        map.clear();
        bytes = 0;
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized int bytes() {
        return bytes;
    }

    public synchronized int hits() {
        return hits;
    }
}
