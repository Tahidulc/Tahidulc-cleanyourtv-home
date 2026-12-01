package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The final table's places changing after a result: the table before it worked out, the arrows matching the moves. */
public class FullTimeMovesTest {
    private static FullTime.Club club(String id, int p, int gf, int ga, int pts) {
        FullTime.Club c = new FullTime.Club();
        c.id = id;
        c.name = id;
        c.shortName = id;
        c.p = p;
        c.gf = gf;
        c.ga = ga;
        c.pts = pts;
        return c;
    }

    /** A made-up table of four, before any result: A 33, B 31, C (home) 30, D 29. */
    private static List<FullTime.Club> base() {
        List<FullTime.Club> t = new ArrayList<>();
        t.add(club("A", 20, 30, 20, 33));
        t.add(club("B", 20, 28, 20, 31));
        t.add(club("C", 20, 26, 20, 30));
        t.add(club("D", 20, 24, 20, 29));
        return t;
    }

    private static FullTime.Club of(List<FullTime.Club> t, String id) {
        return FullTime.find(t, id);
    }

    @Test
    public void aWinClimbsAndTheBeforeTableIsTheOneWithoutIt() {
        // C beat D 2-0: C 33 on 22 goals' difference against A's 33 on 10: C takes the place A held
        List<FullTime.Club> after = FullTime.after(base(), "C", "D", 2, 0, false);
        FullTime.Club c = of(after, "C"), d = of(after, "D");
        assertEquals(3, c.before);
        assertEquals(21, c.p);
        assertEquals(33, c.pts);
        // the table before the result: what the page shows first, then ticks up from
        assertEquals(20, c.bp);
        assertEquals(30, c.bpts);
        assertEquals(6, c.bgd);
        assertEquals(4, d.before);
        assertEquals(29, d.bpts);
        assertEquals(20, d.bp);
        assertEquals(c.rank < 3 ? 3 - c.rank : 0, c.moved());
        // the arrows match the moves
        assertEquals(FullTime.arrow(c.moved()), "▲" + c.moved());
        assertTrue(c.moved() > 0);
        assertEquals(0, d.moved());
    }

    @Test
    public void aDrawLeavesThePlacesAndTicksThePointsByOne() {
        List<FullTime.Club> after = FullTime.after(base(), "C", "D", 1, 1, false);
        FullTime.Club c = of(after, "C"), d = of(after, "D");
        assertEquals(c.before, c.rank);
        assertEquals(d.before, d.rank);
        assertEquals(0, c.moved());
        assertEquals("–", FullTime.arrow(c.moved()));
        assertEquals(30, c.bpts);
        assertEquals(31, c.pts);
        assertEquals(29, d.bpts);
        assertEquals(30, d.pts);
        assertEquals(c.bgd, c.gd());
    }

    @Test
    public void aLossDropsAPlaceAndTheArrowIsDown() {
        // B (second, 31) lost to C 0-1: B 31 stays, C 33: C passes B and A's 33 on goal difference... B falls behind C and D
        List<FullTime.Club> after = FullTime.after(base(), "B", "C", 0, 3, false);
        FullTime.Club b = of(after, "B"), c = of(after, "C");
        assertEquals(2, b.before);
        assertEquals(3, c.before);
        assertTrue(c.rank < c.before);
        assertTrue(b.rank > b.before);
        assertTrue(c.moved() > 0);
        assertEquals(-b.moved(), b.rank - b.before);
        assertTrue(FullTime.arrow(b.moved()).startsWith("▼"));
        assertEquals(31, b.bpts);
        assertEquals(31, b.pts);
        assertEquals(21, b.p);
        assertEquals(20, b.bp);
        // the loser's goal difference ticks down, the winner's up
        assertEquals(8, b.bgd);
        assertEquals(5, b.gd());
    }

    @Test
    public void twoTeamsSwappingPlacesEachMoveByOneTheOtherWay() {
        // the table has D one point under C: D beat C 1-0: D 32, C 30: they change places
        List<FullTime.Club> t = base();
        of(t, "A").pts = 50;
        of(t, "B").pts = 45;
        List<FullTime.Club> after = FullTime.after(t, "D", "C", 1, 0, false);
        FullTime.Club c = of(after, "C"), d = of(after, "D");
        assertEquals(3, c.before);
        assertEquals(4, d.before);
        assertEquals(1, d.moved());
        assertEquals(-1, c.moved());
        assertEquals(c.rank, d.before);
        assertEquals(d.rank, c.before);
        assertEquals("▲1", FullTime.arrow(d.moved()));
        assertEquals("▼1", FullTime.arrow(c.moved()));
    }

    @Test
    public void aTableThatAlreadyHasTheResultGivesTheSameBefore() {
        // the standings feed with the result counted already: reversed to the table before it
        List<FullTime.Club> counted = FullTime.after(base(), "D", "C", 1, 0, false);
        List<FullTime.Club> reversed = FullTime.after(counted, "D", "C", 1, 0, true);
        for (String id : new String[]{"A", "B", "C", "D"}) {
            FullTime.Club x = of(FullTime.after(base(), "D", "C", 1, 0, false), id), y = of(reversed, id);
            assertEquals(id, x.before, y.before);
            assertEquals(id, x.bpts, y.bpts);
            assertEquals(id, x.bp, y.bp);
        }
    }

    @Test
    public void theRowsCarryTheBeforeSoThePageCanMoveThemAndTickThemUp() throws Exception {
        List<FullTime.Club> t = base();
        of(t, "A").pts = 50;
        of(t, "B").pts = 45;
        List<FullTime.Club> after = FullTime.after(t, "D", "C", 1, 0, false);
        JSONObject d = FullTime.row(of(after, "D"), "D", "C");
        assertEquals(4, d.getInt("bpos"));
        assertEquals(3, d.getInt("pos"));
        assertEquals(29, d.getInt("bpts"));
        assertEquals(32, d.getInt("pts"));
        assertEquals(20, d.getInt("bp"));
        assertEquals(21, d.getInt("p"));
        assertEquals(1, d.getInt("moved"));
        assertEquals("▲1", d.getString("move"));
        assertEquals(1, d.getInt("side"));
        // a gap row is none
        assertEquals(true, FullTime.row(null, "D", "C").getBoolean("gap"));
    }

    @Test
    public void thePageMovesRowsWithTransformsAndOpacityOnlyAndLiteCrossfades() throws Exception {
        String js = new String(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.js").toPath()), StandardCharsets.UTF_8);
        assertTrue(js.contains("function animateMoves"));
        // FLIP: the row where it is going, moved back by how far it has to go
        assertTrue(js.contains("(r.bpos - r.pos) * s.step * (1 - e)"));
        assertTrue(js.contains("translate("));
        // about 1.2 s, a shorter one on Lite (flat); the table as it was for about a second first
        assertTrue(js.contains("MOVE_MS = 1200") && js.contains("MOVE_LITE_MS = 600"));
        assertTrue(js.contains("MOVE_AT = 2100"));
        // the arrows fade in; nothing moved is a quiet "="
        assertTrue(js.contains("m.m.style.opacity"));
        assertTrue(js.contains("'='"));
        // no layout reads in the moving but the step once
        assertTrue(!js.substring(js.indexOf("function animateMoves"), js.indexOf("window.FT = {")).contains("getBoundingClientRect"));
        assertTrue(java.util.Arrays.equals(Files.readAllBytes(StrapLooksTest.overlays("src/host/fulltime.js").toPath()),
                Files.readAllBytes(StrapLooksTest.overlays("assets/broadcast/fulltime.js").toPath())));
        assertNull(null);
    }
}
