package com.gathin.broadcast;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PointF;
import android.media.FaceDetector;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the fixture poster (FixturePoster) shows and when it is made, the same on Homefield TV and the phone.
 *
 * <ul>
 * <li>The kits: the ones the sides wear for the game (Worn: ESPN's line-ups name them; else the clubs' own, the away side
 * in its change colours on a clash, as Worn.pick decides), the home kit when nothing is known.</li>
 * <li>The players, two a side: once the line-ups are confirmed the two best-known starters (the side's top scorer this
 * season, then its captain, then the best-known of the rest: fame), never the goalkeeper; before then
 * the club's top scorers from its ESPN roster. Their photos: the Premier League's own 500-pixel cut-out this season,
 * else TheSportsDB's cut-out (searchplayers, only for a player of that club: sportsDbCutout), never FotMob's small
 * head-only pictures. Each must be perfect (FixturePoster.passes, with his eyes from eyesOf); one that is not and the
 * next player in the order is tried (never the goalkeeper). Without four perfect photos there is no poster: the
 * classic card plays (FixturePoster.complete). One in the kit worn first where a source offers it.</li>
 * <li>The ground: the venue's name from the game, its picture from Wikipedia, else TheSportsDB (Stadiums), kept.</li>
 * <li>The competition: its column colour (FixturePoster.compShades) and its logo in its own colours.</li>
 * </ul>
 *
 * <p>Kind to playback (Run): everything is fetched and made off the main thread well before it shows: the pictures from
 * BUILD_MS before kick-off (kept for half time and full time), the poster's bitmaps (FixturePoster.prepare) as each of
 * its moments nears (renderWindow), made again for the next once one has played, and let go when the game is done. If
 * the poster is not ready at its moment, the host shows the classic card at once, never waiting (take is null).
 */
public final class FixturePosters {
    private FixturePosters() {}

    // ---- the setting -----------------------------------------------------------------------------------------------------

    /** The card reveal's styles: the fixture poster (the default), the classic card. */
    public static final String POSTER = "poster", CLASSIC = "classic";
    public static final String[] MODES = {POSTER, CLASSIC};
    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "card_reveal", SYNC = "board.card_reveal";

    /** Pure: a choice as saved (anything else: the default, the poster). */
    public static String of(String v) {
        return CLASSIC.equals(v) ? CLASSIC : POSTER;
    }

    /** Pure: the sound a reveal asks for: the poster its rush (FixturePoster.SOUND), the classic card its swish. */
    public static String revealSound(boolean poster) {
        return poster ? FixturePoster.SOUND : Sfx.SWISH;
    }

    /** Pure: a choice in the menus' words. */
    public static String words(String v) {
        return CLASSIC.equals(of(v)) ? "Classic card" : "Fixture poster";
    }

    /** Pure: the choice step away (either way: there are two). */
    public static String step(String v, int step) {
        return step % 2 == 0 ? of(v) : POSTER.equals(of(v)) ? CLASSIC : POSTER;
    }

    // ---- when --------------------------------------------------------------------------------------------------------------

    /** The moments the poster comes before the stats: before kick-off, half time, full time (SideStats' slots). */
    public static final String PRE = FixturePoster.PRE, HT = FixturePoster.HT, FT = FixturePoster.FT;

    /** Pure: whether a stats moment (SideStats.slot) has the poster first. */
    public static boolean moment(String slot) {
        return PRE.equals(slot) || HT.equals(slot) || FT.equals(slot);
    }

    /**
     * The pictures are fetched from this long before kick-off (and kept for half time and full time): ahead of the match
     * card's moment before kick-off, which can come from 20 minutes out (MatchCard.PRE_WINDOW_MS), so the poster is made
     * by then.
     */
    public static final long BUILD_MS = 30 * 60_000L;

    /** Pure: whether the pictures should be fetched now: from BUILD_MS before kick-off, and all through the game. */
    public static boolean buildDue(boolean pre, long toKickoffMs) {
        return !pre || toKickoffMs <= BUILD_MS;
    }

    /**
     * Pure: the moment whose poster should be made now (null: none near): before kick-off from BUILD_MS out (the match
     * card's moment is from 20 minutes out); half time's from the 38th minute of the first half and through the break; full time's
     * from the 83rd of the second half (and extra time) and once it is over.
     */
    public static String renderWindow(boolean pre, long toKickoffMs, boolean halftime, boolean over, int period, int minute) {
        if (over) return FT;
        if (pre) return toKickoffMs <= BUILD_MS ? PRE : null;
        if (halftime) return period >= 2 ? FT : HT;
        if (period <= 1) return minute >= 38 ? HT : null;
        return period >= 3 || minute >= 83 ? FT : null;
    }

    /** Pure: what the host does at a moment: the poster when chosen and ready (else it waits for it a while), else the classic card. */
    public static boolean usePoster(String style, String slot, boolean ready) {
        return POSTER.equals(of(style)) && moment(slot) && ready;
    }

    // ---- the players ---------------------------------------------------------------------------------------------------

