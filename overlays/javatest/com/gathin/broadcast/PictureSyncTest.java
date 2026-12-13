package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The match centre in time with the picture (PictureSync): events held until the picture reaches them, the stats held
 * with them, the clock standing still at half time and full time, the nudge, and nothing ever shown before the picture
 * shows it. Made-up games on a made-up wall clock.
 */
public class PictureSyncTest {
    static final long K = 1_800_000_000_000L; // kick-off on the wall clock
    static final long S = 1000L;

    static MatchFeed.Event ev(String id, String kind, int period, double secs, long wall, int side) {
        MatchFeed.Event e = new MatchFeed.Event();
        e.id = id;
        e.kind = kind;
        e.period = period;
        e.secs = secs;
        e.minute = ((int) secs / 60 + 1) + "'";
        e.wall = wall;
        e.side = side;
        e.player = side == MatchFeed.NONE ? "" : "Player " + id;
        return e;
    }

    static MatchFeed.Event kickoff() {
        return ev("ko", MatchFeed.START, 1, 0, K, MatchFeed.NONE);
    }

    /** A read of a made-up game: its events, the score they make, the stats and the status. */
    static MatchFeed.Summary game(String slug, List<MatchFeed.Event> events, String possession, int phase) {
        MatchFeed.Summary s = new MatchFeed.Summary();
        s.gameId = "g1";
        s.slug = slug;
        s.home.id = "1";
        s.home.name = "Harbourside";
        s.away.id = "2";
        s.away.name = "Millbrook";
        s.state = phase == MatchEnd.OVER ? "post" : "in";
        s.phase = phase;
        s.status = phase == MatchEnd.OVER ? "STATUS_FULL_TIME" : "STATUS_IN_PROGRESS";
        s.period = 1;
        s.events.addAll(events);
        for (MatchFeed.Event e : events) {
            if (!e.goal()) continue;
            if (e.side == MatchFeed.HOME) s.homeScore++;
            else s.awayScore++;
            s.period = Math.max(s.period, e.period);
        }
        if (possession != null) s.stats.put("possessionPct", new String[]{possession, "x"});
        return s;
    }

    static MatchFeed.Summary game(MatchFeed.Event... events) {
        return game("eng.1", Arrays.asList(events), null, MatchEnd.PLAYING);
    }

    static PictureSync sync(long delayMs) {
        PictureSync p = new PictureSync();
        p.delay(delayMs);
        return p;
    }

    @Test public void anEventWaitsUntilThePictureGetsThere() {
        PictureSync p = sync(40 * S);
        MatchFeed.Event ko = kickoff();
        p.read(game(ko), K + 25 * S);
        long g = K + 600 * S;
        p.read(game(ko), g + 10 * S);
        MatchFeed.Event goal = ev("goal1", MatchFeed.GOAL, 1, 600, g, MatchFeed.HOME);
        p.read(game(ko, goal), g + 22 * S);
        // the feed has it 1-0 from g + 22 s; the picture 40 s after that
        assertEquals(0, p.at(g + 22 * S).home);
        assertEquals(0, p.at(g + 61_999).home);
        assertTrue(p.at(g + 61_999).lines.isEmpty());
        PictureSync.Shown now = p.at(g + 62 * S);
        assertEquals(1, now.home);
        assertEquals("goal1", now.lines.get(0).e.id);
        assertEquals(1, now.lines.get(0).home);
        // the lag learned: when it was read against when it happened
        assertTrue(p.lagLearned());
        assertEquals(22 * S, p.lag());
    }

