package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

/** Continue watching's "From phone" / "From TV": the device that last wrote a point this TV still has as it was. */
public class OriginsTest {
    private static final String ME = "Homefield TV (Living room)";

    private static JSONObject item(String from, long at, boolean deleted) throws Exception {
        return new JSONObject().put("type", "resume").put("key", "mv:film").put("from", from).put("deleted", deleted)
                .put("data", new JSONObject().put("name", "Film").put("pos", 60_000).put("at", at));
    }

    @Test public void phoneAndOtherTvMarked() throws Exception {
        assertEquals(Origins.PHONE, Origins.label(item("Pixel 9", 500, false), 500, ME));
        assertEquals(Origins.TV, Origins.label(item("Homefield TV (Bedroom)", 500, false), 500, ME));
    }

    @Test public void watchedHereSinceOrByThisTvNotMarked() throws Exception {
        assertEquals("", Origins.label(item("Pixel 9", 500, false), 900, ME));
        assertEquals("", Origins.label(item(ME, 500, false), 500, ME));
        assertEquals("", Origins.label(item("Pixel 9", 500, true), 500, ME));
        assertEquals("", Origins.label(item("", 500, false), 500, ME));
        assertEquals("", Origins.label(null, 500, ME));
        assertEquals("", Origins.label(item("Pixel 9", 0, false), 0, ME));
    }
}
