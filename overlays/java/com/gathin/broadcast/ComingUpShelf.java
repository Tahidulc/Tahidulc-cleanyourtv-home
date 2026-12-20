package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coming up's shelf: the panels last read and the posters last drawn of them, kept on disk, so a row of them (Sports,
 * Home) is there the moment its screen opens, before the fixtures are read again or a photo's half is made. Each app
 * keeps its own (its files and cache folders).
 *
 * <p>The panels: written each time they are read (keep), read back once when the app starts (read, off the main thread),
 * those whose game has finished left out (fresh). The posters: a copy of each panel as a row drew it in its final look
 * (its players' photos, or its collage), at the size it was drawn, saved as a PNG off the main thread; read back into
 * memory (warm, off the main thread) and drawn as they are until the row draws the panel anew at the same size, so the
 * new one comes in its place without a jump. Nothing here touches the network.
 */
public final class ComingUpShelf {
    private ComingUpShelf() {}

    /** How long after its start a game is taken to be over (a football match with its stoppages, a race, a fight night). */
    static final long FOOTBALL_MS = 135 * 60_000L, RACE_MS = 150 * 60_000L, OTHER_MS = 240 * 60_000L;
    /**
     * The posters kept in memory, at most (bytes), and on disk (files; the oldest let go). A phone's two rows of five at
     * its density come to about 23 MB; a TV's are far smaller.
     */
    static final int MEMORY = 28 * 1024 * 1024, FILES = 48;
    /** A poster on disk older than this is let go. */
    static final long FILE_DAYS_MS = 4 * 24 * 3_600_000L;

    private static final String FILE = "coming_up_shelf.json", DIR = "coming_up_shelf";

    private static List<ComingUp.Panel> panels;
    private static final LinkedHashMap<String, Bitmap> PICS = new LinkedHashMap<>(16, 0.75f, true);
    private static int bytes;
    private static final Set<String> READING = new HashSet<>(), NONE = new HashSet<>();
    /** The posters in memory that were scaled from another size (their file still at that one: put saves them anew). */
    private static final Set<String> SCALED = new HashSet<>();
    private static final CopyOnWriteArrayList<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static ExecutorService disk;
    private static Handler main;

    // ---- the panels -------------------------------------------------------------------------------------------------

    /**
     * The panels on the shelf still to come or on (fresh at now), as kept last; empty before they are read (read() at the
     * app's start; asked for here when they weren't, the listeners told once in). Any thread.
     */
    public static List<ComingUp.Panel> panels(Context c, long now) {
        List<ComingUp.Panel> had;
        synchronized (ComingUpShelf.class) {
            had = panels;
        }
        if (had == null) {
            Context app = app(c);
            if (app != null) disk().execute(() -> {
                if (read(app)) tell();
            });
            return new ArrayList<>();
        }
        return fresh(had, now);
    }

    /** The panels read from disk (once a run; the app's start, off the main thread): true when they were read now. */
    public static boolean read(Context c) {
        synchronized (ComingUpShelf.class) {
            if (panels != null) return false;
        }
        List<ComingUp.Panel> got = new ArrayList<>();
        Context app = app(c);
        if (app != null) {
            File f = new File(app.getFilesDir(), FILE);
            try {
                if (f.isFile()) got = unpack(new String(readAll(f), StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ignored) {
                // none kept
            }
        }
        synchronized (ComingUpShelf.class) {
            if (panels != null) return false;
            panels = got;
        }
        return true;
    }

    /** The panels just read put on the shelf (in memory now, on disk off the main thread). Any thread. */
    public static void keep(Context c, List<ComingUp.Panel> list) {
        List<ComingUp.Panel> copy = new ArrayList<>(list == null ? new ArrayList<>() : list);
        synchronized (ComingUpShelf.class) {
            panels = copy;
        }
        Context app = app(c);
        if (app == null) return;
        String json = pack(copy);
        disk().execute(() -> {
            File f = new File(app.getFilesDir(), FILE), tmp = new File(app.getFilesDir(), FILE + ".new");
            try (OutputStream o = new FileOutputStream(tmp)) {
                o.write(json.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return;
            }
            if (!tmp.renameTo(f)) {
                // the one before stays
                tmp.delete();
            }
        });
    }

    /** Pure: how long a game of sport lasts, taken generously (after this from its start it is over). */
    static long lasts(String sport) {
        if (ComingUp.FOOTBALL.equals(sport)) return FOOTBALL_MS;
        if (ComingUp.F1.equals(sport)) return RACE_MS;
        return OTHER_MS;
    }

    /** Pure: the panels of list not over at now (over, or begun longer ago than its sport lasts), in their order. */
    public static List<ComingUp.Panel> fresh(List<ComingUp.Panel> list, long now) {
        List<ComingUp.Panel> out = new ArrayList<>();
        if (list == null) return out;
        for (ComingUp.Panel p : list) {
            if (p == null || p.over || p.key == null || p.key.isEmpty()) continue;
            if (p.start > 0 && now >= p.start + lasts(p.sport)) continue;
            out.add(p);
        }
        return out;
    }

    /** Pure: the panels as JSON (their words, pictures' addresses and lookups; never their photos or tags). */
    static String pack(List<ComingUp.Panel> list) {
        JSONArray a = new JSONArray();
        try {
            for (ComingUp.Panel p : list) {
                if (p == null) continue;
                JSONObject o = new JSONObject();
                o.put("key", p.key).put("sport", p.sport).put("comp", p.comp).put("compLogo", p.compLogo).put("start", p.start)
                        .put("live", p.live).put("over", p.over).put("status", p.status).put("home", p.home).put("away", p.away)
                        .put("event", p.event).put("homeCode", p.homeCode).put("awayCode", p.awayCode).put("venue", p.venue)
                        .put("city", p.city).put("fixtureId", p.fixtureId).put("half", p.half)
                        .put("fullHome", p.fullHome).put("fullAway", p.fullAway)
                        .put("constructorA", p.constructorA).put("constructorB", p.constructorB)
                        .put("familyA", p.familyA).put("familyB", p.familyB)
                        .put("scoreA", p.scoreA).put("scoreB", p.scoreB)
                        .put("homeKit", p.homeKit).put("awayKit", p.awayKit).put("homeCrest", p.homeCrest).put("awayCrest", p.awayCrest)
                        .put("channel", p.channel).put("channelLogo", p.channelLogo).put("compSlug", p.compSlug)
                        .put("homeTeam", p.homeTeam).put("awayTeam", p.awayTeam).put("homeWho", p.homeWho).put("awayWho", p.awayWho)
                        .put("homeOwn", new JSONArray(p.homeOwn)).put("awayOwn", new JSONArray(p.awayOwn));
                a.put(o);
            }
        } catch (JSONException ignored) {
            // what was packed
        }
        return a.toString();
    }

    /** Pure: the panels packed (pack), those that can't be read left out. */
    static List<ComingUp.Panel> unpack(String json) {
        List<ComingUp.Panel> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || o.optString("key").isEmpty()) continue;
                ComingUp.Panel p = new ComingUp.Panel();
                p.key = o.optString("key");
                p.sport = o.optString("sport", ComingUp.FOOTBALL);
                p.comp = o.optString("comp");
                p.compLogo = o.optString("compLogo");
                p.start = o.optLong("start");
                p.live = o.optBoolean("live");
                p.over = o.optBoolean("over");
                p.status = o.optString("status");
                p.home = o.optString("home");
                p.away = o.optString("away");
                p.event = o.optString("event");
                p.homeCode = o.optString("homeCode");
                p.awayCode = o.optString("awayCode");
                p.venue = o.optString("venue");
                p.city = o.optString("city");
                p.fixtureId = o.optString("fixtureId");
                p.half = o.optBoolean("half");
                p.fullHome = o.optString("fullHome");
                p.fullAway = o.optString("fullAway");
                p.constructorA = o.optString("constructorA");
                p.constructorB = o.optString("constructorB");
                p.familyA = o.optString("familyA");
                p.familyB = o.optString("familyB");
                p.scoreA = o.optInt("scoreA", -1);
                p.scoreB = o.optInt("scoreB", -1);
                p.homeKit = o.optInt("homeKit");
                p.awayKit = o.optInt("awayKit");
                p.homeCrest = o.optString("homeCrest");
                p.awayCrest = o.optString("awayCrest");
                p.channel = o.optString("channel");
                p.channelLogo = o.optString("channelLogo");
                p.compSlug = o.optString("compSlug");
                p.homeTeam = o.optString("homeTeam");
                p.awayTeam = o.optString("awayTeam");
                p.homeWho = o.optString("homeWho");
                p.awayWho = o.optString("awayWho");
                strings(o.optJSONArray("homeOwn"), p.homeOwn);
                strings(o.optJSONArray("awayOwn"), p.awayOwn);
                out.add(p);
            }
        } catch (JSONException ignored) {
            // what was read
        }
        return out;
    }

    private static void strings(JSONArray a, List<String> into) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            String s = a.optString(i);
            if (!s.isEmpty()) into.add(s);
        }
    }

    // ---- the posters ------------------------------------------------------------------------------------------------

    /**
     * Pure: a poster's name on the shelf: its look, its game, what it shows that can change (its time, its channel, on now
     * or not, its reminder) and the row it is drawn in ("tv-sports", "tv-home", "phone-row", "phone-home"). One a row:
     * drawn at another size there (a screen turned, another TV), it is scaled to it (picture).
     */
    public static String name(String look, ComingUp.Panel p, String row, boolean set) {
        String what = ComingUp.look(look) + "|" + p.key + "|" + p.start + "|" + p.channel + "|" + p.channelLogo + "|" + p.live
                + "|" + set + "|" + row + "|" + ComingUpCollage.when(p.start, System.currentTimeMillis(), java.time.ZoneId.systemDefault());
        return row + "-" + Integer.toHexString(what.hashCode()) + "-"
                + Integer.toHexString(Arrays.hashCode(what.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * The poster of that name as kept, at w x h px, else null: read from disk off the main thread when there is one (the
     * listeners told once it is in). Kept at another size (another screen, or a row of another width), it is scaled once
     * and the scaled one kept in its place, so memory holds one of each. Never recycle it: it is the shelf's. Main thread.
     */
    public static Bitmap picture(Context c, String name, int w, int h) {
        Bitmap b = picture(c, name);
        if (b == null || w <= 0 || h <= 0 || b.getWidth() == w && b.getHeight() == h) return b;
        Bitmap s;
        try {
            s = Bitmap.createScaledBitmap(b, w, h, true);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
        remember(name, s);
        synchronized (PICS) {
            SCALED.add(name);
        }
        return s;
    }

    /**
     * The poster of that name as kept (at the size it was kept), else null: read from disk off the main thread when there
     * is one (the listeners told once it is in). Never recycle it: it is the shelf's. Main thread.
     */
    public static Bitmap picture(Context c, String name) {
        synchronized (PICS) {
            Bitmap b = PICS.get(name);
            if (b != null && !b.isRecycled()) return b;
            if (NONE.contains(name) || !READING.add(name)) return null;
        }
        Context app = app(c);
        if (app == null) return null;
        disk().execute(() -> {
            boolean got = load(app, name);
            synchronized (PICS) {
                READING.remove(name);
                if (!got) NONE.add(name);
            }
            if (got) tell();
        });
        return null;
    }

    /** Release memory under pressure without deleting saved panels or their disk copies. */
    public static void trimPictures() {
        synchronized (PICS) {
            PICS.clear();
            bytes = 0;
        }
    }

    /** Whether the poster of that name is in memory now (nothing asked for). Any thread. */
    public static boolean has(String name) {
        synchronized (PICS) {
            Bitmap b = PICS.get(name);
            return b != null && !b.isRecycled();
        }
    }

    /**
     * A poster as a row drew it in its final look put on the shelf: a copy kept in memory (the row may let its own go), saved
     * to disk off the main thread. Main thread.
     */
    public static void put(Context c, String name, Bitmap drawn) {
        if (drawn == null || drawn.isRecycled()) return;
        synchronized (PICS) {
            Bitmap had = PICS.get(name);
            if (had != null && !had.isRecycled() && had.getWidth() == drawn.getWidth() && had.getHeight() == drawn.getHeight()
                    && !SCALED.contains(name)) return;
            SCALED.remove(name);
        }
        Bitmap copy;
        try {
            copy = drawn.copy(Bitmap.Config.ARGB_8888, false);
        } catch (OutOfMemoryError e) {
            return;
        }
        if (copy == null) return;
        remember(name, copy);
        Context app = app(c);
        if (app == null) return;
        disk().execute(() -> {
            File dir = dir(app), f = new File(dir, name + ".png"), tmp = new File(dir, name + ".new");
            try (OutputStream o = new FileOutputStream(tmp)) {
                copy.compress(Bitmap.CompressFormat.PNG, 100, o);
            } catch (IOException | RuntimeException e) {
                tmp.delete();
                return;
            }
            if (!tmp.renameTo(f)) tmp.delete();
            prune(dir, System.currentTimeMillis());
        });
    }

    /**
     * The posters of these panels at these sizes read into memory now, on the caller's thread (off the main thread: the
     * app's start, before its Home or Sports opens). Each name as name() makes it.
     */
    public static void warm(Context c, List<String> names) {
        // (each at the size it was kept)
        Context app = app(c);
        if (app == null || names == null) return;
        boolean any = false;
        for (String n : names) {
            if (has(n)) continue;
            any |= load(app, n);
        }
        if (any) tell();
    }

    private static boolean load(Context app, String name) {
        File f = new File(dir(app), name + ".png");
        if (!f.isFile()) return false;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) return false;
            remember(name, b);
            // used: kept from the pruning a while longer
            f.setLastModified(System.currentTimeMillis());
            return true;
        } catch (RuntimeException | OutOfMemoryError e) {
            return false;
        }
    }

    private static void remember(String name, Bitmap b) {
        synchronized (PICS) {
            Bitmap old = PICS.put(name, b);
            if (old != null) bytes -= old.getByteCount();
            bytes += b.getByteCount();
            NONE.remove(name);
            // the oldest let go (never recycled: a row may still be drawing it)
            for (Iterator<Map.Entry<String, Bitmap>> it = PICS.entrySet().iterator(); bytes > MEMORY && it.hasNext(); ) {
                Map.Entry<String, Bitmap> e = it.next();
                if (e.getKey().equals(name)) continue;
                bytes -= e.getValue().getByteCount();
                SCALED.remove(e.getKey());
                it.remove();
            }
        }
    }

    /** The posters on disk past FILE_DAYS_MS, or past FILES of them (the oldest), deleted. */
    static void prune(File dir, long now) {
        File[] all = dir.listFiles();
        if (all == null) return;
        List<File> files = new ArrayList<>(Arrays.asList(all));
        files.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            if (i >= FILES || now - f.lastModified() > FILE_DAYS_MS) f.delete();
        }
    }

    private static File dir(Context app) {
        File d = new File(app.getCacheDir(), DIR);
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    // ---- told -------------------------------------------------------------------------------------------------------

    /** Told (main thread) when the panels or a poster come in from disk. */
    public static void addListener(Runnable r) {
        if (!LISTENERS.contains(r)) LISTENERS.add(r);
    }

    public static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void tell() {
        Handler h;
        synchronized (ComingUpShelf.class) {
            if (main == null) main = new Handler(Looper.getMainLooper());
            h = main;
        }
        h.post(() -> {
            for (Runnable r : LISTENERS) r.run();
        });
    }

    /** Tests: the shelf emptied (memory only). */
    static void forget() {
        synchronized (ComingUpShelf.class) {
            panels = null;
        }
        synchronized (PICS) {
            PICS.clear();
            bytes = 0;
            READING.clear();
            NONE.clear();
            SCALED.clear();
        }
    }

    private static synchronized ExecutorService disk() {
        if (disk == null) {
            disk = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(() -> {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    r.run();
                }, "coming-up-shelf");
                t.setDaemon(true);
                return t;
            });
        }
        return disk;
    }

    private static Context app(Context c) {
        if (c == null) return null;
        Context a = c.getApplicationContext();
        return a != null ? a : c;
    }

    private static byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
