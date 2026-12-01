package com.gathin.homefieldtv;

/**
 * CSS's cubic-bezier(x1, y1, x2, y2) timing curves, as the mock-ups give them, worked out exactly (nothing made): the
 * curve's x solved for the time by Newton's method, falling back to halving, then its y.
 *
 * <pre>
 *   Bezier.at(0.65f, 0f, 0.35f, 1f, t)    the share of the way done at t (0 to 1) of the way through the time
 *   Bezier.WIPE / FLY / CARD              the channel change's band, the poster's flight, the info card's spring
 * </pre>
 */
final class Bezier {
    private Bezier() {}

    /** The mock-ups' curves: the band's ease-in-out, the poster's ease-out, the card's spring (a slight overshoot). */
    static final float[] WIPE = {0.65f, 0f, 0.35f, 1f}, FLY = {0.22f, 1f, 0.36f, 1f}, CARD = {0.34f, 1.4f, 0.64f, 1f};

    static float at(float[] c, float t) {
        return at(c[0], c[1], c[2], c[3], t);
    }

    /** The curve's value at t (0 to 1, clamped): 0 at 0, 1 at 1, as CSS's cubic-bezier(x1, y1, x2, y2). */
    static float at(float x1, float y1, float x2, float y2, float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float u = t;
        // Newton's method on x(u) = t, a few steps (it is close at once for every curve the mock-ups use).
        for (int i = 0; i < 8; i++) {
            float x = coord(x1, x2, u) - t;
            if (Math.abs(x) < 1e-5f) return coord(y1, y2, u);
            float d = slope(x1, x2, u);
            if (Math.abs(d) < 1e-6f) break;
            u -= x / d;
        }
        // Halving where the slope is flat.
        float lo = 0f, hi = 1f;
        u = t;
        for (int i = 0; i < 30; i++) {
            float x = coord(x1, x2, u);
            if (Math.abs(x - t) < 1e-5f) break;
            if (x < t) lo = u;
            else hi = u;
            u = (lo + hi) / 2f;
        }
        return coord(y1, y2, u);
    }

    /** One coordinate of the curve from (0, 0) to (1, 1) through a and b at u. */
    private static float coord(float a, float b, float u) {
        float v = 1f - u;
        return 3f * v * v * u * a + 3f * v * u * u * b + u * u * u;
    }

    private static float slope(float a, float b, float u) {
        float v = 1f - u;
        return 3f * v * v * a + 6f * v * u * (b - a) + 3f * u * u * (1f - b);
    }
}
