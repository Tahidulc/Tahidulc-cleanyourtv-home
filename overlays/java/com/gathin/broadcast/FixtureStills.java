package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * A fixture as its card poster, standing still, for the Sports pages of both apps: the match card the scoreboard shows
 * before kick-off, at half time and at full time (FixturePosters: the look chosen there, with its own fallbacks), drawn
 * once it has settled and kept as one picture. Before kick-off it says VS, at half and full time the score under its
 * label, and while a game is played LIVE with its minute over the score as it stands (a moment only Sports has).
 *
 * <p>Nothing is made on the main thread: the page asks for the fixture it rests on (want), goes on showing its plain
 * look, and is told when the picture is there (kept). One is made at a time on a thread of its own, the latest asked
 * for; a fixture passed on the way is never made. The poster of the fixture made last is held, so a goal or the next
 * minute only makes its small score again, with no picture fetched or cut out twice. A few finished pictures are kept,
 * the one used longest ago let go first; a fixture that has no poster (no photos good enough) is not tried again for a
 * while, and its page keeps the look it has.
 */
public final class FixtureStills {
    /** A game being played: Sports' own moment (the scoreboard's card has PRE, HT and FT). */
    public static final String LIVE = "live";
    /** Where in the reveal the poster stands still: everything is in by 1.5 s and starts going at 2.9 s. */
    static final long STILL_MS = 2_000L;
    /** A fixture with no poster is asked for again only after this long. */
    static final long MISS_MS = 10 * 60_000L;
    /** The most fixtures remembered as having none. */
    static final int MISSES = 64;

    /** One fixture's picture asked for: who plays, the look, the moment and the size. */
    public static final class Want {
        public FixturePosters.Inputs in;
        /** FixturePosters.PRE, HT or FT, or LIVE. */
        public String moment = FixturePosters.PRE;
        /** A live game's clock as the page says it ("67'"), "" when not known. */
        public String clock = "";
        /** The score as it stands, -1 when not known. */
        public int home = -1, away = -1;
        public int w, h;

        /** What its poster is made from, the moment aside: the game, the look, the channel and the size. */
        public String base() {
            return FixtureStills.base(in == null ? "" : in.gameId, in == null ? "" : in.look, in == null ? "" : in.channel, w, h);
        }

        public String key() {
            return FixtureStills.key(base(), moment, clock, home, away);
        }
    }

    // ---- the pure decisions ---------------------------------------------------------------------------------------------

    /** Pure: the moment a fixture's poster shows: full time once over, half time at the break, LIVE while played, else before. */
    public static String moment(boolean live, boolean halfTime, boolean over) {
        if (over) return FixturePosters.FT;
        if (live) return halfTime ? FixturePosters.HT : LIVE;
        return FixturePosters.PRE;
    }

    /** Pure: a live game's label: LIVE and its minute ("LIVE 67'"), LIVE alone when the clock says no minute. */
    public static String liveLabel(String clock) {
        String c = clock == null ? "" : clock.trim();
        if (c.isEmpty() || c.equalsIgnoreCase("live") || !c.matches(".*[0-9].*")) return "LIVE";
        return "LIVE " + c.toUpperCase(Locale.UK);
    }

    /**
     * Pure: what the poster's middle says, {label, score}: {null, null} before kick-off (VS); HALF TIME or FULL TIME
     * and the score ("2 – 1"); for a game being played LIVE with its minute and the score as it stands. The score is
     * null when it is not known (the label alone, never a made-up score).
     */
    public static String[] middle(String moment, String clock, int home, int away) {
        if (LIVE.equals(moment)) return new String[]{liveLabel(clock), home >= 0 && away >= 0 ? FixturePoster.scoreWords(home, away) : null};
        return FixturePoster.middle(moment, home, away);
    }

    /** Pure: what a poster is made from, the moment aside. */
    public static String base(String gameId, String look, String channel, int w, int h) {
        return (gameId == null ? "" : gameId) + "|" + (look == null ? "" : look) + "|" + (channel == null ? "" : channel) + "|" + w + "x" + h;
    }

