package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Looper;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.MatchGfx;
import com.gathin.broadcast.TilesBoard;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The board's football graphics (BoardGraphics): each once at its moment, none without its figures, all in line as panels. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BoardGraphicsTest {
    private final List<BroadcastPop.Spec> shown = new ArrayList<>(), later = new ArrayList<>();
    private boolean wanted = true;
    private final List<String[]> home = new ArrayList<>(), away = new ArrayList<>();
    private BoardGraphics gfx;
    private boolean wasInline;

    @Before public void setUp() {
        wasInline = Exec.inline;
        Exec.inline = true;
        gfx = new BoardGraphics(new BoardGraphics.Host() {
            @Override public Context context() {
                return RuntimeEnvironment.getApplication();
            }

            @Override public boolean wanted(String group) {
                return wanted;
            }

            @Override public List<String[]> lineup(boolean h) {
                return h ? home : away;
            }

            @Override public String shape(boolean h) {
                return h ? "4-3-3" : "4-4-2";
            }

            @Override public Bitmap crest(boolean h) {
                return null;
            }

            @Override public Bitmap comp() {
                return null;
            }

            @Override public TilesBoard.Kit kit(boolean h) {
                return null;
            }

            @Override public Bitmap photo(String name, String club, String espnId) {
                return null;
            }

            @Override public void show(BroadcastPop.Spec s, Game g, boolean quick) {
                assertEquals(MatchGfx.quick(s.gfx.kind), quick);
                shown.add(s);
            }

            @Override public void showAt(BroadcastPop.Spec s, Game g, boolean quick, long seen, String minute) {
                later.add(s);
            }
        });
    }

    @After public void tearDown() {
        Exec.inline = wasInline;
    }

    private static Game game(int state) {
        Game g = new Game();
        g.id = "401";
        g.slug = "eng.1";
        g.homeId = "359";
        g.awayId = "360";
        g.home = "ARS";
        g.away = "MUN";
        g.homeName = "Arsenal";
        g.awayName = "Man Utd";
        g.state = state;
        g.venue = "Emirates Stadium";
        return g;
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void eleven(List<String[]> into, String side) {
        into.clear();
        for (int i = 1; i <= 11; i++) {
            into.add(new String[]{String.valueOf(i), side + " Player" + i, i == 1 ? "G" : i <= 5 ? "D" : i <= 8 ? "M" : "F", "1",
                    String.valueOf(i), "Player" + i, "", "", "", "", "", side + i});
        }
    }

    @Test public void theBuildUpsGraphicsComeOnceEachInTheirWindows() {
        Game g = game(Game.PRE);
        long min = 60_000L;
        // the formations' window, without the elevens: never
        gfx.before(g, 25 * min, true);
        idle();
        assertTrue(shown.isEmpty());
        // the tunnel, once, however many seconds it is asked
        gfx.before(g, 4 * min, true);
        gfx.before(g, 3 * min, true);
        idle();
        assertEquals(1, shown.size());
        assertEquals(MatchGfx.TUNNEL, shown.get(0).gfx.kind);
        assertEquals("4 MINS", shown.get(0).gfx.big);
        // the officials need the referee from the summary: none named, none shown
        gfx.before(g, 7 * min, true);
        idle();
        assertEquals(1, shown.size());
    }

    @Test public void theFormationsBoardHasBothElevensByLine() {
        Game g = game(Game.PRE);
        eleven(home, "h");
        eleven(away, "a");
        gfx.before(g, 25 * 60_000L, true);
        idle();
        assertEquals(1, shown.size());
        MatchGfx.Card c = shown.get(0).gfx;
        assertEquals(MatchGfx.FORMATIONS, c.kind);
        assertEquals("4-3-3", c.shapeA);
        assertEquals(4, c.linesA.size());
        assertEquals(1, c.linesA.get(0).size());
        int n = 0;
        for (List<MatchGfx.Who> l : c.linesB) n += l.size();
        assertEquals(11, n);
        assertTrue(shown.get(0).bigGfx());
    }

    @Test public void switchedOffOrNotUpNothingComes() {
        Game g = game(Game.PRE);
        wanted = false;
        gfx.before(g, 3 * 60_000L, true);
        wanted = true;
        gfx.before(g, 2 * 60_000L, false);
        idle();
        assertTrue(shown.isEmpty());
    }

    @Test public void theSummarysMomentsComeOnceAndNeverFromTheFirstRead() {
        Game g = game(Game.LIVE);
        Espn.Summary s = new Espn.Summary();
        s.homePens.add(new String[]{"Saka", "1"});
        // the first read: what it holds already happened, not said
        gfx.summarised(g, s, 1L, true);
        assertTrue(later.isEmpty());
        s.awayPens.add(new String[]{"Fernandes", "0"});
        gfx.summarised(g, s, 2L, false);
        gfx.summarised(g, s, 3L, false);
        idle();
        assertEquals(1, later.size());
        MatchGfx.Card c = later.get(0).gfx;
        assertEquals(MatchGfx.SHOOTOUT, c.kind);
        assertEquals(1, c.kicksA.size());
        assertEquals(1, c.next);
        // an injury's outcome, once
        s.injuryLines.add(new String[]{"Delay in match because of an injury Jurriën Timber (Arsenal).", "52'", "1"});
        s.injuryLines.add(new String[]{"Delay over. They are ready to continue.", "54'", "2"});
        gfx.summarised(g, s, 4L, false);
        gfx.summarised(g, s, 5L, false);
        idle();
        assertEquals(2, later.size());
        assertEquals(MatchGfx.INJURY, later.get(1).gfx.kind);
        assertEquals("Jurriën Timber", later.get(1).gfx.title);
    }

    @Test public void aGoalWithoutTheSeasonsFiguresBringsNothing() {
        Game g = game(Game.LIVE);
        g.homeScore = 1;
        String[] goal = {"G|401|23'|Bukayo Saka", "Bukayo Saka", "23'", "home", "", "7"};
        g.goals.add(goal);
        gfx.goal(g, goal, 1);
        idle();
        assertTrue(shown.isEmpty());
    }
}
