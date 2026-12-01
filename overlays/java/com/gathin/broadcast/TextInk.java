package com.gathin.broadcast;

/**
 * The colour of text on a ground that is not ours to choose (a competition's colour, a club's kit): white on dark, near-black
 * on light, chosen by WCAG contrast, never by a guess at "dark" or "light". At least 4.5:1 against every ground the text can
 * stand on (the panel's lit top and its foot, a faint logo laid over it). Where the ground is a mid-tone and neither reaches
 * it, the ground is left as it is and a soft shade is put behind the text (a black one behind white text, a white one behind
 * near-black): the lightest of a few strengths that gets there. The same sums are in `src/host/ink.js` (the full-time page),
 * checked against each other in InkTest. Pure Java.
 */
public final class TextInk {
    private TextInk() { }

    /** WCAG's AA for text. */
    public static final double MIN = 4.5;
    /** The light ink and the near-black, as the full-time page and the boards have them. */
    public static final int WHITE = 0xFFFFFFFF, NEAR_BLACK = 0xFF0B1020;
    /** The strengths of a shade behind the text, lightest first (share of its own colour laid over the ground). */
    public static final float[] SHADE = {0.30f, 0.45f, 0.60f, 0.75f, 0.90f};

    /** What to draw: the ink, and a shade behind it (scrim, ARGB with its own alpha; 0 for none). */
    public static final class Pick {
        public final int ink, scrim;
        /** The worst contrast of the ink against the grounds, shade included. */
        public final double ratio;

        Pick(int ink, int scrim, double ratio) {
            this.ink = ink;
            this.scrim = scrim;
            this.ratio = ratio;
        }
    }

    /** Pure: the worst contrast (1 to 21) of an ink against every ground. */
    public static double worst(int ink, int... grounds) {
        double w = 21;
        for (int g : grounds) w = Math.min(w, BoardColours.contrast(ink, opaque(g)));
        return w;
    }

    private static int opaque(int c) {
        return 0xFF000000 | c;
    }

    /** Pure: the ink for text standing on any of these grounds, and the shade behind it where the grounds are mid-tones. */
    public static Pick pick(int... grounds) {
        double cw = worst(WHITE, grounds), cb = worst(NEAR_BLACK, grounds);
        if (Math.max(cw, cb) >= MIN) return cw >= cb ? new Pick(WHITE, 0, cw) : new Pick(NEAR_BLACK, 0, cb);
        // a mid-tone: the lightest shade that lets either ink read; the one that needs the lighter shade, else the plainer
        Pick best = null;
        float bestA = 9f;
        double bestBase = 0;
        for (int k = 0; k < 2; k++) {
            int ink = k == 0 ? WHITE : NEAR_BLACK, shade = k == 0 ? 0xFF000000 : 0xFFFFFFFF;
            for (float a : SHADE) {
                int[] under = new int[grounds.length];
                for (int i = 0; i < grounds.length; i++) under[i] = BoardColours.mix(opaque(grounds[i]), shade, Math.round(a * 255) / 255f);
                double r = worst(ink, under);
                if (r >= MIN) {
                    double base = k == 0 ? cw : cb;
                    if (a < bestA - 1e-6f || Math.abs(a - bestA) < 1e-6f && best != null && base > bestBase) {
                        bestA = a;
                        bestBase = base;
                        best = new Pick(ink, (Math.round(a * 255) << 24) | (shade & 0xFFFFFF), r);
                    }
                    break;
                }
            }
        }
        return best != null ? best : new Pick(WHITE, 0xE6000000, 21);
    }

    /** Pure: the ground a shade leaves under the text (the ground as it is when there is none). */
    public static int under(int ground, int scrim) {
        if (scrim == 0) return opaque(ground);
        return BoardColours.mix(opaque(ground), opaque(scrim), (scrim >>> 24) / 255f);
    }
}
