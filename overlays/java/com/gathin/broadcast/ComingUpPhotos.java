package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Coming up's real photos (ComingUp.Panel's homePhoto and awayPhoto), the same on Homefield TV and the phone, for every
 * sport: a team's best-known player (its top scorer this season, its best-paid star, its most experienced quarterback, from
 * the team's ESPN roster), else the person himself (a tennis player, a fighter, a race's two leading drivers). Each is
 * looked for in his sport's order (order) and the first picture that loads is his:
 * <ul>
 * <li>football: the line-ups' own order (LineupSources): the Premier League's photo this season, TheSportsDB's cut-out,
 * the league's photo last season, then ESPN's headshot; the next-best player when the first has none;</li>
 * <li>the NBA and the NFL: ESPN's headshot from the roster, else TheSportsDB's;</li>
 * <li>tennis, fights, Formula 1: the feed's own photos (ESPN's headshot, formula1.com's driver), ESPN's headshot by his
 * id, else TheSportsDB's cut-out;</li>
 * </ul>
 * and only when none of them has one, the side's kit silhouette (a race's own mark). Looked for as the panels are made
 * (prefetch), one side at a time on a background thread of its own, the first panels first; each picture fetched once to
 * the disk cache and decoded small (PX) and kept in memory, so it shows the moment it is in (pics); each answer kept for
 * days (a miss for hours). The lookups are pure but for the world, handed in (World), so the tests run without one.
 * Generic user agent; nothing about the family is sent. No broadcaster's names or logos.
 */
public final class ComingUpPhotos {
    private ComingUpPhotos() {}

    /** The sources: the feed's own, the league's this season, TheSportsDB's cut-out, the league's last season, ESPN's, TheSportsDB's by sport, the kit. */
    public static final String OWN = "own", LEAGUE = "league", CUTOUT = "cutout", OLDER = "older", ESPN = "espn",
            SPORTSDB = "sportsdb", KIT = "kit";
    /** How many of a team's players are tried, best-known first, before its kit. */
    public static final int STARS = 3;
    /** A photo is decoded to about this many pixels across (a panel draws a player about 190 design px wide). */
    public static final int PX = 300;
    /** A found photo is kept this long, a miss this long. */
    public static final long KEEP_MS = 3L * 24 * 3_600_000L, MISS_MS = 6 * 3_600_000L;
    /** Every request's user agent: a generic one. */
    static final String UA = "Mozilla/5.0";

    /** What the lookups ask of the world: the network, the line-ups' sources, the store (faked in the tests). */
    public interface World {
        /** A JSON body (ESPN's rosters, TheSportsDB's search), null when it does not come. */
        String json(String url);

        /** Whether the picture loads (fetched to disk, decoded small and kept: pics has it from then on). */
        boolean loads(String url);

        /** The Premier League's photo of him this season (loaded), else null. */
        String league(String name, String club);

        /** TheSportsDB's cut-out of him ("" none, null when it could not be asked). */
        String cutout(String name, String club);

        /** The league's photo of him last season (loaded), else null. */
        String older(String name, String club);

        /** A kept answer, null for none. */
        String kept(String key);

        void keep(String key, String value);

        long now();
    }

    /** One person whose photo is looked for: his name, his club or team, his ESPN id and headshot, the feed's own photos. */
    public static final class Person {
        public String name = "", club = "", espnId = "", headshot = "";
        public final List<String> own = new ArrayList<>();

        @Override public String toString() {
            return name;
        }
    }

    // ---- the order ----------------------------------------------------------------------------------------------------

    /** Pure: the sources tried for each person of a sport, in order; KIT (its silhouette, a race's mark) last. */
    public static List<String> order(String sport) {
        if (ComingUp.FOOTBALL.equals(sport)) return Arrays.asList(LEAGUE, CUTOUT, OLDER, ESPN, KIT);
        if (ComingUp.NBA.equals(sport) || ComingUp.NFL.equals(sport)) return Arrays.asList(ESPN, SPORTSDB, KIT);
        return Arrays.asList(OWN, ESPN, SPORTSDB, KIT);
    }

