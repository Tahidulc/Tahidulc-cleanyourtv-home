package com.gathin.homefieldtv;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.TilesBoard;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Locale;

/**
 * What a board in each competition's look (CompBug, shared with the launcher) costs the main thread each time it is drawn
 * again, as it is each second for its clock: the streamer's memory log had live TV's frames at 100 ms with the board up
 * while the graphics chip took 7. Its words in Outfit were set to their weight on the paint each time
 * (Paint.setFontVariationSettings, and back after), which made two new typefaces (native ones, let go only when the Java
 * heap is next collected) for every word drawn and measured, and the names' patterns were compiled again each time: the
 * Lab's looks drew in 7 to 9 ms here and Tiles in 6 ms, 16 to 29 KB a draw. Each weight is made once now (Outfit.varied),
 * the patterns and the looks' gradients kept: every look within a few KB a draw.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class BoardLooksDrawCostTest {
    /** FRAMES_REPORT set: every number printed, nothing asserted. */
    private static final boolean REPORT = System.getenv("FRAMES_REPORT") != null;
    /** The most a look may make on the heap each time it is drawn (bytes), after its first draw. */
    static final long DRAW_BYTES = 8 * 1024;

    static CompBug.Data game() {
        CompBug.Data d = new CompBug.Data();
        d.home = "NOR";
        d.away = "RIV";
        d.homeName = "Northfield";
        d.awayName = "Riverside";
        d.score = "1–0";
        d.clock = "67:12";
        d.comp = "Northern Shield";
        d.homeColour = 0xFF0F8B8D;
        d.awayColour = 0xFF7A1F3D;
        d.homeKit = new TilesBoard.Kit("home", 0xFF0F8B8D, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        d.awayKit = new TilesBoard.Kit("away", 0xFF7A1F3D, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        return d;
    }

    @Test public void everyCompetitionsLookDrawsWithLittleMadeEachTime() {
        Context c = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(c);
        CompBug.Data d = game();
        int h = 60;
        Bitmap b = Bitmap.createBitmap(900, h * 4, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        StringBuilder worst = new StringBuilder();
        for (CompBug.Kind k : CompBug.Kind.values()) {
            float kh = h * CompBug.tall(k);
            // its first draw makes what it keeps (its shades, its fonts' weights); then as each second's clock draws it
            for (int i = 0; i < 3; i++) bug.draw(cv, k, d, 600, kh);
            int n = 40;
            long a0 = FrameMeter.allocated(), t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                d.clock = String.format(Locale.ROOT, "67:%02d", i % 60);
                bug.draw(cv, k, d, 600, kh);
            }
            long bytes = (FrameMeter.allocated() - a0) / n, us = (System.nanoTime() - t0) / 1000 / n;
            System.out.printf(Locale.ROOT, "DRAW %-12s %6d B %6d us a draw%n", k, bytes, us);
            if (bytes > DRAW_BYTES) worst.append(k).append(' ').append(bytes).append(" B; ");
        }
        b.recycle();
        if (!REPORT) assertTrue("looks that made too much a draw: " + worst, worst.length() == 0);
    }
}
