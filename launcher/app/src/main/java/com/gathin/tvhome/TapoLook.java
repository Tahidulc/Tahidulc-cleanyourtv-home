package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * The Tapo screens' drawing, in the launcher's look and its 1920-wide design units (as HomeV2 draws): the live view's
 * corner, its message card, the setup form, and the camera's tile in the smart home panel.
 */
final class TapoLook {
    static final int NAVY = 0xF70E1450, RED = 0xFFE3061B, INK = 0xFFC9CEF2;

    private final Context c;
    private final float s;
    final Typeface regular, semi;

    TapoLook(Context c) {
        this.c = c;
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        s = Math.max(m.widthPixels, m.heightPixels) / 1920f;
        Typeface r, b;
        try {
            r = Fonts.get(c, R.font.inter_regular);
            b = Fonts.get(c, R.font.inter_semibold);
        } catch (Exception e) {
            r = Typeface.DEFAULT;
            b = Typeface.DEFAULT_BOLD;
        }
        regular = r;
        semi = b;
    }

    int px(float design) {
        return Math.round(design * s);
    }

    TextView text(float size, boolean bold, int colour) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(bold ? semi : regular);
        t.getPaint().setSubpixelText(true);
        t.setLineSpacing(0, 1.22f);
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        return t;
    }

    GradientDrawable fill(float radius, int colour) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(radius));
        g.setColor(colour);
        return g;
    }

    ViewOutlineProvider round(float radius) {
        int r = px(radius);
        return new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        };
    }

    /** A small pill: "LIVE" on red, "HD" on glass. */
    TextView tag(String words, int colour, int ink) {
        TextView t = text(15, true, ink);
        t.setText(words);
        t.setLetterSpacing(0.12f);
        t.setPadding(px(11), px(6), px(11), px(6));
        t.setBackground(fill(8, colour));
        return t;
    }

    /**
     * A Tapo camera's tile for the smart home panel's cameras row: the camera, and a tag saying LIVE (set up) or SET UP
     * (not yet), or a plus for adding one. The panel puts the name under it and the focus ring on it.
     */
    FrameLayout tile(TapoCameras.Cam cam) {
        FrameLayout tile = new FrameLayout(c);
        boolean add = cam == null, ready = cam != null && cam.ready();
        tile.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                add ? new int[]{0xFF1C2350, 0xFF151A3C} : new int[]{0xFF203046, 0xFF16192E}));
        tile.setClipToOutline(true);
        tile.setOutlineProvider(round(20));
        if (add) {
            TextView plus = text(64, false, 0xB3FFFFFF);
            plus.setText("+");
            plus.setGravity(Gravity.CENTER);
            tile.addView(plus, new FrameLayout.LayoutParams(-1, -1));
        } else {
            ImageView i = new ImageView(c);
            i.setImageResource(R.drawable.ic_camera);
            i.setColorFilter(ready ? 0x8CFFFFFF : 0x4DFFFFFF);
            tile.addView(i, new FrameLayout.LayoutParams(px(54), px(54), Gravity.CENTER));
        }
        TextView tag = add ? tag("TAPO", 0x40FFFFFF, Color.WHITE)
                : ready ? tag("●  LIVE", 0x40FFFFFF, Color.WHITE) : tag("SET UP", 0xFFFFB020, 0xFF1A1100);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(13));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tl.leftMargin = px(10);
        tl.topMargin = px(10);
        tile.addView(tag, tl);
        TextView brand = text(13, true, 0x80FFFFFF);
        brand.setText(add ? "" : "TAPO");
        brand.setLetterSpacing(0.15f);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        bl.rightMargin = px(12);
        bl.bottomMargin = px(10);
        tile.addView(brand, bl);
        return tile;
    }

    /** The words under a Tapo tile. */
    static String tileLabel(TapoCameras.Cam cam) {
        return cam == null ? "Add a Tapo camera" : cam.label();
    }
}
