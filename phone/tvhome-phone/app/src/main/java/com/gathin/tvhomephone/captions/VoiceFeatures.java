package com.gathin.tvhomephone.captions;

/**
 * What tells voices apart, cheaply, from each tenth of a second of 16 kHz sound: the pitch (autocorrelation, as the
 * octave above 100 Hz) and the shape of the spectrum, as speaker recognition takes it: the level in 24 bands spaced
 * as the ear hears (120 Hz to 6.8 kHz, from five overlapping spectra of the piece), their logarithms turned into 13
 * cepstral numbers with the loudness left out. A piece without a voice in it (quiet, a crowd, most music: nothing with
 * a clear pitch in a voice's range) gives null. Pure Java; one thread.
 */
public final class VoiceFeatures {
    /** The cepstral numbers, and the whole: the pitch first, then those. */
    public static final int CEPS = 13, DIM = 1 + CEPS;
    private static final int FFT = 512, HOP = 256, MEL = 24;
    private static final double LOW_HZ = 120, HIGH_HZ = 6_800;
    private static final int MIN_LAG = 20, MAX_LAG = 114;
    /** Quieter than this (RMS of 16-bit samples) is no voice. */
    static final double QUIET = 300;

    private static final float[] HANN = new float[FFT];
    private static final float[] COS = new float[FFT / 2], SIN = new float[FFT / 2];
    private static final int[] REV = new int[FFT];
    /** Each band's first bin and its weights from there. */
    private static final int[] BAND_FROM = new int[MEL];
    private static final float[][] BAND = new float[MEL][];
    private static final float[][] DCT = new float[CEPS][MEL];

    static {
        for (int i = 0; i < FFT; i++) HANN[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (FFT - 1)));
        for (int i = 0; i < FFT / 2; i++) {
            COS[i] = (float) Math.cos(2 * Math.PI * i / FFT);
            SIN[i] = (float) Math.sin(2 * Math.PI * i / FFT);
        }
        int bits = Integer.numberOfTrailingZeros(FFT);
        for (int i = 0; i < FFT; i++) REV[i] = Integer.reverse(i) >>> (32 - bits);
        // Triangles evenly spaced on the mel scale, each from its neighbour's middle to the next one's.
        double lo = mel(LOW_HZ), hi = mel(HIGH_HZ);
        double[] edge = new double[MEL + 2];
        for (int m = 0; m < MEL + 2; m++) edge[m] = hz(lo + (hi - lo) * m / (MEL + 1)) * FFT / Pcm.RATE;
        for (int m = 0; m < MEL; m++) {
            int from = (int) Math.ceil(edge[m]), to = (int) Math.floor(edge[m + 2]);
            from = Math.max(1, from);
            to = Math.max(from, Math.min(FFT / 2, to));
            BAND_FROM[m] = from;
            BAND[m] = new float[to - from + 1];
            for (int b = from; b <= to; b++) {
                double up = (b - edge[m]) / (edge[m + 1] - edge[m]), down = (edge[m + 2] - b) / (edge[m + 2] - edge[m + 1]);
                BAND[m][b - from] = (float) Math.max(0, Math.min(up, down));
            }
        }
        for (int k = 0; k < CEPS; k++) {
            for (int m = 0; m < MEL; m++) DCT[k][m] = (float) (Math.sqrt(2.0 / MEL) * Math.cos(Math.PI * (k + 1) * (m + 0.5) / MEL));
        }
    }

    private static double mel(double hz) {
        return 2595 * Math.log10(1 + hz / 700);
    }

    private static double hz(double mel) {
        return 700 * (Math.pow(10, mel / 2595) - 1);
    }

    private final float[] re = new float[FFT], im = new float[FFT];
    private final double[] band = new double[MEL];

    /** The features of one piece (pitch first), or null when no voice is heard in it. */
    public float[] push(short[] s, int n) {
        if (n < FFT) return null;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += (double) s[i] * s[i];
        // Cleaned sound (AudioClean) has talk at about 2800 and leaves what is quieter than 150 as it was.
        if (Math.sqrt(sum / n) < QUIET) return null;
        double f0 = pitch(s, n);
        if (f0 <= 0) return null;
        float[] f = new float[DIM];
        f[0] = (float) (Math.log(f0 / 100.0) / Math.log(2));
        shape(s, n, f);
        return f;
    }

    /** The spectrum's shape of a piece into f[1..]: its bands' levels over the piece, as cepstral numbers. */
    private void shape(short[] s, int n, float[] f) {
        java.util.Arrays.fill(band, 0);
        for (int at = 0; at + FFT <= n; at += HOP) {
            // The treble brought up a little (as a voice's falls away), a smooth window, and the spectrum.
            for (int i = 0; i < FFT; i++) {
                float x = s[at + i] - (at + i > 0 ? 0.95f * s[at + i - 1] : 0f);
                re[REV[i]] = x * HANN[i];
                im[REV[i]] = 0f;
            }
            fft(re, im);
            for (int m = 0; m < MEL; m++) {
                float[] w = BAND[m];
                int from = BAND_FROM[m];
                double e = 0;
                for (int b = 0; b < w.length; b++) {
                    float r = re[from + b], q = im[from + b];
                    e += w[b] * (r * r + q * q);
                }
                band[m] += e;
            }
        }
        for (int m = 0; m < MEL; m++) band[m] = Math.log(band[m] + 1.0);
        for (int k = 0; k < CEPS; k++) {
            double c = 0;
            for (int m = 0; m < MEL; m++) c += DCT[k][m] * band[m];
            f[1 + k] = (float) c;
        }
    }

    /** In place, the input already in bit-reversed order. */
    private static void fft(float[] re, float[] im) {
        for (int size = 2; size <= FFT; size <<= 1) {
            int half = size >> 1, step = FFT / size;
            for (int i = 0; i < FFT; i += size) {
                for (int j = 0, k = 0; j < half; j++, k += step) {
                    float wr = COS[k], wi = -SIN[k];
                    float xr = re[i + j + half] * wr - im[i + j + half] * wi;
                    float xi = re[i + j + half] * wi + im[i + j + half] * wr;
                    re[i + j + half] = re[i + j] - xr;
                    im[i + j + half] = im[i + j] - xi;
                    re[i + j] += xr;
                    im[i + j] += xi;
                }
            }
        }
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
}
