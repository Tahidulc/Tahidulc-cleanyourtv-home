package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The facts the strip under the board turns through before kick-off (PreStrip), the same on Homefield TV and the phone,
 * from what both already read before a game: ESPN's summary (each side's last five, the table, the leaders, the prices'
 * win chance, the referee, the line-ups and their shapes, the meetings this season) and FotMob's match details (the
 * head to head, each side's run, the referee, the weather at the ground). Only real facts: one whose figures aren't
 * there is left out, never guessed. A club the family follows (their starred clubs) has a fact of its own first.
 *
 * <p>The rotation: their club's fact, the ground and the kick-off, the head to head, each side's form, the table, the
 * win chance, a scorer or two in form, a streak or two, a long-awaited visit, the line-ups, the referee, the weather.
 * Turn keeps the place in it when the facts are read again. Pure, for the tests: built off the main thread.
 */
public final class PreFacts {
    private PreFacts() {}

    /** Each fact's small icon (PreStrip draws them). */
    public static final String PIN = "pin", H2H = "h2h", FORM = "form", TABLE = "table", CHANCE = "chance", BOOT = "boot",
            STREAK = "streak", SHIRT = "shirt", WHISTLE = "whistle", SKY = "sky", STAR = "star";

    /** One line of the strip: its icon, its words, and a key that stays the same as it is read again. */
    public static final class Fact {
        public final String icon, text, key;

        public Fact(String key, String icon, String text) {
            this.key = key;
            this.icon = icon;
            this.text = text;
        }

        @Override public String toString() {
            return key + ": " + text;
        }
    }

    /** What the facts are made from (each app fills it from its own reads, off the main thread); unknown left empty. */
    public static final class Input {
        /** The clubs as words say them ("Riverside"), their codes ("RIV"), ESPN's ids. */
        public String home = "", away = "", homeCode = "", awayCode = "", homeId = "", awayId = "";
        /** The ground ("Riverside Park") and the kick-off (ms; 0 unknown), now (ms). */
        public String venue = "";
        public long kickoff, now;
        /** The side the family follows: 1 home, 2 away, 0 neither. */
        public int mine;
        /** ESPN's: each side's last five ({"W", for, against, opponent, "@"/"vs", competition}, oldest first). */
        public List<String[]> homeLast = new ArrayList<>(), awayLast = new ArrayList<>();
        /** ESPN's scoreboard's form when the summary has no last five ("WWDLW", oldest first), "" unknown. */
        public String homeForm = "", awayForm = "";
        /** ESPN's table {team id, name, rank, points, played}. */
        public List<String[]> table = new ArrayList<>();
        /** ESPN's leaders {"home"/"away", what, player, value as given}. */
        public List<String[]> leaders = new ArrayList<>();
        /** ESPN's meetings this season {year, home, home goals, away, away goals, date, id, home id, away id}, newest first. */
        public List<String[]> meetings = new ArrayList<>();
        /** The win chance before kick-off {home %, draw %, away %}; null without. */
        public int[] win;
        /** FotMob's head to head (its h2h, or the content with it), each side's run (teamForm), its team ids. */
        public JSONObject h2h;
        public JSONArray homeRun, awayRun;
        public int homeTeamId, awayTeamId;
        /** The referee and his country ("" unknown). */
        public String referee = "", refereeCountry = "";
        /** Whether both line-ups are in, and their shapes ("4-3-3", "" unknown); how to open them ("press OK", "tap"). */
        public boolean lineups;
        public String homeShape = "", awayShape = "", open = "press OK";
        /** The weather at the ground (FotMob's, BoardFx.sky's), its wind in km/h (-1 unknown); null without. */
        public BoardFx.Sky sky;
        public double windKmh = -1;
    }

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    /** Pure: a time of day in the device's own zone ("20:00"); "" for none. */
    public static String hhmm(long t) {
        return t <= 0 ? "" : Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(HH_MM);
    }

