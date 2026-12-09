package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * A football match's picture, the same in Homefield TV and the phone app, in the manner of a sports channel's guide and
 * promo pictures (made our own: nothing of anyone's taken, no channel's name or mark): the two clubs' kit colours either
 * side of a slanted split, lit softly from above with a light behind each side, and either
 *
 * <pre>
 *   CRESTS   each club's crest large on its own side, a small "v" between them, the kick-off under it
 *   PLAYERS  one featured player of each club cut out over his side (the feed's own photo, never a drawn person), the
 *            crests small either side of the "v" at their feet, the kick-off at the top
 * </pre>
 *
 * with the competition's icon small at the top. PLAYERS only when both clubs have a player's cut-out; else CRESTS (a crest
 * not there: a plain shield). Drawn once for a match and a size, off the main thread, with Canvas alone (gradients,
 * paths and the pictures handed in: no blur, nothing per frame); the hosts keep what it makes (Pics, ProgPics). Lite
 * leaves out the light's beams, the seam's glow and the crests' shadows.
 */
public final class MatchArt {
    private MatchArt() {}

    public static final int CRESTS = 0, PLAYERS = 1;
    /** Where the split is across the picture: the middle for a picture seen whole; toward the right in a guide's place. */
    public static final float CENTRE = 0.5f, GUIDE = 0.6f;
    /** A club's colour when none is known. */
    public static final int NEUTRAL = 0xFF3A4150;

    /** One side of the game: its crest, its kit colour, its featured player's cut-out (null for none). */
    public static final class Side {
        public final Bitmap crest, player;
        public final int colour;

        public Side(Bitmap crest, int colour, Bitmap player) {
            this.crest = crest;
            this.colour = colour;
            this.player = player;
        }
    }

    // ---- pure ---------------------------------------------------------------------------------------------------------

    /** Pure: the look for the two sides: PLAYERS when each has a player's cut-out, else CRESTS. */
    public static int look(Side home, Side away) {
        return home != null && away != null && usable(home.player) && usable(away.player) ? PLAYERS : CRESTS;
    }

    /**
     * Pure: the two kit colours to draw {home, away}: each club's (NEUTRAL for none), the away side's second colour when
     * the two are too close to tell apart (Arsenal's red against Liverpool's), else the away side's darkened.
     */
    public static int[] kits(int home, int away, int awayAlt) {
        int h = home == 0 ? NEUTRAL : 0xFF000000 | home, a = away == 0 ? NEUTRAL : 0xFF000000 | away;
        if (near(ground(h), ground(a))) {
            if (awayAlt != 0 && !near(ground(h), ground(0xFF000000 | awayAlt))) a = 0xFF000000 | awayAlt;
            else a = shade(a, 0.45f);
        }
        return new int[]{h, a};
    }

    /** Pure: whether two colours are too close to tell apart side by side. */
    static boolean near(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return dr * dr + dg * dg + db * db < 70 * 70;
    }

    /**
     * Pure: a kit colour as the picture's ground: a white or near-white kit a cool silver (white words and crests still
     * read on it), a black one a deep charcoal, a colour kept bright but never glaring.
     */
    public static int ground(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF, max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (min > 190) return 0xFF8E97A8;
        if (max < 28) return 0xFF23272F;
        float k = max <= 205 ? 1f : 205f / max;
        return Color.rgb(Math.round(r * k), Math.round(g * k), Math.round(b * k));
    }

    /** Pure: where each side's crest (or player) stands across the picture, as a share of its width {home, away}. */
    public static float[] centres(int look, float mid) {
        float spread = look == PLAYERS ? Math.min(mid, 1f - mid) * 0.56f : Math.min(mid, 1f - mid) * 0.5f;
        return new float[]{mid - spread, mid + spread};
    }

    // ---- drawn ----------------------------------------------------------------------------------------------------------

    /**
     * The match's picture, w x h (16:9 is what it is made for): the sides' colours split at mid (CENTRE, GUIDE), the
     * competition's icon (null for none), label under the "v" ("20:00"; "" for none). Opaque.
     */
    public static Bitmap draw(Side home, Side away, Bitmap comp, String label, float mid, boolean lite, int w, int h) {
        Bitmap b = Bitmap.createBitmap(Math.max(2, w), Math.max(2, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        float W = b.getWidth(), H = b.getHeight(), u = H / 100f;
        int look = look(home, away);
        int hc = ground(home == null ? NEUTRAL : home.colour), ac = ground(away == null ? NEUTRAL : away.colour);
        float top = W * (mid + 0.065f), foot = W * (mid - 0.065f);

        // The two sides, each lit from its outer top corner and deepening toward the split's foot (over a solid ground,
        // so the split's soft edge is never see-through).
        c.drawColor(shade(hc, 0.6f));
        Path left = new Path(), right = new Path();
        left.moveTo(0, 0);
        left.lineTo(top, 0);
        left.lineTo(foot, H);
        left.lineTo(0, H);
        left.close();
        right.moveTo(top, 0);
        right.lineTo(W, 0);
        right.lineTo(W, H);
        right.lineTo(foot, H);
        right.close();
        p.setShader(new LinearGradient(0, 0, top, H, new int[]{lift(hc, 1.22f), hc, shade(hc, 0.42f)}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        c.drawPath(left, p);
        p.setShader(new LinearGradient(W, 0, foot, H, new int[]{lift(ac, 1.22f), ac, shade(ac, 0.42f)}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        c.drawPath(right, p);

        // Soft light: a wash from above the middle, a glow behind each side's crest or player.
        float[] at = centres(look, mid);
        float glowY = look == PLAYERS ? 0.42f * H : 0.48f * H;
        p.setShader(new RadialGradient(W * mid, -0.2f * H, 1.05f * H, 0x47FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        for (float x : at) {
            p.setShader(new RadialGradient(W * x, glowY, 0.55f * H, 0x3DFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(W * x, glowY, 0.55f * H, p);
        }
        if (!lite) beams(c, p, W, H, top, foot, u);

        // The players, standing on the picture's foot, under the shade that grounds them.
        if (look == PLAYERS) {
            player(c, home.player, W * at[0], W, H);
            player(c, away.player, W * at[1], W, H);
        }
        p.setShader(new LinearGradient(0, H * (look == PLAYERS ? 0.5f : 0.6f), 0, H, 0x00000000, 0x9E000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);

        // The split: a fine light line (with a soft glow round it in Full).
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        if (!lite) {
            p.setStrokeWidth(4.5f * u);
            p.setColor(0x1CFFFFFF);
            c.drawLine(top, 0, foot, H, p);
        }
        p.setStrokeWidth(Math.max(1f, 0.7f * u));
        p.setColor(0x99FFFFFF);
        c.drawLine(top, 0, foot, H, p);
        p.setStyle(Paint.Style.FILL);

        // The crests, the "v" and the kick-off.
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
        if (look == PLAYERS) {
            float cy = 0.8f * H, size = 24f * u, by = W * Math.min(mid, 1f - mid) * 0.22f;
            crest(c, p, home.crest, W * mid - by, cy, size, lite);
            crest(c, p, away.crest, W * mid + by, cy, size, lite);
            versus(c, p, text, W * mid, cy, 5.2f * u);
            pill(c, p, text, label, W * mid, 0.27f * H, u);
        } else {
            float size = 56f * u;
            crest(c, p, home == null ? null : home.crest, W * at[0], 0.5f * H, size, lite);
            crest(c, p, away == null ? null : away.crest, W * at[1], 0.5f * H, size, lite);
            versus(c, p, text, W * mid, 0.5f * H, 7f * u);
            pill(c, p, text, label, W * mid, 0.68f * H, u);
        }
        icon(c, p, comp, W * mid, 0.13f * H, 12f * u);

        // The edges a little darker, as a lens has them.
        p.setShader(new RadialGradient(W * 0.5f, H * 0.5f, Math.max(W, H) * 0.72f, new int[]{0x00000000, 0x00000000, 0x66000000},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        return b;
    }

    /** Light's beams from above, slanted as the split is: two on each side, faint, fading as they come down. */
    private static void beams(Canvas c, Paint p, float W, float H, float top, float foot, float u) {
        float slant = top - foot;
        float[][] bands = {{-0.30f, 9f}, {-0.16f, 4f}, {0.14f, 5f}, {0.27f, 10f}};
        for (float[] band : bands) {
            float x = top + band[0] * W, bw = band[1] * u;
            Path beam = new Path();
            beam.moveTo(x, 0);
            beam.lineTo(x + bw, 0);
            beam.lineTo(x + bw - slant, H);
            beam.lineTo(x - slant, H);
            beam.close();
            p.setShader(new LinearGradient(0, 0, 0, H * 0.85f, 0x24FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(beam, p);
        }
        p.setShader(null);
    }

    private static boolean usable(Bitmap b) {
        return b != null && !b.isRecycled() && b.getWidth() > 1 && b.getHeight() > 1;
    }

    /** A player's cut-out standing on the foot at cx, as tall as the picture lets him (never wider than 40 % of it). */
    private static void player(Canvas c, Bitmap pic, float cx, float W, float H) {
        float k = Math.min(H * 0.98f / pic.getHeight(), W * 0.4f / pic.getWidth());
        float pw = pic.getWidth() * k, ph = pic.getHeight() * k;
        Paint q = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(pic, null, new RectF(cx - pw / 2f, H - ph, cx + pw / 2f, H), q);
    }

    /** A crest centred at cx, cy in a box size x size, a soft shadow under it (Full); none: a plain shield. */
    private static void crest(Canvas c, Paint p, Bitmap crest, float cx, float cy, float size, boolean lite) {
        if (!lite) {
            Matrix m = new Matrix();
            m.setScale(1f, 0.3f, cx, cy + size * 0.48f);
            RadialGradient g = new RadialGradient(cx, cy + size * 0.48f, size * 0.5f, 0x70000000, 0x00000000, Shader.TileMode.CLAMP);
            g.setLocalMatrix(m);
            p.setShader(g);
            c.drawRect(cx - size * 0.6f, cy + size * 0.3f, cx + size * 0.6f, cy + size * 0.66f, p);
            p.setShader(null);
        }
        if (usable(crest)) {
            float k = Math.min(size / crest.getWidth(), size / crest.getHeight());
            float cw = crest.getWidth() * k, ch = crest.getHeight() * k;
            Paint q = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            c.drawBitmap(crest, null, new RectF(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f), q);
            return;
        }
        Path s = new Path();
        float w = size * 0.4f, t = cy - size * 0.46f;
        s.moveTo(cx - w, t);
        s.lineTo(cx + w, t);
        s.lineTo(cx + w, cy + size * 0.05f);
        s.cubicTo(cx + w, cy + size * 0.3f, cx + w * 0.4f, cy + size * 0.42f, cx, cy + size * 0.5f);
        s.cubicTo(cx - w * 0.4f, cy + size * 0.42f, cx - w, cy + size * 0.3f, cx - w, cy + size * 0.05f);
        s.close();
        p.setColor(0x38FFFFFF);
        c.drawPath(s, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.03f);
        p.setColor(0x8CFFFFFF);
        c.drawPath(s, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** The small "v" on a dark disc with a fine ring. */
    private static void versus(Canvas c, Paint p, Paint text, float cx, float cy, float r) {
        p.setColor(0xA6101318);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, r * 0.08f));
        p.setColor(0x66FFFFFF);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.FILL);
        text.setTextSize(r * 1.25f);
        text.setColor(0xFFFFFFFF);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText("v", cx, cy - (fm.ascent + fm.descent) / 2f - r * 0.06f, text);
    }

    /** Words in a small dark pill centred at cx, cy (the kick-off); nothing for "". */
    private static void pill(Canvas c, Paint p, Paint text, String words, float cx, float cy, float u) {
        if (words == null || words.trim().isEmpty()) return;
        text.setTextSize(5.6f * u);
        text.setColor(0xFFFFFFFF);
        float tw = text.measureText(words), ph = 9f * u, pw = tw + 6f * u;
        RectF r = new RectF(cx - pw / 2f, cy - ph / 2f, cx + pw / 2f, cy + ph / 2f);
        p.setColor(0xB3101318);
        c.drawRoundRect(r, ph / 2f, ph / 2f, p);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(words, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }

    /** The competition's icon, small, on a soft dark chip so a coloured logo reads on any kit. */
    private static void icon(Canvas c, Paint p, Bitmap icon, float cx, float cy, float size) {
        if (!usable(icon)) return;
        float k = Math.min(size / icon.getWidth(), size / icon.getHeight());
        float iw = icon.getWidth() * k, ih = icon.getHeight() * k, pad = size * 0.22f;
        RectF chip = new RectF(cx - iw / 2f - pad, cy - ih / 2f - pad, cx + iw / 2f + pad, cy + ih / 2f + pad);
        p.setColor(0x4D000000);
        c.drawRoundRect(chip, pad * 1.4f, pad * 1.4f, p);
        Paint q = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(icon, null, new RectF(cx - iw / 2f, cy - ih / 2f, cx + iw / 2f, cy + ih / 2f), q);
    }

    private static int lift(int c, float k) {
        return Color.rgb(Math.min(255, Math.round(((c >> 16) & 0xFF) * k)), Math.min(255, Math.round(((c >> 8) & 0xFF) * k)),
                Math.min(255, Math.round((c & 0xFF) * k)));
    }

    private static int shade(int c, float k) {
        return Color.rgb(Math.round(((c >> 16) & 0xFF) * k), Math.round(((c >> 8) & 0xFF) * k), Math.round((c & 0xFF) * k));
    }
}
