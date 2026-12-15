package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Player in focus, the same on Homefield TV and the phone (the approved mock-up 03): a lower third at the pop-up place
 * with a player's photo standing above its bar, a PLAYER IN FOCUS tab, his name, club, number and position, and the
 * numbers that are known of shots, key passes, passing and his rating (three or four of them, never a blank one).
 *
 * <p>About every twenty minutes of play as the picture shows them (from 25', 50' and 70', each slot once, at most three a
 * game), never within two minutes of a goal or a card on the picture nor while anything else is out, it picks the best
 * performer so far by rating, the best of a club the family follows when it is playing, never the same player twice.
 * The figures are ESPN's (its rosters: shots, its live rating) and FotMob's per-player stats from the match details the
 * apps already read (key passes, passes, FotMob's rating), as the picture has reached them (read ahead, held back).
 * The family's switch "Player spotlight" (on unless switched off), synced as board.spotlight. Pure but for SpotlightBar.
 */
public final class Spotlight {
    private Spotlight() {}

    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "spotlight", SYNC = "board.spotlight";
    /** The minutes of play (the picture's clock) a slot opens at, and how long each stays open. */
    public static final int[] DUE = {25, 50, 70};
    public static final int WINDOW = 12;
    /** At most this many a game. */
    public static final int MOST = 3;
    /**
     * The picture clear of a goal or a card this many minutes (their minutes on the board's clock), and of anything else
     * out (a pop-up, the stats, the line-ups) this long, before it comes.
     */
    public static final int QUIET_MINUTES = 2;
    public static final long CLEAR_MS = 20_000L;
    /** How long it stays up. */
    public static final long SHOW_MS = 9_000L;
    /** The fewest numbers it shows (else the player is passed over). */
    public static final int LEAST_CHIPS = 3;

    /** ESPN's line-up rows, as both apps' summaries index them (Espn.P_*). */
    public static final int R_NUMBER = 0, R_NAME = 1, R_POSITION = 2, R_STARTER = 3, R_SHORT = 5, R_ON = 6, R_OFF = 7, R_CARDS = 9, R_ID = 11,
            R_RATING = 12, R_SHOTS = 13;

    /** One player's figures as FotMob's match details give them (-1, "": not given). */
    public static final class Stats {
        public String id = "", name = "", rating = "";
        public int teamId, shots = -1, keyPasses = -1, passes = -1, passesTotal = -1;
    }

    /** One player as the spotlight knows him: who he is and his figures so far (-1, "": not known). */
    public static final class Player {
        public String espnId = "", fotmobId = "", name = "", first = "", last = "", number = "", position = "";
        /** 1 home, 2 away. */
        public int side;
        public int shots = -1, keyPasses = -1, passPct = -1;
        public String rating = "";
        /** On the pitch now (a starter not taken off, or on as a substitute and not taken off again). */
        public boolean on;
        /** Started the game (else came on: his minute on, -1 not known). */
        public boolean starter;
        public int onMinute = -1;

        /** The key it is known by in a game (never picked twice). */
        public String key() {
            return !espnId.isEmpty() ? "e" + espnId : "n" + plain(name);
        }
    }

    // ---- FotMob's per-player stats ----------------------------------------------------------------------------------------

    /**
     * Pure: each player's figures from FotMob's match details (content.playerStats, keyed by its player id: its stat
     * groups, each a map of {key, stat {value, total}}, or the older "40/46 (87%)" words), with the line-ups' ratings
     * (content.lineup: performance.rating) where playerStats has none. Empty when FotMob gives none.
     */
    public static Map<String, Stats> fotmob(JSONObject details) {
        Map<String, Stats> out = new HashMap<>();
        JSONObject content = details == null ? null : details.optJSONObject("content");
        if (content == null) return out;
        JSONObject ps = content.optJSONObject("playerStats");
        if (ps != null) {
            for (Iterator<String> it = ps.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONObject p = ps.optJSONObject(k);
                if (p == null) continue;
                Stats s = new Stats();
                s.id = p.has("id") ? String.valueOf(p.optLong("id")) : k;
                s.name = p.optString("name", "").trim();
                s.teamId = p.optInt("teamId");
                JSONArray groups = p.optJSONArray("stats");
                for (int i = 0; groups != null && i < groups.length(); i++) {
                    JSONObject g = groups.optJSONObject(i);
                    JSONObject st = g == null ? null : g.optJSONObject("stats");
                    if (st == null) continue;
                    for (Iterator<String> in = st.keys(); in.hasNext(); ) {
                        String title = in.next();
                        JSONObject one = st.optJSONObject(title);
                        if (one != null) stat(s, one.optString("key", ""), title, one);
                    }
                }
                if (!s.name.isEmpty() || !s.id.isEmpty()) out.put(s.id, s);
            }
        }
        // the line-ups' ratings (FotMob's own) where the stats had none
        JSONObject lu = content.optJSONObject("lineup");
        for (String side : new String[]{"homeTeam", "awayTeam"}) {
            JSONObject t = lu == null ? null : lu.optJSONObject(side);
            for (String list : new String[]{"starters", "subs"}) {
                JSONArray a = t == null ? null : t.optJSONArray(list);
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONObject pl = a.optJSONObject(i);
                    if (pl == null || pl.optLong("id") <= 0) continue;
                    JSONObject perf = pl.optJSONObject("performance");
                    String r = perf == null ? "" : rating(perf.opt("rating"));
                    if (r.isEmpty()) continue;
                    String id = String.valueOf(pl.optLong("id"));
                    Stats s = out.get(id);
                    if (s == null) {
                        s = new Stats();
                        s.id = id;
                        s.name = pl.optString("name", "").trim();
                        s.teamId = t.optInt("id");
                        out.put(id, s);
                    }
                    if (s.rating.isEmpty()) s.rating = r;
                }
            }
        }
        return out;
    }

    /** One of FotMob's stats into s, by its key or its title. */
    private static void stat(Stats s, String key, String title, JSONObject one) {
        String k = key.toLowerCase(Locale.ROOT), t = title.toLowerCase(Locale.ROOT);
        JSONObject st = one.optJSONObject("stat");
        Object v = st != null ? st.opt("value") : one.opt("value");
        if (k.equals("rating_title") || k.equals("rating") || t.equals("fotmob rating") || t.equals("rating")) {
            String r = rating(v);
            if (!r.isEmpty()) s.rating = r;
        } else if (k.equals("total_shots") || t.equals("total shots") || t.equals("shots")) {
            int n = whole(v);
            if (n >= 0) s.shots = n;
        } else if (k.equals("chances_created") || k.equals("key_passes") || t.equals("chances created") || t.equals("key passes")) {
            int n = whole(v);
            if (n >= 0) s.keyPasses = n;
        } else if (k.equals("accurate_passes") || t.equals("accurate passes")) {
            int[] f = fraction(v, st != null ? st.opt("total") : null);
            if (f != null) {
                s.passes = f[0];
                s.passesTotal = f[1];
            }
        }
    }

    /** Pure: a rating as shown, to one place ("7.9"); "" when it is none (FotMob's 0 before a player has played). */
    static String rating(Object v) {
        double d;
        if (v instanceof Number) d = ((Number) v).doubleValue();
        else {
            try {
                d = Double.parseDouble(String.valueOf(v).trim());
            } catch (RuntimeException e) {
                return "";
            }
        }
        if (!(d > 0.0) || d > 10.0) return "";
        return String.format(Locale.UK, "%.1f", Math.round(d * 10) / 10.0);
    }

    private static int whole(Object v) {
        if (v instanceof Number) return (int) Math.round(((Number) v).doubleValue());
        if (v == null) return -1;
        try {
            return (int) Math.round(Double.parseDouble(String.valueOf(v).trim()));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static final java.util.regex.Pattern OF = java.util.regex.Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");

    /** {made, tried} from {value, total}, or from words "40/46 (87%)"; null when neither is there. */
    static int[] fraction(Object value, Object total) {
        if (value instanceof Number && total instanceof Number) {
            int a = ((Number) value).intValue(), b = ((Number) total).intValue();
            return b > 0 && a >= 0 && a <= b ? new int[]{a, b} : null;
        }
        if (value == null) return null;
        java.util.regex.Matcher m = OF.matcher(String.valueOf(value));
        if (!m.find()) return null;
        int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
        return b > 0 && a <= b ? new int[]{a, b} : null;
    }

    // ---- the players ---------------------------------------------------------------------------------------------------

    /**
     * Pure: both sides' players from ESPN's line-up rows (R_*) with FotMob's figures matched to them by name (FotMob's
     * rating before ESPN's worked-out one, its key passes and passing; shots ESPN's, else FotMob's). fotmob may be null.
     */
    public static List<Player> players(List<String[]> home, List<String[]> away, Map<String, Stats> fotmob) {
        List<Player> out = new ArrayList<>();
        Map<String, Stats> byName = new HashMap<>(), bySurname = new HashMap<>();
        if (fotmob != null) {
            for (Stats s : fotmob.values()) {
                String n = plain(s.name);
                if (n.isEmpty()) continue;
                byName.put(n, s);
                String sur = surname(n);
                // a surname two of them share finds neither
                bySurname.put(sur, bySurname.containsKey(sur) ? null : s);
            }
        }
        for (int side = 1; side <= 2; side++) {
            List<String[]> rows = side == 1 ? home : away;
            if (rows == null) continue;
            for (String[] r : rows) {
                if (r == null || r.length <= R_NAME || cell(r, R_NAME).isEmpty()) continue;
                Player p = new Player();
                p.side = side;
                p.name = cell(r, R_NAME);
                p.last = cell(r, R_SHORT).isEmpty() ? lastOf(p.name) : cell(r, R_SHORT);
                p.first = firstOf(p.name, p.last);
                p.number = cell(r, R_NUMBER);
                p.position = positionWords(cell(r, R_POSITION));
                p.espnId = cell(r, R_ID);
                p.starter = "1".equals(cell(r, R_STARTER));
                String on = cell(r, R_ON), off = cell(r, R_OFF);
                p.onMinute = on.isEmpty() ? -1 : minute(on);
                // on the pitch: started or came on, not taken off nor sent off
                p.on = (p.starter || !on.isEmpty()) && off.isEmpty() && !cell(r, R_CARDS).contains("R");
                p.rating = cell(r, R_RATING);
                String shots = cell(r, R_SHOTS);
                p.shots = shots.isEmpty() ? -1 : whole(shots);
                String n = plain(p.name);
                Stats s = byName.get(n);
                if (s == null) s = bySurname.get(surname(n));
                if (s != null) {
                    p.fotmobId = s.id;
                    if (!s.rating.isEmpty()) p.rating = s.rating;
                    if (p.shots < 0) p.shots = s.shots;
                    p.keyPasses = s.keyPasses;
                    if (s.passesTotal > 0) p.passPct = Math.round(100f * s.passes / s.passesTotal);
                }
                out.add(p);
            }
        }
        return out;
    }

    /** Pure: the numbers to show for p, known ones only: {figure, label}; RATING last (drawn as its chip). */
    public static List<String[]> chips(Player p) {
        List<String[]> out = new ArrayList<>();
        if (p == null) return out;
        if (p.shots >= 0) out.add(new String[]{String.valueOf(p.shots), "SHOTS"});
        if (p.keyPasses >= 0) out.add(new String[]{String.valueOf(p.keyPasses), "KEY PASSES"});
        if (p.passPct >= 0) out.add(new String[]{p.passPct + "%", "PASSING"});
        if (!rating(p.rating).isEmpty()) out.add(new String[]{rating(p.rating), "RATING"});
        return out;
    }

    /**
     * Pure: who to put in focus: of those on the pitch with a rating and at least LEAST_CHIPS numbers, never one shown
     * already (shown: their keys), the best rated of the side the family follows (1 home, 2 away) when it has one, else
     * the best of all; more shots then more key passes break a tie. null for none.
     */
    public static Player pick(List<Player> all, int followed, Set<String> shown) {
        Player best = null, bestMine = null;
        if (all == null) return null;
        for (Player p : all) {
            if (p == null || !p.on || chips(p).size() < LEAST_CHIPS || rating(p.rating).isEmpty()) continue;
            if (shown != null && shown.contains(p.key())) continue;
            if (better(p, best)) best = p;
            if (followed > 0 && p.side == followed && better(p, bestMine)) bestMine = p;
        }
        return bestMine != null ? bestMine : best;
    }

    private static boolean better(Player a, Player b) {
        if (b == null) return true;
        double ra = Double.parseDouble(rating(a.rating)), rb = Double.parseDouble(rating(b.rating));
        if (ra != rb) return ra > rb;
        if (a.shots != b.shots) return a.shots > b.shots;
        return a.keyPasses > b.keyPasses;
    }

    /** Pure: the slot open at a minute of play (0 to DUE.length - 1), or -1 when none is. */
    public static int slot(int minute) {
        for (int i = DUE.length - 1; i >= 0; i--) if (minute >= DUE[i] && minute < DUE[i] + WINDOW) return i;
        return -1;
    }

    /** Pure: whether the picture is clear of a goal or a card: none in the QUIET_MINUTES before minute (moments: their minutes). */
    public static boolean quiet(int minute, List<Integer> moments) {
        if (moments != null) for (Integer m : moments) if (m != null && m <= minute && minute - m < QUIET_MINUTES) return false;
        return true;
    }

    /** One game's spotlights: the slots used and the players shown (a game's own, let go with it). */
    public static final class Run {
        private String game = "";
        private final boolean[] used = new boolean[DUE.length];
        public final Set<String> shown = new java.util.HashSet<>();
        private int count;

        /** The game this is for (another one: all of it again). */
        public void game(String id) {
            String g = id == null ? "" : id;
            if (g.equals(game)) return;
            game = g;
            java.util.Arrays.fill(used, false);
            shown.clear();
            count = 0;
        }

        /**
         * Pure but for its own state: whether one is due now: in play (not half time), a slot open at the picture's
         * minute and not used, fewer than MOST so far, the picture quiet of goals and cards, nothing out for CLEAR_MS.
         */
        public boolean due(int minute, boolean inPlay, List<Integer> moments, long sinceBusyMs) {
            int s = slot(minute);
            return inPlay && s >= 0 && !used[s] && count < MOST && quiet(minute, moments) && sinceBusyMs >= CLEAR_MS;
        }

        /** The slot at minute taken by p (shown, or given up on for want of anyone). */
        public void took(int minute, Player p) {
            int s = slot(minute);
            if (s >= 0) used[s] = true;
            if (p != null) {
                shown.add(p.key());
                count++;
            }
        }

        public int count() {
            return count;
        }
    }

    // ---- words -------------------------------------------------------------------------------------------------------------

    /** Pure: "Riverside · No. 10 · Midfielder", from the parts known. */
    public static String line(String club, Player p) {
        StringBuilder b = new StringBuilder();
        if (club != null && !club.isEmpty()) b.append(club);
        if (p != null && !p.number.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("No. ").append(p.number);
        if (p != null && !p.position.isEmpty()) b.append(b.length() > 0 ? " · " : "").append(p.position);
        return b.toString();
    }

    /** Pure: a position in words from ESPN's ("G", "CD-L", "RB", "AM", "CF-R"). */
    public static String positionWords(String position) {
        String p = position == null ? "" : position.toUpperCase(Locale.ROOT).trim();
        if (p.isEmpty()) return "";
        if (p.startsWith("G")) return "Goalkeeper";
        if (p.startsWith("CD") || p.startsWith("D") || p.equals("LB") || p.equals("RB") || p.endsWith("WB") || p.startsWith("SW")) return "Defender";
        if (p.startsWith("F") || p.startsWith("CF") || p.startsWith("ST") || p.equals("LW") || p.equals("RW")) return "Forward";
        return "Midfielder";
    }

    /** Pure: a rating's chip colour: blue from 8, green from 7, amber from 6, orange-red under. */
    public static int ratingColour(String rating) {
        String r = rating(rating);
        if (r.isEmpty()) return 0xFF6B7280;
        double v = Double.parseDouble(r);
        return v >= 8.0 ? 0xFF2F7BEF : v >= 7.0 ? 0xFF1FB45A : v >= 6.0 ? 0xFFE59A12 : 0xFFE5533D;
    }

    /** Pure: 1st, 2nd, 3rd, 4th ... 11th, 12th, 13th, 21st. */
    public static String ordinalOf(int n) {
        int t = n % 100;
        String suf = t >= 11 && t <= 13 ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + suf;
    }

    /** "67'", "90'+3" as a minute (67, 93), a board's clock "58:20" as 58; -1 for none. */
    public static int minute(String clock) {
        if (clock == null) return -1;
        int total = 0, cur = 0;
        boolean any = false;
        for (char ch : clock.toCharArray()) {
            if (ch == ':') break;
            if (Character.isDigit(ch)) {
                cur = cur * 10 + (ch - '0');
                any = true;
            } else if (ch == '+') {
                total += cur;
                cur = 0;
            }
        }
        return any ? total + cur : -1;
    }

    private static String cell(String[] r, int i) {
        return i < r.length && r[i] != null ? r[i].trim() : "";
    }

    private static String lastOf(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.lastIndexOf(' ');
        return sp < 0 ? n : n.substring(sp + 1);
    }

    private static String firstOf(String name, String last) {
        String n = name == null ? "" : name.trim();
        if (last != null && !last.isEmpty() && n.endsWith(last) && n.length() > last.length()) return n.substring(0, n.length() - last.length()).trim();
        return "";
    }

    /** Pure: a name for matching: no accents, lower case, letters and spaces. */
    static String plain(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String surname(String plain) {
        int sp = plain.lastIndexOf(' ');
        return sp < 0 ? plain : plain.substring(sp + 1);
    }
}
