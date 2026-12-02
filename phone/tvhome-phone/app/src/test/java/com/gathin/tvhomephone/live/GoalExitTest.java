package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import com.gathin.broadcast.GoalReveal;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The end of the new goal animation: the whole strip slides off to the left (its right edge crossing the board), the board
 * itself never moving, uncovered as the strip leaves and already showing the new score; by the end the strip is gone.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GoalExitTest {
    private static OverlayBug.Look look(String score) {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "CHE";
        l.away = "OPP";
        l.score = score;
        l.clock = "63:12";
        l.live = true;
        l.homeColour = 0xFF034694;
        l.awayColour = 0xFFC8102E;
        l.homeBody = 0xFFFFFFFF;
        l.homeAlt = 0xFFFFFFFF;
        l.awayBody = 0xFFC8102E;
        return l;
    }

    private static Bitmap frame(TilesAlertPreviewTest.Scene sc, long t) {
        sc.bug.set(look("1–0"));
        sc.bug.animAt(100_000L);
        sc.bug.shownAt(1f);
        if (t >= 0 && t < GoalReveal.TOTAL_MS) sc.bug.goalNow(1, t, "0–0"); else sc.bug.goalNow(1, -1, null);
        Bitmap b = Bitmap.createBitmap(sc.bug.getWidth(), sc.bug.getHeight(), Bitmap.Config.ARGB_8888);
        sc.bug.draw(new Canvas(b));
        return b;
    }

    /** Whether two pixels differ by more than the layer's rounding (a channel by over 12). */
    private static boolean differ(int p, int q) {
        for (int sh = 0; sh <= 24; sh += 8) if (Math.abs(((p >> sh) & 0xFF) - ((q >> sh) & 0xFF)) > 12) return true;
        return false;
    }

    /** The right-most column in which the two pictures differ (-1: none), over the rows. */
    private static int lastDiff(Bitmap a, Bitmap b) {
        for (int x = a.getWidth() - 1; x >= 0; x--) {
            for (int y = 0; y < a.getHeight(); y++) if (differ(a.getPixel(x, y), b.getPixel(x, y))) return x;
        }
        return -1;
    }

    private static TilesAlertPreviewTest.Scene scene(OverlayBug.Style style) {
        TilesAlertPreviewTest.Scene sc = new TilesAlertPreviewTest.Scene(RuntimeEnvironment.getApplication(), style, "eng.1", "English Premier League", 150);
        sc.bug.names("Chelsea", "Opponents");
        sc.bug.teams("363", "999");
        sc.bug.goalLook("clubs");
        sc.bug.game("exit-test");
        return sc;
    }

    @Test
    public void theStripSlidesOffToTheLeftAndTheBoardNeverMoves() {
        for (OverlayBug.Style style : new OverlayBug.Style[]{OverlayBug.Style.TILES, OverlayBug.Style.CLASSIC}) {
            TilesAlertPreviewTest.Scene sc = scene(style);
            int set = OverlayBug.setFor(style, "exit-test", "clubs");
            assertEquals(com.gathin.broadcast.BoardFx.GOAL_REVEAL, set);
            frame(sc, -1);   // the board takes its score
            Bitmap rest = frame(sc, -1);
            int w = rest.getWidth();
            // the strip whole over the board as the exit begins
            Bitmap start = frame(sc, GoalReveal.EXIT_FROM);
            // about halfway across (the slide eases out: half its way in a fifth of its time)
            long tMid = GoalReveal.EXIT_FROM + 103;
            float ex = GoalReveal.exit(tMid, false);
            assertEquals(0.5f, ex, 0.05f);
            Bitmap mid = frame(sc, tMid);
            // the new score is what the board shows as the strip leaves
            assertEquals("1–0", OverlayBug.scoreDrawn(set, tMid, "0–0", "1–0"));
            int edge = Math.round(w * (1f - ex));
            int last = lastDiff(mid, rest), lastStart = lastDiff(start, rest);
            // the strip is there at the left, and only there: nothing right of its trailing edge differs from the board at rest
            assertTrue(style + ": strip at the left (" + last + " of " + w + ")", last > w * 0.1f);
            assertTrue(style + ": it covers less than at the start (" + last + " vs " + lastStart + ")", last < lastStart);
            assertTrue(style + ": only the left part (" + last + " of " + w + ")", last < w * 0.8f);
            if (style == OverlayBug.Style.TILES) {
                // the whole board is the strip's: its edge a little past the board's middle, never beyond it
                assertTrue(style + ": edge " + last + " vs " + edge, last <= edge + 2);
            }
            // the right part is the board as it rests: the same pixels (to the layer's rounding), the board having never moved
            for (int x = Math.min(w - 1, last + 2); x < w; x++) {
                for (int y = 0; y < rest.getHeight(); y++) assertTrue(style + " x=" + x + " y=" + y, !differ(rest.getPixel(x, y), mid.getPixel(x, y)));
            }
            // by the end of the slide it is gone, and after it
            Bitmap end = frame(sc, GoalReveal.TOTAL_MS - 1);
            assertEquals(style + ": gone at the end", -1, lastDiff(end, rest));
            assertEquals(style + ": gone after", -1, lastDiff(frame(sc, GoalReveal.TOTAL_MS), rest));
        }
    }
}
