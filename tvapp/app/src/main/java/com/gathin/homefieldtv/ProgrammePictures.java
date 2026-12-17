package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.Catalogues;
import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFinder;
import com.gathin.broadcast.PicSources;
import com.gathin.broadcast.PicVersions;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.SkyGuide;
import com.gathin.homefieldtv.engine.StreamGate;
import com.gathin.homefieldtv.prefs.PicturePrefs;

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
 *
 * <p>One picture for every version of a channel: a programme is known by its channel's identity (PicVersions: "Sky
 * Sports Main Event UHD" and "... HD" one channel, its place kept apart) and its time on the channel itself (a +1's an
 * hour back), in memory and in the file, so whichever version is asked first, every version shows what was found with
 * all of them (PicFinder: ranked by source in the family's order, Settings › Appearance › Programme pictures). A picture
 * the family chose by hand (Change picture: PictureScreen) goes first, for that airing or every time the show is on
 * (PicturePrefs.choices); a new preference lets go of what was found, so it takes effect at once.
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

    /**
     * A programme by its channel's identity (every version of it: Ident) and its start on the channel itself: looked up
     * through one kept probe (a frame's cells make nothing).
     */
    private static final class Key {
        String ch;
        long start;
        int hash;

        Key set(Channel c, long s) {
            Ident d = ident(c);
            ch = d.id;
            start = s - d.shift;
            hash = ch.hashCode() * 31 + Long.hashCode(start);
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
        return PROBE.set(ch, start);
    }

    /** A key of its own, to keep. */
    private static Key key(Channel ch, long start) {
        return new Key().set(ch, start);
    }

    /**
     * A channel's identity for its pictures, worked out once by its name: every version of it the same (PicVersions:
     * UK:, HD, FHD, UHD, 4K, HDR, ᴿᴬᵂ, backup, VIP and +1 left out), its place kept apart (a region's own programmes),
     * and the hour a +1 is behind; a channel with no name to tell by its own key.
     */
    private static final class Ident {
        final String id, version;
        final long shift;

        Ident(String id, long shift, String version) {
            this.id = id;
            this.shift = shift;
            this.version = version;
        }
    }

    private static final Map<String, Ident> IDENTS = new java.util.concurrent.ConcurrentHashMap<>();

    private static Ident ident(Channel ch) {
        Ident had = IDENTS.get(ch.name);
        if (had != null) return had;
        String id = PicVersions.identity(ch.name);
        id = id.isEmpty() ? "key:" + ch.key : id + "@" + PicVersions.place(ch.name);
        Ident d = new Ident(id.replace('|', '/').replace('\t', ' '), Catalogues.plusHours(ch.name) * 3600_000L,
                PicFinder.keptVersion(ch.name));
        if (IDENTS.size() > 4096) IDENTS.clear();
        IDENTS.put(ch.name, d);
        return d;
    }

    /**
     * Pure: a programme's key in the kept file: its channel's identity (every version the same), its start on the channel
     * itself and its title (the same across starts), and the way it was looked for (PicFinder.keptVersion: "v3" by
     * identity, ranked by source; "v4" on Sky's family, Sky's pictures first and found by slot, so what was kept for
     * those channels before is looked for again once).
     */
    static String keptKey(Channel ch, Guide.Schedule s, int i) {
        Ident d = ident(ch);
        return d.id + "|" + (s.start[i] - d.shift) + "|" + Integer.toHexString(s.title[i].hashCode()) + "|" + d.version;
    }

    /** Pure but for the choices: programme i's pictures with the one the family chose by hand first (none: as they are). */
    static String withChoice(Context c, Channel ch, Guide.Schedule s, int i, String chain) {
        if (!PicturePrefs.loaded() || ch == null) return chain;
        PicChoice.Choices made = PicturePrefs.choices(c);
        if (made.isEmpty()) return chain;
        return PicChoice.apply(made.of(ch.name, s.start[i], s.title[i]), chain);
    }

    /** Previews: programme i's picture given straight in (a drawn picture's file: address), as if Sky had answered. */
    static void preview(Channel ch, Guide.Schedule s, int i, String url) {
        if (ch != null && s != null && i >= 0 && i < s.start.length) {
            known.put(key(ch, s.start[i]), url == null || url.isEmpty() ? "" : PicSources.chain(url, fallback(ch, s, i)));
        }
    }

    /** Previews: programme i's pictures let go of, so the next ask looks again (with the choices made since). */
    static void forget(Channel ch, Guide.Schedule s, int i) {
        if (ch != null && s != null && i >= 0 && i < s.start.length) known.remove(probe(ch, s.start[i]));
    }

    /** What is known of programme i's picture without asking: its address, "" when Sky has none, null when not known. */
    static String peek(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        String had = known.get(probe(ch, s.start[i]));
        if (had != null || !keptRead) return had;
        // Found before (the last time the app ran): shown at once.
        String last = kept.get(keptKey(ch, s, i));
        if (last == null) return null;
        String use = withChoice(c0(), ch, s, i, last);
        known.put(key(ch, s.start[i]), use);
        return use;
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
                String use = withChoice(c, ch, s, i, last);
                known.put(key(ch, s.start[i]), use);
                return use;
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
        appContext = app;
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
        int made = gen;
        return () -> {
            // Its words read here, off the main thread (its kind and game from the title: string work for each programme).
            PicFinder.Programme own = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc[i], s.category(i), s.start[i], s.stop[i],
                    s.pic(i), com.gathin.homefieldtv.engine.LogoPack.url(ch));
            String always = fallback(ch, s, i), id = keptKey(ch, s, i);
            readKept(app);
            PicturePrefs.choices(app);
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
            String auto = use, shown = withChoice(app, ch, s, i, use);
            com.gathin.homefieldtv.engine.Exec.main(() -> {
                if (made != gen) {
                    // Found with the preference before Settings changed it: asked again, with the new one.
                    List<Runnable> w = waiting.remove(k);
                    warming.remove(k);
                    if (w != null) for (Runnable r : w) r.run();
                    return;
                }
                boolean later = fresh && (got == null || got.later);
                if (later) retry.put(k, System.currentTimeMillis() + RETRY_MS);
                done(k, shown);
                if (fresh && !later) keep(app, id, auto);
            });
            if (got != null && !got.unvetted.isEmpty() && made == gen) check(app, k, id, asked, got, always, ch, s, i);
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
    private static void check(Context app, Key k, String id, PicFinder.Programme p, PicFinder.Found f, String always, Channel ch,
                              Guide.Schedule s, int i) {
        int made = gen;
        Runnable job = () -> {
            PicFinder.Found again;
            try {
                again = SkyGuide.finder(app).vet(f, p);
            } catch (RuntimeException e) {
                again = null;
            }
            if (again == null) return;
            String use = PicSources.chain(again.chain, always), shown = withChoice(app, ch, s, i, use);
            com.gathin.homefieldtv.engine.Exec.main(() -> {
                if (made != gen) return;
                known.put(k, shown);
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

    /** Which preference the look-ups under way were made with: one made before a change is let go (asked again). */
    private static volatile int gen;

    /** The application's context, once a picture was asked for (peek has none of its own). */
    private static volatile Context appContext;

    private static Context c0() {
        return appContext;
    }

    // ---- the family's own choices (Change picture, Settings › Appearance › Programme pictures) -------------------------

    /** What Change picture offers for programme i: every picture found, each with its source, and the one shown now. */
    interface Offered {
        void offered(List<PicFinder.Candidate> all, String shown);
    }

    /**
     * Every picture found for programme i on every version of its channel, by source, in the family's order (PicFinder
     * .candidates, each checked), then the drawn ones always there (its game's crests, its kind's, the channel's own): on
     * a look-up's thread, first in line; what is shown now (its first) with them, on the main thread.
     */
    static void candidates(Context c, Channel ch, Guide.Schedule s, int i, Offered then) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        Context app = c.getApplicationContext();
        appContext = app;
        PicFinder.Programme own = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc[i], s.category(i), s.start[i], s.stop[i],
                s.pic(i), com.gathin.homefieldtv.engine.LogoPack.url(ch));
        String always = fallback(ch, s, i), channel = ownPicture(ch);
        Runnable job = () -> {
            readKept(app);
            PicturePrefs.choices(app);
            List<PicFinder.Candidate> all;
            try {
                all = new ArrayList<>(SkyGuide.finder(app).candidates(withVersions(app, ch, s, i, own)));
            } catch (RuntimeException e) {
                all = new ArrayList<>();
            }
            addDrawn(all, always);
            addDrawn(all, channel);
            List<PicFinder.Candidate> got = all;
            com.gathin.homefieldtv.engine.Exec.main(() -> {
                String now = known.get(probe(ch, s.start[i]));
                if (now == null) {
                    String last = kept.get(keptKey(ch, s, i));
                    now = withChoice(app, ch, s, i, last == null ? always : last);
                }
                List<String> parts = PicSources.parts(now);
                then.offered(got, parts.isEmpty() ? "" : parts.get(0));
            });
        };
        if (com.gathin.homefieldtv.engine.Exec.inline) {
            job.run();
            return;
        }
        synchronized (queue) {
            queue.ask(job);
            start();
            queue.notifyAll();
        }
    }

    /** What Change picture's Search by keywords starts with for programme i: its title tidied (PicFinder.keywordsOf). */
    static String keywordsOf(Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return "";
        return PicFinder.keywordsOf(new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc[i], s.category(i), s.start[i], s.stop[i],
                s.pic(i), ""));
    }

    /** What Search by keywords found. */
    interface Searched {
        void searched(List<PicFinder.Candidate> found);
    }

    /**
     * The pictures found by the family's own words for programme i (PicFinder.searchKeywords: TheSportsDB, TMDB and
     * TVMaze, each answer scored and checked): on a look-up's thread, first in line; then on the main thread.
     */
    static void searchKeywords(Context c, Channel ch, Guide.Schedule s, int i, String words, Searched then) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        Context app = c.getApplicationContext();
        appContext = app;
        PicFinder.Programme own = new PicFinder.Programme(ch.name, ch.group, s.title[i], s.desc[i], s.category(i), s.start[i], s.stop[i],
                s.pic(i), com.gathin.homefieldtv.engine.LogoPack.url(ch));
        Runnable job = () -> {
            List<PicFinder.Candidate> found;
            try {
                found = new ArrayList<>(SkyGuide.finder(app).searchKeywords(own, words));
            } catch (RuntimeException e) {
                found = new ArrayList<>();
            }
            List<PicFinder.Candidate> got = found;
            com.gathin.homefieldtv.engine.Exec.main(() -> then.searched(got));
        };
        if (com.gathin.homefieldtv.engine.Exec.inline) {
            job.run();
            return;
        }
        synchronized (queue) {
            queue.ask(job);
            start();
            queue.notifyAll();
        }
    }

    private static void addDrawn(List<PicFinder.Candidate> all, String url) {
        if (url == null || url.isEmpty()) return;
        for (PicFinder.Candidate k : all) if (k.url.equals(url)) return;
        String src = PicSources.genreOf(url) != null || url.startsWith(Pics.ON_COLOUR) || PicSources.brandColour(url) != 0 ? PicChoice.GENERIC
                : PicChoice.MATCH;
        all.add(new PicFinder.Candidate(url, src));
    }

    /** The picture the family chose for programme i (this airing, or every time the show is on), on every version. */
    static void choose(Context c, Channel ch, Guide.Schedule s, int i, String url, String source, int scope) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return;
        PicturePrefs.choices(c).choose(ch.name, s.start[i], s.title[i], url, source, scope, System.currentTimeMillis());
        PicturePrefs.save(c);
        choicesChanged();
    }

    /** Reset to automatic: programme i's own choice and its show's taken away; true when there was one. */
    static boolean reset(Context c, Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return false;
        boolean had = PicturePrefs.choices(c).reset(ch.name, s.start[i], s.title[i]);
        if (had) {
            PicturePrefs.save(c);
            choicesChanged();
        }
        return had;
    }

    /** Whether programme i has a picture chosen by hand (for its airing or its show). */
    static boolean chosen(Context c, Channel ch, Guide.Schedule s, int i) {
        if (ch == null || s == null || i < 0 || i >= s.start.length) return false;
        return PicturePrefs.choices(c).of(ch.name, s.start[i], s.title[i]) != null;
    }

    /** A choice made or taken away: what is shown worked out again (from what was found: nothing asked), the screens told. */
    static void choicesChanged() {
        known.clear();
        for (Runnable r : replacedListeners) r.run();
    }

    /**
     * Settings › Programme pictures changed: the finder ranks by the new order, and everything found before (in memory, in
     * the file, the finder's own) is let go so it takes effect at once; the screens told.
     */
    static void prefsChanged(Context c, PicChoice.Prefs p) {
        Context app = c.getApplicationContext();
        PicturePrefs.setPrefs(app, p);
        SkyGuide.finder(app).prefer(p);
        gen++;
        known.clear();
        retry.clear();
        warming.clear();
        kept.clear();
        unsaved = 0;
        if (keptRead) com.gathin.homefieldtv.engine.Exec.io(() -> save(app));
        for (Runnable r : replacedListeners) r.run();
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
        // The app's start too, until its live picture has settled (StartQuiet): the warm-up's look-ups wait for it.
        return StreamGate.starting() || com.gathin.homefieldtv.engine.StartQuiet.holding()
                || System.currentTimeMillis() - movedAt < MOVING_MS;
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
            // The pictures chosen by hand read with them: whenever what was found is shown, so are the choices.
            PicturePrefs.choices(c);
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
        final long bytes0 = Pics.fetchedBytes, decode0 = Pics.decodeNs.get(), wait0 = Pics.decodeWaitNs.get();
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
                    int read = Pics.loads - loads0;
                    // decode: each picture's decode on average (ms); waited: for a decode's place (Pics.DECODES at once).
                    MemLog.note(app, String.format(Locale.ROOT, "pictures screen=%d at-once=%d found=%.2fs shown=%.2fs read=%d fetched=%d/%dKB decode=%dms waited=%dms %s",
                            total, atOnce, knownMs / 1000.0, shown / 1000.0, read, Pics.fetched - net0,
                            (Pics.fetchedBytes - bytes0) / 1024, perRead(Pics.decodeNs.get() - decode0, read),
                            perRead(Pics.decodeWaitNs.get() - wait0, read), sources));
                }
            }, 100);
        }
    }

    /** Pure: ns spent over n reads, as ms a read (0 for none). */
    static long perRead(long ns, int n) {
        return n <= 0 ? 0 : Math.max(0, ns) / n / 1_000_000L;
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
