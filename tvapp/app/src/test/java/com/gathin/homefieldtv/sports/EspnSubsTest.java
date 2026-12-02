package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * A substitution as ESPN's summary has it (made up, in the real shape: a key event of type "Substitution" with its two players as
 * participants, the one coming on first): both players' names and ids are read, for their pictures.
 */
@RunWith(RobolectricTestRunner.class)
public class EspnSubsTest {
    private static final String SUMMARY = "{\"header\":{\"competitions\":[{\"competitors\":["
            + "{\"id\":\"359\",\"homeAway\":\"home\",\"score\":\"1\"},{\"id\":\"382\",\"homeAway\":\"away\",\"score\":\"0\"}],"
            + "\"status\":{\"clock\":3780,\"type\":{\"state\":\"in\"}}}]},"
            + "\"keyEvents\":["
            + "{\"id\":\"900001\",\"type\":{\"text\":\"Substitution\"},\"clock\":{\"displayValue\":\"63'\"},\"team\":{\"id\":\"359\"},"
            + "\"participants\":[{\"athlete\":{\"id\":\"301744\",\"displayName\":\"Mateo Voss\"}},{\"athlete\":{\"id\":\"254019\",\"displayName\":\"Eli Brandt\"}}]},"
            + "{\"id\":\"900002\",\"type\":{\"text\":\"Yellow Card\"},\"clock\":{\"displayValue\":\"70'\"},\"team\":{\"id\":\"382\"},"
            + "\"participants\":[{\"athlete\":{\"id\":\"118821\",\"displayName\":\"Rowan Hale\"}}]}]}";

    @Test
    public void aSubstitutionKeepsBothPlayersNamesAndIds() throws Exception {
        Espn.Summary s = Espn.summary(new JSONObject(SUMMARY), "770001");
        String[] sub = null, card = null;
        for (String[] e : s.events) {
            if (e[1].equals("Substitution")) sub = e;
            if (e[1].equals("Yellow Card")) card = e;
        }
        assertTrue(sub != null && sub.length >= 8);
        // the player coming on (participants[0]) and the one going off ([1]), each with his id
        assertEquals("Mateo Voss", sub[2]);
        assertEquals("Eli Brandt", sub[5]);
        assertEquals("301744", sub[6]);
        assertEquals("254019", sub[7]);
        assertEquals("home", sub[3]);
        // a card's player keeps his id too (the first)
        assertTrue(card != null && card.length >= 8);
        assertEquals("118821", card[6]);
        assertEquals("", card[7]);
    }
}
