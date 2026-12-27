package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Arrays;

/**
 * The hero of a game in Versa TV's row: the game's own poster as the scene behind Home, below its words: its wall, its
 * two players and their sofa, the wall carried on across the screen, the light turned down so the heading reads on it, and shaded into
 * Home's background at its left and foot. (The poster enlarged whole had its own words cut by the row and a white
 * wall glaring behind the heading; the players cut out over a glow looked stuck on: the owner, 26 December.) All of it
 * off the main thread, once a poster.
 */
final class VersaScene {
    private VersaScene() {}

    /** The hero view's shape (HomeV2.heroView), and in it: the poster's left, the top of the taller head, its width. */
    static final int W = 1400, H = 720, X = 170, Y = 66, WIDE = 700;
    /** The scene is gone by here: the row's heading is at 466, its posters from 490. */
    static final int END = 560;

    /** The picture and the two teams' colours in it. */
    static final class Scene {
        Bitmap picture, light;
        int home, away;
    }

    /** The scene from a poster (its see-through edge already off), or its picture without words, drawn s to a design pixel; null when it shows no players. */
    static Scene make(Bitmap poster, float s) {
        int w = poster.getWidth(), h = poster.getHeight();
        if (w < 120 || h < w) return null;
        int[] px = new int[w * h];
        poster.getPixels(px, 0, w, 0, 0, w, h);
        // The game's drawing without its words, at its own size: the whole of it.
        int head = w >= 600 ? heads(px, w, h) : -1;
        int[] wall = head > 0 ? new int[]{0, head} : wall(px, w, h);
        if (wall == null) return null;
        // From just under the words (a hair in from the sides: a poster's own rounded edge is not part of the scene).
        int in = Math.max(1, Math.round(w * 0.012f)), top = head > 0 ? 0 : wall[0] + Math.max(1, (wall[1] - wall[0]) / 8);
        int cw = w - 2 * in, ch = h - top - in;
        int[] cut = new int[cw * ch];
        for (int y = 0; y < ch; y++) System.arraycopy(px, (top + y) * w + in, cut, y * cw, cw);
        Scene out = new Scene();
        out.home = colour(cut, cw, ch, 0, cw / 2);
        out.away = colour(cut, cw, ch, cw / 2, cw);
        out.picture = draw(cut, cw, ch, wall[1] - top, out.home, out.away, s);
        out.light = light(out.home, out.away);
        return out;
    }

    /**
     * Pure: the plain wall between the poster's words and the players' heads: {its first row, the row after its last},
     * or null (no such band, or nothing below it: a poster without players).
     */
    static int[] wall(int[] px, int w, int h) {
        int from = Math.round(w * 0.06f), to = Math.round(w * 0.94f);
        boolean[] plain = new boolean[h];
        int[] row = new int[to - from];
        for (int y = 0; y < h; y++) {
            for (int x = from; x < to; x++) row[x - from] = grey(px[y * w + x]);
            int[] sorted = row.clone();
            Arrays.sort(sorted);
            int mid = sorted[sorted.length / 2], ink = 0;
            for (int v : row) if (Math.abs(v - mid) > 26) ink++;
            plain[y] = ink < row.length * 0.004f;
        }
        int[] best = null;
        for (int y = Math.round(h * 0.2f); y < h * 0.62f; y++) {
            if (!plain[y]) continue;
            int start = y;
            while (y < h && plain[y]) y++;
            if (y - start >= h * 0.02f && y < h * 0.58f) best = new int[]{start, y};
        }
        if (best == null) return null;
        // Players below it: from the band down to near the foot hardly a row is plain.
        int busy = 0, rows = 0;
        for (int y = Math.round(h * 0.6f); y < h * 0.82f; y++, rows++) if (!plain[y]) busy++;
        return busy >= rows * 0.9f ? best : null;
    }

    /**
     * Pure: the top of the taller head in a drawing without words, or -1: the first of a run of rows with something in
     * them that is no part of the wall (its cracks and shadows are much fainter), at a place heads can be.
     */
    static int heads(int[] px, int w, int h) {
        int run = 0, need = Math.max(4, h / 80);
        int[] row = new int[w * 3 / 4 / 2];
        for (int y = 0; y < h * 0.7f; y++) {
            for (int i = 0; i < row.length; i++) row[i] = grey(px[y * w + w / 8 + i * 2]);
            int[] sorted = row.clone();
            Arrays.sort(sorted);
            int mid = sorted[sorted.length / 2], ink = 0;
            for (int v : row) if (Math.abs(v - mid) > 60) ink++;
            run = ink > row.length * 0.012f ? run + 1 : 0;
            if (run == need) {
                int top = y - need + 1;
                return top > h * 0.12f ? top : -1;
            }
        }
        return -1;
    }

