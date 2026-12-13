package com.gathin.homefieldtv;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pictures at the size the TV shows them (Pics), pure for the tests: the address asked for at the width it is drawn
 * where its source takes one (TMDB's w92…w1280 in the path, Wikimedia's thumbnails' NNNpx-, TheSportsDB's /tiny, /small
 * and /medium), never larger than the address asked for already; the sampling while it is decoded, so a bitmap is never
 * read much larger than its place; and how much memory and disk the pictures may keep on this TV.
 */
final class PicSize {
    private PicSize() {}

    /** The widths TMDB's picture server gives (its posters', backdrops', stills' and logos' together). */
    static final int[] TMDB_WIDTHS = {92, 154, 185, 300, 342, 500, 780, 1280};
    /** Wikimedia's thumbnail steps (the widths it makes and keeps). */
    static final int[] WIKI_WIDTHS = {120, 250, 330, 500, 960, 1280};
    /** TheSportsDB's smaller copies of its artwork: /tiny, /small, /medium and their widths. */
    static final int[] SPORTSDB_WIDTHS = {50, 250, 500};
    static final String[] SPORTSDB_SIZES = {"tiny", "small", "medium"};

    private static final Pattern TMDB = Pattern.compile("^(https?://image\\.tmdb\\.org/t/p/)(w(\\d+)|original)(/[^/?#]+)$");
    private static final Pattern WIKI = Pattern.compile("^(https://upload\\.wikimedia\\.org/.+/thumb/.+/)(\\d+)(px-[^/]+)$");
    private static final Pattern SPORTSDB = Pattern.compile("^(https?://(?:www\\.|r2\\.)?thesportsdb\\.com/images/media/.+\\.(?:jpg|jpeg|png))$",
            Pattern.CASE_INSENSITIVE);

    /**
     * Pure: the width a picture's source needs to be, for a place w x h: fitted whole inside it (a logo), its width; filling
     * it (a poster, a backdrop, cropped), its width or, for a place narrower than a poster's shape, as wide as a 2:3
     * poster as tall as the place.
     */
    static int needWidth(boolean fit, int w, int h) {
        if (w <= 0) return 0;
        if (fit || h <= 0) return w;
        return Math.max(w, Math.round(h * 2f / 3f));
    }

    /** Pure: the smallest of steps at or above need, or the largest when none is. */
    static int step(int[] steps, int need) {
        for (int s : steps) if (s >= need) return s;
        return steps[steps.length - 1];
    }

    /**
     * Pure: a picture's address at the width it needs (need, px) where its source takes one, never wider than the address
     * asked for (only ever smaller: fewer bytes and a smaller decode); any other address as it is.
     */
    static String at(String url, int need) {
        if (url == null || url.isEmpty() || need <= 0) return url;
        Matcher m = TMDB.matcher(url);
        if (m.matches()) {
            int want = step(TMDB_WIDTHS, need);
            String has = m.group(3);
            boolean original = has == null;
            if (original && need > TMDB_WIDTHS[TMDB_WIDTHS.length - 1]) return url;
            if (!original && want >= Integer.parseInt(has)) return url;
            return m.group(1) + "w" + want + m.group(4);
        }
        m = WIKI.matcher(url);
        if (m.matches()) {
            int has = Integer.parseInt(m.group(2)), want = step(WIKI_WIDTHS, need);
            return want >= has ? url : m.group(1) + want + m.group(3);
        }
        m = SPORTSDB.matcher(url);
        if (m.matches()) {
            for (int i = 0; i < SPORTSDB_WIDTHS.length; i++) {
                if (SPORTSDB_WIDTHS[i] >= need) return url + "/" + SPORTSDB_SIZES[i];
            }
            return url;
        }
        return url;
    }

    /**
     * Pure: the width an address's source gives (TMDB's wN, Wikimedia's NNNpx-, TheSportsDB's /tiny, /small, /medium),
     * Integer.MAX_VALUE for an original or an address that names no width.
     */
    static int widthOf(String url) {
        if (url == null || url.isEmpty()) return Integer.MAX_VALUE;
        Matcher m = TMDB.matcher(url);
        if (m.matches()) return m.group(3) == null ? Integer.MAX_VALUE : Integer.parseInt(m.group(3));
        m = WIKI.matcher(url);
        if (m.matches()) return Integer.parseInt(m.group(2));
        for (int i = 0; i < SPORTSDB_SIZES.length; i++) {
            String end = "/" + SPORTSDB_SIZES[i];
            if (url.endsWith(end) && SPORTSDB.matcher(url.substring(0, url.length() - end.length())).matches()) return SPORTSDB_WIDTHS[i];
        }
        return Integer.MAX_VALUE;
    }

    /** A larger copy already on disk is read in place of fetching the size drawn only while it is at most this much wider. */
    static final int DISK_LARGER_MOST = 2;

    /**
     * Pure: whether a larger copy already on disk (has) is read for a place that asks for at: only while it is at most
     * DISK_LARGER_MOST times as wide (an original or a w1280 backdrop on disk is not decoded for a 240 px card: the size
     * drawn is fetched once instead, a few KB, and read from then on).
     */
    static boolean diskCopyWillDo(String has, String at) {
        int hw = widthOf(has), aw = widthOf(at);
        if (aw == Integer.MAX_VALUE) return true;
        return hw != Integer.MAX_VALUE && hw <= (long) aw * DISK_LARGER_MOST;
    }

    /** The steps a picture's smaller copy on disk is kept at (Pics: a copy of a large picture read small): about √2 apart. */
    static final int[] REDUCED_STEPS = {64, 90, 128, 181, 256, 362, 512, 724, 1024, 1448, 2048};

