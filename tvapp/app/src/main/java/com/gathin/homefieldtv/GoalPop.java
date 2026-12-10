package com.gathin.homefieldtv;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import java.util.Locale;

/**
 * A goal's pop-up over the picture, drawn natively in both styles ("strap": the strap's own Classic layout, the board's
 * clubs, the score box, the clock and the Whitebrook Road Sports line under it; "classic": the kick-off pop-up's bar between
 * its two crest discs, the white score box, the competition's tab over it), without the kick-off opening: it opens with the
 * score before the goal, ticks the scoring side's digit, slides the scorer's plate out under the side that scored (his
 * photo, else the club's crest; the name and minute; the assist when known, each in turn), then hands back to the board in
 * one move: the pop-up shrinks along a gentle curve into the board's own corner and place while the board itself fades in
 * on the same path and makes the last of the move (no empty frame, no second swap, its alpha only rising).
 * <p>Everything is drawn once before it starts (make, off the main thread: text, crests, photo, every part a picture of its
 * own at the screen's size); a frame only sets translation, scale and alpha (no layout, nothing drawn again, nothing
 * made), FastOutSlowIn cubic-bezier(0.4, 0, 0.2, 1) and critically damped springs, hardware layers while the whole moves.
 * Lighter motion keeps the timeline with every distance at 0.4 times and no flash. Pure timing in the statics, for tests.
 */
@SuppressLint("ViewConstructor")
final class GoalPop extends FrameLayout {

    // ---- the timeline, in seconds ---------------------------------------------------------------------------------------

    /** The board lifts away as the bar opens. */
    static final float BOARD_OUT0 = 0f, BOARD_OUT1 = 0.16f;
    static final float OPEN0 = 0.08f, OPEN1 = 0.52f, BOX0 = 0.16f, BOX1 = 0.48f, CREST0 = 0.20f, CREST1 = 0.56f;
    static final float NAMES0 = 0.30f, NAMES1 = 0.70f, TAB0 = 0.44f, TAB1 = 0.76f;
    /** The tick: the old digit out with ease-in (0.22 s), the new one in on a critically damped spring (0.44 s). */
    static final float TICK_OUT0 = 0.80f, TICK_OUT1 = 1.02f, TICK_IN0 = 0.86f, TICK_IN1 = 1.30f;
    /** A brief flash of the scorers' kit colour across the box, and the box's bump to BUMP. */
    static final float FLASH0 = 0.80f, FLASH_PEAK = 0.88f, FLASH1 = 1.12f, BUMP0 = 0.80f, BUMP_PEAK = 0.92f, BUMP1 = 1.24f;
    static final float BUMP = 1.035f;
    /** The strap's own line under it steps back up for a home scorer's plate (it sits under the home side). */
    static final float BRAND_AWAY0 = 1.62f, BRAND_AWAY1 = 1.86f;
    /** The scorer's plate out under the side that scored, its photo, name and assist in turn, held to PLATE_BACK0. */
    static final float PLATE0 = 1.90f, PLATE1 = 2.34f, PHOTO0 = 2.02f, NAME0 = 2.12f, ASSIST0 = 2.22f, PART = 0.32f;
    static final float PLATE_BACK0 = 5.06f, PLATE_BACK1 = 5.34f;
    /** The names, the tab and the clock out; then the morph into the board, the board fading in on the same path. */
    static final float PARTS_OUT0 = 5.30f, PARTS_OUT1 = 5.52f, MORPH0 = 5.44f, MORPH1 = 6.04f;
    static final float BOARD_IN0 = 5.62f, BOARD_IN1 = 5.90f, POP_OUT0 = 5.80f, POP_OUT1 = 6.02f;
    static final float END = MORPH1;
    /** Lighter motion: every distance this much of the full one (the timeline the same). */
    static final float LIGHT = 0.4f;

    // ---- easing (pure) ---------------------------------------------------------------------------------------------------

    static float clamp(float x) {
        return x < 0f ? 0f : x > 1f ? 1f : x;
    }

    static float prog(float t, float a, float b) {
        return clamp((t - a) / (b - a));
    }

    static float lerp(float a, float b, float x) {
        return a + (b - a) * x;
    }

    /** A cubic-bezier(x1, y1, x2, y2) easing at x (CSS's, Android's PathInterpolator's), solved without allocating. */
    static float bezier(float x1, float y1, float x2, float y2, float x) {
        x = clamp(x);
        if (x == 0f || x == 1f) return x;
        float s = x;
        for (int i = 0; i < 8; i++) {
            float fx = bz(x1, x2, s) - x, d = bzd(x1, x2, s);
            if (Math.abs(fx) < 1e-5f) break;
            if (Math.abs(d) < 1e-6f) break;
            s = clamp(s - fx / d);
        }
        // bisection to finish where Newton could not
        if (Math.abs(bz(x1, x2, s) - x) > 1e-4f) {
            float lo = 0f, hi = 1f;
            for (int i = 0; i < 30; i++) {
                s = (lo + hi) / 2f;
                if (bz(x1, x2, s) < x) lo = s;
                else hi = s;
            }
        }
        return bz(y1, y2, s);
    }

    private static float bz(float a, float b, float s) {
        float u = 1f - s;
        return 3f * u * u * s * a + 3f * u * s * s * b + s * s * s;
    }

    private static float bzd(float a, float b, float s) {
        float u = 1f - s;
        return 3f * u * u * a + 6f * u * s * (b - a) + 3f * s * s * (1f - b);
    }

    /** FastOutSlowIn, cubic-bezier(0.4, 0, 0.2, 1). */
    static float fosi(float x) {
        return bezier(0.4f, 0f, 0.2f, 1f, x);
    }

    /** FastOutLinearIn, cubic-bezier(0.4, 0, 1, 1): the ease-in of what leaves. */
    static float foli(float x) {
        return bezier(0.4f, 0f, 1f, 1f, x);
    }

    /** How stiff the springs are for their span (in spans): settled to 1/1000 of the way by its end, no overshoot. */
    private static final float OMEGA = 9.2f;
    private static final float SPRING_END = (float) (1.0 - (1.0 + OMEGA) * Math.exp(-OMEGA));

    /** A critically damped spring from 0 to 1 over its span (x 0 to 1): 1 - (1 + wx)e^-wx, exactly 1 at the end. */
    static float spring(float x) {
        x = clamp(x);
        if (x >= 1f) return 1f;
        return (float) ((1.0 - (1.0 + OMEGA * x) * Math.exp(-OMEGA * x)) / SPRING_END);
    }

    /** The board's alpha during the hand-back at t (0 before it comes in, rising only, 1 from BOARD_IN1). */
    static float boardAlphaAt(float t) {
        return prog(t, BOARD_IN0, BOARD_IN1);
    }

    /** The pop-up's alpha during the hand-back at t (1 to POP_OUT0, falling to 0 by POP_OUT1). */
    static float popAlphaAt(float t) {
        return 1f - prog(t, POP_OUT0, POP_OUT1);
    }

    /** Pure: the score before a goal for side (1 home, 2 away) that made it after (no goal known: the same). */
    static int[] before(int[] after, int side) {
        if (after == null || after.length < 2) return new int[]{0, 0};
        int h = after[0] - (side == 1 ? 1 : 0), a = after[1] - (side == 2 ? 1 : 0);
        return new int[]{Math.max(0, h), Math.max(0, a)};
    }