    @Test public void withAWallClockAnEventComesAsSoonAsTheLearnedLagSaysNeverAfterTheScoreboard() {
        PictureSync p = sync(30 * S);
        MatchFeed.Event ko = kickoff();
        p.read(game(ko), K + 5 * S);
        // two events teach a lag of 20 s (each read 20 s after it happened)
        MatchFeed.Event y1 = ev("y1", MatchFeed.YELLOW, 1, 300, K + 300 * S, MatchFeed.AWAY);
        p.read(game(ko), K + 312 * S);
        p.read(game(ko, y1), K + 320 * S);
        MatchFeed.Event y2 = ev("y2", MatchFeed.YELLOW, 1, 400, K + 400 * S, MatchFeed.HOME);
        p.read(game(ko, y1), K + 412 * S);
        p.read(game(ko, y1, y2), K + 420 * S);
        assertEquals(20 * S, p.lag());
        // a goal read late (the reads stopped a while): its moment plus the lag plus the delay, not when it was read
        long g = K + 600 * S;
        p.read(game(ko, y1, y2), g + 20 * S);
        MatchFeed.Event goal = ev("g", MatchFeed.GOAL, 1, 600, g, MatchFeed.AWAY);
        p.read(game(ko, y1, y2, goal), g + 31 * S);
        assertEquals(0, p.at(g + 49_999).away);
        assertEquals(1, p.at(g + 50 * S).away);
        // an event with no wall clock: when it was read plus the delay, as the scoreboard does
        MatchFeed.Event sub = ev("s", MatchFeed.SUB, 1, 700, 0, MatchFeed.HOME);
        p.read(game(ko, y1, y2, goal, sub), K + 730 * S);
        assertEquals(3, p.at(K + 759_999).lines.size());
        assertEquals(4, p.at(K + 760 * S).lines.size());
    }

    @Test public void theStatsAreHeldForTheDelayAndNeverAheadOfTheScore() {
        PictureSync p = sync(60 * S);
        long t = K + 1000 * S;
        MatchFeed.Event ko = kickoff();
        p.read(game("eng.1", List.of(ko), "50", MatchEnd.PLAYING), t);
        PictureSync.Shown first = p.at(t + 59 * S);
        assertNull(first.stats);
        assertEquals(1000, first.statsInMs);
        p.read(game("eng.1", List.of(ko), "55", MatchEnd.PLAYING), t + 12 * S);
        p.read(game("eng.1", List.of(ko), "60", MatchEnd.PLAYING), t + 24 * S);
        assertEquals("50", p.at(t + 60 * S).stats.get("possessionPct")[0]);
        assertEquals("50", p.at(t + 71 * S).stats.get("possessionPct")[0]);
        assertEquals("55", p.at(t + 72 * S).stats.get("possessionPct")[0]);
        // the scores have a goal before the events do: that read's stats wait for the goal on the picture
        MatchFeed.Summary scored = game("eng.1", List.of(ko), "70", MatchEnd.PLAYING);
        scored.homeScore = 1;
        p.read(scored, t + 36 * S);
        MatchFeed.Event goal = ev("g", MatchFeed.GOAL, 1, 1010, t + 20 * S, MatchFeed.HOME);
        p.read(game("eng.1", List.of(ko, goal), "75", MatchEnd.PLAYING), t + 48 * S);
        PictureSync.Shown before = p.at(t + 96 * S);
        assertEquals(0, before.home);
        assertEquals("60", before.stats.get("possessionPct")[0]);
        PictureSync.Shown after = p.at(t + 108 * S);
        assertEquals(1, after.home);
        assertEquals("75", after.stats.get("possessionPct")[0]);
    }

