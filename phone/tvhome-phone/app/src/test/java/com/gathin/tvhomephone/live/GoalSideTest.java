package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
 * The new goal animation grows out of the scoring team's edge of the board (a home goal's from the left, an away goal's from the
 * right) until it covers the whole board, the scoring tile included, then shrinks back to that edge until it is gone; it is
 * clipped to the board's outline and the board never moves.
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

    private static TilesAlertPreviewTest.Scene scene(OverlayBug.Style style) {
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
        if (t >= 0 && t < GoalReveal.TOTAL_MS) sc.bug.goalNow(side, t, "0–0"); else sc.bug.goalNow(side, -1, null);
        Bitmap b = Bitmap.createBitmap(sc.bug.getWidth(), sc.bug.getHeight(), Bitmap.Config.ARGB_8888);
        sc.bug.draw(new Canvas(b));
        return b;
    }

    /** Whether two pixels differ by more than rounding (a channel by over 12). */
    private static boolean differ(int p, int q) {
        for (int sh = 0; sh <= 24; sh += 8) if (Math.abs(((p >> sh) & 0xFF) - ((q >> sh) & 0xFF)) > 12) return true;
        return false;
    }

    /** The {left, right} columns the two pictures differ in ({-1, -1}: none). */
    private static int[] span(Bitmap a, Bitmap b) {
        int lo = -1, hi = -1;
        for (int x = 0; x < a.getWidth(); x++) {
            for (int y = 0; y < a.getHeight(); y++) {
                if (differ(a.getPixel(x, y), b.getPixel(x, y))) {
                    if (lo < 0) lo = x;
                    hi = x;
                    break;
                }
            }
        }
        return new int[]{lo, hi};
    }

    /** Pixels drawn where the board at rest has none (outside its outline). */
    private static int outside(Bitmap rest, Bitmap b) {
        int n = 0;
        for (int x = 0; x < b.getWidth(); x++) {
            for (int y = 0; y < b.getHeight(); y++) if ((rest.getPixel(x, y) >>> 24) < 8 && (b.getPixel(x, y) >>> 24) > 40) n++;
        }
        return n;
    }

    @Test
    public void theStripGrowsOutOfTheScoringEdgeCoversTheWholeBoardAndShrinksBackBothWays() {
        for (OverlayBug.Style style : new OverlayBug.Style[]{OverlayBug.Style.TILES, OverlayBug.Style.CLASSIC}) {
            for (int side = 1; side <= 2; side++) {
                TilesAlertPreviewTest.Scene sc = scene(style);
                frame(sc, side, -1);
                Bitmap rest = frame(sc, side, -1);
                int w = rest.getWidth(), h = rest.getHeight();
                String who = style + " side " + side;
                // about half way out (the entrance eases out: half in a fifth of its time) and about half way back
                // (half way is a fifth of the way in time: the ease)
                for (long t : new long[]{Math.round(0.206 * GoalReveal.enterMs(false)), GoalReveal.EXIT_FROM + Math.round(0.206 * GoalReveal.exitMs(false))}) {
                    assertEquals(0.5f, GoalReveal.out(t, false), 0.06f);
                    Bitmap mid = frame(sc, side, t);
                    int[] sp = span(mid, rest);
                    String name = who + " t=" + t + " span " + sp[0] + ".." + sp[1] + " of " + w;
                    assertTrue(name + ": drawn", sp[0] >= 0);
                    // only the scoring side covered: from its edge towards the middle and a little past it
                    if (side == 1) assertTrue(name, sp[1] < w * 0.85f && sp[0] < w * 0.5f);
                    else assertTrue(name, sp[0] > w * 0.15f && sp[1] > w * 0.5f);
                    if (style == OverlayBug.Style.TILES) {
                        // from the very edge, over the scoring tile
                        if (side == 1) assertTrue(name, sp[0] <= w * 0.12f && sp[1] > w * 0.3f);
                        else assertTrue(name, sp[1] >= w * 0.88f && sp[0] < w * 0.7f);
                    }
                    // nothing outside the board's outline
                    assertEquals(name + ": outside", 0, outside(rest, mid));
                }
                if (style == OverlayBug.Style.TILES) {
                    // fully out: the whole board covered, the scoring tile's area too (its crest is not there)
                    Bitmap held = frame(sc, side, GoalReveal.BURST_FROM + 200);
                    int[] sp = span(held, rest);
                    assertTrue(who + " held span " + sp[0] + ".." + sp[1] + " of " + w, sp[0] <= w * 0.12f && sp[1] >= w * 0.88f);
                    float u = h / 1.4f;
                    int tileX = Math.round(side == 1 ? 0.06f * u + u / 2f : w - (0.06f * u + u / 2f)), tileY = Math.round(u / 2f);
                    assertTrue(who + ": the scoring tile is covered", differ(held.getPixel(tileX, tileY), rest.getPixel(tileX, tileY)));
                    assertEquals(who + ": outside", 0, outside(rest, held));
                }
                // gone at the end, the board as it was
                assertEquals(who + " gone", -1, span(frame(sc, side, GoalReveal.TOTAL_MS - 1), rest)[0]);
            }
        }
    }
}
