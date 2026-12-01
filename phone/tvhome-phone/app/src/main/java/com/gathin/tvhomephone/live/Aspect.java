package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * How the player fits the picture to the screen: Fit (all of it, bars where the shapes differ), Fill (zoomed to fill,
 * the edges cut), Stretch, or a forced 16:9 or 4:3 for a stream that says the wrong shape. A screen on its side (and the
 * guide's 16:9 picture) fills by default; upright, the picture is fitted to the width. A choice is remembered per
 * channel on this phone, for each way round; the default isn't stored. IMAX reframes the picture to 1.90:1 and fills the
 * screen (Imax); it can be the default for every channel (off unless turned on), a channel's own pick beating it.
 */
enum Aspect {
    FIT(0f), FILL(0f), STRETCH(0f), WIDE(16f / 9f), FOUR_THREE(4f / 3f), IMAX(0f);

    /** Choices on the side (and in the guide's picture); upright ones. */
    private static final String PREFIX = "aspect:", PORTRAIT = "aspect-portrait:", IMAX_DEFAULT = "imax-default";

    /** A forced width over height, or 0 for the stream's own shape. */
    final float ratio;

    Aspect(float ratio) {
        this.ratio = ratio;
    }

    /** Double tap: Fit and Fill in turn (anything else back to Fit). */
    Aspect toggled() {
        return this == FIT ? FILL : FIT;
    }

    /** Double tap this way round: upright Fit and Fill in turn; on its side Stretch, Fit and Fill in turn. */
    Aspect toggled(boolean landscape) {
        if (!landscape) return toggled();
        return this == STRETCH ? FIT : this == FIT ? FILL : STRETCH;
    }

    /** After a pinch that scaled by this much: spread out to Fill, pinched in to Fit, otherwise as it was. */
    Aspect pinched(float scale) {
        if (scale > 1.08f) return FILL;
        if (scale < 0.92f) return FIT;
        return this;
    }

    /**
     * Wider than tall (a screen on its side, the guide's picture): Stretch, the picture filling the screen edge to edge
     * with nothing cut off; upright: Fit, the picture across the width.
     */
    static Aspect defaultFor(boolean landscape) {
        return landscape ? STRETCH : FIT;
    }

    /** A stored name, or null for none (or one this version doesn't know). */
    static Aspect parse(String name) {
        if (name == null) return null;
        for (Aspect a : values()) if (a.name().equals(name)) return a;
        return null;
    }

    /** Where the choices are kept: the phone's preferences, or a map in a test. */
    interface Store {
        String get(String key);

        void put(String key, String value);

        void remove(String key);
    }

    private static String key(String channelKey, boolean landscape) {
        return (landscape ? PREFIX : PORTRAIT) + channelKey;
    }

    /** IMAX for every channel with no pick of its own: off unless turned on. */
    static boolean imaxDefault(Store s) {
        return "1".equals(s.get(IMAX_DEFAULT));
    }

    static void setImaxDefault(Store s, boolean on) {
        if (on) s.put(IMAX_DEFAULT, "1");
        else s.remove(IMAX_DEFAULT);
    }

    /** What a channel with no pick starts with this way round: the default, or IMAX when that is turned on. */
    static Aspect startFor(Store s, boolean landscape) {
        return imaxDefault(s) ? IMAX : defaultFor(landscape);
    }

    /** The shape for a channel this way round: the one picked for it, else what channels start with. */
    static Aspect get(Store s, String channelKey, boolean landscape) {
        Aspect picked = channelKey == null ? null : parse(s.get(key(channelKey, landscape)));
        return picked != null ? picked : startFor(s, landscape);
    }

    /** Remembers a pick for the channel this way round (nothing kept when it is what channels start with). */
    static void set(Store s, String channelKey, boolean landscape, Aspect a) {
        if (channelKey == null) return;
        if (a == null || a == startFor(s, landscape)) s.remove(key(channelKey, landscape));
        else s.put(key(channelKey, landscape), a.name());
    }

    /** The player's own preferences on this phone (with the gestures hint's flag and the last channel). */
    static Store prefs(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("live_player", Context.MODE_PRIVATE);
        return new Store() {
            @Override public String get(String key) { return p.getString(key, null); }

            @Override public void put(String key, String value) { p.edit().putString(key, value).apply(); }

            @Override public void remove(String key) { p.edit().remove(key).apply(); }
        };
    }
}
