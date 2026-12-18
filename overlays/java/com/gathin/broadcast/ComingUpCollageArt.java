package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.time.ZoneId;
import java.util.Random;

/**
 * Coming up's collage poster drawn (ComingUpCollage: what and when), once, off the main thread, onto a bitmap the size it
 * is shown: the home club's ground in high-contrast black and white, torn into pieces on white paper (the city high on
 * the left, a stand's roof high on the right, the ground across the lower half, two small torn inserts), floodlight beams
 * and haze, the home club's colour as light from the left and the away club's from the right, its two players from their
 * match photos (Coming up's own, ComingUpPhotos: placed by their eyes, the whole head in, faded into the collage, a film
 * grade), the competition's mark at the top left, both crests with a "v" near the foot, bold white diagonal stripes, the
 * day and time and the channel (its logo where the family's playlist has one, else its name) on a pill, a vignette and a
 * little grain. No words of "coming up" on it: the pop-up's label tab says that.
 */
public final class ComingUpCollageArt {
    private ComingUpCollageArt() {}

    /** What the poster is made of (each picture a copy of its own, null for none; the caller lets them go after). */
    public static final class Inputs {
        public Bitmap stadium, homePhoto, awayPhoto, homeCrest, awayCrest, compLogo, channelLogo;
        /** Each player's eyes in his photo (its own px: the photo as decoded, inSample applied), from ComingUpPhotos. */
        public float homeCx, homeCy, homeEd, awayCx, awayCy, awayEd;
        public int homeKit, awayKit;
        public String comp = "", compSlug = "", channel = "";
        /** The competition's colour the free ground is tinted in (0: BroadcastPop.compColour of compSlug and comp). */
        public int compColour;
        /** The kick-off, and the moment the poster is drawn at (the pill's "TODAY" or "TOMORROW"). */
        public long start, now = System.currentTimeMillis();
        public ZoneId zone = ZoneId.systemDefault();
    }

    static final int PAPER = 0xFFECE9E2, NAVY = 0xFF132257, STRIPE = 0xFFF4F4F0;

    /** A player's match photo decoded from its kept file at about the size drawn: {bitmap, its eyes' x, y, gap}. */
    public static Object[] decode(ComingUpPhotos.Found f, float ed) {
        if (f == null || f.file == null || f.ed <= 0f) return null;
        int sample = 1;
        // drawn with his eyes ed px apart: decoded no more than twice that
        while (f.ed / (sample * 2) >= ed * 2f && sample < 16) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(f.file, o);
        if (b == null) return null;
        float s = b.getWidth() / (float) Math.max(1, f.w);
        return new Object[]{b, f.cx * s, f.cy * s, f.ed * s};
    }

    /**
     * The poster for p made now, w px wide, from what the device has (off the main thread: it may fetch): its two players'
     * match photos (ComingUpPhotos; without both: null, it doesn't come), the home club's ground (Stadiums), the crests,
     * the competition's logo and the channel's (PlayerFaces' cache). Everything but the poster let go after.
     */
    public static Bitmap make(Context ctx, ComingUp.Panel p, int w, ZoneId zone) {
        return make(ctx, p, w, zone, POSTER);
    }

    /** As make, laid out as l (Coming up's panels: PANEL). */
    public static Bitmap make(Context ctx, ComingUp.Panel p, int w, ZoneId zone, Layout l) {
        if (p == null || w <= 0 || !ComingUpCollage.photos(p)) return null;
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        Inputs in = new Inputs();
        float k = w / ComingUpCollage.W;
        Object[] home = decode(ComingUpPhotos.found(p, false), 72f * k), away = decode(ComingUpPhotos.found(p, true), 72f * k);
        try {
            if (home == null || away == null) return null;
            in.homePhoto = (Bitmap) home[0];
            in.homeCx = (float) home[1];
            in.homeCy = (float) home[2];
            in.homeEd = (float) home[3];
            in.awayPhoto = (Bitmap) away[0];
            in.awayCx = (float) away[1];
            in.awayCy = (float) away[2];
            in.awayEd = (float) away[3];
            in.homeKit = p.homeKit;
            in.awayKit = p.awayKit;
            in.comp = p.comp;
            in.compSlug = p.compSlug == null ? "" : p.compSlug;
            in.channel = p.channel;
            in.start = p.start;
            in.zone = zone;
            in.stadium = Stadiums.picture(app, p.venue, p.home, p.homeTeam);
            int mark = Math.max(64, Math.round(160f * k * 2f * Math.max(l.foot, l.mark)));
            in.homeCrest = PlayerFaces.picture(app, p.homeCrest, mark);
            in.awayCrest = PlayerFaces.picture(app, p.awayCrest, mark);
            in.compLogo = PlayerFaces.picture(app, p.compLogo, mark);
            in.channelLogo = PlayerFaces.picture(app, p.channelLogo, Math.max(64, Math.round(240f * k * 2f * l.foot)));
            return poster(app, in, w, l);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        } finally {
            for (Bitmap b : new Bitmap[]{in.homePhoto, in.awayPhoto, in.stadium, in.homeCrest, in.awayCrest, in.compLogo, in.channelLogo}) {
                if (b != null) b.recycle();
            }
        }
    }

