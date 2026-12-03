package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.Look;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The family: "the spacing isn't correct on the channel logo panel and the TV programme panel. Make sure it's correct
 * for every channel logo panel and programme panel." Down 200 channels, in both tile styles, at 1080p and at 4K: every
 * row's channel tile and its programmes' cells share one top and one foot (whole pixels, from one pitch and one
 * scroll), the rows one pitch apart, the gap from the tiles' column to the grid the same in every row, nothing of the
 * grid left of it (the remote's lifted cell grows right from the grid's edge) and the lifted tile never across it.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class GuideAlignmentTest {
    private Context app;

    @After public void after() {
        GuideGrid.probe = null;
        Look.channelTiles = Look.TILES_CLASSIC;
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        Exec.inline = false;
    }

    private static final class Row {
        final int index;
        final float tileTop, tileBottom, tileRight, liftedRight, top, bottom, left;

        Row(int index, RectF tile, float liftedRight, float top, float bottom, float left) {
            this.index = index;
            tileTop = tile.top;
            tileBottom = tile.bottom;
            tileRight = tile.right;
            this.liftedRight = liftedRight;
            this.top = top;
            this.bottom = bottom;
            this.left = left;
        }
    }

    private void load(int n) {
        app = RuntimeEnvironment.getApplication();
        Ui.init(app);
        Type.init(app);
        Exec.inline = true;
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half - 4 * half;
        List<Channel> chans = new ArrayList<>();
        Map<String, Guide.Schedule> guide = new HashMap<>();
        for (int i = 0; i < n; i++) {
            Channel ch = new Channel("a:" + (6000 + i), "Lantern " + (i + 1) + (i % 3 == 0 ? " HD" : ""), "Entertainment", "",
                    "http://provider.invalid/live/" + i + ".ts", "", null, null, 100 + i);
            chans.add(ch);
            long[] st = new long[16], en = new long[16];
            // Programmes of different lengths, one begun long before the window (its cell starts at the grid's edge).
            long t = from - 3 * half;
            for (int k = 0; k < 16; k++) {
                st[k] = t;
                t += (k == 0 ? 6 : 1 + (i + k) % 3) * half;
                en[k] = t;
            }
            guide.put(ch.key, MadeUpGuide.schedule(st, en));
        }
        Library.get(app).useForPreview(chans, guide);
        Exec.inline = false;
    }

    /** Down 200 rows (and 50 again), every frame's rows checked. */
    private void check(int style) {
        Look.channelTiles = style;
        load(200);
        Library lib = Library.get(app);
        GuideGrid grid = new GuideGrid(app, lib);
        grid.setChannels(lib.lineup(), null);
        grid.setActive(true);
        int w = Ui.px(1920f), h = Ui.px(1080f);
        grid.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, w, h);
        Canvas c = new Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888));
        List<Row> frame = new ArrayList<>();
        GuideGrid.probe = (index, tile, liftedRight, top, bottom, left) -> frame.add(new Row(index, tile, liftedRight, top, bottom, left));
        float pitch = Ui.f(GuideGrid.pitch()), gap = Ui.f(GuideGrid.COLUMN) - Ui.f(GuideGrid.CH_X + GuideGrid.CH_W);
        int rows = 0, frames = 0;
        for (int step = 0; step < 250; step++) {
            grid.key(step < 199 ? KeyEvent.KEYCODE_DPAD_DOWN : step < 249 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_RIGHT);
            for (int f = 0; f < 4; f++) {
                frame.clear();
                ShadowSystemClock.advanceBy(Duration.ofMillis(16));
                grid.onDraw(c);
                frames++;
                Row prev = null;
                frame.sort((x, y) -> Integer.compare(x.index, y.index));
                for (Row r : frame) {
                    rows++;
                    String at = "row " + r.index + " (step " + step + ")";
                    assertEquals(at + ": the tile's top is its cells'", r.top, r.tileTop, 0.5f);
                    assertEquals(at + ": the tile's foot is its cells'", r.bottom, r.tileBottom, 0.5f);
                    assertEquals(at + ": whole pixels", Math.round(r.top), r.top, 0.001f);
                    assertEquals(at + ": the cells' height", Ui.f(GuideGrid.cellH()), r.bottom - r.top, 1f);
                    assertEquals(at + ": the gap the same", gap, Ui.f(GuideGrid.COLUMN) - r.tileRight, 0.01f);
                    assertTrue(at + ": nothing of the grid left of the gap (" + r.left + ")",
                            r.left >= Ui.f(GuideGrid.COLUMN + GuideGrid.GAP / 2f) - 0.5f);
                    assertTrue(at + ": the lifted tile not across the gap (" + r.liftedRight + ")", r.liftedRight < Ui.f(GuideGrid.COLUMN));
                    if (prev != null && r.index == prev.index + 1) {
                        assertEquals(at + ": one pitch from the row above", pitch, r.top - prev.top, 1f);
                    }
                    prev = r;
                }
            }
        }
        assertTrue("rows seen: " + rows, rows > frames * 4);
        assertEquals("back up 50 rows", 149, lib.lineup().indexOf(grid.channel()));
    }

    @Test @Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi") public void classicAt1080p() {
        check(Look.TILES_CLASSIC);
    }

    @Test @Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi") public void tintedAt1080p() {
        check(Look.TILES_TINTED);
    }

    @Test @Config(sdk = 34, qualifiers = "w1280dp-h720dp-land-xxhdpi") public void classicAt4k() {
        check(Look.TILES_CLASSIC);
    }

    @Test @Config(sdk = 34, qualifiers = "w1280dp-h720dp-land-xxhdpi") public void tintedAt4k() {
        check(Look.TILES_TINTED);
    }
}
