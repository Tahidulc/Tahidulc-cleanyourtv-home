package com.gathin.homefieldtv.sports;

import com.gathin.homefieldtv.engine.Playing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Today's goals and highlights for Home (HighlightsRow): the games over today in the competitions the app follows, the
 * most relevant first (a club the family starred, then a game watched today, then the competitions in Espn.LEAGUES'
 * order, the latest kick-off first), each with the clips ESPN's public summary publishes for it (its "videos": an mp4 to
 * play, a still, a headline and a length). Only ESPN's own free clips, only those it allows on a set-top box and inside
 * their dates; nothing is shown for a game with none. Read off the main thread (the quiet thread, after StartQuiet), with
 * a plain browser's user agent; the summaries kept SUMMARY_MS. The parsing and the ranking are pure, for the tests.
 */
public final class Highlights {
    private Highlights() {}

    private static final String SITE = "https://site.api.espn.com/apis/site/v2/sports/soccer/";
    /** A plain browser's user agent: nothing of the app or the TV in it. */
    static final String AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    /** The games read for clips at most, and how long a game's summary is kept. */
    public static final int MAX_GAMES = 8;
    /** Summaries read at most in one go while a picture plays. */
    static final int PLAYING_READS = 2;
    static final long SUMMARY_MS = 15 * 60_000L;
    /** Over this recently (its kick-off plus about two hours): NEW on its card, else FT. */
    public static final long NEW_MS = 3 * 3600_000L, GAME_MS = 2 * 3600_000L;

    /** One clip: ESPN's id, its headline and words, the mp4 to play, its still and its length in seconds. */
    public static final class Clip {
        public final String id, headline, description, url, still;
        public final int seconds;

        public Clip(String id, String headline, String description, String url, String still, int seconds) {
            this.id = id == null ? "" : id;
            this.headline = headline == null ? "" : headline;
            this.description = description == null ? "" : description;
            this.url = url == null ? "" : url;
            this.still = still == null ? "" : still;
            this.seconds = Math.max(0, seconds);
        }
    }

    /** A game over and its clips, the one to play first at the front. */
    public static final class Match {
        public final Game game;
        public final List<Clip> clips;

        public Match(Game game, List<Clip> clips) {
            this.game = game;
            this.clips = clips == null ? Collections.emptyList() : clips;
        }

        public Clip first() {
            return clips.isEmpty() ? null : clips.get(0);
        }

        /** "Harbourside 2–1 Millbrook". */
        public String line() {
            return name(game, true) + " " + game.score() + " " + name(game, false);
        }
    }

    // ---- pure ---------------------------------------------------------------------------------------------------

    /**
     * Pure: a summary's clips that can be played here: an https mp4, allowed on a set-top box (where the summary names
     * the devices), inside its dates (now), its still and headline; highlights and goals before talk and reaction.
     */
    public static List<Clip> parse(JSONObject summary, long now) {
        List<Clip> out = new ArrayList<>();
        JSONArray vs = summary == null ? null : summary.optJSONArray("videos");
        for (int i = 0; vs != null && i < vs.length(); i++) {
            JSONObject v = vs.optJSONObject(i);
            if (v == null || !allowed(v, now)) continue;
            String url = mp4(v.optJSONObject("links"));
            if (url.isEmpty()) continue;
            out.add(new Clip(v.optString("id"), v.optString("headline"), v.optString("description"), url,
                    v.optString("thumbnail"), v.optInt("duration")));
        }
        // Stable: the summary's own order among the same kind.
        List<Clip> sorted = new ArrayList<>(out);
        sorted.sort((a, b) -> Integer.compare(kind(a), kind(b)));
        return sorted;
    }

    /** Pure: 0 for a game's highlights, 1 for its goals, 2 for anything else (talk, reaction). */
    static int kind(Clip c) {
        String h = (c.headline + " " + c.description).toLowerCase(Locale.ROOT);
        if (h.contains("highlight")) return 0;
        if (h.contains("goal")) return 1;
        return 2;
    }

