package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.gathin.broadcast.CompBug;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** The competition of the match on the board to the name its intro is kept under. */
public class IntroKeysTest {
    @Test public void byTheScoresSlug() {
        assertEquals("pl", IntroKeys.of("eng.1", ""));
        assertEquals("ucl", IntroKeys.of("uefa.champions", null));
        assertEquals("uel", IntroKeys.of("uefa.europa", null));
        assertEquals("uecl", IntroKeys.of("uefa.europa.conf", null));
        assertEquals("laliga", IntroKeys.of("esp.1", null));
        assertEquals("seriea", IntroKeys.of("ita.1", null));
        assertEquals("bundesliga", IntroKeys.of("ger.1", null));
        assertEquals("facup", IntroKeys.of("eng.fa", null));
    }

    @Test public void byTheCompetitionsNameWithNoSlug() {
        assertEquals("pl", IntroKeys.of(null, "English Premier League"));
        assertEquals("ucl", IntroKeys.of("", "UEFA Champions League"));
        assertEquals("uecl", IntroKeys.of("", "UEFA Conference League"));
        assertEquals("laliga", IntroKeys.of("", "Spanish LALIGA"));
        assertEquals("facup", IntroKeys.of("", "English FA Cup"));
    }

    @Test public void competitionsWithNoIntroOfTheirOwnBorrowOne() {
        assertEquals(IntroKeys.FALLBACK, IntroKeys.of("eng.2", "English League Championship"));
        assertEquals(IntroKeys.FALLBACK, IntroKeys.of("eng.league_cup", "English Carabao Cup"));
        assertEquals(IntroKeys.FALLBACK, IntroKeys.of("fra.1", "French Ligue 1"));
        assertEquals(IntroKeys.FALLBACK, IntroKeys.of("sco.1", "Scottish Premiership"));
        assertNull(IntroKeys.of(null, null));
        assertNull(IntroKeys.of((CompBug.Kind) null));
    }

    @Test public void everyKeyHasACompetition() {
        Set<String> found = new HashSet<>();
        for (CompBug.Kind k : CompBug.Kind.values()) {
            String key = IntroKeys.of(k);
            if (key != null) found.add(key);
        }
        assertEquals(new HashSet<>(Arrays.asList(IntroKeys.KEYS)), found);
        assertEquals("pl", IntroKeys.of(CompBug.Kind.PL_US));
        assertEquals("pl", IntroKeys.FALLBACK);
    }
}