    /** Pure: ESPN's headshot of an athlete of a sport by his id; "" for none. */
    public static String headshot(String sport, String id) {
        if (id == null || id.trim().isEmpty()) return "";
        String path;
        switch (sport == null ? "" : sport) {
            case ComingUp.FOOTBALL: path = "soccer"; break;
            case ComingUp.TENNIS: path = "tennis"; break;
            case ComingUp.FIGHT: path = "mma"; break;
            case ComingUp.F1: path = "rpm"; break;
            case ComingUp.NBA: path = "nba"; break;
            case ComingUp.NFL: path = "nfl"; break;
            default: return "";
        }
        return "https://a.espncdn.com/i/headshots/" + path + "/players/full/" + id.trim() + ".png";
    }

    /** Pure: a team's ESPN roster ("soccer/eng.1" and 359, "basketball/nba" and "lal"); "" for none. */
    public static String rosterUrl(String league, String team) {
        if (league == null || league.isEmpty() || team == null || team.trim().isEmpty()) return "";
        return "https://site.api.espn.com/apis/site/v2/sports/" + league + "/teams/" + team.trim().toLowerCase(Locale.ROOT) + "/roster";
    }

    private static final Pattern LOGO = Pattern.compile("/teamlogos/[a-z]+/\\d+/(?:scoreboard/)?([a-z0-9]+)\\.png", Pattern.CASE_INSENSITIVE);

    /** Pure: an ESPN team's short code from its logo's address (".../teamlogos/nba/500/lal.png": "lal"); "" for none. */
    public static String teamFromLogo(String logo) {
        if (logo == null) return "";
        Matcher m = LOGO.matcher(logo);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : "";
    }

    /** Pure: TheSportsDB's name for a sport. */
    static String sportsDbSport(String sport) {
        switch (sport == null ? "" : sport) {
            case ComingUp.FOOTBALL: return "Soccer";
            case ComingUp.TENNIS: return "Tennis";
            case ComingUp.FIGHT: return "Fighting";
            case ComingUp.F1: return "Motorsport";
            case ComingUp.NBA: return "Basketball";
            case ComingUp.NFL: return "American Football";
            default: return "";
        }
    }

    // ---- a team's best-known players ----------------------------------------------------------------------------------

