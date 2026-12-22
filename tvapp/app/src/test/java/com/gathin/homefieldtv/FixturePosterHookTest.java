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
        // the TV shows it, the phone sets it; only the card's preview comes after it
        assertEquals(BoardMenu.M_POSTER_ART, BoardMenu.M_CARD_NOW - 1);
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

    // ---- the card's preview (the family: "a setting where I can preview the card posters and they'll come up on screen") ----

    @Test public void theMenuHasThePreviewRightUnderCardReveal() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Preview card", BoardMenu.title(m, BoardMenu.M_CARD_NOW));
        // Left and Right choose its moment (kick-off first), OK plays it
        assertEquals(BoardMenu.CHOICE, BoardMenu.kind(BoardMenu.M_CARD_NOW));
        assertEquals("Kick-off", BoardMenu.value(m, BoardMenu.M_CARD_NOW));
        m.cardMoment = FixturePosters.stepMoment(m.cardMoment, 1);
        assertEquals("Half time", BoardMenu.value(m, BoardMenu.M_CARD_NOW));
        m.cardMoment = FixturePosters.stepMoment(m.cardMoment, 1);
        assertEquals("Full time", BoardMenu.value(m, BoardMenu.M_CARD_NOW));
        assertEquals("OK plays it over the picture now, in the look above", BoardMenu.desc(m, BoardMenu.M_CARD_NOW));
        assertEquals("Before kick-off", BoardMenu.where(BoardMenu.M_CARD_NOW));
        assertEquals(1, BoardMenu.places(BoardMenu.M_CARD_NOW));
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals("Preview card:  ‹  Full time  ›  ·  OK plays it over the picture now, in the look above", lines[BoardMenu.M_CARD_NOW]);
        int[] before = BoardMenu.PAGES[BoardMenu.P_BEFORE];
        int reveal = -1;
        for (int i = 0; i < before.length; i++) if (before[i] == BoardMenu.M_REVEAL) reveal = i;
        assertEquals(BoardMenu.M_CARD_NOW, before[reveal + 1]);
    }

    // ---- the look chosen is shown whenever any picture for it exists (the family: "The preview card isn't showing the
    // sofa look even though I've selected that I wanted to see it") ----

    @Test public void whatThePreviewShowedIsSaidOnItsRowAsTheMenuComesBack() {
        // an example from the artwork, or another of the day's matches: its line as it is
        assertEquals("Example: Northgate v Southbank",
                BoardLayer.previewLine(com.gathin.broadcast.PosterPreviews.exampleNote("Northgate", "Southbank")));
        // another look stood in: both halves of the note, in one line
        assertEquals("Studio sofa can't be made: grunge profiles instead for this match",
                BoardLayer.previewLine(FixturePosters.previewNote("editorial_chesterfield", "split_grunge_profile")));
        assertEquals("", BoardLayer.previewLine(null));
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        m.cardNote = "Example: Northgate v Southbank";
        assertEquals("Example: Northgate v Southbank", BoardMenu.desc(m, BoardMenu.M_CARD_NOW));
        // the flat line the tests pin says what OK does, whatever was last shown
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_CARD_NOW].endsWith(BoardMenu.CARD_NOW_WORDS));
        m.cardNote = "";
        assertEquals(BoardMenu.CARD_NOW_WORDS, BoardMenu.desc(m, BoardMenu.M_CARD_NOW));
    }

    @Test public void aGameIsHandedToThePreviewsChoiceByItsIdAndItsSides() {
        com.gathin.homefieldtv.sports.Game g = game("740912", "eng.1", com.gathin.homefieldtv.sports.Game.PRE, 0);
        g.homeId = "359";
        g.awayId = "360";
        com.gathin.broadcast.PosterPreviews.Match m = BoardLayer.previewMatch(g);
        assertEquals("740912", m.id);
        assertEquals("359", m.homeId);
        assertEquals("360", m.awayId);
        // a game with no ids read yet: none, never null
        com.gathin.broadcast.PosterPreviews.Match bare = BoardLayer.previewMatch(game("x", "eng.1", com.gathin.homefieldtv.sports.Game.PRE, 0));
        assertEquals("", bare.homeId);
        assertEquals(null, BoardLayer.previewMatch(null));
    }

    private static com.gathin.homefieldtv.sports.Game game(String id, String slug, int state, long kickoff) {
        com.gathin.homefieldtv.sports.Game g = new com.gathin.homefieldtv.sports.Game();
        g.id = id;
        g.slug = slug;
        g.state = state;
        g.kickoff = kickoff;
        g.homeName = "Northbridge";
        g.awayName = "Southgate";
        return g;
    }

    @Test public void withNoMatchOnTheChannelThePreviewTakesTheBestOfTheDaysFootball() {
        long now = 1_000_000_000_000L, min = 60_000L;
        int PRE = com.gathin.homefieldtv.sports.Game.PRE, LIVE = com.gathin.homefieldtv.sports.Game.LIVE, POST = com.gathin.homefieldtv.sports.Game.POST;
        java.util.List<com.gathin.homefieldtv.sports.Game> all = new java.util.ArrayList<>();
        assertEquals(null, BoardLayer.previewPick(all, now));
        assertEquals(null, BoardLayer.previewPick(null, now));
        all.add(game("a", "sco.1", LIVE, now - 20 * min));
        all.add(game("b", "eng.1", POST, now - 200 * min));
        // a big league's game, even one finished, before a smaller league's on now (its players' photos are there)
        assertEquals("b", BoardLayer.previewPick(all, now).id);
        all.add(game("c", "eng.1", PRE, now + 300 * min));
        assertEquals("c", BoardLayer.previewPick(all, now).id);
        all.add(game("d", "eng.1", PRE, now + 40 * min));
        assertEquals("d", BoardLayer.previewPick(all, now).id);
        all.add(game("e", "uefa.champions", LIVE, now - 50 * min));
        assertEquals("e", BoardLayer.previewPick(all, now).id);
        // one with no clubs' names (not read yet) is passed over
        com.gathin.homefieldtv.sports.Game bare = game("f", "eng.1", LIVE, now - 5 * min);
        bare.awayName = "";
        all.add(bare);
        assertEquals("e", BoardLayer.previewPick(all, now).id);
    }
}
