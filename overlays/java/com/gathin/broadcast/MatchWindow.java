package com.gathin.broadcast;

/**
 * Pure: where the TV's match centre puts the live picture when it squeezes it back (MatchCentreView.TV_PIP). The picture
 * keeps the screen's own shape, two thirds of its width, its top-left corner a margin in from the screen's (40 px of a
 * 1080-line screen): 1280 by 720 at (40, 40) on 1920 by 1080, 2560 by 1440 at (80, 80) on 3840 by 2160.
 *
 * <p>The squeeze is one scale about a fixed point (where the screen and the window meet when drawn over each other), so
 * the app moves the picture with a view's scale and pivot alone: the same surface, never laid out again, the player not
 * told. A fraction f runs from 0 (the whole screen) to 1 (the window).
 */
public final class MatchWindow {
    /** The window's share of the screen's width, its margin (of the screen's height), its corners' rounding, its rim. */
    public static final float SHARE = 2f / 3f, MARGIN = 40f / 1080f, RADIUS = 18f / 1080f, RIM = 3f / 1080f;
    /** How long the picture takes to go into the window and back. */
    public static final long MS = 250L;

    private MatchWindow() { }

    /** The margin in pixels on a screen h high. */
    public static int margin(int h) {
        return Math.round(h * MARGIN);
    }

    /** The window on a screen w by h, in pixels: {left, top, right, bottom}. */
    public static int[] window(int w, int h) {
        int m = margin(h);
        int ww = Math.round(w * SHARE), wh = Math.round(ww * (float) h / Math.max(1, w));
        return new int[]{m, m, m + ww, m + wh};
    }

    /** The picture's scale in the window (the window's width over the screen's). */
    public static float scale(int w, int h) {
        return w <= 0 ? 1f : Math.round(w * SHARE) / (float) w;
    }

    /**
     * The squeeze at f (0 the whole screen, 1 the window) into out: {scale, pivot x, pivot y}. The pivot is the fixed
     * point (margin / (1 - final scale)), the same all the way, so only the scale moves.
     */
    public static float[] at(int w, int h, float f, float[] out) {
        float s = scale(w, h), k = Math.max(0f, Math.min(1f, f));
        float m = margin(h), p = s >= 1f ? 0f : m / (1f - s);
        out[0] = 1f + (s - 1f) * k;
        out[1] = p;
        out[2] = p;
        return out;
    }

    /** Where the whole screen is drawn at f: {left, top, right, bottom} (f 0: the screen itself; 1: the window). */
    public static float[] rect(int w, int h, float f, float[] out) {
        float s0 = scale(w, h), k = Math.max(0f, Math.min(1f, f));
        float s = 1f + (s0 - 1f) * k, px = s0 >= 1f ? 0f : margin(h) / (1f - s0), py = px;
        out[0] = px - px * s;
        out[1] = py - py * s;
        out[2] = px + (w - px) * s;
        out[3] = py + (h - py) * s;
        return out;
    }

    /**
     * What a tab shows on the squeezed layout: {the panel beside the picture, the panel under it}. Overview: the stats
     * beside, the other scores under; the other scores beside: the timeline under; otherwise the tab beside and the other
     * scores under (the timeline when the tab is the stats, as the overview has them already).
     */
    public static String[] panels(String tab) {
        if (tab == null || MatchCentreView.OVERVIEW.equals(tab)) return new String[]{MatchCentreView.STATS, MatchCentreView.OTHERS};
        if (MatchCentreView.OTHERS.equals(tab) || MatchCentreView.STATS.equals(tab)) return new String[]{tab, MatchCentreView.TIMELINE};
        return new String[]{tab, MatchCentreView.OTHERS};
    }
}
