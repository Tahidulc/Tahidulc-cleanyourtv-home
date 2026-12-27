package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A channel's, a film's or a series' card in Versa TV's row, drawn as one of Versa TV's own posters (the owner, 26 December: "make the live
 * channels more in theme with the versa app"): the same pale studio wall, ON NOW where the competition stands, the
 * channel's logo where the crests are, the programme in the date's capitals, its times in red, and below them the
 * programme's picture coming out of the wall. Drawn off the main thread.
 */
final class VersaNow {
    private VersaNow() { }

    /** A card's address: versanow:heading|picture|logo|times|title (HomeV2.fetch draws it). */
    static final String ART = "versanow:", NOW = "ON NOW";
    /** The poster's own measure, as Versa TV's (291 wide), and where the picture starts. */
    private static final int W = 291, PIC = 146, INK = 0xFF23242E, RED = 0xFFD3203A;

    private static Typeface bold;

    /** The posters' own lettering (Montserrat, from the shared overlays). */
    static synchronized Typeface bold(android.content.Context c) {
        if (bold == null) {
            try {
                bold = Typeface.createFromAsset(c.getAssets(), "broadcast/fonts/Montserrat-700.ttf");
            } catch (RuntimeException e) {
                bold = Typeface.DEFAULT_BOLD;
            }
        }
        return bold;
    }

    static String spec(String heading, String picture, String logo, String times, String title) {
        return ART + heading + "|" + picture + "|" + (logo == null ? "" : logo) + "|" + times + "|" + title;
    }

    /** {heading, picture, logo, times, title}. */
    static String[] parts(String spec) {
        return spec.substring(ART.length()).split("\\|", 5);
    }

    /** The card at width by high; picture must be there, logo may be null (then the channel is only in the heading). */
    static Bitmap draw(String heading, Bitmap picture, Bitmap logo, String times, String title, int width, int high, Typeface bold) {
        Bitmap out = Bitmap.createBitmap(width, high, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float k = width / (float) W, h = high / k;
        c.scale(k, k);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        p.setShader(new RadialGradient(W * 0.55f, 120, 300, new int[]{0xFFEBE9E4, 0xFFE0DFDA, 0xFFCFCDC8}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, h, p);
        p.setShader(null);
        // The picture, filling the lower part, its top melting into the wall.
        RectF at = new RectF(0, PIC, W, h);
        int layer = c.saveLayer(at, null);
        c.drawBitmap(picture, crop(picture, at.width() / at.height()), at, p);
        Paint m = new Paint();
        m.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        m.setShader(new LinearGradient(0, PIC, 0, PIC + 46, new int[]{0x00000000, 0x66000000, 0xFF000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(at, m);
        c.restoreToCount(layer);
        // ON NOW, with its dot, as a competition's line.
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTypeface(bold);
        t.setColor(INK);
        t.setTextSize(12.5f);
        t.setLetterSpacing(0.05f);
        boolean live = NOW.equals(heading);
        float w = t.measureText(heading), x = (W - w - (live ? 14 : 0)) / 2;
        p.setColor(RED);
        if (live) c.drawCircle(x + 4, 28, 4, p);
        c.drawText(heading, x + (live ? 14 : 0), 32.4f, t);
        if (logo != null) logo(c, logo, new RectF(80, 43, W - 80, 87), p);
        // The programme, on two lines at most, then its times.
        // (Without a logo the title takes its place, larger.)
        t.setTextSize(logo == null ? 21 : 14.5f);
        t.setLetterSpacing(0.02f);
        List<String> lines = lines(title.toUpperCase(Locale.UK), t, W - 36);
        float y = logo != null ? 108 : lines.size() == 1 ? 78 : 66, step = logo == null ? 24 : 17;
        for (String l : lines) {
            c.drawText(l, (W - t.measureText(l)) / 2, y, t);
            y += step;
        }
        t.setTextSize(11);
        t.setColor(RED);
        t.setTextSkewX(-0.2f);
        c.drawText(times, (W - t.measureText(times)) / 2, y - 0.5f, t);
        return out;
    }

    /** Pure but for measuring: the title on one line or two, the second cut short with an ellipsis. */
    static List<String> lines(String s, Paint t, float wide) {
        List<String> out = new ArrayList<>();
        String line = "";
        String[] words = s.trim().split("\\s+");
        int i = 0;
        for (; i < words.length; i++) {
            String next = line.isEmpty() ? words[i] : line + " " + words[i];
            if (!line.isEmpty() && t.measureText(next) > wide) {
                if (out.size() == 1) break;
                out.add(line);
                next = words[i];
            }
            line = next;
        }
        boolean cut = i < words.length;
        if (cut) line += "\u2026";
        while (t.measureText(line) > wide && line.length() > 2) line = line.substring(0, line.length() - 2).trim() + "\u2026";
        out.add(line);
        return out;
    }

    /** The logo whole in its box; a pale one (made for a dark ground) in the poster's ink. */
    private static void logo(Canvas c, Bitmap b, RectF box, Paint p) {
        int[] ink = ink(b);
        if (ink == null) return;
        Rect from = new Rect(ink[0], ink[1], ink[2], ink[3]);
        float k = Math.min(box.width() / from.width(), box.height() / from.height());
        float w = from.width() * k / 2, h = from.height() * k / 2;
        if (ink[4] == 1) p.setColorFilter(new PorterDuffColorFilter(INK, PorterDuff.Mode.SRC_IN));
        c.drawBitmap(b, from, new RectF(box.centerX() - w, box.centerY() - h, box.centerX() + w, box.centerY() + h), p);
        p.setColorFilter(null);
    }

    /** Pure: a logo's drawn part {left, top, right, bottom, 1 when it is nearly all white}; null when empty. */
    static int[] ink(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), l = w, t = h, r = -1, o = -1, seen = 0, pale = 0;
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = px[y * w + x];
            if (Color.alpha(c) < 40) continue;
            l = Math.min(l, x);
            r = Math.max(r, x);
            t = Math.min(t, y);
            o = Math.max(o, y);
            seen++;
            if (Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c))) > 185) pale++;
        }
        return r < 0 ? null : new int[]{l, t, r + 1, o + 1, pale > seen * 0.8f ? 1 : 0};
    }

