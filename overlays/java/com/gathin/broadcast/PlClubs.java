package com.gathin.broadcast;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The Premier League's clubs (this season's, and the ones just relegated) under every name the sources give them: ESPN's
 * short names ("C Palace", "Man Utd", "Nottm Forest", "Spurs") and full ones, the Premier League fantasy game's ("Nott'm
 * Forest", "Brighton"), TheSportsDB's ("Brighton and Hove Albion", "AFC Bournemouth"); each with ESPN's team id and
 * TheSportsDB's. Names are compared folded: lower case, no accents or apostrophes, "&" as "and", "Utd" as "United",
 * without "FC", "AFC" or "CF". Pure.
 */
public final class PlClubs {
    private PlClubs() { }

    /** One club: its full name, ESPN's id, TheSportsDB's id. */
    public static final class Club {
        public final String name, espnId, sportsDbId;

        Club(String name, String espnId, String sportsDbId) {
            this.name = name;
            this.espnId = espnId;
            this.sportsDbId = sportsDbId;
        }
    }

    private static final Map<String, Club> BY_NAME = new HashMap<>(), BY_ESPN = new HashMap<>();

    private static void add(String name, String espnId, String sportsDbId, String... aliases) {
        Club c = new Club(name, espnId, sportsDbId);
        BY_ESPN.put(espnId, c);
        BY_NAME.put(key(name), c);
        for (String a : aliases) BY_NAME.put(key(a), c);
    }

    static {
        add("Arsenal", "359", "133604", "Arsenal FC", "The Gunners");
        add("Aston Villa", "362", "133601", "Villa");
        add("AFC Bournemouth", "349", "134301", "Bournemouth");
        add("Brentford", "337", "134355");
        add("Brighton & Hove Albion", "331", "133619", "Brighton", "Brighton Hove Albion", "Brighton & Hove", "Brighton Hove");
        add("Burnley", "379", "133623");
        add("Chelsea", "363", "133610");
        add("Coventry City", "388", "133625", "Coventry");
        add("Crystal Palace", "384", "133632", "C Palace", "C. Palace", "Palace");
        add("Everton", "368", "133615");
        add("Fulham", "370", "133600");
        add("Hull City", "306", "133617", "Hull");
        add("Ipswich Town", "373", "133622", "Ipswich");
        add("Leeds United", "357", "133635", "Leeds", "Leeds Utd");
        add("Leicester City", "375", "133626", "Leicester");
        add("Liverpool", "364", "133602");
        add("Manchester City", "382", "133613", "Man City", "Man. City", "Manchester C");
        add("Manchester United", "360", "133612", "Man Utd", "Man United", "Man. United", "Manchester Utd", "Man U");
        add("Newcastle United", "361", "134777", "Newcastle", "Newcastle Utd");
        add("Nottingham Forest", "393", "133720", "Nottm Forest", "Nott'm Forest", "Nott'ham Forest", "Notts Forest",
                "Nottingham F", "Nottingham F.", "N Forest", "Forest");
        add("Sheffield United", "398", "133811", "Sheffield Utd", "Sheff Utd");
        add("Southampton", "376", "134778");
        add("Sunderland", "366", "133603");
        add("Tottenham Hotspur", "367", "133616", "Spurs", "Tottenham", "Tottenham Hotspurs");
        add("West Ham United", "371", "133636", "West Ham", "West Ham Utd");
        add("Wolverhampton Wanderers", "380", "133599", "Wolves", "Wolverhampton");
    }

    /** Pure: a club's name folded for comparing ("Nott'm Forest FC": "nottm forest", "Brighton & Hove": "brighton and hove"). */
    public static String key(String name) {
        if (name == null) return "";
        String t = name.replace("&", " and ").replace("'", "").replace("’", "").replace(".", " ")
                .replace("ø", "o").replace("Ø", "O").replace("æ", "ae").replace("ß", "ss");
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ");
        StringBuilder b = new StringBuilder();
        for (String w : t.trim().split("\\s+")) {
            if (w.isEmpty() || "fc".equals(w) || "afc".equals(w) || "cf".equals(w)) continue;
            if (b.length() > 0) b.append(' ');
            b.append("utd".equals(w) ? "united" : w);
        }
        return b.toString();
    }

    /** The club by any of its names, or null for a club not in the list. */
    public static Club byName(String name) {
        String k = key(name);
        return k.isEmpty() ? null : BY_NAME.get(k);
    }

    /** The club by ESPN's team id, or null. */
    public static Club byEspnId(String espnId) {
        return espnId == null || espnId.isEmpty() ? null : BY_ESPN.get(espnId.trim());
    }

    /** The club by ESPN's id when it is one of these, else by its name; null for neither. */
    public static Club of(String name, String espnId) {
        Club c = byEspnId(espnId);
        return c != null ? c : byName(name);
    }

    /** Its full name ("Man Utd": "Manchester United"), or the name as given for a club not in the list. */
    public static String fullName(String name) {
        Club c = byName(name);
        return c == null ? name : c.name;
    }

    /** Whether both names are of clubs in the list: then same() is the answer, not a guess. */
    public static boolean known(String a, String b) {
        return byName(a) != null && byName(b) != null;
    }

    /** Whether two names are the same club in the list (false when either is not in it). */
    public static boolean same(String a, String b) {
        Club x = byName(a), y = byName(b);
        return x != null && x == y;
    }
}
