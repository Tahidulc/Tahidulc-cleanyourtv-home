package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.media.FaceDetector;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/**
 * The poster look's photos (ComingUpPoster: two players' faces either side of its centre column), found and made ready off
 * the main thread, only while the poster look is on, never while the app is opening or a channel is starting.
 *
 * <p>A football side: its outfield players from its ESPN roster, the best-known first (the top scorer first:
 * FixturePosters.choose), and for each the newest of this season's match photos in ESPN's news (the club's and its
 * competitions': ComingUpShots.feeds) that names him first as one of his club's (ComingUpShots): only those photos are
 * fetched, one at a time (streamed to the cache, at most 2 MB a second, stopped if a channel starts), at most TRIES a
 * player and FETCHES a side, decoded at the size needed, his face found in a smaller copy (Android's FaceDetector, built
 * in), and kept trimmed to what a poster's half can show, at most about 1600 px along its longer side, in the app's cache.
 * A photo whose face would have to be enlarged more than ComingUpShots.MAX_UP on the biggest poster this device draws is
 * passed over, as is one where two faces are as big, or one without his whole head. Only a match photo will do: never an
 * official headshot (one kept from before is looked for again), and a game with a side without one is left off the
 * posters (ready()). Each side is looked at again once a day, so the photo is the latest. A race's two drivers: their own
 * cut-outs, the same tests.
 *
 * <p>Each half of a poster (its edge to its centre line, its top to its bar) is made once a size on a background thread:
 * the photo placed by his eyes exactly as the cut-outs are (ComingUpPoster.EYE_HOME, EYE_AWAY, EYE_Y, ComingUpShots.EYE_GAP), clipped
 * at the centre line, faded into the ground lower down (and softly at a photo's own edges inside the half). The panels
 * only draw what is made (ComingUpPoster); they are drawn again when something new is ready (Listener).
 */
public final class ComingUpPhotos {
    private ComingUpPhotos() {}

    /** A side's photo as found: its trimmed copy, his eyes in it (middle and gap, the copy's px), where it came from. */
    public static final class Found {
        public final String file, url, player, source;
        public final float cx, cy, ed;
        public final int w, h;
        /** A photo with its own ground (a match photo), not a cut-out. */
        public final boolean opaque;
        /** When it was taken (a match photo's day), 0 for an official one. */
        public final long at;

        public Found(String file, String url, String player, String source, float cx, float cy, float ed, int w, int h,
                     boolean opaque, long at) {
            this.file = file;
            this.url = url;
            this.player = player == null ? "" : player;
            this.source = source == null ? "" : source;
            this.cx = cx;
            this.cy = cy;
            this.ed = ed;
            this.w = w;
            this.h = h;
            this.opaque = opaque;
            this.at = at;
        }

        String pack() {
            try {
                return new JSONObject().put("file", file).put("url", url).put("player", player).put("source", source).put("cx", cx)
                        .put("cy", cy).put("ed", ed).put("w", w).put("h", h).put("opaque", opaque).put("at", at).toString();
            } catch (org.json.JSONException e) {
                return "";
            }
        }

        static Found unpack(JSONObject o) {
            if (o == null || o.optString("file", "").isEmpty()) return null;
            return new Found(o.optString("file"), o.optString("url"), o.optString("player"), o.optString("source"),
                    (float) o.optDouble("cx"), (float) o.optDouble("cy"), (float) o.optDouble("ed"), o.optInt("w"), o.optInt("h"),
                    o.optBoolean("opaque"), o.optLong("at"));
        }

        @Override public String toString() {
            return player + " (" + source + ")";
        }
    }

    /** Something new to draw: a side's photo found, a half made. Main thread. */
    public interface Listener {
        void photos();
    }

    /** A side looked at again after this long (so its photo is the latest). */
    static final long DAY_MS = 24 * 3_600_000L;
    /** A lookup that failed (no network, a channel started mid-way) is tried again after this long. */
    static final long RETRY_MS = 20 * 60_000L;
    /** Nothing is fetched or decoded this soon after the app started. */
    static final long OPENING_MS = 20_000L;
    /** A photo is streamed at most this fast (bytes a second), and never more than this much of it. */
    static final int RATE = 2 << 20, MAX_BYTES = 24 << 20;
    /** His face is looked for in a copy about this wide; the copy kept is about this long along its longer side. */
    static final int LOOK_PX = 800, KEEP_PX = 1600;
    /** A face this confident at least; a second face this big beside his: whose photo it is isn't sure. */
    static final float MIN_CONFIDENCE = 0.4f, SECOND_FACE = 0.75f;
    /** How many of a player's photos are fetched in a look, and how many a side's in all (the rest: tomorrow's). */
    static final int TRIES = 6, FETCHES = 12;
    /** A competition's news read once for all its clubs this long. */
    static final long FEED_MS = 30 * 60_000L;
    /** Where a side's photo came from: a match photo (a club's only kind), an official cut-out (a driver's). */
    static final String MATCH = "ESPN match photo", OFFICIAL = "official photo";
    /** The halves kept in memory, in bytes. */
    static final int HALVES_BYTES = 14 << 20;

