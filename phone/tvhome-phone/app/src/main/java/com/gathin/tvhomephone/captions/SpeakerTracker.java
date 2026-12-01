package com.gathin.tvhomephone.captions;

/**
 * Who is talking, without a speaker model: each stretch of speech has its voice features (VoiceFeatures averaged over
 * it); it is the speaker whose profile it is nearest to, or a new one when none is near enough (four at most, as
 * broadcast subtitles have colours for). A pause makes a change likelier (the bar is lower after one, higher in the
 * middle of a run of talk). Profiles follow each voice slowly and are kept for the programme (until clear()), so
 * the same person keeps the same number. Pure Java.
 */
public final class SpeakerTracker {
    public static final int MAX = 4;
    /** The distance within which two stretches are the same voice; and the pitch (octaves) and shape (dB) that make 1.0. */
    static final double SAME = 1.15, PITCH_UNIT = 0.30, SHAPE_UNIT = 7.0;
    /** The fewest voiced tenths a stretch needs to start a new speaker, or to be counted at all. */
    static final int NEW_MIN = 5, USE_MIN = 3;

    private final float[][] profile = new float[MAX][];
    private final int[] weight = new int[MAX];
    private int count, last = -1;

    public int count() {
        return count;
    }

    /** The speaker last heard (-1: none yet). */
    public int last() {
        return last;
    }

    public void clear() {
        for (int i = 0; i < MAX; i++) {
            profile[i] = null;
            weight[i] = 0;
        }
        count = 0;
        last = -1;
    }

    /** Pure: how far apart two feature vectors are, 1.0 being about as far as one voice varies. */
    static double distance(float[] a, float[] b) {
        double dp = (a[0] - b[0]) / PITCH_UNIT;
        double ds = 0;
        for (int i = 1; i < VoiceFeatures.DIM; i++) ds += (a[i] - b[i]) * (a[i] - b[i]);
        ds = Math.sqrt(ds / (VoiceFeatures.DIM - 1)) / SHAPE_UNIT;
        return Math.sqrt(dp * dp + ds * ds);
    }

    /** The speaker of a stretch of speech, kept in the programme: its features, and the quiet before it (ms). */
    public int assign(VoiceFeatures.Mean m, long gapMs) {
        return decide(m, gapMs, true);
    }

    /** The same, only looked at (nothing learnt): for words still being said. */
    public int peek(VoiceFeatures.Mean m, long gapMs) {
        return decide(m, gapMs, false);
    }

    private int decide(VoiceFeatures.Mean m, long gapMs, boolean keep) {
        if (m == null || m.n < USE_MIN) return Math.max(0, last);
        if (count == 0) {
            if (!keep) return 0;
            profile[0] = m.v.clone();
            weight[0] = m.n;
            count = 1;
            last = 0;
            return 0;
        }
        int near = 0;
        double d = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double x = distance(m.v, profile[i]);
            // The one talking a moment ago is the likelier: a small head start in the middle of a run of talk.
            if (i == last && gapMs < 400) x *= 0.85;
            if (x < d) {
                d = x;
                near = i;
            }
        }
        double bar = SAME * (gapMs >= 1_500 ? 0.85 : gapMs < 300 ? 1.25 : 1.0);
        int who = near;
        if (d > bar && m.n >= NEW_MIN && count < MAX) {
            who = count;
            if (keep) {
                profile[who] = m.v.clone();
                weight[who] = m.n;
                count++;
            }
        } else if (keep) {
            int w = Math.min(weight[near], 40);
            for (int i = 0; i < VoiceFeatures.DIM; i++) profile[near][i] = (profile[near][i] * w + m.v[i] * m.n) / (w + m.n);
            weight[near] += m.n;
        }
        if (keep) last = who;
        return who;
    }
}
