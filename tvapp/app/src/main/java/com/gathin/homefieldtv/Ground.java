package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;

import java.lang.ref.WeakReference;

/**
 * The 07 page's ground: the picture of what the remote is on, blurred and vivid behind everything (the mock-ups' .bd:
 * blur(50px) saturate(1.75) brightness(.86), the picture spilling 90 px past the screen's edges and grown 1.1), under
 * the page's dim (Look07.DIM, darker at the top and the foot), cross-fading to the next picture in GROUND_FADE_MS. The
 * blur is never done while drawing: the picture is read once as Pics.BLUR (an eighth of its size, blurred once, kept in
 * Pics' budget) and drawn scaled up. Frost draws the same blurred picture inside its frosted panels, so they look like
 * frosted glass over this ground.
 *
 * <p>It costs one full screen of fill, settled or not: the picture and its dim are a single shader (the dim composed over
 * the picture), drawn once; the plain ground (no picture) is one gradient. A cross-fade (a picture to the next, a colour
 * to a picture or to the next colour) is mixed at the blurred pictures' own small size on the processor each frame (an
 * eighth of the screen across: a few hundred KB, Mixer) and that one picture drawn with the dim, so the graphics chip
 * never fills the screen twice for it (the same pixels as the two drawn one over the other: the mix and the scaling up
 * are both linear). In Motion's
 * Lite tier the big picture is not swapped while the remote moves: the ground is the picture's own colour under the dim,
 * cross-fading from one colour to the next (no picture read or drawn), and the picture comes in once the remote has
 * rested REST_MS on something (Frost's panels take that colour meanwhile, so nothing is sampled while moving; once the
 * ground has come to rest, the views over it are drawn again so their panels are frosted glass over the picture again).
 *
 * <p>Every cross-fade starts from exactly what is on screen: a new picture that comes while one is still fading in takes
 * over from the mix as it is then (caught into a picture of its own at the small size, Mixer), never from either picture
 * drawn whole, so nothing snaps.
 *
 * <p>Solid (the TV guide, solid()): one colour, Settings › Colour theme's ground (Palette.GROUND) under the page's dim,
 * whatever the remote is on: no picture, no tint and nothing fading as it moves (the family: "get rid of the colour change
 * in the background depending on what programme I go over on the tv guide. Just have one colour for the background that
 * I can pick in the settings"). Read as it draws, so a new theme shows at once; the frosted panels over it take that
 * same colour (tintBehind).
 *
 * <pre>
 *   Ground ground = new Ground(view);                 one per screen, made with its view
 *   ground.solid()                                    one colour, the theme's (the guide)
 *   ground.set(url)                                   the picture of what the remote is on ("" or null: none, the
 *                                                     plain ground; the last one stays while the next is read)
 *   if (ground.draw(c, w, h)) postInvalidateOnAnimation();   first in the view's onDraw (screen px)
 * </pre>
 */
final class Ground {
    /** Lite: how long the remote rests on something before its picture is read and comes in. */
    static final long REST_MS = 320;
    /** Lite: a colour's cross-fade, and the picture coming in over it once the remote rests (and going as it moves). */
    static final long TINT_MS = 260, IN_MS = 420, OUT_MS = 200;

    /** The ground panels over the screen take their blur from (Frost): the one drawn last (held weakly: its screen may go). */
    private static WeakReference<Ground> current = new WeakReference<>(null);

    /** The ground drawn last, or null (Frost checks it is still on screen: showing()). */
    static Ground current() {
        return current.get();
    }

    /** A picture placed where the ground draws it, with the dim composed over it (made when the picture changes). */
    private static final class Layer {
        Bitmap bitmap;
        BitmapShader shader;
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

        void set(Bitmap b, RectF dst, Shader dim) {
            bitmap = b;
            if (b == null) {
                shader = null;
                paint.setShader(null);
                return;
            }
            shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float s = Math.max(dst.width() / b.getWidth(), dst.height() / b.getHeight());
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate(dst.centerX() - b.getWidth() * s / 2f, dst.centerY() - b.getHeight() * s / 2f);
            shader.setLocalMatrix(m);
            paint.setShader(new ComposeShader(shader, dim, PorterDuff.Mode.SRC_OVER));
        }
    }

    /**
     * A cross-fade as one picture: what is under (a blurred picture, else a colour) with the picture coming in over it at
     * an opacity, mixed on the processor at the blurred pictures' own small size into a picture kept for it, then drawn
     * once over the screen with the dim (one screen of fill instead of two or three). Nothing is made a frame: the picture
     * and its shader are made once for the size.
     */
    static final class Mixer {
        private final Layer layer = new Layer();
        private final Paint over = new Paint(Paint.FILTER_BITMAP_FLAG);
        private Bitmap bitmap;
        private Canvas canvas;
        private final RectF dst = new RectF();
        private Shader dim;

