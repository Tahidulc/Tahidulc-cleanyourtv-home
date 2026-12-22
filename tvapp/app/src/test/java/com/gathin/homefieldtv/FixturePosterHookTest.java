package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.FixturePosters;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;


/**
 * The fixture poster's setting on Homefield TV's board: "Card reveal" (Fixture poster, the default, or Classic card)
 * beside the Match card switch in the scoreboard menu's Before kick-off page, synced as board.card_reveal.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FixturePosterHookTest {
    private Context app;

    @Before public void setUp() {
        com.gathin.homefieldtv.engine.Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        com.gathin.homefieldtv.engine.Exec.inline = false;
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void theCardRevealSettingDefaultsToThePosterAndSteps() {
        assertEquals(FixturePosters.POSTER, BoardPrefs.cardReveal(app));
        // Left from the fixture poster: round to the classic card, the last
        BoardPrefs.setCardReveal(app, FixturePosters.step(BoardPrefs.cardReveal(app), -1));
        assertEquals(FixturePosters.CLASSIC, BoardPrefs.cardReveal(app));
        assertEquals("classic", app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getString(FixturePosters.KEY, ""));
        // Right: the fixture poster, then the matchday looks in their order, each kept as chosen
        BoardPrefs.setCardReveal(app, FixturePosters.step(BoardPrefs.cardReveal(app), 1));
        assertEquals(FixturePosters.POSTER, BoardPrefs.cardReveal(app));
        BoardPrefs.setCardReveal(app, FixturePosters.step(BoardPrefs.cardReveal(app), 1));
        assertEquals("editorial_chesterfield", BoardPrefs.cardReveal(app));
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        m.reveal = BoardPrefs.cardReveal(app);
        assertEquals("Studio sofa", BoardMenu.value(m, BoardMenu.M_REVEAL));
        assertTrue(BoardMenu.desc(m, BoardMenu.M_REVEAL).endsWith("the next look, then the fixture poster, when it can't be made"));
    }

    @Test public void thePosterArtworksAddressIsShownAndSetOnThePhone() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Poster artwork", BoardMenu.title(m, BoardMenu.M_POSTER_ART));
        assertEquals("None", BoardMenu.value(m, BoardMenu.M_POSTER_ART));
        assertEquals("Set on the phone", BoardMenu.desc(m, BoardMenu.M_POSTER_ART));
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit()
                .putString(com.gathin.broadcast.PosterArt.KEY, "https://art.example.org/posters_manifest.json").commit();
        m.posterArt = com.gathin.broadcast.PosterArt.url(app);
        assertEquals("Set", BoardMenu.value(m, BoardMenu.M_POSTER_ART));
        // the menu's last line: the TV shows it, the phone sets it
        assertEquals(BoardMenu.M_POSTER_ART, BoardMenu.LINES - 1);
    }

    @Test public void theMenuHasItsRowBesideTheMatchCard() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Card reveal", BoardMenu.title(m, BoardMenu.M_REVEAL));
        assertEquals("Fixture poster", BoardMenu.value(m, BoardMenu.M_REVEAL));
        assertEquals(BoardMenu.CHOICE, BoardMenu.kind(BoardMenu.M_REVEAL));
        assertEquals(BoardMenu.LINES, BoardMenu.menuLines(m).length);
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_REVEAL].startsWith("Card reveal"));
        // beside the Match card switch
        int[] before = BoardMenu.PAGES[BoardMenu.P_BEFORE];
        int card = -1, reveal = -1;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == BoardMenu.M_MATCH_CARD) card = i;
            if (before[i] == BoardMenu.M_REVEAL) reveal = i;
        }
        assertEquals(card + 1, reveal);
        m.reveal = FixturePosters.CLASSIC;
        assertEquals("Classic card", BoardMenu.value(m, BoardMenu.M_REVEAL));
        assertFalse(BoardMenu.menuLines(m)[BoardMenu.M_REVEAL].contains("Fixture poster"));
    }
}
