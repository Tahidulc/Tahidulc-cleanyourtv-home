package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The red cards on the scoreboard: how many each side has had (a straight red, a second yellow, less one VAR takes back),
 * held until the picture shows them as the red card's pop-up is, and where they go beside the name. A made-up game,
 * Whitebrook v Riverside.
 */
public class RedCardsTest {
    /** An ESPN summary event: {minute, what, player, side, key}. */
    private static String[] ev(String minute, String what, String player, String side) {
        return new String[]{minute, what, player, side, minute + what + player};
    }

    private static List<String[]> events(String[]... e) {
        return new ArrayList<>(Arrays.asList(e));
    }

    @Test public void none() {
        assertArrayEquals(new int[]{0, 0}, RedCards.count(null));
        assertArrayEquals(new int[]{0, 0}, RedCards.count(Collections.<String[]>emptyList()));
        assertArrayEquals(new int[]{0, 0}, RedCards.count(events(
                ev("12'", "Goal", "Sam Hollis", "home"),
                ev("30'", "Yellow Card", "Ari Thomas", "away"))));
        assertEquals(-1, RedCards.latest(events(ev("30'", "Yellow Card", "Ari Thomas", "away"))));
    }

    @Test public void aStraightRed() {
        assertArrayEquals(new int[]{1, 0}, RedCards.count(events(ev("41'", "Red Card", "Sam Hollis", "home"))));
        assertTrue(RedCards.isRed("Red Card"));
        assertTrue(RedCards.isRed("red"));
        assertFalse(RedCards.isRed("Yellow Card"));
        assertFalse(RedCards.isRed("Goal"));
        assertFalse(RedCards.isRed(null));
    }

    @Test public void aSecondYellowIsARed() {
        assertTrue(RedCards.isRed("Second Yellow Card"));
        assertTrue(RedCards.isRed("Yellow-Red Card"));
        assertArrayEquals(new int[]{0, 1}, RedCards.count(events(
                ev("20'", "Yellow Card", "Ari Thomas", "away"),
                ev("67'", "Second Yellow Card", "Ari Thomas", "away"))));
    }

    @Test public void aPlayerIsSentOffOnce() {
        // a second yellow listed with its red card too: one player, one card
        assertArrayEquals(new int[]{0, 1}, RedCards.count(events(
                ev("20'", "Yellow Card", "Ari Thomas", "away"),
                ev("67'", "Second Yellow Card", "Ari Thomas", "away"),
                ev("67'", "Red Card", "Ari Thomas", "away"))));
    }

    @Test public void twoRedsForOneSide() {
        assertArrayEquals(new int[]{0, 2}, RedCards.count(events(
                ev("33'", "Red Card", "Ari Thomas", "away"),
                ev("78'", "Second Yellow Card", "Jo Pike", "away"))));
    }

    @Test public void oneForEachSide() {
        assertArrayEquals(new int[]{1, 1}, RedCards.count(events(
                ev("50'", "Red Card", "Sam Hollis", "home"),
                ev("71'", "Red Card", "Jo Pike", "away"))));
    }

    @Test public void moreThanThreeDrawnAsThreeAndMore() {
        assertEquals(0, RedCards.drawn(0));
        assertEquals(2, RedCards.drawn(2));
        assertEquals(3, RedCards.drawn(5));
        assertEquals("", RedCards.more(3));
        assertEquals("×5", RedCards.more(5));
    }

    @Test public void aRescindedRedComesOff() {
        assertTrue(RedCards.isTakenBack("VAR", "Red card overturned"));
        assertTrue(RedCards.isTakenBack("Red Card Rescinded", "Sam Hollis"));
        assertFalse(RedCards.isRed("Red card overturned"));
        assertFalse(RedCards.isTakenBack("Red Card", "Sam Hollis"));
        // the same player's red comes off, the other side's stays
        assertArrayEquals(new int[]{0, 1}, RedCards.count(events(
                ev("50'", "Red Card", "Sam Hollis", "home"),
                ev("52'", "Red Card", "Jo Pike", "away"),
                ev("54'", "Red Card Rescinded", "Sam Hollis", "home"))));
        // with no player named, that side's latest
        assertArrayEquals(new int[]{1, 0}, RedCards.count(events(
                ev("20'", "Red Card", "Sam Hollis", "home"),
                ev("60'", "Red Card", "Kit Lane", "home"),
                ev("62'", "Red card overturned by VAR", "", "home"))));
        assertEquals(AsSeen.minuteAt("62'"), RedCards.latest(events(
                ev("20'", "Red Card", "Sam Hollis", "home"),
                ev("62'", "Red card overturned by VAR", "", "home"))));
    }