    /** The part of the picture shown at this shape: the full height, across where the people and the detail are. */
    static Rect crop(Bitmap b, float shape) {
        int w = b.getWidth(), h = b.getHeight(), cw = Math.min(w, Math.round(h * shape));
        if (cw >= w) {
            int ch = Math.min(h, Math.round(w / shape));
            return new Rect(0, (h - ch) / 3, w, (h - ch) / 3 + ch);
        }
        int sw = 64, sh = 36;
        Bitmap s = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Matrix m = new Matrix();
        m.setScale(sw / (float) w, sh / (float) h);
        new Canvas(s).drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] px = new int[sw * sh];
        s.getPixels(px, 0, sw, 0, 0, sw, sh);
        s.recycle();
        int win = Math.max(1, Math.round(sw * cw / (float) w)), at = best(px, sw, sh, win);
        return new Rect(Math.min(w - cw, at * w / sw), 0, Math.min(w - cw, at * w / sw) + cw, h);
    }

    /** Pure: the first column of the window of win columns with the most skin and detail in it, the middle preferred. */
    static int best(int[] px, int w, int h, int win) {
        double[] col = new double[w];
        double all = 1e-6;
        for (int x = 1; x < w; x++) {
            for (int y = 1; y < h; y++) {
                int c = px[y * w + x], a = px[y * w + x - 1], u = px[(y - 1) * w + x];
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                boolean skin = r > 125 && g > 70 && b > 50 && r > g + 15 && g > b && r - b < 125;
                col[x] += (Math.abs(g - Color.green(a)) + Math.abs(g - Color.green(u))) / 90.0 + (skin ? 2 : 0);
            }
            all += col[x];
        }
        int best = 0;
        double top = -1;
        for (int f = 0; f + win <= w; f++) {
            double sum = 0;
            for (int x = f; x < f + win; x++) sum += col[x] * (1 - 0.85 * Math.abs(x + 0.5 - f - win / 2.0) / (win / 2.0));
            sum -= all * 0.10 * Math.abs(f + win / 2.0 - w / 2.0) / (w / 2.0);
            if (sum > top) {
                top = sum;
                best = f;
            }
        }
        return best;
    }
}
