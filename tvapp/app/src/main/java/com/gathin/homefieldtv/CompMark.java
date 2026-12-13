package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

import com.gathin.broadcast.CompIcons;

/**
 * A competition's mark beside its name on the Sports page: its icon as the boards draw it (CompIcons: cut from ESPN's
 * logo for dark grounds, white ones tinted to the words' colour, else the whole logo), the height of the words, the
 * picture decoded at that size. No picture yet, or none to show: nothing drawn, the gap kept, so the names stay in line.
 * No league's logo is kept in the app; the pictures are ESPN's, read as the rest of the app reads them (Pics).
 */
final class CompMark {
    private CompMark() {}

    private static final RectF R = new RectF();
    private static final Paint IMAGE = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    /** One tint per ink, made once: rows in different inks drawn in turn make nothing each frame. */
    private static final android.util.SparseArray<PorterDuffColorFilter> TINTS = new android.util.SparseArray<>();

    /**
     * The mark of logo (slug, name: the competition) in a size-square slot, its left at x and its middle at cy, white icons
     * in ink. Whether something was drawn (false: no logo, or nothing of it may show). Main thread.
     */
    static boolean draw(Canvas c, Bitmap logo, String slug, String name, float x, float cy, float size, int ink, int alpha) {
        if (c == null || logo == null || logo.isRecycled() || size < 2f) return false;
        CompIcons.Icon ic = icon(logo, slug, name);
        if (ic == null || ic.bitmap == null || ic.bitmap.isRecycled() || ic.bitmap.getWidth() < 1 || ic.bitmap.getHeight() < 1) return false;
        Bitmap b = ic.bitmap;
        float s = size / Math.max(b.getWidth(), b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s;
        R.set(x + (size - bw) / 2f, cy - bh / 2f, x + (size + bw) / 2f, cy + bh / 2f);
        if (ic.white) {
            int key = ink | 0xFF000000;
            PorterDuffColorFilter tint = TINTS.get(key);
            if (tint == null) {
                if (TINTS.size() >= 16) TINTS.clear();
                TINTS.put(key, tint = new PorterDuffColorFilter(key, PorterDuff.Mode.SRC_IN));
            }
            IMAGE.setColorFilter(tint);
        } else {
            IMAGE.setColorFilter(null);
        }
        IMAGE.setAlpha(alpha);
        c.drawBitmap(b, null, R, IMAGE);
        IMAGE.setColorFilter(null);
        IMAGE.setAlpha(255);
        return true;
    }

    /**
     * Each competition's icon as cut, {the logo it was cut from, the Icon or NONE}, by its slug: drawing again makes nothing.
     * A few dozen small pictures at most (the competitions followed, at a row's size); a new logo is cut again.
     */
    private static final java.util.Map<String, Object[]> ICONS = new java.util.HashMap<>();
    private static final Object NONE = new Object();
    private static final int ICONS_MOST = 64;

    private static CompIcons.Icon icon(Bitmap logo, String slug, String name) {
        String key = slug == null ? "" : slug;
        Object[] had = ICONS.get(key);
        if (had != null && had[0] == logo) return had[1] == NONE ? null : (CompIcons.Icon) had[1];
        CompIcons.Icon ic = CompIcons.icon(logo, slug, name);
        if (ICONS.size() >= ICONS_MOST) ICONS.clear();
        ICONS.put(key, new Object[]{logo, ic == null ? NONE : ic});
        return ic;
    }

    /** The logo to draw for a competition: the one its games came with, else the one ESPN has for its slug ("" for none). */
    static String url(String given, String slug) {
        if (given != null && !given.isEmpty()) return given;
        String u = com.gathin.homefieldtv.sports.Competitions.logo(slug);
        return u == null ? "" : u;
    }
}
