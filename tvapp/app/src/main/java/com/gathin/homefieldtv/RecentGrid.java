package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.List;

/**
 * The live overlay's recently watched channels, compact since 4.22 (the family: "make sure the last 10 channels watched
 * are shown in tiles", and "make the information panel and recently watched channels not take up the screen as much"):
 * under the info card (InfoCard.STACK_Y), its title ("Recently Watched", and a little down arrow at the right for the
 * settings below), then the ten channels last watched on this TV, newest first, never the one playing (Library.recent:
 * a channel joins them once it has played 10 seconds), in one row of tiles 200 x 128 (12 apart, rounded 18) from x 48
 * that scrolls along with Left and Right when they don't all fit. The card and the row together are the bottom 40 % of
 * the screen.
 *
 * <p>Each tile: dark glass with a hairline; the channel's logo alone at its top (ChannelLook.bare: transparent, no box,
 * its initials where it has none); under it the family's name for the channel (18, semibold) and what is on it now
 * (17, quiet); how far through it is along the foot (4 px, inside the tile's corners). The remote's tile lifts toward
 * you (Lift07, to 1.05) with a 3 px white ring and a soft shadow.
 *
 * <pre>
 *   set(recent, at)       the channels (the first MAX of them), the remote on tile at
 *   key(code) / ok()      Left and Right along the row (scrolling it), stopping at its ends; Up and Down go to the
 *                         host (edge, with the middle of the remote's tile); OK: the host tunes to the channel
 *   focusNear(x)          the remote onto the tile on screen nearest design x (Up from the settings' pills)
 * </pre>
 *
 * Nothing is made a frame: kept paints, words cut from kept widths (TextFit), the channels' names kept from set(); the
 * row's scroll eases to keep the remote's tile in sight (drawn again only while it moves).
 */
final class RecentGrid extends View {
    static final float X = 48f, W = 1824f, GAP = 12f, TOP = 928f, CARD_W = 200f, CARD_H = 128f, RADIUS = 18f;
    static final int MAX = 10;
    /** The settings' pills' columns line up with these (PlayerBar), as the five columns did: the overlay's width in cols. */
    static final int COLS = 5;
    /** The line over the tiles: its middle; the words' left and right ends across the overlay (design px). */
    static final float HEAD_Y = 906f, TEXT_X = 56f, TEXT_R = 1864f;
    /**
     * In a tile (design px from its top left): the logo's room, the name's and the title's baselines, the progress line's
     * height along the foot, the words' side room.
     */
    static final float PAD = 14f, LOGO_TOP = 12f, LOGO_H = 52f, NAME_Y = 90f, TITLE_Y = 114f, LINE_H = 4f;
    /** The remote's tile: how much bigger, the white ring just outside its edge, its shadow (0 16 40 at 60 %). */
    static final float LIFT = 1.05f, RING = 3f;
    static final float[] SH_LIFT = {16f, 40f, 0f, 153f};
    /** The tile's glass and hairline. */
    static final int GLASS = 0xE0151821, EDGE = 0x1FFFFFFF;
    static final String HEAD = "Recently Watched",
            NO_GUIDE = "No programme information", NOTHING_NOW = "Nothing in the guide now";

    interface Host {
        void tune(Channel c);

        /** Up or Down off the row (Ui.UP, Ui.DOWN) from the tile whose middle is design x: true when the screen took it. */
        boolean edge(int dir, float x);
    }

