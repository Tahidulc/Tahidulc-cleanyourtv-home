package com.gathin.broadcast;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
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
 *   patch       tight: the box and MARGIN past it (2 px on a 1080p picture, scaled: unit()) solid, 98 %, then a soft
 *               edge FEATHER wide fading into the picture, nearly square corners, in the picture's own colours (each
 *               column blending from the video just above the box to just below it: patch()), or a neutral dark at
 *               85 % when the picture could not be read (neutral())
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
 * Nothing is made while drawing: the paints, the path and the patch's tiny picture (two rows of COLS colours, drawn
 * smooth across the box) are kept, the sizes worked out again only when the box or the words change.
 */
public final class HomefieldBadge {
    /** Homefield's amber (Cine.AMBER) and the mark's ink (Cine.AMBER_INK). */
    public static final int AMBER = 0xFFFFB547, INK = 0xFF1E1606;
    /** The patch's columns, each from the picture just above the box to just below it. */
    public static final int COLS = 8;
    /** The patch's colour when the picture can't be read, and how solid each patch is. */
    static final int NEUTRAL = 0xFF14151B, NEUTRAL_ALPHA = 217, MATCHED_ALPHA = 250;

    // The layout, as shares of the box (width w, height h), measured from the mock-up.
    static final float ROW_T = 0.080f, ROW_B = 0.384f, IN_L = 0.031f, IN_R = 0.969f;
    /** The gap after the mark and the quality box's width, as shares of the row's height. */
    static final float GAP = 0.12f, TAG_W = 2.06f;
    static final float LINE_Y = 0.522f, LINE_SIZE = 0.232f, LINE_DX = 0.027f;
    static final float BRACKET_TOP = 0.3125f, BRACKET_Y = 0.696f, STROKE = 0.018f, BRACKET_IN = 0.018f;
    static final float LIVE_Y = 0.875f, LIVE_SIZE = 0.16f, LIVE_TRACK = 0.67f;
    /**
     * The patch, in pixels of a 1080p picture (times unit()): solid MARGIN past the box (what still hides the logo's own
     * soft edge), its shape drawn EDGE past the box and blurred by BLUR (a radius), so it fades out over the next few
     * pixels into the picture (REACH past the box, all told); its corners CORNER round.
     */
    static final float MARGIN = 2f, EDGE = 5f, BLUR = 2f, REACH = EDGE + 2f * BLUR, CORNER = 2f;
    /** The outline's width, as a share of the row's height. */
    static final float OUTLINE = 0.05f;

    static final int OUTLINE_INK = 0xE6FFFFFF, WORD = 0xF2FFFFFF, TAG = 0x5CFFFFFF, TAG_INK = 0xFAFFFFFF, LINE = 0xE6FFFFFF,
            BRACKET = 0xA6F0F0F0, LIVE = 0xCCF5F5F5, MARK_ALPHA = 235;

    private final Typeface semibold, medium, regular;
    private final Paint patch = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF(), laidOut = new RectF();
    private final Matrix matrix = new Matrix();
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final Bitmap tiny = Bitmap.createBitmap(COLS, 2, Bitmap.Config.ARGB_8888);
    private final int[] px = new int[COLS * 2];
    private BlurMaskFilter blur;
    private float blurFor = -1f;
    private boolean neutral = true;

    private String tag = "", second = "";
    private boolean wordsChanged = true;
    // Worked out by layout() for laidOut.
    private float s, markX, markY, lightL, tagL, rowR, wordSize, tagSize, lineSize, liveSize, laidUnit = -1f;
    /** Screen pixels to a 1080p picture's: the patch's margin and soft edge scale with the picture. */
    private float unit = 1f;

    /** The faces: SemiBold for "homefield", Medium (or SemiBold) for the quality, Regular for the rest. */
    public HomefieldBadge(Typeface semibold, Typeface medium, Typeface regular) {
        this.semibold = semibold != null ? semibold : Typeface.DEFAULT_BOLD;
        this.medium = medium != null ? medium : this.semibold;
        this.regular = regular != null ? regular : Typeface.DEFAULT;
        patch.setShader(new BitmapShader(tiny, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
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

    /** The picture's scale: its height on the screen over 1080 (the patch's margin and edge are a 1080p picture's pixels). */
    public void unit(float u) {
        unit = u > 0.05f ? u : 1f;
    }

    /** The patch in the picture's colours: COLS colours just above the box, then COLS just below (alpha ignored). */
    public void patch(int[] colours) {
        patch(colours, colours, 1f);
    }

    /** The patch part way (t, 0 to 1) from one set of colours to another (the fade between two readings). */
    public void patch(int[] from, int[] to, float t) {
        float k = t < 0f ? 0f : t > 1f ? 1f : t;
        for (int i = 0; i < COLS * 2; i++) px[i] = mix(from[i], to[i], k);
        tiny.setPixels(px, 0, COLS, 0, 0, COLS, 2);
        neutral = false;
    }

    /** The neutral dark patch (the picture couldn't be read). */
    public void neutral() {
        for (int i = 0; i < COLS * 2; i++) px[i] = NEUTRAL;
        tiny.setPixels(px, 0, COLS, 0, 0, COLS, 2);
        neutral = true;
    }

    public boolean isNeutral() {
        return neutral;
    }

    /** Pure: a colour t of the way from a to b, solid. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1f - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1f - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1f - t) + (b & 0xFF) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** The patch's whole extent for a box (the box and REACH round it, at unit), into out: all the cover touches on the screen. */
    public static void extent(RectF box, float unit, RectF out) {
        float p = REACH * unit;
        out.set(box.left - p, box.top - p, box.right + p, box.bottom + p);
    }

    /** The patch's shape as drawn before its soft edge (the box and EDGE round it). */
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

        // The patch: the picture's colours, smooth across, solid just past the box and soft at its edge.
        shape(box, r);
        matrix.setScale(r.width() / COLS, r.height() / 2f);
        matrix.postTranslate(r.left, r.top);
        patch.getShader().setLocalMatrix(matrix);
        patch.setAlpha(neutral ? NEUTRAL_ALPHA : MATCHED_ALPHA);
        patch.setMaskFilter(blur);
        float rad = CORNER * unit;
        c.drawRoundRect(r, rad, rad, patch);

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
