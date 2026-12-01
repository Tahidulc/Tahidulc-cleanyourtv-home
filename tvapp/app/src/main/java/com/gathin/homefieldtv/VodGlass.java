package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;

import com.gathin.homefieldtv.engine.Exec;

/**
 * The film player's Glass look (the family's "make the player look like this"): its frosted panels (the pop-up menus,
 * the tabs' card, the skip pill, Up next) and the soft shade at the foot that keeps the words over the picture readable.
 *
 * <pre>
 *   the frost        never a blur while drawing: as a panel opens, one small copy of the picture playing (SNAP_W x
 *                    SNAP_H, PixelCopy of the surface, into the same bitmap every time) drawn stretched over the screen
 *                    inside the panel's shape, which softens it as a blur would, under the TINT; on the Lite motion tier
 *                    (the 1 GB TVs) no copy at all: the plain translucent dark LITE panel
 *   the shade        black rising from SCRIM_TOP to the foot (SCRIM_STOPS), never at the top: dark enough where the words
 *                    sit that white on it reads at WCAG's 4.5:1 over the whitest picture (inkOk, tested)
 *   the rim          a hairline of light round each panel and a brighter line along its top
 * </pre>
 *
 * Nothing is made while drawing: the paints and the shade's gradient once (the gradient again for a new height), the copy's
 * bitmap once.
 */
final class VodGlass {
    /** The picture's copy behind the frost (px): tiny, so stretched over the screen it is soft. */
    static final int SNAP_W = 96, SNAP_H = 54;
    /** The frost's tint over the copy (Full), and the Lite tier's plain panel: both keep white words at 4.5:1. */
    static final int TINT = 0xB21A1A20, LITE = 0xE6141418, RIM = 0x33FFFFFF, TOP_LIGHT = 0x40FFFFFF;
    /** The shade at the foot (design px from the top of a 1080 screen) and its opacity at each stop. */
    static final float SCRIM_TOP = 540f;
    static final float[] SCRIM_AT = {540f, 760f, 1080f};
    static final int[] SCRIM_STOPS = {0x00000000, 0x8E000000, 0xE6000000};
    /** The words over the picture: white, and the quieter white of the second line, the times and the tabs. */
    static final int INK = 0xFFFFFFFF, INK_SOFT = 0xE0FFFFFF, INK_DIM = 0xC7FFFFFF;