    /** Pure: the facts in their turn, those not known left out; the followed side's first. */
    public static List<Fact> build(Input in) {
        List<Fact> out = new ArrayList<>();
        if (in == null) return out;
        Fact venue = venue(in);
        Fact[] h2h = h2h(in);
        Fact form1 = form(in, 1), form2 = form(in, 2);
        Fact table = table(in);
        Fact win = win(in);
        List<Fact> scorers = scorers(in);
        Fact streak1 = streak(in, 1, form1), streak2 = streak(in, 2, form2);
        Fact lineups = lineups(in), ref = referee(in), sky = weather(in);
        // Their club first: its run, else its place in the table, else its form.
        if (in.mine == 1 || in.mine == 2) {
            Fact streakMine = in.mine == 1 ? streak1 : streak2, formMine = in.mine == 1 ? form1 : form2;
            Fact pick = formMine != null && !FORM.equals(formMine.icon) ? formMine : streakMine != null ? streakMine
                    : place(in, in.mine) != null ? place(in, in.mine) : formMine;
            if (pick != null) {
                out.add(new Fact("mine", STAR, pick.text));
                if (pick == form1) form1 = null;
                if (pick == form2) form2 = null;
                if (pick == streak1) streak1 = null;
                if (pick == streak2) streak2 = null;
            }
        }
        add(out, venue);
        add(out, h2h[0]);
        add(out, form1);
        add(out, form2);
        add(out, table);
        add(out, win);
        for (Fact f : scorers) add(out, f);
        add(out, h2h[1]);
        add(out, streak1);
        add(out, streak2);
        add(out, h2h[2]);
        add(out, lineups);
        add(out, ref);
        add(out, sky);
        return out;
    }

    private static void add(List<Fact> out, Fact f) {
        if (f != null && f.text != null && !f.text.isEmpty()) out.add(f);
    }

    // ---- the ground and the kick-off ---------------------------------------------------------------------------------

    static Fact venue(Input in) {
        String ko = hhmm(in.kickoff), v = trim(in.venue);
        if (v.isEmpty() && ko.isEmpty()) return null;
        if (v.isEmpty()) return new Fact("venue", PIN, "Kick-off " + ko);
        return new Fact("venue", PIN, ko.isEmpty() ? v : v + " · KO " + ko);
    }

    // ---- head to head -----------------------------------------------------------------------------------------------------

    /**
     * Pure: {the record over the last five meetings, a side unbeaten against the other (three or more), the away side's
     * first visit in years}, each null when not known. FotMob's meetings (newest first), else ESPN's this season.
     */
    static Fact[] h2h(Input in) {
        Fact[] out = new Fact[3];
        List<int[]> ms = meetings(in.h2h, in.homeTeamId, in.awayTeamId);
        if (!ms.isEmpty()) {
            int n = Math.min(5, ms.size()), w = 0, d = 0, l = 0;
            for (int i = 0; i < n; i++) {
                int[] m = ms.get(i);
                if (m[0] > m[1]) w++;
                else if (m[0] == m[1]) d++;
                else l++;
            }
            String what = n == 1 ? "Last meeting: " : "Last " + n + " meetings: ";
            out[0] = new Fact("h2h", H2H, what + code(in, 1) + " " + w + " · " + (d == 1 ? "1 draw" : d + " draws") + " · " + code(in, 2) + " " + l);
            // a side unbeaten against the other, newest first
            for (int side = 1; side <= 2 && out[1] == null; side++) {
                int run = 0;
                for (int[] m : ms) {
                    int ours = side == 1 ? m[0] : m[1], theirs = side == 1 ? m[1] : m[0];
                    if (ours < theirs) break;
                    run++;
                }
                if (run >= 3) {
                    out[1] = new Fact("unbeaten", H2H, name(in, side) + " unbeaten in " + run + " v " + name(in, 3 - side));
                }
            }
            // the away side's last visit (the meetings are newest first and run on from the latest, so none came since)
            int visit = 0;
            for (int[] m : ms) {
                if (m[2] == 1) {
                    visit = m[3];
                    break;
                }
            }
            int year = Calendar.getInstance().get(Calendar.YEAR);
            if (in.now > 0) {
                Calendar c = Calendar.getInstance();
                c.setTimeInMillis(in.now);
                year = c.get(Calendar.YEAR);
            }
            if (visit > 0 && visit <= year - 3) out[2] = new Fact("visit", PIN, possessive(name(in, 2)) + " first visit since " + visit);
            return out;
        }
        // ESPN's meetings this season: the latest one's score.
        for (String[] m : in.meetings) {
            if (m == null || m.length < 9 || trim(m[2]).isEmpty() || trim(m[4]).isEmpty()) continue;
            boolean ours = in.homeId.equals(m[7]) && in.awayId.equals(m[8]) || in.homeId.equals(m[8]) && in.awayId.equals(m[7]);
            if (!ours) continue;
            out[0] = new Fact("h2h", H2H, "This season: " + trim(m[1]) + " " + trim(m[2]) + "–" + trim(m[4]) + " " + trim(m[3]));
            break;
        }
        return out;
    }

