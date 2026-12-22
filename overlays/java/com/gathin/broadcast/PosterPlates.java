package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * The poster looks' own artwork ("plates"), drawn when the poster worker has none for a game (PosterArt): always there,
 * made in a moment, in the colours the two sides wear (Worn.pick, through MatchdayPoster.Data) and the same every time
 * for the same game (its randomness is seeded by the game). Never a person: walls, light, a sofa, a ground.
 *
 * <p>Each plate is drawn in its look's frame (MatchdayPoster.Frame: 1080 across, its places along f.y), behind the players
 * and the words, and on down to the frame's foot (Coming up's bar). The Studio sofa's sofa is drawn in front of its players
 * (sofa), so they stand behind it.
 *
 * <p>Some looks use the photographs bundled with the apps (overlays/assets/posters, none with a person in it): the Studio
 * sofa's empty leather sofa on a plaster wall, its leather in each side's kit colour (leather), the grunge's peeling
 * walls and the face-off's broken plaster toned in colours (wallPhoto), the slices' plaster (plaster). They are toned with
 * the canvas alone (a colour, a shade multiplied in, a highlight screened on), off the main thread, and the poster made
 * with them is kept. Without them (usePhotos off, or an app without the files) the plates are drawn.
 */
final class PosterPlates {
    private PosterPlates() {}

    static final float W = MatchdayPoster.W;

    /** Draws a look's plate in its frame (design units), from the top to the frame's foot. */
    static void draw(MatchdayPoster.Frame f) {
        switch (f.t) {
            case EDITORIAL_CHESTERFIELD: wall(f); break;
            case SPLIT_PANEL_CHIAROSCURO: split(f); break;
            case MATCHDAY_GLOW_SPLIT: glow(f); break;
            case SPLIT_GRUNGE_PROFILE: grunge(f); break;
            case MONOCHROME_FACEOFF: mono(f); break;
            case DIAGONAL_SIX_SLICE: slices(f); break;
            case WPAP_POP_ART: popArt(f); break;
            case BROADCAST_CHEVRON: chevron(f); break;
            case NEON_ENERGY_BEAM: neon(f); break;
            case BOKEH_TIERED_COLLAGE: bokeh(f); break;
            case ARENA_SPOTLIGHT_DUEL: arena(f); break;
            default: fill(f, 0xFF0B0D14); break;
        }
    }

    // ---- small helpers -------------------------------------------------------------------------------------------------

    private static void fill(MatchdayPoster.Frame f, int c) {
        Paint p = new Paint();
        p.setColor(c);
        f.cv.drawRect(-2f, -2f, W + 2f, f.full + 2f, p);
    }

    private static int mix(int a, int b, float k) {
        return FixturePoster.mix(a, b, k);
    }

    private static int a(int c, int alpha) {
        return MatchdayPoster.a(c, alpha);
    }

