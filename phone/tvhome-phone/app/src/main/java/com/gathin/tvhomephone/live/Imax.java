package com.gathin.tvhomephone.live;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * The player's IMAX picture: the picture reframed to IMAX's expanded 1.90:1 and made to fill its frame, as IMAX Enhanced
 * does. It reframes what was filmed; it cannot add picture that was never there. Pure (no Android views), so the maths,
 * the letterbox detection and the memory per title are tested without a TV.
 *
 * <pre>
 *   Imax.layout(full, videoAspect, contentAspect, w, h)   where the picture and its frame go on a w by h screen
 *   Imax.bars(argb, w, h)                                 dark rows over and under a small copy of the picture
 *   new Imax.Tracker(videoAspect).add(bars, h)            the picture's real shape, from a few such copies
 *   Imax.modeFor(store, titleKey, global)                 a film's or series' own choice, else the global default
 * </pre>
 *
 * The frame is 1.90:1 on the screen (thin bars on a 16:9 screen) or, as IMAX Full, the whole screen. The picture's own
 * content (its shape without any bars baked into the video) covers the frame: a wider film has its sides trimmed to the
 * frame, a 16:9 one a little of its top and bottom. A narrower programme (4:3) is left whole inside the frame.
 */
public final class Imax {
    private Imax() {}

    /** IMAX's expanded ratio. */
    public static final float RATIO = 1.90f;
    /** Content narrower than this is kept whole (4:3 is not stretched to fill an IMAX frame). */
    static final float MIN_WIDE = 1.70f;
    /** The most of the content's height shown over the frame's: a 16:9 film on a 20:9 phone keeps side bars after this. */
    static final float MAX_GROW = 1.15f;
    /** How long the change from one picture to the next takes. */
    public static final int ANIMATE_MS = 300;
    /** How often the picture is looked at for bars baked into the video, and the size of the small copy. */
    public static final long SCAN_MS = 4_000L;
    public static final int SCAN_W = 192;

    /** Where the frame and the whole video go on the screen, in pixels (both centred on the screen). */
    public static final class Layout {
        public final int frameW, frameH, videoW, videoH;
        /** The share of the content's width and of its height still shown (1 = all of it). */
        public final float shownW, shownH;

        Layout(int frameW, int frameH, int videoW, int videoH, float shownW, float shownH) {
            this.frameW = frameW;
            this.frameH = frameH;
            this.videoW = videoW;
            this.videoH = videoH;
            this.shownW = shownW;
            this.shownH = shownH;
        }
    }

    /**
     * Pure: where the IMAX picture goes on a w by h screen. full: IMAX Full, the frame the whole screen (otherwise 1.90:1
     * at the screen's width, or its height where the screen is wider). videoAspect: the whole video's width over height
     * (bars included); contentAspect: the picture inside its baked-in bars (0 or less: the same as the video's).
     */
    public static Layout layout(boolean full, float videoAspect, float contentAspect, int w, int h) {
        int fw = w, fh = h;
        if (!full) {
            if (w / (float) h < RATIO) fh = Math.round(w / RATIO);
            else fw = Math.round(h * RATIO);
        }
        if (videoAspect <= 0f) return new Layout(fw, fh, fw, fh, 1f, 1f);
        float c = Math.max(contentAspect, videoAspect);
        float dw, dh;
        if (c < MIN_WIDE) {
            // Kept whole: the video fitted in the frame.
            float k = Math.min(fw / videoAspect, (float) fh);
            return new Layout(fw, fh, Math.round(k * videoAspect), Math.round(k), 1f, 1f);
        }
        dw = Math.max(fw, fh * c);
        dh = dw / c;
        if (dh > fh * MAX_GROW) {
            dh = fh * MAX_GROW;
            dw = dh * c;
        }
        return new Layout(fw, fh, Math.round(dw), Math.round(dw / videoAspect), Math.min(1f, fw / dw), Math.min(1f, fh / dh));
    }

    /** Pure: the frame's size alone (the picture's shape not known yet). */
    public static int[] frame(boolean full, int w, int h) {
        Layout l = layout(full, 0f, 0f, w, h);
        return new int[]{l.frameW, l.frameH};
    }

    // ---- bars baked into the video ----------------------------------------------------------------------------------

    /** A row is a bar when none of its pixels is brighter than this (luma, 0 to 255). */
    static final int DARK = 26;
    /** Fewer lit rows than this share of the picture is a dark scene, not a picture to measure. */
    static final float MIN_LIT = 0.30f;

