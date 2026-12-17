package com.gathin.tvhomephone.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * The new Home's drawn pieces, after the family's reference picture: its deep dark ground, the graphite surfaces, the
 * soft violet accent, the score rings, the carousel's page dots, the thin progress bars, the round profile avatar and
 * the two bar icons Icons doesn't draw (the guide and My list's bookmark).
 */
final class Graphite {
    private Graphite() {}

    /** The accent, and the surfaces from light to deep. */
    static final int VIOLET = 0xFF9B8CFF, VIOLET_DEEP = 0xFF6C5CE7;
    static final int CARD_TOP = 0xFF43444F, CARD_BOTTOM = 0xFF383944, BAR_TOP = 0xFF3D3E48, BAR_BOTTOM = 0xFF30313A;
    static final int GROUND_TOP = 0xFF29273A, GROUND_MID = 0xFF1E1E28, GROUND_FOOT = 0xFF17171D;
    static final int TEXT = 0xFFFFFFFF, SOFT = 0xDEFFFFFF, MUTED = 0xA6FFFFFF, LABEL = 0x8CFFFFFF, TRACK = 0x2EFFFFFF;
    /** A score's ring: green from 70%, amber from 50%, red under. */
    static final int GOOD = 0xFF4ADE80, FAIR = 0xFFFFC14D, POOR = 0xFFFF5A6A;

    static int dp(Context c, float v) {
        return Art.dp(c, v);
    }

