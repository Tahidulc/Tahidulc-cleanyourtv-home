package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.homefieldtv.breaks.BreakWindows;
import com.gathin.homefieldtv.breaks.ClipFeeds;
import com.gathin.homefieldtv.breaks.IntroKeys;
import com.gathin.homefieldtv.breaks.Promo;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.StartQuiet;
import com.gathin.homefieldtv.engine.StreamGate;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Net;
import com.gathin.homefieldtv.sports.PromoFacts;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A break's programme gathered ahead (BreakIntros steps it with each of the board's seconds), so nothing is read while
 * the break is on: the stats' facts (PromoFacts) for the match the channel shows, before kick-off as its build-up's window
 * opens or from PRE_FROM_MS before kick-off, and the match so far every SO_FAR_MS while it is on (for half time in the
 * first half, for full time in the second) and once more as each of those windows opens; the pictures every page needs
 * (Pics, queued behind everything the screens ask for, kept here once read; a person whose picture can't be read tried
 * with his next, and a page whose picture is never read left out by Promo.pages); the official channels' feeds for the
 * highlights (ClipFeeds, each feed read once a day and kept on disk for the day); and the competition's music, if the
 * family put one on the TV (getExternalFilesDir("music")/key.mp3, never part of the app).
 *
 * <p>All of it off the main thread at Android's background priority (Exec.lower), never in the app's first APP_QUIET_MS,
 * while a channel is starting (StreamGate), while the start's own held work waits (StartQuiet) or while a break's intro
 * or programme is on (it plays what was read before), and only with Broadcast mode on and Highlights or Stats in breaks
 * with it. The feeds are read with a plain "Mozilla/5.0" (the app's rule for
 * outside services): nothing else of YouTube is ever read.
 */
final class BreakPrep {
    static final String TAG = BreakIntros.TAG;
    /** Nothing read in the app's first seconds. */
    static final long APP_QUIET_MS = 20_000L;
    /** The facts before kick-off read from this long before it (or as the build-up's window opens, earlier). */
    static final long PRE_FROM_MS = 20 * 60_000L;
    /** A read that failed or came back empty, tried again after this. */
    static final long RETRY_MS = 5 * 60_000L;
    /** The match so far read again this often while it is on. */
    static final long SO_FAR_MS = 3 * 60_000L;
    /** The missing pictures asked for again this often (the read-ahead queue drops the oldest when it is long). */
    static final long PICS_AGAIN_MS = 15_000L;
    /** Everything let go when the match hasn't been on the channel for this long. */
    static final long LET_GO_MS = 15 * 60_000L;
    /** The highlights kept for a break, tried in turn. */
    static final int CLIPS_MAX = 8;
    /** The pictures' sizes: the key men large (the cut-out stands 720 tall), everyone else's portrait, crests, the logo. */
    static final int BIG = 640, FACE = 320, CREST = 240, ROW_CREST = 96, LOGO_W = 312, LOGO_H = 120;
    /** The music's folder under the app's own on the TV, and the feeds' under its cache. */
    static final String MUSIC = "music", FEEDS = "clips";
    /** The feeds' readers' user agent: a plain one. */
    private static final Map<String, String> AGENT = Collections.singletonMap("User-Agent", "Mozilla/5.0");

    /** What a break has to play, as gathered by the time it begins. */
    static final class Ready {
        final Game game;
        /** The stats' facts (null: none), the pictures in hand by their addresses, the pages (empty: no stats). */
        @Nullable final Promo.Facts facts;
        final Map<String, Bitmap> pictures;
        final List<Integer> pages;
        /** Why each page left out was left out (the log). */
        final List<String> missing;
        /** The highlights to try, best first (empty: none). */
        final List<ClipFeeds.Clip> clips;
        /** The competition's music (null: none on this TV). */
        @Nullable final File music;
        /** The competition's key (IntroKeys, null: one with none), its name and its two shades. */
        @Nullable final String compKey;
        final String comp;
        final int[] shades;

