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

import java.util.ArrayList;
import java.util.List;

/**
 * The fixture poster on Homefield TV's board: it opens the stats at the game's moments and the stats come straight after
 * it (the run's then), the classic card's stats at once when it is not ready, and its setting in the scoreboard menu
 * ("Card reveal": Fixture poster, the default, or Classic card), synced as board.card_reveal.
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

    /** The board, with a poster that plays (holding the stats' then) or is not ready. */
    static final class Board implements BoardStatsRun.Host {
        com.gathin.homefieldtv.sports.Game game;
        final com.gathin.broadcast.AsSeen.Picture picture = new com.gathin.broadcast.AsSeen.Picture();
        final List<List<String[]>> out = new ArrayList<>();
        BoardStats view;
        boolean ready;

        @Override public com.gathin.homefieldtv.sports.Game game() {
            return game;
        }

        @Override public boolean boardUp() {
            return true;
        }

        @Override public boolean sideBusy() {
            return false;
        }

        @Override public boolean pageUp() {
            return false;
        }

        @Override public com.gathin.broadcast.AsSeen.Picture picture() {
            return picture;
        }

        @Override public int minute() {
            return -1;
        }

        @Override public com.gathin.homefieldtv.sports.Espn.Summary summary() {
            return null;
        }

        @Override public void out(List<String[]> pick) {
            out.add(pick);
            view.show(pick);
        }

        @Override public void face(String name, String club, java.util.function.Consumer<android.graphics.Bitmap> then) {
            // no pictures in the tests
        }

        final List<String> asked = new ArrayList<>();
        Runnable then;

        @Override public boolean poster(String slot, Runnable after) {
            asked.add(slot);
            if (!ready) return false;
            then = after;
            return true;
        }
    }

    private BoardStatsRun run(Board b) {
        BoardStatsRun r = new BoardStatsRun(app, b);
        r.readsOn = false;
        b.view = r.view;
        return r;
    }

    private static com.gathin.homefieldtv.sports.Game preMatch(long now) {
        com.gathin.homefieldtv.sports.Game g = new com.gathin.homefieldtv.sports.Game();
        g.id = "880002";
        g.home = "HAR";
        g.away = "NOR";
        g.homeName = "Harbourside";
        g.awayName = "Northgate";
        g.state = com.gathin.homefieldtv.sports.Game.PRE;
        g.kickoff = now + 8 * 60_000L;
        return g;
    }

    private static java.util.Map<String, String[]> beforeKickOff() {
        java.util.Map<String, String[]> by = new java.util.HashMap<>();
        by.put("Form", new String[]{"Form", "WWDLW", "LDLWW", "form"});
        by.put("Win chance", new String[]{"Win chance", "54%", "21%", "bar"});
        return by;
    }

    @Test public void thePosterFirstThenTheStatsStraightAfterOnce() {
        long now = System.currentTimeMillis();
        Board b = new Board();
        b.ready = true;
        b.game = preMatch(now);
        b.picture.now = now;
        BoardStatsRun r = run(b);
        r.readNow(beforeKickOff());
        r.tick(now);
        assertEquals(1, b.asked.size());
        assertEquals(FixturePosters.PRE, b.asked.get(0));
        // the poster playing: no stats yet
        assertTrue(b.out.isEmpty());
        assertEquals(1, r.postersPlayed);
        // its last frame: the stats at once
        b.then.run();
        assertEquals(1, b.out.size());
        assertTrue(r.view.isOut());
        // once a moment
        r.view.gone();
        r.tick(now + 1000);
        assertEquals(1, b.asked.size());
        assertEquals(1, b.out.size());
    }

    @Test public void notReadyTheClassicCardsStatsAtOnce() {
        long now = System.currentTimeMillis();
        Board b = new Board();
        b.game = preMatch(now);
        b.picture.now = now;
        BoardStatsRun r = run(b);
        r.readNow(beforeKickOff());
        r.tick(now);
        assertEquals(1, b.asked.size());
        assertEquals(1, b.out.size());
        assertEquals(0, r.postersPlayed);
    }

    @Test public void theCardRevealSettingDefaultsToThePosterAndSteps() {
        assertEquals(FixturePosters.POSTER, BoardPrefs.cardReveal(app));
        BoardPrefs.setCardReveal(app, FixturePosters.step(BoardPrefs.cardReveal(app), 1));
        assertEquals(FixturePosters.CLASSIC, BoardPrefs.cardReveal(app));
        assertEquals("classic", app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getString(FixturePosters.KEY, ""));
    }

    @Test public void theMenuHasItsRowDuringTheMatch() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertEquals("Card reveal", BoardMenu.title(m, BoardMenu.M_REVEAL));
        assertEquals("Fixture poster", BoardMenu.value(m, BoardMenu.M_REVEAL));
        assertEquals(BoardMenu.CHOICE, BoardMenu.kind(BoardMenu.M_REVEAL));
        assertEquals(BoardMenu.LINES, BoardMenu.menuLines(m).length);
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_REVEAL].startsWith("Card reveal"));
        boolean during = false;
        for (int line : BoardMenu.PAGES[BoardMenu.P_DURING]) during |= line == BoardMenu.M_REVEAL;
        assertTrue(during);
        m.reveal = FixturePosters.CLASSIC;
        assertEquals("Classic card", BoardMenu.value(m, BoardMenu.M_REVEAL));
        assertFalse(BoardMenu.menuLines(m)[BoardMenu.M_REVEAL].contains("Fixture poster"));
    }
}
