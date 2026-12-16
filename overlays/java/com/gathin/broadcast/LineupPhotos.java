package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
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
 * every player of both sides (the starters first, then the benches) on a few threads at Android's background priority.
 * Each found photo is cut to the line-ups' head-and-shoulders tile (tile: its head found in a cut-out, the top middle of
 * a photo) at the size the line-ups draw it, and kept so: in memory (a few MB at most) and on disk (cacheDir/lineup_tiles,
 * a week), so the next time it is read as it is drawn, decoded nowhere near the main thread. A miss is never kept here
 * (PlayerFaces keeps it an hour at most). Nothing waits for them: the line-ups show straight away with a silhouette in
 * the kit where a photo has not come, and a photo arriving later is put on its player and the line-ups redrawn (onPhoto).
 *
 * Each player is asked for once at a time (a second ask while the first is out waits for its answer), by his ids (ESPN's,
 * FotMob's: the line-ups' own FotMob ids, matched to them by number and name when the data has FotMob's rows) and by his
 * name at his club (PlayerFaces' whole order).
 */
public final class LineupPhotos {
    private LineupPhotos() {}

    /** Where a player's photo comes from: the whole order (his ids' pictures, then by name), px across at most. */
    public interface Source {
        Bitmap photo(Context c, String name, String shortName, String club, String espnId, int px);

        /** The same for a player as the line-ups have him (his FotMob id too, read when asked). */
        default Bitmap photo(Context c, LineupsBar.Player p, int px) {
            return photo(c, p.fullName.isEmpty() ? p.name : p.fullName, p.name, p.club, p.espnId, px);
        }
    }

    /** The tiles' shape, width to height: a head and shoulders. */
    public static final float ASPECT = 0.86f;
    /** A tile as kept: 160 pixels high (the line-ups' bar's photos are 160 high at 1080 lines), 138 across. */
    public static final int TILE_H = 160, TILE_W = Math.round(TILE_H * ASPECT);
    /** A headshot on its own (LineupsBar.headshot: the scorers' and substitutions' pop-ups) is decoded no smaller than this; a line-up photo no smaller than its tile. */
    public static final int PX = 128;
    /** A tile on the disk is good for a week, as the address it was found at (PlayerFaces.KEEP_MS). */
    static final long DISK_MS = PlayerFaces.KEEP_MS;
    /** The most tiles kept on the disk (about 30 KB each); the oldest go first. */
    static final int DISK_MOST = 400;

    /** The network as the boards have it (PlayerFaces: a generic user agent, short timeouts, the answers kept). */
    public static final Source NETWORK = new Source() {
        @Override public Bitmap photo(Context c, String name, String shortName, String club, String espnId, int px) {
            return PlayerFaces.photo(c, name, shortName, club, espnId, null, px);
        }

        @Override public Bitmap photo(Context c, LineupsBar.Player p, int px) {
            return PlayerFaces.photo(c, p.fullName.isEmpty() ? p.name : p.fullName, p.name, p.club, p.espnId, p.fotmobId, px);
        }
    };

    /** Tiles made already, by player (about 56 KB each): 5 MB at most. */
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(5 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b == null ? 1 : Math.max(1, b.getAllocationByteCount());
        }
    };

    /**
     * The tiles' keys by the names their players go by (his whole name; his last name at his club), so a pop-up naming a
     * player by name alone finds the photo the line-ups fetched ahead for him (known). A name two players share is let go.
     */
    private static final Map<String, String> NAMES = new HashMap<>();
    private static final String SHARED = "";

    /** Pure: the names a player is found by: his whole name, his last name at his club (each plain). */
    static List<String> names(String fullName, String shortName, String club) {
        List<String> out = new ArrayList<>();
        String full = PlayerFaces.plain(fullName), sh = PlayerFaces.plain(shortName), cl = PlayerFaces.plain(club);
        if (!full.isEmpty()) out.add("w" + full);
        String last = surname(full.isEmpty() ? sh : full);
        if (!last.isEmpty()) out.add("l" + last + "|" + cl);
        if (!sh.isEmpty() && !sh.equals(full)) out.add("w" + sh);
        return out;
    }

    private static String surname(String plainName) {
        String n = plainName == null ? "" : plainName.trim();
        int sp = n.lastIndexOf(' ');
        return sp < 0 ? n : n.substring(sp + 1);
    }

    /** A player's tile noted under his names (main or photo threads). */
    private static void noteNames(LineupsBar.Player p, String key) {
        synchronized (NAMES) {
            for (String n : names(p.fullName, p.name, p.club)) {
                String was = NAMES.get(n);
                NAMES.put(n, was == null || was.equals(key) ? key : SHARED);
            }
            if (NAMES.size() > 2000) NAMES.clear();
        }
    }

    /** Pure but for what is kept: the key a pop-up's player is kept by (his ESPN id first, else his names); null for none. */
    private static String keyFor(String espnId, String name, String club) {
        if (espnId != null && !espnId.trim().isEmpty()) {
            String k = "e" + espnId.trim();
            synchronized (MEMORY) {
                if (MEMORY.get(k) != null) return k;
            }
        }
        synchronized (NAMES) {
            for (String n : names(name, "", club)) {
                String k = NAMES.get(n);
                if (k != null && !k.isEmpty()) return k;
            }
            // "J. Smith" in an event, "Jordan Smith" in the line-ups: his last name at his club
            String last = surname(PlayerFaces.plain(name));
            String k = last.isEmpty() ? null : NAMES.get("l" + last + "|" + PlayerFaces.plain(club));
            if (k != null && !k.isEmpty()) return k;
        }
        return espnId != null && !espnId.trim().isEmpty() ? "e" + espnId.trim() : null;
    }

    /**
     * The photo the line-ups fetched ahead for a player a pop-up names (a scorer, a card, a substitution both ways, VAR,
     * the spotlight): by his ESPN id, else his name (whole, or his last name at his club), from memory now; null when the
     * line-ups have none for him (the pop-up asks the same sources itself then). Any thread.
     */
    public static Bitmap inMemory(String espnId, String name, String club) {
        String k = keyFor(espnId, name, club);
        if (k == null) return null;
        synchronized (MEMORY) {
            return MEMORY.get(k);
        }
    }

    /** The same, from the disk too where memory has let it go (off the main thread): null for none. */
    public static Bitmap known(Context c, String espnId, String name, String club) {
        Bitmap b = inMemory(espnId, name, club);
        if (b != null) return b;
        String k = keyFor(espnId, name, club);
        if (k == null || c == null) return null;
        try {
            b = readTile(tileFile(c.getApplicationContext() != null ? c.getApplicationContext() : c, k), System.currentTimeMillis());
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
        if (b != null) {
            synchronized (MEMORY) {
                MEMORY.put(k, b);
            }
        }
        return b;
    }

    /** Tests and previews: a player's photo as the line-ups would have fetched it ahead. */
    public static void keep(LineupsBar.Player p, Bitmap b) {
        if (p == null || b == null) return;
        String key = key(p);
        synchronized (MEMORY) {
            MEMORY.put(key, b);
        }
        noteNames(p, key);
    }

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
    /** The tiles' folder last used (the tests empty it). */
    private static volatile File diskDir;

    /** Pure: the key a player's photo is kept by: his id, else his name at his club. */
    static String key(LineupsBar.Player p) {
        if (p.espnId != null && !p.espnId.trim().isEmpty()) return "e" + p.espnId.trim();
        if (p.fotmobId != null && !p.fotmobId.trim().isEmpty()) return "f" + p.fotmobId.trim();
        return "n" + PlayerFaces.plain(p.fullName.isEmpty() ? p.name : p.fullName) + "|" + PlayerFaces.plain(p.club);
    }

    /** Pure: the players whose photos the line-ups show: every starter of both sides, then both benches. */
    static List<LineupsBar.Player> wanted(LineupsBar.Data d) {
        List<LineupsBar.Player> out = new ArrayList<>();
        if (d == null) return out;
        for (LineupsBar.Team t : new LineupsBar.Team[]{d.home, d.away}) {
            if (t == null) continue;
            for (List<LineupsBar.Player> line : t.lines) out.addAll(line);
        }
        for (LineupsBar.Team t : new LineupsBar.Team[]{d.home, d.away}) if (t != null) out.addAll(t.subs);
        return out;
    }

    /**
     * Every player's photo for these line-ups: those in memory put on their players now; the rest asked for on the photo
     * threads (run: null), or on run (the tests: at once), each put on its player when it comes and onPhoto run on the
     * main thread then (null: nothing to redraw, a fetch ahead of time). When the data can read FotMob's line-up rows
     * (Data.fotmob), they are read first on the same threads and matched to the players (their FotMob ids and the
     * captains, LineupsBar.fotmob); a player not found by then is asked again by his FotMob id. Returns how many were in
     * memory already.
     */
    public static int fill(Context c, LineupsBar.Data d, Source source, Executor run, Runnable onPhoto) {
        int had = 0;
        Context app = c == null ? null : c.getApplicationContext() != null ? c.getApplicationContext() : c;
        boolean inline = run != null;
        Executor ex = run != null ? run : POOL;
        if (d != null && d.fotmob != null && !d.fotmobAsked) {
            d.fotmobAsked = true;
            LineupsBar.Rows rows = d.fotmob;
            // first in the queue: the ids are on the players before most of their photos are asked for
            ex.execute(() -> {
                List<String[]> got = null;
                try {
                    got = rows.get();
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // by ESPN's ids and the names then
                }
                if (got == null || LineupsBar.fotmob(d, got) == 0) return;
                List<LineupsBar.Player> again = new ArrayList<>();
                for (LineupsBar.Player p : wanted(d)) {
                    if (p.photo != null || p.fotmobId.isEmpty()) continue;
                    synchronized (WAITING) {
                        if (WAITING.containsKey(key(p))) continue;
                    }
                    again.add(p);
                }
                for (LineupsBar.Player p : again) ask(app, p, source, ex, inline, onPhoto);
                // the captains' marks
                redraw(onPhoto == null ? null : java.util.Collections.singletonList(onPhoto), inline);
            });
        }
        for (LineupsBar.Player p : wanted(d)) {
            if (p.photo != null) {
                had++;
                continue;
            }
            Bitmap b;
            synchronized (MEMORY) {
                b = MEMORY.get(key(p));
            }
            if (b != null) {
                p.photo = b;
                noteNames(p, key(p));
                had++;
                continue;
            }
            ask(app, p, source, ex, inline, onPhoto);
        }
        return had;
    }

    /** One player asked for (once at a time): his tile from the disk, else from the source, cut to a tile and kept. */
    private static void ask(Context app, LineupsBar.Player p, Source source, Executor ex, boolean inline, Runnable onPhoto) {
        String key = key(p);
        boolean first;
        synchronized (WAITING) {
            List<Waiter> w = WAITING.get(key);
            first = w == null;
            if (first) WAITING.put(key, w = new ArrayList<>());
            w.add(new Waiter(p, onPhoto));
        }
        if (!first) return;
        ex.execute(() -> {
            Bitmap got = null;
            try {
                File f = tileFile(app, key);
                got = readTile(f, System.currentTimeMillis());
                if (got == null) {
                    // his fields read now, not when he was asked for: FotMob's id may have come meanwhile
                    Bitmap raw = source.photo(app, p, TILE_H);
                    if (raw != null) {
                        got = tile(raw, TILE_H);
                        writeTile(f, got);
                    }
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // the silhouette stays
            }
            arrived(key, got, inline);
        });
    }

    /** A player's answer: kept, put on everyone waiting for it, and their line-ups redrawn on the main thread. */
    private static void arrived(String key, Bitmap b, boolean inline) {
        List<Waiter> ws;
        synchronized (WAITING) {
            ws = WAITING.remove(key);
        }
        if (b == null || ws == null) return;
        synchronized (MEMORY) {
            MEMORY.put(key, b);
        }
        List<Runnable> again = new ArrayList<>();
        for (Waiter w : ws) {
            w.player.photo = b;
            noteNames(w.player, key);
            if (w.onPhoto != null && !again.contains(w.onPhoto)) again.add(w.onPhoto);
        }
        redraw(again, inline);
    }

    private static void redraw(List<Runnable> rs, boolean inline) {
        if (rs == null || rs.isEmpty()) return;
        if (inline) {
            for (Runnable r : rs) r.run();
            return;
        }
        Handler h = main;
        if (h == null) main = h = new Handler(Looper.getMainLooper());
        for (Runnable r : rs) h.post(r);
    }

    // ---- the tile ----------------------------------------------------------------------------------------------------------

    /**
     * Pure: the part of a w by h picture a tile shows, {left, top, width, height}: of a cut-out (box: where it is not
     * see-through, {left, top, right, bottom}; headX: the middle of its head) its head and shoulders, as high as the
     * cut-out is wide at most and from just over its head, about the head; of a photo (box null) the top middle, a little
     * in from its sides.
     */
    static int[] window(int w, int h, int[] box, int headX) {
        if (w <= 0 || h <= 0) return new int[]{0, 0, Math.max(1, w), Math.max(1, h)};
        int cw, ch, left, top;
        if (box != null && box[2] > box[0] && box[3] > box[1]) {
            int bw = box[2] - box[0], bh = box[3] - box[1];
            ch = Math.min(bh + Math.round(bh * 0.04f), Math.round(bw * 1.05f));
            ch = Math.max(1, Math.min(h, ch));
            cw = Math.round(ch * ASPECT);
            if (cw > w) {
                cw = w;
                ch = Math.max(1, Math.min(h, Math.round(cw / ASPECT)));
            }
            top = Math.max(0, Math.min(h - ch, box[1] - Math.round(ch * 0.04f)));
            left = Math.max(0, Math.min(w - cw, headX - cw / 2));
        } else {
            cw = Math.max(1, Math.round(Math.min(w, h * ASPECT) * 0.8f));
            ch = Math.max(1, Math.min(h, Math.round(cw / ASPECT)));
            left = (w - cw) / 2;
            top = Math.max(0, Math.min(h - ch, Math.round(h * 0.04f)));
        }
        return new int[]{left, top, cw, ch};
    }

    /**
     * Pure: where a picture's pixels (argb, w wide, h high) are not see-through, {left, top, right, bottom, head's middle},
     * or null when it is a photo (hardly any see-through round its edge).
     */
    static int[] content(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        int edge = 0, clear = 0;
        // its top row and both sides (not its foot: a cut-out's shoulders often run off the frame there)
        for (int x = 0; x < w; x += 2) {
            edge++;
            if ((argb[x] >>> 24) < 24) clear++;
        }
        for (int y = 0; y < h; y += 2) {
            edge += 2;
            if ((argb[y * w] >>> 24) < 24) clear++;
            if ((argb[y * w + w - 1] >>> 24) < 24) clear++;
        }
        // the top and the sides mostly see-through: a cut-out (its foot may be cut off by the frame)
        if (clear < edge * 0.3f) return null;
        int l = w, t = h, r = -1, b = -1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                if ((argb[row + x] >>> 24) < 48) continue;
                if (x < l) l = x;
                if (x > r) r = x;
                if (y < t) t = y;
                if (y > b) b = y;
            }
        }
        if (r < l || b < t) return null;
        // the head: the middle of what is there in the top fifth of it
        long sum = 0, n = 0;
        int headRows = Math.max(1, (b - t) / 5);
        for (int y = t; y <= t + headRows && y < h; y++) {
            int row = y * w;
            for (int x = l; x <= r; x++) {
                if ((argb[row + x] >>> 24) >= 48) {
                    sum += x;
                    n++;
                }
            }
        }
        int head = n == 0 ? (l + r) / 2 : (int) (sum / n);
        return new int[]{l, t, r + 1, b + 1, head};
    }

    /** A picture cut to a tile h high (ASPECT across): its head and shoulders, see-through kept. Off the main thread. */
    static Bitmap tile(Bitmap src, int h) {
        int w = src.getWidth(), sh = src.getHeight();
        int[] box = null;
        if (src.hasAlpha()) {
            int[] px = new int[w * sh];
            src.getPixels(px, 0, w, 0, 0, w, sh);
            box = content(px, w, sh);
        }
        int[] win = box == null ? window(w, sh, null, w / 2) : window(w, sh, new int[]{box[0], box[1], box[2], box[3]}, box[4]);
        int tw = Math.round(h * ASPECT);
        Bitmap out = Bitmap.createBitmap(tw, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, new Rect(win[0], win[1], win[0] + win[2], win[1] + win[3]), new Rect(0, 0, tw, h), p);
        return out;
    }

    // ---- on the disk -------------------------------------------------------------------------------------------------------

    /** Pure: a tile's file name for a player's key at the size kept. */
    static String fileName(String key) {
        String safe = key.replaceAll("[^A-Za-z0-9]", "");
        if (safe.length() > 24) safe = safe.substring(0, 24);
        return safe + "-" + Integer.toHexString(key.hashCode()) + "-" + TILE_H + ".png";
    }

    private static File tileFile(Context c, String key) {
        if (c == null) return null;
        File dir = new File(c.getCacheDir(), "lineup_tiles");
        diskDir = dir;
        return new File(dir, fileName(key));
    }

    /** A tile kept on the disk while it is fresh, null for none. */
    private static Bitmap readTile(File f, long now) {
        if (f == null || !f.isFile() || now - f.lastModified() > DISK_MS) return null;
        return BitmapFactory.decodeFile(f.getPath());
    }

    /** A tile kept on the disk (the oldest let go past DISK_MOST). */
    private static void writeTile(File f, Bitmap b) {
        if (f == null || b == null) return;
        File dir = f.getParentFile();
        if (dir == null || !dir.exists() && !dir.mkdirs()) return;
        File tmp = new File(dir, f.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        File[] all = dir.listFiles();
        if (all == null || all.length <= DISK_MOST) return;
        java.util.Arrays.sort(all, (a, b2) -> Long.compare(a.lastModified(), b2.lastModified()));
        for (int i = 0; i < all.length - DISK_MOST; i++) {
            //noinspection ResultOfMethodCallIgnored
            all[i].delete();
        }
    }

    /** The tests: nothing kept from another test. */
    static void forget() {
        synchronized (MEMORY) {
            MEMORY.evictAll();
        }
        synchronized (NAMES) {
            NAMES.clear();
        }
        synchronized (WAITING) {
            WAITING.clear();
        }
        File dir = diskDir;
        File[] all = dir == null ? null : dir.listFiles();
        if (all != null) for (File f : all) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
