package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The automatic subtitles' timing and layout: the clock, what is on screen when (ahead of the sound or late), lines. */
public class CaptionTimingTest {
    private static final int TENTH = Pcm.CHUNK;

    private static String rep(char c, int n) {
        char[] a = new char[n];
        Arrays.fill(a, c);
        return new String(a);
    }

    // ---- the clock ---------------------------------------------------------------------------------------------

    @Test public void wordsAreDueWhenTheSoundIsHeard() {
        CaptionClock c = new CaptionClock();
        // Sound arriving in real time: the piece ending at 100 ms of sound arrives at wall 1100, and so on.
        for (int k = 1; k <= 100; k++) c.fed(TENTH, 1_000 + k * 100L);
        assertEquals(10_000, c.posMs());
        // The sound at 5 s of it is heard at 1000 + 5000 plus the speaker's own delay.
        assertEquals(6_000 + CaptionClock.SINK_MS, c.wallFor(5_000), 3);
        assertEquals(5_000, c.posAt(6_000 + CaptionClock.SINK_MS), 3);
    }

    @Test public void jitterDoesNotMoveTheClockMuch() {
        CaptionClock c = new CaptionClock();
        Random r = new Random(7);
        for (int k = 1; k <= 300; k++) c.fed(TENTH, 1_000 + k * 100L + r.nextInt(60));
        long want = 1_000 + 20_000 + CaptionClock.SINK_MS;
        long got = c.wallFor(20_000);
        assertTrue("got " + got + " want " + want, got >= want - 5 && got <= want + 60);
    }

    @Test public void aStallStartsTheClockAfresh() {
        CaptionClock c = new CaptionClock();
        for (int k = 1; k <= 50; k++) c.fed(TENTH, 1_000 + k * 100L);
        // Nothing for ten seconds (a drop, a seek), then sound again.
        long resume = 1_000 + 5_000 + 10_000;
        for (int k = 1; k <= 20; k++) c.fed(TENTH, resume + k * 100L);
        assertEquals(7_000, c.posMs());
        assertEquals(resume + 2_000 + CaptionClock.SINK_MS, c.wallFor(7_000), 3);
    }

    @Test public void howLateTheWordsRunIsMeasured() {
        CaptionClock c = new CaptionClock();
        for (int k = 1; k <= 50; k++) c.fed(TENTH, 1_000 + k * 100L);
        for (int i = 0; i < 20; i++) c.shown(2_000, c.wallFor(2_000) + 400);
        assertEquals(400, c.lateMs(), 10);
        for (int i = 0; i < 40; i++) c.shown(3_000, c.wallFor(3_000) - 100);
        assertEquals(-100, c.lateMs(), 10);
    }

    @Test public void theClockGoesOnFromWhereTheSoundReadAheadGotTo() {
        CaptionClock c = new CaptionClock();
        // 4 s of sound were given another way; the last of it will be heard at wall 9000.
        c.restart(4L * Pcm.RATE, 9_000);
        assertEquals(4_000, c.posMs());
        assertEquals(9_000, c.wallFor(4_000));
        assertEquals(8_000, c.wallFor(3_000));
        // The speaker's way takes over at that place and the clock follows it as before.
        for (int k = 1; k <= 30; k++) c.fed(TENTH, 9_000 - CaptionClock.SINK_MS + k * 100L);
        assertEquals(7_000, c.posMs());
        assertEquals(12_000, c.wallFor(7_000), 5);
        // A new recogniser: the count from nought, the clock set by the next sound.
        c.restart(0);
        assertFalse(c.started());
        c.fed(TENTH, 20_000);
        assertEquals(100, c.posMs());
        assertEquals(20_000 + CaptionClock.SINK_MS, c.wallFor(100));
    }

    // ---- what is on screen when -----------------------------------------------------------------------------------

    private static final long HOLD = 3_000;

    @Test public void wordsKnownAheadComeOnAtTheirMomentNotBefore() {
        CaptionTimeline t = new CaptionTimeline();
        // Known at 1000, heard at 4200: nothing until then, and the screen is told when to look again.
        CaptionTimeline.Piece p = t.add("Good evening.", 0, 4_200, HOLD, null);
        assertTrue(t.at(1_000).isEmpty());
        assertEquals(4_200, t.nextChange(1_000));
        assertTrue(t.at(4_199).isEmpty());
        assertFalse(p.shown());
        assertEquals("Good evening.", t.at(4_200).text());
        assertTrue(p.shown());
        assertEquals(0, t.lateMs());
        // It stays its time, then goes.
        assertEquals(4_200 + HOLD, t.nextChange(4_200));
        assertEquals("Good evening.", t.at(4_200 + HOLD - 1).text());
        assertTrue(t.at(4_200 + HOLD).isEmpty());
        assertEquals(-1, t.nextChange(4_200 + HOLD));
    }

