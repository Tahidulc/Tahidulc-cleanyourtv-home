package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.JsonReader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Where the line-ups' player photos and flags come from, the TV launcher's own code (moved here from its PlayerPhotos,
 * PremierLeague and GoalWatchService so the launcher, Homefield TV and the phone all run the same): for each player, in
 * this order,
 * <ol>
 * <li>the Premier League's own photo of him this season (the Fantasy Premier League app's public list of players, read
 * once a day and kept as a small file, gives each one's code, which names his photo), when it loads;</li>
 * <li>else TheSportsDB's cut-out (its free key: one lookup at a time through a single queue, 2.1 s apart, SdbGate; his
 * club's players asked first, one lookup for the club, kept on disk three days; else looked up by his name; kept once
 * found, "" for none; again without accents, and by his full name from his Wikipedia article when the name he plays by
 * finds no one; a refusal rests TheSportsDB 20 s, then 40, 80, 160 s at most, and the lookup is asked again after);</li>
 * <li>else the league's photo of him last season;</li>
 * <li>the picture itself fetched (its 350-pixel version), else ESPN's headshot from the line-ups;</li>
 * </ol>
 * and his flag: TheSportsDB's nationality, else ESPN's athlete record's (kept once read). The players are looked up one
 * at a time, home and away in turn, their pictures fetched six at a time, a minute at most for all (fill); and fetched
 * ahead from about eighty minutes before kick-off, a lookup at a time, home and away in turn, waiting out TheSportsDB's
 * rests (prefetch), so the line-ups have them when they come. The clubs are matched by ESPN's id or any of their names
 * (PlClubs: "C Palace" is Crystal Palace). Every host is asked with a generic user agent, Wikipedia's with one that names
 * only the kind of app (it refuses a generic one); nothing about the TV or its owner is sent. Each app hands in how it
 * fetches and keeps a picture (Loader). Off the main thread.
 */
public final class LineupSources {
    private LineupSources() { }

    /** A picture fetched (and kept) for drawing at about px: each app's own cache (the launcher's ScoresTicker.cachedLogo). */
    public interface Loader {
        Bitmap load(Context c, String url, int px);
    }

    /** Homefield TV's and the phone's: fetched once into the disk cache, decoded down to about px (PlayerFaces.picture). */
    public static final Loader DISK = (c, url, px) -> PlayerFaces.picture(c, url, px);

    /** Every host is asked with a generic user agent (Wikipedia's with PlayerFaces.agentFor's: it refuses a generic one). */
    static final String GENERIC = "Mozilla/5.0";

    // ---- the order -------------------------------------------------------------------------------------------------------

    /** A player's cut-out, whole (head and shoulders in the club's shirt), and his nationality as TheSportsDB has it. */
    public static final class Cutout {
        /** The cut-out's address ("" when there is none); null when the lookup failed and may be tried again. */
        public String url;
        public String nation = "";
    }

    /**
     * Where a player's photo is, in the launcher's order: the league's this season (when it loads); TheSportsDB's
     * cut-out, a refused lookup asked once more after retryMs (0: not); the league's last season. Never null.
     */
    public static Cutout find(Context c, String fullName, String club, long retryMs, Loader load) {
        return find(c, fullName, club, null, retryMs, retryMs, load);
    }

