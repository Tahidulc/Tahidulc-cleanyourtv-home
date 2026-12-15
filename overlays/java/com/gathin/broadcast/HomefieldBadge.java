package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * The family's logo cover, drawn over a channel's own logo where they lined it up (BadgeCoverView), the same in Homefield
 * TV and the phone: the approved mock-up "A, with the homefield box wider", every size a share of the cover's box so it
 * scales with it.
 *
 * <pre>
 *   ground      no box: the box and MARGIN past it (2 px on a 1080p picture, scaled: unit()) solid, then a soft edge
 *               fading into the picture a few pixels further (REACH past the box, all told), filled from the picture
 *               in a thin ring just round that (CoverFill: GW x GH cells, drawn smooth), so it reads as the picture
 *               going on with no logo in it; frosted glass instead when the picture can't be read (glass(): its tint
 *               the last good reading's, else neutral, a light sheen down it and a faint light rim)
 *   shadow      a very soft dark shape (35 %) behind the letters only: the top row, line two and LIVE, so white
 *               letters read on a bright picture; made once for each size of the box, never per frame
 *   top row     the top 31 %: Homefield's mark (the amber rounded square with its house, as Dark.mark draws it) at the
 *               left, square, the row's height; just after it a thin white outline round the rest of the row, with
 *               "homefield" in it (Inter SemiBold, white) as large as fits; flush at its right, the same height, the
 *               quality box, see-through light (white at 36 %) with "UHD", "FHD" or "HD" from the playlist's name in
 *               white, square cornered (the broadcasters' own style); no quality, no box
 *   line two    what tells the channel apart, lower case, never the broadcaster's name (CoverWords.line: "main
 *               event"), Inter Regular, thin white
 *   bracket     a thin white line (65 %) from the mark down the left, under line two and up the right to the top row
 *   LIVE        letter-spaced, small, white 80 %, under the bracket
 * </pre>
 *
 * Nothing is made while drawing: the paints, the path and the ground's tiny picture (CoverFill's cells, drawn smooth
 * across the box) are kept; the sizes and the letters' shadow are worked out again only when the box or the words change.
 */
public final class HomefieldBadge {
    /** Homefield's amber (Cine.AMBER) and the mark's ink (Cine.AMBER_INK). */
    public static final int AMBER = 0xFFFFB547, INK = 0xFF1E1606;
    /** The frosted glass's tint when the picture was never read (a cool mid slate: the white letters read on it). */
    public static final int NEUTRAL = 0xFF464B57;
    /** The glass: its sheen (white, from the top, fading by half way down) and its rim, at full glass. */
    static final int SHEEN = 0x30FFFFFF, RIM = 0x38FFFFFF;
    /** The letters' shadow: how dark (35 %); its softness and its core's half height, as shares of each word's size. */
    static final int SHADOW = 0x59000000;
    static final float SHADOW_BLUR = 0.6f, SHADOW_CORE = 0.24f;

    // The layout, as shares of the box (width w, height h): the mock-up's, drawn as tight to the box as it goes (a hair
    // of margin all round), so no empty space is left inside the cover.
    static final float ROW_T = 0.012f, ROW_B = 0.359f, IN_L = 0.008f, IN_R = 0.992f;
    /** The gap after the mark and the quality box's width, as shares of the row's height. */
    static final float GAP = 0.12f, TAG_W = 2.06f;
    static final float LINE_Y = 0.517f, LINE_SIZE = 0.265f, LINE_DX = 0.027f;
    static final float BRACKET_TOP = 0.277f, BRACKET_Y = 0.715f, STROKE = 0.0205f, BRACKET_IN = 0.018f;
    static final float LIVE_Y = 0.919f, LIVE_SIZE = 0.183f, LIVE_TRACK = 0.67f;
    /**
     * The ground, in pixels of a 1080p picture (times unit()): solid MARGIN past the box (what still hides the logo's own
     * soft edge), its shape drawn EDGE past the box and blurred by BLUR (a radius), so it fades out over the next few
     * pixels into the picture (REACH past the box, all told); its corners CORNER round.
     */
    static final float MARGIN = 2f, EDGE = 5f, BLUR = 2f, REACH = EDGE + 2f * BLUR, CORNER = 2f;
    /** The outline's width, as a share of the row's height. */
    static final float OUTLINE = 0.05f;

