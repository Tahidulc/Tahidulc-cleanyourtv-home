package com.gathin.homefieldtv.breaks;

/**
 * Pure: the channel's own logo going as it goes to an ad break (BreakIntros), on a channel whose logo spot is lined up
 * (the logo cover's: CoverSpots). Twice a second a tiny copy of the picture (PictureWatch) holds the spot and an area of
 * the same size beside it, towards the middle of the picture: the logo is there when the spot is clearly brighter than
 * that reference or has clearly more edges, gone when it is neither. Seen, then gone for GONE_MS, is the logo gone: a
 * break only with a black, silent hand-over around its going, or once it has been gone 10 s (BreakProof); seen again for
 * a moment after that, the programme is back.
 */
public final class LogoWatch {
    /** What one copy says of the spot. */
    public static final int UNSURE = 0, PRESENT = 1, ABSENT = 2;
    /** What a copy changes: nothing, the logo gone (a sign of a break), the logo back (the programme). */
    public static final int NOTHING = 0, GONE = 1, BACK = 2;
    /** The logo gone this long, having been seen, is gone. */
    public static final long GONE_MS = 2_500L;
    /** Copies in a row the logo must be there to count as seen (and as back after going). */
    static final int SEEN_COPIES = 3;
    /** Copies saying it's gone, at least, over GONE_MS (one late copy doesn't make it gone). */
    static final int GONE_COPIES = 3;
    /** Clearly brighter (luma, of 255), clearly more edges (times the reference's, and at least this much more). */
    static final float BRIGHTER = 14f, EDGIER = 1.6f, EDGE_MORE = 3f;
    /** Gone: no brighter than this, edges no more than this many times the reference's (plus a little). */
    static final float SAME_LIGHT = 6f, SAME_EDGES = 1.2f, EDGE_SLACK = 2f;

    private int presentRun, goneCopies;
    private boolean seen, gone;
    private long goneSince = -1;

    /**
     * Pure: a copy w x h (ARGB) of the spot and its reference side by side, each half of it (spotLeft: the spot is the
     * left half): {the spot's mean luma, its edges, the reference's luma, its edges}; null when there is nothing to read.
     */
    public static float[] measures(int[] px, int w, int h, boolean spotLeft) {
        if (px == null || w < 4 || h < 2 || px.length < w * h) return null;
        int half = w / 2;
        int spotX = spotLeft ? 0 : w - half, refX = spotLeft ? w - half : 0;
        float[] s = measure(px, w, h, spotX, half), r = measure(px, w, h, refX, half);
        return new float[]{s[0], s[1], r[0], r[1]};
    }

    /**
     * Pure: what the copy covers for a logo spot (its left, top, width and height, shares of the frame): the spot and an
     * area as wide beside it towards the middle of the picture, {x0, y0, x1, y1} in shares, and 1 (else 0) when the spot
     * is the left half of it. Null when the two don't fit on the picture.
     */
    public static float[] region(float left, float top, float width, float height) {
        if (width <= 0f || height <= 0f) return null;
        boolean spotLeft = left + width / 2f < 0.5f;
        float x0 = spotLeft ? left : left - width, x1 = spotLeft ? left + 2f * width : left + width;
        float y0 = Math.max(0f, top), y1 = Math.min(1f, top + height);
        if (x0 < 0f || x1 > 1f || y1 - y0 <= 0f) return null;
        return new float[]{x0, y0, x1, y1, spotLeft ? 1f : 0f};
    }

    /** Pure: what measures say of the spot: PRESENT, ABSENT or UNSURE (nothing read). */
    public static int judge(float[] m) {
        return m == null || m.length < 4 ? UNSURE : judge(m[0], m[1], m[2], m[3]);
    }

    /** Pure: the spot's luma and edges against the reference's. */
    static int judge(float spotLuma, float spotEdges, float refLuma, float refEdges) {
        boolean brighter = spotLuma - refLuma >= BRIGHTER;
        boolean edgier = spotEdges >= refEdges * EDGIER && spotEdges - refEdges >= EDGE_MORE;
        if (brighter || edgier) return PRESENT;
        if (spotLuma - refLuma <= SAME_LIGHT && spotEdges <= refEdges * SAME_EDGES + EDGE_SLACK) return ABSENT;
        return UNSURE;
    }

    /** Pure: the mean luma and the mean step to the next pixel across and down of the columns x0 .. x0 + cw. */
    static float[] measure(int[] px, int w, int h, int x0, int cw) {
        double sum = 0, edges = 0;
        int n = 0, steps = 0;
        for (int y = 0; y < h; y++) {
            for (int x = x0; x < x0 + cw; x++) {
                int l = luma(px[y * w + x]);
                sum += l;
                n++;
                if (x + 1 < x0 + cw) {
                    edges += Math.abs(luma(px[y * w + x + 1]) - l);
                    steps++;
                }
                if (y + 1 < h) {
                    edges += Math.abs(luma(px[(y + 1) * w + x]) - l);
                    steps++;
                }
            }
        }
        return new float[]{n == 0 ? 0f : (float) (sum / n), steps == 0 ? 0f : (float) (edges / steps)};
    }

    /** Pure: a pixel's luma (BT.709 weights, 0 to 255). */
    static int luma(int argb) {
        int r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
        return (r * 54 + g * 183 + b * 19) >> 8;
    }

    /** A copy's verdict at t (ms): GONE once as the logo has gone, BACK once as it returns, else NOTHING. */
    public int feed(int look, long t) {
        switch (look) {
            case PRESENT:
                presentRun++;
                goneSince = -1;
                goneCopies = 0;
                if (presentRun >= SEEN_COPIES) {
                    seen = true;
                    if (gone) {
                        gone = false;
                        return BACK;
                    }
                }
                return NOTHING;
            case ABSENT:
                presentRun = 0;
                if (!seen || gone) return NOTHING;
                if (goneSince < 0) goneSince = t;
                goneCopies++;
                if (t - goneSince >= GONE_MS && goneCopies >= GONE_COPIES) {
                    gone = true;
                    return GONE;
                }
                return NOTHING;
            default:
                // not sure: no run of the logo, the run of its absence goes on
                presentRun = 0;
                return NOTHING;
        }
    }

    /** Whether the logo has been seen since the watch began (its going counts only then). */
    public boolean seen() {
        return seen;
    }

    /** When the run of its absence began (as GONE comes, the time the logo went); -1 for none. */
    public long goneSince() {
        return goneSince;
    }

    /**
     * The watch begun again inside a break (a break's programme over the picture: BreakIntros): the logo taken as seen
     * and gone, so its next run of copies there is the programme back (BACK), as if the watch had seen it go.
     */
    public void inBreak() {
        presentRun = goneCopies = 0;
        seen = gone = true;
        goneSince = -1;
    }

    /** Another channel, or the watch stopped: start again. */
    public void reset() {
        presentRun = goneCopies = 0;
        seen = gone = false;
        goneSince = -1;
    }
}
