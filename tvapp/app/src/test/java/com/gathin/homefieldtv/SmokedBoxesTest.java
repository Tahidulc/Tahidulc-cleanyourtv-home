package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;

/**
 * The quality boxes as smoked glass (the family, shown six looks for the row under the programme's name on the live
 * card and in the guide: "5 smoked glass"): each box a pane of dark glass with a bright rim, a small icon and its
 * word, the row's height as it was and each box only as wide as what it holds.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SmokedBoxesTest {
    private static final List<String> ROW = Arrays.asList("FHD", "50 FPS", "Dolby Digital+", "STEREO", "S");

    @Test public void theIconSaysWhatKindOfThingTheBoxHolds() {
        for (String w : new String[]{"UHD", "4K UHD", "FHD", "HD", "SD", "2160P", "1080i", "576p"}) {
            assertEquals(w, FormatMarks.ICON_SCREEN, FormatMarks.iconFor(w));
        }
        assertEquals(FormatMarks.ICON_FRAMES, FormatMarks.iconFor("50 FPS"));
        assertEquals(FormatMarks.ICON_FRAMES, FormatMarks.iconFor("25 fps"));
        for (String w : new String[]{"STEREO", "MONO", "5.1", "7.1"}) assertEquals(w, FormatMarks.ICON_RINGS, FormatMarks.iconFor(w));
        for (String w : new String[]{"HLG", "HDR10+", "DOLBY VISION"}) assertEquals(w, FormatMarks.ICON_LIGHT, FormatMarks.iconFor(w));
        for (String w : new String[]{"DD+", "DTS", "AD", "DOLBY", "DOLBY ATMOS", "AAC"}) {
            assertEquals(w, FormatMarks.ICON_SPEAKER, FormatMarks.iconFor(w));
        }
        // Subtitles carry the caption box and say CC; an arrow has no icon.
        FormatMarks.Piece subs = FormatMarks.pieces("S").get(0);
        assertEquals(FormatMarks.SUBS, subs.kind);
        assertEquals(FormatMarks.ICON_SUBS, subs.icon);
        assertEquals("CC", FormatMarks.smokedWords(subs));
        assertEquals("FHD", FormatMarks.smokedWords(FormatMarks.pieces("FHD").get(0)));
    }

    @Test public void eachBoxAsWideAsWhatItHoldsAndTheRowNoWiderThanBefore() {
        Context app = RuntimeEnvironment.getApplication();
        Ui.init(app);
        FormatMarks.Style smoked = FormatMarks.Style.smoked(InfoCard.BADGE_H, Look07.L1);
        FormatMarks.Style before = new FormatMarks.Style(InfoCard.BADGE_H, Look07.L1, InfoCard.BADGE_LINE);
        assertTrue(smoked.smoked);
        assertEquals("6 between the boxes (at 30 high)", 6f, smoked.gap, 0.01f);
        // Every box: its icon and its words with 10 kept each side, so a long word's box is wider than a short one's.
        for (String w : new String[]{"FHD", "50 FPS", "DTS", "STEREO", "5.1", "UHD", "AD"}) {
            FormatMarks.Piece p = FormatMarks.pieces(w).get(0);
            float want = Ui.f(30f * (FormatMarks.SMOKED_PAD * 2f + FormatMarks.SMOKED_ICON + FormatMarks.SMOKED_ICON_GAP))
                    + smoked.text.measureText(w);
            assertEquals(w, want, FormatMarks.width(app, p, smoked), 1.01f);
        }
        assertTrue(FormatMarks.width(app, FormatMarks.pieces("STEREO").get(0), smoked)
                > FormatMarks.width(app, FormatMarks.pieces("HD").get(0), smoked) + Ui.f(20f));
        // Dolby Digital+ is two boxes as before: Dolby's own mark in one (no icon of ours beside a logo), DD+ in the next.
        assertEquals("[logo:DOLBY, text:DD+]", FormatMarks.pieces("Dolby Digital+").toString());
        // A width is worked out once and kept.
        FormatMarks.Piece fhd = FormatMarks.pieces("FHD").get(0);
        assertEquals(FormatMarks.width(app, fhd, smoked), FormatMarks.width(app, fhd, smoked), 0f);
        assertTrue(smoked.widths.containsKey(fhd));
        // The usual row fits where the outlined boxes did (508 at 30 high), so nothing else on either panel moves.
        float now = FormatMarks.width(app, ROW, smoked) / Ui.s, was = FormatMarks.width(app, ROW, before) / Ui.s;
        assertTrue("the smoked row (" + now + ") no wider than the outlined one (" + was + ")", now <= was + 0.5f);
        // The outlined look, where it is still used (the film player's chips), is as it was: every box alike.
        assertEquals(FormatMarks.width(app, FormatMarks.pieces("STEREO").get(0), before),
                FormatMarks.width(app, FormatMarks.pieces("HD").get(0), before), 0f);
    }

    @Test public void drawnAsDarkPanesWithABrightRimAndWhiteWords() {
        Context app = RuntimeEnvironment.getApplication();
        Ui.init(app);
        FormatMarks.Style smoked = FormatMarks.Style.smoked(InfoCard.BADGE_H, Look07.L1);
        Bitmap b = Bitmap.createBitmap(Math.round(Ui.f(640f)), Math.round(Ui.f(90f)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF2A3550);
        float x = Ui.f(20f), cy = Ui.f(45f), h = Ui.f(30f);
        float w = FormatMarks.row(c, app, x, cy, b.getWidth(), ROW, smoked);
        assertTrue("all six boxes drawn", w > Ui.f(300f));
        // Inside the first pane, away from its icon and words: darker than the panel behind it.
        float first = FormatMarks.width(app, FormatMarks.pieces("FHD").get(0), smoked);
        int inside = b.getPixel(Math.round(x + Ui.f(4f)), Math.round(cy + h * 0.3f)), panel = b.getPixel(2, 2);
        assertTrue("the pane is darker than the panel", lum(inside) < lum(panel) - 12);
        // Its rim: brighter than the panel along the top edge.
        int rim = b.getPixel(Math.round(x + first / 2f), Math.round(cy - h / 2f));
        assertTrue("a bright rim at the top (" + lum(rim) + " over " + lum(panel) + ")", lum(rim) > lum(panel) + 25);
        // White words inside it.
        int brightest = 0;
        for (int px = Math.round(x + Ui.f(30f)); px < Math.round(x + first - Ui.f(6f)); px++) {
            for (int py = Math.round(cy - h * 0.3f); py < Math.round(cy + h * 0.3f); py++) brightest = Math.max(brightest, lum(b.getPixel(px, py)));
        }
        assertTrue("white words in the pane (" + brightest + ")", brightest > 200);
        // Between two boxes: the panel shows (the boxes are apart, not one strip).
        int between = b.getPixel(Math.round(x + first + Ui.f(3f)), Math.round(cy - h * 0.2f));
        assertEquals(lum(panel), lum(between), 6);
    }

    private static int lum(int c) {
        return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
    }

    /** The row on a panel like the live card's and the guide's, and twice the size, for the family to see. */
    @Test public void preview() throws Exception {
        String out = System.getProperty("preview.out");
        if (out == null || out.isEmpty()) return;
        Context app = RuntimeEnvironment.getApplication();
        Ui.init(app);
        new File(out).mkdirs();
        FormatMarks.Style smoked = FormatMarks.Style.smoked(InfoCard.BADGE_H, Look07.L1);
        FormatMarks.Style big = FormatMarks.Style.smoked(InfoCard.BADGE_H * 2f, Look07.L1);
        FormatMarks.Style before = new FormatMarks.Style(InfoCard.BADGE_H, Look07.L1, InfoCard.BADGE_LINE);
        List<String> film = Arrays.asList("UHD", "Dolby Vision", "50 FPS", "Dolby Atmos 7.1", "AD", "S");
        Bitmap b = Bitmap.createBitmap(1280, 560, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF0B1220);
        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.text.TextPaint title = Type.paint(22f, Type.MEDIUM, 0xFFE8ECF4), note = Type.paint(13f, Type.SEMIBOLD, 0xFF8FA0BD);
        note.setLetterSpacing(0.12f);
        float[] tops = {30f, 160f, 290f, 420f};
        String[] notes = {"SMOKED GLASS · A LIVE CHANNEL", "SMOKED GLASS · A 4K FILM CHANNEL", "TWICE THE SIZE", "THE BOXES BEFORE, FOR COMPARISON"};
        for (int i = 0; i < 4; i++) {
            RectF r = new RectF(30f, tops[i], 1250f, tops[i] + 110f);
            panel.setShader(new LinearGradient(0f, r.top, 0f, r.bottom, 0xFF24365C, 0xFF1A2236, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 18f, 18f, panel);
            c.drawText(notes[i], 900f, tops[i] + 30f, note);
            if (i == 2) {
                FormatMarks.row(c, app, 50f, tops[i] + 55f, 1240f, Arrays.asList("FHD", "50 FPS", "STEREO", "S"), big);
                continue;
            }
            c.drawText(i == 1 ? "Planet Earth III." : "Dundee Stars v Cardiff Devils.", 50f, tops[i] + 38f, title);
            FormatMarks.row(c, app, 50f, tops[i] + 75f, 1240f, i == 1 ? film : ROW, i == 3 ? before : smoked);
        }
        try (FileOutputStream f = new FileOutputStream(new File(out, "smoked-glass-boxes.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