    /**
     * Pure: the two sides' finished meetings from FotMob's head to head, newest first: {home side's goals, away side's
     * goals, 1 when it was at the home side's ground, its year}.
     */
    static List<int[]> meetings(JSONObject fotmob, int homeTeamId, int awayTeamId) {
        List<int[]> out = new ArrayList<>();
        JSONObject h = fotmob == null ? null : fotmob.has("matches") ? fotmob
                : fotmob.optJSONObject("content") != null && fotmob.optJSONObject("content").optJSONObject("h2h") != null
                ? fotmob.optJSONObject("content").optJSONObject("h2h") : fotmob.optJSONObject("h2h");
        JSONArray ms = h == null ? null : h.optJSONArray("matches");
        if (ms == null || homeTeamId <= 0 || awayTeamId <= 0) return out;
        String home = String.valueOf(homeTeamId), away = String.valueOf(awayTeamId);
        for (int i = 0; i < ms.length() && out.size() < 10; i++) {
            JSONObject m = ms.optJSONObject(i);
            JSONObject st = m == null ? null : m.optJSONObject("status");
            if (st == null || !st.optBoolean("finished") || st.optBoolean("cancelled")) continue;
            int[] g = MatchStats.goals(st.optString("scoreStr"));
            String mh = idOf(m.optJSONObject("home")), ma = idOf(m.optJSONObject("away"));
            if (g == null) continue;
            boolean atHome = mh.equals(home) && ma.equals(away);
            if (!atHome && !(mh.equals(away) && ma.equals(home))) continue;
            JSONObject t = m.optJSONObject("time");
            String u = t == null ? "" : t.optString("utcTime");
            int year = 0;
            if (u.length() >= 4) {
                try {
                    year = Integer.parseInt(u.substring(0, 4));
                } catch (NumberFormatException ignored) {
                    year = 0;
                }
            }
            out.add(atHome ? new int[]{g[0], g[1], 1, year} : new int[]{g[1], g[0], 0, year});
        }
        return out;
    }

    private static String idOf(JSONObject team) {
        return team == null ? "" : team.optString("id", "");
    }

    // ---- form and runs -------------------------------------------------------------------------------------------------

    /**
     * Pure: a side's games, oldest first, {its goals, theirs}: FotMob's run, else ESPN's last five; empty when neither has
     * one with its scores.
     */
    static List<int[]> games(Input in, int side) {
        List<int[]> out = fotmobGames(side == 1 ? in.homeRun : in.awayRun);
        if (!out.isEmpty()) return out;
        for (String[] r : side == 1 ? in.homeLast : in.awayLast) {
            if (r == null || r.length < 3) continue;
            try {
                out.add(new int[]{Integer.parseInt(trim(r[1])), Integer.parseInt(trim(r[2]))});
            } catch (NumberFormatException ignored) {
                // no score
            }
        }
        return out;
    }

