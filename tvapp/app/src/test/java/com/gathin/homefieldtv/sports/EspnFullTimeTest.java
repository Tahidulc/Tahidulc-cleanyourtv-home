package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.time.ZoneId;

/**
 * ESPN's statuses as the board's game reads them (MatchEnd.espn): full time however ESPN says it is over (post, a
 * full-time or final name, completed, "FT"), never counted on as play; half time and the break before extra time are
 * breaks, not full time. Made-up games in ESPN's real shape.
 */
@RunWith(RobolectricTestRunner.class)
public class EspnFullTimeTest {
    private static Game parse(String name, String state, boolean completed, String shortDetail, int period) throws Exception {
        String json = "{\"id\":\"9100002\",\"date\":\"2026-12-12T15:00Z\",\"competitions\":[{"
                + "\"status\":{\"period\":" + period + ",\"displayClock\":\"90'+4'\",\"clock\":5400,\"type\":{\"state\":\"" + state
                + "\",\"completed\":" + completed + ",\"shortDetail\":\"" + shortDetail + "\",\"name\":\"" + name + "\"}},"
                + "\"competitors\":["
                + "{\"homeAway\":\"home\",\"score\":\"2\",\"team\":{\"id\":\"9201\",\"abbreviation\":\"HLT\",\"displayName\":\"Hollins Town\"}},"
                + "{\"homeAway\":\"away\",\"score\":\"1\",\"team\":{\"id\":\"9202\",\"abbreviation\":\"BRK\",\"displayName\":\"Brookfield Rovers\"}}]}]}";
        return Espn.parse(new JSONObject(json), ZoneId.of("Europe/London"));
    }

    @Test public void overHoweverEspnSaysIt() throws Exception {
        assertEquals(Game.POST, parse("STATUS_FULL_TIME", "post", true, "FT", 2).state);
        Game stillIn = parse("STATUS_FULL_TIME", "in", false, "90'+4'", 2);
        assertEquals(Game.POST, stillIn.state);
        assertEquals("FT", stillIn.detail);
        assertEquals(Game.POST, parse("STATUS_FINAL_AET", "in", false, "AET", 4).state);
        assertEquals(Game.POST, parse("STATUS_IN_PROGRESS", "in", true, "90'+4'", 2).state);
        assertEquals(Game.POST, parse("STATUS_IN_PROGRESS", "in", false, "FT", 2).state);
        assertEquals(2, parse("STATUS_FULL_TIME", "in", false, "90'+4'", 2).homeScore);
    }

    @Test public void playAndBreaksAreNotOver() throws Exception {
        Game play = parse("STATUS_SECOND_HALF", "in", false, "90'+4'", 2);
        assertEquals(Game.LIVE, play.state);
        assertFalse(play.halftime);
        Game ht = parse("STATUS_HALFTIME", "in", false, "HT", 1);
        assertEquals(Game.LIVE, ht.state);
        assertTrue(ht.halftime);
        // The end of normal time before extra time: a break (the board shows it, then extra time), never full time.
        Game et = parse("STATUS_END_OF_REGULATION", "in", false, "90'+5'", 2);
        assertEquals(Game.LIVE, et.state);
        assertTrue(et.halftime);
        Game pens = parse("STATUS_SHOOTOUT", "in", false, "PEN", 5);
        assertEquals(Game.LIVE, pens.state);
    }
}
