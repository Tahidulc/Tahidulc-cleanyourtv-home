package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.View;

import com.gathin.broadcast.OkKey;
import com.gathin.homefieldtv.engine.Exec;

/**
 * The scoreboard menu's pictures of what Left and Right choose (the family: "give me a preview for each scoreboard and
 * logo when scrolling through which one I want"): on Board style, My scoreboards, Logo look, Whitebrook Road style and
 * This channel's logo, the one chosen drawn big with the match on the channel (its clubs, score and clock), the one
 * before and the one after smaller and dimmed either side, sliding over as the remote steps (SLIDE_MS).
 *
 * <p>They are drawn by the board's and the cover's own drawing (Painter: BoardBug and CoverArt, never a copy of them),
 * off the main thread (Exec.work), into three bitmaps made once while the menu is up and drawn into again each step
 * (double-buffered: the three on the screen are never the three being drawn), so stepping never holds up the picture.
 * Drawing them on the screen allocates nothing.
 */
final class MenuPreviews {
    /** What is shown: nothing, the board's looks, My scoreboards, the logo's looks, the 54 styles, this channel's logo. */
    static final int NONE = 0, BOARD = 1, MINE = 2, LOGO = 3, STYLE = 4, HERE = 5,
            // the board mid-goal in each goal animation; the cover with each of its details (what is on it, the channel's
            // name, the picture's tag, its background)
            GOAL = 6, COVER_WHAT = 7, COVER_CHANNEL = 8, COVER_TAG = 9, COVER_GROUND = 10,
            // small screens, the board where it stands: the notifications' kind, place, size and look, the kick-off and
            // goal pop-ups' style, the card reveal's look
            NOTIFY = 11, PLACE = 12, SIZE = 13, NOTIFY_LOOK = 14, POPUP = 15, REVEAL = 16;
    /** The slide from one to the next, as the Coming up panels' focus. */
    static final long SLIDE_MS = 180L;
    /** How long the remote rests on a line before its previews are drawn (flicking through the lines makes nothing), and their popping out. */
    static final long SETTLE_MS = 140L, POP_MS = 170L;
    /** The bitmaps' size in design pixels (Ui.f): wide enough for the widest board at a readable height. */
    static final float W = 520f, H = 116f;
    /** The small screens' (16:9), for what is shown by where and how big it is on the picture. */
    static final float SCREEN_W = 400f, SCREEN_H = 225f;

    /** Pure: whether a kind is drawn as small screens (else as wide strips, a board or a cover in each). */
    static boolean screens(int kind) {
        return kind >= NOTIFY;
    }

    /** Draws the previews (BoardLayer: its board and cover drawing). */
    interface Painter {
        /**
         * Main thread: what kind shows now, taken for the worker (never touched again on the main thread); names[0..2]
         * filled with the one before, the one now and the one after. Null: nothing to show.
         */
        Object snapshot(int kind, String[] names);

        /** The worker's thread: the one step (-1, 0, 1) away from the one now drawn into c (cleared), w x h. */
        void paint(Canvas c, int w, int h, int kind, int step, Object snap);
    }

    /** Pure: what a menu line previews as it is stepped (NONE for the rest). */
    static int kindOf(int line) {
        switch (line) {
            case BoardMenu.M_LOOK: return BOARD;
            case BoardMenu.M_MINE: return MINE;
            case BoardMenu.M_LOGO_LOOK: return LOGO;
            case BoardMenu.M_LOGO_STYLE: return STYLE;
            case BoardMenu.M_LOGO_HERE: return HERE;
            case BoardMenu.M_GOAL: return GOAL;
            case BoardMenu.M_LOGO_WHAT: return COVER_WHAT;
            case BoardMenu.M_LOGO_CHANNEL: return COVER_CHANNEL;
            case BoardMenu.M_LOGO_TAG: return COVER_TAG;
            case BoardMenu.M_LOGO_GROUND: return COVER_GROUND;
            case BoardMenu.M_NOTIFY: return NOTIFY;
            case BoardMenu.M_NOTIFY_AT: return PLACE;
            case BoardMenu.M_NOTIFY_SIZE: return SIZE;
            case BoardMenu.M_NOTIFY_LOOK: return NOTIFY_LOOK;
            case BoardMenu.M_POPUPS: return POPUP;
            case BoardMenu.M_REVEAL: return REVEAL;
            default: return NONE;
        }
    }