    /** Pure: FotMob's teamForm as games, oldest first (as it lists them, MatchStats.streak's order), {its goals, theirs}. */
    static List<int[]> fotmobGames(JSONArray form) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; form != null && i < form.length(); i++) {
            JSONObject f = form.optJSONObject(i);
            if (f == null) continue;
            int[] g = MatchStats.goals(f.optString("score"));
            if (g == null) continue;
            JSONObject h = f.optJSONObject("home"), a = f.optJSONObject("away");
            boolean ourHome = h != null && h.optBoolean("isOurTeam");
            if (!ourHome && (a == null || !a.optBoolean("isOurTeam"))) continue;
            out.add(ourHome ? new int[]{g[0], g[1]} : new int[]{g[1], g[0]});
        }
        return out;
    }

    /** Pure: a side's results as letters, oldest first ("WWDLW"): from its games, else ESPN's letters. */
    static String letters(Input in, int side) {
        List<int[]> g = games(in, side);
        StringBuilder b = new StringBuilder();
        if (!g.isEmpty()) {
            for (int[] x : g) b.append(x[0] > x[1] ? 'W' : x[0] == x[1] ? 'D' : 'L');
        } else {
            for (String[] r : side == 1 ? in.homeLast : in.awayLast) if (r != null && r.length > 0 && r[0] != null) b.append(trim(r[0]));
            if (b.length() == 0) b.append(trim(side == 1 ? in.homeForm : in.awayForm));
        }
        String s = b.toString().toUpperCase(Locale.ROOT).replaceAll("[^WDL]", "");
        return s.length() > 5 ? s.substring(s.length() - 5) : s;
    }

    /** Pure: a side's run back from its last game: of wins (0), unbeaten (1), defeats (2), without a win (3), clean sheets (4), scoring (5). */
    static int run(List<int[]> games, int kind) {
        int n = 0;
        for (int i = games.size() - 1; i >= 0; i--) {
            int[] g = games.get(i);
            boolean ok;
            switch (kind) {
                case 0: ok = g[0] > g[1]; break;
                case 1: ok = g[0] >= g[1]; break;
                case 2: ok = g[0] < g[1]; break;
                case 3: ok = g[0] <= g[1]; break;
                case 4: ok = g[1] == 0; break;
                default: ok = g[0] > 0; break;
            }
            if (!ok) break;
            n++;
        }
        return n;
    }

    /**
     * Pure: a side's form in words: a run of three wins or more ("Harbourside: 3 wins in a row"), four unbeaten, three
     * defeats; else its last five as letters ("Riverside: W W D L W"). Null with no results.
     */
    static Fact form(Input in, int side) {
        List<int[]> g = games(in, side);
        String n = name(in, side), key = "form" + side;
        if (!g.isEmpty()) {
            int win = run(g, 0), unbeaten = run(g, 1), loss = run(g, 2);
            if (win >= 3) return new Fact(key, STREAK, n + ": " + win + " wins in a row");
            if (unbeaten >= 4) return new Fact(key, STREAK, n + ": unbeaten in " + unbeaten);
            if (loss >= 3) return new Fact(key, STREAK, n + ": " + loss + " defeats in a row");
        }
        String l = letters(in, side);
        if (l.length() < 3) return null;
        return new Fact(key, FORM, n + ": " + spaced(l));
    }

    /**
     * Pure: a side's streak not said by its form: scored in each of its last games (four or more), clean sheets (three or
     * more), without a win (three or more). Null when none is so, or its form already says a run.
     */
    static Fact streak(Input in, int side, Fact form) {
        if (form != null && STREAK.equals(form.icon)) return null;
        List<int[]> g = games(in, side);
        if (g.size() < 3) return null;
        String n = name(in, side), key = "streak" + side;
        int clean = run(g, 4), scored = run(g, 5), winless = run(g, 3);
        if (scored >= 4) return new Fact(key, STREAK, scored == g.size() ? n + " have scored in each of their last " + scored
                : n + " have scored in " + scored + " straight games");
        if (clean >= 3) return new Fact(key, STREAK, n + ": " + clean + " clean sheets in a row");
        if (winless >= 3) return new Fact(key, STREAK, n + " without a win in " + winless);
        return null;
    }

    // ---- the table -------------------------------------------------------------------------------------------------

    /** Pure: a side's {rank, points} in ESPN's table; null when it isn't in it. */
    static int[] standing(Input in, int side) {
        String id = side == 1 ? in.homeId : in.awayId;
        if (id == null || id.isEmpty()) return null;
        for (String[] t : in.table) {
            if (t == null || t.length < 4 || !id.equals(t[0])) continue;
            int rank = whole(t[2]), pts = trim(t[3]).isEmpty() ? -1 : whole(t[3]);
            return rank > 0 && pts >= 0 ? new int[]{rank, pts} : null;
        }
        return null;
    }

    /** Pure: "3rd v 11th · 9 points between them" (level on points, one point); null without both in the table. */
    static Fact table(Input in) {
        int[] h = standing(in, 1), a = standing(in, 2);
        if (h == null || a == null) return null;
        int gap = Math.abs(h[1] - a[1]);
        String between = gap == 0 ? "level on " + h[1] + " points" : gap == 1 ? "1 point between them" : gap + " points between them";
        return new Fact("table", TABLE, MatchStats.ordinal(h[0]) + " v " + MatchStats.ordinal(a[0]) + " · " + between);
    }

    /** Pure: a side's place in words ("Riverside are 3rd on 31 points"); null when not in the table. */
    static Fact place(Input in, int side) {
        int[] s = standing(in, side);
        if (s == null) return null;
        return new Fact("place" + side, TABLE, name(in, side) + " are " + MatchStats.ordinal(s[0]) + " on " + s[1] + (s[1] == 1 ? " point" : " points"));
    }

    // ---- the win chance -----------------------------------------------------------------------------------------------

    /** Pure: "Win chance: RIV 46% · Draw 27% · HAR 27%"; null without it (or one that doesn't add up). */
    static Fact win(Input in) {
        int[] w = in.win;
        if (w == null || w.length < 3 || w[0] <= 0 || w[2] <= 0 || w[1] < 0 || w[0] + w[1] + w[2] < 95 || w[0] + w[1] + w[2] > 105) return null;
        return new Fact("win", CHANCE, "Win chance: " + code(in, 1) + " " + w[0] + "% · Draw " + w[1] + "% · " + code(in, 2) + " " + w[2] + "%");
    }

    // ---- scorers in form ---------------------------------------------------------------------------------------------

    private static final Pattern GOALS = Pattern.compile("(?i)goals?\\s*:\\s*(\\d+)"),
            GAMES = Pattern.compile("(?i)(?:matches|appearances|games)\\s*:\\s*(\\d+)");

    /**
     * Pure: each side's top scorer before the game from ESPN's leaders ("Matches: 4, Goals: 5"): "J. Smith: 5 goals in
     * 4 games" for one with two goals or more; the followed side's first. At most two.
     */
    static List<Fact> scorers(Input in) {
        List<Fact> out = new ArrayList<>();
        int first = in.mine == 2 ? 2 : 1;
        for (int k = 0; k < 2; k++) {
            int side = k == 0 ? first : 3 - first;
            String want = side == 1 ? "home" : "away";
            for (String[] l : in.leaders) {
                if (l == null || l.length < 4 || !want.equals(l[0]) || l[1] == null || !l[1].toLowerCase(Locale.ROOT).startsWith("goal")) continue;
                Matcher g = GOALS.matcher(l[3] == null ? "" : l[3]), m = GAMES.matcher(l[3] == null ? "" : l[3]);
                if (!g.find()) continue;
                int goals = whole(g.group(1)), games = m.find() ? whole(m.group(1)) : 0;
                if (goals < 2 || trim(l[2]).isEmpty()) continue;
                String who = initialled(l[2]);
                out.add(new Fact("scorer" + side, BOOT, who + ": " + goals + " goals" + (games > 0 ? " in " + games
                        + (games == 1 ? " game" : " games") : " this season")));
                break;
            }
        }
        return out;
    }

    /** Pure: "J. Smith" from "John Smith"; a single name as it is. */
    static String initialled(String full) {
        String f = trim(full);
        int sp = f.indexOf(' ');
        if (sp <= 0) return f;
        return f.charAt(0) + ". " + f.substring(sp + 1).trim();
    }

    // ---- the line-ups, the referee, the weather ---------------------------------------------------------------------------

    /** Pure: the line-ups in (with their shapes), else when they are due (an hour before kick-off), else still to come. */
    static Fact lineups(Input in) {
        if (in.lineups) {
            String h = trim(in.homeShape), a = trim(in.awayShape);
            return new Fact("lineups", SHIRT, !h.isEmpty() && !a.isEmpty() ? "Line-ups are in · " + h + " v " + a
                    : "Line-ups are in · " + trim(in.open));
        }
        if (in.kickoff <= 0) return null;
        long due = in.kickoff - 60 * 60_000L;
        if (in.now > 0 && in.now < due) return new Fact("lineups", SHIRT, "Line-ups at " + hhmm(due));
        return new Fact("lineups", SHIRT, "Line-ups still to come");
    }

    static Fact referee(Input in) {
        String r = trim(in.referee);
        if (r.isEmpty()) return null;
        String c = trim(in.refereeCountry);
        return new Fact("ref", WHISTLE, "Referee: " + r + (c.isEmpty() ? "" : " · " + c));
    }

    /** Pure: the weather at the ground in words ("At the ground: light rain · wind 22 km/h"); null without FotMob's. */
    static Fact weather(Input in) {
        if (in.sky == null) return null;
        String w;
        switch (in.sky) {
            case CLEAR_DAY: w = "clear skies"; break;
            case CLEAR_NIGHT: w = "a clear night"; break;
            case CLOUDY: w = "cloudy"; break;
            case DRIZZLE: w = "drizzle"; break;
            case RAIN: w = "rain"; break;
            case SNOW: w = "snow"; break;
            case FOG: w = "fog"; break;
            case STORM: w = "storms"; break;
            case WIND: w = "windy"; break;
            default: return null;
        }
        String wind = in.windKmh >= 15 ? " · wind " + Math.round(in.windKmh) + " km/h" : "";
        return new Fact("sky", SKY, "At the ground: " + w + wind);
    }

    // ---- the turn -------------------------------------------------------------------------------------------------------

    /** Where the strip is in its facts, kept by key when they are read again (a fact gone: the one in its place). */
    public static final class Turn {
        private String key;
        private int at;

        /** The fact shown now in facts (its index; -1 for none): the same one as before where it is still there. */
        public int now(List<Fact> facts) {
            if (facts == null || facts.isEmpty()) return -1;
            for (int i = 0; i < facts.size(); i++) {
                if (facts.get(i).key.equals(key)) {
                    at = i;
                    return i;
                }
            }
            at = Math.min(Math.max(0, at), facts.size() - 1);
            key = facts.get(at).key;
            return at;
        }

        /** On to the next fact (round to the first after the last); its index, -1 for none. */
        public int next(List<Fact> facts) {
            int i = now(facts);
            if (i < 0) return -1;
            at = (i + 1) % facts.size();
            key = facts.get(at).key;
            return at;
        }
    }

    // ---- words ---------------------------------------------------------------------------------------------------------

    private static String name(Input in, int side) {
        String n = trim(side == 1 ? in.home : in.away);
        return n.isEmpty() ? code(in, side) : n;
    }

    private static String code(Input in, int side) {
        String c = trim(side == 1 ? in.homeCode : in.awayCode);
        if (!c.isEmpty()) return c.toUpperCase(Locale.ROOT);
        String n = trim(side == 1 ? in.home : in.away).replaceAll("[^\\p{L}]", "");
        return (n.length() > 3 ? n.substring(0, 3) : n).toUpperCase(Locale.ROOT);
    }

    private static String possessive(String n) {
        return n.endsWith("s") ? n + "'" : n + "'s";
    }

    private static String spaced(String letters) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < letters.length(); i++) {
            if (i > 0) b.append(' ');
            b.append(letters.charAt(i));
        }
        return b.toString();
    }

    private static int whole(String s) {
        try {
            return (int) Math.round(Double.parseDouble(trim(s)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
