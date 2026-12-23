package com.gathin.tvhomephone.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The recogniser's words made into lines: each word shown once, in its place and at its time, whoever says it. */
public class CaptionFlowTest {
    /** A screen and a clock: the words are due when their sound is heard, which is offset after their place in it. */
    private static final class Deck implements CaptionFlow.Host {
        final CaptionTimeline timeline = new CaptionTimeline();
        final CaptionFlow flow = new CaptionFlow(timeline, this);
        long offset, lag = 600;
        int chars = 37;
        boolean colours = true;
        /** Stretches of speech: {from ms, to ms, speaker}. */
        long[][] talk = {};

        @Override public long due(long posMs) {
            return posMs + offset;
        }

        @Override public int speakerAt(long posMs) {
            for (long[] t : talk) if (posMs >= t[0] && posMs < t[1]) return (int) t[2];
            return -1;
        }

        @Override public long stretchAt(long posMs) {
            for (long[] t : talk) if (posMs >= t[0] && posMs < t[1]) return t[0];
            return -1;
        }

        @Override public int lineChars() {
            return chars;
        }

        @Override public boolean colours() {
            return colours;
        }

        @Override public long lagMs() {
            return lag;
        }

        String at(long now) {
            return timeline.at(now).text();
        }
    }

    private static long[] ms(long... v) {
        return v;
    }

    /** Ends for the words: each takes 300 ms to say, or ends 50 ms before the next begins when that is sooner. */
    private static long[] ends(long[] starts) {
        long[] e = new long[starts.length];
        for (int i = 0; i < e.length; i++) {
            e[i] = starts[i] + 300;
            if (i + 1 < e.length) e[i] = Math.max(starts[i], Math.min(e[i], starts[i + 1] - 50));
        }
        return e;
    }

    @Test public void wordsKnownAheadComeOnWithTheirSoundAndAFinishedSentenceIsNotShownTwice() {
        // The sound is read four seconds ahead: what the recogniser says now is heard later.
        Deck d = new Deck();
        long[] s = ms(5_000, 5_300, 5_700, 5_900);
        d.flow.partial("good evening and welcome", s, ends(s), 6_300, true);
        // Nothing before its first word is heard.
        assertEquals("", d.at(2_000));
        assertEquals("", d.at(4_999));
        assertEquals(5_000, d.timeline.nextChange(4_999));
        // Then the line, whole: its words came close together.
        assertEquals("Good evening and welcome", d.at(5_000));
        // The recogniser goes on, and finishes: the same line grows; nothing is said a second time.
        s = ms(5_000, 5_300, 5_700, 5_900, 6_300, 6_450, 6_600);
        d.flow.partial("good evening and welcome to the news", s, ends(s), 7_200, true);
        assertEquals("Good evening and welcome to the news", d.at(5_400));
        d.flow.line("good evening and welcome to the news", s, ends(s), 7_600, true);
        assertEquals("Good evening and welcome to the news.", d.at(5_600));
        assertEquals(6_900, d.flow.lastEnd());
        d.at(7_000);
        // The next sentence goes under it when its own first word is heard.
        s = ms(8_200, 8_500, 8_800, 9_000, 9_300);
        d.flow.partial("here are the main stories", s, ends(s), 9_800, true);
        assertEquals("Good evening and welcome to the news.", d.at(8_100));
        assertEquals("Good evening and welcome to the news.\nHere are the main stories", d.at(8_200));
        d.flow.line("here are the main stories", s, ends(s), 10_200, true);
        assertEquals("Good evening and welcome to the news.\nHere are the main stories.", d.at(8_400));
        assertEquals(0, d.timeline.lateMs());
    }

    @Test public void lateWordsComeOnAtOnceAndGrowWhereTheyAre() {
        // The phone's own recogniser on the speaker's sound: no times, words a second behind.
        Deck d = new Deck();
        d.offset = 1_500;
        long now = 12_000;
        d.flow.partial("Good", null, null, now - 1_500, false);
        assertEquals("Good", d.at(now));
        d.flow.partial("Good evening", null, null, now - 1_100, false);
        assertEquals("Good evening", d.at(now + 400));
        d.flow.partial("Good evening everyone", null, null, now - 700, false);
        assertEquals("Good evening everyone", d.at(now + 800));
        // The finished sentence with its own marks: put right in place, shown once.
        d.flow.line("Good evening, everyone.", null, null, now - 300, false);
        assertEquals("Good evening, everyone.", d.at(now + 1_200));
        // What is said next goes on after it while the line has room, and the recogniser changing its mind about the
        // newest words is followed; the sentence already there is not touched.
        d.flow.partial("I think we", null, null, now + 1_000, false);
        assertEquals("Good evening, everyone. I think we", d.at(now + 2_600));
        d.flow.partial("I thank you", null, null, now + 1_300, false);
        assertEquals("Good evening, everyone. I thank you", d.at(now + 2_900));
        // No room for the rest: it starts the next line and the first rolls up.
        d.flow.line("I thank you all for coming.", null, null, now + 2_500, false);
        assertEquals("Good evening, everyone. I thank you\nall for coming.", d.at(now + 4_100));
    }

