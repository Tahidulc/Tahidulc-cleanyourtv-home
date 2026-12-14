package com.gathin.broadcast;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Family predictions, the same on Homefield TV and the phone: before kick-off each of the TV's profiles picks a score for a
 * game (one pick a profile a game, changed as often as wanted until the real kick-off, then locked); at full time on the
 * picture the TV writes the result as the board showed it, and every pick scores 3 for the exact score, 1 for the right
 * result, else nothing. The points add up over a season (from 1 August). Pure, for the tests: each app keeps the items in
 * its own sync store and they travel with the family's other synced things (SYNC.md, type "predict"), never anywhere else.
 *
 * <p>Items: a pick is key {@code p:<game id>|<profile tag>} (the tag as the TVs' profiles have it, "" for a TV's own),
 * data {g, who, name, h, a, at (when picked), ko (the kick-off), home, away}; a result is key {@code r:<game id>}, data {g,
 * h, a, ko, home, away, src: "tv"}. Last writer wins per key as for every item, with two rules on top (accept): a pick
 * made at or after its kick-off is never taken in, and a result comes only from a TV, a TV keeping the one it wrote itself.
 */
public final class FamilyPicks {
    private FamilyPicks() {}

    /** The sync items' type. */
    public static final String TYPE = "predict";
    /** The shared setting (SYNC.md) and its key in each app's scoreboard preferences: on unless switched off. */
    public static final String SYNC = "board.predict", KEY = "predict";
    /** A result's source: only a TV writes one. */
    public static final String TV = "tv";
    /** Points: the exact score, the right result. */
    public static final int EXACT = 3, RESULT = 1;
    /** The highest score a stepper goes to. */
    public static final int MAX_GOALS = 15;
    /** How long the full-time card stays up. */
    public static final long CARD_MS = 15_000L;
    /** The avatars' colours, by name (the same person the same colour on every device). */
    public static final int[] COLOURS = {0xFF3B82F6, 0xFF10B981, 0xFFEC4899, 0xFFF59E0B, 0xFF8B5CF6, 0xFF14B8A6, 0xFFEF4444};

    // ---- keys and items ---------------------------------------------------------------------------------------------

    public static String pickKey(String gameId, String tag) {
        return "p:" + gameId + "|" + (tag == null ? "" : tag);
    }

    public static String resultKey(String gameId) {
        return "r:" + gameId;
    }

    public static boolean isPick(String key) {
        return key != null && key.startsWith("p:") && key.indexOf('|') > 2;
    }

    public static boolean isResult(String key) {
        return key != null && key.startsWith("r:") && key.length() > 2;
    }

    /** A pick's data. */
    public static JSONObject pick(String gameId, String tag, String name, int h, int a, long at, long ko, String home, String away) {
        JSONObject d = new JSONObject();
        try {
            d.put("g", gameId).put("who", tag == null ? "" : tag).put("name", name == null ? "" : name).put("h", clamp(h)).put("a", clamp(a))
                    .put("at", at).put("ko", ko).put("home", home == null ? "" : home).put("away", away == null ? "" : away);
        } catch (JSONException ignored) {
            // plain values
        }
        return d;
    }

    /** A result's data (a TV's, as the board showed full time). */
    public static JSONObject result(String gameId, int h, int a, long ko, String home, String away) {
        JSONObject d = new JSONObject();
        try {
            d.put("g", gameId).put("h", Math.max(0, h)).put("a", Math.max(0, a)).put("ko", ko).put("home", home == null ? "" : home)
                    .put("away", away == null ? "" : away).put("src", TV);
        } catch (JSONException ignored) {
            // plain values
        }
        return d;
    }

    static int clamp(int n) {
        return Math.max(0, Math.min(MAX_GOALS, n));
    }

    /** Whether a pick may still be made or changed: before the real kick-off (ko known). */
    public static boolean open(long ko, long now) {
        return ko > 0 && now < ko;
    }

    /**
     * Whether an item that came from another device may be taken in (before last writer wins is asked): a pick only when it
     * was made before its kick-off (a removal always); a result only from a TV, and on a TV (tv) never over the one this TV
     * wrote itself (me, its device name) as it showed full time. Any other kind of item: yes.
     */
    public static boolean accept(JSONObject in, JSONObject had, boolean tv, String me) {
        if (in == null || !TYPE.equals(in.optString("type"))) return true;
        String key = in.optString("key");
        boolean deleted = in.optBoolean("deleted");
        JSONObject d = in.optJSONObject("data");
        if (isPick(key)) {
            if (deleted) return true;
            if (d == null) return false;
            long at = d.optLong("at"), ko = d.optLong("ko");
            int h = d.optInt("h", -1), a = d.optInt("a", -1);
            return at > 0 && ko > 0 && at < ko && h >= 0 && a >= 0 && h <= MAX_GOALS && a <= MAX_GOALS;
        }
        if (isResult(key)) {
            if (deleted || d == null || !TV.equals(d.optString("src"))) return false;
            return !(tv && had != null && !had.optBoolean("deleted") && me != null && me.equals(had.optString("from")));
        }
        return false;
    }

