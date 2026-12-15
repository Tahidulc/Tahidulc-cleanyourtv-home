package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Player in focus's lower third (Spotlight; the approved mock-up 03), the same on Homefield TV and the phone, in the
 * board's look: his photo standing up out of a block in his club's colour at its near end, an amber PLAYER IN FOCUS tab
 * over the bar, his first name small and his surname large, his club's crest, club, number and position, then his known
 * numbers (shots, key passes, passing) and his rating in its coloured chip. Its height is the bar's and the room over it
 * for his head and the tab (HEAD); its width as its words need (widthFor). Everything is fitted as it is set, nothing
 * measured while drawing.
 */
public final class SpotlightBar extends ExtrasView {
    /** The room over the bar for his head and the tab, as a share of the bar's height. */
    public static final float HEAD = 0.32f;
    /** The photo's block, and each number's, in bar heights. */
    static final float PHOTO_W = 1.2f, CHIP_W = 0.86f, MOST_NAME = 4.2f;

    /** Who and what it shows. */
    public static final class Data {
        public Spotlight.Player player;
        public String club = "";
        public int colour = 0xFF3A3F55;
        public android.graphics.Bitmap crest, photo;
    }

    private Data data = new Data();
    private PreStrip.Look look = new PreStrip.Look();
    private List<String[]> chips = new ArrayList<>();
    private String first = "", last = "", line = "";
    private LinearGradient groundShade, blockShade;
    private int shadeFor;
    private final float[] radii = new float[8];

    public SpotlightBar(Context c) {
        super(c);
    }

    /** What it shows (drawn again). */
    public void set(Data d) {
        data = d == null ? new Data() : d;
        Spotlight.Player p = data.player;
        chips = Spotlight.chips(p);
        first = p == null ? "" : p.first.toUpperCase(Locale.ROOT);
        last = p == null ? "" : p.last.toUpperCase(Locale.ROOT);
        line = Spotlight.line(data.club, p);
        shadeFor = 0;
        invalidate();
    }

    public Data data() {
        return data;
    }

    /** The photo once it has come. */
    public void photo(Bitmap b) {
        data.photo = b;
        invalidate();
    }

    public void look(PreStrip.Look l) {
        if (l == null || l.equals(look)) return;
        look = l;
        shadeFor = 0;
        invalidate();
    }

    /** The whole view's height for a bar bar high. */
    public static int tallFor(int bar) {
        return Math.round(bar * (1f + HEAD));
    }

