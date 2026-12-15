package com.gathin.broadcast;

/**
 * Where the line-ups go before a game, for Homefield TV and the phone, for the game watched and for others: the cover
 * (LineupsIntro) and every line-ups page (LineupsCard) in the screen's bottom-left corner, inside the 5 % safe area
 * (PopUps.SAFE), whatever place the family chose for the pop-ups. Too big for the corner (more than MAX_W of the screen's
 * width or MAX_H of its height) they are drawn smaller, in proportion, never so small that their words read under
 * MIN_TEXT pixels at 1080 lines. Never over the board: with the board in that corner they stand just above it (the
 * pop-ups' gap between, PopUps.gap), or where there is no room above, to its right. Pure, for the apps' tests.
 */
public final class LineupsCorner {
    private LineupsCorner() {}

    /** The most of the screen's width and height they may take. */
    public static final float MAX_W = 0.55f, MAX_H = 0.50f;
    /** The smallest their words may be drawn, in pixels at 1080 lines. */
    public static final float MIN_TEXT = 22f;

    /**
     * Pure: the scale to draw at on a screen sw x sh: k as it is (never larger), or smaller, in proportion, so that a
     * design w x h takes at most MAX_W of the width and MAX_H of the height; never below the scale at which the design's
     * words textPx high would be under MIN_TEXT at 1080 lines (when they are under that at k already, k: never smaller).
     */
    public static float fit(float k, float w, float h, float textPx, int sw, int sh) {
        if (k <= 0 || w <= 0 || h <= 0 || sw <= 0 || sh <= 0) return k;
        float most = Math.min(k, Math.min(MAX_W * sw / w, MAX_H * sh / h));
        float least = textPx > 0 ? Math.min(k, MIN_TEXT * (sh / 1080f) / textPx) : 0f;
        return Math.max(least, most);
    }

    /**
     * Pure: where they go, {left, top}, w x h on a screen sw x sh with the board at (bl, bt), bw x bh: the bottom-left
     * corner of the safe area. When that is over the board or within its gap of it: just above the board, at the safe
     * area's left; where there is no room above it, right of it at the foot of the safe area; with room for neither
     * (a board filling most of a small screen), under it at the safe area's left, else above or right of it out to the
     * screen's edge, else the screen's own bottom-left corner.
     */
    /** Pure: the space kept between them and the board: tight, the same small gap whatever their size (about 13 px at
     *  1080p), so the cover sits just above the board rather than floating well clear of it. */
    public static int gap(int sh) {
        return Math.max(4, Math.round(sh * 0.012f));
    }

    public static int[] at(int sw, int sh, int bl, int bt, int bw, int bh, int w, int h) {
        int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), g = gap(sh);
        int x = mx, y = sh - my - h;
        if (bw <= 0 || bh <= 0 || !PopUps.overlaps(x, y, w, h, bl - g, bt - g, bw + 2 * g, bh + 2 * g)) return new int[]{x, y};
        int above = bt - g - h, right = bl + bw + g;
        if (above >= my) return new int[]{mx, above};
        if (right + w <= sw - mx) return new int[]{right, y};
        int below = bt + bh + g;
        if (below + h <= sh - my) return new int[]{mx, below};
        if (above >= 0) return new int[]{mx, above};
        if (right + w <= sw) return new int[]{right, Math.max(0, y)};
        return new int[]{0, Math.max(0, sh - h)};
    }
}