    /** Pure: a kit's colour as leather, felt or paint: a touch deeper and less loud. */
    static int deep(int c, float k) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        hsv[1] *= 0.92f;
        hsv[2] *= 1f - k;
        return Color.HSVToColor(hsv);
    }

    /** A vertical gradient over a band. */
    private static void band(MatchdayPoster.Frame f, float l, float t, float r, float b, int top, int foot) {
        Paint p = new Paint();
        p.setShader(new LinearGradient(0f, t, 0f, b, top, foot, Shader.TileMode.CLAMP));
        f.cv.drawRect(l, t, r, b, p);
    }

    /** A soft round glow of a colour. */
    private static void glowAt(MatchdayPoster.Frame f, float x, float y, float r, int c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(x, y, Math.max(1f, r), c, c & 0x00FFFFFF, Shader.TileMode.CLAMP));
        f.cv.drawCircle(x, y, r, p);
    }

    private static final Map<String, Bitmap> NOISE = new LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
            return size() > 8;
        }
    };

    /** A grey noise picture w by h (its light in the red channel), made once for a seed and kept. */
    static Bitmap noise(int w, int h, long seed) {
        String key = w + "x" + h + ":" + seed;
        synchronized (NOISE) {
            Bitmap b = NOISE.get(key);
            if (b != null && !b.isRecycled()) return b;
        }
        Random r = new Random(seed);
        boolean soft = (long) w * h <= 6000;
        int ow = soft ? w * 4 : w, oh = soft ? h * 4 : h;
        int[] px = new int[ow * oh];
        if (!soft) {
            // grain: every pixel its own
            for (int i = 0; i < px.length; i++) {
                int v = r.nextInt(256);
                px[i] = 0xFF000000 | v << 16 | v << 8 | v;
            }
        } else {
            // blotches: value noise in two octaves, smoothly between its points (no squares when stretched)
            float[] g1 = grid(w + 1, h + 1, r), g2 = grid(2 * w + 1, 2 * h + 1, r), v = new float[px.length];
            float lo = 1f, hi = 0f;
            for (int y = 0; y < oh; y++) {
                for (int x = 0; x < ow; x++) {
                    float a = 0.68f * smooth(g1, w + 1, x / 4f, y / 4f) + 0.32f * smooth(g2, 2 * w + 1, x / 2f, y / 2f);
                    v[y * ow + x] = a;
                    lo = Math.min(lo, a);
                    hi = Math.max(hi, a);
                }
            }
            float k = 255f / Math.max(1e-3f, hi - lo);
            for (int i = 0; i < px.length; i++) {
                int c = Math.round((v[i] - lo) * k);
                px[i] = 0xFF000000 | c << 16 | c << 8 | c;
            }
        }
        Bitmap b = Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888);
        synchronized (NOISE) {
            NOISE.put(key, b);
        }
        return b;
    }

    /** Pure: a grid of random values (0 to 1), w across. */
    private static float[] grid(int w, int h, Random r) {
        float[] g = new float[w * h];
        for (int i = 0; i < g.length; i++) g[i] = r.nextFloat();
        return g;
    }

    /** Pure: a grid's value at (x, y), eased between its four nearest points (smoothstep). */
    private static float smooth(float[] g, int w, float x, float y) {
        int h = g.length / w, x0 = Math.min(w - 2, (int) x), y0 = Math.min(h - 2, (int) y);
        float tx = x - x0, ty = y - y0;
        tx = tx * tx * (3f - 2f * tx);
        ty = ty * ty * (3f - 2f * ty);
        float a = g[y0 * w + x0], b = g[y0 * w + x0 + 1], c = g[(y0 + 1) * w + x0], d = g[(y0 + 1) * w + x0 + 1];
        return (a + (b - a) * tx) * (1f - ty) + (c + (d - c) * tx) * ty;
    }

    /**
     * A noise picture laid over a place in one colour, as strong as its light (k: the most alpha), stretched (soft
     * blotches from a small one, grain from a big one).
     */
    static void texture(MatchdayPoster.Frame f, Bitmap n, RectF at, int colour, float k) {
        ColorMatrix m = new ColorMatrix(new float[]{
                0, 0, 0, 0, Color.red(colour),
                0, 0, 0, 0, Color.green(colour),
                0, 0, 0, 0, Color.blue(colour),
                k, 0, 0, 0, 0});
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(m));
        f.cv.drawBitmap(n, null, at, p);
    }

    /** The same, its dark parts showing (k: the most alpha). */
    static void textureDark(MatchdayPoster.Frame f, Bitmap n, RectF at, int colour, float k) {
        ColorMatrix m = new ColorMatrix(new float[]{
                0, 0, 0, 0, Color.red(colour),
                0, 0, 0, 0, Color.green(colour),
                0, 0, 0, 0, Color.blue(colour),
                -k, 0, 0, 0, 255f * k});
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(m));
        f.cv.drawBitmap(n, null, at, p);
    }

    /** Hairline cracks: a few random walks, dark with a light lip (plaster, concrete). */
    static void cracks(MatchdayPoster.Frame f, Random r, float l, float t, float rr, float b, int n, int dark, float width) {
        Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
        d.setStyle(Paint.Style.STROKE);
        d.setStrokeJoin(Paint.Join.ROUND);
        d.setColor(dark);
        d.setStrokeWidth(width);
        Paint lip = new Paint(d);
        lip.setColor(0x30FFFFFF);
        for (int i = 0; i < n; i++) {
            float x = l + r.nextFloat() * (rr - l), y = t + r.nextFloat() * (b - t);
            float dir = (float) (r.nextFloat() * Math.PI * 2);
            Path p = new Path();
            p.moveTo(x, y);
            int steps = 6 + r.nextInt(10);
            for (int s = 0; s < steps; s++) {
                dir += (r.nextFloat() - 0.5f) * 1.2f;
                float len = 10f + r.nextFloat() * 28f;
                x += (float) Math.cos(dir) * len;
                y += (float) Math.sin(dir) * len * 1.4f;
                p.lineTo(x, y);
            }
            f.cv.save();
            f.cv.translate(1.2f, 1.2f);
            f.cv.drawPath(p, lip);
            f.cv.restore();
            f.cv.drawPath(p, d);
        }
    }

    // ---- the photographs bundled with the apps (overlays/assets/posters) --------------------------------------------

    /**
     * Where the bundled photographs are (both apps take in overlays/assets): the sofa scene (sofa_studio, an empty green
     * leather Chesterfield on a plaster wall and a concrete floor, with its leather's shading, its highlights and where its
     * leather is: sofa_shade, sofa_hilite, sofa_leather, and its shape: sofa_studio.json), two walls (wall_peeling and
     * wall_plaster_broken, each a shade and a highlight) and a plaster (plaster). No people in any of them. Where they come
     * from is in POSTER_CONTRACT.md.
     */
    static final String DIR = "posters/";
    static final String SOFA = "sofa_studio.webp", SOFA_SHADE = "sofa_shade.webp", SOFA_HILITE = "sofa_hilite.webp",
            SOFA_LEATHER = "sofa_leather.webp", SOFA_JSON = "sofa_studio.json", PEELING = "wall_peeling", BROKEN = "wall_plaster_broken",
            PLASTER = "plaster.webp";

    /** The tests' switch: false draws every plate (the bundled photographs left out), as on an app without them. */
    static volatile boolean usePhotos = true;
    private static final Map<String, Boolean> MISSING = new HashMap<>();

    /** Pure: the largest halving of a picture fullW across that still leaves it at least 3/4 of drawnW across. */
    static int sample(int fullW, float drawnW) {
        int s = 1;
        while (fullW / (s * 2f) >= drawnW * 0.75f && s < 16) s *= 2;
        return s;
    }

    /** One of the bundled photographs, decoded small for where it is drawn (sample); null without it. Off the main thread. */
    static Bitmap asset(Context c, String file, int sample) {
        if (c == null || !usePhotos) return null;
        synchronized (MISSING) {
            if (MISSING.containsKey(file)) return null;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = Math.max(1, sample);
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = c.getAssets().open(DIR + file)) {
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b != null) return b;
        } catch (Exception ignored) {
            // not in this build
        }
        synchronized (MISSING) {
            MISSING.put(file, true);
        }
        return null;
    }

    /** Whether the bundled photograph is there (without decoding it). */
    static boolean has(Context c, String file) {
        if (c == null || !usePhotos) return false;
        synchronized (MISSING) {
            if (MISSING.containsKey(file)) return false;
        }
        try (InputStream in = c.getAssets().open(DIR + file)) {
            return in != null;
        } catch (Exception e) {
            synchronized (MISSING) {
                MISSING.put(file, true);
            }
            return false;
        }
    }

    /** The sofa scene's shape (sofa_studio.json): its split and the sofa's top, foot, left and right, as fractions. */
    static final class Shape {
        float splitX = 0.5f, top = 0.477f, bottom = 0.7459f, left = 0.0361f, right = 0.9639f;
    }

    private static Shape shape;

    /** The sofa scene's shape, read once from its JSON beside it (the defaults are the bundled one's). */
    static synchronized Shape shape(Context c) {
        if (shape != null) return shape;
        Shape s = new Shape();
        if (c != null) {
            try (InputStream in = c.getAssets().open(DIR + SOFA_JSON)) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
                org.json.JSONObject j = new org.json.JSONObject(bytes.toString("UTF-8"));
                s.splitX = (float) j.optDouble("splitX", s.splitX);
                s.top = (float) j.optDouble("sofaTop", s.top);
                s.bottom = (float) j.optDouble("sofaBottom", s.bottom);
                s.left = (float) j.optDouble("sofaLeft", s.left);
                s.right = (float) j.optDouble("sofaRight", s.right);
            } catch (Exception ignored) {
                // the defaults
            }
        }
        shape = s;
        return s;
    }

    /**
     * Pure: where a row of the sofa photograph (a fraction of its height) is in the look (a fraction of the look's
     * height): its plain wall above made taller, so the sofa's top comes down to the look's (MatchdayPoster.SOFA_TOP) and
     * the words have the wall above the players; the sofa and the floor before it as they are; the far floor below the
     * look (Coming up's bar).
     */
    static float sofaRow(float src, float top) {
        float shift = MatchdayPoster.SOFA_TOP - top, wall = top * 0.6f;
        if (shift <= 0f) return src + shift;
        return src <= wall ? src * (wall + shift) / wall : src + shift;
    }

    /** A photograph drawn down the frame row by row where rows puts them (fractions of its height to the look's). */
    private static void rows(MatchdayPoster.Frame f, Bitmap b, Paint p, float top) {
        int bw = b.getWidth(), bh = b.getHeight(), n = 40;
        Rect src = new Rect();
        RectF dst = new RectF();
        for (int i = 0; i < n; i++) {
            float p0 = i / (float) n, p1 = (i + 1) / (float) n;
            float d0 = f.y(sofaRow(p0, top)), d1 = f.y(sofaRow(p1, top));
            if (d0 >= f.full) break;
            src.set(0, Math.round(p0 * bh), bw, Math.max(Math.round(p0 * bh) + 1, Math.round(p1 * bh)));
            dst.set(0f, d0, W, d1 + 0.5f);
            f.cv.drawBitmap(b, src, dst, p);
        }
        float end = f.y(sofaRow(1f, top));
        if (end < f.full) {
            src.set(0, bh - 2, bw, bh);
            dst.set(0f, end - 0.5f, W, f.full);
            f.cv.drawBitmap(b, src, dst, p);
        }
    }

    /** Whether the Studio sofa is the bundled photograph (else it is drawn): no worker's plate, and the photograph there. */
    static boolean sofaPhoto(MatchdayPoster.Frame f) {
        return (f.d.plate == null || f.d.plate.isRecycled()) && has(f.c, SOFA) && has(f.c, SOFA_LEATHER);
    }

    /** Where the sofa's back is at its top, in the frame (design units): the worker's plate's, else the look's own. */
    static float sofaTop(MatchdayPoster.Frame f) {
        if (f.d.plate != null && !f.d.plate.isRecycled()) return f.y(PLATE_SOFA_TOP);
        return f.y(MatchdayPoster.SOFA_TOP);
    }

    /** The sofa's back's top in the worker's plates (the contract: its sofa y 0.58 to 0.96). */
    static final float PLATE_SOFA_TOP = 0.59f;

    private static final Map<String, Bitmap> LEATHER = new LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
            boolean old = size() > 2;
            if (old) FixturePoster.free(e.getValue());
            return old;
        }
    };

    /**
     * The sofa's leather alone in the two kits' colours (see-through elsewhere), the photograph's size halved by sample:
     * for each half, the kit's colour, the leather's shading multiplied in, its highlights screened on, kept only where
     * the leather is: 1-(1-C*shade)*(1-hilite), with a soft seam at the split. Made with the canvas alone (no pixel by
     * pixel work) and kept for a pair of kits.
     */
    static Bitmap leather(Context c, int sample, int left, int right) {
        String key = sample + ":" + Integer.toHexString(left) + ":" + Integer.toHexString(right);
        synchronized (LEATHER) {
            Bitmap had = LEATHER.get(key);
            if (had != null && !had.isRecycled()) return had;
        }
        Bitmap shade = asset(c, SOFA_SHADE, sample), hilite = asset(c, SOFA_HILITE, sample), mask = asset(c, SOFA_LEATHER, sample);
        if (shade == null || hilite == null || mask == null) {
            FixturePoster.free(shade);
            FixturePoster.free(hilite);
            FixturePoster.free(mask);
            return null;
        }
        int w = shade.getWidth(), h = shade.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Rect all = new Rect(0, 0, w, h);
        float split = shape(c).splitX * w, soft = Math.max(1f, 2.5f / sample);
        for (int side = 0; side < 2; side++) {
            cv.save();
            if (side == 0) cv.clipRect(0f, 0f, split + soft, h);
            else cv.clipRect(split - soft, 0f, w, h);
            int layer = cv.saveLayer(0f, 0f, w, h, null);
            cv.drawColor(leatherColour(side == 0 ? left : right));
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            // the shading twice (its folds and tufts deeper, as real leather), the highlights a little softer
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY));
            cv.drawBitmap(shade, all, all, p);
            p.setAlpha(150);
            cv.drawBitmap(shade, all, all, p);
            p.setAlpha(205);
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN));
            cv.drawBitmap(hilite, all, all, p);
            p.setAlpha(255);
            // kept where the leather is, its soft edge narrowed (twice: no light fringe on the wall)
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
            cv.drawBitmap(mask, all, all, p);
            cv.drawBitmap(mask, all, all, p);
            if (side == 1) {
                // the seam: the right half comes in over a few pixels
                Paint seam = new Paint();
                seam.setShader(new LinearGradient(split - soft, 0f, split + soft, 0f, 0x00FFFFFF, 0xFFFFFFFF, Shader.TileMode.CLAMP));
                seam.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
                cv.drawRect(split - soft, 0f, split + soft, h, seam);
            }
            cv.restoreToCount(layer);
            cv.restore();
        }
        shade.recycle();
        hilite.recycle();
        mask.recycle();
        synchronized (LEATHER) {
            LEATHER.put(key, out);
        }
        return out;
    }

    /** Pure: a kit's colour as the sofa's leather takes it: a touch deeper (dyed leather is never a flat bright colour). */
    static int leatherColour(int kit) {
        return mix(0xFF000000 | kit, 0xFF000000, 0.12f);
    }

    /**
     * A wall photograph (a shade and a highlight) toned in a colour over a place: the colour, the shade multiplied in,
     * the highlight screened on (at hiliteAlpha), the picture covering the place from across at offset (a fraction of its
     * width, so two sides do not show the same wall). False without the photograph.
     */
    static boolean wallPhoto(MatchdayPoster.Frame f, String wall, RectF at, int colour, float offset, int hiliteAlpha) {
        int sample = sample(768, Math.max(at.width(), at.height()) * f.s);
        Bitmap shade = asset(f.c, wall + "_shade.webp", sample), hilite = asset(f.c, wall + "_hilite.webp", sample);
        if (shade == null || hilite == null) {
            FixturePoster.free(shade);
            FixturePoster.free(hilite);
            return false;
        }
        Canvas cv = f.cv;
        float k = Math.max(at.width() / shade.getWidth(), at.height() / shade.getHeight()) * 1.02f;
        float dw = shade.getWidth() * k, dh = shade.getHeight() * k;
        float x0 = at.left - (dw - at.width()) * offset, y0 = at.top - (dh - at.height()) / 2f;
        RectF dst = new RectF(x0, y0, x0 + dw, y0 + dh);
        cv.save();
        cv.clipRect(at);
        int layer = cv.saveLayer(at, null);
        cv.drawColor(0xFF000000 | colour);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY));
        cv.drawBitmap(shade, null, dst, p);
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN));
        p.setAlpha(hiliteAlpha);
        cv.drawBitmap(hilite, null, dst, p);
        cv.restoreToCount(layer);
        cv.restore();
        shade.recycle();
        hilite.recycle();
        return true;
    }

    /** The plaster photograph multiplied over a light place (the slices' ground); false without it. */
    static boolean plaster(MatchdayPoster.Frame f, RectF at, int alpha) {
        Bitmap b = asset(f.c, PLASTER, sample(768, Math.max(at.width(), at.height()) * f.s));
        if (b == null) return false;
        float k = Math.max(at.width() / b.getWidth(), at.height() / b.getHeight());
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY));
        p.setAlpha(alpha);
        f.cv.drawBitmap(b, null, new RectF(at.left, at.top, at.left + b.getWidth() * k, at.top + b.getHeight() * k), p);
        b.recycle();
        return true;
    }

    // ---- 1. the Studio sofa: the wall and floor behind; the sofa in front of the players --------------------------------

    private static void wall(MatchdayPoster.Frame f) {
        if (sofaPhoto(f)) {
            Bitmap b = asset(f.c, SOFA, sample(1080, W * f.s));
            if (b != null) {
                rows(f, b, new Paint(Paint.FILTER_BITMAP_FLAG), shape(f.c).top);
                b.recycle();
                return;
            }
        }
        Random r = f.random(11);
        float floor = f.y(0.915f);
        // the plaster wall: warm off-white, lighter in the middle, blotched and cracked
        band(f, 0f, 0f, W, floor, 0xFFEEEAE4, 0xFFE6E1D9);
        Paint vig = new Paint();
        vig.setShader(new RadialGradient(W / 2f, floor * 0.42f, W * 0.78f, new int[]{0x00000000, 0x00000000, 0x1E3A2A10},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        f.cv.drawRect(0f, 0f, W, floor, vig);
        texture(f, noise(40, 50, f.seed), new RectF(0f, 0f, W, floor), 0xFF8A7F70, 0.10f);
        texture(f, noise(360, 450, f.seed + 1), new RectF(0f, 0f, W, floor), 0xFF6E655A, 0.07f);
        cracks(f, r, 0f, 0f, W, floor * 0.9f, 3, 0x66574D42, 1.6f);
        // the floor: grey concrete, a shadow where it meets the wall
        band(f, 0f, floor, W, f.full, 0xFFD2CEC7, 0xFFC9C4BC);
        texture(f, noise(60, 30, f.seed + 2), new RectF(0f, floor, W, f.full), 0xFF5E5850, 0.12f);
        texture(f, noise(360, 120, f.seed + 3), new RectF(0f, floor, W, f.full), 0xFF4E4943, 0.10f);
        cracks(f, r, W * 0.2f, floor + 20f, W * 0.8f, f.full, 2, 0x804A443D, 2f);
        band(f, 0f, floor - 3f, W, floor + 18f, 0x20000000, 0x00000000);
    }

    /**
     * The sofa in front of the players (drawn after them, so its back and arms hide them below the waist): the bundled
     * photograph's leather in the two kits' colours (leather) when there is one, else a drawn split Chesterfield: a tufted
     * back with buttons, rolled arms, a seat, a front and turned legs, the left half in the home kit's colour as leather
     * and the right half in the away kit's. Nothing over a worker's plate (its sofa is in it).
     */
    static void sofa(MatchdayPoster.Frame f) {
        if (f.d.plate != null && !f.d.plate.isRecycled()) return;
        if (sofaPhoto(f)) {
            Bitmap lea = leather(f.c, sample(1080, W * f.s), f.d.home.kit, f.d.away.kit);
            if (lea != null) {
                rows(f, lea, new Paint(Paint.FILTER_BITMAP_FLAG), shape(f.c).top);
                return;
            }
        }
        float top = sofaTop(f), seat = f.y(0.80f), front = f.y(0.865f), foot = f.y(0.912f), legs = f.y(0.94f);
        float l = W * 0.04f, rr = W * 0.96f, armW = W * 0.085f, armTop = top + (seat - top) * 0.34f;
        Canvas cv = f.cv;
        // its shadow on the floor
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(0x55000000);
        sh.setMaskFilter(new BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL));
        cv.drawOval(new RectF(l - 10f, legs - 26f, rr + 10f, legs + 18f), sh);
        for (int side = 0; side < 2; side++) {
            int kit = 0xFF000000 | (side == 0 ? f.d.home.kit : f.d.away.kit);
            boolean pale = MatchdayPoster.lum(kit) > 0.6;
            int base = pale ? mix(kit, 0xFFE9E2D2, 0.55f) : deep(kit, 0.1f);
            int dark = mix(base, 0xFF000000, pale ? 0.22f : 0.45f), lit = mix(base, 0xFFFFFFFF, pale ? 0.5f : 0.28f);
            float x0 = side == 0 ? l : W / 2f, x1 = side == 0 ? W / 2f : rr;
            cv.save();
            cv.clipRect(x0, top - 40f, x1, legs + 4f);
            // the back: its roll at the top, tufted below
            RectF back = new RectF(l + armW * 0.55f, top, rr - armW * 0.55f, seat + 12f);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0f, top, 0f, seat, new int[]{lit, base, dark}, new float[]{0f, 0.18f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRoundRect(back, 34f, 34f, p);
            tufts(cv, back.left + 24f, top + 40f, back.right - 24f, seat - 8f, dark, lit, f.random(31 + side));
            // the roll along the top
            p.setShader(new LinearGradient(0f, top, 0f, top + 36f, lit, base, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(back.left, top, back.right, top + 38f), 19f, 19f, p);
            // the seat
            RectF seatR = new RectF(l + armW * 0.7f, seat - 6f, rr - armW * 0.7f, front + 4f);
            p.setShader(new LinearGradient(0f, seat - 6f, 0f, front, new int[]{lit, base, dark}, new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRoundRect(seatR, 22f, 22f, p);
            // the front below the seat, buttoned
            RectF apron = new RectF(l + armW * 0.4f, front - 4f, rr - armW * 0.4f, foot);
            p.setShader(new LinearGradient(0f, front, 0f, foot, base, dark, Shader.TileMode.CLAMP));
            cv.drawRoundRect(apron, 12f, 12f, p);
            Paint btn = new Paint(Paint.ANTI_ALIAS_FLAG);
            btn.setColor(mix(dark, 0xFF000000, 0.3f));
            for (float bx = apron.left + 40f; bx < apron.right - 30f; bx += 58f) cv.drawCircle(bx, (front + foot) / 2f, 3.2f, btn);
            // the arms, rolled outward at the top
            RectF arm = side == 0 ? new RectF(l, armTop, l + armW, foot) : new RectF(rr - armW, armTop, rr, foot);
            p.setShader(new LinearGradient(arm.left, 0f, arm.right, 0f, side == 0 ? new int[]{dark, base, lit, base} : new int[]{base, lit, base, dark},
                    new float[]{0f, 0.35f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRoundRect(arm, 26f, 26f, p);
            RectF roll = new RectF(arm.left - 8f, armTop - 10f, arm.right + 8f, armTop + 44f);
            p.setShader(new LinearGradient(0f, roll.top, 0f, roll.bottom, lit, dark, Shader.TileMode.CLAMP));
            cv.drawRoundRect(roll, 27f, 27f, p);
            Paint pleat = new Paint(Paint.ANTI_ALIAS_FLAG);
            pleat.setStyle(Paint.Style.STROKE);
            pleat.setStrokeWidth(2f);
            pleat.setColor(a(dark, 150));
            float rx = side == 0 ? roll.left + 26f : roll.right - 26f;
            for (int i = 1; i <= 3; i++) cv.drawCircle(rx, roll.centerY(), 5f + i * 6f, pleat);
            tufts(cv, arm.left + 12f, armTop + 56f, arm.right - 12f, foot - 18f, dark, lit, f.random(41 + side));
            cv.restore();
        }
        // the seam where the halves meet
        Paint seam = new Paint();
        seam.setColor(0x40000000);
        cv.drawRect(W / 2f - 1.5f, top + 6f, W / 2f + 1.5f, foot, seam);
        // turned wooden legs
        Paint wood = new Paint(Paint.ANTI_ALIAS_FLAG);
        wood.setShader(new LinearGradient(0f, foot, 0f, legs, 0xFF7A5434, 0xFF3E2716, Shader.TileMode.CLAMP));
        for (float lx : new float[]{l + 18f, W / 2f - 6f, W / 2f + 6f, rr - 18f}) {
            Path leg = new Path();
            leg.moveTo(lx - 12f, foot);
            leg.lineTo(lx + 12f, foot);
            leg.lineTo(lx + 6f, legs);
            leg.lineTo(lx - 6f, legs);
            leg.close();
            cv.drawPath(leg, wood);
        }
    }

    /** Chesterfield tufting over a place: buttons in a diamond grid with the creases between them. */
    private static void tufts(Canvas cv, float l, float t, float r, float b, int dark, int lit, Random rnd) {
        if (r - l < 20f || b - t < 20f) return;
        float dx = 46f, dy = 40f;
        Paint crease = new Paint(Paint.ANTI_ALIAS_FLAG);
        crease.setStyle(Paint.Style.STROKE);
        crease.setStrokeWidth(2.2f);
        crease.setColor(a(dark, 170));
        Paint hi = new Paint(crease);
        hi.setColor(a(lit, 90));
        hi.setStrokeWidth(1.6f);
        Paint btn = new Paint(Paint.ANTI_ALIAS_FLAG);
        btn.setColor(mix(dark, 0xFF000000, 0.35f));
        int rows = Math.max(1, (int) ((b - t) / dy));
        for (int row = 0; row <= rows; row++) {
            float y = t + row * dy;
            float off = (row % 2) * dx / 2f;
            for (float x = l + off; x <= r; x += dx) {
                // creases toward the buttons of the next row
                if (row < rows) {
                    cv.drawLine(x, y, x + dx / 2f, y + dy, crease);
                    cv.drawLine(x, y, x - dx / 2f, y + dy, crease);
                    cv.drawLine(x + 1.5f, y + 2f, x + dx / 2f + 1.5f, y + dy + 2f, hi);
                }
                cv.drawCircle(x, y, 3.4f + rnd.nextFloat() * 0.6f, btn);
            }
        }
    }

    // ---- 2. the split panels ------------------------------------------------------------------------------------------

    private static void split(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        float mistTop = f.y(0.60f), mist = f.y(0.70f), mistFoot = f.y(0.78f);
        for (int side = 0; side < 2; side++) {
            int kit = 0xFF000000 | (side == 0 ? f.d.home.kit : f.d.away.kit);
            float x0 = side == 0 ? 0f : W * 0.6f, x1 = side == 0 ? W * 0.4f : W;
            int deepC = mix(kit, 0xFF000000, 0.55f);
            band(f, x0, 0f, x1, mist, deepC, kit);
            // the angular streaks: darker and lighter shards climbing the columns
            Random r = f.random(51 + side);
            cv.save();
            cv.clipRect(x0, 0f, x1, mist);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            for (int i = 0; i < 9; i++) {
                float cx = x0 + r.nextFloat() * (x1 - x0), cy = r.nextFloat() * mist * 0.9f;
                float sz = 60f + r.nextFloat() * 110f;
                boolean darkOne = r.nextFloat() < 0.65f;
                p.setColor(darkOne ? a(mix(kit, 0xFF000000, 0.6f), 150) : a(mix(kit, 0xFFFFFFFF, 0.35f), 70));
                Path s = new Path();
                float dir = side == 0 ? 1f : -1f;
                s.moveTo(cx - sz * 0.5f * dir, cy + sz);
                s.lineTo(cx + sz * 0.3f * dir, cy);
                s.lineTo(cx + sz * 0.62f * dir, cy);
                s.lineTo(cx - sz * 0.18f * dir, cy + sz);
                s.close();
                cv.drawPath(s, p);
            }
            cv.restore();
            // the line between a side's two columns
            Paint line = new Paint();
            line.setColor(0x55000000);
            float lx = side == 0 ? W * 0.2f : W * 0.8f;
            cv.drawRect(lx - 1.5f, 0f, lx + 1.5f, mist, line);
        }
        // the spine: midnight navy, lighter low down
        band(f, W * 0.4f, 0f, W * 0.6f, mist, 0xFF0D1233, 0xFF262C66);
        Paint edge = new Paint();
        edge.setShader(new LinearGradient(W * 0.4f, 0f, W * 0.43f, 0f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(W * 0.4f, 0f, W * 0.43f, mist, edge);
        edge.setShader(new LinearGradient(W * 0.6f, 0f, W * 0.57f, 0f, 0x66000000, 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(W * 0.57f, 0f, W * 0.6f, mist, edge);
        // the night ground below
        venue(f, mist - 10f, f.full, true);
        // the mist: white haze across, brightest round the date
        Paint m = new Paint();
        m.setShader(new LinearGradient(0f, mistTop, 0f, mistFoot, new int[]{0x00F4F6FA, 0xE6F4F6FA, 0xF2F7F8FB, 0x00F4F6FA},
                new float[]{0f, 0.45f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0f, mistTop, W, mistFoot, m);
        Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        core.setShader(new RadialGradient(W / 2f, (mistTop + mistFoot) / 2f + 10f, W * 0.42f, 0xC8FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.save();
        cv.scale(1f, 0.32f, W / 2f, (mistTop + mistFoot) / 2f);
        cv.drawCircle(W / 2f, (mistTop + mistFoot) / 2f + 10f, W * 0.42f, core);
        cv.restore();
    }

    /**
     * A ground at night from above between top and foot: the app's picture of the ground (Stadiums), darkened to night,
     * else a drawn floodlit bowl among city lights. fadeTop: its top fading out (into the mist).
     */
    static void venue(MatchdayPoster.Frame f, float top, float foot, boolean fadeTop) {
        Canvas cv = f.cv;
        Bitmap st = f.d.stadium;
        band(f, 0f, top, W, foot, 0xFF0B1022, 0xFF05070F);
        if (st != null && !st.isRecycled()) {
            float k = Math.max(W / st.getWidth(), (foot - top) / st.getHeight());
            float dw = st.getWidth() * k, dh = st.getHeight() * k;
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new ColorMatrixColorFilter(night()));
            int layer = cv.saveLayer(0f, top, W, foot, null);
            cv.drawBitmap(st, null, new RectF((W - dw) / 2f, top + (foot - top - dh) / 2f, (W + dw) / 2f, top + (foot - top + dh) / 2f), p);
            if (fadeTop) {
                Paint fade = new Paint();
                fade.setShader(new LinearGradient(0f, top, 0f, top + (foot - top) * 0.28f, 0x00FFFFFF, 0xFFFFFFFF, Shader.TileMode.CLAMP));
                fade.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
                cv.drawRect(0f, top, W, foot, fade);
            }
            cv.restoreToCount(layer);
        } else {
            aerial(f, top, foot);
            if (fadeTop) band(f, 0f, top, W, top + (foot - top) * 0.25f, 0xFF0B1022, 0x000B1022);
        }
        // night falls at the foot
        band(f, 0f, foot - (foot - top) * 0.3f, W, foot, 0x00000000, 0x99000000);
    }

    /**
     * Pure: a daytime photo of a ground made a night one (day for night): darker, bluer, a little less colourful and more
     * contrasting, its lights (its brightest parts) kept warm.
     */
    static ColorMatrix night() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0.7f);
        m.postConcat(new ColorMatrix(new float[]{0.52f, 0, 0, 0, -14, 0, 0.56f, 0, 0, -10, 0, 0, 0.74f, 0, 0, 0, 0, 0, 1, 0}));
        return m;
    }

    /**
     * A drawn ground at night seen from above and afar, between top and foot (no photo of it): city lights thinning to the
     * horizon, the stadium in perspective (its outer wall lit, its roof a pale ring with lamps along it, the stands in the
     * home kit's colour under the lights, a mown pitch) and a warm glow over it.
     */
    private static void aerial(MatchdayPoster.Frame f, float top, float foot) {
        Canvas cv = f.cv;
        Random r = f.random(61);
        float span = foot - top, hz = top + span * 0.16f;
        // the sky over the city and the horizon's glow
        band(f, 0f, top, W, hz + span * 0.1f, 0xFF0A0F22, 0xFF1A1C2C);
        glowAt(f, W / 2f, hz, W * 0.7f, 0x40FFB060);
        // the city: lights thick near, thin and small far off, some streets
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 900; i++) {
            float t = (float) Math.pow(r.nextFloat(), 0.7);
            float y = hz + t * (foot - hz), x = r.nextFloat() * W;
            dot.setColor(r.nextFloat() < 0.78f ? a(0xFFFFC874, 50 + r.nextInt(160)) : a(0xFFDDE8FF, 40 + r.nextInt(120)));
            cv.drawCircle(x, y, 0.5f + t * 1.6f * r.nextFloat(), dot);
        }
        Paint street = new Paint(Paint.ANTI_ALIAS_FLAG);
        street.setStrokeWidth(1.6f);
        for (int i = 0; i < 9; i++) {
            float y0 = hz + r.nextFloat() * (foot - hz) * 0.9f, x0 = r.nextFloat() * W;
            street.setColor(a(0xFFFFB45A, 60 + r.nextInt(60)));
            cv.drawLine(x0 - 300f, y0 + (r.nextFloat() - 0.5f) * 60f, x0 + 300f, y0 + (r.nextFloat() - 0.5f) * 60f, street);
        }
        // the stadium: in perspective, a little below the middle: dark, lit from inside, its roof's ring of lamps
        float cx = W / 2f, cy = top + span * 0.56f, rw = W * 0.30f, rh = span * 0.15f;
        glowAt(f, cx, cy, rw * 1.6f, 0x50FFD9A0);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0f, cy - rh, 0f, cy + rh + 18f, 0xFF15171E, 0xFF3A3A3C, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(cx - rw, cy - rh, cx + rw, cy + rh + 18f), p);
        p.setShader(null);
        p.setColor(0xFF22252D);
        cv.drawOval(new RectF(cx - rw, cy - rh, cx + rw, cy + rh), p);
        // the bowl: the stands lit faintly in the home side's colour round a bright pitch
        int stand = mix(0xFF000000 | f.d.home.kit, 0xFF101114, 0.72f);
        p.setShader(new RadialGradient(cx, cy, rw * 0.82f, new int[]{mix(stand, 0xFFFFE6B8, 0.25f), stand},
                new float[]{0.5f, 1f}, Shader.TileMode.CLAMP));
        cv.drawOval(new RectF(cx - rw * 0.84f, cy - rh * 0.78f, cx + rw * 0.84f, cy + rh * 0.78f), p);
        p.setShader(null);
        RectF pitch = new RectF(cx - rw * 0.5f, cy - rh * 0.42f, cx + rw * 0.5f, cy + rh * 0.42f);
        p.setShader(new LinearGradient(pitch.left, 0f, pitch.right, 0f, new int[]{0xFF2B6A33, 0xFF43944A, 0xFF2B6A33},
                null, Shader.TileMode.CLAMP));
        cv.drawRoundRect(pitch, 10f, 10f, p);
        p.setShader(null);
        Paint lines = new Paint(Paint.ANTI_ALIAS_FLAG);
        lines.setStyle(Paint.Style.STROKE);
        lines.setStrokeWidth(1.2f);
        lines.setColor(0x88FFFFFF);
        cv.drawRect(pitch.left + 8f, pitch.top + 5f, pitch.right - 8f, pitch.bottom - 5f, lines);
        cv.drawLine(cx, pitch.top + 5f, cx, pitch.bottom - 5f, lines);
        glowAt(f, cx, cy, rw * 0.9f, 0x40FFF6E0);
        // the roof's lamps, and the light rising off the bowl into the night
        Paint lamp = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 44; i++) {
            double ang = i * Math.PI * 2 / 44;
            float lx = cx + (float) Math.cos(ang) * rw * 0.92f, ly = cy + (float) Math.sin(ang) * rh * 0.9f;
            lamp.setColor(0x40FFF2D0);
            cv.drawCircle(lx, ly, 7f, lamp);
            lamp.setColor(0xE0FFFAEB);
            cv.drawCircle(lx, ly, 1.6f, lamp);
        }
        Paint haze = new Paint();
        haze.setShader(new RadialGradient(cx, cy - rh * 0.6f, rw * 1.1f, 0x30FFF0D8, 0x00FFF0D8, Shader.TileMode.CLAMP));
        cv.drawRect(cx - rw * 1.2f, top, cx + rw * 1.2f, cy, haze);
    }

    // ---- 3. the matchday glow -----------------------------------------------------------------------------------------

    private static void glow(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF08090E);
        float top = f.y(0.24f), foot = f.y(0.82f);
        Bitmap st = f.d.stadium;
        if (st != null && !st.isRecycled()) {
            // the ground, soft (made small then drawn big) and dark
            int sw = 96, sh = Math.max(1, Math.round(96f * st.getHeight() / st.getWidth()));
            Bitmap soft = Bitmap.createScaledBitmap(st, sw, sh, true);
            float k = Math.max(W / sw, (foot - top) / sh);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{0.42f, 0, 0, 0, 0, 0, 0.42f, 0, 0, 0, 0, 0, 0.46f, 0, 0, 0, 0, 0, 1, 0})));
            cv.drawBitmap(soft, null, new RectF((W - sw * k) / 2f, top, (W + sw * k) / 2f, top + sh * k), p);
            if (soft != st) soft.recycle();
        } else {
            inside(f, top, foot);
        }
        // the floodlights at the sides
        for (float x : new float[]{W * 0.03f, W * 0.97f}) {
            glowAt(f, x, f.y(0.44f), 120f, 0x90FFFFFF);
            Paint lamp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lamp.setColor(0xFFFFFFFF);
            for (int i = 0; i < 4; i++) cv.drawCircle(x + (x < W / 2f ? i * 16f : -i * 16f), f.y(0.44f) + i * 6f, 4.5f, lamp);
        }
        // the sides' glows and smoke, darker at the very top
        int hc = 0xFF000000 | f.d.home.kit, ac = 0xFF000000 | f.d.away.kit;
        glowAt(f, -W * 0.08f, f.y(0.36f), W * 0.85f, a(hc, 150));
        glowAt(f, W * 1.08f, f.y(0.36f), W * 0.85f, a(ac, 150));
        RectF left = new RectF(0f, 0f, W * 0.55f, f.full), right = new RectF(W * 0.45f, 0f, W, f.full);
        texture(f, noise(22, 30, f.seed + 7), left, mix(hc, 0xFFFFFFFF, 0.1f), 0.16f);
        texture(f, noise(22, 30, f.seed + 8), right, mix(ac, 0xFFFFFFFF, 0.1f), 0.16f);
        band(f, 0f, 0f, W, f.y(0.3f), 0xE0050608, 0x00050608);
        band(f, 0f, f.y(0.75f), W, f.full, 0x00050608, 0xB0050608);
    }

    /**
     * A drawn stadium's inside between top and foot (no photo of the ground): the far stand rising in tiers of seats (in
     * both kits' colours, flecked with the crowd), its roof's edge with a row of lights, the advertising boards' glow and the
     * near touchline's grass under the lights.
     */
    private static void inside(MatchdayPoster.Frame f, float top, float foot) {
        Canvas cv = f.cv;
        Random r = f.random(71);
        float span = foot - top, roof = top + span * 0.12f, boards = top + span * 0.70f, grass = boards + span * 0.05f;
        // the roof's underside and its edge of lights
        band(f, 0f, top, W, roof, 0xFF07080C, 0xFF14161E);
        Paint lamp = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (float x = 12f; x < W; x += 26f) {
            lamp.setColor(0x40FFF4DA);
            cv.drawCircle(x, roof - 6f, 7f, lamp);
            lamp.setColor(0xD0FFF8E8);
            cv.drawCircle(x, roof - 6f, 2f, lamp);
        }
        // the stand: rows of seats rising away, out of focus: soft bands, a few lights of the crowd in the two colours
        int hc = 0xFF000000 | f.d.home.kit, ac = 0xFF000000 | f.d.away.kit;
        int rows = 16;
        Paint seat = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < rows; i++) {
            float y0 = roof + (boards - roof) * i / rows, y1 = roof + (boards - roof) * (i + 1) / rows;
            float shade = 0.5f + 0.5f * i / rows;
            seat.setShader(new LinearGradient(0f, 0f, W, 0f, mix(0xFF0E1015, hc, 0.16f * shade), mix(0xFF0E1015, ac, 0.16f * shade),
                    Shader.TileMode.CLAMP));
            cv.drawRect(0f, y0, W, y1, seat);
            seat.setShader(null);
            seat.setColor(0x26000000);
            cv.drawRect(0f, y1 - (y1 - y0) * 0.28f, W, y1, seat);
            for (int k = 0; k < 18; k++) {
                float x = r.nextFloat() * W;
                int c = r.nextFloat() < 0.6f ? (x < W / 2f ? hc : ac) : 0xFFE8E2D6;
                seat.setColor(a(mix(c, 0xFFFFFFFF, 0.2f), 30 + r.nextInt(50)));
                cv.drawCircle(x, (y0 + y1) / 2f, 2f + r.nextFloat() * 3f, seat);
            }
        }
        // the boards' glow and the grass
        band(f, 0f, boards, W, grass, 0xFF2A3140, 0xFF1A202C);
        Paint board = new Paint();
        for (float x = 0f; x < W; x += 180f) {
            board.setColor(a(x < W / 2f ? hc : ac, 120));
            cv.drawRect(x + 4f, boards + 4f, x + 176f, grass - 4f, board);
        }
        band(f, 0f, grass, W, foot, 0xFF1F4A26, 0xFF0F2414);
        glowAt(f, W / 2f, grass, W * 0.6f, 0x30FFFFFF);
    }

    // ---- 4. the grunge walls ------------------------------------------------------------------------------------------

    /**
     * Two peeling walls meeting at a dark crack down the middle: the left in the home kit's colour, the right in the away
     * kit's (the bundled peeling-paint photograph toned to each, its bare plaster showing light; else drawn), dark below
     * for the words.
     */
    private static void grunge(MatchdayPoster.Frame f) {
        for (int side = 0; side < 2; side++) {
            int kit = 0xFF000000 | (side == 0 ? f.d.home.kit : f.d.away.kit);
            RectF half = new RectF(side == 0 ? 0f : W / 2f, 0f, side == 0 ? W / 2f : W, f.full);
            if (!wallPhoto(f, PEELING, half, deep(kit, 0.05f), side == 0 ? 0.08f : 0.78f, 255)) drawnWall(f, side, kit, half);
        }
        seamCrack(f);
        band(f, 0f, f.y(0.76f), W, f.full, 0x00000000, 0x99000000);
    }

    /** A drawn peeling wall over one half: the kit's paint, blotched, with patches of bare plaster and cracks. */
    private static void drawnWall(MatchdayPoster.Frame f, int side, int kit, RectF all) {
        Canvas cv = f.cv;
        Random r = f.random(81 + side);
        int paint = deep(kit, 0.12f);
        float x0 = all.left, x1 = all.right;
        cv.save();
        cv.clipRect(all);
        band(f, x0, 0f, x1, f.full, mix(paint, 0xFF000000, 0.15f), mix(paint, 0xFF000000, 0.35f));
        texture(f, noise(26, 34, f.seed + 20 + side), all, mix(paint, 0xFFFFFFFF, 0.25f), 0.22f);
        textureDark(f, noise(30, 40, f.seed + 22 + side), all, 0xFF000000, 0.22f);
        for (int i = 0; i < 13; i++) {
            float cx = x0 + (side == 0 ? (float) Math.pow(r.nextFloat(), 1.6) : 1f - (float) Math.pow(r.nextFloat(), 1.6)) * (x1 - x0);
            float cy = (float) Math.pow(r.nextFloat(), 1.3) * f.y(0.95f);
            float rad = 14f + r.nextFloat() * 46f;
            Path blob = new Path();
            int pts = 9;
            for (int k = 0; k < pts; k++) {
                double ang = k * Math.PI * 2 / pts;
                float rr = rad * (0.5f + r.nextFloat() * 0.8f);
                float px = cx + (float) Math.cos(ang) * rr * 1.5f, py = cy + (float) Math.sin(ang) * rr;
                if (k == 0) blob.moveTo(px, py);
                else blob.lineTo(px, py);
            }
            blob.close();
            Paint lip = new Paint(Paint.ANTI_ALIAS_FLAG);
            lip.setColor(0x66000000);
            cv.save();
            cv.translate(2.5f, 3f);
            cv.drawPath(blob, lip);
            cv.restore();
            Paint bare = new Paint(Paint.ANTI_ALIAS_FLAG);
            bare.setColor(mix(0xFFC9C5BD, kit, 0.12f));
            cv.drawPath(blob, bare);
        }
        textureDark(f, noise(300, 380, f.seed + 24 + side), all, 0xFF000000, 0.16f);
        cracks(f, r, x0, 0f, x1, f.full, 6, 0x99000000, 1.8f);
        cv.restore();
    }

    /** The dark, jagged crack where the two walls meet, down the middle: wider and narrower as it goes, with a soft shadow. */
    private static void seamCrack(MatchdayPoster.Frame f) {
        Random r = f.random(89);
        int n = 0;
        float[] xs = new float[400], ws = new float[400], ys = new float[400];
        float x = W / 2f;
        for (float y = -6f; y < f.full + 30f && n < xs.length; y += 10f + r.nextFloat() * 22f) {
            x = W / 2f + Math.max(-9f, Math.min(9f, x - W / 2f + (r.nextFloat() - 0.5f) * 9f));
            xs[n] = x;
            ys[n] = y;
            ws[n] = 1.6f + r.nextFloat() * (r.nextFloat() < 0.15f ? 7f : 3.2f);
            n++;
        }
        Path p = new Path();
        p.moveTo(xs[0] - ws[0], ys[0]);
        for (int i = 1; i < n; i++) p.lineTo(xs[i] - ws[i], ys[i]);
        for (int i = n - 1; i >= 0; i--) p.lineTo(xs[i] + ws[i] * 0.8f, ys[i]);
        p.close();
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x8C000000);
        shadow.setMaskFilter(new BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL));
        f.cv.drawPath(p, shadow);
        Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        dark.setColor(0xF00C0907);
        f.cv.drawPath(p, dark);
    }

    // ---- 5. the monochrome face-off -----------------------------------------------------------------------------------

    /** Charcoal and sepia: the broken plaster photograph graded dark (else a drawn grain), amber haze, torn edges. */
    private static void mono(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF1C1915);
        RectF all = new RectF(0f, 0f, W, f.full);
        if (!wallPhoto(f, BROKEN, all, 0xFF3E352B, 0.35f, 46)) {
            texture(f, noise(30, 45, f.seed), all, 0xFF8C7A62, 0.18f);
            textureDark(f, noise(34, 50, f.seed + 1), all, 0xFF000000, 0.3f);
        }
        // amber haze low in the middle, a little at the top
        glowAt(f, W / 2f, f.y(0.80f), W * 0.62f, 0x70D9A55E);
        glowAt(f, W / 2f, f.y(0.12f), W * 0.5f, 0x30C89B62);
        // the vignette
        Paint vig = new Paint();
        vig.setShader(new RadialGradient(W / 2f, f.full * 0.5f, f.full * 0.68f, new int[]{0x00000000, 0x00000000, 0xC0000000},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(all, vig);
        // torn paper at the top and the foot
        Random r = f.random(91);
        for (int edge = 0; edge < 2; edge++) {
            Path torn = new Path();
            float y0 = edge == 0 ? 0f : f.full;
            torn.moveTo(0f, y0);
            for (float x = 0f; x <= W + 20f; x += 18f + r.nextFloat() * 22f) {
                float d = 6f + r.nextFloat() * 22f;
                torn.lineTo(x, edge == 0 ? d : f.full - d);
            }
            torn.lineTo(W, y0);
            torn.close();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xE0100E0B);
            cv.drawPath(torn, p);
        }
        texture(f, noise(270, 405, f.seed + 2), all, 0xFFE8D6B6, 0.07f);
    }

    // ---- 6. the six slices: the light ground ---------------------------------------------------------------------------

    /** A light grey studio ground with the plaster photograph multiplied in (else a drawn speckle), soft white strips. */
    private static void slices(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFFE8EAE9);
        RectF all = new RectF(0f, 0f, W, f.full);
        if (!plaster(f, all, 255)) texture(f, noise(24, 30, f.seed), all, 0xFFFFFFFF, 0.35f);
        textureDark(f, noise(360, 450, f.seed + 1), all, 0xFF505654, 0.12f);
        // broad soft white strips along the slices' slant
        Paint strip = new Paint(Paint.ANTI_ALIAS_FLAG);
        strip.setColor(0x60FFFFFF);
        for (float x0 : new float[]{-0.55f, -0.15f, 0.30f, 0.80f}) {
            Path p = new Path();
            float b = f.full;
            p.moveTo(x0 * W, 0f);
            p.lineTo(x0 * W + 70f, 0f);
            p.lineTo(x0 * W + 70f + MatchdayPoster.SLANT_X * b, b);
            p.lineTo(x0 * W + MatchdayPoster.SLANT_X * b, b);
            p.close();
            cv.drawPath(p, strip);
        }
    }

    // ---- 7. pop art ---------------------------------------------------------------------------------------------------

    private static void popArt(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF121018);
        int[] hp = MatchdayPoster.palette(f.d.home), ap = MatchdayPoster.palette(f.d.away);
        float cx = W / 2f, cy = f.y(0.5f);
        Random r = f.random(101);
        // shard bursts from the middle: each side's facets in its own palette
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int n = 44;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n + r.nextFloat() * 0.05, a1 = (i + 1) * Math.PI * 2 / n;
            float len = W * (0.7f + r.nextFloat() * 0.5f);
            boolean left = Math.cos((a0 + a1) / 2) < 0;
            int[] pal = left ? hp : ap;
            p.setColor(pal[r.nextInt(pal.length)]);
            Path tri = new Path();
            tri.moveTo(cx, cy);
            tri.lineTo(cx + (float) Math.cos(a0) * len, cy + (float) Math.sin(a0) * len * 1.25f);
            tri.lineTo(cx + (float) Math.cos(a1) * len, cy + (float) Math.sin(a1) * len * 1.25f);
            tri.close();
            cv.drawPath(tri, p);
        }
        // a few big facets breaking the burst
        for (int i = 0; i < 16; i++) {
            boolean left = i % 2 == 0;
            int[] pal = left ? hp : ap;
            p.setColor(a(pal[r.nextInt(pal.length)], 200));
            float x = left ? r.nextFloat() * W * 0.45f : W * 0.55f + r.nextFloat() * W * 0.45f, y = r.nextFloat() * f.full;
            Path tri = new Path();
            tri.moveTo(x, y);
            tri.lineTo(x + (r.nextFloat() - 0.5f) * 260f, y + (r.nextFloat() - 0.5f) * 260f);
            tri.lineTo(x + (r.nextFloat() - 0.5f) * 260f, y + (r.nextFloat() - 0.5f) * 260f);
            tri.close();
            cv.drawPath(tri, p);
        }
        // the white lightning dividers
        Paint bolt = new Paint(Paint.ANTI_ALIAS_FLAG);
        bolt.setStyle(Paint.Style.STROKE);
        bolt.setStrokeWidth(7f);
        bolt.setStrokeJoin(Paint.Join.MITER);
        bolt.setColor(0xFFFFFFFF);
        for (float bx : new float[]{W * 0.4f, W * 0.6f}) {
            Path z = new Path();
            z.moveTo(bx, 0f);
            float y = 0f, x = bx;
            while (y < f.full) {
                y += 60f + r.nextFloat() * 70f;
                x = bx + (r.nextFloat() - 0.5f) * 60f;
                z.lineTo(x, y);
            }
            cv.drawPath(z, bolt);
        }
        // the faceted trophy in the middle: a cup, its handles, its stem and base in gold facets
        trophy(f, cx, f.y(0.30f), f.y(0.76f));
        band(f, 0f, f.y(0.84f), W, f.full, 0x00000000, 0xD0000000);
        band(f, 0f, 0f, W, f.y(0.16f), 0xC0000000, 0x00000000);
    }

    /** A generic faceted trophy (no competition's own) between top and foot about x. */
    private static void trophy(MatchdayPoster.Frame f, float x, float top, float foot) {
        Canvas cv = f.cv;
        float h = foot - top, w = h * 0.5f;
        int[] gold = {0xFFFFE08A, 0xFFE8B84A, 0xFFC08A26, 0xFF8E5E14, 0xFFFFF1C2};
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cupTop = top + h * 0.02f, cupFoot = top + h * 0.5f;
        float[][] facets = {
                {x - w / 2f, cupTop, x, cupTop, x - w * 0.3f, cupFoot},
                {x, cupTop, x + w / 2f, cupTop, x + w * 0.3f, cupFoot},
                {x, cupTop, x - w * 0.3f, cupFoot, x + w * 0.3f, cupFoot},
                {x - w * 0.3f, cupFoot, x + w * 0.3f, cupFoot, x, cupFoot + h * 0.08f},
                {x - w * 0.08f, cupFoot + h * 0.06f, x + w * 0.08f, cupFoot + h * 0.06f, x, top + h * 0.78f},
                {x - w * 0.36f, top + h * 0.8f, x + w * 0.36f, top + h * 0.8f, x, top + h * 0.74f},
                {x - w * 0.42f, foot, x + w * 0.42f, foot, x, top + h * 0.8f}};
        for (int i = 0; i < facets.length; i++) {
            float[] t = facets[i];
            Path tri = new Path();
            tri.moveTo(t[0], t[1]);
            tri.lineTo(t[2], t[3]);
            tri.lineTo(t[4], t[5]);
            tri.close();
            p.setColor(gold[i % gold.length]);
            cv.drawPath(tri, p);
        }
        Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
        handle.setStyle(Paint.Style.STROKE);
        handle.setStrokeWidth(w * 0.08f);
        handle.setColor(gold[1]);
        cv.drawArc(new RectF(x - w * 0.75f, cupTop + h * 0.06f, x - w * 0.25f, cupTop + h * 0.3f), 90f, 180f, false, handle);
        handle.setColor(gold[2]);
        cv.drawArc(new RectF(x + w * 0.25f, cupTop + h * 0.06f, x + w * 0.75f, cupTop + h * 0.3f), -90f, 180f, false, handle);
    }

    // ---- 8. the chevron glow ------------------------------------------------------------------------------------------

    private static void chevron(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF05070D);
        glowAt(f, W / 2f, f.y(0.35f), W * 0.7f, 0x30344A7A);
        for (int side = 0; side < 2; side++) {
            int kit = MatchdayPoster.readable(0xFF000000 | (side == 0 ? f.d.home.kit : f.d.away.kit), 0xFF05070D, 2.4);
            float dir = side == 0 ? 1f : -1f, base = side == 0 ? W * 0.02f : W * 0.98f;
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            bar.setStyle(Paint.Style.STROKE);
            bar.setStrokeWidth(16f);
            bar.setStrokeCap(Paint.Cap.SQUARE);
            Paint halo = new Paint(bar);
            halo.setStrokeWidth(30f);
            halo.setMaskFilter(new BlurMaskFilter(18f, BlurMaskFilter.Blur.NORMAL));
            for (int i = 0; i < 6; i++) {
                float x = base + dir * i * 58f, mid = f.y(0.36f);
                Path v = new Path();
                v.moveTo(x, mid - 330f);
                v.lineTo(x + dir * 150f, mid);
                v.lineTo(x, mid + 330f);
                int al = 230 - i * 34;
                halo.setColor(a(kit, al / 2));
                bar.setColor(a(mix(kit, 0xFFFFFFFF, 0.25f), al));
                cv.drawPath(v, halo);
                cv.drawPath(v, bar);
            }
        }
        // the white beam down the middle
        Paint beam = new Paint();
        beam.setShader(new LinearGradient(W / 2f - 60f, 0f, W / 2f + 60f, 0f, new int[]{0x00FFFFFF, 0x90FFFFFF, 0xFFFFFFFF, 0x90FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.4f, 0.5f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(W / 2f - 60f, 0f, W / 2f + 60f, f.y(0.72f), beam);
        // the floodlit mist low down, then dark for the lockup
        Paint mist = new Paint();
        mist.setShader(new LinearGradient(0f, f.y(0.56f), 0f, f.y(0.74f), new int[]{0x00DDE6F5, 0x66DDE6F5, 0x00DDE6F5}, null, Shader.TileMode.CLAMP));
        cv.drawRect(0f, f.y(0.56f), W, f.y(0.74f), mist);
        band(f, 0f, f.y(0.70f), W, f.full, 0x0005070D, 0xF005070D);
    }

    // ---- 9. the neon beam ---------------------------------------------------------------------------------------------

    private static void neon(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF050608);
        RectF all = new RectF(0f, 0f, W, f.full);
        texture(f, noise(28, 36, f.seed), all, 0xFF3A4150, 0.22f);
        Paint sheen = new Paint();
        sheen.setShader(new LinearGradient(0f, 0f, W, f.full, new int[]{0x00FFFFFF, 0x14FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        cv.drawRect(all, sheen);
        int hc = MatchdayPoster.readable(0xFF000000 | f.d.home.kit, 0xFF050608, 3.5), ac = MatchdayPoster.readable(0xFF000000 | f.d.away.kit, 0xFF050608, 3.5);
        // the beam: the kits' glows either side of a white core
        float top = f.y(0.02f), foot = f.y(0.80f);
        Paint g = new Paint();
        g.setShader(new LinearGradient(W / 2f - 170f, 0f, W / 2f, 0f, 0x00000000 | (hc & 0xFFFFFF), a(hc, 200), Shader.TileMode.CLAMP));
        cv.drawRect(W / 2f - 170f, top, W / 2f, foot, g);
        g.setShader(new LinearGradient(W / 2f, 0f, W / 2f + 170f, 0f, a(ac, 200), ac & 0xFFFFFF, Shader.TileMode.CLAMP));
        cv.drawRect(W / 2f, top, W / 2f + 170f, foot, g);
        Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
        core.setColor(0xFFFFFFFF);
        core.setMaskFilter(new BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL));
        cv.drawRect(W / 2f - 4f, top, W / 2f + 4f, foot, core);
        // sparks off the beam
        Random r = f.random(111);
        Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
        spark.setStrokeWidth(2.2f);
        for (int i = 0; i < 70; i++) {
            float y = top + r.nextFloat() * (foot - top), len = 6f + r.nextFloat() * 22f;
            boolean left = r.nextBoolean();
            float x = W / 2f + (left ? -1f : 1f) * (6f + (float) Math.pow(r.nextFloat(), 2) * 160f);
            spark.setColor(a(mix(left ? hc : ac, 0xFFFFFFFF, 0.6f), 120 + r.nextInt(135)));
            cv.drawLine(x, y, x + (left ? -len : len), y - len * 0.4f, spark);
        }
        // the brushed-metal frame, its corners cut
        float m = 26f, cut = 60f;
        Path frame = new Path();
        frame.moveTo(m + cut, m);
        frame.lineTo(W - m, m);
        frame.lineTo(W - m, f.full - m - cut);
        frame.lineTo(W - m - cut, f.full - m);
        frame.lineTo(m, f.full - m);
        frame.lineTo(m, m + cut);
        frame.close();
        Paint metal = new Paint(Paint.ANTI_ALIAS_FLAG);
        metal.setStyle(Paint.Style.STROKE);
        metal.setStrokeWidth(10f);
        metal.setShader(new LinearGradient(0f, 0f, W, f.full, new int[]{0xFF5A6068, 0xFFE6EAF0, 0xFF7B828C, 0xFFD0D5DC, 0xFF4F555D},
                null, Shader.TileMode.CLAMP));
        cv.drawPath(frame, metal);
        band(f, 0f, f.y(0.78f), W, f.full, 0x00050608, 0xE0050608);
    }

    // ---- 10. the bokeh layers -----------------------------------------------------------------------------------------

    private static void bokeh(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF090A10);
        Random r = f.random(121);
        for (int side = 0; side < 2; side++) {
            int kit = MatchdayPoster.readable(0xFF000000 | (side == 0 ? f.d.home.kit : f.d.away.kit), 0xFF090A10, 2.2);
            glowAt(f, side == 0 ? 0f : W, f.y(0.4f), W * 0.7f, a(kit, 90));
            for (int i = 0; i < 34; i++) {
                float x = side == 0 ? r.nextFloat() * W * 0.55f : W * 0.45f + r.nextFloat() * W * 0.55f;
                float y = r.nextFloat() * f.y(0.85f), rad = 14f + (float) Math.pow(r.nextFloat(), 2) * 100f;
                int c = mix(kit, 0xFFFFFFFF, r.nextFloat() * 0.5f);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setShader(new RadialGradient(x, y, rad, new int[]{a(c, 70 + r.nextInt(60)), a(c, 50), a(c, 0)},
                        new float[]{0f, 0.82f, 1f}, Shader.TileMode.CLAMP));
                cv.drawCircle(x, y, rad, p);
            }
        }
        band(f, 0f, f.y(0.74f), W, f.full, 0x00090A10, 0xF0090A10);
        band(f, 0f, 0f, W, f.y(0.1f), 0x90090A10, 0x00090A10);
    }

    // ---- 11. the arena spotlights -------------------------------------------------------------------------------------

    private static void arena(MatchdayPoster.Frame f) {
        Canvas cv = f.cv;
        fill(f, 0xFF050507);
        float floor = f.y(0.82f);
        // the stands, barely seen
        Random r = f.random(131);
        Paint seat = new Paint();
        for (int i = 0; i < 700; i++) {
            float y = f.y(0.1f) + r.nextFloat() * (floor - f.y(0.1f)) * 0.8f;
            seat.setColor(a(0xFF6C7080, 10 + r.nextInt(30)));
            float x = r.nextFloat() * W;
            cv.drawRect(x, y, x + 4f, y + 2.5f, seat);
        }
        // the two beams, white-gold, from above to the floor
        for (float bx : new float[]{W * 0.28f, W * 0.72f}) {
            Path cone = new Path();
            cone.moveTo(bx - 30f, 0f);
            cone.lineTo(bx + 30f, 0f);
            cone.lineTo(bx + W * 0.22f, floor);
            cone.lineTo(bx - W * 0.22f, floor);
            cone.close();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0f, 0f, 0f, floor, 0x70FFF1CC, 0x24FFE0A0, Shader.TileMode.CLAMP));
            p.setMaskFilter(new BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL));
            cv.drawPath(cone, p);
            glowAt(f, bx, floor, W * 0.2f, 0x60FFE6B0);
            // its pool on the glossy floor, and its reflection
            Paint pool = new Paint(Paint.ANTI_ALIAS_FLAG);
            pool.setShader(new RadialGradient(bx, floor + 14f, W * 0.22f, 0x80FFEBC2, 0x00FFEBC2, Shader.TileMode.CLAMP));
            cv.save();
            cv.scale(1f, 0.22f, bx, floor + 14f);
            cv.drawCircle(bx, floor + 14f, W * 0.22f, pool);
            cv.restore();
        }
        // the glossy floor
        Paint gloss = new Paint();
        gloss.setShader(new LinearGradient(0f, floor, 0f, f.full, 0x401A1A22, 0xE0050507, Shader.TileMode.CLAMP));
        cv.drawRect(0f, floor, W, f.full, gloss);
        Paint line = new Paint();
        line.setColor(0x40FFE9B8);
        cv.drawRect(0f, floor - 1f, W, floor + 1f, line);
        band(f, 0f, 0f, W, f.y(0.15f), 0xC0050507, 0x00050507);
    }
}
