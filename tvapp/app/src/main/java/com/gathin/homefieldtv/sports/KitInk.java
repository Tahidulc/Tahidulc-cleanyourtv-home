package com.gathin.homefieldtv.sports;

import com.gathin.broadcast.BoardColours;

/**
 * The words' colour on a club's kit colour (the Sports page's score boxes and its game card's top): near-black on a light
 * kit (white, yellow, light grey), white on a dark one (navy, red), whichever has the higher WCAG contrast; when even that
 * is under READABLE (a mid colour), the words get a soft outline of the other colour too (halo). WCAG's luminance and
 * ratio are BoardColours'. Pure.
 */
public final class KitInk {
    private KitInk() {}

    public static final int DARK = 0xFF111111, LIGHT = 0xFFFFFFFF;
    /** WCAG's ratio for ordinary words. */
    public static final double READABLE = 4.5;

    /** The ink with the higher contrast on ground (taken opaque). */
    public static int on(int ground) {
        return BoardColours.contrast(LIGHT, ground) >= BoardColours.contrast(DARK, ground) ? LIGHT : DARK;
    }

    /** The ink whose worse contrast over the two grounds is the better (words that cross both, as the score does). */
    public static int onBoth(int a, int b) {
        double light = Math.min(BoardColours.contrast(LIGHT, a), BoardColours.contrast(LIGHT, b));
        double dark = Math.min(BoardColours.contrast(DARK, a), BoardColours.contrast(DARK, b));
        return light >= dark ? LIGHT : DARK;
    }

    /** Whether ink on every one of the grounds is under READABLE: the words want a halo. */
    public static boolean halo(int ink, int... grounds) {
        for (int g : grounds) if (BoardColours.contrast(ink, g) < READABLE) return true;
        return false;
    }

    /** The halo's colour for ink: the other one, soft. */
    public static int haloOf(int ink) {
        return ink == DARK ? 0xB3FFFFFF : 0xB3000000;
    }

    /** Pure: colour under black at alpha (0 to 1) over it, opaque: a kit colour as a shade over it leaves it. */
    public static int shaded(int colour, float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha)), k = 1f - a;
        int r = Math.round(((colour >> 16) & 0xFF) * k), g = Math.round(((colour >> 8) & 0xFF) * k), b = Math.round((colour & 0xFF) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
