package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.PicFinder;
import com.gathin.broadcast.PicSources;
import com.gathin.broadcast.PicVersions;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.SkyGuide;
import com.gathin.homefieldtv.engine.StreamGate;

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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Programme pictures for the TV guide and the live screens, remembered while the app runs, by channel and programme
 * start, in the order shared with the phone app (PicFinder, through SkyGuide.finder): the guide's own picture of the
 * programme (its {@code <icon>} or {@code <image>}, kept by Guide), then the programme found by its channel and time in
 * the UK guide catalogues (Sky's episode picture, Freeview's, Virgin Media's, Sky's season or series picture), a game's
 * own picture (TheSportsDB), then by its title (TVMaze, and TMDB through WiderPictures: the episode's still, then the
 * series' picture), all off the main thread and kept; then always one that is there whatever the size asked, as a last
 * resort: the game's crests on their colours, else its kind's picture (football, news, film, kids... drawn in code:
 * PicArt), else the channel's own (ON_COLOUR: its logo on its own colour; with no logo its name's colour). What is found comes as one chain of addresses, best first (PicSources.chain): Pics takes the first
 * that is large enough for where it is drawn (never enlarged past 1.5 times), so a programme is never blank: in the
 * guide's cells, the info card, the reminder's panel and every screen that asks here. A screen asks only for what the
 * remote has rested on (peek while it moves), so holding Down through the channels asks for nothing; until a picture
 * comes the screens draw the channel's logo on its tile. Main thread only.
 *
 * <p>Quick: the look-ups run on THREADS threads of their own (PicQueue: what a screen asked for first, the newest first),
 * never on the playlists' (a long guide read never holds a picture up). A catalogue's picture is shown as soon as it is
 * found and checked afterwards (PicFinder.quick, then vet), replaced only if it was a placeholder card (the screens told:
 * listen). What each programme's pictures were is kept in the app's files (KEEP_MAX of them), so the guide opened again
 * shows last time's pictures at once. Ahead of being asked (warm, prefetch): the catalogues' pages and the pictures of
 * the channels in view over the next hours, the favourites and the recent channels, at low priority and paused while a
 * stream starts or the remote is moving fast (remoteMoved). Each guide screen's pictures are timed for the memory log
 * (screen: durations and counts only).
 */
final class ProgrammePictures {
    private ProgrammePictures() {}

    /** How long the remote rests before pictures are asked for. */
    static final long REST_MS = 300;
    /** The look-ups at once; the pictures' addresses kept in the app's files; the remote moving this recently: fast. */
    static final int THREADS = 3, KEEP_MAX = 6000;
    static final long MOVING_MS = 500;