    /**
     * Pure: a goal's assist in ESPN's summary events ({minute, what, player, side, key, second player, ...}): the second
     * player of the goal by this scorer at this minute (else his latest goal's); "" when not known.
     */
    static String assistFor(java.util.List<String[]> events, String scorer, String minute) {
        if (events == null || scorer == null || scorer.trim().isEmpty()) return "";
        String who = plain(scorer), min = digits(minute), any = "";
        for (String[] e : events) {
            if (e == null || e.length < 6 || e[1] == null || e[2] == null) continue;
            String what = e[1].toLowerCase(Locale.ROOT);
            if (!what.contains("goal") || what.contains("own")) continue;
            if (!plain(e[2]).equals(who)) continue;
            String second = e[5] == null ? "" : e[5].trim();
            if (!min.isEmpty() && min.equals(digits(e[0]))) return second;
            any = second;
        }
        return any;
    }

    private static String plain(String s) {
        return s == null ? "" : s.replaceAll("\\s*\\((?i:og|pen)\\)\\s*$", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String digits(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)(?:\\s*'?\\s*\\+\\s*(\\d+))?").matcher(s);
        return m.find() ? m.group(1) + (m.group(2) != null ? "+" + m.group(2) : "") : "";
    }

    // ---- what it shows ---------------------------------------------------------------------------------------------------

    /** The goal, as the pop-up is given it. */
    static final class Data {
        /** "strap" or "classic". */
        String style = "strap";
        String homeName = "", awayName = "", compName = "";
        /** Each side's kit colour (the strips, the flash, the photo's ground), opaque. */
        int homeColour = 0xFFC8102E, awayColour = 0xFF1B3F8F;
        Bitmap homeCrest, awayCrest, compLogo, photo;
        /** The score now (after the goal) and the side that scored (1 home, 2 away; 0: no tick). */
        int[] score = {0, 0};
        int side;
        String scorer = "", minute = "", mark = "", assist = "";
        /** The match clock as it starts, in seconds (-1: none shown). */
        int clockSecs = -1;
        boolean light;
    }

    /** One part drawn ready: its picture, where it goes on the 1920 x 1080 stage. */
    static final class Part {
        final Bitmap bmp;
        final RectF at;

        Part(Bitmap bmp, RectF at) {
            this.bmp = bmp;
            this.at = at;
        }
    }

    /** Every part, drawn once at the screen's scale k (screen pixels to a stage pixel). */
    static final class Parts {
        float k = 1f;
        Data d;
        RectF box, bar, scoreBox, tabClip, plateClip;
        Part bg, clock, homeCrest, awayCrest, homeName, awayName, boxBg, homeOld, homeNew, dash, awayOld, awayNew, flash, tab;
        Part plate, photo, plName, plAssist;
        /** The clock's words' paint and place in its picture (it is drawn again into the same picture once a second). */
        Paint clockPaint;
        float clockX, clockY;
    }

    // ---- the drawing, once (any thread) -------------------------------------------------------------------------------------

    private static final int NAVY = 0xFF0B1640, NAVY_DEEP = 0xFF070C26, CLOCK_BG = 0xFF050816, INK = 0xFFE6E9F2;
    /** The strap: where it sits on the stage, its comp block, score box, clock block (strap.js, Classic). */
    static final float SX = 310f, SY = 806f, SW = 1300f, SH = 124f, S_COMP = 124f, S_SCORE = 236f, S_CLOCK = 150f;
    /** The classic: its bar, crest discs and centre box (kickoff popup-part.js). */
    static final float CY = 918f, BAR_H = 88f, R_CREST = 94f, OPEN_L = 411f, OPEN_R = 1509f, BAR_L = 466f, BAR_R = 1454f, TAB_H = 52f;

    private static Typeface face(Context c, String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(c.getAssets(), asset);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static Bitmap canvasFor(float w, float h, float k, Canvas[] out) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, (int) Math.ceil(w * k)), Math.max(1, (int) Math.ceil(h * k)), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.scale(k, k);
        out[0] = cv;
        return b;
    }

    /** Text fitted to room: from size down to least, then narrowed (no less than 0.62); the paint left set for it. */
    private static float fit(Paint p, String s, float size, float least, float room) {
        p.setTextScaleX(1f);
        float z = size;
        p.setTextSize(z);
        while (p.measureText(s) > room && z > least) {
            z -= 1f;
            p.setTextSize(z);
        }
        float w = p.measureText(s);
        if (w > room && w > 0) p.setTextScaleX(Math.max(0.62f, room / w));
        return p.measureText(s);
    }

    private static void drawFit(Canvas cv, Bitmap b, float l, float t, float r, float bo) {
        if (b == null || b.getWidth() <= 0 || b.getHeight() <= 0) return;
        float w = r - l, h = bo - t, s = Math.min(w / b.getWidth(), h / b.getHeight());
        float dw = b.getWidth() * s, dh = b.getHeight() * s;
        RectF dst = new RectF(l + (w - dw) / 2f, t + (h - dh) / 2f, l + (w + dw) / 2f, t + (h + dh) / 2f);
        cv.drawBitmap(b, null, dst, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
    }

    /** A small football: white, a dark middle patch. */
    private static void ball(Canvas cv, float cx, float cy, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        cv.drawCircle(cx, cy, r, p);
        p.setColor(0xFF15171D);
        Path pent = new Path();
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            float x = cx + (float) Math.cos(a) * r * 0.42f, y = cy + (float) Math.sin(a) * r * 0.42f;
            if (i == 0) pent.moveTo(x, y);
            else pent.lineTo(x, y);
        }
        pent.close();
        cv.drawPath(pent, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(r * 0.12f);
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            cv.drawLine(cx + (float) Math.cos(a) * r * 0.42f, cy + (float) Math.sin(a) * r * 0.42f,
                    cx + (float) Math.cos(a) * r * 0.95f, cy + (float) Math.sin(a) * r * 0.95f, p);
        }
        p.setColor(0x8C000000);
        p.setStrokeWidth(r * 0.1f);
        cv.drawCircle(cx, cy, r, p);
    }

    /** Words as their own picture: ink on nothing, its box h high, the words' middle on its middle. */
    private static Part words(String s, Paint p, float x, float y, float h, boolean right, float k) {
        float w = p.measureText(s) + 6f;
        Canvas[] cv = new Canvas[1];
        Bitmap b = canvasFor(w, h, k, cv);
        Paint.FontMetrics fm = p.getFontMetrics();
        float base = h / 2f - (fm.ascent + fm.descent) / 2f;
        p.setTextAlign(Paint.Align.LEFT);
        cv[0].drawText(s, 3f, base, p);
        return new Part(b, new RectF(right ? x - w : x, y, right ? x : x + w, y + h));
    }

    /** The goal's parts drawn ready for a screen k screen pixels to a stage pixel. Any thread. */
    static Parts make(Context c, Data d, float k) {
        Parts p = new Parts();
        p.k = k;
        p.d = d;
        Typeface outfit8 = com.gathin.broadcast.Outfit.at(c, 800), outfit6 = com.gathin.broadcast.Outfit.at(c, 600);
        if ("classic".equals(d.style)) makeClassic(c, p, d, k, outfit8, outfit6);
        else makeStrap(p, d, k, outfit8, outfit6);
        makeDigits(c, p, d, k, outfit8);
        makePlate(c, p, d, k, outfit8, outfit6);
        return p;
    }

    private static void makeStrap(Parts p, Data d, float k, Typeface f8, Typeface f6) {
        p.bar = new RectF(SX, SY, SX + SW, SY + SH);
        p.box = new RectF(SX - 20f, SY - 70f, SX + SW + 20f, SY + SH + 110f);
        Canvas[] cv = new Canvas[1];
        // the strap's ground: navy, the competition's block, the club strips, the clock's block (the score box its own)
        Bitmap bg = canvasFor(SW, SH, k, cv);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path round = new Path();
        round.addRoundRect(new RectF(0, 0, SW, SH), new float[]{12, 12, 12, 12, 0, 0, 0, 0}, Path.Direction.CW);
        cv[0].save();
        cv[0].clipPath(round);
        f.setColor(NAVY);
        cv[0].drawRect(0, 0, SW, SH, f);
        f.setColor(NAVY_DEEP);
        cv[0].drawRect(0, 0, S_COMP, SH, f);
        if (d.compLogo != null) drawFit(cv[0], d.compLogo, (S_COMP - 86f) / 2f, (SH - 86f) / 2f, (S_COMP + 86f) / 2f, (SH + 86f) / 2f);
        f.setColor(d.homeColour);
        cv[0].drawRect(S_COMP, 0, S_COMP + 10f, SH, f);
        float side = (SW - S_COMP - S_SCORE - S_CLOCK) / 2f, awayEnd = SW - S_CLOCK;
        f.setColor(d.awayColour);
        cv[0].drawRect(awayEnd - 10f, 0, awayEnd, SH, f);
        f.setColor(CLOCK_BG);
        cv[0].drawRect(awayEnd, 0, SW, SH, f);
        cv[0].restore();
        p.bg = new Part(bg, new RectF(p.bar));
        float scoreL = SX + S_COMP + side;
        p.scoreBox = new RectF(scoreL, SY, scoreL + S_SCORE, SY + SH);
        // the score box's ground (the digits are parts of their own)
        Bitmap box = canvasFor(S_SCORE, SH, k, cv);
        f.setShader(new LinearGradient(0, 0, 0, SH, 0xFF2443B4, 0xFF142A78, Shader.TileMode.CLAMP));
        cv[0].drawRect(0, 0, S_SCORE, SH, f);
        f.setShader(null);
        p.boxBg = new Part(box, new RectF(p.scoreBox));
        // the crests (84) and the clubs' names fitted to their room
        float crest = 84f, hcx = SX + S_COMP + 10f + 20f, acx = SX + awayEnd - 10f - 20f - crest;
        p.homeCrest = crestPart(d.homeCrest, d.homeColour, hcx, SY + (SH - crest) / 2f, crest, k);
        p.awayCrest = crestPart(d.awayCrest, d.awayColour, acx, SY + (SH - crest) / 2f, crest, k);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(f8);
        t.setColor(INK);
        t.setLetterSpacing(0.02f);
        float nameL = hcx + crest + 20f, nameR = scoreL - 24f;
        fit(t, d.homeName, 44f, 24f, nameR - nameL);
        p.homeName = words(d.homeName, t, nameL, SY, SH, false, k);
        float aR = acx - 20f, aL = scoreL + S_SCORE + 24f;
        fit(t, d.awayName, 44f, 24f, aR - aL);
        p.awayName = words(d.awayName, t, aR, SY, SH, true, k);
        // the clock (drawn again into its own picture once a second)
        if (d.clockSecs >= 0) {
            Paint cp = new Paint(Paint.ANTI_ALIAS_FLAG);
            cp.setTypeface(f8);
            cp.setColor(INK);
            cp.setTextSize(34f * k);
            cp.setTextAlign(Paint.Align.CENTER);
            Bitmap cb = Bitmap.createBitmap(Math.max(1, Math.round(S_CLOCK * k)), Math.max(1, Math.round(SH * k)), Bitmap.Config.ARGB_8888);
            Paint.FontMetrics fm = cp.getFontMetrics();
            p.clockPaint = cp;
            p.clockX = cb.getWidth() / 2f;
            p.clockY = cb.getHeight() / 2f - (fm.ascent + fm.descent) / 2f;
            p.clock = new Part(cb, new RectF(SX + awayEnd, SY, SX + SW, SY + SH));
        }
        // the line under the strap: Homefield's mark and WHITEBROOK ROAD SPORTS, on its deep navy
        Paint b = new Paint(Paint.ANTI_ALIAS_FLAG);
        b.setTypeface(f6);
        b.setTextSize(18f);
        b.setLetterSpacing(0.13f);
        b.setColor(0xE6E6E9F2);
        String brand = "WHITEBROOK ROAD SPORTS";
        float tw = 22f + 26f + 14f + b.measureText(brand) + 22f, th = 44f;
        Bitmap tab = canvasFor(tw, th, k, cv);
        Path tp = new Path();
        tp.addRoundRect(new RectF(0, 0, tw, th), new float[]{0, 0, 0, 0, 10, 10, 10, 10}, Path.Direction.CW);
        f.setColor(NAVY_DEEP);
        cv[0].drawPath(tp, f);
        homeMark(cv[0], 22f, (th - 26f) / 2f, 26f, NAVY_DEEP);
        Paint.FontMetrics fm = b.getFontMetrics();
        cv[0].drawText(brand, 22f + 26f + 14f, th / 2f - (fm.ascent + fm.descent) / 2f, b);
        p.tab = new Part(tab, new RectF(SX + 40f, SY + SH, SX + 40f + tw, SY + SH + th));
        p.tabClip = new RectF(p.tab.at);
    }

    /** Homefield's mark: the house with the play cut through it, in its two colours. */
    private static void homeMark(Canvas cv, float x, float y, float px, int cut) {
        float s = px / 56f;
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new LinearGradient(x, y, x + px, y + px, 0xFF6D28F2, 0xFFFF6B6B, Shader.TileMode.CLAMP));
        Path h = new Path();
        h.moveTo(x + 5 * s, y + 49 * s);
        h.lineTo(x + 5 * s, y + 24 * s);
        h.lineTo(x + 28 * s, y + 5 * s);
        h.lineTo(x + 51 * s, y + 24 * s);
        h.lineTo(x + 51 * s, y + 49 * s);
        h.close();
        cv.drawPath(h, f);
        f.setShader(null);
        f.setColor(cut);
        Path play = new Path();
        play.moveTo(x + 23 * s, y + 27 * s);
        play.lineTo(x + 23 * s, y + 43 * s);
        play.lineTo(x + 37 * s, y + 35 * s);
        play.close();
        cv.drawPath(play, f);
    }

