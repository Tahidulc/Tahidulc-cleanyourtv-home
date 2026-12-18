package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.FullTime;
import com.gathin.broadcast.LineupsBar;
import com.gathin.broadcast.MatchGfx;
import com.gathin.broadcast.Penalty;
import com.gathin.broadcast.ShotMap;
import com.gathin.broadcast.Stories;
import com.gathin.broadcast.TilesBoard;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.FotMob;
import com.gathin.homefieldtv.sports.Game;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The football graphics (MatchGfx) for the board's game: when each comes and what it says, from the feeds the board
 * already reads (ESPN's summary, rosters, scorers and schedules; FotMob's shots). Each is queued as a broadcast panel,
 * so it comes where the family's pop-ups go (PopUps place), in line with the others and never over them, at most once at
 * its moment; one whose figures are not there never comes. The network is only ever asked off the main thread.
 */
final class BoardGraphics {
    /** What the graphics ask of the board. */
    interface Host {
        Context context();

        /** Whether a group's graphics are wanted now (the board on, alerts on, the group's switch on). */
        boolean wanted(String group);

        /** A side's line-up rows as last read (LineupsBar.P_*), its formation. */
        List<String[]> lineup(boolean home);

        String shape(boolean home);

        Bitmap crest(boolean home);

        /** The competition's mark the board shows (null: none). */
        Bitmap comp();

        /** A side's kit as the line-ups wear it (null: not known). */
        TilesBoard.Kit kit(boolean home);

        /** A player's photo (off the main thread; null: none). */
        Bitmap photo(String name, String club, String espnId);

        /** The graphic queued now, in line with the pop-ups. */
        void show(BroadcastPop.Spec s, Game g, boolean quick);

        /** The graphic queued once the picture reaches what a read at seen told (minute: its moment, or null). */
        void showAt(BroadcastPop.Spec s, Game g, boolean quick, long seen, String minute);
    }

    private static final int P_ON = 6, P_OFF = 7;

    private final Host host;
    /** The game the state below is for. */
    private String gameId;
    /** What has come for it (or been let go): each graphic's key, once. */
    private final Set<String> done = new HashSet<>();
    /** Before kick-off: each player's season and the scorers' race as they stood (null: not read before kick-off). */
    private volatile List<MatchGfx.Season> seasons;
    private volatile List<MatchGfx.Leader> leaders;
    /** Each side's results in the competition before the game (null: not read). */
    private volatile List<MatchGfx.Result> homeResults, awayResults;
    /** The table before the game (null: not read). */
    private List<FullTime.Club> base;
    /** Each side's formation and players on the pitch as last read in play, for a change of shape. */
    private final String[] shapeWas = {"", ""};
    private final List<List<String[]>> pitchWas = new ArrayList<>();
    private boolean fetched;

    BoardGraphics(Host host) {
        this.host = host;
        pitchWas.add(new ArrayList<>());
        pitchWas.add(new ArrayList<>());
    }

    /** The state kept for g only: a new game starts afresh. */
    private boolean forGame(Game g) {
        if (g == null || g.id == null) return false;
        if (!g.id.equals(gameId)) {
            gameId = g.id;
            done.clear();
            seasons = null;
            leaders = null;
            homeResults = null;
            awayResults = null;
            base = null;
            shapeWas[0] = "";
            shapeWas[1] = "";
            pitchWas.get(0).clear();
            pitchWas.get(1).clear();
            fetched = false;
        }
        return true;
    }

    /** Pure: whether a key is new (and marks it). */
    private boolean once(String key) {
        return done.add(key);
    }

    // ---- before kick-off -------------------------------------------------------------------------------------------

    /** The last hour before kick-off is when the seasons and the race are read (as they stood, before the game). */
    static final long READ_FROM_MS = 60 * 60_000L;

    /**
     * Each second before kick-off (untilKickoff: on the picture; pop: the board is up and it is clear to say things): the
     * figures read once in the last hour, and each of the build-up's graphics in its window, once.
     */
    void before(Game g, long untilKickoff, boolean pop) {
        if (!forGame(g) || untilKickoff <= 0) return;
        if (!fetched && untilKickoff <= READ_FROM_MS && !Exec.inline) {
            fetched = true;
            read(g);
        }
        if (!pop || !host.wanted(MatchGfx.GROUP_BEFORE)) return;
        for (int kind : new int[]{MatchGfx.FORMATIONS, MatchGfx.WATCH, MatchGfx.OFFICIALS, MatchGfx.TUNNEL}) {
            if (!MatchGfx.due(kind, untilKickoff) || !once("pre|" + kind)) continue;
            buildBefore(kind, g, untilKickoff);
        }
    }

