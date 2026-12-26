package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Arrays;

/**
 * Home's big picture for a game of Versa TV's row, made from the game's own poster: the two players and their sofa
 * lifted off the pale wall and set between the heading and the camera, in the light of their teams' colours, with
 * nothing of the poster's words. (The poster enlarged over the whole hero cut the players off and left the wall
 * glaring behind the heading.) All of it off the main thread, once a poster.
 */
final class VersaScene {
    private VersaScene() {}

    /** The hero view's shape (HomeV2.heroView), and in it: the players' left, the top of the taller head, their width. */
    static final int W = 1400, H = 720, X = 184, Y = 70, WIDE = 660;
    /** The picture's foot dissolves between these: the row's heading is at 466, its posters from 490. */
    static final int FOOT = 370, END = 474;

    /** The picture and the two teams' colours in it. */
    static final class Scene {
        Bitmap picture, light;
        int home, away;
    }

    /** The scene from a poster (its see-through edge already off), drawn s to a design pixel; null when it shows no players. */
    static Scene make(Bitmap poster, float s) {
        int w = poster.getWidth(), h = poster.getHeight();
        if (w < 120 || h < w) return null;
        int[] px = new int[w * h];
        poster.getPixels(px, 0, w, 0, 0, w, h);
        int[] wall = wall(px, w, h);
        if (wall == null) return null;
        int top = (wall[0] + wall[1]) / 2, ch = h - top;
        int[] cut = Arrays.copyOfRange(px, top * w, px.length);
        if (!lift(cut, w, ch)) return null;
        Scene out = new Scene();
        out.home = colour(cut, w, ch, 0, w / 2);
        out.away = colour(cut, w, ch, w / 2, w);
        Bitmap players = Bitmap.createBitmap(cut, w, ch, Bitmap.Config.ARGB_8888);
        out.picture = draw(players, wall[1] - top, out.home, out.away, s);
        players.recycle();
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

    private static int grey(int c) {
        return (Color.red(c) * 77 + Color.green(c) * 150 + Color.blue(c) * 29) >> 8;
    }

    /**
     * Pure: the wall made see-through in px (from the plain band down): followed from the top, a pixel at a time, as
     * long as it stays within the wall's own slow shading; then small bites closed (a white cuff against the wall),
     * the pale fringe trimmed, only what hangs together with the sofa kept, its edge softened. False when what is
     * left does not look like two players on a sofa (then no picture is better than a torn one).
     */
    static boolean lift(int[] px, int w, int h) {
        int n = w * h, limit = Math.round(h * 0.55f);
        boolean[] wall = new boolean[n];
        float[] vr = new float[n], vg = new float[n], vb = new float[n];
        int[] queue = new int[n];
        int head = 0, tail = 0;
        for (int x = 0; x < w; x++) {
            wall[x] = true;
            vr[x] = Color.red(px[x]);
            vg[x] = Color.green(px[x]);
            vb[x] = Color.blue(px[x]);
            queue[tail++] = x;
        }
        while (head < tail) {
            int i = queue[head++], x = i % w, y = i / w;
            for (int k = 0; k < 4; k++) {
                int u = x + (k == 0 ? 1 : k == 1 ? -1 : 0), v = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (u < 0 || u >= w || v < 0 || v >= limit) continue;
                int j = v * w + u;
                if (wall[j]) continue;
                float dr = Color.red(px[j]) - vr[i], dg = Color.green(px[j]) - vg[i], db = Color.blue(px[j]) - vb[i];
                if (Math.max(Math.abs(dr), Math.max(Math.abs(dg), Math.abs(db))) >= 12 || (dr + dg + db) / 3 >= 6.6f) continue;
                wall[j] = true;
                vr[j] = vr[i] + dr * 0.12f;
                vg[j] = vg[i] + dg * 0.12f;
                vb[j] = vb[i] + db * 0.12f;
                queue[tail++] = j;
            }
        }
        boolean[] body = new boolean[n];
        for (int i = 0; i < n; i++) body[i] = !wall[i];
        int r = Math.max(2, Math.round(w * 4 / 291f));
        boolean[] closed = not(grow(not(grow(body, w, h, r)), w, h, r));
        for (int i = 0; i < n; i++) {
            // A bite is closed where it is whiter than the wall round it (a cuff, a stripe), not a chink of wall by a neck.
            if (closed[i] && !body[i] && (vr[i] + vg[i] + vb[i]) / 3 + 1.5f > (Color.red(px[i]) + Color.green(px[i]) + Color.blue(px[i])) / 3f) closed[i] = false;
        }
        boolean[] trimmed = not(grow(not(closed), w, h, 1));
        boolean[] keep = new boolean[n];
        head = tail = 0;
        for (int x = 0; x < w; x++) {
            int i = (h - 1) * w + x;
            keep[i] = true;
            queue[tail++] = i;
        }
        while (head < tail) {
            int i = queue[head++], x = i % w, y = i / w;
            for (int k = 0; k < 4; k++) {
                int u = x + (k == 0 ? 1 : k == 1 ? -1 : 0), v = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                if (u < 0 || u >= w || v < 0 || v >= h) continue;
                int j = v * w + u;
                if (!trimmed[j] || keep[j]) continue;
                keep[j] = true;
                queue[tail++] = j;
            }
        }
        if (!likely(keep, w, limit)) return false;
        // The edge's own colour from a little further in: no pale line round a player on a dark background.
        boolean[] core = not(grow(not(keep), w, h, 1));
        for (int pass = 0; pass < 3; pass++) {
            boolean[] next = core.clone();
            int[] was = px.clone();
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (core[i]) continue;
                int cr = 0, cg = 0, cb = 0, c = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int u = x + dx, v = y + dy;
                    if (u < 0 || u >= w || v < 0 || v >= h || !core[v * w + u]) continue;
                    int p = was[v * w + u];
                    cr += Color.red(p);
                    cg += Color.green(p);
                    cb += Color.blue(p);
                    c++;
                }
                if (c == 0) continue;
                px[i] = Color.rgb(cr / c, cg / c, cb / c);
                next[i] = true;
            }
            core = next;
        }
        int[] kernel = {1, 2, 1, 2, 4, 2, 1, 2, 1};
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = 0, k = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++, k++) {
                int u = Math.min(w - 1, Math.max(0, x + dx)), v = Math.min(h - 1, Math.max(0, y + dy));
                if (keep[v * w + u]) a += kernel[k];
            }
            px[y * w + x] = (px[y * w + x] & 0xFFFFFF) | (a * 255 / 16) << 24;
        }
        return true;
    }

    /** Pure: two people stand out above the sofa: some of the band over it is see-through, some is not, on both sides. */
    private static boolean likely(boolean[] keep, int w, int limit) {
        for (int side = 0; side < 2; side++) {
            int on = 0, all = 0;
            for (int y = 0; y < limit / 2; y++) for (int x = side * w / 2; x < (side + 1) * w / 2; x++, all++) if (keep[y * w + x]) on++;
            if (on < all * 0.04f || on > all * 0.75f) return false;
        }
        return true;
    }

    private static boolean[] not(boolean[] m) {
        boolean[] o = new boolean[m.length];
        for (int i = 0; i < m.length; i++) o[i] = !m[i];
        return o;
    }

    /** The mask grown by a disc of radius r. */
    private static boolean[] grow(boolean[] m, int w, int h, int r) {
        boolean[] o = m.clone();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            // (only the edge of the mask has anything to add)
            if (!m[i] || x > 0 && x < w - 1 && y > 0 && y < h - 1 && m[i - 1] && m[i + 1] && m[i - w] && m[i + w]) continue;
            for (int dy = -r; dy <= r; dy++) for (int dx = -r; dx <= r; dx++) {
                int u = x + dx, v = y + dy;
                if (dx * dx + dy * dy <= r * r + 1 && u >= 0 && u < w && v >= 0 && v < h) o[v * w + u] = true;
            }
        }
        return o;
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
        if (sum < 1 || strong < seen * 0.04f) return 0xFF7F8CA8;
        Color.RGBToHSV((int) (r / sum), (int) (g / sum), (int) (b / sum), hsv);
        hsv[1] = hsv[1] < 0.2f ? hsv[1] : Math.min(0.85f, hsv[1] * 1.1f);
        hsv[2] = Math.max(0.55f, Math.min(0.8f, hsv[2] * 1.35f));
        return Color.HSVToColor(hsv);
    }

    private static Bitmap draw(Bitmap players, int headAt, int home, int away, float s) {
        Bitmap out = Bitmap.createBitmap(Math.round(W * s), Math.round(H * s), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.scale(s, s);
        float k = WIDE / (float) players.getWidth();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        // The light behind each player.
        glow(c, p, X + WIDE * 0.26f, 270, 345, home);
        glow(c, p, X + WIDE * 0.76f, 270, 345, away);
        int layer = c.saveLayer(0, 0, W, H, null);
        p.setShader(null);
        Bitmap big = smooth(players, Math.round(players.getWidth() * k * s), Math.round(players.getHeight() * k * s));
        c.drawBitmap(big, null, new RectF(X, Y - headAt * k, X + WIDE, Y - headAt * k + players.getHeight() * k), p);
        big.recycle();
        // The sofa's cut ends and the feet dissolve into the background.
        Paint m = new Paint();
        m.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        m.setShader(new LinearGradient(X, 0, X + WIDE, 0, new int[]{0x00000000, 0xFF000000, 0xFF000000, 0x00000000}, new float[]{0f, 0.09f, 0.91f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, m);
        c.restoreToCount(layer);
        m.setShader(new LinearGradient(0, FOOT, 0, END, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, m);
        return out;
    }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int colour) {
        int rgb = colour & 0xFFFFFF;
        p.setShader(new RadialGradient(x, y, r, new int[]{0x9E000000 | rgb, 0x52000000 | rgb, rgb}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    /** Enlarged in two steps, the second lightly sharpened: a small poster's players clear at the hero's size. */
    private static Bitmap smooth(Bitmap src, int w, int h) {
        Bitmap b = Bitmap.createScaledBitmap(src, Math.max(1, w), Math.max(1, h), true);
        if (w <= src.getWidth() * 1.2f) return b == src ? src.copy(Bitmap.Config.ARGB_8888, false) : b;
        int bw = b.getWidth(), bh = b.getHeight(), r = Math.max(1, Math.round(w / (float) src.getWidth() * 0.7f));
        int[] px = new int[bw * bh], out;
        b.getPixels(px, 0, bw, 0, 0, bw, bh);
        out = px.clone();
        for (int y = r; y < bh - r; y++) for (int x = r; x < bw - r; x++) {
            int i = y * bw + x, c = px[i], a = Color.alpha(c);
            int l = px[i - r], t = px[i + r], u = px[i - r * bw], d = px[i + r * bw];
            // Inside a player only: the soft edge is left as it is.
            if (a < 250 || Color.alpha(l) < 250 || Color.alpha(t) < 250 || Color.alpha(u) < 250 || Color.alpha(d) < 250) continue;
            out[i] = Color.rgb(sharp(Color.red(c), Color.red(l) + Color.red(t) + Color.red(u) + Color.red(d)),
                    sharp(Color.green(c), Color.green(l) + Color.green(t) + Color.green(u) + Color.green(d)),
                    sharp(Color.blue(c), Color.blue(l) + Color.blue(t) + Color.blue(u) + Color.blue(d)));
        }
        Bitmap done = Bitmap.createBitmap(out, bw, bh, Bitmap.Config.ARGB_8888);
        b.recycle();
        return done;
    }

    private static int sharp(int v, int four) {
        return Math.max(0, Math.min(255, Math.round(v + (v - four / 4f) * 0.55f)));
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