    /** One player as the line-ups (ESPN's rows) or the club's roster have him. */
    public static final class Starter {
        public String name = "", id = "", pos = "", headshot = "";
        public boolean starter, keeper;
        /** His goals this season and how well known he is (fame), from the roster; 0 when not known. */
        public double goals, known;

        public Starter() {}

        public Starter(String name, String pos, boolean keeper) {
            this.name = name == null ? "" : name;
            this.pos = pos == null ? "" : pos;
            this.keeper = keeper;
            this.starter = true;
        }

        @Override public String toString() {
            return name;
        }
    }

    /** Pure: whether a position is the goalkeeper's (ESPN's "G", "GK"; FotMob's 11 aside). */
    static boolean keeper(String pos, String place) {
        String p = pos == null ? "" : pos.trim().toUpperCase(Locale.ROOT);
        return "G".equals(p) || "GK".equals(p) || "GOALKEEPER".equals(p) || "1".equals(place == null ? "" : place.trim());
    }

    /**
     * Pure: a side's line-up from ESPN's rows (each app's Espn.Summary rows: the indexes given), starters and bench, each
     * with whether he is the goalkeeper (his position, or the formation's first place).
     */
    public static List<Starter> lineup(List<String[]> rows, int iName, int iPos, int iStarter, int iPlace, int iId) {
        List<Starter> out = new ArrayList<>();
        if (rows == null) return out;
        for (String[] r : rows) {
            if (r == null || r.length <= Math.max(iName, Math.max(iPos, Math.max(iStarter, Math.max(iPlace, iId))))) continue;
            if (r[iName] == null || r[iName].trim().isEmpty()) continue;
            Starter s = new Starter();
            s.name = r[iName].trim();
            s.pos = r[iPos] == null ? "" : r[iPos];
            s.starter = "1".equals(r[iStarter]);
            s.keeper = keeper(s.pos, s.starter ? r[iPlace] : "");
            s.id = r[iId] == null ? "" : r[iId];
            if (!s.id.isEmpty()) s.headshot = headshot(s.id);
            out.add(s);
        }
        return out;
    }