    /** The seasons, the race and both sides' results read off the main thread (only before kick-off: as they stood). */
    private void read(Game g) {
        String slug = g.slug, hid = g.homeId, aid = g.awayId, id = g.id;
        String hn = full(g.homeName, g.home), an = full(g.awayName, g.away);
        Exec.io(() -> {
            List<MatchGfx.Season> all = new ArrayList<>();
            JSONObject hr = Espn.roster(slug, hid), ar = Espn.roster(slug, aid);
            if (hr != null) all.addAll(MatchGfx.seasons(hr, hn, true));
            if (ar != null) all.addAll(MatchGfx.seasons(ar, an, false));
            List<MatchGfx.Leader> top = MatchGfx.leaders(Espn.scorers(slug));
            List<MatchGfx.Result> h = MatchGfx.results(Espn.schedule(slug, hid, false), hid, id);
            List<MatchGfx.Result> a = MatchGfx.results(Espn.schedule(slug, aid, false), aid, id);
            Exec.main(() -> {
                if (!id.equals(gameId)) return;
                if (hr != null && ar != null && !all.isEmpty()) seasons = all;
                if (!top.isEmpty()) leaders = top;
                if (!h.isEmpty()) homeResults = h;
                if (!a.isEmpty()) awayResults = a;
            });
        });
    }

    private void buildBefore(int kind, Game g, long untilKickoff) {
        List<String[]> hl = host.lineup(true), al = host.lineup(false);
        String hs = host.shape(true), as = host.shape(false);
        switch (kind) {
            case MatchGfx.FORMATIONS: {
                if (starters(hl) < 11 || starters(al) < 11 || hs.isEmpty() || as.isEmpty()) return;
                MatchGfx.Card c = card(kind, g, "Starting line-ups", nz(g.venue));
                c.shapeA = hs;
                c.shapeB = as;
                LineupsBar.Team ht = LineupsBar.team(c.nameA, hs, hl, null, null), at = LineupsBar.team(c.nameB, as, al, null, null);
                withPhotos(g, () -> {
                    c.linesA.addAll(lines(ht, true, c.nameA));
                    c.linesB.addAll(lines(at, false, c.nameB));
                }, c);
                return;
            }
            case MatchGfx.OFFICIALS: {
                String ref = referee();
                if (ref.isEmpty()) return;
                MatchGfx.Card c = card(kind, g, "Match officials", "");
                c.title = ref;
                c.leftTab = MatchGfx.TAB_PHOTO;
                c.leftGround = 0xFF1B1D22;
                host.show(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, MatchGfx.quick(kind));
                return;
            }
            case MatchGfx.TUNNEL: {
                MatchGfx.Card c = card(kind, g, "Live", nz(g.venue));
                c.title = "TEAMS ARE IN THE TUNNEL";
                c.big = MatchGfx.countdown(untilKickoff);
                Bitmap comp = host.comp();
                c.leftTab = comp != null ? MatchGfx.TAB_COMP : c.crestA != null ? MatchGfx.TAB_CREST : MatchGfx.TAB_NONE;
                c.leftPic = comp;
                host.show(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, MatchGfx.quick(kind));
                return;
            }
            case MatchGfx.WATCH: {
                List<MatchGfx.Season> all = seasons;
                if (all == null) return;
                List<MatchGfx.Season> playing = new ArrayList<>();
                Set<String> ids = new HashSet<>();
                for (List<String[]> l : java.util.Arrays.asList(hl, al)) {
                    for (String[] p : l) if (p != null && "1".equals(at(p, LineupsBar.P_STARTER))) ids.add(at(p, LineupsBar.P_ID));
                }
                for (MatchGfx.Season x : all) if (ids.contains(x.id)) playing.add(x);
                List<MatchGfx.Season> brink = MatchGfx.onTheBrink(ids.isEmpty() ? all : playing, 3);
                if (brink.isEmpty()) return;
                MatchGfx.Card c = card(kind, g, "Milestone watch", "");
                c.title = "ON THE BRINK TODAY";
                c.sub = c.nameA + " v " + c.nameB;
                String comp = BoardLayer.boardComp(g);
                withPhotos(g, () -> {
                    for (MatchGfx.Season x : brink) {
                        MatchGfx.Who w = new MatchGfx.Who(x.name, numberOf(x.home ? hl : al, x.id, x.name), x.home);
                        w.pic = host.photo(x.name, x.club, x.id);
                        c.people.add(w);
                        c.rows.add(watchRow(x, comp));
                    }
                }, c);
                return;
            }
            default:
                break;
        }
    }

