package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Random;

/**
 * Matching's guide look (rows: every channel's programme on now, for each game looked up) without folding every
 * programme's words: the whole-word test and the pass over the programmes that can't name both clubs answer as before.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchingWordsTest {
    private static final String[] PIECES = {"Arsenal", "Chelsea", "Man", "Utd", "United", "Manchester", "City", "&", "and", "v", "vs",
            "Live", "Premier", "League", "Football", "Spurs", "Tottenham", "Hotspur", "Brighton", "Hove", "Albion", "Inter", "Milan",
            "PSG", "Paris", "Saint-Germain", "Atlético", "Madrid", "Mönchengladbach", "Borussia", "F.C.", "FC", "3pm", "15:00", "-", ",",
            ".", "'", "(", ")", "  ", "\u00a0", "Ünited", "ARSENAL", "chelsea!", "Wolves", "Wolverhampton", "Wanderers", "Q&A", "News"};

    private static String text(Random r) {
        StringBuilder b = new StringBuilder();
        int n = r.nextInt(12);
        for (int i = 0; i < n; i++) {
            if (i > 0 && r.nextInt(4) > 0) b.append(' ');
            b.append(PIECES[r.nextInt(PIECES.length)]);
        }
        return b.toString();
    }

    @Test public void aWholeWordIsFoundAsBefore() {
        Random r = new Random(3);
        String[] names = {"", "man utd", "arsenal", "a", "and", "utd", "man", "chelsea fc", " ", "x"};
        for (int k = 0; k < 20_000; k++) {
            String w = Matching.words(text(r));
            if (r.nextInt(20) == 0) w = r.nextBoolean() ? "  " : "";
            for (String n : names) assertEquals("\"" + w + "\" / \"" + n + "\"", w.contains(" " + n + " "), Matching.whole(w, n));
        }
    }

    @Test public void aProgrammePassedOverCouldNotNameTheClubs() {
        Random r = new Random(7);
        String[][][] games = {
                {Matching.clubNames("Arsenal", "Arsenal"), Matching.clubNames("Chelsea", "Chelsea")},
                {Matching.clubNames("Man Utd", "Manchester United"), Matching.clubNames("Man City", "Manchester City")},
                {Matching.clubNames("Brighton", "Brighton & Hove Albion"), Matching.clubNames("Wolves", "Wolverhampton Wanderers")},
                {Matching.clubNames("Atlético", "Atlético Madrid"), Matching.clubNames("Inter", "Internazionale")},
                {new String[]{"and", "x"}, new String[]{""}},
                {new String[0], new String[]{"arsenal"}},
        };
        int passed = 0, named = 0;
        for (int k = 0; k < 30_000; k++) {
            String title = text(r), desc = r.nextInt(3) == 0 ? "" : text(r);
            for (String[][] clubs : games) {
                boolean was = Matching.names(Matching.words(title + " " + desc), clubs);
                boolean may = Matching.mayName(title, desc, clubs);
                if (was) {
                    named++;
                    assertTrue("passed over, but named: \"" + title + "\" / \"" + desc + "\"", may);
                }
                if (!may) passed++;
            }
        }
        assertTrue("some named: " + named, named > 100);
        assertTrue("most passed over: " + passed, passed > 30_000);
        assertFalse(Matching.mayName("Antiques Roadshow", "Experts visit a stately home.", games[0]));
        assertTrue(Matching.mayName("Arsenal v Chelsea", "", games[0]));
    }
}