    @Test public void aLongSentenceRollsAndWhatHasRolledIsLeftAlone() {
        Deck d = new Deck();
        d.offset = 1_500;
        long t = 20_000;
        String said = "";
        String[] words = ("the weather tomorrow will be mostly dry with sunny spells across the south and a few showers in the"
                + " north later on").split(" ");
        String last = "";
        for (int i = 0; i < words.length; i++) {
            said += (i > 0 ? " " : "") + words[i];
            d.flow.partial(said, null, null, t - 1_400, false);
            last = d.at(t);
            for (String line : last.split("\n")) assertTrue(line, line.length() <= 37);
            assertTrue(last.split("\n").length <= 2);
            t += 300;
        }
        // The finished sentence says the first words differently: the lines that rolled up or away are not redrawn,
        // and nothing of the sentence comes on a second time.
        d.flow.line("The weather tomorrow will be mostly dry with sunny spells across the south, and a few showers in the"
                + " north later on.", null, null, t - 1_400, false);
        String end = d.at(t);
        assertEquals(last.split("\n")[0], end.split("\n")[0]);
        assertTrue(end, end.endsWith("later on."));
        long later = t;
        for (int i = 0; i < 20; i++) {
            later += 300;
            String now = d.at(later);
            assertFalse(now, now.toLowerCase().contains("the weather"));
            assertFalse(now, now.toLowerCase().contains("sunny"));
        }
        assertEquals(0, d.timeline.waiting());
    }

    @Test public void anotherSpeakerStartsALineWithADashInTheirColour() {
        Deck d = new Deck();
        d.talk = new long[][]{{4_900, 6_600, 0}, {7_000, 8_200, 1}, {8_600, 9_900, 0}};
        long[] s = ms(5_000, 5_300, 5_600, 5_900, 6_200);
        d.flow.line("did you see the match", s, ends(s), 7_000, true);
        assertEquals("Did you see the match?", d.at(5_000));
        assertEquals(0, d.timeline.at(5_000).lines.get(0).speaker);
        s = ms(7_100, 7_400, 7_600, 7_800);
        d.flow.line("yes i did", ms(7_100, 7_400, 7_600), ends(ms(7_100, 7_400, 7_600)), 8_600, true);
        CaptionTimeline.Frame f = d.timeline.at(7_100);
        assertEquals("Did you see the match?\n- Yes I did", f.text());
        assertEquals(1, f.lines.get(1).speaker);
        // The first comes back: a dash again, their own colour again.
        s = ms(8_700, 9_000, 9_200, 9_400, 9_600);
        d.flow.line("what did you think of it", ms(8_700, 8_900, 9_100, 9_300, 9_500, 9_700),
                ends(ms(8_700, 8_900, 9_100, 9_300, 9_500, 9_700)), 10_400, true);
        f = d.timeline.at(8_700);
        assertEquals("- Yes I did\n- What did you think of it?", f.text());
        assertEquals(1, f.lines.get(0).speaker);
        assertEquals(0, f.lines.get(1).speaker);
        // With speakers not told apart there are no dashes and one colour.
        Deck plain = new Deck();
        plain.colours = false;
        plain.talk = d.talk;
        s = ms(5_000, 5_300, 5_600, 5_900, 6_200);
        plain.flow.line("did you see the match", s, ends(s), 7_000, true);
        plain.flow.line("yes i did", ms(7_100, 7_400, 7_600), ends(ms(7_100, 7_400, 7_600)), 8_600, true);
        plain.at(5_000);
        f = plain.timeline.at(7_100);
        assertEquals("Did you see the match? Yes I did", f.text());
        assertEquals(0, f.lines.get(0).speaker);
    }

    @Test public void twoSpeakersInOneAnswerAreTwoLines() {
        // The recogniser ran two people's words together; the sound says where one stopped.
        Deck d = new Deck();
        d.talk = new long[][]{{900, 2_300, 0}, {2_500, 4_000, 1}};
        d.flow.line("are you coming with us not this time", ms(1_000, 1_300, 1_600, 1_900, 2_050, 2_600, 2_900, 3_200),
                ends(ms(1_000, 1_300, 1_600, 1_900, 2_050, 2_600, 2_900, 3_200)), 4_000, true);
        assertEquals("Are you coming with us", d.at(1_000));
        CaptionTimeline.Frame f = d.timeline.at(2_600);
        assertEquals("Are you coming with us\n- not this time?", f.text());
        assertEquals(0, f.lines.get(0).speaker);
        assertEquals(1, f.lines.get(1).speaker);
    }

