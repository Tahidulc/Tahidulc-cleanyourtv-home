package com.gathin.homefieldtv.captions;

/**
 * What tells voices apart, cheaply, from each tenth of a second of 16 kHz sound: the pitch (autocorrelation, as the
 * octave above 100 Hz) and the shape of the spectrum (the level of eight bands from 250 Hz to 3.8 kHz, as MFCC-style
 * averages do, with their own mean taken off so loudness doesn't matter). A piece without a voice in it (music, crowd,
 * quiet) gives null. Pure Java; one thread.
 */
public final class VoiceFeatures {
    public static final int DIM = 9;
    private static final float[] BANDS = {250f, 400f, 600f, 900f, 1300f, 1900f, 2700f, 3800f};
    private static final int MIN_LAG = 20, MAX_LAG = 114;
    /** Quieter than this (RMS of 16-bit samples) is no voice. */
    static final double QUIET = 300;

    /** The features of one piece (pitch first), or null when no voice is heard in it. */
    public float[] push(short[] s, int n) {
        if (n < 400) return null;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) s[i] * s[i];
        // Cleaned sound (AudioClean) has talk at about 2800 and leaves what is quieter than 150 as it was.
        if (Math.sqrt(sum / n) < QUIET) return null;
        double f0 = pitch(s, n);
        if (f0 <= 0) return null;
        float[] f = new float[DIM];
        f[0] = (float) (Math.log(f0 / 100.0) / Math.log(2));
        float mean = 0;
        for (int b = 0; b < BANDS.length; b++) {
            f[1 + b] = (float) (10 * Math.log10(goertzel(s, n, BANDS[b]) + 1));
            mean += f[1 + b];
        }
        mean /= BANDS.length;
        for (int b = 1; b < DIM; b++) f[b] -= mean;
        return f;
    }

    /** Pitch in Hz of the voice in the piece, or 0 when it isn't clear enough. */
    static double pitch(short[] s, int n) {
        int m = n / 2;
        float[] x = new float[m];
        float mean = 0;
        for (int i = 0; i < m; i++) {
            x[i] = 0.5f * (s[2 * i] + s[2 * i + 1]);
            mean += x[i];
        }
        mean /= m;
        double r0 = 0;
        for (int i = 0; i < m; i++) {
            x[i] -= mean;
            r0 += (double) x[i] * x[i];
        }
        if (r0 <= 0) return 0;
        double[] r = new double[MAX_LAG + 2];
        double best = 0;
        for (int lag = MIN_LAG; lag <= MAX_LAG + 1 && lag < m / 2; lag++) {
            double c = 0;
            for (int i = 0; i + lag < m; i++) c += (double) x[i] * x[i + lag];
            r[lag] = c / (r0 * (m - lag) / m);
            if (lag <= MAX_LAG && r[lag] > best) best = r[lag];
        }
        if (best < 0.45) return 0;
        // The first clear peak (not a lower octave of it).
        for (int lag = MIN_LAG + 1; lag <= MAX_LAG; lag++) {
            if (r[lag] >= 0.85 * best && r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1]) {
                double d = r[lag - 1] - 2 * r[lag] + r[lag + 1];
                double shift = d == 0 ? 0 : 0.5 * (r[lag - 1] - r[lag + 1]) / d;
                return 8_000.0 / (lag + Math.max(-1, Math.min(1, shift)));
            }
        }
        return 0;
    }

    private static double goertzel(short[] s, int n, float hz) {
        double w = 2 * Math.PI * hz / Pcm.RATE, c = 2 * Math.cos(w), a = 0, b = 0;
        for (int i = 0; i < n; i++) {
            double t = s[i] + c * a - b;
            b = a;
            a = t;
        }
        return (a * a + b * b - c * a * b) / ((double) n * n);
    }

    /** The last few minutes' features, a slot for each tenth of a second, to average over what one person said. */
    public static final class Log {
        private static final int SIZE = 3000;
        private final float[][] ring = new float[SIZE][];
        private long count;

        /** The next tenth of a second (null: no voice in it). */
        public synchronized void add(float[] f) {
            ring[(int) (count % SIZE)] = f;
            count++;
        }

        public synchronized void clear() {
            java.util.Arrays.fill(ring, null);
        }

        /** The mean over the tenths from..to (indexes counted from the start), with how many had a voice; null for none. */
        public synchronized Mean mean(long from, long to) {
            from = Math.max(from, count - SIZE);
            to = Math.min(to, count - 1);
            float[] sum = new float[DIM];
            int k = 0;
            for (long i = from; i <= to; i++) {
                float[] f = ring[(int) (i % SIZE)];
                if (f == null) continue;
                for (int d = 0; d < DIM; d++) sum[d] += f[d];
                k++;
            }
            if (k == 0) return null;
            for (int d = 0; d < DIM; d++) sum[d] /= k;
            return new Mean(sum, k);
        }

        public synchronized long count() {
            return count;
        }
    }

    /** A mean of voiced pieces and how many went into it. */
    public static final class Mean {
        public final float[] v;
        public final int n;

        public Mean(float[] v, int n) {
            this.v = v;
            this.n = n;
        }
    }
}
