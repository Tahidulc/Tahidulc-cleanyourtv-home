package com.gathin.homefieldtv.engine;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * A film's or an episode's copies gathered before OK ("it takes a while to load all the sources… make this instant"):
 * the playlists' are made from the catalogue at once (no network); TorBox's are its library's files matched to the
 * title, and the library is one read of the whole account (three lists, side by side), so that read is what the page
 * waited on. Here:
 *
 * <pre>
 *   ahead    the remote resting on a poster (REST_MS, never while a key is held): its TorBox copies matched now, the
 *            library read first only when older than AHEAD_FRESH_MS; one title at a time, at most WAITING waiting (the
 *            newest first, the older let go), at background priority, never in the start's first seconds (StartQuiet),
 *            while a stream starts or while a film plays full screen
 *   kept     each title's matched files (KEPT titles, the least lately used let go; on the disk too, for the next start),
 *            good while the library they came from stands, or up to TorBox.KEEP_MS old when none is held yet
 *   the page gather(): the copies known now at once (the playlists', TorBox's as kept), then TorBox's again once the
 *            library has been read afresh (older than TorBox.FRESH_MS), the list put right in place (merge: the rows
 *            down to the remote's stay where they are)
 * </pre>
 *
 * Only names, sizes and ids are kept: never the key, an address or a login. Nothing is logged but times and counts.
 */
public final class CopiesAhead {
    private CopiesAhead() {}

    /** How long the remote rests on a poster before its copies are gathered (a screen with a rest of its own uses that). */
    public static final long REST_MS = 400L;
    /** Gathering ahead reads the library again only when it is older than this (the page itself after TorBox.FRESH_MS). */
    static final long AHEAD_FRESH_MS = 10 * 60_000L;
    /** Titles waiting to be gathered ahead, at most (the newest first). */
    static final int WAITING = 2;
    /** Titles whose copies are kept, at most, and files kept for each. */
    static final int KEPT = 48, FILES = 24;
    /** After TorBox didn't answer a read ahead, none ahead for this long. */
    static final long FAILED_MS = 2 * 60_000L;
    private static final String FILE = "copies-ahead.json";
    private static volatile long failedAt = -FAILED_MS;

    // ---- what is kept ------------------------------------------------------------------------------------------------

    /** One title's TorBox files as matched, and the library they were matched in (its generation and when it was read). */
    static final class Entry {
        final List<TorBox.File> files;
        final int generation;
        final long at;

        Entry(List<TorBox.File> files, int generation, long at) {
            this.files = files;
            this.generation = generation;
            this.at = at;
        }

        /** Matched in the library held now. */
        boolean exact(int generation) {
            return generation != 0 && this.generation == generation;
        }

        /** Young enough to list at once while no library is held (now, wall clock). */
        boolean usable(long now, long keepMs) {
            return at > 0 && now >= at && now - at <= keepMs;
        }
    }

    /** Pure: the titles' entries, at most `most`, the least lately used let go first. Any thread. */
    static final class Kept {
        private final int most;
        private final LinkedHashMap<String, Entry> map = new LinkedHashMap<>(16, 0.75f, true);

        Kept(int most) {
            this.most = most;
        }

        synchronized void put(String key, Entry e) {
            if (key == null || e == null) return;
            map.put(key, e);
            Iterator<String> it = map.keySet().iterator();
            while (map.size() > most && it.hasNext()) {
                it.next();
                it.remove();
            }
        }

        synchronized Entry get(String key) {
            return key == null ? null : map.get(key);
        }

        synchronized int size() {
            return map.size();
        }

        synchronized void clear() {
            map.clear();
        }

        /** The entries, the least lately used first (for the disk). */
        synchronized List<Map.Entry<String, Entry>> all() {
            return new ArrayList<>(map.entrySet());
        }
    }

    /**
     * Pure: what is listed at once for a title (null: nothing yet). Its entry when matched in the library held now; else,
     * with no library held, a kept one up to keepMs old. With a library held but not matched in, nothing: it is matched
     * in a moment (no network).
     */
    static Entry known(Entry e, int generation, boolean held, long now, long keepMs) {
        if (e == null) return null;
        if (e.exact(generation)) return e;
        return !held && e.usable(now, keepMs) ? e : null;
    }

    // ---- the titles waiting to be gathered ahead ------------------------------------------------------------------------

    /** Pure: the titles waiting, the newest first, at most `most` (the oldest let go); one rested on again comes first. */
    static final class Queue<T> {
        private final int most;
        private final ArrayDeque<String> keys = new ArrayDeque<>();
        private final Map<String, T> jobs = new HashMap<>();

        Queue(int most) {
            this.most = most;
        }

        synchronized void want(String key, T job) {
            if (key == null || job == null) return;
            keys.remove(key);
            keys.addFirst(key);
            jobs.put(key, job);
            while (keys.size() > most) jobs.remove(keys.removeLast());
        }

        /** The newest waiting, taken (null: none). */
        synchronized T next() {
            String k = keys.pollFirst();
            return k == null ? null : jobs.remove(k);
        }

        synchronized boolean waiting(String key) {
            return jobs.containsKey(key);
        }

        synchronized int size() {
            return keys.size();
        }

        synchronized void clear() {
            keys.clear();
            jobs.clear();
        }
    }

    /** Pure: the remote's rest on one title; moving to another starts it again. */
    static final class Rest {
        private String on;
        private long since;
        private boolean given;

        /** The remote on key at now: when its rest is up (the same title again keeps its first time). */
        synchronized long on(String key, long now) {
            if (key == null) {
                on = null;
                return Long.MAX_VALUE;
            }
            if (!key.equals(on)) {
                on = key;
                since = now;
                given = false;
            }
            return since + REST_MS;
        }

        /** The title the remote has rested on REST_MS by now, once; null while it moves or once given. */
        synchronized String due(long now) {
            if (on == null || given || now - since < REST_MS) return null;
            given = true;
            return on;
        }

        synchronized void off() {
            on = null;
        }
    }

    /**
     * Pure: whether copies may be gathered ahead now: TorBox in use, and nothing of the start's being held, no stream
     * starting or playing, no film full screen.
     */
    static boolean allowed(boolean startHeld, boolean streaming, boolean fullScreen, boolean torbox) {
        return torbox && !startHeld && !streaming && !fullScreen;
    }

    /**
     * Pure: the copies the cover lists now (shown) and as they are known now (want, in the order they are tried). A copy
     * already listed stays the same object (its facts read meanwhile go with it). With the remote on a source the family
     * has moved to (at: its place; -1: none), every row down to it stays where it is and the rest follow in want's
     * order, so nothing moves under the remote; else want's order.
     */
    public static List<Catalog.Play> merge(List<Catalog.Play> shown, List<Catalog.Play> want, int at) {
        Map<String, Catalog.Play> had = new HashMap<>();
        for (Catalog.Play p : shown) if (p != null && p.url != null) had.put(p.url, p);
        List<Catalog.Play> wanted = new ArrayList<>(want.size());
        java.util.Set<String> in = new java.util.HashSet<>();
        for (Catalog.Play p : want) {
            if (p == null || p.url == null || !in.add(p.url)) continue;
            Catalog.Play old = had.get(p.url);
            wanted.add(old != null ? old : p);
        }
        if (at < 0 || at >= shown.size()) return wanted;
        List<Catalog.Play> out = new ArrayList<>(wanted.size());
        java.util.Set<String> placed = new java.util.HashSet<>();
        for (int i = 0; i <= at; i++) {
            Catalog.Play p = shown.get(i);
            if (p != null && in.contains(p.url) && placed.add(p.url)) out.add(had.get(p.url));
        }
        for (Catalog.Play p : wanted) if (placed.add(p.url)) out.add(p);
        return out;
    }

    /** Pure: whether two lists are the same copies in the same order (by address). */
    public static boolean same(List<Catalog.Play> a, List<Catalog.Play> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            String x = a.get(i).url, y = b.get(i).url;
            if (x == null ? y != null : !x.equals(y)) return false;
        }
        return true;
    }

    /** A title's (or an episode's) key here. */
    static String keyOf(Catalog.Title t, Catalog.Episode e) {
        return e == null ? t.key : t.key + "#" + e.season + "x" + e.number;
    }

    // ---- state ---------------------------------------------------------------------------------------------------------

    private static final Kept KEPT_NOW = new Kept(KEPT);
    private static final Queue<Job> QUEUE = new Queue<>(WAITING);
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final Rest REST = new Rest();
    private static volatile boolean loaded;
    /** The film player is in front (VodActivity: resumed to paused): nothing gathered ahead meanwhile. */
    private static volatile boolean fullScreen;
    /** Tests: gathered ahead even while Exec.inline (else never in a preview or the JVM tests). */
    static volatile boolean inTests;
    /** Titles gathered ahead (tests, HFPerf). */
    static final java.util.concurrent.atomic.AtomicInteger AHEAD = new java.util.concurrent.atomic.AtomicInteger();

    private static final class Job {
        final Context app;
        final Catalog.Title title;
        final Catalog.Episode episode;

        Job(Context app, Catalog.Title title, Catalog.Episode episode) {
            this.app = app;
            this.title = title;
            this.episode = episode;
        }
    }

    /** The film player came to the front (true) or went (false). */
    public static void fullScreen(boolean on) {
        fullScreen = on;
        if (on) QUEUE.clear();
    }

    /** TorBox's key changed or was forgotten: nothing kept is the account's any more (the disk's copy let go too). */
    static void forget(Context c) {
        KEPT_NOW.clear();
        QUEUE.clear();
        loaded = true;
        Context app = c.getApplicationContext();
        Exec.io(() -> {
            java.io.File f = new java.io.File(app.getFilesDir(), FILE);
            if (f.exists() && !f.delete()) android.util.Log.w("HomefieldTv", "copies kept not let go");
        });
    }

    // ---- ahead of OK -----------------------------------------------------------------------------------------------

    /**
     * The remote on a poster (main thread): once it has rested REST_MS on it, its copies gathered ahead (want). Each move
     * starts the rest again, so the posters only passed ask for nothing.
     */
    public static void rest(Context c, Catalog.Title t) {
        if (t == null || !TorBox.on(c)) {
            REST.off();
            return;
        }
        Context app = c.getApplicationContext();
        if (!loaded && !Exec.inline) Exec.io(() -> load(app));
        long now = StreamGate.now(), due = REST.on(t.key, now);
        resting = t;
        restApp = app;
        Exec.main.removeCallbacks(RESTED);
        Exec.main.postDelayed(RESTED, Math.max(0L, due - now) + 10L);
    }

    /** The remote left the posters (the page went): no rest under way. */
    public static void restOff() {
        REST.off();
        resting = null;
        Exec.main.removeCallbacks(RESTED);
    }

    private static volatile Catalog.Title resting;
    private static volatile Context restApp;
    private static final Runnable RESTED = () -> {
        Catalog.Title t = resting;
        String k = REST.due(StreamGate.now());
        if (t != null && t.key.equals(k)) want(restApp, t, null);
    };

    /**
     * A title's copies (a series: the episode its page would play first; none: its TorBox library alone) gathered ahead
     * of OK, off the main thread at background priority, when allowed and not known already. Any thread.
     */
    public static void want(Context c, Catalog.Title t, Catalog.Episode e) {
        if (c == null || t == null || Exec.inline && !inTests) return;
        if (!allowed(StartQuiet.holding(), StreamGate.starting() || Playing.busy(), fullScreen, TorBox.on(c))) return;
        Context app = c.getApplicationContext();
        long age = TorBox.age(app);
        boolean libraryOk = age >= 0 && age < AHEAD_FRESH_MS;
        if (libraryOk && (t.series && e == null || exactNow(keyOf(t, e)))) return;
        QUEUE.want(t.series && e == null ? "library" : keyOf(t, e), new Job(app, t, e));
        pump();
    }

    private static boolean exactNow(String key) {
        Entry e = KEPT_NOW.get(key);
        return e != null && e.exact(TorBox.generation());
    }

    private static void pump() {
        if (!RUNNING.compareAndSet(false, true)) return;
        if (Exec.inline) {
            drain();
            return;
        }
        ApiGate.in(() -> {
            drain();
            return null;
        });
    }

    /** The waiting titles gathered one at a time (the newest first) at background priority; then free for the next. */
    private static void drain() {
        int was = Exec.lower();
        try {
            Job j;
            while ((j = QUEUE.next()) != null) {
                if (!allowed(StartQuiet.holding(), StreamGate.starting() || Playing.busy(), fullScreen, TorBox.on(j.app))) {
                    QUEUE.clear();
                    break;
                }
                ahead(j);
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            Exec.trouble(e);
        } finally {
            Exec.restore(was);
            RUNNING.set(false);
        }
        if (QUEUE.size() > 0) pump();
    }

    private static void ahead(Job j) {
        long t0 = StreamGate.now();
        load(j.app);
        List<TorBox.File> lib = TorBox.held(j.app);
        long age = TorBox.age(j.app);
        if (lib == null || age < 0 || age >= AHEAD_FRESH_MS) {
            // TorBox not answering lately: not asked again ahead of OK for a while (the page asks for itself).
            if (StreamGate.now() - failedAt < FAILED_MS) return;
            try {
                lib = TorBox.library(j.app, false);
            } catch (IOException x) {
                failedAt = StreamGate.now();
                return;
            }
        }
        if (!j.title.series || j.episode != null) match(j.app, lib, j.title, j.episode);
        AHEAD.incrementAndGet();
        Perf.ms("copies.ahead", StreamGate.now() - t0, j.episode != null ? "episode" : j.title.series ? "library" : "film");
    }

    /** The title's files matched in lib (no network) and kept; null when lib is none. */
    private static List<TorBox.File> match(Context app, List<TorBox.File> lib, Catalog.Title t, Catalog.Episode e) {
        if (lib == null) return null;
        int gen = TorBox.generation();
        long at = TorBox.libraryAt();
        List<TorBox.File> found = TorBox.matched(lib, t, e);
        if (found.size() > FILES) found = new ArrayList<>(found.subList(0, FILES));
        KEPT_NOW.put(keyOf(t, e), new Entry(found, gen, at));
        saveSoon(app);
        return found;
    }

    // ---- the page --------------------------------------------------------------------------------------------------

    /** What gather() answers: the copies in the order they are tried, and whether more is coming (TorBox read afresh). */
    public interface Found {
        void found(List<Catalog.Play> copies, boolean more);
    }

    /**
     * Every copy of a film or an episode for its page (main thread; answered there): at once what is known now (the
     * playlists', TorBox's as kept), then, when TorBox's library is held but not matched yet, a moment later; when it is
     * older than TorBox.FRESH_MS or none is held, again once it has been read (more: true until then). TorBox's first
     * unless Settings put them last.
     */
    public static void gather(Context c, Catalog.Title t, Catalog.Episode e, Found done) {
        gather(c, t, e, done, true);
    }

    /** The same; meanwhile: the playlists' listed alone while TorBox's are still to be read (the page's, not the player's). */
    private static void gather(Context c, Catalog.Title t, Catalog.Episode e, Found done, boolean meanwhile) {
        long t0 = StreamGate.now();
        Catalog cat = Catalog.get(c);
        Catalog.Play mine = e == null ? cat.play(t) : cat.play(t, e);
        boolean first = TorBox.first(c);
        if (!TorBox.on(c)) {
            done.found(TorBox.order(new ArrayList<>(), mine, first), false);
            return;
        }
        Context app = c.getApplicationContext();
        if (!loaded) {
            // What was kept before this start read from the disk first (a moment, off the main thread).
            Exec.io(() -> {
                load(app);
                Exec.main(() -> gather(c, t, e, done, meanwhile));
            });
            return;
        }
        String key = keyOf(t, e);
        List<TorBox.File> held = TorBox.held(app);
        Entry now = known(KEPT_NOW.get(key), TorBox.generation(), held != null, System.currentTimeMillis(), TorBox.KEEP_MS);
        boolean due = !TorBox.fresh(app);
        if (now != null) {
            boolean more = due || !now.exact(TorBox.generation());
            done.found(TorBox.order(TorBox.plays(now.files), mine, first), more);
            Perf.ms("copies.page", StreamGate.now() - t0, "kept" + (more ? ", read again behind" : ""));
            if (!more) return;
        } else if (held == null && meanwhile) {
            // TorBox's to come: the playlists' listed meanwhile (made from the catalogue, no network).
            done.found(TorBox.order(new ArrayList<>(), mine, first), true);
        }
        Exec.io(() -> {
            load(app);
            List<TorBox.File> lib = held, last = now == null ? null : now.files;
            if (lib != null && now == null) {
                // Held: matched now (no network) and listed; read afresh after it when due.
                List<TorBox.File> found = match(app, lib, t, e);
                last = found;
                Exec.main(() -> done.found(TorBox.order(TorBox.plays(found), mine, first), due));
                Perf.ms("copies.page", StreamGate.now() - t0, "matched" + (due ? ", read again behind" : ""));
                if (!due) return;
            }
            try {
                lib = TorBox.library(app, false);
            } catch (IOException x) {
                // Not answering: what was listed stays (the playlists' alone when nothing of TorBox's was).
                List<TorBox.File> had = last;
                Exec.main(() -> done.found(TorBox.order(TorBox.plays(had), mine, first), false));
                return;
            }
            List<TorBox.File> found = match(app, lib, t, e);
            Exec.main(() -> done.found(TorBox.order(TorBox.plays(found), mine, first), false));
            Perf.ms("copies.page", StreamGate.now() - t0, "read");
        });
    }

    /**
     * Every copy, answered once (main thread) for the player: at once from what is kept or the library held lately (read
     * again behind it when older than TorBox.FRESH_MS, for next time), else once TorBox has been read.
     */
    public static void copies(Context c, Catalog.Title t, Catalog.Episode e, Consumer<List<Catalog.Play>> done) {
        boolean[] given = {false};
        gather(c, t, e, (list, more) -> {
            if (given[0]) return;
            given[0] = true;
            done.accept(list);
        }, false);
    }

    // ---- the disk ------------------------------------------------------------------------------------------------------

    private static final AtomicBoolean SAVING = new AtomicBoolean();

    /** The kept titles read from the disk once (off the main thread), the first time anything is gathered. */
    private static void load(Context app) {
        if (loaded) return;
        synchronized (CopiesAhead.class) {
            if (loaded) return;
            loaded = true;
            if (Exec.inline && !inTests) return;
            java.io.File f = new java.io.File(app.getFilesDir(), FILE);
            if (!f.exists() || f.length() > 512 * 1024) return;
            try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                for (Map.Entry<String, Entry> e : read(Bounded.text(in, f.length(), 512 * 1024)).entrySet()) {
                    if (KEPT_NOW.get(e.getKey()) == null) KEPT_NOW.put(e.getKey(), e.getValue());
                }
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("HomefieldTv", "copies kept not read: " + e.getClass().getSimpleName());
            }
        }
    }

    /** The kept titles written a few seconds after the last change (once for a run of them), off the main thread. */
    private static void saveSoon(Context app) {
        if (Exec.inline || !SAVING.compareAndSet(false, true)) return;
        Exec.main.postDelayed(() -> Exec.io(() -> {
            SAVING.set(false);
            String body = write(KEPT_NOW.all(), System.currentTimeMillis(), TorBox.KEEP_MS);
            java.io.File f = new java.io.File(app.getFilesDir(), FILE), tmp = new java.io.File(app.getFilesDir(), FILE + ".tmp");
            try (java.io.OutputStream o = new java.io.FileOutputStream(tmp)) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return;
            }
            if (!tmp.renameTo(f)) android.util.Log.w("HomefieldTv", "copies kept not written");
        }), 3_000L);
    }

    /** Pure: the entries as kept on the disk, those older than keepMs left out (their library's time, not the key). */
    static String write(List<Map.Entry<String, Entry>> all, long now, long keepMs) {
        JSONArray out = new JSONArray();
        try {
            for (Map.Entry<String, Entry> me : all) {
                Entry e = me.getValue();
                if (!e.usable(now, keepMs)) continue;
                JSONArray files = new JSONArray();
                for (TorBox.File f : e.files) {
                    files.put(new JSONObject().put("k", f.kind).put("i", f.itemId).put("f", f.id).put("n", f.name)
                            .put("p", f.path).put("d", f.item).put("s", f.size).put("a", f.added).put("1", f.single));
                }
                out.put(new JSONObject().put("t", me.getKey()).put("at", e.at).put("files", files));
            }
        } catch (JSONException ignored) {
            // nothing more to write
        }
        return out.toString();
    }

    /** Pure: the entries read back (none matched in a library held now: generation 0), the least lately used first. */
    static LinkedHashMap<String, Entry> read(String body) {
        LinkedHashMap<String, Entry> out = new LinkedHashMap<>();
        try {
            JSONArray all = new JSONArray(body);
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.optJSONObject(i);
                if (o == null || o.optString("t", "").isEmpty()) continue;
                JSONArray fs = o.optJSONArray("files");
                List<TorBox.File> files = new ArrayList<>();
                for (int j = 0; fs != null && j < fs.length() && files.size() < FILES; j++) {
                    JSONObject f = fs.optJSONObject(j);
                    if (f == null) continue;
                    TorBox.File file = new TorBox.File(f.optString("k", "torrent"), f.optInt("i"), f.optInt("f"), f.optString("n", ""),
                            f.optString("p", ""), f.optString("d", ""), f.optLong("s"));
                    file.added = f.optLong("a");
                    file.single = f.optBoolean("1");
                    files.add(file);
                }
                out.put(o.getString("t"), new Entry(files, 0, o.optLong("at")));
            }
        } catch (JSONException e) {
            // a copy cut short: what was read stands
        }
        return out;
    }

    // ---- tests -----------------------------------------------------------------------------------------------------

    static Kept kept() {
        return KEPT_NOW;
    }

    static void reset() {
        KEPT_NOW.clear();
        QUEUE.clear();
        REST.off();
        loaded = false;
        fullScreen = false;
        AHEAD.set(0);
        failedAt = -FAILED_MS;
    }
}
