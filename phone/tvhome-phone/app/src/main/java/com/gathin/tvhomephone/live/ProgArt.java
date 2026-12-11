package com.gathin.tvhomephone.live;

import android.content.Context;

import com.gathin.broadcast.Catalogues;
import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFinder;
import com.gathin.broadcast.PicQuery;
import com.gathin.broadcast.PicSources;
import com.gathin.broadcast.PicVersions;
import com.gathin.tvhomephone.watch.Tmdb;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A programme's picture for the guide's cards and its panel, found as Homefield TV finds it (PicFinder, shared):
 *
 * <pre>
 *   1 the guide's own        its {@code <icon src>} or {@code <image>} (not a placeholder, not the channel's logo)
 *   2 the UK catalogues      the programme found by its channel and time, its title the same: Sky's episode picture,
 *                            Freeview's, Virgin Media's (pay channels too), then Sky's season or series picture
 *   3 a game                 TheSportsDB's picture of the game itself
 *   4 by its title           TVMaze's episode that day, TMDB's episode still, then the series' picture (TMDB's
 *                            backdrop, TVMaze's poster); ArtQuery and PicQuery say what to look for and match with care
 *   5 the last resort        its game's crests, else its kind's picture (football, news, film, kids...: PicArt), else
 *                            "" (the channel's own: its logo on its colour, drawn by the guide)
 * </pre>
 *
 * What is found comes as one chain of addresses, best first (PicSources.chain): each place takes the first that is
 * large enough for it and is no placeholder (ProgPics). Looked for off the main thread, one programme at a time, the
 * newest asked first and only a screenful waiting, so scrolling the guide never floods anyone; every source kept a
 * little apart and its answers kept (PicFetch: the app's cache folder). What TMDB found for a title, or that it found
 * nothing, is kept in memory and in the app's files (art.tsv), so a title is looked for once.
 *
 * <pre>
 *   String url = ProgArt.of(c, ch, schedule, i);   main thread: the address (a chain), "" for the channel's own, null
 *                                                  while it is looked for
 *   ProgArt.listen(redraw) / unlisten(redraw)      told (main thread) as looks finish, a few together
 * </pre>
 *
 * One picture for every version of a channel: a programme is known by its channel's identity (PicVersions: "Sky Sports
 * Main Event UHD" and "... HD" one channel, its place kept apart) and its time on the channel itself, in memory (SHARED)
 * and in the file, so whichever version is drawn first, every version shows what was found with all of them (PicFinder:
 * ranked by source in the family's order, Settings › Appearance › Programme pictures). A picture the family chose by hand
 * (Change picture: PictureSheet) goes first, for that airing or every time the show is on (PicturePrefs); a choice or a
 * new preference makes every look work its address out again (GEN), a new preference after letting go of what was found.
 */
final class ProgArt {
    private ProgArt() {}

    /** Between two TMDB searches, the most waiting (the rest let go, asked again when drawn), the most kept. */
    static final long SPACING_MS = 350;
    static final int WAITING_MAX = 30, KEEP_MAX = 6000;
    /** TMDB's picture size: enough for the panel across a phone, read smaller for a card. */
    static final String SIZE = "w780";
    /** Sky's and Virgin Media's pictures: a phone's whole panel across. */
    static final int WIDTH = 1280;
    static final long SEASON_KEEP_MS = 14L * 24 * 3600_000L;

    /** One programme's look: the programme as the finder takes it, the one always there, and its key in the kept file. */
    static final class Look {
        final PicFinder.Programme p;
        final String always, id;
        /** The programme's channel, guide and place in it, for its other versions' same programme (withVersions). */
        Channel ch;
        Guide.Schedule s;
        int i = -1;
        /** The programme as it was looked for (with its versions), for its check. */
        volatile PicFinder.Programme asked;
        /** What is drawn (the family's choice first), and what was found for it (shared by every version). */
        volatile String url, auto;
        boolean queued, warm;
        /** Every version's programme at this time: its channel's identity and its start on the channel itself. */
        String share = "";
        /** The choices and the preference it was worked out with (GEN): worked out again after either changed. */
        int gen;

        Look(PicFinder.Programme p, String always, String id) {
            this.p = p;
            this.always = always;
            this.id = id;
        }
    }

    /** Bumped when a choice or the preference changes: every look worked out again as it is next drawn. */
    private static volatile int GEN;
    /** What was found for each programme by identity (Look.share), shared by every version of its channel. */
    private static final Map<String, String> SHARED = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 3000;
        }
    };

    /** A channel's identity for its pictures and the hour a +1 is behind, worked out once by its playlist's name. */
    private static final Map<String, Object[]> IDENTS = new java.util.concurrent.ConcurrentHashMap<>();

    private static Object[] ident(Channel ch) {
        String name = plainName(ch);
        Object[] had = IDENTS.get(name);
        if (had != null) return had;
        String id = PicVersions.identity(name);
        id = id.isEmpty() ? "key:" + ch.key : id + "@" + PicVersions.place(name);
        Object[] d = {id.replace('|', '/').replace('\t', ' '), Catalogues.plusHours(name) * 3600_000L, PicFinder.keptVersion(name)};
        if (IDENTS.size() > 4096) IDENTS.clear();
        IDENTS.put(name, d);
        return d;
    }

    private static final Object LOCK = new Object();
    /** What each TMDB search found ("path id kind", "" for nothing), kept on disk. */
    private static final Map<String, String> FOUND = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > KEEP_MAX;
        }
    };
    /** What each programme's pictures were (this run or the last), by its key (Look.id), kept on disk (pictures.tsv). */
    private static final Map<String, String> KEPT = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > KEEP_MAX;
        }
    };
    /** The look-ups at once, and the warm-up's most waiting. */
    static final int THREADS = 3, WARM_MAX = 300;
    /** The guide scrolled this recently: moving fast (the warm-up and the checks wait). */
    static final long MOVING_MS = 500;
    private static final ArrayDeque<Look> QUEUE = new ArrayDeque<>(), WARM = new ArrayDeque<>();
    private static final ArrayDeque<Runnable> CHECKS = new ArrayDeque<>();
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(THREADS, r -> {
        Thread t = new Thread(r, "prog-art");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static int running;
    private static volatile boolean loaded;
    private static int unsaved, keptUnsaved;
    private static volatile boolean told;
    private static long lastSearch;
    private static volatile long movedAt;
    /** A screenful's look-ups timed for the phone's timing log: from the first asked to the last found. */
    private static long batchAt;
    private static int batchAsked, batchKept;
    /** The application's context (never an activity's). */
    @android.annotation.SuppressLint("StaticFieldLeak")
    private static volatile Context app;
    private static volatile PicFinder finder;
    private static final Runnable TELL = () -> {
        told = false;
        for (Runnable r : LISTENERS) r.run();
    };

    static void listen(Runnable r) {
        if (!LISTENERS.contains(r)) LISTENERS.add(r);
    }

    static void unlisten(Runnable r) {
        LISTENERS.remove(r);
    }

    /**
     * Programme i's picture: its address (a chain), "" for the channel's own, or null while it is looked for. Main
     * thread; works a programme out the first time it is asked about, then only reads.
     */
    static String of(Context c, Channel ch, Guide.Schedule s, int i) {
        if (s == null || i < 0 || i >= s.start.length) return "";
        Object[] art = s.art;
        if (art == null || art.length != s.start.length) s.art = art = new Object[s.start.length];
        Object a = art[i];
        if (a == null || a instanceof Look && ((Look) a).gen != GEN) art[i] = a = resolve(c, ch, s, i);
        if (a instanceof String) return (String) a;
        Look k = (Look) a;
        // The look is kept (not its address): a picture shown before it was checked may yet be replaced (check()).
        String u = k.url;
        if (u != null) return u;
        ask(k);
        return null;
    }

    /**
     * Pure: a programme's key in the kept file: its channel's key, its start and its title (the same across starts), and
     * the way it was looked for.
     */
    static String keyOf(Channel ch, Guide.Schedule s, int i) {
        // PicFinder.keptVersion: "v3" by the channel's identity, every version the same, ranked by source (what was kept
        // per version let go); "v4" on Sky's family, Sky's pictures first and found by slot (what was kept before for
        // those channels looked for again once).
        Object[] d = ident(ch);
        return d[0] + "|" + (s.start[i] - (Long) d[1]) + "|" + Integer.toHexString(s.title[i].hashCode()) + "|" + d[2];
    }

    /** Pure but for the identities: every version's programme at this time (its identity and start on the channel itself). */
    static String shareOf(Channel ch, Guide.Schedule s, int i) {
        Object[] d = ident(ch);
        return d[0] + "|" + (s.start[i] - (Long) d[1]);
    }

    /** A look's address: what was found, with the picture the family chose for it first (once the choices are read). */
    private static String withChoice(Look k, String auto) {
        if (auto == null || !PicturePrefs.loaded() || k.ch == null || k.s == null || k.i < 0) return auto;
        PicChoice.Choices made = PicturePrefs.choices(app);
        if (made.isEmpty()) return auto;
        return PicChoice.apply(made.of(plainName(k.ch), k.s.start[k.i], k.s.title[k.i]), auto);
    }

    /** In the JVM tests: nothing read ahead (the screens' tests draw the guide with no catalogues to ask). */
    static final boolean UNDER_TEST = "robolectric".equals(android.os.Build.FINGERPRINT);

    /** The guide scrolled: the warm-up and the checks wait while it moves fast. */
    static void moved() {
        movedAt = System.currentTimeMillis();
    }

    /**
     * Whether the work that can wait (the warm-up, the catalogues' checks) waits now: a stream starting or playing
     * (PlayLock: it goes on once nothing plays), or the guide moving fast.
     */
    static boolean paused() {
        return PlayLock.busy() || ApiGate.starting() || System.currentTimeMillis() - movedAt < MOVING_MS;
    }

    /** The look-ups at once now: one while a stream plays (what is drawn still found, one at a time), else THREADS. */
    static int threads(boolean playing) {
        return playing ? 1 : THREADS;
    }

    /** Nothing plays any more: the work that waited goes on. */
    private static final Runnable RESUME = () -> {
        synchronized (LOCK) {
            kick();
        }
    };

    /**
     * Ahead of being drawn: the pictures of these channels' programmes from from to to, at low priority (after what is
     * drawn, paused while a stream starts or the guide moves fast), each once. Main thread.
     */
    static void warm(Context c, List<Channel> channels, long from, long to) {
        if (UNDER_TEST) return;
        if (app == null) app = c.getApplicationContext();
        Library lib = Library.get(c);
        synchronized (LOCK) {
            for (Channel ch : channels) {
                Guide.Schedule s = ch == null ? null : lib.schedule(ch.key);
                if (s == null || s.start.length == 0) continue;
                Object[] art = s.art;
                if (art == null || art.length != s.start.length) s.art = art = new Object[s.start.length];
                for (int i = 0; i < s.start.length; i++) {
                    if (s.stop[i] <= from || s.start[i] >= to || art[i] != null) continue;
                    Object a = resolve(c, ch, s, i, false);
                    art[i] = a;
                    if (!(a instanceof Look)) continue;
                    Look k = (Look) a;
                    k.queued = k.warm = true;
                    WARM.addLast(k);
                    while (WARM.size() > WARM_MAX) WARM.removeFirst().queued = false;
                }
            }
            kick();
        }
    }

    /** The catalogues' pages for these channels from from to to read ahead (PicFinder.prefetch), at low priority. */
    static void prefetch(Context c, List<Channel> channels, long from, long to) {
        if (UNDER_TEST) return;
        if (app == null) app = c.getApplicationContext();
        List<String> names = new ArrayList<>();
        for (Channel ch : channels) if (ch != null) names.add(ch.name);
        synchronized (LOCK) {
            CHECKS.addFirst(() -> finder(app).prefetch(names, from, to));
            kick();
        }
    }

    /**
     * Programme i's picture that is always there whatever the size it is drawn at (pure but for the clubs' table): its
     * game's (two clubs the apps know: their crests on their colours), else its kind's, else "" (the channel's own).
     */
    static String fallback(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        String title = s.title[i], desc = s.desc == null ? "" : s.desc[i];
        String kind = PicSources.kindOf(ch.name, ch.group, title, desc, s.category(i));
        String game = PicSources.fixtureOf(title, PicSources.sporting(kind) || TileKind.sportsChannel(ch.name, ch.group));
        if (game != null) return game;
        return kind != null ? PicSources.genre(kind) : "";
    }

    private static Object resolve(Context c, Channel ch, Guide.Schedule s, int i) {
        return resolve(c, ch, s, i, true);
    }

    /** Programme i's look; found before (kept, this run or the last) its address at once; asked for when ask. */
    private static Object resolve(Context c, Channel ch, Guide.Schedule s, int i, boolean ask) {
        if (ch == null) return s.pic(i);
        if (app == null) app = c.getApplicationContext();
        PicFinder.Programme p = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc == null ? "" : s.desc[i], s.category(i),
                s.start[i], s.stop[i], s.pic(i), ch.logo);
        Look k = new Look(p, fallback(ch, s, i), keyOf(ch, s, i));
        k.ch = ch;
        k.s = s;
        k.i = i;
        k.share = shareOf(ch, s, i);
        k.gen = GEN;
        if (loaded) {
            String last;
            synchronized (LOCK) {
                // Another version's found already (this run), else the pictures found last time: shown at once, nothing asked.
                last = SHARED.get(k.share);
                if (last == null) last = KEPT.get(k.id);
            }
            if (last != null) {
                k.auto = last;
                k.url = withChoice(k, last);
                return k;
            }
        }
        if (ask) ask(k);
        return k;
    }

    /** The playlist's channels by identity (PicVersions), made again when the playlists give other channels. */
    private static volatile PicVersions.Index<Channel> versions;

    private static PicVersions.Index<Channel> versionIndex(List<Channel> every) {
        PicVersions.Index<Channel> ix = versions;
        if (ix != null && ix.madeFrom(every)) return ix;
        synchronized (ProgArt.class) {
            ix = versions;
            if (ix != null && ix.madeFrom(every)) return ix;
            ix = new PicVersions.Index<>(every, ch -> ch.key, ProgArt::plainName);
            versions = ix;
            return ix;
        }
    }

    /** A channel's name as the playlist gives it (not the family's own name for it): its versions are told by it. */
    static String plainName(Channel ch) {
        return ch.playlistName == null || ch.playlistName.isEmpty() ? (ch.name == null ? "" : ch.name) : ch.playlistName;
    }

    /**
     * A look's programme with the same programme on its channel's other versions in the playlists ("Sky Sports Main
     * Event", "UK: Sky Sports Main Event FHD", its UHD, ᴿᴬᵂ, backup, VIP and +1 copies: PicVersions), from their own
     * guides, so every version finds the same picture. A worker's thread; how a channel plays is not touched.
     */
    static PicFinder.Programme withVersions(Context c, Look k) {
        Channel ch = k.ch;
        Guide.Schedule s = k.s;
        int i = k.i;
        if (c == null || ch == null || s == null || i < 0 || i >= s.start.length) return k.p;
        Library lib = Library.get(c);
        List<Channel> others = versionIndex(lib.every()).others(ch.key);
        if (others.isEmpty()) return k.p;
        List<PicFinder.Programme> found = new ArrayList<>(others.size());
        for (Channel o : others) {
            Guide.Schedule so = lib.schedule(o.key);
            if (so == null || so.start.length == 0) continue;
            long d = PicVersions.offset(plainName(ch), plainName(o));
            int j = PicVersions.sameProgramme(plainName(ch), plainName(o), so.start, so.stop, so.title, s.start[i] + d, s.stop[i] + d,
                    s.title[i]);
            if (j < 0) continue;
            found.add(new PicFinder.Programme(o.name, o.group, so.title[j], so.desc == null ? "" : so.desc[j], so.category(j), so.start[j],
                    so.stop[j], so.pic(j), o.logo));
        }
        return found.isEmpty() ? k.p : k.p.withVersions(found);
    }

    // ---- the family's own choices (Change picture, Settings › Appearance › Programme pictures) ---------------------

    /** Change picture's look-ups: one at a time, of their own (a stream playing never holds them up). */
    private static final ExecutorService CHOOSING = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pic-choice");
        t.setDaemon(true);
        return t;
    });

    /** What Change picture offers: every picture found, each with its source, and the one drawn now (its first). */
    interface Offered {
        void offered(List<PicFinder.Candidate> all, String shown);
    }

    /**
     * Every picture found for programme i on every version of its channel, by source, in the family's order (PicFinder
     * .candidates, each checked), then the drawn ones always there (its game's crests, its kind's): off the main thread,
     * then on it with the one drawn now.
     */
    static void candidates(Context c, Channel ch, Guide.Schedule s, int i, Offered then) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        if (app == null) app = c.getApplicationContext();
        Context a = app;
        Object had = s.art != null && s.art.length == s.start.length ? s.art[i] : null;
        String now0 = had instanceof Look ? ((Look) had).url : had instanceof String ? (String) had : null;
        Runnable job = () -> {
            if (!loaded) read(a);
            Look k = new Look(new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc == null ? "" : s.desc[i], s.category(i),
                    s.start[i], s.stop[i], s.pic(i), ch.logo), fallback(ch, s, i), keyOf(ch, s, i));
            k.ch = ch;
            k.s = s;
            k.i = i;
            List<PicFinder.Candidate> all;
            try {
                all = new ArrayList<>(finder(a).candidates(withVersions(a, k)));
            } catch (RuntimeException e) {
                all = new ArrayList<>();
            }
            String always = k.always;
            if (!always.isEmpty()) {
                boolean in = false;
                for (PicFinder.Candidate x : all) in |= x.url.equals(always);
                if (!in) all.add(new PicFinder.Candidate(always, PicSources.genreOf(always) != null ? PicChoice.GENERIC : PicChoice.MATCH));
            }
            String now = now0;
            if (now == null) {
                String auto;
                synchronized (LOCK) {
                    auto = SHARED.get(shareOf(ch, s, i));
                    if (auto == null) auto = KEPT.get(k.id);
                }
                now = withChoice(k, auto == null ? always : auto);
            }
            List<String> parts = PicSources.parts(now);
            String first = parts.isEmpty() ? "" : parts.get(0);
            List<PicFinder.Candidate> got = all;
            ProgPics.main().post(() -> then.offered(got, first));
        };
        if (UNDER_TEST) job.run();
        else CHOOSING.execute(job);
    }

    /** What Change picture's Search by keywords starts with for programme i: its title tidied (PicFinder.keywordsOf). */
    static String keywordsOf(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        return PicFinder.keywordsOf(new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc == null ? "" : s.desc[i], s.category(i),
                s.start[i], s.stop[i], s.pic(i), ch.logo));
    }

    /** What Search by keywords found. */
    interface Searched {
        void searched(List<PicFinder.Candidate> found);
    }

    /**
     * The pictures found by the family's own words for programme i (PicFinder.searchKeywords: TheSportsDB, TMDB and
     * TVMaze, each answer scored and checked): off the main thread, then on it.
     */
    static void searchKeywords(Context c, Channel ch, Guide.Schedule s, int i, String words, Searched then) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        if (app == null) app = c.getApplicationContext();
        Context a = app;
        PicFinder.Programme p = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc == null ? "" : s.desc[i], s.category(i),
                s.start[i], s.stop[i], s.pic(i), ch.logo);
        Runnable job = () -> {
            List<PicFinder.Candidate> found;
            try {
                found = new ArrayList<>(finder(a).searchKeywords(p, words));
            } catch (RuntimeException e) {
                found = new ArrayList<>();
            }
            List<PicFinder.Candidate> got = found;
            ProgPics.main().post(() -> then.searched(got));
        };
        if (UNDER_TEST) job.run();
        else CHOOSING.execute(job);
    }

    /** The picture the family chose for programme i (this airing, or every time the show is on), on every version. */
    static void choose(Context c, Channel ch, Guide.Schedule s, int i, String url, String source, int scope) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        PicturePrefs.choices(c).choose(plainName(ch), s.start[i], s.title[i], url, source, scope, System.currentTimeMillis());
        PicturePrefs.save(c);
        choicesChanged();
    }

    /** Reset to automatic: programme i's own choice and its show's taken away; true when there was one. */
    static boolean reset(Context c, Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return false;
        boolean had = PicturePrefs.choices(c).reset(plainName(ch), s.start[i], s.title[i]);
        if (had) {
            PicturePrefs.save(c);
            choicesChanged();
        }
        return had;
    }

    /** Whether programme i has a picture chosen by hand (for its airing or its show). */
    static boolean chosen(Context c, Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return false;
        return PicturePrefs.choices(c).of(plainName(ch), s.start[i], s.title[i]) != null;
    }

    /** A choice made or taken away: every look worked out again as it is drawn (from what was found), the screens told. */
    static void choicesChanged() {
        GEN++;
        if (!told) {
            told = true;
            ProgPics.main().post(TELL);
        }
    }

    /**
     * Settings › Programme pictures changed: the finder ranks by the new order, and what was found before (in memory, in
     * the file, the finder's own) is let go so it takes effect at once; the screens told.
     */
    static void prefsChanged(Context c, PicChoice.Prefs p) {
        Context a = c.getApplicationContext();
        if (app == null) app = a;
        PicturePrefs.setPrefs(a, p);
        finder(a).prefer(p);
        synchronized (LOCK) {
            GEN++;
            SHARED.clear();
            KEPT.clear();
            keptUnsaved = 1;
        }
        if (UNDER_TEST) writeKept(a);
        else CHOOSING.execute(() -> writeKept(a));
        if (!told) {
            told = true;
            ProgPics.main().post(TELL);
        }
    }

    /** The shared finder, its pages in the app's cache, TMDB through this app's own key (made the first time). */
    static PicFinder finder(Context c) {
        PicFinder f = finder;
        if (f != null) return f;
        synchronized (LOCK) {
            if (finder == null) {
                File dir = c == null ? null : new File(c.getCacheDir(), "guide-pictures");
                finder = new PicFinder(dir, ProgArt::tmdb, WIDTH, WIDTH);
                // TMDB by keywords too (the keyword search, after the title's), a little apart as the title's.
                finder.keywords(ProgArt::tmdbWords);
                // Ranked in the family's order (Settings › Appearance › Programme pictures).
                finder.prefer(PicturePrefs.prefs(c));
            }
            return finder;
        }
    }

    private static void ask(Look k) {
        synchronized (LOCK) {
            if (k.url != null) return;
            if (k.queued && k.warm) WARM.remove(k);
            else if (k.queued) return;
            k.queued = true;
            k.warm = false;
            QUEUE.addFirst(k);
            while (QUEUE.size() > WAITING_MAX) QUEUE.removeLast().queued = false;
            if (batchAsked == 0) {
                batchAt = System.currentTimeMillis();
                batchKept = 0;
            }
            batchAsked++;
            kick();
        }
    }

    /** More workers started while there is work for them (THREADS at most). LOCK held. */
    private static void kick() {
        int want = Math.min(threads(PlayLock.busy()), QUEUE.size() + WARM.size() + CHECKS.size());
        while (running < want) {
            running++;
            WORKER.execute(ProgArt::work);
        }
        LOCK.notifyAll();
    }

    /** What a worker does next: what is drawn first (the newest), then (unless paused) the warm-up, then the checks. */
    private static Object next() {
        Look k = QUEUE.pollFirst();
        if (k != null) return k;
        if (paused()) return null;
        k = WARM.pollFirst();
        if (k != null) return k;
        return CHECKS.pollFirst();
    }

    /** The looks waiting, newest first; the warm-up and the checks after them. */
    private static void work() {
        Context c = app;
        if (!loaded) read(c);
        PicFinder f = finder(c);
        while (true) {
            Object job;
            synchronized (LOCK) {
                job = next();
                while (job == null && (!WARM.isEmpty() || !CHECKS.isEmpty())) {
                    // A stream playing: this worker stops, and the work goes on once nothing plays (not a wake-up every
                    // moment for as long as the stream plays).
                    if (PlayLock.busy()) {
                        PlayLock.whenQuiet(RESUME);
                        break;
                    }
                    // Only what waits for the pause: a moment, then again.
                    try {
                        LOCK.wait(150);
                    } catch (InterruptedException e) {
                        break;
                    }
                    job = next();
                }
                if (job == null) {
                    running--;
                    if (running == 0 && batchAsked > 0) batchDone(c, f);
                    break;
                }
            }
            if (job instanceof Runnable) {
                try {
                    ((Runnable) job).run();
                } catch (RuntimeException ignored) {
                    // asked again when wanted
                }
                continue;
            }
            Look k = (Look) job;
            String last;
            synchronized (LOCK) {
                last = SHARED.get(k.share);
                if (last == null) last = KEPT.get(k.id);
                if (last != null && !k.warm) batchKept++;
            }
            if (last != null) {
                done(k, last);
                continue;
            }
            PicFinder.Found found;
            try {
                // With the same programme on the channel's other versions (HD, FHD, UHD, backup, VIP, +1...): one picture for all.
                PicFinder.Programme p = withVersions(c, k);
                k.asked = p;
                found = f.quick(p);
            } catch (RuntimeException e) {
                found = null;
            }
            String use = PicSources.chain(found == null ? k.p.epg : found.chain, k.always);
            if (found != null && !found.later && k.gen == GEN) {
                synchronized (LOCK) {
                    SHARED.put(k.share, use);
                }
            }
            done(k, use);
            if (found != null && !found.later) keep(c, k.id, use);
            if (found != null && !found.unvetted.isEmpty()) check(k, found);
            if (unsaved >= 20) write(c);
        }
        if (unsaved > 0) write(c);
        if (keptUnsaved > 0) writeKept(c);
    }

    /** A picture shown before it was checked, checked in the background; a placeholder replaced (the screens told). */
    private static void check(Look k, PicFinder.Found found) {
        Runnable job = () -> {
            PicFinder.Found again;
            try {
                PicFinder.Programme p = k.asked;
                again = finder(app).vet(found, p != null ? p : k.p);
            } catch (RuntimeException e) {
                again = null;
            }
            if (again == null) return;
            String use = PicSources.chain(again.chain, k.always);
            keep(app, k.id, use);
            synchronized (LOCK) {
                if (k.gen == GEN) SHARED.put(k.share, use);
            }
            done(k, use);
        };
        synchronized (LOCK) {
            CHECKS.addLast(job);
            while (CHECKS.size() > 200) CHECKS.removeFirst();
            kick();
        }
    }

    /** A screenful's look-ups all done: its line in the phone's timing log (how many, how long, where they came from). */
    private static void batchDone(Context c, PicFinder f) {
        long took = System.currentTimeMillis() - batchAt;
        String line = String.format(java.util.Locale.ROOT, "pictures screen=%d at-once=%d found=%.2fs %s", batchAsked, batchKept,
                took / 1000.0, f.stats.take());
        batchAsked = 0;
        PerfLog.note(c, line);
    }

    /** A programme's pictures kept (written out every so often, by the workers). */
    private static void keep(Context c, String id, String url) {
        synchronized (LOCK) {
            KEPT.put(id, url);
            keptUnsaved++;
        }
        if (keptUnsaved >= 20) writeKept(c);
    }

    /**
     * TMDB for the finder (its worker's thread): {the episode's still, the series' picture} for a programme ("" for none),
     * null when TMDB can't be asked now. ArtQuery says what to look for; a search a little apart; what it found kept.
     */
    static String[] tmdb(PicFinder.Programme p, int season, int episode) {
        Context c = app;
        ArtQuery q = ArtQuery.of(p.channel, p.group, p.title, p.desc);
        if (q == null) return new String[]{"", ""};
        String key = q.key(), had;
        synchronized (LOCK) {
            had = FOUND.get(key);
        }
        if (had == null) {
            // No TMDB key (no TV paired yet): nothing, not kept.
            if (c == null || !Tmdb.ready(c)) return new String[]{"", ""};
            long wait = lastSearch + SPACING_MS - System.currentTimeMillis();
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            lastSearch = System.currentTimeMillis();
            String[] hit;
            try {
                hit = q.pickWithId(Tmdb.once(c, q.path()));
            } catch (IOException | RuntimeException e) {
                // Away from the network or TMDB busy: looked for again later.
                return null;
            }
            had = hit == null ? "" : hit[0] + " " + hit[1] + " " + hit[2];
            synchronized (LOCK) {
                FOUND.put(key, had);
                unsaved++;
            }
        }
        String[] f = had.isEmpty() ? new String[0] : had.split(" ");
        String series = f.length > 0 ? url(f[0]) : "", still = "";
        if (f.length > 2 && "tv".equals(f[2]) && season > 0 && episode > 0 && c != null) {
            try {
                JSONObject s = Tmdb.getKept(c, "tv/" + f[1] + "/season/" + season, SEASON_KEEP_MS);
                still = url(PicQuery.still(s, episode));
            } catch (IOException | RuntimeException e) {
                still = "";
            }
        }
        return new String[]{still, series};
    }

    /**
     * TMDB's search for words for the finder's keyword search (its worker's thread): kept on disk a fortnight (Tmdb.getKept),
     * a search a little apart; an empty answer without a key, null when TMDB can't be asked now.
     */
    static JSONObject tmdbWords(String words) {
        Context c = app;
        if (c == null || words == null || words.trim().isEmpty() || !Tmdb.ready(c)) return new JSONObject();
        long wait = lastSearch + SPACING_MS - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        lastSearch = System.currentTimeMillis();
        try {
            String q = java.net.URLEncoder.encode(words.trim(), "UTF-8");
            return Tmdb.getKept(c, "search/multi?query=" + q + "&include_adult=false&language=en-GB", SEASON_KEEP_MS);
        } catch (IOException | RuntimeException e) {
            // Away from the network or TMDB busy: looked for again later.
            return null;
        }
    }

    private static String url(String path) {
        String u = path == null || path.isEmpty() ? null : Tmdb.image(path, SIZE);
        return u == null ? "" : u;
    }

    private static void done(Look k, String url) {
        String shown = withChoice(k, url);
        synchronized (LOCK) {
            k.auto = url;
            k.url = shown;
            k.queued = false;
        }
        if (!told) {
            told = true;
            ProgPics.main().postDelayed(TELL, 150);
        }
    }

    // ---- kept in the app's files --------------------------------------------------------------------------------

    private static File file(Context c) {
        File dir = new File(c.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, "art.tsv");
    }

    private static void read(Context c) {
        Map<String, String> got = new LinkedHashMap<>(), pics = new LinkedHashMap<>();
        if (c != null) {
            readInto(file(c), got, 0);
            // The pictures found last time, for programmes not long past.
            readInto(picturesFile(c), pics, System.currentTimeMillis() - 36 * 3600_000L);
        }
        // The pictures chosen by hand read with them: whenever what was found is shown, so are the choices.
        PicturePrefs.choices(c);
        synchronized (LOCK) {
            if (loaded) return;
            for (Map.Entry<String, String> e : got.entrySet()) if (!FOUND.containsKey(e.getKey())) FOUND.put(e.getKey(), e.getValue());
            for (Map.Entry<String, String> e : pics.entrySet()) if (!KEPT.containsKey(e.getKey())) KEPT.put(e.getKey(), e.getValue());
            loaded = true;
        }
    }

    /** A kept file's lines (key, tab, the rest) into out; with since, only programmes starting since then (their key's time). */
    private static void readInto(File f, Map<String, String> out, long since) {
        if (!f.isFile()) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 16 * 1024)) {
            for (String line; (line = r.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                String key = line.substring(0, tab);
                if (since > 0 && startOf(key) < since) continue;
                out.put(key, line.substring(tab + 1));
            }
        } catch (IOException ignored) {
            // looked for again
        }
    }

    /** Pure: a kept picture's programme start (its key's second part), 0 when it can't be read. */
    static long startOf(String key) {
        int a = key.indexOf('|'), b = a < 0 ? -1 : key.indexOf('|', a + 1);
        if (a < 0 || b < 0) return 0;
        try {
            return Long.parseLong(key.substring(a + 1, b));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static File picturesFile(Context c) {
        File dir = new File(c.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, "pictures.tsv");
    }

    /** The pictures found, written to the app's files (the next start shows them at once). */
    private static void writeKept(Context c) {
        if (c == null) return;
        List<String> lines;
        synchronized (LOCK) {
            lines = new ArrayList<>(KEPT.size());
            for (Map.Entry<String, String> e : KEPT.entrySet()) lines.add(e.getKey() + "\t" + e.getValue());
            keptUnsaved = 0;
        }
        File f = picturesFile(c), tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 16 * 1024)) {
            for (String l : lines) {
                w.write(l.replace('\n', ' '));
                w.write('\n');
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** Tests: as a new start of the app has it: what was found written to its file, and let go from memory. */
    static void newSessionForTests(Context c) {
        if (loaded) writeKept(c);
        synchronized (LOCK) {
            KEPT.clear();
            SHARED.clear();
            QUEUE.clear();
            WARM.clear();
            CHECKS.clear();
            loaded = false;
            batchAsked = 0;
        }
        finder = null;
    }

    private static void write(Context c) {
        if (c == null) return;
        List<String> lines;
        synchronized (LOCK) {
            lines = new ArrayList<>(FOUND.size());
            for (Map.Entry<String, String> e : FOUND.entrySet()) lines.add(e.getKey() + "\t" + e.getValue());
            unsaved = 0;
        }
        File f = file(c), tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 16 * 1024)) {
            for (String l : lines) {
                w.write(l.replace('\n', ' '));
                w.write('\n');
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }
}
