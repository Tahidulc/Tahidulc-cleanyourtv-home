package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.text.StaticLayout;
import android.view.View;

import com.gathin.broadcast.PopUps;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pop up on screen as the board's own pop-out (PopUps): with Notifications set to pop up on screen, each notification is
 * exactly the strip that slides out of the board in its look, detached and standing where the family put it: drawn at
 * 1.5x the board's strip unless Pop-up size says the board's size or 2x (its words drawn at that size), unfolding from
 * its own edge (a corner from the screen's edge it stands against, the centre places from their left) and folding back
 * to it, with the board's swish at the pop-ups' level both ways; the board's goal and full time with both crests round
 * the score as another game's; VAR's explanation growing down under the decision, all of it, on screen as long as it
 * takes to read. Made-up clubs (Whitebrook v Riverside), their crests drawn here.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PopOutAnywhereTest {
    private static final int SW = 1920, SH = 1080;
    private static final int HOME = 0xFF1B458F, AWAY = 0xFFC8102E;
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
        BoardPrefs.setLogoOn(app, false);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "popout-anywhere";
        g.slug = "made.up";
        g.league = "Northern Shield";
        g.leagueName = "Northern Shield";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    private void boardAt(boolean top) {
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        if (!top) p.by = 1f - 0.045f - p.bh;
        BoardPrefs.setPlace(app, "preview", p);
    }

    private BoardLayer layer(BoardBug.Style st, boolean top) {
        BoardPrefs.setStyle(app, st);
        boardAt(top);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        l.bug.style(st);
        l.madeUpPictures(ScreenPopUpsTest.crest(HOME, 0xFFF2C230), ScreenPopUpsTest.crest(AWAY, 0xFF1A1A1A), ScreenPopUpsTest.icon());
        out(l, null);
        return l;
    }

    private void out(BoardLayer l, BoardDrop.Drop d) {
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
    }

    private static Bitmap draw(View v) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** Pixels within a little of colour c (in steps of 2). */
    private static int near(Bitmap b, int c) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2) {
                int p = b.getPixel(x, y);
                if ((p >>> 24) > 0xE0 && Math.abs(((p >> 16) & 0xFF) - ((c >> 16) & 0xFF)) < 14 && Math.abs(((p >> 8) & 0xFF) - ((c >> 8) & 0xFF)) < 14
                        && Math.abs((p & 0xFF) - (c & 0xFF)) < 14) n++;
            }
        }
        return n;
    }

    private static int opaqueIn(Bitmap b, int x0, int x1) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = Math.max(0, x0); x < Math.min(b.getWidth(), x1); x += 2) if ((b.getPixel(x, y) >>> 24) > 0xC0) n++;
        return n;
    }

    private static List<BoardDrop.Drop> kinds(BoardLayer l) {
        List<BoardDrop.Drop> out = new ArrayList<>();
        out.add(l.goalDrop(1, "J. Smith", "23'"));
        out.add(l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"}));
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "T. Reyes", "11", "J. Smith", "12"});
        out.add(l.subsDrop(group));
        out.add(varDecision(l));
        out.add(l.momentDrop("HALF TIME", "1–0"));
        out.add(l.momentDrop("FULL TIME", "2–1"));
        out.add(l.momentDrop("KICK-OFF", null));
        return out;
    }

    private static BoardDrop.Drop varDecision(BoardLayer l) {
        VarExplained.Call c = new VarExplained.Call();
        c.kind = "no_goal";
        c.reason = VarExplained.OFFSIDE;
        c.player = "Eli Brandt";
        c.atFault = true;
        c.onField = -1;
        c.minute = "52'";
        VarExplained.Seen v = new VarExplained.Seen();
        v.key = "v1";
        v.call = c;
        return l.varDrop(v);
    }

    // ---- the board's own strip, in its look -----------------------------------------------------------------------------

    @Test public void onScreenItIsTheBoardsOwnStripInItsLookNotTheLowerThird() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (BoardBug.Style st : BoardBug.Style.values()) {
            BoardLayer l = layer(st, true);
            for (BoardDrop.Drop d : kinds(l)) {
                String what = st + " " + d.chip;
                out(l, d);
                assertTrue(what, l.drop.detached());
                assertSame(what, d, l.drop.showing());
                assertNull(what + ": no lower third", l.drop.lowerThirdNow());
                // exactly what slides out of the board: its strip look
                assertSame(what, l.bug.stripLook(), l.drop.look);
                Rect pop = l.popAt();
                assertFalse(what, pop.isEmpty());
                assertFalse(what, Rect.intersects(pop, l.boardBox()));
                assertTrue(what + " " + pop, pop.left >= 0 && pop.right <= SW && pop.top >= 0 && pop.bottom <= SH);
            }
        }
        // Pop out of the board: as it was, beside the board, nothing grown under it.
        BoardPrefs.setNotifyMode(app, PopUps.OUT);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        out(l, varDecision(l));
        assertFalse(l.drop.detached());
        assertEquals(0, l.drop.panel);
        assertNull(l.drop.whyLines());
        assertEquals(2, BoardDrop.pageCount(l.drop.showing()));
    }

    @Test public void theGoalAndFullTimeStandingAloneSayBothCrestsRoundTheScore() {
        BoardPrefs.setNotifyMode(app, PopUps.OUT);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        BoardDrop.Drop goal = l.goalDrop(1, "J. Smith", "23'");
        assertEquals("1–0", goal.alone);
        assertEquals("2–1", l.momentDrop("FULL TIME", "2–1").alone);
        assertNull(l.momentDrop("HALF TIME", "1–0").alone);
        assertEquals("3–2", BoardLayer.aloneScore("3 - 2", null));
        // Out of the board: the scorer's crest alone (the board beside it says the rest).
        out(l, goal);
        int awayOnBoard = near(draw(l.drop), AWAY);
        // Popped up on screen: the other game's layout, both crests and the score, its scorer and minute after.
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (BoardDrop.Drop d : new BoardDrop.Drop[]{l.goalDrop(1, "J. Smith", "23'"), l.momentDrop("FULL TIME", "2–1")}) {
            out(l, d);
            Bitmap b = draw(l.drop);
            assertTrue(d.chip + ": the home crest", near(b, HOME) > 20);
            assertTrue(d.chip + ": the away crest too", near(b, AWAY) > awayOnBoard + 20);
        }
    }

    // ---- its size ------------------------------------------------------------------------------------------------------

    @Test public void popUpSizeDrawsItAtTheBoardsSizeOneAndAHalfOrTwice() {
        assertEquals(PopUps.SIZE_HALF, BoardPrefs.notifySize(app));
        assertEquals(1.5f, PopUps.scale(null), 0f);
        assertEquals("Board size", PopUps.sizeWords(PopUps.SIZE_BOARD));
        assertEquals("1.5×", PopUps.sizeWords(PopUps.SIZE_HALF));
        assertEquals("2×", PopUps.sizeWords(PopUps.SIZE_TWICE));
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        float[] units = new float[3];
        int[] heights = new int[3];
        String[] sizes = {PopUps.SIZE_BOARD, PopUps.SIZE_HALF, PopUps.SIZE_TWICE};
        for (int i = 0; i < 3; i++) {
            BoardPrefs.setNotifySize(app, sizes[i]);
            BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
            out(l, l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"}));
            units[i] = l.drop.unit;
            heights[i] = l.popAt().height();
        }
        // its words and shapes sized from a unit that big (drawn at that size, not a picture scaled)
        assertEquals(1.5f, units[1] / units[0], 0.01f);
        assertEquals(2f, units[2] / units[0], 0.01f);
        assertEquals(1.5f, heights[1] / (float) heights[0], 0.05f);
        assertEquals(2f, heights[2] / (float) heights[0], 0.05f);
        // The menu says it and steps it, round the three.
        BoardPrefs.setNotifySize(app, PopUps.SIZE_HALF);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        String line = BoardMenu.menuLines(l.menuState())[BoardMenu.M_NOTIFY_SIZE];
        assertTrue(line, line.startsWith("Pop-up size:  ‹  1.5×  ›"));
        assertEquals(PopUps.SIZE_TWICE, PopUps.step(PopUps.SIZES, PopUps.SIZE_HALF, 1));
        assertEquals(PopUps.SIZE_BOARD, PopUps.step(PopUps.SIZES, PopUps.SIZE_TWICE, 1));
    }

    // ---- unfolding from its edge, with the swish -----------------------------------------------------------------------

    @Test public void itUnfoldsFromTheEdgeNearestWhereItStands() {
        // pure: corners from the screen's edge they stand against, the centre places from their left end
        assertFalse(PopUps.unfoldsFromRight(PopUps.LOWER_THIRD, true, 700, 500, SW));
        assertFalse(PopUps.unfoldsFromRight(PopUps.BANNER, false, 700, 500, SW));
        assertFalse(PopUps.unfoldsFromRight(PopUps.BOTTOM_LEFT, true, 96, 500, SW));
        assertFalse(PopUps.unfoldsFromRight(PopUps.TOP_LEFT, false, 96, 500, SW));
        assertTrue(PopUps.unfoldsFromRight(PopUps.BOTTOM_RIGHT, true, 1300, 500, SW));
        assertTrue(PopUps.unfoldsFromRight(PopUps.TOP_RIGHT, false, 1300, 500, SW));
        assertTrue(PopUps.unfoldsFromRight(PopUps.CORNER, true, 1300, 500, SW));
        assertFalse(PopUps.unfoldsFromRight(PopUps.CORNER, true, 96, 500, SW));
        assertFalse(PopUps.unfoldsFromRight(PopUps.UNDER, true, 120, 500, SW));
        // On the screen: each place, its edge, and half way out it shows from that edge only.
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (boolean top : new boolean[]{true, false}) {
            for (String place : PopUps.places(top)) {
                BoardPrefs.setNotifyPlace(app, top, place);
                BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, top);
                out(l, l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"}));
                Rect pop = l.popAt();
                boolean right = l.drop.unfoldsFromRight();
                String what = (top ? "top " : "bottom ") + place + " " + pop;
                assertEquals(what, PopUps.unfoldsFromRight(place, top, pop.left, pop.width(), SW), right);
                if (PopUps.BOTTOM_RIGHT.equals(place) || PopUps.TOP_RIGHT.equals(place)) assertTrue(what, right);
                if (PopUps.BOTTOM_LEFT.equals(place) || PopUps.TOP_LEFT.equals(place) || PopUps.LOWER_THIRD.equals(place)
                        || PopUps.BANNER.equals(place)) assertFalse(what, right);
                l.drop.outNow(0.3f);
                Bitmap b = draw(l.drop);
                int w = b.getWidth(), nearSide = right ? opaqueIn(b, w * 3 / 4, w) : opaqueIn(b, 0, w / 4),
                        farSide = right ? opaqueIn(b, 0, w / 4) : opaqueIn(b, w * 3 / 4, w);
                assertTrue(what + ": out from its edge " + nearSide, nearSide > 20);
                assertEquals(what + ": nothing yet at its other end", 0, farSide);
            }
        }
    }

    @Test public void itUnfoldsAsTheBoardsPopOutsSlideWithTheSwishInAndOutAndFadesOnTheLighterTiers() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        BoardPrefs.setSwishOn(app, true);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        tv.get().setContentView(l);
        idle(100);
        BoardDrop.Drop d = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"});
        d.checked = true;
        int was = l.drop.swishes;
        l.drop(d);
        assertSame(d, l.drop.showing());
        assertEquals("a swish on its way in", was + 1, l.drop.swishes);
        assertEquals(BoardLayer.popupGain(com.gathin.broadcast.Sfx.level), l.drop.swishGain, 1e-4f);
        // a card is a quick pop-up: the swish, as before, in the default Mixed; a stats page is a detailed one: Rush
        assertFalse(l.drop.detailed());
        assertEquals(com.gathin.broadcast.Sfx.SWISH, l.drop.swishSound);
        BoardStats stats = new BoardStats(app);
        assertTrue(stats.detailed());
        stats.show(java.util.Collections.singletonList(new String[]{"Possession", "55", "45", "bar"}), true);
        assertFalse("the quick line after a card: quick", stats.detailed());
        stats.show(java.util.Collections.singletonList(new String[]{"Possession", "55", "45", "bar"}));
        assertTrue(stats.detailed());
        // the stats as a broadcast panel, the line-ups: detailed; the quick line as a panel, a card, a goal: quick
        BoardDrop.Drop panel = new BoardDrop.Drop();
        panel.panel = com.gathin.broadcast.BroadcastPop.panel("Match stats", "", null, null, null, "eng.1", "");
        assertTrue(BoardDrop.detailed(panel));
        panel.quick = true;
        assertFalse(BoardDrop.detailed(panel));
        BoardDrop.Drop lineups = new BoardDrop.Drop();
        lineups.lineups = true;
        assertTrue(BoardDrop.detailed(lineups));
        assertFalse(BoardDrop.detailed(d));
        assertEquals(com.gathin.broadcast.Sfx.RUSH_IN, BoardPrefs.popSfx(app, BoardDrop.detailed(lineups), true));
        assertEquals(com.gathin.broadcast.Sfx.SWISH, BoardPrefs.popSfx(app, BoardDrop.detailed(d), true));
        // whole and opaque as it unfolds (no fade), half way through its unfolding at about half its time
        // Whole and opaque as it unfolds (no fade), over the board's own slide time.
        assertEquals(PopUps.UNFOLD_MS, l.drop.moveMs());
        idle(20);
        assertEquals(1f, l.drop.getAlpha(), 0f);
        idle(PopUps.UNFOLD_MS);
        assertEquals(1f, l.drop.out, 0f);
        idle(l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS));
        assertEquals("a swish on its way out", was + 2, l.drop.swishes);
        assertEquals("folding back over the same time", PopUps.UNFOLD_MS, l.drop.moveMs());
        idle(PopUps.UNFOLD_MS + 200);
        assertFalse(l.drop.isOut());
        // Swishes off: none.
        BoardPrefs.setSwishOn(app, false);
        BoardDrop.Drop e = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"36'", "Yellow Card", "Theo Reyes", "home", "k2", "0"});
        e.checked = true;
        l.drop(e);
        assertEquals(was + 2, l.drop.swishes);
        // A lighter tier: a plain fade, whole where it is.
        l.drop.detach(true, true, true);
        l.drop.outNow(0.3f);
        assertTrue(l.drop.plainFade());
    }

    // ---- VAR's explanation ---------------------------------------------------------------------------------------------

    @Test public void varsExplanationGrowsDownUnderTheDecisionAllOfItForAsLongAsItTakesToRead() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (String size : PopUps.SIZES) {
            BoardPrefs.setNotifySize(app, size);
            BoardLayer l = layer(BoardBug.Style.SKY_STACK, true);
            BoardDrop.Drop d = varDecision(l);
            String why = "Eli Brandt was ahead of the second-last defender when the ball was played to him, so he was offside and "
                    + "the goal could not stand; the lines drawn on the replay showed his shoulder and knee beyond the defender's "
                    + "back foot, and the referee was told to give the free kick for offside instead of the goal.";
            d.pages[1][1] = why;
            out(l, d);
            String what = size;
            StaticLayout lines = l.drop.whyLines();
            assertNotNull(what, lines);
            assertEquals(what + ": all its words", why, lines.getText().toString());
            assertEquals(what + ": none cut", why.length(), lines.getLineEnd(lines.getLineCount() - 1));
            assertTrue(what + ": several lines", lines.getLineCount() >= 2);
            for (int i = 0; i < lines.getLineCount(); i++) assertTrue(what, lines.getLineWidth(i) <= lines.getWidth() + 0.5f);
            // its panel under the strip holds every line, and the whole of it is on the screen, clear of the board
            int panel = l.drop.panel;
            assertTrue(what, panel >= lines.getHeight());
            Rect pop = l.popAt();
            int strip = pop.height() - l.drop.head - panel;
            assertTrue(what + ": its strip above the panel " + strip, strip > lines.getHeight() / Math.max(1, lines.getLineCount()));
            assertTrue(what + " " + pop, pop.top >= 0 && pop.bottom <= SH);
            assertFalse(what, Rect.intersects(pop, l.boardBox()));
            // first the decision alone, then the explanation grown under it
            Bitmap first = draw(l.drop);
            l.drop.growNow(1f);
            Bitmap both = draw(l.drop);
            int stripBottom = l.drop.head + strip;
            assertEquals(what, 0, opaqueRows(first, stripBottom + 4, first.getHeight()));
            assertTrue(what, opaqueRows(both, stripBottom + 4, both.getHeight()) > panel / 3);
            // on screen as long as it takes to read: a second for every four words, 3 to 10 s more
            long read = PopUps.reading(why);
            assertEquals(Math.min(10_000L, Math.max(3_000L, why.split("\\s+").length * 250L)), read);
            assertTrue(what, l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS) >= BoardSide.SLIDE_MS + BoardDrop.STEP_MS + read);
        }
        assertEquals(3_000L, PopUps.reading("Offside."));
        assertEquals(10_000L, PopUps.reading(new String(new char[200]).replace("\0", "word ")));
    }

    @Test public void theExplanationGrowsInItsTimeAndTheDecisionStaysForIt() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        tv.get().setContentView(l);
        idle(100);
        BoardDrop.Drop d = varDecision(l);
        d.checked = true;
        l.drop(d);
        assertSame(d, l.drop.showing());
        assertEquals(0f, l.drop.grown(), 0f);
        idle(BoardSide.SLIDE_MS + BoardDrop.STEP_MS + BoardDrop.GROW_MS + 100);
        assertEquals(1f, l.drop.grown(), 0f);
        // (a VAR decision is up its WHY_MS at least, as out of the board)
        long held = Math.max(VarExplained.WHY_MS, l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS));
        for (long t = BoardSide.SLIDE_MS + BoardDrop.STEP_MS + BoardDrop.GROW_MS + 100; t < held - 300; t += 300) {
            assertSame("still up at " + t, d, l.drop.showing());
            idle(300);
        }
        idle(PopUps.UNFOLD_MS + 1200);
        assertFalse(l.drop.isOut());
    }

    private static int opaqueRows(Bitmap b, int y0, int y1) {
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(b.getHeight(), y1); y++) {
            for (int x = 0; x < b.getWidth(); x += 3) {
                if ((b.getPixel(x, y) >>> 24) > 0x80) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    // ---- what it costs ---------------------------------------------------------------------------------------------------

    @Test public void drawnWithLittleMadeEachFrame() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        Bitmap b = Bitmap.createBitmap(SW, 400, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        StringBuilder worst = new StringBuilder();
        for (BoardDrop.Drop d : kinds(l)) {
            out(l, d);
            l.drop.growNow(1f);
            for (int i = 0; i < 3; i++) l.drop.draw(cv);
            int n = 30;
            long a0 = FrameMeter.allocated();
            for (int i = 0; i < n; i++) {
                l.drop.outNow(0.2f + 0.8f * i / n);
                l.drop.draw(cv);
            }
            long bytes = (FrameMeter.allocated() - a0) / n;
            if (bytes > BoardLooksDrawCostTest.DRAW_BYTES) worst.append(d.chip).append(' ').append(bytes).append(" B; ");
        }
        assertTrue("made too much a frame: " + worst, worst.length() == 0);
    }
}