        /** Where the ground lies and its dim (the screen's size changed). */
        void placed(RectF where, Shader d) {
            dst.set(where);
            dim = d;
            if (bitmap != null) layer.set(bitmap, dst, dim);
            // (The chip's mix: its pictures placed again.)
            bindAgain = true;
        }

        /**
         * One draw of the screen (w x h): under (a picture; null: the colour) with over (a picture, or null) at alpha a over
         * it, the dim over both. False (nothing drawn) when it can't be: pictures of two sizes, or the ground not placed.
         */
        boolean draw(Canvas c, int w, int h, Bitmap under, int colour, Bitmap over, int a) {
            return draw(c, w, h, under, colour, over, 0, over != null ? a : 0);
        }

        /**
         * One frame of a cross-fade from one end to the other at a (0-255) over the screen (w x h): the two mixed into one
         * picture at the small size, drawn once with the dim. False when it can't be (the ground not placed).
         */
        boolean draw(Canvas c, int w, int h, End from, End to, int a) {
            return draw(c, w, h, from.pic, from.colour, to.pic, to.colour, a);
        }

        private boolean draw(Canvas c, int w, int h, Bitmap under, int colour, Bitmap over, int overColour, int a) {
            if (dim == null || w <= 0 || h <= 0) return false;
            if (chip(c, w, h, under, colour, over, overColour, a)) return true;
            Bitmap sized = over != null ? over : under;
            int bw = sized != null ? sized.getWidth() : Math.max(2, Math.round(w / (float) Look07.BLUR_DOWNSCALE));
            int bh = sized != null ? sized.getHeight() : Math.max(2, Math.round(h / (float) Look07.BLUR_DOWNSCALE));
            if (bitmap == null || bitmap.getWidth() != bw || bitmap.getHeight() != bh) {
                // (The one before is left to the collector: a frame being drawn may still hold it.)
                bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                canvas = new Canvas(bitmap);
                layer.set(bitmap, dst, dim);
            }
            mix(canvas, this.over, under, colour, over, overColour, a);
            touched(bitmap);
            layer.paint.setAlpha(255);
            c.drawRect(0, 0, w, h, layer.paint);
            return true;
        }

        // ---- Android 13 and later: the mix done by the graphics chip as it fills the screen ---------------------------

        /**
         * The two ends mixed by the graphics chip itself as it fills the screen, the dim over them (AGSL): one screen of
         * fill as before, but nothing drawn on the processor a frame and no picture sent to the chip again each frame (the
         * mixed picture was: 130 KB a frame, all through every cross-fade). The ends are the blurred pictures as they are
         * (a colour for none), each placed as the ground places it.
         */
        private static final String FADE = "uniform shader under; uniform shader over; uniform shader dim;"
                + "uniform half4 underColour; uniform half4 overColour;"
                + "uniform half hasUnder; uniform half hasOver; uniform half t;"
                + "half4 main(float2 p) {"
                + "  half4 u = hasUnder > 0.5 ? under.eval(p) : underColour;"
                + "  half4 o = hasOver > 0.5 ? over.eval(p) : overColour;"
                + "  half4 d = dim.eval(p);"
                + "  return d + mix(u, o, t) * (1.0 - d.a);"
                + "}";

        /** The mix's shader: AGSL's (child.eval(p), Android 13 on), else the older SkSL's sample(child, p) (previews). */
        @androidx.annotation.RequiresApi(33)
        private static android.graphics.RuntimeShader fadeShader() {
            try {
                return new android.graphics.RuntimeShader(FADE);
            } catch (IllegalArgumentException e) {
                String older = FADE.replace("under.eval(p)", "sample(under, p)").replace("over.eval(p)", "sample(over, p)")
                        .replace("dim.eval(p)", "sample(dim, p)");
                return new android.graphics.RuntimeShader(older);
            }
        }
        /** The chip's mix can't be made here (no AGSL, or it failed once): the processor's from then on (tests: either). */
        static boolean noChip;
        /** Tests (FrameMeter): a canvas of the processor's that stands in for the graphics chip, the chip's mix taken there. */
        static java.util.function.Predicate<Canvas> chipCanvas;
        private Shader fade;
        private final Paint fadePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        /** The pictures bound to the mix now, their shaders placed where the ground draws them (made when one changes). */
        private Bitmap boundUnder, boundOver;
        private BitmapShader underShader, overShader;
        private Shader boundDim;
        /** The ground placed again since the pictures were bound: bound again. */
        private boolean bindAgain = true;
        private final float[] one = new float[1], four = new float[4];

