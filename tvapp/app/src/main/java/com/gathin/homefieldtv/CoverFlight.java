package com.gathin.homefieldtv;

import android.graphics.RectF;
import android.os.SystemClock;

/**
 * The poster's flight into its cover, the family's pick of the mock-ups (T3, "Poster flies into its cover"): OK on a
 * poster or card on the Editorial Home, Movies or TV Shows (every row, Continue watching and the carousel) and the
 * poster flies from its place in the row to its place on the title's cover B (CoverPage: 520 x 780 at 140, 140), its
 * corners and size eased together over FLY_MS 450 on cubic-bezier(.22, 1, .36, 1) (the mock-up's ease-out), the card's
 * own picture (its backdrop) fading into the poster in the first part of the way. The cover's ground fades in over the
 * page it came from (GROUND_MS), then the words and the rows slide in one after another (WORDS_FROM, STAGGER apart,
 * SLIDE design px from the right). Back flies it home again (BACK_MS) as the cover fades away, while the cover is at its
 * top; else the usual fade.
 *
 * <pre>
 *   EditorialPage, on OK      CoverFlight.arm(editorial.flight())   where the remote's card is (screen px)
 *   TitleScreen, as it opens  CoverFlight.take()                    that place, once, if it was armed just now
 * </pre>
 *
 * Lite keeps today's cheaper way in (a short fade and a little growth: CoverPage.popScale); a cover opened without a
 * poster to fly from (Search, My List, a deep link) keeps the pop-in.
 */
final class CoverFlight {
    static final long FLY_MS = 450, GROUND_MS = 450, WORDS_FROM = 300, STAGGER = 40, WORDS_MS = 320, BACK_MS = 380;
    static final float SLIDE = 80f;
    /** The card's own picture has faded into the poster by this share of the way. */
    static final float WIDE_GONE = 0.4f;
    /** How long an armed flight waits to be taken (ms): only the page opened by that OK takes it. */
    static final long FRESH_MS = 1000;

    /** Where it flies from (screen px), its corners' radius there. */
    final RectF from;
    final float radius;
    /** The card's own picture there (as the page read it: its address, size and mode) and how much of it showed (0 to 1). */
    final String wide;
    final int wideW, wideH, wideMode;
    final float wideShown;

    CoverFlight(float l, float t, float r, float b, float radius, String wide, int wideW, int wideH, int wideMode, float wideShown) {
        this.from = new RectF(l, t, r, b);
        this.radius = radius;
        this.wide = wide == null ? "" : wide;
        this.wideW = wideW;
        this.wideH = wideH;
        this.wideMode = wideMode;
        this.wideShown = Math.max(0f, Math.min(1f, wideShown));
    }

    private static CoverFlight armed;
    private static long armedAt;

    /** OK on a card: its place, for the page it opens (null: nothing to fly from). */
    static void arm(CoverFlight f) {
        armed = f;
        armedAt = SystemClock.uptimeMillis();
    }

    /** The page opening: the flight armed just now, once (null without one). */
    static CoverFlight take() {
        CoverFlight f = armed;
        armed = null;
        if (f == null || SystemClock.uptimeMillis() - armedAt > FRESH_MS) return null;
        return f;
    }

    // ---- pure -------------------------------------------------------------------------------------------------------

    /** Pure: the share of the way flown at t ms (0 to 1), on the mock-up's ease-out. */
    static float flown(long t) {
        return Bezier.at(Bezier.FLY, t / (float) FLY_MS);
    }

    /** Pure: the poster's box at share k of the way from a card's box to the cover's (both screen px). */
    static RectF at(RectF from, RectF to, float k, RectF out) {
        out.set(from.left + (to.left - from.left) * k, from.top + (to.top - from.top) * k, from.right + (to.right - from.right) * k,
                from.bottom + (to.bottom - from.bottom) * k);
        return out;
    }

    /** Pure: the cover's ground's opacity at t ms (an ease-in-out over GROUND_MS). */
    static float ground(long t) {
        float k = Math.max(0f, Math.min(1f, t / (float) GROUND_MS));
        return k * k * (3f - 2f * k);
    }

    /** Pure: the k-th word or row's share in at t ms (0 out, 1 in), STAGGER after the one before. */
    static float wordsIn(long t, int k) {
        float u = 1f - Math.max(0f, Math.min(1f, (t - WORDS_FROM - STAGGER * k) / (float) WORDS_MS));
        return 1f - u * u * u;
    }

    /** Pure: whether the way in is over at t ms with n parts sliding in. */
    static boolean settled(long t, int n) {
        return t >= Math.max(FLY_MS, Math.max(GROUND_MS, WORDS_FROM + STAGGER * Math.max(0, n - 1) + WORDS_MS));
    }
}
