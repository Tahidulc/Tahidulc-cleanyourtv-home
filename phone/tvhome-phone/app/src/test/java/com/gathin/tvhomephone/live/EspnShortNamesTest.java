package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The scoreboard's game for the channel playing, with ESPN's short names as it gives them now: its own abbreviations
 * ("Man Utd", "PSG", "Nottm Forest"), which no channel uses. An event channel named "Man United v RB Leipzig" is still
 * that game (the Champions League evening of 8 December 2026, names as ESPN's scoreboard gave them).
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
    private static final List<Game> TONIGHT = Arrays.asList(VILLA, BARCA, UNITED);

    @Test
    public void anEventChannelInTheUsualShortForm() {
        List<OverMatches.Programme> none = Collections.emptyList();
        assertSame(UNITED, OverMatches.recognise("UK EVENTS 03: Man United v RB Leipzig", none, TONIGHT, null, null, NOW));
        assertSame(UNITED, OverMatches.recognise("UK| EVENT 7 - Man Utd vs RB Leipzig HD", none, TONIGHT, null, null, NOW));
        assertSame(VILLA, OverMatches.recognise("EPL 03: Aston Villa v PSG", none, TONIGHT, null, null, NOW));
        assertSame(BARCA, OverMatches.recognise("UCL 05: Barcelona v Manchester City", none, TONIGHT, null, null, NOW));
        // A channel with neither club in its name: nothing guessed.
        assertNull(OverMatches.recognise("UK: Sky Sports Main Event FHD", none, TONIGHT, null, null, NOW));
    }

    @Test
    public void theGuidesTitleAsBefore() {
        List<OverMatches.Programme> guide = Collections.singletonList(
                new OverMatches.Programme("Live UCL: Man United v RB Leipzig", "", KO - 3_600_000L, KO + 150 * 60_000L));
        assertSame(UNITED, OverMatches.recognise("TNT Sports 2 HD", guide, TONIGHT, null, null, NOW));
    }

    @Test
    public void aClubsNamesTakeItsUsualShortForms() {
        List<String> united = Arrays.asList(AlsoShowing.clubNames("Man Utd", "Manchester United"));
        assertTrue(united.contains("man united"));
        assertTrue(united.contains("man utd"));
        assertTrue(Arrays.asList(AlsoShowing.clubNames("PSG", "Paris Saint-Germain")).contains("psg"));
        // Never one word two clubs share.
        assertTrue(!Arrays.asList(AlsoShowing.clubNames("Man City", "Manchester City")).contains("manchester"));
    }
}
