package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FullTimeSkin;
import com.gathin.broadcast.TextInk;
import com.gathin.broadcast.TilesBoard;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

/**
 * The phone: the full-time table and stats are dressed as the scoreboard look chosen (every look BoardPrefs offers has a
 * skin; changing the look changes it), and what pops out of a Tiles board is the watched competition's colour.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FullTimeSkinLooksTest {
    @Test
    public void everyLookThePhoneOffersHasASkinAndTheLookChosenGivesIt() {
        Context c = RuntimeEnvironment.getApplication();
        Set<String> ids = new HashSet<>();
        for (OverlayBug.Style s : OverlayBug.Style.values()) {
            ScoreBoard.setStyle(c, s);
            // the look as chosen is the one the page is given (BoardLayer's ftLook), and it has a skin of its own
            String look = ScoreBoard.style(c).name();
            assertEquals(s.name(), look);
            FullTimeSkin.Skin skin = FullTimeSkin.of(look, CompBug.Kind.PL);
            assertNotEquals(s.name() + " fell back to the default", FullTimeSkin.DEFAULT, skin.id);
            if (s != OverlayBug.Style.COMPETITION) assertTrue(s.name() + " shares a skin: " + skin.id, ids.add(skin.id));
        }
        assertTrue(ids.size() >= 30);
        // changing the look changes the skin
        ScoreBoard.setStyle(c, OverlayBug.Style.CLASSIC);
        String classic = FullTimeSkin.of(ScoreBoard.style(c).name(), CompBug.Kind.PL).id;
        ScoreBoard.setStyle(c, OverlayBug.Style.TILES);
        String tiles = FullTimeSkin.of(ScoreBoard.style(c).name(), CompBug.Kind.PL).id;
        assertNotEquals(classic, tiles);
        // one not known: the default, as the page was
        assertEquals(FullTimeSkin.DEFAULT, FullTimeSkin.of("NOT_A_LOOK", CompBug.Kind.PL).id);
    }

    @Test
    public void aTilesPopOutIsTheWatchedCompetitionsColourWhateverTheAlertIsAbout() {
        Context c = RuntimeEnvironment.getApplication();
        String[][] watched = {{"esp.1", "Spanish LaLiga"}, {"eng.1", "English Premier League"}, {"ita.1", "Italian Serie A"},
                {"ger.1", "German Bundesliga"}, {"fifa.friendly", "International Friendly"}};
        for (String[] w : watched) {
            OverlayBug b = new OverlayBug(c);
            b.style(OverlayBug.Style.TILES);
            b.competition(w[0], w[1]);
            CompBug.Kind k = CompBug.forGame(w[0], w[1]);
            OverlayBug.StripLook s = b.stripLook();
            int panel = TilesBoard.watchedColour(k, w[1]);
            // the ground is the panel's colour (a mid-tone's shade apart), the ink the rule's, quieter ink and all
            assertEquals(w[1], TextInk.under(panel, TextInk.pick(panel).scrim), s.ground);
            if (TextInk.pick(panel).scrim == 0) assertEquals(w[1], panel, s.ground);
            assertTrue(w[1], com.gathin.broadcast.BoardColours.contrast(s.ink, s.ground) >= TextInk.MIN);
            assertTrue(w[1], com.gathin.broadcast.BoardColours.contrast(s.dim, s.ground) >= TextInk.MIN);
            // the alert about another game in another competition does not change it: a pop-out is made from the watched one
            b.competition("uefa.champions", "UEFA Champions League");
            b.competition(w[0], w[1]);
            assertEquals(w[1], s.ground, b.stripLook().ground);
        }
        // joined to the board: flush, no bar on its end, its corners the tiles' radius, as high as the middle panel
        OverlayBug t = new OverlayBug(c);
        t.style(OverlayBug.Style.TILES);
        t.competition("esp.1", "LaLiga");
        OverlayBug.StripLook tl = t.stripLook();
        assertTrue(tl.flush);
        com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join(80f);
        assertEquals(com.gathin.broadcast.TilesBoard.RADIUS * 80f, tl.round * j.height, 0.01f);
        // the four named: the panel colours
        OverlayBug b = new OverlayBug(c);
        b.style(OverlayBug.Style.TILES);
        b.competition("esp.1", "LaLiga");
        assertEquals(0xFFF0483E, b.stripLook().ground);
        b.competition("eng.1", "Premier League");
        assertEquals(0xFF42125F, b.stripLook().ground);
        // another look's pop-outs are not Tiles': they keep their own
        b.style(OverlayBug.Style.CLASSIC);
        assertNotEquals(0xFF42125F, b.stripLook().ground);
    }
}