    /** Pure: the step at or above a size (its last for a larger one). */
    static int reducedStep(int px) {
        return step(REDUCED_STEPS, Math.max(1, px));
    }

    /**
     * Pure: the inSampleSize a smaller copy on disk of a srcW x srcH picture is made with for a place w x h: the place's
     * size taken up to REDUCED_STEPS on both sides, the picture sampled down while both its sides still cover that (so
     * the copy does for any place up to the step, cropped or fitted); 1 when no copy is worth making (under twice it).
     */
    static int reducedSample(int srcW, int srcH, int w, int h) {
        if (srcW <= 0 || srcH <= 0 || w <= 0 || h <= 0) return 1;
        return sample(srcW, srcH, reducedStep(w), reducedStep(h), false);
    }

    /**
     * Pure: the inSampleSize to decode a srcW x srcH picture with for a place w x h (a power of two): halved while the
     * picture still covers the place (fit: while it would still be at least as large as the place on either side, so a
     * logo fitted whole is never drawn from too few pixels; else while both sides stay at least the place's).
     */
    static int sample(int srcW, int srcH, int w, int h, boolean fit) {
        int sample = 1;
        if (srcW <= 0 || srcH <= 0 || w <= 0 || h <= 0) return 1;
        if (fit) {
            while (srcW / (sample * 2) >= w || srcH / (sample * 2) >= h) sample *= 2;
        } else {
            while (srcW / (sample * 2) >= w && srcH / (sample * 2) >= h) sample *= 2;
        }
        return sample;
    }

    /**
     * Pure: the part of a srcW x srcH picture a place w x h shows when it is filled (CROP's rule in Pics: scaled to cover,
     * the middle kept across, a picture much taller than the place keeps its upper part: a quarter of what is cut above),
     * as {left, top, right, bottom} in the picture's pixels; null when that is most of it (then it is read whole). A
     * 2000 x 3000 poster behind a 1740 x 580 hero shows 2000 x 667 of itself: read alone, 4.5 times fewer pixels decoded
     * (the Streamer's 890 ms as the app started) at the same sharpness.
     */
    static int[] cropRegion(int srcW, int srcH, int w, int h) {
        if (srcW <= 0 || srcH <= 0 || w <= 0 || h <= 0) return null;
        float sc = Math.max(w / (float) srcW, h / (float) srcH);
        float rw = Math.min(srcW, w / sc), rh = Math.min(srcH, h / sc);
        if (rw * rh > srcW * (float) srcH * CROP_WHOLE_SHARE) return null;
        float left = (srcW - rw) / 2f;
        // As drawn: dy = (h - srcH*sc)/4 for a picture over 1.4 times the place's height, else halved: in the picture's pixels.
        float top = srcH * sc > h * 1.4f ? (srcH - rh) / 4f : (srcH - rh) / 2f;
        int l = Math.max(0, Math.round(left)), t = Math.max(0, Math.round(top));
        int r = Math.min(srcW, l + Math.max(1, Math.round(rw))), b = Math.min(srcH, t + Math.max(1, Math.round(rh)));
        return new int[]{l, t, r, b};
    }

    /** A crop showing more than this share of a picture's pixels: read whole (cropRegion). */
    static final float CROP_WHOLE_SHARE = 0.6f;

    /** Pure: the size a picture is read at with sample (BitmapFactory rounds down, at least 1). */
    static int[] sampled(int srcW, int srcH, int sample) {
        int s = Math.max(1, sample);
        return new int[]{Math.max(1, srcW / s), Math.max(1, srcH / s)};
    }

    /** A small-heap TV (the TCL's 192 MB) and the memory cache's share of it, and the most it ever is. */
    static final long SMALL_HEAP = 192L << 20, MID_HEAP = 256L << 20;
    static final int MEMORY_MIN = 12 << 20, MEMORY_MAX = 56 << 20;

    /**
     * Pure: the pictures kept in memory, in bytes, for a Java heap of maxHeap bytes: a tenth of a small one (the TCL's
     * 192 MB: 19 MB, the player's buffer and the guide come first there), an eighth up to 256 MB, a seventh above (the
     * streamer's 384 MB: 54 MB, more of the rows kept decoded as the remote goes back and forth); 12 MB at least, 56 at
     * most.
     */
    static int memoryBudget(long maxHeap) {
        if (maxHeap <= 0) return MEMORY_MIN;
        long b = maxHeap <= SMALL_HEAP ? maxHeap / 10 : maxHeap <= MID_HEAP ? maxHeap / 8 : maxHeap / 7;
        return (int) Math.max(MEMORY_MIN, Math.min(MEMORY_MAX, b));
    }

    /** The disk cache: at most DISK_MOST, at least DISK_LEAST, a tenth of the free space between. */
    static final long DISK_MOST = 220L << 20, DISK_LEAST = 48L << 20;

    /**
     * Pure: the most the pictures may keep on disk, for usable bytes free in the cache's folder (and what it holds now,
     * held): a tenth of the space it could have, between DISK_LEAST and DISK_MOST (220 MB).
     */
    static long diskMax(long usable, long held) {
        long room = Math.max(0, usable) + Math.max(0, held);
        return Math.max(DISK_LEAST, Math.min(DISK_MOST, room / 10));
    }

    /** Pure: what a disk cache over its most is pruned to (least recently drawn first): five sixths of it. */
    static long diskKeep(long max) {
        return max * 5 / 6;
    }
}