    /** The picture lagS behind, its clock (known) at secs into the second half. */
    private static AsSeen.Picture pic(long now, int secs) {
        return AsSeen.picture(now, AsSeen.PLAY, 2, secs, true, 45_000L, 0, 0);
    }

    @Test public void heldUntilThePictureShowsIt() {
        RedCards.Tally t = new RedCards.Tally();
        List<String[]> e = events(ev("67'", "Red Card", "Ari Thomas", "away"));
        // read at 1000 s of the real game, a minute after the red (66:10): the picture runs 45 s behind
        long read = 1_000_000L;
        t.read("g1", new AsSeen.Stamp(read, AsSeen.PLAY, 2, RedCards.latest(e), 0, 0), e);
        // the picture not there yet: the clock at 66:30, and only 20 s since the read
        assertArrayEquals(new int[]{0, 0}, t.now("g1", pic(read + 20_000L, 66 * 60 + 30), read + 20_000L, null));
        // past the minute but not the lag
        assertArrayEquals(new int[]{0, 0}, t.now("g1", pic(read + 30_000L, 68 * 60 + 10), read + 30_000L, null));
        // the clock past it and the lag and its margin gone: the card comes on, and is coming in
        long on = read + 60_000L;
        assertArrayEquals(new int[]{0, 1}, t.now("g1", pic(on, 68 * 60 + 40), on, null));
        assertEquals(on, t.since(1));
        assertEquals(0L, t.since(0));
        assertTrue(RedCards.coming(t.since(1), on + 100));
        assertFalse(RedCards.coming(t.since(1), on + RedCards.IN_MS));
        // it stays once shown
        assertArrayEquals(new int[]{0, 1}, t.now("g1", pic(on + 5_000L, 68 * 60 + 45), on + 5_000L, null));
        assertEquals(on, t.since(1));
    }

    @Test public void aRescindedRedComesOffWhenThePictureShowsIt() {
        RedCards.Tally t = new RedCards.Tally();
        List<String[]> first = events(ev("50'", "Red Card", "Sam Hollis", "home"));
        t.read("g1", new AsSeen.Stamp(1_000L, AsSeen.PLAY, 2, RedCards.latest(first), 0, 0), first);
        assertArrayEquals(new int[]{1, 0}, t.now("g1", pic(100_000L, 52 * 60), 100_000L, null));
        List<String[]> later = events(ev("50'", "Red Card", "Sam Hollis", "home"), ev("53'", "Red Card Rescinded", "Sam Hollis", "home"));
        t.read("g1", new AsSeen.Stamp(200_000L, AsSeen.PLAY, 2, RedCards.latest(later), 0, 0), later);
        // not before the picture reaches it
        assertArrayEquals(new int[]{1, 0}, t.now("g1", pic(210_000L, 54 * 60), 210_000L, null));
        assertArrayEquals(new int[]{0, 0}, t.now("g1", pic(300_000L, 56 * 60), 300_000L, null));
    }

    @Test public void thePhonesShownAlertsCount() {
        RedCards.Tally t = new RedCards.Tally();
        List<String[]> reds = new ArrayList<>();
        reds.add(new String[]{"r1", "Jo Pike", "71", "away"});
        reds.add(new String[]{"r2", "Sam Hollis", "80", "home"});
        // the game's reds known, but no alert shown yet: nothing
        assertArrayEquals(new int[]{0, 0}, t.now("g1", pic(1_000L, 72 * 60), 1_000L, reds));
        t.alerted("g1", "r1");
        assertArrayEquals(new int[]{0, 1}, t.now("g1", pic(2_000L, 72 * 60), 2_000L, reds));
        t.alerted("g1", "r2");
        assertArrayEquals(new int[]{1, 1}, t.now("g1", pic(3_000L, 81 * 60), 3_000L, reds));
    }