    /**
     * Pure: the dark rows over and under a small copy of the picture (argb pixels, w by h): {top, bottom}, or null when the
     * copy says nothing (too dark to tell a bar from the scene, or no lit row at all). Only rows within a third of the
     * height from each edge count.
     */
    public static int[] bars(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        boolean[] dark = new boolean[h];
        int lit = 0;
        for (int y = 0; y < h; y++) {
            int max = 0;
            for (int x = 0; x < w; x++) {
                int p = argb[y * w + x];
                int l = (((p >> 16) & 255) * 54 + ((p >> 8) & 255) * 183 + (p & 255) * 19) >> 8;
                if (l > max) max = l;
            }
            dark[y] = max <= DARK;
            if (!dark[y]) lit++;
        }
        if (lit < h * MIN_LIT) return null;
        int limit = h / 3, top = 0, bottom = 0;
        while (top < limit && dark[top]) top++;
        while (bottom < limit && dark[h - 1 - bottom]) bottom++;
        return new int[]{top, bottom};
    }

    /** The shapes a film is known by; a measured one close to one of these is taken as it. */
    static final float[] SHAPES = {1.85f, 2.00f, 2.20f, 2.35f, 2.39f, 2.55f, 2.76f};

    /**
     * Pure: the picture's real shape from a few looks at it. A look with bars is believed only when the last three agree:
     * the smallest bars of them count (a dark scene shows bigger ones than the picture has), and the picture's shape is
     * the video's with those bars taken off, taken as a known film shape when close to one.
     */
    public static final class Tracker {
        private final float videoAspect;
        private final ArrayDeque<Float> seen = new ArrayDeque<>();

        public Tracker(float videoAspect) {
            this.videoAspect = videoAspect;
        }

        /** Another look: its bars (from bars()) over a copy h rows high; null when it said nothing. Returns the shape now. */
        public float add(int[] bars, int h) {
            if (bars != null && h > 0) {
                // Each side's bar counts as the smaller of the two: bars baked in are the same over and under.
                seen.addLast(Math.min(bars[0], bars[1]) / (float) h);
                while (seen.size() > 3) seen.removeFirst();
            }
            return shape();
        }

        /** The picture's shape now (the video's own until three looks agree on bars). */
        public float shape() {
            if (seen.size() < 3) return videoAspect;
            float least = 1f;
            for (Iterator<Float> it = seen.iterator(); it.hasNext(); ) least = Math.min(least, it.next());
            if (least < 0.015f || least >= 0.40f) return videoAspect;
            float c = videoAspect / (1f - 2f * least);
            float best = c, d = 0.06f;
            for (float s : SHAPES) {
                if (Math.abs(s - c) < d) {
                    d = Math.abs(s - c);
                    best = s;
                }
            }
            return best <= videoAspect + 0.05f ? videoAspect : best;
        }

        public void reset() {
            seen.clear();
        }
    }

    /** True when a picture of this shape (width over height) can have bars baked into a 16:9 frame worth looking for. */
    public static boolean worthScanning(float videoAspect) {
        return videoAspect >= 1.60f && videoAspect <= 1.95f;
    }

    // ---- remembered per film or series ------------------------------------------------------------------------------

    /** Where the choices are kept: the phone's preferences, or a map in a test. */
    public interface Store {
        String get(String key);

        void put(String key, String value);
    }

    static final String TITLES = "aspect.titles";

    /** A film's or series' own shape (the PlayerPrefs numbers), else the global default. */
    public static int modeFor(Store s, String titleKey, int global) {
        if (titleKey == null || titleKey.isEmpty()) return global;
        try {
            JSONObject o = new JSONObject(s.get(TITLES) == null ? "{}" : s.get(TITLES));
            if (o.has(titleKey)) return o.optInt(titleKey, global);
        } catch (Exception ignored) {
            // the default
        }
        return global;
    }

    /** A film's or series' own shape kept; the global default again (nothing kept) when it is the same as that. */
    public static void remember(Store s, String titleKey, int mode, int global) {
        if (titleKey == null || titleKey.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(s.get(TITLES) == null ? "{}" : s.get(TITLES));
            if (mode == global) o.remove(titleKey);
            else o.put(titleKey, mode);
            s.put(TITLES, o.toString());
        } catch (Exception ignored) {
            // not kept
        }
    }

    /** Pure: the words for the picture's choices, honest about what IMAX does. */
    public static final String ABOUT = "Reframes the picture to IMAX's 1.90:1 and fills the frame. It can't add picture that was never filmed: "
            + "the sides (or a little of the top and bottom) are trimmed.";
    public static final String ABOUT_FULL = "As IMAX, filling the whole 16:9 screen. It can't add picture that was never filmed: "
            + "more of the sides is trimmed.";
}