    /**
     * The same for a club ESPN's id may name (clubId, or null): a failed lookup asked once more after retryMs, or after
     * TheSportsDB's rest when it refused, when that is no more than maxWaitMs away.
     */
    public static Cutout find(Context c, String fullName, String club, String clubId, long retryMs, long maxWaitMs, Loader load) {
        String full = clubFor(club, clubId);
        Cutout cut = premierLeague(c, fullName, full, load);
        if (cut == null) cut = cutout(c, fullName, club, clubId);
        long wait = Math.max(retryMs, GATE.restLeft(System.currentTimeMillis()));
        if (retryMs > 0 && cut.url == null && wait <= maxWaitMs) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return cut;
            }
            cut = cutout(c, fullName, club, clubId);
        }
        if (cut.url == null || cut.url.isEmpty()) {
            Cutout older = olderPremierLeague(c, fullName, full, load);
            if (older != null) cut = older;
        }
        return cut;
    }

    /** The club's full name when PlClubs knows it (by ESPN's id, else any of its names), else the name as given. */
    public static String clubFor(String club, String clubId) {
        PlClubs.Club k = PlClubs.of(club, clubId);
        return k != null ? k.name : club;
    }

    /** The found cut-out's picture (its 350-pixel version), else ESPN's headshot (300); null for none. */
    public static Bitmap picture(Context c, Cutout found, String espnHeadshot, Loader load) {
        Bitmap b = found == null || found.url == null || found.url.isEmpty() ? null : load.load(c, found.url, 350);
        if (b == null && espnHeadshot != null && !espnHeadshot.isEmpty()) b = load.load(c, espnHeadshot, 300);
        return b;
    }

    /** His flag: TheSportsDB's nationality's, else ESPN's athlete record's (its nation's, else ESPN's own flag); null for none. */
    public static Bitmap flag(Context c, Cutout found, String slug, String athleteId, Loader load) {
        String flag = flagUrl(found == null ? null : found.nation);
        if (flag == null) {
            String[] espn = espnNation(c, slug, athleteId);
            if (espn != null) {
                flag = flagUrl(espn[0]);
                if (flag == null && !espn[1].isEmpty()) flag = espn[1];
            }
        }
        return flag == null ? null : load.load(c, flag, 80);
    }

    /** One player as the line-ups have him, and where his photo and flag land. */
    public static final class Job {
        public String fullName, club, espnHeadshot, slug, athleteId;
        /** ESPN's id for his club, or null. */
        public String clubId;
        /** Run on a picture thread with what was found (either may be null). */
        public Found found;
    }

    public interface Found {
        void found(Bitmap photo, Bitmap flag);
    }

    private static final ThreadFactory LOW = r -> new Thread(() -> {
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        } catch (RuntimeException ignored) {
            // as it is
        }
        r.run();
    }, "lineup-sources");

    /** How long fill takes at most for every player (the launcher's line-up card's minute). */
    public static final long FILL_MS = 60_000L;
    /** A failed lookup asked once more after this (or TheSportsDB's rest, when it refused), as the line-ups are made. */
    public static final long RETRY_MS = 2_000L;
    /** What fill keeps for the pictures themselves after its last lookup. */
    static final long FILL_MARGIN_MS = 8_000L;
    /** Ahead of time, each player's lookup is asked at most this many times, all of them within PREFETCH_MS. */
    public static final int PREFETCH_TRIES = 4;
    /** How long the photos are fetched ahead at most (they start about eighty minutes before kick-off). */
    public static final long PREFETCH_MS = 45 * 60_000L;

    /**
     * Pure: the order the players are looked up in: home and away in turn (home's first half, then away's, as the
     * launcher splits the list in two), so one side's slow lookups cannot leave the other with no photos at all.
     */
    public static <T> List<T> turns(List<T> all) {
        List<T> out = new ArrayList<>();
        int half = all.size() / 2;
        for (int i = 0; i < half || half + i < all.size(); i++) {
            if (i < half) out.add(all.get(i));
            if (half + i < all.size()) out.add(all.get(half + i));
        }
        return out;
    }

    /**
     * Pure: the order the players are looked up in when each says his side (side): the sides in turn, a player of each,
     * in the order they first come, so one side never gets all its photos before the other gets any; with one side or
     * none named, the list's halves in turn (turns).
     */
    public static <T> List<T> interleave(List<T> all, java.util.function.Function<T, String> side) {
        Map<String, List<T>> sides = new java.util.LinkedHashMap<>();
        for (T t : all) {
            String s = side.apply(t);
            String k = s == null ? "" : PlClubs.fullName(s);
            List<T> l = sides.get(k);
            if (l == null) sides.put(k, l = new ArrayList<>());
            l.add(t);
        }
        if (sides.size() < 2 || sides.containsKey("")) return turns(all);
        List<T> out = new ArrayList<>();
        for (int i = 0; out.size() < all.size(); i++) {
            for (List<T> l : sides.values()) if (i < l.size()) out.add(l.get(i));
        }
        return out;
    }

    /** The jobs in turn by their clubs (interleave). */
    static List<Job> inTurn(List<Job> jobs) {
        return interleave(jobs, j -> j.club);
    }

    /**
     * Every player's photo and flag, as the launcher's line-up card fetches them: the lookups one at a time in turns, the
     * pictures six at a time, a minute at most in all; returns once done (or the minute is up). Off the main thread.
     */
    public static void fill(Context c, List<Job> jobs, Loader load) {
        ExecutorService pool = Executors.newFixedThreadPool(6, LOW);
        long until = System.currentTimeMillis() + FILL_MS;
        try {
            for (Job j : inTurn(jobs)) {
                long now = System.currentTimeMillis();
                if (now > until) break;
                // TheSportsDB resting after a refusal: its lookup asked again once the rest is over, when that is in
                // good time (find), else the other sources.
                long left = until - now - FILL_MARGIN_MS;
                Cutout found = find(c, j.fullName, j.club, j.clubId, RETRY_MS, Math.max(0, left), load);
                pool.execute(() -> {
                    Bitmap photo = null, flag = null;
                    try {
                        photo = picture(c, found, j.espnHeadshot, load);
                        flag = flag(c, found, j.slug, j.athleteId, load);
                    } catch (RuntimeException | OutOfMemoryError ignored) {
                        // without
                    }
                    if (j.found != null) j.found.found(photo, flag);
                });
            }
        } finally {
            pool.shutdown();
            try {
                pool.awaitTermination(Math.max(1, until - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            pool.shutdownNow();
        }
    }

    /** Games whose players' photos are fetched (or being fetched) ahead of time. */
    private static final Set<String> PREFETCHED = ConcurrentHashMap.newKeySet();
    private static final ExecutorService PREFETCH = Executors.newSingleThreadExecutor(LOW);

    /** Pure: whether a game's photos are fetched ahead now: line-ups out, kick-off within eighty minutes, not started. */
    public static boolean prefetchDue(long untilKickoff) {
        return untilKickoff > 0 && untilKickoff <= 80 * 60_000L;
    }

    /**
     * The players' photos fetched as soon as a game's line-ups are out (about an hour before kick-off), a lookup at a
     * time at TheSportsDB's pace, home and away in turn, a refused one asked again once its rest is over, so the line-ups
     * have them all at once (the launcher's prefetchLineups). Once a game; queued on one thread.
     */
    public static void prefetch(Context c, String gameId, List<Job> jobs, Loader load) {
        if (gameId == null || jobs == null || jobs.isEmpty() || !PREFETCHED.add(gameId)) return;
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        PREFETCH.execute(() -> prefetchNow(app, jobs, load));
    }

    /**
     * The same, here and now (the launcher's own prefetch thread): home and away in turn, each player's lookup asked
     * again (PREFETCH_TRIES) after TheSportsDB's rest when it refused, for PREFETCH_MS at most. Off the main thread.
     */
    public static void prefetchNow(Context app, List<Job> jobs, Loader load) {
        long until = System.currentTimeMillis() + PREFETCH_MS;
        for (Job j : inTurn(jobs)) {
            String club = clubFor(j.club, j.clubId);
            Cutout pl = premierLeague(app, j.fullName, club, load);
            if (pl != null) continue;   // its picture loaded (kept) as it was found
            Cutout cut = cutout(app, j.fullName, j.club, j.clubId);
            for (int tries = 1; cut.url == null && tries < PREFETCH_TRIES; tries++) {
                long wait = retryWait(GATE.restLeft(System.currentTimeMillis()));
                if (System.currentTimeMillis() + wait > until) break;
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                cut = cutout(app, j.fullName, j.club, j.clubId);
            }
            if (cut.url != null && !cut.url.isEmpty()) {
                load.load(app, cut.url, 350);   // the picture itself into the cache too
            } else {
                olderPremierLeague(app, j.fullName, club, load);
            }
        }
    }

    /** Pure: how long before a failed lookup is asked again ahead of time: TheSportsDB's rest, else a moment. */
    static long retryWait(long restLeft) {
        return Math.max(restLeft, RETRY_MS);
    }

    /** A job for a player by name at his club (the launcher's line-ups' rows). */
    public static Job job(String fullName, String club, String espnHeadshot, String slug, String athleteId) {
        return job(fullName, club, null, espnHeadshot, slug, athleteId);
    }

    /** The same with ESPN's id for his club (or null). */
    public static Job job(String fullName, String club, String clubId, String espnHeadshot, String slug, String athleteId) {
        Job j = new Job();
        j.clubId = clubId;
        j.fullName = fullName;
        j.club = club;
        j.espnHeadshot = espnHeadshot;
        j.slug = slug;
        j.athleteId = athleteId;
        return j;
    }

    /** Forgotten (the tests). */
    static void forgetPrefetched() {
        PREFETCHED.clear();
    }

    // ---- the Premier League's own photos ------------------------------------------------------------------------------

    private static final String PL_LIST = "https://fantasy.premierleague.com/api/bootstrap-static/";
    private static final String PL_PHOTO = "https://resources.premierleague.com/premierleague25/photos/players/110x140/%s.png";
    private static final long PL_KEEP_MS = 24 * 3_600_000L;

    /** Each player: {code, club, first names, surnames, the name the app shows}. */
    private static List<String[]> plPlayers;
    private static long plReadAt;

    /** A Premier League player's own photo this season, once it has loaded (one just signed may have none yet); else null. */
    public static Cutout premierLeague(Context c, String fullName, String club, Loader load) {
        return loaded(c, premierLeaguePhoto(c, fullName, club), load);
    }

    /** Last season's photo from the league, for a player with none this season and none at TheSportsDB; or null. */
    public static Cutout olderPremierLeague(Context c, String fullName, String club, Loader load) {
        return loaded(c, olderPhoto(premierLeaguePhoto(c, fullName, club)), load);
    }

    private static Cutout loaded(Context c, String url, Loader load) {
        if (url == null) return null;
        Cutout cut = new Cutout();
        cut.url = url;
        cut.nation = "";
        return load.load(c, url, 350) != null ? cut : null;
    }

    /** His photo's address, when he is a Premier League player (at that club, when it is given); null otherwise. */
    public static synchronized String premierLeaguePhoto(Context c, String fullName, String club) {
        if (fullName == null || fullName.trim().isEmpty()) return null;
        List<String[]> all = plPlayers(c);
        if (all == null || all.isEmpty()) return null;
        return plMatch(all, fullName, club);
    }

    /** Pure: the photo's address for a name at a club among the league's players; null for none. */
    static String plMatch(List<String[]> all, String fullName, String club) {
        String[] want = plPlain(fullName).split(" ");
        String first = want[0], last = want[want.length - 1];
        boolean atClub = club != null && !club.isEmpty();
        List<String[]> sameSurname = new ArrayList<>(), named = new ArrayList<>();
        for (String[] p : all) {
            if (atClub && !sameClub(p[1], club)) continue;
            String[] firsts = plPlain(p[2]).split(" "), seconds = plPlain(p[3]).split(" "), shown = plPlain(p[4]).split(" ");
            // The name the app shows is one of his names (Fatawu for "Fatawu Issahaku", Tanaka for "Ao Tanaka").
            if (java.util.Arrays.asList(want).contains(plPlain(p[4]))) named.add(p);
            // The surname: his last name, any of his surnames (Diogo Dalot Teixeira), or the name the app shows (Dalot).
            boolean surname = seconds[seconds.length - 1].equals(last) || shown[shown.length - 1].equals(last);
            for (String s : seconds) surname |= s.equals(last);
            if (!surname) continue;
            // The first name too, when both have one: Bruno for Bruno Borges, or the same initial.
            boolean firstName = want.length == 1 || firsts[0].isEmpty() || firsts[0].equals(first)
                    || firsts[0].charAt(0) == first.charAt(0) || plPlain(p[4]).equals(plPlain(fullName));
            if (firstName) return String.format(Locale.ROOT, PL_PHOTO, p[0]);
            sameSurname.add(p);
        }
        // At his club, the only one by that surname ("Chema" Andrés is José María), or the only one by the name shown.
        if (atClub && sameSurname.size() == 1) return String.format(Locale.ROOT, PL_PHOTO, sameSurname.get(0)[0]);
        if ((atClub || want.length == 1) && named.size() == 1) return String.format(Locale.ROOT, PL_PHOTO, named.get(0)[0]);
        return null;
    }

    /** Last season's photo for the same player (square, on the league's older address); null for null. */
    public static String olderPhoto(String photo) {
        if (photo == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/(\\d+)\\.png$").matcher(photo);
        return m.find() ? "https://resources.premierleague.com/premierleague/photos/players/250x250/p" + m.group(1) + ".png" : null;
    }

    /** The list: kept in memory, else from its file when under a day old, else read again. */
    private static List<String[]> plPlayers(Context c) {
        long now = System.currentTimeMillis();
        if (plPlayers != null && now - plReadAt < PL_KEEP_MS) return plPlayers;
        File file = new File(c.getCacheDir(), "premier_league_players.tsv");
        if (file.isFile() && now - file.lastModified() < PL_KEEP_MS) {
            List<String[]> kept = plLoad(file);
            if (!kept.isEmpty()) {
                plPlayers = kept;
                plReadAt = file.lastModified();
                return plPlayers;
            }
        }
        List<String[]> read = plRead();
        if (read != null && !read.isEmpty()) {
            plPlayers = read;
            plReadAt = now;
            plSave(file, read);
        } else if (plPlayers == null && file.isFile()) {
            plPlayers = plLoad(file);   // offline: an older list is better than none
            plReadAt = now - PL_KEEP_MS + 30 * 60_000L;
        }
        return plPlayers;
    }

    /** The app's list, read as it streams in (it is large): the clubs, then each player. */
    private static List<String[]> plRead() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(PL_LIST).openConnection();
            conn.setRequestProperty("User-Agent", GENERIC);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(20000);
            Map<String, String> clubs = new HashMap<>();
            List<String[]> raw = new ArrayList<>();
            try (InputStream in = conn.getInputStream();
                 JsonReader r = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                r.beginObject();
                while (r.hasNext()) {
                    String name = r.nextName();
                    if ("teams".equals(name)) {
                        r.beginArray();
                        while (r.hasNext()) {
                            String id = null, club = null;
                            r.beginObject();
                            while (r.hasNext()) {
                                String k = r.nextName();
                                if ("id".equals(k)) id = r.nextString();
                                else if ("name".equals(k)) club = r.nextString();
                                else r.skipValue();
                            }
                            r.endObject();
                            if (id != null && club != null) clubs.put(id, PlClubs.fullName(club));
                        }
                        r.endArray();
                    } else if ("elements".equals(name)) {
                        r.beginArray();
                        while (r.hasNext()) {
                            String[] p = new String[5];
                            r.beginObject();
                            while (r.hasNext()) {
                                String k = r.nextName();
                                switch (k) {
                                    case "code": p[0] = r.nextString(); break;
                                    case "team": p[1] = r.nextString(); break;
                                    case "first_name": p[2] = r.nextString(); break;
                                    case "second_name": p[3] = r.nextString(); break;
                                    case "web_name": p[4] = r.nextString(); break;
                                    default: r.skipValue();
                                }
                            }
                            r.endObject();
                            if (p[0] != null && p[3] != null) raw.add(p);
                        }
                        r.endArray();
                    } else {
                        r.skipValue();
                    }
                }
                r.endObject();
            }
            for (String[] p : raw) {
                p[1] = clubs.containsKey(p[1]) ? clubs.get(p[1]) : "";
                if (p[2] == null) p[2] = "";
                if (p[4] == null) p[4] = p[3];
            }
            return raw;
        } catch (Exception e) {
            android.util.Log.w("Photos", "Premier League list: " + e);
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void plSave(File file, List<String[]> list) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            for (String[] p : list) w.write(String.join("\t", p) + "\n");
        } catch (Exception ignored) {
            // kept in memory only
        }
    }

    private static List<String[]> plLoad(File file) {
        List<String[]> out = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String[] p = line.split("\t", -1);
                if (p.length == 5) out.add(p);
            }
        } catch (Exception ignored) {
            // read again instead
        }
        return out;
    }

    /** Lower case, no accents, letters and spaces only: "Groß" is "gross", "B.Fernandes" is "b fernandes". */
    private static String plPlain(String s) {
        String t = (s == null ? "" : s).replace("ß", "ss").replace("ø", "o").replace("Ø", "O").replace("æ", "ae")
                .replace("œ", "oe").replace("ł", "l").replace("đ", "d").replace("Đ", "D").replace("ı", "i");
        String n = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    // ---- TheSportsDB's cut-outs -----------------------------------------------------------------------------------------

    /**
     * Where the whole cut-out is (its 350-pixel version) and the player's nationality; looked up once a name and kept
     * ("" for none); a null url when the lookup failed. Off the main thread.
     */
    public static Cutout cutout(Context ctx, String fullName, String team) {
        return cutout(ctx, fullName, team, null);
    }

    /** The same, his club's players asked first (one lookup for the club: teamPlayers); teamId: ESPN's id for it, or null. */
    public static Cutout cutout(Context ctx, String fullName, String team, String teamId) {
        Cutout out = new Cutout();
        if (fullName == null || fullName.isEmpty()) return out;
        // "4": a miss is now asked again by the player's full name, so the old misses are asked again.
        SharedPreferences cache = ctx.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE);
        String kept = cache.getString(fullName, null);
        if (kept == null) {
            // A cut-out found before (the earlier store) is kept as it is: only its misses are asked again.
            String earlier = ctx.getSharedPreferences("player_cutouts3", Context.MODE_PRIVATE).getString(fullName, null);
            if (earlier != null && !earlier.startsWith("\t") && !earlier.isEmpty()) {
                kept = earlier;
                cache.edit().putString(fullName, kept).apply();
            }
        }
        if (kept == null) {
            // His club's players, asked once for all of them (kept three days): no lookup of his own when he is there.
            String[] found = inTeam(teamPlayers(ctx, team, teamId), fullName);
            boolean inClub = found != null;
            // The name without accents first ("Diego Gómez" once came back "not found", a refusal its servers then kept
            // for that address, which rested TheSportsDB): it finds him just the same; else the name as written.
            String ascii = java.text.Normalizer.normalize(fullName, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
            if (found == null) found = lookUpWhole(ascii, team);
            if ((found == null || found[0].isEmpty()) && !ascii.equals(fullName) && !cooling()) {
                String[] written = lookUpWhole(fullName, team);
                if (written != null && (found == null || !written[0].isEmpty())) found = written;
            }
            // No cut-out under the name he plays by ("Pedri" finds Pedrinho first: the free key returns only the top
            // match or two): asked again by his full name from his Wikipedia article ("Pedro González López").
            if (!inClub && found != null && found[0].isEmpty() && !cooling()) {
                String full = registeredName(ctx, fullName);
                if (full != null) {
                    String[] again = lookUpWhole(full, team);
                    if (again != null && !again[0].isEmpty()) found = again;
                }
            }
            if (found == null) return out;   // the lookup failed: try again another time
            kept = found[0] + "\t" + found[1];
            cache.edit().putString(fullName, kept).apply();
        }
        String[] parts = kept.split("\t", -1);
        out.url = parts[0];
        out.nation = parts.length > 1 ? parts[1] : "";
        return out;
    }

    /** {cut-out url ("" for none), nationality} for the best match (same club first); null on failure. */
    private static String[] lookUpWhole(String name, String team) {
        if (cooling()) return null;
        try {
            return bestCutout(new JSONObject(get("https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p="
                    + URLEncoder.encode(name, "UTF-8"))), name, team);
        } catch (Exception e) {
            // A refusal ("not found" or "too many" for a while once a TV has asked a lot) rests TheSportsDB (get): the
            // lookup is asked again after the rest, the photos meanwhile from elsewhere (the league's, ESPN's).
            android.util.Log.w("Photos", "lookup failed: " + e);
            return null;
        }
    }

    // ---- TheSportsDB's players of a club, asked once for all of them -----------------------------------------------------

    /** How long a club's players are kept before they are asked for again. */
    static final long TEAM_KEEP_MS = 3 * 24 * 3_600_000L;
    /** A club whose players could not be had is not asked for again for this long (its players are looked up one by one). */
    static final long TEAM_AGAIN_MS = 10 * 60_000L;
    private static final Map<String, Long> TEAM_FAILED = new ConcurrentHashMap<>();

    /**
     * TheSportsDB's players of a club ({name, cut-out url or "", nationality} each; its free key gives ten a club), in one
     * lookup, kept on disk three days; null when the club is not known there or they cannot be had now.
     */
    public static List<String[]> teamPlayers(Context ctx, String club, String clubId) {
        String id = sportsDbTeam(ctx, club, clubId);
        if (id == null || id.isEmpty()) return null;
        SharedPreferences cache = ctx.getSharedPreferences("sportsdb_teams", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        String kept = cache.getString(id, null);
        List<String[]> players = kept == null ? null : unpackTeam(kept, now, TEAM_KEEP_MS);
        if (players != null) return players;
        Long failed = TEAM_FAILED.get(id);
        if (failed != null && now - failed < TEAM_AGAIN_MS || cooling()) return null;
        try {
            players = teamRoster(new JSONObject(get("https://www.thesportsdb.com/api/v1/json/123/lookup_all_players.php?id=" + id)));
        } catch (Exception e) {
            TEAM_FAILED.put(id, now);
            return null;
        }
        cache.edit().putString(id, packTeam(players, now)).apply();
        return players;
    }

    /** TheSportsDB's id for a club: PlClubs' for the Premier League's, else asked once by its name (kept; "" for none). */
    static String sportsDbTeam(Context ctx, String club, String clubId) {
        PlClubs.Club k = PlClubs.of(club, clubId);
        if (k != null) return k.sportsDbId;
        if (club == null || club.trim().isEmpty()) return null;
        SharedPreferences cache = ctx.getSharedPreferences("sportsdb_team_ids", Context.MODE_PRIVATE);
        String key = PlClubs.key(club) + "|" + (clubId == null ? "" : clubId);
        String kept = cache.getString(key, null);
        if (kept != null) return kept;
        if (cooling()) return null;
        try {
            String id = pickTeam(new JSONObject(get("https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t="
                    + URLEncoder.encode(club.trim(), "UTF-8"))), club, clubId);
            cache.edit().putString(key, id).apply();
            return id;
        } catch (Exception e) {
            return null;
        }
    }

    /** Pure: the football club's id in TheSportsDB's team search: ESPN's id the same, else the same club by name; "" for none. */
    static String pickTeam(JSONObject root, String club, String clubId) {
        JSONArray teams = root.optJSONArray("teams");
        String byName = "";
        for (int i = 0; teams != null && i < teams.length(); i++) {
            JSONObject t = teams.optJSONObject(i);
            if (t == null || !"Soccer".equalsIgnoreCase(t.optString("strSport"))) continue;
            if ("Female".equalsIgnoreCase(t.optString("strGender"))) continue;
            String id = t.optString("idTeam", "");
            if (clubId != null && !clubId.isEmpty() && clubId.equals(t.optString("idESPN"))) return id;
            if (byName.isEmpty() && sameClub(t.optString("strTeam", ""), club)) byName = id;
        }
        return byName;
    }

    /** Pure: {name, cut-out url ("" for none), nationality} for each footballer in TheSportsDB's club's players. */
    static List<String[]> teamRoster(JSONObject root) {
        List<String[]> out = new ArrayList<>();
        JSONArray players = root.optJSONArray("player");
        for (int i = 0; players != null && i < players.length(); i++) {
            JSONObject p = players.optJSONObject(i);
            if (p == null || !"Soccer".equalsIgnoreCase(p.optString("strSport", "Soccer"))) continue;
            String name = p.optString("strPlayer", "");
            if (name.isEmpty() || "null".equals(name)) continue;
            String img = p.optString("strCutout", ""), nation = p.optString("strNationality", "");
            if ("null".equals(img)) img = "";
            if ("null".equals(nation)) nation = "";
            out.add(new String[]{clean(name), img.isEmpty() ? "" : clean(img) + "/medium", clean(nation)});
        }
        return out;
    }

    private static String clean(String s) {
        return s.replace('\t', ' ').replace('\n', ' ');
    }

    /** Pure: {cut-out url, nationality} for the one player of a club's players by that name; null for none or two. */
    static String[] inTeam(List<String[]> players, String name) {
        if (players == null || name == null || name.isEmpty()) return null;
        String[] hit = null;
        int hits = 0;
        for (String[] p : players) {
            if (plain(p[0]).equals(plain(name))) return new String[]{p[1], p[2]};
            if (sameName(name, p[0])) {
                hit = p;
                hits++;
            }
        }
        return hits == 1 ? new String[]{hit[1], hit[2]} : null;
    }

    /** Pure: a club's players as kept (the time they were asked for, then a line each). */
    static String packTeam(List<String[]> players, long at) {
        StringBuilder b = new StringBuilder().append(at);
        for (String[] p : players) b.append('\n').append(p[0]).append('\t').append(p[1]).append('\t').append(p[2]);
        return b.toString();
    }

    /** Pure: a club's players as kept, or null when kept longer than keepMs (or unreadable). */
    static List<String[]> unpackTeam(String kept, long now, long keepMs) {
        String[] lines = kept.split("\n", -1);
        long at;
        try {
            at = Long.parseLong(lines[0]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (now - at > keepMs || now < at) return null;
        List<String[]> out = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String[] p = lines[i].split("\t", -1);
            if (p.length == 3) out.add(p);
        }
        return out;
    }

    /** Pure: {cut-out url ("" for none), nationality} of the best match in TheSportsDB's answer (same club first). */
    static String[] bestCutout(JSONObject root, String name, String team) throws org.json.JSONException {
        JSONArray players = root.optJSONArray("player");
        String[] best = {"", ""};
        for (int i = 0; players != null && i < players.length(); i++) {
            JSONObject p = players.getJSONObject(i);
            if (!"Soccer".equalsIgnoreCase(p.optString("strSport"))) continue;
            String img = p.optString("strCutout", "");
            if ("null".equals(img)) img = "";
            boolean sameClub = sameClub(p.optString("strTeam", ""), team);
            // Only him: the same club, or the same name ("Ben White" also finds Benjamin Whiteman).
            if (!sameClub && !sameName(name, p.optString("strPlayer", ""))) continue;
            String nation = p.optString("strNationality", "");
            if ("null".equals(nation)) nation = "";
            if (best[0].isEmpty() || sameClub) best = new String[]{img.isEmpty() ? "" : img + "/medium", nation};
            if (sameClub) break;
        }
        return best;
    }

    /**
     * A player's full name, from the first words of his English Wikipedia article ("Pedro González López (born …),
     * known as Pedri"): only the name, to ask TheSportsDB again. Kept once found ("" for none); null on failure.
     */
    public static String registeredName(Context ctx, String name) {
        SharedPreferences cache = ctx.getSharedPreferences("player_fullnames", Context.MODE_PRIVATE);
        String kept = cache.getString(name, null);
        if (kept != null) return kept.isEmpty() ? null : kept;
        String found = "";
        try {
            String title = name.trim().replace(' ', '_');
            for (String t : new String[]{title + "_(footballer)", title}) {
                JSONObject page;
                try {
                    page = new JSONObject(getWiki("https://en.wikipedia.org/api/rest_v1/page/summary/"
                            + URLEncoder.encode(t, "UTF-8").replace("+", "_")));
                } catch (java.io.FileNotFoundException missing) {
                    continue;
                }
                String about = (page.optString("description", "") + " " + page.optString("extract", "")).toLowerCase(Locale.ROOT);
                if (!about.contains("footballer") && !about.contains("football player")) continue;
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^([^(,;]{3,60}?)(?:\\s*[(,]|\\s+(?:is|was)\\s+an?\\s)").matcher(page.optString("extract", ""));
                if (m.find()) {
                    String n = m.group(1).trim();
                    if (n.contains(" ") && !n.equalsIgnoreCase(name)) found = n;
                }
                break;
            }
        } catch (Exception e) {
            return null;
        }
        cache.edit().putString(name, found).apply();
        return found.isEmpty() ? null : found;
    }

    // ---- ESPN's nationality and the flags -----------------------------------------------------------------------------

    /**
     * {nationality, ESPN's flag picture} for an ESPN player (its athlete record), looked up once and kept ("" for
     * none); null when ESPN cannot be asked. Off the main thread.
     */
    public static String[] espnNation(Context ctx, String slug, String athleteId) {
        if (athleteId == null || athleteId.isEmpty()) return null;
        SharedPreferences cache = ctx.getSharedPreferences("espn_nations", Context.MODE_PRIVATE);
        String kept = cache.getString(athleteId, null);
        if (kept == null) {
            try {
                JSONObject a = new JSONObject(get("https://sports.core.api.espn.com/v2/sports/soccer/leagues/"
                        + (slug == null || slug.isEmpty() ? "eng.1" : slug) + "/athletes/" + athleteId + "?lang=en&region=gb"));
                String nation = a.optString("citizenship", "");
                JSONObject flag = a.optJSONObject("flag");
                kept = nation + "\t" + (flag == null ? "" : flag.optString("href", ""));
                cache.edit().putString(athleteId, kept).apply();
            } catch (Exception e) {
                return null;
            }
        }
        String[] parts = kept.split("\t", -1);
        return new String[]{parts[0], parts.length > 1 ? parts[1] : ""};
    }

    private static final Map<String, String> NATIONS = new HashMap<>();

    static {
        String[] pairs = {"England:gb-eng", "Scotland:gb-sct", "Wales:gb-wls", "Northern Ireland:gb-nir",
                "Republic of Ireland:ie", "Ireland:ie", "France:fr", "Spain:es", "Portugal:pt", "Italy:it", "Germany:de",
                "Netherlands:nl", "Belgium:be", "Brazil:br", "Argentina:ar", "Uruguay:uy", "Colombia:co", "Ecuador:ec",
                "Paraguay:py", "Chile:cl", "Peru:pe", "Venezuela:ve", "Mexico:mx", "United States:us", "USA:us",
                "Canada:ca", "Jamaica:jm", "Croatia:hr", "Serbia:rs", "Slovenia:si", "Slovakia:sk", "Czech Republic:cz",
                "Czechia:cz", "Poland:pl", "Hungary:hu", "Austria:at", "Switzerland:ch", "Denmark:dk", "Sweden:se",
                "Norway:no", "Finland:fi", "Iceland:is", "Ukraine:ua", "Russia:ru", "Georgia:ge", "Armenia:am",
                "Greece:gr", "Turkey:tr", "Türkiye:tr", "Albania:al", "Kosovo:xk", "North Macedonia:mk",
                "Bosnia and Herzegovina:ba", "Montenegro:me", "Romania:ro", "Bulgaria:bg", "Cyprus:cy", "Israel:il",
                "Morocco:ma", "Algeria:dz", "Tunisia:tn", "Egypt:eg", "Senegal:sn", "Mali:ml", "Ivory Coast:ci",
                "Côte d'Ivoire:ci", "Ghana:gh", "Nigeria:ng", "Cameroon:cm", "Gabon:ga", "Guinea:gn", "Burkina Faso:bf",
                "DR Congo:cd", "Congo:cg", "Zambia:zm", "Zimbabwe:zw", "South Africa:za", "Kenya:ke", "Angola:ao",
                "Cape Verde:cv", "Gambia:gm", "Benin:bj", "Togo:tg", "Mozambique:mz", "Japan:jp", "South Korea:kr",
                "Korea Republic:kr", "China:cn", "Australia:au", "New Zealand:nz", "Iran:ir", "Saudi Arabia:sa",
                "Qatar:qa", "Uzbekistan:uz", "Costa Rica:cr", "Honduras:hn", "Panama:pa", "Haiti:ht", "Suriname:sr",
                "Curaçao:cw", "Luxembourg:lu", "Estonia:ee", "Latvia:lv", "Lithuania:lt", "Belarus:by", "Moldova:md",
                "Malta:mt", "The Netherlands:nl", "Holland:nl", "Faroe Islands:fo", "Grenada:gd", "Trinidad and Tobago:tt", "Bolivia:bo", "Guinea-Bissau:gw",
                "Equatorial Guinea:gq", "Sierra Leone:sl", "Liberia:lr", "Libya:ly", "Sudan:sd", "Uganda:ug",
                "Tanzania:tz", "Madagascar:mg", "Comoros:km", "Mauritania:mr", "Burundi:bi", "Rwanda:rw", "Iraq:iq",
                "Jordan:jo", "Syria:sy", "Lebanon:lb", "Philippines:ph", "Indonesia:id", "Thailand:th", "Vietnam:vn",
                "India:in"};
        for (String pair : pairs) {
            int at = pair.lastIndexOf(':');
            NATIONS.put(pair.substring(0, at).toLowerCase(Locale.ROOT), pair.substring(at + 1));
        }
    }

    /** A country's flag, small (flagcdn's 80-pixel PNG); null for a country it does not know. */
    public static String flagUrl(String nation) {
        if (nation == null || nation.isEmpty()) return null;
        String code = NATIONS.get(nation.trim().toLowerCase(Locale.ROOT));
        return code == null ? null : "https://flagcdn.com/w80/" + code + ".png";
    }

    // ---- names and clubs ------------------------------------------------------------------------------------------------

    /** The same player's name: the same surname, and the same first name or its first letter (accents aside). */
    public static boolean sameName(String a, String b) {
        String[] x = plain(a).split(" "), y = plain(b).split(" ");
        if (x.length == 0 || y.length == 0 || x[0].isEmpty() || y[0].isEmpty()) return false;
        if (!x[x.length - 1].equals(y[y.length - 1])) return false;
        if (x.length == 1 || y.length == 1) return true;
        return x[0].equals(y[0]) || x[0].charAt(0) == y[0].charAt(0) && (x[0].length() <= 2 || y[0].length() <= 2
                || x[0].startsWith(y[0]) || y[0].startsWith(x[0]));
    }

    /**
     * One club named two ways: TheSportsDB's "Brighton and Hove Albion" for ESPN's "Brighton & Hove Albion", with or
     * without "FC" or "AFC".
     */
    public static boolean sameClub(String theirs, String ours) {
        if (theirs == null || ours == null || theirs.isEmpty() || ours.isEmpty()) return false;
        // Both Premier League clubs by any of their names ("C Palace", "Man Utd", "Nott'm Forest", "Spurs"): known.
        if (PlClubs.known(theirs, ours)) return PlClubs.same(theirs, ours);
        String a = club(PlClubs.fullName(theirs)), b = club(PlClubs.fullName(ours));
        return !a.isEmpty() && !b.isEmpty() && (a.contains(b) || b.contains(a));
    }

    private static String club(String s) {
        return (" " + plain(s.replace("&", " and ")) + " ").replaceAll(" (a?fc|cf|sc) ", " ").trim();
    }

    public static String plain(String s) {
        // Letters that do not come apart into a plain one and a mark: Groß is Gross, Højlund Hojlund.
        String t = (s == null ? "" : s).replace("ß", "ss").replace("ø", "o").replace("Ø", "O").replace("æ", "ae")
                .replace("Æ", "Ae").replace("œ", "oe").replace("ł", "l").replace("Ł", "L").replace("đ", "d").replace("Đ", "D").replace("ı", "i");
        String n = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    // ---- asking ---------------------------------------------------------------------------------------------------------

    /** TheSportsDB's queue: every lookup of the three apps' line-ups, coming-up and goal photos goes through it. */
    static final SdbGate GATE = new SdbGate();
    /** The queue's turn, taken in the order asked. */
    private static final java.util.concurrent.locks.ReentrantLock TURN = new java.util.concurrent.locks.ReentrantLock(true);

    /** Whether TheSportsDB is being rested after refusing (its lookups fail at once meanwhile: see get). */
    public static boolean cooling() {
        return GATE.restLeft(System.currentTimeMillis()) > 0;
    }

    /** Waits for TheSportsDB's turn in the queue (GATE.GAP_MS after the last); refused at once while it is rested. */
    private static void turn() throws java.io.IOException {
        TURN.lock();
        try {
            long now = System.currentTimeMillis();
            if (GATE.restLeft(now) > 0) throw new java.io.IOException("TheSportsDB resting");
            long wait = GATE.waitFor(now);
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException("interrupted");
                }
            }
            GATE.sent(System.currentTimeMillis());
        } finally {
            TURN.unlock();
        }
    }

    /** Pure: whether TheSportsDB's answer is a refusal: "not found", "too many", forbidden, or a server's error. */
    static boolean refusal(int code) {
        return code == 404 || code == 429 || code == 403 || code >= 500;
    }

    /** A body, TheSportsDB's through its queue (the launcher's other photo lookups ask through this too). */
    public static String get(String url) throws Exception {
        boolean sdb = url.contains("thesportsdb.com/api/");
        if (sdb) turn();
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setRequestProperty("User-Agent", GENERIC);
        try {
            int code = conn.getResponseCode();
            if (sdb && refusal(code)) {
                long rest = GATE.refused(System.currentTimeMillis());
                android.util.Log.w("Photos", "TheSportsDB refused (" + code + "): resting " + rest / 1000 + " s");
                throw new java.io.FileNotFoundException("HTTP " + code);
            }
            String body;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0 && out.size() < 512 * 1024) out.write(buf, 0, n);
                body = out.toString("UTF-8");
            }
            if (sdb) {
                // An answer that is not its JSON (a page in its place): refused as well.
                if (!body.trim().startsWith("{")) {
                    GATE.refused(System.currentTimeMillis());
                    throw new java.io.IOException("TheSportsDB answered no JSON");
                }
                GATE.answered();
            }
            return body;
        } finally {
            conn.disconnect();
        }
    }

    private static String getWiki(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestProperty("User-Agent", PlayerFaces.agentFor(url));
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < 1024 * 1024) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    // ---- Homefield TV's and the phone's line-ups --------------------------------------------------------------------------

    /**
     * Pure: the jobs for line-ups as Homefield TV and the phone read them (both elevens, home's then away's, each line as
     * the bar has it), each player's photo and flag put on him as found (marked a cut-out, drawn whole as the launcher's).
     */
    public static List<Job> jobs(LineupsBar.Data d, String slug) {
        return jobs(d, slug, null, null);
    }

    /** The same, with ESPN's ids for the clubs (either may be null), so they are matched by id first. */
    public static List<Job> jobs(LineupsBar.Data d, String slug, String homeId, String awayId) {
        List<Job> out = new ArrayList<>();
        if (d == null) return out;
        for (LineupsBar.Team t : new LineupsBar.Team[]{d.home, d.away}) {
            if (t == null) continue;
            String clubId = t == d.home ? homeId : awayId;
            for (List<LineupsBar.Player> line : t.lines) {
                for (LineupsBar.Player p : line) {
                    Job j = new Job();
                    j.fullName = p.fullName != null && !p.fullName.isEmpty() ? p.fullName : p.name;
                    j.club = t.name;
                    j.clubId = clubId;
                    j.espnHeadshot = PlayerFaces.espnUrl(p.espnId);
                    j.slug = slug;
                    j.athleteId = p.espnId;
                    j.found = (photo, flag) -> {
                        if (photo != null) {
                            p.cutout = true;
                            p.photo = photo;
                        }
                        if (flag != null) p.flag = flag;
                    };
                    out.add(j);
                }
            }
        }
        return out;
    }
}
