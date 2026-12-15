package com.gathin.broadcast;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Previews (with -Dpreview.out, PREVIEW_OUT): the line-ups' cover and a line-ups page where they go before a game, on a
 * 1920 x 1080 picture, with the board (a plain box its size) at the top right and at the bottom left. Off otherwise.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupsCornerPreviewTest {
    private static final int SW = 1920, SH = 1080, BW = 420, BH = 96;

    @Test public void previews() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        File dir = new File(out);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        int mx = Math.round(SW * PopUps.SAFE), my = Math.round(SH * PopUps.SAFE);
        int[][] boards = {{SW - mx - BW, my}, {mx, SH - my - BH}};
        String[] names = {"board-top-right", "board-bottom-left"};
        Context c = RuntimeEnvironment.getApplication();
        LineupsBar.Data d = LineupsBarTest.data();
        long now = System.currentTimeMillis();
        for (int i = 0; i < boards.length; i++) {
            int bl = boards[i][0], bt = boards[i][1];
            // the cover
            Bitmap shot = picture(bl, bt);
            int[] at = LineupsIntro.place(SW, SH, bl, bt, BW, BH, LineupsIntro.scaleFor(SW));
            LineupsIntro intro = new LineupsIntro(c, LineupsIntro.from(d, now + 12 * 60_000L + 34_000L), null, () -> now);
            draw(intro, shot, at[0], at[1], at[2], at[3]);
            save(shot, new File(dir, "lineups-cover-" + names[i] + ".png"));
            // a line-ups page after it (the first player page; the fixture page is left out after the cover)
            LineupsCard.Data cd = LineupsCard.from(d, "Riverside Park", now + 12 * 60_000L);
            cd.afterCover = true;
            float k = LineupsCard.fit(LineupsCard.scaleFor(SW), SW, SH);
            int[] size = LineupsCard.size(k);
            int[] cat = LineupsCard.corner(SW, SH, bl, bt, BW, BH, k);
            for (int page : new int[]{0, 1}) {
                LineupsCard card = new LineupsCard(c, cd, null, null, k);
                if (page >= card.pageCount()) continue;
                card.pageStill(page);
                Bitmap s2 = picture(bl, bt);
                draw(card, s2, cat[0], cat[1], size[0], size[1]);
                card.stop();
                save(s2, new File(dir, "lineups-page" + (page + 1) + "-" + names[i] + ".png"));
            }
        }
    }

    /** A made-up picture (a pitch's green fading down) with the board as a plain dark box its size, outlined. */
    private static Bitmap picture(int bl, int bt) {
        Bitmap b = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, SH, 0xFF2E6B3A, 0xFF183D22, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, SW, SH, p);
        p.setShader(null);
        p.setColor(0x33FFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        cv.drawRect(Math.round(SW * PopUps.SAFE), Math.round(SH * PopUps.SAFE), SW - Math.round(SW * PopUps.SAFE),
                SH - Math.round(SH * PopUps.SAFE), p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF0101830);
        cv.drawRoundRect(bl, bt, bl + BW, bt + BH, 10, 10, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(40);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText("WHI  1 - 0  RIV   12'", bl + BW / 2f, bt + BH / 2f + 14, p);
        return b;
    }

    private static void draw(View v, Bitmap onto, int x, int y, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Canvas cv = new Canvas(onto);
        cv.save();
        cv.translate(x, y);
        v.draw(cv);
        cv.restore();
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
