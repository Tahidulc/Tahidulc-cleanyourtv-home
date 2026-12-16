package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * The look-ahead's sums: how far behind its live edge a channel plays, from its playlist's window and the player's
 * buffer (up to 25 s, two segments clear of the window's start, on only when its segments are read 14 s before they
 * show); when an intro starts for a break seen ahead (ending as the break shows, or left to the picture's own watch
 * when told too late); where a moment on the player's clock shows; a "break" back too soon; the scoreboard's extra wait
 * as the first frame measures it; the segments by their keys; and the games that make a channel worth it.
 */
public class LookAheadTest {
    /** The live buffer's least and most as Settings have it (PlayerPrefs.bufferMs, live, Normal). */
    private static final long LEAST = 15_000L, MOST = 50_000L;
    /** BreakIntros' intro: its length, its lead (the sound's dip) and the spare it needs. */
    private static final long LEN = 10_000L, LEAD = 600L, SPARE = 500L;

    /** A window's segment starts: each segMs long, the window windowMs. */
    private static long[] starts(long windowMs, long segMs) {
        long[] s = new long[(int) (windowMs / segMs)];
        for (int i = 0; i < s.length; i++) s[i] = i * segMs;
        return s;
    }

    // ---- how far behind ----------------------------------------------------------------------------------------------------

    @Test public void aMinuteOfSixSecondSegmentsPlays24SecondsBehind() {
        // the player would start 18 s behind (three segments): moved back to 24 s, on a segment's start
        LookAhead.Choice c = LookAhead.choose(60_000, 6_000, starts(60_000, 6_000), 42_000, LEAST, MOST);
        assertTrue(c.on);
        assertEquals(36_000, c.seekMs);
        assertEquals(24_000, c.behindMs);
        assertEquals(18_000, c.aheadMs);
        assertEquals(6_000, c.extraMs);
        assertEquals("playing 24.0 s behind the live edge (18.0 s without the look-ahead), the picture read at least 18.0 s"
                + " ahead", c.words);
    }

    @Test public void shortSegmentsGoAsFarBackAsTheWindowLets() {
        // 20 s of 2 s segments: two segments clear of its start, 16 s behind, read 14 s ahead
        LookAhead.Choice c = LookAhead.choose(20_000, 2_000, starts(20_000, 2_000), 14_000, LEAST, MOST);
        assertTrue(c.on);
        assertEquals(4_000, c.seekMs);
        assertEquals(16_000, c.behindMs);
        assertEquals(LookAhead.LEAST_MS, c.aheadMs);
        assertEquals(10_000, c.extraMs);
    }

    @Test public void neverMoreThan25SecondsBehind() {
        LookAhead.Choice c = LookAhead.choose(120_000, 4_000, starts(120_000, 4_000), 108_000, LEAST, MOST);
        assertTrue(c.on);
        assertEquals(96_000, c.seekMs);
        assertEquals(24_000, c.behindMs);
        assertTrue(c.behindMs <= LookAhead.MOST_MS);
        assertEquals(12_000, c.extraMs);
        assertEquals(20_000, c.aheadMs);
    }

    @Test public void aPlayerAlreadyFarEnoughBehindIsLeftWhereItStarts() {
        // 10 s segments: the player starts 30 s behind anyway, read 20 s ahead
        LookAhead.Choice c = LookAhead.choose(60_000, 10_000, starts(60_000, 10_000), 30_000, LEAST, MOST);
        assertTrue(c.on);
        assertEquals(-1, c.seekMs);
        assertEquals(0, c.extraMs);
        assertEquals(30_000, c.behindMs);
        assertEquals(20_000, c.aheadMs);
        assertEquals("playing 30.0 s behind the live edge, as the player would anyway, the picture read at least 20.0 s ahead",
                c.words);
    }

    @Test public void aWindowTooShortForFourteenSecondsIsNoLookAhead() {
        // 30 s of 6 s segments: two clear of the start leaves 18 s behind, 12 s ahead
        LookAhead.Choice c = LookAhead.choose(30_000, 6_000, starts(30_000, 6_000), 12_000, LEAST, MOST);
        assertFalse(c.on);
        assertEquals(-1, c.seekMs);
        assertEquals(0, c.extraMs);
        assertEquals(12_000, c.aheadMs);
        assertEquals("the window (30.0 s of 6.0 s segments) gives 12.0 s ahead of the picture at most: under 14 s, no"
                + " look-ahead", c.words);
    }

