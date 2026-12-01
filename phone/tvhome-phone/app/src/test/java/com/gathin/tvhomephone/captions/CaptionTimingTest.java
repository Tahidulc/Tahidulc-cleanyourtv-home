package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The automatic subtitles' timing and layout: against the player's clock, lines and pages, how long each stays. */
public class CaptionTimingTest {
    private static final int TENTH = Pcm.CHUNK;

    private static List<CaptionTimeline.Line> page(int speaker, String... lines) {
        List<CaptionTimeline.Line> out = new ArrayList<>();
        for (String l : lines) out.add(new CaptionTimeline.Line(l, speaker));
        return out;
    }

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

    @Test public void theFamilysTimingMovesWhenAPageShowsWithinASecond() {
        CaptionClock c = new CaptionClock();
        for (int k = 1; k <= 100; k++) c.fed(TENTH, k * 100L);
        long heard = c.wallFor(4_000);
        for (int off : new int[]{-1_000, -250, 0, 500, 1_000}) {
            CaptionTimeline t = new CaptionTimeline();
            t.add(page(0, "He's in on goal"), heard + off);
            assertTrue("early " + off, t.at(heard + off - 1).isEmpty());
            assertEquals("at " + off, "He's in on goal", t.at(heard + off).text());
        }
        assertEquals(1_000, CaptionPrefs.clamp(5_000));
        assertEquals(-1_000, CaptionPrefs.clamp(-5_000));
        assertEquals("As spoken", CaptionPrefs.timingWords(0));
        assertEquals("0.25 s earlier", CaptionPrefs.timingWords(-250));
        assertEquals("1 s later", CaptionPrefs.timingWords(1_000));
    }

    // ---- how long a page stays ----------------------------------------------------------------------------------

    @Test public void aPageStaysAtLeastAsecondAndAfifthAndNeverOverSix() {
        assertEquals(1_200, CaptionLines.holdMs(3));
        assertEquals(6_000, CaptionLines.holdMs(500));
        long mid = CaptionLines.holdMs(40);
        assertTrue(mid > 1_200 && mid < 6_000);
        CaptionTimeline t = new CaptionTimeline();
        // Two full pages, the second due 0.5 s after the first came: the first is not cut under 1.2 s.
        t.add(page(0, "The keeper has come a long way", "out of his goal there"), 1_000);
        t.add(page(0, "And the defender gets back on", "the line just in time"), 1_500);
        assertEquals("The keeper has come a long way\nout of his goal there", t.at(1_000).text());
        assertTrue(t.at(1_500).text().startsWith("The keeper"));
        assertTrue(t.at(2_199).text().startsWith("The keeper"));
        assertTrue(t.at(2_200).text().startsWith("And the defender"));
        assertEquals(2_200 + CaptionLines.holdMs(CaptionLines.letters(new String[]{"And the defender gets back on", "the line just in time"})),
                t.nextChange(2_200));
        // Never past six seconds, however much there is to read.
        CaptionTimeline u = new CaptionTimeline();
        u.add(page(0, rep('x', 60), rep('y', 60)), 0);
        assertFalse(u.at(0).isEmpty());
        assertFalse(u.at(5_999).isEmpty());
        assertTrue(u.at(6_001).isEmpty());
    }

    @Test public void pagesDueTogetherAreReadOneAfterTheOther() {
        CaptionTimeline t = new CaptionTimeline();
        String[] a = {"The ball runs loose in the box", "and he doesn't hesitate"}, b = {"What a strike that was from", "thirty yards out"};
        t.add(page(0, a), 0);
        t.add(page(0, b), 0);
        assertTrue(t.at(10_000).text().startsWith("The ball"));
        // The first had a second page waiting when it came: it is read to its end, not cut at 1.2 s.
        assertTrue(t.at(10_000 + 2_000).text().startsWith("The ball"));
        long end = 10_000 + CaptionLines.holdMs(CaptionLines.letters(a));
        assertTrue(t.at(end).text().startsWith("What a strike"));
    }

    @Test public void aBacklogCatchesUp() {
        CaptionTimeline t = new CaptionTimeline();
        for (int i = 0; i < 5; i++) t.add(page(0, "Page number " + i + " has some words", "to be read before the next"), 0);
        assertTrue(t.at(1_000).text().startsWith("Page number 0"));
        assertTrue(t.at(1_000 + CaptionLines.MIN_MS).text().startsWith("Page number 1"));
    }

    @Test public void twoShortLinesCloseTogetherShareAPageWithDashes() {
        CaptionTimeline t = new CaptionTimeline();
        t.add(page(0, "Did you see that?"), 1_000);
        t.add(page(1, "I did!"), 1_600);
        CaptionTimeline.Frame f = t.at(1_600);
        assertEquals(2, f.lines.size());
        assertEquals("- Did you see that?", f.lines.get(0).text);
        assertEquals("- I did!", f.lines.get(1).text);
        assertEquals(0, f.lines.get(0).speaker);
        assertEquals(1, f.lines.get(1).speaker);
        // One speaker's two short lines run on without dashes.
        CaptionTimeline u = new CaptionTimeline();
        u.add(page(2, "Right."), 0);
        u.add(page(2, "Here we go."), 500);
        assertEquals("Right.\nHere we go.", u.at(500).text());
    }

    @Test public void wordsStillBeingSaidShowUntilAPageComes() {
        CaptionTimeline t = new CaptionTimeline();
        t.partial(page(0, "And he shoots"), 2_000);
        assertTrue(t.at(1_999).isEmpty());
        CaptionTimeline.Frame f = t.at(2_000);
        assertTrue(f.partial);
        assertEquals("And he shoots", f.text());
        assertEquals(-1, new CaptionTimeline().nextChange(0));
        t.clearPartial();
        t.add(page(0, "And he shoots!"), 2_500);
        assertEquals(2_500, t.nextChange(2_000));
        assertFalse(t.at(2_500).partial);
        assertEquals("And he shoots!", t.at(2_500).text());
        t.clear();
        assertTrue(t.at(2_600).isEmpty());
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