    /**
     * Pure: what a finished picture is kept under: its base and what its middle says, so a goal or a new minute is
     * another picture and the same moment asked again is the one kept. Before kick-off the score and clock don't count.
     */
    public static String key(String base, String moment, String clock, int home, int away) {
        String m = moment == null ? FixturePosters.PRE : moment;
        if (LIVE.equals(m)) return base + "|live|" + liveLabel(clock) + "|" + home + "-" + away;
        if (FixturePosters.HT.equals(m) || FixturePosters.FT.equals(m)) return base + "|" + m + "|" + home + "-" + away;
        return base + "|pre";
    }

    /** Pure: the few kept, by key: one asked for is the newest again, and the one used longest ago goes first. */
    public static final class Lru<V> {
        private final LinkedHashMap<String, V> map = new LinkedHashMap<>(8, 0.75f, true);
        private final int most;

        public Lru(int most) {
            this.most = Math.max(1, most);
        }

        /** The one kept under key (now the newest), null for none. */
        public V get(String key) {
            return key == null ? null : map.get(key);
        }

        /** v kept under key; those let go for it: the one it took the place of, and the oldest past the most kept. */
        public List<V> put(String key, V v) {
            List<V> gone = new ArrayList<>();
            V was = map.put(key, v);
            if (was != null && was != v) gone.add(was);
            Iterator<Map.Entry<String, V>> it = map.entrySet().iterator();
            while (map.size() > most && it.hasNext()) {
                Map.Entry<String, V> e = it.next();
                if (e.getKey().equals(key)) continue;
                gone.add(e.getValue());
                it.remove();
            }
            return gone;
        }

        /** Every one let go. */
        public List<V> clear() {
            List<V> gone = new ArrayList<>(map.values());
            map.clear();
            return gone;
        }

        public int size() {
            return map.size();
        }

        /** The keys kept, the one used longest ago first. */
        public List<String> keys() {
            return new ArrayList<>(map.keySet());
        }
    }

    // ---- making ---------------------------------------------------------------------------------------------------------

    /** A fixture's poster made for a size, off the main thread; null when it has none (no photos good enough). */
    public interface Maker {
        FixturePoster make(FixturePosters.Inputs in, int w, int h);
    }

    /** The posters as the device makes them: FixturePosters' model from the world, then the poster at the size. */
    public static Maker device(Context c) {
        Context app = c.getApplicationContext();
        FixturePosters.World[] world = new FixturePosters.World[1];
        return (in, w, h) -> {
            if (world[0] == null) world[0] = FixturePosters.live(app);
            FixturePoster.Model m = null;
            try {
                m = FixturePosters.build(in, world[0]);
                // short of its pictures: no poster (the page keeps its plain look, as the scoreboard its classic card)
                return m != null && FixturePoster.complete(m) ? FixturePoster.prepare(app, m, w, h) : null;
            } finally {
                // the poster keeps copies of what it needs
                if (m != null) m.recycle();
            }
        };
    }

    private final Context app;
    private final Maker maker;
    private final Executor work, main;
    private final Lru<Bitmap> kept;
    /** Main thread: the latest asked for and not yet made; whether one is being made; who to tell. */
    private Want wanted;
    private boolean making;
    private Runnable changed;
    /** Main thread: the fixtures (by base) that had no poster, and when. */
    private final Map<String, Long> missed = new HashMap<>();
    /** Counts up each time everything is let go: a picture made for the time before is not kept. */
    private int age;
    /** The making thread's own: the poster made last and what it was made from. */
    private FixturePoster held;
    private String heldBase = "";

    /** The device's: its own quiet thread, at most keep finished pictures. */
    public FixtureStills(Context c, int keep) {
        this(c, device(c), worker(), mainThread(), keep);
    }