    private static int grey(int c) {
        return (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) >> 8;
    }

    /** Pure: a side's colour: the average of its stronger colours (its kit and its half of the sofa), made to glow. */
    static int colour(int[] px, int w, int h, int from, int to) {
        double r = 0, g = 0, b = 0, sum = 0;
        int seen = 0, strong = 0;
        float[] hsv = new float[3];
        for (int y = h / 8; y < h * 0.7f; y += 2) for (int x = from; x < to; x += 2) {
            int c = px[y * w + x];
            if (Color.alpha(c) < 200) continue;
            Color.colorToHSV(c, hsv);
            boolean skin = hsv[0] > 8 && hsv[0] < 40 && hsv[1] < 0.72f;
            double k = skin ? 0 : hsv[1] * hsv[1] * hsv[2];
            seen++;
            if (k > 0.12) strong++;
            r += Color.red(c) * k;
            g += Color.green(c) * k;
            b += Color.blue(c) * k;
            sum += k;
        }
        // A black and white side (a yellow sleeve badge is not its colour): a cool silver.
        if (sum < 1 || strong < seen * 0.02f) return 0xFF7F8CA8;
        Color.RGBToHSV((int) (r / sum), (int) (g / sum), (int) (b / sum), hsv);
        hsv[1] = hsv[1] < 0.2f ? hsv[1] : Math.min(0.85f, hsv[1] * 1.1f);
        hsv[2] = Math.max(0.55f, Math.min(0.8f, hsv[2] * 1.35f));
        return Color.HSVToColor(hsv);
    }

