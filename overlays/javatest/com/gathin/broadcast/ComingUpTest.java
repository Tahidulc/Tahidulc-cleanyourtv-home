package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Coming up (ComingUp): which games show (only on a channel of the family's, live first then the soonest, the watched one
 * left out), its words (the day, the time, the button with the OK key), when it comes (the build-up's window and after
 * full time, once each, never while something else is out), how long it stays (20 s from the last key, Back sooner),
 * which panels are in sight, and how they come in and go out. Made-up clubs and channels.
 */
public class ComingUpTest {
    private static final ZoneId UK = ZoneId.of("Europe/London");
    private static final long MIN = 60_000L, HOUR = 60 * MIN;

    private static long at(int y, int mo, int d, int h, int m) {
        return LocalDateTime.of(y, mo, d, h, m).atZone(UK).toInstant().toEpochMilli();
    }

    private static ComingUp.Panel panel(String key, long start, String channel) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = key;
        p.start = start;
        p.home = "Harbour Town";
        p.away = "Kestrel Rovers";
        p.channel = channel;
        return p;
    }

    // ---- which ------------------------------------------------------------------------------------------------------

    @Test public void onlyGamesOnAChannelShowSoonestFirst() {
        long now = at(2026, 12, 12, 12, 0);
        ComingUp.Panel later = panel("football:3", now + 5 * HOUR, "Northgate Sports 1");
        ComingUp.Panel soon = panel("football:2", now + HOUR, "Northgate Sports 2");
        ComingUp.Panel none = panel("football:4", now + 2 * HOUR, "");
        ComingUp.Panel blank = panel("football:5", now + 2 * HOUR, "   ");
        ComingUp.Panel live = panel("f1:1", now - 30 * MIN, "Harbour Motors");
        live.live = true;
        ComingUp.Panel over = panel("football:6", now - 3 * HOUR, "Northgate Sports 1");
        over.over = true;
        ComingUp.Panel started = panel("football:7", now - MIN, "Northgate Sports 1");
        ComingUp.Panel far = panel("football:8", now + ComingUp.AHEAD_MS + MIN, "Northgate Sports 1");
        ComingUp.Panel twice = panel("football:2", now + HOUR, "Northgate Sports 2");
        List<ComingUp.Panel> got = ComingUp.pick(Arrays.asList(later, soon, none, blank, live, over, started, far, twice), null, now, 8);
        assertEquals(Arrays.asList(live, soon, later), got);
    }

    @Test public void theWatchedGameIsLeftOutAndAtMostMax() {
        long now = at(2026, 12, 12, 12, 0);
        List<ComingUp.Panel> all = new ArrayList<>();
        for (int i = 0; i < 12; i++) all.add(panel("football:" + i, now + (i + 1) * HOUR, "Northgate Sports 1"));
        List<ComingUp.Panel> got = ComingUp.pick(all, Collections.singleton("football:0"), now, ComingUp.MAX);
        assertEquals(ComingUp.MAX, got.size());
        assertEquals("football:1", got.get(0).key);
    }

    @Test public void aRaceHasNoSides() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.event = "Harbour Grand Prix";
        assertTrue(p.solo());
        assertEquals("Harbour Grand Prix", p.title());
        ComingUp.Panel g = panel("x", 1, "c");
        assertFalse(g.solo());
        assertEquals("Harbour Town v Kestrel Rovers", g.title());
    }

    // ---- the words --------------------------------------------------------------------------------------------------

    @Test public void dayAndTimeAsPeopleSayThem() {
        long now = at(2026, 12, 15, 10, 0);
        assertEquals("Today", ComingUp.day(at(2026, 12, 15, 15, 0), now, UK, false));
        assertEquals("Tonight", ComingUp.day(at(2026, 12, 15, 20, 0), now, UK, false));
        assertEquals("Tomorrow", ComingUp.day(at(2026, 12, 16, 12, 30), now, UK, false));
        assertEquals("Friday", ComingUp.day(at(2026, 12, 18, 20, 0), now, UK, false));
        assertEquals("Tue 22 Dec", ComingUp.day(at(2026, 12, 22, 20, 0), now, UK, false));
        assertEquals("Live now", ComingUp.day(now, now, UK, true));
        assertEquals("5pm", ComingUp.time(at(2026, 12, 15, 17, 0), UK));
        assertEquals("6.30pm", ComingUp.time(at(2026, 12, 15, 18, 30), UK));
        assertEquals("12pm", ComingUp.time(at(2026, 12, 15, 12, 0), UK));
        assertEquals("12.05am", ComingUp.time(at(2026, 12, 15, 0, 5), UK));
    }

    @Test public void theButtonSaysWhatOkOrATapDoes() {
        assertEquals("[OK]  Watch now", ComingUp.action(true, false, true));
        assertEquals("Tap to watch", ComingUp.action(true, true, false));
        assertEquals("✓  Reminder set", ComingUp.action(false, true, true));
        assertEquals("[OK]  Set a reminder", ComingUp.action(false, false, true));
        assertEquals("Tap to set a reminder", ComingUp.action(false, false, false));
        ComingUp.Panel p = panel("x", 1, "c");
        p.live = true;
        p.status = "67'";
        assertEquals("LIVE  ·  67'", ComingUp.when(p, UK));
        assertEquals("Starting in 5 min", ComingUp.starting(5 * MIN, 0));
        assertEquals("Starting now", ComingUp.starting(20_000L, 0));
    }

    @Test public void theOkKeyIsSplitOutOfItsWords() {
        assertArrayEquals(new String[]{"", "  Set a reminder"}, OkKey.parts("[OK]  Set a reminder"));
        assertArrayEquals(new String[]{"Reminder set"}, OkKey.parts("Reminder set"));
        assertArrayEquals(new String[]{"◀ ▶  choose   ·   ", "  set a reminder"}, OkKey.parts("◀ ▶  choose   ·   [OK]  set a reminder"));
    }

    @Test public void theBackKeyIsDrawnWhereTheHintSaysBack() {
        java.util.List<Boolean> keys = new java.util.ArrayList<>();
        String[] parts = OkKey.cut("◀ ▶  choose   ·   [OK]  set a reminder   ·   [BACK]  close", keys);
        assertArrayEquals(new String[]{"◀ ▶  choose   ·   ", "  set a reminder   ·   ", "  close"}, parts);
        assertEquals(java.util.Arrays.asList(false, true), keys);
        String hint = ComingUp.hint(true);
        org.junit.Assert.assertTrue(hint, hint.contains(OkKey.BACK + "  close"));
        org.junit.Assert.assertFalse(hint, hint.replace(OkKey.BACK, "").contains("BACK"));
    }

    // ---- when it comes ----------------------------------------------------------------------------------------------

    @Test public void inTheBuildUpOnceAndAfterFullTimeOnce() {
        long ko = at(2026, 12, 12, 15, 0);
        ComingUp.Gate gate = new ComingUp.Gate();
        // Too early, then in the window (but not while something else is out), then once only.
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.PRE, ko, ko - 20 * MIN, true, false));
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.PRE, ko, ko - 12 * MIN, true, true));
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.PRE, ko, ko - 12 * MIN, false, false));
        assertEquals(ComingUp.BEFORE, gate.due("g1", ComingUp.PRE, ko, ko - 12 * MIN, true, false));
        gate.shown("g1", ComingUp.BEFORE);
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.PRE, ko, ko - 10 * MIN, true, false));
        // Too close to kick-off: the build-up's own moments have it.
        ComingUp.Gate other = new ComingUp.Gate();
        assertEquals(ComingUp.NONE, other.due("g2", ComingUp.PRE, ko, ko - 2 * MIN, true, false));
        // After: its full time seen first, then the cards and stats' time, then once.
        long ft = ko + 115 * MIN;
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.POST, ko, ft, true, false));
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.POST, ko, ft + 30_000L, true, false));
        assertEquals(ComingUp.AFTER, gate.due("g1", ComingUp.POST, ko, ft + ComingUp.AFTER_WAIT, true, false));
        gate.shown("g1", ComingUp.AFTER);
        assertTrue(gate.was("g1", ComingUp.AFTER));
        assertEquals(ComingUp.NONE, gate.due("g1", ComingUp.POST, ko, ft + 5 * MIN, true, false));
        // Long after: not at all.
        ComingUp.Gate late = new ComingUp.Gate();
        assertEquals(ComingUp.NONE, late.due("g3", ComingUp.POST, ko, ft, true, true));
        assertEquals(ComingUp.NONE, late.due("g3", ComingUp.POST, ko, ft + ComingUp.AFTER_TO + MIN, true, false));
        // Never while the game is on.
        assertEquals(ComingUp.NONE, new ComingUp.Gate().due("g4", ComingUp.LIVE, ko, ko + 30 * MIN, true, false));
    }

    // ---- while it is up ---------------------------------------------------------------------------------------------

    @Test public void staysTwentySecondsFromTheLastKeyAndBackCloses() {
        ComingUp.Run run = new ComingUp.Run(4, 1_000L);
        assertFalse(run.over(1_000L + ComingUp.SHOW_MS - 1));
        assertTrue(run.over(1_000L + ComingUp.SHOW_MS));
        assertEquals(20_000L, ComingUp.SHOW_MS);
        ComingUp.Run moved = new ComingUp.Run(4, 0L);
        assertTrue(moved.move(1, 15_000L));
        assertFalse(moved.over(30_000L));
        assertTrue(moved.over(35_000L));
        assertFalse(moved.move(-1, 15_000L) && moved.move(-1, 15_000L));
        assertEquals(0, moved.focus);
        ComingUp.Run back = new ComingUp.Run(2, 0L);
        back.back();
        assertTrue(back.closed());
        assertTrue(back.over(1L));
    }

    @Test public void theLookIsTheStudioSofaUnlessAnotherIsChosen() {
        // the Studio sofa is the default: nothing saved, or anything not known, is the sofa
        assertEquals("editorial_chesterfield", ComingUp.DEFAULT);
        assertEquals(ComingUp.DEFAULT, ComingUp.look(null));
        assertEquals(ComingUp.DEFAULT, ComingUp.look(""));
        assertEquals(ComingUp.DEFAULT, ComingUp.look("compacts"));
        assertEquals(ComingUp.COLLAGE, ComingUp.look("collage"));
        assertEquals(ComingUp.POSTER, ComingUp.look("poster"));
        assertEquals(ComingUp.COMPACT, ComingUp.look("compact"));
        assertEquals("wpap_pop_art", ComingUp.look("wpap_pop_art"));
        assertEquals(PosterLooks.AUTO, ComingUp.look("auto"));
        // the matchday looks and the collage are each made as one picture off the main thread (the collage their last)
        assertTrue(ComingUp.poster(null));
        assertTrue(ComingUp.collage(null));
        assertTrue(ComingUp.collage(ComingUp.COLLAGE));
        assertTrue(ComingUp.collage("auto"));
        assertTrue(ComingUp.poster(ComingUp.POSTER));
        assertFalse(ComingUp.collage(ComingUp.POSTER));
        assertFalse(ComingUp.poster(ComingUp.COMPACT));
        assertEquals("Studio sofa", ComingUp.lookWords(null));
        assertEquals("Collage", ComingUp.lookWords(ComingUp.COLLAGE));
        assertEquals("Poster", ComingUp.lookWords(ComingUp.POSTER));
        assertEquals("Compact", ComingUp.lookWords(ComingUp.COMPACT));
        assertEquals("Auto", ComingUp.lookWords("auto"));
        // in the family's order: the six of the reference pictures, the other five, Auto, then the older looks, the
        // collage always last
        assertArrayEquals(new String[]{"editorial_chesterfield", "split_panel_chiaroscuro", "matchday_glow_split",
                "split_grunge_profile", "monochrome_faceoff", "diagonal_six_slice", "wpap_pop_art", "broadcast_chevron",
                "neon_energy_beam", "bokeh_tiered_collage", "arena_spotlight_duel", "auto", "compact", "poster", "collage"},
                ComingUp.LOOKS);
        assertEquals(ComingUp.COLLAGE, ComingUp.LOOKS[ComingUp.LOOKS.length - 1]);
        // the same key and sync name on both apps (SYNC.md: board.comingup_style), new with the collage: every device
        // came to the collage once
        assertEquals("coming_up_style", ComingUp.LOOK_KEY);
        assertEquals("board.comingup_style", ComingUp.LOOK_SYNC);
    }

    @Test public void leftAndRightStepTheLook() {
        // round every look, in the list's order, from the last back to the first
        assertEquals(ComingUp.COLLAGE, ComingUp.stepLook(ComingUp.POSTER, 1));
        assertEquals(ComingUp.POSTER, ComingUp.stepLook(ComingUp.COMPACT, 1));
        assertEquals(ComingUp.DEFAULT, ComingUp.stepLook(ComingUp.COLLAGE, 1));
        assertEquals(ComingUp.COMPACT, ComingUp.stepLook(ComingUp.POSTER, -1));
        assertEquals(ComingUp.POSTER, ComingUp.stepLook(ComingUp.COLLAGE, -1));
        assertEquals(ComingUp.COLLAGE, ComingUp.stepLook(ComingUp.DEFAULT, -1));
        assertEquals("split_panel_chiaroscuro", ComingUp.stepLook(null, 1));
        assertEquals("matchday_glow_split", ComingUp.stepLook(ComingUp.DEFAULT, 2));
        String v = ComingUp.DEFAULT;
        for (int i = 0; i < ComingUp.LOOKS.length; i++) v = ComingUp.stepLook(v, 1);
        assertEquals(ComingUp.DEFAULT, v);
    }

    @Test public void aDeviceOnTheCollageComesToTheSofaOnce() {
        // not moved yet: the collage (the old default) or nothing saved becomes the sofa; any other choice stays
        assertEquals(ComingUp.DEFAULT, ComingUp.moved(ComingUp.COLLAGE, false));
        assertEquals(ComingUp.DEFAULT, ComingUp.moved(null, false));
        assertEquals(ComingUp.COMPACT, ComingUp.moved(ComingUp.COMPACT, false));
        assertEquals(ComingUp.POSTER, ComingUp.moved(ComingUp.POSTER, false));
        assertEquals("neon_energy_beam", ComingUp.moved("neon_energy_beam", false));
        // moved already: the collage chosen since stays
        assertEquals(ComingUp.COLLAGE, ComingUp.moved(ComingUp.COLLAGE, true));
        assertEquals(ComingUp.DEFAULT, ComingUp.moved(null, true));
        assertEquals("coming_up_sofa_moved", ComingUp.SOFA_MOVED_KEY);
    }

    @Test public void thePostersBigTimeIsTheClock() {
        assertEquals("16:30", ComingUp.clock(at(2026, 12, 20, 16, 30), UK));
        assertEquals("05:00", ComingUp.clock(at(2027, 3, 7, 5, 0), UK));
    }

    @Test public void theFocusedPanelStaysInSight() {
        assertEquals(0, ComingUp.first(2, 3, 4, 0));
        assertEquals(0, ComingUp.first(3, 8, 4, 0));
        assertEquals(1, ComingUp.first(4, 8, 4, 0));
        assertEquals(4, ComingUp.first(7, 8, 4, 1));
        assertEquals(2, ComingUp.first(2, 8, 4, 4));
    }

    @Test public void theyComeInOneAfterAnotherAndGoOutTogether() {
        assertEquals(0f, ComingUp.in(0, 4, 0), 1e-6);
        assertEquals(1f, ComingUp.in(0, 4, ComingUp.IN_MS), 1e-6);
        assertTrue(ComingUp.in(1, 4, 60) < ComingUp.in(0, 4, 60));
        assertTrue(ComingUp.allIn(4) <= ComingUp.ALL_IN_MS);
        assertEquals(1f, ComingUp.in(3, 4, ComingUp.allIn(4)), 1e-6);
        assertEquals(ComingUp.IN_MS, ComingUp.allIn(1));
        assertEquals(1f, ComingUp.out(0), 1e-6);
        assertEquals(0f, ComingUp.out(ComingUp.OUT_MS), 1e-6);
    }
}
