package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * A guide told unchanged by its programmes alone (the streamer's log: "guide.fetch 58542 ms changed" on every refresh, the
 * provider's XMLTV made afresh with the time in its head): the head before and in the opening tv tag (the declaration, a
 * comment, generator and date) left out of its digest, however the body comes in pieces; a changed programme still
 * changes it; an answer with no tv tag digested whole. Invented guides.
 */
public class GuideDigestTest {
    private static final String BODY = "\n  <channel id=\"one.example\"><display-name>One</display-name></channel>\n"
            + "  <programme start=\"20261213090000 +0000\" stop=\"20261213100000 +0000\" channel=\"one.example\">"
            + "<title>Morning</title></programme>\n</tv>\n";

    private static String guide(String date, String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!-- made " + date + " -->\n<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n"
                + "<tv date=\"" + date + "\" generator-info-name=\"Made > Up\" generator-info-url=\"http://provider.example/\">" + body;
    }

    /** The digest as Fetch works it out: the body fed in pieces of n bytes. */
    private static String inPieces(String text, int n) throws Exception {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        GuideDigest g = new GuideDigest(MessageDigest.getInstance("MD5"));
        for (int i = 0; i < b.length; i += n) g.update(b, i, Math.min(n, b.length - i));
        return g.hex();
    }

    @Test(timeout = 10_000) public void theGeneratorsTimeInTheHeadIsLeftOut() throws Exception {
        String a = guide("20261213095100", BODY), b = guide("20261213112233", BODY);
        assertNotEquals("the raw bodies differ", a, b);
        assertEquals(GuideDigest.of(a.getBytes(StandardCharsets.UTF_8)), GuideDigest.of(b.getBytes(StandardCharsets.UTF_8)));
        // However the body comes off the line.
        for (int n : new int[]{1, 3, 7, 64, 4096}) assertEquals(GuideDigest.of(a.getBytes(StandardCharsets.UTF_8)), inPieces(b, n));
    }

    @Test(timeout = 10_000) public void aChangedProgrammeStillChangesIt() {
        String a = guide("20261213095100", BODY), b = guide("20261213095100", BODY.replace("Morning", "Evening"));
        assertNotEquals(GuideDigest.of(a.getBytes(StandardCharsets.UTF_8)), GuideDigest.of(b.getBytes(StandardCharsets.UTF_8)));
    }

    @Test(timeout = 10_000) public void onlyTheTvTagItselfNotATvgOrAChannelId() {
        assertTrue(GuideDigest.isTvTag(('<' << 24) | ('t' << 16) | ('v' << 8) | ' '));
        assertTrue(GuideDigest.isTvTag(('<' << 24) | ('t' << 16) | ('v' << 8) | '>'));
        assertFalse(GuideDigest.isTvTag(('<' << 24) | ('t' << 16) | ('v' << 8) | 'g'));
        // No tv tag at all (not a guide): digested whole, so any change counts.
        String x = "#EXTM3U\n#EXTINF:-1,One\nhttp://provider.example/1\n";
        assertNotEquals(GuideDigest.of(x.getBytes(StandardCharsets.UTF_8)), GuideDigest.of((x + "#").getBytes(StandardCharsets.UTF_8)));
    }
}