    @Test public void aBufferTooSmallIsNoLookAhead() {
        // the player loads no further than its buffer's most: 25 s of it leaves no room to go back
        LookAhead.Choice c = LookAhead.choose(60_000, 6_000, starts(60_000, 6_000), 42_000, 8_000, 25_000);
        assertFalse(c.on);
        assertEquals("the buffer (8.0 to 25.0 s) gives 12.0 s ahead of the picture at most: under 14 s, no look-ahead",
                c.words);
        // a minimal buffer, filled and let down to its least as the player plays
        c = LookAhead.choose(60_000, 6_000, starts(60_000, 6_000), 42_000, 2_000, 8_000);
        assertFalse(c.on);
        assertEquals("the buffer (2.0 to 8.0 s) gives 0.0 s ahead of the picture at most: under 14 s, no look-ahead",
                c.words);
    }

    @Test public void aWindowThatCantBeReadIsNoLookAhead() {
        String no = "the stream's window can't be read: no look-ahead";
        assertEquals(no, LookAhead.choose(0, 6_000, starts(60_000, 6_000), 42_000, LEAST, MOST).words);
        assertEquals(no, LookAhead.choose(60_000, 0, starts(60_000, 6_000), 42_000, LEAST, MOST).words);
        assertEquals(no, LookAhead.choose(60_000, 6_000, null, 42_000, LEAST, MOST).words);
        assertEquals(no, LookAhead.choose(60_000, 6_000, new long[0], 42_000, LEAST, MOST).words);
        assertEquals(no, LookAhead.choose(60_000, 6_000, starts(60_000, 6_000), 61_000, LEAST, MOST).words);
        assertFalse(LookAhead.choose(60_000, 6_000, null, 42_000, LEAST, MOST).on);
        assertFalse(LookAhead.off("why").on);
        assertEquals("why", LookAhead.off("why").words);
    }

    @Test public void theEarliestSegmentWithinHowFarBehind() {
        long[] s = starts(60_000, 6_000);
        assertEquals(36_000, LookAhead.earliest(60_000, 25_000, s));
        assertEquals(0, LookAhead.earliest(60_000, 60_000, s));
        // a later window, its segments the same distance from its end
        assertEquals(36_000, LookAhead.earliest(60_000, 24_000, s));
        assertEquals(-1, LookAhead.earliest(60_000, 3_000, s));
        assertEquals(-1, LookAhead.earliest(60_000, 25_000, null));
        assertEquals(36_000, LookAhead.earliest(60_000, 25_000, new long[]{54_000, 36_000, 30_000, 48_000}));
    }

    // ---- when the intro starts ------------------------------------------------------------------------------------------

    @Test public void anIntroEndsAsTheBreakShows() {
        long now = 1_800_000_000_000L, breakAt = now + 20_000;
        long at = LookAhead.introAt(breakAt, now, LEN, LEAD, SPARE);
        assertEquals(breakAt - LEN - LEAD, at);
        // its lead, then the whole intro: ending as the break reaches the screen
        assertEquals(breakAt, at + LEAD + LEN);
        // just warning enough
        assertEquals(now + SPARE, LookAhead.introAt(now + LEN + LEAD + SPARE, now, LEN, LEAD, SPARE));
    }

    @Test public void aBreakProvedTooLateForTheWholeIntroIsLeftToThePicture() {
        long now = 1_800_000_000_000L;
        assertEquals(-1, LookAhead.introAt(now + 11_000, now, LEN, LEAD, SPARE));
        assertEquals(-1, LookAhead.introAt(now + LEN + LEAD + SPARE - 1, now, LEN, LEAD, SPARE));
        assertEquals(-1, LookAhead.introAt(now - 2_000, now, LEN, LEAD, SPARE));
    }

    @Test public void whenAMomentOnThePlayersClockShows() {
        // the playhead at 80 s on the player's clock: its 100 s shows 20 s from now
        assertEquals(5_020_000L, LookAhead.wallAt(100_000, 80_000, 5_000_000L));
        assertEquals(4_990_000L, LookAhead.wallAt(70_000, 80_000, 5_000_000L));
    }