    /** The page's ground: a deep graphite with a violet tinge at the top, and a faint violet glow at the top left. */
    static Drawable ground() {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{GROUND_TOP, GROUND_MID, GROUND_FOOT});
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0x339B8CFF, 0x00000000});
        glow.setGradientCenter(0.15f, 0.05f);
        glow.setGradientRadius(900f);
        GradientDrawable teal = new GradientDrawable();
        teal.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        teal.setColors(new int[]{0x1A3DDCB0, 0x00000000});
        teal.setGradientCenter(0.95f, 0.55f);
        teal.setGradientRadius(800f);
        return new LayerDrawable(new Drawable[]{base, glow, teal});
    }

    /** A graphite surface (the Live now cards, the note), lit a little at its top edge. */
    static GradientDrawable surface(Context c, float radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{CARD_TOP, CARD_BOTTOM});
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(Math.max(1, dp(c, 0.6f)), 0x1FFFFFFF);
        return d;
    }

    /** The bottom bar's surface. */
    static GradientDrawable bar(Context c) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BAR_TOP, BAR_BOTTOM});
        d.setCornerRadius(dp(c, 24));
        d.setStroke(Math.max(1, dp(c, 0.6f)), 0x1FFFFFFF);
        return d;
    }

    /** A small dark pill with a hairline edge: the spotlight's age rating, HD, 4K. */
    static GradientDrawable pill(Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x59000000);
        d.setCornerRadius(dp(c, 7));
        d.setStroke(Math.max(1, dp(c, 1)), 0x2EFFFFFF);
        return d;
    }

    /** The spotlight card's violet rim, shown on the card in the middle. */
    static GradientDrawable rim(Context c, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0);
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(dp(c, 2.5f), VIOLET);
        return d;
    }

    /** Pure: a score's ring colour. */
    static int ringColour(int percent) {
        return percent >= 70 ? GOOD : percent >= 50 ? FAIR : POOR;
    }

    // ---- the score ring -----------------------------------------------------------------------------------------

    /** A score out of 100 as a ring round its number ("78%"), on a dark disc. */
    static final class Ring extends Drawable {
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG),
                arc = new Paint(Paint.ANTI_ALIAS_FLAG), big = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final int size;
        private int percent;

        Ring(Context c, int sizeDp) {
            size = dp(c, sizeDp);
            disc.setColor(0x8C14141C);
            track.setStyle(Paint.Style.STROKE);
            track.setColor(TRACK);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            Typeface t = Type.interSemi(c);
            big.setTypeface(t);
            big.setColor(TEXT);
            big.setTextAlign(Paint.Align.LEFT);
            small.setTypeface(t);
            small.setColor(0xCCFFFFFF);
        }

        void set(int percent) {
            this.percent = Math.max(0, Math.min(100, percent));
            arc.setColor(ringColour(this.percent));
            invalidateSelf();
        }

        @Override public int getIntrinsicWidth() {
            return size;
        }

        @Override public int getIntrinsicHeight() {
            return size;
        }

        @Override public void draw(@NonNull Canvas cv) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()), cx = b.exactCenterX(), cy = b.exactCenterY();
            float stroke = s * 0.075f, r = s / 2f - stroke;
            cv.drawCircle(cx, cy, s / 2f, disc);
            track.setStrokeWidth(stroke);
            arc.setStrokeWidth(stroke);
            cv.drawCircle(cx, cy, r, track);
            box.set(cx - r, cy - r, cx + r, cy + r);
            cv.drawArc(box, -90, 360f * percent / 100f, false, arc);
            String n = String.valueOf(percent);
            big.setTextSize(s * 0.3f);
            small.setTextSize(s * 0.17f);
            float wn = big.measureText(n), wp = small.measureText("%"), x = cx - (wn + wp) / 2f;
            float base = cy - (big.descent() + big.ascent()) / 2f;
            cv.drawText(n, x, base, big);
            cv.drawText("%", x + wn + s * 0.01f, base, small);
        }

        @Override public void setAlpha(int a) {
            disc.setAlpha(a);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            arc.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // ---- the carousel's page dots ---------------------------------------------------------------------------------

    /** The spotlight's page dots: one a card, the one shown a wider violet bar, sliding with the swipe. */
    static final class Dots extends View {
        private final Paint off = new Paint(Paint.ANTI_ALIAS_FLAG), on = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float dot, wide, gap;
        private int count;
        private float at;
        /** Each dot's width this frame (kept, so drawing makes nothing). */
        private float[] widths = new float[0];

        Dots(Context c) {
            super(c);
            off.setColor(0x40FFFFFF);
            on.setColor(VIOLET);
            dot = dp(c, 6);
            wide = dp(c, 20);
            gap = dp(c, 6);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** How many cards, and where the carousel is (a card's index, fractional while it slides). */
        void set(int count, float at) {
            if (count == this.count && Math.abs(at - this.at) < 0.001f) return;
            this.count = count;
            this.at = at;
            if (widths.length < count) widths = new float[count];
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(View.MeasureSpec.getSize(w), Math.round(dot));
        }

        @Override protected void onDraw(@NonNull Canvas cv) {
            if (count < 2) return;
            // Each dot's width eases between dot and wide by how near the carousel is to it (the last wraps to the first).
            float[] w = widths;
            float total = 0;
            for (int i = 0; i < count; i++) {
                float d = Math.abs(i - at);
                d = Math.min(d, count - d);
                float k = Math.max(0f, 1f - d);
                w[i] = dot + (wide - dot) * k;
                total += w[i];
            }
            total += gap * (count - 1);
            float x = (getWidth() - total) / 2f;
            for (int i = 0; i < count; i++) {
                float d = Math.abs(i - at);
                d = Math.min(d, count - d);
                r.set(x, 0, x + w[i], dot);
                Paint p = d < 0.5f ? on : off;
                cv.drawRoundRect(r, dot / 2f, dot / 2f, p);
                x += w[i] + gap;
            }
        }
    }

    // ---- a thin progress bar ----------------------------------------------------------------------------------------

    /** A thin bar: a faint track and how far in, in violet. Square ends at a card's foot, round ones elsewhere. */
    static final class Progress extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final boolean round;
        private float value = -1;

        Progress(Context c, boolean round) {
            super(c);
            this.round = round;
            track.setColor(0x26FFFFFF);
            fill.setColor(VIOLET);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** 0 to 1; below 0 hides it. */
        void set(float v) {
            value = v;
            setVisibility(v < 0 ? GONE : VISIBLE);
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas cv) {
            float h = getHeight(), w = getWidth(), rad = round ? h / 2f : 0;
            r.set(0, 0, w, h);
            cv.drawRoundRect(r, rad, rad, track);
            r.set(0, 0, w * Math.max(0f, Math.min(1f, value)), h);
            cv.drawRoundRect(r, rad, rad, fill);
        }
    }

    /** The reference's short line of how far in: a dim track, the part watched in white, a dot where it was left. */
    static final class Line extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), done = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float progress;

        Line(Context c) {
            super(c);
            track.setColor(0x4DFFFFFF);
            done.setColor(TEXT);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas cv) {
            float h = getHeight(), w = getWidth(), lh = Math.max(2f, h * 0.3f), dot = h / 2f;
            float y = h / 2f, x0 = dot, x1 = w - dot;
            r.set(x0, y - lh / 2f, x1, y + lh / 2f);
            cv.drawRoundRect(r, lh / 2f, lh / 2f, track);
            float x = x0 + (x1 - x0) * progress;
            r.set(x0, y - lh / 2f, Math.max(x0 + lh, x), y + lh / 2f);
            cv.drawRoundRect(r, lh / 2f, lh / 2f, done);
            cv.drawCircle(x, y, dot, done);
        }
    }

    // ---- glyphs -----------------------------------------------------------------------------------------------------

    /** The profile's round avatar: a soft violet disc with a person in it and a faint ring. */
    static final class Avatar extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path body = new Path();

        Avatar() {
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(0x40FFFFFF);
        }

        private android.graphics.Shader fill;

        @Override protected void onBoundsChange(@NonNull Rect b) {
            fill = b.isEmpty() ? null : new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, 0xFFC7C1FF, VIOLET_DEEP,
                    android.graphics.Shader.TileMode.CLAMP);
        }

        @Override public void draw(@NonNull Canvas cv) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()), cx = b.exactCenterX(), cy = b.exactCenterY();
            paint.setShader(fill);
            cv.drawCircle(cx, cy, s / 2f, paint);
            paint.setShader(null);
            paint.setColor(0xE6FFFFFF);
            float u = s / 24f * 0.62f, ox = cx - 12 * u, oy = cy - 12 * u;
            cv.drawCircle(ox + 12 * u, oy + 9 * u, 4.2f * u, paint);
            body.reset();
            body.moveTo(ox + 4 * u, oy + 21 * u);
            body.cubicTo(ox + 5 * u, oy + 16.5f * u, ox + 8.5f * u, oy + 14.5f * u, ox + 12 * u, oy + 14.5f * u);
            body.cubicTo(ox + 15.5f * u, oy + 14.5f * u, ox + 19 * u, oy + 16.5f * u, ox + 20 * u, oy + 21 * u);
            body.close();
            cv.drawPath(body, paint);
            ring.setStrokeWidth(s * 0.045f);
            cv.drawCircle(cx, cy, s / 2f - s * 0.0225f, ring);
        }

        @Override public void setAlpha(int a) {
            paint.setAlpha(a);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The bar's two icons Icons doesn't have: the guide (a window with a top band and a split) and My list's bookmark. */
    static final class Glyph extends Drawable {
        static final int GUIDE = 0, BOOKMARK = 1;
        private final int kind, size;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path p = new Path();
        private final RectF r = new RectF();

        Glyph(Context c, int kind, int colour) {
            this.kind = kind;
            size = dp(c, 24);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(colour);
        }

        void setColour(int colour) {
            stroke.setColor(colour);
            invalidateSelf();
        }

        @Override public int getIntrinsicWidth() {
            return size;
        }

        @Override public int getIntrinsicHeight() {
            return size;
        }

        @Override public void draw(@NonNull Canvas cv) {
            Rect b = getBounds();
            float u = Math.min(b.width(), b.height()) / 24f;
            int save = cv.save();
            cv.translate(b.exactCenterX() - 12 * u, b.exactCenterY() - 12 * u);
            cv.scale(u, u);
            stroke.setStrokeWidth(1.8f);
            p.reset();
            if (kind == GUIDE) {
                r.set(3.5f, 4.5f, 20.5f, 19.5f);
                cv.drawRoundRect(r, 2.8f, 2.8f, stroke);
                p.moveTo(3.5f, 9.2f);
                p.lineTo(20.5f, 9.2f);
                p.moveTo(9.6f, 9.2f);
                p.lineTo(9.6f, 19.5f);
            } else {
                p.moveTo(6.5f, 4f);
                p.lineTo(17.5f, 4f);
                p.lineTo(17.5f, 20.2f);
                p.lineTo(12f, 16.4f);
                p.lineTo(6.5f, 20.2f);
                p.close();
            }
            cv.drawPath(p, stroke);
            cv.restoreToCount(save);
        }

        @Override public void setAlpha(int a) {
            stroke.setAlpha(a);
        }

        @Override public void setColorFilter(ColorFilter cf) {
            stroke.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
