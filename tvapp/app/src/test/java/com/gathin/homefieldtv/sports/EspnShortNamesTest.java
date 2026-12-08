package com.gathin.homefieldtv.sports;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.homefieldtv.engine.Channel;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * The board's game for the channel playing (Matching.gameOn) and Sky's listings (Channels.listing), with ESPN's short
 * names as it gives them now: its own abbreviations ("Man Utd", "PSG", "Boro"), which neither the channels nor Sky's
 * guide use. Names as ESPN's scoreboard and Sky's guide gave them for the evening of 8 December 2026.
 */
public class EspnShortNamesTest {
    private static final long KO = 1_796_760_000_000L;   // 8 Dec 2026 20:00 UTC
    private static final long NOW = KO + 30 * 60_000L;

    private static Game game(String id, String homeShort, String homeFull, String awayShort, String awayFull) {
        Game g = new Game();
        g.id = id;
        g.homeName = homeShort;
        g.homeFull = homeFull;
        g.awayName = awayShort;
        g.awayFull = awayFull;
        g.state = Game.LIVE;
        g.kickoff = KO;
        return g;
    }

    private static final Game UNITED = game("401915371", "Man Utd", "Manchester United", "RB Leipzig", "RB Leipzig");
    private static final Game VILLA = game("401915286", "Aston Villa", "Aston Villa", "PSG", "Paris Saint-Germain");
    private static final Game BARCA = game("401915285", "Barcelona", "Barcelona", "Man City", "Manchester City");
    private static final Game HAMMERS = game("401880106", "West Ham", "West Ham United", "Boro", "Middlesbrough");
    private static final List<Game> TONIGHT = Arrays.asList(VILLA, BARCA, UNITED, HAMMERS);

    private static Channel channel(String name) {
        return new Channel("x:1", name, "UK | Events", "", "http://provider.invalid/live/1.ts", "", null, null, 0);
    }

    @Test
    public void anEventChannelInTheUsualShortForm() {
        assertSame(UNITED, Matching.gameOn(null, channel("UK EVENTS 03: Man United v RB Leipzig"), NOW, TONIGHT));
        assertSame(UNITED, Matching.gameOn(null, channel("UK| EVENT 7 - Man Utd vs RB Leipzig HD"), NOW, TONIGHT));
        assertSame(VILLA, Matching.gameOn(null, channel("EPL 03: Aston Villa v PSG"), NOW, TONIGHT));
        assertSame(BARCA, Matching.gameOn(null, channel("UCL 05: Barcelona v Manchester City"), NOW, TONIGHT));
        assertNull(Matching.gameOn(null, channel("UK: Sky Sports Main Event FHD"), NOW, TONIGHT));
    }

    @Test
    public void skysListingsFindTheGame() {
        assertTrue(Channels.listing("Live UCL: Aston Villa v PSG", VILLA));
        assertTrue(Channels.listing("Live UCL: Man United v RB Leipzig", UNITED));
        assertTrue(Channels.listing("Live EFL: West Ham v Middlesbrough", HAMMERS));
        assertTrue(Channels.listing("Live UCL: Bayern v Slavia Prague", game("2", "Bayern", "Bayern Munich", "Slavia Prague", "Slavia Prague")));
        assertFalse(Channels.listing("Live UCL: Man United v RB Leipzig", game("3", "Man City", "Manchester City", "RB Leipzig", "RB Leipzig")));
        assertFalse(Channels.listing("PL: Aston Villa v C. Palace Hlts", game("4", "Aston Villa", "Aston Villa", "C Palace", "Crystal Palace")));
    }

    @Test
    public void aClubsNamesTakeItsUsualShortForms() {
        List<String> united = Arrays.asList(Matching.clubNames("Man Utd", "Manchester United"));
        assertTrue(united.contains("man united"));
        assertTrue(united.contains("man utd"));
        assertTrue(Arrays.asList(Matching.clubNames("PSG", "Paris Saint-Germain")).contains("psg"));
        assertFalse(Arrays.asList(Matching.clubNames("Man City", "Manchester City")).contains("manchester"));
    }
}
