package com.gathin.broadcast;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * What the match centre's frosted glass sits on (the TV's window shape, the phone upright): a heavily blurred, darkened
 * still of the match, never the live picture blurred. Every EVERY_MS while it is shown, a small still (SMALL_W by SMALL_H)
 * is taken of the picture (PixelCopy from a SurfaceView, a TextureView's own copy, else the view drawn), blurred and
 * toned on a background thread with a box blur, and cross-faded in over FADE_MS, drawn stretched with filtering. Without
 * a still (a protected stream, none yet), a soft dark silver-grey. On the TV it leaves a hole where the picture plays in
 * its window (window()), so only that is the live picture.
 *
 * <p>Nothing is made per frame: its three small bitmaps, their shaders and the hole are made once (the hole again only
 * for a new size); a still's pixels are worked in arrays kept for it.
 */
public final class GlassBackdrop extends View {
    /** The still's size, how often a new one is taken, its fade in, and the blur's radius (pixels of the still) and passes. */
    public static final int SMALL_W = 96, SMALL_H = 54, RADIUS = 5, PASSES = 3;
    public static final long EVERY_MS = 8_000L, FADE_MS = 600L;
    /** The fallback's silver-grey, top to foot. */
    static final int TOP = 0xFF4A505A, FOOT = 0xFF1B1E23;

    /** Where a still of the picture comes from (main thread): put into `into` (its size), done(true) when it is there. */
    public interface Source {
        void grab(Bitmap into, Consumer<Boolean> done);
    }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "glass-still");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private final Handler main = new Handler(Looper.getMainLooper());
    private Source source;
    private boolean running;
    /** The still being taken, and the three it is shown from (the one shown, the one fading out, the next). */
    private final Bitmap grabbed = Bitmap.createBitmap(SMALL_W, SMALL_H, Bitmap.Config.ARGB_8888);
    private final Bitmap[] stills = new Bitmap[3];
    private final BitmapShader[] shaders = new BitmapShader[3];
    private final int[] px = new int[SMALL_W * SMALL_H], tmp = new int[SMALL_W * SMALL_H];
    private int cur = -1, prev = -1, next;
    private boolean working;
    private float fade = 1f;
    private final ValueAnimator fader = ValueAnimator.ofFloat(0f, 1f);
    private final Paint grey = new Paint(), still = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
            older = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private LinearGradient ground;
    private int sizedW = -1, sizedH = -1;
    /** The hole where the picture plays (null: none), its corners, and the shape drawn (the view with the hole cut). */
    private final RectF window = new RectF();
    private boolean hasWindow;
    private float windowRadius;
    private final Path shape = new Path();
    private final Runnable take = this::take;
    private final Consumer<Boolean> taken = this::taken;

    public GlassBackdrop(Context c) {
        super(c);
        for (int i = 0; i < 3; i++) {
            stills[i] = Bitmap.createBitmap(SMALL_W, SMALL_H, Bitmap.Config.ARGB_8888);
            shaders[i] = new BitmapShader(stills[i], Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        fader.setDuration(FADE_MS);
        fader.addUpdateListener(a -> {
            fade = a.getAnimatedFraction();
            invalidate();
        });
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Where its stills come from. */
    public void source(Source s) {
        source = s;
    }

    /** The picture's window (left, top, right, bottom, its corners' radius) left open; null for none. */
    public void window(int[] r, float radius) {
        boolean has = r != null;
        if (has == hasWindow && (!has || window.left == r[0] && window.top == r[1] && window.right == r[2]
                && window.bottom == r[3] && windowRadius == radius)) {
            return;
        }
        hasWindow = has;
        if (has) window.set(r[0], r[1], r[2], r[3]);
        windowRadius = radius;
        sizedW = -1;
        invalidate();
    }

    /** Stills taken now (the first at once), every EVERY_MS until stop(). */
    public void start() {
        if (running) return;
        running = true;
        main.removeCallbacks(take);
        main.post(take);
    }

    /** No more stills (the one shown is kept for next time). */
    public void stop() {
        running = false;
        main.removeCallbacks(take);
    }

    /** Whether a still has been shown yet (the tests, the previews). */
    public boolean hasStill() {
        return cur >= 0;
    }

    private void take() {
        main.removeCallbacks(take);
        if (!running) return;
        main.postDelayed(take, EVERY_MS);
        if (source == null || working) return;
        working = true;
        try {
            source.grab(grabbed, taken);
        } catch (RuntimeException e) {
            working = false;
        }
    }

    private void taken(Boolean ok) {
        if (ok == null || !ok) {
            working = false;
            return;
        }
        grabbed.getPixels(px, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H);
        int into = next;
        Runnable work = () -> {
            blur(px, tmp, SMALL_W, SMALL_H, RADIUS, PASSES);
            tone(px);
            stills[into].setPixels(px, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H);
            main.post(() -> shown(into));
        };
        if (inline) work.run();
        else WORK.execute(work);
    }

    /** Tests and previews: the still worked on the main thread. */
    public static volatile boolean inline;

    private void shown(int i) {
        working = false;
        prev = cur;
        cur = i;
        next = (i + 1) % 3;
        if (next == prev) next = (next + 1) % 3;
        if (prev < 0 || inline) {
            fade = 1f;
            invalidate();
        } else {
            fader.cancel();
            fade = 0f;
            fader.start();
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stop();
        fader.cancel();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (sizedW != w || sizedH != h) {
            sizedW = w;
            sizedH = h;
            ground = new LinearGradient(0, 0, 0, h, TOP, FOOT, Shader.TileMode.CLAMP);
            shape.reset();
            shape.setFillType(Path.FillType.EVEN_ODD);
            shape.addRect(0, 0, w, h, Path.Direction.CW);
            if (hasWindow) shape.addRoundRect(window, windowRadius, windowRadius, Path.Direction.CW);
            matrix.setScale(w / (float) SMALL_W, h / (float) SMALL_H);
            for (BitmapShader s : shaders) s.setLocalMatrix(matrix);
        }
        grey.setShader(ground);
        fill(c, grey, w, h);
        if (prev >= 0 && fade < 1f) {
            older.setShader(shaders[prev]);
            older.setAlpha(255);
            fill(c, older, w, h);
        }
        if (cur >= 0) {
            still.setShader(shaders[cur]);
            still.setAlpha(Math.round(255 * fade));
            fill(c, still, w, h);
        }
    }

    /** The whole view, round the picture's window when it has one. */
    private void fill(Canvas c, Paint p, int w, int h) {
        if (hasWindow) c.drawPath(shape, p);
        else c.drawRect(0, 0, w, h, p);
    }

    // ---- the still's working (pure) -----------------------------------------------------------------------------------

    /** A box blur of radius r, passes times across and down (three: near a Gaussian), the edges held; tmp as large as px. */
    static void blur(int[] px, int[] tmp, int w, int h, int r, int passes) {
        for (int p = 0; p < passes; p++) {
            box(px, tmp, w, h, r, true);
            box(tmp, px, w, h, r, false);
        }
    }

    private static void box(int[] in, int[] out, int w, int h, int r, boolean across) {
        int lines = across ? h : w, len = across ? w : h, step = across ? 1 : w, div = 2 * r + 1;
        for (int l = 0; l < lines; l++) {
            int base = across ? l * w : l;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int v = in[base + Math.max(0, Math.min(len - 1, i)) * step];
                sa += v >>> 24;
                sr += (v >> 16) & 0xFF;
                sg += (v >> 8) & 0xFF;
                sb += v & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                out[base + i * step] = (sa / div) << 24 | (sr / div) << 16 | (sg / div) << 8 | (sb / div);
                int o = in[base + Math.max(0, i - r) * step], n = in[base + Math.min(len - 1, i + r + 1) * step];
                sa += (n >>> 24) - (o >>> 24);
                sr += ((n >> 16) & 0xFF) - ((o >> 16) & 0xFF);
                sg += ((n >> 8) & 0xFF) - ((o >> 8) & 0xFF);
                sb += (n & 0xFF) - (o & 0xFF);
            }
        }
    }

    /** The still made quieter for the glass: a third of its colour taken out toward grey, darkened to 55 %, opaque. */
    static void tone(int[] px) {
        for (int i = 0; i < px.length; i++) {
            int v = px[i];
            int r = (v >> 16) & 0xFF, g = (v >> 8) & 0xFF, b = v & 0xFF;
            int y = (r * 54 + g * 183 + b * 19) >> 8;
            r = ((r * 2 + y) / 3) * 55 / 100;
            g = ((g * 2 + y) / 3) * 55 / 100;
            b = ((b * 2 + y) / 3 + 6) * 55 / 100;
            px[i] = 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
        }
    }

    // ---- taking a still of a picture ------------------------------------------------------------------------------------

    /**
     * A still of a picture's view into `into`, scaled to it: a SurfaceView by PixelCopy (the graphics chip's copy of its
     * last frame, answered on the main thread), a TextureView by its own copy, any other view drawn. done(false) when
     * there is nothing to copy (no surface yet, a protected stream).
     */
    public static void grab(View v, Bitmap into, Handler h, Consumer<Boolean> done) {
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0 || v.getVisibility() != VISIBLE) {
            done.accept(false);
            return;
        }
        if (v instanceof SurfaceView) {
            SurfaceView sv = (SurfaceView) v;
            android.view.Surface s = sv.getHolder().getSurface();
            if (s == null || !s.isValid()) {
                done.accept(false);
                return;
            }
            try {
                PixelCopy.request(sv, into, r -> done.accept(r == PixelCopy.SUCCESS), h);
            } catch (RuntimeException e) {
                done.accept(false);
            }
            return;
        }
        if (v instanceof TextureView) {
            TextureView tv = (TextureView) v;
            if (!tv.isAvailable()) {
                done.accept(false);
                return;
            }
            tv.getBitmap(into);
            done.accept(true);
            return;
        }
        into.eraseColor(0xFF000000);
        Canvas c = new Canvas(into);
        c.scale(into.getWidth() / (float) v.getWidth(), into.getHeight() / (float) v.getHeight());
        v.draw(c);
        done.accept(true);
    }
}
