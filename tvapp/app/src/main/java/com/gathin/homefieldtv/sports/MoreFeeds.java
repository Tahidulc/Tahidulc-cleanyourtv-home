package com.gathin.homefieldtv.sports;

import android.content.Context;

import com.gathin.broadcast.OtherSports;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The sports the family has turned on under "More sports" (OtherSports: rugby, cricket, the NHL, MLB, the tables and
 * rankings...), as the Sports page shows them: each ticked competition's games as the hub's items beside the football
 * (its logo, the sides' crests and colours, in a Game's shape so the playlist's channels for it are found as for any
 * game), and its table. The ticks are kept with the competitions' own switches (the file "sports_competitions", so a
 * backup carries them), each off until it is ticked. Read off the main thread, one request a competition, what was read
 * last kept in the cache folder for the page's first look.
 */
public final class MoreFeeds {
    private MoreFeeds() {}

    /** A ticked entry's feed among TodayFeed's other sports: "x:rugby.prem". */
    public static final String PREFIX = "x:";
    /** Games read this recently are used as they are: while one is on, and otherwise. */
    static final long LIVE_MS = 60_000L, IDLE_MS = 5 * 60_000L;
    /** A table is read again after this long. */
    public static final long TABLE_MS = 10 * 60_000L;

    private static volatile File dir;
    private static volatile List<OtherSports.Entry> ticked = Collections.emptyList();

    /** Whether an entry is ticked on this TV. */
    public static boolean on(Context c, String key) {
        return Boolean.TRUE.equals(Competitions.saved(c).get(OtherSports.pref(key)));
    }

    /** An entry ticked or not, and the page's feeds set again for it. */
    public static void set(Context c, String key, boolean on) {
        Competitions.set(c, OtherSports.pref(key), on);
        // the switch is saved behind this call: the list is worked out from what it will be
        List<OtherSports.Entry> now = new ArrayList<>();
        for (OtherSports.Entry e : OtherSports.ALL) if (e.key.equals(key) ? on : ticked.contains(e)) now.add(e);
        ticked = now;
    }

    /** The Sports page is opening: the ticks as saved, and where the feeds are kept. Main thread (the file is in memory). */
    public static void use(Context c) {
        dir = c.getCacheDir();
        ticked = OtherSports.ticked(Competitions.saved(c));
    }

    /** Tests: the entries taken as ticked, kept in dir (null: nowhere). */
    public static void use(File cacheDir, List<OtherSports.Entry> entries) {
        dir = cacheDir;
        ticked = entries == null ? Collections.emptyList() : new ArrayList<>(entries);
    }

    /** The entries ticked, in the list's order. */
    public static List<OtherSports.Entry> ticked() {
        return ticked;
    }

    /** The feeds TodayFeed reads beside its own: one for each ticked entry that lists games. */
    static List<String> feeds() {
        List<String> out = new ArrayList<>();
        for (OtherSports.Entry e : ticked) if (e.hasGames()) out.add(PREFIX + e.key);
        return out;
    }

    /** The ticked entries that have a table, in the list's order. */
    public static List<OtherSports.Entry> tables() {
        List<OtherSports.Entry> out = new ArrayList<>();
        for (OtherSports.Entry e : ticked) if (e.hasTable()) out.add(e);
        return out;
    }

    /** A ticked entry's games on now or today, as the hub's items: read again when not read lately. Off the main thread. */
    static List<SportsData.Item> today(String key) {
        OtherSports.Entry e = OtherSports.of(key);
        List<SportsData.Item> out = new ArrayList<>();
        if (e == null || !e.hasGames()) return out;
        ZoneId zone = TodayFeed.zoneNow();
        long now = TodayFeed.clock.getAsLong();
        Set<String> seen = new HashSet<>();
        for (LocalDate day : OtherSports.days(now, zone)) {
            boolean live = false;
            for (OtherSports.Fixture f : OtherSports.keptGames(dir, e, day)) live |= f.live();
            for (OtherSports.Fixture f : OtherSports.games(dir, e, day, zone, live ? LIVE_MS : IDLE_MS)) if (seen.add(f.id)) out.add(item(f));
        }
        return out;
    }