    /** Pure: a milestone watch row: {chip, line, goals, next, ""}. */
    static String[] watchRow(MatchGfx.Season x, String comp) {
        int next = MatchGfx.nextMilestone(x.goals);
        return new String[]{(next - x.goals) + " GOAL AWAY", x.goals + " " + comp + " goal" + (x.goals == 1 ? "" : "s") + " this season, "
                + x.games + (x.games == 1 ? " game" : " games"), String.valueOf(x.goals), "NEXT: " + next, ""};
    }

    // ---- a goal on the picture -------------------------------------------------------------------------------------

    /**
     * A goal as it reaches the picture (goal: g.goals' row; side: the side it counted for): a milestone it brings, the
     * Golden Boot race when its scorer is near the top, and the run at risk of the side that conceded.
     */
    void goal(Game g, String[] goal, int side) {
        if (!forGame(g) || goal == null || goal.length < 4 || g.state != Game.LIVE || !host.wanted(MatchGfx.GROUP_DURING)) return;
        String name = nz(goal[1]), minute = nz(goal[2]), kind = goal.length > 4 ? nz(goal[4]) : "", id = goal.length > 5 ? nz(goal[5]) : "";
        boolean og = "og".equals(kind);
        boolean home = side == 1;
        if (!og && !name.isEmpty()) {
            int today = todayGoals(g.goals, goal, id, name);
            String club = home ? full(g.homeName, g.home) : full(g.awayName, g.away);
            List<MatchGfx.Season> all = seasons;
            MatchGfx.Season season = all == null ? null : seasonOf(all, id, name);
            int m = season == null ? 0 : MatchGfx.reached(season.goals + today - 1, season.goals + today);
            if (m > 0 && once("milestone|" + goal[0])) {
                MatchGfx.Card c = card(MatchGfx.MILESTONE, g, "Milestone", club);
                c.title = (MatchGfx.ordinal(m) + " " + BoardLayer.boardComp(g) + " goal this season").toUpperCase(Locale.ROOT);
                c.sub = name + "  ·  " + mins(minute);
                c.big = String.valueOf(m);
                c.leftTab = MatchGfx.TAB_PHOTO;
                c.leftGround = home ? c.kitA : c.kitB;
                photoTab(g, c, name, club, id);
            }
            List<MatchGfx.Leader> top = leaders;
            MatchGfx.Leader l = top == null ? null : MatchGfx.contender(top, id, name);
            if (l != null && once("boot|" + goal[0])) {
                List<MatchGfx.Leader> race = MatchGfx.race(top, l, today);
                MatchGfx.Card c = card(MatchGfx.BOOT, g, "Golden Boot race", BoardLayer.boardComp(g));
                c.title = MatchGfx.surnameOf(l.name);
                c.sub = club + "  ·  " + mins(minute);
                c.big = String.valueOf(l.goals + today);
                c.leftTab = MatchGfx.TAB_PHOTO;
                c.leftGround = home ? c.kitA : c.kitB;
                c.kitA = c.leftGround;
                c.note = MatchGfx.raceLine(race);
                withPhotos(g, () -> {
                    c.leftPic = host.photo(name, club, id);
                    for (int i = 0; i < race.size(); i++) {
                        MatchGfx.Leader r = race.get(i);
                        c.rows.add(new String[]{String.valueOf(placeOf(race, i)), MatchGfx.surnameOf(r.name), r.club, String.valueOf(r.goals)});
                        MatchGfx.Who w = new MatchGfx.Who(MatchGfx.surnameOf(r.name), "", false);
                        w.hi = r.id.equals(l.id);
                        w.pic = w.hi ? c.leftPic : host.photo(r.name, r.club, r.id);
                        c.people.add(w);
                    }
                }, c);
            }
        }
        // the side that conceded: its run at risk as it falls behind, its clean sheets over with the first against it
        boolean concededHome = !home;
        List<MatchGfx.Result> rs = concededHome ? homeResults : awayResults;
        int against = concededHome ? g.awayScore : g.homeScore, mine = concededHome ? g.homeScore : g.awayScore;
        String[] st = MatchGfx.streak(rs, mine < against, against == 1, keeperName(host.lineup(concededHome)));
        if (st != null && once("streak|" + concededHome + "|" + st[0])) {
            String club = concededHome ? full(g.homeName, g.home) : full(g.awayName, g.away);
            MatchGfx.Card c = card(MatchGfx.STREAK, g, "Streaks", club);
            if (!concededHome) swap(c);
            c.title = st[0];
            for (char ch : st[1].toCharArray()) c.form.add(String.valueOf(ch));
            c.sub = BoardLayer.boardComp(g) + ", last " + st[1].length();
            c.band = st[2];
            c.bandLine = st[3];
            c.pill = st[4];
            c.pillRed = "1".equals(st[5]);
            c.leftTab = c.crestA != null ? MatchGfx.TAB_CREST : MatchGfx.TAB_NONE;
            String keeper = keeperName(host.lineup(concededHome)), kid = keeperId(host.lineup(concededHome));
            withPhotos(g, () -> {
                if (!c.band.isEmpty()) {
                    MatchGfx.Who w = new MatchGfx.Who(keeper, "", concededHome);
                    w.pic = host.photo(keeper, club, kid);
                    c.people.add(w);
                }
            }, c);
        }
    }

