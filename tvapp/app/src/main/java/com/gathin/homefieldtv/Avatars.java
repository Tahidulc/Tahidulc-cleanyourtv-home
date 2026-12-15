package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;

import com.gathin.homefieldtv.prefs.Profiles;

/**
 * A profile's avatar (Who's watching?, the tab bar's chip, Kids Home): a round disc in the profile's colour, a gradient
 * from its top left to its foot, with its name's first letter in bold or one of the drawn icons (a kite, a star, a heart,
 * a rocket); a Kids profile's padlock badge at its foot on the right. Drawn, never a photo.
 */
final class Avatars {
    private Avatars() {}

    private static final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG), badge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path path = new Path();
    private static final RectF r = new RectF();
    private static final LinearGradient[] shaders = new LinearGradient[Profiles.COLOURS.length];
    private static final android.graphics.Matrix place = new android.graphics.Matrix();
    private static TextPaint letter;
    private static float letterFor = -1f;

    /** Pure: whether the letter on a colour is drawn dark (on the light amber) rather than white. */
    static boolean darkInk(int colour) {
        return colour == 0;
    }

    /** The avatar centred at (cx, cy), radius rad (screen px); alpha 0-255. */
    static void draw(Canvas c, Profiles.Profile p, float cx, float cy, float rad, int alpha) {
        // Each colour's gradient made once, across a unit square, and moved onto the avatar (nothing made a frame).
        LinearGradient g = shaders[p.colour];
        if (g == null) {
            int[] cs = Profiles.COLOURS[p.colour];
            g = shaders[p.colour] = new LinearGradient(0, 0, 1, 1, cs[0], cs[1], Shader.TileMode.CLAMP);
        }
        place.setScale(rad * 2f, rad * 2f);
        place.postTranslate(cx - rad, cy - rad);
        g.setLocalMatrix(place);
        disc.setShader(g);
        disc.setAlpha(alpha);
        c.drawCircle(cx, cy, rad, disc);
        disc.setShader(null);
        int fg = darkInk(p.colour) ? 0xFF2A1A08 : 0xFFF2F2F7;
        if (Profiles.LETTER.equals(p.icon) || p.icon.isEmpty()) {
            float size = rad * 0.95f;
            if (letter == null) letter = Type.paint(size / Ui.s, Type.EXTRABOLD, fg);
            if (letterFor != size) {
                letter.setTextSize(size);
                letterFor = size;
            }
            letter.setColor(fg);
            letter.setAlpha(alpha);
            String s = p.letter();
            OkKey.text(c, s, cx - letter.measureText(s) / 2f, Type.centred(letter, cy), letter);
        } else {
            icon(c, p.icon, cx, cy, rad * 0.62f, p.kids ? 0xFFF4F6FF : fg, alpha);
        }
        if (p.kids) lockBadge(c, cx + rad * 0.68f, cy + rad * 0.68f, rad * 0.30f, alpha);
    }

    /** The Kids profile's badge: a dark disc with a thin ring and an amber padlock. */
    static void lockBadge(Canvas c, float cx, float cy, float rad, int alpha) {
        badge.setStyle(Paint.Style.FILL);
        badge.setColor(0xFF1A1A20);
        badge.setAlpha(alpha);
        c.drawCircle(cx, cy, rad, badge);
        badge.setStyle(Paint.Style.STROKE);
        badge.setStrokeWidth(Math.max(1f, rad * 0.08f));
        badge.setColor(0x33FFFFFF);
        badge.setAlpha(Math.round(0x33 * alpha / 255f));
        c.drawCircle(cx, cy, rad, badge);
        lock(c, cx, cy + rad * 0.08f, rad * 0.5f, Look07.AMBER, alpha);
    }

    /** A padlock of height about 2 x h centred at (cx, cy). */
    static void lock(Canvas c, float cx, float cy, float h, int colour, int alpha) {
        badge.setStyle(Paint.Style.FILL);
        badge.setColor(colour);
        badge.setAlpha(alpha);
        r.set(cx - h * 0.62f, cy - h * 0.15f, cx + h * 0.62f, cy + h * 0.75f);
        c.drawRoundRect(r, h * 0.16f, h * 0.16f, badge);
        badge.setStyle(Paint.Style.STROKE);
        badge.setStrokeWidth(h * 0.2f);
        r.set(cx - h * 0.38f, cy - h * 0.72f, cx + h * 0.38f, cy + h * 0.1f);
        c.drawArc(r, 180f, 180f, false, badge);
        c.drawLine(cx - h * 0.38f, cy - h * 0.32f, cx - h * 0.38f, cy - h * 0.12f, badge);
        c.drawLine(cx + h * 0.38f, cy - h * 0.32f, cx + h * 0.38f, cy - h * 0.12f, badge);
        badge.setStyle(Paint.Style.FILL);
    }

    /** One of the drawn icons, about 2 x s across, centred at (cx, cy). */
    static void icon(Canvas c, String which, float cx, float cy, float s, int colour, int alpha) {
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(colour);
        ink.setAlpha(alpha);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        switch (which) {
            case Profiles.KITE: {
                // A diamond kite with its spars and a curling tail.
                float top = cy - s, foot = cy + s * 0.55f, mid = cy - s * 0.28f, w = s * 0.62f;
                path.moveTo(cx, top);
                path.lineTo(cx + w, mid);
                path.lineTo(cx, foot);
                path.lineTo(cx - w, mid);
                path.close();
                c.drawPath(path, ink);
                line.setColor(0xFF2A8FB0);
                line.setAlpha(alpha);
                line.setStrokeWidth(s * 0.09f);
                c.drawLine(cx, top, cx, foot, line);
                c.drawLine(cx - w, mid, cx + w, mid, line);
                line.setColor(colour);
                line.setAlpha(alpha);
                line.setStrokeWidth(s * 0.07f);
                path.reset();
                path.moveTo(cx, foot);
                path.cubicTo(cx - s * 0.28f, foot + s * 0.18f, cx + s * 0.1f, foot + s * 0.32f, cx - s * 0.12f, foot + s * 0.46f);
                c.drawPath(path, line);
                break;
            }
            case Profiles.STAR: {
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 2 + i * Math.PI / 5;
                    float rr = i % 2 == 0 ? s : s * 0.45f;
                    float x = cx + (float) Math.cos(a) * rr, y = cy - (float) Math.sin(a) * rr;
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                c.drawPath(path, ink);
                break;
            }
            case Profiles.HEART: {
                path.moveTo(cx, cy + s * 0.85f);
                path.cubicTo(cx - s * 1.25f, cy, cx - s * 0.75f, cy - s * 1.05f, cx, cy - s * 0.45f);
                path.cubicTo(cx + s * 0.75f, cy - s * 1.05f, cx + s * 1.25f, cy, cx, cy + s * 0.85f);
                path.close();
                c.drawPath(path, ink);
                break;
            }
            case Profiles.ROCKET: {
                path.moveTo(cx, cy - s);
                path.cubicTo(cx + s * 0.45f, cy - s * 0.6f, cx + s * 0.4f, cy + s * 0.2f, cx + s * 0.3f, cy + s * 0.5f);
                path.lineTo(cx - s * 0.3f, cy + s * 0.5f);
                path.cubicTo(cx - s * 0.4f, cy + s * 0.2f, cx - s * 0.45f, cy - s * 0.6f, cx, cy - s);
                path.close();
                c.drawPath(path, ink);
                // Its fins and its window.
                path.reset();
                path.moveTo(cx - s * 0.3f, cy + s * 0.1f);
                path.lineTo(cx - s * 0.62f, cy + s * 0.62f);
                path.lineTo(cx - s * 0.28f, cy + s * 0.5f);
                path.close();
                path.moveTo(cx + s * 0.3f, cy + s * 0.1f);
                path.lineTo(cx + s * 0.62f, cy + s * 0.62f);
                path.lineTo(cx + s * 0.28f, cy + s * 0.5f);
                path.close();
                c.drawPath(path, ink);
                ink.setColor(0xFF2A8FB0);
                ink.setAlpha(alpha);
                c.drawCircle(cx, cy - s * 0.25f, s * 0.17f, ink);
                ink.setColor(Look07.AMBER);
                ink.setAlpha(alpha);
                path.reset();
                path.moveTo(cx - s * 0.18f, cy + s * 0.58f);
                path.lineTo(cx, cy + s * 0.98f);
                path.lineTo(cx + s * 0.18f, cy + s * 0.58f);
                path.close();
                c.drawPath(path, ink);
                break;
            }
            default:
                break;
        }
    }
}
