package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.StatArt;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;
import java.util.List;

/**
 * The stats beside the scoreboard each in a box of its own size, as Homefield TV's: a short stat's box narrower than a
 * long one's, none narrower than StatArt.LEAST board heights, a long line in two within StatArt.most, the ground drawn as
 * wide as the page out now. Made-up clubs (Harbourside v Northgate).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1200dp-h600dp-land-mdpi")
public class StatsBoxTest {
    private static final String LONG = "Harbourside's xG 2.8 · 0 goals from 31 shots and 9 big chances — wasteful in front of goal",
            ON_TOP = "Harbourside on top for the last 10 minutes and Northgate pinned back";

    private static BoardStats placed(float unit, int w, int h, List<String[]> list) {
        Context ctx = RuntimeEnvironment.getApplication();
        BoardStats v = new BoardStats(ctx);
        v.place(new OverlayBug.StripLook(), unit, 6, false, 0);
        FrameLayout root = new FrameLayout(ctx);
        root.addView(v, new FrameLayout.LayoutParams(w, h));
        // out first (it is gone, with no size, until it is)
        v.showNow(list, 0, 1f);
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        return v;
    }

    @Test public void aShortStatsBoxIsNarrowerThanALongOnesAndTheGroundHugsIt() {
        for (int h : new int[]{36, 64}) {
            float unit = 36 * ScoreBoard.TEXT;
            List<String[]> list = Arrays.asList(
                    new String[]{"Possession", "61%", "39%", "bar"},
                    new String[]{"Top rated", "Bennett", "8.3", "player", "1", "Ayo Bennett"},
                    new String[]{"League table", "3rd · 41 pts", "11th · 30 pts", "text"});
            int w = placed(unit, 900, h, list).widthFor(list, h, 900);
            BoardStats v = placed(unit, w, h, list);
            float[] each = v.pageWidths();
            assertTrue("h " + h + ": " + Arrays.toString(each), each[0] < each[2] && each[1] < each[2]);
            assertEquals("h " + h + ": the view as wide as its widest page", w, each[2], 1f);
            for (float e : each) assertTrue("h " + h + ": at least LEAST " + e, e >= StatArt.LEAST * unit - 0.5f);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            int right = 0;
            for (int x = w - 1; x >= 0 && right == 0; x--) if ((b.getPixel(x, h / 2) >>> 24) > 0) right = x + 1;
            assertEquals("h " + h + ": possession's ground", each[0], right, 2f);
            b.recycle();
        }
    }

    @Test public void aTinyStatKeepsTheLeastAndALongLineGoesInTwoWithinTheMost() {
        for (int h : new int[]{36, 64}) {
            float unit = 36 * ScoreBoard.TEXT;
            List<String[]> list = Arrays.asList(
                    new String[]{"VAR", "Goal", "", "one"},
                    new String[]{"xG story", LONG, "", "one"},
                    new String[]{"Momentum", "20:35,21:12,22:-40,23:-8,24:55", ON_TOP, "wave"});
            int w = placed(unit, 2000, h, list).widthFor(list, h, 2000);
            float most = StatArt.most(2000, RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().widthPixels, unit);
            assertTrue("h " + h + ": " + w + " within the most " + most, w <= most + 0.5f);
            BoardStats v = placed(unit, w, h, list);
            assertEquals("h " + h + ": the least", StatArt.LEAST * unit, v.pageWidths()[0], 1f);
            for (int i = 1; i < 3; i++) {
                BoardStats.Parts p = v.parts(list.get(i), h, w - v.around(h), false);
                String words = i == 1 ? LONG : ON_TOP;
                assertTrue(list.get(i)[0] + ": in two lines, need " + p.need + " in " + (w - v.around(h)), p.lines != null);
                assertEquals(words, p.lines[0] + " " + p.lines[1]);
                assertEquals(list.get(i)[0] + ": drawn at its size, need " + p.need + " in " + p.inner, 1f, p.k, 0f);
                for (int a = 0; a < p.boxes.size(); a++) {
                    float[] x = p.boxes.get(a);
                    assertTrue(list.get(i)[0] + ": in the strip", x[1] >= -0.5f && x[3] <= h + 0.5f && x[2] <= p.inner + 0.5f);
                    for (int c = a + 1; c < p.boxes.size(); c++) {
                        float[] y = p.boxes.get(c);
                        assertFalse(list.get(i)[0] + ": " + a + " over " + c, x[0] < y[2] && y[0] < x[2] && x[1] < y[3] && y[1] < x[3]);
                    }
                }
            }
        }
    }
}
