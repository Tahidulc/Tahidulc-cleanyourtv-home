package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The scores' answers kept in memory (Espn's cache): a day of scoreboards, summaries and tables, as the board and Sports
 * read them, held within a budget of characters, the one used longest ago let go first; never the 200 bodies of up to a
 * few hundred KB each it once kept until it was full.
 */
public class EspnCacheTest {
    @Test public void theAnswersKeptStayWithinTheirBudget() {
        String body = new String(new char[150_000]).replace('\0', 'x');
        for (int i = 0; i < 300; i++) {
            Espn.keep("https://scores.invalid/summary?event=" + i, body, i);
            assertTrue("within the budget: " + Espn.cacheChars(), Espn.cacheChars() <= Espn.CACHE_CHARS);
        }
        // The same address again replaces its answer, never counts it twice.
        long before = Espn.cacheChars();
        Espn.keep("https://scores.invalid/summary?event=299", body, 300);
        assertTrue(Espn.cacheChars() == before);
    }
}
