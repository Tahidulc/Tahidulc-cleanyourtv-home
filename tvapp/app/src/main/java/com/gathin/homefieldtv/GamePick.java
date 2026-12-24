package com.gathin.homefieldtv;

import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.OnAir;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Choose a game (GamePickerScreen): every game today from the scores the board reads (SportsData.football), whatever
 * the channel is showing, so the family can put a scoreboard up over any channel ("just find a way to put the games
 * scoreboards option for games on no matter what channel I'm watching"). The game the channel was found to show comes
 * first, "On this channel", when there is one; then each competition with its games, live first, then by kick-off, the
 * finished last; a team's name typed in narrows it. A game picked is pinned (BoardPrefs.setHand): the board shows it on
 * every channel, through the guide's changes and the matcher's looks, until another is picked, the board is switched
 * off, or the game has been over KEEP_MS (Over). Pure but for nothing: the rows are worked out here, drawn there.
 */
final class GamePick {
    private GamePick() {}

    /** A game picked stays this long after full time (its full-time board, the scores read again), then it goes. */
    static final long KEEP_MS = 5 * 60_000L;

    static final int CHANNEL = 0, HEADER = 1, GAME = 2, AUTO = 3, SEARCH = 4, NONE = 5;

    /** One row of the list: a header (a competition, or "On this channel"), a game, or the list's own rows. */
    static final class Row {
        final int kind;
        final String title;
        final String slug;
        final Game game;

        Row(int kind, String title, String slug, Game game) {
            this.kind = kind;
            this.title = title;
            this.slug = slug;
            this.game = game;
        }

        boolean pickable() {
            return kind == GAME || kind == AUTO || kind == SEARCH;
        }
    }

    /** Pure: live first, then still to come by kick-off, the finished last (the latest first). */
    static int order(Game a, Game b) {
        int ra = rank(a), rb = rank(b);
        if (ra != rb) return Integer.compare(ra, rb);
        return ra == 2 ? Long.compare(b.kickoff, a.kickoff) : Long.compare(a.kickoff, b.kickoff);
    }

    private static int rank(Game g) {
        return g.state == Game.LIVE ? 0 : g.state == Game.PRE ? 1 : 2;
    }

    /**
     * Pure: the picker's rows: the search row; the channel's own game (Automatic, the pin let go); "On this channel" and
     * its game when the matcher found one; then each competition (in the order of its first game) with its games. A
     * query keeps only the games it names (a team, short or full, or the competition); "No games" when nothing is left.
     */
    static List<Row> rows(List<Game> all, Game onChannel, String query) {
        List<Row> out = new ArrayList<>();
        out.add(new Row(SEARCH, query == null ? "" : query, null, null));
        out.add(new Row(AUTO, "The channel's own game", null, null));
        List<Game> games = new ArrayList<>();
        Map<String, Boolean> seen = new HashMap<>();
        if (all != null) {
            for (Game g : all) {
                if (g == null || g.id == null || seen.containsKey(g.id)) continue;
                seen.put(g.id, true);
                if (matches(g, query)) games.add(g);
            }
        }
        if (onChannel != null && onChannel.id != null && matches(onChannel, query)) {
            out.add(new Row(CHANNEL, "On this channel", onChannel.slug, null));
            Game same = onChannel;
            for (Game g : games) if (onChannel.id.equals(g.id)) same = g;
            out.add(new Row(GAME, null, same.slug, same));
        }
        games.sort(GamePick::order);
        Map<String, List<Game>> by = new LinkedHashMap<>();
        Map<String, String> names = new HashMap<>();
        for (Game g : games) {
            String k = g.slug == null ? "" : g.slug;
            List<Game> l = by.get(k);
            if (l == null) by.put(k, l = new ArrayList<>());
            l.add(g);
            if (!names.containsKey(k)) names.put(k, g.leagueName == null || g.leagueName.isEmpty() ? k : g.leagueName);
        }
        // The competitions read all day first, as they came; then every other competition of the day, by its name.
        List<String> order = new ArrayList<>(), rest = new ArrayList<>();
        for (String k : by.keySet()) (com.gathin.homefieldtv.sports.Espn.listed(k) ? order : rest).add(k);
        rest.sort((a, b) -> names.get(a).compareToIgnoreCase(names.get(b)));
        order.addAll(rest);
        for (String k : order) {
            out.add(new Row(HEADER, names.get(k), k, null));
            for (Game g : by.get(k)) out.add(new Row(GAME, null, g.slug, g));
        }
        if (games.isEmpty()) out.add(new Row(NONE, query == null || query.trim().isEmpty()
                ? "No games today" : "No game today with \"" + query.trim() + "\"", null, null));
        return out;
    }

    /** Pure: whether a game is one the words typed name (any word of a team's names, or the competition's); "" all. */
    static boolean matches(Game g, String query) {
        if (query == null || query.trim().isEmpty()) return true;
        String hay = " " + words(g.homeName) + " " + words(g.homeFull) + " " + words(g.home) + " " + words(g.awayName) + " "
                + words(g.awayFull) + " " + words(g.away) + " " + words(g.leagueName) + " ";
        for (String w : words(query).split(" ")) {
            if (w.isEmpty()) continue;
            if (!hay.contains(" " + w)) return false;
        }
        return true;
    }

    private static String words(String s) {
        return OnAir.fold(s).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Pure: the score or the time, as the row shows it: "1 - 0", or "20:00" in the TV's own time. */
    static String middle(Game g, ZoneId zone) {
        if (g.state == Game.PRE) {
            if (g.kickoff <= 0) return "v";
            return Instant.ofEpochMilli(g.kickoff).atZone(zone).toLocalTime().toString();
        }
        return g.homeScore + " - " + g.awayScore;
    }

    /** Pure: the minute, half time, full time or the day's word, as the row's right side says it. */
    static String status(Game g) {
        if (g.state == Game.LIVE) {
            if (g.halftime) return "HT";
            String d = g.detail == null ? "" : g.detail.trim();
            return d.isEmpty() ? "LIVE" : d;
        }
        if (g.state == Game.POST) return g.detail == null || g.detail.trim().isEmpty() ? "FT" : g.detail.trim();
        return "Today";
    }

    /** Pure: the label kept with the pin, as the menu says it. */
    static String label(Game g) {
        return g.homeName + " v " + g.awayName;
    }

    /**
     * When the game pinned has been over long enough to let go: its first reading at full time is noted, KEEP_MS on it
     * goes. One for the board (main thread or the board's reading thread, one at a time).
     */
    static final class Over {
        private String id;
        private long since = -1;

        /** Whether the pin on id goes now, given its latest reading (null: not read this time, nothing known). */
        synchronized boolean letGo(String pinned, Game latest, long now) {
            if (pinned == null || !pinned.equals(id)) {
                id = pinned;
                since = -1;
            }
            if (latest == null || !pinned.equals(latest.id)) return false;
            if (latest.state != Game.POST) {
                since = -1;
                return false;
            }
            if (since < 0) since = now;
            return now - since >= KEEP_MS;
        }
    }

    /**
     * Pure: the board's game with one pinned: the pinned game as today's games have it (whatever the channel: the matcher
     * is not asked), until it has been over KEEP_MS; then unpinned runs and the channel's own (matched) is the board's.
     * Null while the pinned game is not among today's (the board keeps what it has).
     */
    static Game choose(String pinned, List<Game> all, java.util.function.Supplier<Game> matched, Over over, long now,
                       Runnable unpinned) {
        Game g = null;
        if (all != null && pinned != null) for (Game x : all) if (x != null && pinned.equals(x.id)) g = x;
        if (!over.letGo(pinned, g, now)) return g;
        unpinned.run();
        return matched.get();
    }

    /** The board's: the pin's full time watched (BoardLayer.find). */
    static final Over OVER = new Over();
}
