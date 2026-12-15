package com.gathin.tvhomephone.live;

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
import android.widget.FrameLayout;

import com.gathin.broadcast.PopUps;
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;

/**
 * The phone's notifications popping up on screen as the board's own pop-out (PopUps), as Homefield TV's: the strip that
 * slides out of the board in its look, standing on its own where the family put it, 1.5x unless Pop-up size says the
 * board's size or 2x (drawn at that size), unfolding from its own edge and folding back to it with the swish at the
 * pop-ups' level, the board's goal with both crests round the score, VAR's explanation growing down under the decision,
 * all of it, for as long as it takes to read. Made-up clubs (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PopOutAnywhereTest {
    private static final int W = 1920, H = 1080, BOARD_X = 120, BOARD_TOP = 60;
    private static final int HOME = 0xFF1B458F, AWAY = 0xFFC8102E;

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @After public void clear() {
        app().getSharedPreferences("score_overlay", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "popout-1";
        g.slug = "made.up";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.period = 2;
        g.homeScore = 1;
        return g;
    }

    /** A made-up crest: a square in a club's colour. */
    private static Bitmap crest(int colour) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static ScoreBoard.Drop card() {
        ScoreBoard.Drop d = new ScoreBoard.Drop();
        d.chip = "YELLOW CARD";
        d.title = "Marco Okafor";
        d.line = "34'";
        d.homeColour = HOME;
        d.awayColour = AWAY;
        d.side = 2;
        return d;
    }

    private static ScoreBoard.Drop goal() {
        ScoreBoard.Drop d = ScoreBoard.goalDrop(game(), new String[]{"G|popout-1|23'|J. Smith", "J. Smith", "23'", "home", ""});
        d.homeCrest = crest(HOME);
        d.awayCrest = crest(AWAY);
        return d;
    }

    private static final String WHY = "Eli Brandt was ahead of the second-last defender when the ball was played to him, so he was "
            + "offside and the goal could not stand; the lines drawn on the replay showed his shoulder beyond the defender's back "
            + "foot, and the referee was told to give the free kick for offside instead of the goal.";

    private static ScoreBoard.Drop decision() {
        ScoreBoard.Drop d = ScoreBoard.varDrop(game(), "NO GOAL", "Offside");
        d.why = new VarExplained.Why();
        d.why.text = WHY;
        return d;
    }

    private static ScoreBoard board(Context c, FrameLayout root, int boardTop) {
        ScoreBoard b = new ScoreBoard(c, new ScoreBoard.Source() {
            @Override public com.gathin.tvhomephone.live.Channel channel() { return null; }

            @Override public Game game() { return null; }

            @Override public long behindMs(boolean channelGame) { return 0; }

            @Override public void tapped() {}

            @Override public void held() {}

            @Override public void alertTapped(Events.Alert a) {}
        });
        root.addView(b.view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(b.pop, root.indexOfChild(b.view) + 1);
        // on a window, as in the app, so what it posts runs
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(root);
        layout(root);
        b.frame(0, 0, W, H, BOARD_X, boardTop);
        return b;
    }

    private static void layout(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
    }

    private static Bitmap draw(View v) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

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

    @Test public void theBoardsOwnStripInItsLookAtOneAndAHalfUnlessChosen() {
        Context c = app();
        assertEquals(PopUps.SIZE_HALF, ScoreBoard.notifySize(c));
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        int[] heights = new int[3];
        float[] units = new float[3];
        String[] sizes = {PopUps.SIZE_BOARD, PopUps.SIZE_HALF, PopUps.SIZE_TWICE};
        for (int i = 0; i < 3; i++) {
            ScoreBoard.setNotifySize(c, sizes[i]);
            FrameLayout root = new FrameLayout(c);
            ScoreBoard b = board(c, root, BOARD_TOP);
            b.show(card());
            assertSame(b.pop, b.current());
            assertTrue(b.pop.detached());
            assertNull("not the lower third", b.pop.lowerThirdNow());
            assertSame("the board's own strip look", b.bug.stripLook(), b.pop.look);
            heights[i] = b.popAt().height();
            units[i] = b.pop.unit;
            b.stop();
        }
        assertEquals(1.5f, units[1] / units[0], 0.01f);
        assertEquals(2f, units[2] / units[0], 0.01f);
        assertEquals(1.5f, heights[1] / (float) heights[0], 0.06f);
        assertEquals(2f, heights[2] / (float) heights[0], 0.06f);
    }

    @Test public void theGoalStandingAloneSaysBothCrestsRoundTheScore() {
        Context c = app();
        ScoreBoard.Drop g = goal();
        assertEquals("1–0", g.alone);
        // the same strip, out of the board then standing alone: the away crest only when alone
        BoardDrop p = new BoardDrop(c);
        OverlayBug bug = new OverlayBug(c);
        p.place(bug.stripLook(), 48 * ScoreBoard.TEXT, 0, false, 0);
        int w = p.widthFor(g, 48, 1100);
        FrameLayout root = new FrameLayout(c);
        root.addView(p, new FrameLayout.LayoutParams(w, 48));
        layout(root);
        p.showNow(g, 0, 0f, 1f);
        int onBoard = near(draw(p), AWAY);
        p.detach(true, true, false);
        w = p.widthFor(g, 48, 1100);
        p.setLayoutParams(new FrameLayout.LayoutParams(w, 48));
        layout(root);
        p.showNow(g, 0, 0f, 1f);
        Bitmap alone = draw(p);
        assertTrue(near(alone, HOME) > 20);
        assertTrue(near(alone, AWAY) > onBoard + 20);
    }

    @Test public void itUnfoldsFromItsEdgeWithTheSwishInAndOut() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        PlayerIntro.setSwishOn(c, true);
        for (String place : new String[]{PopUps.LOWER_THIRD, PopUps.BOTTOM_RIGHT, PopUps.BOTTOM_LEFT}) {
            ScoreBoard.setNotifyPlace(c, true, place);
            FrameLayout root = new FrameLayout(c);
            ScoreBoard b = board(c, root, BOARD_TOP);
            int was = b.pop.swishes;
            b.show(card());
            layout(root);
            assertEquals(place + ": a swish in", was + 1, b.pop.swishes);
            assertEquals(PopUps.gain(com.gathin.broadcast.Sfx.level), b.pop.swishGain, 1e-4f);
            boolean right = b.pop.unfoldsFromRight();
            assertEquals(place, PopUps.BOTTOM_RIGHT.equals(place), right);
            // unfolding over the board's slide time, whole and opaque; part way out it shows from its own edge only
            assertEquals(PopUps.UNFOLD_MS, b.pop.moveMs());
            idle(20);
            assertEquals(1f, b.pop.getAlpha(), 0f);
            b.pop.outNow(0.3f);
            Bitmap bm = draw(b.pop);
            int w = bm.getWidth(), near = right ? opaqueIn(bm, w * 4 / 5, w) : opaqueIn(bm, 0, w / 5),
                    far = right ? opaqueIn(bm, 0, w / 5) : opaqueIn(bm, w * 4 / 5, w);
            assertTrue(place + " " + near, near > 10);
            assertEquals(place, 0, far);
            idle(b.pop.showFor(ScoreBoard.POP_LEAST) + 200);
            assertEquals(place + ": a swish out", was + 2, b.pop.swishes);
            b.stop();
        }
    }

    @Test public void varsExplanationGrowsUnderTheDecisionAllOfIt() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        ScoreBoard.setNotifyLook(c, PopUps.LOOK_BOARD);
        for (String size : PopUps.SIZES) {
            ScoreBoard.setNotifySize(c, size);
            FrameLayout root = new FrameLayout(c);
            ScoreBoard b = board(c, root, BOARD_TOP);
            ScoreBoard.Drop d = decision();
            b.show(d);
            layout(root);
            assertSame(size, d, b.pop.drop());
            StaticLayout lines = b.pop.whyLines();
            assertNotNull(size, lines);
            assertEquals(size, WHY, lines.getText().toString());
            assertEquals(size, WHY.length(), lines.getLineEnd(lines.getLineCount() - 1));
            assertTrue(size, b.pop.panel >= lines.getHeight());
            Rect pop = b.popAt();
            assertTrue(size + " " + pop, pop.top >= 0 && pop.bottom <= H);
            assertEquals(0f, b.pop.grown(), 0f);
            idle(BoardSide.SLIDE_MS + BoardDrop.STEP_MS + BoardDrop.GROW_MS + 100);
            assertEquals(size, 1f, b.pop.grown(), 0f);
            assertTrue(size, b.pop.showFor(ScoreBoard.POP_LEAST) >= BoardSide.SLIDE_MS + BoardDrop.STEP_MS + PopUps.reading(WHY));
            b.stop();
        }
    }
}