        private boolean chip(Canvas c, int w, int h, Bitmap under, int colour, Bitmap over, int overColour, int a) {
            // (A canvas of the processor's own, a preview's or a picture's: Android draws no AGSL there.)
            if (noChip || android.os.Build.VERSION.SDK_INT < 33 || dst.isEmpty() || !c.isHardwareAccelerated() && (chipCanvas == null || !chipCanvas.test(c))) {
                return false;
            }
            return chip33(c, w, h, under, colour, over, overColour, a);
        }

        @androidx.annotation.RequiresApi(33)
        private boolean chip33(Canvas c, int w, int h, Bitmap under, int colour, Bitmap over, int overColour, int a) {
            try {
                android.graphics.RuntimeShader rs = (android.graphics.RuntimeShader) fade;
                if (rs == null) {
                    rs = fadeShader();
                    fade = rs;
                    bindAgain = true;
                }
                boolean again = bindAgain || dim != boundDim;
                bindAgain = false;
                if (again) {
                    boundDim = dim;
                    rs.setInputShader("dim", dim);
                }
                if (again || under != boundUnder) {
                    boundUnder = under;
                    underShader = under == null ? null : placed(under, dst);
                    rs.setInputShader("under", underShader != null ? underShader : dim);
                }
                if (again || over != boundOver) {
                    boundOver = over;
                    overShader = over == null ? null : placed(over, dst);
                    rs.setInputShader("over", overShader != null ? overShader : dim);
                }
                // (Each from a kept array: nothing made a frame.)
                one[0] = under != null ? 1f : 0f;
                rs.setFloatUniform("hasUnder", one);
                one[0] = over != null ? 1f : 0f;
                rs.setFloatUniform("hasOver", one);
                rgba(colour, four);
                rs.setFloatUniform("underColour", four);
                rgba(overColour, four);
                rs.setFloatUniform("overColour", four);
                one[0] = Math.max(0, Math.min(255, a)) / 255f;
                rs.setFloatUniform("t", one);
                fadePaint.setShader(rs);
                c.drawRect(0, 0, w, h, fadePaint);
                return true;
            } catch (RuntimeException | LinkageError e) {
                noChip = true;
                fade = null;
                return false;
            }
        }

        /** A colour as the shader takes it, opaque (0 to 1: red, green, blue as they are, and 1). */
        private static void rgba(int c, float[] out) {
            out[0] = ((c >> 16) & 0xFF) / 255f;
            out[1] = ((c >> 8) & 0xFF) / 255f;
            out[2] = (c & 0xFF) / 255f;
            out[3] = 1f;
        }

        /** A blurred picture as a shader placed as the ground places it (covering dst, its middle at dst's), filtered. */
        private static BitmapShader placed(Bitmap b, RectF dst) {
            BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max(dst.width() / b.getWidth(), dst.height() / b.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate(dst.centerX() - b.getWidth() * k / 2f, dst.centerY() - b.getHeight() * k / 2f);
            s.setLocalMatrix(m);
            if (android.os.Build.VERSION.SDK_INT >= 33) s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            return s;
        }
    }

    /**
     * The ground as one small picture of all of it: what is under (a blurred picture, else a colour) with what comes in
     * over it at an opacity and the page's dim over both, put together on the processor at the blurred pictures' own
     * small size (240 x 135 for a 1080p screen: three small draws, a tenth of a millisecond) and stretched over the
     * screen as a plain opaque picture. That is the cheapest thing a graphics chip fills a screen with but one flat
     * colour: one read of a small picture a pixel, nothing blended, no gradient worked out a pixel. Measured on the
     * Google TV Streamer (4.98 to 5.00, its PowerVR chip): the ground as a shader (the picture, the dim's four-stop
     * gradient and, cross-fading, a second picture mixed in, all worked out for each of 2 million pixels) took the
     * Movies page from 8 ms a frame to 32 while the carousel slid, and from 15 to 29 along a row; nothing else on the
     * page cost a third of that. Put together again only when what it shows changes (each frame of a cross-fade: its
     * 130 KB go to the chip again; none while it rests).
     */
    static final class Face {
        private Bitmap bitmap;
        private Canvas canvas;
        private final Paint mixing = new Paint(Paint.FILTER_BITMAP_FLAG), dimmed = new Paint(Paint.DITHER_FLAG),
                drawn = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix place = new Matrix();
        private final RectF dst = new RectF();
        private int screenH;
        /** What it holds now (the pictures by what they are and their marks of change): -1 for nothing. */
        private Bitmap heldUnder, heldOver;
        private int heldUnderMark, heldOverMark, heldUnderColour, heldOverColour, heldA = -1;
        /** How often it was put together (tests: none while the ground rests). */
        int made;

        /** Where the ground lies (screen px) on a screen h tall: its dim made again for it. */
        void placed(RectF where, int h) {
            dst.set(where);
            screenH = h;
            dimmed.setShader(null);
            heldA = -1;
        }

        /** Nothing held (the screen gone): the next draw puts it together again. */
        void forget() {
            heldUnder = heldOver = null;
            heldA = -1;
        }

