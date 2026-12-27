package com.gathin.tvhome;

import java.util.List;

/**
 * The Tapo camera's rules on Home and over apps, apart from Android so they can be tested on their own: whether the
 * live tile shows on Home and which camera it shows, how soon it starts and tries again, the two switches (Camera on
 * Home, Camera motion alerts), and when motion at a camera becomes a card over an app and how long the watcher waits
 * when a camera can't be reached or sends no events.
 */
final class TapoRules {
    private TapoRules() { }

    // ---- the tile on Home -------------------------------------------------------------------------------------------

    /** The tile's player starts this long after Home comes up, so Home itself opens at once. */
    static final long START_DELAY_MS = 1_500L;
    /** No picture this long after the player started: the camera counts as offline for now. */
    static final long NO_PICTURE_MS = 12_000L;

    /**
     * A switch: what was chosen on the TV (the Control Centre) when it has been, else the theme's config.json key when
     * it has one, else on.
     */
    static boolean setting(Boolean onTv, Boolean theme) {
        if (onTv != null) return onTv;
        return theme == null || theme;
    }

    /**
     * The camera the tile on Home shows: the first one that is set up (name, address and Camera Account), in the order
     * the cameras come (the theme's "cameras" order, TapoCameras.merge). Null: none, and so no tile.
     */
    static TapoCameras.Cam homeCamera(List<TapoCameras.Cam> cams) {
        if (cams == null) return null;
        for (TapoCameras.Cam c : cams) if (c != null && c.ready()) return c;
        return null;
    }

    /** Whether the tile is on Home at all: the switch on and a camera set up. */
    static boolean tileShows(boolean setting, TapoCameras.Cam cam) {
        return setting && cam != null && cam.ready();
    }

    /**
     * Whether the tile's player may run now: the tile on Home, Home in front and its own screen showing (no section's
     * page, guide or Home style over it) and the screen on (no screensaver).
     */
    static boolean tilePlays(boolean shows, boolean inFront, boolean homeScreen, boolean screenOn) {
        return shows && inFront && homeScreen && screenOn;
    }

    /** How long the tile waits before trying an offline camera again: 30 s, then 45 s, then once a minute. */
    static long retryMs(int fails) {
        if (fails <= 1) return 30_000L;
        if (fails == 2) return 45_000L;
        return 60_000L;
    }

    // ---- the Control Centre's cameras ------------------------------------------------------------------------------

    /**
     * The theme's cameras that are still Tuya Smart's: those no Tapo camera has the name of (a Tapo "Front Right" is the
     * front right camera now, in every place: the Control Centre, the smart home panel, Tuya's motion cards).
     */
    static List<String> tuyaLeft(List<String> theme, List<TapoCameras.Cam> tapo) {
        List<String> out = new java.util.ArrayList<>();
        if (theme == null) return out;
        for (String n : theme) {
            if (n == null || n.trim().isEmpty()) continue;
            boolean taken = false;
            if (tapo != null) for (TapoCameras.Cam c : tapo) if (c.name.equalsIgnoreCase(n.trim())) taken = true;
            if (!taken) out.add(n.trim());
        }
        return out;
    }

    /** How many camera tiles fit along the Control Centre's cameras row: three, two beside the doorbell. */
    static int cameraSlots(boolean doorbell) {
        return doorbell ? 2 : 3;
    }

    /**
     * Of n cameras, how many get a tile of their own when slots fit: all of them, or one fewer, the last place going to
     * a tile for the rest (the smart home panel, with every camera).
     */
    static int ownTiles(int n, int slots) {
        return n <= slots ? n : Math.max(0, slots - 1);
    }

    // ---- motion over apps -------------------------------------------------------------------------------------------

    /** At most one motion card per camera in this long. */
    static final long ALERT_GAP_MS = 60_000L;
    /** The card closes by itself after this long. */
    static final long ALERT_SHOW_MS = 20_000L;

    /**
     * Whether motion at a camera shows its card now: the switch on, the screen on (a card never wakes the TV), the
     * camera not already on screen (Home's tile or the full-screen view showing it) and no card for it in the last
     * ALERT_GAP_MS (last: when its last card showed, null for never).
     */
    static boolean alertNow(long now, Long last, boolean enabled, boolean screenOn, boolean alreadyShowing) {
        if (!enabled || !screenOn || alreadyShowing) return false;
        return last == null || now - last >= ALERT_GAP_MS || now < last;
    }

    /** Why the motion watcher stopped talking to a camera. */
    static final int UNREACHABLE = 1, NO_EVENTS = 2, PASSWORD = 3, SILENT = 4;

    /**
     * A camera that takes a subscription and then never answers a pull is left alone this long: asking it again and
     * again gave no events and stopped its live picture. The phone passes its alerts on instead (/camera).
     */
    static final long SILENT_MS = 7 * 24 * 60 * 60_000L;
    /** While a phone has passed a camera alert on this recently, the cameras are not asked for events at all. */
    static final long PHONE_MS = 30 * 24 * 60 * 60_000L;
    /** A phone's alert older than this is not news any more. */
    static final long PHONE_AGE_MS = 60_000L;

    /** Whether a mark made at "at" (0 for never) still holds; one from the future (the clock was changed) does not. */
    static boolean holds(long now, long at, long forMs) {
        return at > 0 && now >= at && now - at < forMs;
    }

