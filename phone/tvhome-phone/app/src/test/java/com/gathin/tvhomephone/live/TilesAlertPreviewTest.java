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
 * What pops out of a Tiles board, in the colour of the competition being watched (La Liga's coral, the Premier League's
 * purple) with its logo faint behind, though the alert is about a game elsewhere; the picture only when PREVIEW_OUT names a
 * folder. Stand-in crests and logo (no club's or competition's own).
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

    /** The Tiles board for a watched game with an alert about another game coming out beside it. */
    private static Bitmap row(Context ctx, String slug, String name, int bh) {
        OverlayBug b = new OverlayBug(ctx);
        b.style(OverlayBug.Style.TILES);
        b.competition(slug, name);
        b.names("Whitebrook", "Riverside");
        b.crests(disc(0xFF1B458F, 160), disc(0xFFC8102E, 160), logo(200));
        FrameLayout root = new FrameLayout(ctx);
        root.addView(b, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, bh));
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
        b.set(l);
        b.animAt(100_000L);
        b.shownAt(1f);
        root.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), bh);
        int bw = b.getWidth();
        OverlayBug.StripLook sl = b.stripLook();
        int tuck = Math.round(bh * 0.12f);
        ScoreBoard.Drop d = ScoreBoard.addedDrop(game(), "+4");
        BoardDrop strip = new BoardDrop(ctx);
        strip.place(sl, bh * ScoreBoard.TEXT, tuck, false, 0);
        int w = strip.widthFor(d, bh, 900);
        FrameLayout sroot = new FrameLayout(ctx);
        sroot.addView(strip, new FrameLayout.LayoutParams(w, bh));
        strip.showNow(d, 0, 0f, 1f);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        sroot.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
        sroot.layout(0, 0, w, bh);
        int left = bw - tuck;
        Bitmap out = Bitmap.createBitmap(left + w + 4, bh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.save();
        cv.translate(left, 0);
        sroot.draw(cv);
        cv.restore();
        b.draw(cv);
        return out;
    }

    @Test
    public void aTilesPopOutTakesTheWatchedCompetitionsColour() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 120;
        String[][] watched = {{"esp.1", "Spanish LaLiga"}, {"eng.1", "English Premier League"}};
        Bitmap[] rows = new Bitmap[watched.length];
        for (int i = 0; i < watched.length; i++) {
            rows[i] = row(ctx, watched[i][0], watched[i][1], bh);
            OverlayBug b = new OverlayBug(ctx);
            b.style(OverlayBug.Style.TILES);
            b.competition(watched[i][0], watched[i][1]);
            assertEquals(TilesBoard.watchedColour(CompBug.forGame(watched[i][0], watched[i][1]), watched[i][1]), b.stripLook().ground);
            // the pixel well inside the pop-out, past the board's tucked end, is its ground
            int px = rows[i].getPixel(rows[i].getWidth() - 6, bh / 2);
            assertTrue(Integer.toHexString(px), (px >>> 24) == 0xFF);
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
}
