package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class YearsTest {
    private static Catalog.Title title(String name, boolean series, String year) {
        return new Catalog.Title("p", series, "1", name, "", "", "", "", "", 0, "mkv", "http://x/1", "", "", year);
    }

    private static Catalog.Details released(String date) {
        return new Catalog.Details("", "", "", "", date, "", "", "", "", "", 0, null);
    }

    @Test public void aDateShowsItsWholeYearOrNothing() {
        assertEquals("2026", Years.ofDate("2026-01-05"));
        assertEquals("2026", Years.ofDate("2026"));
        assertEquals("2026", Years.ofDate("05/01/2026"));
        assertEquals("2026", Years.ofDate("26-1-2026"));
        assertEquals("", Years.ofDate("26-1"));
        assertEquals("", Years.ofDate(""));
        assertEquals("", Years.ofDate(null));
        assertEquals("", Years.ofDate("12345678"));
        assertEquals("", Years.ofDate("0026-01-05"));
    }

    @Test public void aSeriesPageNeverShowsHalfADate() {
        // The anime series whose page said "26-1  ·  1 season": its year, or nothing.
        Catalog.Title t = title("Some Anime", true, "");
        assertEquals("", t.year);
        assertEquals("", Years.of(t, released("26-1")));
        assertEquals("2026", Years.of(t, released("2026-01-05")));
        assertEquals("2026", Years.of(t, released("2026")));
        assertEquals("", Years.of(t, released("")));
        assertEquals("", Years.of(t, released(null)));
        assertEquals("", Years.of(t, null));
    }

    @Test public void theCardAndThePageShowTheSameYear() {
        // Saving Private Ryan: the card said 1998 (the playlist's), the page 1999 (the provider's later release date).
        Catalog.Title t = title("Saving Private Ryan (1998)", false, "");
        assertEquals("1998", t.year);
        Catalog.Details d = released("1999-02-26");
        assertEquals(t.year, Years.of(t, d));
        assertEquals(t.year, Years.of(t, d, "1999"));
        assertEquals(t.year, Years.of(t, d, "1998"));
        // The playlist's year field is the card's too.
        Catalog.Title y = title("Saving Private Ryan", false, "1998-07-24");
        assertEquals("1998", Years.of(y, d));
        // A series' run from TMDB when it begins with the card's year; TMDB's (the original) when the playlist has none.
        Catalog.Title s = title("Show (2011)", true, "");
        assertEquals("2011–2019", Years.of(s, null, "2011–2019"));
        assertEquals("1998", Years.of(title("Saving Private Ryan", false, ""), d, "1998"));
        assertEquals("1999", Years.of(title("Saving Private Ryan", false, ""), d, ""));
    }
}