        /**
         * One draw of the screen (w x h): under (a picture; null: the colour) with over (a picture; null: the colour
         * overColour) at alpha a (0-255) over it, the dim over both. False (nothing drawn) when the ground isn't placed.
         */
        boolean draw(Canvas c, int w, int h, Bitmap under, int colour, Bitmap over, int overColour, int a) {
            if (dst.isEmpty() || screenH <= 0 || w <= 0 || h <= 0) return false;
            a = Math.max(0, Math.min(255, a));
            // (Wholly in: what is under it doesn't show. Not in at all: nor does it.)
            if (a >= 255) {
                under = null;
                colour = 0;
            }
            if (a <= 0) {
                over = null;
                overColour = 0;
            }
            Bitmap sized = over != null ? over : under;
            int bw = sized != null ? sized.getWidth() : Math.max(2, Math.round(w / (float) Look07.BLUR_DOWNSCALE));
            int bh = sized != null ? sized.getHeight() : Math.max(2, Math.round(h / (float) Look07.BLUR_DOWNSCALE));
            if (bitmap == null || bitmap.getWidth() != bw || bitmap.getHeight() != bh) {
                // (The one before is left to the collector: a frame being drawn may still hold it.)
                bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                bitmap.setHasAlpha(false);
                canvas = new Canvas(bitmap);
                dimmed.setShader(null);
                heldA = -1;
            }
            if (dimmed.getShader() == null) {
                // The picture placed as the ground places it (covering dst, its middle at dst's), and the dim where the
                // screen's top and foot fall on the small picture.
                float s = Math.max(dst.width() / bw, dst.height() / bh);
                float ox = dst.centerX() - bw * s / 2f, oy = dst.centerY() - bh * s / 2f;
                place.setScale(s, s);
                place.postTranslate(ox, oy);
                dimmed.setShader(new LinearGradient(0, -oy / s, 0, (screenH - oy) / s, Look07.DIM, Look07.DIM_AT, Shader.TileMode.CLAMP));
            }
            int um = under != null ? under.getGenerationId() : 0, om = over != null ? over.getGenerationId() : 0;
            boolean same = heldA == a && heldUnder == under && heldOver == over && heldUnderMark == um && heldOverMark == om
                    && (under != null || heldUnderColour == colour) && (over != null || a <= 0 || heldOverColour == overColour);
            if (!same) {
                mix(canvas, mixing, under, colour, over, overColour, a);
                canvas.drawPaint(dimmed);
                touched(bitmap);
                heldA = a;
                heldUnder = under;
                heldOver = over;
                heldUnderMark = um;
                heldOverMark = om;
                heldUnderColour = colour;
                heldOverColour = overColour;
                made++;
            }
            c.drawBitmap(bitmap, place, drawn);
            return true;
        }
    }

    /**
     * Into canvas (a picture of the small size): under (a picture, else the colour) with over (a picture, else the colour
     * overColour) at alpha a (0-255) over it, using paint p. Pictures of another size are drawn to fill it.
     */
    static void mix(Canvas canvas, Paint p, Bitmap under, int colour, Bitmap over, int overColour, int a) {
        int bw = canvas.getWidth(), bh = canvas.getHeight();
        if (under != null) {
            if (under.getWidth() == bw && under.getHeight() == bh) canvas.drawBitmap(under, 0, 0, null);
            else canvas.drawBitmap(under, null, FULL.set0(bw, bh), FILTER);
        } else {
            canvas.drawColor(colour | 0xFF000000);
        }
        if (a <= 0) return;
        if (over != null) {
            p.setAlpha(Math.min(255, a));
            if (over.getWidth() == bw && over.getHeight() == bh) canvas.drawBitmap(over, 0, 0, p);
            else canvas.drawBitmap(over, null, FULL.set0(bw, bh), p);
            p.setAlpha(255);
        } else {
            canvas.drawColor(Palette.alpha(overColour, Math.min(255, a)));
        }
    }

    /** A rectangle from the origin (kept: nothing made a frame; main thread only). */
    private static final class Box extends RectF {
        RectF set0(int w, int h) {
            set(0, 0, w, h);
            return this;
        }
    }

    private static final Box FULL = new Box();
    private static final Paint FILTER = new Paint(Paint.FILTER_BITMAP_FLAG);

    /**
     * A picture drawn into on the processor marked changed. A canvas's drawing leaves the picture's mark of change as it
     * was: a pixel set again (to itself: it is opaque) gives it a new one, so the graphics chip's copy follows (sent again
     * at the frame's sync, before it is drawn).
     */
    static void touched(Bitmap b) {
        b.setPixel(0, 0, b.getPixel(0, 0));
    }

