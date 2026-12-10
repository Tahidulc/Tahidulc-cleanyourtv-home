package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * A goal's pop-up (GoalPop), both styles: it opens on the score before the goal and ticks the scoring side's digit; the
 * scorer's plate has his photo (else the club's crest) and the assist; the hand-back has no frame with neither the pop-up
 * nor the board, and the board's alpha only rises, to 1, where it sits; a goal is over in about 6 s; no layout pass while
 * it moves; lighter motion keeps the timeline. Made-up clubs and plain-colour pictures only.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GoalPopTest {
    private static final int W = 1920, H = 1080;
    /** Where the board sits (its place, in the corner the family put it). */
    private static final int BX = 1500, BY = 64, BW = 330, BH = 66;

    private static Bitmap solid(int colour, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static GoalPop.Data data(String style, boolean light) {
        GoalPop.Data d = new GoalPop.Data();
        d.style = style;
        d.homeName = "WHITEBROOK ROVERS";
        d.awayName = "HARTWELL CITY";
        d.compName = "Made-up League";
        d.homeColour = 0xFFC8102E;
        d.awayColour = 0xFF1B3F8F;
        d.homeCrest = solid(0xFF00C000, 64, 64);
        d.awayCrest = solid(0xFF0000C0, 64, 64);
        d.score = new int[]{2, 1};
        d.side = 1;
        d.scorer = "Sam Example";
        d.minute = "67'";
        d.assist = "Alex Sample";
        d.clockSecs = 66 * 60 + 12;
        d.light = light;
        return d;
    }

    /** The pop-up over a screen with the board where it sits, laid out once, as on the TV. */
    private static final class Stage implements GoalPop.Host {
        final FrameLayout root;
        final View board;
        final GoalPop pop;
        int gone, back, done;

        Stage(GoalPop.Data d) {
            Context c = RuntimeEnvironment.getApplication();
            root = new FrameLayout(c);
            board = new View(c);
            board.setBackgroundColor(Color.WHITE);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(BW, BH);
            lp.leftMargin = BX;
            lp.topMargin = BY;
            root.addView(board, lp);
            GoalPop.Parts parts = GoalPop.make(c, d, Math.min(W / 1920f, H / 1080f));
            pop = new GoalPop(c, parts, W, H, board, this);
            root.addView(pop, new FrameLayout.LayoutParams(-1, -1));
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
        }

        @Override public void boardGone() {
            gone++;
            board.setVisibility(View.INVISIBLE);
        }

        @Override public boolean boardBack() {
            back++;
            board.setAlpha(0f);
            board.setVisibility(View.VISIBLE);
            return true;
        }

        @Override public void boardAt(RectF out) {
            out.set(BX, BY, BX + BW, BY + BH);
        }

        @Override public void done(GoalPop p) {
            done++;
        }

        boolean boardShows() {
            return board.getVisibility() == View.VISIBLE && board.getAlpha() > 0.02f;
        }
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void theDigitTicksFromTheScoreBeforeTheGoal() {
        assertEquals(1, GoalPop.before(new int[]{2, 1}, 1)[0]);
        assertEquals(1, GoalPop.before(new int[]{2, 1}, 1)[1]);
        assertEquals(0, GoalPop.before(new int[]{2, 1}, 2)[1]);
        assertEquals(2, GoalPop.before(new int[]{2, 1}, 2)[0]);
        for (String style : new String[]{"strap", "classic"}) {
            Stage s = new Stage(data(style, false));
            View old = s.pop.oldDigit(), nu = s.pop.newDigit();
            assertNotNull(style + ": the digit before the goal", old);
            assertNotNull(style + ": the digit after it", nu);
            assertFalse(style + ": they differ", s.pop.parts().homeOld.bmp.sameAs(s.pop.parts().homeNew.bmp));
            // the other side's stays as it is: no tick there
            assertTrue(style + ": the away digit is one", s.pop.parts().awayOld == s.pop.parts().awayNew);
            // as it opens: the score before the goal (1-1)
            s.pop.frame(0.6f);
            assertEquals(style + ": the old digit shows as it opens", 1f, old.getAlpha(), 1e-4f);
            assertEquals(style + ": the new one not yet", 0f, nu.getAlpha(), 1e-4f);
            // mid-tick: the old going up and out, the new coming up from below
            s.pop.frame(0.95f);
            assertTrue(style + ": the old one going up", old.getTranslationY() < 0f);
            assertTrue(style + ": the new one coming up", nu.getTranslationY() > 0f && nu.getAlpha() > 0f);
            // the box bumps as it ticks, and a flash of the kit colour
            s.pop.frame(GoalPop.BUMP_PEAK);
            View box = (View) old.getParent();
            assertEquals(style + ": to 1.035", GoalPop.BUMP, box.getScaleX(), 1e-3f);
            assertNotNull(style + ": a flash", s.pop.parts().flash);
            // after: 2-1, settled where it belongs
            s.pop.frame(1.4f);
            assertEquals(style + ": the old one gone", 0f, old.getAlpha(), 1e-4f);
            assertEquals(style + ": the new one there", 1f, nu.getAlpha(), 1e-4f);
            assertEquals(style + ": in its place", 0f, nu.getTranslationY(), 0.5f);
        }
    }

    @Test public void theTickTakesItsTimesOnAnEaseInAndACriticallyDampedSpring() {
        assertEquals(0.22f, GoalPop.TICK_OUT1 - GoalPop.TICK_OUT0, 1e-4f);
        assertEquals(0.44f, GoalPop.TICK_IN1 - GoalPop.TICK_IN0, 1e-4f);
        float last = 0f;
        for (int i = 0; i <= 100; i++) {
            float x = GoalPop.spring(i / 100f);
            assertTrue("never overshoots", x <= 1f + 1e-5f);
            assertTrue("only rises", x >= last - 1e-5f);
            last = x;
        }
        assertEquals(1f, GoalPop.spring(1f), 0f);
        // FastOutSlowIn: cubic-bezier(0.4, 0, 0.2, 1)
        assertTrue("fast out", GoalPop.fosi(0.5f) > 0.7f);
        assertEquals(0f, GoalPop.fosi(0f), 0f);
        assertEquals(1f, GoalPop.fosi(1f), 0f);
    }

    @Test public void theScorersPlateHasHisPhotoElseTheCrestAndTheAssist() {
        for (String style : new String[]{"strap", "classic"}) {
            // his photo
            GoalPop.Data d = data(style, false);
            d.photo = solid(0xFFFF00FF, 120, 160);
            GoalPop.Parts p = GoalPop.make(RuntimeEnvironment.getApplication(), d, 1f);
            assertNotNull(style + ": a plate", p.plate);
            assertNotNull(style + ": his photo", p.photo);
            int mid = p.photo.bmp.getPixel(p.photo.bmp.getWidth() / 2, p.photo.bmp.getHeight() / 2);
            assertEquals(style + ": the photo drawn on it", 0xFFFF00FF, mid);
            assertNotNull(style + ": his name", p.plName);
            assertNotNull(style + ": the assist", p.plAssist);
            // under the side that scored (home: the left half)
            assertTrue(style + ": under the home side", p.plateClip.centerX() < 960f);
            // no photo: the club's crest
            d = data(style, false);
            d.photo = null;
            p = GoalPop.make(RuntimeEnvironment.getApplication(), d, 1f);
            mid = p.photo.bmp.getPixel(p.photo.bmp.getWidth() / 2, p.photo.bmp.getHeight() / 2);
            assertEquals(style + ": the crest instead", 0xFF00C000, mid);
            // no assist known: none shown
            d = data(style, false);
            d.assist = "";
            d.side = 2;
            p = GoalPop.make(RuntimeEnvironment.getApplication(), d, 1f);
            assertNull(style + ": no assist line", p.plAssist);
            assertTrue(style + ": under the away side", p.plateClip.centerX() > 960f);
            mid = p.photo.bmp.getPixel(p.photo.bmp.getWidth() / 2, p.photo.bmp.getHeight() / 2);
            assertEquals(style + ": the away crest", 0xFF0000C0, mid);
        }
    }

    @Test public void thePlatesPartsComeInTurnAndHoldToFiveSeconds() {
        assertEquals(1.9f, GoalPop.PLATE0, 1e-4f);
        assertTrue(GoalPop.PHOTO0 < GoalPop.NAME0 && GoalPop.NAME0 < GoalPop.ASSIST0);
        assertTrue(GoalPop.PLATE_BACK0 >= 5.0f);
        Stage s = new Stage(data("strap", false));
        View plate = s.pop.plateView();
        assertNotNull(plate);
        s.pop.frame(1.8f);
        assertEquals("not out before 1.9 s", 0f, plate.getAlpha(), 1e-4f);
        s.pop.frame(2.6f);
        assertEquals("out", 1f, plate.getAlpha(), 1e-4f);
        s.pop.frame(5.0f);
        assertEquals("held at 5 s", 1f, plate.getAlpha(), 1e-4f);
        assertEquals("held where it is", 0f, plate.getTranslationY(), 0.5f);
    }

    @Test public void theAssistIsFoundInTheSummarysEvents() {
        List<String[]> ev = new ArrayList<>();
        ev.add(new String[]{"12'", "Goal", "Other Player", "2", "k1", "Some One"});
        ev.add(new String[]{"67'", "Goal", "Sam Example", "1", "k2", "Alex Sample"});
        assertEquals("Alex Sample", GoalPop.assistFor(ev, "Sam Example", "67'"));
        assertEquals("Alex Sample", GoalPop.assistFor(ev, "Sam Example (pen)", ""));
        assertEquals("", GoalPop.assistFor(ev, "Nobody Here", "67'"));
        assertEquals("", GoalPop.assistFor(null, "Sam Example", "67'"));
    }

    /**
     * The hand-back, every 40 ms: the pop-up or the board on the screen in every frame, the board's alpha only rising and
     * at 1 at the end (no dip below 0.9), its size its own, exactly where it sits.
     */
    @Test public void theHandBackHasNoEmptyFrameAndNoDip() {
        for (String style : new String[]{"strap", "classic"}) {
            for (boolean light : new boolean[]{false, true}) {
                String what = style + (light ? ", light" : "");
                Stage s = new Stage(data(style, light));
                float last = -1f;
                for (int ms = 0; ms <= Math.round(GoalPop.END * 1000f); ms += 40) {
                    float t = ms / 1000f;
                    s.pop.frame(t);
                    if (t < GoalPop.BOARD_OUT1) continue;
                    assertTrue(what + ": at " + ms + " ms the pop-up or the board shows", s.pop.popAlpha() > 0.02f || s.boardShows());
                    if (t >= GoalPop.MORPH0) {
                        assertEquals(what + ": the board back once", 1, s.back);
                        assertTrue(what + ": its alpha only rises at " + ms + " ms", s.board.getAlpha() >= last - 1e-5f);
                        last = s.board.getAlpha();
                    }
                }
                s.pop.frame(GoalPop.END);
                assertTrue(what + ": no dip at the end", s.board.getAlpha() >= 0.9f);
                assertEquals(what + ": at 1", 1f, s.board.getAlpha(), 0f);
                assertEquals(what + ": its own width", 1f, s.board.getScaleX(), 0f);
                assertEquals(what + ": its own height", 1f, s.board.getScaleY(), 0f);
                assertEquals(what + ": where it sits across", 0f, s.board.getTranslationX(), 0.5f);
                assertEquals(what + ": where it sits down", 0f, s.board.getTranslationY(), 0.5f);
                assertEquals(what + ": the pop-up faded", 0f, s.pop.popAlpha(), 1e-4f);
                assertEquals(what + ": the board went once", 1, s.gone);
            }
        }
    }

    /** The morph's path: from the bar to the board, its size between the two, on a curve (not a straight line). */
    @Test public void theHandBackFollowsAGentleCurveIntoTheBoard() {
        RectF from = new RectF(310, 806, 1610, 930), to = new RectF(BX, BY, BX + BW, BY + BH), at = new RectF();
        GoalPop.morph(GoalPop.MORPH0, from, to, false, at);
        assertEquals(from.left, at.left, 0.01f);
        assertEquals(from.width(), at.width(), 0.01f);
        GoalPop.morph(GoalPop.MORPH1, from, to, false, at);
        assertEquals(to.left, at.left, 0.01f);
        assertEquals(to.top, at.top, 0.01f);
        assertEquals(to.width(), at.width(), 0.01f);
        // halfway in time: off the straight line between the two centres
        GoalPop.morph((GoalPop.MORPH0 + GoalPop.MORPH1) / 2f, from, to, false, at);
        float m = GoalPop.fosi(0.5f);
        float lineX = from.centerX() + (to.centerX() - from.centerX()) * m, lineY = from.centerY() + (to.centerY() - from.centerY()) * m;
        assertTrue("a curve", Math.hypot(at.centerX() - lineX, at.centerY() - lineY) > 10.0);
    }

    /** Classic's goal skips the kick-off opening: over in under 6.5 s, played on the clock, ending where the board sits. */
    @Test public void aClassicGoalIsOverInUnderSixAndAHalfSecondsAtTheBoardsPlace() {
        assertTrue(GoalPop.END < 6.5f);
        float scale = android.animation.ValueAnimator.getDurationScale();
        setDurationScale(1f);
        try {
            playedOnTheClock();
        } finally {
            setDurationScale(scale);
        }
    }

    private static void setDurationScale(float s) {
        try {
            java.lang.reflect.Method m = android.animation.ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
            m.setAccessible(true);
            m.invoke(null, s);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void playedOnTheClock() {
        for (String style : new String[]{"classic", "strap"}) {
            Stage s = new Stage(data(style, false));
            s.pop.start();
            long total;
            try {
                java.lang.reflect.Field f = GoalPop.class.getDeclaredField("anim");
                f.setAccessible(true);
                total = ((android.animation.ValueAnimator) f.get(s.pop)).getTotalDuration();
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            assertTrue(style + ": in under 6.5 s (" + total + " ms)", total < 6_500);
            assertTrue(style + ": about 6 s (" + total + " ms)", total >= 5_900);
            long ms = 0;
            while (s.done == 0 && ms < 10_000) {
                idle(40);
                ms += 40;
            }
            assertEquals(style + ": over", 1, s.done);
            assertEquals(style + ": the board at alpha 1", 1f, s.board.getAlpha(), 0f);
            assertEquals(style + ": its own size", 1f, s.board.getScaleX(), 0f);
            assertEquals(style + ": where it sits", 0f, s.board.getTranslationX(), 0.5f);
            assertEquals(style + ": where it sits", 0f, s.board.getTranslationY(), 0.5f);
        }
    }

    /** No layout pass while it moves: every frame sets translation, scale and alpha only. */
    @Test public void noLayoutPassWhileItMoves() {
        for (String style : new String[]{"strap", "classic"}) {
            for (boolean light : new boolean[]{false, true}) {
                Stage s = new Stage(data(style, light));
                int before = s.pop.layouts[0];
                for (int ms = 0; ms <= Math.round(GoalPop.END * 1000f); ms += 16) s.pop.frame(ms / 1000f);
                assertEquals(style + (light ? ", light" : "") + ": no requestLayout on the pop-up's views", before, s.pop.layouts[0]);
                assertFalse(s.pop.isLayoutRequested());
            }
        }
    }

    /** Lighter motion: the same timeline, every distance 0.4 times, no flash. */
    @Test public void lighterMotionKeepsTheTimings() {
        for (String style : new String[]{"strap", "classic"}) {
            Stage full = new Stage(data(style, false)), lite = new Stage(data(style, true));
            assertNull(style + ": no flash", lite.pop.parts().flash);
            assertNotNull(lite.pop.plateView());
            for (float t : new float[]{0.95f, 2.1f, 5.2f}) {
                full.pop.frame(t);
                lite.pop.frame(t);
                float a = full.pop.oldDigit().getTranslationY(), b = lite.pop.oldDigit().getTranslationY();
                assertEquals(style + ": the tick's distance at " + t, a * GoalPop.LIGHT, b, 0.6f);
                assertEquals(style + ": the plate's distance at " + t, full.pop.plateView().getTranslationY() * GoalPop.LIGHT,
                        lite.pop.plateView().getTranslationY(), 0.6f);
            }
            // the same moments: the plate out by the same time, the board back on the same frame
            for (float t : new float[]{1.8f, 2.6f, 5.0f}) {
                full.pop.frame(t);
                lite.pop.frame(t);
                assertEquals(style + ": the plate shown alike at " + t, full.pop.plateView().getAlpha() > 0f, lite.pop.plateView().getAlpha() > 0f);
            }
            full.pop.frame(GoalPop.MORPH0);
            lite.pop.frame(GoalPop.MORPH0);
            assertEquals(1, full.back);
            assertEquals(1, lite.back);
            full.pop.frame(GoalPop.END);
            lite.pop.frame(GoalPop.END);
            assertEquals(full.board.getAlpha(), lite.board.getAlpha(), 0f);
        }
    }

    /** The pop-up's sound under the commentary: about 0.25 of the channel, whatever the board's sounds' level. */
    @Test public void thePopUpsSoundIsAQuarter() {
        assertEquals(0.25f, BoardLayer.POPUP_LEVEL, 0f);
        assertEquals(0.25f, BoardLayer.popupGain(0.4f) * 0.4f, 1e-5f);
        assertEquals(0.25f, BoardLayer.popupGain(1f) * 1f, 1e-5f);
        assertEquals(0f, BoardLayer.popupGain(0f), 0f);
    }
}
