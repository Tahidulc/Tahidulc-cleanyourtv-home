package com.gathin.homefieldtv.captions;

/**
 * Cleaner sound for speech recognition, in the cheap ways: the rumble under the voices (crowd, bass, handling noise) cut
 * with a 100 Hz high-pass, and quiet talk brought up to a steady level (a slow automatic gain, up to 6 times, never on
 * silence, so hiss isn't lifted). Works in place on each piece of 16 kHz mono before it goes on. Pure Java; one thread.
 */
public final class AudioClean implements Pcm.Out {
    /** The level speech is brought to (RMS of 16-bit samples), the quietest worth lifting, and the most it is lifted. */
    static final float TARGET = 2_800f, GATE = 150f, MAX_GAIN = 6f;
    /** One-pole high-pass at about 100 Hz for 16 kHz. */
    private static final float A = 0.9609f;

    private final Pcm.Out next;
    private float px, py, gain = 1f;

    public AudioClean(Pcm.Out next) {
        this.next = next;
    }

    @Override public void pcm(short[] s, int n) {
        process(s, n);
        if (next != null) next.pcm(s, n);
    }

    /** The piece cleaned where it lies. */
    public void process(short[] s, int n) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            float x = s[i];
            float y = A * (py + x - px);
            px = x;
            py = y;
            sum += (double) y * y;
            s[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(y)));
        }
        float rms = n == 0 ? 0f : (float) Math.sqrt(sum / n);
        if (rms > GATE) {
            float want = Math.max(1f, Math.min(MAX_GAIN, TARGET / rms));
            // Down at once (loud things don't clip), up slowly (no pumping between words).
            gain += (want - gain) * (want < gain ? 0.6f : 0.06f);
        }
        if (gain > 1.01f) {
            for (int i = 0; i < n; i++) {
                s[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(s[i] * gain)));
            }
        }
    }

    float gain() {
        return gain;
    }
}
