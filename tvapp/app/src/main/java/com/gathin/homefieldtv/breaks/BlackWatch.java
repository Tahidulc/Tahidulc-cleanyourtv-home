package com.gathin.homefieldtv.breaks;

/**
 * Pure: the picture going black, and quiet, as the channel hands over to an ad break (BreakIntros). A tiny copy of the
 * whole frame (PictureWatch, 64 x 36) is black when its mean luma and nearly all its pixels are dark. Black for SILENT_MS
 * with the sound near silent too (QuietMeter) is a hand-over; where the sound's level can't be read (sound passed through
 * to an amplifier, or off), black alone for ALONE_MS; black with the sound going on isn't one. A hand-over is a break only
 * with the channel's logo gone too, and with no logo to watch the black must last longer (BreakProof, which says how
 * long). Only once the picture has been seen not black since the watch began (a picture that can't be read reads all
 * black), and once a black run.
 */
public final class BlackWatch {
    /** Black: the mean luma at most this, and SHARE of the pixels no lighter than PIXEL_MAX (of 255). */
    static final int MEAN_MAX = 16, PIXEL_MAX = 32;
    static final float SHARE = 0.98f;
    /** A hand-over: black this long with the sound near silent, or this long with no sound level to read. */
    public static final long SILENT_MS = 300L, ALONE_MS = 600L;

    /** The sound's level as the copies see it. */
    public static final int SOUND_UNKNOWN = 0, SOUND_QUIET = 1, SOUND_LOUD = 2;

    private boolean seenPicture, fired;
    private long blackSince = -1;

    /** Pure: whether a copy of the whole frame (ARGB, n pixels) is black. */
    public static boolean black(int[] px, int n) {
        if (px == null || n <= 0 || px.length < n) return false;
        long sum = 0;
        int light = 0;
        for (int i = 0; i < n; i++) {
            int l = LogoWatch.luma(px[i]);
            sum += l;
            if (l > PIXEL_MAX) light++;
        }
        return sum <= (long) MEAN_MAX * n && light <= n * (1f - SHARE);
    }

    /** A copy at t (ms), the hand-over's lengths: true once, as the run becomes one. */
    public boolean feed(boolean black, long t, int sound) {
        return feed(black, t, sound, SILENT_MS, ALONE_MS);
    }

    /**
     * A copy at t (ms): black or not, and the sound over the black run (sound: SOUND_*, as QuietMeter.around says).
     * True once a run, as it has been black silentMs with the sound near silent, or aloneMs with no sound level to read.
     */
    public boolean feed(boolean black, long t, int sound, long silentMs, long aloneMs) {
        if (!black) {
            seenPicture = true;
            blackSince = -1;
            fired = false;
            return false;
        }
        if (!seenPicture || fired) return false;
        if (blackSince < 0) blackSince = t;
        long ms = t - blackSince;
        boolean longEnough = sound == SOUND_QUIET ? ms >= silentMs : sound == SOUND_UNKNOWN && ms >= aloneMs;
        if (longEnough) fired = true;
        return longEnough;
    }

    /** When the black run began (-1: the picture isn't black). */
    public long blackSince() {
        return blackSince;
    }

    /** Another channel, or the watch stopped: start again. */
    public void reset() {
        seenPicture = fired = false;
        blackSince = -1;
    }
}