    private final Host host;
    private final List<Channel> chans = new ArrayList<>(MAX);
    private final String[] names = new String[MAX];
    private int focus;
    /** The row's scroll (design px: how far along it the screen's left is), and where it eases to. */
    private float scroll, scrollTo;
    private final Lift07 lift = new Lift07();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), done = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevron = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint headP = Type.paint(20f, Type.BOLD, Look07.L1);
    private final TextPaint nameP = Type.paint(18f, Type.SEMIBOLD, Look07.L1), titleP = Type.paint(17f, Type.REGULAR, 0xB8FFFFFF);
    private final TextFit nameFit = new TextFit(nameP, 32), titleFit = new TextFit(titleP, 32);
    private final RectF box = new RectF(), cell = new RectF();
    private final Runnable redraw = this::invalidate;

    RecentGrid(Context c, Host host) {
        super(c);
        this.host = host;
        fill.setColor(GLASS);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(EDGE);
        track.setColor(0x38FFFFFF);
        done.setColor(Look07.L1);
        ring.setStyle(Paint.Style.STROKE);
        chevron.setStyle(Paint.Style.STROKE);
        chevron.setStrokeCap(Paint.Cap.ROUND);
        chevron.setStrokeJoin(Paint.Join.ROUND);
        Shadows.prepare(SH_LIFT, RADIUS);
    }

    /** The channels (the first MAX; the host leaves the one playing out), the remote on tile at. */
    void set(List<Channel> channels, int at) {
        chans.clear();
        if (channels != null) for (int i = 0; i < channels.size() && chans.size() < MAX; i++) chans.add(channels.get(i));
        for (int i = 0; i < MAX; i++) names[i] = i < chans.size() ? ChannelEdits.name(chans.get(i)) : "";
        int n = chans.size();
        focus = Math.max(0, Math.min(at, n - 1));
        scrollTo = scrollFor(focus, n, scrollTo);
        scroll = scrollTo;
        invalidate();
    }

    int count() {
        return chans.size();
    }

    int focus() {
        return focus;
    }

    /** Where the row is scrolled to (design px; tests). */
    float scrolled() {
        return scrollTo;
    }

    /** The channel on the remote's tile, null with none. */
    Channel focused() {
        return focus < chans.size() ? chans.get(focus) : null;
    }

    /** Pure: the middle of column col of cols across the overlay, each as wide as cols across 1824 with 14 between. */
    static float middle(int col, int cols) {
        float w = (W - (cols - 1) * 14f) / cols;
        return X + col * (w + 14f) + w / 2f;
    }

    /** Pure: the column of cols (as middle lays them) whose middle is nearest design x. */
    static int nearest(float x, int cols) {
        float w = (W - (cols - 1) * 14f) / cols;
        int k = Math.round((x - X - w / 2f) / (w + 14f));
        return Math.max(0, Math.min(cols - 1, k));
    }

    /** Pure: the row's whole length for n tiles (design px). */
    static float length(int n) {
        return n <= 0 ? 0f : n * CARD_W + (n - 1) * GAP;
    }

    /** Pure: the scroll that keeps tile k of n in sight (from was: moved only as far as it must, a tile's room kept). */
    static float scrollFor(int k, int n, float was) {
        float most = Math.max(0f, length(n) - W);
        if (most <= 0f) return 0f;
        float left = k * (CARD_W + GAP), right = left + CARD_W;
        float s = was;
        // A little of the next tile kept in sight either side, so it is plain there are more.
        float room = CARD_W * 0.4f;
        if (left - room < s) s = left - room;
        if (right + room > s + W) s = right + room - W;
        return Math.max(0f, Math.min(most, s));
    }

    /** Pure: tile k's left on screen (design px) at a scroll. */
    static float tileX(int k, float scroll) {
        return X + k * (CARD_W + GAP) - scroll;
    }

    /** The remote onto the tile on screen nearest design x (from the settings' first row, Up). */
    void focusNear(float x) {
        int n = chans.size();
        if (n == 0) return;
        int best = 0;
        float d = Float.MAX_VALUE;
        for (int k = 0; k < n; k++) {
            float m = tileX(k, scrollTo) + CARD_W / 2f;
            if (Math.abs(m - x) < d) {
                d = Math.abs(m - x);
                best = k;
            }
        }
        move(best);
    }

    boolean key(int code) {
        int n = chans.size();
        float mid = tileX(focus, scrollTo) + CARD_W / 2f;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (focus > 0) move(focus - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (focus + 1 < n) move(focus + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return host.edge(Ui.DOWN, mid);
            case KeyEvent.KEYCODE_DPAD_UP:
                return host.edge(Ui.UP, mid);
            default:
                return false;
        }
    }

    private void move(int to) {
        focus = to;
        scrollTo = scrollFor(to, chans.size(), scrollTo);
        invalidate();
    }

    void ok() {
        Channel c = focused();
        if (c != null) host.tune(c);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        boolean moving = lift.step(focused());
        // The scroll eased toward the remote's tile.
        if (Math.abs(scrollTo - scroll) > 0.5f) {
            scroll += (scrollTo - scroll) * 0.35f;
            moving = true;
        } else {
            scroll = scrollTo;
        }
        int n = chans.size();
        long now = System.currentTimeMillis();
        Library lib = Library.get(getContext());
        drawHead(c);
        c.save();
        // The row inside the overlay's width (a little room for the lifted tile's ring and shadow).
        c.clipRect(Ui.f(X - 24f), Ui.f(TOP - 24f), Ui.f(X + W + 24f), Ui.f(TOP + CARD_H + 24f));
        // The resting tiles first, then the lifted one over them (its shadow and ring over its neighbours').
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < n; k++) {
                boolean up = Math.abs(lift.of(chans.get(k))) > 0.001f;
                if (up != (pass == 1)) continue;
                float x = tileX(k, scroll);
                if (x + CARD_W < X - 40f || x > X + W + 40f) continue;
                drawTile(c, k, x, now, lib);
            }
        }
        c.restore();
        if (moving) postInvalidateOnAnimation();
    }

    /** "Recently Watched" at the left; a little down arrow at the right for the settings below. */
    private void drawHead(Canvas c) {
        c.drawText(HEAD, Ui.f(TEXT_X), Type.centred(headP, Ui.f(HEAD_Y)), headP);
        chevron.setColor(0xB3FFFFFF);
        chevron.setStrokeWidth(Math.max(1f, Ui.f(2.4f)));
        Ui.chevron(c, Ui.f(TEXT_R - 12f), Ui.f(HEAD_Y), Ui.f(7f), Ui.DOWN, chevron);
    }

    private void drawTile(Canvas c, int k, float dx, long now, Library lib) {
        Channel ch = chans.get(k);
        float w = Ui.f(CARD_W), h = Ui.f(CARD_H), rad = Ui.f(RADIUS);
        float x = Ui.f(dx), y = Ui.f(TOP);
        float up = Math.max(0f, lift.of(ch)), on = Math.min(1f, up);
        Guide.Schedule s = lib.schedule(ch.key);
        int i = s == null ? -1 : s.at(now);
        c.save();
        c.translate(x, y);
        float sc = 1f + (LIFT - 1f) * up;
        if (sc != 1f) c.scale(sc, sc, w / 2f, h / 2f);
        box.set(0, 0, w, h);
        if (on > 0.01f) Shadows.draw(c, box, rad, SH_LIFT, on);
        c.drawRoundRect(box, rad, rad, fill);
        float sw = Math.max(1f, Ui.f(1f));
        edge.setStrokeWidth(sw);
        c.drawRoundRect(sw / 2f, sw / 2f, w - sw / 2f, h - sw / 2f, rad, rad, edge);
        // The channel's logo alone, at the top (no box).
        cell.set(Ui.f(PAD), Ui.f(LOGO_TOP), w - Ui.f(PAD), Ui.f(LOGO_TOP + LOGO_H));
        ChannelLook.bare(c, cell, ch, redraw);
        // Its name and what is on it now under it, centred.
        float room = w - 2 * Ui.f(PAD);
        float nw = Math.min(nameFit.width(names[k]), room);
        nameFit.line(c, names[k], (w - nw) / 2f, Ui.f(NAME_Y), room);
        String title = i >= 0 ? s.title[i] : s == null ? NO_GUIDE : NOTHING_NOW;
        float tw = Math.min(titleFit.width(title), room);
        titleFit.line(c, title, (w - tw) / 2f, Ui.f(TITLE_Y), room);
        if (i >= 0 && com.gathin.homefieldtv.prefs.Look.progress) {
            // How far through, along the foot inside the tile's corners (the tile's shape cut to the line).
            float top = h - Ui.f(LINE_H), p = LiveText.progress(now, s.start[i], s.stop[i]);
            c.save();
            c.clipRect(0, top, w, h);
            c.drawRoundRect(box, rad, rad, track);
            c.clipRect(0, top, w * p, h);
            c.drawRoundRect(box, rad, rad, done);
            c.restore();
        }
        if (on > 0.01f) {
            // The remote's tile: a white ring just outside its edge.
            float rw = Ui.f(RING), o = rw / 2f;
            box.set(-o, -o, w + o, h + o);
            ring.setStrokeWidth(rw);
            ring.setColor(Palette.alpha(Look07.L1, Math.round(255 * on)));
            c.drawRoundRect(box, rad + o, rad + o, ring);
        }
        c.restore();
    }
}