    /**
     * How a poster is laid out: its design height (1080 wide), where its pill's foot is, how much bigger its foot (the
     * crests, the pill) and its mark are drawn. POSTER: the pop-up's own 4:5 poster; PANEL: Coming up's panels in the
     * collage look (ComingUpPoster's shape, its bar over the foot: the foot higher and bigger, as the panel is small).
     */
    public static final class Layout {
        public final float h, pillFoot, foot, mark;

        public Layout(float h, float pillFoot, float foot, float mark) {
            this.h = h;
            this.pillFoot = pillFoot;
            this.foot = foot;
            this.mark = mark;
        }
    }

    public static final Layout POSTER = new Layout(ComingUpCollage.H, 1262f, 1f, 1f);
    /** A panel W x H (ComingUpPoster's): its bar's top at BAR_TOP, the pill clear above it. */
    public static final Layout PANEL = new Layout(ComingUpCollage.W * ComingUpPoster.H / ComingUpPoster.W,
            ComingUpCollage.W * ComingUpPoster.BAR_TOP / ComingUpPoster.W - 30f, 1.9f, 1.7f);

    /** The poster, w px wide (4:5). Off the main thread; null when it cannot be made. */
    public static Bitmap poster(Context ctx, Inputs in, int w) {
        return poster(ctx, in, w, POSTER);
    }

    /** The poster laid out as l, w px wide (its height l's). Off the main thread; null when it cannot be made. */
    public static Bitmap poster(Context ctx, Inputs in, int w, Layout l) {
        if (w <= 0 || in == null) return null;
        int h = Math.round(w * l.h / ComingUpCollage.W);
        Bitmap out;
        try {
            out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError e) {
            return null;
        }
        Canvas c = new Canvas(out);
        float k = w / ComingUpCollage.W;
        c.scale(k, k);
        draw(ctx, c, in, k, l);
        return out;
    }

