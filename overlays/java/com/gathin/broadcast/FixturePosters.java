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

    /**
     * The card reveal's styles: the fixture poster (the default), the eleven matchday looks and Auto (PosterLooks: a look
     * without its photos for the game takes the next in their order, the fixture poster last), the classic card.
     */
    public static final String POSTER = "poster", CLASSIC = "classic";
    /** In the menus' order: the fixture poster, the eleven looks, Auto, the classic card. */
    public static final String[] MODES = modes();
    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "card_reveal", SYNC = "board.card_reveal";

    private static String[] modes() {
        String[] out = new String[PosterLooks.NAMES.length + 3];
        out[0] = POSTER;
        System.arraycopy(PosterLooks.NAMES, 0, out, 1, PosterLooks.NAMES.length);
        out[out.length - 2] = PosterLooks.AUTO;
        out[out.length - 1] = CLASSIC;
        return out;
    }

    /** Pure: a choice as saved (anything else: the default, the poster). */
    public static String of(String v) {
        if (CLASSIC.equals(v)) return CLASSIC;
        return PosterLooks.known(v) ? v : POSTER;
    }

    /** Pure: whether a choice shows a poster at the card's moments (the fixture poster's or a matchday look's), not the classic card. */
    public static boolean poster(String v) {
        return !CLASSIC.equals(of(v));
    }

    /** Pure: the sound a reveal asks for: the poster its rush (FixturePoster.SOUND), the classic card its swish. */
    public static String revealSound(boolean poster) {
        return poster ? FixturePoster.SOUND : Sfx.SWISH;
    }

    /** Pure: a choice in the menus' words. */
    public static String words(String v) {
        String m = of(v);
        if (CLASSIC.equals(m)) return "Classic card";
        return POSTER.equals(m) ? "Fixture poster" : PosterLooks.words(m);
    }

    /** Pure: the choice step away in MODES' order, round from the last to the first (either way). */
    public static String step(String v, int step) {
        String m = of(v);
        int at = 0;
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) at = i;
        int n = MODES.length;
        return MODES[((at + step) % n + n) % n];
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
        return poster(style) && moment(slot) && ready;
    }

    // ---- the settings' preview -----------------------------------------------------------------------------------------

    /** The moments a preview plays at, in the menus' order: before kick-off, half time, full time. */
    public static final String[] MOMENTS = {PRE, HT, FT};

    /** Pure: a moment as chosen (anything else: before kick-off). */
    public static String momentOf(String slot) {
        return HT.equals(slot) ? HT : FT.equals(slot) ? FT : PRE;
    }

    /** Pure: a moment in the menus' words. */
    public static String momentWords(String slot) {
        String m = momentOf(slot);
        return HT.equals(m) ? "Half time" : FT.equals(m) ? "Full time" : "Kick-off";
    }

    /** Pure: the moment a step away in MOMENTS' order, round from the last to the first (either way). */
    public static String stepMoment(String slot, int step) {
        String m = momentOf(slot);
        int at = 0;
        for (int i = 0; i < MOMENTS.length; i++) if (MOMENTS[i].equals(m)) at = i;
        int n = MOMENTS.length;
        return MOMENTS[((at + step) % n + n) % n];
    }

    /**
     * Pure: the score a preview shows at a moment: none before kick-off (VS); at half and full time the board's own when
     * the match is on it (board: {home, away}, each 0 or more), else a made-up one (1-0 at half time, 2-1 at full time),
     * so the middle is seen as it will be.
     */
    public static int[] previewScore(String slot, int[] board) {
        String m = momentOf(slot);
        if (PRE.equals(m)) return null;
        if (board != null && board.length >= 2 && board[0] >= 0 && board[1] >= 0) return new int[]{board[0], board[1]};
        return HT.equals(m) ? new int[]{1, 0} : new int[]{2, 1};
    }

    /**
     * Pure: what a preview says when the look that came up is not the one chosen (the chosen one could not be made for
     * this match, so the next that could stands in, as at the moment itself): {its heading, its line}, each short enough
     * for a small note; null when it is the one chosen, or Auto chose it. made: FixturePoster.lookName, or CLASSIC for
     * the classic card.
     */
    public static String[] previewNote(String chosen, String made) {
        String c = of(chosen);
        if (made == null || made.isEmpty() || c.equals(made) || PosterLooks.AUTO.equals(c)) return null;
        return new String[]{words(c) + " can't be made", words(made) + " instead for this match"};
    }

    /** The competitions whose players' photos are surest to be there (ESPN's slugs): a preview's game from these first. */
    static final String[] PREVIEW_FIRST = {"eng.1", "uefa.champions", "esp.1", "ita.1", "ger.1", "fra.1", "uefa.europa", "eng.fa", "eng.league_cup"};

    /**
     * Pure: how well a game suits a preview when the channel has no match (the lower the better): one of PREVIEW_FIRST
     * before the rest, then one being played, the next to kick off, one finished; among those the nearest to now
     * (toKickMs: its kick-off from now, either way).
     */
    public static long previewRank(String slug, boolean live, boolean pre, long toKickMs) {
        int rest = 1;
        for (String s : PREVIEW_FIRST) if (s.equals(slug)) rest = 0;
        int when = live ? 0 : pre ? 1 : 2;
        long far = Math.min(Math.abs(toKickMs) / 60_000L, 999_999L);
        return rest * 10_000_000L + when * 1_000_000L + far;
    }

    // ---- the players ---------------------------------------------------------------------------------------------------

    /** One player as the line-ups (ESPN's rows) or the club's roster have him. */
    public static final class Starter {
        public String name = "", id = "", pos = "", headshot = "";
        /** His role in words where a list gives one beyond his position ("Head Coach": the staff, never shown; PosterPlayers). */
        public String role = "";
        public boolean starter, keeper;
        /** Out injured or suspended, as his roster says (the matchday posters take him only when too few others are left). */
        public boolean out;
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
                s.role = pos == null ? "" : pos.optString("displayName", pos.optString("name", ""));
                s.keeper = keeper(s.pos, "");
                JSONArray hurt = a.optJSONArray("injuries");
                JSONObject status = a.optJSONObject("status");
                s.out = hurt != null && hurt.length() > 0
                        || status != null && PosterPlayers.outStatus(status.optString("type", "") + " " + status.optString("name", ""));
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
        c.role = s.role;
        c.out = s.out;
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
        /** The look chosen (of: the fixture poster, a matchday look or Auto). */
        public String look = POSTER;
        /** The channel it is watched on: its name and its logo's address ("" for none), the ground's town ("" when not known). */
        public String channel = "", channelLogoUrl = "", city = "";
        /** The time zone the poster's day and time are in. */
        public java.time.ZoneId zone = java.time.ZoneId.systemDefault();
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

        /** A player's photos for the poster, best first, {address, kit}: empty for none. */
        List<String[]> photos(Starter who, String club, String clubId);

        /** His eyes in a photo (eyesOf): {middle x, middle y, apart, confidence, faces found}; null when it cannot be looked at. */
        float[] eyes(Bitmap photo);

        /** A picture fetched (kept on disk) and decoded to about px across, a copy of its own; null for none. */
        Bitmap picture(String url, int px);

        /** The ground's picture (Stadiums), null for none. */
        Bitmap stadium(String venue, String homeClub, String homeId);

        /** The poster worker's artwork (its plates, athletes and kits: PosterArt), null for none. */
        default PosterArt art() {
            return null;
        }
    }

    /** A player's photo is decoded to no less than this many pixels across (the cut-outs are 500 to 700). */
    static final int PHOTO_PX = 500;
    /** The most players tried a side for two perfect photos. */
    static final int TRIES = 8;
    /** The crests and the competition's logo are decoded to about this many. */
    static final int MARK_PX = 256;

    /**
     * The poster's model for a game: its players, kits, crests, ground and competition; a matchday look's when one is
     * chosen and can be made (matchday), else the fixture poster's. Off the main thread.
     */
    public static FixturePoster.Model build(Inputs in, World w) {
        if (PosterLooks.known(in.look)) {
            FixturePoster.Model md = matchday(in, w);
            if (md != null) return md;
        }
        BroadcastData.Match m = in.match;
        FixturePoster.Model md = new FixturePoster.Model();
        md.gameId = in.gameId;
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
        JSONObject fm = null;
        if (md.confirmed && in.fotmob != null) {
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
            if (!url.isEmpty()) roster = roster(w.json(url));
            // the players in their order (never the goalkeeper), each tried until two have a perfect photo
            List<Starter> picks = choose(away ? in.awayLineup : in.homeLineup, captains(fm, away), roster, TRIES);
            int got = 0;
            for (Starter who : picks) {
                if (got >= 2) break;
                FixturePoster.Player p = side.players[got];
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
        md.stadium = w.stadium(md.venue, m.homeName, m.homeId);
        return md;
    }

    /**
     * A matchday look's model for the card reveal (in.look: one of PosterLooks or Auto): the game's names, the kits worn,
     * the crests and the competition's logos, the channel's logo, the ground, and each side's players' photos (the
     * worker's athletes first, then the poster's order: the line-ups' or the rosters', never the staff, the injured last),
     * fetched as each look of its chain needs them; the first look they make, with the worker's plate for it. Null when
     * none can be made (the fixture poster's then). Off the main thread.
     */
    static FixturePoster.Model matchday(Inputs in, World w) {
        // the user's own artwork with the players in it, before any look made from photos
        FixturePoster.Model own = fullArt(in, w);
        if (own != null) return own;
        List<PosterTheme> chain = PosterLooks.chain(in.look, ComingUp.FOOTBALL, in.gameId);
        if (chain.isEmpty()) return null;
        BroadcastData.Match m = in.match;
        MatchdayPoster.Data d = null;
        boolean kept = false;
        try {
            d = words(in, w);
            if (MatchdayPanels.needsGround(chain)) d.stadium = w.stadium(d.venue, m.homeName, m.homeId);
            String[] types = (String[]) kits(Worn.get(in.gameId), m.homeColor, m.homeAlt, m.awayColor, m.awayAlt)[0];
            Set<String> used = new HashSet<>();
            PosterArt art = w.art();
            PosterArt.Fixture fx = art == null ? null : art.fixture(in.gameId, System.currentTimeMillis());
            MatchdayPanels.worker(d, fx, art, used);
            // the captains (FotMob's) once the line-ups are in; its ground's town where ESPN gave none
            JSONObject fm = null;
            if (in.fotmob != null && (in.confirmed() || d.city.isEmpty())) {
                try {
                    fm = in.fotmob.call();
                } catch (Exception ignored) {
                    // no captains then
                }
            }
            if (d.city.isEmpty()) d.city = fotmobCity(fm);
            MatchdayPanels.Fill[] fills = new MatchdayPanels.Fill[2];
            for (int s = 0; s < 2; s++) {
                boolean away = s == 1;
                String clubId = away ? m.awayId : m.homeId;
                String url = rosterUrl(in.espnLeague, clubId);
                List<Starter> roster = url.isEmpty() ? new ArrayList<>() : roster(w.json(url));
                List<Starter> order = PosterPlayers.order(away ? in.awayLineup : in.homeLineup, captains(in.confirmed() ? fm : null, away),
                        roster, MatchdayPanels.MOST_PICS, MatchdayPanels.TRIES);
                fills[s] = new MatchdayPanels.Fill(away ? d.away : d.home, w, order, away ? m.awayName : m.homeName, clubId, types[s], used);
            }
            for (PosterTheme t : chain) {
                if (!MatchdayPanels.ready(t, d, fills)) continue;
                d.theme = t;
                PlateSource plates = art;
                d.plate = plates == null ? null : plates.plate(t, in.gameId, d.compSlug, 1080, t.heightFor(1080));
                FixturePoster.Model md = new FixturePoster.Model();
                md.gameId = in.gameId;
                md.confirmed = in.confirmed();
                md.home.name = d.home.name;
                md.away.name = d.away.name;
                md.home.body = d.home.kit;
                md.away.body = d.away.kit;
                md.matchday = d;
                kept = true;
                return md;
            }
            return null;
        } finally {
            if (!kept && d != null) d.recycle();
        }
    }

    /**
     * The card reveal's poster from the user's own artwork (PosterArt's full-art plates: the fixture's, else its two
     * sides', the home side on the left), in the look PosterLooks.withPeople gives for in.look (the chosen one when it has
     * one, else the first in the family's order that has); only the poster's words drawn on it, the picture whole, the
     * same picture before kick-off, at half time and at full time. Null when the game has none. Off the main thread.
     */
    static FixturePoster.Model fullArt(Inputs in, World w) {
        PosterArt art = w.art();
        BroadcastData.Match m = in.match;
        if (art == null || m == null) return null;
        String home = m.homeId == null ? "" : m.homeId, away = m.awayId == null ? "" : m.awayId;
        List<PosterTheme> tries = PosterLooks.peopleChain(in.look, art.peopleLooks(in.gameId, ComingUp.FOOTBALL, home, away), in.gameId);
        for (PosterTheme t : tries) {
            PosterArt.Plate e = art.entry(t, in.gameId, ComingUp.FOOTBALL, home, away);
            // decoded about as big as the reveal draws it (the screen's height, give or take)
            int ph = 1080, pw = e != null && e.w > 0 && e.h > 0 ? Math.round(1080f * e.w / e.h) : Math.round(1080f * t.aspectW / t.aspectH);
            Bitmap plate = art.picture(e, pw, ph);
            if (plate == null) continue;
            MatchdayPoster.Data d = words(in, w);
            d.theme = t;
            MatchdayPanels.people(d, plate, e);
            FixturePoster.Model md = new FixturePoster.Model();
            md.gameId = in.gameId;
            md.confirmed = in.confirmed();
            md.home.name = d.home.name;
            md.away.name = d.away.name;
            md.home.body = d.home.kit;
            md.away.body = d.away.kit;
            md.matchday = d;
            return md;
        }
        return null;
    }

    /**
     * What a matchday look's poster says and shows of the game (off the main thread: it may fetch, through w): the names,
     * the kits worn, the competition, the ground, the time, the crests and logos and the channel's logo; no photos.
     */
    static MatchdayPoster.Data words(Inputs in, World w) {
        BroadcastData.Match m = in.match;
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        d.fixtureId = in.gameId;
        d.sport = ComingUp.FOOTBALL;
        d.home.name = m.homeName == null ? "" : m.homeName;
        d.away.name = m.awayName == null ? "" : m.awayName;
        d.home.code = m.homeShort == null ? "" : m.homeShort;
        d.away.code = m.awayShort == null ? "" : m.awayShort;
        int[] cols = (int[]) kits(Worn.get(in.gameId), m.homeColor, m.homeAlt, m.awayColor, m.awayAlt)[1];
        if (cols[0] != 0) d.home.kit = cols[0];
        if (cols[1] != 0) d.home.trim = cols[1];
        if (cols[2] != 0) d.away.kit = cols[2];
        if (cols[3] != 0 && cols[3] != cols[2]) d.away.trim = cols[3];
        d.comp = m.compName == null ? "" : m.compName;
        d.compSlug = m.compId == null ? "" : m.compId;
        d.compShades = FixturePoster.compShades(in.kind, m.compId, m.compName);
        d.venue = m.venue == null ? "" : m.venue;
        d.city = in.city == null ? "" : in.city;
        d.start = m.kickoff;
        d.zone = in.zone == null ? java.time.ZoneId.systemDefault() : in.zone;
        d.channel = MatchdayPanels.channelWords(in.channel);
        d.home.crest = MatchdayPanels.picture(w, m.homeCrestUrl, MARK_PX);
        d.away.crest = MatchdayPanels.picture(w, m.awayCrestUrl, MARK_PX);
        MatchdayPanels.logos(w, d, m.compLogoUrl, m.compLightUrl, MARK_PX);
        d.channelLogo = MatchdayPanels.picture(w, in.channelLogoUrl, 360);
        return d;
    }

    /** Pure: the ground's town in FotMob's match details (its info box's stadium), "" for none. */
    static String fotmobCity(JSONObject fm) {
        JSONObject content = fm == null ? null : fm.optJSONObject("content");
        JSONObject facts = content == null ? null : content.optJSONObject("matchFacts");
        JSONObject info = facts == null ? null : facts.optJSONObject("infoBox");
        JSONObject ground = info == null ? null : info.optJSONObject("Stadium");
        return ground == null ? "" : ground.optString("city", "");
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

            @Override public Bitmap picture(String url, int px) {
                return PlayerFaces.picture(app, url, px);
            }

            @Override public Bitmap stadium(String venue, String homeClub, String homeId) {
                return Stadiums.picture(app, venue, homeClub, homeId);
            }

            @Override public PosterArt art() {
                return PosterArt.shared(app);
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
        private String gameId;
        /** The look the poster is made in (of: Inputs.look); another chosen: made again in it. */
        private String look;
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
            if (!in.gameId.equals(gameId) || !of(in.look).equals(look)) {
                gone();
                gameId = in.gameId;
                look = of(in.look);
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
                    building = false;
                    if (gen != generation) {
                        if (got != null) got.recycle();
                        return;
                    }
                    if (got == null) {
                        failedAt = now;
                        wait = RETRY_MS;
                        return;
                    }
                    // not four perfect photos: no poster (the classic card), asked again a while later
                    if (!FixturePoster.complete(got)) {
                        got.recycle();
                        failedAt = now;
                        wait = SHORT_RETRY_MS;
                        incomplete++;
                        return;
                    }
                    if (model != null) model.recycle();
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
                    making = false;
                    if (gen != generation || m != model) {
                        if (got != null) got.recycle();
                        return;
                    }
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

        /** What a preview hands back (main thread): the poster made, the host's to play and recycle; null when none could be. */
        public interface Got {
            void poster(FixturePoster p);
        }

        /** Each preview its own: one asked for again, or let go, drops the one before as it comes back. */
        private int previews;

        /**
         * The settings' preview (the family: "a setting where I can preview the card posters and they'll come up on
         * screen"): a game's poster in in.look, built and made off the main thread as a moment's is (the chosen look, the
         * next that can be made, the fixture poster), handed to got on the main thread. None of the run's own state is
         * touched, so the match's own moments come as they would have.
         */
        public void preview(Inputs in, int w, int h, Got got) {
            int gen = ++previews;
            if (in == null || w <= 0 || h <= 0) {
                got.poster(null);
                return;
            }
            work.execute(() -> {
                FixturePoster p = null;
                FixturePoster.Model m = null;
                try {
                    m = FixturePosters.build(in, world);
                    // short of its pictures: no poster (the host shows the classic card, as at the moment itself)
                    if (m != null && FixturePoster.complete(m)) p = maker.make(m, w, h);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // none then
                } finally {
                    // the poster keeps copies of what it needs
                    if (m != null) m.recycle();
                }
                FixturePoster out = p;
                main.execute(() -> {
                    if (gen != previews) {
                        if (out != null) out.recycle();
                        return;
                    }
                    if (out != null && onMade != null) onMade.run();
                    got.poster(out);
                });
            });
        }

        /** A preview asked for and not yet handed back is let go (Back, or the host gone). */
        public void previewGone() {
            previews++;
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
            if (FT.equals(slot) && model != null) {
                model.recycle();
                model = null;
                building = false;
            }
            return p;
        }

        /** Everything let go (another game, the poster switched off, the host gone). */
        public void gone() {
            generation++;
            if (ready != null) ready.recycle();
            ready = null;
            if (model != null) model.recycle();
            model = null;
            building = making = false;
            failedAt = -1;
            played.clear();
            unmade = null;
            gameId = null;
            look = null;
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

    /**
     * The card posters' own thread (Run's: one making at a time, at background priority), for what else is made from the
     * same pictures (the poster pop-ups' cards, PosterPops), so the two never decode at once.
     */
    public static Executor worker() {
        return Run.worker();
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