    @Test public void wordsAfterAPauseComeOnAtTheirOwnTime() {
        Deck d = new Deck();
        // "and the winner is" … a second and a half … "the red team"
        long[] s = ms(3_000, 3_200, 3_400, 3_800, 5_600, 5_800, 6_000);
        d.flow.partial("and the winner is the red team", s, ends(s), 6_500, true);
        assertEquals("And the winner is", d.at(3_000));
        assertEquals("And the winner is", d.at(5_500));
        // On the same line, not before they are said.
        assertEquals(5_600, d.timeline.nextChange(5_500));
        assertEquals("And the winner is the red team", d.at(5_600));
    }

    @Test public void untimedWordsAreTimedByTheSoundHeardLessTheLag() {
        // Read ahead, but the recogniser gives no times: each new word is placed just before the sound it had heard,
        // less its measured lag.
        Deck d = new Deck();
        d.lag = 800;
        d.flow.partial("Hello", null, null, 10_000, false);
        // "Hello" takes 410 ms to say: begun at 10_000 - 800 - 410.
        long due = 10_000 - 800 - CaptionFlow.sayMs("Hello");
        assertEquals("", d.at(due - 1));
        assertEquals("Hello", d.at(due));
        // Two new words at once are laid back from the same place, in order; the first keeps the time it had.
        d.flow.partial("Hello there everybody", null, null, 12_000, false);
        long there = 12_000 - 800 - CaptionFlow.sayMs("everybody") - CaptionFlow.sayMs("there");
        assertEquals("Hello", d.at(there - 1));
        assertEquals("Hello there everybody", d.at(there));
        // A measured lag longer than the look-ahead only makes them late, never out of order.
        assertTrue(d.timeline.lateMs() >= 0);
    }

    @Test public void numbersAreWrittenInFiguresAndSentencesEndAtPauses() {
        Deck d = new Deck();
        long[] s = ms(1_000, 1_250, 1_500, 1_750, 2_000, 2_250, 2_500, 2_750, 3_000);
        d.flow.line("there were twenty five thousand people at the game", s, ends(s), 4_000, true);
        assertEquals("There were 25,000 people at the game.", d.at(1_000));
        // The offline model says no full stops: a pause where it reads as a sentence is one, and the next word starts
        // the next sentence with its capital.
        Deck e = new Deck();
        s = ms(1_000, 1_200, 1_400, 1_600, 1_800, 2_000, 3_200, 3_400, 3_600);
        e.flow.partial("we will be back after the break see you then", ms(1_000, 1_200, 1_400, 1_600, 1_800, 2_000, 2_200,
                3_400, 3_600, 3_800), ends(ms(1_000, 1_200, 1_400, 1_600, 1_800, 2_000, 2_200, 3_400, 3_600, 3_800)),
                4_200, true);
        assertEquals("We will be back after the break.", e.at(1_000));
        assertEquals("We will be back after the break.", e.at(3_399));
        assertEquals("We will be back after the break.\nSee you then", e.at(3_400));
        // The phone's own recogniser writes its own marks: nothing is added inside its sentences.
        Deck f = new Deck();
        f.offset = 1_500;
        f.flow.partial("We'll be back after the break see you then", null, null, 9_000, false);
        assertEquals("We'll be back after the break see", f.at(10_500));
        assertEquals("We'll be back after the break see\nyou then", f.at(11_700));
    }

    @Test public void noiseAndWordsTakenBackAreNotShown() {
        Deck d = new Deck();
        d.offset = 1_500;
        // Only the little sounds a crowd is heard as: nothing.
        d.flow.partial("uh the", null, null, 3_000, false);
        assertEquals("", d.at(5_000));
        d.flow.line("", null, null, 3_500, false);
        assertEquals("", d.at(5_500));
        assertEquals(0, d.timeline.pending());
        // Words that came on and were then taken back as unsure are taken off again.
        d.flow.partial("Mister", null, null, 6_000, false);
        assertEquals("Mister", d.at(7_500));
        d.flow.line("", null, null, 6_500, false);
        assertEquals("", d.at(7_600));
        // Words still waiting for their time when the recogniser drops them never come on.
        Deck e = new Deck();
        long[] s = ms(9_000, 9_300);
        e.flow.partial("hello there", s, ends(s), 9_800, true);
        e.flow.line("", null, null, 10_000, true);
        assertEquals("", e.at(9_500));
        assertEquals(0, e.timeline.pending());
    }

    @Test public void anotherChannelStartsClean() {
        Deck d = new Deck();
        long[] s = ms(5_000, 5_300, 5_700, 5_900);
        d.flow.partial("good evening and welcome", s, ends(s), 6_300, true);
        assertEquals("Good evening and welcome", d.at(5_000));
        // The caller clears both; the old channel's words, on screen or waiting, are gone, and a new sentence starts
        // with a capital and no dash.
        d.flow.clear();
        d.timeline.clear();
        assertEquals("", d.at(5_100));
        assertEquals(-1, d.flow.lastEnd());
        s = ms(900, 1_200, 1_500);
        d.talk = new long[][]{{800, 2_000, 2}};
        d.flow.partial("and now sport", s, ends(s), 1_900, true);
        assertEquals("And now sport", d.at(6_000));
    }
}