    @Test public void aBreakBackWithinHalfAMinuteWasNoAdBreak() {
        assertTrue(LookAhead.tooShort(100_000, 108_000));
        assertTrue(LookAhead.tooShort(100_000, 100_000 + LookAhead.SHORT_MS));
        assertFalse(LookAhead.tooShort(100_000, 100_001 + LookAhead.SHORT_MS));
        assertFalse(LookAhead.tooShort(100_000, 280_000));
        // no break seen, or a return from before it
        assertFalse(LookAhead.tooShort(-1, 5_000));
        assertFalse(LookAhead.tooShort(100_000, 90_000));
    }

    // ---- the scoreboard's wait ------------------------------------------------------------------------------------------

    @Test public void theScoreboardWaitsWhatTheFirstFrameMeasures() {
        // the player would have started at 142 s on its clock; the plan: 6 s further back
        assertEquals(6_000, LookAhead.started(142_000, 136_000, 6_000));
        // near enough the plan: the plan's figure
        assertEquals(6_000, LookAhead.started(142_000, 136_700, 6_000));
        // the picture started where the player would have: no extra wait
        assertEquals(0, LookAhead.started(142_000, 142_000, 6_000));
        // further back than planned: what was measured
        assertEquals(8_000, LookAhead.started(142_000, 134_000, 6_000));
        // nearer the edge than the player's own start: never less than none
        assertEquals(0, LookAhead.started(142_000, 150_000, 0));
    }

    // ---- the segments -------------------------------------------------------------------------------------------------------

    @Test public void aSegmentsKeyIsItsAddressAndWhereInItForAByteRange() {
        String u = "http://provider.invalid/live/1234/seg-0042.ts";
        assertEquals(u, LookAhead.key(u, 0, -1));
        assertEquals(u + "#0", LookAhead.key(u, 0, 188_000));
        assertEquals(u + "#376000", LookAhead.key(u, 376_000, 188_000));
        assertEquals(u + "#376000", LookAhead.key(u, 376_000, -1));
    }

    @Test public void theSegmentsKeptAreTheLatest() {
        LookAhead.Segments s = new LookAhead.Segments();
        for (int i = 0; i < LookAhead.Segments.KEEP + 4; i++) s.put("seg-" + i, 120_000L + i * 6_000L, 6_000);
        assertEquals(LookAhead.Segments.KEEP, s.size());
        assertEquals(Long.MIN_VALUE, s.at("seg-0"));
        assertEquals(-1, s.length("seg-3"));
        assertEquals(120_000L + 4 * 6_000L, s.at("seg-4"));
        long last = LookAhead.Segments.KEEP + 3;
        assertEquals(120_000L + last * 6_000L, s.at("seg-" + last));
        assertEquals(6_000, s.length("seg-" + last));
        // a refreshed playlist puts the same segment where it was
        s.put("seg-" + last, 120_000L + last * 6_000L, 6_000);
        assertEquals(LookAhead.Segments.KEEP, s.size());
        assertEquals(Long.MIN_VALUE, s.at(null));
        assertEquals(Long.MIN_VALUE, s.at("not in the playlist"));
        s.clear();
        assertEquals(0, s.size());
    }

    // ---- the games that make it worth it --------------------------------------------------------------------------------

    private static Game game(String id, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.state = state;
        g.kickoff = kickoff;
        return g;
    }

    @Test public void aGameNearNowFromItsBuildUpToItsFullTime() {
        long k = 1_800_000_000_000L, h = 3_600_000L;
        assertTrue(LookAhead.gameNear(k, k - 3 * h));
        assertFalse(LookAhead.gameNear(k, k - 3 * h - 1));
        assertTrue(LookAhead.gameNear(k, k));
        assertTrue(LookAhead.gameNear(k, k + 3 * h + 15 * 60_000L));
        assertFalse(LookAhead.gameNear(k, k + 3 * h + 15 * 60_000L + 1));
        assertFalse(LookAhead.gameNear(0, k));
        Game soon = game("1", Game.PRE, k + h), live = game("2", Game.LIVE, k - 4 * h), later = game("3", Game.PRE, k + 5 * h),
                over = game("4", Game.POST, k - 4 * h), noId = game(null, Game.LIVE, k);
        List<Game> near = LookAhead.near(Arrays.asList(soon, live, later, over, noId, null), k);
        assertEquals(Arrays.asList(soon, live), near);
        assertTrue(LookAhead.near(null, k).isEmpty());
    }
}