    /** Pure: a race row's place: equal goals share the place above. */
    static int placeOf(List<MatchGfx.Leader> race, int i) {
        int p = 1;
        for (MatchGfx.Leader o : race) if (o.goals > race.get(i).goals) p++;
        return p;
    }

    /** Pure: the scorer's goals in this game up to and with this one (never an own goal). */
    static int todayGoals(List<String[]> goals, String[] goal, String id, String name) {
        int n = 0;
        if (goals == null) return 1;
        for (String[] x : goals) {
            if (x == null || x.length < 4) continue;
            boolean og = x.length > 4 && "og".equals(x[4]);
            String xid = x.length > 5 ? nz(x[5]) : "";
            boolean his = !id.isEmpty() && id.equals(xid) || id.isEmpty() && name.equalsIgnoreCase(nz(x[1]));
            if (his && !og) n++;
            if (x == goal || x[0] != null && x[0].equals(goal[0])) break;
        }
        return Math.max(1, n);
    }

    /** Pure: a player's season by his id, else his whole name. */
    static MatchGfx.Season seasonOf(List<MatchGfx.Season> all, String id, String name) {
        for (MatchGfx.Season s : all) if (!id.isEmpty() && id.equals(s.id)) return s;
        for (MatchGfx.Season s : all) if (!name.isEmpty() && name.equalsIgnoreCase(s.name)) return s;
        return null;
    }

    // ---- the summary as read -------------------------------------------------------------------------------------

    /**
     * Each summary read in play (seen: when; first: the first read, what it holds already past and never said): a
     * penalty given, an injury's outcome, a change of shape, a shoot-out's kicks, and what a side needs late on.
     */
    void summarised(Game g, Espn.Summary s, long seen, boolean first) {
        if (!forGame(g) || s == null) return;
        lastSummary = s;
        if (base == null && s.standings != null && g.state == Game.PRE) base = Stories.clubs(s.standings, g.homeId, g.awayId);
        if (g.state != Game.LIVE) return;
        if (base == null && s.standings != null) base = Stories.clubs(s.standings, g.homeId, g.awayId);
        boolean on = host.wanted(MatchGfx.GROUP_DURING) && !first;
        penalty(g, s, seen, on);
        injuries(g, s, seen, on);
        shapes(g, s, seen, on);
        shootout(g, s, seen, on);
        need(g, seen, on);
    }

