package com.gathin.homefieldtv;

import android.graphics.Bitmap;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.SideStats;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.StatsFeed;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * When the stats beside Homefield TV's scoreboard come out, and what they say (BoardStats is how they look): the game's
 * stats read off the main thread at a low priority, only while its board is up for a game on now (or about to start),
 * at most once a minute and every half minute near its moments (SideStats.readEvery), FotMob's own read shared with the
 * board's; each read kept with what it could give away (AsSeen), so a page says the stats as they stood at the moment on
 * the picture, never ahead of it. A page at each of the game's moments (SideStats.slot), once each, a goal's a couple of
 * minutes after its own moment (the scorer's season, the table as it stands); never while anything else is out beside
 * the board or over the picture (an alert, the goal's pop-up, a lower third, the strap, the line-ups), never just after a
 * goal or while the scores are ahead of the picture: it waits its turn behind them. Each group under its own switch.
 * After a card's or a substitution's pop-up for the board's game, a quick line of its own (the side's bookings and fouls,
 * its subs used: SideStats.afterCard, afterSubs) once it has gone, at most one every two minutes ("After cards and subs").
 * With Notifications popping up on screen they all come out where the pop-ups do (BoardLayer.popStats).
 */
final class BoardStatsRun {
    /** What it asks of the board (BoardLayer). */
    interface Host {
        /** The board's game (null: none). */
        Game game();

        /** The board is up and all there, over plain playback, switched on. */
        boolean boardUp();

        /** Something else is out beside the board or waiting to be (an alert, the line-ups' bar). */
        boolean sideBusy();

        /** A pop-up or page is over the picture or due (the goal's, a moment's, the strap, full time's lower thirds). */
        boolean pageUp();

        /** Where the picture is now (AsSeen), and the board's minute in step with it (-1: none). */
        AsSeen.Picture picture();

        int minute();

        /** The game's summary as last read (null: none yet). */
        Espn.Summary summary();

        /** These out beside the board (or under it, with no room beside), sized for them. */
        void out(List<String[]> pick);

        /** The quick line after a card or a substitution out as out() puts the stats: a quick pop-up for its sound. */
        default void outQuick(List<String[]> pick) {
            out(pick);
        }

        /**
         * The pop-ups on screen in the broadcast look: the stats come only at their moments there, as one panel each,
         * never a page after a goal (the goal's own pop-up says it).
         */
        default boolean broadcastLook() {
            return false;
        }

        /** A player's picture by his name and club, off the main thread; then() on the main thread with it (null: none). */
        void face(String name, String club, java.util.function.Consumer<Bitmap> then);
    }

    final BoardStats view;
    private final Host host;
    private final android.content.Context c;
    private final AsSeen.Reads<Map<String, String[]>> reads = new AsSeen.Reads<>();
    private String readsFor = "";
    private final Set<String> shown = new HashSet<>();
    /** A goal's page waiting for its time: {game, due (ms), the scorer's season (or null)}. */
    private final ArrayDeque<Object[]> goals = new ArrayDeque<>();
    private long goalShownAt = -1, nextRead;
    private boolean reading;
    /** The quick line waiting after a card's or a substitution's pop-up: {game, red card, card (else subs), side, nth, since}. */
    private Object[] quick;
    /** When the last quick line came out (-1: none yet). */
    private long quickAt = -1;
    /** Checks only: how many reads were asked for; false: none asked (the tests' own reads, readNow, alone). */
    int readsAsked;
    boolean readsOn = true;

    BoardStatsRun(android.content.Context c, Host host) {
        this.c = c;
        this.host = host;
        view = new BoardStats(c);
    }

    /** The stats switched on in the menu, with the board. */
    boolean on() {
        return BoardPrefs.on(c) && BoardPrefs.statsOn(c);
    }

    /** Pure: whether a game's stats are worth reading now: on now, at its break or just over, or within 15 minutes of kick-off. */
    static boolean wanted(Game g, long now) {
        if (g == null || g.id == null) return false;
        if (g.state == Game.PRE) return g.kickoff - now <= SideStats.PRE_MS + 5 * 60_000L;
        return true;
    }

    /**
     * Each second (main thread): read again when due, a goal's page when its time has come, else the moment's page once
     * the picture has reached a read with its stats.
     */
    void tick(long now) {
        Game g = host.game();
        if (g == null || g.id == null) return;
        if (!g.id.equals(readsFor)) {
            readsFor = g.id;
            reads.clear();
            goals.clear();
            goalShownAt = -1;
            nextRead = 0;
            quick = null;
        }
        boolean on = on(), up = host.boardUp();
        if (readsOn && on && up && wanted(g, now) && !reading && now >= nextRead) read(g, now);
        if (view.isOut()) return;
        AsSeen.Picture p = host.picture();
        if (!SideStats.mayShow(up, on, host.sideBusy(), host.pageUp(), goalShownAt < 0 ? -1 : now - goalShownAt, SideStats.ahead(p))) {
            return;
        }
        Map<String, String[]> by = reads.pick(p);
        // The quick line after a card or a substitution, its fouls as the picture has them.
        if (quick != null && quickNow(g, by, now)) return;
        // A goal's page once its time has come (its scorer's season looked up meanwhile).
        Object[] q = goals.peekFirst();
        if (q != null && now >= (Long) q[1]) {
            goals.pollFirst();
            if (host.broadcastLook()) return;
            java.util.Map<String, String[]> with = new java.util.HashMap<>();
            if (by != null) with.putAll(by);
            if (q[2] != null) with.put("This season", (String[]) q[2]);
            if (g.id.equals(q[0]) && show(SideStats.pick(SideStats.GOAL, with))) return;
        }
        if (by == null) return;
        // The moment as the picture has it (the scores may be ahead of it).
        int st = p == null ? -1 : p.state;
        boolean pre = st == AsSeen.BEFORE && g.state == Game.PRE, over = st == AsSeen.OVER, live = st == AsSeen.PLAY;
        String slot = SideStats.slot(pre, g.kickoff - now, live, st == AsSeen.BREAK, over, host.minute());
        // Each moment's page once a game for the app (BoardOnce), not only for this board: a channel changed back or the
        // app back from the background never says it again.
        if (slot == null || shown.contains(g.id + "|" + slot) || BoardOnce.said("stats|" + g.id + "|" + slot, now)) return;
        List<String[]> pick = SideStats.pick(slot, by);
        if (show(pick)) {
            if (shown.size() > 80) shown.clear();
            shown.add(g.id + "|" + slot);
            BoardOnce.first("stats|" + g.id + "|" + slot, now);
        }
    }

    /**
     * A card's or a substitution's pop-up for the board's game just went (main thread): its quick line comes next, in the
     * pop-ups' place, once nothing else is out or due (at most one each SideStats.QUICK_EVERY_MS, under its own switch).
     */
    void after(BoardDrop.Drop d, long now) {
        Game g = host.game();
        if (d == null || !d.own || g == null || g.id == null || !g.id.equals(d.gameId) || d.side < 1 || d.side > 2) return;
        boolean red = "RED CARD".equals(d.chip), card = red || "YELLOW CARD".equals(d.chip);
        if (!card && !"SUBSTITUTION".equals(d.chip)) return;
        if (!on() || !BoardPrefs.afterOn(c) || !SideStats.quickDue(now, quickAt)) return;
        quick = new Object[]{g.id, red, card, d.side, d.nth, now};
    }

    /** The quick line out now if it says anything (true: out); let go when it is not, or has waited too long. */
    private boolean quickNow(Game g, Map<String, String[]> by, long now) {
        Object[] q = quick;
        quick = null;
        if (!g.id.equals(q[0]) || now - (Long) q[5] > SideStats.QUICK_WAIT_MS || !SideStats.quickDue(now, quickAt)) return false;
        String[] line = quickLine(g, (Boolean) q[1], (Boolean) q[2], (Integer) q[3], (Integer) q[4], by);
        if (line == null) return false;
        List<String[]> one = new ArrayList<>();
        one.add(line);
        if (!show(one, true)) return false;
        quickAt = now;
        quicksShown++;
        return true;
    }

    /**
     * The quick line's words for a card's or a substitution's pop-up of the board's game, said in that pop-up itself (the
     * broadcast look: never a pop-up of its own after it): "3rd booking · 12 fouls", "2 of 5 subs used"; null when it says
     * nothing, is another game's, or its switch ("After cards and subs") or the stats are off.
     */
    String quickWords(BoardDrop.Drop d) {
        Game g = host.game();
        if (d == null || !d.own || g == null || g.id == null || !g.id.equals(d.gameId) || d.side < 1 || d.side > 2) return null;
        boolean red = "RED CARD".equals(d.chip), card = red || "YELLOW CARD".equals(d.chip);
        if (!card && !"SUBSTITUTION".equals(d.chip)) return null;
        if (!on() || !BoardPrefs.afterOn(c)) return null;
        String[] line = quickLine(g, red, card, d.side, d.nth, reads.pick(host.picture()));
        return line == null || line.length < 2 || line[1] == null || line[1].isEmpty() ? null : line[1];
    }

    /** The match card's figures as the picture has them now ({name, home, away}, in their order): none before a read is reached. */
    List<String[]> basicsAsSeen() {
        List<String[]> out = new ArrayList<>();
        Map<String, String[]> by = reads.pick(host.picture());
        if (by == null) return out;
        for (String name : new String[]{"Possession", "Shots", "On target", "Corners", "Fouls"}) {
            String[] s = by.get(name);
            if (s != null && s.length >= 3) out.add(new String[]{name, s[1], s[2]});
        }
        return SideStats.coherent(out);
    }

    /** Checks only: how many quick lines came out. */
    int quicksShown;

    /** Pure: the quick line after a side's card (its place among them, its side's fouls as read) or substitution; null: none. */
    static String[] quickLine(Game g, boolean red, boolean card, int side, int nth, Map<String, String[]> by) {
        if (g == null) return null;
        String team = side == 2 ? word(g.awayName, g.away) : word(g.homeName, g.home);
        if (card) return SideStats.afterCard(team, red, nth, SideStats.fouls(by, side));
        return SideStats.afterSubs(team, nth, g.period > 2);
    }

    /** These out now, each under its own switch (false: none left). */
    private boolean show(List<String[]> pick) {
        return show(pick, false);
    }

    /** These out now (quick: the quick line after a card or a substitution), each under its own switch (false: none left). */
    private boolean show(List<String[]> pick, boolean quick) {
        List<String[]> out = filter(pick);
        if (out.isEmpty()) return false;
        Game g = host.game();
        for (String[] s : out) {
            if (!"player".equals(SideStats.kind(s)) || s.length < 6 || view.hasPhoto(s[5]) || g == null) continue;
            String name = s[5];
            host.face(name, "2".equals(s[4]) ? g.awayName : g.homeName, b -> view.photo(name, b));
        }
        if (quick) host.outQuick(out);
        else host.out(out);
        return true;
    }

    /**
     * Pure but for the switches: only the stats whose group is switched on; the table as it stands left to the live
     * table's own card when that is on (StoryRun.keepStat: one table a game, never both).
     */
    List<String[]> filter(List<String[]> pick) {
        List<String[]> out = new ArrayList<>();
        boolean table = BoardPrefs.storyOn(c, com.gathin.broadcast.Stories.KEY_TABLE);
        for (String[] s : pick) {
            if (BoardPrefs.statOn(c, SideStats.groupOf(s[0])) && com.gathin.broadcast.StoryRun.keepStat(s[0], table)) out.add(s);
        }
        return out;
    }

    /** The game's stats read again (off the main thread, at a low priority), kept with their stamp for the picture. */
    private void read(Game g, long now) {
        reading = true;
        readsAsked++;
        int minute = host.minute();
        nextRead = now + SideStats.readEvery(g.state == Game.PRE, g.kickoff - now, g.state == Game.LIVE && !g.halftime, g.halftime, minute);
        Espn.Summary s = host.summary();
        String hc = code(g.home, g.homeName), ac = code(g.away, g.awayName);
        String home = word(g.homeName, g.home), away = word(g.awayName, g.away);
        int phase = BoardLayer.phaseOf(g), period = BoardLayer.periodOf(g);
        Exec.io(() -> {
            StatsFeed.Read r = null;
            int was = android.os.Process.getThreadPriority(android.os.Process.myTid());
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                r = StatsFeed.read(g, s, true, hc, ac, home, away);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // read again next time
            } finally {
                try {
                    android.os.Process.setThreadPriority(was);
                } catch (RuntimeException ignored) {
                    // as it is
                }
            }
            StatsFeed.Read got = r;
            long seen = System.currentTimeMillis();
            Exec.main(() -> {
                reading = false;
                if (got == null || !g.id.equals(readsFor) || got.by.isEmpty()) return;
                reads.add(new AsSeen.Stamp(seen, phase, period, got.upTo, got.goals[0], got.goals[1], true), got.by);
            });
        });
    }

    /**
     * A goal on the board (main thread, as its moment comes): the pages wait a while; its own page comes a couple of
     * minutes on (SideStats.AFTER_GOAL_MS), with his season looked up meanwhile (off the main thread).
     */
    void goal(Game g, String scorer, boolean home, long now) {
        goalShownAt = now;
        if (view.isOut()) view.fold(null);
        if (g == null || g.id == null) return;
        Object[] q = {g.id, now + SideStats.AFTER_GOAL_MS, null};
        goals.addLast(q);
        while (goals.size() > 3) goals.pollFirst();
        if (scorer == null || scorer.isEmpty() || !on() || !BoardPrefs.statOn(c, "scorer")) return;
        Espn.Summary s = host.summary();
        List<String[]> lineup = s == null ? new ArrayList<>() : new ArrayList<>(home ? s.homeLineup : s.awayLineup);
        int tonight = 0;
        if (g.goals != null) {
            for (String[] row : g.goals) if (row != null && row.length > 1 && scorer.equals(row[1]) && !(row.length > 4 && "og".equals(row[4]))) tonight++;
        }
        int already = Math.max(1, tonight);
        Exec.io(() -> {
            String[] line = null;
            try {
                line = StatsFeed.scorerSeason(g, scorer, lineup, already);
            } catch (RuntimeException ignored) {
                // none then
            }
            String[] got = line;
            if (got != null) Exec.main(() -> q[2] = got);
        });
    }

    /** Away at once (the board away, the channel changed). */
    void gone() {
        view.gone();
    }

    /** Pure: the side's three letters, else its name's first three. */
    static String code(String code, String name) {
        if (code != null && !code.isEmpty()) return code;
        String n = name == null ? "" : name.replaceAll("[^A-Za-z]", "");
        return n.length() >= 3 ? n.substring(0, 3).toUpperCase(java.util.Locale.UK) : n.toUpperCase(java.util.Locale.UK);
    }

    private static String word(String name, String code) {
        return name != null && !name.isEmpty() ? name : code == null ? "" : code;
    }

    /** Previews and tests: a read taken as the picture has it now. */
    void readNow(Map<String, String[]> by) {
        Game g = host.game();
        if (g != null) readsFor = g.id;
        reads.add(new AsSeen.Stamp(System.currentTimeMillis() - AsSeen.STALE_MS, AsSeen.BEFORE, 0, -1, -1, -1), by);
    }
}
