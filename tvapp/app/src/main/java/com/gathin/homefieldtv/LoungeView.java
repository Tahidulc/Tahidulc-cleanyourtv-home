package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Resume;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Home style New's page, drawn in one view as its picture has it (design px of a 1920 x 1080 screen): a deep dark ground
 * with a big rounded graphite panel on it, under the app's own top bar (07's shell, TabBar, drawn over the page as on
 * every other page: the panel starts below it, at Look07.TOP); in the panel the spotlight, one big wide card (its genres,
 * its name, small pills for its age and picture, rings for its scores) with the titles either side peeking in dimmed;
 * then rows labelled in small capitals that start under the spotlight's left edge: Continue watching (landscape cards: the
 * title's logo or its name in spaced capitals, the play sign, a short white bar and the time left in words), Live now (a channel's number, its programme now and next, how far through) and
 * Recommended for you (posters). The remote's card has a violet ring and grows a little (Light: the ring alone).
 *
 * <p>Kept light for the TCL (192 MB, a Mali-G52): no blur and no translucent layer over the screen; the panel's glass is
 * a flat gradient with a 1 px highlight; the ring is two strokes, no glow. Every picture is read by Pics at the size it
 * is drawn and drawn through a kept shader with its corners rounded; every shader and paint is made once; the words are
 * cut to fit as they are set, never while drawing. Only what is in sight is drawn. Motion glides on Glide (in Light it
 * jumps). The ground and the panel are their own view under this one (Panel), drawn once, never as the remote moves.
 */
final class LoungeView extends View {
    /** Where the remote is: the spotlight, the rows (the shell's bar over the page is TabBar's, not this view's). */
    static final int SPOT = 1, RESUME = 2, LIVE = 3, COMING = 4, RECS = 5;
    static final String[] LABELS = {"", "", "CONTINUE WATCHING", "LIVE NOW", "COMING UP ON YOUR CHANNELS", "RECOMMENDED FOR YOU"};

    interface Host {
        /** OK on a card. */
        void chosen(int area, Item it);

        /** OK held on a card. */
        void held(int area, Item it);

        /** Up past the page's top (the spotlight, or the first row with cards): the remote up to the shell's bar. */
        void top();

        /** The remote moved onto a card (null: off the cards). */
        void focused(int area, Item it);
    }

    /** One card: what it stands for, its picture and its words (cut to fit as it is set). */
    static final class Item {
        Catalog.Title title;
        Resume.Point point;
        Channel channel;
        Guide.Schedule schedule;
        /** Coming up on your channels: its game (ComingUp's panel, drawn by ComingUpRow in the look chosen). */
        com.gathin.broadcast.ComingUp.Panel panel;
        int at = -1;
        String picture = "";
        /** Its picture is a poster (no landscape one known): drawn at the wide card's side on a dark ground. */
        boolean posterSide;
        /** Continue watching: the title's logo (TMDB's title art, Pics.MARK), "" for its name in spaced capitals. */
        String logo = "";
        /** The line over its name ("Action · Adventure", "101 · Harbour TV"), its name, the words at its foot right. */
        String genre = "", name = "", right = "", next = "", number = "";
        float progress = -1f;
        /** The spotlight's pills ("16+", "4K") and rings (value 0-100, its label, its colour). */
        final List<String> pills = new ArrayList<>();
        final List<int[]> rings = new ArrayList<>();
        final List<String> ringLabels = new ArrayList<>();
        /** Its words as cut to fit (made as it is set). */
        String nameFit = "", genreFit = "", nextFit = "";
        /** Kept: what it stands for, so the remote keeps its place when the row is made again. */
        Object key() {
            return panel != null ? panel.key : channel != null ? channel.key : title != null ? title.key : picture;
        }
    }

    // ---- the layout (design px) -------------------------------------------------------------------------------------

    /** The panel: its top where every page's own starts under the shell's bar (Look07.TOP), as on the guide and Movies. */
    static final float PANEL_L = 40f, PANEL_T = Look07.TOP, PANEL_R = 1880f, PANEL_B = 1040f, PANEL_RADIUS = 40f;
    /** Where the rows and the spotlight are cut, rising: the panel's top (the shell's bar above it stays clear). */
    static final float CLIP_T = PANEL_T;
    /** The spotlight: 40 px into the panel (as far as the panel is in from the screen's sides), its ring clear of the top. */
    static final float SPOT_X = 90f, SPOT_Y = PANEL_T + PANEL_L, SPOT_W = 1560f, SPOT_H = 420f, SPOT_GAP = 48f, SPOT_RADIUS = 30f;
    /** The width the spotlight's picture is decoded at (drawn scaled to the card). */
    static final float SPOT_PIC_W = 1224f;
    static final float WIDE_W = 376f, WIDE_H = 168f, WIDE_GAP = 48f, WIDE_RADIUS = 20f;
    static final float POSTER_W = 276f, POSTER_H = 414f, POSTER_GAP = 40f, POSTER_RADIUS = 18f;
    /**
     * Coming up's posters: as tall as Recommended's (ComingUpPoster's shape at COMING_K a design px), the same gap; their
     * corners the poster's own.
     */
    static final float COMING_K = POSTER_H / com.gathin.broadcast.ComingUpArt.H, COMING_W = com.gathin.broadcast.ComingUpArt.W * COMING_K,
            COMING_RADIUS = com.gathin.broadcast.ComingUpArt.RAD * COMING_K;
    /** A row's label over its cards: from the foot of what is above to its baseline, then to its cards. */
    static final float LABEL_ABOVE = 54f, LABEL_BELOW = 22f;
    /** How much the remote's card grows, and its ring. */
    static final float GROW = 1.05f, RING = 3f;
    /** The page rises so the remote's row's foot is at least this far above the panel's foot. */
    static final float FOOT_ROOM = 26f;

