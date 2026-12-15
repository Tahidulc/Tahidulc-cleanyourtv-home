package com.gathin.broadcast;

/**
 * Pure: the logo cover's ground made from the picture round the logo (HomefieldBadge draws it, BadgeCoverView reads the
 * picture), so no box shows: a tiny copy of the video round the cover (COPY_W x COPY_H: a thin RING of pixels round
 * the GW x GH cells the cover's ground fills) is filled inward from the ring alone, a Coons patch: each cell blends the
 * ring above and below it, left and right of it, less the corners' share, so a ring in a straight gradient gives that
 * gradient across, and nothing of what is inside the ring (the channel's own logo) is ever read. A side of the ring off
 * the picture (a logo at its very edge) is made from the side across from it.
 *
 * <p>Also pure: how far a change of fill has faded (fade, mix) and which ground the cover takes (Chooser: the picture's
 * fill, or frosted glass when the picture can't be read, reads slowly or reads black).
 *
 * <p>Nothing is made while it works: every buffer is the instance's, made once; it runs on the cover's own thread.
 */
public final class CoverFill {
    /** The ground's cells across and down, and the ring of the copy round them (copy pixels). */
    public static final int GW = 32, GH = 16, RING = 2, COPY_W = GW + 2 * RING, COPY_H = GH + 2 * RING;
    /** A ring no channel of which is brighter than this is black (a protected picture reads all black). */
    static final int BLACK = 8;

    /** The copy, resampled to the ring and cells (COPY_W x COPY_H, ARGB). */
    private final int[] grid = new int[COPY_W * COPY_H];
    private final int[] xi = new int[COPY_W], yi = new int[COPY_H];
    private final float[] xf = new float[COPY_W], yf = new float[COPY_H];
    // The ring's four sides (r, g, b per cell), their smoothing's scratch, and its corners (r, g, b each).
    private final float[] top = new float[GW * 3], bottom = new float[GW * 3], left = new float[GH * 3], right = new float[GH * 3],
            scratch = new float[Math.max(GW, GH) * 3], c00 = new float[3], c10 = new float[3], c01 = new float[3], c11 = new float[3];
    private boolean offTop, offBottom, offLeft, offRight, black;
    private int average = 0xFF808080;

    /**
     * The copy src (sw x sh pixels showing the picture from sx0, sy0 to sx1, sy1, as shares of it: only ever the picture
     * itself, never past its edges) read into the ring and cells of the region wanted (wx0, wy0 to wx1, wy1, shares;
     * it may reach past the picture's edges), bilinear, the nearest pixel past the copy's edge. False when there is
     * nothing to read.
     */
    public boolean resample(int[] src, int sw, int sh, float sx0, float sy0, float sx1, float sy1,
                            float wx0, float wy0, float wx1, float wy1) {
        if (src == null || sw <= 0 || sh <= 0 || sx1 <= sx0 || sy1 <= sy0 || wx1 <= wx0 || wy1 <= wy0 || src.length < sw * sh) return false;
        for (int x = 0; x < COPY_W; x++) {
            float f = (wx0 + (wx1 - wx0) * (x + 0.5f) / COPY_W - sx0) / (sx1 - sx0) * sw - 0.5f;
            f = f < 0f ? 0f : f > sw - 1 ? sw - 1 : f;
            int i = Math.min(sw - 2, (int) f);
            if (i < 0) i = 0;
            xi[x] = i;
            xf[x] = sw == 1 ? 0f : f - i;
        }
        for (int y = 0; y < COPY_H; y++) {
            float f = (wy0 + (wy1 - wy0) * (y + 0.5f) / COPY_H - sy0) / (sy1 - sy0) * sh - 0.5f;
            f = f < 0f ? 0f : f > sh - 1 ? sh - 1 : f;
            int i = Math.min(sh - 2, (int) f);
            if (i < 0) i = 0;
            yi[y] = i;
            yf[y] = sh == 1 ? 0f : f - i;
        }
        for (int y = 0; y < COPY_H; y++) {
            int r0 = yi[y] * sw, r1 = sh == 1 ? r0 : r0 + sw;
            float b = yf[y];
            for (int x = 0; x < COPY_W; x++) {
                int i0 = xi[x], i1 = sw == 1 ? i0 : i0 + 1;
                float a = xf[x];
                grid[y * COPY_W + x] = bilinear(src[r0 + i0], src[r0 + i1], src[r1 + i0], src[r1 + i1], a, b);
            }
        }
        // A side of the ring whose middle is off the picture reads the picture's edge, which may be the logo: not read.
        float ry = (wy1 - wy0) * (RING / 2f) / COPY_H, rx = (wx1 - wx0) * (RING / 2f) / COPY_W, e = 1e-4f;
        offTop = wy0 + ry < sy0 - e;
        offBottom = wy1 - ry > sy1 + e;
        offLeft = wx0 + rx < sx0 - e;
        offRight = wx1 - rx > sx1 + e;
        return !(offTop && offBottom && offLeft && offRight);
    }

