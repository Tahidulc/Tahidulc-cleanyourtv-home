package com.gathin.homefieldtv;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;

/**
 * Measuring only: parts of a page's drawing left out, to find on a real TV which of them the graphics chip spends a
 * frame on (on the Streamer a frame of Movies is the chip's 28 ms, the app's own 5; nothing on a TV sold in a shop says
 * which draw that went on). Off unless asked for by hand, for the one start or return it comes with:
 *
 * <pre>
 *   adb shell am start -n com.gathin.homefieldtv/.TvActivity --ei probe 3      (GROUND and SHADOWS left out)
 *   adb shell am start -n com.gathin.homefieldtv/.TvActivity --ei probe 0      (everything drawn again)
 * </pre>
 *
 * Never set by the app itself, never kept: the app's next start draws everything. Heard only on a TV told to listen
 * (adb shell setprop log.tag.HomefieldProbe DEBUG, gone at its next restart): no other app can leave a page half drawn.
 */
final class Probe {
    /** The page's ground (a flat colour instead); shadows and glows; the big card; its words' shade; the rows' pictures. */
    static final int GROUND = 1, SHADOWS = 2, HERO = 4, SHADE = 8, CARDS = 16;
    /** Frosted panels (flat instead); words; Home's panel worked out each frame, as to 5.00; the rows altogether. */
    static final int GLASS = 32, WORDS = 64, LAYER = 128, ROWS = 256;
    /** The ground drawn as it was to 5.00: a shader worked out a pixel (to measure the small picture against it). */
    static final int SHADED = 512;

    /** (Set and read as the page draws, on the main thread.) */
    static int mask;

    private Probe() {
    }

    /** Whether part is asked left out (or, for LAYER, asked for). */
    static boolean off(int part) {
        return (mask & part) != 0;
    }

    /** Every view under v asked to draw itself again (a part left out, or back, shows at once). */
    static void redraw(View v) {
        if (v == null) return;
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) redraw(g.getChildAt(i));
        }
    }

    /** The mask an intent brings ("probe"); one without it leaves the mask as it is. True when it changed. */
    static boolean read(Intent i) {
        if (i == null || !i.hasExtra("probe") || !android.util.Log.isLoggable("HomefieldProbe", android.util.Log.DEBUG)) return false;
        int m = i.getIntExtra("probe", 0);
        if (m == mask) return false;
        mask = m;
        return true;
    }
}