    /** The accent: the picture's soft violet; its dim for the ring's outer line and the bars' tracks. */
    static final int VIOLET = 0xFF8B7BF7, VIOLET_SOFT = 0x598B7BF7, TRACK = 0x33FFFFFF, PANEL_TOP = 0xFF33333D, PANEL_FOOT = 0xFF25252D;
    static final int RING_GOOD = 0xFF39D98A, RING_MID = 0xFFFFB547, RING_LOW = 0xFFFF5A6A;

    private Host host;
    private final List<Item> spot = new ArrayList<>(), resume = new ArrayList<>(), live = new ArrayList<>(), coming = new ArrayList<>(),
            recs = new ArrayList<>();
    private int area = SPOT, spotAt;
    private final int[] rowAt = new int[6];
    private boolean active = true;
    private String note = "", noteWhy = "";

    // Motion: the spotlight's place (in cards), each row's slide (design px), the page's rise and the lift.
    private final Glide spotPos = new Glide(Look07.SCROLL_MS + 80, SPOT_W + SPOT_GAP), rise = new Glide(Look07.SCROLL_MS + 40),
            lift = new Glide(Look07.LIFT_MS, 100f);
    private final Glide[] rowX = {null, null, new Glide(Look07.SCROLL_MS), new Glide(Look07.SCROLL_MS), new Glide(Look07.SCROLL_MS),
            new Glide(Look07.SCROLL_MS)};
    /** Coming up's panels drawn (the look chosen; as kept on the shelf the moment Home opens), made when first needed. */
    private ComingUpRow comingRow;
    /** The card lifted now and the one before (its lift going down as the new one's comes up). */
    private Object liftedKey, droppedKey;