    /** A crest at size, else a plain coin in the club's colour. */
    private static Part crestPart(Bitmap crest, int colour, float x, float y, float size, float k) {
        Canvas[] cv = new Canvas[1];
        Bitmap b = canvasFor(size, size, k, cv);
        if (crest != null) drawFit(cv[0], crest, 0, 0, size, size);
        else {
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            f.setColor(colour);
            cv[0].drawCircle(size / 2f, size / 2f, size * 0.43f, f);
            f.setStyle(Paint.Style.STROKE);
            f.setStrokeWidth(2f);
            f.setColor(0x59FFFFFF);
            cv[0].drawCircle(size / 2f, size / 2f, size * 0.43f, f);
        }
        return new Part(b, new RectF(x, y, x + size, y + size));
    }

    private static void makeClassic(Context c, Parts p, Data d, float k, Typeface f8, Typeface f6) {
        Typeface khand7 = face(c, "broadcast/fonts/Khand-700.ttf", f8), khand6 = face(c, "broadcast/fonts/Khand-600.ttf", f6);
        p.bar = new RectF(OPEN_L - R_CREST, CY - BAR_H / 2f, OPEN_R + R_CREST, CY + BAR_H / 2f);
        p.box = new RectF(OPEN_L - R_CREST - 24f, CY - R_CREST - 70f, OPEN_R + R_CREST + 24f, CY + BAR_H / 2f + 100f);
        Canvas[] cv = new Canvas[1];
        float top = CY - BAR_H / 2f;
        Bitmap bg = canvasFor(BAR_R - BAR_L, BAR_H, k, cv);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new LinearGradient(0, 0, 0, BAR_H, new int[]{0xFF2D55A6, 0xFF1B3A80, 0xFF0D2159, 0xFF0A1A49, 0xFF030B28},
                new float[]{0f, 0.07f, 0.45f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        cv[0].drawRect(0, 0, BAR_R - BAR_L, BAR_H, f);
        f.setShader(new LinearGradient(0, 0, BAR_R - BAR_L, 0, new int[]{0x40000000, 0x1F5A8CFF, 0x40000000}, null, Shader.TileMode.CLAMP));
        cv[0].drawRect(0, 0, BAR_R - BAR_L, BAR_H, f);
        f.setShader(null);
        f.setColor(0xA6BED7FF);
        cv[0].drawRect(0, 0, BAR_R - BAR_L, 2f, f);
        f.setColor(0x99000000);
        cv[0].drawRect(0, BAR_H - 2f, BAR_R - BAR_L, BAR_H, f);
        p.bg = new Part(bg, new RectF(BAR_L, top, BAR_R, top + BAR_H));
        // the white centre box
        float bw = 124f, bh = BAR_H + 2f;
        p.scoreBox = new RectF(960f - bw / 2f, CY - bh / 2f, 960f + bw / 2f, CY + bh / 2f);
        Bitmap box = canvasFor(bw, bh, k, cv);
        f.setShader(new LinearGradient(0, 0, 0, bh, new int[]{0xFFFFFFFF, 0xFFE9EDF2, 0xFFD3DAE3, 0xFFF4F6F9},
                new float[]{0f, 0.5f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        cv[0].drawRoundRect(new RectF(0, 0, bw, bh), 4f, 4f, f);
        f.setShader(null);
        f.setStyle(Paint.Style.STROKE);
        f.setStrokeWidth(1.2f);
        f.setColor(0x590A1432);
        cv[0].drawRoundRect(new RectF(0.6f, 0.6f, bw - 0.6f, bh - 0.6f), 4f, 4f, f);
        f.setStyle(Paint.Style.FILL);
        p.boxBg = new Part(box, new RectF(p.scoreBox));
        // the crest discs at each end
        p.homeCrest = disc(d.homeCrest, d.homeColour, OPEN_L, k);
        p.awayCrest = disc(d.awayCrest, d.awayColour, OPEN_R, k);
        // the names, Khand's capitals, either side of the box
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(khand6);
        t.setColor(Color.WHITE);
        t.setLetterSpacing(4.8f / 70f);
        float room = 960f - 100f - (OPEN_L + R_CREST + 22f);
        fit(t, d.homeName, 70f, 44f, room);
        p.homeName = words(d.homeName, t, 960f - 100f, top, BAR_H, true, k);
        fit(t, d.awayName, 70f, 44f, room);
        p.awayName = words(d.awayName, t, 960f + 100f, top, BAR_H, false, k);
        // the tab over the box: the competition's logo and name
        Paint n = new Paint(Paint.ANTI_ALIAS_FLAG);
        n.setTypeface(f6);
        n.setColor(Color.WHITE);
        String comp = d.compName == null ? "" : d.compName;
        fit(n, comp, 30f, 20f, 420f);
        float logo = d.compLogo != null ? 36f : 0f, inner = logo + (logo > 0 && !comp.isEmpty() ? 12f : 0f) + n.measureText(comp);
        float tw = Math.max(260f, inner + 52f), th = TAB_H;
        Bitmap tab = canvasFor(tw, th + 6f, k, cv);
        Path tp = new Path();
        tp.addRoundRect(new RectF(0, 0, tw, th + 6f), new float[]{7, 7, 7, 7, 0, 0, 0, 0}, Path.Direction.CW);
        f.setShader(new LinearGradient(0, 0, 0, th, new int[]{0xFF4A4E57, 0xFF2A2D34, 0xFF15171C, 0xFF0A0B0E},
                new float[]{0f, 0.08f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        cv[0].drawPath(tp, f);
        f.setShader(null);
        f.setColor(0x59FFFFFF);
        cv[0].drawRect(6f, 1f, tw - 6f, 2.5f, f);
        float x = (tw - inner) / 2f;
        if (d.compLogo != null) {
            drawFit(cv[0], d.compLogo, x, (th - logo) / 2f, x + logo, (th + logo) / 2f);
            x += logo + 12f;
        }
        Paint.FontMetrics fm = n.getFontMetrics();
        cv[0].drawText(comp, x, th / 2f - (fm.ascent + fm.descent) / 2f, n);
        p.tab = new Part(tab, new RectF(960f - tw / 2f, top - th, 960f + tw / 2f, top + 6f));
        p.tabClip = new RectF(960f - tw / 2f, top - th, 960f + tw / 2f, top);
    }

    /** A crest disc of the classic (its glow ring, the disc, the crest inside), centred at cx on the bar. */
    private static Part disc(Bitmap crest, int colour, float cx, float k) {
        float glow = 14f, size = 2f * (R_CREST + glow), c = size / 2f;
        Canvas[] cv = new Canvas[1];
        Bitmap b = canvasFor(size, size, k, cv);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new RadialGradient(c, c, R_CREST + glow, new int[]{0x8C4D8CFF, 0x8C4D8CFF, 0x004D8CFF},
                new float[]{0f, R_CREST / (R_CREST + glow), 1f}, Shader.TileMode.CLAMP));
        cv[0].drawCircle(c, c, R_CREST + glow, f);
        f.setShader(new LinearGradient(0, c - R_CREST, 0, c + R_CREST, 0xFF6C95EE, 0xFF0E1E55, Shader.TileMode.CLAMP));
        cv[0].drawCircle(c, c, R_CREST, f);
        f.setShader(new RadialGradient(c, c - R_CREST * 0.2f, R_CREST * 0.86f, 0xFF1A2550, 0xFF050A1E, Shader.TileMode.CLAMP));
        cv[0].drawCircle(c, c, R_CREST * 0.86f, f);
        f.setShader(null);
        float s = R_CREST * 1.22f;
        if (crest != null) drawFit(cv[0], crest, c - s / 2f, c - s / 2f, c + s / 2f, c + s / 2f);
        else {
            f.setColor(colour);
            cv[0].drawCircle(c, c, R_CREST * 0.55f, f);
        }
        return new Part(b, new RectF(cx - c, CY - c, cx + c, CY + c));
    }

    /** The score's digits, each side's before and after the goal, and the dash, set in the middle of the score box. */
    private static void makeDigits(Context c, Parts p, Data d, float k, Typeface f8) {
        boolean classic = "classic".equals(d.style);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(classic ? face(c, "broadcast/fonts/Khand-700.ttf", f8) : f8);
        t.setTextSize(classic ? 60f : 62f);
        t.setColor(classic ? 0xFF0B1D4D : Color.WHITE);
        int[] was = before(d.score, d.side);
        String h0 = String.valueOf(was[0]), h1 = String.valueOf(d.score[0]), a0 = String.valueOf(was[1]), a1 = String.valueOf(d.score[1]);
        String dash = classic ? "-" : "–";
        float gap = classic ? 4f : 15f, pad = 6f;
        float hw = Math.max(t.measureText(h0), t.measureText(h1)) + pad, aw = Math.max(t.measureText(a0), t.measureText(a1)) + pad;
        float dw = t.measureText(dash) + pad, total = hw + gap + dw + gap + aw;
        RectF sb = p.scoreBox;
        float x = sb.centerX() - total / 2f, y = sb.top, h = sb.height();
        p.homeOld = digit(h0, t, x, y, hw, h, k);
        p.homeNew = h0.equals(h1) ? p.homeOld : digit(h1, t, x, y, hw, h, k);
        p.dash = digit(dash, t, x + hw + gap, y, dw, h, k);
        float ax = x + hw + gap + dw + gap;
        p.awayOld = digit(a0, t, ax, y, aw, h, k);
        p.awayNew = a0.equals(a1) ? p.awayOld : digit(a1, t, ax, y, aw, h, k);
        // the scorers' kit colour across the box, for a moment
        if (!d.light && d.side > 0) {
            Canvas[] cv = new Canvas[1];
            Bitmap fb = canvasFor(sb.width(), sb.height(), k, cv);
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            int col = d.side == 1 ? d.homeColour : d.awayColour;
            f.setShader(new LinearGradient(0, 0, 0, sb.height(), (col & 0x00FFFFFF) | 0xE6000000, (col & 0x00FFFFFF) | 0x66000000,
                    Shader.TileMode.CLAMP));
            cv[0].drawRect(0, 0, sb.width(), sb.height(), f);
            p.flash = new Part(fb, new RectF(sb));
        }
    }

    private static Part digit(String s, Paint t, float x, float y, float w, float h, float k) {
        Canvas[] cv = new Canvas[1];
        Bitmap b = canvasFor(w, h, k, cv);
        Paint.FontMetrics fm = t.getFontMetrics();
        t.setTextAlign(Paint.Align.CENTER);
        cv[0].drawText(s, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, t);
        t.setTextAlign(Paint.Align.LEFT);
        return new Part(b, new RectF(x, y, x + w, y + h));
    }

    /** The scorer's plate under the side that scored: its ground, his photo (else the crest), the name and minute, the assist. */
    private static void makePlate(Context c, Parts p, Data d, float k, Typeface f8, Typeface f6) {
        if (d.side != 1 && d.side != 2) return;
        boolean classic = "classic".equals(d.style), home = d.side == 1;
        float h = classic ? 70f : 64f, strip = 6f;
        int kit = home ? d.homeColour : d.awayColour;
        String name = (d.scorer == null ? "" : d.scorer).toUpperCase(Locale.ROOT)
                + (d.minute == null || d.minute.isEmpty() ? "" : " " + d.minute)
                + ("og".equals(d.mark) || "pen".equals(d.mark) ? " (" + d.mark + ")" : "");
        String assist = d.assist == null || d.assist.trim().isEmpty() ? "" : "ASSIST  " + d.assist.trim().toUpperCase(Locale.ROOT);
        Paint np = new Paint(Paint.ANTI_ALIAS_FLAG);
        np.setTypeface(f8);
        np.setColor(Color.WHITE);
        np.setLetterSpacing(0.02f);
        Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
        ap.setTypeface(f6);
        ap.setColor(0xFFAEBBE2);
        ap.setLetterSpacing(0.1f);
        float maxText = 400f, ball = assist.isEmpty() ? 24f : 22f;
        float nw = fit(np, name, assist.isEmpty() ? 28f : 26f, 18f, maxText - ball - 10f) + ball + 10f;
        float aw = assist.isEmpty() ? 0f : fit(ap, assist, 16f, 12f, maxText);
        float textW = Math.max(nw, aw), w = strip + h + 18f + textW + 22f;
        float under = classic ? CY + BAR_H / 2f : SY + SH;
        float left = home ? (classic ? BAR_L + 40f : SX + S_COMP) : (classic ? BAR_R - 40f : SX + SW - S_CLOCK) - w;
        p.plateClip = new RectF(left, under, left + w, under + h);
        Canvas[] cv = new Canvas[1];
        Bitmap bg = canvasFor(w, h, k, cv);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path rp = new Path();
        rp.addRoundRect(new RectF(0, 0, w, h), new float[]{0, 0, 0, 0, 10, 10, 10, 10}, Path.Direction.CW);
        if (classic) f.setShader(new LinearGradient(0, 0, 0, h, 0xFF0D2159, 0xFF030B28, Shader.TileMode.CLAMP));
        else f.setColor(NAVY_DEEP);
        cv[0].drawPath(rp, f);
        f.setShader(null);
        f.setColor(kit);
        cv[0].save();
        cv[0].clipPath(rp);
        if (home) cv[0].drawRect(0, 0, strip, h, f);
        else cv[0].drawRect(w - strip, 0, w, h, f);
        cv[0].restore();
        p.plate = new Part(bg, new RectF(p.plateClip));
        // the photo on the club's colour (his head and shoulders from the top), else the crest on it
        float px = home ? left + strip : left + w - strip - h;
        Bitmap ph = canvasFor(h, h, k, cv);
        f.setShader(new LinearGradient(0, 0, 0, h, lighter(kit), kit, Shader.TileMode.CLAMP));
        cv[0].drawRect(0, 0, h, h, f);
        f.setShader(null);
        Bitmap face = d.photo;
        if (face != null && face.getWidth() > 0 && face.getHeight() > 0) {
            float s = Math.max(h / face.getWidth(), h / face.getHeight()) * 1.05f;
            float dw = face.getWidth() * s, dh = face.getHeight() * s;
            Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            cv[0].drawBitmap(face, null, new RectF((h - dw) / 2f, 0, (h + dw) / 2f, dh), ip);
        } else {
            Bitmap crest = home ? d.homeCrest : d.awayCrest;
            if (crest != null) drawFit(cv[0], crest, h * 0.14f, h * 0.14f, h * 0.86f, h * 0.86f);
            else {
                f.setColor(0x33FFFFFF);
                cv[0].drawCircle(h / 2f, h / 2f, h * 0.3f, f);
            }
        }
        p.photo = new Part(ph, new RectF(px, under, px + h, under + h));
        // the name and minute (a ball before it), then the assist under it
        float tx = home ? px + h + 18f : px - 18f;
        float nameH = assist.isEmpty() ? h : h * 0.58f, nameY = under + (assist.isEmpty() ? 0f : h * 0.06f);
        Bitmap nb = canvasFor(nw + 4f, nameH, k, cv);
        Paint.FontMetrics fm = np.getFontMetrics();
        float base = nameH / 2f - (fm.ascent + fm.descent) / 2f;
        ball(cv[0], ball / 2f + 1f, nameH / 2f, ball / 2f);
        cv[0].drawText(name, ball + 10f, base, np);
        p.plName = new Part(nb, home ? new RectF(tx, nameY, tx + nw + 4f, nameY + nameH) : new RectF(tx - nw - 4f, nameY, tx, nameY + nameH));
        if (!assist.isEmpty()) {
            float ah = h * 0.34f, ay = under + h * 0.6f;
            Bitmap ab = canvasFor(aw + 4f, ah, k, cv);
            Paint.FontMetrics am = ap.getFontMetrics();
            cv[0].drawText(assist, 1f, ah / 2f - (am.ascent + am.descent) / 2f, ap);
            float ax = home ? tx + ball + 10f : tx - aw - 4f;
            p.plAssist = new Part(ab, new RectF(ax, ay, ax + aw + 4f, ay + ah));
        }
    }

    private static int lighter(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return 0xFF000000 | (Math.min(255, r + (255 - r) / 3) << 16) | (Math.min(255, g + (255 - g) / 3) << 8) | Math.min(255, b + (255 - b) / 3);
    }

    // ---- the view: placed once, then only moved ----------------------------------------------------------------------------

    /** What the pop-up asks of the board's layer. */
    interface Host {
        /** The board has faded out: away now (invisible). */
        void boardGone();

        /** The hand-back begins: the board visible, all there, up, if it is wanted now (else false: the pop-up goes alone). */
        boolean boardBack();

        /** Where the board sits on the screen now (its place and its step against burn-in), in this view's pixels. */
        void boardAt(RectF out);

        /** Over: take it down. */
        void done(GoalPop p);
    }

    /** Every requestLayout on the pop-up's views (none may come while it moves: the tests count them). */
    final int[] layouts = {0};

    /** A view holding one part's picture, drawn as it is (nothing measured, nothing made). */
    static final class Sprite extends View {
        Bitmap bmp;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect dst = new Rect();
        int[] count;

        Sprite(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override public void requestLayout() {
            if (count != null) count[0]++;
            super.requestLayout();
        }

        @Override public boolean hasOverlappingRendering() {
            return false;
        }

        @Override protected void onDraw(Canvas cv) {
            if (bmp == null) return;
            dst.set(0, 0, getWidth(), getHeight());
            cv.drawBitmap(bmp, null, dst, paint);
        }
    }

    /** A group of parts (clipping to itself where asked). */
    static final class Group extends FrameLayout {
        int[] count;

        Group(Context c, boolean clip) {
            super(c);
            setClipChildren(clip);
            setClipToPadding(clip);
        }

        @Override public void requestLayout() {
            if (count != null) count[0]++;
            super.requestLayout();
        }
    }

    private final Parts parts;
    private final Host host;
    private final View board;
    private final boolean light;
    private final float k, ox, oy;
    private final Group pop, scoreGroup, tabGroup, plateGroup, plateInner;
    private Sprite bg, clock, homeCrest, awayCrest, homeName, awayName, boxBg, homeOld, homeNew, dash, awayOld, awayNew, flash, tab;
    private Sprite plate, photo, plName, plAssist;
    private ValueAnimator anim;
    private boolean over, goneSaid, backSaid, backing;
    private float boardFrom = 1f;
    private int clockShown = -1;
    private final char[] clockChars = new char[8];
    private Canvas clockCanvas;
    /** The bar's rect on the screen and the board's (the hand-back's two ends), and the moving rect between them. */
    private final RectF from = new RectF(), to = new RectF();
    private float now;

    /**
     * The pop-up for a screen w x h (its parts drawn for it: make with k = min(w / 1920, h / 1080)), the board view it
     * takes the place of and hands back to (null: none).
     */
    GoalPop(Context c, Parts parts, int w, int h, View board, Host host) {
        super(c);
        this.parts = parts;
        this.host = host;
        this.board = board;
        this.light = parts.d.light;
        k = parts.k;
        ox = (w - 1920f * k) / 2f;
        oy = (h - 1080f * k) / 2f;
        setClipChildren(false);
        setFocusable(false);
        setClickable(false);
        pop = new Group(c, false);
        RectF b = parts.box;
        addView(pop, place(b, 0f, 0f));
        pop.setPivotX(0f);
        pop.setPivotY(0f);
        // under the bar: the scorer's plate and the strap's own line slide out from behind it
        plateGroup = new Group(c, true);
        plateInner = new Group(c, false);
        if (parts.plateClip != null) {
            pop.addView(plateGroup, place(parts.plateClip, b.left, b.top));
            plateGroup.addView(plateInner, new LayoutParams(-1, -1));
            plate = sprite(c, plateInner, parts.plate, parts.plateClip.left, parts.plateClip.top);
            photo = sprite(c, plateInner, parts.photo, parts.plateClip.left, parts.plateClip.top);
            plName = sprite(c, plateInner, parts.plName, parts.plateClip.left, parts.plateClip.top);
            plAssist = sprite(c, plateInner, parts.plAssist, parts.plateClip.left, parts.plateClip.top);
        }
        tabGroup = new Group(c, true);
        if (parts.tab != null) {
            pop.addView(tabGroup, place(parts.tabClip, b.left, b.top));
            tab = sprite(c, tabGroup, parts.tab, parts.tabClip.left, parts.tabClip.top);
        }
        bg = sprite(c, pop, parts.bg, b.left, b.top);
        bg.setPivotX(parts.bg.bmp.getWidth() / 2f);
        bg.setPivotY(parts.bg.bmp.getHeight() / 2f);
        clock = sprite(c, pop, parts.clock, b.left, b.top);
        homeName = sprite(c, pop, parts.homeName, b.left, b.top);
        awayName = sprite(c, pop, parts.awayName, b.left, b.top);
        scoreGroup = new Group(c, true);
        pop.addView(scoreGroup, place(parts.scoreBox, b.left, b.top));
        boxBg = sprite(c, scoreGroup, parts.boxBg, parts.scoreBox.left, parts.scoreBox.top);
        flash = sprite(c, scoreGroup, parts.flash, parts.scoreBox.left, parts.scoreBox.top);
        homeOld = sprite(c, scoreGroup, parts.homeOld, parts.scoreBox.left, parts.scoreBox.top);
        homeNew = parts.homeNew == parts.homeOld ? null : sprite(c, scoreGroup, parts.homeNew, parts.scoreBox.left, parts.scoreBox.top);
        dash = sprite(c, scoreGroup, parts.dash, parts.scoreBox.left, parts.scoreBox.top);
        awayOld = sprite(c, scoreGroup, parts.awayOld, parts.scoreBox.left, parts.scoreBox.top);
        awayNew = parts.awayNew == parts.awayOld ? null : sprite(c, scoreGroup, parts.awayNew, parts.scoreBox.left, parts.scoreBox.top);
        scoreGroup.setPivotX(parts.scoreBox.width() * k / 2f);
        scoreGroup.setPivotY(parts.scoreBox.height() * k / 2f);
        homeCrest = sprite(c, pop, parts.homeCrest, b.left, b.top);
        awayCrest = sprite(c, pop, parts.awayCrest, b.left, b.top);
        for (View v : new View[]{homeCrest, awayCrest}) {
            if (v == null) continue;
            v.setPivotX(v.getLayoutParams().width / 2f);
            v.setPivotY(v.getLayoutParams().height / 2f);
        }
        if (clock != null) clockCanvas = new Canvas(clock.bmp);
        count(this);
        from.set(ox + parts.bar.left * k, oy + parts.bar.top * k, ox + parts.bar.right * k, oy + parts.bar.bottom * k);
        if (board != null) boardFrom = board.getVisibility() == VISIBLE ? board.getAlpha() : 0f;
        frame(0f);
    }

    /** The layout params for a stage rect r inside a group whose stage origin is (gx, gy) (the root: the screen's fit). */
    private LayoutParams place(RectF r, float gx, float gy) {
        boolean root = gx == 0f && gy == 0f;
        int l = Math.round((r.left - gx) * k + (root ? ox : 0f)), t = Math.round((r.top - gy) * k + (root ? oy : 0f));
        LayoutParams lp = new LayoutParams(Math.max(1, Math.round(r.width() * k)), Math.max(1, Math.round(r.height() * k)));
        lp.leftMargin = l;
        lp.topMargin = t;
        return lp;
    }

    private Sprite sprite(Context c, FrameLayout in, Part part, float gx, float gy) {
        if (part == null) return null;
        Sprite s = new Sprite(c);
        s.bmp = part.bmp;
        LayoutParams lp = place(part.at, gx, gy);
        // its picture's own size: drawn one to one
        lp.width = part.bmp.getWidth();
        lp.height = part.bmp.getHeight();
        in.addView(s, lp);
        return s;
    }

    private void count(View v) {
        if (v instanceof Sprite) ((Sprite) v).count = layouts;
        if (v instanceof Group) ((Group) v).count = layouts;
        if (v instanceof FrameLayout) for (int i = 0; i < ((FrameLayout) v).getChildCount(); i++) count(((FrameLayout) v).getChildAt(i));
    }

    @Override public void requestLayout() {
        if (layouts != null) layouts[0]++;
        super.requestLayout();
    }

    /** Started: the sound, then each frame on the clock (a ValueAnimator: the system's animation scale applies). */
    void start() {
        if (anim != null || over) return;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.round(END * 1000f));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(v -> frame(v.getAnimatedFraction() * END));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator x) {
                if (cancelled || over) return;
                frame(END);
                finish();
            }
        });
        anim = a;
        layers(true);
        a.start();
    }

    /** Where it is on its timeline (seconds). */
    float time() {
        return now;
    }

    boolean isOver() {
        return over;
    }

    /** Whether the board is being handed back now (it moves the board itself then). */
    boolean handingBack() {
        return backing && !over;
    }

    /** Taken down now, without its ending: the board as it was left (its own alpha, size and place back). */
    void stop() {
        if (over) return;
        over = true;
        if (anim != null) anim.cancel();
        layers(false);
        if (board != null && (goneSaid || backSaid)) {
            board.setAlpha(1f);
            board.setScaleX(1f);
            board.setScaleY(1f);
            board.setPivotX(board.getWidth() / 2f);
            board.setPivotY(board.getHeight() / 2f);
        }
    }

    private void finish() {
        if (over) return;
        over = true;
        layers(false);
        if (host != null) host.done(this);
    }

    private void layers(boolean on) {
        int type = on ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        pop.setLayerType(type, null);
        if (parts.plateClip != null) plateInner.setLayerType(type, null);
    }

    private static void set(View v, float tx, float ty, float sx, float sy, float a) {
        if (v == null) return;
        v.setTranslationX(tx);
        v.setTranslationY(ty);
        v.setScaleX(sx);
        v.setScaleY(sy);
        v.setAlpha(a);
    }

    /** Everything as it is t seconds in: translation, scale and alpha only (the clock's words once a second). */
    void frame(float t) {
        now = t;
        float L = light ? LIGHT : 1f;
        // the board lifts away as the bar opens
        if (board != null && !backSaid) {
            if (t < BOARD_OUT1) board.setAlpha(boardFrom * (1f - fosi(prog(t, BOARD_OUT0, BOARD_OUT1))));
            else if (!goneSaid) {
                goneSaid = true;
                board.setAlpha(0f);
                if (host != null) host.boardGone();
            }
        }
        float partsOut = foli(prog(t, PARTS_OUT0, PARTS_OUT1));
        // the bar opens out from its middle
        float o = fosi(prog(t, OPEN0, OPEN1));
        set(bg, 0f, 0f, lerp(1f - 0.88f * L, 1f, o), 1f, prog(t, OPEN0, OPEN0 + 0.1f));
        // the score box grows, then bumps as the digit ticks
        float g = fosi(prog(t, BOX0, BOX1));
        float bump = t < BUMP_PEAK ? fosi(prog(t, BUMP0, BUMP_PEAK)) : 1f - spring(prog(t, BUMP_PEAK, BUMP1));
        float bs = 1f + (BUMP - 1f) * L * bump;
        set(scoreGroup, 0f, 0f, bs, lerp(1f - L, 1f, g) * bs, prog(t, BOX0, BOX0 + 0.1f));
        // the crests on a spring, no overshoot
        float cs = spring(prog(t, CREST0, CREST1)), ca = prog(t, CREST0, CREST0 + 0.12f);
        set(homeCrest, 0f, 0f, lerp(1f - 0.4f * L, 1f, cs), lerp(1f - 0.4f * L, 1f, cs), ca);
        set(awayCrest, 0f, 0f, lerp(1f - 0.4f * L, 1f, cs), lerp(1f - 0.4f * L, 1f, cs), ca);
        // the names slide out from the box and fade in; out again before the morph
        float n = fosi(prog(t, NAMES0, NAMES1)), slide = 26f * k * L;
        set(homeName, slide * (1f - n) + slide * partsOut, 0f, 1f, 1f, n * (1f - partsOut));
        set(awayName, -slide * (1f - n) - slide * partsOut, 0f, 1f, 1f, n * (1f - partsOut));
        set(clock, 0f, 0f, 1f, 1f, n * (1f - partsOut));
        tickClock(t);
        // the tab rises from behind the bar (the strap's line drops from under it); the strap's line steps back for a home plate
        if (tab != null) {
            float th = tab.getLayoutParams().height, r = fosi(prog(t, TAB0, TAB1));
            boolean below = !"classic".equals(parts.d.style);
            float back = below && parts.d.side == 1 && parts.plateClip != null ? foli(prog(t, BRAND_AWAY0, BRAND_AWAY1)) : 0f;
            float hidden = Math.max(1f - r, Math.max(back, partsOut));
            float dist = th * (light ? LIGHT : 1f);
            set(tab, 0f, (below ? -dist : dist) * hidden, 1f, 1f, light ? 1f - hidden : (hidden >= 1f ? 0f : 1f));
        }
        // the tick: the old digit up and out (ease-in), the new one up from below on a spring, a flash of the kit colour
        float d = scoreGroup.getLayoutParams().height * 0.8f * L;
        Sprite old = parts.d.side == 1 ? homeOld : parts.d.side == 2 ? awayOld : null;
        Sprite nu = parts.d.side == 1 ? homeNew : parts.d.side == 2 ? awayNew : null;
        if (old != null && nu != null) {
            float out = foli(prog(t, TICK_OUT0, TICK_OUT1)), in = spring(prog(t, TICK_IN0, TICK_IN1));
            set(old, 0f, -d * out, 1f, 1f, 1f - out);
            set(nu, 0f, d * (1f - in), 1f, 1f, t < TICK_IN0 ? 0f : prog(t, TICK_IN0, TICK_IN0 + 0.12f));
        }
        if (flash != null) {
            float f = t < FLASH_PEAK ? fosi(prog(t, FLASH0, FLASH_PEAK)) : 1f - fosi(prog(t, FLASH_PEAK, FLASH1));
            flash.setAlpha(0.55f * f);
        }
        // the scorer's plate out from under the bar, its photo, name and assist in turn; back under it before the morph
        if (parts.plateClip != null) {
            float ph = plateGroup.getLayoutParams().height;
            float in = fosi(prog(t, PLATE0, PLATE1)), back = foli(prog(t, PLATE_BACK0, PLATE_BACK1));
            float hidden = Math.max(1f - in, back);
            set(plateInner, 0f, -ph * L * hidden, 1f, 1f, t < PLATE0 ? 0f : light ? 1f - hidden : (hidden >= 1f ? 0f : 1f));
            float step = 14f * k * L, dir = parts.d.side == 1 ? -1f : 1f;
            float p1 = fosi(prog(t, PHOTO0, PHOTO0 + PART)), p2 = fosi(prog(t, NAME0, NAME0 + PART)), p3 = fosi(prog(t, ASSIST0, ASSIST0 + PART));
            set(photo, dir * step * (1f - p1), 0f, 1f, 1f, p1);
            set(plName, dir * step * (1f - p2), 0f, 1f, 1f, p2);
            set(plAssist, dir * step * (1f - p3), 0f, 1f, 1f, p3);
        }
        handBack(t);
    }

    /** The clock's words (mm:ss) for the second shown, drawn again into its own picture only when it changes. */
    private void tickClock(float t) {
        if (clock == null || parts.clockPaint == null) return;
        int secs = parts.d.clockSecs + (int) t;
        if (secs == clockShown) return;
        clockShown = secs;
        int m = secs / 60, s = secs % 60, n = 0;
        if (m >= 100) clockChars[n++] = (char) ('0' + m / 100 % 10);
        clockChars[n++] = (char) ('0' + m / 10 % 10);
        clockChars[n++] = (char) ('0' + m % 10);
        clockChars[n++] = ':';
        clockChars[n++] = (char) ('0' + s / 10);
        clockChars[n++] = (char) ('0' + s % 10);
        clock.bmp.eraseColor(Color.TRANSPARENT);
        clockCanvas.drawText(clockChars, 0, n, parts.clockX, parts.clockY, parts.clockPaint);
        clock.invalidate();
    }

    /**
     * The hand-back, t seconds in: the bar's rect moving along a gentle curve and shrinking into the board's (FastOutSlowIn),
     * the pop-up mapped onto it and fading at the very end, the board mapped onto the same rect and fading in on it (its
     * alpha only rising), the board's last of the move its own.
     */
    private void handBack(float t) {
        if (t < MORPH0) {
            set(pop, 0f, 0f, 1f, 1f, 1f);
            return;
        }
        if (!backSaid) {
            backSaid = true;
            backing = true;
            boolean comes = host != null && host.boardBack();
            if (!comes) backingBoard = false;
            if (host != null) host.boardAt(to);
            if (to.width() <= 0f || to.height() <= 0f) to.set(from.left, from.top - from.height() * 4f, from.right, from.top - from.height() * 3f);
            if (backingBoard && board != null) {
                board.setPivotX(0f);
                board.setPivotY(0f);
            }
        }
        morph(t, from, to, light, at);
        float w = at.width(), h = at.height(), l = at.left, tp = at.top;
        // the pop-up: its bar onto the rect (pivot at its origin, the bar's own offset in it scaled)
        float sx = w / from.width(), sy = h / from.height();
        float gx = ((LayoutParams) pop.getLayoutParams()).leftMargin, gy = ((LayoutParams) pop.getLayoutParams()).topMargin;
        float bx = from.left - gx, by = from.top - gy;
        set(pop, l - gx - bx * sx, tp - gy - by * sy, sx, sy, popAlphaAt(t));
        if (backingBoard && board != null) {
            float bw = Math.max(1f, board.getWidth()), bh = Math.max(1f, board.getHeight());
            set(board, l - board.getLeft(), tp - board.getTop(), w / bw, h / bh, boardAlphaAt(t));
        }
        if (t >= END && backingBoard && board != null) {
            // where it sits, exactly, at its own size
            board.setScaleX(1f);
            board.setScaleY(1f);
            board.setAlpha(1f);
            board.setTranslationX(to.left - board.getLeft());
            board.setTranslationY(to.top - board.getTop());
            board.setPivotX(board.getWidth() / 2f);
            board.setPivotY(board.getHeight() / 2f);
        }
    }

    private boolean backingBoard = true;
    private final RectF at = new RectF();

    /**
     * Pure: the moving rect t seconds in, from the bar's rect to the board's (FastOutSlowIn over MORPH0 to MORPH1): its size
     * between the two, its centre on a quadratic curve whose middle is pulled towards the board's height first (less of it
     * with lighter motion). Into out; nothing made.
     */
    static void morph(float t, RectF from, RectF to, boolean light, RectF out) {
        float m = fosi(prog(t, MORPH0, MORPH1));
        float w = lerp(from.width(), to.width(), m), h = lerp(from.height(), to.height(), m);
        float c0x = from.centerX(), c0y = from.centerY(), c1x = to.centerX(), c1y = to.centerY();
        float bend = light ? LIGHT : 1f;
        float kx = lerp((c0x + c1x) / 2f, c0x + (c1x - c0x) * 0.25f, bend), ky = lerp((c0y + c1y) / 2f, c1y + (c0y - c1y) * 0.3f, bend);
        float u = 1f - m;
        float cx = u * u * c0x + 2f * u * m * kx + m * m * c1x, cy = u * u * c0y + 2f * u * m * ky + m * m * c1y;
        out.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    /** The scoring side's digit before the goal and after it (null: no tick), for the tests. */
    View oldDigit() {
        return parts.d.side == 1 ? homeOld : parts.d.side == 2 ? awayOld : null;
    }

    View newDigit() {
        return parts.d.side == 1 ? homeNew : parts.d.side == 2 ? awayNew : null;
    }

    View plateView() {
        return parts.plateClip == null ? null : plateInner;
    }

    Parts parts() {
        return parts;
    }

    /** The pop-up's whole on the screen now, after its moves (for the tests and the frames): visible enough to count. */
    float popAlpha() {
        return over ? 0f : pop.getAlpha();
    }
}
