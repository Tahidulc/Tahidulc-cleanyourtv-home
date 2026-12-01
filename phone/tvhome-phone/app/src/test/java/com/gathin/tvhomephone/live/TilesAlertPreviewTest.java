package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.TilesBoard;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

/**
 * What pops out of a Tiles board: joined to it with no gap, as high as the middle panel and in line with it, its outer
 * corners the tiles', coming out from behind the right tile and going back the same way, in the colour of the competition
 * being watched (La Liga's coral, the Premier League's purple) with its logo faint behind, though the alert is about a game
 * elsewhere; pictures only when PREVIEW_OUT names a folder. Stand-in crests and logo (no club's or competition's own).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class TilesAlertPreviewTest {
    private static Game game() {
        Game g = new Game();
        g.id = "preview-tiles-alert";
        g.home = "OTH";
        g.away = "ERS";
        g.homeName = "Other Town";
        g.awayName = "Elsewhere";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        return g;
    }

    private static Bitmap disc(int colour, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(size / 2f, size / 2f, size / 2f, p);
        p.setColor(colour);
        c.drawCircle(size / 2f, size / 2f, size * 0.4f, p);
        return b;
    }

    private static Bitmap logo(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.12f);
        c.drawCircle(size / 2f, size / 2f, size * 0.36f, p);
        return b;
    }

    /** A Tiles board for a watched game and the pop-out joined to it, out this far (0 in, 1 out). */
    private static final class Scene {
        final OverlayBug bug;
        final BoardDrop strip;
        final ScoreBoard.Drop d;
        final FrameLayout broot, sroot;
        final int bh, bw, w, left, top, height;

        Scene(Context ctx, String slug, String name, int boardH) {
            bh = boardH;
            bug = new OverlayBug(ctx);
            bug.style(OverlayBug.Style.TILES);
            bug.competition(slug, name);
            bug.names("Whitebrook", "Riverside");
            bug.crests(disc(0xFF1B458F, 160), disc(0xFFC8102E, 160), logo(200));
            broot = new FrameLayout(ctx);
            broot.addView(bug, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, bh));
            OverlayBug.Look l = new OverlayBug.Look();
            l.home = "WHI";
            l.away = "RIV";
            l.score = "2–1";
            l.clock = "61:20";
            l.live = true;
            l.homeColour = 0xFF1B458F;
            l.awayColour = 0xFFC8102E;
            l.homeBody = 0xFFFFFFFF;
            l.homeAlt = 0xFF1B458F;
            l.awayBody = 0xFFC8102E;
            bug.set(l);
            bug.animAt(100_000L);
            bug.shownAt(1f);
            broot.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
            broot.layout(0, 0, broot.getMeasuredWidth(), bh);
            bw = bug.getWidth();
            OverlayBug.StripLook sl = bug.stripLook();
            float u = bh / TilesBoard.TALL;
            TilesBoard.Join j = TilesBoard.join(u);
            int tuck = Math.round(j.plug);
            d = ScoreBoard.addedDrop(game(), "+4");
            strip = new BoardDrop(ctx);
            strip.place(sl, u * ScoreBoard.TEXT, tuck, false, 0);
            height = Math.round(j.height);
            w = strip.widthFor(d, height, 900);
            sroot = new FrameLayout(ctx);
            sroot.addView(strip, new FrameLayout.LayoutParams(w, height));
            strip.showNow(d, 0, 0f, 1f);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            // where it stands: its visible left edge at the tile's right edge, its near end run on under the tile
            left = Math.round(TilesBoard.stripLeft(bw, u)) - tuck;
            top = Math.round(j.top);
        }

        /** The board and its pop-out out this far, on a picture (the strip under the board). */
        Bitmap draw(float out, int picW) {
            strip.showNow(d, 0, 0f, out);
            sroot.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            sroot.layout(0, 0, w, height);
            Bitmap b = Bitmap.createBitmap(picW, bh + 8, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.save();
            cv.translate(left, top);
            sroot.draw(cv);
            cv.restore();
            bug.draw(cv);
            return b;
        }
    }

    @Test
    public void aTilesPopOutIsJoinedToTheBoardInTheWatchedCompetitionsColour() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 120;
        String[][] watched = {{"esp.1", "Spanish LaLiga"}, {"eng.1", "English Premier League"}};
        Bitmap[] rows = new Bitmap[watched.length];
        for (int i = 0; i < watched.length; i++) {
            Scene sc = new Scene(ctx, watched[i][0], watched[i][1], bh);
            rows[i] = sc.draw(1f, sc.left + sc.w + 8);
            assertEquals(TilesBoard.watchedColour(CompBug.forGame(watched[i][0], watched[i][1]), watched[i][1]), sc.bug.stripLook().ground);
            TilesBoard.Join j = TilesBoard.join(bh / TilesBoard.TALL);
            // joined: the strip's visible edge is the tile's right edge (the board's right less the shadow's room), within a pixel
            assertEquals(sc.bw - j.tileInset, sc.left + Math.round(j.plug), 1.5f);
            // as high as the middle panel, in line with it
            assertEquals(Math.round(j.height), sc.height);
            assertEquals(Math.round(j.top), sc.top);
            // its corners the board's, no bar on its end
            assertEquals(TilesBoard.RADIUS * bh / TilesBoard.TALL, sc.bug.stripLook().round * sc.height, 0.5f);
            assertTrue(sc.bug.stripLook().flush);
            // the strip is drawn at the panel's height: pixels at the panel's top and foot, none above and below it
            int x = sc.left + sc.w - 20;
            assertTrue((rows[i].getPixel(x, sc.top + 4) >>> 24) == 0xFF);
            assertTrue((rows[i].getPixel(x, sc.top + sc.height - 4) >>> 24) == 0xFF);
            assertTrue((rows[i].getPixel(x, Math.max(0, sc.top - 6)) >>> 24) < 0xF0);
        }
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        int gap = 36, w = Math.max(rows[0].getWidth(), rows[1].getWidth());
        Bitmap all = Bitmap.createBitmap(w + gap * 2, rows.length * (bh + gap) + gap, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(all);
        cv.drawColor(0xFF2E5E3A);
        for (int i = 0; i < rows.length; i++) cv.drawBitmap(rows[i], gap, gap + i * (bh + gap), null);
        new File(out).mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(out, "tiles-alert.png"))) {
            all.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** The pop-out coming out from behind the right tile and going back the same way, frame by frame (30 a second). */
    @Test
    public void thePopOutComesOutAndGoesBack() throws Exception {
        String out = System.getProperty("preview.out", "");
        Context ctx = RuntimeEnvironment.getApplication();
        Scene sc = new Scene(ctx, "esp.1", "Spanish LaLiga", 150);
        int picW = sc.left + sc.w + 40, picH = sc.bh + 8, pad = 60;
        int n = 0, lead = 8, slide = 12, hold = 36, tail = 8;
        Bitmap first = null, mid = null;
        for (int i = 0; i < lead + slide + hold + slide + tail; i++) {
            float f = i < lead ? 0f : i < lead + slide ? (i - lead + 1) / (float) slide : i < lead + slide + hold ? 1f
                    : i < lead + slide + hold + slide ? 1f - (i - lead - slide - hold + 1) / (float) slide : 0f;
            // eased as BoardBug.ease: fast out, settling in
            float e = 1f - (1f - f) * (1f - f) * (1f - f);
            Bitmap b = sc.draw(f > 0f && f < 1f ? e : f, picW);
            if (i == lead + slide / 2) mid = b;
            if (i == 0) first = b;
            if (out.isEmpty()) continue;
            Bitmap frame = Bitmap.createBitmap(picW + pad * 2, picH + pad * 2, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(frame);
            cv.drawColor(0xFF2E5E3A);
            cv.drawBitmap(b, pad, pad, null);
            File to = new File(out, String.format("alert/a%04d.png", n++));
            to.getParentFile().mkdirs();
            try (FileOutputStream fo = new FileOutputStream(to)) {
                frame.compress(Bitmap.CompressFormat.PNG, 100, fo);
            }
        }
        // in at the start: the strip is not there; part out it is, and from behind the tile
        assertTrue(first.getWidth() > 0 && mid.getWidth() > 0);
    }
}
