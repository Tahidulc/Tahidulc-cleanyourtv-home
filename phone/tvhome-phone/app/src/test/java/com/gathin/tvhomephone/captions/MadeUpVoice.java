package com.gathin.tvhomephone.captions;

import java.util.Random;

/**
 * A made-up voice for the tests: pulses at a pitch (wandering a little, as talk does) through three formants that move
 * from vowel to vowel, at a talking loudness. Its pitch, the length of its vocal tract (which scales the formants) and
 * its brightness make it one person's.
 */
final class MadeUpVoice {
    static final double[][] VOWELS = {{730, 1090, 2440}, {270, 2290, 3010}, {300, 870, 2240}, {530, 1840, 2480}, {570, 840, 2410}};
    final double f0, tract, tilt;
    final Random r;
    double phase, t;
    final double[] y1 = new double[3], y2 = new double[3];
    double lp, level;
    int vowel;
    final double[] f = new double[3];

    MadeUpVoice(double f0, double tract, double tilt, long seed) {
        this.f0 = f0;
        this.tract = tract;
        this.tilt = tilt;
        r = new Random(seed);
        vowel = r.nextInt(VOWELS.length);
        for (int k = 0; k < 3; k++) f[k] = VOWELS[vowel][k] * tract;
    }

    short[] chunk() {
        short[] s = new short[Pcm.CHUNK];
        for (int i = 0; i < s.length; i++) {
            t += 1 / 16000.0;
            if (r.nextInt(3200) == 0) vowel = r.nextInt(VOWELS.length);
            double pitch = f0 * (1 + 0.05 * Math.sin(2 * Math.PI * 0.9 * t) + 0.02 * Math.sin(2 * Math.PI * 3.1 * t));
            phase += pitch / 16000.0;
            double x = 0;
            if (phase >= 1) {
                phase -= 1;
                x = 1;
            }
            x += 0.002 * r.nextGaussian();
            // The voice's own brightness: a one-pole low-pass on the pulses.
            lp += (x - lp) * tilt;
            double v = lp;
            for (int k = 0; k < 3; k++) {
                f[k] += (VOWELS[vowel][k] * tract - f[k]) * 0.002;
                double bw = 60 + 40 * k, rr = Math.exp(-Math.PI * bw / 16000.0), th = 2 * Math.PI * f[k] / 16000.0;
                double y = v + 2 * rr * Math.cos(th) * y1[k] - rr * rr * y2[k];
                y2[k] = y1[k];
                y1[k] = y;
                v = y * (1 - rr);
            }
            // Evened out to a talking loudness, slowly (as a voice's level is its own).
            level += (v * v - level) * 0.0005;
            double out = v / Math.sqrt(level + 1e-12) * 3000;
            s[i] = (short) Math.max(-32000, Math.min(32000, Math.round(out)));
        }
        return s;
    }
}
