package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.GoalReveal;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The new goal animation comes out of the scoring team's side and goes back into it: a home goal's strip from behind the left
 * tile (Tiles) sliding right and back left into it, an away goal's the mirror image; the board never moves, the scoring
 * tile staying on top of the strip (with a small pulse as the strip goes in).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GoalSideTest {
    private static OverlayBug.Look look(String score) {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "LIV";
        l.away = "ARS";
        l.score = score;
        l.clock = "63:12";
        l.live = true;
        l.homeColour = 0xFFC8102E;
        l.awayColour = 0xFFDB0007;
        l.homeBody = 0xFFFFFFFF;
        l.homeAlt = 0xFFFFFFFF;
        l.awayBody = 0xFF1B458F;
        return l;
    }

    private static TilesAlertPreviewTest.Scene scene(OverlayBug.Style style, int side) {
        TilesAlertPreviewTest.Scene sc = new TilesAlertPreviewTest.Scene(RuntimeEnvironment.getApplication(), style, "eng.1", "English Premier League", 150);
        sc.bug.names("Liverpool", "Arsenal");
        sc.bug.teams("364", "359");
        sc.bug.goalLook("clubs");
        sc.bug.game("side-test");
        return sc;
    }

    private static Bitmap frame(TilesAlertPreviewTest.Scene sc, int side, long t) {
        sc.bug.set(look(side == 1 ? "1–0" : "0–1"));
        sc.bug.animAt(100_000L);
        sc.bug.shownAt(1f);
        if (t >= 0 && t < GoalReveal.TOTAL_MS) sc.bug.goalNow(side, t, side == 1 ? "0–0" : "0–0"); else sc.bug.goalNow(side, -1, null);
        Bitmap b = Bitmap.createBitmap(sc.bug.getWidth(), sc.bug.getHeight(), Bitmap.Config.ARGB_8888);
        sc.bug.draw(new Canvas(b));
        return b;
    }

    /** Whether two pixels differ by more than the layer's rounding (a channel by over 12). */
    private static boolean differ(int p, int q) {
        for (int sh = 0; sh <= 24; sh += 8) if (Math.abs(((p >> sh) & 0xFF) - ((q >> sh) & 0xFF)) > 12) return true;
        return false;
    }

    /** The {left, right} columns the two pictures differ in ({-1, -1}: none). */
    private static int[] span(Bitmap a, Bitmap b) {
        return span(a, b, a.getHeight());
    }

    /** As span, over the rows above yMax (a tile's own edge rows, where it blends over the strip, left out). */
    private static int[] span(Bitmap a, Bitmap b, int yMax) {
        int lo = -1, hi = -1;
        for (int x = 0; x < a.getWidth(); x++) {
            for (int y = 0; y < Math.min(yMax, a.getHeight()); y++) {
                if (differ(a.getPixel(x, y), b.getPixel(x, y))) {
                    if (lo < 0) lo = x;
                    hi = x;
                    break;
                }
            }
        }
        return new int[]{lo, hi};
    }

    @Test
    public void onTilesTheStripComesOutOfTheScoringTileAndGoesBackIntoItBothWays() {
        for (int side = 1; side <= 2; side++) {
            TilesAlertPreviewTest.Scene sc = scene(OverlayBug.Style.TILES, side);
            frame(sc, side, -1);
            Bitmap rest = frame(sc, side, -1);
            int w = rest.getWidth(), h = rest.getHeight();
            float[] e = new CompBug(RuntimeEnvironment.getApplication()).tileEdges(new CompBug.Data(), w, h);
            float u = e[4], tuck = u * 0.2f;
            // the strip's room: from under the scoring tile to the board's far end
            float aL = side == 1 ? e[1] - tuck : 0f, aR = side == 1 ? w : e[2] + tuck, aW = aR - aL;
            // about half way out (the entrance eases out: half in a fifth of its time), and about half way back
            long tOut = 93, tBack = GoalReveal.EXIT_FROM + 103;
            for (long t : new long[]{tOut, tBack}) {
                float vis = GoalReveal.out(t, false);
                assertEquals(0.5f, vis, 0.06f);
                Bitmap mid = frame(sc, side, t);
                int[] sp = span(mid, rest, Math.round(u - 6f));
                String name = "side " + side + " t=" + t + " span " + sp[0] + ".." + sp[1] + " of " + w;
                assertTrue(name + ": drawn", sp[0] >= 0);
                if (side == 1) {
                    // from the home tile's edge towards the right only: short of the board's far end
                    float edge = aL + vis * aW;
                    // (behind the tile, its rounded corners letting the strip show a little: never further under it than its tuck)
                    assertTrue(name + ": starts at the tile, not over it", sp[0] >= e[1] - tuck - 2f);
                    assertTrue(name + ": reaches about " + edge, sp[1] <= edge + 3f && sp[1] >= edge - 0.12f * w);
                    assertTrue(name + ": short of the right", sp[1] < w * 0.85f);
                } else {
                    float edge = aR - vis * aW;
                    assertTrue(name + ": starts at the tile, not over it", sp[1] <= e[2] + tuck + 2f);
                    assertTrue(name + ": reaches about " + edge, sp[0] >= edge - 3f && sp[0] <= edge + 0.12f * w);
                    assertTrue(name + ": short of the left", sp[0] > w * 0.15f);
                }
            }
            // the strip is gone at the end, the board as it was
            int[] gone = span(frame(sc, side, GoalReveal.TOTAL_MS - 1), rest);
            float tileL = side == 1 ? e[0] : e[2], tileR = tileL + u;
            // (the last millisecond of the tile's pulse may still touch its own edge, nothing else)
            assertTrue("side " + side + " gone: " + gone[0] + ".." + gone[1], gone[0] < 0 || gone[0] >= tileL - 0.1f * u && gone[1] <= tileR + 0.1f * u);
            // the scoring tile gives a small pulse as the strip goes in: bigger (8 % at most), only round that tile
            int[] pulse = span(frame(sc, side, GoalReveal.TOTAL_MS - GoalReveal.PULSE_MS / 2), rest);
            assertTrue("side " + side + " pulse drawn", pulse[0] >= 0);
            assertTrue("side " + side + " pulse only at its tile " + pulse[0] + ".." + pulse[1], pulse[0] >= tileL - 0.1f * u && pulse[1] <= tileR + 0.1f * u);
        }
    }

    @Test
    public void onOtherBoardsItComesOutOfTheScorersEndAndGoesBackIntoItBothWays() {
        for (int side = 1; side <= 2; side++) {
            TilesAlertPreviewTest.Scene sc = scene(OverlayBug.Style.CLASSIC, side);
            frame(sc, side, -1);
            Bitmap rest = frame(sc, side, -1);
            int w = rest.getWidth();
            for (long t : new long[]{93, GoalReveal.EXIT_FROM + 103}) {
                int[] sp = span(frame(sc, side, t), rest);
                String name = "side " + side + " t=" + t + " span " + sp[0] + ".." + sp[1] + " of " + w;
                assertTrue(name + ": drawn", sp[0] >= 0);
                // out of the scoring side only: a home goal's strip at the left half's side, an away goal's at the right
                if (side == 1) assertTrue(name, sp[1] < w * 0.85f && sp[0] < w * 0.5f);
                else assertTrue(name, sp[0] > w * 0.15f && sp[1] > w * 0.5f);
            }
            assertEquals("side " + side + " gone", -1, span(frame(sc, side, GoalReveal.TOTAL_MS - 1), rest)[0]);
        }
    }
}