    private void penalty(Game g, Espn.Summary s, long seen, boolean on) {
        String hn = full(g.homeName, g.home), an = full(g.awayName, g.away);
        Penalty.Given given = Penalty.pending(s.penaltyLines, hn, an);
        if (given == null || !once("pen|" + given.key()) || !on) return;
        int side = Penalty.side(given, hn, an);
        if (side == 0) return;
        boolean home = side == 1;
        String slug = g.slug, id = g.id, minute = given.minute;
        List<String[]> mine = host.lineup(home), theirs = host.lineup(!home);
        Exec.io(() -> {
            Penalty.Records r = Espn.penaltyRecords(slug, id, home);
            if (r == null || r.taker == null || r.takerLine == null || r.keeper == null || r.keeperLine == null) return;
            MatchGfx.Card c = card(MatchGfx.PENALTY, g, "Penalty", home ? hn : an);
            if (!home) swap(c);
            c.minute = minute == null || minute.isEmpty() ? "" : minute;
            c.sub = r.takerLine;
            c.note = r.keeperLine;
            c.accent = c.kitA;
            MatchGfx.Who t = new MatchGfx.Who(Penalty.surname(r.taker), numberOf(mine, "", r.taker), home);
            t.pic = host.photo(r.taker, home ? hn : an, idOf(mine, r.taker));
            MatchGfx.Who k = new MatchGfx.Who(Penalty.surname(r.keeper), numberOf(theirs, "", r.keeper), !home);
            k.pic = host.photo(r.keeper, home ? an : hn, idOf(theirs, r.keeper));
            c.people.add(t);
            c.people.add(k);
            Exec.main(() -> {
                if (id.equals(gameId)) host.showAt(MatchGfx.spec(c, slug, BoardLayer.boardComp(g)), g, true, seen, minute);
            });
        });
    }

    private void injuries(Game g, Espn.Summary s, long seen, boolean on) {
        String hn = full(g.homeName, g.home), an = full(g.awayName, g.away);
        for (MatchGfx.Injury in : MatchGfx.injuries(s.injuryLines, s.events)) {
            if (in.state == 0 || !once("hurt|" + in.key()) || !on) continue;
            int side = sideOf(in.club, hn, an);
            if (side == 0) continue;
            boolean home = side == 1;
            MatchGfx.Card c = card(MatchGfx.INJURY, g, "Injury update", home ? hn : an);
            if (!home) swap(c);
            c.title = in.player;
            c.state = in.state;
            c.sub = in.state == 2 ? "Can't continue" + (in.by.isEmpty() ? "" : "  ·  replaced by " + in.by) : "Back on his feet  ·  carries on";
            c.leftTab = MatchGfx.TAB_PHOTO;
            c.leftGround = c.kitA;
            String player = in.player, minute = in.minute, club = home ? hn : an, pid = idOf(host.lineup(home), in.player);
            withPhotos(g, () -> c.leftPic = host.photo(player, club, pid), c, seen, minute);
        }
    }

    private void shapes(Game g, Espn.Summary s, long seen, boolean on) {
        for (int side = 0; side < 2; side++) {
            boolean home = side == 0;
            String now = home ? nz(s.homeFormation) : nz(s.awayFormation);
            List<String[]> rows = home ? s.homeLineup : s.awayLineup;
            List<String[]> pitch = MatchGfx.onPitch(rows, LineupsBar.P_STARTER, P_ON, P_OFF);
            String was = shapeWas[side];
            List<String[]> before = new ArrayList<>(pitchWas.get(side));
            if (!now.isEmpty()) shapeWas[side] = now;
            if (pitch.size() >= 10) {
                pitchWas.get(side).clear();
                pitchWas.get(side).addAll(pitch);
            }
            if (!MatchGfx.shapeChanged(was, now) || before.size() < 10 || pitch.size() < 10 || !once("shape|" + side + "|" + now) || !on) continue;
            String club = home ? full(g.homeName, g.home) : full(g.awayName, g.away);
            MatchGfx.Card c = card(MatchGfx.SHAPE, g, "Shape change", club);
            if (!home) swap(c);
            c.title = club + " switch to " + now;
            String[] sub = latestSub(s.events, home ? "home" : "away");
            c.sub = sub == null ? "" : nz(sub[2]) + " on for " + nz(sub[5]) + "  ·  " + mins(sub[0]);
            c.shapeA = was;
            c.shapeA2 = now;
            LineupsBar.Team a = LineupsBar.team(club, was, before, null, null), b = LineupsBar.team(club, now, pitch, null, null);
            Set<String> old = new HashSet<>();
            for (String[] p : before) old.add(at(p, LineupsBar.P_ID) + "|" + at(p, LineupsBar.P_NAME));
            String minute = sub == null ? null : sub[0];
            withPhotos(g, () -> {
                c.linesA.addAll(lines(a, home, club));
                List<List<MatchGfx.Who>> after = lines(b, home, club);
                for (List<MatchGfx.Who> l : after) for (MatchGfx.Who w : l) w.hi = !old.contains(w.id + "|" + w.first);
                c.linesA2.addAll(after);
            }, c, seen, minute);
        }
    }

