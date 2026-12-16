package com.gathin.tvhomephone.sports;

import com.gathin.tvhomephone.Net;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which British channel shows a game live (the TV's TvGuide): the "Live" listings of the football channels in the
 * public schedule behind Sky's TV guide, matched to the two clubs and the kick-off; then ESPN's own channel names and
 * the competition's main broadcasters, for the names a playlist may carry. Off the main thread.
 */
public final class Channels {
    private Channels() {}

    private static final String SCHEDULE = "https://awk.epgsky.com/hawk/linear/schedule/%s/%s";
    private static final long FRESH_MS = 30 * 60_000L;

    /** Sky guide service id and name, best channel first (the TV's football_tv_channels). */
    static final String[][] FOOTBALL = {{"4002", "Sky Sports Main Event"}, {"4010", "Sky Sports Premier League"},
            {"3625", "TNT Sports 1"}, {"3939", "Sky Sports Football"}, {"3627", "TNT Sports 2"}, {"3629", "TNT Sports 3"},
            {"4040", "TNT Sports 4"}, {"3940", "Sky Sports+"}, {"4090", "Sky Sports Mix"}, {"1289", "Premier Sports 1"},
            {"1290", "Premier Sports 2"}, {"3007", "BBC One"}, {"6504", "ITV1"}, {"4075", "Channel 4"}, {"4058", "5"}};

    static final String[][] ALIASES = {{"spurs", "tottenham"}, {"man utd", "manchester united"},
            {"man united", "manchester united"}, {"man city", "manchester city"}, {"c. palace", "crystal palace"},
            {"b. munich", "bayern munich"}, {"b. dortmund", "borussia dortmund"}, {"nott'm forest", "nottingham forest"},
            {"forest", "nottingham forest"}, {"wolves", "wolverhampton"}, {"psg", "paris saint-germain"},
            {"inter", "internazionale"}, {"atletico", "atletico madrid"}, {"sheff utd", "sheffield united"},
            {"sheff wed", "sheffield wednesday"}, {"qpr", "queens park rangers"}};

    private static final Map<String, String[]> RIGHTS = new HashMap<>();
    static {
        RIGHTS.put("eng.1", new String[]{"Sky Sports Premier League", "TNT Sports 1"});
        RIGHTS.put("eng.2", new String[]{"Sky Sports Football", "Sky Sports+"});
        RIGHTS.put("eng.league_cup", new String[]{"Sky Sports Football", "Sky Sports Main Event", "Sky Sports+"});
        RIGHTS.put("eng.fa", new String[]{"BBC One", "ITV1", "TNT Sports 1"});
        RIGHTS.put("uefa.champions", new String[]{"TNT Sports 1", "TNT Sports 2", "Amazon Prime Video"});
        RIGHTS.put("uefa.europa", new String[]{"TNT Sports 2", "TNT Sports 3"});
        RIGHTS.put("uefa.europa.conf", new String[]{"TNT Sports 3", "TNT Sports 4"});
        RIGHTS.put("esp.1", new String[]{"Premier Sports 1", "LaLiga TV"});
        RIGHTS.put("ita.1", new String[]{"TNT Sports 1"});
        RIGHTS.put("ger.1", new String[]{"Sky Sports Football", "Sky Sports Mix"});
        RIGHTS.put("sco.1", new String[]{"Sky Sports Main Event", "Sky Sports Football", "Premier Sports 1"});
    }

    private static final Map<String, List<Object[]>> DAYS = new HashMap<>();
    private static final Map<String, Long> READ_AT = new HashMap<>();
    private static final Map<String, List<String>> FOUND = new HashMap<>();

    /** The British channel showing g live, or null (from Sky's guide). */
    public static String uk(Game g) {
        List<String> all = ukAll(g);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * Every British football channel Sky's guide lists g live on, best first (a game Sky Sports shows on Main Event and
     * Football at once is on both); empty for none, or when the guide could not be read.
     */
    public static synchronized List<String> ukAll(Game g) {
        List<String> hit = new ArrayList<>();
        if (g == null || g.kickoff == 0 || g.homeName == null || g.awayName == null) return hit;
        List<String> known = FOUND.get(g.id);
        if (known != null) return new ArrayList<>(known);
        String date = Instant.ofEpochMilli(g.kickoff).atZone(ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE);
        List<Object[]> events = schedule(date);
        for (String[] ch : FOOTBALL) {
            for (Object[] e : events) {
                if (!ch[0].equals(e[0])) continue;
                long st = (Long) e[2], en = (Long) e[3];
                if (g.kickoff < st || g.kickoff > en) continue;
                if (listing((String) e[1], g)) {
                    hit.add(ch[1]);
                    break;
                }
            }
        }
        if (!events.isEmpty()) FOUND.put(g.id, new ArrayList<>(hit));
        return hit;
    }

    /**
     * Pure: whether a "Live" listing in Sky's guide ("Live UCL: Man United v RB Leipzig") is this game, each side by
     * ESPN's short name or its full one. ESPN's short names are its own abbreviations ("Man Utd", "PSG", "Boro"), not
     * Sky's ("Man United", "PSG", "Middlesbrough"): Sky's names, its usual short forms made whole (ALIASES), are matched
     * to the full name too.
     */
    static boolean listing(String title, Game g) {
        if (title == null || g == null || !title.toLowerCase(Locale.ROOT).startsWith("live")) return false;
        int v = title.indexOf(" v ");
        if (v < 0) return false;
        int colon = title.lastIndexOf(':', v);
        String t1 = norm(title.substring(colon >= 0 ? colon + 1 : 4, v)), t2 = norm(title.substring(v + 3));
        return side(t1, g.homeName, g.homeFull) && side(t2, g.awayName, g.awayFull)
                || side(t1, g.awayName, g.awayFull) && side(t2, g.homeName, g.homeFull);
    }

    /** Pure: whether Sky's name for a side is the club: by ESPN's short name as before, else by its full name. */
    static boolean side(String sky, String shortName, String full) {
        if (shortName != null && !shortName.isEmpty() && same(sky, norm(shortName))) return true;
        if (full == null || full.isEmpty()) return false;
        String f = norm(full), s = whole(sky);
        // The whole name, or its start ("Tottenham" for "Tottenham Hotspur"): never a word two clubs share alone.
        return s.length() >= 3 && (f.equals(s) || f.startsWith(s + " ") && !SHARED_START.contains(s));
    }

    /** First words of more than one club's full name ("Manchester City", "Manchester United"): never a club alone. */
    private static final java.util.Set<String> SHARED_START = new java.util.HashSet<>(java.util.Arrays.asList(
            "manchester", "sheffield", "bristol", "nottingham", "birmingham", "borussia", "sporting", "real", "athletic",
            "atletico", "inter", "racing", "deportivo", "olympique", "queens", "west", "aston", "paris", "club"));

    /** Pure: Sky's name with its usual short form made whole ("man united" as "manchester united"), as same() reads it. */
    static String whole(String sky) {
        for (String[] alias : ALIASES) if (sky.equals(alias[0]) || sky.startsWith(alias[0] + " ")) return alias[1] + sky.substring(alias[0].length());
        return sky;
    }

    /**
     * Pure: the usual short forms of a club's name that a channel's or a guide's words may use instead ("Man United",
     * "Man Utd" for Manchester United; "PSG" for Paris Saint-Germain), from ALIASES, as lower-case words; none of
     * one letter or two.
     */
    public static List<String> shortForms(String name) {
        List<String> out = new ArrayList<>();
        if (name == null) return out;
        String n = norm(name);
        for (String[] alias : ALIASES) {
            String to = norm(alias[1]);
            if (alias[0].length() >= 3 && (n.equals(to) || n.startsWith(to + " ")) && !out.contains(alias[0])) out.add(alias[0]);
        }
        return out;
    }

    /** Every name to look for in the playlist, best first: the British channel, ESPN's, the competition's. */
    public static List<String> names(Game g) {
        List<String> out = own(g);
        for (String n : rights(g)) if (!out.contains(n)) out.add(n);
        return out;
    }

    /** The competition's main British broadcasters, by name (none for a competition not listed). */
    public static List<String> rights(Game g) {
        List<String> out = new ArrayList<>();
        String[] r = g == null || g.slug == null ? null : RIGHTS.get(g.slug);
        if (r != null) java.util.Collections.addAll(out, r);
        return out;
    }

    /** Whether Sky's guide was read for g's day (ukAll() then says, for sure, the British channels it is on, if any). */
    public static synchronized boolean ukKnown(Game g) {
        return g != null && FOUND.containsKey(g.id);
    }

    /** Pure: whether a channel's name ("UK: Sports One HD") is one of names ("Sports One"), as ChannelLogos keys them. */
    public static boolean among(String name, List<String> names) {
        String k = ChannelLogos.key(name);
        if (k.isEmpty() || names == null) return false;
        for (String n : names) if (k.equals(ChannelLogos.key(n))) return true;
        return false;
    }

    /**
     * Pure: whether a broadcaster's name is a British channel: one of the football channels Sky's guide covers, or a
     * competition's British broadcaster (a playlist's "UK: ... HD" read as the name without its tag and quality).
     */
    public static boolean british(String name) {
        String k = ChannelLogos.key(name);
        if (k.isEmpty()) return false;
        for (String[] ch : FOOTBALL) if (k.equals(ChannelLogos.key(ch[1]))) return true;
        for (String[] r : RIGHTS.values()) for (String n : r) if (k.equals(ChannelLogos.key(n))) return true;
        return false;
    }

    /** The game's own channels: the British one Sky's guide shows it on, then ESPN's for it. Off the main thread. */
    public static List<String> own(Game g) {
        List<String> out = new ArrayList<>();
        // Every channel Sky's guide has it live on (Main Event and Football at once), the best first.
        out.addAll(ukAll(g));
        for (String b : g.broadcasts) if (!out.contains(b)) out.add(b);
        return out;
    }

    /** The British football channels (Sky's, TNT's, Premier's, BBC One, ITV1, Channel 4, 5), by name. */
    public static List<String> british() {
        List<String> out = new ArrayList<>();
        for (String[] ch : FOOTBALL) out.add(ch[1]);
        return out;
    }

    /** The channel to show as "Live on …": the first the playlist has, else the British one, else ESPN's first. */
    public static String best(android.content.Context c, Game g) {
        List<String> n = names(g);
        for (String name : n) if (com.gathin.tvhomephone.live.LiveLinks.has(c, name)) return name;
        String uk = uk(g);
        if (uk != null) return uk;
        return g.broadcasts.isEmpty() ? null : g.broadcasts.get(0);
    }

    private static List<Object[]> schedule(String date) {
        Long at = READ_AT.get(date);
        if (at != null && System.currentTimeMillis() - at < FRESH_MS) return DAYS.get(date);
        // Not read a moment ago: not asked again so soon (Coming up asks for each game in turn).
        Long failed = FAILED_AT.get(date);
        if (failed != null && System.currentTimeMillis() - failed < RETRY_MS) {
            return DAYS.containsKey(date) ? DAYS.get(date) : new ArrayList<>();
        }
        List<Object[]> out = new ArrayList<>();
        StringBuilder ids = new StringBuilder();
        for (String[] ch : FOOTBALL) {
            if (ids.length() > 0) ids.append(',');
            ids.append(ch[0]);
        }
        try {
            JSONArray schedule = new JSONObject(Net.get(String.format(SCHEDULE, date, ids))).optJSONArray("schedule");
            for (int i = 0; schedule != null && i < schedule.length(); i++) {
                JSONObject s = schedule.getJSONObject(i);
                JSONArray ev = s.optJSONArray("events");
                for (int k = 0; ev != null && k < ev.length(); k++) {
                    JSONObject e = ev.getJSONObject(k);
                    long st = e.optLong("st") * 1000L;
                    out.add(new Object[]{s.optString("sid"), e.optString("t"), st, st + e.optLong("d") * 1000L});
                }
            }
            DAYS.put(date, out);
            READ_AT.put(date, System.currentTimeMillis());
            FAILED_AT.remove(date);
        } catch (Exception ignored) {
            FAILED_AT.put(date, System.currentTimeMillis());
            if (DAYS.containsKey(date)) return DAYS.get(date);
        }
        return out;
    }

    /** When a day's guide couldn't be read, so it isn't asked for again before RETRY_MS. */
    private static final Map<String, Long> FAILED_AT = new HashMap<>();
    private static final long RETRY_MS = 2 * 60_000L;

    static boolean same(String sky, String espn) {
        for (String[] alias : ALIASES) if (sky.equals(alias[0]) || sky.startsWith(alias[0] + " ")) sky = alias[1];
        if (sky.equals(espn)) return true;
        for (String w : sky.split(" ")) {
            if (w.length() < 4 || w.equals("city") || w.equals("united") || w.equals("town") || w.equals("real")) continue;
            if ((" " + espn + " ").contains(" " + w + " ")) return true;
        }
        return false;
    }

    static String norm(String s) {
        return OnAir.fold(s)
                .replace(" fc", "").replace("fc ", "").replaceAll("\\s+", " ").trim();
    }
}
