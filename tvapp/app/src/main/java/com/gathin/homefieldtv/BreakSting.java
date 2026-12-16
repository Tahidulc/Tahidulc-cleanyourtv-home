package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * The break programme's branded transition (BreakProgramme), full screen, drawn only between the programme's other
 * things, never over YouTube's player: the competition's two shades sweep across on a slant, the Homefield mark comes
 * up with the words (HIGHLIGHTS, THE STATS, BACK TO THE MATCH), a light band runs through, and it sweeps away to black
 * for what follows (the hand-back's stays, the programme's layer fading from it to the channel). A swish as it comes in
 * (with the scoreboard's Swishes on: BreakProgramme plays it). Drawn in the mock-up's 1920 x 1080 design space, scaled to
 * the screen; nothing made while it draws.
 */
final class BreakSting extends View {
    /** Which: into the highlights, into the stats, into more highlights, between two clips, the hand-back. */
    static final int OPEN = 0, TO_STATS = 1, TO_CLIPS = 2, GAP = 3, HAND_BACK = 4;
    static final float W = 1920f, H = 1080f;
    /** The sweep in, the words' arrival, the sweep out (ms). */
    static final long IN_MS = 450L, WORDS_MS = 450L, OUT_MS = 480L;

    private int kind = OPEN;
    private long startAt, ms;
    private String eyebrow = "", title = "", sub = "";
    /** The hand-back: when the programme is back (wall clock), for its count; -1 not known. */
    private long backAt = -1;
    private int light = 0xFF1F4BD8, dark = 0xFF0B1E66;
    private boolean running;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), band = new Paint(Paint.ANTI_ALIAS_FLAG),
            amber = new Paint(Paint.ANTI_ALIAS_FLAG), markInk = new Paint(Paint.ANTI_ALIAS_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titleP = new TextPaint(Paint.ANTI_ALIAS_FLAG), eyebrowP = new TextPaint(Paint.ANTI_ALIAS_FLAG),
            subP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    /** The filled ground (made for the shades) and the light band's (one, moved along). */
    private Shader ground;
    private final Shader bandShader = new LinearGradient(-160f, 0, 160f, 0,
            new int[]{0x00FFFFFF, 0x2EFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
    private final Matrix bandAt = new Matrix();

    BreakSting(Context c) {
        super(c);
        setWillNotDraw(false);
        amber.setColor(Look07.AMBER);
        markInk.setColor(Look07.AMBER_INK);
        Typeface heavy = BoardPrefs.outfit(c, 800);
        titleP.setTypeface(heavy);
        titleP.setTextSize(104f);
        titleP.setColor(0xFFFFFFFF);
        titleP.setLetterSpacing(0.01f);
        eyebrowP.setTypeface(Type.face(Type.SEMIBOLD));
        eyebrowP.setTextSize(22f);
        eyebrowP.setLetterSpacing(0.24f);
        eyebrowP.setColor(0xD9FFFFFF);
        subP.setTypeface(Type.face(Type.MEDIUM));
        subP.setTextSize(30f);
        subP.setColor(0xCCFFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3f);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    /** The competition's shades {light, dark}. */
    void colours(int[] shades) {
        if (shades == null || shades.length < 2) return;
        light = shades[0] | 0xFF000000;
        dark = shades[1] | 0xFF000000;
        ground = null;
    }

    /** One sting now, ms long: its words (the eyebrow above, the title, the line under); backAt for the hand-back's count. */
    void play(int kind, String eyebrow, String title, String sub, long ms, long backAt) {
        this.kind = kind;
        this.eyebrow = eyebrow == null ? "" : eyebrow.toUpperCase(Locale.UK);
        this.title = title == null ? "" : title;
        this.sub = sub == null ? "" : sub;
        this.ms = Math.max(OUT_MS + IN_MS, ms);
        this.backAt = backAt;
        startAt = SystemClock.uptimeMillis();
        running = true;
        invalidate();
    }

    /** The hand-back counting down to a new return (the wall clock; -1 not known): it holds until the layer goes. */
    void backAt(long backAt) {
        this.backAt = backAt;
        invalidate();
    }

    /** Still moving (its sweep out not done). */
    boolean running() {
        return running && SystemClock.uptimeMillis() - startAt < ms;
    }

    void stop() {
        running = false;
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (!running) return;
        long t = SystemClock.uptimeMillis() - startAt;
        draw(c, getWidth(), getHeight(), Math.min(t, ms), BreakProgramme.wall.getAsLong());
        if (t < ms) postInvalidateOnAnimation();
        // the hand-back held: its count, a few times a second (nothing else moves)
        else if (kind == HAND_BACK && backAt > 0) postInvalidateDelayed(250L);
    }

    /** The sting at t ms into it on a w x h canvas (now: the wall clock, for the hand-back's count). Previews draw it too. */
    void draw(Canvas c, float w, float h, long t, long now) {
        float s = Math.min(w / W, h / H);
        c.save();
        c.translate((w - W * s) / 2f, (h - H * s) / 2f);
        c.scale(s, s);
        boolean gap = kind == GAP;
        long in = gap ? 320L : IN_MS, out = gap ? 360L : OUT_MS;
        float pin = ease(t / (float) in);
        float pout = kind == HAND_BACK ? 0f : ease((t - (ms - out)) / (float) out);
        // the two shades sweep in on a slant from the left: the light one leading, the dark one filling behind it
        float slant = 260f;
        float lead = -slant + pin * (W + 2 * slant);
        slanted(c, -slant * 2, lead, slant, light);
        slanted(c, -slant * 2, lead - 120f, slant, dark);
        if (pin >= 1f) {
            if (ground == null) ground = new LinearGradient(0, 0, W, H, dark, mix(dark, light, 0.35f), Shader.TileMode.CLAMP);
            fill.setShader(ground);
            c.drawRect(0, 0, W, H, fill);
            fill.setShader(null);
        }
        // a light band through it
        float bt = (t - in * 0.6f) / (gap ? 700f : 1100f);
        if (bt > 0f && bt < 1f) {
            float x = -400f + bt * (W + 800f);
            bandAt.setTranslate(x, 0);
            bandShader.setLocalMatrix(bandAt);
            band.setShader(bandShader);
            path.reset();
            path.moveTo(x - 160f + slant / 2f, 0);
            path.lineTo(x + 160f + slant / 2f, 0);
            path.lineTo(x + 160f - slant / 2f, H);
            path.lineTo(x - 160f - slant / 2f, H);
            path.close();
            c.drawPath(path, band);
            band.setShader(null);
        }
        // the mark and the words
        float pw = ease((t - in * 0.7f) / (float) WORDS_MS);
        if (pw > 0f) {
            int a = Math.round(255 * pw * (1f - pout));
            words(c, pw, a, gap ? 0.78f : 1f, now);
        }
        // away to black for what follows (the hand-back stays: its layer fades to the channel)
        if (pout > 0f) {
            float edge = -slant + pout * (W + 2 * slant);
            slanted(c, -slant * 2, edge, slant, 0xFF000000);
            if (pout >= 1f) c.drawColor(0xFF000000);
        }
        c.restore();
    }

    /** The mark over the words, at a share of their full size (the gap's smaller), alpha a; now for the hand-back's count. */
    private void words(Canvas c, float p, int a, float size, long now) {
        float cy = H / 2f - (sub.isEmpty() ? 0f : 20f);
        float markS = 120f * size * (0.7f + 0.3f * p);
        float my = cy - 172f * size - markS / 2f;
        amber.setAlpha(a);
        markInk.setAlpha(a);
        Dark.mark(c, W / 2f - markS / 2f, my, markS, amber, markInk);
        amber.setAlpha(255);
        markInk.setAlpha(255);
        float dy = (1f - p) * 34f;
        if (!eyebrow.isEmpty()) {
            eyebrowP.setAlpha(Math.round(a * 0.85f));
            float ew = eyebrowP.measureText(eyebrow);
            c.drawText(eyebrow, W / 2f - ew / 2f, cy - 62f * size + dy, eyebrowP);
            line.setColor(light);
            line.setAlpha(a);
            c.drawLine(W / 2f - ew / 2f - 64f, cy - 70f * size + dy, W / 2f - ew / 2f - 24f, cy - 70f * size + dy, line);
            c.drawLine(W / 2f + ew / 2f + 24f, cy - 70f * size + dy, W / 2f + ew / 2f + 64f, cy - 70f * size + dy, line);
        }
        titleP.setTextSize(104f * size);
        titleP.setAlpha(a);
        String tt = TextUtils.ellipsize(title, titleP, W - 240f, TextUtils.TruncateAt.END).toString();
        float tw = titleP.measureText(tt);
        c.drawText(tt, W / 2f - tw / 2f, cy + 38f * size + dy, titleP);
        String line2 = sub;
        if (kind == HAND_BACK && backAt > 0) {
            long left = (backAt - now + 999) / 1000;
            if (left >= 3) line2 = (sub.isEmpty() ? "" : sub + "  ·  ") + "back in " + left;
        }
        if (!line2.isEmpty()) {
            subP.setAlpha(Math.round(a * 0.85f));
            String st = TextUtils.ellipsize(line2, subP, W - 300f, TextUtils.TruncateAt.END).toString();
            float sw = subP.measureText(st);
            c.drawText(st, W / 2f - sw / 2f, cy + 104f * size + dy * 1.3f, subP);
        }
    }

    /** A band from x0 to x1 along the top, leaning back by slant at the foot, in a colour. */
    private void slanted(Canvas c, float x0, float x1, float slant, int colour) {
        if (x1 <= x0) return;
        path.reset();
        path.moveTo(x0, 0);
        path.lineTo(x1, 0);
        path.lineTo(x1 - slant, H);
        path.lineTo(x0 - slant, H);
        path.close();
        fill.setShader(null);
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    static float ease(float x) {
        if (x <= 0f) return 0f;
        if (x >= 1f) return 1f;
        float u = 1f - x;
        return 1f - u * u * u;
    }

    static int mix(int a, int b, float t) {
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }
}
