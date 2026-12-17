package com.gathin.homefieldtv;

/**
 * The title page's veil behind a playing trailer ("everything on the page except the trailer and PLAY FROM blurred and a
 * little dimmed while the trailer plays, the trailer lifting out of it"): its timing and its blur, kept pure so they are
 * tested apart from any drawing.
 *
 * <pre>
 *   the blur      ONE picture of the page behind (the ground, the words, the buttons and the cast; never the trailer's
 *                 card or the rows under PLAY FROM), drawn at an eighth of its size (SHRINK), box-blurred PASSES times
 *                 at RADIUS (about a Gaussian of 24 screen px) and dimmed to DIM on a background thread; drawn back
 *                 stretched over the page (one bitmap, filtered) with the trailer's card and the rows sharp over it. No
 *                 blur is ever worked out per frame, and nothing touches the video's own picture.
 *   the timing    in over MS (ease out), back the same way from wherever it was (as long as its share of the way)
 *   the lift      the trailer's window from 1 to LIFT (about its middle) over the same MS, with a soft shadow and glow
 * </pre>
 *
 * RenderEffect (API 31) isn't used: it would blur the page again every frame the video draws, where this blurs it once.
 */
final class TrailerVeil {
    /** How long the veil and the lift take, in or out (ms): the trailer's own fade in. */
    static final long MS = Trailer.FADE_IN_MS;
    /** The window's size lifted (1.06 of the card), and the page's brightness under the veil. */
    static final float LIFT = 1.06f, DIM = 0.72f;
    /** The picture of the page is drawn this many times smaller, then blurred this far (its px) this many times. */
    static final int SHRINK = 8, RADIUS = 3, PASSES = 3;

    private float from, to;
    /** When it set off (ms; -1: at rest at to). */
    private long at = -1;
    private long span = MS;

    /** Where it goes: in (on) or out, from where it is now (now: uptime ms). */
    void to(boolean on, long now) {
        float goal = on ? 1f : 0f;
        if (goal == to && (at < 0 || now - at < span)) return;
        float v = value(now);
        from = v;
        to = goal;
        span = Math.max(1L, Math.round(MS * Math.abs(goal - v)));
        at = v == goal ? -1 : now;
    }

    /** There at once (Lite, tests). */
    void jump(boolean on) {
        from = to = on ? 1f : 0f;
        at = -1;
    }

    /** Where it goes (true: in). */
    boolean target() {
        return to > 0.5f;
    }

    /** How far in it is at now (0: none, 1: all). */
    float value(long now) {
        if (at < 0) return to;
        float k = clamp((now - at) / (float) span);
        return from + (to - from) * ease(k);
    }

    /** Still on its way at now (draw again next frame). */
    boolean moving(long now) {
        return at >= 0 && now - at < span;
    }

    /** Pure: the ease of the veil and the lift (cubic out: quick to start, settling softly). */
    static float ease(float t) {
        float u = 1f - clamp(t);
        return 1f - u * u * u;
    }

    /** Pure: the window's size at a share v of the lift. */
    static float lift(float v) {
        return 1f + (LIFT - 1f) * clamp(v);
    }

    /** Pure: a side of the small picture for a side of the page (px, never 0). */
    static int small(int side) {
        return Math.max(1, (side + SHRINK - 1) / SHRINK);
    }

    /**
     * Pure: px (w x h, ARGB) box-blurred passes times at radius r, in place: across, then down, each a running sum (a
     * pixel's cost is the same whatever r is); the edges stretched. A few passes are about a Gaussian.
     */
    static void blur(int[] px, int w, int h, int r, int passes) {
        if (r < 1 || w < 1 || h < 1 || passes < 1 || px.length < w * h) return;
        int[] tmp = new int[w * h];
        for (int p = 0; p < passes; p++) {
            line(px, tmp, w, h, r, 1, w);
            line(tmp, px, h, w, r, w, 1);
        }
    }

    /**
     * One box pass along every line of src into dst: n lines of len pixels, a step between a line's pixels and a stride
     * between lines (across: 1 and w; down: w and 1).
     */
    private static void line(int[] src, int[] dst, int len, int n, int r, int step, int stride) {
        int div = 2 * r + 1, half = r;
        for (int l = 0; l < n; l++) {
            int base = l * stride;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[base + Math.max(0, Math.min(len - 1, i)) * step];
                sa += c >>> 24;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int i = 0; i < len; i++) {
                // Rounded, so a pass neither darkens nor lightens the page on the whole.
                dst[base + i * step] = (sa + half) / div << 24 | (sr + half) / div << 16 | (sg + half) / div << 8 | (sb + half) / div;
                int out = src[base + Math.max(0, i - r) * step], in = src[base + Math.min(len - 1, i + r + 1) * step];
                sa += (in >>> 24) - (out >>> 24);
                sr += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                sg += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                sb += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    /** Pure: every pixel's colour darkened to k of itself (its opacity kept). */
    static void dim(int[] px, float k) {
        int m = Math.round(clamp(k) * 256f);
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            px[i] = (c & 0xFF000000) | ((((c >> 16) & 0xFF) * m) >> 8) << 16 | ((((c >> 8) & 0xFF) * m) >> 8) << 8 | ((c & 0xFF) * m) >> 8;
        }
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
