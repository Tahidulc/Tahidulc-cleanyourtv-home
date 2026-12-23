package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What the Sports page writes beside a game being played: the clock in minutes and seconds, as LiveClock gives it. */
public class SportsClockWordsTest {
    @Test public void theFeaturedGamesPillCarriesTheClock() {
        assertEquals("● LIVE 67:23", SportsScreen.liveWords("67:23"));
        assertEquals("● LIVE 45:00 +2", SportsScreen.liveWords("45:00 +2"));
        assertEquals("● LIVE HT", SportsScreen.liveWords("HT"));
        // no clock from the feed yet: the word alone, never a stray space
        assertEquals("● LIVE", SportsScreen.liveWords(""));
        assertEquals("● LIVE", SportsScreen.liveWords(null));
    }

    @Test public void aClubsCardCarriesTheClockAndTheScore() {
        assertEquals("LIVE 67:23 · 2–1", SportsScreen.clubWords("67:23", 2, 1));
        assertEquals("LIVE 90:00 +4 · 0–0", SportsScreen.clubWords("90:00 +4", 0, 0));
        assertEquals("LIVE · 1–3", SportsScreen.clubWords("", 1, 3));
    }

    @Test public void theClockItselfIsMinutesAndSecondsAtAGivenMoment() {
        Game g = new Game();
        g.id = "scw1";
        g.state = Game.LIVE;
        g.period = 2;
        g.clock = 67 * 60 + 23;
        long now = 1_700_000_000_000L;
        String first = LiveClock.words(g, now);
        assertEquals("67:23", first);
        // going on between the feed's reads
        assertEquals("67:25", LiveClock.words(g, now + 2_000L));
        g.halftime = true;
        assertEquals("HT", LiveClock.words(g, now + 3_000L));
        g.halftime = false;
        g.state = Game.POST;
        assertEquals("FT", LiveClock.words(g, now + 4_000L));
    }
}