    /**
     * One end of a cross-fade: a blurred picture at its small size (null: a colour, the plain ground or one caught
     * between two), the colour it is under the dim and the paints that draw it. A picture of its own (the mix caught as
     * it was) is kept in buf.
     */
    static final class End {
        Bitmap pic, src, buf;
        Canvas bufCanvas;
        String url = "";
        int colour = Look07.GROUND;
        boolean plain = true;
        final Layer layer = new Layer();
        /** The colour under the dim as one opaque gradient (made as the colour changes, never a frame). */
        final Paint flat = new Paint(Paint.DITHER_FLAG);
        private int flatFor, flatH = -1;

        /** Its own picture, w x h (made once for the size). */
        Bitmap buf(int bw, int bh) {
            if (buf == null || buf.getWidth() != bw || buf.getHeight() != bh) {
                buf = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                bufCanvas = new Canvas(buf);
            }
            return buf;
        }

        /** The colour under the page's dim, h tall: the paint made again only when either changes. */
        Paint flat(int h) {
            if (flatFor != colour || flatH != h || flat.getShader() == null) {
                flatFor = colour;
                flatH = h;
                int[] over = new int[Look07.DIM.length];
                for (int i = 0; i < over.length; i++) over[i] = Palette.over(colour | 0xFF000000, Look07.DIM[i]);
                flat.setShader(new LinearGradient(0, 0, 0, Math.max(1, h), over, Look07.DIM_AT, Shader.TileMode.CLAMP));
            }
            return flat;
        }

        /** Nothing held: a picture let go (the collector may have it once Pics does). */
        void release() {
            pic = null;
            src = null;
            layer.set(null, null, null);
        }
    }

    private final View owner;
    private final Runnable redraw;
    private String url = "";
    /** Lite: the picture brought in over the colour. */
    private final Layer shown = new Layer();
    private long changedAt = -100_000L;
    /**
     * The cross-fade (Full): from one end to the other since fadeAt over fadeMs; the third end is kept for the next (its
     * picture of its own reused). aim: the address faded to.
     */
    private End fadeFrom = new End(), fadeTo = new End(), fadeSpare = new End();
    private long fadeAt = -100_000L, fadeMs = Look07.GROUND_FADE_MS;
    private String aim = "";
    /** One colour, the theme's (solid()): no picture. */
    private boolean solid;
    private int w, h;
    private LinearGradient dim;
    private final Paint plain = new Paint(Paint.DITHER_FLAG);
    /** The colour under the plain ground's dim (the theme's ground as it was made). */
    private int plainColour = Look07.GROUND;
    /** Cross-fades mixed into one picture (one screen of fill). */
    private final Mixer mixer = new Mixer();
    /** The ground as one small opaque picture stretched over the screen (the dim in it): what is drawn. */
    final Face face = new Face();
    /** Where the blurred picture lies (screen px): past the screen's edges, as the mock-ups' -90 px and scale 1.1. */
    final RectF dst = new RectF();
    /** Lite: the colour shown (cross-fading from tintFrom to tintTo since tintAt) and how far the picture is in (0-1). */
    private int tintFrom = Look07.GROUND, tintTo = Look07.GROUND;
    private long tintAt = -100_000L;
    private float picIn, picFrom;
    private boolean picWant;
    private long picAt = -100_000L;
    /** Lite: a redraw once the remote has rested (one frame then, none while waiting). */
    private final Runnable rested;

    Ground(View owner) {
        this.owner = owner;
        this.redraw = owner::invalidate;
        this.rested = owner::invalidate;
    }

    /** One colour, Settings › Colour theme's ground under the dim, whatever the remote is on (set() is let be). */
    void solid() {
        solid = true;
        url = "";
        owner.invalidate();
    }

    /** Whether it is one colour (solid()). */
    boolean isSolid() {
        return solid;
    }

    /** The picture of what the remote is on (its address; "" or null for none). A solid ground keeps its colour. */
    void set(String u) {
        String next = u == null || solid ? "" : u;
        if (next.equals(url)) return;
        // The page's first picture comes at once; the next ones (the remote moving) after it rests (Lite).
        boolean first = url.isEmpty() && shown.bitmap == null;
        url = next;
        changedAt = first ? -100_000L : SystemClock.uptimeMillis();
        // Light: its one colour whatever the remote is on: nothing to draw again.
        if (Motion.light()) return;
        if (Motion.lite() && !Exec.inline) {
            owner.removeCallbacks(rested);
            owner.postDelayed(rested, REST_MS + 10);
        }
        owner.invalidate();
    }

    /** What the remote is on (the address last given). */
    String url() {
        return url;
    }

    /** The blurred picture on screen now (null: none yet, or a solid ground). */
    Bitmap picture() {
        return solid || Motion.light() ? null : lites() ? shown.bitmap : fadeTo.pic;
    }

    /** Whether it draws as Lite does (the colour while moving, the picture at rest). */
    private boolean lites() {
        return Motion.lite() && !Exec.inline;
    }

