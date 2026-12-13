package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Continue watching's choice: last watched first, one a title, finished ones (past 95%) let go. */
public class ContinuingTest {
    private static Resume.Point p(String title, long pos, long dur, long at) {
        return new Resume.Point(title, "", title, "", "", pos, dur, at);
    }

    @Test public void lastWatchedFirstOneATitle() {
        List<Resume.Point> out = Continuing.order(Arrays.asList(
                p("a", 10, 100, 1), p("b", 10, 100, 3), p("a", 50, 100, 5), p("c", 10, 0, 2)), 10);
        assertEquals(3, out.size());
        assertEquals("a", out.get(0).title);
        assertEquals(50, out.get(0).position);
        assertEquals("b", out.get(1).title);
        assertEquals("c", out.get(2).title);
    }

    @Test public void finishedAndNamelessLeftOut() {
        assertFalse(Continuing.keep(p("a", 96, 100, 1)));
        assertFalse(Continuing.keep(p("a", 95, 100, 1)));
        assertTrue(Continuing.keep(p("a", 94, 100, 1)));
        assertTrue("length unknown", Continuing.keep(p("a", 5000, 0, 1)));
        assertFalse(Continuing.keep(p("", 1, 100, 1)));
        assertFalse(Continuing.keep(null));
    }

    @Test public void emptyAndCapped() {
        assertTrue(Continuing.order(null, 5).isEmpty());
        assertTrue(Continuing.order(Collections.emptyList(), 5).isEmpty());
        assertEquals(1, Continuing.order(Arrays.asList(p("a", 1, 100, 1), p("b", 1, 100, 2)), 1).size());
    }
}