        Ready(Game game, @Nullable Promo.Facts facts, Map<String, Bitmap> pictures, List<Integer> pages, List<String> missing,
              List<ClipFeeds.Clip> clips, @Nullable File music, @Nullable String compKey, String comp, int[] shades) {
            this.game = game;
            this.facts = facts;
            this.pictures = pictures;
            this.pages = pages;
            this.missing = missing;
            this.clips = clips;
            this.music = music;
            this.compKey = compKey;
            this.comp = comp;
            this.shades = shades;
        }

        boolean any() {
            return !pages.isEmpty() || !clips.isEmpty();
        }

        /** The fixture in words ("Arsenal v Man United"). */
        String fixture() {
            return game.title();
        }
    }

    /** A picture asked for: its address, size and mode. */
    private static final class Want {
        final String url;
        final int w, h, mode;

        Want(String url, int w, int h, int mode) {
            this.url = url;
            this.w = w;
            this.h = h;
            this.mode = mode;
        }
    }

    private final TvActivity tv;
    private final BoardLayer board;

    /** The match gathered for, and when it was last on the channel. */
    private String gameId = "";
    private long seenAt;
    /** The sets: before kick-off, at half time, at full time; when each was last asked for. */
    private Promo.Facts pre, half, full;
    private long preAt = Long.MIN_VALUE / 4, halfAt = Long.MIN_VALUE / 4, fullAt = Long.MIN_VALUE / 4;
    /** A read under way (one at a time), and when the half- or full-time window was first seen open. */
    private boolean busyFacts, busyFeeds;
    private int lastWhich = BreakWindows.NONE;
    private long windowAt = Long.MIN_VALUE / 4;
    /** The feeds' videos read for the match, and when. */
    private List<ClipFeeds.Entry> entries = Collections.emptyList();
    private long feedsAt = Long.MIN_VALUE / 4;
    private String feedsDay = "";
    /** The pictures asked for and those in hand. */
    private final Map<String, Want> wants = new LinkedHashMap<>();
    private final Map<String, Bitmap> pics = new HashMap<>();
    private long askedAt = Long.MIN_VALUE / 4;
    /** The highlights played today (never twice in a day). */
    private final Set<String> played = new HashSet<>();
    private String playedDay = "";
    /** The music found for each competition's key (null: none), looked for once. */
    private final Map<String, File> music = new HashMap<>();
    private final Set<String> lookingMusic = new HashSet<>();

    BreakPrep(TvActivity tv, BoardLayer board) {
        this.tv = tv;
        this.board = board;
    }

    // ---- each of the board's seconds ----------------------------------------------------------------------------------

    /**
     * The board's second: g the match the channel shows (the window's, or the board's), o the window open now (null: not
     * read), playing whether the channel plays now, breakOn whether a break's intro or programme is on the screen (nothing
     * is read then: it was all read ahead). What is due is asked for; what has come is kept.
     */
    void step(long now, @Nullable BreakWindows.Open o, @Nullable Game g, boolean playing, boolean breakOn) {
        if (g == null || g.id == null) {
            if (!gameId.isEmpty() && now - seenAt > LET_GO_MS) letGo("the match gone from the channel");
            return;
        }
        if (!g.id.equals(gameId)) newGame(g);
        seenAt = now;
        collect(now, !breakOn);
        if (!BoardPrefs.programmeWanted(tv)) return;
        int which = o == null || !o.open() || !g.id.equals(o.gameId) ? BreakWindows.NONE : o.which;
        if (which != lastWhich) {
            lastWhich = which;
            windowAt = now;
        }
        String key = IntroKeys.of(g.slug, BoardLayer.boardComp(g));
        if (key != null) lookForMusic(key);
        if (!playing || breakOn || !mayRead()) return;
        if (BoardPrefs.breakStatsOn(tv)) facts(now, which, g);
        if (BoardPrefs.breakClipsOn(tv)) feeds(now, which, g, key);
    }

    /** Nothing read in the app's first seconds, while a channel starts, or while the start's held work waits. */
    private static boolean mayRead() {
        long since;
        try {
            since = SystemClock.uptimeMillis() - Process.getStartUptimeMillis();
        } catch (RuntimeException e) {
            since = Long.MAX_VALUE;
        }
        return since >= APP_QUIET_MS && !StreamGate.starting() && !StartQuiet.holding();
    }