    /** Whether this ground's screen is on screen (Frost takes its blur only from one that is). */
    boolean showing() {
        return owner.isShown();
    }

    /** The ground (screen px, the view's size); true while it still cross-fades. */
    boolean draw(Canvas c, int width, int height) {
        if (width != w || height != h || plainColour != Palette.GROUND) {
            // (Also when Settings › Colour theme gives the ground another colour: the plain ground is that at once.)
            w = width;
            h = height;
            float spill = Ui.f(90f);
            float cw = (w + 2 * spill) * 1.1f, ch = (h + 2 * spill) * 1.1f;
            dst.set(w / 2f - cw / 2f, h / 2f - ch / 2f, w / 2f + cw / 2f, h / 2f + ch / 2f);
            dim = new LinearGradient(0, 0, 0, h, Look07.DIM, Look07.DIM_AT, Shader.TileMode.CLAMP);
            int[] over = new int[Look07.DIM.length];
            plainColour = Palette.GROUND;
            for (int i = 0; i < over.length; i++) over[i] = Palette.over(plainColour, Look07.DIM[i]);
            plain.setShader(new LinearGradient(0, 0, 0, h, over, Look07.DIM_AT, Shader.TileMode.CLAMP));
            shown.set(shown.bitmap, dst, dim);
            for (End e : new End[]{fadeFrom, fadeTo, fadeSpare}) {
                if (e.plain) e.colour = plainColour;
                e.layer.set(e.pic, dst, dim);
            }
            mixer.placed(dst, dim);
            face.placed(dst, h);
            if (dimmedFor != h) {
                tintNow.setShader(null);
                tintWas.setShader(null);
            }
        }
        if (current.get() != this) current = new WeakReference<>(this);
        if (Motion.light() || Probe.off(Probe.GROUND)) {
            // Light: one flat colour, the theme's under the dim's middle: no picture read or drawn, no gradient, nothing
            // changing colour as the remote moves (an opaque fill, the cheapest a screen can be).
            c.drawColor(flat());
            return false;
        }
        if (solid) {
            // One colour under the dim, never moving: the small picture of it (made once), else one opaque gradient.
            if (Probe.off(Probe.SHADED) || !face.draw(c, w, h, null, plainColour, null, 0, 0)) c.drawRect(0, 0, w, h, plain);
            return false;
        }
        return lites() ? lite(c) : blend(c);
    }

    /** How far the cross-fade is at now (0-1, eased out): 1 once it is done (or in previews). */
    private float progress(long now) {
        if (Exec.inline) return 1f;
        return Fade.ease((now - fadeAt) / (float) Math.max(1L, fadeMs));
    }

    /**
     * Full: the picture of what the remote is on, cross-fading from exactly what is on screen (the two ends mixed into one
     * picture at the small size, drawn once with the dim).
     */
    private boolean blend(Canvas c) {
        long now = SystemClock.uptimeMillis();
        aim = url;
        Bitmap b = aim.isEmpty() || w <= 0 ? null : Pics.get(aim, w, h, Pics.BLUR, redraw);
        boolean none = aim.isEmpty() || b == null && Pics.failed(aim);
        if (b != null ? b != fadeTo.src : none && !fadeTo.plain) retarget(now, b);
        float e = progress(now);
        boolean fading = e < 1f;
        if (!fading && fadeFrom.pic != null) fadeFrom.release();
        int a = Math.round(255 * e);
        // All of it (a picture or a colour at either end) as one small picture, stretched over the screen (Face).
        if (!Probe.off(Probe.SHADED)
                && face.draw(c, w, h, fading ? fadeFrom.pic : null, fadeFrom.colour, fadeTo.pic, fadeTo.colour, fading ? a : 255)) {
            return fading;
        }
        if (!fading) {
            // Settled: one draw (the picture with its dim, or the colour under it) covers the screen.
            if (fadeTo.pic != null) {
                fadeTo.layer.paint.setAlpha(255);
                c.drawRect(0, 0, w, h, fadeTo.layer.paint);
            } else {
                c.drawRect(0, 0, w, h, fadeTo.plain ? plain : fadeTo.flat(h));
            }
        } else if (!mixer.draw(c, w, h, fadeFrom, fadeTo, a)) {
            // (Not placed yet: one over the other.)
            c.drawRect(0, 0, w, h, fadeFrom.pic != null ? fadeFrom.layer.paint : fadeFrom.plain ? plain : fadeFrom.flat(h));
            Paint p = fadeTo.pic != null ? fadeTo.layer.paint : fadeTo.plain ? plain : fadeTo.flat(h);
            p.setAlpha(a);
            c.drawRect(0, 0, w, h, p);
            p.setAlpha(255);
        }
        return fading;
    }

