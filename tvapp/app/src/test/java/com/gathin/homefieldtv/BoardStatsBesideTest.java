package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.SideStats;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The stats beside Homefield TV's scoreboard (BoardStats, BoardStatsRun): every kind laid out with nothing over anything
 * at any room, drawn with nothing made each frame, each group under its own switch and the whole under the menu's, and
 * a page never out while the goal's pop-up, a lower third or an alert is (it waits its turn). Made-up clubs (Harbourside
 * v Northgate), stand-in figures.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BoardStatsBesideTest {
    private Context app;

    @Before public void setUp() {
        // each test a new start of the app: what was said in another test is not remembered (BoardOnce)
        BoardOnce.clear();
        com.gathin.homefieldtv.engine.Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        com.gathin.homefieldtv.engine.Exec.inline = false;
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    /** A page of each kind, with stand-in figures. */
    static List<String[]> everyKind() {
        List<int[]> mom = new ArrayList<>();
        for (int m = 17; m <= 32; m++) mom.add(new int[]{m, m < 23 ? -6 : 38});
        return Arrays.asList(
                new String[]{"Possession", "61%", "39%", "bar"},
                new String[]{"Expected goals", "1.84", "0.42", "bar"},
                new String[]{"League table", "3rd · 41 pts", "11th · 30 pts", "text"},
                new String[]{"Form", "WWDLW", "LDLWW", "form"},
                new String[]{"xG story", "Harbourside's xG 1.8 · 0 goals — wasteful", "", "one"},
                new String[]{"Who's on top", SideStats.waveCode(mom), "Harbourside on top for the last 10 minutes", "wave"},
                new String[]{"Top rated", "Bennett", "8.3", "player", "1", "Ayo Bennett"},
                new String[]{"Shot map", "0.820:0.450:1:2:0.42;0.700:0.600:1:1:0.12;0.250:0.300:2:0:0.05;0.900:0.520:1:0:0.31",
                        "HAR 3 · 1 NOR", "map"});
    }

    @Test public void everyKindIsLaidOutWithNothingOverAnythingAtAnyRoom() {
        for (float unit : new float[]{36f, 54f, 72f}) {
            for (float hk : new float[]{1f, 1.6f}) {
                float h = unit * hk;
                boolean two = h >= unit * 1.45f;
                for (String kind : new String[]{"bar", "text", "form", "one", "wave", "player", "map"}) {
                    for (float room : new float[]{unit * 3, unit * 6, unit * 12, unit * 20}) {
                        String where = kind + " unit " + unit + " h " + h + " room " + room;
                        float hw = "form".equals(kind) || "map".equals(kind) ? 0 : "wave".equals(kind) ? BoardStats.WAVE * unit : unit * 1.4f;
                        float aw = "one".equals(kind) || "form".equals(kind) ? 0 : unit * 1.2f;
                        BoardStats.Parts p = BoardStats.layout(kind, unit * 3f, hw, aw, 5, 5, unit, h, 0f, room, two);
                        assertTrue(where + ": scale " + p.k, p.k > 0f && p.k <= 1f);
                        // drawn scaled by k from the start: all of it inside the room and the strip
                        for (float[] b : p.boxes) {
                            assertTrue(where + ": past the end", b[2] * p.k <= room + 0.5f);
                            assertTrue(where + ": off the strip", b[1] >= -0.5f && b[3] <= h + 0.5f);
                        }
                        // no two parts over each other (in one row the name first, then each part after the last)
                        for (int i = 0; i < p.boxes.size(); i++) {
                            for (int j = i + 1; j < p.boxes.size(); j++) {
                                float[] a = p.boxes.get(i), b = p.boxes.get(j);
                                boolean over = a[0] < b[2] - 0.5f && b[0] < a[2] - 0.5f && a[1] < b[3] - 0.5f && b[1] < a[3] - 0.5f;
                                if ("form".equals(kind) && i > 0) continue;
                                assertFalse(where + ": parts " + i + " and " + j + " overlap", over);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test public void eachPageDrawsWithLittleMadeEachFrameAndIsLaidOutOnce() {
        for (BoardBug.Style style : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.TEAM_CAPSULE, BoardBug.Style.BROADCAST_BAR}) {
            BoardBug bug = new BoardBug(app);
            bug.style(style);
            BoardStats v = new BoardStats(app);
            int h = 60, w = 900;
            v.place(bug.stripLook(), h * 0.86f, 8, false);
            v.colours(0xFF0F8B8D, 0xFF7A1F3D);
            FrameLayout root = new FrameLayout(app);
            root.addView(v, new FrameLayout.LayoutParams(w, h));
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
            List<String[]> list = everyKind();
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            StringBuilder worst = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                v.showNow(list, i, 1f);
                // out now: laid out at its size (gone, it had none)
                root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, w, h);
                assertEquals(w, v.getWidth());
                for (int k = 0; k < 3; k++) v.draw(cv);
                int layouts = v.layouts, n = 30;
                long a0 = FrameMeter.allocated();
                for (int k = 0; k < n; k++) v.draw(cv);
                long bytes = (FrameMeter.allocated() - a0) / n;
                System.out.printf(Locale.ROOT, "STATS %-14s %-12s %6d B a draw%n", style, list.get(i)[3], bytes);
                if (bytes > BoardLooksDrawCostTest.DRAW_BYTES) worst.append(style).append(' ').append(list.get(i)[3]).append(' ').append(bytes).append(" B; ");
                assertEquals(style + " " + list.get(i)[3] + ": laid out again while drawn", layouts, v.layouts);
            }
            b.recycle();
            assertTrue("pages that made too much a draw: " + worst, worst.length() == 0);
        }
    }

    /** A stats view placed beside a board of this style, unit px high, w wide, h high. */
    private BoardStats placed(BoardBug.Style style, float unit, int w, int h, List<String[]> list, int index) {
        BoardBug bug = new BoardBug(app);
        bug.style(style);
        BoardStats v = new BoardStats(app);
        v.place(bug.stripLook(), unit, 8, false);
        FrameLayout root = new FrameLayout(app);
        root.addView(v, new FrameLayout.LayoutParams(w, h));
        // out first (it is gone, with no size, until it is)
        v.showNow(list, index, 1f);
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        return v;
    }

    @Test public void eachPageHugsItsOwnStatAShortOneNarrowerThanALongOne() {
        for (BoardBug.Style style : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.TEAM_CAPSULE, BoardBug.Style.BROADCAST_BAR}) {
            for (int h : new int[]{52, 96}) {
                float unit = 52 * 0.86f;
                List<String[]> list = Arrays.asList(
                        new String[]{"Possession", "61%", "39%", "bar"},
                        new String[]{"Top rated", "Bennett", "8.3", "player", "1", "Ayo Bennett"},
                        new String[]{"League table", "3rd · 41 pts", "11th · 30 pts", "text"});
                BoardStats v = placed(style, unit, 760, h, list, 0);
                int w = v.widthFor(list, h, 760);
                float[] each = v.pageWidths();
                String where = style + " h " + h;
                assertEquals(where, 3, each.length);
                // the widest page is the view's width; the short ones are narrower than it, each at least LEAST board heights
                assertTrue(where + ": possession " + each[0] + " table " + each[2], each[0] < each[2]);
                assertTrue(where + ": top rated " + each[1] + " table " + each[2], each[1] < each[2]);
                assertTrue(where + ": the view " + w + " as wide as its widest page " + each[2], Math.abs(w - each[2]) <= 1f);
                for (float e : each) assertTrue(where + ": at least LEAST " + e, e >= com.gathin.broadcast.StatArt.LEAST * unit - 0.5f);
                // the ground drawn as wide as the page out now, never the view's whole width for a short one
                Bitmap b = Bitmap.createBitmap(760, h, Bitmap.Config.ARGB_8888);
                v.draw(new Canvas(b));
                int right = 0;
                for (int x = 759; x >= 0 && right == 0; x--) if ((b.getPixel(x, h / 2) >>> 24) > 0) right = x + 1;
                assertTrue(where + ": possession's ground ends at " + right + ", its box " + each[0], Math.abs(right - each[0]) <= 2);
                b.recycle();
            }
        }
    }

    @Test public void aTinyStatKeepsTheLeastWidthAndALongLineGoesInTwoWithinTheMost() {
        for (int h : new int[]{52, 96}) {
            float unit = 52 * 0.86f;
            String longLine = "Harbourside's xG 2.8 · 0 goals from 31 shots and 9 big chances — wasteful in front of goal";
            List<String[]> list = Arrays.asList(
                    new String[]{"VAR", "Goal", "", "one"},
                    new String[]{"xG story", longLine, "", "one"},
                    new String[]{"Who's on top", BoardStatsBesideTest.everyKind().get(5)[1], longLine, "wave"});
            BoardStats v = placed(BoardBug.Style.SKY_STACK, unit, 1900, h, list, 0);
            float most = com.gathin.broadcast.StatArt.most(1900, app.getResources().getDisplayMetrics().widthPixels, unit);
            int w = v.widthFor(list, h, 1900);
            assertTrue("h " + h + ": never wider than the most " + w + " > " + most, w <= most + 0.5f);
            BoardStats sized = placed(BoardBug.Style.SKY_STACK, unit, w, h, list, 0);
            float[] each = sized.pageWidths();
            assertEquals("h " + h + ": the least", com.gathin.broadcast.StatArt.LEAST * unit, each[0], 1f);
            for (int i = 1; i < 3; i++) {
                BoardStats.Parts p = sized.parts(list.get(i), h, w - sized.around(h), false);
                assertTrue("h " + h + " " + list.get(i)[0] + ": in two lines", p.lines != null && p.lines.length == 2);
                assertEquals("h " + h + " " + list.get(i)[0] + ": all of its words", longLine, p.lines[0] + " " + p.lines[1]);
                assertEquals("h " + h + " " + list.get(i)[0] + ": drawn at its size", 1f, p.k, 0f);
                for (float[] bx : p.boxes) assertTrue(list.get(i)[0] + ": in the strip", bx[1] >= -0.5f && bx[3] <= h + 0.5f && bx[2] <= p.inner + 0.5f);
            }
        }
        // a line in two never over the name, nor its lines over each other
        float unit = 44f;
        for (boolean two : new boolean[]{false, true}) {
            float h = two ? unit * 2f : unit * 1.1f;
            BoardStats.Parts p = BoardStats.layout("one", unit * 2, unit * 5, 0, 0, 0, unit, h, 0f, unit * 8, two,
                    new String[]{"one line", "and another"}, false);
            assertEquals(3, p.boxes.size());
            for (int i = 0; i < 3; i++) {
                for (int j = i + 1; j < 3; j++) {
                    float[] a = p.boxes.get(i), b = p.boxes.get(j);
                    assertFalse("two " + two + ": " + i + " over " + j, a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]);
                }
            }
        }
    }

    // ---- when they come out ----------------------------------------------------------------------------------------------

    /** The board as the run sees it, each part set by the test. */
    static final class Board implements BoardStatsRun.Host {
        Game game;
        boolean up = true, busy, page;
        AsSeen.Picture picture = new AsSeen.Picture();
        int minute = -1;
        final List<List<String[]>> out = new ArrayList<>();
        /** Of them, the quick lines after a card or a substitution (outQuick). */
        int quick;
        BoardStats view;

        @Override public Game game() {
            return game;
        }

        @Override public boolean boardUp() {
            return up;
        }

        @Override public boolean sideBusy() {
            return busy;
        }

        @Override public boolean pageUp() {
            return page;
        }

        @Override public AsSeen.Picture picture() {
            return picture;
        }

        @Override public int minute() {
            return minute;
        }

        @Override public Espn.Summary summary() {
            return null;
        }

        @Override public void out(List<String[]> pick) {
            out.add(pick);
            view.show(pick);
        }

        @Override public void outQuick(List<String[]> pick) {
            quick++;
            out.add(pick);
            view.show(pick, true);
        }

        @Override public void face(String name, String club, Consumer<Bitmap> then) {
            // no pictures in the tests: his initials
        }
    }

    private static Game preMatch(long now) {
        Game g = new Game();
        g.id = "880001";
        g.home = "HAR";
        g.away = "NOR";
        g.homeName = "Harbourside";
        g.awayName = "Northgate";
        g.state = Game.PRE;
        g.kickoff = now + 8 * 60_000L;
        return g;
    }

    private BoardStatsRun run(Board b) {
        BoardStatsRun r = new BoardStatsRun(app, b);
        r.readsOn = false;
        b.view = r.view;
        return r;
    }

    private static Map<String, String[]> beforeKickOff() {
        Map<String, String[]> by = new HashMap<>();
        by.put("Form", new String[]{"Form", "WWDLW", "LDLWW", "form"});
        by.put("Win chance", new String[]{"Win chance", "54%", "21%", "bar"});
        by.put("Head to head", new String[]{"Head to head", "HAR 3 wins · 1 draw · 1 NOR", "", "one"});
        return by;
    }

    @Test public void aPageWaitsForTheGoalsPopUpALowerThirdAndAnAlertThenComesOnce() {
        long now = System.currentTimeMillis();
        Board b = new Board();
        b.game = preMatch(now);
        b.picture.now = now;
        BoardStatsRun r = run(b);
        r.readNow(beforeKickOff());
        // a pop-up over the picture (the goal's, a lower third, the strap): it waits
        b.page = true;
        r.tick(now);
        assertTrue(b.out.isEmpty());
        assertFalse(r.view.isOut());
        // an alert out beside the board: it waits
        b.page = false;
        b.busy = true;
        r.tick(now);
        assertTrue(b.out.isEmpty());
        // the board away: none
        b.busy = false;
        b.up = false;
        r.tick(now);
        assertTrue(b.out.isEmpty());
        // all clear: the pre-match page, with what there is
        b.up = true;
        r.tick(now);
        assertEquals(1, b.out.size());
        List<String> names = new ArrayList<>();
        for (String[] s : b.out.get(0)) names.add(s[0]);
        assertEquals(Arrays.asList("Win chance", "Form", "Head to head"), names);
        assertTrue(r.view.isOut());
        // once a game: back in, and not again at the same moment
        r.view.gone();
        r.tick(now + 1000);
        assertEquals(1, b.out.size());
        assertEquals("no reads asked in the tests", 0, r.readsAsked);
    }

    @Test public void aGoalSendsThePageBackInAndTheNextWaitsAWhile() {
        long now = System.currentTimeMillis();
        Board b = new Board();
        b.game = preMatch(now);
        b.picture.now = now;
        BoardStatsRun r = run(b);
        r.readNow(beforeKickOff());
        r.tick(now);
        assertTrue(r.view.isOut());
        // a goal comes on the board: the stats go back in at once (the goal's pop-up has the screen)
        r.goal(b.game, null, true, now);
        r.view.gone();
        // its own quiet time: nothing comes out
        b.game.id = "880001";
        r.tick(now + 10_000L);
        assertEquals(1, b.out.size());
    }

    @Test public void eachGroupIsUnderItsOwnSwitchAndTheWholeUnderTheMenus() {
        Board b = new Board();
        BoardStatsRun r = run(b);
        assertTrue(BoardPrefs.statsOn(app));
        assertTrue(r.on());
        BoardPrefs.setStatsOn(app, false);
        assertFalse(r.on());
        BoardPrefs.setStatsOn(app, true);
        List<String[]> pick = new ArrayList<>(everyKind());
        assertEquals(pick.size(), r.filter(pick).size());
        BoardPrefs.setStatOn(app, "momentum", false);
        BoardPrefs.setStatOn(app, "basics", false);
        List<String[]> left = r.filter(pick);
        for (String[] s : left) {
            assertFalse(s[0], "Who's on top".equals(s[0]) || "Possession".equals(s[0]));
        }
        assertEquals(pick.size() - 2, left.size());
        // the menu's lines for them
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        m.stats = false;
        m.statName = "Who's on top";
        m.statOn = false;
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertTrue(lines[BoardMenu.M_STATS], lines[BoardMenu.M_STATS].startsWith("Stats beside the scoreboard:  ‹  Off  ›"));
        assertTrue(lines[BoardMenu.M_STAT_PICK], lines[BoardMenu.M_STAT_PICK].startsWith("Stats to show:  ‹  Who's on top: Off  ›"));
    }

    @Test public void theStatsSitBesideTheBoardOrUnderItNeverOverIt() {
        for (BoardBug.Style style : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.TEAM_CAPSULE, BoardBug.Style.BROADCAST_BAR}) {
            BoardLayer l = layer(style);
            List<String[]> list = everyKind();
            for (int i = 0; i < list.size(); i++) {
                l.previewStats(list, i, 1f);
                Rect at = l.statsAt(), board = l.boardBox();
                assertFalse(style + " " + list.get(i)[0] + ": no stats out", at.isEmpty());
                Rect inner = new Rect(board);
                // tucked under the board's near end only (its own pop-outs' tuck), never over its middle
                inner.inset(Math.max(l.dropTuck() + 2, 4), 2);
                assertFalse(style + " " + list.get(i)[0] + ": over the board " + at + " " + board, Rect.intersects(at, inner));
                assertTrue(style + ": on the screen " + at, at.left >= 0 && at.right <= 1920 && at.top >= 0 && at.bottom <= 1080);
            }
        }
    }

    private BoardLayer layer(BoardBug.Style style) {
        BoardLayer l = new BoardLayer(org.robolectric.Robolectric.buildActivity(TvActivity.class).setup().get());
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
        l.bug.style(style);
        Game g = preMatch(System.currentTimeMillis());
        g.state = Game.LIVE;
        g.kickoff = System.currentTimeMillis() - 60 * 60_000L;
        g.homeColor = "0f8b8d";
        g.awayColor = "7a1f3d";
        l.preview(g, java.util.Collections.singletonList(new com.gathin.homefieldtv.sports.BoardClock.Reading(
                System.currentTimeMillis() - 3_000L, 1, 0, Game.LIVE, false, 60 * 60, "61'")), System.currentTimeMillis(), 0, null, false, false);
        return l;
    }
}
