package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * The match card (MatchCard): when it comes (before kick-off, half time, full time), the board's own half-time and
 * full-time notifications left out so the moment is said once (the card, then its stats with the score in their header),
 * its switch on unless off and its timeline (its picture is checked on
 * Homefield TV, BroadcastPopUpsTest). Made-up clubs.
 */
public class MatchCardTest {
    @Test public void itComesAtHalfTimeAndFullTime() {
        assertEquals(MatchCard.HT, MatchCard.at("h1", "ht"));
        assertEquals(MatchCard.FT, MatchCard.at("h2", "ft"));
        assertNull(MatchCard.at("ht", "ht"));
        assertNull(MatchCard.at("pre", "h1"));
        assertNull(MatchCard.at(null, "ht"));
        assertTrue(MatchCard.preDue(10 * 60_000L));
        assertFalse(MatchCard.preDue(MatchCard.PRE_WINDOW_MS + 1));
        assertFalse(MatchCard.preDue(-1));
    }

    @Test public void halfTimeIsSaidOnceByTheCardThenItsStats() {
        // the board's own: half time's alert (with the pop-ups on or off)
        String[] out = MatchCard.replace(new String[]{null, "HALF TIME"}, MatchCard.HT);
        assertArrayEquals(new String[]{null, null}, out);
        assertTrue(MatchCard.says(MatchCard.HT, "HALF TIME"));
        // without the card, as before
        assertArrayEquals(new String[]{null, "HALF TIME"}, MatchCard.replace(new String[]{null, "HALF TIME"}, null));
        // the card first, then its stats: nothing of the board's own between
        assertArrayEquals(new String[]{"card", "stats"}, MatchCard.SEQUENCE);
        assertEquals("Half time  ·  1-0", MatchCard.header(MatchCard.HT, 1, 0));
    }

    @Test public void fullTimeIsSaidOnceByTheCardThenItsStats() {
        // the moment's pop-up ("full") and the board's FULL TIME alert both left to the card
        assertArrayEquals(new String[]{null, null}, MatchCard.replace(new String[]{"full", null}, MatchCard.FT));
        assertArrayEquals(new String[]{null, null}, MatchCard.replace(new String[]{null, "FULL TIME"}, MatchCard.FT));
        assertTrue(MatchCard.takesPopup("full", true));
        assertFalse(MatchCard.takesPopup("full", false));
        assertFalse(MatchCard.takesPopup("kickoff", true));
        // the kick-off's and the second half's stay as they are
        assertArrayEquals(new String[]{"kickoff", null}, MatchCard.replace(new String[]{"kickoff", null}, MatchCard.FT));
        assertEquals("Full time  ·  2-1", MatchCard.header(MatchCard.FT, 2, 1));
        assertEquals("Before kick-off", MatchCard.header(MatchCard.PRE, -1, -1));
        // the array handed in is left alone
        String[] in = {"full", "FULL TIME"};
        MatchCard.replace(in, MatchCard.FT);
        assertEquals("full", in[0]);
    }

    @Test public void itsSwitchIsOnUnlessOff() {
        assertTrue(MatchCard.on(null));
        assertTrue(MatchCard.on(true));
        assertFalse(MatchCard.on(false));
        assertEquals("board.matchcard", MatchCard.SYNC);
        assertEquals("match_card", MatchCard.KEY);
    }

    @Test public void factsBecomeRows() {
        List<PreFacts.Fact> facts = Arrays.asList(new PreFacts.Fact("form", "", "Whitebrook unbeaten in five"), null,
                new PreFacts.Fact("h2h", "", "  "), new PreFacts.Fact("table", "", "3rd v 7th"));
        List<String[]> rows = MatchCard.factRows(facts, 5);
        assertEquals(2, rows.size());
        assertEquals("Whitebrook unbeaten in five", rows.get(0)[1]);
        assertEquals(1, MatchCard.factRows(facts, 1).size());
    }

    @Test public void itsTimelineIsTheMockUpsRunFaster() {
        assertEquals(2400L, MatchCard.TOTAL_MS);
        assertTrue(MatchCard.OPEN_MS < MatchCard.FADE_MS && MatchCard.FADE_MS < MatchCard.TOTAL_MS);
        assertEquals(0f, MatchCard.alpha(MatchCard.TOTAL_MS), 0.01f);
        assertEquals(1f, MatchCard.alpha((MatchCard.OPEN_MS + MatchCard.FADE_MS) / 2), 0.01f);
    }
}
