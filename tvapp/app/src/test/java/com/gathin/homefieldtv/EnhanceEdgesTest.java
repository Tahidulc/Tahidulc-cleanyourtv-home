package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Enhance picture's two passes on the CPU, line for line the same maths as the shaders (Enhance.EASU and Enhance.RCAS), on
 * grey pictures (red, green and blue equal, so a pixel is one number and its luma is twice that). Hard edges upscaled 1.5
 * and 2 times must come out as clean edges: nothing alternating along them, and nothing beyond the picture's own darkest
 * and lightest.
 */
public class EnhanceEdgesTest {
    static final double[][] TAPS = {{0, -1}, {1, -1}, {-1, 0}, {0, 0}, {1, 0}, {2, 0}, {-1, 1}, {0, 1}, {1, 1}, {2, 1}, {0, 2}, {1, 2}};
    // b c e f g h i j k l n o
    static final int B = 0, C = 1, E = 2, F = 3, G = 4, H = 5, I = 6, J = 7, K = 8, L = 9, N = 10, O = 11;

    static double at(double[][] s, int x, int y) {
        return s[Math.max(0, Math.min(s.length - 1, y))][Math.max(0, Math.min(s[0].length - 1, x))];
    }

    static double kern(double x2, double lob) {
        x2 = Math.min(x2, 1.0 / lob);
        double wB = 0.4 * x2 - 1.0, wA = lob * x2 - 1.0;
        return (1.5625 * wB * wB - 0.5625) * wA * wA;
    }

    /** Pass one, as Enhance.EASU does it. */
    static double[][] easu(double[][] s, int ow, int oh) {
        int sh = s.length, sw = s[0].length;
        double[][] out = new double[oh][ow];
        for (int oy = 0; oy < oh; oy++) {
            for (int ox = 0; ox < ow; ox++) {
                double px = (ox + 0.5) * sw / ow - 0.5, py = (oy + 0.5) * sh / oh - 0.5;
                int ix = (int) Math.floor(px), iy = (int) Math.floor(py);
                double fx = px - ix, fy = py - iy;
                double[] t = new double[12], l = new double[12];
                for (int k = 0; k < 12; k++) {
                    t[k] = at(s, ix + (int) TAPS[k][0], iy + (int) TAPS[k][1]);
                    l[k] = 2 * t[k];
                }
                double[][] d = {{l[G] - l[E], l[J] - l[B]}, {l[H] - l[F], l[K] - l[C]}, {l[K] - l[I], l[N] - l[F]}, {l[L] - l[J], l[O] - l[G]}};
                double[] w = {(1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy};
                double ta = 0, tb = 0, tc = 0;
                for (int k = 0; k < 4; k++) {
                    ta += w[k] * d[k][0] * d[k][0];
                    tb += w[k] * d[k][1] * d[k][1];
                    tc += w[k] * d[k][0] * d[k][1];
                }
                double td = Math.sqrt((ta - tb) * (ta - tb) + 4 * tc * tc);
                double l1 = 0.5 * (ta + tb + td), l2 = 0.5 * (ta + tb - td);
                double v1x = l1 - tb, v1y = tc, v2x = tc, v2y = l1 - ta;
                double dx, dy;
                if (Math.hypot(v1x, v1y) > 0.001) {
                    dx = v1x;
                    dy = v1y;
                } else if (Math.hypot(v2x, v2y) > 0.001) {
                    dx = v2x;
                    dy = v2y;
                } else {
                    dx = 1;
                    dy = 0;
                }
                double n = Math.hypot(dx, dy);
                dx /= n;
                dy /= n;
                double tx = -dy, ty = dx;
                double coh = (l1 - l2) / (l1 + l2 + 0.0001);
                double edge = Math.max(0, Math.min(1, Math.sqrt(Math.max(l1, 0)) * 1.5)) * coh;
                double lob = 0.5 + (0.25 - 0.5) * edge, across = 1.0 + 0.2 * edge, along = 1.0 / (1.0 + 0.8 * edge);
                double sum = 0, wsum = 0;
                for (int k = 0; k < 12; k++) {
                    double ddx = TAPS[k][0] - fx, ddy = TAPS[k][1] - fy;
                    double u = (ddx * dx + ddy * dy) * across, v = (ddx * tx + ddy * ty) * along;
                    double wk = kern(u * u + v * v, lob);
                    sum += wk * t[k];
                    wsum += wk;
                }
                double mn = Math.min(Math.min(t[F], t[G]), Math.min(t[J], t[K])), mx = Math.max(Math.max(t[F], t[G]), Math.max(t[J], t[K]));
                out[oy][ox] = Math.max(mn, Math.min(mx, sum / Math.max(wsum, 0.0001)));
            }
        }
        return out;
    }

    /** Pass two, as Enhance.RCAS does it. */
    static double[][] rcas(double[][] s, double sharp) {
        int h = s.length, w = s[0].length;
        double[][] out = new double[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double e = s[y][x], b = at(s, x, y - 1), d = at(s, x - 1, y), f = at(s, x + 1, y), hh = at(s, x, y + 1);
                double mn4 = Math.min(Math.min(b, d), Math.min(f, hh)), mx4 = Math.max(Math.max(b, d), Math.max(f, hh));
                double hitMin = mn4 / (4 * mx4 + 0.0001), hitMax = (1 - mx4) / (4 * mn4 - 4 - 0.0001);
                double lobe = Math.max(-0.1875, Math.min(Math.max(-hitMin, hitMax), 0)) * sharp;
                double r = (lobe * (b + d + f + hh) + e) / (4 * lobe + 1);
                r = Math.max(Math.min(mn4, e), Math.min(Math.max(mx4, e), r));
                out[y][x] = Math.max(0, Math.min(1, r));
            }
        }
        return out;
    }