    // ---- points -----------------------------------------------------------------------------------------------------

    /** 3 for the exact score, 1 for the right result (home win, draw, away win), else 0. */
    public static int points(int ph, int pa, int h, int a) {
        if (ph == h && pa == a) return EXACT;
        return Integer.signum(ph - pa) == Integer.signum(h - a) ? RESULT : 0;
    }

    /** The words for a pick's points: "exact +3", "result +1", "no points". */
    public static String pointsWords(int pts) {
        return pts == EXACT ? "exact +3" : pts == RESULT ? "result +1" : "no points";
    }

    /** "2–1". */
    public static String score(int h, int a) {
        return h + "–" + a;
    }

    /** The first of August (local midnight) that starts the season a moment is in. */
    public static long seasonStart(long t, ZoneId zone) {
        ZonedDateTime z = Instant.ofEpochMilli(t).atZone(zone);
        int year = z.getMonthValue() >= 8 ? z.getYear() : z.getYear() - 1;
        return LocalDate.of(year, 8, 1).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** "2026/27" for the season a moment is in. */
    public static String seasonName(long t, ZoneId zone) {
        int y = Instant.ofEpochMilli(seasonStart(t, zone)).atZone(zone).getYear();
        return y + "/" + String.format(Locale.ROOT, "%02d", (y + 1) % 100);
    }

    /** A pick read back. */
    public static final class Pick {
        public final String game, who, name, home, away;
        public final int h, a;
        public final long at, ko;

        Pick(JSONObject d) {
            game = d.optString("g");
            who = d.optString("who");
            name = d.optString("name");
            home = d.optString("home");
            away = d.optString("away");
            h = d.optInt("h");
            a = d.optInt("a");
            at = d.optLong("at");
            ko = d.optLong("ko");
        }
    }

    /** The picks and results among items' data (a store's live items of TYPE, by key). */
    public static final class Book {
        public final List<Pick> picks = new ArrayList<>();
        /** Each game's result {h, a}, and its kick-off. */
        public final Map<String, int[]> results = new HashMap<>();
        public final Map<String, Long> resultKo = new HashMap<>();

        public Book() {}

        /** From each live item's {key: data}. */
        public static Book of(Map<String, JSONObject> byKey) {
            Book b = new Book();
            for (Map.Entry<String, JSONObject> e : byKey.entrySet()) b.add(e.getKey(), e.getValue());
            return b;
        }

        public void add(String key, JSONObject d) {
            if (d == null) return;
            if (isPick(key) && d.has("h")) picks.add(new Pick(d));
            else if (isResult(key) && d.has("h")) {
                results.put(d.optString("g"), new int[]{d.optInt("h"), d.optInt("a")});
                resultKo.put(d.optString("g"), d.optLong("ko"));
            }
        }

        /** One game's picks, in the order they were made. */
        public List<Pick> forGame(String gameId) {
            List<Pick> out = new ArrayList<>();
            for (Pick p : picks) if (p.game.equals(gameId)) out.add(p);
            out.sort((x, y) -> Long.compare(x.at, y.at));
            return out;
        }

        /** One profile's pick for a game, or null. */
        public Pick of(String gameId, String who) {
            for (Pick p : picks) if (p.game.equals(gameId) && p.who.equals(who == null ? "" : who)) return p;
            return null;
        }

        /** Each profile's points this season (from the season start, before the next): the games with a result. */
        public Map<String, Integer> totals(long from, long to) {
            Map<String, Integer> out = new LinkedHashMap<>();
            for (Pick p : picks) {
                int[] r = results.get(p.game);
                Long ko = resultKo.get(p.game);
                long when = ko != null && ko > 0 ? ko : p.ko;
                if (r == null || when < from || when >= to) continue;
                out.merge(p.who, points(p.h, p.a, r[0], r[1]), Integer::sum);
            }
            return out;
        }

        /** The latest name each profile picked under. */
        public Map<String, String> names() {
            Map<String, String> out = new HashMap<>();
            Map<String, Long> when = new HashMap<>();
            for (Pick p : picks) {
                if (p.name.isEmpty()) continue;
                Long w = when.get(p.who);
                if (w == null || p.at > w) {
                    when.put(p.who, p.at);
                    out.put(p.who, p.name);
                }
            }
            return out;
        }
    }

    // ---- the full-time card -----------------------------------------------------------------------------------------

    /** One line of the leaderboard: who, their pick, its points this game, the season's total, starred for the game's best. */
    public static final class Row {
        public final String who, name, pick, words;
        public final int points, total, colour;
        public final boolean right;
        public boolean star;

        Row(String who, String name, String pick, int points, int total) {
            this.who = who;
            this.name = name;
            this.pick = pick;
            this.points = points;
            this.total = total;
            this.words = pointsWords(points);
            this.right = points > 0;
            this.colour = colour(name);
        }

        /** The avatar's letter. */
        public String letter() {
            return initial(name);
        }

        @Override public String toString() {
            return (star ? "*" : "") + name + " " + pick + " " + words + " " + total;
        }
    }

    /**
     * The leaderboard for a finished game (h–a as the board showed it): each pick with its points and the season's total
     * (this game in it), the best points this game first, then the season's leader; the game's best starred (none when
     * nobody scored). Empty when nobody picked.
     */
    public static List<Row> card(Book b, String gameId, int h, int a, long ko, ZoneId zone) {
        long from = seasonStart(ko, zone);
        long to = Instant.ofEpochMilli(from).atZone(zone).plusYears(1).toInstant().toEpochMilli();
        Book withThis = new Book();
        withThis.picks.addAll(b.picks);
        withThis.results.putAll(b.results);
        withThis.resultKo.putAll(b.resultKo);
        withThis.results.put(gameId, new int[]{h, a});
        withThis.resultKo.put(gameId, ko);
        Map<String, Integer> totals = withThis.totals(from, to);
        List<Row> rows = new ArrayList<>();
        int best = 0;
        for (Pick p : b.forGame(gameId)) {
            int pts = points(p.h, p.a, h, a);
            Integer t = totals.get(p.who);
            rows.add(new Row(p.who, p.name.isEmpty() ? (p.who.isEmpty() ? "Family" : p.who.substring(1)) : p.name, score(p.h, p.a), pts,
                    t == null ? 0 : t));
            best = Math.max(best, pts);
        }
        rows.sort((x, y) -> x.points != y.points ? y.points - x.points : x.total != y.total ? y.total - x.total : x.name.compareToIgnoreCase(y.name));
        for (Row r : rows) r.star = best > 0 && r.points == best;
        return rows;
    }

    /** The season's table: each profile's total, highest first ({name, total}); those who picked this season only. */
    public static List<String[]> table(Book b, long now, ZoneId zone) {
        long from = seasonStart(now, zone);
        long to = Instant.ofEpochMilli(from).atZone(zone).plusYears(1).toInstant().toEpochMilli();
        Map<String, Integer> totals = b.totals(from, to);
        Map<String, String> names = b.names();
        for (Pick p : b.picks) {
            if (p.ko >= from && p.ko < to) totals.putIfAbsent(p.who, 0);
        }
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : totals.entrySet()) {
            String n = names.get(e.getKey());
            out.add(new String[]{n != null ? n : e.getKey().isEmpty() ? "Family" : e.getKey().substring(1), String.valueOf(e.getValue()), e.getKey()});
        }
        out.sort((x, y) -> Integer.parseInt(y[1]) != Integer.parseInt(x[1]) ? Integer.parseInt(y[1]) - Integer.parseInt(x[1]) : x[0].compareToIgnoreCase(y[0]));
        return out;
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    /** The facts' line before kick-off: "3 family picks in · make yours on the phone". */
    public static String factLine(int picks) {
        if (picks <= 0) return "Family predictions open · make yours on the phone";
        return picks + (picks == 1 ? " family pick in" : " family picks in") + " · make yours on the phone";
    }

    /** "Your pick: Riverside to win 2–1", "Your pick: a 1–1 draw". */
    public static String pickWords(String home, String away, int h, int a) {
        if (h == a) return "Your pick: a " + score(h, a) + " draw";
        return "Your pick: " + (h > a ? home : away) + " to win " + score(Math.max(h, a), Math.min(h, a));
    }

    /** "in 1 h 12 min", "in 8 min", "now" until the kick-off. */
    public static String untilWords(long ko, long now) {
        long min = Math.max(0, (ko - now + 59_999L) / 60_000L);
        if (ko <= now) return "locked";
        if (min < 60) return "in " + min + " min";
        long hrs = min / 60;
        if (hrs >= 48) return "in " + (hrs / 24) + " days";
        return "in " + hrs + " h" + (min % 60 == 0 ? "" : " " + (min % 60) + " min");
    }

    /** What another profile's line says: before kick-off "hidden until kick-off" or "Not yet"; after, the pick. */
    public static String othersWords(Pick p, long ko, long now, int[] result) {
        if (p == null) return open(ko, now) ? "Not yet" : "No pick";
        if (open(ko, now)) return "hidden until kick-off";
        if (result == null) return "picked " + score(p.h, p.a);
        return "picked " + score(p.h, p.a) + " · " + pointsWords(points(p.h, p.a, result[0], result[1]));
    }

    /** A name's first letter, in capitals. */
    public static String initial(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String t = name.trim();
        return new String(Character.toChars(t.codePointAt(0))).toUpperCase(Locale.getDefault());
    }

    /** The avatar's colour for a name. */
    public static int colour(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        int h = 0;
        for (int i = 0; i < n.length(); i++) h = h * 31 + n.charAt(i);
        return COLOURS[Math.floorMod(h, COLOURS.length)];
    }

    /** The count of picks among a game's (for the facts' line). */
    public static int count(Collection<Pick> picks) {
        return picks == null ? 0 : picks.size();
    }
}