    private static Bitmap draw(int[] scene, int w, int h, int headAt, int home, int away, float s) {
        Bitmap out = Bitmap.createBitmap(Math.round(W * s), Math.round(H * s), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.scale(s, s);
        float k = WIDE / (float) w, y0 = Y - headAt * k;
        int rows = Math.min(h, (int) Math.ceil((END - y0) / k));
        Bitmap big = enlarge(scene, w, rows, Math.round(WIDE * s), Math.round(rows * k * s));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        // The light turned down, a little cooler.
        p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{0.76f, 0, 0, 0, 0, 0, 0.76f, 0, 0, 0, 0, 0, 0.79f, 0, 3, 0, 0, 0, 1, 0})));
        RectF at = new RectF(X, y0, X + WIDE, y0 + rows * k);
        // The studio's plain wall across the whole picture, darker towards the clock and the camera, then the poster's scene on it.
        int lw = edge(scene, w, headAt, true), rw = edge(scene, w, headAt, false);
        Paint wall = new Paint(Paint.DITHER_FLAG);
        wall.setColorFilter(p.getColorFilter());
        wall.setShader(new LinearGradient(X, 0, W, 0, new int[]{lw, rw, dim(rw, 0.42f)}, new float[]{0f, WIDE / (float) (W - X), 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, wall);
        int layer = c.saveLayer(at, null);
        c.drawBitmap(big, null, at, p);
        Paint soft = new Paint();
        soft.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        soft.setShader(new LinearGradient(X, 0, X + WIDE, 0, new int[]{0x00000000, 0xFF000000, 0xFF000000, 0x00000000}, new float[]{0f, 0.045f, 0.955f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(at, soft);
        c.restoreToCount(layer);
        if (y0 > 0) c.drawBitmap(big, new Rect(0, 0, big.getWidth(), 2), new RectF(X, 0, X + WIDE, y0 + 1), p);
        big.recycle();
        p.setColorFilter(null);
        // Each team's colour in the light on its side.
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        glow(c, p, X, 250, 330, home);
        glow(c, p, X + WIDE + 120, 250, 460, away);
        // Shaded into Home's background: at the left for the heading, and the foot behind the row's posters.
        Paint m = new Paint();
        m.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        m.setShader(new LinearGradient(0, 0, X + 60, 0, new int[]{0x00000000, 0x40000000, 0xFF000000}, new float[]{0.01f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, m);
        m.setShader(new LinearGradient(0, 0, 0, H, new int[]{0xFF000000, 0xFF000000, 0x00000000, 0x00000000},
                new float[]{0f, 0.60f, END / (float) H, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, m);
        return out;
    }

    /** Pure: the wall's own colour at one side of the picture: the average of its edge above the heads. */
    static int edge(int[] px, int w, int rows, boolean left) {
        int n = Math.max(2, w / 30), h = Math.max(1, rows), r = 0, g = 0, b = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < n; x++) {
            int c = px[y * w + (left ? x : w - 1 - x)];
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
        }
        int k = n * h;
        return Color.rgb(r / k, g / k, b / k);
    }

    private static int dim(int c, float k) {
        return Color.rgb(Math.round(Color.red(c) * k), Math.round(Color.green(c) * k), Math.round(Color.blue(c) * k));
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int colour) {
        int rgb = colour & 0xFFFFFF;
        p.setShader(new RadialGradient(x, y, r, new int[]{0x38000000 | rgb, 0x1C000000 | rgb, rgb}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    /** Pure but for the bitmap: the picture at w2 by h2; enlarged with a cubic curve (Catmull-Rom), which keeps a small poster's edges crisp. */
    static Bitmap enlarge(int[] px, int w, int h, int w2, int h2) {
        if (w2 <= w) {
            Bitmap whole = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
            Bitmap b = Bitmap.createScaledBitmap(whole, w2, h2, true);
            if (b != whole) whole.recycle();
            return b;
        }
        float[] mid = new float[w2 * h * 3];
        int[] at = new int[4];
        float[] k = new float[4];
        for (int x = 0; x < w2; x++) {
            taps((x + 0.5f) * w / w2 - 0.5f, w, at, k);
            for (int y = 0; y < h; y++) {
                float r = 0, g = 0, b = 0;
                for (int i = 0; i < 4; i++) {
                    int c = px[y * w + at[i]];
                    r += k[i] * (c >> 16 & 255);
                    g += k[i] * (c >> 8 & 255);
                    b += k[i] * (c & 255);
                }
                int o = (y * w2 + x) * 3;
                mid[o] = r;
                mid[o + 1] = g;
                mid[o + 2] = b;
            }
        }
        int[] out = new int[w2 * h2];
        for (int y = 0; y < h2; y++) {
            taps((y + 0.5f) * h / h2 - 0.5f, h, at, k);
            for (int x = 0; x < w2; x++) {
                float r = 0, g = 0, b = 0;
                for (int i = 0; i < 4; i++) {
                    int o = (at[i] * w2 + x) * 3;
                    r += k[i] * mid[o];
                    g += k[i] * mid[o + 1];
                    b += k[i] * mid[o + 2];
                }
                out[y * w2 + x] = 0xFF000000 | byt(r) << 16 | byt(g) << 8 | byt(b);
            }
        }
        return Bitmap.createBitmap(out, w2, h2, Bitmap.Config.ARGB_8888);
    }

    private static void taps(float f, int n, int[] at, float[] k) {
        int i = (int) Math.floor(f);
        float t = f - i;
        for (int j = 0; j < 4; j++) at[j] = Math.max(0, Math.min(n - 1, i - 1 + j));
        k[0] = ((-0.5f * t + 1) * t - 0.5f) * t;
        k[1] = (1.5f * t - 2.5f) * t * t + 1;
        k[2] = ((-1.5f * t + 2) * t + 0.5f) * t;
        k[3] = (0.5f * t - 0.5f) * t * t;
    }

    private static int byt(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    /** What Home's blurred background is made from: the teams' colours from side to side, deep, midnight on the left. */
    private static Bitmap light(int home, int away) {
        Bitmap b = Bitmap.createBitmap(128, 72, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 128, 0, new int[]{0xFF12122C, deep(home), deep(away)}, new float[]{0.1f, 0.5f, 0.95f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 128, 72, p);
        return b;
    }

    private static int deep(int c) {
        return Color.rgb((Color.red(c) * 55 + 18 * 45) / 100, (Color.green(c) * 55 + 18 * 45) / 100, (Color.blue(c) * 55 + 44 * 45) / 100);
    }
}
