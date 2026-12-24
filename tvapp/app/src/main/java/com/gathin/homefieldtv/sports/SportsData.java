package com.gathin.homefieldtv.sports;

import com.gathin.broadcast.SportBoard;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the sports hub lists: today's football in every competition the apps follow, then the other sports they cover
 * (the NFL, the NBA, tennis, the fight cards and F1), each as an Item with its two sides, its score or start, how far on
 * and its competition, live first, then what starts soonest, then what has finished. Each football game's states are
 * kept as they come in (InStep.Line), so a page can show the game as the channel being watched has reached it. Read off
 * the main thread; ESPN's answers kept a short while (Espn, MoreSports).
 */
public final class SportsData {
    private SportsData() {}

    public static final String FOOTBALL = "football", NFL = "nfl", NBA = "nba", TENNIS = "tennis", FIGHT = "fight", F1 = "f1";

    /** One game, match, fight or session. */
    public static final class Item {
        public String kind = FOOTBALL, key = "";
        /** A football game (ESPN's), or another sport's put into a Game's shape for the channels (Matching). */
        public Game game;
        public MoreSports.Match match;
        public SportBoard board;
        public String home = "", away = "", homeLogo = "", awayLogo = "", comp = "", compLogo = "";
        /** The score ("2–1"), "" before the start; how far on ("67'", "HT", "Q3 4:12", "Set 2", "FT"); the start's time. */
        public String score = "", status = "";
        /** A line about it where its sport has one (a cricket match's result, a rugby game's ground), else "". */
        public String note = "";
        public long start;
        public boolean live, over;
    }

    /** Every game's states as they came in, by its key: what the hub and the scoreboard show, held back to the picture. */
    private static final Map<String, InStep.Line<Game>> LINES = new HashMap<>();

    public static InStep.Line<Game> line(String key) {
        synchronized (LINES) {
            InStep.Line<Game> l = LINES.get(key);
            if (l == null) {
                l = new InStep.Line<>();
                LINES.put(key, l);
            }
            return l;
        }
    }

    /**
     * Today's football, every competition, as ESPN has it now (each game also noted on its Line); the board's, for the
     * game on the channel playing. Off the main thread.
     */
    public static List<Game> football(long freshMs) {
        List<Game> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (LocalDate day : days(now, ZoneId.systemDefault())) {
            for (String[] l : Espn.LEAGUES) {
                for (Game g : Espn.scoreboard(l[0], day, freshMs)) {
                    if (g.id != null && !ids.add(g.id)) continue;
                    out.add(g);
                    note(g, now);
                }
            }
            // The competitions followed for a game found in the day's whole list (Espn.follow): read as the rest are.
            for (String slug : Espn.followed()) {
                for (Game g : Espn.scoreboard(slug, day, freshMs)) {
                    if (g.id != null && !ids.add(g.id)) continue;
                    out.add(g);
                    note(g, now);
                }
            }
        }
        return out;
    }

    /**
     * Every football game on now or today in every competition the scores have, beyond those football() reads: the
     * day's whole list (Espn.world), without the games already in known. For the game a channel shows that no
     * competition followed has, and for Choose a game's list. About a megabyte a day read: off the main thread, and
     * only where it can help.
     */
    public static List<Game> world(List<Game> known, long freshMs) {
        List<Game> out = new ArrayList<>();
        java.util.Set<String> ids = new java.util.HashSet<>();
        if (known != null) for (Game g : known) if (g != null && g.id != null) ids.add(g.id);
        for (LocalDate day : days(System.currentTimeMillis(), ZoneId.systemDefault())) {
            for (Game g : Espn.world(day, freshMs)) {
                if (g == null || g.id == null || !ids.add(g.id)) continue;
                out.add(g);
            }
        }
        return out;
    }

    /** As football(), with every other game of the day after them (world): Choose a game's list. */
    public static List<Game> everyGame(long freshMs, long worldFreshMs) {
        List<Game> out = new ArrayList<>(football(freshMs));
        out.addAll(world(out, worldFreshMs));
        return out;
    }

    /** ESPN's day for its scoreboards (dates=) runs from about this hour GMT to the same hour the next day. */
    static final int ESPN_DAY_FROM_GMT = 6;

