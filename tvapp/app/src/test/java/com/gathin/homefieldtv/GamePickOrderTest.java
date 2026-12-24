package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;

import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Choose a game with every game of the day in it (GamePick.rows): the competitions read all day first, as they came,
 * then every other competition by its name; a club's name typed finds a game of any of them.
 */
public class GamePickOrderTest {
    private static Game game(String id, String slug, String league, int state, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = slug;
        g.leagueName = league;
        g.state = state;
        g.kickoff = kickoff;
        g.homeName = g.homeFull = "Home " + id;
        g.awayName = g.awayFull = "Away " + id;
        return g;
    }

    @Test public void theCompetitionsReadAllDayComeFirstThenTheRestByName() {
        long ko = 1_800_000_000_000L;
        Game pl = game("1", "eng.1", "Premier League", Game.LIVE, ko), wsl = game("2", "eng.w.1", "English Women's Super League", Game.LIVE, ko),
                l1 = game("3", "eng.3", "English League One", Game.LIVE, ko), cup = game("4", "eng.fa", "FA Cup", Game.PRE, ko + 3_600_000L);
        List<String> heads = new ArrayList<>();
        for (GamePick.Row r : GamePick.rows(Arrays.asList(wsl, l1, cup, pl), null, "")) if (r.kind == GamePick.HEADER) heads.add(r.title);
        assertEquals(Arrays.asList("Premier League", "FA Cup", "English League One", "English Women's Super League"), heads);
        int games = 0;
        for (GamePick.Row r : GamePick.rows(Arrays.asList(wsl, l1, cup, pl), null, "home 3")) if (r.kind == GamePick.GAME) games++;
        assertEquals(1, games);
    }
}
