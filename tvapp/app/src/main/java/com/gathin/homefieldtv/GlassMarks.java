package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;

import com.gathin.homefieldtv.prefs.Enhance;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

/**
 * The Glass film player's two picture buttons (VodOverlay's round buttons, VodMenu), for films and TV shows only (never
 * live TV, the family's): IMAX's drawn wordmark (res/drawable/mark_imax) and Enhance's four-pointed sparkle with "AI",
 * and what pressing them does, the same everywhere:
 *
 * <pre>
 *   IMAX       OK: Normal and IMAX in turn (Normal: the shape every picture starts with, else Fit); IMAX Full from its
 *              menu; the choice kept for the film or series
 *   Enhance    OK: Off, Auto, Strong in turn (its menu has them too); over HDR it says why it can't be on
 * </pre>
 *
 * A host is what the menu (VodMenu) and the buttons ask: the shape in use, and the choices made. Nothing is made while
 * drawing: the marks' paints and path kept, IMAX's mark tinted once a colour.
 */
final class GlassMarks {
    private GlassMarks() {}

    /** What IMAX's and Enhance's buttons and menus work on: the film or episode playing. */
    interface Picture {
        /** The shape in use (PlayerPrefs' Display mode) for what plays. */
        int aspectNow();

        /** A shape chosen from IMAX's button or menu. */
        void chooseImax(int mode);

        /** An Enhance mode chosen from its button or menu. */
        void chooseEnhance(int mode);

        /** The Display mode a picture starts with (Normal for IMAX's toggle). */
        int aspectDefault();

        /** Enhance's mode now (Settings keeps one for every channel and film). */
        int enhanceNow();
    }

    /** Pure: OK on IMAX: the shape it goes to from now (IMAX back to normal; anything else to IMAX). */
    static int imaxToggled(int now, int normal) {
        if (PlayerPrefs.isImax(now)) return PlayerPrefs.isImax(normal) ? PlayerPrefs.FIT : normal;
        return PlayerPrefs.IMAX;
    }

    /** OK on IMAX for a host. */
    static void toggleImax(Picture p) {
        p.chooseImax(imaxToggled(p.aspectNow(), p.aspectDefault()));
    }

    /** Pure: OK on Enhance: Off, Auto, Strong in turn. */
    static int enhanceNext(int mode) {
        return (mode + 1) % (Enhance.STRONG + 1);
    }

    /** Pure: IMAX's word at the top as a shape is chosen. */
    static String imaxWords(int mode) {
        return mode == PlayerPrefs.IMAX_FULL ? "IMAX Full on" : PlayerPrefs.isImax(mode) ? "IMAX on" : "IMAX off";
    }

    /** Pure: Enhance's word: "Enhance: Auto", or why it can't be on for this picture ("Enhance not available for HDR"). */
    static String enhanceWords(int mode, String why) {
        if (mode <= Enhance.OFF) return "Enhance: Off";
        return why == null || why.isEmpty() ? "Enhance: " + Enhance.NAMES[mode] : why;
    }

    /** Pure: why Enhance can't be on for a picture known only by whether it is HDR (no player: previews, the tests). */
    static String whyFor(int mode, boolean hdr) {
        return Enhance.decide(mode, 1280, 720, 1920, 1080, hdr, false, false, false).why;
    }

    /** IMAX's menu's value words for a shape: "Off", "IMAX", "IMAX Full". */
    static String imaxValue(int mode) {
        return mode == PlayerPrefs.IMAX_FULL ? "IMAX Full" : PlayerPrefs.isImax(mode) ? "IMAX" : "Off";
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path SPARK = new Path();
    private static TextPaint aiP;
    private static float aiSize;
    private static Drawable imax;
    private static int imaxFor;

    /** IMAX's wordmark, w wide (screen px; a quarter as high), centred on cx, cy, in colour. */
    static void imax(Canvas c, Context ctx, float cx, float cy, float w, int colour) {
        if (imax == null) {
            Drawable d = ctx.getDrawable(R.drawable.mark_imax);
            if (d == null) return;
            imax = d.mutate();
            imaxFor = 0;
        }
        if (imaxFor != colour) {
            imax.setTint(colour);
            imaxFor = colour;
        }
        float h = w / 4f;
        imax.setBounds(Math.round(cx - w / 2f), Math.round(cy - h / 2f), Math.round(cx + w / 2f), Math.round(cy + h / 2f));
        imax.draw(c);
    }

    /** Enhance's mark: a four-pointed sparkle and "AI", centred on cx, cy, in ink; scale 1 is the film player's size. */
    static void enhance(Canvas c, float cx, float cy, int ink, float scale) {
        if (aiP == null) {
            aiP = Type.paint(17f, Type.EXTRABOLD, 0xFFFFFFFF);
            aiSize = aiP.getTextSize();
        }
        float s = Ui.f(11f) * scale, sx = cx - Ui.f(9f) * scale, sy = cy - Ui.f(1f) * scale;
        SPARK.reset();
        SPARK.moveTo(sx, sy - s);
        SPARK.quadTo(sx, sy, sx + s * 0.8f, sy);
        SPARK.quadTo(sx, sy, sx, sy + s);
        SPARK.quadTo(sx, sy, sx - s * 0.8f, sy);
        SPARK.quadTo(sx, sy, sx, sy - s);
        SPARK.close();
        FILL.setColor(ink);
        c.drawPath(SPARK, FILL);
        c.drawCircle(sx + s * 0.95f, sy - s * 0.85f, Ui.f(2.2f) * scale, FILL);
        aiP.setColor(ink);
        if (aiP.getTextSize() != aiSize * scale) aiP.setTextSize(aiSize * scale);
        OkKey.text(c, "AI", cx + Ui.f(1f) * scale, Type.centred(aiP, cy), aiP);
    }
}