    /** The width it wants with its bar bar high. */
    public int widthFor(int bar) {
        float u = Math.max(8f, bar);
        float name = Math.max(ExtrasInk.width(ink.heavy, last, u * 0.31f, 0.01f), Math.max(
                ExtrasInk.width(ink.semi, line, u * 0.14f, 0f) + u * 0.24f, ExtrasInk.width(ink.semi, first, u * 0.14f, 0.18f)));
        name = Math.min(name, u * MOST_NAME);
        return Math.round(u * PHOTO_W + u * 0.3f + name + u * 0.5f + chips.size() * u * CHIP_W + u * 0.24f);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        if (w <= 0 || hh <= 0 || data.player == null) return;
        float bar = hh / (1f + HEAD), top = hh - bar, u = bar, rad = u * 0.07f;
        int colour = 0xFF000000 | data.colour;
        if (shadeFor != w * 31 + hh) {
            shadeFor = w * 31 + hh;
            int g = 0xFF000000 | look.ground;
            groundShade = new LinearGradient(0, top, 0, hh, BoardColours.mix(g, 0xFFFFFFFF, 0.08f), BoardColours.mix(g, 0xFF000000, 0.12f), Shader.TileMode.CLAMP);
            blockShade = new LinearGradient(0, top, 0, hh, BoardColours.mix(colour, 0xFFFFFFFF, 0.1f), BoardColours.mix(colour, 0xFF000000, 0.28f), Shader.TileMode.CLAMP);
        }
        // the bar: a soft shadow, the board's ground with a faint fall
        ink.fill.setShader(null);
        ink.fill.setColor(0x40000000);
        ink.r.set(u * 0.03f, top + u * 0.05f, w, hh);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        ink.fill.setShader(groundShade);
        ink.r.set(0, top, w - u * 0.03f, hh - u * 0.04f);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        float bottom = hh - u * 0.04f, pw = u * PHOTO_W;
        // his block in his club's colour, his photo standing up out of it (his head over the bar)
        int saved = c.save();
        ink.path.reset();
        ink.r.set(0, top, pw + rad, bottom);
        radii[0] = radii[1] = radii[6] = radii[7] = rad;
        ink.path.addRoundRect(ink.r, radii, android.graphics.Path.Direction.CW);
        c.clipPath(ink.path);
        ink.fill.setShader(blockShade);
        c.drawRect(0, top, pw, bottom, ink.fill);
        ink.fill.setShader(null);
        c.restoreToCount(saved);
        saved = c.save();
        c.clipRect(0, 0, pw, bottom);
        Bitmap ph = data.photo;
        if (ph != null && !ph.isRecycled()) {
            float k = Math.min(pw * 1.02f / ph.getWidth(), (bottom) / ph.getHeight());
            float iw = ph.getWidth() * k, ih = ph.getHeight() * k;
            ink.r.set((pw - iw) / 2f, bottom - ih, (pw + iw) / 2f, bottom);
            c.drawBitmap(ph, null, ink.r, ink.img);
        } else {
            ink.silhouette(c, pw / 2f, top + bar * 0.42f, bar * 1.05f, 0x59FFFFFF);
        }
        c.restoreToCount(saved);
        // the tab over the bar: PLAYER IN FOCUS on Homefield's amber
        float tabS = u * 0.115f, tabW = ExtrasInk.width(ink.heavy, "PLAYER IN FOCUS", tabS, 0.14f) + u * 0.3f, tabH = u * 0.24f;
        float tx = pw + u * 0.2f;
        ink.fill.setColor(HomefieldBadge.AMBER);
        ink.r.set(tx, top - tabH * 0.92f, tx + tabW, top + tabH * 0.08f);
        c.drawRoundRect(ink.r, u * 0.04f, u * 0.04f, ink.fill);
        ink.words(c, ink.heavy, "PLAYER IN FOCUS", tx + u * 0.15f, top - tabH * 0.42f, tabS, 0.14f, 0f, HomefieldBadge.INK, -1);
        // his names and his line
        float nx = pw + u * 0.3f, chipsW = chips.size() * u * CHIP_W, room = w - nx - chipsW - u * 0.5f;
        int inkC = look.ink, dim = look.dim;
        ink.words(c, ink.semi, first, nx, top + u * 0.24f, u * 0.14f, 0.18f, room, dim, -1);
        ink.words(c, ink.heavy, last, nx, top + u * 0.5f, u * 0.31f, 0.01f, room, inkC, -1);
        float cd = u * 0.19f;
        ink.crest(c, data.crest, data.colour, nx + cd / 2f, top + u * 0.8f, cd);
        ink.words(c, ink.semi, line, nx + cd + u * 0.08f, top + u * 0.8f, u * 0.14f, 0f, room - cd - u * 0.08f, ExtrasInk.withAlpha(inkC, 0.92f), -1);
        // the numbers, the rating last in its chip
        float x = w - u * 0.24f - chipsW;
        for (int i = 0; i < chips.size(); i++) {
            String[] ch = chips.get(i);
            float cx = x + u * CHIP_W * (i + 0.5f);
            boolean rating = "RATING".equals(ch[1]);
            if (i > 0) {
                ink.fill.setColor(ExtrasInk.withAlpha(dim, 0.4f));
                float lx = x + u * CHIP_W * i;
                c.drawRect(lx - Math.max(1f, u * 0.01f), top + u * 0.2f, lx + Math.max(1f, u * 0.01f), top + u * 0.8f, ink.fill);
            }
            if (rating) {
                float rw = Math.max(u * 0.62f, ExtrasInk.width(ink.heavy, ch[0], u * 0.27f, 0f) + u * 0.24f);
                ink.fill.setColor(Spotlight.ratingColour(ch[0]));
                ink.r.set(cx - rw / 2f, top + u * 0.25f, cx + rw / 2f, top + u * 0.6f);
                c.drawRoundRect(ink.r, u * 0.07f, u * 0.07f, ink.fill);
                ink.words(c, ink.heavy, ch[0], cx, top + u * 0.425f, u * 0.27f, 0f, rw, 0xFFFFFFFF, 0);
            } else {
                ink.words(c, ink.heavy, ch[0], cx, top + u * 0.425f, u * 0.3f, 0f, u * CHIP_W, inkC, 0);
            }
            ink.words(c, ink.semi, ch[1], cx, top + u * 0.78f, u * 0.1f, 0.12f, u * CHIP_W - u * 0.06f, dim, 0);
        }
    }
}