    /**
     * A new end to cross-fade to (the picture b, or the plain ground for null), from exactly what is on screen now: the
     * end it was going to once there, the one it came from before it began, else the two as they are mixed now (caught
     * into a picture of its own, or one colour), so nothing snaps.
     */
    private void retarget(long now, Bitmap b) {
        float e = progress(now);
        End next;
        if (e >= 1f) {
            next = fadeSpare;
            fadeSpare = fadeFrom;
            fadeFrom = fadeTo;
        } else if (e <= 0f) {
            next = fadeSpare;
            fadeSpare = fadeTo;
        } else {
            End caught = fadeSpare;
            catchMix(caught, fadeFrom, fadeTo, Math.round(255 * e));
            next = fadeFrom;
            fadeSpare = fadeTo;
            fadeFrom = caught;
        }
        fadeSpare.release();
        fill(next, b);
        fadeTo = next;
        fadeMs = Look07.GROUND_FADE_MS;
        // (In previews it is there at once: done already when they stop being previews.)
        fadeAt = Exec.inline ? now - fadeMs - 1 : now;
    }

    /** Into caught: from with to over it at a (0-255), as one picture at the small size or one colour. */
    private void catchMix(End caught, End from, End to, int a) {
        caught.url = "";
        caught.src = null;
        if (from.pic == null && to.pic == null) {
            caught.pic = null;
            caught.plain = from.plain && to.plain;
            caught.colour = caught.plain ? plainColour : Theme.mix(from.colour | 0xFF000000, to.colour | 0xFF000000, a / 255f);
            caught.layer.set(null, dst, dim);
            return;
        }
        Bitmap sized = to.pic != null ? to.pic : from.pic;
        Bitmap into = caught.buf(sized.getWidth(), sized.getHeight());
        mix(caught.bufCanvas, catching, from.pic, from.colour, to.pic, to.colour, a);
        touched(into);
        caught.pic = into;
        caught.plain = false;
        caught.layer.set(into, dst, dim);
    }

    private final Paint catching = new Paint(Paint.FILTER_BITMAP_FLAG);

    /** An end made the picture b, or the plain ground for null. */
    private void fill(End end, Bitmap b) {
        end.url = aim;
        end.src = b;
        end.pic = b;
        end.plain = b == null;
        if (b == null) end.colour = plainColour;
        end.layer.set(b, dst, dim);
    }

    /**
     * Lite: while the remote moves, the picture's colour under the dim (cross-fading from colour to colour); once it has
     * rested REST_MS, the picture read and brought in over it. Moving again, the picture goes and the colour follows.
     */
    private boolean lite(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean resting = now - changedAt >= REST_MS;
        // The colour to show: the new picture's own (known once its blurred copy was made), else the one there was; the
        // plain ground's for none, or for one that couldn't be read (not the last picture's colour kept on).
        int to = url.isEmpty() || Pics.failed(url) ? Look07.GROUND : Pics.tintOf(url);
        if (to != 0 && to != tintTo) {
            tintFrom = tint(now);
            tintTo = to;
            tintAt = now;
            // Each colour under the dim as one opaque gradient, made as the colour changes (a key press), not a frame.
            Paint t = tintWas;
            tintWas = tintNow;
            tintNow = t;
            dimmed(tintWas, tintFrom);
            dimmed(tintNow, tintTo);
        }
        // The picture: read only once resting; brought in over the colour.
        Bitmap b = url.isEmpty() || w <= 0 ? null : resting ? Pics.get(url, w, h, Pics.BLUR, redraw) : null;
        boolean want = b != null;
        if (want && b != shown.bitmap && picIn <= 0.001f) {
            shown.set(b, dst, dim);
        }
        boolean wantShown = want && b == shown.bitmap;
        if (wantShown != picWant) {
            picWant = wantShown;
            picFrom = picIn;
            picAt = now;
        }
        long len = picWant ? IN_MS : OUT_MS;
        float pk = Fade.ease(Math.min(1f, (now - picAt) / (float) len));
        picIn = picFrom + ((picWant ? 1f : 0f) - picFrom) * pk;
        boolean moving = pk < 1f;
        // A new picture waiting for the old to go first (going out, then the new one in).
        if (want && b != shown.bitmap) moving = true;
        int a = Math.round(255 * picIn);
        boolean colour = a < 255 || shown.bitmap == null, picture = shown.bitmap != null && a > 0;
        float tk = Math.min(1f, (now - tintAt) / (float) TINT_MS);
        if (colour && tk < 1f) moving = true;
        // The picture (coming in over the colour, or wholly in) or the colour (cross-fading, or at rest): all of it as
        // one small picture, stretched over the screen (Face).
        if (!Probe.off(Probe.SHADED) && face.draw(c, w, h, null, tint(now), picture ? shown.bitmap : null, 0, picture ? a : 0)) {
            colour = picture = false;
        }
        // (Else two or three layers, mixed into one picture, one draw.)
        if (colour && (tk < 1f || picture) && mixer.draw(c, w, h, null, tint(now), picture ? shown.bitmap : null, a)) {
            colour = picture = false;
        }
        if (colour) {
            // The colour: one opaque gradient, and the one it leaves under it while it cross-fades.
            if (tintNow.getShader() == null) dimmed(tintNow, tintTo);
            if (tk < 1f) {
                moving = true;
                if (tintWas.getShader() == null) dimmed(tintWas, tintFrom);
                tintWas.setAlpha(255);
                c.drawRect(0, 0, w, h, tintWas);
                tintNow.setAlpha(Math.round(255 * Fade.ease(tk)));
            } else {
                tintNow.setAlpha(255);
            }
            c.drawRect(0, 0, w, h, tintNow);
        }
        if (picture) {
            shown.paint.setAlpha(a);
            c.drawRect(0, 0, w, h, shown.paint);
        }
        if (!picWant && picIn <= 0.001f && shown.bitmap != null && !want) shown.set(null, dst, dim);
        // Come to rest: the frosted panels that took the colour while it moved are drawn again, on the picture now (or on
        // the colour it settled on). Their views aren't drawn by the ground's own frames, so without this a panel kept
        // the flat colour it had at the last key press (3.6: the guide's information panel stuck on a red wash).
        if (handBack(lent, behindNow(now), moving)) {
            lent = 0;
            owner.removeCallbacks(redrawPanels);
            owner.post(redrawPanels);
        }
        return moving;
    }