    /** As above with the maker and the threads given (the tests'). */
    public FixtureStills(Context c, Maker maker, Executor work, Executor main, int keep) {
        this.app = c == null ? null : c.getApplicationContext();
        this.maker = maker;
        this.work = work;
        this.main = main;
        this.kept = new Lru<>(keep);
    }

    private static Executor worker() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(() -> {
                // behind the page's own drawing and reading: a poster is a few hundred milliseconds of work
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }, "fixture-stills");
            t.setDaemon(true);
            return t;
        });
    }

    private static Executor mainThread() {
        Handler h = new Handler(Looper.getMainLooper());
        return h::post;
    }

    /** Who is told (main thread) when a picture has been made, or found to have none: the page shown now. */
    public void listener(Runnable r) {
        changed = r;
    }

    /** Main thread: the finished picture kept under key, null for none. Never keep hold of it past the frame drawn. */
    public Bitmap kept(String key) {
        Bitmap b = kept.get(key);
        return b == null || b.isRecycled() ? null : b;
    }

    /** Main thread: whether a fixture (its base) was found to have no poster a little while ago. */
    public boolean none(String base) {
        Long at = missed.get(base);
        return at != null && now() - at < MISS_MS;
    }

    /**
     * Main thread: the picture for where the page rests. Nothing to do when it is kept or has none; else it is made
     * next, in place of any asked for before it that has not been started.
     */
    public void want(Want w) {
        if (w == null || w.in == null || w.w <= 0 || w.h <= 0) {
            wanted = null;
            return;
        }
        if (kept(w.key()) != null || none(w.base())) {
            wanted = null;
            return;
        }
        wanted = w;
        if (!making) next();
    }

    /** Main thread: the page moved off its fixture: one asked for and not started is not made. */
    public void rest() {
        wanted = null;
    }

    private void next() {
        Want w = wanted;
        if (w == null) return;
        making = true;
        int mine = age;
        work.execute(() -> {
            Bitmap b = null;
            try {
                b = still(w);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none then: the page keeps its plain look
            }
            Bitmap made = b;
            main.execute(() -> done(w, made, mine));
        });
    }

    /** The making thread: the fixture's poster (the one held when it is the same game's), at its moment, as a picture. */
    private Bitmap still(Want w) {
        String base = w.base();
        if (held == null || held.recycled() || !base.equals(heldBase)) {
            if (held != null) held.recycle();
            held = null;
            heldBase = "";
            FixturePoster p = maker.make(w.in, w.w, w.h);
            if (p == null) return null;
            held = p;
            heldBase = base;
        }
        if (LIVE.equals(w.moment)) held.setLive(app, liveLabel(w.clock), w.home, w.away);
        else held.setMoment(app, w.moment, w.home, w.away);
        Bitmap b = Bitmap.createBitmap(w.w, w.h, Bitmap.Config.ARGB_8888);
        held.draw(new Canvas(b), STILL_MS);
        return b;
    }

    private void done(Want w, Bitmap b, int mine) {
        making = false;
        if (mine != age) {
            // everything was let go while it was made
            if (b != null) b.recycle();
        } else if (b != null) {
            for (Bitmap old : kept.put(w.key(), b)) if (old != b && !old.isRecycled()) old.recycle();
        } else {
            if (missed.size() >= MISSES) missed.clear();
            missed.put(w.base(), now());
        }
        if (wanted == w) wanted = null;
        if (mine == age && changed != null) changed.run();
        if (wanted != null) next();
    }

    /** Main thread: every picture and the poster held let go (the page left). */
    public void forget() {
        age++;
        wanted = null;
        for (Bitmap b : kept.clear()) if (!b.isRecycled()) b.recycle();
        work.execute(() -> {
            if (held != null) held.recycle();
            held = null;
            heldBase = "";
        });
    }

    /** How many finished pictures are kept (the tests'). */
    public int size() {
        return kept.size();
    }

    /** The time now (the tests set it). */
    static volatile java.util.function.LongSupplier clock = System::currentTimeMillis;

    private static long now() {
        return clock.getAsLong();
    }
}