    private final Painter painter;
    private final View view;
    /**
     * The three on the screen and the three drawn into, and their canvases, for each shape (0: the wide strips, 1: the
     * small screens), each made once per opening of the menu, the first time a line of its shape is rested on.
     */
    private final Bitmap[][] front = new Bitmap[2][], back = new Bitmap[2][];
    private final Canvas[][] backCanvas = new Canvas[2][], frontCanvas = new Canvas[2][];
    private int shownShape;
    /** The kind the remote has rested on (drawn for), a rest just ended (its previews pop out), and when they did. */
    private int settledKind = NONE;
    private boolean fresh;
    private long popAt;
    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable settle = this::settled;
    /** Bitmaps made so far (tests: stepping makes none). */
    int made;
    /** What is on the screen now and what was asked for last. */
    private int shownKind = NONE, wantKind = NONE;
    private String shownKey = "", flightKey = "";
    private final String[] shown = {"", "", ""}, fitted = {"", "", ""};
    private float fittedFor = -1f;
    /** A drawing on the worker now; what was asked while it was (the last only). */
    private boolean busy, dropped;
    /** Each opening of the menu its own: a drawing finishing after the menu closed is let go. */
    private int gen;
    private Object nextSnap;
    private String[] nextNames;
    private String nextKey;
    private int nextKind, nextDir;
    /** The step the remote made (-1 Left, 1 Right) and when the new ones came onto the screen. */
    private int slideDir;
    private long slideAt;
    private final Paint image = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG),
            dim = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final TextPaint nameP = Dark.text(19, Type.SEMIBOLD, 0xFFFFFFFF), sideP = Dark.text(15, Type.REGULAR, 0x99FFFFFF);
    private final RectF slot = new RectF();
    /** Read into while drawing (getFontMetrics() would make one a call). */
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final Runnable redo = this::redo;

    MenuPreviews(View view, Painter painter) {
        this.view = view;
        this.painter = painter;
        dim.setAlpha(110);
    }

    /**
     * The menu's line now (main thread, as the menu works its lines out again): its previews drawn when they changed,
     * dir the step the remote made (the slide's way). Allocates only when what is shown changes.
     */
    void want(int kind, int dir) {
        wantKind = kind;
        if (kind == NONE) {
            settledKind = NONE;
            h.removeCallbacks(settle);
            return;
        }
        if (kind != settledKind) {
            // only just come onto this line: drawn once the remote rests there
            h.removeCallbacks(settle);
            h.postDelayed(settle, SETTLE_MS);
            return;
        }
        String[] names = new String[3];
        Object snap = painter.snapshot(kind, names);
        if (snap == null) {
            wantKind = NONE;
            return;
        }
        for (int i = 0; i < 3; i++) if (names[i] == null) names[i] = "";
        String key = kind + "|" + names[0] + "|" + names[1] + "|" + names[2];
        if (busy) {
            if (key.equals(flightKey)) {
                nextSnap = null;
                return;
            }
            nextSnap = snap;
            nextNames = names;
            nextKey = key;
            nextKind = kind;
            nextDir = dir;
            return;
        }
        if (key.equals(shownKey)) {
            // back on a line whose previews are still there: out again at once
            if (fresh) popOut();
            return;
        }
        start(snap, names, key, kind, dir);
    }

    /** The remote has rested on its line: its previews drawn now. */
    private void settled() {
        if (wantKind == NONE) return;
        settledKind = wantKind;
        fresh = true;
        want(wantKind, 0);
    }

    private void popOut() {
        fresh = false;
        popAt = SystemClock.uptimeMillis();
        view.invalidate();
    }

    /** How far the previews have popped out for the line rested on (0 to 1, eased). */
    float popped() {
        float p = Math.min(1f, Math.max(0f, (SystemClock.uptimeMillis() - popAt) / (float) POP_MS));
        return 1f - (1f - p) * (1f - p) * (1f - p);
    }

    /** Whether what is shown is small screens (taller than the strips). */
    boolean screensShown() {
        return shownShape == 1;
    }

    /** A picture they draw came in (a channel's logo read): drawn again. */
    void again() {
        Exec.main(redo);
    }

    private void redo() {
        if (dropped || wantKind == NONE) return;
        shownKey = "";
        want(wantKind, 0);
    }

    private void start(Object snap, String[] names, String key, int kind, int dir) {
        int shape = screens(kind) ? 1 : 0;
        if (front[shape] == null) {
            int w = Math.max(8, Ui.px(shape == 1 ? SCREEN_W : W)), h = Math.max(8, Ui.px(shape == 1 ? SCREEN_H : H));
            front[shape] = new Bitmap[3];
            back[shape] = new Bitmap[3];
            frontCanvas[shape] = new Canvas[3];
            backCanvas[shape] = new Canvas[3];
            for (int i = 0; i < 3; i++) {
                front[shape][i] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                back[shape][i] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                frontCanvas[shape][i] = new Canvas(front[shape][i]);
                backCanvas[shape][i] = new Canvas(back[shape][i]);
                made += 2;
            }
        }
        dropped = false;
        busy = true;
        flightKey = key;
        Bitmap[] into = back[shape];
        Canvas[] on = backCanvas[shape];
        int g = gen;
        Exec.work(() -> {
            int w = into[0].getWidth(), h = into[0].getHeight();
            for (int i = 0; i < 3; i++) {
                into[i].eraseColor(0);
                // (a line with one thing to show, or two: the empty ones not drawn)
                if (i != 1 && names[i].isEmpty()) continue;
                try {
                    painter.paint(on[i], w, h, kind, i - 1, snap);
                } catch (RuntimeException e) {
                    // one that can't be drawn stays empty; the menu carries on
                    Exec.trouble(e);
                }
            }
            Exec.main(() -> done(g, key, names, kind, dir));
        });
    }

    private void done(int g, String key, String[] names, int kind, int dir) {
        if (g != gen) return;
        busy = false;
        int shape = screens(kind) ? 1 : 0;
        if (dropped || front[shape] == null) return;
        Bitmap[] b = front[shape];
        front[shape] = back[shape];
        back[shape] = b;
        Canvas[] cv = frontCanvas[shape];
        frontCanvas[shape] = backCanvas[shape];
        backCanvas[shape] = cv;
        if (fresh || kind != shownKind) popOut();
        shownShape = shape;
        shownKey = key;
        shownKind = kind;
        System.arraycopy(names, 0, shown, 0, 3);
        fittedFor = -1f;
        slideDir = Integer.signum(dir);
        slideAt = SystemClock.uptimeMillis();
        view.invalidate();
        Object s = nextSnap;
        nextSnap = null;
        if (s != null && !nextKey.equals(shownKey)) start(s, nextNames, nextKey, nextKind, nextDir);
    }

    /** The menu closed: nothing shown, the bitmaps let go (made again when it opens). */
    void drop() {
        dropped = true;
        gen++;
        busy = false;
        wantKind = shownKind = settledKind = NONE;
        h.removeCallbacks(settle);
        shownKey = "";
        nextSnap = null;
        for (int i = 0; i < 2; i++) {
            front[i] = back[i] = null;
            frontCanvas[i] = backCanvas[i] = null;
        }
    }

    /** Whether there is something to draw for the line the remote is on (and has rested on). */
    boolean showing() {
        return wantKind != NONE && shownKind == wantKind && settledKind == wantKind && front[shownShape] != null;
    }

    /** Tests: what is shown (NONE before the first drawing), the one chosen's name, the bitmaps on the screen. */
    int shownKind() {
        return shownKind;
    }

    String name(int step) {
        return shown[step + 1];
    }

    Bitmap bitmap(int step) {
        return front[shownShape] == null ? null : front[shownShape][step + 1];
    }

    /**
     * The three in area (its middle the one chosen, its name under it; the ones either side smaller and dimmed). True
     * while they slide (drawn again on the next frame). No allocation.
     */
    boolean draw(Canvas c, RectF area) {
        if (!showing()) return false;
        Bitmap[] front = this.front[shownShape];
        Bitmap mid = front[1];
        // one thing to show (nothing either side): it alone, as big as fits
        boolean one = shown[0].isEmpty() && shown[2].isEmpty();
        float nameH = nameP.getFontSpacing() + Ui.f(6);
        float room = area.height() - nameH - Ui.f(8);
        float side = 0.6f, gap = Ui.f(18);
        // the middle one and both sides (at 0.6) fit across: bw * (1 + 2 * 0.6) + 2 gaps
        float k = Math.min(1f, Math.min(room / mid.getHeight(), one ? area.width() / mid.getWidth()
                : (area.width() - 2 * gap) / ((1f + 2 * side) * mid.getWidth())));
        float bw = mid.getWidth() * k, bh = mid.getHeight() * k;
        float sw = bw * side;
        if (fittedFor != area.width()) {
            fittedFor = area.width();
            fitted[1] = Ui.fit(shown[1], nameP, one ? area.width() : bw + gap);
            float sideRoom = Math.max(Ui.f(40), (area.width() - bw) / 2f - gap);
            fitted[0] = Ui.fit("‹  " + shown[0], sideP, sideRoom);
            fitted[2] = Ui.fit(shown[2] + "  ›", sideP, sideRoom);
        }
        long t = SystemClock.uptimeMillis() - slideAt;
        float p = Math.min(1f, Math.max(0f, t / (float) SLIDE_MS)), ease = 1f - (1f - p) * (1f - p) * (1f - p);
        float shift = (1f - ease) * slideDir * (bw / 2f + gap + sw / 2f);
        float cx = area.centerX() + shift, top = area.top + Math.max(Ui.f(4), (area.height() - bh - nameH) / 2f), cy = top + bh / 2f;
        int saved = c.save();
        c.clipRect(area);
        // the ones either side, smaller and dimmed, their names under them
        float sx = bw / 2f + gap + sw / 2f;
        for (int s = -1; s <= 1; s += 2) {
            if (shown[s + 1].isEmpty()) continue;
            float x = cx + s * sx;
            slot.set(x - sw / 2f, cy - bh * side / 2f, x + sw / 2f, cy + bh * side / 2f);
            c.drawBitmap(front[s + 1], null, slot, dim);
            String n = fitted[s + 1];
            float nx = s < 0 ? Math.max(area.left + Ui.f(6), slot.left) : Math.min(area.right - Ui.f(6) - sideP.measureText(n), slot.right - sideP.measureText(n));
            sideP.getFontMetrics(fm);
            OkKey.text(c, n, nx, slot.bottom + Ui.f(6) - fm.top, sideP);
        }
        slot.set(cx - bw / 2f, top, cx + bw / 2f, top + bh);
        c.drawBitmap(mid, null, slot, image);
        String n = fitted[1];
        nameP.getFontMetrics(fm);
        c.drawText(n, cx - nameP.measureText(n) / 2f, slot.bottom + Ui.f(6) - fm.top, nameP);
        c.restoreToCount(saved);
        return p < 1f;
    }
}
