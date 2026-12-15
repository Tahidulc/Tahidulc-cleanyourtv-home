package com.gathin.broadcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Cards and bans, the same on Homefield TV and the phone (the approved mock-ups 04 and 04-b): a small tab by the board
 * "ONE FROM A BAN" for a player of the watched game one yellow card short of a suspension, once as he starts (early in
 * the game) or comes on, and "BANNED NEXT GAME" if he is then booked; and a team's tab "3 yellows · RED-CARD RISK" once
 * when a side has three yellow cards in the game. Every card as the picture shows it (its minute passed on the board's
 * clock), never before.
 *
 * <p>The season's yellow cards are ESPN's roster for the competition (each player's figures there; two reads a game, kept
 * half an hour), read once off the main thread. A player's tab only where the competition's rule is well known (RULES:
 * the Premier League, the UEFA club competitions, LaLiga, the Bundesliga); anywhere else only the team's tab. The
 * family's switch "Cards and bans" (on unless switched off), synced as board.bans. Pure but for BanTab.
 */
public final class Bans {
    private Bans() {}

    /** Its preference key (each app's scoreboard file) and the sync's setting name (SYNC.md). */
    public static final String KEY = "bans", SYNC = "board.bans";
    /** A side's yellows in the game that bring its tab. */
    public static final int TEAM_RISK = 3;
    /** A starter's tab only in the game's first minutes; a substitute's within a few minutes of his coming on. */
    public static final int EARLY_MINUTES = 20, SUB_MINUTES = 5;
    /** How long each tab stays up. */
    public static final long PLAYER_MS = 8_000L, BOOKED_MS = 6_000L, TEAM_MS = 7_000L;

    /** The competitions whose rule is known: a ban each time a player reaches one of these yellows (by ESPN's slug). */
    public static final String[] RULES = {"eng.1", "uefa.champions", "uefa.europa", "uefa.europa.conf", "esp.1", "ger.1"};

    /** Pure: whether a competition's rule is known here. */
    public static boolean known(String slug) {
        for (String s : RULES) if (s.equals(slug)) return true;
        return false;
    }

    /**
     * Pure: whether reaching n yellows in the competition brings a one-game ban at the club's matchweek (Premier League:
     * 5 up to its 19th game, 10 up to its 32nd, 15 any time; UEFA's club competitions: the third, then every second one;
     * LaLiga every fifth; the Bundesliga the fifth, tenth and fifteenth).
     */
    public static boolean bans(String slug, int n, int matchweek) {
        if (n <= 0 || slug == null) return false;
        switch (slug) {
            case "eng.1":
                return n == 5 && matchweek <= 19 || n == 10 && matchweek <= 32 || n == 15;
            case "uefa.champions": case "uefa.europa": case "uefa.europa.conf":
                return n >= 3 && n % 2 == 1;
            case "esp.1":
                return n % 5 == 0;
            case "ger.1":
                return n == 5 || n == 10 || n == 15;
            default:
                return false;
        }
    }

    /** Pure: one yellow from a ban: his next one (with yellows already this season) would bring one. */
    public static boolean oneFrom(String slug, int yellows, int matchweek) {
        return yellows >= 0 && known(slug) && bans(slug, yellows + 1, matchweek);
    }

    /** Pure: the club's matchweek for this game from its games played before it (the table), else guessed from the date. */
    public static int matchweek(int played, int month, int day) {
        if (played > 0) return played + 1;
        if (month >= 8) return 10;
        if (month < 4 || month == 4 && day < 20) return 25;
        return 35;
    }

