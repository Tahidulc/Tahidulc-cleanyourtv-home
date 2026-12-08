package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Try scoreboards (the TV's and the phone's test screen): invented clubs in different kits, the moments a board can be
 * shown, and the clock's choices. Nothing real: the clubs, their crests (EditorStill's shields) and the players are made
 * up and drawn in code, so a preview never needs a real club, a download or a game being played.
 */
public final class TrySamples {
    private TrySamples() {
    }

    // ---- the clubs ---------------------------------------------------------------------------------------------------

    /** An invented club: its name, its code on the board, a made-up id, and its kit (body, second colour; 0: none known). */
    public static final class Club {
        public final String name, code, id, kit;
        public final int body, alt;

        Club(String name, String code, String id, String kit, int body, int alt) {
            this.name = name;
            this.code = code;
            this.id = id;
            this.kit = kit;
            this.body = body;
            this.alt = alt;
        }

        /** The crest's colour: its kit's, or a plain grey for a club with no colours known. */
        public int crestColour() {
            if (body == 0) return 0xFF6B7280;
            return TilesBoard.light(body) ? (alt != 0 ? alt : 0xFF374151) : body;
        }
    }

    /** Striped, hooped, halved and sashed (TilesBoard draws their shirts by these names), plain, two-colour, and none. */
    public static final Club NORTHGATE = new Club("Northgate Rovers", "NGR", "try-ngr", "Stripes", 0xFFFFFFFF, 0xFFC8102E),
            HARBOURSIDE = new Club(EditorStill.HOME_NAME, EditorStill.HOME, "try-har", "Solid", EditorStill.HOME_COLOUR, 0),
            EASTMERE = new Club("Eastmere Athletic", "EAS", "try-eas", "Hoops", 0xFFFFFFFF, 0xFF0B7A3E),
            SOUTHWICK = new Club("Southwick Town", "SOU", "try-sou", "Two-colour", 0xFFF2C300, 0xFF111111),
            KINGSFORD = new Club("Kingsford United", "KIN", "try-kin", "Halves", 0xFF1D4F9C, 0xFFFFFFFF),
            FERNHILL = new Club("Fernhill", "FER", "try-fer", "Sash", 0xFFFFFFFF, 0xFF6A2C91),
            MILLBROOK = new Club(EditorStill.AWAY_NAME, EditorStill.AWAY, "try-mil", "Solid", EditorStill.AWAY_COLOUR, 0),
            ASHBY = new Club("Ashby Wanderers", "ASH", "try-ash", "No colours", 0, 0),
            WESTVALE = new Club("Westvale City", "WES", "try-wes", "Solid", 0xFF5AAEE5, 0xFFFFFFFF);

    /** The other clubs of the full-time table. */
    private static final Club[] TABLE_ONLY = {
            new Club("Riverton", "RIV", "try-riv", "Solid", 0xFF8B1E2D, 0),
            new Club("Oakham Forest", "OAK", "try-oak", "Solid", 0xFF1F6B3A, 0),
            new Club("Brackley", "BRA", "try-bra", "Solid", 0xFF26324F, 0)};

    /** Two clubs that meet, and what the pairing shows. */
    public static final class Pairing {
        public final Club home, away;

        Pairing(Club home, Club away) {
            this.home = home;
            this.away = away;
        }

        public String label() {
            return home.name + " v " + away.name + "  (" + home.kit.toLowerCase(Locale.ROOT) + " v " + away.kit.toLowerCase(Locale.ROOT) + ")";
        }
    }

    public static final Pairing[] PAIRINGS = {
            new Pairing(NORTHGATE, HARBOURSIDE),
            new Pairing(EASTMERE, SOUTHWICK),
            new Pairing(KINGSFORD, FERNHILL),
            new Pairing(WESTVALE, ASHBY),
            new Pairing(HARBOURSIDE, MILLBROOK)};

    /** A stand-in crest for a club: a shield in its colour with its letter, px square. */
    public static Bitmap crest(Club c, int px) {
        return EditorStill.crest(c.crestColour(), c.code, px);
    }