    // Paints, made once.
    private final TextPaint labelP, spotGenreP, spotNameP, pillP, ringP, ringPctP,
            ringLabelP, wideGenreP, wideNameP, wideRightP, numberP, posterNameP, noteHeadP, noteP;
    private final Paint picP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The spotlight's foot shade, a wide card's foot shade and its violet wash from the left: unit gradients, moved per card. */
    private final LinearGradient spotFoot = new LinearGradient(0, 0, 0, 1, new int[]{0x00000000, 0x00000000, 0x9E0B0B12, 0xE60B0B12},
            new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP),
            wideFoot = new LinearGradient(0, 0, 0, 1, new int[]{0x00000000, 0x330B0B12, 0xD90B0B12}, new float[]{0f, 0.35f, 1f},
                    Shader.TileMode.CLAMP),
            wash = new LinearGradient(0, 0, 1, 0, new int[]{0xB33A2E78, 0x663A2E78, 0x003A2E78}, new float[]{0f, 0.5f, 0.75f},
                    Shader.TileMode.CLAMP),
            topFade = new LinearGradient(0, 0, 0, 1, PANEL_TOP, 0x0033333D, Shader.TileMode.CLAMP);
    private final Matrix m = new Matrix();
    private final RectF r = new RectF(), r2 = new RectF();
    /** Each picture's shader, kept while it is drawn (the pictures on screen: a few dozen). */
    private final Map<Bitmap, BitmapShader> shaders = new LinkedHashMap<Bitmap, BitmapShader>(48, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Bitmap, BitmapShader> e) {
            return size() > 40;
        }
    };
    private final Runnable ready = this::invalidate;

    LoungeView(Context c) {
        super(c);
        labelP = Type.label(15f, Look07.L3);
        spotGenreP = Type.paint(19f, Type.MEDIUM, Look07.L2);
        spotNameP = Type.paint(50f, Type.BOLD, Look07.L1);
        pillP = Type.paint(16f, Type.BOLD, Look07.L1);
        ringP = Type.paint(21f, Type.BOLD, Look07.L1);
        ringPctP = Type.paint(12f, Type.BOLD, Look07.L2);
        ringLabelP = Type.label(11f, Look07.L2);
        wideGenreP = Type.paint(15f, Type.MEDIUM, Look07.L2);
        wideNameP = Type.paint(24f, Type.SEMIBOLD, Look07.L1);
        wideRightP = Type.paint(16f, Type.MEDIUM, Look07.L2);
        numberP = Type.paint(14f, Type.BOLD, Look07.L1);
        posterNameP = Type.paint(22f, Type.SEMIBOLD, Look07.L2);
        noteHeadP = Type.paint(34f, Type.BOLD, Look07.L1);
        noteP = Type.paint(21f, Type.REGULAR, Look07.L2);
        line.setStyle(Paint.Style.STROKE);
        setWillNotDraw(false);
    }

    void setHost(Host h) {
        host = h;
    }

    // ---- what the page tells it ---------------------------------------------------------------------------------------

    /** Words for an empty page (nothing in the playlists yet), "" for none. */
    void note(String head, String why) {
        note = head == null ? "" : head;
        noteWhy = why == null ? "" : why;
        invalidate();
    }

    /** Coming up's drawing (ComingUpRow: Home's row on the shelf), made the first time it is needed. */
    ComingUpRow comingRow() {
        if (comingRow == null) comingRow = new ComingUpRow(getContext(), ComingUpTv.HOME_ROW, () -> {
            if (comingRow != null) comingRow.picturesCame();
            invalidate();
        });
        return comingRow;
    }

    /** A row (SPOT, RESUME, LIVE, COMING, RECS) set anew, the remote kept on the same card where it still is. */
    void set(int which, List<Item> items) {
        List<Item> list = list(which);
        Object was = list.isEmpty() ? null : list.get(Math.min(at(which), list.size() - 1)).key();
        list.clear();
        list.addAll(items);
        for (Item it : items) fit(which, it);
        int keep = 0;
        if (was != null) for (int i = 0; i < items.size(); i++) if (was.equals(items.get(i).key())) keep = i;
        setAt(which, Math.min(keep, Math.max(0, items.size() - 1)));
        if (which == SPOT) spotPos.jump(spotAt);
        else rowX[which].jump(slide(which, rowAt[which]));
        // The remote's row gone empty: to the nearest that has cards.
        if (list(area).isEmpty()) {
            int to = nearest(area);
            area = to < 0 ? SPOT : to;
        }
        rise.jump(riseFor(area));
        invalidate();
    }

    /** A card's words changed (its details or extras came): cut to fit again and drawn. */
    void refresh(Item it) {
        for (int w = SPOT; w <= RECS; w++) if (list(w).contains(it)) fit(w, it);
        invalidate();
    }

    /** The remote is in the page (true), or away (up on the shell's bar, or a screen over it): no ring, nothing lifted. */
    void setActive(boolean on) {
        active = on;
        invalidate();
    }

    boolean isActive() {
        return active;
    }

    /** The remote into the page: the spotlight (or the first row with cards). */
    void toSpot() {
        moveTo(!spot.isEmpty() ? SPOT : nearestBelow(SPOT));
    }

    int area() {
        return area;
    }

    /** The card the remote is on (null on an empty row). */
    Item current() {
        List<Item> l = list(area);
        int i = at(area);
        return i >= 0 && i < l.size() ? l.get(i) : null;
    }

    List<Item> list(int which) {
        switch (which) {
            case SPOT: return spot;
            case RESUME: return resume;
            case LIVE: return live;
            case COMING: return coming;
            default: return recs;
        }
    }

    private int at(int which) {
        return which == SPOT ? spotAt : rowAt[which];
    }

    private void setAt(int which, int i) {
        if (which == SPOT) spotAt = i;
        else rowAt[which] = i;
    }

    // ---- the remote ---------------------------------------------------------------------------------------------------

    boolean key(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                along(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: {
                // Past the page's top (the spotlight, or the first row with cards): up to the shell's bar (the host).
                int up = area == SPOT ? -1 : nearestAbove(area);
                if (up >= 0) moveTo(up);
                else if (host != null) host.top();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int down = nearestBelow(area);
                if (down >= 0) moveTo(down);
                return true;
            }
            default:
                return false;
        }
    }

    /** Left or Right: along the spotlight or the row, as far as its ends. */
    private void along(int dir) {
        List<Item> l = list(area);
        int n = at(area) + dir;
        if (n < 0 || n >= l.size()) return;
        setAt(area, n);
        if (area == SPOT) glide(spotPos, n);
        else glide(rowX[area], slide(area, n));
        lifted();
        invalidate();
    }

    private void moveTo(int to) {
        if (to < 0) return;
        area = to;
        glide(rise, riseFor(to));
        lifted();
        invalidate();
    }

    /** The new card the remote is on lifts as the one before goes down; the host is told. */
    private void lifted() {
        Item it = current();
        Object k = it == null ? null : it.key();
        if (k != liftedKey) {
            droppedKey = liftedKey;
            liftedKey = k;
            lift.jump(0f);
            glide(lift, 1f);
        }
        if (host != null) host.focused(area, it);
    }

    /** Light: everything in place at once; else it glides. */
    private static void glide(Glide g, float to) {
        if (Motion.light()) g.jump(to);
        else g.to(to);
    }

    void ok() {
        if (host == null) return;
        Item it = current();
        if (it != null) host.chosen(area, it);
    }

    void okLong() {
        Item it = current();
        if (host != null && it != null) host.held(area, it);
    }

    private int nearestBelow(int from) {
        for (int w = from + 1; w <= RECS; w++) if (!list(w).isEmpty()) return w;
        return -1;
    }

    private int nearestAbove(int from) {
        for (int w = from - 1; w >= SPOT; w--) if (!list(w).isEmpty()) return w;
        return -1;
    }

    private int nearest(int from) {
        int b = nearestBelow(from);
        return b >= 0 ? b : nearestAbove(from);
    }

    // ---- where things are ---------------------------------------------------------------------------------------------

    /** A row's slide (design px) with the remote on card i: still while it is among the first in sight, then along. */
    static float slide(int which, int i) {
        int inSight = which == RECS ? 4 : which == COMING ? 4 : 3;
        float step = which == RECS ? POSTER_W + POSTER_GAP : which == COMING ? COMING_W + POSTER_GAP : WIDE_W + WIDE_GAP;
        return Math.max(0, i - (inSight - 1)) * step;
    }

    /** A row's top (design px, the page not risen): under the spotlight, the rows with cards in turn. */
    float rowTop(int which) {
        float y = SPOT_Y + SPOT_H;
        for (int w = RESUME; w <= RECS; w++) {
            if (list(w).isEmpty()) continue;
            y += LABEL_ABOVE + LABEL_BELOW;
            if (w == which) return y;
            y += rowH(w);
        }
        return y + LABEL_ABOVE + LABEL_BELOW;
    }

    static float rowH(int which) {
        return which == RECS || which == COMING ? POSTER_H : WIDE_H;
    }

    /** How far the page rises with the remote on a row: its cards whole above the panel's foot. */
    float riseFor(int which) {
        if (which <= SPOT) return 0f;
        return Math.max(0f, rowTop(which) + rowH(which) - (PANEL_B - FOOT_ROOM));
    }

    // ---- the words, cut to fit as they are set ------------------------------------------------------------------------

    private void fit(int which, Item it) {
        float w;
        switch (which) {
            case SPOT:
                w = SPOT_W - 2 * 34f - pillsW(it) - 30f;
                it.nameFit = Ui.fit(it.name, spotNameP, Ui.f(w));
                it.genreFit = Ui.fit(it.genre, spotGenreP, Ui.f(w));
                break;
            case RECS:
                it.nameFit = Ui.fit(it.name, posterNameP, Ui.f(POSTER_W - 32f));
                break;
            case COMING:
                // its poster has its own words
                break;
            case RESUME:
                it.nameFit = Ui.fit(it.name.toUpperCase(Locale.getDefault()), spacedP, Ui.f(WIDE_W - 2 * 22f));
                break;
            default: {
                float right = it.right.isEmpty() ? 0f : wideRightP.measureText(it.right) / Ui.s + 12f;
                it.nameFit = Ui.fit(it.name, wideNameP, Ui.f(WIDE_W - 2 * 18f - right));
                it.genreFit = Ui.fit(it.genre, wideGenreP, Ui.f(WIDE_W - 2 * 18f - (which == LIVE ? 44f : 0f)));
                it.nextFit = Ui.fit(it.next, wideRightP, Ui.f(WIDE_W - 2 * 18f));
            }
        }
    }

    private float pillsW(Item it) {
        float w = 0f;
        for (String p : it.pills) w += pillP.measureText(p) / Ui.s + 2 * 14f + 10f;
        return w;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        boolean moving = spotPos.step() | rise.step() | lift.step();
        for (int w = RESUME; w <= RECS; w++) moving |= rowX[w].step();
        c.save();
        c.clipRect(Ui.f(PANEL_L), Ui.f(CLIP_T), Ui.f(PANEL_R), Ui.f(PANEL_B));
        settledPoster = !moving && active && area == COMING && !Motion.light() && isShown() && hasWindowFocus();
        if (!settledPoster) matchLight.reset();
        float up = rise.value();
        drawSpot(c, -up);
        for (int w = RESUME; w <= RECS; w++) if (!list(w).isEmpty()) drawRow(c, w, -up);
        c.restore();
        // At the panel's top, the rows rising out of sight fade into it (a strip, only while the page has risen).
        if (up > 1f) {
            m.setScale(1f, Ui.f(46f));
            m.postTranslate(0f, Ui.f(CLIP_T));
            topFade.setLocalMatrix(m);
            shade.setShader(topFade);
            c.drawRect(Ui.f(PANEL_L), Ui.f(CLIP_T), Ui.f(PANEL_R), Ui.f(CLIP_T + 46f), shade);
            shade.setShader(null);
        }
        corners(c);
        if (spot.isEmpty() && !note.isEmpty()) drawNote(c);
        if (moving) postInvalidateOnAnimation();
    }

    /** The panel's corners over what slid under them (the spotlight and the rows cut square at the panel's edge). */
    private void corners(Canvas c) {
        float rad = Ui.f(PANEL_RADIUS), l = Ui.f(PANEL_L), rr = Ui.f(PANEL_R), b = Ui.f(PANEL_B), t = Ui.f(PANEL_T);
        fill.setColor(Panel.FRAME);
        cornerPatch(c, l, t, rad, false, true);
        cornerPatch(c, rr - rad, t, rad, true, true);
        cornerPatch(c, l, b - rad, rad, false, false);
        cornerPatch(c, rr - rad, b - rad, rad, true, false);
    }

    private final android.graphics.Path patch = new android.graphics.Path();
    private float patchFor = -1f;

    /** The part of a corner's square outside the panel's rounding, in the frame's colour. */
    private void cornerPatch(Canvas c, float x, float y, float rad, boolean right, boolean top) {
        if (patchFor != rad) {
            patchFor = rad;
            patch.reset();
            // Bottom-left corner's outside, from (0,0) to (rad, rad).
            patch.moveTo(0, 0);
            patch.lineTo(0, rad);
            patch.lineTo(rad, rad);
            patch.arcTo(new RectF(0, -rad, 2 * rad, rad), 90f, 90f, false);
            patch.close();
        }
        c.save();
        c.translate(x, y);
        if (right) {
            c.translate(rad, 0);
            c.scale(-1f, 1f);
        }
        if (top) {
            c.translate(0, rad);
            c.scale(1f, -1f);
        }
        c.drawPath(patch, fill);
        c.restore();
    }

    // ---- the spotlight ------------------------------------------------------------------------------------------------

    private void drawSpot(Canvas c, float dy) {
        if (spot.isEmpty()) {
            // Waiting for its titles: the card's place, plain.
            r.set(Ui.f(SPOT_X), Ui.f(SPOT_Y + dy), Ui.f(SPOT_X + SPOT_W), Ui.f(SPOT_Y + SPOT_H + dy));
            if (r.bottom < Ui.f(CLIP_T)) return;
            fill.setColor(0xFF2E2E37);
            c.drawRoundRect(r, Ui.f(SPOT_RADIUS), Ui.f(SPOT_RADIUS), fill);
            return;
        }
        if (Ui.f(SPOT_Y + SPOT_H + dy + 20f) < Ui.f(CLIP_T)) return;
        float pos = spotPos.value(), step = SPOT_W + SPOT_GAP;
        int first = Math.max(0, (int) Math.floor(pos) - 2), last = Math.min(spot.size() - 1, (int) Math.ceil(pos) + 2);
        // The neighbours first, the one in the middle over them (it grows over the gap).
        int mid = Math.round(pos);
        for (int i = first; i <= last; i++) if (i != mid) spotCard(c, i, SPOT_X + (i - pos) * step, SPOT_Y + dy, pos);
        if (mid >= first && mid <= last) spotCard(c, mid, SPOT_X + (mid - pos) * step, SPOT_Y + dy, pos);
    }

    private void spotCard(Canvas c, int i, float x, float y, float pos) {
        if (x + SPOT_W < PANEL_L || x > PANEL_R) return;
        Item it = spot.get(i);
        float grow = growOf(SPOT, it);
        float w = SPOT_W * grow, h = SPOT_H * grow, l = x - (w - SPOT_W) / 2f, t = y - (h - SPOT_H) / 2f;
        r.set(Ui.f(l), Ui.f(t), Ui.f(l + w), Ui.f(t + h));
        float rad = Ui.f(SPOT_RADIUS);
        // Decoded at the size it had before the card grew wider (the same memory on a small TV), drawn to fill the card.
        if (!wide(c, it, r, rad, SPOT_PIC_W, SPOT_H)) {
            fill.setColor(0xFF3A3A46);
            c.drawRoundRect(r, rad, rad, fill);
        }
        float away = Math.min(1f, Math.abs(i - pos));
        if (away < 0.98f) {
            // Its foot shaded for the words (the words of the one in the middle only).
            gradient(c, spotFoot, r, rad);
            float k = 1f - away;
            int a = Math.round(255 * k);
            float pad = Ui.f(34f) * grow;
            float base = r.bottom - Ui.f(34f) * grow;
            spotNameP.setAlpha(a);
            OkKey.text(c, it.nameFit, r.left + pad, base, spotNameP);
            spotGenreP.setAlpha(Math.round(0xBD * k));
            OkKey.text(c, it.genreFit, r.left + pad, base - spotNameP.getTextSize() - Ui.f(6f), spotGenreP);
            pills(c, it, r.right - pad, base - Ui.f(12f), a);
            rings(c, it, r.right - pad, r.top + pad, a);
        }
        // Dimmed as it moves away from the middle.
        if (away > 0.02f) {
            fill.setColor(Palette.alpha(0xFF15151B, Math.round(150 * away)));
            c.drawRoundRect(r, rad, rad, fill);
        }
        ring(c, SPOT, it, r, rad);
    }

    /** The pills at the card's foot right (their right edge at right, their middle at cy). */
    private void pills(Canvas c, Item it, float right, float cy, int a) {
        float h = Ui.f(36f), x = right;
        for (int k = it.pills.size() - 1; k >= 0; k--) {
            String p = it.pills.get(k);
            float w = pillP.measureText(p) + Ui.f(28f);
            r2.set(x - w, cy - h / 2f, x, cy + h / 2f);
            fill.setColor(Palette.alpha(0x99000000, Math.round(0x99 * a / 255f)));
            c.drawRoundRect(r2, Ui.f(10f), Ui.f(10f), fill);
            line.setColor(Palette.alpha(0xFFFFFFFF, Math.round(0x33 * a / 255f)));
            line.setStrokeWidth(Math.max(1f, Ui.f(1f)));
            c.drawRoundRect(r2, Ui.f(10f), Ui.f(10f), line);
            pillP.setAlpha(a);
            OkKey.text(c, p, r2.left + Ui.f(14f), Type.centred(pillP, cy), pillP);
            x -= w + Ui.f(10f);
        }
    }

    /** The score rings at the card's top right (their right edge at right, their top at top). */
    private void rings(Canvas c, Item it, float right, float top, int a) {
        float rad = Ui.f(27f), gap = Ui.f(18f), cx = right - rad, cy = top + rad;
        for (int k = it.rings.size() - 1; k >= 0; k--) {
            int[] v = it.rings.get(k);
            fill.setColor(Palette.alpha(0xB3000000, Math.round(0xB3 * a / 255f)));
            c.drawCircle(cx, cy, rad, fill);
            line.setStrokeWidth(Ui.f(4f));
            line.setColor(Palette.alpha(0xFFFFFFFF, Math.round(0x2E * a / 255f)));
            float in = rad - Ui.f(4f);
            r2.set(cx - in, cy - in, cx + in, cy + in);
            c.drawCircle(cx, cy, in, line);
            line.setColor(Palette.alpha(v[1], a));
            line.setStrokeCap(Paint.Cap.ROUND);
            c.drawArc(r2, -90f, 360f * Math.max(0, Math.min(100, v[0])) / 100f, false, line);
            line.setStrokeCap(Paint.Cap.BUTT);
            String n = String.valueOf(v[0]);
            float nw = ringP.measureText(n), pw = ringPctP.measureText("%");
            ringP.setAlpha(a);
            ringPctP.setAlpha(a);
            float base = Type.centred(ringP, cy);
            OkKey.text(c, n, cx - (nw + pw) / 2f, base, ringP);
            OkKey.text(c, "%", cx - (nw + pw) / 2f + nw, base, ringPctP);
            String label = it.ringLabels.get(k);
            float lw = ringLabelP.measureText(label);
            ringLabelP.setAlpha(Math.round(0xBD * a / 255f));
            OkKey.text(c, label, cx - lw / 2f, cy + rad + Ui.f(18f), ringLabelP);
            cx -= 2 * rad + gap;
        }
    }

    // ---- the rows -----------------------------------------------------------------------------------------------------

    private void drawRow(Canvas c, int which, float dy) {
        float top = rowTop(which) + dy, h = rowH(which);
        if (Ui.f(top + h + 20f) < Ui.f(CLIP_T) || Ui.f(top - LABEL_BELOW - 30f) > Ui.f(PANEL_B)) return;
        labelP.setColor(area == which && active ? Look07.L2 : Look07.L3);
        OkKey.text(c, LABELS[which], Ui.f(SPOT_X), Ui.f(top - LABEL_BELOW), labelP);
        if (which == COMING) comingHint(c, top);
        List<Item> l = list(which);
        boolean posters = which == RECS || which == COMING;
        float w = which == COMING ? COMING_W : posters ? POSTER_W : WIDE_W, step = w + (posters ? POSTER_GAP : WIDE_GAP),
                x0 = SPOT_X - rowX[which].value();
        int first = Math.max(0, (int) Math.floor((PANEL_L - x0) / step)), last = Math.min(l.size() - 1, (int) Math.ceil((PANEL_R - x0) / step));
        int lifted = -1;
        for (int i = first; i <= last; i++) {
            if (area == which && i == rowAt[which]) {
                lifted = i;
                continue;
            }
            card(c, which, l.get(i), x0 + i * step, top);
        }
        if (lifted >= 0) card(c, which, l.get(lifted), x0 + lifted * step, top);
    }

    private void card(Canvas c, int which, Item it, float x, float y) {
        if (which == COMING) {
            comingCard(c, it, x, y);
            return;
        }
        boolean posters = which == RECS;
        float bw = posters ? POSTER_W : WIDE_W, bh = posters ? POSTER_H : WIDE_H, grow = growOf(which, it);
        float w = bw * grow, h = bh * grow, l = x - (w - bw) / 2f, t = y - (h - bh) / 2f;
        r.set(Ui.f(l), Ui.f(t), Ui.f(l + w), Ui.f(t + h));
        float rad = Ui.f(posters ? POSTER_RADIUS : WIDE_RADIUS);
        boolean pic = posters ? picture(c, it.picture, r, rad, bw, bh) : wide(c, it, r, rad, bw, bh);
        if (!pic) {
            fill.setColor(0xFF3A3A46);
            c.drawRoundRect(r, rad, rad, fill);
        }
        float k = grow, pad = Ui.f(18f) * k;
        if (posters) {
            if (!pic) {
                // No poster (yet): its name on the card.
                OkKey.text(c, it.nameFit, r.left + Ui.f(16f), r.bottom - Ui.f(24f), posterNameP);
            }
        } else if (which == RESUME) {
            resumeCard(c, it, r, rad, k);
        } else {
            gradient(c, wash, r, rad);
            gradient(c, wideFoot, r, rad);
            float base = r.bottom - Ui.f(26f) * k;
            if (which == LIVE) {
                // The channel's number in a violet chip, its name after it; the programme; next; how far through.
                float cy = r.top + Ui.f(30f) * k;
                float nw = numberP.measureText(it.number) + Ui.f(14f);
                r2.set(r.left + pad, cy - Ui.f(13f), r.left + pad + nw, cy + Ui.f(13f));
                if (!it.number.isEmpty()) {
                    fill.setColor(VIOLET);
                    c.drawRoundRect(r2, Ui.f(7f), Ui.f(7f), fill);
                    OkKey.text(c, it.number, r2.left + Ui.f(7f), Type.centred(numberP, cy), numberP);
                }
                float gx = it.number.isEmpty() ? r.left + pad : r2.right + Ui.f(10f);
                OkKey.text(c, it.genreFit, gx, Type.centred(wideGenreP, cy), wideGenreP);
                // LIVE in red at the top right.
                liveChip(c, r.right - pad, cy);
                OkKey.text(c, it.nameFit, r.left + pad, base - wideRightP.getTextSize() - Ui.f(8f), wideNameP);
                OkKey.text(c, it.nextFit, r.left + pad, base, wideRightP);
            } else {
                OkKey.text(c, it.nameFit, r.left + pad, base, wideNameP);
                OkKey.text(c, it.genreFit, r.left + pad, base - wideNameP.getTextSize() - Ui.f(4f), wideGenreP);
                if (!it.right.isEmpty()) {
                    OkKey.text(c, it.right, r.right - pad - wideRightP.measureText(it.right), base, wideRightP);
                }
            }
            if (it.progress >= 0f) {
                // The thin bar along the foot: how far it was watched, or how far through the programme is.
                float bx = r.left + rad * 0.6f, bxr = r.right - rad * 0.6f, by = r.bottom - Ui.f(3f);
                fill.setColor(TRACK);
                c.drawRect(bx, by, bxr, r.bottom, fill);
                fill.setColor(VIOLET);
                c.drawRect(bx, by, bx + (bxr - bx) * Math.min(1f, it.progress), r.bottom, fill);
            }
        }
        // Left of the rows' edge (passed by the remote): dimmed, as the spotlight's neighbours.
        if (l + bw < SPOT_X - 1f) {
            fill.setColor(0x9915151B);
            c.drawRoundRect(r, rad, rad, fill);
        }
        ring(c, which, it, r, rad);
    }

    /**
     * A Continue watching card, as the family's other app draws it: its backdrop darkened toward its foot left, a faint
     * light rim; at the foot left the title's logo (or its name in widely spaced capitals), and under it the play sign, a
     * short thin bar of how far it was watched (white on a dim track) and the time left in plain words.
     */
    private void resumeCard(Canvas c, Item it, RectF at, float rad, float k) {
        gradient(c, corner, at, rad);
        line.setStrokeWidth(Math.max(1f, Ui.f(1f)));
        line.setColor(0x2EFFFFFF);
        r2.set(at.left + 0.5f, at.top + 0.5f, at.right - 0.5f, at.bottom - 0.5f);
        c.drawRoundRect(r2, rad, rad, line);
        float x = at.left + Ui.f(22f) * k, cy = at.bottom - Ui.f(26f) * k;
        // The logo fitted in its box at its own shape (left and foot aligned), else the name in spaced capitals.
        float nameBase = cy - Ui.f(26f) * k;
        Bitmap logo = it.logo.isEmpty() ? null : Pics.get(it.logo, Ui.px(LOGO_W), Ui.px(LOGO_H), Pics.MARK, ready);
        if (logo != null && !logo.isRecycled() && logo.getWidth() > 0 && logo.getHeight() > 0) {
            float s = Math.min(Ui.f(LOGO_W) * k / logo.getWidth(), Ui.f(LOGO_H) * k / logo.getHeight());
            float lw = logo.getWidth() * s, lh = logo.getHeight() * s, foot = nameBase + Ui.f(4f);
            r2.set(x, foot - lh, x + lw, foot);
            c.drawBitmap(logo, null, r2, picP);
        } else {
            OkKey.text(c, it.nameFit, x, nameBase, spacedP);
        }
        // ▶, the bar, the time left.
        float icon = Ui.f(15f) * k;
        Icons07.draw(c, Icons07.PLAY, x + icon / 2f, cy, icon, Look07.L1);
        float bx = x + icon + Ui.f(12f), bw = Ui.f(64f), bh = Ui.f(4f);
        r2.set(bx, cy - bh / 2f, bx + bw, cy + bh / 2f);
        fill.setColor(0x47FFFFFF);
        c.drawRoundRect(r2, bh / 2f, bh / 2f, fill);
        if (it.progress > 0f) {
            r2.right = bx + Math.max(bh, bw * Math.min(1f, it.progress));
            fill.setColor(Look07.L1);
            c.drawRoundRect(r2, bh / 2f, bh / 2f, fill);
        }
        if (!it.right.isEmpty()) OkKey.text(c, it.right, bx + bw + Ui.f(12f), Type.centred(timeP, cy), timeP);
    }

    /**
     * A Coming up card: its panel's poster in the look chosen (ComingUpRow: drawn once a state, or as kept on the shelf
     * till it can be), grown as the others grow, the violet ring round it.
     */
    private final com.gathin.broadcast.MatchdayMotion matchLight = new com.gathin.broadcast.MatchdayMotion();
    private boolean settledPoster;

    private void comingCard(Canvas c, Item it, float x, float y) {
        float grow = growOf(COMING, it), w = COMING_W * grow, h = POSTER_H * grow, l = x - (w - COMING_W) / 2f, t = y - (h - POSTER_H) / 2f;
        r.set(Ui.f(l), Ui.f(t), Ui.f(l + w), Ui.f(t + h));
        float rad = Ui.f(COMING_RADIUS) * grow;
        Bitmap b = it.panel == null ? null : comingRow().bitmap(it.panel, BoardPrefs.comingUpLook(getContext()), Ui.f(1f) * COMING_K,
                false, System.currentTimeMillis());
        if (b == null || b.isRecycled()) {
            fill.setColor(0xFF3A3A46);
            c.drawRoundRect(r, rad, rad, fill);
        } else {
            // its bitmap has the ring's room round the poster (ComingUpRow.size): that room left outside the card
            float pad = com.gathin.broadcast.ComingUpArt.RING / com.gathin.broadcast.ComingUpArt.W * r.width();
            float padY = com.gathin.broadcast.ComingUpArt.RING / com.gathin.broadcast.ComingUpArt.H * r.height();
            if (com.gathin.broadcast.PosterTheme.active(BoardPrefs.comingUpLook(getContext()))) {
                float ht = b.getHeight() * (r.width() + 2 * pad) / b.getWidth();
                float mid = r.centerY();
                padY = pad;
                r.top = mid - ht / 2 + padY;
                r.bottom = mid + ht / 2 - padY;
            }
            r2.set(r.left - pad, r.top - padY, r.right + pad, r.bottom + padY);
            c.drawBitmap(b, null, r2, picP);
            if (settledPoster && it == current()) {
                String look = BoardPrefs.comingUpLook(getContext());
                if (com.gathin.broadcast.PosterTheme.active(look) && matchLight.draw(c,it.panel,look,
                        android.os.SystemClock.uptimeMillis(),r.left,r.top,r.width(),r.height(),getContext(),b,comingRow().pics)) postInvalidateOnAnimation();
            }
        }
        if (l + COMING_W < SPOT_X - 1f) {
            fill.setColor(0x9915151B);
            c.drawRoundRect(r, rad, rad, fill);
        }
        ring(c, COMING, it, r, rad);
    }

    /** Over Coming up's row at its right: what OK does on the card the remote is on (the OK key drawn as a key). */
    private void comingHint(Canvas c, float top) {
        if (!active || area != COMING) return;
        Item it = current();
        if (it == null || it.panel == null) return;
        com.gathin.broadcast.ComingUp.Panel p = it.panel;
        String hint = p.live ? "[OK]  Watch it on " + p.channel
                : ComingUpTv.isSet(getContext(), p) ? "[OK]  Take the reminder off" : "[OK]  Remind me before it starts";
        float gap = Ui.f(6f), hw = OkKey.width(hint, hintP, gap);
        OkKey.line(c, hint, Ui.f(SPOT_X + SPOT_W) - hw, Ui.f(top - LABEL_BELOW), hintP, gap, 0xFFFFFFFF, 0, 0xFF2B2546);
    }

    private final TextPaint hintP = Type.paint(15f, Type.MEDIUM, Look07.L3);

    /** Continue watching's logo box (design px). */
    static final float LOGO_W = 210f, LOGO_H = 46f;
    /** Its darkening, strongest at the foot left (a unit gradient across the card, moved per card). */
    private final LinearGradient corner = new LinearGradient(0, 1, 0.8f, 0.05f, new int[]{0xF00B0B10, 0x990B0B10, 0x000B0B10},
            new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
    private final TextPaint spacedP = spaced(), timeP = Type.paint(17f, Type.SEMIBOLD, Look07.L1);

    private static TextPaint spaced() {
        TextPaint p = Type.paint(17f, Type.SEMIBOLD, 0xF2FFFFFF);
        p.setLetterSpacing(0.34f);
        return p;
    }

    private final Paint liveP = Ui.fill(Look07.RED);
    private TextPaint liveWord;

    private void liveChip(Canvas c, float right, float cy) {
        if (liveWord == null) liveWord = Type.paint(12f, Type.EXTRABOLD, Look07.L1);
        float w = liveWord.measureText("LIVE") + Ui.f(14f);
        r2.set(right - w, cy - Ui.f(11f), right, cy + Ui.f(11f));
        c.drawRoundRect(r2, Ui.f(6f), Ui.f(6f), liveP);
        OkKey.text(c, "LIVE", r2.left + Ui.f(7f), Type.centred(liveWord, cy), liveWord);
    }

    /** The remote's card: the violet ring (and a soft outer line, no glow); the one going down has none. */
    private void ring(Canvas c, int which, Item it, RectF at, float rad) {
        if (!active || area != which || current() != it) return;
        float g = Ui.f(RING);
        line.setStrokeWidth(g);
        line.setColor(VIOLET);
        r2.set(at.left - g / 2f, at.top - g / 2f, at.right + g / 2f, at.bottom + g / 2f);
        c.drawRoundRect(r2, rad + g / 2f, rad + g / 2f, line);
        line.setStrokeWidth(Ui.f(2f));
        line.setColor(VIOLET_SOFT);
        float o = g + Ui.f(3f);
        r2.set(at.left - o, at.top - o, at.right + o, at.bottom + o);
        c.drawRoundRect(r2, rad + o, rad + o, line);
    }

    /** How much a card has grown: the remote's lifts to GROW, the one it left goes back (Light: none). */
    private float growOf(int which, Item it) {
        if (Motion.light() || !active) return 1f;
        Object k = it.key();
        float v = Math.max(0f, Math.min(1f, lift.value()));
        if (area == which && k == liftedKey && current() == it) return 1f + (GROW - 1f) * v;
        if (k == droppedKey && k != liftedKey) return 1f + (GROW - 1f) * (1f - v);
        return 1f;
    }

    /** A unit gradient stretched over a card, its corners rounded. */
    private void gradient(Canvas c, LinearGradient g, RectF at, float rad) {
        m.setScale(at.width(), at.height());
        m.postTranslate(at.left, at.top);
        g.setLocalMatrix(m);
        shade.setShader(g);
        c.drawRoundRect(at, rad, rad, shade);
        shade.setShader(null);
    }

    /**
     * A picture over at with its corners rounded: read by Pics at the size it is drawn (design w x h), cropped to fill;
     * false while it isn't in memory yet (it is asked for, and the card drawn again when it comes).
     */
    private boolean picture(Canvas c, String url, RectF at, float rad, float w, float h) {
        if (url == null || url.isEmpty()) return false;
        Bitmap b = Pics.get(url, Ui.px(w), Ui.px(h), Pics.CROP, ready);
        if (b == null || b.isRecycled()) return false;
        BitmapShader s = shaders.get(b);
        if (s == null) {
            s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shaders.put(b, s);
        }
        float k = Math.max(at.width() / b.getWidth(), at.height() / b.getHeight());
        m.setScale(k, k);
        m.postTranslate(at.left + (at.width() - b.getWidth() * k) / 2f, at.top + (at.height() - b.getHeight() * k) / 2f);
        s.setLocalMatrix(m);
        picP.setShader(s);
        c.drawRoundRect(at, rad, rad, picP);
        picP.setShader(null);
        return true;
    }

    /**
     * A wide card's picture: its landscape picture cropped to the card; or (posterSide: no landscape one) a dark ground
     * the card's shape with its poster at the right, whole and upright, the words over the rest.
     */
    private boolean wide(Canvas c, Item it, RectF at, float rad, float w, float h) {
        if (!it.posterSide) return picture(c, it.picture, at, rad, w, h);
        m.setScale(at.width(), at.height());
        m.postTranslate(at.left, at.top);
        posterGround.setLocalMatrix(m);
        shade.setShader(posterGround);
        c.drawRoundRect(at, rad, rad, shade);
        shade.setShader(null);
        float pw = at.height() * 2f / 3f;
        r2.set(at.right - pw, at.top, at.right, at.bottom);
        picture(c, it.picture, r2, rad, h * 2f / 3f, h);
        return true;
    }

    private final LinearGradient posterGround = new LinearGradient(0, 0, 1, 1, new int[]{0xFF2B2546, 0xFF1A1A24},
            null, Shader.TileMode.CLAMP);

    private void drawNote(Canvas c) {
        float cx = Ui.f(960f), cy = Ui.f(SPOT_Y + SPOT_H / 2f);
        OkKey.text(c, note, cx - noteHeadP.measureText(note) / 2f, cy - Ui.f(6f), noteHeadP);
        String why = Ui.fit(noteWhy, noteP, Ui.f(SPOT_W - 120f));
        OkKey.text(c, why, cx - noteP.measureText(why) / 2f, cy + Ui.f(34f), noteP);
    }

    /** The pictures' shaders let go (the page out of sight). */
    void forget() {
        shaders.clear();
        if (comingRow != null) comingRow.forget();
    }

    // ---- what the tests and previews look at --------------------------------------------------------------------------

    int spotAt() {
        return spotAt;
    }

    int rowAt(int which) {
        return rowAt[which];
    }

    /** Previews: the remote put on an area and a card, in place at once. */
    void previewFocus(int which, int i) {
        setAt(which, Math.max(0, Math.min(i, list(which).size() - 1)));
        area = which;
        if (which == SPOT) spotPos.jump(spotAt);
        else rowX[which].jump(slide(which, rowAt[which]));
        rise.jump(riseFor(area));
        Item it = current();
        liftedKey = it == null ? null : it.key();
        droppedKey = null;
        lift.jump(1f);
        invalidate();
    }

    /**
     * The ground and the panel under the page, their own view: the deep dark gradient over the screen, the panel's frame
     * and its graphite glass (a flat gradient and a 1 px highlight along its top), drawn once and never again as the
     * remote moves (nothing over it is translucent across the screen).
     */
    static final class Panel extends View {
        static final int FRAME = 0xFF1F1F27;
        private final Paint ground = new Paint(), frame = new Paint(Paint.ANTI_ALIAS_FLAG), glass = new Paint(Paint.ANTI_ALIAS_FLAG),
                edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int madeW = -1, madeH = -1;

        Panel(Context c) {
            super(c);
            frame.setColor(FRAME);
            edge.setStyle(Paint.Style.STROKE);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w != madeW || h != madeH) {
                madeW = w;
                madeH = h;
                ground.setShader(new LinearGradient(0, 0, w, h, new int[]{0xFF1E1B2B, 0xFF14141C, 0xFF0E1015},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                glass.setShader(new LinearGradient(0, Ui.f(PANEL_T), 0, Ui.f(PANEL_B), PANEL_TOP, PANEL_FOOT, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, w, h, ground);
            // The frame round the panel (the picture's outer rim), then the panel's glass.
            float o = Ui.f(20f);
            r.set(o, o, w - o, h - o);
            c.drawRoundRect(r, Ui.f(PANEL_RADIUS + 16f), Ui.f(PANEL_RADIUS + 16f), frame);
            r.set(Ui.f(PANEL_L), Ui.f(PANEL_T), Ui.f(PANEL_R), Ui.f(PANEL_B));
            c.drawRoundRect(r, Ui.f(PANEL_RADIUS), Ui.f(PANEL_RADIUS), glass);
            // The 1 px highlight: brighter along the top, faint round the rest.
            edge.setStrokeWidth(Math.max(1f, Ui.f(1f)));
            edge.setColor(0x14FFFFFF);
            c.drawRoundRect(r, Ui.f(PANEL_RADIUS), Ui.f(PANEL_RADIUS), edge);
            edge.setColor(0x1FFFFFFF);
            float in = Ui.f(PANEL_RADIUS);
            c.drawLine(r.left + in, r.top + 0.5f, r.right - in, r.top + 0.5f, edge);
            r.set(o, o, w - o, h - o);
            edge.setColor(0x0FFFFFFF);
            c.drawRoundRect(r, Ui.f(PANEL_RADIUS + 16f), Ui.f(PANEL_RADIUS + 16f), edge);
        }
    }
}
