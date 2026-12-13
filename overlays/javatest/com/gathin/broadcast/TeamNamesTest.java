package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The clubs' names on a board with room for them (TeamNames): pure, measured here ten units a letter. */
public class TeamNamesTest {
    /** Ten units a letter, counting how often it is asked. */
    private static final class Ruler implements TeamNames.Measure {
        int asked;

        @Override public float width(String s) {
            asked++;
            return s.length() * 10f;
        }
    }

    private static final String[] HOME = {"Harbourside Athletic", "Harbourside", "HAR"}, AWAY = {"Kestrel Town", "Kestrel", "KES"};

    @Test public void formsAreTheWidestNameTheNarrowestAndTheCode() {
        Ruler m = new Ruler();
        assertArrayEquals(HOME, TeamNames.forms("Harbourside Athletic", "Harbourside", "", "HAR", m));
        // the board's own name for it may be either: the widest is the full one, the narrowest the short one
        assertArrayEquals(HOME, TeamNames.forms("", "Harbourside Athletic", "Harbourside", "HAR", m));
        assertArrayEquals(HOME, TeamNames.forms("Harbourside Athletic", "Harbourside Athletic", "Harbourside", "HAR", m));
        // one name: full and short alike
        assertArrayEquals(new String[]{"Kestrel", "Kestrel", "KES"}, TeamNames.forms("", "Kestrel", null, "KES", m));
        // no name, or a name no different from the code: the code
        assertArrayEquals(new String[]{"KES", "KES", "KES"}, TeamNames.forms(null, "", "", "KES", m));
        assertArrayEquals(new String[]{"LEE", "LEE", "LEE"}, TeamNames.forms("", "Lee", "", "LEE", m));
    }

    @Test public void wideTakesFullNamesMidShortNarrowCodes() {
        Ruler m = new Ruler();
        // one row: both alike
        assertArrayEquals(new int[]{TeamNames.FULL, TeamNames.FULL}, TeamNames.pick(HOME, AWAY, 200, 200, false, m));
        assertArrayEquals(new int[]{TeamNames.SHORT, TeamNames.SHORT}, TeamNames.pick(HOME, AWAY, 150, 150, false, m));
        assertArrayEquals(new int[]{TeamNames.CODE, TeamNames.CODE}, TeamNames.pick(HOME, AWAY, 100, 100, false, m));
        // away's full name fits at 150 but home's does not: both short, so the row stays balanced
        assertEquals(TeamNames.FULL, TeamNames.longest(AWAY, 150, m));
        // a row a club: each its own longest
        assertArrayEquals(new int[]{TeamNames.SHORT, TeamNames.FULL}, TeamNames.pick(HOME, AWAY, 150, 150, true, m));
        // ...but never a code beside a name
        assertArrayEquals(new int[]{TeamNames.CODE, TeamNames.CODE}, TeamNames.pick(HOME, AWAY, 100, 200, true, m));
        // exactly as wide as the room fits; a hair narrower does not (never set smaller to fit)
        assertEquals(TeamNames.FULL, TeamNames.longest(HOME, 200f, m));
        assertEquals(TeamNames.SHORT, TeamNames.longest(HOME, 199.9f, m));
    }

    @Test public void theFitChoosesAgainOnlyWhenSomethingChanges() {
        Ruler m = new Ruler();
        TeamNames.Fit f = new TeamNames.Fit();
        Object board = "board";
        assertTrue(choose(f, board, 200, m));
        assertEquals("Harbourside Athletic", f.home);
        assertEquals("Kestrel Town", f.away);
        int asked = m.asked;
        // the same frame again: nothing measured
        for (int i = 0; i < 100; i++) assertFalse(choose(f, board, 200, m));
        assertEquals(asked, m.asked);
        // narrower: chosen again, the short names
        assertTrue(choose(f, board, 150, m));
        assertEquals("Harbourside", f.home);
        assertEquals("Kestrel", f.away);
        // narrower still: the codes
        assertTrue(choose(f, board, 60, m));
        assertEquals("HAR", f.home);
        assertEquals("KES", f.away);
        // wider again: the full names back
        assertTrue(choose(f, board, 240, m));
        assertEquals("Harbourside Athletic", f.home);
        // another board, or new names: chosen again
        assertTrue(choose(f, "another", 240, m));
        assertTrue(f.choose("another", 10f, 240, 240, false, "Northfield", "", "", "NOR", "Kestrel Town", "", "", "KES", m));
        assertEquals("Northfield", f.home);
        // never cut short: what is drawn is one of the forms whole
        for (float room = 0; room < 260; room += 7) {
            choose(f, board, room, m);
            assertTrue(f.home, java.util.Arrays.asList(HOME).contains(f.home));
            assertTrue(f.away, java.util.Arrays.asList(AWAY).contains(f.away));
            assertFalse(f.home.endsWith("…") || f.away.endsWith("…"));
            assertTrue(f.home.equals("HAR") || m.width(f.home) <= room);
        }
    }

    private static boolean choose(TeamNames.Fit f, Object board, float room, TeamNames.Measure m) {
        return f.choose(board, 10f, room, room, false, "Harbourside Athletic", "Harbourside Athletic", "Harbourside", "HAR",
                "Kestrel Town", "Kestrel Town", "Kestrel", "KES", m);
    }
}
