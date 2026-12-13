package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GuideTest {
    @Test public void xmltvTimes() {
        long utc = Guide.time("20261104193000 +0000");
        assertEquals(Guide.time("20261104203000 +0100"), utc);
        assertEquals(Guide.time("20261104143000 -0500"), utc);
        assertEquals(Guide.time("20261104193000"), utc);
        assertEquals(0, Guide.time("nonsense"));
    }

    @Test public void xmltvTimesWorkedOutAsTheCalendarDoes() {
        // time() works the date out without a Calendar: the same answer as one, leap days and month ends too.
        String[] days = {"19700101000000", "20000229123456", "20241231235959", "20250301000000", "21000228120000",
                "20261104193000", "19991231235959", "20260131000000"};
        for (String d : days) {
            java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), java.util.Locale.ROOT);
            c.clear();
            c.set(Integer.parseInt(d.substring(0, 4)), Integer.parseInt(d.substring(4, 6)) - 1, Integer.parseInt(d.substring(6, 8)),
                    Integer.parseInt(d.substring(8, 10)), Integer.parseInt(d.substring(10, 12)), Integer.parseInt(d.substring(12, 14)));
            assertEquals(d, c.getTimeInMillis(), Guide.time(d));
            assertEquals(d, c.getTimeInMillis() - 3600_000L, Guide.time(d + " +0100"));
        }
        // A 31st of a short month rolls on, as the Calendar's does.
        assertEquals(Guide.time("20260303000000"), Guide.time("20260231000000"));
        assertEquals(0, Guide.utcDays(1970, 1, 1));
        assertEquals(20454, Guide.utcDays(2026, 1, 1));
    }

    @Test public void catchUpChannelsKeepTheirPast() {
        java.util.Map<String, Long> since = new java.util.HashMap<>();
        since.put("x:1", 1000L);
        since.put("x:2", 500L);
        // A channel with catch-up keeps what its archive does; one without, from the usual hour back.
        assertEquals(1000L, Guide.earliest(java.util.Arrays.asList("x:1"), 5000L, since));
        assertEquals(5000L, Guide.earliest(java.util.Arrays.asList("m:3"), 5000L, since));
        // The guide's programme shared by several channels: kept as far back as any of them needs.
        assertEquals(500L, Guide.earliest(java.util.Arrays.asList("m:3", "x:1", "x:2"), 5000L, since));
        assertEquals(5000L, Guide.earliest(java.util.Arrays.asList("x:1"), 5000L, null));
        // An archive never shortens the usual hour.
        since.put("x:4", 9000L);
        assertEquals(5000L, Guide.earliest(java.util.Arrays.asList("x:4"), 5000L, since));
    }

    @Test public void nowAndNext() {
        Guide.Builder b = new Guide.Builder();
        b.add(2000, 3000, "B");
        b.add(1000, 2000, "A");
        b.add(3000, 4000, "C");
        Guide.Schedule s = b.build();
        assertEquals("A", s.title[s.at(1500)]);
        assertEquals("B", s.title[s.at(2000)]);
        assertEquals(-1, s.at(500));
        assertEquals(-1, s.at(4500));
        assertEquals("C", s.title[s.after(2500)]);
        assertEquals(-1, s.after(3500));
    }
}