    /**
     * Pure: a team's best-known players from its ESPN roster, the best first, at most most: football's top scorer this
     * season (then the most games, a forward before a midfielder, the 7, 9, 10 and 11 the stars wear; never a goalkeeper);
     * the NBA's best paid this season (then the most experienced); the NFL's most experienced quarterback, then the most
     * experienced of the rest. Each with his ESPN id and headshot and the team's name (the roster's, else club).
     */
    public static List<Person> stars(String sport, String json, String club, int most) {
        List<Person> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject team = root.optJSONObject("team");
            String teamName = team == null ? "" : team.optString("displayName", "");
            if (teamName.isEmpty()) teamName = club == null ? "" : club;
            List<JSONObject> all = new ArrayList<>();
            JSONArray as = root.optJSONArray("athletes");
            for (int i = 0; as != null && i < as.length(); i++) {
                JSONObject a = as.optJSONObject(i);
                if (a == null) continue;
                JSONArray items = a.optJSONArray("items");
                if (items != null) {
                    for (int j = 0; j < items.length(); j++) if (items.optJSONObject(j) != null) all.add(items.optJSONObject(j));
                } else {
                    all.add(a);
                }
            }
            List<Object[]> scored = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) {
                JSONObject a = all.get(i);
                String name = a.optString("displayName", a.optString("fullName", ""));
                if (name.isEmpty()) continue;
                double s = score(sport, a);
                if (Double.isNaN(s)) continue;
                scored.add(new Object[]{s, i, a});
            }
            // The best first; the roster's own order between equals.
            scored.sort((x, y) -> {
                int c = Double.compare((double) y[0], (double) x[0]);
                return c != 0 ? c : Integer.compare((int) x[1], (int) y[1]);
            });
            for (Object[] o : scored) {
                if (out.size() >= most) break;
                JSONObject a = (JSONObject) o[2];
                Person p = new Person();
                p.name = a.optString("displayName", a.optString("fullName", ""));
                p.club = teamName;
                p.espnId = a.optString("id", "");
                JSONObject head = a.optJSONObject("headshot");
                p.headshot = head == null ? "" : head.optString("href", "");
                out.add(p);
            }
        } catch (org.json.JSONException | RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Pure: how well known a player is, in his sport's way (higher is better); NaN for one never shown (a goalkeeper). */
    static double score(String sport, JSONObject a) {
        JSONObject pos = a.optJSONObject("position");
        String at = pos == null ? "" : pos.optString("abbreviation", "");
        int years = a.optJSONObject("experience") == null ? 0 : a.optJSONObject("experience").optInt("years", 0);
        boolean hurt = a.optJSONArray("injuries") != null && a.optJSONArray("injuries").length() > 0;
        if (ComingUp.FOOTBALL.equals(sport)) {
            if ("G".equals(at) || "GK".equals(at)) return Double.NaN;
            double goals = stat(a, "totalGoals"), games = stat(a, "appearances");
            double line = "F".equals(at) ? 3 : "M".equals(at) ? 2 : 0;
            int no = number(a.optString("jersey", ""));
            double shirt = no == 7 || no == 9 || no == 10 || no == 11 ? 2.5 : no > 0 && no <= 11 ? 1 : 0;
            return goals * 10 + Math.min(games, 60) * 0.5 + line + shirt - (hurt ? 8 : 0);
        }
        if (ComingUp.NBA.equals(sport)) {
            JSONArray cs = a.optJSONArray("contracts");
            double pay = 0;
            JSONObject c = cs == null || cs.length() == 0 ? null : cs.optJSONObject(0);
            if (c != null) pay = c.optDouble("salary", 0);
            return pay / 1_000_000.0 + years * 0.1 - (hurt ? 20 : 0);
        }
        if (ComingUp.NFL.equals(sport)) {
            return ("QB".equals(at) ? 100 : 0) + years - (hurt ? 50 : 0);
        }
        return years;
    }

    /** A season's total from ESPN's roster statistics (its categories' stats by name); 0 for none. */
    private static double stat(JSONObject a, String name) {
        JSONObject st = a.optJSONObject("statistics");
        JSONObject splits = st == null ? null : st.optJSONObject("splits");
        JSONArray cats = splits == null ? null : splits.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject cat = cats.optJSONObject(i);
            JSONArray stats = cat == null ? null : cat.optJSONArray("stats");
            for (int j = 0; stats != null && j < stats.length(); j++) {
                JSONObject s = stats.optJSONObject(j);
                if (s != null && name.equals(s.optString("name"))) return s.optDouble("value", 0);
            }
        }
        return 0;
    }

    private static int number(String n) {
        try {
            return Integer.parseInt(n == null ? "" : n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Pure: the photo of name in TheSportsDB's search answer for a sport: the same sport and the same name, its cut-out,
     * else its render, else its picture (each at its medium size); "" for none.
     */
    public static String sportsDbPick(String json, String name, String sport) {
        if (json == null || json.isEmpty()) return "";
        try {
            JSONArray players = new JSONObject(json).optJSONArray("player");
            String want = sportsDbSport(sport);
            for (int i = 0; players != null && i < players.length(); i++) {
                JSONObject p = players.optJSONObject(i);
                if (p == null) continue;
                if (!want.isEmpty() && !want.equalsIgnoreCase(p.optString("strSport"))) continue;
                if (!LineupSources.sameName(name, p.optString("strPlayer", ""))) continue;
                for (String k : new String[]{"strCutout", "strRender", "strThumb"}) {
                    String u = p.optString(k, "");
                    if (!u.isEmpty() && !"null".equals(u) && u.startsWith("http")) return u + "/medium";
                }
            }
        } catch (org.json.JSONException e) {
            return "";
        }
        return "";
    }

    // ---- one side -----------------------------------------------------------------------------------------------------

    /** Pure: the people whose photo stands for a side: its team's best-known (from its roster), else the person himself. */
    static List<Person> people(World w, ComingUp.Panel p, boolean away, boolean[] failed) {
        List<Person> out = new ArrayList<>();
        String team = away ? p.awayTeam : p.homeTeam;
        String club = away ? p.away : p.home;
        String url = rosterUrl(p.espnLeague, team);
        if (!url.isEmpty()) {
            String body = w.json(url);
            if (body == null && failed != null) failed[0] = true;
            out.addAll(stars(p.sport, body, club, STARS));
        }
        String who = away ? p.awayWho : p.homeWho;
        String photo = away ? p.awayPhoto : p.homePhoto;
        List<String> own = away ? p.awayOwn : p.homeOwn;
        String id = away ? p.awayAthlete : p.homeAthlete;
        if (!who.isEmpty() || !own.isEmpty() || !photo.isEmpty() || !id.isEmpty()) {
            Person me = new Person();
            me.name = who;
            me.club = club;
            me.espnId = id;
            if (photo != null && !photo.isEmpty()) me.own.add(photo);
            for (String u : own) if (u != null && !u.isEmpty() && !me.own.contains(u)) me.own.add(u);
            out.add(me);
        }
        return out;
    }

    /** Pure: what a side's answer is kept by. */
    static String sideKey(ComingUp.Panel p, boolean away) {
        List<String> own = away ? p.awayOwn : p.homeOwn;
        return "v1|" + p.sport + "|" + p.espnLeague + "|" + (away ? p.awayTeam : p.homeTeam) + "|" + (away ? p.awayWho : p.homeWho)
                + "|" + (away ? p.awayAthlete : p.homeAthlete) + "|" + (away ? p.awayPhoto : p.homePhoto) + "|"
                + (own.isEmpty() ? "" : own.get(0));
    }

    /** Pure: whether a side has anything to look for by (a race with no drivers named has none: its mark). */
    static boolean wanted(ComingUp.Panel p, boolean away) {
        String team = away ? p.awayTeam : p.homeTeam, who = away ? p.awayWho : p.homeWho;
        String photo = away ? p.awayPhoto : p.homePhoto, id = away ? p.awayAthlete : p.homeAthlete;
        List<String> own = away ? p.awayOwn : p.homeOwn;
        return !team.isEmpty() || !who.isEmpty() || !own.isEmpty() || !id.isEmpty() || photo != null && !photo.isEmpty();
    }

    /**
     * A side's photo: the kept answer while it is fresh (and its picture loads); else each person in turn, each source of
     * the sport's order in turn, the first picture that loads; "" when there is none anywhere (its kit). Off the main thread.
     */
    public static String find(World w, ComingUp.Panel p, boolean away) {
        if (!wanted(p, away)) return "";
        String key = sideKey(p, away);
        String kept = w.kept(key);
        long now = w.now();
        if (kept != null) {
            int tab = kept.lastIndexOf('\t');
            String url = tab < 0 ? kept : kept.substring(0, tab);
            long at = 0;
            try {
                at = tab < 0 ? 0 : Long.parseLong(kept.substring(tab + 1));
            } catch (NumberFormatException ignored) {
                // asked again
            }
            if (url.isEmpty() && now - at < MISS_MS) return "";
            if (!url.isEmpty() && now - at < KEEP_MS && w.loads(url)) return url;
        }
        String found = "";
        boolean[] gone = {false};
        boolean failed = false;
        search:
        for (Person who : people(w, p, away, gone)) {
            for (String src : order(p.sport)) {
                String[] tries = candidates(w, p.sport, who, src);
                if (tries == null) {
                    failed = true;
                    continue;
                }
                for (String url : tries) {
                    if (url != null && !url.isEmpty() && w.loads(url)) {
                        found = url;
                        break search;
                    }
                }
            }
        }
        // A lookup that could not be asked (no network) is not kept as a miss: asked again next time.
        if (!found.isEmpty() || !failed && !gone[0]) w.keep(key, found + "\t" + now);
        return found;
    }

    /** The addresses a source gives for a person (none: empty; null when it could not be asked). */
    static String[] candidates(World w, String sport, Person who, String src) {
        switch (src) {
            case OWN:
                return who.own.toArray(new String[0]);
            case LEAGUE: {
                if (who.name.isEmpty()) return new String[0];
                String u = w.league(who.name, who.club);
                return u == null ? new String[0] : new String[]{u};
            }
            case CUTOUT: {
                if (who.name.isEmpty()) return new String[0];
                String u = w.cutout(who.name, who.club);
                return u == null ? null : new String[]{u};
            }
            case OLDER: {
                if (who.name.isEmpty()) return new String[0];
                String u = w.older(who.name, who.club);
                return u == null ? new String[0] : new String[]{u};
            }
            case ESPN: {
                String a = who.headshot, b = headshot(sport, who.espnId);
                if (a.isEmpty()) return b.isEmpty() ? new String[0] : new String[]{b};
                return b.isEmpty() || b.equals(a) ? new String[]{a} : new String[]{a, b};
            }
            case SPORTSDB: {
                if (who.name.isEmpty()) return new String[0];
                String body = w.json(PlayerFaces.searchUrl(who.name));
                if (body == null) return null;
                return new String[]{sportsDbPick(body, who.name, sport)};
            }
            default:
                return new String[0];
        }
    }

    // ---- prefetch -----------------------------------------------------------------------------------------------------

    /** Told on the main thread when a panel's photo is found (by the panel's key): its panel drawn again. */
    public interface Listener {
        void found(String panelKey);
    }

    /** Each panel's photos as found, by its key: {home, away}, null while still looked for, "" for none (its kit). */
    private static final Map<String, String[]> FOUND = new ConcurrentHashMap<>();
    /** When each panel was last looked for (by its key and what its sides are looked for by). */
    private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static ExecutorService work;
    private static Handler main;

    public static void listen(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void unlisten(Listener l) {
        LISTENERS.remove(l);
    }

    /**
     * The panels' photos looked for, the first panels first, on Coming up's own background thread (never the main one):
     * each side put on its panel (apply) and the panel drawn again the moment it is found. Any thread; at once.
     */
    public static void prefetch(Context c, List<ComingUp.Panel> panels) {
        if (c == null || panels == null || panels.isEmpty()) return;
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        prefetch(panels, live(app), worker(), mainThread());
    }

    /** As prefetch, its world and its threads handed in (the tests'). Pure but for them. */
    public static void prefetch(List<ComingUp.Panel> panels, World w, Executor on, Executor back) {
        if (panels == null) return;
        long now = w.now();
        for (ComingUp.Panel p : new ArrayList<>(panels)) {
            if (p == null || p.key == null || p.key.isEmpty()) continue;
            // What the worker reads is copied here: the panel itself is only ever changed on the main thread.
            ComingUp.Panel ask = copy(p);
            String asked = p.key + "|" + sideKey(ask, false) + "|" + sideKey(ask, true);
            Long was = ASKED.get(asked);
            if (was != null && now - was < MISS_MS) continue;
            ASKED.put(asked, now);
            boolean twoSides = !ask.solo() || wanted(ask, true);
            on.execute(() -> {
                for (boolean away : twoSides ? new boolean[]{false, true} : new boolean[]{false}) {
                    String url;
                    try {
                        url = find(w, ask, away);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        url = "";
                    }
                    String[] f = FOUND.computeIfAbsent(ask.key, k -> new String[2]);
                    synchronized (f) {
                        f[away ? 1 : 0] = url;
                    }
                    back.execute(() -> {
                        for (Listener l : LISTENERS) l.found(ask.key);
                    });
                }
            });
        }
    }

    /** Pure: a panel's lookup fields (what prefetch's worker reads), copied. */
    static ComingUp.Panel copy(ComingUp.Panel p) {
        ComingUp.Panel c = new ComingUp.Panel();
        c.key = p.key;
        c.sport = p.sport;
        c.home = p.home;
        c.away = p.away;
        c.event = p.event;
        c.homePhoto = p.homePhoto == null ? "" : p.homePhoto;
        c.awayPhoto = p.awayPhoto == null ? "" : p.awayPhoto;
        c.espnLeague = p.espnLeague;
        c.homeTeam = p.homeTeam;
        c.awayTeam = p.awayTeam;
        c.homeWho = p.homeWho;
        c.awayWho = p.awayWho;
        c.homeAthlete = p.homeAthlete;
        c.awayAthlete = p.awayAthlete;
        c.homeOwn.addAll(p.homeOwn);
        c.awayOwn.addAll(p.awayOwn);
        return c;
    }

    /** The photos found so far put on the panel (main thread); true when it changed. */
    public static boolean apply(ComingUp.Panel p) {
        if (p == null || p.key == null) return false;
        String[] f = FOUND.get(p.key);
        if (f == null) return false;
        boolean changed = false;
        synchronized (f) {
            if (f[0] != null && !f[0].equals(p.homePhoto)) {
                p.homePhoto = f[0];
                changed = true;
            }
            if (f[1] != null && !f[1].equals(p.awayPhoto)) {
                p.awayPhoto = f[1];
                changed = true;
            }
        }
        return changed;
    }

    /** Every panel's photos found so far put on it (main thread). */
    public static void apply(List<ComingUp.Panel> panels) {
        if (panels != null) for (ComingUp.Panel p : panels) apply(p);
    }

    /** Forgotten (the tests). */
    static void forget() {
        FOUND.clear();
        ASKED.clear();
        LISTENERS.clear();
        synchronized (MEM) {
            MEM.clear();
            memBytes = 0;
        }
    }

    private static synchronized ExecutorService worker() {
        if (work == null) {
            work = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(() -> {
                    try {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    } catch (RuntimeException ignored) {
                        // as it is
                    }
                    r.run();
                }, "coming-up-photos");
                t.setDaemon(true);
                return t;
            });
        }
        return work;
    }

    private static synchronized Executor mainThread() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main::post;
    }

    // ---- the pictures in memory ---------------------------------------------------------------------------------------

    /** The photos decoded (small) as they were found, by address; at most MEM_MAX bytes, the least drawn let go first. */
    private static final LinkedHashMap<String, Bitmap> MEM = new LinkedHashMap<>(16, 0.75f, true);
    private static long memBytes;
    static final long MEM_MAX = 8L * 1024 * 1024;

    /** A photo decoded already (any thread), or null. */
    public static Bitmap kept(String url) {
        if (url == null || url.isEmpty()) return null;
        synchronized (MEM) {
            Bitmap b = MEM.get(url);
            return b == null || b.isRecycled() ? null : b;
        }
    }

    static void keepPicture(String url, Bitmap b) {
        if (url == null || b == null) return;
        synchronized (MEM) {
            Bitmap had = MEM.put(url, b);
            if (had != null) memBytes -= had.getByteCount();
            memBytes += b.getByteCount();
            java.util.Iterator<Map.Entry<String, Bitmap>> it = MEM.entrySet().iterator();
            while (memBytes > MEM_MAX && it.hasNext()) {
                Map.Entry<String, Bitmap> e = it.next();
                if (e.getKey().equals(url)) continue;
                memBytes -= e.getValue().getByteCount();
                it.remove();
            }
        }
    }

    /** The app's pictures with Coming up's photos first (in memory as soon as found): a panel's Pics. */
    public static ComingUpArt.Pics pics(ComingUpArt.Pics app) {
        return (url, w, h) -> {
            Bitmap b = kept(url);
            if (b != null) return b;
            return app == null ? null : app.get(url, w, h);
        };
    }

    // ---- the world on a device ----------------------------------------------------------------------------------------

    /** A photo fetched once to the disk cache (PlayerFaces'), decoded to about PX, kept in memory; null for none. */
    static Bitmap picture(Context c, String url) {
        Bitmap b = kept(url);
        if (b != null) return b;
        b = PlayerFaces.picture(c, url, PX);
        if (b != null) keepPicture(url, b);
        return b;
    }

    /** The world on the device: ESPN's and TheSportsDB's answers (a generic user agent), the line-ups' sources, the store. */
    static World live(Context app) {
        SharedPreferences store = app.getSharedPreferences("coming_up_photos", Context.MODE_PRIVATE);
        LineupSources.Loader load = (c, url, px) -> picture(c, url);
        return new World() {
            @Override public String json(String url) {
                if (url == null || url.isEmpty()) return null;
                try {
                    if (url.contains("thesportsdb.com")) {
                        // Paced and rested as the line-ups' own lookups are (its free key's limit).
                        if (LineupSources.cooling()) return null;
                        return LineupSources.get(url);
                    }
                    return new String(Net.get(url, UA, 6_000, 10_000, 4 << 20), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    return null;
                }
            }

            @Override public boolean loads(String url) {
                return picture(app, url) != null;
            }

            @Override public String league(String name, String club) {
                LineupSources.Cutout c = LineupSources.premierLeague(app, name, club, load);
                return c == null ? null : c.url;
            }

            @Override public String cutout(String name, String club) {
                return LineupSources.cutout(app, name, club).url;
            }

            @Override public String older(String name, String club) {
                LineupSources.Cutout c = LineupSources.olderPremierLeague(app, name, club, load);
                return c == null ? null : c.url;
            }

            @Override public String kept(String key) {
                return store.getString(key, null);
            }

            @Override public void keep(String key, String value) {
                store.edit().putString(key, value).apply();
            }

            @Override public long now() {
                return System.currentTimeMillis();
            }
        };
    }
}
