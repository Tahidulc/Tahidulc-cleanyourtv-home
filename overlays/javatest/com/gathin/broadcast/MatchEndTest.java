package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/**
 * Full time on the boards (MatchEnd, with Whistle): what each source's status says, the fast reads near the end of a
 * game, the clock's cap when no source says it is over, and extra time never taken for full time. Made-up games.
 */
public class MatchEndTest {
    private static final String G = "g1";
    private static final long T0 = 1_000_000_000L;

    @Test public void espnsFinishedStatusesAreOver() {
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_FULL_TIME", "post", true, "FT"));
        // The same names still "in" (or completed without them) are over too, never counted on as play.
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_FULL_TIME", "in", false, "90'+5'"));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_FINAL", "in", false, ""));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_FINAL_AET", "in", false, "AET"));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_FINAL_PEN", "in", false, "FT-Pens"));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_IN_PROGRESS", "in", true, "90'+4'"));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_IN_PROGRESS", "in", false, "FT"));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("", "post", false, ""));
        assertEquals(MatchEnd.OVER, MatchEnd.espn("STATUS_ABANDONED", "in", false, ""));
    }

    @Test public void espnsPlayAndBreaksAreNotOver() {
        assertEquals(MatchEnd.PLAYING, MatchEnd.espn("STATUS_SECOND_HALF", "in", false, "90'+4'"));
        assertEquals(MatchEnd.PLAYING, MatchEnd.espn("STATUS_IN_PROGRESS", "in", false, "45'+2'"));
        assertEquals(MatchEnd.PLAYING, MatchEnd.espn("STATUS_SCHEDULED", "pre", false, "Scheduled"));
        assertEquals(MatchEnd.BREAK, MatchEnd.espn("STATUS_HALFTIME", "in", false, "HT"));
        assertEquals(MatchEnd.BREAK, MatchEnd.espn("STATUS_IN_PROGRESS", "in", false, "HT"));
        // Extra time: the end of normal time (90') and of extra time before a shootout are breaks, never full time.
        assertEquals(MatchEnd.BREAK, MatchEnd.espn("STATUS_END_OF_REGULATION", "in", false, "90'+5'"));
        assertEquals(MatchEnd.BREAK, MatchEnd.espn("STATUS_END_OF_EXTRATIME", "in", false, "120'+2'"));
        assertEquals(MatchEnd.BREAK, MatchEnd.espn("STATUS_HALFTIME_ET", "in", false, "HT"));
        // A shootout under way is play, even with "PEN" in its words.
        assertEquals(MatchEnd.PLAYING, MatchEnd.espn("STATUS_SHOOTOUT", "in", false, "PEN"));
    }

    @Test public void wordsForTheEnd() {
        for (String w : new String[]{"FT", "ft", "Full time", "FULL-TIME", "AET", "PEN", "Pens", "FT-Pens", "Final", "post", "Finished"}) {
            assertEquals(w, MatchEnd.OVER, MatchEnd.words(w));
        }
        assertEquals(MatchEnd.BREAK, MatchEnd.words("HT"));
        assertEquals(MatchEnd.BREAK, MatchEnd.words("Half Time"));
        for (String w : new String[]{"90'+4'", "LIVE", "", null, "67'", "ET"}) assertEquals(String.valueOf(w), MatchEnd.PLAYING, MatchEnd.words(w));
    }

    @Test public void fotmobsFinished() throws Exception {
        assertTrue(MatchEnd.fotmobOver(true, "", ""));
        assertTrue(MatchEnd.fotmobOver(false, "FT", "Full-Time"));
        assertTrue(MatchEnd.fotmobOver(false, "AET", ""));
        assertTrue(MatchEnd.fotmobOver(false, "", "After penalties"));
        assertFalse(MatchEnd.fotmobOver(false, "HT", "Half-Time"));
        assertFalse(MatchEnd.fotmobOver(false, "", ""));
        assertFalse(MatchEnd.fotmobOver(false, null, null));
        // FotMob's status with its reason FT but finished not yet set: over (the second half), not a break.
        JSONObject ft = new JSONObject().put("header", new JSONObject().put("status", new JSONObject().put("finished", false)
                .put("reason", new JSONObject().put("short", "FT").put("long", "Full-Time"))
                .put("halfs", new JSONObject().put("firstHalfStarted", "24.11.2026 20:00:00").put("firstHalfEnded", "24.11.2026 20:47:00")
                        .put("secondHalfStarted", "24.11.2026 21:02:00").put("secondHalfEnded", ""))));
        Whistle.Status s = Whistle.fotmobStatus(ft);
        assertEquals(Whistle.AT_END, s.phase);
        assertEquals(2, s.period);
        // The end of normal time before extra time (the second half ended, not finished, no FT): a break, not full time.
        JSONObject et = new JSONObject().put("header", new JSONObject().put("status", new JSONObject().put("finished", false)
                .put("reason", new JSONObject().put("short", "").put("long", ""))
                .put("halfs", new JSONObject().put("firstHalfStarted", "24.11.2026 20:00:00").put("firstHalfEnded", "24.11.2026 20:47:00")
                        .put("secondHalfStarted", "24.11.2026 21:02:00").put("secondHalfEnded", "24.11.2026 21:51:00"))));
        Whistle.Status b = Whistle.fotmobStatus(et);
        assertEquals(Whistle.AT_BREAK, b.phase);
        assertEquals(2, b.period);
    }

    @Test public void readFastFromTheEightyFifthMinuteThroughAddedTime() {
        assertFalse(MatchEnd.nearEnd(2, 84 * 60 + 59, 4));
        assertTrue(MatchEnd.nearEnd(2, 85 * 60, 4));
        assertTrue(MatchEnd.nearEnd(2, 93 * 60, 4));
        assertTrue(MatchEnd.nearEnd(2, 99 * 60, 4));
        // well past the cap (90 + 4 + 6) and ten more: no source will ever say, read as usual again
        assertFalse(MatchEnd.nearEnd(2, 110 * 60, 4));
        // the first half and extra time's first are not full time's
        assertFalse(MatchEnd.nearEnd(1, 44 * 60, 2));
        assertFalse(MatchEnd.nearEnd(3, 104 * 60, 1));
        // extra time's second half from 115:00
        assertTrue(MatchEnd.nearEnd(4, 115 * 60, 2));
        assertFalse(MatchEnd.nearEnd(4, 112 * 60, 2));
        // no period given: by the clock
        assertTrue(MatchEnd.nearEnd(0, 88 * 60, -1));
        assertFalse(MatchEnd.nearEnd(2, -1, 4));
        assertEquals(10_000L, MatchEnd.every(20_000L, MatchEnd.FAST_POLL_MS, 2, 87 * 60, 3));
        assertEquals(20_000L, MatchEnd.every(20_000L, MatchEnd.FAST_POLL_MS, 2, 60 * 60, 3));
        // never slower than usual
        assertEquals(8_000L, MatchEnd.every(8_000L, MatchEnd.FAST_POLL_MS, 2, 87 * 60, 3));
    }

    @Test public void theClockStopsAtItsCapWithNoWordFromAnySource() {
        // 90 + 4 announced: the clock counts on to 100:00, never past it
        assertEquals(100 * 60, MatchEnd.capSecs(2, 4));
        assertFalse(MatchEnd.stalled(2, 99 * 60 + 59, 4));
        assertTrue(MatchEnd.stalled(2, 100 * 60, 4));
        // nothing announced: 96:00
        assertEquals(96 * 60, MatchEnd.capSecs(2, -1));
        assertTrue(MatchEnd.stalled(2, 96 * 60 + 1, 0));
        // extra time: 120 + 2 + 6
        assertEquals(128 * 60, MatchEnd.capSecs(4, 2));
        assertFalse(MatchEnd.stalled(4, 127 * 60, 2));
        // the first half too: 45 + 3 + 6
        assertTrue(MatchEnd.stalled(1, 54 * 60, 3));
        // it stands at the last minute a source gave, between the half's end and the cap
        assertEquals(93 * 60, MatchEnd.frozen(2, 93 * 60, 4), 0.001);
        assertEquals(90 * 60, MatchEnd.frozen(2, 80 * 60, 4), 0.001);
        assertEquals(100 * 60, MatchEnd.frozen(2, 120 * 60, 4), 0.001);
        assertFalse(MatchEnd.stalled(0, 200 * 60, 4));
    }

    /**
     * Full time held to the picture: ESPN's flip comes 30 s after the whistle, the picture 50 s behind the game. The board's
     * clock (the picture's) shows FT once the flip is as far behind as the stream is, never before.
     */
    @Test public void fullTimeWaitsForThePicturesDelayAndThenHolds() {
        Whistle w = new Whistle();
        long end = 5400 + 4 * 60 + 20, delay = 50_000L;
        w.added(G, 2, 4);
        long first = -1;
        for (long wall = T0 + 5300_000L; wall <= T0 + 5900_000L; wall += 1000) {
            long real = (wall - T0) / 1000;
            if (real % 10 == 0) {
                if (real < end + 30) w.data(wall, G, 2, Whistle.IN_PLAY, Math.min(real / 60 * 60, 5400));
                else w.data(wall, G, 2, Whistle.AT_END, 5400);
            }
            long board = (wall - delay - T0) / 1000;
            int to = w.over(wall, G, 2, board, delay, false);
            if (to == Whistle.FT && first < 0) first = wall;
            if (first > 0) assertEquals("FT holds", Whistle.FT, to);
        }
        long flipOnPicture = T0 + (end + 30) * 1000 + delay;
        assertTrue(first > 0);
        assertTrue("FT " + (first - flipOnPicture) + " ms from the flip on the picture", Math.abs(first - flipOnPicture) <= 10_000L);
        assertTrue("never before the whistle on the picture", first >= T0 + end * 1000 + delay);
    }
}