    @Test public void theClockRunsFromKickOffAndStandsStillAtHalfTimeAndFullTime() {
        PictureSync p = sync(0);
        MatchFeed.Event ko = kickoff();
        List<MatchFeed.Event> evs = new ArrayList<>(List.of(ko));
        MatchFeed.Summary first = game("eng.1", evs, null, MatchEnd.PLAYING);
        first.added[0] = 5;
        first.added[1] = 4;
        p.read(first, K + 5 * S);
        // no lag learned yet: the feed's usual 30 s
        assertEquals(PictureSync.DEFAULT_LAG_MS, p.lag());
        assertEquals("10:00", p.at(K + 630 * S).clock);
        assertEquals("10:00", p.at(K + 630_500).clock);
        assertEquals("10:01", p.at(K + 631 * S).clock);
        assertEquals("", p.at(K + 631 * S).added);
        // into the minutes added: the clock goes on past 45:00, with the +5 beside it once it is
        assertEquals("", p.at(K + 2729 * S).added);
        assertEquals("+5", p.at(K + 2730 * S).added);
        // half time at 50:00 on the wall clock, read 20 s later
        long h = K + 3000 * S;
        MatchFeed.Summary r = game("eng.1", evs, null, MatchEnd.PLAYING);
        r.added[0] = 5;
        r.added[1] = 4;
        p.read(r, h + 8 * S);
        PictureSync.Shown running = p.at(h + 19 * S);
        assertEquals(PictureSync.PLAY, running.phase);
        assertEquals("49:49", running.clock);
        evs.add(ev("ht", MatchFeed.END, 1, 2700, h, MatchFeed.NONE));
        MatchFeed.Summary ht = game("eng.1", evs, null, MatchEnd.BREAK);
        ht.added[0] = 5;
        ht.added[1] = 4;
        p.read(ht, h + 20 * S);
        PictureSync.Shown at = p.at(h + 20 * S);
        assertEquals(PictureSync.BREAK, at.phase);
        assertEquals("HT", at.clock);
        assertEquals(-1, at.secs, 0);
        assertEquals("HT", p.at(h + 900 * S).clock);
        // the second half from 45:00, as the picture starts it
        long s2 = K + 3900 * S;
        evs.add(ev("s2", MatchFeed.START, 2, 2700, s2, MatchFeed.NONE));
        MatchFeed.Summary second = game("eng.1", evs, null, MatchEnd.PLAYING);
        second.added[0] = 5;
        second.added[1] = 4;
        p.read(second, s2 + 20 * S);
        assertEquals("HT", p.at(s2 + 19_999).clock);
        assertEquals("45:00", p.at(s2 + 20 * S).clock);
        assertEquals("46:05", p.at(s2 + 85 * S).clock);
        assertEquals(2, p.at(s2 + 85 * S).period);
        // full time at 95:00: a league game's second half ends it, though the feed's status still says in play
        long e = s2 + 3000 * S;
        PictureSync.Shown late = p.at(e + 19 * S);
        assertEquals("94:59", late.clock);
        assertEquals("+4", late.added);
        evs.add(ev("ft", MatchFeed.END, 2, 5400, e, MatchFeed.NONE));
        MatchFeed.Summary end = game("eng.1", evs, null, MatchEnd.PLAYING);
        end.added[1] = 4;
        p.read(end, e + 20 * S);
        PictureSync.Shown ft = p.at(e + 20 * S);
        assertEquals(PictureSync.OVER, ft.phase);
        assertEquals("FT", ft.clock);
        assertEquals("FT", p.at(e + 3600 * S).clock);
    }

    @Test public void aCupGamesSecondHalfEndIsABreakUntilTheFeedSaysItIsOver() {
        PictureSync p = sync(0);
        List<MatchFeed.Event> evs = List.of(kickoff(), ev("s2", MatchFeed.START, 2, 2700, K + 3900 * S, MatchFeed.NONE),
                ev("e2", MatchFeed.END, 2, 5400, K + 6800 * S, MatchFeed.NONE));
        p.read(game("uefa.champions", evs, null, MatchEnd.BREAK), K + 6800 * S);
        assertEquals("ET", p.at(K + 6900 * S).clock);
        p.read(game("uefa.champions", evs, null, MatchEnd.OVER), K + 6812 * S);
        assertEquals("FT", p.at(K + 6900 * S).clock);
    }

    @Test public void theClockIsHeldAtMatchEndsCapWhenNoSourceEndsTheHalf() {
        PictureSync p = sync(0);
        p.read(game(kickoff()), K + 5 * S);
        PictureSync.Shown way = p.at(K + 9000 * S);
        assertEquals(MatchEnd.capSecs(1, 0), (long) way.secs);
    }

