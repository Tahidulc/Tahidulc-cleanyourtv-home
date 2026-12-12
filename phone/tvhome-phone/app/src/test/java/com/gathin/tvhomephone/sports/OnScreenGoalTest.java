package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;

/**
 * A goal reaches the phone's board (OnScreen), from ESPN's real reads of a Premier League game (12 Dec 2026, the away
 * side scoring in the 20th minute; espn_scoreboard_mnc_che.json, names and crests left out): after the picture's delay
 * from the scores alone; at once when the channel's scoreboard shows it; and, whatever the channel's scoreboard is read
 * as, no later than OnScreen.OVERDUE_MS past the delay once the scores have had it, unless the scores take it back.
 */
public class OnScreenGoalTest {
    private static final long DELAY = 45_000L;

    private static JSONObject fixture() throws Exception {
        try (InputStream in = OnScreenGoalTest.class.getClassLoader().getResourceAsStream("espn_scoreboard_mnc_che.json")) {
            return new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Game read(String which) throws Exception {
        Game g = Espn.parse(fixture().getJSONObject(which), ZoneId.of("UTC"));
        assertNotNull(g);
        return g;
    }

    /** When ESPN's data had the goal (ms). */
    private static long goalAt() throws Exception {
        return Instant.parse(fixture().getString("goalLoggedAt")).toEpochMilli();
    }

    /** The scores read every 15 s from a minute before the goal: 0-0 until it came, then 0-1. */
    private static void reads(OnScreen s, long from, long to, Game before, Game goal, long goalAt) {
        for (long t = from; t <= to; t += 15_000L) s.add(t < goalAt ? before : goal, t);
    }

    @Test public void theRealReadsParse() throws Exception {
        Game before = read("before"), goal = read("goal"), later = read("later");
        assertEquals("401878742", goal.id);
        assertEquals(Game.LIVE, goal.state);
        assertEquals(0, before.awayScore);
        assertEquals(1, goal.awayScore);
        assertEquals(0, goal.homeScore);
        assertEquals(1, later.awayScore);
        assertEquals(1, goal.goals.size());
        assertEquals("away", goal.goals.get(0)[3]);
    }

    /** No channel's scoreboard read: the goal comes on the board as the picture's delay reaches the read that had it. */
    @Test public void theGoalShowsAfterThePicturesDelay() throws Exception {
        Game before = read("before"), goal = read("goal");
        long g = goalAt(), first = g - 60_000L, seen = first + 75_000L;
        OnScreen s = new OnScreen();
        s.behind(DELAY);
        reads(s, first, g + 120_000L, before, goal, seen);
        assertEquals(0, s.game(seen + DELAY - 5000).awayScore);
        assertEquals(1, s.game(seen + DELAY).awayScore);
        assertEquals(1, s.game(seen + DELAY + 60_000L).awayScore);
    }

    /** The channel's scoreboard shows the goal: on the board at once, before the delay. */
    @Test public void theChannelShowingTheGoalPutsItUpAtOnce() throws Exception {
        Game before = read("before"), goal = read("goal");
        long g = goalAt(), first = g - 60_000L, seen = first + 75_000L;
        OnScreen s = new OnScreen();
        s.behind(DELAY);
        reads(s, first, seen, before, goal, seen);
        s.screenScore(0, 0, seen + 1000);
        assertEquals(0, s.game(seen + 1000).awayScore);
        s.screenScore(0, 1, seen + 20_000L);
        assertEquals(1, s.game(seen + 20_000L).awayScore);
    }

    /**
     * The channel's scoreboard read as 0-0 on and on after the goal (its score misread, the read stuck on the wrong part
     * of the picture): before, the board held 0-0 for as long as it was read so. Now the scores' goal, past the delay,
     * comes on the board no more than OVERDUE_MS later, never before the delay.
     */
    @Test public void aChannelReadStuckOnTheOldScoreGivesWay() throws Exception {
        Game before = read("before"), goal = read("goal");
        long g = goalAt(), first = g - 60_000L, seen = first + 75_000L;
        OnScreen s = new OnScreen();
        s.behind(DELAY);
        long shownAt = -1;
        for (long t = first; t <= seen + 10 * 60_000L; t += 1000) {
            if ((t - first) % 15_000L == 0) s.add(t < seen ? before : goal, t);
            if ((t - first) % 2000L == 0) s.screenScore(0, 0, t);
            int away = s.game(t).awayScore;
            if (t < seen + DELAY) assertEquals("never before the picture's delay", 0, away);
            if (away == 1 && shownAt < 0) shownAt = t;
            if (shownAt > 0) assertEquals("once up it stays", 1, away);
        }
        assertEquals("up once it is OVERDUE_MS past the delay", seen + DELAY + OnScreen.OVERDUE_MS, shownAt);
    }

    /** A goal the scores take back (ruled out) is not forced on the board by the rule above. */
    @Test public void aGoalTheScoresTakeBackIsNotForced() throws Exception {
        Game before = read("before"), goal = read("goal");
        long g = goalAt(), first = g - 60_000L, seen = first + 75_000L, back = seen + 30_000L;
        OnScreen s = new OnScreen();
        s.behind(DELAY);
        for (long t = first; t <= seen + 5 * 60_000L; t += 1000) {
            if ((t - first) % 15_000L == 0) s.add(t >= seen && t < back ? goal : before, t);
            if ((t - first) % 2000L == 0) s.screenScore(0, 0, t);
            assertEquals(0, s.game(t).awayScore);
        }
    }

    /** A delay set far too long (the most a channel can be set) still lets the goal through within that and OVERDUE_MS. */
    @Test public void theLongestDelayStillLetsItThrough() throws Exception {
        Game before = read("before"), goal = read("goal");
        long g = goalAt(), first = g - 60_000L, seen = first + 75_000L;
        OnScreen s = new OnScreen();
        s.behind(OnScreen.OVERDUE_DELAY_MS + 60_000L);
        for (long t = first; t <= seen + 8 * 60_000L; t += 1000) {
            if ((t - first) % 15_000L == 0) s.add(t < seen ? before : goal, t);
            if ((t - first) % 2000L == 0) s.screenScore(0, 0, t);
        }
        long by = seen + OnScreen.OVERDUE_DELAY_MS + OnScreen.OVERDUE_MS;
        assertEquals(1, s.game(by).awayScore);
    }
}