    /**
     * A stand-in for a player's photo: a head and shoulders in the club's colour on nothing (as the cut-outs are), px square.
     * Only for the substitution's player coming on: the one going off has none, his initials then.
     */
    public static Bitmap player(int colour, int px) {
        int s = Math.max(16, px);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int shirt = BoardColours.opaque(colour == 0 ? 0xFF6B7280 : colour);
        p.setColor(shirt);
        Path body = new Path();
        body.moveTo(s * 0.08f, s);
        body.quadTo(s * 0.12f, s * 0.68f, s * 0.5f, s * 0.64f);
        body.quadTo(s * 0.88f, s * 0.68f, s * 0.92f, s);
        body.close();
        cv.drawPath(body, p);
        p.setColor(0xFFC99A74);
        cv.drawRect(s * 0.43f, s * 0.52f, s * 0.57f, s * 0.67f, p);
        cv.drawOval(s * 0.33f, s * 0.18f, s * 0.67f, s * 0.58f, p);
        p.setColor(0xFF2B1D14);
        cv.drawArc(s * 0.32f, s * 0.15f, s * 0.68f, s * 0.47f, 180, 180, true, p);
        return b;
    }

    /** The substitution's rows ({type, minute, side, on, on id, off, off id}) for side "home" or "away" (the TV's form). */
    public static List<String[]> subRows(String side) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{"Substitution", "67'", side, "Sam Example", "", "Joe Sample", ""});
        return out;
    }

    /** The players the cards and goals name. */
    public static final String SCORER = "Alex Example", BOOKED = "Ben Sample", SENT_OFF = "Carl Demo";

    // ---- the competitions --------------------------------------------------------------------------------------------

    /** The competitions with a look of their own the boards know beside the app's list ({slug, name}). */
    static final String[][] MORE = {{"eng.3", "League One"}, {"eng.4", "League Two"}, {"ned.1", "Eredivisie"},
            {"por.1", "Primeira Liga"}, {"usa.1", "MLS"}, {"mex.1", "Liga MX"}};

    /** Pure: every football competition to try, {slug, name}: the app's (F1 left out: its board is no match's), then MORE. */
    public static List<String[]> competitions(List<String[]> app) {
        List<String[]> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        if (app != null) for (String[] c : app) {
            if (c == null || c.length < 2 || "f1".equals(c[0]) || seen.contains(c[0])) continue;
            seen.add(c[0]);
            out.add(new String[]{c[0], c[1]});
        }
        for (String[] c : MORE) if (!seen.contains(c[0])) out.add(c);
        return out;
    }

    // ---- the moments and the clock -------------------------------------------------------------------------------------

    /** What can be played on the board, as its own code plays it. */
    public enum Moment {
        OPEN("Open"), CLOSE("Close"), GOAL_HOME("Goal, home"), GOAL_AWAY("Goal, away"), YELLOW("Yellow card"), RED("Red card"),
        SUB("Substitution"), ADDED("Added time +4"), HALF_TIME("Half-time"), FULL_TIME("Full-time"), TABLE("Full-time table"),
        PENS("Penalties");

        public final String label;

        Moment(String label) {
            this.label = label;
        }
    }

    /** The clock's choices: running from kick-off, or put at the first half's or the second's added time. */
    public enum Clock {
        RUN("From 0:00", 0, 1, 0), FIRST_ADDED("45+2", 47 * 60, 1, 3), SECOND_ADDED("90+4", 94 * 60, 2, 5);

        public final String label;
        /** Where it starts (seconds), its half, and the minutes put up for that half then. */
        public final int start, half, added;

        Clock(String label, int start, int half, int added) {
            this.label = label;
            this.start = start;
            this.half = half;
            this.added = added;
        }
    }

    /** The minutes added the Added time moment puts up. */
    public static final int ADDED_MINS = 4;

    /**
     * Pure: the clock's words at total seconds into the game in a half, with announced minutes put up for it (0: none):
     * {clock ("47:12"), the tab ("+3", or "" before the half's last minute or with none put up), "1" in added time else ""}.
     */
    public static String[] clockAt(long total, int half, int announced) {
        long s = Math.max(0, total);
        int m = (int) (s / 60);
        int end = half <= 1 ? 45 : 90;
        String clock = String.format(Locale.UK, "%02d:%02d", m, s % 60);
        String added = m >= end - 1 && announced > 0 ? "+" + announced : "";
        return new String[]{clock, added, m >= end ? "1" : ""};
    }

    /** A game id whose shootout the boards draw in the clock's place (BoardFx.pensInClock), the same every time. */
    public static final String GAME_ID = pensGame();

    private static String pensGame() {
        for (int i = 1; i < 64; i++) if (BoardFx.pensInClock("try-" + i)) return "try-" + i;
        return "try-1";
    }

    /** The shootout's kicks so far: home and away, scored (true) or missed. */
    public static final boolean[] PENS_HOME = {true, true, false, true}, PENS_AWAY = {true, false, true};

    // ---- the full-time table -------------------------------------------------------------------------------------------

    /**
     * The full-time page's settings (FullTime.page) for a pairing at a score in a competition, dressed as a look (its
     * Style's name): a made-up table round the two clubs, and made-up stats; the crests the stand-ins.
     */
    public static JSONObject fullTime(Pairing pr, String slug, String compName, int hs, int as, String look, int crestPx) throws JSONException {
        BroadcastData.Match m = new BroadcastData.Match();
        m.homeName = pr.home.name;
        m.awayName = pr.away.name;
        m.homeShort = pr.home.code;
        m.awayShort = pr.away.code;
        m.homeColor = pr.home.body;
        m.awayColor = pr.away.body;
        m.homeAlt = pr.home.alt;
        m.awayAlt = pr.away.alt;
        m.homeId = pr.home.id;
        m.awayId = pr.away.id;
        m.compId = slug == null ? "" : slug;
        m.compName = compName == null ? "" : compName;
        // seven clubs, the home side second and the away side fifth before the result
        List<Club> clubs = new ArrayList<>();
        clubs.add(pr.home);
        clubs.add(pr.away);
        for (Club c : new Club[]{TABLE_ONLY[0], TABLE_ONLY[1], WESTVALE, TABLE_ONLY[2], ASHBY, NORTHGATE, MILLBROOK, HARBOURSIDE}) {
            if (clubs.size() < 7 && !c.id.equals(pr.home.id) && !c.id.equals(pr.away.id)) clubs.add(c);
        }
        Club[] order = {clubs.get(2), clubs.get(0), clubs.get(3), clubs.get(4), clubs.get(1), clubs.get(5), clubs.get(6)};
        List<FullTime.Club> base = new ArrayList<>();
        int[] pts = {34, 31, 30, 28, 27, 25, 22};
        for (int i = 0; i < order.length; i++) {
            Club c = order[i];
            FullTime.Club t = new FullTime.Club();
            t.id = c.id;
            t.name = c.name;
            t.shortName = c.name;
            t.p = 15;
            t.pts = pts[i];
            t.gf = 26 - i * 2;
            t.ga = 14 + i;
            base.add(t);
        }
        List<FullTime.Club> slice = FullTime.slice(FullTime.after(FullTime.sorted(base), pr.home.id, pr.away.id, hs, as, false),
                pr.home.id, pr.away.id);
        JSONObject espn = new JSONObject().put("boxscore", new JSONObject().put("teams", new JSONArray()
                .put(team(pr.home.id, 57, 14, 6, 7, 9, 2, 0))
                .put(team(pr.away.id, 43, 8, 3, 4, 12, 3, 1))));
        List<FullTime.Stat> stats = FullTime.stats(espn, null, pr.home.id);
        JSONObject o = FullTime.page(m, new int[]{hs, as}, slice, stats, look == null ? "" : look);
        o.put("sound", false);
        String hc = BroadcastData.image(crest(pr.home, crestPx), null, true), ac = BroadcastData.image(crest(pr.away, crestPx), null, true);
        if (hc != null) o.getJSONObject("home").put("crest", hc);
        if (ac != null) o.getJSONObject("away").put("crest", ac);
        return o;
    }

    private static JSONObject team(String id, int poss, int shots, int on, int corners, int fouls, int yellow, int red) throws JSONException {
        String[] names = {"possessionPct", "totalShots", "shotsOnTarget", "wonCorners", "foulsCommitted", "yellowCards", "redCards"};
        int[] v = {poss, shots, on, corners, fouls, yellow, red};
        JSONArray st = new JSONArray();
        for (int i = 0; i < names.length; i++) st.put(new JSONObject().put("name", names[i]).put("value", v[i]));
        return new JSONObject().put("team", new JSONObject().put("id", id)).put("statistics", st);
    }
}