    @Test public void theNudgeMovesTheDelayInFiveSecondStepsAndKeepsWhatWasShown() {
        assertEquals(43_000, PictureSync.nudged(38_000, 1));
        assertEquals(33_000, PictureSync.nudged(38_400, -1));
        assertEquals(0, PictureSync.nudged(2_000, -1));
        assertEquals(PictureSync.MAX_DELAY_MS, PictureSync.nudged(178_000, 1));
        assertEquals(28_000, PictureSync.nudged(38_000, -2));
        assertEquals("Synced to picture · -38 s", PictureSync.words(38_000, false));
        assertEquals("Synced to picture · live", PictureSync.words(0, false));
        assertEquals("Synced to the channel's clock · -41 s", PictureSync.words(40_600, true));

        PictureSync p = sync(60 * S);
        MatchFeed.Event ko = kickoff();
        p.read(game(ko), K + 5 * S);
        MatchFeed.Event goal = ev("g", MatchFeed.GOAL, 1, 100, 0, MatchFeed.HOME);
        p.read(game(ko, goal), K + 200 * S);
        assertEquals(0, p.at(K + 240 * S).home);
        // sooner: the picture is nearer the feed than set, so the goal is on it already
        assertEquals(35 * S, p.nudge(-5));
        assertEquals(1, p.at(K + 240 * S).home);
        // later again: what the picture has shown stays shown, nothing flickers
        assertEquals(60 * S, p.nudge(5));
        assertEquals(1, p.at(K + 241 * S).home);
        assertEquals(60 * S, p.delay());
    }

    @Test public void aGoalTakenBackGoesAsThePictureReachesTheDecision() {
        PictureSync p = sync(45 * S);
        MatchFeed.Event ko = kickoff();
        p.read(game(ko), K + 5 * S);
        MatchFeed.Event goal = ev("g", MatchFeed.GOAL, 1, 500, 0, MatchFeed.AWAY);
        p.read(game(ko, goal), K + 520 * S);
        assertEquals(1, p.at(K + 565 * S).away);
        p.read(game(ko), K + 580 * S); // VAR: gone from the feed
        assertEquals(1, p.at(K + 624 * S).away);
        PictureSync.Shown after = p.at(K + 625 * S);
        assertEquals(0, after.away);
        assertTrue(after.lines.isEmpty());
        // one ruled out after the feed had it but before the picture got to it: on the picture the ball goes in, then VAR
        MatchFeed.Event other = ev("g2", MatchFeed.GOAL, 1, 700, 0, MatchFeed.HOME);
        p.read(game(ko, other), K + 720 * S);
        p.read(game(ko), K + 732 * S);
        for (long t = K + 720 * S; t < K + 765 * S; t += S) assertEquals(0, p.at(t).home);
        assertEquals(1, p.at(K + 765 * S).home);
        assertEquals(0, p.at(K + 777 * S).home);
        assertFalse(p.ids().contains("g2"));
    }

    @Test public void nothingIsEverShownBeforeThePictureShowsIt() {
        // the feed has each event 17 s after it happens, read every 12 s; the picture shows it 45 s after the feed has it
        final long lag = 17 * S, delay = 45 * S, every = 12 * S;
        PictureSync p = sync(delay);
        List<MatchFeed.Event> all = new ArrayList<>();
        all.add(kickoff());
        int[] minutes = {3, 11, 12, 27, 33, 40, 44};
        String[] kinds = {MatchFeed.GOAL, MatchFeed.YELLOW, MatchFeed.GOAL, MatchFeed.SUB, MatchFeed.OWN_GOAL, MatchFeed.GOAL, MatchFeed.RED};
        for (int i = 0; i < minutes.length; i++) {
            long secs = minutes[i] * 60L + 7 * i;
            all.add(ev("e" + i, kinds[i], 1, secs, K + secs * S, i % 2 == 0 ? MatchFeed.HOME : MatchFeed.AWAY));
        }
        long first = K + 3 * S;
        int read = 0;
        for (long now = first; now < K + 3600 * S; now += 250) {
            if (now >= first + read * every) {
                long at = first + read * every;
                List<MatchFeed.Event> got = new ArrayList<>();
                for (MatchFeed.Event e : all) if (e.wall + lag <= at) got.add(e);
                // the stats say which read they came in (seconds)
                MatchFeed.Summary sum = game("eng.1", got, String.valueOf(at / S), MatchEnd.PLAYING);
                if (got.isEmpty()) sum.state = "pre"; // before kick-off as the feed has it
                p.read(sum, at);
                read++;
            }
            PictureSync.Shown s = p.at(now);
            int truthHome = 0, truthAway = 0;
            for (MatchFeed.Event e : all) {
                if (!e.goal() || e.wall + lag + delay > now) continue;
                if (e.side == MatchFeed.HOME) truthHome++;
                else truthAway++;
            }
            assertTrue("home ahead at " + (now - K), s.home <= truthHome);
            assertTrue("away ahead at " + (now - K), s.away <= truthAway);
            for (PictureSync.Line l : s.lines) assertTrue(l.e.id + " early", l.e.wall + lag + delay <= now);
            if (s.stats != null) assertTrue("stats early", Long.parseLong(s.stats.get("possessionPct")[0]) * S + delay <= now);
            long picture = now - delay - lag;
            if (picture > K && s.phase == PictureSync.PLAY) assertTrue("clock ahead at " + (now - K), s.secs <= (picture - K) / 1000.0 + 0.001);
        }
        PictureSync.Shown end = p.at(K + 3600 * S);
        assertEquals(minutes.length, end.lines.size());
        assertEquals(3, end.home);
        assertEquals(1, end.away);
    }