    /** Tests and the preview: the ring and cells as they are (COPY_W x COPY_H, all on the picture). */
    public void ring(int[] copy) {
        System.arraycopy(copy, 0, grid, 0, grid.length);
        offTop = offBottom = offLeft = offRight = false;
    }

    private static int bilinear(int p00, int p10, int p01, int p11, float a, float b) {
        float wa = (1f - a) * (1f - b), wb = a * (1f - b), wc = (1f - a) * b, wd = a * b;
        int r = Math.round(((p00 >> 16) & 0xFF) * wa + ((p10 >> 16) & 0xFF) * wb + ((p01 >> 16) & 0xFF) * wc + ((p11 >> 16) & 0xFF) * wd);
        int g = Math.round(((p00 >> 8) & 0xFF) * wa + ((p10 >> 8) & 0xFF) * wb + ((p01 >> 8) & 0xFF) * wc + ((p11 >> 8) & 0xFF) * wd);
        int bl = Math.round((p00 & 0xFF) * wa + (p10 & 0xFF) * wb + (p01 & 0xFF) * wc + (p11 & 0xFF) * wd);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /**
     * The GW x GH cells filled inward from the ring (resample first) into out, solid: the Coons patch of the ring's four
     * sides (each smoothed along itself a little, so one odd pixel makes no streak). Reads the ring only.
     */
    public void fill(int[] out) {
        sides();
        float xl = RING / 2f, xr = COPY_W - RING / 2f, yt = RING / 2f, yb = COPY_H - RING / 2f;
        for (int j = 0; j < GH; j++) {
            float v = (RING + j + 0.5f - yt) / (yb - yt), v1 = 1f - v;
            for (int i = 0; i < GW; i++) {
                float u = (RING + i + 0.5f - xl) / (xr - xl), u1 = 1f - u;
                int rgb = 0xFF000000;
                for (int k = 0; k < 3; k++) {
                    float f = v1 * top[i * 3 + k] + v * bottom[i * 3 + k] + u1 * left[j * 3 + k] + u * right[j * 3 + k]
                            - (u1 * v1 * c00[k] + u * v1 * c10[k] + u1 * v * c01[k] + u * v * c11[k]);
                    int q = Math.round(f);
                    q = q < 0 ? 0 : q > 255 ? 255 : q;
                    rgb |= q << (16 - 8 * k);
                }
                out[j * GW + i] = rgb;
            }
        }
    }

    /** Whether the ring last filled from read black all round (a protected picture, or a copy of nothing). */
    public boolean black() {
        return black;
    }

    /** The ring's average colour as last filled (the frosted glass's tint), solid. */
    public int average() {
        return average;
    }

    /** The ring's sides and corners read from the grid; a side off the picture made from the one across. */
    private void sides() {
        long sr = 0, sg = 0, sb = 0;
        int n = 0, most = 0;
        for (int y = 0; y < COPY_H; y++) {
            boolean ringRow = y < RING || y >= COPY_H - RING;
            for (int x = 0; x < COPY_W; x++) {
                if (!ringRow && x >= RING && x < COPY_W - RING) continue;
                boolean off = y < RING && offTop || y >= COPY_H - RING && offBottom || x < RING && offLeft || x >= COPY_W - RING && offRight;
                if (off) continue;
                int c = grid[y * COPY_W + x], r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                sr += r;
                sg += g;
                sb += b;
                n++;
                most = Math.max(most, Math.max(r, Math.max(g, b)));
            }
        }
        black = most <= BLACK;
        average = n == 0 ? 0xFF808080 : 0xFF000000 | (int) (sr / n) << 16 | (int) (sg / n) << 8 | (int) (sb / n);

        for (int i = 0; i < GW; i++) {
            band(RING + i, RING + i + 1, 0, RING, top, i);
            band(RING + i, RING + i + 1, COPY_H - RING, COPY_H, bottom, i);
        }
        for (int j = 0; j < GH; j++) {
            band(0, RING, RING + j, RING + j + 1, left, j);
            band(COPY_W - RING, COPY_W, RING + j, RING + j + 1, right, j);
        }
        band(0, RING, 0, RING, c00, 0);
        band(COPY_W - RING, COPY_W, 0, RING, c10, 0);
        band(0, RING, COPY_H - RING, COPY_H, c01, 0);
        band(COPY_W - RING, COPY_W, COPY_H - RING, COPY_H, c11, 0);
        smooth(top, GW);
        smooth(bottom, GW);
        smooth(left, GH);
        smooth(right, GH);

        // Across first: a side off the picture is the side across from it (and its corners those of that side).
        if (offTop && offBottom) {
            float[] ml = mean(left, GH, c00), mr = mean(right, GH, c10);
            for (int i = 0; i < GW; i++) {
                float u = (i + 0.5f + RING / 2f) / (COPY_W - RING);
                for (int k = 0; k < 3; k++) top[i * 3 + k] = bottom[i * 3 + k] = ml[k] + (mr[k] - ml[k]) * u;
            }
            System.arraycopy(ml, 0, c01, 0, 3);
            System.arraycopy(mr, 0, c11, 0, 3);
            System.arraycopy(ml, 0, c00, 0, 3);
            System.arraycopy(mr, 0, c10, 0, 3);
        } else if (offTop) {
            System.arraycopy(bottom, 0, top, 0, top.length);
            System.arraycopy(c01, 0, c00, 0, 3);
            System.arraycopy(c11, 0, c10, 0, 3);
        } else if (offBottom) {
            System.arraycopy(top, 0, bottom, 0, top.length);
            System.arraycopy(c00, 0, c01, 0, 3);
            System.arraycopy(c10, 0, c11, 0, 3);
        }
        if (offLeft && offRight) {
            float[] mt = mean(top, GW, c00), mb = mean(bottom, GW, c01);
            for (int j = 0; j < GH; j++) {
                float v = (j + 0.5f + RING / 2f) / (COPY_H - RING);
                for (int k = 0; k < 3; k++) left[j * 3 + k] = right[j * 3 + k] = mt[k] + (mb[k] - mt[k]) * v;
            }
            System.arraycopy(mt, 0, c00, 0, 3);
            System.arraycopy(mt, 0, c10, 0, 3);
            System.arraycopy(mb, 0, c01, 0, 3);
            System.arraycopy(mb, 0, c11, 0, 3);
        } else if (offLeft) {
            System.arraycopy(right, 0, left, 0, left.length);
            System.arraycopy(c10, 0, c00, 0, 3);
            System.arraycopy(c11, 0, c01, 0, 3);
        } else if (offRight) {
            System.arraycopy(left, 0, right, 0, left.length);
            System.arraycopy(c00, 0, c10, 0, 3);
            System.arraycopy(c01, 0, c11, 0, 3);
        }
    }

    /** The mean of a side's n cells, into into (r, g, b). */
    private static float[] mean(float[] side, int n, float[] into) {
        float r = 0f, g = 0f, b = 0f;
        for (int i = 0; i < n; i++) {
            r += side[i * 3];
            g += side[i * 3 + 1];
            b += side[i * 3 + 2];
        }
        into[0] = r / n;
        into[1] = g / n;
        into[2] = b / n;
        return into;
    }

    /** The average of the grid's pixels x0..x1 by y0..y1 into out at cell at (r, g, b). */
    private void band(int x0, int x1, int y0, int y1, float[] out, int at) {
        int r = 0, g = 0, b = 0, n = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int c = grid[y * COPY_W + x];
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        out[at * 3] = r / (float) n;
        out[at * 3 + 1] = g / (float) n;
        out[at * 3 + 2] = b / (float) n;
    }

    /** A side smoothed 1-2-1 along itself; its ends against a neighbour carried on straight (a gradient stays one). */
    private void smooth(float[] side, int n) {
        if (n < 3) return;
        System.arraycopy(side, 0, scratch, 0, n * 3);
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) {
                float here = scratch[i * 3 + k];
                float before = i > 0 ? scratch[(i - 1) * 3 + k] : 2f * here - scratch[3 + k];
                float after = i < n - 1 ? scratch[(i + 1) * 3 + k] : 2f * here - scratch[(n - 2) * 3 + k];
                side[i * 3 + k] = (before + 2f * here + after) / 4f;
            }
        }
    }

    // ---- fading between fills ---------------------------------------------------------------------------------------

    /** Pure: how far a fade begun at at and lasting ms has got by now, 0 to 1 (1 at once when ms is 0). */
    public static float fade(long now, long at, long ms) {
        if (ms <= 0L) return 1f;
        float t = (now - at) / (float) ms;
        return t < 0f ? 0f : t > 1f ? 1f : t;
    }

    /** Pure: each of a's colours t of the way to b's, solid, into out (n of them). */
    public static void mix(int[] a, int[] b, float t, int[] out, int n) {
        float k = t < 0f ? 0f : t > 1f ? 1f : t;
        for (int i = 0; i < n; i++) {
            int x = a[i], y = b[i];
            int r = Math.round(((x >> 16) & 0xFF) * (1f - k) + ((y >> 16) & 0xFF) * k);
            int g = Math.round(((x >> 8) & 0xFF) * (1f - k) + ((y >> 8) & 0xFF) * k);
            int bl = Math.round((x & 0xFF) * (1f - k) + (y & 0xFF) * k);
            out[i] = 0xFF000000 | r << 16 | g << 8 | bl;
        }
    }

    /** Pure: two fills too close to tell apart (no channel of any cell more than a few steps apart). */
    public static boolean close(int[] a, int[] b, int n) {
        for (int i = 0; i < n; i++) {
            int x = a[i], y = b[i];
            if (Math.abs(((x >> 16) & 0xFF) - ((y >> 16) & 0xFF)) > 6 || Math.abs(((x >> 8) & 0xFF) - ((y >> 8) & 0xFF)) > 6
                    || Math.abs((x & 0xFF) - (y & 0xFF)) > 6) return false;
        }
        return true;
    }

    // ---- which ground ---------------------------------------------------------------------------------------------

    /**
     * Pure: the cover's ground from its readings of the picture. FILL (the picture's own, filled inward) while copies come
     * back quickly and not black; GLASS (frosted glass, tinted from the last good reading, else neutral) at once when a
     * copy fails; after BLACK_RUN black readings in a row (a protected picture: DRM's surfaces copy black), read again
     * now and then and the fill again on one that isn't; for good when copies are slow (SLOW_MS) SLOW_LIMIT times, or
     * fail FAIL_LIMIT times in a row: reading on would cost the picture its smoothness, and the glass hides the logo as well.
     * Before any reading, the glass.
     */
    public static final class Chooser {
        public static final int FILL = 0, GLASS = 1;
        public static final long EVERY_MS = 200L, AGAIN_MS = 1000L, SLOW_MS = 40L;
        static final int SLOW_LIMIT = 2, FAIL_LIMIT = 3, BLACK_RUN = 5;

        private int ground = GLASS, slow, fails, blacks;
        private boolean done;
        private String why = "no reading yet";

        /** A new channel: read afresh. */
        public void reset() {
            ground = GLASS;
            slow = fails = blacks = 0;
            done = false;
            why = "no reading yet";
        }

        /** A reading came back: ok (copied), took ms (the copy and the fill), black all round. The ground now. */
        public int result(boolean ok, long tookMs, boolean black) {
            if (!ok) {
                fails++;
                blacks = 0;
                ground = GLASS;
                why = "the picture can't be copied";
                if (fails >= FAIL_LIMIT) {
                    done = true;
                    why = "the picture can't be copied (" + fails + " times)";
                }
                return ground;
            }
            fails = 0;
            if (tookMs > SLOW_MS && ++slow >= SLOW_LIMIT) {
                done = true;
                ground = GLASS;
                why = "copying the picture is slow (" + tookMs + " ms)";
                return ground;
            }
            if (black) {
                if (++blacks >= BLACK_RUN) {
                    ground = GLASS;
                    why = "the picture reads black (protected)";
                }
                return ground;
            }
            blacks = 0;
            ground = FILL;
            why = "the picture round the logo";
            return ground;
        }

        public int ground() {
            return ground;
        }

        /** Read no more on this channel. */
        public boolean stopped() {
            return done;
        }

        /** How long until the next reading: often for the fill, now and then for the glass; -1 for none. */
        public long next() {
            return done ? -1L : ground == FILL || blacks > 0 && blacks < BLACK_RUN ? EVERY_MS : AGAIN_MS;
        }

        /** Why the ground is what it is, in a few words (the log's). */
        public String why() {
            return why;
        }
    }
}