    /** Pure: a club's players from its ESPN roster, each with his position, his goals this season and how well known he is. */
    public static List<Starter> roster(String json) {
        List<Starter> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray as = new JSONObject(json).optJSONArray("athletes");
            List<JSONObject> all = new ArrayList<>();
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
            for (JSONObject a : all) {
                String name = a.optString("displayName", a.optString("fullName", ""));
                if (name.isEmpty()) continue;
                Starter s = new Starter();
                s.name = name;
                JSONObject pos = a.optJSONObject("position");
                s.pos = pos == null ? "" : pos.optString("abbreviation", "");
                s.keeper = keeper(s.pos, "");
                s.id = a.optString("id", "");
                JSONObject head = a.optJSONObject("headshot");
                s.headshot = head == null ? "" : head.optString("href", "");
                s.goals = goals(a);
                double k = fame(a);
                s.known = Double.isNaN(k) ? -1e9 : k;
                out.add(s);
            }
        } catch (org.json.JSONException | RuntimeException e) {
            return out;
        }
        return out;
    }

    private static double goals(JSONObject a) {
        JSONObject st = a.optJSONObject("statistics");
        JSONObject splits = st == null ? null : st.optJSONObject("splits");
        JSONArray cats = splits == null ? null : splits.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject cat = cats.optJSONObject(i);
            JSONArray stats = cat == null ? null : cat.optJSONArray("stats");
            for (int j = 0; stats != null && j < stats.length(); j++) {
                JSONObject s = stats.optJSONObject(j);
                if (s != null && "totalGoals".equals(s.optString("name"))) return s.optDouble("value", 0);
            }
        }
        return 0;
    }

    /** Pure: a side's captain(s) by name from FotMob's match details (its line-up's isCaptain); empty for none. */
    public static List<String> captains(JSONObject details, boolean away) {
        List<String> out = new ArrayList<>();
        JSONObject content = details == null ? null : details.optJSONObject("content");
        JSONObject lu = content == null ? null : content.optJSONObject("lineup");
        JSONObject t = lu == null ? null : lu.optJSONObject(away ? "awayTeam" : "homeTeam");
        JSONArray st = t == null ? null : t.optJSONArray("starters");
        for (int i = 0; st != null && i < st.length(); i++) {
            JSONObject p = st.optJSONObject(i);
            if (p != null && p.optBoolean("isCaptain", false) && !p.optString("name").isEmpty()) out.add(p.optString("name"));
        }
        return out;
    }

    /** A line-up is confirmed with eleven starters. */
    public static boolean confirmed(List<Starter> lineup) {
        int n = 0;
        if (lineup != null) for (Starter s : lineup) if (s.starter) n++;
        return n >= 11;
    }

    private static Starter named(List<Starter> in, String name) {
        if (in == null || name == null || name.isEmpty()) return null;
        for (Starter s : in) if (LineupSources.sameName(s.name, name)) return s;
        return null;
    }

    private static boolean contains(List<String> names, String name) {
        if (names == null) return false;
        for (String n : names) if (LineupSources.sameName(n, name)) return true;
        return false;
    }

    /**
     * Pure: a side's n players for the poster. With its line-up confirmed (eleven starters): its starters but the
     * goalkeeper, its top scorer this season first (the roster's goals), then its captain, then the best-known of the rest
     * (the roster's score; a forward before a defender where the roster does not know him: ESPN lists them last). Before
     * then: the club's top scorers from its roster, never its goalkeeper. At most n; fewer when there are fewer.
     */
    public static List<Starter> choose(List<Starter> lineup, List<String> captains, List<Starter> roster, int n) {
        List<Starter> out = new ArrayList<>();
        if (confirmed(lineup)) {
            List<Starter> cands = new ArrayList<>();
            for (Starter s : lineup) {
                if (!s.starter || s.keeper) continue;
                Starter r = named(roster, s.name);
                if (r != null && r.keeper) continue;
                Starter c = copy(s);
                if (r != null) {
                    c.goals = r.goals;
                    c.known = r.known;
                    if (c.headshot.isEmpty()) c.headshot = r.headshot;
                    if (c.id.isEmpty()) c.id = r.id;
                } else {
                    c.known = -1e6;
                }
                cands.add(c);
            }
            // the top scorer (with a goal this season)
            Starter top = null;
            for (Starter c : cands) if (c.goals > 0 && (top == null || c.goals > top.goals)) top = c;
            if (top != null) out.add(top);
            // the captain
            for (Starter c : cands) {
                if (out.size() >= n) break;
                if (!out.contains(c) && contains(captains, c.name)) {
                    out.add(c);
                    break;
                }
            }
            // the best known of the rest (unknown ones: the later in the line-up, the further forward)
            List<Starter> rest = new ArrayList<>(cands);
            rest.removeAll(out);
            List<Starter> order = new ArrayList<>(rest);
            rest.sort((a, b) -> {
                int k = Double.compare(b.known, a.known);
                return k != 0 ? k : Integer.compare(order.indexOf(b), order.indexOf(a));
            });
            for (Starter c : rest) {
                if (out.size() >= n) break;
                out.add(c);
            }
        } else if (roster != null) {
            List<Starter> rs = new ArrayList<>();
            for (Starter s : roster) if (!s.keeper) rs.add(s);
            List<Starter> order = new ArrayList<>(rs);
            rs.sort((a, b) -> {
                int k = Double.compare(b.goals, a.goals);
                if (k != 0) return k;
                k = Double.compare(b.known, a.known);
                return k != 0 ? k : Integer.compare(order.indexOf(a), order.indexOf(b));
            });
            for (Starter s : rs) {
                if (out.size() >= n) break;
                out.add(copy(s));
            }
        }
        return out.size() > n ? out.subList(0, n) : out;
    }

    private static Starter copy(Starter s) {
        Starter c = new Starter();
        c.name = s.name;
        c.id = s.id;
        c.pos = s.pos;
        c.headshot = s.headshot;
        c.starter = s.starter;
        c.keeper = s.keeper;
        c.goals = s.goals;
        c.known = s.known;
        return c;
    }

    // ---- the kits ------------------------------------------------------------------------------------------------------

    /**
     * Pure: the kits the sides wear, {home type, away type} and {home colour, home second, away colour, away second}: the
     * ones ESPN names (Worn), else the clubs' own (the home kit), the away side in its change colours on a clash (Worn's
     * own rule). A colour not known at all: a neutral grey.
     */
    public static Object[] kits(Worn.Kit[] named, int homeClub, int homeAlt, int awayClub, int awayAlt) {
        String[] types = Worn.types(named, homeClub, homeAlt, awayClub, awayAlt);
        int[] cols = Worn.pick(named, homeClub, homeAlt, awayClub, awayAlt);
        for (int i = 0; i < 4; i += 2) if (cols[i] == 0) cols[i] = i == 0 ? 0xFF8A8F99 : 0xFF5A6070;
        return new Object[]{types, cols};
    }

    // ---- the photos ----------------------------------------------------------------------------------------------------

    /**
     * Pure: a photo's address at its source's largest size: the Premier League's 500-pixel cut-out for its smaller ones
     * (the same picture PlPhotos asks for), TheSportsDB's whole cut-out for its "/medium"; any other as it is.
     */
    public static String bigger(String url) {
        if (url == null) return null;
        if (url.contains("resources.premierleague.com/premierleague25/photos/players/")) {
            return url.replaceAll("/players/\\d+x\\d+/", "/players/500x500/");
        }
        if (url.contains("thesportsdb.com") && url.endsWith("/medium")) return url.substring(0, url.length() - "/medium".length());
        return url;
    }

    /**
     * Pure: the photos to try for a player, {address, kit}, in the order given (the sources' own, the newest first), those
     * in the kit worn first; the rest (the sources' usual photo, in the home kit) after them.
     */
    public static List<String[]> preferKit(List<String[]> found, String worn) {
        List<String[]> first = new ArrayList<>(), rest = new ArrayList<>();
        String w = worn == null || worn.isEmpty() ? "home" : worn;
        if (found != null) {
            for (String[] f : found) {
                if (f == null || f.length < 2 || f[0] == null || f[0].isEmpty()) continue;
                if (w.equals(f[1])) first.add(f);
                else rest.add(f);
            }
        }
        if ("home".equals(w)) return first.isEmpty() ? rest : append(first, rest);
        return append(first, rest);
    }

    private static List<String[]> append(List<String[]> a, List<String[]> b) {
        List<String[]> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    // ---- building ------------------------------------------------------------------------------------------------------

    /** What the app knows of the game, copied on the main thread for the builder. */
    public static final class Inputs {
        public BroadcastData.Match match = new BroadcastData.Match();
        public String gameId = "";
        public String fullHome = "", fullAway = "";
        public String look = "", city = "", channel = "", channelLogo = "";
        public long start;
        /** ESPN's league path ("soccer/eng.1") for the clubs' rosters. */
        public String espnLeague = "";
        public CompBug.Kind kind;
        public final List<Starter> homeLineup = new ArrayList<>(), awayLineup = new ArrayList<>();
        /** FotMob's match details (the captains), read off the main thread; null for none. */
        public Callable<JSONObject> fotmob;

        public boolean confirmed() {
            return FixturePosters.confirmed(homeLineup) && FixturePosters.confirmed(awayLineup);
        }
    }

    /** What the builder asks of the world (faked in the tests). */
    public interface World {
        /** A JSON body (ESPN's roster), null when it does not come. */
        String json(String url);

        /** Worker only. A complete studio plate already includes the people and ground. */
        default Boolean hasPlate(ComingUp.Panel panel, String look) { return false; }

        /** A player's photos for the poster, best first, {address, kit}: empty for none. */
        List<String[]> photos(Starter who, String club, String clubId);

        /** His eyes in a photo (eyesOf): {middle x, middle y, apart, confidence, faces found}; null when it cannot be looked at. */
        float[] eyes(Bitmap photo);

        /** A picture fetched (kept on disk) and decoded to about px across, a copy of its own; null for none. */
        Bitmap picture(String url, int px);

        /** The ground's picture (Stadiums), null for none. */
        Bitmap stadium(String venue, String homeClub, String homeId);
    }

    /** A player's photo is decoded to no less than this many pixels across (the cut-outs are 500 to 700). */
    static final int PHOTO_PX = 500;
    /** The most players tried a side for two perfect photos. */
    static final int TRIES = 8;
    /** The crests and the competition's logo are decoded to about this many. */
    static final int MARK_PX = 256;

    /** The poster's model for a game: its players, kits, crests, ground and competition. Off the main thread. */
    public static FixturePoster.Model build(Inputs in, World w) {
        BroadcastData.Match m = in.match;
        FixturePoster.Model md = new FixturePoster.Model();
        md.gameId = in.gameId;
        md.look = in.look;
        Object[] k = kits(Worn.get(in.gameId), m.homeColor, m.homeAlt, m.awayColor, m.awayAlt);
        String[] types = (String[]) k[0];
        int[] cols = (int[]) k[1];
        md.home.name = m.homeName;
        md.away.name = m.awayName;
        md.home.body = cols[0];
        md.home.trim = cols[1];
        md.away.body = cols[2];
        md.away.trim = cols[3];
        md.home.kit = types[0];
        md.away.kit = types[1];
        md.confirmed = in.confirmed();
        if (PosterTheme.active(in.look)) {
            ComingUp.Panel panel = new ComingUp.Panel();
            panel.key = "game:" + in.gameId;
            panel.fixtureId = in.gameId;
            panel.fullHome = in.fullHome;
            panel.fullAway = in.fullAway;
            panel.comp = m.compName;
            panel.compSlug = m.compId;
            panel.home = m.homeName;
            panel.away = m.awayName;
            panel.start = in.start;
            panel.city = in.city;
            panel.venue = m.venue;
            panel.homeKit = cols[0];
            panel.awayKit = FixtureKitResolver.select(cols[0], cols[2], m.awayAlt, 0);
            panel.channel = in.channel;
            panel.channelLogo = in.channelLogo;
            if (in.channelLogo != null && !in.channelLogo.isEmpty()) md.channel = w.picture(in.channelLogo, MARK_PX);
            md.panel = panel;
        }
        JSONObject fm = null;
        PosterTheme style = md.panel == null ? null : MatchdayPlates.theme(md.look,md.panel);
        boolean supplied = md.panel != null && Boolean.TRUE.equals(w.hasPlate(md.panel,md.look));
        // The seated composition requires a studio plate. Other looks can use the
        // existing background roster picker when the fixture has no approved plate.
        boolean needsPeople = !supplied && style != PosterTheme.EDITORIAL_CHESTERFIELD;
        boolean ground = style == null || style == PosterTheme.SPLIT_PANEL_CHIAROSCURO
                || style == PosterTheme.STADIUM_RIVALRY;
        int count = style == PosterTheme.DIAGONAL_SIX_SLICE ? 3 : style == null || style == PosterTheme.SPLIT_PANEL_CHIAROSCURO
                || style == PosterTheme.MONOCHROME_FACEOFF ? 2 : 1;
        if (needsPeople && md.confirmed && in.fotmob != null) {
            try {
                fm = in.fotmob.call();
            } catch (Exception ignored) {
                // no captains then
            }
        }
        for (int s = 0; s < 2; s++) {
            boolean away = s == 1;
            FixturePoster.Side side = away ? md.away : md.home;
            String club = away ? m.awayName : m.homeName, clubId = away ? m.awayId : m.homeId;
            List<Starter> roster = new ArrayList<>();
            String url = rosterUrl(in.espnLeague, clubId);
            if (needsPeople && !url.isEmpty()) roster = roster(w.json(url));
            // the players in their order (never the goalkeeper), each tried until all requested slots have a usable photo
            List<Starter> picks = choose(away ? in.awayLineup : in.homeLineup, captains(fm, away), roster, TRIES);
            int got = 0;
            for (Starter who : picks) {
                if (!needsPeople || got >= count) break;
                FixturePoster.Player p = got==2 ? side.third : side.players[got];
                for (String[] f : preferKit(w.photos(who, club, clubId), side.kit)) {
                    Bitmap b = w.picture(f[0], PHOTO_PX);
                    if (b == null) continue;
                    float[] eyes = perfect(b, w);
                    if (eyes != null) {
                        p.name = who.name;
                        p.photo = b;
                        p.kit = f[1];
                        p.eyes = eyes;
                        got++;
                        break;
                    }
                    b.recycle();
                }
            }
            String crest = away ? m.awayCrestUrl : m.homeCrestUrl;
            side.crest = crest == null || crest.isEmpty() ? null : w.picture(crest, MARK_PX);
        }
        String light = m.compLightUrl != null && !m.compLightUrl.isEmpty() ? m.compLightUrl : CompIcons.lightUrl(m.compLogoUrl);
        Bitmap logo = light == null ? null : w.picture(light, MARK_PX);
        if (logo == null && m.compLogoUrl != null && !m.compLogoUrl.isEmpty()) logo = w.picture(m.compLogoUrl, MARK_PX);
        md.compLogo = logo;
        md.comp = FixturePoster.compShades(in.kind, m.compId, m.compName);
        md.venue = m.venue == null ? "" : m.venue;
        if (needsPeople && ground) md.stadium = w.stadium(md.venue, m.homeName, m.homeId);
        return md;
    }

    /** The strips' width the photos are judged at: the poster's at 1080p (smaller screens blow them up less). */
    static final int JUDGED_SW = FixturePoster.layout(1920, 1080).sw;

    /** His eyes in a photo that passes the owner's gate (FixturePoster.passes) at 1080p; null for one that does not. */
    private static float[] perfect(Bitmap b, World w) {
        int pw = b.getWidth(), ph = b.getHeight();
        if (pw < FixturePoster.MIN_WIDTH) return null;
        int[] px = new int[pw * ph];
        b.getPixels(px, 0, pw, 0, 0, pw, ph);
        if (!FixturePoster.seeThrough(px)) return null;
        float[] eyes = w.eyes(b);
        return FixturePoster.passes(true, pw, eyes, JUDGED_SW) ? eyes : null;
    }

    /**
     * His eyes in a cut-out, as Android's FaceDetector finds them: the cut-out over mid-grey, in 16-bit colour, an even
     * width (its last column left off), so the photo's own pixels. {middle x, middle y, apart, confidence, faces found}
     * ({0, 0, 0, 0, 0} for none); null when it cannot be looked at. Off the main thread.
     */
    public static float[] eyesOf(Bitmap photo) {
        if (photo == null || photo.isRecycled()) return null;
        int w = photo.getWidth() & ~1, h = photo.getHeight();
        if (w < 2 || h < 2) return null;
        Bitmap look = null;
        try {
            look = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(look);
            c.drawColor(0xFF808080);
            c.drawBitmap(photo, 0, 0, null);
            FaceDetector.Face[] faces = new FaceDetector.Face[3];
            int n = new FaceDetector(w, h, faces.length).findFaces(look, faces);
            if (n <= 0 || faces[0] == null) return new float[]{0, 0, 0, 0, 0};
            PointF mid = new PointF();
            faces[0].getMidPoint(mid);
            return new float[]{mid.x, mid.y, faces[0].eyesDistance(), faces[0].confidence(), n};
        } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            return null;
        } finally {
            if (look != null) look.recycle();
        }
    }

    /** Pure: TheSportsDB's search for a player, his name with underscores ("Jude_Bellingham"). */
    public static String sportsDbSearch(String name) {
        try {
            return "https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p="
                    + URLEncoder.encode(name == null ? "" : name.trim().replaceAll("\\s+", "_"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    /**
     * Pure: his whole cut-out (strCutout) from TheSportsDB's search for name, only from a footballer at that club (strTeam)
     * by his name (LineupSources.sameName: never a team-mate the search also found, as "Gabriel" finds three at Arsenal);
     * "" for none (another club's namesake is never taken).
     */
    public static String sportsDbCutout(String json, String name, String club) {
        if (json == null || json.isEmpty() || club == null || club.isEmpty()) return "";
        try {
            JSONArray ps = new JSONObject(json).optJSONArray("player");
            for (int i = 0; ps != null && i < ps.length(); i++) {
                JSONObject p = ps.optJSONObject(i);
                if (p == null || !"Soccer".equalsIgnoreCase(p.optString("strSport", "Soccer"))) continue;
                if (!LineupSources.sameClub(p.optString("strTeam", ""), club)) continue;
                if (!LineupSources.sameName(name, p.optString("strPlayer", ""))) continue;
                String cut = p.optString("strCutout", "");
                if (!cut.isEmpty() && !"null".equals(cut)) return cut;
            }
        } catch (org.json.JSONException | RuntimeException e) {
            return "";
        }
        return "";
    }

    /** A miss at TheSportsDB is asked again after this long. */
    static final long MISS_KEEP_MS = 3 * 24 * 3_600_000L;

    /** The world on the device: ESPN's rosters, the poster's photo sources, the disk cache, the grounds. */
    public static World live(Context c) {
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        return new World() {
            @Override public String json(String url) {
                try {
                    return new String(Net.get(url, LineupSources.GENERIC, 6_000, 10_000, 4 << 20), StandardCharsets.UTF_8);
                } catch (Exception e) {
                    return null;
                }
            }

            @Override public List<String[]> photos(Starter who, String club, String clubId) {
                List<String[]> out = new ArrayList<>();
                if (who.name.isEmpty()) return out;
                // the Premier League's own, at 500 pixels
                String pl = LineupSources.premierLeaguePhoto(app, who.name, LineupSources.clubFor(club, clubId));
                if (pl != null) out.add(new String[]{bigger(pl), "home"});
                // else TheSportsDB's cut-out, for a player of this club only
                String cut = sportsDb(who.name, club);
                if (!cut.isEmpty()) out.add(new String[]{cut, "home"});
                return out;
            }

            @Override public float[] eyes(Bitmap photo) {
                return eyesOf(photo);
            }

            /** TheSportsDB's cut-out for him at the club, asked once and kept (a miss asked again after MISS_KEEP_MS). */
            private String sportsDb(String name, String club) {
                SharedPreferences kept = app.getSharedPreferences("poster_cutouts", Context.MODE_PRIVATE);
                String key = club + "|" + name;
                String was = kept.getString(key, null);
                long now = System.currentTimeMillis();
                if (was != null) {
                    int tab = was.indexOf('\t');
                    String url = tab < 0 ? was : was.substring(0, tab);
                    if (!url.isEmpty()) return url;
                    long at = 0;
                    try {
                        at = tab < 0 ? 0 : Long.parseLong(was.substring(tab + 1));
                    } catch (NumberFormatException ignored) {
                        // asked again
                    }
                    if (now - at < MISS_KEEP_MS) return "";
                }
                if (LineupSources.cooling()) return "";
                // his name without accents first (as the line-ups ask: an accented address once came back "not found",
                // a refusal TheSportsDB then kept), then as written
                String ascii = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
                String url;
                try {
                    url = sportsDbCutout(LineupSources.get(sportsDbSearch(ascii)), name, club);
                    if (url.isEmpty() && !ascii.equals(name) && !LineupSources.cooling()) {
                        url = sportsDbCutout(LineupSources.get(sportsDbSearch(name)), name, club);
                    }
                } catch (Exception e) {
                    return "";
                }
                kept.edit().putString(key, url + "\t" + now).apply();
                return url;
            }

            @Override public Boolean hasPlate(ComingUp.Panel panel, String look) {
                return MatchdayPlates.forVideo(app,panel,MatchdayPlates.theme(look,panel)).base!=null;
            }

            @Override public Bitmap picture(String url, int px) {
                return PlayerFaces.picture(app, url, px);
            }

            @Override public Bitmap stadium(String venue, String homeClub, String homeId) {
                return Stadiums.picture(app, venue, homeClub, homeId);
            }
        };
    }

    // ---- the run: made ahead, taken at the moment ------------------------------------------------------------------------

    /**
     * One host's poster (Homefield TV's board, the phone's): tick each second with the game as it stands (main thread);
     * the pictures fetched and the poster made on a background thread of its own, never the main one; take at the moment
     * (the poster, or null for the classic card at once); gone lets everything go.
     */
    public static final class Run {
        /** Makes the world on a device: live(c). */
        public interface Worlds {
            World of(Context c);
        }

        /** Makes the poster's bitmaps (FixturePoster.prepare; the tests may hand in their own). */
        public interface Maker {
            FixturePoster make(FixturePoster.Model m, int w, int h);
        }

        private final Executor work, main;
        private final World world;
        private final Maker maker;
        /** Run on the main thread as a poster is made (its sound warmed: Sfx.warm); null for none. */
        private Runnable onMade;
        private String gameId, appearance;
        private FixturePoster.Model model;
        private FixturePoster ready;
        private boolean building, making;
        private long failedAt = -1;
        /** The model and screen a poster could not be made for, and when: not made again for them until RETRY_MS later. */
        private FixturePoster.Model unmade;
        private int unmadeW, unmadeH;
        private long unmadeAt;
        private int generation;
        private final Set<String> played = new HashSet<>();
        /** Checks only: how many builds and makes were started. */
        public int builds, makes;

        public Run(Context c) {
            this(live(c), (m, w, h) -> FixturePoster.prepare(c.getApplicationContext() != null ? c.getApplicationContext() : c, m, w, h),
                    worker(), mainThread());
            Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
            onMade = () -> Sfx.warm(app, FixturePoster.SOUND);
        }

        public Run(World world, Maker maker, Executor work, Executor main) {
            this.world = world;
            this.maker = maker;
            this.work = work;
            this.main = main;
        }

        /** How long a failed build waits before it is tried again; one short of perfect photos, longer. */
        static final long RETRY_MS = 2 * 60_000L, SHORT_RETRY_MS = 3 * 60_000L;
        private long wait = RETRY_MS;
        /** Checks only: how many builds came back short of four perfect photos. */
        public int incomplete;

        /**
         * Each second (main thread): the game as it stands, what the host shows (w by h), whether the poster is wanted at
         * all (its style chosen, the board up for a football game). Builds and makes as due; never blocks.
         */
        public void tick(Inputs in, boolean wanted, boolean pre, long toKickoffMs, boolean halftime, boolean over, int period, int minute,
                         int w, int h, long now) {
            if (in == null || !wanted || in.gameId == null || in.gameId.isEmpty()) {
                if (!wanted) gone();
                return;
            }
            if (in.gameId.equals(gameId) && played.contains(FT) && over) return;
            String style = PosterTheme.active(in.look) ? in.look + "|" + in.channel + "|" + in.channelLogo
                    + "|" + in.start + "|" + in.match.homeColor + "|" + in.match.awayColor
                    + "|" + in.city + "|" + in.match.venue + "|" + in.fullHome + "|" + in.fullAway
                    + "|" + in.match.homeAlt + "|" + in.match.awayAlt + FixtureKitResolver.reported(in.gameId) : "";
            if (!in.gameId.equals(gameId) || !style.equals(appearance)) {
                boolean sameFixture = in.gameId.equals(gameId);
                appearance = style;
                reset(sameFixture);
                gameId = in.gameId;
            }
            if (!buildDue(pre, toKickoffMs)) return;
            boolean stale = model != null && !model.confirmed && in.confirmed();
            if ((model == null || stale) && !building && (failedAt < 0 || now - failedAt > wait)) build(in, now);
            String window = renderWindow(pre, toKickoffMs, halftime, over, period, minute);
            if (ready != null && !ready.fits(w, h)) {
                ready.recycle();
                ready = null;
            }
            boolean triedHere = model == unmade && w == unmadeW && h == unmadeH && now - unmadeAt < RETRY_MS;
            if (model != null && ready == null && !making && !triedHere && window != null && !played.contains(window) && w > 0 && h > 0) {
                make(w, h, now);
            }
        }

        private void build(Inputs in, long now) {
            building = true;
            builds++;
            int gen = generation;
            work.execute(() -> {
                FixturePoster.Model m = null;
                try {
                    m = FixturePosters.build(in, world);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // tried again later
                }
                FixturePoster.Model got = m;
                main.execute(() -> {
                    if (gen != generation) {
                        if (got != null) got.recycle();
                        return;
                    }
                    building = false;
                    if (got == null) {
                        failedAt = now;
                        wait = RETRY_MS;
                        return;
                    }
                    // not four perfect photos: no poster (the classic card), asked again a while later
                    if (got.panel == null && !FixturePoster.complete(got)) {
                        got.recycle();
                        failedAt = now;
                        wait = SHORT_RETRY_MS;
                        incomplete++;
                        return;
                    }
                    releaseModel();
                    model = got;
                    // made from the older one: made again from this
                    if (ready != null) {
                        ready.recycle();
                        ready = null;
                    }
                });
            });
        }

        private void make(int w, int h, long now) {
            making = true;
            makes++;
            int gen = generation;
            FixturePoster.Model m = model;
            work.execute(() -> {
                FixturePoster p = null;
                try {
                    p = maker.make(m, w, h);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // the classic card then
                }
                FixturePoster got = p;
                main.execute(() -> {
                    if (gen != generation || m != model) {
                        if (got != null) got.recycle();
                        m.recycle();
                        return;
                    }
                    making = false;
                    if (ready != null) ready.recycle();
                    ready = got;
                    if (got == null) {
                        // not made (a photo too small for this screen, no memory): the classic card, tried again later
                        unmade = m;
                        unmadeW = w;
                        unmadeH = h;
                        unmadeAt = now;
                    } else if (onMade != null) {
                        onMade.run();
                    }
                });
            });
        }

        /** A moment is waiting for the poster: a build or a make held back by an earlier miss is tried again at once. */
        public void hurry() {
            failedAt = -1;
            unmade = null;
        }

        /** Whether a poster is made and waiting for a screen w by h. */
        public boolean ready(String game, int w, int h) {
            return ready != null && game != null && game.equals(gameId) && ready.fits(w, h);
        }

        /**
         * At a moment (main thread): the poster made for this game and screen, now the host's to play and recycle; null
         * when it is not ready (the classic card at once). The moment is noted as played, so the next is made in its time.
         */
        public FixturePoster take(String game, String slot, int w, int h) {
            if (!ready(game, w, h)) return null;
            FixturePoster p = ready;
            ready = null;
            played.add(slot);
            // full time's was the last: the pictures let go
            if (FT.equals(slot)) {
                generation++;
                releaseModel();
                building = false;
            }
            return p;
        }

        // An in-flight render owns the bitmaps until its callback, even after a channel change.
        private void releaseModel() {
            if (model != null && !making) model.recycle();
            model = null;
            making = false;
            unmade = null;
        }

        /** Everything let go (another game, the poster switched off, the host gone). */
        public void gone() { reset(false); }

        private void reset(boolean keepMoments) {
            generation++;
            if (ready != null) ready.recycle();
            ready = null;
            releaseModel();
            building = false;
            failedAt = -1;
            if (!keepMoments) played.clear();
            gameId = null;
        }

        /** Checks only: the model built, or null. */
        public FixturePoster.Model model() {
            return model;
        }

        private static ExecutorService pool;

        private static synchronized Executor worker() {
            if (pool == null) {
                pool = Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(() -> {
                        try {
                            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        } catch (RuntimeException ignored) {
                            // as it is
                        }
                        r.run();
                    }, "fixture-poster");
                    t.setDaemon(true);
                    return t;
                });
            }
            return pool;
        }

        private static Executor mainThread() {
            Handler h = new Handler(Looper.getMainLooper());
            return h::post;
        }
    }

    // ---- ESPN's roster, for the players (football) ---------------------------------------------------------------------

    /** Pure: ESPN's headshot of a footballer by his id; "" for none. */
    static String headshot(String id) {
        if (id == null || id.trim().isEmpty()) return "";
        return "https://a.espncdn.com/i/headshots/soccer/players/full/" + id.trim() + ".png";
    }

    /** Pure: a club's ESPN roster ("soccer/eng.1" and 359); "" for none. */
    static String rosterUrl(String league, String team) {
        if (league == null || league.isEmpty() || team == null || team.trim().isEmpty()) return "";
        return "https://site.api.espn.com/apis/site/v2/sports/" + league + "/teams/" + team.trim().toLowerCase(Locale.ROOT) + "/roster";
    }

    /**
     * Pure: how well known a footballer is (higher is better): his goals, games, line and shirt, less for an injury; NaN
     * for a goalkeeper, who is never shown.
     */
    static double fame(JSONObject a) {
        JSONObject pos = a.optJSONObject("position");
        String at = pos == null ? "" : pos.optString("abbreviation", "");
        if ("G".equals(at) || "GK".equals(at)) return Double.NaN;
        boolean hurt = a.optJSONArray("injuries") != null && a.optJSONArray("injuries").length() > 0;
        double goals = rosterStat(a, "totalGoals"), games = rosterStat(a, "appearances");
        double line = "F".equals(at) ? 3 : "M".equals(at) ? 2 : 0;
        int no = shirt(a.optString("jersey", ""));
        double number = no == 7 || no == 9 || no == 10 || no == 11 ? 2.5 : no > 0 && no <= 11 ? 1 : 0;
        return goals * 10 + Math.min(games, 60) * 0.5 + line + number - (hurt ? 8 : 0);
    }

    /** A season's total from ESPN's roster statistics (its categories' stats by name); 0 for none. */
    private static double rosterStat(JSONObject a, String name) {
        JSONObject st = a.optJSONObject("statistics");
        JSONObject splits = st == null ? null : st.optJSONObject("splits");
        JSONArray cats = splits == null ? null : splits.optJSONArray("categories");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject cat = cats.optJSONObject(i);
            JSONArray stats = cat == null ? null : cat.optJSONArray("stats");
            for (int j = 0; stats != null && j < stats.length(); j++) {
                JSONObject one = stats.optJSONObject(j);
                if (one != null && name.equals(one.optString("name"))) return one.optDouble("value", 0);
            }
        }
        return 0;
    }

    private static int shirt(String n) {
        try {
            return Integer.parseInt(n == null ? "" : n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