    @Test public void theScoresReadIsShownOnlyLongPastTheDelayWhenTheEventsMissAGoal() {
        PictureSync p = sync(40 * S);
        MatchFeed.Event ko = kickoff();
        p.read(game(ko), K + 5 * S);
        MatchFeed.Summary s = game(ko);
        s.homeScore = 1;
        p.read(s, K + 100 * S);
        assertEquals(0, p.at(K + 169_999).home);
        assertEquals(1, p.at(K + 170 * S).home);
    }

    @Test public void theChannelsOwnClockSetsThePicturesMoment() {
        PictureSync p = sync(60 * S);
        MatchFeed.Event ko = kickoff();
        MatchFeed.Event goal = ev("g", MatchFeed.GOAL, 1, 600, K + 600 * S, MatchFeed.HOME);
        p.read(game(ko), K + 5 * S);
        p.read(game(ko, goal), K + 620 * S);
        long now = K + 640 * S;
        // the picture shows 09:59 on its own clock: the goal at 10:00 is not on it yet, whatever the delay says
        p.pictureClock(1, 599, false, now);
        PictureSync.Shown s = p.at(now);
        assertTrue(s.exact);
        assertEquals(0, s.home);
        assertEquals("09:59", s.clock);
        assertEquals(1, p.at(now + 1000).home);
        assertEquals("10:00", p.at(now + 1000).clock);
        // a clock read too long ago (or standing still) no longer sets it
        assertFalse(p.exact(now + PictureSync.CLOCK_FRESH_MS + 1));
        p.pictureClock(1, 599, true, now);
        assertFalse(p.exact(now));
    }

    @Test public void anotherGameStartsAfresh() {
        PictureSync p = sync(10 * S);
        p.read(game(kickoff(), ev("g", MatchFeed.GOAL, 1, 60, 0, MatchFeed.HOME)), K + 70 * S);
        assertEquals(1, p.at(K + 80 * S).home);
        MatchFeed.Summary other = game(kickoff());
        other.gameId = "g2";
        p.read(other, K + 90 * S);
        assertEquals("g2", p.game());
        assertEquals(0, p.at(K + 200 * S).home);
        assertEquals(10 * S, p.delay());
    }

    @Test public void theClockIsDrawnOnceASecondAsItTurnsNotEveryFrame() {
        assertEquals(MatchCentre.TICK_MS, MatchCentre.nextTick(null));
        PictureSync.Shown s = new PictureSync.Shown();
        assertEquals(MatchCentre.TICK_MS, MatchCentre.nextTick(s)); // standing (half time, before kick-off)
        s.secs = 600.25;
        assertEquals(755, MatchCentre.nextTick(s));
        s.secs = 600.999;
        assertEquals(50, MatchCentre.nextTick(s));
        s.secs = 601.0;
        assertEquals(MatchCentre.TICK_MS, MatchCentre.nextTick(s));
    }
}