    private void newGame(Game g) {
        letGo("another match");
        gameId = g.id;
        // looked for again with each match (the family may have put one there since)
        music.clear();
        note("break programme: gathering for game " + g.id + " (" + g.title() + ")");
    }

    private void letGo(String why) {
        if (gameId.isEmpty() && pics.isEmpty()) return;
        gameId = "";
        pre = half = full = null;
        preAt = halfAt = fullAt = feedsAt = windowAt = Long.MIN_VALUE / 4;
        lastWhich = BreakWindows.NONE;
        entries = Collections.emptyList();
        feedsDay = "";
        wants.clear();
        pics.clear();
        note("break programme: let go of what was gathered (" + why + ")");
    }

    // ---- the facts ------------------------------------------------------------------------------------------------------

    /**
     * Pure: which set of the match so far is gathered now (Promo.HALF, Promo.FULL, -1 none): half time's in the first half
     * and in its window, full time's from the second half until its window closes.
     */
    static int soFar(int state, int period, boolean halftime, int which) {
        if (which == BreakWindows.HALF_TIME) return Promo.HALF;
        if (which == BreakWindows.FULL_TIME) return Promo.FULL;
        if (state != Game.LIVE) return -1;
        if (halftime) return Promo.HALF;
        return period <= 1 ? Promo.HALF : Promo.FULL;
    }

    private void facts(long now, int which, Game g) {
        if (busyFacts) return;
        if (g.state == Game.PRE) {
            boolean due = which == BreakWindows.BUILD_UP || g.kickoff > 0 && g.kickoff - now <= PRE_FROM_MS;
            if (due && pre == null && now - preAt >= RETRY_MS) readPre(g, now);
            return;
        }
        int sf = soFar(g.state, g.period, g.halftime, which);
        if (sf < 0) return;
        long last = sf == Promo.HALF ? halfAt : fullAt;
        boolean windowNew = (which == BreakWindows.HALF_TIME || which == BreakWindows.FULL_TIME) && last < windowAt;
        if (now - last >= SO_FAR_MS || windowNew) readSoFar(g, sf, now);
    }

    private void readPre(Game g, long now) {
        busyFacts = true;
        preAt = now;
        String id = g.id;
        int[] shades = shades(g);
        Espn.Summary s = board.boardGame() != null && id.equals(board.boardGame().id) ? board.lastSummary() : null;
        Exec.io(() -> {
            int was = Exec.lower();
            Promo.Facts f = null;
            try {
                f = PromoFacts.pre(tv, g, shades, s);
            } catch (RuntimeException e) {
                f = null;
            } finally {
                Exec.restore(was);
            }
            Promo.Facts got = f;
            Exec.main(() -> {
                busyFacts = false;
                if (!id.equals(gameId)) return;
                List<String> why = new ArrayList<>();
                List<Integer> pages = got == null ? Collections.emptyList() : Promo.pages(got, null, why);
                if (got == null || pages.size() < 3) {
                    note("break programme: the facts before kick-off not read (" + (got == null ? "nothing came" : "too little")
                            + "): tried again in " + RETRY_MS / 60_000L + " min");
                    return;
                }
                pre = got;
                askPictures(got);
                note("break programme: the facts before kick-off read: " + Promo.words(pages) + " (each with its photos)");
            });
        });
    }

    private void readSoFar(Game g, int when, long now) {
        busyFacts = true;
        if (when == Promo.HALF) halfAt = now;
        else fullAt = now;
        String id = g.id;
        int[] shades = shades(g);
        Espn.Summary s = board.boardGame() != null && id.equals(board.boardGame().id) ? board.lastSummary() : null;
        List<String[]> before = pre == null || pre.tableBefore.isEmpty() ? null : new ArrayList<>(pre.tableBefore);
        // the board's game as read now (its score), copied before it changes
        Game copy = copyOf(g);
        Exec.io(() -> {
            int was = Exec.lower();
            Promo.Facts f;
            try {
                f = PromoFacts.soFar(copy, shades, s, when == Promo.FULL, before);
            } catch (RuntimeException e) {
                f = null;
            } finally {
                Exec.restore(was);
            }
            Promo.Facts got = f;
            Exec.main(() -> {
                busyFacts = false;
                if (!id.equals(gameId) || got == null) return;
                if (when == Promo.HALF) half = got;
                else full = got;
                askPictures(got);
            });
        });
    }