    private static final Map<Key, String> known = new LinkedHashMap<Key, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, String> e) {
            return size() > 600;
        }
    };
    private static final Map<Key, List<Runnable>> waiting = new HashMap<>();
    /** A programme's pictures given while a source couldn't be asked (TMDB spaced out): asked again after RETRY_MS. */
    private static final Map<Key, Long> retry = new HashMap<>();
    static final long RETRY_MS = 90_000L;
    /** The warm-up's programmes waiting (main thread): each once. */
    private static final Set<Key> warming = new HashSet<>();

    /** What each programme's pictures were, as found before (this run or the last), by keptKey; read from disk once. */
    private static final Map<String, String> kept = java.util.Collections.synchronizedMap(new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > KEEP_MAX;
        }
    });
    private static volatile boolean keptRead;
    private static int unsaved;

    private static final PicQueue queue = new PicQueue();
    private static boolean started;
    private static volatile long movedAt;
    private static final List<Runnable> replacedListeners = new CopyOnWriteArrayList<>();

    /** A programme by its channel's key and its start: looked up through one kept probe (a frame's cells make nothing). */
    private static final class Key {
        String ch;
        long start;
        int hash;

        Key set(String c, long s) {
            ch = c;
            start = s;
            hash = c.hashCode() * 31 + Long.hashCode(s);
            return this;
        }

        @Override public int hashCode() {
            return hash;
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            return hash == k.hash && start == k.start && ch.equals(k.ch);
        }
    }

    private static final Key PROBE = new Key();

    /** The probe set to a programme (main thread), for looking up. */
    private static Key probe(Channel ch, long start) {
        return PROBE.set(ch.key, start);
    }

    /** A key of its own, to keep. */
    private static Key key(Channel ch, long start) {
        return new Key().set(ch.key, start);
    }

    /**
     * Pure: a programme's key in the kept file: its channel's key, its start and its title (the same across starts), and
     * the way it was looked for ("v2": with its channel's other versions, so pictures kept before that are found again).
     */
    static String keptKey(Channel ch, Guide.Schedule s, int i) {
        return ch.key + "|" + s.start[i] + "|" + Integer.toHexString(s.title[i].hashCode()) + "|v2";
    }

    /** Previews: programme i's picture given straight in (a drawn picture's file: address), as if Sky had answered. */
    static void preview(Channel ch, Guide.Schedule s, int i, String url) {
        if (ch != null && s != null && i >= 0 && i < s.start.length) {
            known.put(key(ch, s.start[i]), url == null || url.isEmpty() ? "" : PicSources.chain(url, fallback(ch, s, i)));
        }
    }

    /** What is known of programme i's picture without asking: its address, "" when Sky has none, null when not known. */
    static String peek(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        String had = known.get(probe(ch, s.start[i]));
        if (had != null || !keptRead) return had;
        // Found before (the last time the app ran): shown at once.
        String last = kept.get(keptKey(ch, s, i));
        if (last != null) known.put(key(ch, s.start[i]), last);
        return last;
    }

    /**
     * Programme i's picture: its address, "" when Sky has none, or null while it is asked for (whenKnown then runs on
     * the main thread when the answer comes).
     */
    static String get(Context c, Channel ch, Guide.Schedule s, int i, Runnable whenKnown) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        Key k = probe(ch, s.start[i]);
        String had = known.get(k);
        if (had != null) {
            Long due = retry.isEmpty() ? null : retry.get(k);
            if (due == null || System.currentTimeMillis() < due) return had;
            // The wider search was spaced out last time: asked again (the picture there meanwhile stays drawn).
            retry.remove(k);
            known.remove(k);
        } else if (keptRead) {
            String last = kept.get(keptKey(ch, s, i));
            if (last != null) {
                known.put(key(ch, s.start[i]), last);
                return last;
            }
        }
        List<Runnable> w = waiting.get(k);
        if (w != null) {
            if (whenKnown != null && !w.contains(whenKnown)) w.add(whenKnown);
            return null;
        }
        k = key(ch, s.start[i]);
        w = new ArrayList<>(2);
        if (whenKnown != null) w.add(whenKnown);
        waiting.put(k, w);
        warming.remove(k);
        Context app = c.getApplicationContext();
        Runnable job = lookUp(app, k, ch, s, i);
        if (com.gathin.homefieldtv.engine.Exec.inline) {
            // Previews and tests: on the caller's thread, as before.
            job.run();
            return null;
        }
        synchronized (queue) {
            queue.ask(job);
            start();
            queue.notifyAll();
        }
        return null;
    }

    /** The look-up of programme i (its own thread): what was kept, else the finder's quick answer, then its check later. */
    private static Runnable lookUp(Context app, Key k, Channel ch, Guide.Schedule s, int i) {
        PicFinder.Programme own = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc[i], s.category(i), s.start[i], s.stop[i],
                s.pic(i), com.gathin.homefieldtv.engine.LogoPack.url(ch));
        String always = fallback(ch, s, i), id = keptKey(ch, s, i);
        return () -> {
            readKept(app);
            String last = kept.get(id);
            PicFinder.Found f = null;
            PicFinder.Programme p = own;
            String use;
            if (last != null) {
                use = last;
            } else {
                try {
                    // With the same programme on the channel's other versions (HD, FHD, UHD, backup, VIP, +1...): one picture for all.
                    p = withVersions(app, ch, s, i, own);
                    f = SkyGuide.finder(app).quick(p);
                } catch (RuntimeException e) {
                    f = null;
                }
                // What was found, best first, then the one always there (a place takes the first large enough for it).
                use = PicSources.chain(f == null ? "" : f.chain, always);
            }
            PicFinder.Found got = f;
            PicFinder.Programme asked = p;
            boolean fresh = last == null;
            com.gathin.homefieldtv.engine.Exec.main(() -> {
                boolean later = fresh && (got == null || got.later);
                if (later) retry.put(k, System.currentTimeMillis() + RETRY_MS);
                done(k, use);
                if (fresh && !later) keep(app, id, use);
            });
            if (got != null && !got.unvetted.isEmpty()) check(app, k, id, asked, got, always);
        };
    }

    /** The playlist's channels by identity (PicVersions), made again when the playlists give other channels. */
    private static volatile PicVersions.Index<Channel> versions;

    private static PicVersions.Index<Channel> versionIndex(List<Channel> every) {
        PicVersions.Index<Channel> ix = versions;
        if (ix != null && ix.madeFrom(every)) return ix;
        synchronized (ProgrammePictures.class) {
            ix = versions;
            if (ix != null && ix.madeFrom(every)) return ix;
            ix = new PicVersions.Index<>(every, c -> c.key, c -> c.name);
            versions = ix;
            return ix;
        }
    }

    /**
     * Programme i with the same programme on its channel's other versions in the playlists ("Sky Sports Main Event",
     * "UK: Sky Sports Main Event FHD", its UHD, ᴿᴬᵂ, backup, VIP and +1 copies: PicVersions), from their own guides: so
     * every version looks with the others' guide pictures, titles and times, and finds the same picture. A look-up's
     * thread; how a channel plays is not touched.
     */
    static PicFinder.Programme withVersions(Context app, Channel ch, Guide.Schedule s, int i, PicFinder.Programme own) {
        com.gathin.homefieldtv.engine.Library lib = com.gathin.homefieldtv.engine.Library.get(app);
        List<Channel> others = versionIndex(lib.every()).others(ch.key);
        if (others.isEmpty()) return own;
        List<PicFinder.Programme> found = new ArrayList<>(others.size());
        for (Channel o : others) {
            Guide.Schedule so = lib.schedule(o.key);
            if (so == null || so.start.length == 0) continue;
            long d = PicVersions.offset(ch.name, o.name);
            int j = PicVersions.sameProgramme(ch.name, o.name, so.start, so.stop, so.title, s.start[i] + d, s.stop[i] + d, s.title[i]);
            if (j < 0) continue;
            found.add(new PicFinder.Programme(o.name, o.group, so.title[j], so.desc[j], so.category(j), so.start[j], so.stop[j], so.pic(j),
                    o.logo));
        }
        return found.isEmpty() ? own : own.withVersions(found);
    }

    /** A picture shown before it was checked, checked in the background; a placeholder replaced (the screens told). */
    private static void check(Context app, Key k, String id, PicFinder.Programme p, PicFinder.Found f, String always) {
        Runnable job = () -> {
            PicFinder.Found again;
            try {
                again = SkyGuide.finder(app).vet(f, p);
            } catch (RuntimeException e) {
                again = null;
            }
            if (again == null) return;
            String use = PicSources.chain(again.chain, always);
            com.gathin.homefieldtv.engine.Exec.main(() -> {
                known.put(k, use);
                keep(app, id, use);
                for (Runnable r : replacedListeners) r.run();
            });
        };
        synchronized (queue) {
            queue.check(job);
            start();
            queue.notifyAll();
        }
    }

    private static void done(Key k, String url) {
        known.put(k, url);
        if (retry.size() > 500) retry.clear();
        warming.remove(k);
        List<Runnable> w = waiting.remove(k);
        if (w != null) for (Runnable r : w) r.run();
        Screen t = timing;
        if (t != null) t.known(k);
    }

    /** A screen to tell when a picture shown is replaced (its placeholder found out): its cells look again. */
    static void listen(Runnable r) {
        if (!replacedListeners.contains(r)) replacedListeners.add(r);
    }

    static void unlisten(Runnable r) {
        replacedListeners.remove(r);
    }

    /** The remote moved (the guide, the channel list): the warm-up and the checks wait while it moves fast. */
    static void remoteMoved() {
        movedAt = System.currentTimeMillis();
    }

    /** Whether the work that can wait waits now: a stream starting, or the remote moving fast. */
    static boolean paused() {
        return StreamGate.starting() || System.currentTimeMillis() - movedAt < MOVING_MS;
    }

    /**
     * Ahead of being asked: the pictures of these channels' programmes from from to to (main thread), at low priority
     * (after what a screen asks for, paused as paused() says), each once.
     */
    static void warm(Context c, Collection<Channel> channels, long from, long to) {
        if (com.gathin.homefieldtv.engine.Exec.inline || Guard.underTest()) return;
        Context app = c.getApplicationContext();
        com.gathin.homefieldtv.engine.Library lib = com.gathin.homefieldtv.engine.Library.get(app);
        List<Runnable> jobs = new ArrayList<>();
        for (Channel ch : channels) {
            if (ch == null) continue;
            Guide.Schedule s = lib.schedule(ch.key);
            if (s == null || s.start.length == 0) continue;
            int n = s.start.length, i = s.from(from);
            while (i < n && s.stop[i] <= from) i++;
            for (; i < n && s.start[i] < to; i++) {
                Key p = probe(ch, s.start[i]);
                if (known.containsKey(p) || waiting.containsKey(p) || warming.contains(p)) continue;
                if (keptRead && kept.containsKey(keptKey(ch, s, i))) continue;
                Key k = key(ch, s.start[i]);
                warming.add(k);
                jobs.add(lookUp(app, k, ch, s, i));
            }
        }
        if (jobs.isEmpty()) return;
        synchronized (queue) {
            for (Runnable j : jobs) queue.warm(j);
            start();
            queue.notifyAll();
        }
    }

    /** Ahead of being asked: the catalogues' pages for these channels from from to to (PicFinder.prefetch), at low priority. */
    static void prefetch(Context c, Collection<Channel> channels, long from, long to) {
        if (com.gathin.homefieldtv.engine.Exec.inline || Guard.underTest()) return;
        Context app = c.getApplicationContext();
        List<String> names = new ArrayList<>();
        for (Channel ch : channels) if (ch != null) names.add(ch.name);
        Runnable job = () -> SkyGuide.finder(app).prefetch(names, from, to);
        synchronized (queue) {
            queue.warm(job);
            start();
            queue.notifyAll();
        }
    }

    /** Tests: as a new start of the app has it: what was found saved to its file, and all of it let go from memory. */
    static void newSessionForTests(Context c) {
        if (keptRead) save(c.getApplicationContext());
        synchronized (queue) {
            queue.clear();
        }
        known.clear();
        waiting.clear();
        retry.clear();
        warming.clear();
        kept.clear();
        keptRead = false;
        unsaved = 0;
    }

    /** Android is short of memory: what waits ahead of being asked let go, what was found saved. */
    static void trim(Context c) {
        synchronized (queue) {
            queue.clear();
        }
        warming.clear();
        Context app = c.getApplicationContext();
        if (unsaved > 0) com.gathin.homefieldtv.engine.Exec.io(() -> save(app));
    }

    private static void start() {
        if (started) return;
        started = true;
        for (int i = 0; i < THREADS; i++) {
            Thread t = new Thread(ProgrammePictures::work, "programme-pictures-" + i);
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.start();
        }
    }

    private static void work() {
        while (true) {
            Runnable r;
            synchronized (queue) {
                while ((r = queue.next(paused())) == null) {
                    try {
                        queue.wait(queue.waitingForPause() ? 150 : 0);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
            try {
                r.run();
            } catch (RuntimeException | OutOfMemoryError e) {
                com.gathin.homefieldtv.engine.Exec.trouble(e);
            }
        }
    }

    // ---- kept in the app's files ------------------------------------------------------------------------------------

    private static File file(Context c) {
        File dir = new File(c.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, "pictures.tsv");
    }

    /** What was found before read from the app's files, once (a look-up's thread); those for programmes long past left out. */
    private static void readKept(Context c) {
        if (keptRead) return;
        synchronized (kept) {
            if (keptRead) return;
            long old = System.currentTimeMillis() - 36 * 3600_000L;
            File f = file(c);
            if (f.isFile()) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 32 * 1024)) {
                    for (String line; (line = r.readLine()) != null; ) {
                        int tab = line.indexOf('\t');
                        if (tab <= 0 || startOf(line, tab) < old) continue;
                        String id = line.substring(0, tab);
                        if (!kept.containsKey(id)) kept.put(id, line.substring(tab + 1));
                    }
                } catch (IOException ignored) {
                    // found again
                }
            }
            keptRead = true;
        }
    }

    /** Pure: a kept line's programme start (its key's second part), 0 when it can't be read. */
    static long startOf(String line, int tab) {
        int a = line.indexOf('|'), b = a < 0 ? -1 : line.indexOf('|', a + 1);
        if (a < 0 || b < 0 || b > tab) return 0;
        try {
            return Long.parseLong(line.substring(a + 1, b));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A programme's pictures kept (main thread); written out every so often, off the main thread. */
    private static void keep(Context app, String id, String url) {
        kept.put(id, url);
        if (++unsaved >= 20) {
            unsaved = 0;
            com.gathin.homefieldtv.engine.Exec.io(() -> save(app));
        }
    }

    private static void save(Context c) {
        List<String> lines;
        synchronized (kept) {
            lines = new ArrayList<>(kept.size());
            for (Map.Entry<String, String> e : kept.entrySet()) lines.add(e.getKey() + "\t" + e.getValue());
        }
        File f = file(c), tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 32 * 1024)) {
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

    // ---- one guide screen's pictures, timed for the memory log ------------------------------------------------------

    private static volatile Screen timing;

    /**
     * One guide screen's pictures being asked for (GuideGrid, as the remote rests): timed until every one is known, then
     * until the pictures have been read (Pics idle), and written as a line in the memory log: how many, how long, where
     * they came from. Durations and counts only.
     */
    static void screen(Context c, List<Channel> chans, List<Guide.Schedule> scheds, List<Integer> at) {
        if (com.gathin.homefieldtv.engine.Exec.inline || chans.isEmpty()) return;
        Screen t = new Screen(c.getApplicationContext());
        for (int j = 0; j < chans.size(); j++) {
            Key k = key(chans.get(j), scheds.get(j).start[at.get(j)]);
            if (known.containsKey(k)) t.atOnce++;
            else t.left.add(k);
        }
        t.total = chans.size();
        timing = t;
        if (t.left.isEmpty()) t.allKnown();
    }

    private static final class Screen {
        final Context app;
        final long t0 = System.currentTimeMillis();
        final Set<Key> left = new HashSet<>();
        final int loads0 = Pics.loads, net0 = Pics.fetched;
        final long bytes0 = Pics.fetchedBytes;
        int total, atOnce;
        long knownMs = -1;

        Screen(Context app) {
            this.app = app;
        }

        void known(Key k) {
            if (left.remove(k) && left.isEmpty()) allKnown();
        }

        void allKnown() {
            knownMs = System.currentTimeMillis() - t0;
            if (timing == this) timing = null;
            String sources = SkyGuide.finder(app).stats.take();
            com.gathin.homefieldtv.engine.Exec.main.postDelayed(new Runnable() {
                int tries;

                @Override public void run() {
                    if (!Pics.idle() && ++tries < 60) {
                        com.gathin.homefieldtv.engine.Exec.main.postDelayed(this, 250);
                        return;
                    }
                    long shown = System.currentTimeMillis() - t0;
                    MemLog.note(app, String.format(Locale.ROOT, "pictures screen=%d at-once=%d found=%.2fs shown=%.2fs read=%d fetched=%d/%dKB %s",
                            total, atOnce, knownMs / 1000.0, shown / 1000.0, Pics.loads - loads0, Pics.fetched - net0,
                            (Pics.fetchedBytes - bytes0) / 1024, sources));
                }
            }, 100);
        }
    }

    /**
     * The channel's own picture, for a programme nothing else was found for: its logo on its colour; with no logo, its
     * name's colour (PicSources.brand); "" with no channel.
     */
    static String ownPicture(Channel ch) {
        if (ch == null) return "";
        String logo = com.gathin.homefieldtv.engine.LogoPack.url(ch);
        return logo == null || logo.isEmpty() ? PicSources.brand(PicSources.nameColour(ch.name)) : Pics.ON_COLOUR + logo;
    }

    /**
     * Programme i's picture that is always there, whatever the size it is drawn at: its game's (a fixture of clubs the
     * apps know: their crests on their colours), else its kind's (PicSources.kindOf: from its words, the guide's
     * categories and the channel), else the channel's own (ownPicture).
     */
    static String fallback(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        String kind = PicSources.kindOf(ch.name, ch.group, s.title[i], s.desc[i], s.category(i));
        String game = PicSources.fixtureOf(s.title[i], PicSources.sporting(kind));
        if (game != null) return game;
        return kind != null ? PicSources.genre(kind) : ownPicture(ch);
    }
}
