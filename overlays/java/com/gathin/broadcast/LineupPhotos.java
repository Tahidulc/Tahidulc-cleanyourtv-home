package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The line-ups' player photos (LineupsBar), fetched as soon as the line-ups are known (about an hour before kick-off),
 * every starter at once on a few threads at Android's background priority, each found photo decoded at the small size
 * the bar draws it and kept: in memory (a few MB at most) and on disk (PlayerFaces). Nothing waits for them: the bar
 * shows straight away with each club's crest where a photo has not come, and a photo arriving later is put on its
 * player and the bar redrawn (onPhoto), so it swaps in quietly.
 *
 * Each player is asked for once at a time (a second ask while the first is out waits for its answer), by his id and by
 * his name at his club (PlayerFaces' whole order).
 */
public final class LineupPhotos {
    private LineupPhotos() {}

    /** Where a player's photo comes from: the whole order (his id's pictures, then the name search), px across at most. */
    public interface Source {
        Bitmap photo(Context c, String name, String shortName, String club, String espnId, int px);
    }

    /** The bar draws a photo about 60 pixels across at 1080 lines: decoded at twice that at most. */
    public static final int PX = 128;

    /** The network as the boards have it (PlayerFaces: a generic user agent, short timeouts, the answers kept). */
    public static final Source NETWORK = (c, name, shortName, club, espnId, px) ->
            PlayerFaces.photo(c, name, shortName, club, espnId, null, px);

    /** Photos decoded already, by player (about 64 KB each): 4 MB at most. */
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b == null ? 1 : Math.max(1, b.getAllocationByteCount());
        }
    };

    /** Players asked for and not answered yet, with who waits for each answer. */
    private static final Map<String, List<Waiter>> WAITING = new HashMap<>();

    private static final class Waiter {
        final LineupsBar.Player player;
        final Runnable onPhoto;

        Waiter(LineupsBar.Player player, Runnable onPhoto) {
            this.player = player;
            this.onPhoto = onPhoto;
        }
    }

    /** Three threads at background priority, gone when idle: the picture and the start never wait for them. */
    private static final ThreadPoolExecutor POOL;

    static {
        POOL = new ThreadPoolExecutor(3, 3, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(() -> {
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                } catch (RuntimeException ignored) {
                    // as it is
                }
                r.run();
            }, "lineup-photos");
            t.setDaemon(true);
            return t;
        });
        POOL.allowCoreThreadTimeOut(true);
    }

    private static volatile Handler main;

    /** Pure: the key a player's photo is kept by: his id, else his name at his club. */
    static String key(LineupsBar.Player p) {
        if (p.espnId != null && !p.espnId.trim().isEmpty()) return "e" + p.espnId.trim();
        return "n" + PlayerFaces.plain(p.fullName.isEmpty() ? p.name : p.fullName) + "|" + PlayerFaces.plain(p.club);
    }

    /** Pure: the players whose photos the bar shows: every starter of both sides (the subs' page has names only). */
    static List<LineupsBar.Player> wanted(LineupsBar.Data d) {
        List<LineupsBar.Player> out = new ArrayList<>();
        if (d == null) return out;
        for (LineupsBar.Team t : new LineupsBar.Team[]{d.home, d.away}) {
            if (t == null) continue;
            for (List<LineupsBar.Player> line : t.lines) out.addAll(line);
        }
        return out;
    }

    /**
     * Every starter's photo for these line-ups: those in memory put on their players now; the rest asked for on the photo
     * threads (run: null), or on run (the tests: at once), each put on its player when it comes and onPhoto run on the
     * main thread then (null: nothing to redraw, a fetch ahead of time). Returns how many were in memory already.
     */
    public static int fill(Context c, LineupsBar.Data d, Source source, Executor run, Runnable onPhoto) {
        int had = 0;
        Context app = c == null ? null : c.getApplicationContext();
        for (LineupsBar.Player p : wanted(d)) {
            if (p.photo != null) {
                had++;
                continue;
            }
            String key = key(p);
            Bitmap b;
            synchronized (MEMORY) {
                b = MEMORY.get(key);
            }
            if (b != null) {
                p.photo = b;
                had++;
                continue;
            }
            boolean ask;
            synchronized (WAITING) {
                List<Waiter> w = WAITING.get(key);
                ask = w == null;
                if (ask) WAITING.put(key, w = new ArrayList<>());
                w.add(new Waiter(p, onPhoto));
            }
            if (!ask) continue;
            String name = p.fullName.isEmpty() ? p.name : p.fullName, shortName = p.name, club = p.club, id = p.espnId;
            boolean inline = run != null;
            Runnable job = () -> {
                Bitmap got = null;
                try {
                    got = source.photo(app, name, shortName, club, id, PX);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // the crest stays
                }
                arrived(key, got, inline);
            };
            (run != null ? run : POOL).execute(job);
        }
        return had;
    }

    /** A player's answer: kept, put on everyone waiting for it, and their bars redrawn on the main thread. */
    private static void arrived(String key, Bitmap b, boolean inline) {
        List<Waiter> ws;
        synchronized (WAITING) {
            ws = WAITING.remove(key);
        }
        if (b == null || ws == null) return;
        synchronized (MEMORY) {
            MEMORY.put(key, b);
        }
        List<Runnable> redraw = new ArrayList<>();
        for (Waiter w : ws) {
            w.player.photo = b;
            if (w.onPhoto != null && !redraw.contains(w.onPhoto)) redraw.add(w.onPhoto);
        }
        if (redraw.isEmpty()) return;
        if (inline) {
            for (Runnable r : redraw) r.run();
            return;
        }
        Handler h = main;
        if (h == null) main = h = new Handler(Looper.getMainLooper());
        for (Runnable r : redraw) h.post(r);
    }

    /** The tests: nothing kept from another test. */
    static void forget() {
        synchronized (MEMORY) {
            MEMORY.evictAll();
        }
        synchronized (WAITING) {
            WAITING.clear();
        }
    }
}