    private static Game copyOf(Game g) {
        Game c = new Game();
        c.id = g.id;
        c.slug = g.slug;
        c.league = g.league;
        c.leagueName = g.leagueName;
        c.leagueLogo = g.leagueLogo;
        c.homeId = g.homeId;
        c.awayId = g.awayId;
        c.home = g.home;
        c.away = g.away;
        c.homeName = g.homeName;
        c.awayName = g.awayName;
        c.homeLogo = g.homeLogo;
        c.awayLogo = g.awayLogo;
        c.venue = g.venue;
        c.homeFull = g.homeFull;
        c.awayFull = g.awayFull;
        c.homeColor = g.homeColor;
        c.awayColor = g.awayColor;
        c.homeOwn = g.homeOwn;
        c.awayOwn = g.awayOwn;
        c.homeScore = g.homeScore;
        c.awayScore = g.awayScore;
        c.state = g.state;
        c.kickoff = g.kickoff;
        c.period = g.period;
        c.halftime = g.halftime;
        return c;
    }

    /** The competition's two shades (the Premier League's own blue). */
    static int[] shades(Game g) {
        return BroadcastPop.shades(g.slug, BoardLayer.boardComp(g));
    }

    // ---- the pictures -----------------------------------------------------------------------------------------------------

    /** Every picture a set's pages need, asked for behind what the screens want: its people, the crests, the logo. */
    private void askPictures(Promo.Facts f) {
        for (Promo.Person p : people(f)) {
            if (!p.photo.isEmpty()) want(p.photo, big(f, p) ? BIG : FACE, Pics.FIT);
        }
        for (Promo.Side s : new Promo.Side[]{f.home, f.away}) {
            List<String> tries = crestTries(s.crest);
            if (tries.isEmpty()) continue;
            s.crest = tries.get(0);
            want(s.crest, CREST, CREST, Pics.FIT);
        }
        if (!f.compLogo.isEmpty()) want(f.compLogo, LOGO_W, LOGO_H, Pics.READY);
        for (String[] r : f.table) if (r.length > 7 && !r[7].isEmpty()) want(r[7], ROW_CREST, ROW_CREST, Pics.FIT);
    }

    private static boolean big(Promo.Facts f, Promo.Person p) {
        return p == f.home.keyMan || p == f.away.keyMan;
    }

    private void want(String url, int size, int mode) {
        want(url, size, size, mode);
    }

    private void want(String url, int w, int h, int mode) {
        if (url == null || url.isEmpty() || wants.containsKey(url)) return;
        wants.put(url, new Want(url, w, h, mode));
        Pics.prefetch(url, w, h, mode);
    }

    /**
     * The pictures read since (kept here); with ask, those not read yet asked for again now and then, and a failed one's
     * person or crest moved on to the next to try (never while a break is on: nothing is read then).
     */
    private void collect(long now, boolean ask) {
        if (wants.isEmpty()) return;
        boolean again = ask && now - askedAt >= PICS_AGAIN_MS;
        if (again) askedAt = now;
        for (Want x : wants.values()) {
            if (pics.containsKey(x.url)) continue;
            Bitmap b = Pics.cached(x.url, x.w, x.h, x.mode);
            if (b != null) pics.put(x.url, b);
            else if (again && !Pics.failed(x.url)) Pics.prefetch(x.url, x.w, x.h, x.mode);
        }
        if (!ask) return;
        for (Promo.Facts f : new Promo.Facts[]{pre, half, full}) {
            if (f == null) continue;
            for (Promo.Person p : people(f)) {
                if (p.photo.isEmpty() || pics.containsKey(p.photo) || !Pics.failed(p.photo)) continue;
                String next = next(p.photoTries, p.photo);
                p.photo = next;
                if (!next.isEmpty()) want(next, big(f, p) ? BIG : FACE, Pics.FIT);
            }
            for (Promo.Side s : new Promo.Side[]{f.home, f.away}) {
                if (s.crest.isEmpty() || pics.containsKey(s.crest) || !Pics.failed(s.crest)) continue;
                String next = next(crestTries(s.crest), s.crest);
                if (next.isEmpty()) continue;
                s.crest = next;
                want(next, CREST, CREST, Pics.FIT);
            }
        }
    }