    private void shootout(Game g, Espn.Summary s, long seen, boolean on) {
        if (s.homePens.isEmpty() && s.awayPens.isEmpty()) return;
        int nh = s.homePens.size(), na = s.awayPens.size();
        if (!once("so|" + nh + "-" + na) || !on) return;
        MatchGfx.Card c = card(MatchGfx.SHOOTOUT, g, "Penalty shoot-out", "");
        c.codeA = nz(g.home);
        c.codeB = nz(g.away);
        for (String[] k : s.homePens) c.kicksA.add(k.length > 1 && "1".equals(k[1]) ? 1 : 0);
        for (String[] k : s.awayPens) c.kicksB.add(k.length > 1 && "1".equals(k[1]) ? 1 : 0);
        c.extra = shootoutWords(c.kicksA, c.kicksB, c.codeA, c.codeB);
        c.next = MatchGfx.settled(c.kicksA, c.kicksB) ? 0 : nh == na ? 1 : 2;
        host.showAt(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, true, seen, null);
    }

    /** Pure: the shoot-out label's second part: who has won, who must score next, else the score. */
    static String shootoutWords(List<Integer> a, List<Integer> b, String codeA, String codeB) {
        if (MatchGfx.settled(a, b)) return (sum(a) > sum(b) ? codeA : codeB) + " win " + Math.max(sum(a), sum(b)) + "-" + Math.min(sum(a), sum(b));
        int must = MatchGfx.mustScore(a, b);
        if (must == 1) return codeA + " must score";
        if (must == 2) return codeB + " must score";
        return codeA + " " + sum(a) + "-" + sum(b) + " " + codeB;
    }

    private static int sum(List<Integer> k) {
        int n = 0;
        for (Integer i : k) if (i != null && i == 1) n++;
        return n;
    }

    private void need(Game g, long seen, boolean on) {
        int minute = MatchGfx.minuteOf(g.displayClock);
        if (base == null || minute < MatchGfx.NEED_FROM || g.period > 2) return;
        String[] n = MatchGfx.need(base, g.homeId, g.awayId, g.homeScore, g.awayScore);
        if (n == null || !once("need|" + g.homeScore + "-" + g.awayScore) || !on) return;
        int side = "1".equals(n[0]) ? 1 : 2;
        List<String[]> rows = MatchGfx.needRows(base, g.homeId, g.awayId, g.homeScore, g.awayScore, side);
        if (rows.isEmpty()) return;
        String hn = full(g.homeName, g.home), an = full(g.awayName, g.away), club = side == 1 ? hn : an;
        MatchGfx.Card c = card(MatchGfx.NEED, g, "Live table", minute + " mins");
        if (side == 2) swap(c);
        c.title = club + ("top".equals(n[1]) ? " need one goal to go top" : " need one goal to climb out of the bottom three");
        c.sub = hn + " " + g.homeScore + "-" + g.awayScore + " " + an + "  ·  as it stands";
        c.note = ("If " + club + " score").toUpperCase(Locale.ROOT);
        c.rows.addAll(rows);
        host.showAt(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, false, seen, g.displayClock);
    }

    // ---- half time and full time ---------------------------------------------------------------------------------