    static final int OUTLINE_INK = 0xE6FFFFFF, WORD = 0xF2FFFFFF, TAG = 0x5CFFFFFF, TAG_INK = 0xFAFFFFFF, LINE = 0xE6FFFFFF,
            BRACKET = 0xA6F0F0F0, LIVE = 0xCCF5F5F5, MARK_ALPHA = 235;

    private final Typeface semibold, medium, regular;
    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
            sheen = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG),
            shade = new Paint(Paint.FILTER_BITMAP_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF(), laidOut = new RectF(), shadowBox = new RectF();
    private final Matrix matrix = new Matrix();
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    /** The ground's cells (CoverFill.GW x GH), drawn smooth over the box and REACH round it. */
    private final Bitmap cells = Bitmap.createBitmap(CoverFill.GW, CoverFill.GH, Bitmap.Config.ARGB_8888);
    private final int[] px = new int[CoverFill.GW * CoverFill.GH];
    private BlurMaskFilter blur;
    private float blurFor = -1f, glass = 1f;
    private boolean neutral = true;
    /** The letters' shadow (alpha only, half the screen's size: it is soft), made when the box or the words change. */
    private Bitmap shadow;
    private String shadowFor = "";
    private LinearGradient sheenFor;
    private float sheenTop = Float.NaN, sheenBottom = Float.NaN;

    private String tag = "", second = "";
    private boolean wordsChanged = true;
    // Worked out by layout() for laidOut.
    private float s, markX, markY, lightL, tagL, rowR, wordSize, tagSize, lineSize, liveSize, laidUnit = -1f;
    /** Screen pixels to a 1080p picture's: the ground's margin and soft edge scale with the picture. */
    private float unit = 1f;

    /** The faces: SemiBold for "homefield", Medium (or SemiBold) for the quality, Regular for the rest. */
    public HomefieldBadge(Typeface semibold, Typeface medium, Typeface regular) {
        this.semibold = semibold != null ? semibold : Typeface.DEFAULT_BOLD;
        this.medium = medium != null ? medium : this.semibold;
        this.regular = regular != null ? regular : Typeface.DEFAULT;
        ground.setShader(new BitmapShader(cells, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        rim.setStyle(Paint.Style.STROKE);
        shade.setColor(SHADOW);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.SQUARE);
        line.setStrokeJoin(Paint.Join.MITER);
        neutral();
    }

    /** The words from the channel's name in the playlist (the version playing): its quality tag and second line. */
    public void words(String channelName) {
        String q = CoverWords.quality(channelName), l = CoverWords.line(channelName);
        if (q.equals(tag) && l.equals(second)) return;
        tag = q;
        second = l;
        wordsChanged = true;
    }

    public String tag() {
        return tag;
    }

    public String second() {
        return second;
    }

    /** The picture's scale: its height on the screen over 1080 (the ground's margin and edge are a 1080p picture's pixels). */
    public void unit(float u) {
        unit = u > 0.05f ? u : 1f;
    }

    /** The ground from the picture round the logo: CoverFill.GW x GH solid colours (CoverFill.fill), glass none. */
    public void fill(int[] grid) {
        cells.setPixels(grid, 0, CoverFill.GW, 0, 0, CoverFill.GW, CoverFill.GH);
        neutral = false;
    }

    /** How much of the frosted glass shows over the ground, 0 (the picture's fill) to 1 (glass: the fill one tint). */
    public void glass(float amount) {
        glass = amount < 0f ? 0f : amount > 1f ? 1f : amount;
    }

    public float glassAmount() {
        return glass;
    }

    /** The neutral frosted glass (the picture not read yet, or never). */
    public void neutral() {
        java.util.Arrays.fill(px, NEUTRAL);
        cells.setPixels(px, 0, CoverFill.GW, 0, 0, CoverFill.GW, CoverFill.GH);
        glass = 1f;
        neutral = true;
    }

    public boolean isNeutral() {
        return neutral;
    }

    /** Pure: the frosted glass's tint from the picture's average round the logo: a little lighter, a little greyer. */
    public static int frosted(int average) {
        int r = (average >> 16) & 0xFF, g = (average >> 8) & 0xFF, b = average & 0xFF;
        int grey = (r * 30 + g * 59 + b * 11) / 100;
        r = Math.round((r * 0.75f + grey * 0.25f) * 0.86f + 255 * 0.14f);
        g = Math.round((g * 0.75f + grey * 0.25f) * 0.86f + 255 * 0.14f);
        b = Math.round((b * 0.75f + grey * 0.25f) * 0.86f + 255 * 0.14f);
        return 0xFF000000 | Math.min(255, r) << 16 | Math.min(255, g) << 8 | Math.min(255, b);
    }

    /** Pure: a colour t of the way from a to b, solid. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1f - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1f - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1f - t) + (b & 0xFF) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** The ground's whole extent for a box (the box and REACH round it, at unit), into out: all the cover touches on the screen. */
    public static void extent(RectF box, float unit, RectF out) {
        float p = REACH * unit;
        out.set(box.left - p, box.top - p, box.right + p, box.bottom + p);
    }

    /** The ground's shape as drawn before its soft edge (the box and EDGE round it). */
    private void shape(RectF box, RectF out) {
        float p = EDGE * unit;
        out.set(box.left - p, box.top - p, box.right + p, box.bottom + p);
    }

    /** The cover in box, at alpha (1 as it shows, 0.5 while being lined up). */
    public void draw(Canvas c, RectF box, float alpha) {
        if (box.width() < 2f || box.height() < 2f) return;
        if (wordsChanged || !box.equals(laidOut) || unit != laidUnit) layout(box);
        int save = alpha < 0.999f ? c.saveLayerAlpha(box.left - box.height(), box.top - box.height(), box.right + box.height(),
                box.bottom + box.height(), Math.round(alpha * 255)) : -1;
        float w = box.width(), h = box.height();

        // The ground: the picture's own round the logo filled in, smooth, solid just past the box and soft at its edge.
        shape(box, r);
        float reach = REACH * unit;
        matrix.setScale((w + 2f * reach) / CoverFill.GW, (h + 2f * reach) / CoverFill.GH);
        matrix.postTranslate(box.left - reach, box.top - reach);
        ground.getShader().setLocalMatrix(matrix);
        ground.setMaskFilter(blur);
        float rad = CORNER * unit;
        c.drawRoundRect(r, rad, rad, ground);
        // Frosted glass over it as far as it shows: a light sheen down from the top, a faint light rim.
        if (glass > 0.004f) {
            sheen.setAlpha(Math.round(255 * glass));
            sheen.setMaskFilter(blur);
            c.drawRoundRect(r, rad, rad, sheen);
            rim.setStrokeWidth(Math.max(1f, unit));
            rim.setColor(RIM);
            rim.setAlpha(Math.round((RIM >>> 24) * glass));
            float in = rim.getStrokeWidth() / 2f + MARGIN * unit;
            c.drawRect(r.left + in, r.top + in, r.right - in, r.bottom - in, rim);
        }
        // The letters' soft shadow.
        if (shadow != null) c.drawBitmap(shadow, null, shadowBox, shade);

        // The bracket, under the mark: down the left from the mark, along under line two, up the right to the row.
        float bl = markX + h * BRACKET_IN, by = box.top + BRACKET_Y * h, rowB = box.top + ROW_B * h;
        line.setColor(BRACKET);
        line.setStrokeWidth(Math.max(1f, STROKE * h));
        path.reset();
        path.moveTo(bl, box.top + BRACKET_TOP * h);
        path.lineTo(bl, by);
        path.lineTo(rowR, by);
        path.lineTo(rowR, rowB);
        c.drawPath(path, line);

        // The top row: the quality box (see-through light), the thin outline round "homefield" and it, then the mark.
        if (!tag.isEmpty()) {
            fill.setColor(TAG);
            c.drawRect(tagL, markY, rowR, markY + s, fill);
        }
        float sw = Math.max(1f, OUTLINE * s), half = sw / 2f;
        line.setColor(OUTLINE_INK);
        line.setStrokeWidth(sw);
        c.drawRect(lightL + half, markY + half, rowR - half, markY + s - half, line);
        mark(c, markX, markY, s);
        text.setLetterSpacing(0f);
        centred(c, "homefield", (lightL + tagL) / 2f, markY + s / 2f, semibold, wordSize, WORD);
        if (!tag.isEmpty()) centred(c, tag, (tagL + rowR) / 2f, markY + s / 2f, medium, tagSize, TAG_INK);

        // Line two, and LIVE.
        if (!second.isEmpty()) centred(c, second, box.left + w / 2f + LINE_DX * w, box.top + LINE_Y * h, regular, lineSize, LINE);
        // Android spaces each letter half before and half after, so the tracked word is still centred by its width.
        text.setLetterSpacing(LIVE_TRACK);
        centred(c, "LIVE", box.left + w / 2f, box.top + LIVE_Y * h, regular, liveSize, LIVE);
        text.setLetterSpacing(0f);
        if (save >= 0) c.restoreToCount(save);
    }

    /** The sizes for a box: each word as large as its place takes. */
    private void layout(RectF box) {
        laidOut.set(box);
        laidUnit = unit;
        wordsChanged = false;
        float w = box.width(), h = box.height();
        s = (ROW_B - ROW_T) * h;
        markX = box.left + IN_L * w;
        markY = box.top + ROW_T * h;
        rowR = box.left + IN_R * w;
        lightL = markX + s + GAP * s;
        tagL = tag.isEmpty() ? rowR : Math.max(lightL + s, rowR - TAG_W * s);
        text.setLetterSpacing(0f);
        wordSize = fit("homefield", semibold, 0.85f * s, (tagL - lightL) * 0.88f);
        tagSize = fit(tag.isEmpty() ? "UHD" : tag, medium, 0.65f * s, (rowR - tagL) * 0.84f);
        lineSize = fit(second.isEmpty() ? "x" : second, regular, LINE_SIZE * h, (IN_R - IN_L) * w * 0.9f);
        liveSize = LIVE_SIZE * h;
        float bw = Math.max(0.5f, BLUR * unit);
        if (Math.abs(bw - blurFor) > 0.25f) {
            blurFor = bw;
            blur = new BlurMaskFilter(bw, BlurMaskFilter.Blur.NORMAL);
        }
        float st = box.top - EDGE * unit, sb = box.top + h * 0.5f;
        if (sheenFor == null || st != sheenTop || sb != sheenBottom) {
            sheenTop = st;
            sheenBottom = sb;
            sheenFor = new LinearGradient(0f, st, 0f, sb, SHEEN, SHEEN & 0x00FFFFFF, Shader.TileMode.CLAMP);
            sheen.setShader(sheenFor);
        }
        shadow(box);
    }

    /**
     * The letters' shadow for the box as laid out: a soft dark smudge behind each word ("homefield", the quality, line
     * two, LIVE: not the mark, the ground or the lines), a low core blurred well past it so it has no edge to see, in an
     * alpha-only bitmap at half the screen's size, kept while its size is.
     */
    private void shadow(RectF box) {
        float w = box.width(), h = box.height(), pad = SHADOW_BLUR * Math.max(wordSize, lineSize) * 2.5f;
        shadowBox.set(box.left - pad, box.top - pad, box.right + pad, box.bottom + pad);
        // Moved only (lined up with the arrows, the picture moved): the same shadow, where the box is now.
        String key = w + "x" + h + '|' + tag + '|' + second;
        if (shadow != null && key.equals(shadowFor)) return;
        shadowFor = key;
        int bw = Math.max(1, Math.round(shadowBox.width() / 2f)), bh = Math.max(1, Math.round(shadowBox.height() / 2f));
        if (bw * bh > 1 << 20) {
            shadow = null;
            return;
        }
        if (shadow == null || shadow.getWidth() != bw || shadow.getHeight() != bh) {
            shadow = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8);
        } else {
            shadow.eraseColor(0);
        }
        Canvas sc = new Canvas(shadow);
        float k = bw / shadowBox.width();
        sc.scale(k, bh / shadowBox.height());
        sc.translate(-shadowBox.left, -shadowBox.top);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF000000);
        float rowY = markY + s / 2f;
        smudge(sc, p, "homefield", semibold, wordSize, wordSize, 0f, (lightL + tagL) / 2f, rowY, k);
        if (!tag.isEmpty()) smudge(sc, p, tag, medium, tagSize, wordSize, 0f, (tagL + rowR) / 2f, rowY, k);
        if (!second.isEmpty()) smudge(sc, p, second, regular, lineSize, lineSize, 0f, box.left + w / 2f + LINE_DX * w, box.top + LINE_Y * h, k);
        smudge(sc, p, "LIVE", regular, liveSize, Math.max(liveSize, lineSize), LIVE_TRACK, box.left + w / 2f, box.top + LIVE_Y * h, k);
        text.setLetterSpacing(0f);
    }

    /**
     * One word's smudge: a low rounded core its width, blurred by SHADOW_BLUR of soft (its size, or a larger word's for
     * a small one, so LIVE's is as soft as the rest); k the bitmap's scale.
     */
    private void smudge(Canvas sc, Paint p, String words, Typeface face, float size, float soft, float track, float cx, float cy, float k) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setLetterSpacing(track);
        float half = text.measureText(words) / 2f - size * 0.1f, low = size * SHADOW_CORE;
        if (half <= 0f) return;
        p.setMaskFilter(new BlurMaskFilter(Math.max(0.5f, SHADOW_BLUR * soft * k), BlurMaskFilter.Blur.NORMAL));
        sc.drawRoundRect(cx - half, cy - low, cx + half, cy + low, low, low, p);
    }

    /** Tests: how dark the letters' shadow is at a point on the screen (0 to 255, before its 35 %), as last laid out. */
    int shadowAt(float x, float y) {
        if (shadow == null || !shadowBox.contains(x, y)) return 0;
        int px = Math.min(shadow.getWidth() - 1, (int) ((x - shadowBox.left) / shadowBox.width() * shadow.getWidth()));
        int py = Math.min(shadow.getHeight() - 1, (int) ((y - shadowBox.top) / shadowBox.height() * shadow.getHeight()));
        return shadow.getPixel(px, py) >>> 24;
    }

    /** A size no larger than most, at which the words are no wider than room. */
    private float fit(String words, Typeface face, float most, float room) {
        text.setTypeface(face);
        text.setTextSize(100f);
        float at100 = text.measureText(words);
        if (at100 <= 0f || room <= 0f) return most;
        return Math.max(1f, Math.min(most, 100f * room / at100));
    }

    private void centred(Canvas c, String words, float cx, float cy, Typeface face, float size, int colour) {
        text.setTypeface(face);
        text.setTextSize(size);
        text.setColor(colour);
        text.getFontMetrics(fm);
        float x = cx - text.measureText(words) / 2f;
        c.drawText(words, x, cy - (fm.ascent + fm.descent) / 2f, text);
    }

    /** Homefield's mark (Dark.mark's shape): an amber rounded square with a house and a play shape cut into it. */
    private void mark(Canvas c, float x, float y, float s) {
        fill.setColor((MARK_ALPHA << 24) | (AMBER & 0xFFFFFF));
        c.drawRoundRect(x, y, x + s, y + s, s * 0.26f, s * 0.26f, fill);
        float cx = x + s / 2f;
        path.reset();
        path.moveTo(cx, y + s * 0.2f);
        path.lineTo(x + s * 0.8f, y + s * 0.46f);
        path.lineTo(x + s * 0.8f, y + s * 0.8f);
        path.lineTo(x + s * 0.2f, y + s * 0.8f);
        path.lineTo(x + s * 0.2f, y + s * 0.46f);
        path.close();
        fill.setColor((MARK_ALPHA << 24) | (INK & 0xFFFFFF));
        c.drawPath(path, fill);
        path.reset();
        path.moveTo(cx - s * 0.08f, y + s * 0.47f);
        path.lineTo(cx + s * 0.13f, y + s * 0.6f);
        path.lineTo(cx - s * 0.08f, y + s * 0.73f);
        path.close();
        fill.setColor(AMBER);
        c.drawPath(path, fill);
    }
}
