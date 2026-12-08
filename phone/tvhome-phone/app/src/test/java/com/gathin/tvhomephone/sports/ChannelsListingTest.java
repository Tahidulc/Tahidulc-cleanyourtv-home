package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/**
 * Channels.listing: Sky's "Live" listings matched to ESPN's games as ESPN names the clubs now. Its short names are its
 * own abbreviations ("Man Utd", "PSG", "Boro"), not Sky's ("Man United", "PSG", "Middlesbrough"): matched by the short
 * name alone, half of the British games of 8 December 2026 found no channel (names as ESPN's and Sky's feeds gave them).
 */
public class ChannelsListingTest {
    private static Game game(String homeShort, String homeFull, String awayShort, String awayFull) {
        Game g = new Game();
        g.id = "1";
        g.homeName = homeShort;
        g.homeFull = homeFull;
        g.awayName = awayShort;
        g.awayFull = awayFull;
        return g;
    }

    @Test
    public void espnsAbbreviationsFindSkysListing() {
        assertTrue(Channels.listing("Live UCL: Aston Villa v PSG", game("Aston Villa", "Aston Villa", "PSG", "Paris Saint-Germain")));
        assertTrue(Channels.listing("Live UCL: Man United v RB Leipzig", game("Man Utd", "Manchester United", "RB Leipzig", "RB Leipzig")));
        assertTrue(Channels.listing("Live EFL: West Ham v Middlesbrough", game("West Ham", "West Ham United", "Boro", "Middlesbrough")));
        assertTrue(Channels.listing("Live PL: Spurs v Nott'm Forest", game("Spurs", "Tottenham Hotspur", "Nottm Forest", "Nottingham Forest")));
        assertTrue(Channels.listing("Live PL: C. Palace v Wolves", game("C Palace", "Crystal Palace", "Wolves", "Wolverhampton Wanderers")));
    }

    @Test
    public void whatFoundItBeforeStillDoes() {
        assertTrue(Channels.listing("Live UCL: Bayern v Slavia Prague", game("Bayern", "Bayern Munich", "Slavia Prague", "Slavia Prague")));
        assertTrue(Channels.listing("Live EFL: West Brom v Cardiff City", game("West Brom", "West Bromwich Albion", "Cardiff", "Cardiff City")));
        // the other way round in the listing
        assertTrue(Channels.listing("Live UCL: Villarreal v Sabah", game("Sabah", "Sabah FK", "Villarreal", "Villarreal")));
    }

    @Test
    public void neverAnotherClubOrNotLive() {
        // Manchester City are not Manchester United, whatever word they share.
        assertFalse(Channels.listing("Live UCL: Man United v RB Leipzig", game("Man City", "Manchester City", "RB Leipzig", "RB Leipzig")));
        assertFalse(Channels.listing("Live EFL: West Ham v Middlesbrough", game("Millwall", "Millwall", "Sheffield Utd", "Sheffield United")));
        // highlights and repeats are not the game live
        assertFalse(Channels.listing("PL: Aston Villa v C. Palace Hlts", game("Aston Villa", "Aston Villa", "C Palace", "Crystal Palace")));
        assertFalse(Channels.listing("Live: UCL Goals Show Xtra", game("Aston Villa", "Aston Villa", "PSG", "Paris Saint-Germain")));
    }

    @Test
    public void theUsualShortFormsOfAClub() {
        List<String> united = Channels.shortForms("Manchester United");
        assertTrue(united.contains("man united"));
        assertTrue(united.contains("man utd"));
        assertTrue(Channels.shortForms("Paris Saint-Germain").contains("psg"));
        assertTrue(Channels.shortForms("Wolverhampton Wanderers").contains("wolves"));
        assertFalse(Channels.shortForms("Manchester City").contains("man united"));
        assertTrue(Channels.shortForms("Aston Villa").isEmpty());
        assertTrue(Channels.shortForms(null).isEmpty());
    }
}