    /** Half time (ft false) or full time reached the picture: the expected goals graph, once each, when FotMob has the shots. */
    void whistle(Game g, boolean ft) {
        if (!forGame(g) || !host.wanted(MatchGfx.GROUP_BREAK) || !once("xg|" + ft) || Exec.inline) return;
        String id = g.id;
        Exec.io(() -> {
            List<ShotMap.Shot> shots = FotMob.shotsFor(g);
            MatchGfx.Card c = card(MatchGfx.XG, g, ft ? "Full time" : "Half time", "Expected goals");
            float[] t = MatchGfx.xgLines(shots, !ft, c.shotsA, c.shotsB);
            if (t == null) return;
            c.lastMinute = (int) t[2];
            c.title = "Expected goals (xG)";
            c.sub = (ft ? "Full time" : "First half") + "  ·  " + c.nameA + " " + g.homeScore + "-" + g.awayScore + " " + c.nameB;
            List<ShotMap.Shot> mine = ShotMap.of(shots, !ft);
            mine.sort((a, b) -> Integer.compare(a.minute, b.minute));
            for (int side = 0; side < 2; side++) {
                for (ShotMap.Shot s : mine) {
                    if (s.home != (side == 0) || !"goal".equals(s.kind)) continue;
                    String club = side == 0 ? c.nameA : c.nameB;
                    MatchGfx.Who w = new MatchGfx.Who(MatchGfx.surnameOf(s.player), "", side == 0);
                    w.pic = host.photo(s.player, club, idOf(host.lineup(side == 0), s.player));
                    c.people.add(w);
                }
            }
            Exec.main(() -> {
                if (id.equals(gameId)) host.show(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, false);
            });
        });
    }

    // ---- the pieces --------------------------------------------------------------------------------------------------

    /** A card for g in the board's colours: both sides' names, crests and kits (home first). */
    private MatchGfx.Card card(int kind, Game g, String label, String extra) {
        MatchGfx.Card c = new MatchGfx.Card();
        c.kind = kind;
        c.label = label;
        c.extra = extra == null ? "" : extra;
        c.nameA = full(g.homeName, g.home);
        c.nameB = full(g.awayName, g.away);
        c.crestA = host.crest(true);
        c.crestB = host.crest(false);
        TilesBoard.Kit hk = host.kit(true), ak = host.kit(false);
        c.kitA = hk != null ? 0xFF000000 | hk.body : colour(g.homeColor, 0xFFC8102E);
        c.kitA2 = hk != null ? 0xFF000000 | hk.second : 0xFFFFFFFF;
        c.kitB = ak != null ? 0xFF000000 | ak.body : colour(g.awayColor, 0xFF1B3F8F);
        c.kitB2 = ak != null ? 0xFF000000 | ak.second : 0xFFFFFFFF;
        return c;
    }

    /** Pure: the away side first (a card about the away side: its crest, kit and name where the home side's go). */
    static void swap(MatchGfx.Card c) {
        String n = c.nameA;
        c.nameA = c.nameB;
        c.nameB = n;
        Bitmap b = c.crestA;
        c.crestA = c.crestB;
        c.crestB = b;
        int k = c.kitA;
        c.kitA = c.kitB;
        c.kitB = k;
        k = c.kitA2;
        c.kitA2 = c.kitB2;
        c.kitB2 = k;
    }

    /** A photo tab's picture asked for off the main thread, the card shown with it. */
    private void photoTab(Game g, MatchGfx.Card c, String name, String club, String id) {
        withPhotos(g, () -> c.leftPic = host.photo(name, club, id), c);
    }

    /** The pictures found off the main thread (fill), then the card shown now, in line. */
    private void withPhotos(Game g, Runnable fill, MatchGfx.Card c) {
        String id = g.id;
        Exec.io(() -> {
            try {
                fill.run();
            } catch (RuntimeException ignored) {
                // what was found
            }
            Exec.main(() -> {
                if (id.equals(gameId)) host.show(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, MatchGfx.quick(c.kind));
            });
        });
    }

    /** The same, shown once the picture reaches what a read at seen told. */
    private void withPhotos(Game g, Runnable fill, MatchGfx.Card c, long seen, String minute) {
        String id = g.id;
        Exec.io(() -> {
            try {
                fill.run();
            } catch (RuntimeException ignored) {
                // what was found
            }
            Exec.main(() -> {
                if (id.equals(gameId)) host.showAt(MatchGfx.spec(c, g.slug, BoardLayer.boardComp(g)), g, MatchGfx.quick(c.kind), seen, minute);
            });
        });
    }

    /** A team's lines as the graphics show them, each player with his photo (off the main thread). */
    private List<List<MatchGfx.Who>> lines(LineupsBar.Team t, boolean home, String club) {
        List<List<MatchGfx.Who>> out = new ArrayList<>();
        for (List<LineupsBar.Player> l : t.lines) {
            List<MatchGfx.Who> line = new ArrayList<>();
            for (LineupsBar.Player p : l) {
                MatchGfx.Who w = new MatchGfx.Who(p.name, p.number, home);
                w.id = nz(p.espnId);
                w.first = nz(p.fullName);
                w.club = club;
                w.pic = host.photo(p.fullName.isEmpty() ? p.name : p.fullName, club, p.espnId);
                line.add(w);
            }
            out.add(line);
        }
        return out;
    }