    /**
     * Which of this TV's cameras a phone's alert is about: the one its words name (the longest name of several), or the
     * only one there is; -1 for none.
     */
    static int about(java.util.List<String> cameras, String words) {
        String w = words == null ? "" : words.toLowerCase(java.util.Locale.ROOT);
        int best = -1;
        for (int i = 0; i < cameras.size(); i++) {
            String n = cameras.get(i).trim().toLowerCase(java.util.Locale.ROOT);
            if (!n.isEmpty() && w.contains(n) && (best < 0 || n.length() > cameras.get(best).trim().length())) best = i;
        }
        return best >= 0 ? best : cameras.size() == 1 ? 0 : -1;
    }

    /**
     * How long the watcher waits before trying a camera again: an hour when the camera has no events to give (older
     * firmware) or turns the Camera Account down, so it is never pestered; when it can't be reached, 30 s doubling up to
     * ten minutes (fails: how many times in a row).
     */
    static long backoffMs(int why, int fails) {
        if (why == NO_EVENTS || why == PASSWORD) return 60 * 60_000L;
        long ms = 30_000L;
        for (int i = 1; i < fails && ms < 10 * 60_000L; i++) ms *= 2;
        return Math.min(ms, 10 * 60_000L);
    }

    /** The subscription is renewed this long before it would end (it is asked for SUBSCRIPTION_S at a time); each pull waits up to PULL_S. */
    static final int SUBSCRIPTION_S = 600, PULL_S = 50;

    /**
     * The ways a pull is tried, in turn, when a camera closes it at once without an answer: {timeout seconds,
     * signed (2 compact, 1 full, 0 none), addressed (1/0), HTTP/1.0 (1/0)}. The first that the camera answers is kept.
     */
    static final int[][] PULL_WAYS = {
            {PULL_S, 1, 1, 0},
            {10, 2, 0, 0},
            {PULL_S, 2, 0, 0},
            {10, 1, 1, 0},
            {10, 1, 0, 0},
            {10, 0, 1, 0},
            {10, 1, 1, 1},
            {10, 0, 0, 0},
    };

    /** The next way to try after the way at i closed at once (wrapping round). */
    static int nextPullWay(int i) {
        return (i + 1) % PULL_WAYS.length;
    }

    /** Whether the subscription is to be renewed now (until: when it ends, by the TV's clock). */
    static boolean renewNow(long now, long until) {
        return until - now < 2 * 60_000L;
    }

    /**
     * Pure: whether a small copy of the live picture (ARGB pixels) looks like a real frame, not a decoder's start-up
     * frame: no strong green cast over most of it (a stream joined between key frames decodes as flat green), and not
     * all black.
     */
    /** A pixel of a decoder's unused padding: its green (zeroed YUV) or plain black. */
    static boolean padPixel(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (g > 60 && g > r * 1.6f && g > b * 1.6f) || (r < 8 && g < 8 && b < 8);
    }

    /**
     * Where the real picture ends in a frame whose decoder left padding to its right and below (a frame bigger than the
     * picture, shown whole: the picture in the top-left corner, the rest green). {width, height} as fractions of the
     * frame, {1, 1} when the picture fills it or no clear corner is found.
     */
    static float[] pictureBox(int[] px, int w, int h) {
        float[] whole = {1f, 1f};
        if (px == null || w <= 0 || h <= 0 || px.length < w * h) return whole;
        int lastCol = -1, lastRow = -1;
        for (int x = 0; x < w; x++) {
            int real = 0;
            for (int y = 0; y < h; y++) if (!padPixel(px[y * w + x])) real++;
            if (real * 5 >= h) lastCol = x; // a fifth of the column is picture
        }
        for (int y = 0; y < h; y++) {
            int real = 0;
            for (int x = 0; x < w; x++) if (!padPixel(px[y * w + x])) real++;
            if (real * 5 >= w) lastRow = y;
        }
        if (lastCol < 0 || lastRow < 0) return whole;
        float fx = (lastCol + 1) / (float) w, fy = (lastRow + 1) / (float) h;
        // a padded frame: the picture at least a sixth of it, and clearly short of the whole on one side
        if (fx < 0.16f || fy < 0.16f || (fx > 0.94f && fy > 0.94f)) return whole;
        // Only a real decoder pad counts: everything outside the corner nearly all the decoder's green. A dark car, a
        // shadow or a green bin in the camera's own picture must never zoom the tile in.
        int out = 0, green = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (x <= lastCol && y <= lastRow) continue;
            out++;
            int c = px[y * w + x], r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, bl = c & 0xFF;
            if (g > 60 && g > r * 1.6f && g > bl * 1.6f) green++;
        }
        if (out == 0 || green * 100 < out * 95) return whole;
        return new float[]{Math.min(1f, fx), Math.min(1f, fy)};
    }

    /** The top-left part of a w x h frame, fx by fy of it (the real picture in a padded frame). */
    static int[] corner(int[] px, int w, int h, float fx, float fy) {
        int cw = Math.max(1, Math.min(w, Math.round(w * fx) - 1)), ch = Math.max(1, Math.min(h, Math.round(h * fy) - 1));
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) System.arraycopy(px, y * w, out, y * cw, cw);
        return out;
    }

    static boolean cleanFrame(int[] px) {
        if (px == null || px.length == 0) return false;
        int green = 0, dark = 0;
        for (int c : px) {
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            if (g > 60 && g > r * 1.6f && g > b * 1.6f) green++;
            if (r < 8 && g < 8 && b < 8) dark++;
        }
        return green * 3 < px.length && dark * 10 < px.length * 9;
    }
}