    /** Pure: whether a video may play on this TV now: a set-top box among the devices allowed, and inside its dates. */
    static boolean allowed(JSONObject v, long now) {
        JSONObject d = v.optJSONObject("deviceRestrictions");
        JSONArray devices = d == null ? null : d.optJSONArray("devices");
        if (devices != null) {
            boolean listed = false;
            for (int i = 0; i < devices.length(); i++) listed |= "settop".equalsIgnoreCase(devices.optString(i));
            boolean white = !"blacklist".equalsIgnoreCase(d.optString("type", "whitelist"));
            if (white != listed) return false;
        }
        JSONObject t = v.optJSONObject("timeRestrictions");
        if (t != null) {
            long from = time(t.optString("embargoDate")), until = time(t.optString("expirationDate"));
            if (from > 0 && now < from) return false;
            if (until > 0 && now > until) return false;
        }
        return true;
    }

    private static long time(String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Pure: the mp4 to play from a video's links (its HD, then its other sources), "" for none. */
    static String mp4(JSONObject links) {
        JSONObject source = links == null ? null : links.optJSONObject("source");
        if (source == null) return "";
        for (String k : new String[]{"HD", "full", "mezzanine", "href"}) {
            Object o = source.opt(k);
            String url = o instanceof JSONObject ? ((JSONObject) o).optString("href", "") : o instanceof String ? (String) o : "";
            if (url.startsWith("https://") && url.toLowerCase(Locale.ROOT).contains(".mp4")) return url;
        }
        return "";
    }

    /** Pure: a clip's length as its card shows it: "0:44", "9:12", "1:02:05"; "" when not known. */
    public static String length(int seconds) {
        if (seconds <= 0) return "";
        int h = seconds / 3600, m = seconds / 60 % 60, s = seconds % 60;
        return h > 0 ? String.format(Locale.UK, "%d:%02d:%02d", h, m, s) : String.format(Locale.UK, "%d:%02d", m, s);
    }

    /** Pure: minutes for a button ("9 min"), rounded up; "" when not known. */
    public static String minutes(int seconds) {
        return seconds <= 0 ? "" : (seconds + 59) / 60 + " min";
    }

    /** Pure: the games over, the most relevant first (relevance), at most max. */
    public static List<Game> rank(Collection<Game> games, Collection<String> starred, Collection<String> watched, int max) {
        List<Game> over = new ArrayList<>();
        for (Game g : games) if (g != null && g.state == Game.POST && g.id != null && !g.id.isEmpty()) over.add(g);
        Map<Game, Integer> score = new HashMap<>();
        for (Game g : over) score.put(g, relevance(g, starred, watched));
        over.sort((a, b) -> {
            int c = Integer.compare(score.get(b), score.get(a));
            if (c != 0) return c;
            c = Integer.compare(league(a.slug), league(b.slug));
            if (c != 0) return c;
            return Long.compare(b.kickoff, a.kickoff);
        });
        // One card a game (the same game in two competitions' lists).
        Map<String, Game> once = new LinkedHashMap<>();
        for (Game g : over) once.putIfAbsent(g.id, g);
        List<Game> out = new ArrayList<>(once.values());
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** Pure: 2 for a starred club's game, 1 for a game watched today (a programme's title names both clubs), else 0. */
    static int relevance(Game g, Collection<String> starred, Collection<String> watched) {
        if (starred != null && !starred.isEmpty() && g.involves(starred)) return 2;
        if (watched != null) {
            for (String w : watched) if (names(w, g)) return 1;
        }
        return 0;
    }

    /** Pure: whether a programme's title names both of a game's clubs (by any of their names). */
    static boolean names(String title, Game g) {
        if (title == null || title.isEmpty()) return false;
        String t = plain(title);
        return either(t, g.home, g.homeName, g.homeFull) && either(t, g.away, g.awayName, g.awayFull);
    }

    private static boolean either(String title, String... names) {
        for (String n : names) {
            String p = plain(n);
            if (p.length() >= 3 && title.contains(p)) return true;
        }
        return false;
    }

    private static String plain(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** A competition's place in Espn.LEAGUES (the TV's order), past the end when not there. */
    static int league(String slug) {
        for (int i = 0; i < Espn.LEAGUES.length; i++) if (Espn.LEAGUES[i][0].equals(slug)) return i;
        return Espn.LEAGUES.length;
    }

    /** Pure: a club's name on a card: ESPN's short one, else its own. */
    static String name(Game g, boolean home) {
        String n = home ? g.homeName : g.awayName;
        if (n == null || n.isEmpty()) n = home ? g.home : g.away;
        return n == null ? "" : n;
    }

    /** Pure: the games (in their order) that have clips, each with them; none when no game has any. */
    public static List<Match> matches(List<Game> ranked, Map<String, List<Clip>> clips) {
        List<Match> out = new ArrayList<>();
        for (Game g : ranked) {
            List<Clip> cs = clips.get(g.id);
            if (cs != null && !cs.isEmpty()) out.add(new Match(g, cs));
        }
        return out;
    }

    /** Pure: whether a game over is still NEW (it ended within NEW_MS of now). */
    public static boolean fresh(Game g, long now) {
        return g.kickoff > 0 && now - (g.kickoff + GAME_MS) < NEW_MS;
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    /** Each game's summary's clips as read, {when, clips}, by its id. */
    private static final Map<String, Object[]> KEPT = new HashMap<>();

    /**
     * Today's games over with their clips, the most relevant first (none: nothing to show). Off the main thread: ESPN's
     * scoreboards (as the rest of the app reads them), then a summary a game, the first MAX_GAMES over.
     */
    public static List<Match> read(Collection<String> starred, Collection<String> watched) {
        long now = System.currentTimeMillis();
        List<Game> ranked;
        try {
            ranked = rank(SportsData.football(10 * 60_000L), starred, watched, MAX_GAMES);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
        Map<String, List<Clip>> clips = new HashMap<>();
        // While a picture plays (Playing), at most PLAYING_READS summaries a time, the most relevant first: the line is
        // the picture's. One at a time, on the caller's (quiet) thread.
        int[] reads = {Playing.busy() ? PLAYING_READS : MAX_GAMES};
        for (Game g : ranked) {
            List<Clip> got = clips(g, now, reads);
            if (got != null) clips.put(g.id, got);
        }
        return matches(ranked, clips);
    }

    /**
     * One game's clips, kept SUMMARY_MS while the game is NEW (clips still come in), four times that after; none when
     * ESPN doesn't answer; null when it is not kept and may not be read now (reads used up).
     */
    @SuppressWarnings("unchecked")
    private static List<Clip> clips(Game g, long now, int[] reads) {
        synchronized (KEPT) {
            Object[] had = KEPT.get(g.id);
            long keep = fresh(g, now) ? SUMMARY_MS : 4 * SUMMARY_MS;
            if (had != null && (now - (Long) had[0] < keep || reads[0] <= 0)) return (List<Clip>) had[1];
        }
        if (reads[0] <= 0) return null;
        reads[0]--;
        List<Clip> got;
        try {
            Map<String, String> h = new HashMap<>();
            h.put("User-Agent", AGENT);
            String slug = g.slug == null || g.slug.isEmpty() ? "eng.1" : g.slug;
            if (!g.id.matches("[0-9]{1,12}") || !slug.matches("[a-z0-9._]{1,40}")) return new ArrayList<>();
            got = parse(new JSONObject(Net.get(SITE + slug + "/summary?event=" + g.id, h, 10_000)), now);
        } catch (Exception e) {
            got = new ArrayList<>();
        }
        synchronized (KEPT) {
            if (KEPT.size() > 40) KEPT.clear();
            KEPT.put(g.id, new Object[]{now, got});
        }
        return got;
    }
}