    private static void draw(Context ctx, Canvas c, Inputs in, float k, Layout l) {
        final float W = ComingUpCollage.W, H = l.h;
        // the middle moves down half as far as the foot does
        float dy = l.pillFoot - POSTER.pillFoot, mid = dy * 0.5f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        int homeLight = ComingUpCollage.light(in.homeKit), awayLight = ComingUpCollage.light(in.awayKit);

        // 1. the sky: the competition's colour, mid up high falling to dark (the free ground round the torn pieces)
        int[] sky = sky(in.compColour != 0 ? in.compColour : BroadcastPop.compColour(in.compSlug, in.comp));
        c.drawColor(sky[3]);
        p.setShader(new LinearGradient(0, 0, 0, 1012 + mid, new int[]{sky[0], sky[1], sky[2]}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);

        Bitmap st = in.stadium;
        ColorMatrixColorFilter bw = new ColorMatrixColorFilter(mono(1.9f, 0f));
        if (st != null) {
            // 2. the city high on the left, a stand's roof high on the right (torn pieces of the ground's picture)
            piece(c, st, new RectF(0.36f, 0.06f, 1f, 0.48f), -22, 188, 620, 300, 2.5f, 5, ALL, bw, 0, 0f, k);
            piece(c, st, new RectF(0.41f, 0.33f, 0.74f, 0.59f), 628, 213, 560, 300, -3f, 9, ALL, bw, 0, 0f, k);
            // 3. the ground across the lower half, torn along its top
            float gy = 678 + mid;
            piece(c, st, new RectF(0.06f, 0.19f, 0.94f, 1f), -32, gy, W + 80, H - gy + 40f, 2f, 11, TOP_ONLY,
                    new ColorMatrixColorFilter(mono(1.8f, 0f)), 0, 0f, k);
        }

        // 4. light: floodlight beams from the top, haze in the middle
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, 40f * k), BlurMaskFilter.Blur.NORMAL));
        beam(c, p, 1150, -120, 128, 26, 0x5AFFF2DC, H);
        beam(c, p, 980, -160, 116, 18, 0x46FFF2DC, H);
        beam(c, p, -80, -100, 62, 20, 0x3CFFF2DC, H);
        p.setMaskFilter(null);
        int glow = sky[4] & 0x00FFFFFF;
        p.setShader(oval(W * 0.5f, 702 + mid, W * 0.62f, 567 + mid * 0.5f, new int[]{0x40000000 | glow, 0x1C000000 | glow, glow}, new float[]{0f, 0.5f, 1f}));
        c.drawRect(0, 0, W, H, p);
        p.setXfermode(null);
        p.setShader(null);

        // 5. the clubs' light in the black and white: home from the left, away from the right
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.OVERLAY));
        p.setShader(new LinearGradient(0, 0, W * 0.62f, 0, alpha(homeLight, 0.85f), alpha(homeLight, 0f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(new LinearGradient(W * 0.38f, 0, W, 0, alpha(awayLight, 0f), alpha(awayLight, 0.8f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setXfermode(null);
        p.setShader(null);

        // 6. a small torn insert behind the players: a piece of the ground in the home club's light
        if (st != null) {
            piece(c, st, new RectF(0.31f, 0.31f, 0.72f, 0.89f), 438, 213, 300, 240, -6f, 21, ALL, new ColorMatrixColorFilter(mono(1.9f, 0f)),
                    homeLight, 0.42f, k);
        }

        // 7. the players: home on the left, away on the right, placed by their eyes, faded into the collage
        player(c, p, in.homePhoto, in.homeCx, in.homeCy, in.homeEd, 300f, 600f + mid, 72f, homeLight, k);
        player(c, p, in.awayPhoto, in.awayCx, in.awayCy, in.awayEd, 785f, 612f + mid, 72f, awayLight, k);

        // 8. a second insert over the away player's shoulder, in the away club's light
        if (st != null) {
            piece(c, st, new RectF(0.10f, 0.50f, 0.52f, 1f), 850, 828 + mid, 280, 230, 5f, 31, ALL, new ColorMatrixColorFilter(mono(1.9f, 0f)),
                    awayLight, 0.42f, k);
        }

        // 9. the foot: a dark pool behind the crests, the fall into black, the stripes (the pill's top first worked out)
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        float pillsTop = pill(ctx, null, p, t, in, l);
        float cs = Math.min(l.foot, 1.6f), crestH = 118f * cs;
        float crestCy = pillsTop - 150f * cs;
        p.setShader(oval(540, crestCy + 8f, 300 * cs, 135 * cs, new int[]{0xDB000000, 0x80000000, 0x00000000}, new float[]{0f, 0.55f, 1f}));
        c.drawRect(0, crestCy - 200f * cs, W, H, p);
        p.setShader(new LinearGradient(0, crestCy - 72f, 0, H, 0x00000000, 0x99000000, Shader.TileMode.CLAMP));
        c.drawRect(0, crestCy - 72f, W, H, p);
        p.setShader(null);
        stripes(c, p, pillsTop - 32f * l.foot, H);

        // 10. the crests and the "v"
        Typeface heavy = Outfit.at(ctx, 800), bold = Outfit.at(ctx, 700);
        crest(c, p, in.homeCrest, 540 - 88 * cs, crestCy, crestH, k);
        crest(c, p, in.awayCrest, 540 + 88 * cs, crestCy, crestH, k);
        t.setTypeface(heavy);
        t.setTextSize(40 * cs);
        t.setColor(Color.WHITE);
        t.setTextAlign(Paint.Align.CENTER);
        t.setShadowLayer(6, 0, 2, 0xC800000A);
        Paint.FontMetrics fm = t.getFontMetrics();
        c.drawText("v", 540, crestCy + 6 * cs - (fm.ascent + fm.descent) / 2f, t);

        // 11. the pill: the day and time, the channel's logo (its name only where it has none)
        pill(ctx, c, p, t, in, l);

        // 12. the competition's mark at the top left
        float m = l.mark, x = 52f * m;
        t.setShadowLayer(6, 0, 2, 0xC800000A);
        if (in.compLogo != null) {
            float lh = 70f * m, lw = lh * in.compLogo.getWidth() / Math.max(1f, in.compLogo.getHeight());
            if (lw > 150f * m) {
                lh *= 150f * m / lw;
                lw = 150f * m;
            }
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            sh.setColorFilter(new PorterDuffColorFilter(0xB0000000, PorterDuff.Mode.SRC_IN));
            sh.setMaskFilter(new BlurMaskFilter(Math.max(1f, 6f * k), BlurMaskFilter.Blur.NORMAL));
            RectF at = new RectF(x, 46 * m, x + lw, 46 * m + lh);
            c.drawBitmap(in.compLogo, null, new RectF(at.left, at.top + 3, at.right, at.bottom + 3), sh);
            c.drawBitmap(in.compLogo, null, at, p);
            x += lw + 14f * m;
        }
        String[] lines = twoLines(in.comp);
        t.setTypeface(bold);
        t.setTextSize(25 * m);
        t.setTextAlign(Paint.Align.LEFT);
        fm = t.getFontMetrics();
        float mid2 = -(fm.ascent + fm.descent) / 2f;
        float my = 81f * m;
        if (lines.length == 1) {
            c.drawText(lines[0], x, my + mid2, t);
        } else if (lines.length == 2) {
            c.drawText(lines[0], x, my - 15f * m + mid2, t);
            c.drawText(lines[1], x, my + 15f * m + mid2, t);
        }
        t.clearShadowLayer();

        // 13. the finish: a vignette, the top a little darker, a little grain
        p.setShader(oval(W / 2f, H * 0.47f, W * 0.86f, H * 0.82f, new int[]{0x00000000, 0x00000000, 0x7A000000, 0xA0000000},
                new float[]{0f, 0.52f, 0.86f, 1f}));
        c.drawRect(0, 0, W, H, p);
        p.setShader(new LinearGradient(0, 0, 0, 260, 0x59000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, 260, p);
        Bitmap grain = grain();
        if (grain != null) {
            BitmapShader gs = new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            Matrix gm = new Matrix();
            gm.setScale(1f / k, 1f / k);
            gs.setLocalMatrix(gm);
            p.setShader(gs);
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.OVERLAY));
            p.setAlpha(60);
            c.drawRect(0, 0, W, H, p);
            p.setAlpha(255);
            p.setXfermode(null);
        }
        p.setShader(null);
    }

    // ---- pieces ------------------------------------------------------------------------------------------------------

    /**
     * Pure: the sky's shades in a competition's colour: {top, middle, foot, under, haze}: a rich mid tone up high (the
     * colour a little deepened) falling to near black, so the white words, crests and mark stay clear on it; the haze in
     * the middle its colour lifted. A colour too pale to read as one (white, grey) is the royal blue's.
     */
    static int[] sky(int comp) {
        int c = comp | 0xFF000000;
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (max - min < 30) c = BroadcastPop.SKY_TOP;
        return new int[]{BoardColours.mix(c, 0xFF000000, 0.2f), BoardColours.mix(c, 0xFF000000, 0.5f), BoardColours.mix(c, 0xFF000000, 0.8f),
                BoardColours.mix(c, 0xFF000000, 0.92f), BoardColours.mix(c, 0xFFFFFFFF, 0.55f)};
    }

    static final boolean[] ALL = {true, true, true, true}, TOP_ONLY = {true, false, false, false};

    /** Pure: black and white at a contrast round the middle (lift: the blacks raised). */
    static ColorMatrix mono(float contrast, float lift) {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0f);
        float off = 128f * (1f - contrast) + lift * 255f;
        m.postConcat(new ColorMatrix(new float[]{contrast, 0, 0, 0, off, 0, contrast, 0, 0, off, 0, 0, contrast, 0, off, 0, 0, 0, 1, 0}));
        return m;
    }

    /** Pure: a player's film grade: a little less colour, deeper contrast. */
    static ColorMatrix film() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0.74f);
        float c = 1.3f, off = 255f * (0.44f - 0.5f * c);
        m.postConcat(new ColorMatrix(new float[]{c, 0, 0, 0, off + 4, 0, c, 0, 0, off, 0, 0, c, 0, off - 6, 0, 0, 0, 1, 0}));
        return m;
    }

    static int alpha(int colour, float a) {
        return (Math.round(255 * Math.max(0f, Math.min(1f, a))) << 24) | (colour & 0x00FFFFFF);
    }

    /** An oval gradient (rx by ry about cx, cy). */
    static Shader oval(float cx, float cy, float rx, float ry, int[] colours, float[] at) {
        RadialGradient g = new RadialGradient(0, 0, 1f, colours, at, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(rx, ry);
        m.postTranslate(cx, cy);
        g.setLocalMatrix(m);
        return g;
    }

    private static void beam(Canvas c, Paint p, float ox, float oy, float angle, float wide, int colour, float H) {
        double a0 = Math.toRadians(angle - wide / 2f), a1 = Math.toRadians(angle + wide / 2f);
        float r = 2400f;
        Path path = new Path();
        path.moveTo(ox, oy);
        path.lineTo(ox + r * (float) Math.cos(a0), oy + r * (float) Math.sin(a0));
        path.lineTo(ox + r * (float) Math.cos(a1), oy + r * (float) Math.sin(a1));
        path.close();
        p.setShader(new LinearGradient(0, 0, 0, H * 1.1f, colour, colour & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
    }

    /**
     * Pure: a torn edge round a w x h rectangle (the edges flagged torn: top, right, bottom, left), its ragged points as
     * a random walk (seeded: the same every time), inside the rectangle.
     */
    static Path torn(float w, float h, float amp, float step, boolean[] edges, long seed) {
        Random r = new Random(seed);
        Path path = new Path();
        int n = Math.max(2, (int) (w / step));
        float v = 0f;
        boolean first = true;
        for (int i = 0; i <= n; i++) {
            v = walk(r, v, amp);
            float x = i * w / n, y = edges[0] ? Math.abs(v) : 0f;
            if (first) path.moveTo(x, y);
            else path.lineTo(x, y);
            first = false;
        }
        n = Math.max(2, (int) (h / step));
        v = 0f;
        for (int i = 0; i <= n; i++) {
            v = walk(r, v, amp);
            path.lineTo(w - (edges[1] ? Math.abs(v) : 0f), i * h / n);
        }
        n = Math.max(2, (int) (w / step));
        v = 0f;
        for (int i = 0; i <= n; i++) {
            v = walk(r, v, amp);
            path.lineTo(w - i * w / n, h - (edges[2] ? Math.abs(v) : 0f));
        }
        n = Math.max(2, (int) (h / step));
        v = 0f;
        for (int i = 0; i <= n; i++) {
            v = walk(r, v, amp);
            path.lineTo(edges[3] ? Math.abs(v) : 0f, h - i * h / n);
        }
        path.close();
        return path;
    }

    private static float walk(Random r, float v, float amp) {
        v = v * 0.55f + (r.nextFloat() * 2f - 1f) * amp;
        return v + (r.nextFloat() < 0.25f ? (r.nextFloat() * 2f - 1f) * amp * 0.35f : 0f);
    }

    /**
     * A torn piece of src (its crop, fractions of it) w x h at x, y turned deg (clockwise), on white paper with a soft
     * shadow under it, graded (bw), tinted (a colour's share, 0: none).
     */
    static void piece(Canvas c, Bitmap src, RectF crop, float x, float y, float w, float h, float deg, long seed, boolean[] edges,
                      ColorMatrixColorFilter grade, int tint, float tintShare, float k) {
        float paper = 8f;
        c.save();
        c.translate(x + w / 2f, y + h / 2f);
        c.rotate(deg);
        c.translate(-w / 2f, -h / 2f);
        Path outer = torn(w + 2 * paper, h + 2 * paper, 6f, 7f, edges, seed + 1);
        outer.offset(edges[3] ? -paper : 0f, edges[0] ? -paper : 0f);
        if (!edges[1] || !edges[2] || !edges[3]) {
            // an edge not torn runs off the poster: the paper only where torn
            outer = torn(w + (edges[3] ? paper : 0f) + (edges[1] ? paper : 0f), h + (edges[0] ? paper : 0f) + (edges[2] ? paper : 0f),
                    6f, 7f, edges, seed + 1);
            outer.offset(edges[3] ? -paper : 0f, edges[0] ? -paper : 0f);
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        // its shadow
        Path sh = new Path(outer);
        sh.offset(6f, 10f);
        p.setColor(0x80000000);
        p.setMaskFilter(new BlurMaskFilter(Math.max(1f, 16f * k), BlurMaskFilter.Blur.NORMAL));
        c.drawPath(sh, p);
        p.setMaskFilter(null);
        // the paper
        p.setColor(PAPER);
        c.drawPath(outer, p);
        // the photo inside its own torn edge
        Path inner = torn(w, h, 9f, 7f, edges, seed + 2);
        c.save();
        c.clipPath(inner);
        Rect s = cover(src, crop, w, h);
        p.setColorFilter(grade);
        c.drawBitmap(src, s, new RectF(0, 0, w, h), p);
        p.setColorFilter(null);
        if (tint != 0 && tintShare > 0f) {
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.OVERLAY));
            p.setColor(alpha(tint, tintShare));
            c.drawRect(0, 0, w, h, p);
            p.setXfermode(null);
        }
        c.restore();
        c.restore();
    }

    /** Pure: the part of src (within crop, fractions of it) that covers a w x h box, its middle kept. */
    static Rect cover(Bitmap src, RectF crop, float w, float h) {
        float l = crop.left * src.getWidth(), t = crop.top * src.getHeight(), cw = crop.width() * src.getWidth(), ch = crop.height() * src.getHeight();
        float want = w / h;
        if (cw / ch > want) {
            float nw = ch * want;
            l += (cw - nw) / 2f;
            cw = nw;
        } else {
            float nh = cw / want;
            t += (ch - nh) * 0.4f;
            ch = nh;
        }
        return new Rect(Math.round(l), Math.round(t), Math.round(l + cw), Math.round(t + ch));
    }

    /**
     * A player's match photo with his eyes' middle at (ex, ey), ed apart (never enlarged more than ComingUpShots.MAX_UP
     * on screen: smaller then), the club's light behind him, graded, faded into the collage in an oval round him.
     */
    static void player(Canvas c, Paint p, Bitmap photo, float cx, float cy, float ed0, float ex, float ey, float ed, int light, float k) {
        if (photo == null || ed0 <= 0f) return;
        float s = ed / ed0;
        if (s * k > ComingUpShots.MAX_UP) {
            s = ComingUpShots.MAX_UP / k;
            ed = ed0 * s;
        }
        // the club's light behind him
        p.setShader(oval(ex, ey + 2.4f * ed, 5.2f * ed, 6.4f * ed, new int[]{alpha(light, 0.55f), alpha(light, 0.18f), alpha(light, 0f)},
                new float[]{0f, 0.6f, 1f}));
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        c.drawRect(ex - 5.2f * ed, ey - 4f * ed, ex + 5.2f * ed, ey + 8.8f * ed, p);
        p.setXfermode(null);
        p.setShader(null);
        float left = ex - cx * s, top = ey - cy * s;
        RectF box = new RectF(Math.max(left, ex - 4.4f * ed), Math.max(top, ey - 4.8f * ed), Math.min(left + photo.getWidth() * s, ex + 4.4f * ed),
                Math.min(top + photo.getHeight() * s, ey + 9.4f * ed));
        if (box.width() <= 0 || box.height() <= 0) return;
        int layer = c.saveLayer(box, null);
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate(left, top);
        p.setColorFilter(new ColorMatrixColorFilter(film()));
        c.drawBitmap(photo, m, p);
        p.setColorFilter(null);
        // the club's colour in his mids, soft
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.OVERLAY));
        p.setColor(alpha(light, 0.16f));
        c.drawRect(box, p);
        // faded into the collage: an oval round him, his whole head in it
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        p.setColor(Color.BLACK);
        p.setShader(oval(ex, ey + 2.3f * ed, 4.3f * ed, 6.9f * ed, new int[]{0xFF000000, 0xFF000000, 0xB0000000, 0x00000000},
                new float[]{0f, 0.55f, 0.78f, 1f}));
        // past the layer's edges, so no edge pixel is only partly masked (a thin line of the photo left there)
        c.drawRect(box.left - 4f / k, box.top - 4f / k, box.right + 4f / k, box.bottom + 4f / k, p);
        p.setShader(null);
        p.setXfermode(null);
        c.restoreToCount(layer);
    }

    /** Bold white diagonal stripes along the foot, their band's top ragged. */
    private static void stripes(Canvas c, Paint p, float y0, float H) {
        float W = ComingUpCollage.W, y1 = H + 10f, skew = (y1 - y0) * 0.95f;
        Path band = new Path();
        Random r = new Random(19122026L);
        band.moveTo(0, H);
        for (int x = 0; x <= W; x += 12) band.lineTo(x, y0 + 6f + 8f * (float) Math.sin(x / 37.0) + (r.nextFloat() * 6f - 3f));
        band.lineTo(W, H);
        band.close();
        float[] widths = {70, 150, 60, 190, 80, 140, 60, 170, 90}, gaps = {70, 60, 110, 70, 90, 60, 120, 70, 80};
        Path st = new Path();
        float x = -260f;
        for (int i = 0; x < W + 200f; i++) {
            float wd = widths[i % widths.length];
            st.moveTo(x + skew, y0);
            st.lineTo(x + skew + wd, y0);
            st.lineTo(x + wd, y1);
            st.lineTo(x, y1);
            st.close();
            x += wd + gaps[i % gaps.length];
        }
        c.save();
        c.clipPath(band);
        p.setColor(STRIPE);
        c.drawPath(st, p);
        c.restore();
    }

    /** A crest h high centred on cx, cy, a white keyline round it and a soft shadow under it. */
    private static void crest(Canvas c, Paint p, Bitmap b, float cx, float cy, float h, float k) {
        if (b == null || b.getWidth() <= 0 || b.getHeight() <= 0) return;
        float w = h * b.getWidth() / b.getHeight();
        if (w > h * 1.3f) {
            h *= h * 1.3f / w;
            w = h * b.getWidth() / b.getHeight();
        }
        RectF at = new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        q.setColorFilter(new PorterDuffColorFilter(0xCC000000, PorterDuff.Mode.SRC_IN));
        q.setMaskFilter(new BlurMaskFilter(Math.max(1f, 8f * k), BlurMaskFilter.Blur.NORMAL));
        c.drawBitmap(b, null, new RectF(at.left, at.top + 5, at.right, at.bottom + 5), q);
        q.setMaskFilter(null);
        q.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        float r = 4f;
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            c.drawBitmap(b, null, new RectF(at.left + r * (float) Math.cos(a), at.top + r * (float) Math.sin(a), at.right + r * (float) Math.cos(a),
                    at.bottom + r * (float) Math.sin(a)), q);
        }
        c.drawBitmap(b, null, at, p);
    }

    /**
     * The pill: the day and time only ("SAT 17:30", "TODAY 17:30", "TOMORROW 17:30"; no date) in navy on white, then
     * the channel: its logo alone, big enough to read (the family's playlist's, as Coming up's posters show it), else,
     * only where it has none, its name on navy. Too wide for the poster (a panel's bigger foot): the channel on a pill of
     * its own under the day and time. Its foot at l.pillFoot, centred over the stripes; with c null only measured. Returns
     * the top of the pills.
     */
    private static float pill(Context ctx, Canvas c, Paint p, Paint t, Inputs in, Layout l) {
        final float W = ComingUpCollage.W, f = l.foot;
        t.clearShadowLayer();
        Typeface heavy = Outfit.at(ctx, 800), bold = Outfit.at(ctx, 700), lex = Lexend.at(ctx, Lexend.SEMIBOLD);
        String day = ComingUpCollage.when(in.start, in.now, in.zone) + " ", time = ComingUp.clock(in.start, in.zone);
        t.setTextAlign(Paint.Align.LEFT);
        t.setTypeface(bold);
        t.setTextSize(DAY_PX * f);
        float wd = t.measureText(day);
        t.setTypeface(heavy);
        t.setTextSize(TIME_PX * f);
        float wt = t.measureText(time);
        float ph = PILL_H * f, most = W - 80f;
        Bitmap logo = in.channelLogo;
        float lh = LOGO_H * f, lw = 0f;
        String chan = in.channel == null ? "" : in.channel.trim();
        if (logo != null && logo.getWidth() > 0 && logo.getHeight() > 0) {
            lw = Math.min(LOGO_W * f, lh * logo.getWidth() / logo.getHeight());
            lh = lw * logo.getHeight() / logo.getWidth();
        }
        t.setTypeface(lex);
        t.setTextSize(24 * f);
        float dateW = 32f * f + wd + wt + 28f * f;
        float nameW = chan.isEmpty() ? 0f : t.measureText(chan);
        float chanW = lw > 0 ? lw : nameW;
        boolean split = chanW > 0 && dateW + 24f * f + chanW + 26f * f > most;
        float foot = l.pillFoot;
        float top = split ? foot - 2 * ph - 10f * f : foot - ph;
        if (c == null) return top;
        boolean light = lw > 0 && lightLogo(logo);
        // the day and time (with the channel at its end when it fits)
        float pw = split || chanW <= 0 ? dateW + 4f * f : dateW + 30f * f + Math.min(chanW, most - dateW - 62f * f) + 32f * f;
        float px = (W - pw) / 2f, py = top;
        box(c, p, px, py, pw, ph, f);
        float cy = py + ph / 2f;
        t.setColor(NAVY);
        t.setTypeface(bold);
        t.setTextSize(DAY_PX * f);
        Paint.FontMetrics fm = t.getFontMetrics();
        c.drawText(day, px + 32f * f, cy + f - (fm.ascent + fm.descent) / 2f, t);
        t.setTypeface(heavy);
        t.setTextSize(TIME_PX * f);
        fm = t.getFontMetrics();
        c.drawText(time, px + 32f * f + wd, cy + f - (fm.ascent + fm.descent) / 2f, t);
        if (chanW > 0) {
            float sx, sw, sy = py;
            if (split) {
                // the channel's own pill under it
                sw = Math.min(most, chanW + 64f * f);
                float bx = (W - sw) / 2f;
                sy = py + ph + 10f * f;
                box(c, p, bx, sy, sw, ph, f);
                sx = bx;
            } else {
                sx = px + dateW;
                sw = px + pw - sx;
            }
            float scy = sy + ph / 2f;
            boolean onNavy = lw <= 0 || light;
            if (onNavy) {
                p.setColor(NAVY);
                c.drawRoundRect(new RectF(sx + (split ? 6f * f : 0f), sy + 6f * f, sx + sw - 6f * f, sy + ph - 6f * f), 7 * f, 7 * f, p);
            } else if (!split) {
                p.setColor(0x33132257);
                c.drawRect(sx - f, sy + 12f * f, sx + f, sy + ph - 12f * f, p);
            }
            if (lw > 0) {
                float lx = sx + (sw - lw) / 2f;
                c.drawBitmap(logo, null, new RectF(lx, scy - lh / 2f, lx + lw, scy + lh / 2f), p);
            } else {
                t.setTypeface(lex);
                t.setTextSize(24 * f);
                t.setColor(Color.WHITE);
                fm = t.getFontMetrics();
                String s = chan;
                float room = sw - 48f * f;
                while (s.length() > 1 && t.measureText(s) > room) s = s.substring(0, s.length() - 2).trim() + "\u2026";
                t.setTextAlign(Paint.Align.CENTER);
                c.drawText(s, sx + sw / 2f, scy + f - (fm.ascent + fm.descent) / 2f, t);
                t.setTextAlign(Paint.Align.LEFT);
            }
        }
        t.setColor(Color.WHITE);
        t.setShadowLayer(6, 0, 2, 0xC800000A);
        return top;
    }

    /** The pill's sizes at the poster's 1080 wide: its height, the day's and time's type, the channel logo's most. */
    static final float PILL_H = 72f, DAY_PX = 28f, TIME_PX = 38f, LOGO_H = 46f, LOGO_W = 300f;

    /** A white pill with its soft shadow. */
    private static void box(Canvas c, Paint p, float x, float y, float w, float h, float f) {
        p.setColor(0x99000000);
        p.setMaskFilter(new BlurMaskFilter(10f * f, BlurMaskFilter.Blur.NORMAL));
        c.drawRoundRect(new RectF(x, y + 6 * f, x + w, y + h + 6 * f), 10 * f, 10 * f, p);
        p.setMaskFilter(null);
        p.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), 10 * f, 10 * f, p);
    }

    /**
     * Whether a logo is mostly light (half or more of its seen pixels bright, as a white logo for dark grounds): it is
     * then put on the pill's navy part, else on its white.
     */
    static boolean lightLogo(Bitmap b) {
        if (b == null || b.getWidth() <= 0 || b.getHeight() <= 0) return false;
        int step = Math.max(1, Math.max(b.getWidth(), b.getHeight()) / 64);
        double light = 0, weight = 0;
        for (int y = 0; y < b.getHeight(); y += step) {
            for (int x = 0; x < b.getWidth(); x += step) {
                int c = b.getPixel(x, y), a = c >>> 24;
                if (a < 40) continue;
                double lum = (0.3 * ((c >> 16) & 0xFF) + 0.59 * ((c >> 8) & 0xFF) + 0.11 * (c & 0xFF)) / 255.0;
                if (lum > 0.72) light += a;
                weight += a;
            }
        }
        return weight > 0 && light / weight >= 0.5;
    }

    /** Pure: a competition's name on two lines as the mark's words ("Premier" / "League"), split nearest its middle. */
    static String[] twoLines(String name) {
        String s = name == null ? "" : name.trim();
        if (s.isEmpty()) return new String[0];
        int mid = s.length() / 2, best = -1;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ' ' && (best < 0 || Math.abs(i - mid) < Math.abs(best - mid))) best = i;
        }
        if (best < 0) return new String[]{s};
        return new String[]{s.substring(0, best), s.substring(best + 1)};
    }

    private static Bitmap grainTile;

    /** A small tile of film grain (seeded: the same every time), made once. */
    static synchronized Bitmap grain() {
        if (grainTile != null && !grainTile.isRecycled()) return grainTile;
        int n = 96;
        int[] px = new int[n * n];
        Random r = new Random(1912L);
        for (int i = 0; i < px.length; i++) {
            int v = Math.max(0, Math.min(255, Math.round(128 + (float) r.nextGaussian() * 40f)));
            px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        try {
            grainTile = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError e) {
            grainTile = null;
        }
        return grainTile;
    }
}