    /**
     * Pure: each player's yellow cards in the competition from ESPN's roster for it (athletes, each with its statistics'
     * splits and categories, "yellowCards"), by ESPN's athlete id and by his name made plain; empty without them.
     */
    public static Map<String, Integer> yellows(JSONObject roster) {
        Map<String, Integer> out = new HashMap<>();
        JSONArray as = roster == null ? null : roster.optJSONArray("athletes");
        for (int i = 0; as != null && i < as.length(); i++) {
            JSONObject a = as.optJSONObject(i);
            if (a == null) continue;
            JSONObject st = a.optJSONObject("statistics");
            JSONObject sp = st == null ? null : st.optJSONObject("splits");
            JSONArray cats = sp == null ? null : sp.optJSONArray("categories");
            int y = -1;
            for (int c = 0; cats != null && c < cats.length() && y < 0; c++) {
                JSONArray list = cats.optJSONObject(c) == null ? null : cats.optJSONObject(c).optJSONArray("stats");
                for (int k = 0; list != null && k < list.length(); k++) {
                    JSONObject x = list.optJSONObject(k);
                    if (x == null || !"yellowCards".equals(x.optString("name"))) continue;
                    Object v = x.has("value") ? x.opt("value") : x.opt("displayValue");
                    try {
                        y = (int) Math.round(Double.parseDouble(String.valueOf(v).trim()));
                    } catch (RuntimeException e) {
                        y = -1;
                    }
                    break;
                }
            }
            if (y < 0) continue;
            String id = a.optString("id", "");
            if (!id.isEmpty()) out.put("e" + id, y);
            String name = Spotlight.plain(a.optString("displayName", ""));
            if (!name.isEmpty()) out.put("n" + name, y);
        }
        return out;
    }

    /** Pure: his yellows this season from yellows (by ESPN id, else by name); -1 when not known. */
    public static int of(Map<String, Integer> yellows, String espnId, String name) {
        if (yellows == null) return -1;
        Integer y = espnId == null || espnId.isEmpty() ? null : yellows.get("e" + espnId);
        if (y == null) y = yellows.get("n" + Spotlight.plain(name));
        return y == null ? -1 : y;
    }

    /** One card of the game: its minute, side (1 home, 2 away), player, ESPN id, red or not. */
    public static final class Card {
        public int minute, side;
        public String player = "", id = "", key = "";
        public boolean red;
    }

    /**
     * Pure: the yellow and red cards among a summary's events ({minute, what, player, "home"/"away", key, second, first
     * player's id, ...}), oldest first.
     */
    public static List<Card> cards(List<String[]> events) {
        List<Card> out = new ArrayList<>();
        if (events == null) return out;
        for (String[] e : events) {
            if (e == null || e.length < 4) continue;
            String what = e[1] == null ? "" : e[1].toLowerCase(Locale.ROOT);
            boolean yellow = what.contains("yellow card"), red = what.contains("red card");
            if (!yellow && !red) continue;
            Card c = new Card();
            c.minute = Spotlight.minute(e[0]);
            c.side = "home".equals(e[3]) ? 1 : "away".equals(e[3]) ? 2 : 0;
            c.player = e[2] == null ? "" : e[2];
            c.key = e.length > 4 && e[4] != null ? e[4] : c.minute + c.player;
            c.id = e.length > 6 && e[6] != null ? e[6] : "";
            c.red = red && !yellow;
            if (c.side > 0 && c.minute >= 0) out.add(c);
        }
        return out;
    }

    /** Pure: a side's yellow cards the picture has shown by minute (its own clock's minute). */
    public static int yellowsBy(List<Card> cards, int side, int minute) {
        int n = 0;
        if (cards != null) for (Card c : cards) if (!c.red && c.side == side && c.minute <= minute) n++;
        return n;
    }

    /** What a tab shows: a player one from a ban, a player booked into one, a side at risk. */
    public static final int ONE_FROM = 1, BANNED = 2, TEAM = 3;

    /** One tab to show. */
    public static final class Tab {
        public int kind, side;
        /** ONE_FROM and BANNED: the player, his number, his yellows this season (with tonight's when booked). */
        public String player = "", number = "", espnId = "", fotmobId = "";
        public int yellows;
        /** TEAM: the side's yellows in the game. */
        public int teamYellows;

        public long showFor() {
            return kind == TEAM ? TEAM_MS : kind == BANNED ? BOOKED_MS : PLAYER_MS;
        }
    }

    /** The words on a tab's header ("ONE FROM A BAN", "BANNED NEXT GAME") and its far end ("NEXT YELLOW = 1 GAME"). */
    public static String head(int kind) {
        return kind == BANNED ? "BANNED NEXT GAME" : kind == ONE_FROM ? "ONE FROM A BAN" : "RED-CARD RISK";
    }

    public static String far(int kind) {
        return kind == ONE_FROM ? "NEXT YELLOW = 1 GAME" : kind == BANNED ? "SUSPENDED FOR 1 GAME" : "";
    }

