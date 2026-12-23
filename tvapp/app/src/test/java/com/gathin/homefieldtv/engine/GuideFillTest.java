package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * A guide row that has run out filled from its channel's own short guide: when a row counts as run out, how the
 * server's answer is read, and that what came goes after the programmes the guide had, never over them.
 */
public class GuideFillTest {
    private static final long H = 3600_000L, T = 1_800_000_000_000L;

    private static Guide.Schedule two() {
        return new Guide.Schedule(new long[]{T, T + H}, new long[]{T + H, T + 2 * H}, new String[]{"One", "Two"}, new String[]{"", "about two"});
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String listing(String title, long start, long stop) {
        return "{\"title\":\"" + b64(title) + "\",\"description\":\"" + b64("About " + title) + "\",\"start_timestamp\":" + start / 1000
                + ",\"stop_timestamp\":" + stop / 1000 + "}";
    }

    @Test public void aRowHasRunOutWhenNothingEndsLaterThanHalfAnHourOn() {
        assertTrue("no guide at all", GuideFill.runOut(null, T));
        assertTrue(GuideFill.runOut(new Guide.Schedule(new long[0], new long[0], new String[0], new String[0]), T));
        assertFalse(GuideFill.runOut(two(), T));
        assertFalse("forty minutes left", GuideFill.runOut(two(), T + 2 * H - 40 * 60_000L));
        assertTrue("twenty minutes left", GuideFill.runOut(two(), T + 2 * H - 20 * 60_000L));
        assertTrue("over", GuideFill.runOut(two(), T + 3 * H));
    }

    @Test public void theServersAnswerIsReadByStartWithItsBase64Words() {
        String body = "{\"epg_listings\":[" + listing("Later", T + 3 * H, T + 4 * H) + "," + listing("Sooner", T + 2 * H, T + 3 * H)
                + ",{\"title\":\"\",\"start_timestamp\":1,\"stop_timestamp\":2},{\"title\":\"" + b64("No times") + "\"}]}";
        GuideFill.Item[] items = GuideFill.parse(body);
        assertEquals(2, items.length);
        assertEquals("Sooner", items[0].title);
        assertEquals("About Sooner", items[0].desc);
        assertEquals(T + 2 * H, items[0].start);
        assertEquals("Later", items[1].title);
        assertEquals(0, GuideFill.parse("not json").length);
        assertEquals(0, GuideFill.parse(null).length);
        assertEquals(0, GuideFill.parse("{\"epg_listings\":[]}").length);
    }

    @Test public void whatCameGoesAfterTheGuidesOwnProgrammesNeverOverThem() {
        Guide.Schedule s = two();
        GuideFill.Item[] items = {
                new GuideFill.Item(T, T + H, "Other one", ""),
                // Began during "Two" and runs on past it: from where "Two" ends.
                new GuideFill.Item(T + H + 30 * 60_000L, T + 3 * H, "Runs on", "d"),
                new GuideFill.Item(T + 3 * H, T + 4 * H, "Next", ""),
        };
        Guide.Schedule m = GuideFill.merge(s, items, T + H);
        assertEquals(4, m.start.length);
        assertEquals("One", m.title[0]);
        assertEquals("Two", m.title[1]);
        assertEquals("about two", m.desc[1]);
        assertEquals("Runs on", m.title[2]);
        assertEquals(T + 2 * H, m.start[2]);
        assertEquals(T + 3 * H, m.stop[2]);
        assertEquals("Next", m.title[3]);
        assertEquals(3, m.at(T + 3 * H + 1));
        // Nothing later than it has: the schedule itself.
        assertSame(s, GuideFill.merge(s, new GuideFill.Item[]{new GuideFill.Item(T, T + 2 * H, "Old", "")}, T + H));
        assertSame(s, GuideFill.merge(s, new GuideFill.Item[0], T + H));
    }

    @Test public void aChannelWithNoGuideGetsWhatIsStillOn() {
        GuideFill.Item[] items = {
                new GuideFill.Item(T - 5 * H, T - 4 * H, "Long over", ""),
                new GuideFill.Item(T - 30 * 60_000L, T + 30 * 60_000L, "On now", ""),
                new GuideFill.Item(T + 30 * 60_000L, T + H, "Next", ""),
        };
        Guide.Schedule m = GuideFill.merge(null, items, T);
        assertEquals(2, m.start.length);
        assertEquals("On now", m.title[0]);
        assertEquals(0, m.at(T));
        assertEquals("", m.pic(0));
    }
}
