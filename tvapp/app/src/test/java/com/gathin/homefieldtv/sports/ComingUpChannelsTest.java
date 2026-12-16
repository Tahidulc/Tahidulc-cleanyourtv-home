package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Which channels the Coming up panels may show a game on (Matching): where a channel is from (Britain, abroad, or not
 * said), and whether a broadcaster shows the game: a competition's British broadcaster that Sky's guide, read for the
 * day, doesn't have it on does not (a game no British channel shows), ESPN's channel abroad for it does, and while the
 * guide can't be read every one does, as before. Sky's guide made up here (Channels.answer); made-up clubs; no network.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpChannelsTest {
    private static final long KO = Instant.parse("2026-12-20T16:30:00Z").toEpochMilli();
    private static final String ABROAD = "Made-up Sport USA";
    private String guide;

    @Before public void before() {
        Channels.forget();
        Channels.answer = url -> guide;
    }

    @After public void after() {
        Channels.answer = null;
        Channels.forget();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "7001";
        g.slug = "eng.1";
        g.homeName = g.homeFull = "Harbour Town";
        g.awayName = g.awayFull = "Riverside";
        g.kickoff = KO;
        g.state = Game.PRE;
        g.broadcasts.add(ABROAD);
        return g;
    }

    /** Sky's guide for the day: one "Live" listing on the n-th of its football channels at the kick-off. */
    private static String guide(int n, String title) {
        return "{\"schedule\":[{\"sid\":\"" + Channels.FOOTBALL[n][0] + "\",\"events\":[{\"st\":" + (KO / 1000L - 900L)
                + ",\"d\":9000,\"t\":\"" + title + "\"}]}]}";
    }

    @Test public void aGameNoBritishChannelShowsIsShownAbroad() {
        guide = guide(0, "Live PL: Kestrel Rovers v Harbour Albion");
        Game g = game();
        List<String> onSky = Channels.ukAll(g);
        assertTrue("Sky's guide has it on none of its channels", onSky.isEmpty());
        assertTrue("and it was read for the day", Channels.ukKnown(g));
        List<String> own = Channels.own(g, onSky);
        assertEquals(Collections.singletonList(ABROAD), own);
        for (String rights : Channels.rights(g)) {
            if (Channels.skyChannel(rights) != null) assertFalse(rights + " doesn't show it", Matching.shows(rights, own, onSky, true));
        }
        assertTrue("ESPN's channel abroad for it does", Matching.shows(ABROAD, own, onSky, true));
        assertTrue("a name Sky's guide doesn't cover can't be told", Matching.shows("Made-up Stream", own, onSky, true));
    }

    @Test public void onSkysGuideItIsShownThere() {
        guide = guide(1, "Live PL: Harbour Town v Riverside");
        Game g = game();
        List<String> onSky = Channels.ukAll(g);
        assertEquals(Collections.singletonList(Channels.FOOTBALL[1][1]), onSky);
        List<String> own = Channels.own(g, onSky);
        assertEquals(Arrays.asList(Channels.FOOTBALL[1][1], ABROAD), own);
        assertTrue(Matching.shows(Channels.FOOTBALL[1][1], own, onSky, true));
        assertFalse("another of Sky's channels doesn't", Matching.shows(Channels.FOOTBALL[0][1], own, onSky, true));
    }

    @Test public void withoutSkysGuideEveryBroadcasterMayShowIt() {
        guide = null;
        Game g = game();
        List<String> onSky = Channels.ukAll(g);
        assertTrue(onSky.isEmpty());
        assertFalse(Channels.ukKnown(g));
        for (String rights : Channels.rights(g)) assertTrue(Matching.shows(rights, Channels.own(g, onSky), onSky, false));
    }

    @Test public void whereAChannelIsFrom() {
        assertEquals(2, Matching.country("UK: Sports One HD", "Sports"));
        assertEquals(2, Matching.country("|GB| Sports One", ""));
        assertEquals(2, Matching.country("Sports One HD", "UK | Sports"));
        assertEquals(2, Matching.country("Sports One", "United Kingdom"));
        assertEquals("one of the British football channels by its name", 2, Matching.country(Channels.british().get(0) + " FHD", "Sports"));
        assertEquals(0, Matching.country("US: Sports Net", "Sports"));
        assertEquals(0, Matching.country("IE - Sports One", ""));
        assertEquals(0, Matching.country("|DE| Sport Eins", ""));
        assertEquals(0, Matching.country("Sports Arabic 1", ""));
        assertEquals(0, Matching.country("Sports One", "USA Sports"));
        assertEquals("the name's tag before the group's", 0, Matching.country("US: Sports One", "UK Sports"));
        assertEquals(1, Matching.country("Sports One HD", "Sports"));
        assertEquals(1, Matching.country("Event 03: Harbour Town v Riverside", "Events"));
        assertEquals(1, Matching.country(null, null));
    }
}