    /** Pure: the one after now in tries ("" for none). */
    static String next(List<String> tries, String now) {
        int i = tries == null ? -1 : tries.indexOf(now);
        return i >= 0 && i + 1 < tries.size() ? tries.get(i + 1) : "";
    }

    /** Pure: a crest's addresses to try: ESPN's made for dark grounds first, then its own. */
    static List<String> crestTries(String url) {
        List<String> out = new ArrayList<>();
        if (url == null || url.isEmpty()) return out;
        String plain = url.replace("/500-dark/", "/500/");
        if (plain.contains("espncdn.com/i/teamlogos/soccer/500/")) out.add(plain.replace("/500/", "/500-dark/"));
        out.add(plain);
        return out;
    }

    /** Pure: everyone a set's pages show with a photo (the same person once). */
    static List<Promo.Person> people(Promo.Facts f) {
        List<Promo.Person> out = new ArrayList<>();
        if (f == null) return out;
        for (Promo.Person p : new Promo.Person[]{f.home.keyMan, f.away.keyMan, f.home.manager, f.away.manager}) add(out, p);
        for (Promo.Person[] d : f.duels) for (Promo.Person p : d) add(out, p);
        for (Promo.Person p : f.standouts) add(out, p);
        return out;
    }

    private static void add(List<Promo.Person> out, @Nullable Promo.Person p) {
        if (p == null) return;
        for (Promo.Person q : out) if (q == p) return;
        out.add(p);
    }

    // ---- the highlights' feeds ----------------------------------------------------------------------------------------------

    private void feeds(long now, int which, Game g, @Nullable String key) {
        if (busyFeeds) return;
        String day = LocalDate.now().toString();
        if (day.equals(feedsDay) && !entries.isEmpty()) return;
        if (now - feedsAt < RETRY_MS) return;
        // as the build-up's window opens or the match is near (and on through it): one read a day
        boolean near = which != BreakWindows.NONE || g.state == Game.LIVE
                || g.state == Game.PRE && g.kickoff > 0 && g.kickoff - now <= PRE_FROM_MS;
        if (!near) return;
        List<String> channels = ClipFeeds.channelsFor(key, g.homeId, g.awayId);
        if (channels.isEmpty()) {
            feedsDay = day;
            feedsAt = now;
            return;
        }
        busyFeeds = true;
        feedsAt = now;
        String id = g.id;
        File dir = new File(tv.getCacheDir(), FEEDS);
        Exec.io(() -> {
            int was = Exec.lower();
            List<ClipFeeds.Entry> all = new ArrayList<>();
            int read = 0, kept = 0, failed = 0;
            try {
                prune(dir, day);
                for (String ch : channels) {
                    File f = new File(dir, ch + "-" + day + ".xml");
                    String xml = null;
                    if (f.isFile()) {
                        xml = readFile(f);
                        if (xml != null) kept++;
                    }
                    if (xml == null) {
                        try {
                            xml = Net.get(ClipFeeds.feedUrl(ch), AGENT, 10_000);
                            writeFile(f, xml);
                            read++;
                        } catch (IOException | RuntimeException e) {
                            failed++;
                        }
                    }
                    if (xml != null) all.addAll(ClipFeeds.parse(xml));
                }
            } finally {
                Exec.restore(was);
            }
            int r = read, k = kept, x = failed;
            Exec.main(() -> {
                busyFeeds = false;
                if (!id.equals(gameId)) return;
                entries = all;
                if (x == 0) feedsDay = day;
                note("break programme: " + channels.size() + " official feeds for the highlights (" + r + " read, " + k
                        + " kept from today, " + x + " failed): " + all.size() + " videos");
            });
        });
    }