    static final double LO = 0.1, HI = 0.9;

    interface Shape {
        double at(int x, int y);
    }

    static double[][] picture(Shape s) {
        double[][] p = new double[32][32];
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) p[y][x] = s.at(x, y);
        return p;
    }

    /** The largest second difference along the edge's direction (dx, dy), away from the borders. */
    static double alternation(double[][] o, int dx, int dy) {
        double m = 0;
        int margin = 9;
        for (int y = margin; y < o.length - margin; y++) {
            for (int x = margin; x < o[0].length - margin; x++) {
                m = Math.max(m, Math.abs(o[y + dy][x + dx] - 2 * o[y][x] + o[y - dy][x - dx]));
            }
        }
        return m;
    }

    private static void clean(String name, double[][] src, int dx, int dy, double limit) {
        for (double k : new double[]{1.5, 2.0}) {
            int size = (int) (32 * k);
            double[][] up = easu(src, size, size);
            double[][] sharp = rcas(up, 0.55);
            for (double[][] o : new double[][][]{up, sharp}) {
                double alt = alternation(o, dx, dy);
                assertTrue(name + " x" + k + ": second difference along the edge " + alt, alt <= limit);
                for (double[] row : o) {
                    for (double v : row) {
                        assertTrue(name + " x" + k + " beyond the lightest: " + v, v <= HI + 1e-9);
                        assertTrue(name + " x" + k + " beyond the darkest: " + v, v >= LO - 1e-9);
                    }
                }
            }
        }
    }

    @Test public void aHardVerticalEdgeIsStraight() {
        clean("vertical", picture((x, y) -> x >= 16 ? HI : LO), 0, 1, 1e-6);
        clean("vertical, the other way", picture((x, y) -> x >= 16 ? LO : HI), 0, 1, 1e-6);
    }

    @Test public void aHardHorizontalEdgeIsStraight() {
        clean("horizontal", picture((x, y) -> y >= 16 ? HI : LO), 1, 0, 1e-6);
    }

    @Test public void aDiagonalEdgeHasNoAlternatingPixelsAlongIt() {
        // The worst case: an edge at 45 degrees through the pixels' middles, both softened and hard, and the other diagonal.
        double soft = 0.08;
        clean("diagonal", picture((x, y) -> LO + (HI - LO) * Math.max(0, Math.min(1, 0.5 + 0.5 * (x - y)))), 1, 1, soft);
        clean("diagonal, hard", picture((x, y) -> x > y ? HI : LO), 1, 1, soft);
        clean("other diagonal", picture((x, y) -> LO + (HI - LO) * Math.max(0, Math.min(1, 0.5 + 0.5 * (x + y - 31)))), 1, -1, soft);
    }

    @Test public void theShadersHaveTheNumbersThisPortHas() {
        String easu = com.gathin.homefieldtv.prefs.Enhance.EASU, rcas = com.gathin.homefieldtv.prefs.Enhance.RCAS;
        for (String s : new String[]{"float across = 1.0 + 0.2 * edge;", "float along = 1.0 / (1.0 + 0.8 * edge);", "mix(0.5, 0.25, edge)",
                "sqrt(max(l1, 0.0)) * 1.5", "(l1 - l2) / (l1 + l2 + 0.0001)", "length(v1) > 0.001", "return (1.5625 * wB * wB - 0.5625) * wA * wA;",
                "dF = vec2(lg - le, lj - lb)", "dG = vec2(lh - lf, lk - lc)", "dJ = vec2(lk - li, ln - lf)", "dK = vec2(ll - lj, lo - lg)"}) {
            assertTrue(s, easu.contains(s));
        }
        assertTrue(rcas.contains("res = clamp(res, min(mn4, e), max(mx4, e));"));
        assertTrue(rcas.contains("max(-0.1875, min(max(max(lobeRGB.r, lobeRGB.g), lobeRGB.b), 0.0))"));
    }

    @Test public void aFlatPictureStaysFlat() {
        double[][] flat = picture((x, y) -> 0.4);
        double[][] o = rcas(easu(flat, 48, 48), 0.9);
        for (double[] row : o) for (double v : row) assertEquals(0.4, v, 1e-9);
    }
}