    /** What was read last of a ticked entry's games for today (memory, else its file): the page's first look. Off the main thread. */
    static List<SportsData.Item> keptToday(String key) {
        OtherSports.Entry e = OtherSports.of(key);
        List<SportsData.Item> out = new ArrayList<>();
        if (e == null || !e.hasGames()) return out;
        Set<String> seen = new HashSet<>();
        for (LocalDate day : OtherSports.days(TodayFeed.clock.getAsLong(), TodayFeed.zoneNow())) {
            for (OtherSports.Fixture f : OtherSports.keptGames(dir, e, day)) if (seen.add(f.id)) out.add(item(f));
        }
        return out;
    }

    /** Every ticked entry's games on another day (-1 yesterday, 1 tomorrow), by their start. Off the main thread. */
    public static List<SportsData.Item> on(int days, long freshMs) {
        List<SportsData.Item> out = new ArrayList<>();
        ZoneId zone = TodayFeed.zoneNow();
        LocalDate day = LocalDate.now(zone).plusDays(days);
        Set<String> seen = new HashSet<>();
        for (OtherSports.Entry e : ticked) {
            if (!e.hasGames()) continue;
            for (OtherSports.Fixture f : OtherSports.games(dir, e, day, zone, freshMs)) {
                // ESPN's day is America's: a game after midnight here belongs to the next day's list
                if (!java.time.Instant.ofEpochMilli(f.start).atZone(zone).toLocalDate().equals(day)) continue;
                if (seen.add(e.key + ":" + f.id)) out.add(item(f));
            }
        }
        out.sort((a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    /** An entry's table as kept from the last read, null for none. Off the main thread. */
    public static OtherSports.Table keptTable(OtherSports.Entry e) {
        return OtherSports.keptTable(dir, e);
    }

    /** An entry's table, read again when not read lately; what was kept when the feed fails (or null). Off the main thread. */
    public static OtherSports.Table table(OtherSports.Entry e) {
        return OtherSports.table(dir, e, TodayFeed.zoneNow(), TABLE_MS);
    }

    /** Pure: a game of another sport as the hub lists it: its entry's key as its kind, its sides' short names, score and state. */
    public static SportsData.Item item(OtherSports.Fixture f) {
        SportsData.Item it = new SportsData.Item();
        it.kind = f.entry;
        it.key = f.entry + ":" + f.id;
        MoreSports.Match m = new MoreSports.Match();
        m.id = f.id;
        m.league = f.comp;
        m.leagueLogo = f.compLogo;
        m.home = f.home;
        m.away = f.away;
        m.homeShort = f.homeShort;
        m.awayShort = f.awayShort;
        m.homeLogo = f.homeLogo;
        m.awayLogo = f.awayLogo;
        m.homeScore = f.homeScore;
        m.awayScore = f.awayScore;
        m.state = f.state;
        m.detail = f.detail;
        m.start = f.start;
        m.homeWin = f.homeWin;
        m.awayWin = f.awayWin;
        it.match = m;
        // a club by its short name ("Saracens"); a country or a cricket side by its own (its short name is three letters)
        it.home = f.homeShort.length() > 4 ? f.homeShort : f.home;
        it.away = f.awayShort.length() > 4 ? f.awayShort : f.away;
        it.homeLogo = f.homeLogo;
        it.awayLogo = f.awayLogo;
        it.comp = f.comp;
        it.compLogo = f.compLogo;
        it.start = f.start;
        it.live = f.live();
        it.over = f.over();
        it.score = f.homeScore.isEmpty() && f.awayScore.isEmpty() ? "" : f.homeScore + "–" + f.awayScore;
        it.status = f.detail;
        // cricket says how a match stands in a line of its own ("Scorchers won by 6 wickets"); the others' score says it
        it.note = "cricket".equals(f.entry) ? f.note : "";
        it.game = SportsData.shape(it, f.home, f.away);
        it.game.homeColor = f.homeColour;
        it.game.awayColor = f.awayColour;
        it.game.venue = f.venue;
        return it;
    }
}