    /** The referee as the summary last read named him ("" for none). */
    private String referee() {
        Espn.Summary s = lastSummary;
        return s == null ? "" : nz(s.referee).trim();
    }

    /** The summary as last read, whatever the game's state (the referee before kick-off). */
    private Espn.Summary lastSummary;

    /** Pure: a side by a club's name in the commentary ("Arsenal"): 1 home, 2 away, 0 neither. */
    static int sideOf(String club, String home, String away) {
        String c = nz(club).trim().toLowerCase(Locale.ROOT);
        if (c.isEmpty()) return 0;
        String h = nz(home).toLowerCase(Locale.ROOT), a = nz(away).toLowerCase(Locale.ROOT);
        boolean ih = !h.isEmpty() && (h.equals(c) || h.contains(c) || c.contains(h)), ia = !a.isEmpty() && (a.equals(c) || a.contains(c) || c.contains(a));
        return ih && !ia ? 1 : ia && !ih ? 2 : 0;
    }

    /** Pure: a side's latest substitution in the events ({minute, what, on, side, key, off}); null for none. */
    static String[] latestSub(List<String[]> events, String side) {
        String[] last = null;
        for (String[] e : events) {
            if (e != null && e.length > 5 && side.equals(e[3]) && nz(e[1]).toLowerCase(Locale.ROOT).contains("substitution")) last = e;
        }
        return last;
    }

    static int starters(List<String[]> rows) {
        int n = 0;
        for (String[] p : rows) if (p != null && "1".equals(at(p, LineupsBar.P_STARTER))) n++;
        return n;
    }

    /** Pure: the starting keeper's name in line-up rows ("" for none). */
    static String keeperName(List<String[]> rows) {
        String[] k = keeper(rows);
        return k == null ? "" : at(k, LineupsBar.P_NAME);
    }

    private static String keeperId(List<String[]> rows) {
        String[] k = keeper(rows);
        return k == null ? "" : at(k, LineupsBar.P_ID);
    }

    private static String[] keeper(List<String[]> rows) {
        for (String[] p : rows) if (p != null && "1".equals(at(p, LineupsBar.P_STARTER)) && "1".equals(at(p, LineupsBar.P_PLACE))) return p;
        for (String[] p : rows) if (p != null && "1".equals(at(p, LineupsBar.P_STARTER)) && at(p, LineupsBar.P_POSITION).startsWith("G")) return p;
        return null;
    }

    /** Pure: a player's shirt number by his id, else his name ("" for none). */
    static String numberOf(List<String[]> rows, String id, String name) {
        String[] p = row(rows, id, name);
        return p == null ? "" : at(p, LineupsBar.P_NUMBER);
    }

    static String idOf(List<String[]> rows, String name) {
        String[] p = row(rows, "", name);
        return p == null ? "" : at(p, LineupsBar.P_ID);
    }

    private static String[] row(List<String[]> rows, String id, String name) {
        if (rows == null) return null;
        for (String[] p : rows) if (p != null && id != null && !id.isEmpty() && id.equals(at(p, LineupsBar.P_ID))) return p;
        String n = nz(name).trim();
        if (n.isEmpty()) return null;
        for (String[] p : rows) if (p != null && n.equalsIgnoreCase(at(p, LineupsBar.P_NAME))) return p;
        for (String[] p : rows) if (p != null && MatchGfx.surnameOf(n).equalsIgnoreCase(MatchGfx.surnameOf(at(p, LineupsBar.P_NAME)))) return p;
        return null;
    }

    private static String at(String[] p, int i) {
        return p != null && i < p.length && p[i] != null ? p[i] : "";
    }

    /** Pure: "23'" as said under a name ("23 mins"; "45+2 mins"). */
    static String mins(String minute) {
        String m = nz(minute).replace("'", "").trim();
        return m.isEmpty() ? "" : m + " mins";
    }

    private static int colour(String hex, int fallback) {
        try {
            String h = nz(hex).replace("#", "").trim();
            return h.length() == 6 ? 0xFF000000 | Integer.parseInt(h, 16) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String full(String a, String b) {
        return a != null && !a.isEmpty() ? a : b == null ? "" : b;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