    /** Lite: the colour last lent to a frosted panel (tintBehind) since the panels were last drawn again; 0 for none. */
    private int lent;
    /** Lite: every view over this ground (its screen's) drawn again, so their frosted panels take what is behind now. */
    private final Runnable redrawPanels = this::redrawPanels;

    private void redrawPanels() {
        android.view.ViewParent p = owner.getParent();
        redrawTree(p instanceof View ? (View) p : owner);
    }

    /** A view and every view in it that shows, drawn again. */
    static void redrawTree(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return;
        v.invalidate();
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) redrawTree(g.getChildAt(i));
        }
    }

    /**
     * Pure: whether the panels are drawn again: the ground has come to rest (not moving) and what a panel would take now
     * (behind: 0 for the picture, else a colour) is not what one was lent (lent: 0 when none was).
     */
    static boolean handBack(int lent, int behind, boolean moving) {
        return !moving && lent != 0 && behind != lent;
    }

    private Paint tintNow = new Paint(Paint.DITHER_FLAG), tintWas = new Paint(Paint.DITHER_FLAG);
    private int dimmedFor = -1;

    /** A paint of the colour under the page's dim (an opaque gradient down the screen). */
    private void dimmed(Paint p, int colour) {
        if (h <= 0) return;
        int[] over = new int[Look07.DIM.length];
        for (int i = 0; i < over.length; i++) over[i] = Palette.over(colour | 0xFF000000, Look07.DIM[i]);
        p.setShader(new LinearGradient(0, 0, 0, h, over, Look07.DIM_AT, Shader.TileMode.CLAMP));
        dimmedFor = h;
    }

    /** Lite: the colour shown now, as it cross-fades (opaque). */
    private int tint(long now) {
        float k = Fade.ease(Math.min(1f, (now - tintAt) / (float) TINT_MS));
        return Theme.mix(tintFrom, tintTo, k) | 0xFF000000;
    }

    /**
     * Lite: the colour Frost puts behind its panels while the picture isn't fully in (0 when the picture is, or in Full):
     * the ground's colour as it is now, under the dim's middle. A solid ground's: its one colour there, on either tier.
     */
    int tintBehind() {
        if (solid || Motion.light()) return flat();
        if (!Motion.lite() || Exec.inline) return 0;
        int t = behindNow(SystemClock.uptimeMillis());
        // Kept, so the panel is drawn again once the ground rests on something else (handBack).
        if (t != 0) lent = t;
        return t;
    }

    /** Lite: what a frosted panel takes now: 0 once the picture is wholly in, else the colour. */
    private int behindNow(long now) {
        if (picIn >= 0.999f && shown.bitmap != null) return 0;
        return Palette.over(tint(now), Look07.DIM[1]);
    }

    /** Light's (and a solid ground's) one colour: the theme's ground under the dim's middle, opaque. */
    static int flat() {
        return Palette.over(Palette.GROUND | 0xFF000000, Look07.DIM[1]) | 0xFF000000;
    }

    /** The picture on screen as a shader placed where the ground draws it (for Frost, the guide's corners); null: none. */
    BitmapShader shader() {
        if (solid || Motion.light()) return null;
        return lites() ? shown.shader : fadeTo.layer.shader;
    }
}