    @Test public void wordsThatComeLateShowAtOnceAndHowLateIsKnown() {
        CaptionTimeline t = new CaptionTimeline();
        for (int i = 0; i < 30; i++) {
            long now = 10_000 + i * 5_000L;
            t.add("Line " + i, 0, now - 600, 1_000, null);
            assertEquals("Line " + i, t.at(now).text());
            assertTrue(t.at(now + 1_000).isEmpty());
        }
        assertEquals(600, t.lateMs(), 10);
    }

    @Test public void aNewLineRollsTheLastOneUpAndTheOneBeforeAway() {
        CaptionTimeline t = new CaptionTimeline();
        t.add("First line here", 0, 1_000, 6_000, null);
        t.add("Second line here", 1, 3_000, 6_000, null);
        t.add("Third line here", 0, 5_000, 6_000, null);
        assertEquals("First line here", t.at(1_000).text());
        CaptionTimeline.Frame f = t.at(3_000);
        assertEquals("First line here\nSecond line here", f.text());
        assertEquals(0, f.lines.get(0).speaker);
        assertEquals(1, f.lines.get(1).speaker);
        assertEquals("Second line here\nThird line here", t.at(5_000).text());
        // Two lines at most, ever.
        assertEquals(2, t.at(5_500).lines.size());
        // The line above goes with the newest when the talking stops.
        assertTrue(t.at(11_000).isEmpty());
    }

    @Test public void theNextWordsOfTheSameBreathJoinTheirLine() {
        CaptionTimeline t = new CaptionTimeline();
        CaptionTimeline.Piece a = t.add("And he's through", 0, 1_000, HOLD, null);
        CaptionTimeline.Piece b = t.add("on goal", 0, 2_400, HOLD, a);
        assertEquals("And he's through", t.at(1_000).text());
        assertTrue(t.newest(a));
        assertEquals(2_400, t.nextChange(1_000));
        assertEquals("And he's through on goal", t.at(2_400).text());
        assertTrue(a.startedLine());
        assertFalse(b.startedLine());
        assertTrue(t.newest(b));
        assertFalse(t.newest(a));
        // The line stays for the later words' time too.
        assertEquals("And he's through on goal", t.at(1_000 + HOLD + 500).text());
        assertTrue(t.at(2_400 + HOLD).isEmpty());
        // Words that were to join a line that has since rolled up start their own.
        CaptionTimeline.Piece c = t.add("One", 0, 10_000, HOLD, null);
        t.add("Two", 0, 10_100, HOLD, null);
        t.add("and more", 0, 12_000, HOLD, c);
        assertEquals("One", t.at(10_000).text());
        assertEquals("One\nTwo", t.at(11_500).text());
        assertEquals("Two\nand more", t.at(12_000).text());
    }

    @Test public void aLineIsTheNewestForAMomentHoweverLateTheWordsRun() {
        CaptionTimeline t = new CaptionTimeline();
        // Three lines all due long ago: read one after the other, not flashed past.
        t.add(rep('a', 34), 0, 100, HOLD, null);
        t.add(rep('b', 34), 0, 200, HOLD, null);
        t.add(rep('c', 34), 0, 300, HOLD, null);
        assertEquals(rep('a', 34), t.at(5_000).text());
        // 34 letters are read in a second at the usual rate: the next waits that long.
        long gap = 34 * 500L / 17;
        assertEquals(5_000 + gap, t.nextChange(5_000));
        assertEquals(rep('a', 34), t.at(5_000 + gap - 1).text());
        assertEquals(rep('a', 34) + "\n" + rep('b', 34), t.at(5_000 + gap).text());
        assertEquals(rep('b', 34) + "\n" + rep('c', 34), t.at(5_000 + 2 * gap).text());
        // A short line still has its least, a long one no more than its most.
        CaptionTimeline s = new CaptionTimeline();
        s.add("Yes", 0, 0, HOLD, null);
        s.add("No", 0, 0, HOLD, null);
        assertEquals("Yes", s.at(1_000).text());
        assertEquals("Yes", s.at(1_000 + CaptionTimeline.GAP_LEAST_MS - 1).text());
        assertEquals("Yes\nNo", s.at(1_000 + CaptionTimeline.GAP_LEAST_MS).text());
    }

    @Test public void aBacklogCatchesUp() {
        CaptionTimeline t = new CaptionTimeline();
        for (int i = 0; i < 12; i++) t.add("Line number " + i + " of the backlog here", 0, 100 + i, HOLD, null);
        long now = 5_000;
        t.at(now);
        int steps = 0;
        // While three or more wait, the lines roll at their quickest.
        while (t.waiting() >= CaptionTimeline.BACKLOG) {
            long next = t.nextChange(now);
            assertEquals(CaptionTimeline.GAP_BACKLOG_MS, next - now);
            now = next;
            t.at(now);
            steps++;
        }
        assertEquals(9, steps);
        assertTrue(t.at(now).text().endsWith("Line number 9 of the backlog here"));
    }

