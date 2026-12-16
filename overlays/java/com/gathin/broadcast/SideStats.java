package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The stats beside the scoreboard, the same on Homefield TV and the phone (the TV launcher's BoardStats and its Scoreboard
 * Lab, ported): when a game's stats pages slide out (before kick-off, about 15 and 30 minutes in, near each half's end,
 * half time, the hour, 75 minutes, near the end, full time, and a couple of minutes after a goal), what each page shows
 * from the stats there really are, a switch for each group of them, and the stats worked out from FotMob's and ESPN's
 * reads: who is on top by FotMob's momentum ("Harbourside on top for the last 10 minutes", with its wave), each side's
 * longest spell on top, the xG story (clinical or wasteful), the shots since the last goal, the keepers' saves and save
 * rate, duels and tackles won, the top rated so far, a scorer's goals and assists this season, the shot map once a half,
 * and the basics. Nothing is made up: a stat is only there when its figures are. Each stat is {name, home, away, kind,
 * ...} as the boards' BoardStats draw them: "bar" (each side's figure, a bar split by their shares), "text" (two figures
 * with a line between), "form" (each side's last five as squares), "one" (one line), "wave" (the momentum's wave, then who
 * is on top), "player" (a player's picture, his name and rating), "map" (a small pitch with every shot). Pure, for the
 * tests: no fetching, nothing Android.
 */
public final class SideStats {
    private SideStats() { }

    // ---- the switches --------------------------------------------------------------------------------------------------

    /** Each group of stats the settings can switch off, {key, name, what it is}: on unless switched off. */
    public static final String[][] GROUPS = {
            {"basics", "Possession, shots and corners", "And passing, fouls, cards and the rest of the basics"},
            {"xg", "Expected goals", "How many goals each side's chances are worth"},
            {"xgot", "xG on target", "How good the shots on target were"},
            {"xgstory", "The xG story", "Clinical or wasteful: the goals against the chances"},
            {"chances", "Big chances", "The chances a player should score, and those missed"},
            {"touches", "Touches in the box", "Who keeps getting into dangerous areas"},
            {"momentum", "Who's on top", "FotMob's momentum as a wave beside the board, and who has been on top"},
            {"spells", "Spells on top", "Each side's longest spell on top so far"},
            {"since", "Since the last goal", "Each side's shots since the last goal went in"},
            {"keeper", "Saves", "Each keeper's saves and the share of shots on target kept out"},
            {"duels", "Duels and tackles", "Duels, tackles and headers won"},
            {"ratings", "Player ratings", "The top rated so far with his picture, and the player of the match"},
            {"scorer", "A scorer's season", "His goals and assists this season, a little after he scores"},
            {"shotmap", "Shot map", "Every shot so far, at half time and full time"},
            {"form", "Form", "Each side's last five, before kick-off"},
            {"winchance", "Win chance", "Each side's chance before kick-off, in percentages only"},
            {"streaks", "Streaks", "Unbeaten runs, winning runs, clean sheets"},
            {"h2h", "Head to head", "The record between the two, and the last away win"},
            {"drought", "Goal droughts", "A side without a goal in their last few games"},
            {"comeback", "Comebacks", "A side back level or ahead from behind"},
            {"early", "Early goals", "A goal inside the first five minutes"},
            {"referee", "Referee's cards", "The referee's bookings so far, with the first"},
            {"table", "Table as it stands", "Where each side would be if it ended now"},
            {"shots", "Big saves and great finishes", "By FotMob's own chances, as they happen"},
            {"after", "After cards and subs", "A quick line after a card or a substitution: the side's bookings and fouls, or subs used"},
    };

    /** Pure: the keys of GROUPS, in order. */
    public static String[] keys() {
        String[] k = new String[GROUPS.length];
        for (int i = 0; i < k.length; i++) k[i] = GROUPS[i][0];
        return k;
    }

    /** Pure: the switch a stat's name comes under ("Possession": basics); "" for one no switch covers (always shown). */
    public static String groupOf(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        switch (n) {
            case "expected goals": return "xg";
            case "xg on target": return "xgot";
            case "xg story": return "xgstory";
            case "big chances": case "big chances missed": return "chances";
            case "touches in box": return "touches";
            case "momentum": case "who's on top": return "momentum";
            case "longest spell on top": return "spells";
            case "since the goal": return "since";
            case "saves": return "keeper";
            case "duels won": case "tackles won": case "headers won": return "duels";
            case "top rated": case "player of the match": return "ratings";
            case "this season": return "scorer";
            case "shot map": return "shotmap";
            case "possession": case "shots": case "on target": case "corners": case "pass accuracy": case "fouls": case "distance run":
            case "yellow cards": case "offsides": case "shots in the box":
                return "basics";
            case "form": return "form";
            case "win chance": return "winchance";
            case "head to head": return "h2h";
            case "goal drought": return "drought";
            case "comeback": return "comeback";
            case "early goal": return "early";
            case "referee": return "referee";
            case "league table": case "as it stands": return "table";
            case "big save": case "great finish": return "shots";
            default: break;
        }
        if (n.startsWith("shots since")) return "since";
        if (n.startsWith("goal drought")) return "drought";
        return n.startsWith("streak") ? "streaks" : "";
    }

    // ---- when the pages come out ----------------------------------------------------------------------------------------

    /** The moments: before kick-off, 15 and 30 minutes in, the first half's end, half time, the hour, 75, the end, full time, after a goal. */
    public static final String PRE = "pre", M15 = "m15", M30 = "m30", END1 = "end1", HT = "ht", M60 = "m60", M75 = "m75",
            END2 = "end2", FT = "ft", GOAL = "goal";
    /** The first of the moments: this long before kick-off at most (and not in its last minute). */
    public static final long PRE_MS = 10 * 60_000L;
    /** A goal's page comes this long after the goal's own moment was shown (its pop-up, its alert, the board's swish). */
    public static final long AFTER_GOAL_MS = 100_000L;
    /** No other page this soon after a goal was shown (the goal's own moments come first). */
    public static final long QUIET_AFTER_GOAL_MS = 90_000L;

    /**
     * Pure: the game's stats moment now (null: none): its last ten minutes before kick-off but the last one ("pre"), 14 to
     * 18 minutes in ("m15"), 29 to 34 ("m30"), 40 to 44 ("end1"), half time ("ht"), 59 to 63 ("m60"), 74 to 78 ("m75"),
     * 85 to 89 ("end2") and full time ("ft"). Each comes once a game: enough to tell its story, never so often it is in
     * the way. minute is the board's own (in step with the picture).
     */
    public static String slot(boolean pre, long toKickoffMs, boolean live, boolean halftime, boolean over, int minute) {
        if (pre) return toKickoffMs > 60_000L && toKickoffMs <= PRE_MS ? PRE : null;
        if (over) return FT;
        if (halftime) return HT;
        if (!live || minute < 0) return null;
        if (minute >= 14 && minute <= 18) return M15;
        if (minute >= 29 && minute <= 34) return M30;
        if (minute >= 40 && minute <= 44) return END1;
        if (minute >= 59 && minute <= 63) return M60;
        if (minute >= 74 && minute <= 78) return M75;
        if (minute >= 85 && minute <= 89) return END2;
        return null;
    }

    /**
     * Pure: how often the stats are read for a board's game: every 60 s, every 30 s from two minutes before one of its
     * moments to its end (and at half time and before kick-off's moment), so a page says what is new.
     */
    public static long readEvery(boolean pre, long toKickoffMs, boolean live, boolean halftime, int minute) {
        if (pre) return toKickoffMs <= PRE_MS + 2 * 60_000L ? 30_000L : 60_000L;
        if (halftime) return 30_000L;
        if (!live || minute < 0) return 60_000L;
        int[][] at = {{14, 18}, {29, 34}, {40, 44}, {59, 63}, {74, 78}, {85, 89}};
        for (int[] w : at) if (minute >= w[0] - 2 && minute <= w[1]) return 30_000L;
        return 60_000L;
    }

    /**
     * Pure: whether a page may come out now: the board up, its stats switched on, nothing else out beside it (an alert,
     * the line-ups), no pop-up or page over the picture or due (a goal's pop-up, a lower third, the strap), not just after
     * a goal (sinceGoalMs; negative: none yet), and the scores not ahead of the picture (a goal it has not shown yet).
     */
    public static boolean mayShow(boolean boardUp, boolean switchedOn, boolean sideBusy, boolean pageUp, long sinceGoalMs, boolean ahead) {
        if (!boardUp || !switchedOn || sideBusy || pageUp || ahead) return false;
        return sinceGoalMs < 0 || sinceGoalMs >= QUIET_AFTER_GOAL_MS;
    }

    /** Pure: whether the scores have a goal the picture has not shown yet (a page now could give it away). */
    public static boolean ahead(AsSeen.Picture p) {
        if (p == null || p.home < 0 || p.away < 0) return false;
        return p.scoresHome > p.home || p.scoresAway > p.away;
    }

    /**
     * Pure: what a moment's page shows, by name, from the stats there are (by): each one only when it is there and says
     * something (worth), in the moment's order, at most a few; none when too few are there yet.
     */
    public static List<String[]> pick(String slot, Map<String, String[]> by) {
        String[] want;
        int most, least = 2;
        switch (slot == null ? "" : slot) {
            case PRE:
                want = new String[]{"Win chance", "Form", "League table", "Head to head", "Streak home", "Streak away"};
                least = 1;
                most = 5;
                break;
            case M15:
                want = new String[]{"Possession", "Shots", "On target", "Head to head", "Streak home", "Streak away", "Goal drought home",
                        "Goal drought away"};
                least = 1;
                most = 3;
                break;
            case M30:
                want = new String[]{"Who's on top", "Expected goals", "xG story", "Big chances", "Touches in box", "Corners"};
                most = 4;
                break;
            case END1:
                want = new String[]{"Possession", "Shots", "On target", "Saves", "Shots in the box"};
                most = 3;
                break;
            case HT:
                want = new String[]{"Possession", "Expected goals", "Shots", "On target", "Big chances", "Top rated", "Pass accuracy",
                        "Duels won", "Corners", "Fouls", "Shot map"};
                most = 7;
                break;
            case M60:
                want = new String[]{"Who's on top", "Since the goal", "Longest spell on top", "As it stands", "Possession",
                        "Goal drought home", "Goal drought away"};
                least = 1;
                most = 4;
                break;
            case M75:
                want = new String[]{"Who's on top", "Expected goals", "xG on target", "Top rated", "Touches in box", "Tackles won"};
                most = 4;
                break;
            case END2:
                want = new String[]{"As it stands", "Expected goals", "Shots", "Saves"};
                least = 1;
                most = 3;
                break;
            case FT:
                want = new String[]{"Expected goals", "xG story", "Possession", "Shots", "Big chances", "Player of the match", "Saves",
                        "Pass accuracy", "Distance run", "Shot map", "Insight"};
                most = 7;
                break;
            case GOAL:
                want = new String[]{"This season", "As it stands"};
                least = 1;
                most = 2;
                break;
            default:
                return new ArrayList<>();
        }
        List<String[]> out = new ArrayList<>();
        for (String w : want) {
            String[] s = by == null ? null : by.get(w);
            if (s != null && worth(s) && out.size() < most) out.add(s);
        }
        return out.size() >= least ? out : new ArrayList<>();
    }

    /** Pure: whether a stat says anything: its figures there, and a bar not nothing on both sides. */
    public static boolean worth(String[] s) {
        if (s == null || s.length < 3 || s[0] == null || s[1] == null || s[1].trim().isEmpty()) return false;
        String kind = kind(s);
        if ("one".equals(kind) || "wave".equals(kind) || "map".equals(kind) || "player".equals(kind)) return true;
        if (s[2] == null || s[2].trim().isEmpty()) return false;
        if ("bar".equals(kind)) return number(s[1]) + number(s[2]) > 0;
        return true;
    }

    /** Pure: a stat's kind ("bar" when it names none). */
    public static String kind(String[] s) {
        return s != null && s.length > 3 && s[3] != null && !s[3].isEmpty() ? s[3] : "bar";
    }

    // ---- who is on top: FotMob's momentum ------------------------------------------------------------------------------

    /** The momentum's mean over five minutes past this (either way) says a side was on top in them. */
    static final int TOP = 8;

    /**
     * Pure: who has been on top up to minute now by FotMob's momentum ({minute, -100 to 100}, home above): {side (1 home,
     * 2 away, 0 neither), for how many minutes (5 to 30, in fives)}. The last five minutes say who is on top; each five
     * before them on the same side (their mean that way too) adds to how long. Neither side: how long it has been even
     * (10 when the last ten are). Null without four values in the last ten minutes.
     */
    public static int[] onTop(List<int[]> momentum, int now) {
        if (momentum == null || now < 0 || count(momentum, now - 10, now) < 4) return null;
        double last = mean(momentum, now - 5, now);
        int side = last > TOP ? 1 : last < -TOP ? 2 : 0;
        if (side == 0) {
            double ten = mean(momentum, now - 10, now);
            return new int[]{0, Math.abs(ten) <= TOP ? 10 : 5};
        }
        int span = 5;
        while (span < 30) {
            int from = now - span - 5, to = now - span;
            if (count(momentum, from, to) < 2) break;
            double m = mean(momentum, from, to);
            if (side == 1 ? m <= TOP / 2.0 : m >= -TOP / 2.0) break;
            span += 5;
        }
        return new int[]{side, span};
    }

    /** Pure: who is on top in words: "Harbourside on top for the last 10 minutes", "Evenly matched over the last 10 minutes". */
    public static String onTopLine(int[] top, String home, String away) {
        if (top == null) return "";
        if (top[0] == 0) return "Evenly matched over the last " + top[1] + " minutes";
        return (top[0] == 1 ? nz(home) : nz(away)) + " on top for the last " + top[1] + " minutes";
    }

    /**
     * Pure: the "Who's on top" stat: FotMob's momentum over the last fifteen minutes up to now as its wave (waveCode), then
     * who is on top in words (onTopLine): {"Who's on top", wave, line, "wave"}; null with too little to draw.
     */
    public static String[] whoIsOnTop(List<int[]> momentum, int now, String home, String away) {
        int[] top = onTop(momentum, now);
        if (top == null) return null;
        List<int[]> last = BoardFx.lastMinutes(momentum, now, 15);
        if (last.size() < 4) return null;
        return new String[]{"Who's on top", waveCode(last), onTopLine(top, home, away), "wave"};
    }

    /**
     * Pure: each side's longest spell on top so far by the momentum: the most minutes in a row its value was that side's
     * (6 or more that way; one quiet minute inside a spell does not end it), {home {minutes, from, to}, away {...}}; a side
     * with none has {0, 0, 0}.
     */
    public static int[][] spells(List<int[]> momentum, int now) {
        int[][] best = {{0, 0, 0}, {0, 0, 0}};
        if (momentum == null) return best;
        int side = 0, from = 0, last = 0;
        boolean quiet = false;
        for (int[] v : momentum) {
            if (v == null || v.length < 2 || v[0] > now) continue;
            int s = v[1] >= 6 ? 1 : v[1] <= -6 ? 2 : 0;
            if (side != 0 && s == side) {
                last = v[0];
                quiet = false;
            } else if (side != 0 && s == 0 && !quiet) {
                quiet = true;
            } else {
                note(best, side, from, last);
                side = s;
                from = last = v[0];
                quiet = false;
            }
        }
        note(best, side, from, last);
        return best;
    }

    private static void note(int[][] best, int side, int from, int to) {
        if (side == 0) return;
        int n = to - from + 1;
        if (n > best[side - 1][0]) best[side - 1] = new int[]{n, from, to};
    }

    /**
     * Pure: the "Longest spell on top" stat: each side's ("14 mins · 23'–36'"), "–" for a side with none; null unless one
     * side has had five minutes or more.
     */
    public static String[] longestSpell(List<int[]> momentum, int now) {
        int[][] s = spells(momentum, now);
        if (s[0][0] < 5 && s[1][0] < 5) return null;
        return new String[]{"Longest spell on top", spellWords(s[0]), spellWords(s[1]), "text"};
    }

    private static String spellWords(int[] s) {
        return s[0] < 3 ? "–" : s[0] + " mins · " + s[1] + "'–" + s[2] + "'";
    }

    // ---- the xG story --------------------------------------------------------------------------------------------------

    /**
     * Pure: what the goals say against the chances: a side a goal or more short of its expected goals ("Harbourside's xG
     * 1.8 · 0 goals — wasteful"), or one a goal or more past them with two or more ("Northgate's xG 0.6 · 2 goals —
     * clinical"), the side furthest from its xG first; else a side making clearly the better chances ("Harbourside making
     * the better chances: xG 1.6 to 0.4"); null when the figures say none of these.
     */
    public static String[] xgStory(double homeXg, double awayXg, int homeGoals, int awayGoals, String home, String away) {
        if (homeXg < 0 || awayXg < 0 || homeGoals < 0 || awayGoals < 0) return null;
        double dh = homeGoals - homeXg, da = awayGoals - awayXg;
        String line = null;
        boolean homeFirst = Math.abs(dh) >= Math.abs(da);
        for (int i = 0; i < 2 && line == null; i++) {
            boolean h = homeFirst == (i == 0);
            line = verdict(h ? home : away, h ? homeXg : awayXg, h ? homeGoals : awayGoals);
        }
        if (line == null) {
            double hi = Math.max(homeXg, awayXg), lo = Math.min(homeXg, awayXg);
            if (hi >= 0.8 && hi >= 2 * lo + 0.5) {
                boolean h = homeXg >= awayXg;
                line = nz(h ? home : away) + " making the better chances: xG " + xg(h ? homeXg : awayXg) + " to " + xg(h ? awayXg : homeXg);
            }
        }
        return line == null ? null : new String[]{"xG story", line, "", "one"};
    }

    private static String verdict(String side, double x, int goals) {
        if (x >= 1.0 && goals - x <= -1.0) return possessive(side) + " xG " + xg(x) + " · " + goals(goals) + " — wasteful";
        if (goals >= 2 && goals - x >= 1.0) return possessive(side) + " xG " + xg(x) + " · " + goals(goals) + " — clinical";
        return null;
    }

    private static String goals(int n) {
        return n + (n == 1 ? " goal" : " goals");
    }

    private static String possessive(String s) {
        String n = nz(s);
        return n.endsWith("s") ? n + "'" : n + "'s";
    }

    private static String xg(double x) {
        return String.format(Locale.UK, "%.1f", x);
    }

    // ---- since the last goal --------------------------------------------------------------------------------------------

    /**
     * Pure: each side's shots since the last goal from FotMob's shot map (its "min"; a goal's own shot not counted, nor an
     * own goal as a shot), up to minute now: {"Shots since 52'", home, away, "bar"}; null with no goal yet, one less than
     * eight minutes ago, or fewer than two shots since.
     */
    public static String[] sinceGoal(JSONArray shots, int homeTeamId, int now) {
        if (shots == null) return null;
        int goalAt = -1;
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.optJSONObject(i);
            if (s == null || !"Goal".equals(s.optString("eventType")) || s.optInt("min", -1) > now) continue;
            if (AsSeen.period(s.optString("period", "")) == 5) continue;
            goalAt = Math.max(goalAt, s.optInt("min", -1));
        }
        if (goalAt < 0 || now - goalAt < 8) return null;
        int h = 0, a = 0;
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.optJSONObject(i);
            if (s == null || s.optBoolean("isOwnGoal")) continue;
            int m = s.optInt("min", -1);
            if (m <= goalAt || m > now) continue;
            if (s.optInt("teamId") == homeTeamId) h++;
            else a++;
        }
        if (h + a < 2) return null;
        return new String[]{"Shots since " + goalAt + "'", String.valueOf(h), String.valueOf(a), "bar"};
    }

    // ---- FotMob's own figures --------------------------------------------------------------------------------------------

    /**
     * Pure: the stats FotMob lists (by its keys, {home, away}) as the board names them, those not from elsewhere: pass
     * accuracy ("88%" from "412 (88%)"), duels, tackles and headers won, shots in the box, big chances missed, and each
     * keeper's saves with the share of shots on target he kept out ("4 · 80%"). The basics too (possession, shots, on
     * target, corners, fouls, yellow cards), for where ESPN has none: putAll ESPN's after to keep its own.
     */
    public static java.util.Map<String, String[]> fromFotMob(Map<String, String[]> st) {
        java.util.Map<String, String[]> out = new java.util.HashMap<>();
        if (st == null) return out;
        String[] pa = st.get("accurate_passes");
        if (pa != null && pa.length >= 2) {
            String h = pctIn(pa[0]), a = pctIn(pa[1]);
            if (!h.isEmpty() && !a.isEmpty()) out.put("Pass accuracy", new String[]{"Pass accuracy", h, a, "bar"});
        }
        lead(out, st, "duel_won", "Duels won");
        lead(out, st, "tackles_succeeded", "Tackles won");
        lead(out, st, "aerials_won", "Headers won");
        lead(out, st, "shots_inside_box", "Shots in the box");
        lead(out, st, "big_chance_missed_title", "Big chances missed");
        lead(out, st, "total_shots", "Shots");
        lead(out, st, "ShotsOnTarget", "On target");
        lead(out, st, "corners", "Corners");
        lead(out, st, "fouls", "Fouls");
        lead(out, st, "yellow_cards", "Yellow cards");
        String[] pos = st.get("BallPossesion");
        if (pos != null && pos.length >= 2 && !lead(pos[0]).isEmpty() && !lead(pos[1]).isEmpty()) {
            out.put("Possession", new String[]{"Possession", lead(pos[0]) + "%", lead(pos[1]) + "%", "bar"});
        }
        String[] sv = saves(st.get("keeper_saves"), st.get("ShotsOnTarget"));
        if (sv != null) out.put("Saves", sv);
        return out;
    }

    /**
     * Pure: shots and shots on target kept as one pair from one source, into by: ESPN's when it has both, else FotMob's
     * when it has both, else neither (never one source's shots with the other's on target, read at other moments: the
     * pair would not add up). A pair where a side has more on target than shots, or a figure that is no number, is left
     * out whole: a stat that cannot be is never shown.
     */
    public static void shotsPair(Map<String, String[]> by, String[] espnShots, String[] espnOn, String[] fotmobShots, String[] fotmobOn) {
        if (by == null) return;
        by.remove("Shots");
        by.remove("On target");
        String[] shots = null, on = null;
        if (espnShots != null && espnOn != null) {
            shots = espnShots;
            on = espnOn;
        } else if (fotmobShots != null && fotmobOn != null) {
            shots = fotmobShots;
            on = fotmobOn;
        }
        if (shots == null || !shotsAddUp(shots, on)) return;
        by.put("Shots", new String[]{"Shots", lead(shots[1]), lead(shots[2]), "bar"});
        by.put("On target", new String[]{"On target", lead(on[1]), lead(on[2]), "bar"});
    }

    /** Pure: whether a pair ({name, home, away}) adds up: numbers both, and on target no more than shots on either side. */
    public static boolean shotsAddUp(String[] shots, String[] on) {
        if (shots == null || on == null || shots.length < 3 || on.length < 3) return false;
        for (int side = 1; side <= 2; side++) {
            String s = lead(shots[side]), o = lead(on[side]);
            if (s.isEmpty() || o.isEmpty() || number(o) > number(s)) return false;
        }
        return true;
    }

    /**
     * Pure: a game's figures as a list ({name, home, away}, ESPN's summary) with shots and on target left out together
     * when both are there and do not add up (shotsAddUp); the rest as they are, in their order.
     */
    public static List<String[]> coherent(List<String[]> stats) {
        List<String[]> out = new ArrayList<>();
        if (stats == null) return out;
        String[] shots = null, on = null;
        for (String[] st : stats) {
            if (st == null || st.length < 3) continue;
            if ("Shots".equals(st[0])) shots = st;
            else if ("On target".equals(st[0])) on = st;
        }
        boolean bad = shots != null && on != null && !shotsAddUp(shots, on);
        for (String[] st : stats) {
            if (st == null) continue;
            boolean shot = st.length > 0 && ("Shots".equals(st[0]) || "On target".equals(st[0]));
            if (shot && bad) continue;
            out.add(st);
        }
        return out;
    }

    private static void lead(Map<String, String[]> out, Map<String, String[]> st, String key, String name) {
        String[] v = st.get(key);
        if (v == null || v.length < 2) return;
        String h = lead(v[0]), a = lead(v[1]);
        if (!h.isEmpty() && !a.isEmpty()) out.put(name, new String[]{name, h, a, "bar"});
    }

    /**
     * Pure: each keeper's saves and his save rate against the other side's shots on target ({home saves, away saves},
     * {home on target, away on target}): {"Saves", "4 · 80%", "2 · 50%", "bar"}; a side facing none on target its saves
     * alone; null without the saves.
     */
    public static String[] saves(String[] saves, String[] onTarget) {
        if (saves == null || saves.length < 2) return null;
        String hs = lead(saves[0]), as = lead(saves[1]);
        if (hs.isEmpty() || as.isEmpty()) return null;
        int h = (int) number(hs), a = (int) number(as);
        int faced0 = onTarget == null || onTarget.length < 2 ? -1 : (int) number(lead(onTarget[1]));
        int faced1 = onTarget == null || onTarget.length < 2 ? -1 : (int) number(lead(onTarget[0]));
        return new String[]{"Saves", saveWords(h, faced0), saveWords(a, faced1), "bar"};
    }

    private static String saveWords(int saves, int faced) {
        if (faced <= 0 || saves > faced) return String.valueOf(saves);
        return saves + " · " + Math.round(100f * saves / faced) + "%";
    }

    /** Pure: the first number in a figure ("412 (88%)": "412"; "1.84": "1.84"); "" for none. */
    public static String lead(String v) {
        if (v == null) return "";
        java.util.regex.Matcher m = NUMBER.matcher(v);
        return m.find() ? m.group() : "";
    }

    /** Pure: the share in brackets in a figure ("412 (88%)": "88%"); "" for none. */
    public static String pctIn(String v) {
        if (v == null) return "";
        java.util.regex.Matcher m = PCT.matcher(v);
        return m.find() ? Math.round(Float.parseFloat(m.group(1))) + "%" : "";
    }

    private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("\\d+(?:\\.\\d+)?"),
            PCT = java.util.regex.Pattern.compile("\\((\\d+(?:\\.\\d+)?)%\\)");

    /** Pure: the number at the start of a figure ("58%": 58, "4 · 80%": 4); 0 for none. */
    public static float number(String s) {
        String l = lead(s);
        try {
            return l.isEmpty() ? 0f : Float.parseFloat(l);
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    /** Pure: the home side's share of a stat from its two figures ("58%" and "42%"); a half when neither has any. */
    public static float share(String home, String away) {
        float h = number(home), a = number(away);
        return h + a <= 0 ? 0.5f : h / (h + a);
    }

    // ---- the players ----------------------------------------------------------------------------------------------------

    /**
     * Pure: the top rated so far of the two sides' best ({name, rating, ...} each, either null): {name, his name, his
     * rating, "player", side ("1" home, "2" away)}; null with no rating. name: "Top rated" in play, "Player of the match"
     * at full time.
     */
    public static String[] topRated(String name, String[] home, String[] away) {
        double h = rating(home), a = rating(away);
        if (h <= 0 && a <= 0) return null;
        boolean homeBest = h >= a;
        String[] p = homeBest ? home : away;
        return new String[]{name, surname(p[0]), String.format(Locale.UK, "%.1f", homeBest ? h : a), "player", homeBest ? "1" : "2", nz(p[0])};
    }

    private static double rating(String[] p) {
        if (p == null || p.length < 2 || p[0] == null || p[0].trim().isEmpty()) return 0;
        try {
            return Double.parseDouble(p[1].trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Pure: a name's last word ("Ayo Bennett": "Bennett"), as the board says names. */
    public static String surname(String full) {
        String f = nz(full).trim();
        int sp = f.lastIndexOf(' ');
        return sp < 0 ? f : f.substring(sp + 1);
    }

    /**
     * Pure: a player's season in a competition from ESPN's athlete overview (its "statistics": labels and the splits by
     * competition): {goals, assists (-1 when not given), 1 when tonight's game is in it already (its game log has it), else
     * 0}; null when it has no figures for the competition (names: its names to look for, "Premier League").
     */
    public static int[] season(JSONObject overview, String eventId, String... names) {
        JSONObject st = overview == null ? null : overview.optJSONObject("statistics");
        if (st == null) return null;
        JSONArray labels = st.optJSONArray("labels"), splits = st.optJSONArray("splits");
        int g = labelAt(labels, "G"), a = labelAt(labels, "A");
        if (splits == null || g < 0) return null;
        for (String name : names) {
            if (name == null || name.isEmpty()) continue;
            for (int i = 0; i < splits.length(); i++) {
                JSONObject sp = splits.optJSONObject(i);
                if (sp == null || !sp.optString("displayName").toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))) continue;
                JSONArray v = sp.optJSONArray("stats");
                if (v == null) continue;
                JSONObject log = overview.optJSONObject("gameLog");
                boolean counted = log != null && eventId != null && !eventId.isEmpty() && log.toString().contains("\"" + eventId + "\"");
                return new int[]{whole(v, g), a < 0 ? -1 : whole(v, a), counted ? 1 : 0};
            }
        }
        return null;
    }

    private static int labelAt(JSONArray labels, String want) {
        for (int i = 0; labels != null && i < labels.length(); i++) if (want.equalsIgnoreCase(labels.optString(i))) return i;
        return -1;
    }

    private static int whole(JSONArray v, int i) {
        if (i < 0 || i >= v.length()) return 0;
        try {
            return (int) Math.round(Double.parseDouble(v.optString(i, "0").replace(",", "").trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Pure: a scorer's season in words, tonight's goals in it ({goals, assists, counted} from season(), his goals tonight):
     * {"This season", "Bennett: 9 goals, 3 assists in the Northern Shield", "", "one"}; null without a goal to say.
     */
    public static String[] seasonLine(String player, int[] season, int tonight, String competition) {
        if (season == null || season.length < 3 || player == null || player.trim().isEmpty()) return null;
        int goals = season[2] == 1 ? Math.max(season[0], tonight) : season[0] + Math.max(0, tonight);
        if (goals <= 0) return null;
        StringBuilder b = new StringBuilder(surname(player)).append(": ").append(goals(goals));
        if (season[1] > 0) b.append(", ").append(season[1]).append(season[1] == 1 ? " assist" : " assists");
        String comp = nz(competition).trim();
        b.append(comp.isEmpty() ? " this season" : " in the " + comp.replaceFirst("(?i)^the ", ""));
        return new String[]{"This season", b.toString(), "", "one"};
    }

    /**
     * Pure: ESPN's id for a player in a line-up by his name ({..., name, ..., short name, ..., id} rows): his full name,
     * else his surname when only one has it; null when none or more than one.
     */
    public static String athleteId(List<String[]> lineup, String name, int nameAt, int shortAt, int idAt) {
        if (lineup == null || name == null || name.isEmpty()) return null;
        String want = name.trim();
        for (String[] p : lineup) if (p.length > idAt && want.equalsIgnoreCase(p[nameAt])) return p[idAt].isEmpty() ? null : p[idAt];
        String last = surname(want).toLowerCase(Locale.ROOT);
        String found = null;
        for (String[] p : lineup) {
            if (p.length <= idAt) continue;
            boolean same = last.equalsIgnoreCase(p[shortAt]) || p[nameAt].toLowerCase(Locale.ROOT).endsWith(" " + last);
            if (!same) continue;
            if (found != null) return null;
            found = p[idAt];
        }
        return found == null || found.isEmpty() ? null : found;
    }

    // ---- before kick-off ------------------------------------------------------------------------------------------------

    /**
     * Pure: each side's chance of winning from ESPN's prices before kick-off (its "odds" or "pickcenter": each side's
     * moneyLine, American), the draw's taken out with them so the three make 100: {home %, draw %, away %}; null without
     * all three. Shown only as percentages, never as prices.
     */
    public static int[] winChance(JSONArray odds) {
        JSONObject o = odds == null || odds.length() == 0 ? null : odds.optJSONObject(0);
        if (o == null) return null;
        double h = chance(o.optJSONObject("homeTeamOdds")), a = chance(o.optJSONObject("awayTeamOdds")), d = chance(o.optJSONObject("drawOdds"));
        if (h <= 0 || a <= 0 || d <= 0) return null;
        double all = h + a + d;
        int hp = (int) Math.round(100 * h / all), ap = (int) Math.round(100 * a / all);
        return new int[]{hp, 100 - hp - ap, ap};
    }

    private static double chance(JSONObject side) {
        if (side == null) return 0;
        double ml = side.optDouble("moneyLine", Double.NaN);
        if (Double.isNaN(ml) || ml == 0) return 0;
        return ml > 0 ? 100.0 / (ml + 100.0) : -ml / (-ml + 100.0);
    }

    /** Pure: a side's last results as their letters, oldest first, five at most ("WWDLW"); "" without them. */
    public static String form(List<String[]> last) {
        StringBuilder b = new StringBuilder();
        if (last == null) return "";
        for (String[] g : last) {
            if (g == null || g.length == 0 || g[0] == null || g[0].isEmpty()) continue;
            char c = Character.toUpperCase(g[0].charAt(0));
            if ((c == 'W' || c == 'D' || c == 'L') && b.length() < 5) b.append(c);
        }
        return b.toString();
    }

    // ---- the shot map ---------------------------------------------------------------------------------------------------

    /**
     * Pure: the "Shot map" stat from FotMob's shots (ShotMap.parse), the first half's at half time or all of them:
     * {"Shot map", every shot as mapCode, "HAR 9 · 4 NOR" (each side's shots), "map"}; null with fewer than three.
     */
    public static String[] shotMap(List<ShotMap.Shot> all, boolean firstHalfOnly, String homeCode, String awayCode) {
        List<ShotMap.Shot> shots = ShotMap.of(all == null ? new ArrayList<>() : all, firstHalfOnly);
        if (shots.size() < 3) return null;
        int[] h = ShotMap.count(shots, true), a = ShotMap.count(shots, false);
        return new String[]{"Shot map", mapCode(shots), nz(homeCode) + " " + h[0] + " · " + a[0] + " " + nz(awayCode), "map"};
    }

    /** Pure: shots as "x:y:side:what:xg" by semicolons (x, y 0 to 1 across the drawn pitch, home shooting right; what 2 a goal, 1 on target, 0 off). */
    public static String mapCode(List<ShotMap.Shot> shots) {
        StringBuilder b = new StringBuilder();
        for (ShotMap.Shot s : shots) {
            float[] p = ShotMap.place(s);
            int what = "goal".equals(s.kind) ? 2 : "saved".equals(s.kind) ? 1 : 0;
            if (b.length() > 0) b.append(';');
            b.append(String.format(Locale.ROOT, "%.3f:%.3f:%d:%d:%.2f", p[0], p[1], s.home ? 1 : 2, what, s.xg));
        }
        return b.toString();
    }

    /** Pure: mapCode's shots back as five floats each {x, y, side, what, xg} (made once as a page comes out, never while drawn). */
    public static float[] mapValues(String code) {
        if (code == null || code.isEmpty()) return new float[0];
        String[] parts = code.split(";");
        float[] out = new float[parts.length * 5];
        int n = 0;
        for (String part : parts) {
            String[] f = part.split(":");
            if (f.length != 5) continue;
            try {
                for (int i = 0; i < 5; i++) out[n + i] = Float.parseFloat(f[i]);
                n += 5;
            } catch (NumberFormatException ignored) {
                // left out
            }
        }
        return n == out.length ? out : java.util.Arrays.copyOf(out, n);
    }

    // ---- the wave's values -----------------------------------------------------------------------------------------------

    /** Pure: the momentum's values for a wave stat, {minute, value}, as "minute:value" by commas ("21:35,22:-12"). */
    public static String waveCode(List<int[]> values) {
        StringBuilder b = new StringBuilder();
        for (int[] v : values == null ? new ArrayList<int[]>() : values) {
            if (v == null || v.length < 2) continue;
            if (b.length() > 0) b.append(',');
            b.append(v[0]).append(':').append(v[1]);
        }
        return b.toString();
    }

    /** Pure: the values back from waveCode (none it cannot read). */
    public static List<int[]> waveValues(String code) {
        List<int[]> out = new ArrayList<>();
        if (code == null || code.isEmpty()) return out;
        for (String part : code.split(",")) {
            int c = part.indexOf(':');
            if (c <= 0) continue;
            try {
                out.add(new int[]{Integer.parseInt(part.substring(0, c).trim()), Integer.parseInt(part.substring(c + 1).trim())});
            } catch (NumberFormatException ignored) {
                // left out
            }
        }
        return out;
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------

    private static int count(List<int[]> values, int fromExcl, int to) {
        int n = 0;
        for (int[] v : values) if (v != null && v.length >= 2 && v[0] > fromExcl && v[0] <= to) n++;
        return n;
    }

    private static double mean(List<int[]> values, int fromExcl, int to) {
        double sum = 0;
        int n = 0;
        for (int[] v : values) {
            if (v == null || v.length < 2 || v[0] <= fromExcl || v[0] > to) continue;
            sum += v[1];
            n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    // ---- a quick line after a card or a substitution -----------------------------------------------------------------------

    /** The switch the quick line after a card or a substitution comes under (GROUPS). */
    public static final String AFTER = "after";
    /** No more than one quick line this often. */
    public static final long QUICK_EVERY_MS = 120_000L;
    /** A quick line waits at most this long for its turn after its card's or substitution's pop-up, then is let go. */
    public static final long QUICK_WAIT_MS = 45_000L;
    /** The substitutions a side may make in normal time. */
    public static final int SUBS_ALLOWED = 5;

    /**
     * Pure: how many of a side's events of a kind there are up to and including the one at index upTo of events (in
     * their order): side as the events name it at sideAt ("home", or "1"), the kind a word at whatAt ("yellow card",
     * "substitution"; any case). 0 when upTo is outside them.
     */
    public static int countUpTo(List<String[]> events, int upTo, int sideAt, String side, int whatAt, String word) {
        if (events == null || upTo < 0 || upTo >= events.size() || side == null || word == null) return 0;
        String w = word.toLowerCase(Locale.ROOT);
        int n = 0;
        for (int i = 0; i <= upTo; i++) {
            String[] e = events.get(i);
            if (e == null || e.length <= Math.max(sideAt, whatAt) || !side.equals(e[sideAt]) || e[whatAt] == null) continue;
            if (e[whatAt].toLowerCase(Locale.ROOT).contains(w)) n++;
        }
        return n;
    }

    /** Pure: a side's fouls in a read as it stands (by, "Fouls": {name, home, away}), side 1 home, 2 away: "12"; "" for none. */
    public static String fouls(Map<String, String[]> by, int side) {
        String[] f = by == null ? null : by.get("Fouls");
        if (f == null || f.length < 3 || side < 1 || side > 2) return "";
        return lead(f[side]);
    }

    /**
     * Pure: the quick line after a side's card: {team, "3rd booking · 12 fouls", "", "one"} (nth its place among the
     * side's cards of its colour so far, 0 when not known; fouls the side's as the picture has them, "" when not known);
     * only what is known, null when nothing is.
     */
    public static String[] afterCard(String team, boolean red, int nth, String fouls) {
        if (team == null || team.trim().isEmpty()) return null;
        StringBuilder b = new StringBuilder();
        if (nth > 0) b.append(MatchStats.ordinal(nth)).append(red ? " red card" : " booking");
        int f = (int) number(fouls);
        if (f > 0) b.append(b.length() > 0 ? " · " : "").append(f).append(f == 1 ? " foul" : " fouls");
        return b.length() == 0 ? null : new String[]{team.trim(), b.toString(), "", "one"};
    }

    /**
     * Pure: the quick line after a side's substitution: {team, "2 of 5 subs used", "", "one"} (used the side's so far,
     * the change just made in it); in extra time, or past five, the number alone. Null when not known.
     */
    public static String[] afterSubs(String team, int used, boolean extraTime) {
        if (team == null || team.trim().isEmpty() || used <= 0) return null;
        String line = !extraTime && used <= SUBS_ALLOWED ? used + " of " + SUBS_ALLOWED + " subs used" : used + (used == 1 ? " sub used" : " subs used");
        return new String[]{team.trim(), line, "", "one"};
    }

    /** Pure: whether a quick line may come at now, the last at last (negative: none yet): at most one each QUICK_EVERY_MS. */
    public static boolean quickDue(long now, long last) {
        return last < 0 || now - last >= QUICK_EVERY_MS;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