    /** Off the main thread: the feeds kept from other days let go. */
    private static void prune(File dir, String day) {
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File[] all = dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            //noinspection ResultOfMethodCallIgnored
            if (!f.getName().endsWith("-" + day + ".xml")) f.delete();
        }
    }

    @Nullable
    private static String readFile(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void writeFile(File f, String s) {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** Pure: what a pick knows of the fixture: each club's names, and the names of the clubs each has played lately. */
    static ClipFeeds.Fixture fixture(Game g, @Nullable Promo.Facts f, @Nullable Espn.Summary s) {
        ClipFeeds.Fixture x = new ClipFeeds.Fixture(ClipFeeds.names(g.homeFull, g.homeName),
                ClipFeeds.names(g.awayFull, g.awayName));
        if (f != null && !f.home.form.isEmpty()) {
            for (Promo.Result r : f.home.form) x.homeRecent.add(ClipFeeds.names(r.opp));
            for (Promo.Result r : f.away.form) x.awayRecent.add(ClipFeeds.names(r.opp));
        } else if (s != null) {
            for (String[] r : s.homeLast) if (r.length > 3) x.homeRecent.add(ClipFeeds.names(r[3]));
            for (String[] r : s.awayLast) if (r.length > 3) x.awayRecent.add(ClipFeeds.names(r[3]));
        }
        return x;
    }

    /** A highlight played: never again today. */
    void played(String videoId) {
        String day = LocalDate.now().toString();
        if (!day.equals(playedDay)) {
            playedDay = day;
            played.clear();
        }
        played.add(videoId);
    }

    // ---- the music ---------------------------------------------------------------------------------------------------------

    /** Off the main thread, once a competition: its music on this TV, if the family put one there. */
    private void lookForMusic(String key) {
        if (music.containsKey(key) || !lookingMusic.add(key)) return;
        Exec.io(() -> {
            File f = null;
            try {
                File d = tv.getExternalFilesDir(MUSIC);
                File m = d == null ? null : new File(d, key + ".mp3");
                f = m != null && m.isFile() && m.length() > 0 ? m : null;
            } catch (RuntimeException ignored) {
                f = null;
            }
            File got = f;
            Exec.main(() -> {
                lookingMusic.remove(key);
                music.put(key, got);
                note("break programme: " + (got != null ? "music for " + key + " on this TV" : "no music for " + key
                        + " on this TV (" + MUSIC + "/" + key + ".mp3): the stats without"));
            });
        });
    }

    // ---- what a break has ------------------------------------------------------------------------------------------------

    /**
     * What a break in window which (BreakWindows) has to play for g now: its stats (the set for the window, every page with
     * its photos in hand), its highlights (best first, none played today), its music. Null without the match gathered.
     */
    @Nullable
    Ready ready(int which, @Nullable Game g, long now) {
        if (g == null || g.id == null || !g.id.equals(gameId)) return null;
        collect(now, false);
        Promo.Facts f = which == BreakWindows.BUILD_UP ? pre : which == BreakWindows.HALF_TIME ? half
                : which == BreakWindows.FULL_TIME ? full : null;
        List<Integer> pages = Collections.emptyList();
        List<String> missing = new ArrayList<>();
        if (f != null && BoardPrefs.breakStatsOn(tv)) {
            pages = Promo.pages(f, pics.keySet(), missing);
            if (pages.size() < (f.when == Promo.PRE ? 3 : 2)) pages = Collections.emptyList();
        }
        List<ClipFeeds.Clip> clips = Collections.emptyList();
        if (BoardPrefs.breakClipsOn(tv) && !entries.isEmpty()) {
            String day = LocalDate.now().toString();
            if (!day.equals(playedDay)) {
                playedDay = day;
                played.clear();
            }
            Espn.Summary s = board.boardGame() != null && g.id.equals(board.boardGame().id) ? board.lastSummary() : null;
            clips = ClipFeeds.pick(entries, fixture(g, pre, s), played, System.currentTimeMillis(), CLIPS_MAX);
        }
        String comp = BoardLayer.boardComp(g);
        String key = IntroKeys.of(g.slug, comp);
        File m = key == null ? null : music.get(key);
        return new Ready(g, f, new HashMap<>(pics), pages, missing, clips, m, key, comp, shades(g));
    }

    private static void note(String words) {
        Log.i(TAG, words);
    }
}
