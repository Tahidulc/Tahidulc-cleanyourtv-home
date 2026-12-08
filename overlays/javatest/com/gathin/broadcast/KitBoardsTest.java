package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The kit boards' rules (Tiles V2, Stacked card, Broadcast Bar): pure, so the launcher's tests run them too. */
public class KitBoardsTest {
    private static final CompBug.Kind[] NEW = {CompBug.Kind.TILES_V2, CompBug.Kind.STACK_CARD, CompBug.Kind.BROADCAST_BAR};

    @Test public void theyAreLabLooksAfterTilesWithTilesData() {
        int tiles = CompBug.Kind.TILES.ordinal();
        for (int i = 0; i < NEW.length; i++) {
            CompBug.Kind k = NEW[i];
            assertEquals(tiles + 1 + i, k.ordinal());
            assertTrue(k.name(), k.lab());
            assertTrue(k.name(), k.kitted());
            assertTrue(k.name(), KitBoards.is(k));
            assertFalse(k.name(), k.rolls());
            // the boards' pickers and sync name them by the kind's own name (TV and phone alike)
            assertEquals(k.name(), BroadcastData.lookName(k));
            assertSame(k, BroadcastData.kindOf(k.name()));
            // they draw the minutes added by their own clocks
            assertTrue(AddedTime.drawsOwn(k));
        }
        assertTrue(CompBug.Kind.TILES.kitted());
        assertFalse(KitBoards.is(CompBug.Kind.TILES));
        assertFalse(CompBug.Kind.LED.kitted());
        assertFalse(AddedTime.drawsOwn(CompBug.Kind.LED));
        assertFalse(AddedTime.drawsOwn(null));
        assertEquals("Tiles V2", CompBug.Kind.TILES_V2.label);
        assertEquals("Broadcast Bar", CompBug.Kind.BROADCAST_BAR.label);
        // By competition never picks one
        for (CompBug.Kind k : NEW) assertNull(TilesBoard.compOf(k, ""));
    }

    @Test public void theirHeightsKeepRoomForTheirClocks() {
        assertEquals(1.5f, CompBug.tall(CompBug.Kind.TILES_V2), 1e-4f);
        assertEquals(2.4f, CompBug.tall(CompBug.Kind.STACK_CARD), 1e-4f);
        assertEquals(1.3f, CompBug.tall(CompBug.Kind.BROADCAST_BAR), 1e-4f);
        // the goal's band and VAR's scan run along the bar's own row, never the pill or tab under it
        assertArrayEquals(new float[]{0, 60}, CompBug.bar(CompBug.Kind.TILES_V2, 90), 1e-3f);
        assertArrayEquals(new float[]{0, 60}, CompBug.bar(CompBug.Kind.BROADCAST_BAR, 78), 1e-3f);
        assertArrayEquals(new float[]{0, 144}, CompBug.bar(CompBug.Kind.STACK_CARD, 144), 1e-3f);
    }

    @Test public void theCompetitionsColourIsThePremierLeaguesPurpleByDefault() {
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(CompBug.Kind.PL, null));
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(null, "English Premier League"));
        assertEquals(KitBoards.PL_PURPLE, KitBoards.compColour(null, ""));
        assertEquals(0xFF000000 | TilesBoard.compColour(CompBug.Kind.LALIGA), KitBoards.compColour(CompBug.Kind.LALIGA, null));
        int[] s = KitBoards.strip(CompBug.Kind.PL, null);
        assertEquals(4, s.length);
        for (int c : s) assertEquals(0xFF, c >>> 24);
        assertEquals(TextInk.WHITE, s[1]);
    }

    @Test public void theClockIsAsWideWhateverItSays() {
        for (String c : new String[]{"01:30", "12:07", "88:59", "HT", "FT", "", "9:05"}) assertEquals(c, "88:88", KitBoards.sample(c));
        assertEquals("105:12", KitBoards.sample("105:12"));
        CompBug.Data d = new CompBug.Data();
        d.score = "1–1 (4–3)";
        d.clock = "FT";
        assertArrayEquals(new String[]{"4", "3"}, KitBoards.pens(d.score));
        assertEquals("PEN 4–3", KitBoards.clockText(d));
        d.score = "10–11";
        assertNull(KitBoards.pens(d.score));
        assertEquals("FT", KitBoards.clockText(d));
        assertArrayEquals(new String[]{"10", "11"}, CompBug.scores(d.score));
        assertNull(KitBoards.pens("19:45"));
        assertNull(KitBoards.pens(null));
    }

    @Test public void fullTimeFollowsTheirLook() {
        String[] ids = new String[NEW.length];
        for (int i = 0; i < NEW.length; i++) {
            FullTimeSkin.Skin s = FullTimeSkin.of(NEW[i].name(), CompBug.Kind.PL);
            assertTrue(s.kits && s.mark);
            ids[i] = s.id;
        }
        assertArrayEquals(new String[]{"tiles-v2", "stack-card", "broadcast-bar"}, ids);
        // and Tiles keeps its own
        assertEquals("tiles", FullTimeSkin.of("TILES", CompBug.Kind.PL).id);
    }
}
