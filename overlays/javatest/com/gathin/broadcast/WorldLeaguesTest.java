package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Every competition the scores know, by the id a game names it with, and what a programme's words say of one
 * (WorldLeagues): the scoreboard's game found in any competition, "so it always comes up through both ways".
 */
public class WorldLeaguesTest {
    @Test public void aGamesUidNamesItsCompetition() {
        assertEquals("700", WorldLeagues.leagueId("s:600~l:700~e:401879203"));
        assertEquals("3915", WorldLeagues.leagueId("s:600~l:3915~e:401880060~c:401880060"));
        assertEquals("8097", WorldLeagues.leagueId("s:600~l:8097"));
        assertEquals("", WorldLeagues.leagueId("s:600"));
        assertEquals("", WorldLeagues.leagueId(null));
    }

    @Test public void theCompetitionsAreKnownByIdAndByAddressName() {
        assertTrue("some two hundred of them", WorldLeagues.size() >= 200);
        assertEquals("eng.1", WorldLeagues.byId("700").slug);
        assertEquals("eng.3", WorldLeagues.byId("3915").slug);
        assertEquals("English League One", WorldLeagues.bySlug("eng.3").name);
        assertEquals("eng.w.1", WorldLeagues.byId("8097").slug);
        assertNull(WorldLeagues.byId("99999999"));
        assertNull(WorldLeagues.byId(null));
        assertNull(WorldLeagues.bySlug("no.such"));
    }

    @Test public void aTagShortEnoughForAScoreboard() {
        assertEquals("LEAGUE ONE", WorldLeagues.tag(WorldLeagues.bySlug("eng.3")));
        assertEquals("WSL", WorldLeagues.tag(WorldLeagues.bySlug("eng.w.1")));
        assertEquals("EREDIVISIE", WorldLeagues.tag(WorldLeagues.bySlug("ned.1")));
        // None of its own: its short title in capitals, never longer than the board has room for.
        assertEquals("SERIE B", WorldLeagues.tag(WorldLeagues.bySlug("ita.2")));
        assertEquals("PRO LEAGUE", WorldLeagues.tag(WorldLeagues.bySlug("bel.1")));
        for (String id : new String[]{"700", "20524", "3948", "19705", "20525"}) {
            String t = WorldLeagues.tag(WorldLeagues.byId(id));
            assertFalse(id, t.isEmpty());
            assertTrue(id + " " + t, t.length() <= WorldLeagues.TAG_MOST);
            assertEquals(t, t.trim());
        }
        assertEquals("", WorldLeagues.tag(null));
    }

    @Test public void itsLogoAsTheScoresNameIt() {
        assertEquals("https://a.espncdn.com/i/leaguelogos/soccer/500-dark/25.png", WorldLeagues.logo("eng.3", true));
        assertEquals("https://a.espncdn.com/i/leaguelogos/soccer/500/25.png", WorldLeagues.logo("eng.3", false));
        assertNull(WorldLeagues.logo("no.such", true));
    }

    @Test public void everyPhraseNamesACompetitionKnown() {
        for (String slug : WorldLeagues.phraseSlugs()) assertNotNull(slug, WorldLeagues.bySlug(slug));
    }

    @Test public void aLiveProgrammeNamesItsCompetition() {
        assertEquals("eng.3", WorldLeagues.liveCompetition("live efl league one"));
        assertEquals("eng.1", WorldLeagues.liveCompetition("live premier league"));
        assertEquals("eng.1", WorldLeagues.liveCompetition("premier league live"));
        assertEquals("uefa.champions", WorldLeagues.liveCompetition("live uefa champions league"));
        assertEquals("uefa.europa.conf", WorldLeagues.liveCompetition("live uefa europa conference league"));
        assertEquals("uefa.wchampions", WorldLeagues.liveCompetition("live uefa womens champions league"));
        assertEquals("sco.cis", WorldLeagues.liveCompetition("live scottish league cup"));
        assertEquals("eng.league_cup", WorldLeagues.liveCompetition("live carabao cup football"));
        assertEquals("ger.2", WorldLeagues.liveCompetition("live 2 bundesliga"));
        assertEquals("ger.1", WorldLeagues.liveCompetition("live bundesliga"));
        assertEquals("esp.1", WorldLeagues.liveCompetition("laliga en vivo"));
        assertEquals("eng.w.1", WorldLeagues.liveCompetition("live womens super league"));
    }

    @Test public void notLiveOrAReviewOrAnotherSportNamesNone() {
        assertNull("not said to be live", WorldLeagues.liveCompetition("premier league"));
        assertNull(WorldLeagues.liveCompetition("live premier league highlights"));
        assertNull(WorldLeagues.liveCompetition("live premier league darts"));
        assertNull(WorldLeagues.liveCompetition("live premier league review show"));
        assertNull(WorldLeagues.liveCompetition("live scottish premier league classics"));
        assertNull(WorldLeagues.liveCompetition("live world championship snooker"));
        assertNull("the word championship alone is many sports'", WorldLeagues.liveCompetition("live championship"));
        assertNull(WorldLeagues.liveCompetition("live football"));
        assertNull(WorldLeagues.liveCompetition(null));
    }

    @Test public void theDaysWholeListIsWorthALookOnlyWhereFootballMayBeOn() {
        assertTrue(WorldLeagues.worthALook("UK: Kestrel One HD", "UK | General", "Barnsley v Huddersfield", ""));
        assertTrue(WorldLeagues.worthALook("EFL 07: Harbour Town vs Millfield", "Events", "", ""));
        assertTrue(WorldLeagues.worthALook("UK: Kestrel Sports+ 4", "", "", ""));
        assertTrue(WorldLeagues.worthALook("Channel 12", "", "Live Football", ""));
        assertTrue(WorldLeagues.worthALook("Channel 12", "", "National League Live", ""));
        assertFalse(WorldLeagues.worthALook("UK: Riverside Movies HD", "UK | Movies", "The Long Afternoon", "A family moves to the coast."));
        assertFalse(WorldLeagues.worthALook("Kestrel News", "News", "The Evening Report", ""));
        assertFalse(WorldLeagues.worthALook(null, null, null, null));
    }
}