    private final Paint shade = new Paint(Paint.DITHER_FLAG), tint = new Paint(Paint.ANTI_ALIAS_FLAG),
            behind = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG),
            light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final RectF r = new RectF();
    private final Handler main = new Handler(Looper.getMainLooper());
    private float shadeFor = -1f;
    private Bitmap snap;
    private BitmapShader snapShader;
    private boolean snapped, copying;
    private int snapW, snapH;

    VodGlass() {
        rim.setStyle(Paint.Style.STROKE);
        rim.setColor(RIM);
        light.setStyle(Paint.Style.STROKE);
        light.setColor(TOP_LIGHT);
    }

    // ---- the shade ------------------------------------------------------------------------------------------------------

    /** The shade's opacity (0 to 255) at y (design px): pure, for the readability rule. */
    static int scrimAlpha(float y) {
        if (y <= SCRIM_AT[0]) return 0;
        for (int i = 1; i < SCRIM_AT.length; i++) {
            if (y <= SCRIM_AT[i]) {
                float k = (y - SCRIM_AT[i - 1]) / (SCRIM_AT[i] - SCRIM_AT[i - 1]);
                int a0 = SCRIM_STOPS[i - 1] >>> 24, a1 = SCRIM_STOPS[i] >>> 24;
                return Math.round(a0 + (a1 - a0) * k);
            }
        }
        return SCRIM_STOPS[SCRIM_STOPS.length - 1] >>> 24;
    }

    /** The shade across the foot of a screen w x h (screen px). */
    void shade(Canvas c, int w, int h, float alpha) {
        if (shadeFor != h) {
            float[] at = new float[SCRIM_AT.length];
            float top = Ui.f(SCRIM_AT[0]), span = Math.max(1f, h - top);
            for (int i = 0; i < at.length; i++) at[i] = Math.max(0f, Math.min(1f, (Ui.f(SCRIM_AT[i]) - top) / span));
            shade.setShader(new LinearGradient(0, top, 0, h, SCRIM_STOPS, at, Shader.TileMode.CLAMP));
            shadeFor = h;
        }
        shade.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
        c.drawRect(0, Ui.f(SCRIM_TOP), w, h, shade);
    }

    // ---- readability (WCAG) -----------------------------------------------------------------------------------------

    /** Pure: white-ish ink's contrast over the whitest picture under a shade of this opacity (WCAG's ratio). */
    static double onWhite(int ink, int shadeAlpha) {
        int ground = Palette.over(0xFFFFFFFF, Palette.alpha(0xFF000000, shadeAlpha));
        return CoverPage.contrast(Palette.over(ground, ink), ground);
    }

    /** Pure: ink's contrast on a panel of this colour over the whitest picture. */
    static double onPanel(int ink, int panel) {
        int ground = Palette.over(0xFFFFFFFF, panel);
        return CoverPage.contrast(Palette.over(ground, ink), ground);
    }

    /** Pure: whether ink at y (design px) reads at 4.5:1 over any picture. */
    static boolean inkOk(int ink, float y) {
        return onWhite(ink, scrimAlpha(y)) >= 4.5;
    }

    // ---- the frost --------------------------------------------------------------------------------------------------

    /** Lite (the 1 GB TVs): the plain translucent panel, no copy of the picture. */
    static boolean plain() {
        return Motion.lite();
    }

    /**
     * A panel is opening: the picture playing copied once, small, to frost it (Full only; the copy arrives a frame or two
     * later and redraw is run). Previews take the still they show.
     */
    void snap(SurfaceView sv, Runnable redraw) {
        if (plain() || copying) return;
        if (Exec.inline) {
            Bitmap still = LiveTv.previewStill;
            if (still == null) return;
            if (snap == null) snap = Bitmap.createScaledBitmap(still, SNAP_W, SNAP_H, true);
            snapped = true;
            snapShader = null;
            return;
        }
        if (sv == null || !sv.getHolder().getSurface().isValid()) return;
        if (snap == null) snap = Bitmap.createBitmap(SNAP_W, SNAP_H, Bitmap.Config.ARGB_8888);
        copying = true;
        try {
            PixelCopy.request(sv, snap, result -> {
                copying = false;
                snapped = result == PixelCopy.SUCCESS;
                snapShader = null;
                if (redraw != null) redraw.run();
            }, main);
        } catch (RuntimeException e) {
            copying = false;
        }
    }

    /** The copy let go of (a new film: the next panel copies afresh). */
    void forget() {
        snapped = false;
    }

    /**
     * A frosted panel r (screen px), rounded by radius, on a screen sw x sh: the copy of the picture (Full, once made)
     * under the tint, else the Lite panel; then its rim and its line of light. alpha: it fading in.
     */
    void panel(Canvas c, RectF r, float radius, int sw, int sh, float alpha) {
        int a = Math.round(255 * Math.max(0f, Math.min(1f, alpha)));
        if (a <= 0) return;
        boolean frost = !plain() && snapped && snap != null;
        if (frost) {
            if (snapShader == null || snapW != sw || snapH != sh) {
                snapShader = new BitmapShader(snap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                m.setScale(sw / (float) SNAP_W, sh / (float) SNAP_H);
                snapShader.setLocalMatrix(m);
                snapW = sw;
                snapH = sh;
            }
            behind.setShader(snapShader);
            behind.setAlpha(a);
            c.drawRoundRect(r, radius, radius, behind);
            tint.setColor(TINT);
        } else {
            tint.setColor(LITE);
        }
        tint.setAlpha(Math.round((tint.getColor() >>> 24) * a / 255f));
        c.drawRoundRect(r, radius, radius, tint);
        float sw1 = Math.max(1f, Ui.f(1.5f));
        rim.setStrokeWidth(sw1);
        rim.setAlpha(Math.round((RIM >>> 24) * a / 255f));
        this.r.set(r.left + sw1 / 2f, r.top + sw1 / 2f, r.right - sw1 / 2f, r.bottom - sw1 / 2f);
        c.drawRoundRect(this.r, radius, radius, rim);
        // The light along its top edge only: the rim's upper arc, a little brighter.
        light.setStrokeWidth(sw1);
        light.setAlpha(Math.round((TOP_LIGHT >>> 24) * a / 255f));
        c.save();
        c.clipRect(r.left, r.top, r.right, r.top + radius);
        c.drawRoundRect(this.r, radius, radius, light);
        c.restore();
    }

    /** Tests: whether the frost has its copy of the picture. */
    boolean snapped() {
        return snapped && snap != null;
    }
}