    @Test public void aNewMatchStartsFromNone() {
        RedCards.Tally t = new RedCards.Tally();
        List<String[]> e = events(ev("10'", "Red Card", "Sam Hollis", "home"), ev("20'", "Red Card", "Kit Lane", "home"));
        t.read("g1", new AsSeen.Stamp(1_000L, AsSeen.PLAY, 1, RedCards.latest(e), 0, 0), e);
        assertArrayEquals(new int[]{2, 0}, t.now("g1", AsSeen.picture(100_000L, AsSeen.PLAY, 1, 30 * 60, true, 45_000L, 0, 0), 100_000L, null));
        assertEquals("g1", t.game());
        assertArrayEquals(new int[]{0, 0}, t.now("g2", AsSeen.picture(200_000L, AsSeen.PLAY, 1, 5 * 60, true, 45_000L, 0, 0), 200_000L, null));
        assertEquals("g2", t.game());
        assertEquals(0L, t.since(0));
        t.clear();
        assertEquals("", t.game());
    }

    @Test public void cardsAreARealCardsShape() {
        float cap = 20f;
        assertEquals(14f, RedCards.cardW(cap), 0.01f);
        float ratio = RedCards.cardW(cap) / RedCards.cardH(cap);
        assertTrue("about 2:3, " + ratio, ratio > 0.6f && ratio < 0.72f);
        assertEquals(0f, RedCards.groupW(0, cap), 0f);
        assertTrue(RedCards.groupW(2, cap) > RedCards.groupW(1, cap));
        assertTrue(RedCards.groupW(3, cap) > RedCards.groupW(2, cap));
        // fanned: two cards take less than two cards side by side
        assertTrue(RedCards.groupW(2, cap) < 2 * RedCards.cardW(cap));
    }

    @Test public void theNameGivesWayNotTheCards() {
        float cap = 20f, gap = RedCards.cardW(cap) * RedCards.GAP, group = RedCards.groupW(2, cap);
        // home, toward the score on the right, from x = 100 in 200 of room: the name keeps its start, the cards after it
        float[] p = RedCards.place(120f, 100f, 200f, -1, 1, 2, cap);
        assertEquals(100f, p[0], 0.01f);
        assertEquals(120f, p[1], 0.01f);
        assertEquals(100f + 120f + gap, p[2], 0.01f);
        assertEquals(1f, p[3], 0f);
        // a long name shrinks to leave the cards their room, and stays inside its own
        p = RedCards.place(300f, 100f, 200f, -1, 1, 2, cap);
        assertEquals(200f - gap - group, p[1], 0.01f);
        assertEquals(1f, p[3], 0f);
        assertTrue(p[2] + group <= 300.01f);
        // away, up to x, the cards to the left (toward the score): the name ends at x, the cards before it
        p = RedCards.place(120f, 500f, 200f, 1, -1, 2, cap);
        assertEquals(500f - 120f, p[0], 0.01f);
        assertTrue(p[2] + group <= p[0] + 0.01f);
        assertTrue(p[2] >= 300f - 0.01f);
        // centred: the pair centred where the name was
        p = RedCards.place(100f, 300f, 0f, 0, 1, 1, cap);
        float total = 100f + RedCards.reserve(1, cap);
        assertEquals(300f - total / 2f, p[0], 0.01f);
        // no room at all: the name keeps 40%, the cards shrink as the last resort
        p = RedCards.place(100f, 0f, 40f, -1, 1, 3, cap);
        assertEquals(16f, p[1], 0.01f);
        assertTrue(p[3] < 1f);
        assertEquals(40f, p[1] + (gap + RedCards.groupW(3, cap)) * p[3], 0.05f);
    }

    @Test public void theNewestCardDropsIn() {
        assertEquals(1f, RedCards.in(0L, 5_000L), 0f);
        assertEquals(0f, RedCards.in(1_000L, 1_000L), 0f);
        assertEquals(0.5f, RedCards.in(1_000L, 1_000L + RedCards.IN_MS / 2), 0.01f);
        assertEquals(1f, RedCards.in(1_000L, 1_000L + RedCards.IN_MS * 3), 0f);
        // it overshoots a touch and settles
        assertEquals(0f, RedCards.settle(0f), 0.001f);
        assertEquals(1f, RedCards.settle(1f), 0.001f);
        assertTrue(RedCards.settle(0.8f) > 1f);
    }
}
