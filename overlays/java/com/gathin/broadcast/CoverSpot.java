package com.gathin.broadcast;

import android.graphics.RectF;

import java.util.Locale;

/**
 * Where a channel's logo cover sits (HomefieldBadge, BadgeCoverView), the same in Homefield TV and the phone app: its box
 * as shares of the VIDEO frame (left, top, width, height), never of the screen, so it stays on the channel's logo
 * whatever the picture's shape on the screen (Fit, Zoom, stretched, 16:9 or 4:3 forced), its resolution, and the phone
 * held upright or sideways. Mapped onto the screen through the rectangle the whole video frame is drawn in (place()),
 * which may run past the screen's edges (Zoom) or sit inside bars (Fit). Pure.
 */
public final class CoverSpot {
    /**
     * Where it starts when first turned on for a channel: the top right, measured from the family's own picture (a 16:9
     * channel's logo with its LIVE under it). They line it up on their channel from there.
     */
    public static final CoverSpot START = new CoverSpot(0.859f, 0.052f, 0.113f, 0.094f);
    /** The smallest and largest box, each side as a share of the frame's. */
    public static final float MIN = 0.02f, MAX = 0.6f;

    public final float left, top, width, height;

    public CoverSpot(float left, float top, float width, float height) {
        this.width = clamp(width, MIN, MAX);
        this.height = clamp(height, MIN, MAX);
        this.left = clamp(left, 0f, 1f - this.width);
        this.top = clamp(top, 0f, 1f - this.height);
    }

    private static float clamp(float v, float lo, float hi) {
        if (Float.isNaN(v)) return lo;
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** Moved by dx, dy (shares of the frame), kept inside it. */
    public CoverSpot moved(float dx, float dy) {
        return new CoverSpot(left + dx, top + dy, width, height);
    }

    /** Its width and height times kw and kh about its middle, kept inside the frame. */
    public CoverSpot sized(float kw, float kh) {
        float w = clamp(width * kw, MIN, MAX), h = clamp(height * kh, MIN, MAX);
        float cx = left + width / 2f, cy = top + height / 2f;
        return new CoverSpot(cx - w / 2f, cy - h / 2f, w, h);
    }

    /**
     * Pure: the box on the screen, into out, for a video frame drawn in the rectangle (frameLeft, frameTop) frameW x
     * frameH (the whole frame, its parts off the screen included).
     */
    public void place(float frameLeft, float frameTop, float frameW, float frameH, RectF out) {
        out.set(frameLeft + left * frameW, frameTop + top * frameH,
                frameLeft + (left + width) * frameW, frameTop + (top + height) * frameH);
    }

    /** As kept: "left,top,width,height". */
    public String text() {
        return String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", left, top, width, height);
    }

    /** What text() wrote, or null for anything else. */
    public static CoverSpot of(String s) {
        if (s == null) return null;
        String[] p = s.split(",");
        if (p.length != 4) return null;
        try {
            float l = Float.parseFloat(p[0].trim()), t = Float.parseFloat(p[1].trim()),
                    w = Float.parseFloat(p[2].trim()), h = Float.parseFloat(p[3].trim());
            if (Float.isNaN(l + t + w + h) || Float.isInfinite(l + t + w + h)) return null;
            return new CoverSpot(l, t, w, h);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof CoverSpot)) return false;
        CoverSpot s = (CoverSpot) o;
        return s.left == left && s.top == top && s.width == width && s.height == height;
    }

    @Override public int hashCode() {
        return Float.floatToIntBits(left) * 31 + Float.floatToIntBits(top) * 17 + Float.floatToIntBits(width) * 7
                + Float.floatToIntBits(height);
    }

    @Override public String toString() {
        return text();
    }
}
