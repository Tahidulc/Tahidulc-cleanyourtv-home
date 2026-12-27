package com.gathin.tvhome;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What Home's heading says of a game in Versa TV's row: the competition, both teams' logos, the score, when it is on.
 * The game comes from Versa TV's own list for launchers (content://com.homefield.app.games/games: its key, competition,
 * start), the logos and the score from ESPN's scoreboard of that day, by the game's id. Without either the heading is
 * the plain one, the title alone.
 */
final class VersaGame {
    String key = "", title = "", comp = "", line = "";
    long start;
    boolean live;
    /** The game's picture without words, large, when Versa TV gives one ("art"); "" from one that does not yet. */
    String art = "";
    /** ESPN's: null until read. */
    String homeLogo, awayLogo, compLogo, homeScore, awayScore, state, detail;

    static final Uri GAMES = Uri.parse("content://com.homefield.app.games/games");
    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/";
    /** Versa TV's names for football's competitions, and ESPN's. */
    private static final String[][] FOOTBALL = {
            {"Premier League", "eng.1"}, {"Champions League", "uefa.champions"}, {"FA Cup", "eng.fa"}, {"EFL Cup", "eng.league_cup"},
            {"Championship", "eng.2"}, {"Europa League", "uefa.europa"}, {"Conference League", "uefa.europa.conf"}, {"LaLiga", "esp.1"},
            {"Serie A", "ita.1"}, {"Bundesliga", "ger.1"}, {"Ligue 1", "fra.1"}, {"Scottish Premiership", "sco.1"},
            {"Copa del Rey", "esp.copa_del_rey"}, {"Supercopa", "esp.super_cup"}, {"Nations League", "uefa.nations"},
            {"World Cup qualifying", "fifa.worldq.uefa"}, {"Euro qualifying", "uefa.euroq"}, {"Friendlies", "fifa.friendly"},
            {"World Cup", "fifa.world"}, {"Euro", "uefa.euro"}};

    /** The games by title. Off the main thread; empty when Versa TV has no such list. */
    static Map<String, VersaGame> read(ContentResolver cr) {
        Map<String, VersaGame> out = new HashMap<>();
        try (Cursor c = cr.query(GAMES, null, null, null, null)) {
            while (c != null && c.moveToNext()) {
                VersaGame g = new VersaGame();
                g.key = str(c, "key");
                g.title = str(c, "title");
                g.comp = str(c, "competition");
                g.line = str(c, "subtitle");
                g.art = str(c, "art");
                int s = c.getColumnIndex("start"), l = c.getColumnIndex("live");
                g.start = s < 0 ? 0 : c.getLong(s);
                g.live = l >= 0 && c.getInt(l) == 1;
                out.put(g.title, g);
            }
        } catch (RuntimeException ignored) {
            // an older Versa TV, or none
        }
        return out;
    }

    private static String str(Cursor c, String column) {
        int i = c.getColumnIndex(column);
        String v = i < 0 || c.isNull(i) ? null : c.getString(i);
        return v == null ? "" : v;
    }

    /** Pure: ESPN's name for the game's competition ("basketball/nba", "soccer/eng.1"); null when not one of these. */
    static String league(String key, String comp) {
        String kind = key.contains(":") ? key.substring(0, key.indexOf(':')).toLowerCase(Locale.ROOT) : "";
        switch (kind) {
            case "nba": return "basketball/nba";
            case "nfl": return "football/nfl";
            case "nhl": return "hockey/nhl";
            case "mlb": return "baseball/mlb";
            default:
        }
        for (String[] l : FOOTBALL) if (l[0].equalsIgnoreCase(comp)) return "soccer/" + l[1];
        return null;
    }

    /** Pure: the day ESPN files a game under: New York's. */
    static String day(long start) {
        return DateTimeFormatter.ofPattern("yyyyMMdd").format(Instant.ofEpochMilli(start).atZone(ZoneId.of("America/New_York")));
    }

    private static final Map<String, Object[]> BOARDS = new HashMap<>();

    /** The logos and the score filled in. Off the main thread. True when the game was found. */
    boolean fill(long now) {
        String league = league(key, comp);
        if (league == null || start <= 0) return false;
        String url = SITE + league + "/scoreboard?dates=" + day(start);
        long fresh = now >= start ? 40_000L : 10 * 60_000L;
        String body;
        synchronized (BOARDS) {
            Object[] had = BOARDS.get(url);
            body = had != null && now - (Long) had[0] < fresh ? (String) had[1] : null;
        }
        try {
            if (body == null) {
                body = HomeV2.get(url);
                synchronized (BOARDS) {
                    if (BOARDS.size() > 5) BOARDS.clear();
                    BOARDS.put(url, new Object[]{now, body});
                }
            }
            return parse(body);
        } catch (Exception e) {
            return false;
        }
    }

    /** The game's own part of a scoreboard, by its id. */
    boolean parse(String body) throws org.json.JSONException {
        String id = key.substring(key.indexOf(':') + 1);
        JSONObject root = new JSONObject(body);
        JSONArray events = root.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject e = events.getJSONObject(i);
            if (!id.equals(e.optString("id"))) continue;
            JSONObject c = e.getJSONArray("competitions").getJSONObject(0);
            JSONArray sides = c.getJSONArray("competitors");
            for (int k = 0; k < sides.length(); k++) {
                JSONObject t = sides.getJSONObject(k), team = t.getJSONObject("team");
                String logo = dark(team.optString("logo", null)), score = t.optString("score", "");
                if ("home".equals(t.optString("homeAway"))) { homeLogo = logo; homeScore = score; } else { awayLogo = logo; awayScore = score; }
            }
            JSONObject type = e.getJSONObject("status").getJSONObject("type");
            state = type.optString("state");
            detail = type.optString("shortDetail");
            JSONArray leagues = root.optJSONArray("leagues");
            JSONArray logos = leagues == null || leagues.length() == 0 ? null : leagues.getJSONObject(0).optJSONArray("logos");
            // Football's competitions have a version for dark backgrounds; the American leagues' one is for both.
            for (int k = 0; logos != null && k < logos.length(); k++) {
                String href = logos.getJSONObject(k).optString("href");
                if (compLogo == null || href.contains("/500-dark/")) compLogo = href;
                if (href.contains("/500-dark/") || href.contains("/leagues/500/")) break;
            }
            return homeLogo != null && awayLogo != null;
        }
        return false;
    }

    /** Pure: an American team's logo as drawn for a dark background (the Nets' is black on the usual one). */
    static String dark(String logo) {
        if (logo == null || logo.isEmpty()) return null;
        return logo.replaceFirst("/teamlogos/(nba|nfl|nhl|mlb)/500/(scoreboard/)?", "/teamlogos/$1/500-dark/");
    }

    boolean on() {
        return "in".equals(state) || state == null && live;
    }

    /** Pure: what stands between the logos: the score once it has started, a V before. */
    String middle() {
        return ("in".equals(state) || "post".equals(state)) && homeScore != null && !homeScore.isEmpty() ? homeScore + " \u2013 " + awayScore : "V";
    }

    /** Pure: the line under the title: "LIVE · 5:30 - 4th", "Full time", "Today 22:00". */
    String when() {
        if (on()) return detail == null || detail.isEmpty() || state == null ? "LIVE" : "LIVE \u00b7 " + ("HT".equals(detail) ? "Half time" : detail);
        if ("post".equals(state)) return "Full time";
        int dot = line.indexOf(" \u00b7 ");
        return dot > 0 ? line.substring(0, dot) : line;
    }
}
