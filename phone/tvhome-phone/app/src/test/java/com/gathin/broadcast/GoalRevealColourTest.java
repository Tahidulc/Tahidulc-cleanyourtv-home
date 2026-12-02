package com.gathin.broadcast;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The new goal animations (GoalReveal) are one solid colour: the scoring club's main colour (its first, or the team's for the
 * generic) across the whole width at every stage (the sweep, the crest and name, the motif, GOAL!, its burst), with one
 * gloss of the same hue; the letters in the club's ink, at 4.5 to 1 or better on it, for light clubs and dark ones.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GoalRevealColourTest {
    private static final int W = 640, H = 96;
    /** One time in each stage after the first sweep has covered the board: the crest and name, the motif, GOAL!, its burst, the dimming. */
    private static final long[] STAGES = {250, 450, 700, 1300, 1700, 2100, 2800, 3100, 3350, 3600, 3800};

    private static Bitmap crest() {
        Bitmap b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFC8102E);
        c.drawCircle(60, 60, 54, p);
        return b;
    }

    private static int[] rgb(int c) {
        return new int[]{(c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF};
    }

    private static boolean near(int a, int b, int tol) {
        int[] x = rgb(a), y = rgb(b);
        return Math.abs(x[0] - y[0]) <= tol && Math.abs(x[1] - y[1]) <= tol && Math.abs(x[2] - y[2]) <= tol;
    }

    private static void check(String name, ClubGoals.Club club) {
        assertNotNull(name, club);
        GoalReveal g = new GoalReveal();
        g.prepare(club, "LIV", crest(), false, W, H, Typeface.DEFAULT_BOLD);
        int main = 0xFF000000 | club.sweep0;
        // the letters read on the one colour
        assertTrue(name + " ink on its main colour", BoardColours.contrast(club.ink, main) >= 4.5);
        for (long t : STAGES) {
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            g.draw(new Canvas(b), 0, 0, t);
            // rows near the top and the foot, where no letters or crest stand: one colour from end to end (but for the moving
            // edge's light, and what the sweep has yet to cover)
            float from = GoalReveal.bandFrom(t), to = GoalReveal.bandTo(t), edge = (from > 0.001f ? from : to) * W, gw = H * 1.2f;
            boolean moving = from > 0.001f || to < 0.999f;
            int covered = to < 0.999f ? Math.round(to * W - gw) : W - 4;
            for (int y : new int[]{3, H - 4}) {
                int first = b.getPixel(4, y);
                if (moving && Math.abs(4 - edge) < gw) first = b.getPixel(Math.min(W - 5, Math.round(edge + gw + 2)), y);
                assertTrue(name + " t=" + t + " drawn", (first >>> 24) >= 250);
                // the gloss is the club's own hue: a little lighter above, a little deeper below
                assertTrue(name + " t=" + t + " is its colour: " + Integer.toHexString(first) + " vs " + Integer.toHexString(main), near(first, main, t >= GoalReveal.BURST_FROM && t < GoalReveal.BURST_FROM + GoalReveal.BURST_MS ? 110 : 60));
                // while GOAL!'s burst rays are out they cross these rows near the word: only the strip's near end then
                int xMax = t >= GoalReveal.BURST_FROM && t < GoalReveal.BURST_FROM + GoalReveal.BURST_MS ? W / 4 : W - 4;
                xMax = Math.min(xMax, covered);
                for (int x = 5; x < xMax; x += 3) {
                    if (moving && Math.abs(x - edge) < gw) continue;
                    assertTrue(name + " t=" + t + " y=" + y + " x=" + x + ": " + Integer.toHexString(b.getPixel(x, y)) + " vs " + Integer.toHexString(first),
                            near(b.getPixel(x, y), first, 3));
                }
            }
        }
        // GOAL! drawn in the club's ink
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        g.draw(new Canvas(b), 0, 0, 3800);
        int ink = 0, other = 0;
        for (int y = 0; y < H; y++) {
            for (int x = W / 2; x < W; x++) {
                int p = b.getPixel(x, y);
                if (near(p, 0xFF000000 | club.ink, 6)) ink++;
            }
        }
        assertTrue(name + " GOAL! in its ink: " + ink, ink > 200);
    }

    @Test
    public void everyStageIsOneSolidColourAndItsLettersReadOnIt() {
        // light clubs, dark ones, and the mid-tones
        for (String n : new String[]{"Liverpool", "Juventus", "Inter", "Borussia Dortmund", "Chelsea", "Manchester City", "Leeds United",
                "Newcastle United", "Real Madrid", "Barcelona", "Bayern Munich", "Paris Saint-Germain", "Hull City", "Coventry City"}) {
            ClubGoals.Club c = ClubGoals.find(null, n);
            if (c == null) continue;
            check(n, c);
        }
        for (int colour : new int[]{0xFF1B458F, 0xFFFDE100, 0xFF222222, 0xFFFFFFFF, 0xFFE8A33D, 0xFF2E8B57, 0xFF7A3E8E}) {
            check("generic " + Integer.toHexString(colour), ClubGoals.generic(colour));
        }
        // and the five the family looks at are all in the table
        for (String n : new String[]{"Liverpool", "Juventus", "Inter", "Borussia Dortmund", "Chelsea"}) assertNotNull(n, ClubGoals.find(null, n));
    }
}
