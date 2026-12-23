package com.gathin.tvhomephone.sports;

import android.content.Context;

import com.gathin.broadcast.OtherSports;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * More sports on the phone's Sports page: the competitions the family has ticked from OtherSports' list (rugby, cricket,
 * the NHL, MLB, rankings, leaderboards…), each with its games from yesterday to tomorrow and its table. Nothing is on
 * until it is ticked. The ticks are kept with the competitions' own switches (the file "sports_competitions", under
 * "more.<key>", as the TV keeps its own); the feeds are OtherSports' (ESPN's public JSON), kept small in the cache folder
 * so the page has them at once the next time, and read again one after another, never on the main thread.
 */
final class MoreFeeds {
    private MoreFeeds() {}

    /** Today's games read this recently are used as they are: while one is on, and otherwise; another day's; a table. */
    static final long LIVE_MS = 60_000L, IDLE_MS = 5 * 60_000L, OTHER_DAY_MS = 30 * 60_000L, TABLE_MS = 10 * 60_000L;
    /** How near a guide listing must start to a game to be the game's. */
    static final long GUIDE_SLACK_MS = 3 * 3_600_000L;

    /** Whether an entry is ticked on this phone. */
    static boolean on(Context c, String key) {
        return Boolean.TRUE.equals(Competitions.saved(c).get(OtherSports.pref(key)));
    }

    static void set(Context c, String key, boolean on) {
        Competitions.set(c, OtherSports.pref(key), on);
    }

    /** The entries ticked, in the list's order. */
    static List<OtherSports.Entry> ticked(Context c) {
        return OtherSports.ticked(Competitions.saved(c));
    }

    /** One ticked entry as the page shows it. */
    static final class Part {
        final OtherSports.Entry entry;
        /** Its games in the page's order (on now, today's to come, the latest results, tomorrow's). */
        final List<OtherSports.Fixture> games = new ArrayList<>();
        /** Its table, null for none (or none read yet). */
        OtherSports.Table table;
        /** A game's id to the British channel showing it, where the guide lists it. */
        final Map<String, String> channels = new HashMap<>();

        Part(OtherSports.Entry entry) {
            this.entry = entry;
        }
    }

    /**
     * Off the main thread: every ticked entry's part. keptOnly: what was kept from the last time (no reading: the page's
     * first look); else each feed read again when not read lately, one after another. guide: the sport on British TV
     * (OnTv's listings) to find each game's channel in, or null.
     */
    static List<Part> read(Context c, boolean keptOnly, List<OnTv.Listing> guide) {
        File dir = c.getCacheDir();
        ZoneId zone = ZoneId.systemDefault();
        long now = System.currentTimeMillis();
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        List<Part> out = new ArrayList<>();
        for (OtherSports.Entry e : ticked(c)) {
            Part p = new Part(e);
            if (e.hasGames()) {
                List<OtherSports.Fixture> all = new ArrayList<>();
                Set<String> seen = new HashSet<>();
                // ESPN's day is America's: the days either side are read too, and each game goes by its own start here
                for (int d = -1; d <= 1; d++) {
                    LocalDate day = today.plusDays(d);
                    List<OtherSports.Fixture> got;
                    if (keptOnly) {
                        got = OtherSports.keptGames(dir, e, day);
                    } else {
                        boolean live = false;
                        if (d == 0) for (OtherSports.Fixture f : OtherSports.keptGames(dir, e, day)) live |= f.live();
                        got = OtherSports.games(dir, e, day, zone, d != 0 ? OTHER_DAY_MS : live ? LIVE_MS : IDLE_MS);
                    }
                    for (OtherSports.Fixture f : got) if (seen.add(f.id)) all.add(f);
                }
                p.games.addAll(order(all, now, zone));
                String sport = guideSport(e);
                if (guide != null && sport != null) {
                    for (OtherSports.Fixture f : p.games) {
                        if (f.over()) continue;
                        OnTv.Listing l = OnTv.find(guide, sport, f.start, GUIDE_SLACK_MS, firstWord(f.home), firstWord(f.away));
                        if (l != null) p.channels.put(f.id, l.channel());
                    }
                }
            }
            if (e.hasTable()) p.table = keptOnly ? OtherSports.keptTable(dir, e) : OtherSports.table(dir, e, zone, TABLE_MS);
            out.add(p);
        }
        if (!keptOnly) OtherSports.prune(dir);
        return out;
    }

    /**
     * Pure: an entry's games as the page lists them, from yesterday to tomorrow in the zone: those on now first, then
     * today's still to come (the soonest first), then the finished (the latest first), then tomorrow's. A game on now
     * counts whenever it began.
     */
    static List<OtherSports.Fixture> order(List<OtherSports.Fixture> all, long now, ZoneId zone) {
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        List<OtherSports.Fixture> live = new ArrayList<>(), soon = new ArrayList<>(), done = new ArrayList<>(), later = new ArrayList<>();
        for (OtherSports.Fixture f : all) {
            LocalDate d = Instant.ofEpochMilli(f.start).atZone(zone).toLocalDate();
            long days = d.toEpochDay() - today.toEpochDay();
            if (f.live()) live.add(f);
            else if (days < -1 || days > 1) continue;
            else if (f.over()) done.add(f);
            else if (days == 0) soon.add(f);
            else if (days == 1) later.add(f);
            // (yesterday's that never began, a game put off: left out)
        }
        live.sort((a, b) -> Long.compare(a.start, b.start));
        soon.sort((a, b) -> Long.compare(a.start, b.start));
        done.sort((a, b) -> Long.compare(b.start, a.start));
        later.sort((a, b) -> Long.compare(a.start, b.start));
        List<OtherSports.Fixture> out = new ArrayList<>(live);
        out.addAll(soon);
        out.addAll(done);
        out.addAll(later);
        return out;
    }

    /** Pure: the guide's sport (OnTv's) an entry's games are listed under, null when the guide has no such sport. */
    static String guideSport(OtherSports.Entry e) {
        switch (e == null ? "" : e.sport) {
            case "Rugby union": case "Rugby league": return OnTv.RUGBY;
            case "Cricket": return OnTv.CRICKET;
            case "American football": return OnTv.NFL;
            case "Basketball": return OnTv.NBA;
            case "Ice hockey": return OnTv.NHL;
            case "Baseball": return OnTv.MLB;
            default: return null;
        }
    }

    /** Pure: a side's first word, as a guide's title has it ("Gloucester Rugby": "Gloucester", in "Gloucester v Saracens"). */
    static String firstWord(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.indexOf(' ');
        return sp > 0 ? n.substring(0, sp) : n;
    }

    /**
     * Pure: which of a table's columns a narrow page shows (their places in its heads): all of them when they fit, else
     * the first two and the last two ("P W … BP Pts").
     */
    static int[] columns(int count, int most) {
        if (count <= most || most < 4) {
            int[] all = new int[Math.max(0, Math.min(count, Math.max(most, 0)))];
            for (int i = 0; i < all.length; i++) all[i] = i;
            return all;
        }
        return new int[]{0, 1, count - 2, count - 1};
    }
}
