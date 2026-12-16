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

    /** The white edge round a camera's picture on Home and over apps: 2.5 units, 85% white, on the rounded corners. */
    static final int EDGE_COLOUR = 0xD9FFFFFF;

    /** That edge as a drawable for a view's foreground (radius: the view's corners), inset from the view's own edge. */
    android.graphics.drawable.Drawable border(float radius, int inset) {
        int w = Math.max(2, px(2.5f));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Math.max(0, px(radius) - inset - w / 2f));
        g.setStroke(w, EDGE_COLOUR);
        return new android.graphics.drawable.InsetDrawable(g, inset + w / 2);
    }

    /**
     * The little "Tapo Camera" line over a camera's picture: the launcher's own camera glyph (drawn here, no maker's
     * artwork) and the words, in the launcher's font.
     */
    android.widget.LinearLayout brand(float size) {
        android.widget.LinearLayout row = new android.widget.LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        View glyph = new View(c);
        glyph.setBackground(new Glyph(0xF2FFFFFF));
        row.addView(glyph, new android.widget.LinearLayout.LayoutParams(px(size * 1.25f), px(size)));
        TextView t = text(size, true, 0xF2FFFFFF);
        t.setText("Tapo Camera");
        t.setLetterSpacing(0.04f);
        t.setShadowLayer(px(4), 0, px(1), 0xCC000000);
        android.widget.LinearLayout.LayoutParams tl = new android.widget.LinearLayout.LayoutParams(-2, -2);
        tl.leftMargin = px(size * 0.4f);
        row.addView(t, tl);
        return row;
    }

    /** A security camera's outline: a rounded body with its lens, on a short stand. Drawn, so it scales and tints. */
    static final class Glyph extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Glyph(int colour) {
            p.setColor(colour);
        }

        @Override public void draw(android.graphics.Canvas cv) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height(), x = b.left, y = b.top;
            p.setStyle(android.graphics.Paint.Style.FILL);
            // The body, the lens a hole in it, the stand below.
            android.graphics.Path body = new android.graphics.Path();
            body.addRoundRect(x + w * 0.04f, y + h * 0.06f, x + w * 0.96f, y + h * 0.72f, h * 0.2f, h * 0.2f,
                    android.graphics.Path.Direction.CW);
            android.graphics.Path lens = new android.graphics.Path();
            lens.addCircle(x + w * 0.36f, y + h * 0.39f, h * 0.17f, android.graphics.Path.Direction.CW);
            body.op(lens, android.graphics.Path.Op.DIFFERENCE);
            cv.drawPath(body, p);
            cv.drawCircle(x + w * 0.36f, y + h * 0.39f, h * 0.07f, p);
            cv.drawCircle(x + w * 0.76f, y + h * 0.26f, h * 0.06f, p);
            cv.drawRect(x + w * 0.44f, y + h * 0.72f, x + w * 0.56f, y + h * 0.9f, p);
            cv.drawRoundRect(x + w * 0.26f, y + h * 0.86f, x + w * 0.74f, y + h, h * 0.07f, h * 0.07f, p);
        }

        @Override public void setAlpha(int alpha) {
            p.setAlpha(alpha);
        }

        @Override public void setColorFilter(android.graphics.ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @SuppressWarnings("deprecation")
        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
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