    @Test public void aPiecesWordsCanBePutRightWhileItIsTheNewest() {
        CaptionTimeline t = new CaptionTimeline();
        CaptionTimeline.Piece p = t.add("I think we", 0, 1_000, 2_200, null);
        assertEquals("I think we", t.at(1_000).text());
        t.set(p, "I think we should", 2_600);
        assertEquals("I think we should", t.at(1_200).text());
        // The longer hold counts from when it came on.
        assertEquals("I think we should", t.at(3_500).text());
        assertTrue(t.at(3_600).isEmpty());
        // Taken back altogether: nothing of it is drawn.
        CaptionTimeline.Piece q = t.add("Mm", 0, 5_000, 2_200, null);
        assertEquals("Mm", t.at(5_000).text());
        t.set(q, "", 0);
        assertTrue(t.at(5_100).isEmpty());
        // One still waiting can be taken away; one already shown can't.
        CaptionTimeline.Piece w = t.add("Later", 0, 9_000, HOLD, null);
        t.remove(w);
        assertEquals(0, t.waiting());
        assertTrue(t.at(9_500).isEmpty());
    }

    @Test public void theClockCanBeChangedUnderIt() {
        CaptionTimeline t = new CaptionTimeline();
        // On the wall clock: one line showing since 100_000, one due at 102_000.
        t.add("Showing now", 0, 100_000, HOLD, null);
        t.add("Due in two seconds", 0, 102_000, HOLD, null);
        assertEquals("Showing now", t.at(100_000).text());
        // The player's clock reads 40_000 at this moment: everything moves with it.
        t.shift(40_000 - 100_000);
        assertEquals("Showing now", t.at(40_000).text());
        assertEquals(42_000, t.nextChange(40_000));
        assertEquals("Showing now\nDue in two seconds", t.at(42_000).text());
        assertTrue(t.at(42_000 + HOLD).isEmpty());
    }

    @Test public void anotherChannelClearsEverythingAndStoppingDropsOnlyWhatWaits() {
        CaptionTimeline t = new CaptionTimeline();
        CaptionTimeline.Piece p = t.add("On screen", 0, 1_000, HOLD, null);
        t.add("Waiting", 0, 3_000, HOLD, null);
        assertEquals("On screen", t.at(1_000).text());
        t.dropWaiting();
        assertEquals("On screen", t.at(3_000).text());
        assertTrue(p.onScreen());
        t.add("Waiting again", 0, 3_500, HOLD, null);
        t.clear();
        assertFalse(p.onScreen());
        assertTrue(t.at(3_600).isEmpty());
        assertEquals(0, t.pending());
        assertEquals(-1, t.nextChange(3_600));
    }

    @Test public void aLineStaysLongEnoughToRead() {
        // A page's time by its letters still holds for the pieces: 1.2 s at least, six at most.
        assertEquals(1_200, CaptionLines.holdMs(4));
        assertEquals(500 + 34 * 1000 / 17, CaptionLines.holdMs(34));
        assertEquals(6_000, CaptionLines.holdMs(400));
    }

    // ---- lines and pages ----------------------------------------------------------------------------------------

    @Test public void linesAreWithinTheWidthAndBreakAtPhrases() {
        String t = "I think we should go to the shop, and then we can have lunch at home with the others.";
        List<String> ls = CaptionLines.lines(t, 37);
        assertTrue(ls.toString(), ls.size() >= 3);
        for (String l : ls) assertTrue(l, l.length() <= 37);
        assertEquals("I think we should go to the shop,", ls.get(0));
        assertTrue(ls.get(1), ls.get(1).startsWith("and then"));
        for (String l : ls) {
            String last = l.substring(l.lastIndexOf(' ') + 1);
            assertFalse(l, Arrays.asList("the", "to", "of", "a", "with").contains(last));
        }
        assertEquals(Arrays.asList("Yes."), CaptionLines.lines(" Yes. ", 37));
        assertTrue(CaptionLines.lines("", 37).isEmpty());
    }

    @Test public void aPageIsTwoLinesAtMost() {
        String t = "The referee blows for the end of the first half and the players walk off, "
                + "and the crowd gives them a warm round of applause as they go down the tunnel together.";
        List<String[]> pages = CaptionLines.pages(t, 37);
        assertTrue(pages.size() >= 2);
        StringBuilder all = new StringBuilder();
        for (String[] p : pages) {
            assertTrue(p.length >= 1 && p.length <= 2);
            for (String l : p) {
                assertTrue(l, l.length() <= 37);
                all.append(all.length() > 0 ? " " : "").append(l);
            }
        }
        assertEquals(t, all.toString());
        // A narrower screen: shorter lines, more pages, the same words.
        for (String[] p : CaptionLines.pages(t, 22)) for (String l : p) assertTrue(l, l.length() <= 22);
        // A word longer than the line stays whole.
        assertEquals(1, CaptionLines.lines("Supercalifragilisticexpialidocious", 20).size());
    }
}