    /**
     * Pure: the days whose games can be on now: the TV's own day, and the day in GMT when that is another (a TV set to a
     * time zone far from Britain's, where an evening's games in Europe fall on its tomorrow or its yesterday); and before
     * ESPN_DAY_FROM_GMT in the morning GMT, the day before too, as ESPN's day has a game still on after midnight on it.
     */
    static List<LocalDate> days(long now, ZoneId zone) {
        List<LocalDate> out = new ArrayList<>();
        java.time.Instant at = java.time.Instant.ofEpochMilli(now);
        java.time.ZonedDateTime utc = at.atZone(java.time.ZoneOffset.UTC);
        LocalDate own = at.atZone(zone).toLocalDate(), gmt = utc.toLocalDate();
        out.add(own);
        if (!gmt.equals(own)) out.add(gmt);
        LocalDate espn = gmt.minusDays(1);
        if (utc.getHour() < ESPN_DAY_FROM_GMT && !out.contains(espn)) out.add(espn);
        return out;
    }

    /**
     * Football on another day (-1 yesterday, 1 tomorrow) in the competitions followed (Espn.LEAGUES), by kick-off. Off the
     * main thread.
     */
    public static List<Item> footballOn(int days, long freshMs) {
        List<Item> out = new ArrayList<>();
        LocalDate day = LocalDate.now(ZoneId.systemDefault()).plusDays(days);
        for (String[] l : Espn.LEAGUES) for (Game g : Espn.scoreboard(l[0], day, freshMs)) out.add(item(g));
        out.sort((a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    /** Pure: the games live now, in order. */
    public static List<Item> liveOf(List<Item> all) {
        List<Item> out = new ArrayList<>();
        for (Item it : all) if (it.live) out.add(it);
        return out;
    }

    /** A football game's state as read at, kept on its Line (the hub and the scoreboard hold it back the same way). */
    public static void note(Game g, long at) {
        if (g == null || g.id == null) return;
        line(FOOTBALL + ":" + g.id).add(at, g, g.homeScore + "-" + g.awayScore + "|" + g.state + "|" + g.goals.size() + "|" + g.reds.size());
    }

    /** Everything for the hub now, in order (see order()), one feed after another. Off the main thread (TodayFeed reads them side by side). */
    public static List<Item> load(long freshMs) {
        List<Item> out = new ArrayList<>();
        for (Game g : football(freshMs)) out.add(item(g));
        for (String feed : MORE) out.addAll(more(feed));
        return order(out, System.currentTimeMillis());
    }

    /** The hub's other sports, a feed each: the NFL, the NBA, the two tennis tours, UFC's card. */
    static final String[] MORE = {"nfl", "nba", "atp", "wta", "ufc"};

    /** One of the other sports' feeds (MORE) as the hub's items; empty when it does not answer. Off the main thread. */
    static List<Item> more(String feed) {
        List<Item> out = new ArrayList<>();
        try {
            switch (feed) {
                case "nfl":
                    for (MoreSports.Match m : MoreSports.nfl()) out.add(item(NFL, "NFL", m));
                    break;
                case "nba":
                    for (MoreSports.Match m : MoreSports.nba()) out.add(item(NBA, "NBA", m));
                    break;
                case "atp":
                case "wta":
                    for (SportBoard b : MoreSports.tennis(feed)) out.add(item(TENNIS, feed.toUpperCase(Locale.UK), b));
                    break;
                case "ufc":
                    for (SportBoard b : MoreSports.ufc()) out.add(item(FIGHT, b.event.isEmpty() ? "UFC" : b.event, b));
                    break;
                default:
                    // a sport the family ticked under More sports
                    if (feed.startsWith(MoreFeeds.PREFIX)) out.addAll(MoreFeeds.today(feed.substring(MoreFeeds.PREFIX.length())));
                    break;
            }
        } catch (RuntimeException ignored) {
            // the other sports when they answer
        }
        return out;
    }

    /** A football game as the hub lists it (a kick-off reminder's game page opens on it too). */
    public static Item item(Game g) {
        Item it = new Item();
        it.kind = FOOTBALL;
        it.key = FOOTBALL + ":" + g.id;
        it.game = g;
        it.home = g.homeName == null ? g.home : g.homeName;
        it.away = g.awayName == null ? g.away : g.awayName;
        it.homeLogo = g.homeLogo == null ? "" : g.homeLogo;
        it.awayLogo = g.awayLogo == null ? "" : g.awayLogo;
        it.comp = g.leagueName == null || g.leagueName.isEmpty() ? Espn.name(g.slug) : g.leagueName;
        it.compLogo = g.leagueLogo == null ? "" : g.leagueLogo;
        it.start = g.kickoff;
        it.live = g.state == Game.LIVE;
        it.over = g.state == Game.POST;
        it.score = g.state == Game.PRE ? "" : g.homeScore + "–" + g.awayScore;
        it.status = g.state == Game.PRE ? "" : g.halftime ? "HT" : g.state == Game.POST ? "FT" : g.detail;
        return it;
    }

    private static Item item(String kind, String comp, MoreSports.Match m) {
        Item it = new Item();
        it.kind = kind;
        it.key = kind + ":" + m.id;
        it.match = m;
        it.home = m.homeShort.isEmpty() ? m.home : m.homeShort;
        it.away = m.awayShort.isEmpty() ? m.away : m.awayShort;
        it.homeLogo = m.homeLogo;
        it.awayLogo = m.awayLogo;
        it.comp = comp;
        it.compLogo = m.leagueLogo;
        it.start = m.start;
        it.live = m.live();
        it.over = m.over();
        it.score = "pre".equals(m.state) ? "" : m.homeScore + "–" + m.awayScore;
        it.status = m.detail;
        it.game = shape(it, m.home, m.away);
        return it;
    }

    private static Item item(String kind, String comp, SportBoard b) {
        Item it = new Item();
        it.kind = kind;
        it.key = kind + ":" + b.id;
        it.board = b;
        it.home = b.a.shortName.isEmpty() ? b.a.name : b.a.shortName;
        it.away = b.b.shortName.isEmpty() ? b.b.name : b.b.shortName;
        it.homeLogo = b.a.photoUrl.isEmpty() ? b.a.flagUrl : b.a.photoUrl;
        it.awayLogo = b.b.photoUrl.isEmpty() ? b.b.flagUrl : b.b.photoUrl;
        it.comp = comp;
        it.start = b.start;
        it.live = "in".equals(b.state);
        it.over = "post".equals(b.state);
        it.status = it.over ? (b.method.isEmpty() ? "Final" : b.method) : it.live ? (b.sport == SportBoard.TENNIS ? "Set " + Math.max(1, b.set) : "Round " + Math.max(1, b.round)) : "";
        it.game = shape(it, b.a.name, b.b.name);
        return it;
    }

    /** Another sport's game in a football game's shape, so the playlist's channels for it are found the same way. */
    static Game shape(Item it, String homeFull, String awayFull) {
        Game g = new Game();
        g.id = it.key;
        g.slug = it.kind;
        g.homeName = it.home;
        g.awayName = it.away;
        g.homeFull = homeFull == null ? "" : homeFull;
        g.awayFull = awayFull == null ? "" : awayFull;
        g.kickoff = it.start;
        g.state = it.live ? Game.LIVE : it.over ? Game.POST : Game.PRE;
        return g;
    }

    /**
     * Pure: the hub's order: what is live first (football before the rest, then by its start), then what starts soonest,
     * then what has finished (the latest first); anything that finished more than six hours ago left out.
     */
    static List<Item> order(List<Item> items, long now) {
        List<Item> live = new ArrayList<>(), soon = new ArrayList<>(), done = new ArrayList<>();
        for (Item it : items) {
            if (it.live) live.add(it);
            else if (it.over) {
                if (it.start <= 0 || now - it.start < 6 * 3_600_000L) done.add(it);
            } else soon.add(it);
        }
        live.sort((a, b) -> {
            int fa = FOOTBALL.equals(a.kind) ? 0 : 1, fb = FOOTBALL.equals(b.kind) ? 0 : 1;
            return fa != fb ? Integer.compare(fa, fb) : Long.compare(a.start, b.start);
        });
        soon.sort((a, b) -> Long.compare(a.start, b.start));
        done.sort((a, b) -> Long.compare(b.start, a.start));
        List<Item> out = new ArrayList<>(live);
        out.addAll(soon);
        out.addAll(done);
        return Collections.unmodifiableList(out);
    }
}