    /** Pure: "4 yellows this season", "5th yellow this season". */
    public static String seasonWords(int kind, int yellows) {
        if (kind == BANNED) return Spotlight.ordinalOf(yellows) + " yellow this season";
        return yellows + (yellows == 1 ? " yellow" : " yellows") + " this season";
    }

    /**
     * One game's tabs: who has been warned, booked or said, and which sides' risk has been said; the tabs waiting, each
     * shown once (a game's own, let go with it).
     */
    public static final class Run {
        private String game = "";
        private final Set<String> warned = new HashSet<>(), booked = new HashSet<>();
        private final boolean[] teamSaid = new boolean[3];
        public final java.util.ArrayDeque<Tab> waiting = new java.util.ArrayDeque<>();

        public void game(String id) {
            String g = id == null ? "" : id;
            if (g.equals(game)) return;
            game = g;
            warned.clear();
            booked.clear();
            teamSaid[1] = teamSaid[2] = false;
            waiting.clear();
        }

        /**
         * Pure but for its own state: what the picture at minute brings (in play): each player on the pitch one yellow
         * from a ban, warned once early (a starter in the first EARLY_MINUTES, one coming on within SUB_MINUTES of it);
         * each of them booked (his yellow on the picture, not sent off): banned next game, unless the card's own pop-up
         * says it (saidByCard); and a side reaching TEAM_RISK yellows, once. players: both sides' (Spotlight.Player),
         * season: their yellows this season (Bans.yellows; null not read: no player's tab), weeks: each side's matchweek.
         */
        public void at(int minute, String slug, List<Spotlight.Player> players, Map<String, Integer> season, int[] weeks,
                       List<Card> cards, boolean playersOn, boolean teamOn, boolean saidByCard) {
            if (playersOn && season != null && players != null && known(slug)) {
                for (Spotlight.Player p : players) {
                    int y = of(season, p.espnId, p.name);
                    int week = weeks == null || p.side < 1 || p.side >= weeks.length ? 20 : weeks[p.side];
                    if (y < 0 || !oneFrom(slug, y, week)) continue;
                    String k = p.key();
                    Card yellow = bookedIn(cards, p, minute);
                    if (yellow != null) {
                        if (booked.add(k) && !saidByCard && !sentOff(cards, p, minute)) waiting.add(tab(BANNED, p, y + 1));
                        warned.add(k);
                        continue;
                    }
                    boolean early = p.starter ? minute <= EARLY_MINUTES : p.onMinute >= 0 && minute >= p.onMinute && minute - p.onMinute <= SUB_MINUTES;
                    if (p.on && early && warned.add(k)) waiting.add(tab(ONE_FROM, p, y));
                }
            }
            for (int side = 1; teamOn && side <= 2; side++) {
                int n = yellowsBy(cards, side, minute);
                if (n >= TEAM_RISK && !teamSaid[side]) {
                    teamSaid[side] = true;
                    Tab t = new Tab();
                    t.kind = TEAM;
                    t.side = side;
                    t.teamYellows = n;
                    waiting.add(t);
                }
            }
        }

        private static Tab tab(int kind, Spotlight.Player p, int yellows) {
            Tab t = new Tab();
            t.kind = kind;
            t.side = p.side;
            t.player = p.last.isEmpty() ? p.name : p.last;
            t.number = p.number;
            t.espnId = p.espnId;
            t.fotmobId = p.fotmobId;
            t.yellows = yellows;
            return t;
        }
    }

    /** Pure: his yellow card on the picture by minute (matched by ESPN id, else by name), or null. */
    static Card bookedIn(List<Card> cards, Spotlight.Player p, int minute) {
        if (cards == null) return null;
        for (Card c : cards) {
            if (c.red || c.side != p.side || c.minute > minute) continue;
            if (!c.id.isEmpty() && c.id.equals(p.espnId) || c.id.isEmpty() && Spotlight.plain(c.player).equals(Spotlight.plain(p.name))) return c;
        }
        return null;
    }

    private static boolean sentOff(List<Card> cards, Spotlight.Player p, int minute) {
        if (cards == null) return false;
        for (Card c : cards) {
            if (!c.red || c.side != p.side || c.minute > minute) continue;
            if (!c.id.isEmpty() && c.id.equals(p.espnId) || Spotlight.plain(c.player).equals(Spotlight.plain(p.name))) return true;
        }
        return false;
    }
}