    private static volatile BooleanSupplier gate = () -> false;
    private static volatile float kMax = 1.6f;
    private static volatile boolean on;
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Set<String> QUEUED = new HashSet<>();
    /** Each side's photo as last looked up (NONE: it has none), by its key: newer than what a panel was made with. */
    private static final Map<String, Object> LATEST = new ConcurrentHashMap<>();
    private static final Object NONE = new Object();
    private static final Map<String, Long> FAILED = new HashMap<>();
    private static ExecutorService looker, maker;
    private static Handler main;

    /** Each app: what says now is no time for it (the app opening, a channel starting, a stream not yet playing). */
    public static void setGate(BooleanSupplier busy) {
        gate = busy == null ? () -> false : busy;
    }

    /** Each app: the most px a design px a poster is drawn at on this device (its photos are kept sharp enough for it). */
    public static void setScale(float k) {
        if (k > 0f) kMax = k;
    }

    public static float scale() {
        return kMax;
    }

    /** The poster look on or off (each app's setting): nothing is looked for while it is off. */
    public static void setOn(boolean poster) {
        on = poster;
    }

    public static boolean isOn() {
        return on;
    }

    public static void addListener(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private static synchronized void tell() {
        if (LISTENERS.isEmpty()) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            for (Listener l : LISTENERS) l.photos();
        });
    }

    // ---- the panels' sides --------------------------------------------------------------------------------------------

    /** Pure: what a panel's side is looked up by: a football club's ESPN id, a driver's name; null for nothing to look for. */
    public static String sideKey(ComingUp.Panel p, boolean away) {
        if (p == null) return null;
        String who = away ? p.awayWho : p.homeWho;
        List<String> own = away ? p.awayOwn : p.homeOwn;
        if (who != null && !who.isEmpty() && !own.isEmpty()) return "who|" + LineupSources.plain(who);
        String team = away ? p.awayTeam : p.homeTeam;
        if (ComingUp.FOOTBALL.equals(p.sport) && team != null && team.trim().matches("\\d{1,7}") && p.compSlug != null
                && !p.compSlug.isEmpty()) {
            return "club|" + team.trim();
        }
        return null;
    }

    /**
     * A side's photo now: the newest looked up for it while the app runs (a lookup done since the panel was made), else the
     * one put on the panel (apply); null for none (its crest then). Any thread: it only looks.
     */
    public static Found found(ComingUp.Panel p, boolean away) {
        if (p == null) return null;
        String key = sideKey(p, away);
        Object latest = key == null ? null : LATEST.get(key);
        if (latest instanceof Found) return (Found) latest;
        if (latest == NONE) return null;
        Object o = away ? p.awayPhoto : p.homePhoto;
        return o instanceof Found ? (Found) o : null;
    }

    /** Pure: whether a side's photo as kept may stand for it: a club's only a match photo (an official one: looked for again). */
    static boolean usable(String key, Found f) {
        if (f == null) return false;
        return key == null || !key.startsWith("club|") || f.opaque && MATCH.equals(f.source);
    }

    /** Pure: a football game, whose posters show its two clubs' players (a club side either side: their photos are needed). */
    static boolean clubs(ComingUp.Panel p) {
        if (p == null || !ComingUp.FOOTBALL.equals(p.sport)) return false;
        String h = sideKey(p, false), a = sideKey(p, true);
        return (h == null || h.startsWith("club|")) && (a == null || a.startsWith("club|"));
    }

    /**
     * Whether a panel may be on a poster now: a football game only once both its sides have their match photo and its
     * half is made at k (pad as half(); asked for when it isn't), never with a crest in a player's place; anything else
     * (a race, a match of people's sport) always. Any thread (it only looks, and asks).
     */
    public static boolean ready(ComingUp.Panel p, float k, float pad) {
        if (p == null) return false;
        if (!clubs(p)) return true;
        boolean ok = true;
        for (boolean away : new boolean[]{false, true}) {
            Found f = found(p, away);
            if (f == null || !usable(sideKey(p, away), f) || half(f, away, k, pad) == null) ok = false;
        }
        return ok;
    }

    /** The panels ready() for a poster at k, in their order. */
    public static List<ComingUp.Panel> ready(List<ComingUp.Panel> panels, float k, float pad) {
        List<ComingUp.Panel> out = new ArrayList<>();
        if (panels != null) for (ComingUp.Panel p : panels) if (ready(p, k, pad)) out.add(p);
        return out;
    }

    /** The panels that may come on a poster once their halves are made: a football game only with both its match photos. */
    public static List<ComingUp.Panel> withPhotos(List<ComingUp.Panel> panels) {
        List<ComingUp.Panel> out = new ArrayList<>();
        if (panels == null) return out;
        for (ComingUp.Panel p : panels) {
            if (!clubs(p) || found(p, false) != null && found(p, true) != null) out.add(p);
        }
        return out;
    }

    /**
     * Each panel's sides' photos as found so far put on it (homePhoto, awayPhoto), and the sides not looked at today asked
     * for (only while the look is on). Off the main thread (it reads the store).
     */
    public static void apply(Context c, List<ComingUp.Panel> panels) {
        if (c == null || panels == null) return;
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        SharedPreferences store = store(app);
        long now = System.currentTimeMillis();
        for (ComingUp.Panel p : panels) {
            for (boolean away : new boolean[]{false, true}) {
                String key = sideKey(p, away);
                Found f = null;
                JSONObject rec = null;
                if (key != null) {
                    rec = record(store, key);
                    f = rec == null ? null : Found.unpack(rec.optJSONObject("found"));
                    // a club's official photo from before: not one any more, looked for again (below)
                    if (f != null && (!usable(key, f) || !new File(f.file).isFile())) f = null;
                    if (rec != null) LATEST.put(key, f == null ? NONE : f);
                }
                if (away) p.awayPhoto = f;
                else p.homePhoto = f;
                if (key != null && on && (rec == null || now - rec.optLong("checked") >= DAY_MS || f == null && rec.has("found"))) {
                    ask(app, key, p, away);
                }
            }
        }
    }

    private static SharedPreferences store(Context app) {
        return app.getSharedPreferences("coming_up_photos", Context.MODE_PRIVATE);
    }

    private static JSONObject record(SharedPreferences store, String key) {
        String s = store.getString(key, null);
        if (s == null) return null;
        try {
            return new JSONObject(s);
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** One side's lookup, as asked. */
    static final class Job {
        String key, league, team, club, who;
        final List<String> own = new ArrayList<>();
    }

    private static void ask(Context app, String key, ComingUp.Panel p, boolean away) {
        synchronized (QUEUED) {
            Long failed = FAILED.get(key);
            if (failed != null && System.currentTimeMillis() - failed < RETRY_MS) return;
            if (!QUEUED.add(key)) return;
        }
        Job j = new Job();
        j.key = key;
        j.league = p.compSlug;
        j.team = away ? p.awayTeam : p.homeTeam;
        j.club = away ? p.away : p.home;
        j.who = away ? p.awayWho : p.homeWho;
        j.own.addAll(away ? p.awayOwn : p.homeOwn);
        lookers().execute(() -> {
            boolean done = false;
            try {
                done = look(app, j, live(app));
            } catch (RuntimeException | OutOfMemoryError e) {
                done = false;
            } finally {
                synchronized (QUEUED) {
                    QUEUED.remove(key);
                    if (done) FAILED.remove(key);
                    else FAILED.put(key, System.currentTimeMillis());
                }
            }
        });
    }

    private static synchronized ExecutorService lookers() {
        if (looker == null) looker = Executors.newSingleThreadExecutor(r -> low(r, "coming-up-photos"));
        return looker;
    }

    private static synchronized ExecutorService makers() {
        if (maker == null) maker = Executors.newSingleThreadExecutor(r -> low(r, "coming-up-halves"));
        return maker;
    }

    private static Thread low(Runnable r, String name) {
        Thread t = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, name);
        t.setDaemon(true);
        return t;
    }

    /** Pure: whether now is no time for it: the app opening (its first seconds) or what the app's gate says. */
    static boolean quietNow(long sinceStart, boolean busy) {
        return busy || sinceStart < OPENING_MS;
    }

    /** Waits (on its own thread) while the app is opening or a channel is starting; false when it is still busy after long. */
    static boolean waitQuiet() {
        for (int i = 0; i < 300; i++) {
            long since = SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis();
            if (!quietNow(since, gate.getAsBoolean())) return true;
            try {
                Thread.sleep(1_000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    // ---- looking ------------------------------------------------------------------------------------------------------

    /** What a lookup needs of the world (the device's: live()). */
    interface World {
        /** A feed's text, or null when it could not be read. */
        String json(String url);

        /** The photo at url streamed into to (at most max bytes); false when it could not be (or was stopped). */
        boolean download(String url, File to, int max);

        /** His face in a copy: {middle x, middle y, eyes apart, confidence, faces, the next biggest's eyes apart}; null none. */
        float[] face(Bitmap copy, boolean opaque);
    }

    /** One side looked at: its photo found (or none) kept with the time; false when it failed and is to be tried again. */
    static boolean look(Context app, Job j, World w) {
        if (!waitQuiet() || !on) return false;
        SharedPreferences store = store(app);
        JSONObject had = record(store, j.key);
        Found kept = had == null ? null : Found.unpack(had.optJSONObject("found"));
        Found was = kept != null && usable(j.key, kept) && new File(kept.file).isFile() ? kept : null;
        Found f;
        boolean[] failed = {false};
        if (j.who != null && !j.who.isEmpty()) f = person(app, w, j, was, failed);
        else f = club(app, w, j, was, failed);
        if (failed[0] && f == null) return false;
        JSONObject rec = new JSONObject();
        try {
            rec.put("checked", System.currentTimeMillis());
            if (f != null) rec.put("found", new JSONObject(f.pack()));
        } catch (org.json.JSONException e) {
            return false;
        }
        store.edit().putString(j.key, rec.toString()).apply();
        LATEST.put(j.key, f == null ? NONE : f);
        if (kept != null && (f == null || !kept.file.equals(f.file))) forgetFile(store, kept.file, j.key);
        tell();
        return true;
    }

    /**
     * A club's side: its outfield players' newest match photos, the best-known first (at most TRIES a player, FETCHES in
     * all); null when none will do (its games then stay off the posters). Never an official photo.
     */
    private static Found club(Context app, World w, Job j, Found was, boolean[] failed) {
        String roster = w.json(FixturePosters.rosterUrl("soccer/" + j.league, j.team));
        // a cup's or Europe's roster not there: a Premier League club's own league's
        if (roster == null && PlClubs.byEspnId(j.team) != null && !"eng.1".equals(j.league)) {
            roster = w.json(FixturePosters.rosterUrl("soccer/eng.1", j.team));
        }
        if (roster == null) {
            failed[0] = true;
            return null;
        }
        List<FixturePosters.Starter> players = FixturePosters.choose(null, null, FixturePosters.roster(roster), Integer.MAX_VALUE);
        String club = ComingUpShots.rosterClub(roster);
        if (club.isEmpty()) club = j.club;
        List<List<ComingUpShots.Shot>> lists = new ArrayList<>();
        List<String> feeds = ComingUpShots.feeds(j.league, j.team);
        for (int i = 0; i < feeds.size(); i++) {
            List<ComingUpShots.Shot> got = feed(w, feeds.get(i));
            // the club's own news must be read; a competition's not read is only fewer photos
            if (got == null) {
                if (i == 0) failed[0] = true;
            } else {
                lists.add(got);
            }
        }
        List<ComingUpShots.Shot> all = ComingUpShots.merge(lists);
        long now = System.currentTimeMillis();
        int fetched = 0;
        for (FixturePosters.Starter s : players) {
            int tries = 0;
            for (ComingUpShots.Shot shot : ComingUpShots.his(all, s.name, club, now)) {
                if (was != null && shot.url.equals(was.url)) return was;
                if (tries++ >= TRIES || fetched >= FETCHES) break;
                fetched++;
                Found f = prepare(app, w, shot.url, true, s.name, MATCH, shot.at, failed);
                if (f != null) return f;
            }
            if (fetched >= FETCHES) break;
        }
        return null;
    }

    /** A competition's news read this while (each club of it looked at reads it once), by its address. */
    private static final Map<String, Object[]> FEEDS = new HashMap<>();

    /** A feed's photos: read now, or as read within FEED_MS; null when it could not be read. */
    private static List<ComingUpShots.Shot> feed(World w, String url) {
        long now = System.currentTimeMillis();
        synchronized (FEEDS) {
            Object[] had = FEEDS.get(url);
            if (had != null && now - (Long) had[0] < FEED_MS) return copies(had[1]);
        }
        String got = w.json(url);
        if (got == null) return null;
        List<ComingUpShots.Shot> shots = ComingUpShots.shots(got);
        synchronized (FEEDS) {
            if (FEEDS.size() > 24) FEEDS.clear();
            FEEDS.put(url, new Object[]{now, shots});
        }
        return copies(shots);
    }

    /** A feed's photos for one side (merge adds words to its first list's: the kept ones stay as read). */
    @SuppressWarnings("unchecked")
    private static List<ComingUpShots.Shot> copies(Object kept) {
        List<ComingUpShots.Shot> out = new ArrayList<>();
        for (ComingUpShots.Shot s : (List<ComingUpShots.Shot>) kept) out.add(s.copy());
        return out;
    }

    /** Tests: the competitions' news read let go. */
    static void forgetFeeds() {
        synchronized (FEEDS) {
            FEEDS.clear();
        }
    }

    /** A driver's side: his own cut-outs, the best first. */
    private static Found person(Context app, World w, Job j, Found was, boolean[] failed) {
        for (String url : j.own) {
            if (url == null || url.isEmpty()) continue;
            if (was != null && url.equals(was.url)) return was;
            Found f = prepare(app, w, url, false, j.who, OFFICIAL, 0L, failed);
            if (f != null) return f;
        }
        return null;
    }

    /** The photo at url fetched and trimmed (trim()); null when it isn't one for the poster. */
    private static Found prepare(Context app, World w, String url, boolean opaque, String player, String source, long at, boolean[] failed) {
        File dir = dir(app);
        String name = hash(url);
        File raw = new File(dir, name + ".part");
        try {
            if (!w.download(url, raw, MAX_BYTES)) {
                failed[0] = true;
                return null;
            }
            if (!waitQuiet()) {
                failed[0] = true;
                return null;
            }
            return trim(raw, new File(dir, name + (opaque ? ".jpg" : ".png")), url, opaque, player, source, at, kMax,
                    copy -> w.face(copy, opaque), true);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            raw.delete();
        }
    }

    static File dir(Context app) {
        File d = new File(app.getCacheDir(), "coming_up_photos");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** A file no longer any side's let go. */
    private static void forgetFile(SharedPreferences store, String file, String except) {
        for (Map.Entry<String, ?> e : store.getAll().entrySet()) {
            if (e.getKey().equals(except) || !(e.getValue() instanceof String)) continue;
            if (((String) e.getValue()).contains(file)) return;
        }
        //noinspection ResultOfMethodCallIgnored
        new File(file).delete();
        synchronized (HALVES) {
            for (Iterator<String> it = HALVES.keySet().iterator(); it.hasNext(); ) if (it.next().startsWith(file + "|")) it.remove();
        }
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 12; i++) b.append(String.format("%02x", d[i]));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    // ---- trimming ----------------------------------------------------------------------------------------------------

    /** His face in a copy of a photo (the device's: FaceDetector; tests give it). */
    interface Faces {
        float[] find(Bitmap copy);
    }

    /**
     * A photo on disk made ready for the poster: his face found in a copy about LOOK_PX wide, the photo refused when his
     * face would need more than MAX_UP on the biggest poster (kMax) or, for a photo with its own ground, when his head and
     * shoulders aren't in it; else the part a half can show decoded at the size needed (inSampleSize, a region of it on
     * the device) and kept at most about KEEP_PX along its longer side (never less than the biggest poster needs). Null
     * for none. Off the main thread.
     */
    static Found trim(File raw, File out, String url, boolean opaque, String player, String source, long at, float kMax, Faces faces,
                      boolean regions) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(raw.getPath(), o);
        int w0 = o.outWidth, h0 = o.outHeight;
        if (w0 < 120 || h0 < 120) return null;
        int s1 = 1;
        while (Math.max(w0, h0) / (s1 * 2) >= LOOK_PX) s1 *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = s1;
        Bitmap look = BitmapFactory.decodeFile(raw.getPath(), d);
        if (look == null) return null;
        float[] e;
        float k1 = w0 / (float) look.getWidth();
        try {
            e = faces.find(look);
        } finally {
            look.recycle();
        }
        if (e == null || e.length < 3 || e[2] <= 0f) return null;
        return cut(raw, out, url, opaque, player, source, at, kMax, e[0] * k1, e[1] * k1, e[2] * k1, w0, h0, regions);
    }

    /**
     * Previews and tests: a photo on disk made ready as the device makes one, his eyes given in the photo's own px (the
     * tests' Android has no face finder); null when it isn't one for the poster at kMax.
     */
    public static Found prepareFile(File raw, File out, String url, boolean opaque, String player, String source, long at, float kMax,
                                    float cx, float cy, float ed) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(raw.getPath(), o);
        if (o.outWidth < 120 || o.outHeight < 120) return null;
        return cut(raw, out, url, opaque, player, source, at, kMax, cx, cy, ed, o.outWidth, o.outHeight, false);
    }

    /**
     * Pure: whether a face ed px apart at cx, cy in a w0 x h0 photo will do: sharp enough, and (a photo) whole enough: his
     * whole head (ComingUpShots.HEAD_UP eye gaps above his eyes), both sides of his face and down to his shoulders.
     */
    static boolean fits(float cx, float cy, float ed, int w0, int h0, boolean opaque, float kMax) {
        if (ed <= 0f || ComingUpShots.up(ed, kMax) > ComingUpShots.MAX_UP + 1e-4f) return false;
        return !opaque || cx - 1.5f * ed >= 0f && cx + 1.5f * ed <= w0 && cy - ComingUpShots.HEAD_UP * ed >= 0f
                && cy + 3f * ed <= h0;
    }

    /** Pure: the part of a photo a poster's half can show, {left, top, right, bottom}: wide of his face, down to his waist. */
    static int[] part(float cx, float cy, float ed, int w0, int h0) {
        int l = Math.max(0, Math.round(cx - 2.6f * ed)), r = Math.min(w0, Math.round(cx + 2.6f * ed));
        int t = Math.max(0, Math.round(cy - 2.7f * ed)), b = Math.min(h0, Math.round(cy + 10.6f * ed));
        return new int[]{l, t, r, b};
    }

    /** Pure: how much smaller than the photo the copy kept is (1 at most: never enlarged). */
    static float keepScale(int partW, int partH, float ed, float kMax) {
        return Math.min(1f, Math.max(KEEP_PX / (float) Math.max(1, Math.max(partW, partH)), ComingUpShots.EYE_GAP * kMax / ed));
    }

    private static Found cut(File raw, File out, String url, boolean opaque, String player, String source, long at, float kMax,
                             float cx, float cy, float ed, int w0, int h0, boolean regions) {
        if (!fits(cx, cy, ed, w0, h0, opaque, kMax)) return null;
        int[] pt = part(cx, cy, ed, w0, h0);
        int pw = pt[2] - pt[0], ph = pt[3] - pt[1];
        if (pw < 16 || ph < 16) return null;
        float sc = keepScale(pw, ph, ed, kMax);
        int s2 = 1;
        while (1f / (s2 * 2) >= sc) s2 *= 2;
        Bitmap got = regions ? region(raw, pt, s2) : null;
        if (got == null) {
            // the whole photo at a size memory allows, then its part cut out
            int s = s2;
            while ((long) (w0 / s) * (h0 / s) * 4L > (48L << 20)) s *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = s;
            Bitmap whole = BitmapFactory.decodeFile(raw.getPath(), d);
            if (whole == null) return null;
            float f = whole.getWidth() / (float) w0;
            int l = Math.round(pt[0] * f), t = Math.round(pt[1] * f);
            int cw = Math.max(1, Math.min(whole.getWidth() - l, Math.round(pw * f))), chh = Math.max(1, Math.min(whole.getHeight() - t, Math.round(ph * f)));
            got = Bitmap.createBitmap(whole, l, t, cw, chh);
            if (got != whole) whole.recycle();
        }
        int tw = Math.max(1, Math.round(pw * sc)), th = Math.max(1, Math.round(ph * sc));
        Bitmap copy = shrink(got, tw, th);
        try (OutputStream o = new FileOutputStream(out)) {
            if (!copy.compress(opaque ? Bitmap.CompressFormat.JPEG : Bitmap.CompressFormat.PNG, 90, o)) return null;
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        } finally {
            copy.recycle();
        }
        return new Found(out.getPath(), url, player, source, (cx - pt[0]) * sc, (cy - pt[1]) * sc, ed * sc, tw, th, opaque, at);
    }

    /** The part of the photo decoded by itself at 1/sample (the whole never held), or null where that can't be done. */
    @SuppressWarnings("deprecation")
    private static Bitmap region(File raw, int[] pt, int sample) {
        BitmapRegionDecoder dec = null;
        try {
            dec = BitmapRegionDecoder.newInstance(raw.getPath(), false);
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            return dec.decodeRegion(new Rect(pt[0], pt[1], pt[2], pt[3]), d);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        } finally {
            if (dec != null) dec.recycle();
        }
    }

    /** A picture made w x h, halved step by step first while it is twice as big (a smooth shrink); the source let go. */
    static Bitmap shrink(Bitmap src, int w, int h) {
        Bitmap b = src;
        while (b.getWidth() / 2 >= w && b.getHeight() / 2 >= h) {
            Bitmap half = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() / 2), Math.max(1, b.getHeight() / 2), true);
            if (half != b) b.recycle();
            b = half;
        }
        if (b.getWidth() == w && b.getHeight() == h) return b;
        Bitmap out = Bitmap.createScaledBitmap(b, w, h, true);
        if (out != b) b.recycle();
        return out;
    }

    /**
     * His face in a copy (FaceDetector, on a 16-bit copy of an even width; a cut-out over mid-grey): the biggest
     * confident face; null for none, or for a match photo with a second face nearly as big (whose photo it is isn't sure).
     */
    static float[] faceIn(Bitmap copy, boolean opaque) {
        int w = copy.getWidth() & ~1, h = copy.getHeight();
        if (w < 2 || h < 2) return null;
        Bitmap look = null;
        try {
            look = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(look);
            c.drawColor(0xFF808080);
            c.drawBitmap(copy, 0, 0, null);
            FaceDetector.Face[] faces = new FaceDetector.Face[4];
            int n = new FaceDetector(w, h, faces.length).findFaces(look, faces);
            FaceDetector.Face best = null;
            float second = 0f;
            for (int i = 0; i < n; i++) {
                FaceDetector.Face f = faces[i];
                if (f == null || f.confidence() < MIN_CONFIDENCE) continue;
                if (best == null || f.eyesDistance() > best.eyesDistance()) {
                    if (best != null) second = Math.max(second, best.eyesDistance());
                    best = f;
                } else {
                    second = Math.max(second, f.eyesDistance());
                }
            }
            if (best == null) return null;
            if (opaque && second >= SECOND_FACE * best.eyesDistance()) return null;
            PointF mid = new PointF();
            best.getMidPoint(mid);
            return new float[]{mid.x, mid.y, best.eyesDistance(), best.confidence(), n, second};
        } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            return null;
        } finally {
            if (look != null) look.recycle();
        }
    }

    /** The world on the device: ESPN's feeds and photos (as "Mozilla/5.0"), FaceDetector. */
    static World live(Context app) {
        return new World() {
            @Override public String json(String url) {
                if (url == null || url.isEmpty()) return null;
                try {
                    return new String(Net.get(url, LineupSources.GENERIC, 8_000, 12_000, 6 << 20), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    return null;
                }
            }

            @Override public boolean download(String url, File to, int max) {
                try {
                    return Net.stream(url, LineupSources.GENERIC, 8_000, 15_000, max, in -> save(in, to));
                } catch (Exception e) {
                    return false;
                }
            }

            @Override public float[] face(Bitmap copy, boolean opaque) {
                return faceIn(copy, opaque);
            }
        };
    }

    /** A body streamed into a file at most RATE bytes a second, stopped (false) as soon as the app's gate says busy. */
    private static boolean save(InputStream in, File to) throws java.io.IOException {
        long start = SystemClock.uptimeMillis(), n = 0;
        try (OutputStream o = new FileOutputStream(to)) {
            byte[] buf = new byte[32_768];
            for (int got; (got = in.read(buf)) > 0; ) {
                o.write(buf, 0, got);
                n += got;
                if (gate.getAsBoolean()) return false;
                long due = n * 1000L / RATE, spent = SystemClock.uptimeMillis() - start;
                if (due > spent) {
                    try {
                        Thread.sleep(due - spent);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
        }
        return n > 0;
    }

    // ---- the poster's halves ----------------------------------------------------------------------------------------

    private static final LinkedHashMap<String, Bitmap> HALVES = new LinkedHashMap<>(16, 0.75f, true);
    private static final Set<String> MAKING = new HashSet<>();
    private static int halvesBytes;

    private static String halfKey(Found f, boolean away, float k, float pad) {
        return f.file + "|" + away + "|" + Math.round(k * 1000f) + "|" + Math.round(pad * 1000f);
    }

    /**
     * A side's half of a poster drawn k px a design px with its body pad px in from its bitmap's top left (its ring's room;
     * 0 for the phone's card), as made (null while it is being made, or when the photo would be enlarged more than MAX_UP
     * at k: the crest then); asked for when it isn't. Main thread (it only looks).
     */
    public static Bitmap half(Found f, boolean away, float k, float pad) {
        if (f == null || k <= 0f || ComingUpShots.up(f.ed, k) > ComingUpShots.MAX_UP + 1e-4f) return null;
        String key = halfKey(f, away, k, pad);
        synchronized (HALVES) {
            Bitmap b = HALVES.get(key);
            if (b != null && !b.isRecycled()) return b;
            if (!MAKING.add(key)) return null;
        }
        makers().execute(() -> {
            try {
                if (!waitQuiet()) return;
                Bitmap b = makeHalf(f, away, k, pad);
                if (b != null) {
                    keep(key, b);
                    tell();
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // its crest stays
            } finally {
                synchronized (HALVES) {
                    MAKING.remove(key);
                }
            }
        });
        return null;
    }

    /** A side's half as made, or null; nothing asked for (the hosts' check whether a panel is to be drawn again). */
    public static Bitmap peek(Found f, boolean away, float k, float pad) {
        if (f == null) return null;
        synchronized (HALVES) {
            Bitmap b = HALVES.get(halfKey(f, away, k, pad));
            return b == null || b.isRecycled() ? null : b;
        }
    }

    /**
     * Pure of the network: what a panel's photos are at k as things stand (a side's photo, and whether its half is made),
     * so a host keeps a panel drawn until it changes. Main thread.
     */
    public static String state(ComingUp.Panel p, float k, float pad) {
        StringBuilder b = new StringBuilder();
        for (boolean away : new boolean[]{false, true}) {
            Found f = found(p, away);
            if (f == null) b.append('-');
            else b.append(f.file).append(peek(f, away, k, pad) != null ? '+' : '?');
            b.append('|');
        }
        return b.toString();
    }

    /**
     * The halves of the first n panels' photos at k (pad as half()) made now, on the caller's thread (the TV's pop-up, off
     * the main thread before it comes).
     */
    public static void warm(List<ComingUp.Panel> panels, int n, float k, float pad) {
        if (panels == null) return;
        for (int i = 0; i < panels.size() && i < n; i++) {
            ComingUp.Panel p = panels.get(i);
            for (boolean away : new boolean[]{false, true}) {
                Found f = found(p, away);
                if (f == null) continue;
                if (ComingUpShots.up(f.ed, k) > ComingUpShots.MAX_UP + 1e-4f) continue;
                String key = halfKey(f, away, k, pad);
                synchronized (HALVES) {
                    Bitmap had = HALVES.get(key);
                    if (had != null && !had.isRecycled()) continue;
                }
                try {
                    Bitmap b = makeHalf(f, away, k, pad);
                    if (b != null) keep(key, b);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // its crest stays
                }
            }
        }
    }

    private static void keep(String key, Bitmap b) {
        synchronized (HALVES) {
            Bitmap old = HALVES.put(key, b);
            if (old != null) halvesBytes -= old.getByteCount();
            halvesBytes += b.getByteCount();
            // the oldest let go (never recycled: a panel may still be drawing it)
            for (Iterator<Map.Entry<String, Bitmap>> it = HALVES.entrySet().iterator(); halvesBytes > HALVES_BYTES && it.hasNext(); ) {
                Map.Entry<String, Bitmap> e = it.next();
                if (e.getKey().equals(key)) continue;
                halvesBytes -= e.getValue().getByteCount();
                it.remove();
            }
        }
    }

    /** Tests: the halves made so far, and the photos looked up, let go. */
    public static void forgetHalves() {
        synchronized (HALVES) {
            HALVES.clear();
            MAKING.clear();
            halvesBytes = 0;
        }
        LATEST.clear();
    }

    /**
     * Pure: a half's top left in the panel's bitmap, {x, y} px, at k with the body pad px in: the panel's edge (home) or
     * its centre line (away), its top. Whole px, so the half is drawn as it was made, never resampled.
     */
    public static int[] halfAt(boolean away, float k, float pad) {
        return new int[]{Math.round(pad + (away ? ComingUpPoster.CX : 0f) * k), Math.round(pad)};
    }

    /** Pure: a half's size at k, {width, height} px: its edge to the centre line (whole px of the bitmap), its top to the bar. */
    public static int[] halfSize(boolean away, float k, float pad) {
        int[] at = halfAt(away, k, pad);
        int right = Math.round(pad + (away ? ComingUpPoster.W : ComingUpPoster.CX) * k), bottom = Math.round(pad + ComingUpPoster.BAR_TOP * k);
        return new int[]{Math.max(1, right - at[0]), Math.max(1, bottom - at[1])};
    }

    /**
     * Pure: where a photo goes in its half at k, {left, top, width, height} px in the half: his eyes' middle on the
     * poster's eye line (EYE_HOME or EYE_AWAY, EYE_Y), the gap between them EYE_GAP design px.
     */
    public static float[] place(Found f, boolean away, float k, float pad) {
        int[] at = halfAt(away, k, pad);
        float s = ComingUpShots.EYE_GAP * k / f.ed;
        float eyeX = pad + (away ? ComingUpPoster.EYE_AWAY : ComingUpPoster.EYE_HOME) * k - at[0];
        float eyeY = pad + ComingUpPoster.EYE_Y * k - at[1];
        return new float[]{eyeX - f.cx * s, eyeY - f.cy * s, f.w * s, f.h * s};
    }

    /** A side's half made: the photo placed by his eyes, clipped at the centre line, faded into the ground lower down. */
    static Bitmap makeHalf(Found f, boolean away, float k, float pad) {
        Bitmap src = BitmapFactory.decodeFile(f.file);
        if (src == null) return null;
        int[] size = halfSize(away, k, pad), origin = halfAt(away, k, pad);
        int hw = size[0], hh = size[1];
        float[] at = place(f, away, k, pad);
        float s = at[2] / f.w;
        // shrunk by halves first while it is to be drawn at less than half its size (a smooth picture, not a sharp one)
        Bitmap use = src;
        while (s * src.getWidth() / use.getWidth() < 0.5f && use.getWidth() >= 4 && use.getHeight() >= 4) {
            Bitmap half = Bitmap.createScaledBitmap(use, use.getWidth() / 2, use.getHeight() / 2, true);
            if (use != src) use.recycle();
            use = half;
        }
        Bitmap out = Bitmap.createBitmap(hw, hh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Matrix m = new Matrix();
        m.setScale(at[2] / use.getWidth(), at[3] / use.getHeight());
        m.postTranslate(at[0], at[1]);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        c.drawBitmap(use, m, p);
        if (use != src) use.recycle();
        src.recycle();
        Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        // Lower down it fades into the ground: well above the photo's own foot, by the bar at the latest (smoothstep).
        float end = Math.min(at[1] + at[3] - 6f * k, hh), start = end - 185f * k;
        mask.setShader(new LinearGradient(0, start, 0, end, new int[]{0xFF000000, 0xD8000000, 0x80000000, 0x28000000, 0x00000000},
                new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, hw, hh, mask);
        if (f.opaque) {
            // a photo's own edges inside its half, soft
            float soft = 16f * k;
            if (at[0] > 0.5f) {
                mask.setShader(new LinearGradient(at[0], 0, at[0] + soft, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, Math.min(hw, at[0] + soft), hh, mask);
            }
            if (at[0] + at[2] < hw - 0.5f) {
                mask.setShader(new LinearGradient(at[0] + at[2] - soft, 0, at[0] + at[2], 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
                c.drawRect(Math.max(0f, at[0] + at[2] - soft), 0, hw, hh, mask);
            }
            if (at[1] > 0.5f) {
                mask.setShader(new LinearGradient(0, at[1], 0, at[1] + soft, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, hw, Math.min(hh, at[1] + soft), mask);
            }
        }
        // Clipped at the thin centre line (its own px: a soft edge where it falls inside one).
        Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        if (away) {
            float cut = pad + (ComingUpPoster.CX + 0.9f) * k - origin[0];
            if (cut > 0f) c.drawRect(0, 0, cut, hh, clear);
        } else {
            float cut = pad + (ComingUpPoster.CX - 0.9f) * k - origin[0];
            if (cut < hw) c.drawRect(cut, 0, hw, hh, clear);
        }
        return out;
    }
}
