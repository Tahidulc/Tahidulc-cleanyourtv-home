package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A substitution beside the board as the picture shows it: its minute against the board's clock, the channel's own graphic. */
public class SubsTimingTest {

    @Test
    public void aMinuteIsHalfWayThroughIt() {
        // The 71st minute is the clock's 70:00 to 70:59.
        assertEquals(70 * 60 + 30, SubsTiming.secondsOf("71"));
        assertEquals(70 * 60 + 30, SubsTiming.secondsOf("71'"));
        assertEquals(92 * 60 + 30, SubsTiming.secondsOf("90+3"));
        assertEquals(92 * 60 + 30, SubsTiming.secondsOf("90'+3'"));
        assertEquals(-1, SubsTiming.secondsOf(""));
        assertEquals(-1, SubsTiming.secondsOf(null));
        assertEquals(70 * 60 + 41, SubsTiming.clockSeconds("70:41"));
        assertEquals(-1, SubsTiming.clockSeconds("HT"));
    }

    @Test
    public void itWaitsForThePictureToReachIt() {
        // Known at 69:50 on the board: not yet; half way through its minute (70:30), not yet either (the change can come
        // at 70:50); once its minute is over on the board (71:00), out.
        assertFalse(SubsTiming.due("71", 69 * 60 + 50, false, 5_000L));
        assertFalse(SubsTiming.due("71", 70 * 60 + 30, false, 5_000L));
        assertFalse(SubsTiming.due("71", 70 * 60 + 59, false, 5_000L));
        assertTrue(SubsTiming.due("71", 71 * 60, false, 5_000L));
        // Known late: at once.
        assertTrue(SubsTiming.due("71", 72 * 60, false, 0L));
        // The channel has just shown one, or no clock to go by, or waited its longest: at once.
        assertTrue(SubsTiming.due("71", 60 * 60, true, 0L));
        assertTrue(SubsTiming.due("71", -1, false, 0L));
        assertTrue(SubsTiming.due("71", 60 * 60, false, SubsTiming.MOST_WAIT_MS));
    }

    @Test
    public void theChannelsGraphicForASubIsTold() {
        assertTrue(SubsTiming.onScreen("SUBSTITUTION\nGILMOUR"));
        assertTrue(SubsTiming.onScreen("SUB ADAMS"));
        assertTrue(SubsTiming.onScreen("ON MCGINN OFF CHRISTIE"));
        assertTrue(SubsTiming.onScreen("IN: DYKES\nOUT: ADAMS"));
        // A goal's, a card's, added time's: not a substitution.
        assertFalse(SubsTiming.onScreen("GOAL MCTOMINAY 23'"));
        assertFalse(SubsTiming.onScreen("YELLOW CARD TIERNEY"));
        assertFalse(SubsTiming.onScreen("+4 ADDED TIME"));
        assertFalse(SubsTiming.onScreen("ON TARGET 5"));
        assertFalse(SubsTiming.onScreen(null));
        // A surname that starts with the letters is not the word.
        assertFalse(SubsTiming.onScreen("SUBOTIC 12'"));
    }

    @Test
    public void aSubstitutionIsKnownByItsTwoPlayersNotItsMinute() {
        String[] first = {"Substitution", "20", "0", "Leo Brandt", "4101", "Sam Okafor", "4102"};
        // the data puts the minute right a minute later: the same change, not a second one
        String[] again = {"Substitution", "21", "0", "Leo Brandt", "4101", "Sam Okafor", "4102"};
        assertEquals(SubsTiming.key("g1", first), SubsTiming.key("g1", again));
        // its two players the other way round: the same change
        String[] swapped = {"Substitution", "21", "0", "Sam Okafor", "4102", "Leo Brandt", "4101"};
        assertEquals(SubsTiming.key("g1", first), SubsTiming.key("g1", swapped));
        // another change, another game: not the same
        String[] other = {"Substitution", "20", "0", "Jay Hollis", "4103", "Sam Okafor", "4102"};
        assertFalse(SubsTiming.key("g1", first).equals(SubsTiming.key("g1", other)));
        assertFalse(SubsTiming.key("g1", first).equals(SubsTiming.key("g2", first)));
        // no ids: by name, its case and marks aside
        String[] named = {"Substitution", "20", "0", "Leo BRANDT", "", "Sam O'Kafor", ""};
        String[] named2 = {"Substitution", "21", "0", "leo brandt", "", "sam okafor", ""};
        assertEquals(SubsTiming.key("g1", named), SubsTiming.key("g1", named2));
    }

    private static String[] sub(String minute, String side, String on, String off) {
        return new String[]{"Substitution", minute, side, on, "", off, ""};
    }

    @Test
    public void aClubsChangesReadOneAtATimeInTheSameMinuteJoin() {
        String[] first = sub("63", "home", "Theo Reyes", "Ari Long"), second = sub("63'", "home", "Dev Okafor", "Kai Morrow");
        assertTrue(SubsTiming.joins(second, first));
        // the other club's, or another minute's, come out on their own
        assertFalse(SubsTiming.joins(sub("63", "away", "Eli Brandt", "Marco Vale"), first));
        assertFalse(SubsTiming.joins(sub("64", "home", "Eli Brandt", "Marco Vale"), first));
        assertFalse(SubsTiming.joins(sub("", "home", "Eli Brandt", "Marco Vale"), sub("", "home", "Theo Reyes", "Ari Long")));
        assertFalse(SubsTiming.joins(null, first));
        // FotMob's sides ("1"/"0") as well as ESPN's
        assertTrue(SubsTiming.joins(sub("90+2", "0", "A", "B"), sub("90+2'", "0", "C", "D")));
    }

    @Test
    public void joinedKeepsTheirOrderEachChangeOnceAndAtMostFive() {
        java.util.List<String[]> waiting = java.util.Collections.singletonList(sub("63", "home", "Theo Reyes", "Ari Long"));
        java.util.List<String[]> fresh = java.util.Arrays.asList(sub("63", "home", "theo reyes", "ari long"),
                sub("63", "home", "Dev Okafor", "Kai Morrow"));
        java.util.List<String[]> all = SubsTiming.joined(waiting, fresh, 5);
        assertEquals(2, all.size());
        assertEquals("Theo Reyes", all.get(0)[3]);
        assertEquals("Dev Okafor", all.get(1)[3]);
        // more than fit: none joined (they come out on their own)
        assertEquals(null, SubsTiming.joined(waiting, fresh, 1));
        assertEquals(1, SubsTiming.joined(waiting, null, 5).size());
    }
}
