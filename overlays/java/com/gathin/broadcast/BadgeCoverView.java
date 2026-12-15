package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.ScaleGestureDetector;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

/**
 * The family's logo cover over a channel's own logo (HomefieldBadge), in Homefield TV's player and the phone's, where it
 * was lined up for that channel (CoverSpots: one place for all its versions, as shares of the video frame: CoverSpot),
 * mapped through where the video frame really is on the screen (the picture's own view: Fit, Zoom, stretched, any
 * resolution, the phone upright or sideways). A see-through view over the picture, the whole screen's size, that draws
 * only when something changes: the picture's colours read again, the picture moved, or while it is being lined up.
 *
 * <p>No box: its ground is the picture itself going on where the logo was. A few times a second while it shows
 * (CoverFill.Chooser.EVERY_MS, never per frame) the picture just round the cover is copied tiny from the video's own
 * surface (PixelCopy of the SurfaceView into CoverFill.COPY_W x COPY_H, or the TextureView's picture), on a thread of its
 * own, and filled inward from its thin outer ring alone (CoverFill: what is inside the ring, the channel's logo, is never
 * read); the ground fades to each new fill over FADE_MS (at once in the Light motion tier), and only when it changed
 * enough to see. When the picture can't be copied, copies slowly or copies black (a protected picture), the ground is
 * frosted glass tinted from the last good reading (else neutral) instead, so the logo is hidden whatever happens
 * (CoverFill.Chooser decides; the way chosen is logged once under HFCover). Nothing is read while it is hidden, the
 * app is away (its window not shown), or the app has something of its own over the picture (Host.paused: the TV's
 * scoreboard menu). Shown only while the channel plays and nothing covers the picture (Host.shows), the cover is on for
 * the channel and Settings' "Logo covers" is on.
 *
 * <p>Lining up (align()): the cover at half strength with a thin amber outline. On the TV the arrows move it (small
 * steps, faster held); OK turns them to sizing (Left and Right narrower and wider, Up and Down taller and shorter),
 * Channel up and down make the whole cover larger and smaller at any time; OK again keeps it, Back puts it back as it
 * was. On the phone: drag to move, pinch to size (wider apart across makes it wider, up and down taller), Done keeps
 * it, Cancel or Back puts it back.
 */
public final class BadgeCoverView extends View {
    /** What the app tells the cover. */
    public interface Host {
        /** The view the whole video frame is drawn in (its SurfaceView or TextureView), or null. */
        View picture();

        /** The video's own size in pixels {width, height}: {0, 0} while not known. */
        int[] videoPixels();

        /** Whether the channel plays with nothing over the picture where the cover is (else it hides). */
        boolean shows();

        /** The playlist's name of the version playing (its quality tag and second line), or null. */
        String channelName();

        /** The channel's own key, for a channel whose name says nothing. */
        String channelKey();

        /** The Light motion tier (or the phone's Remove animations): no fade between colours. */
        boolean light();

        /**
         * A live match is on the channel now, as its picture has it (kick-off to full time, half time, extra time and
         * penalties too, the channel's delay honoured): with "only during matches" on, the cover shows only then.
         */
        default boolean matchOn() {
            return true;
        }

        /** Something of the app's own is over the picture (the TV's scoreboard menu): the cover stays as read, nothing read. */
        default boolean paused() {
            return false;
        }
    }

    static final String TAG = "HFCover";

    static final long LOOK_MS = 1000L, FADE_MS = 150L, SETTLE_MS = 300L, SHOW_MS = 300L;
    public static final int MOVE = 0, SIZE = 1;
    /** A step of the arrows, as a share of the frame's width (about 4 px on a 1080p screen); sizing's, a factor. */
    static final float STEP = 0.002f, SIZE_STEP = 0.015f, SCALE_STEP = 0.04f;
    /** The whole picture's copy when it is a TextureView (it can't copy a part of itself). */
    static final int WHOLE_W = 192, WHOLE_H = 108;
    private static final int CELLS = CoverFill.GW * CoverFill.GH;

    private static HandlerThread thread;
    private static Handler worker;

    private final Host host;
    private final HomefieldBadge badge;
    private final Handler main = new Handler(android.os.Looper.getMainLooper());
    private final RectF frame = new RectF(), box = new RectF(), outline = new RectF(), doneBox = new RectF(),
            cancelBox = new RectF(), hintBox = new RectF();
    private final int[] at = new int[2], mine = new int[2];
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), hint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics fm = new Paint.FontMetrics();

    // The ground: what it fades to (to) and from (from, the glass's share with each), what shows mid-fade (shown), the
    // glass as a fill of one tint, and the last reading (fresh: filled on the worker, landed on the main thread).
    private final int[] from = new int[CELLS], to = new int[CELLS], shown = new int[CELLS], tint = new int[CELLS],
            fresh = new int[CELLS];
    private float glassFrom = 1f, glassTo = 1f;
    private boolean fading;
    private long fadeAt;
    /** The frosted glass's tint: the last good reading's, else neutral. */
    private int lastTint = HomefieldBadge.NEUTRAL;
    private final CoverFill.Chooser chooser = new CoverFill.Chooser();
    private int logged = -1;
    private String via = "";

    // The copy: its bitmaps and the region (shares of the frame) it was asked for, read on the worker (CoverFill).
    private final CoverFill fill = new CoverFill();
    private final Bitmap region = Bitmap.createBitmap(CoverFill.COPY_W, CoverFill.COPY_H, Bitmap.Config.ARGB_8888);
    private Bitmap whole;
    private final int[] pixels = new int[Math.max(CoverFill.COPY_W * CoverFill.COPY_H, WHOLE_W * WHOLE_H)];
    private final float[] job = new float[8];
    private final Rect src = new Rect();
    private volatile boolean busy, freshOk, freshBlack;
    private volatile int freshAverage;
    private volatile long askedAt, took;
    /** The channel's turn (a reading asked for on the one before is let go), and the turn a reading was asked on. */
    private int turn;
    private volatile int askedTurn;
    /** Readings asked for (tests), and whether one is waiting or being made. */
    int asks;
    private boolean queued, windowShown = true;

    private boolean started, showing, aligning, touch;
    private int mode = MOVE;
    private String id = "";
    private CoverSpot spot, before;
    private String moveWords = "Logo cover  ·  Arrows move it  ·  OK: size  ·  Back: cancel",
            sizeWords = "Logo cover  ·  Arrows size it  ·  CH +/−: bigger, smaller  ·  OK: done  ·  Back: cancel",
            touchWords = "Drag to move  ·  pinch to size", doneWord = "Done", cancelWord = "Cancel";

    // The phone's touch while lining up.
    private final ScaleGestureDetector pinch;
    private float lastX, lastY, downX, downY;
    private boolean dragged;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            main.postDelayed(this, LOOK_MS);
        }
    };
    private final Runnable sampleNow = () -> {
        queued = false;
        sample();
    };
    private final Runnable landed = this::landed;
    private final View.OnLayoutChangeListener moved = (v, l, t, r, b, ol, ot, or, ob) -> invalidate();
    private View watched;

    public BadgeCoverView(Context c, Host host, Typeface semibold, Typeface medium, Typeface regular) {
        super(c);
        this.host = host;
        badge = new HomefieldBadge(semibold, medium, regular);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(HomefieldBadge.AMBER);
        hint.setTypeface(semibold);
        setWillNotDraw(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
        java.util.Arrays.fill(to, HomefieldBadge.NEUTRAL);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                pinched(d);
                return true;
            }
        });
    }

    /** The lining up's words (the phone's from its strings); null keeps one. */
    public void words(String move, String size, String touchHint, String done, String cancel) {
        if (move != null) moveWords = move;
        if (size != null) sizeWords = size;
        if (touchHint != null) touchWords = touchHint;
        if (done != null) doneWord = done;
        if (cancel != null) cancelWord = cancel;
    }

    /** Lined up by touch (the phone: drag, pinch, Done and Cancel) rather than the remote. */
    public void touch(boolean on) {
        touch = on;
    }

    public HomefieldBadge badge() {
        return badge;
    }

    // ---- shown and hidden -----------------------------------------------------------------------------------------

    /** The player is on screen: the cover follows the channel from now. */
    public void start() {
        if (started) return;
        started = true;
        main.removeCallbacks(tick);
        main.post(tick);
    }

    /** The player is away: hidden, nothing read, any lining up let go. */
    public void stop() {
        if (aligning) cancel();
        started = false;
        main.removeCallbacks(tick);
        halt();
        watch(null);
        show(false);
    }

    /**
     * Something changed (the channel, a panel, the picture's shape, Settings): the channel's cover read again, shown or
     * hidden. Cheap: the app may call it often.
     */
    public void refresh() {
        if (!started) {
            show(false);
            return;
        }
        String name = host.channelName();
        String now = CoverSpots.id(name, host.channelKey());
        if (!now.equals(id)) {
            if (aligning) cancel();
            id = now;
            spot = CoverSpots.get(getContext(), id);
            fresh();
        }
        badge.words(name);
        watch(host.picture());
        boolean matchesOnly = CoverSpots.matchesOnly(getContext());
        boolean want = CoverSpots.wanted(aligning, spot != null, CoverSpots.on(getContext()), host.shows(), matchesOnly,
                !matchesOnly || host.matchOn());
        // Only during matches: in and out over SHOW_MS as the match comes and goes (at once for the rest, a panel over
        // the picture, and in the Light tier).
        boolean matchTurn = matchesOnly && !aligning && spot != null && CoverSpots.on(getContext()) && host.shows();
        show(want, matchTurn && !host.light());
        if (showing) invalidate();
        if (reading()) kick();
        else halt();
    }

    /** A new channel: the neutral glass until its picture is read, read afresh. */
    private void fresh() {
        halt();
        turn++;
        chooser.reset();
        logged = -1;
        lastTint = HomefieldBadge.NEUTRAL;
        fading = false;
        java.util.Arrays.fill(to, HomefieldBadge.NEUTRAL);
        glassTo = 1f;
        badge.neutral();
    }

    private void show(boolean on) {
        show(on, false);
    }

    /** Shown or hidden, faded over SHOW_MS or at once; nothing read from the moment it starts going. */
    private void show(boolean on, boolean fade) {
        if (on == showing) return;
        showing = on;
        animate().cancel();
        if (!on) halt();
        if (!fade) {
            setAlpha(1f);
            setVisibility(on ? VISIBLE : GONE);
            return;
        }
        if (on) {
            if (getVisibility() != VISIBLE) setAlpha(0f);
            setVisibility(VISIBLE);
            animate().alpha(1f).setDuration(SHOW_MS);
        } else {
            animate().alpha(0f).setDuration(SHOW_MS).withEndAction(() -> {
                if (!showing) setVisibility(GONE);
                setAlpha(1f);
            });
        }
    }

    /** Whether the picture is read now: the cover up, the app in front with nothing of its own over it, worth reading. */
    private boolean reading() {
        return started && showing && windowShown && spot != null && !host.paused() && !chooser.stopped();
    }

    /** A reading asked for now, unless one is waiting or being made. */
    private void kick() {
        if (!queued && !busy) queue(0L);
    }

    private void queue(long ms) {
        main.removeCallbacks(sampleNow);
        queued = ms >= 0L;
        if (queued) main.postDelayed(sampleNow, ms);
    }

    /** No more readings for now (one being made lands and is let be). */
    private void halt() {
        main.removeCallbacks(sampleNow);
        queued = false;
    }

    /** Tests: whether a reading is waiting or being made. */
    boolean sampling() {
        return queued || busy;
    }

    private void watch(View v) {
        if (v == watched) return;
        if (watched != null) watched.removeOnLayoutChangeListener(moved);
        watched = v;
        if (v != null) v.addOnLayoutChangeListener(moved);
    }

    public boolean showing() {
        return showing;
    }

    /** The channel's cover's place now (null: none), and the identity its versions share. */
    public CoverSpot spot() {
        return spot;
    }

    public String id() {
        return id;
    }

    // ---- lining up ------------------------------------------------------------------------------------------------

    public boolean aligning() {
        return aligning;
    }

    public int mode() {
        return mode;
    }

    /** Logo cover: on for this channel (where it was, else at the start) and being lined up. */
    public void align() {
        if (!started) start();
        refresh();
        if (id.isEmpty()) return;
        before = spot;
        if (spot == null) spot = CoverSpot.START;
        aligning = true;
        mode = MOVE;
        show(true);
        if (reading()) kick();
        invalidate();
    }

    /** Remove logo cover: off for this channel and all its versions. */
    public void remove() {
        if (aligning) cancel();
        refresh();
        CoverSpots.remove(getContext(), id);
        spot = null;
        refresh();
    }

    /** OK while lining up: moving turns to sizing, sizing keeps it. */
    public void ok() {
        if (!aligning) return;
        if (mode == MOVE) {
            mode = SIZE;
            invalidate();
        } else {
            done();
        }
    }

    /** Kept where it is now. */
    public void done() {
        if (!aligning) return;
        aligning = false;
        CoverSpots.put(getContext(), id, spot);
        before = null;
        refresh();
        invalidate();
    }

    /** Put back as it was (none, when it was just turned on). */
    public void cancel() {
        if (!aligning) return;
        aligning = false;
        spot = before;
        before = null;
        refresh();
        invalidate();
    }

    /** Back: true when it let the lining up go. */
    public boolean back() {
        if (!aligning) return false;
        cancel();
        return true;
    }

    /** The remote while lining up: every key but the volume's is the cover's. */
    public boolean key(int code, KeyEvent e) {
        if (!aligning) return false;
        int repeat = e == null ? 0 : e.getRepeatCount();
        float fast = Math.min(8f, 1f + repeat / 3f);
        float aspect = frame.height() > 0f ? frame.width() / frame.height() : 16f / 9f;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: {
                int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                if (mode == MOVE) set(spot.moved(dir * STEP * fast, 0f));
                else set(spot.sized(1f + dir * SIZE_STEP * fast, 1f));
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int dir = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
                if (mode == MOVE) set(spot.moved(0f, dir * STEP * fast * aspect));
                else set(spot.sized(1f, 1f - dir * SIZE_STEP * fast));
                return true;
            }
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PLUS:
            case KeyEvent.KEYCODE_NUMPAD_ADD:
                set(spot.sized(1f + SCALE_STEP, 1f + SCALE_STEP));
                return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_MINUS:
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT:
                set(spot.sized(1f / (1f + SCALE_STEP), 1f / (1f + SCALE_STEP)));
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (repeat == 0) ok();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                cancel();
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
                return false;
            default:
                return true;
        }
    }

    private void set(CoverSpot s) {
        if (s == null || s.equals(spot)) return;
        spot = s;
        invalidate();
        // The picture round its new place, once it has stopped moving.
        if (reading()) queue(SETTLE_MS);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!aligning || !touch) return false;
        pinch.onTouchEvent(e);
        float slop = 8f * getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                dragged = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() == 1 && !pinch.isInProgress() && frame.width() > 0f && frame.height() > 0f) {
                    float x = e.getX(), y = e.getY();
                    if (Math.abs(x - downX) > slop || Math.abs(y - downY) > slop) dragged = true;
                    if (dragged) set(spot.moved((x - lastX) / frame.width(), (y - lastY) / frame.height()));
                    lastX = x;
                    lastY = y;
                } else {
                    dragged = true;
                }
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                // The finger left on the screen carries on from where it is (no jump).
                int up = e.getActionIndex(), keep = up == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                break;
            }
            case MotionEvent.ACTION_UP:
                if (!dragged) {
                    performClick();
                    if (doneBox.contains(e.getX(), e.getY())) done();
                    else if (cancelBox.contains(e.getX(), e.getY())) cancel();
                }
                break;
            default:
                break;
        }
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    private void pinched(ScaleGestureDetector d) {
        float least = 40f * getResources().getDisplayMetrics().density, f = d.getScaleFactor();
        float kx = d.getPreviousSpanX() > least ? d.getCurrentSpanX() / d.getPreviousSpanX() : f;
        float ky = d.getPreviousSpanY() > least ? d.getCurrentSpanY() / d.getPreviousSpanY() : f;
        set(spot.sized(Math.max(0.8f, Math.min(1.25f, kx)), Math.max(0.8f, Math.min(1.25f, ky))));
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** Where the whole video frame is drawn, in this view's pixels, into out; false when the picture isn't up. */
    boolean frame(RectF out) {
        View p = host.picture();
        if (p == null || p.getWidth() <= 0 || p.getHeight() <= 0 || p.getVisibility() != VISIBLE) return false;
        p.getLocationInWindow(at);
        getLocationInWindow(mine);
        out.set(at[0] - mine[0], at[1] - mine[1], at[0] - mine[0] + p.getWidth(), at[1] - mine[1] + p.getHeight());
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        // Drawn while it shows, and while it fades out (only during matches).
        if (spot == null || getVisibility() != VISIBLE || !frame(frame)) return;
        spot.place(frame.left, frame.top, frame.width(), frame.height(), box);
        badge.unit(frame.height() / 1080f);
        if (fading) {
            float t = CoverFill.fade(SystemClock.uptimeMillis(), fadeAt, FADE_MS);
            CoverFill.mix(from, to, t, shown, CELLS);
            badge.fill(shown);
            badge.glass(glassFrom + (glassTo - glassFrom) * t);
            if (t >= 1f) fading = false;
            else postInvalidateOnAnimation();
        }
        badge.draw(c, box, aligning ? 0.5f : 1f);
        if (aligning) lineUp(c);
    }

    /** The amber outline, and what the keys or fingers do. */
    private void lineUp(Canvas c) {
        float d = getResources().getDisplayMetrics().density, unit = Math.max(getHeight() / 1080f, d * 0.75f);
        edge.setStrokeWidth(Math.max(1.5f, 2f * unit));
        HomefieldBadge.extent(box, frame.height() / 1080f, outline);
        c.drawRect(outline, edge);
        hint.setTextSize(Math.max(13f * d, 24f * unit));
        hint.getFontMetrics(fm);
        String words = touch ? touchWords : mode == MOVE ? moveWords : sizeWords;
        float tw = hint.measureText(words), pad = hint.getTextSize() * 0.8f, lineH = fm.descent - fm.ascent;
        float cx = getWidth() / 2f, y = getHeight() * (touch ? 0.70f : 0.86f);
        hintBox.set(cx - tw / 2f - pad, y - lineH / 2f - pad * 0.6f, cx + tw / 2f + pad, y + lineH / 2f + pad * 0.6f);
        ground.setColor(0xD90B0C10);
        float rr = hintBox.height() / 2f;
        c.drawRoundRect(hintBox, rr, rr, ground);
        hint.setColor(0xFFF2F2F2);
        OkKey.text(c, words, cx - tw / 2f, y - (fm.ascent + fm.descent) / 2f, hint);
        if (!touch) return;
        // Cancel and Done under it, Done in amber.
        float bw = Math.max(hint.measureText(cancelWord), hint.measureText(doneWord)) + pad * 3f, bh = lineH + pad * 1.6f;
        float top = hintBox.bottom + pad * 1.2f, gap = pad;
        cancelBox.set(cx - gap / 2f - bw, top, cx - gap / 2f, top + bh);
        doneBox.set(cx + gap / 2f, top, cx + gap / 2f + bw, top + bh);
        c.drawRoundRect(cancelBox, bh / 2f, bh / 2f, ground);
        ground.setColor(HomefieldBadge.AMBER);
        c.drawRoundRect(doneBox, bh / 2f, bh / 2f, ground);
        float base = top + bh / 2f - (fm.ascent + fm.descent) / 2f;
        c.drawText(cancelWord, cancelBox.centerX() - hint.measureText(cancelWord) / 2f, base, hint);
        hint.setColor(HomefieldBadge.INK);
        c.drawText(doneWord, doneBox.centerX() - hint.measureText(doneWord) / 2f, base, hint);
    }

    // ---- the picture round the logo -------------------------------------------------------------------------------

    /**
     * A tiny copy of the picture round the cover asked for (main thread; filled on the worker): the region is the cover's
     * ground (the box and HomefieldBadge.REACH round it) and CoverFill.RING cells further all round, as shares of the frame.
     */
    void sample() {
        if (!reading() || busy) return;
        View p = host.picture();
        int[] vp = host.videoPixels();
        CoverSpot s = spot;
        // The ground's reach is a 1080p picture's pixels: a share of the frame's height, across by its shape.
        float aspect = vp != null && vp[0] > 0 && vp[1] > 0 ? vp[0] / (float) vp[1] : frame.height() > 0 ? frame.width() / frame.height() : 16f / 9f;
        float ry = HomefieldBadge.REACH / 1080f, rx = ry / aspect;
        float ix0 = s.left - rx, ix1 = s.left + s.width + rx, iy0 = s.top - ry, iy1 = s.top + s.height + ry;
        float gx = (ix1 - ix0) * CoverFill.RING / CoverFill.GW, gy = (iy1 - iy0) * CoverFill.RING / CoverFill.GH;
        float wx0 = ix0 - gx, wx1 = ix1 + gx, wy0 = iy0 - gy, wy1 = iy1 + gy;
        asks++;
        askedTurn = turn;
        askedAt = SystemClock.uptimeMillis();
        if (p instanceof SurfaceView && vp != null && vp[0] > 0 && vp[1] > 0) {
            SurfaceView sv = (SurfaceView) p;
            via = "PixelCopy of the SurfaceView";
            if (sv.getHolder().getSurface() == null || !sv.getHolder().getSurface().isValid()) {
                failed();
                return;
            }
            // The region on the picture only (rounded to whole pixels); a side past its edge is made from the one across.
            src.set(Math.round(clamp01(wx0) * vp[0]), Math.round(clamp01(wy0) * vp[1]), Math.round(clamp01(wx1) * vp[0]),
                    Math.round(clamp01(wy1) * vp[1]));
            if (src.width() < 1 || src.height() < 1) {
                failed();
                return;
            }
            job(src.left / (float) vp[0], src.top / (float) vp[1], src.right / (float) vp[0], src.bottom / (float) vp[1], wx0, wy0, wx1, wy1);
            busy = true;
            try {
                PixelCopy.request(sv, src, region, result -> read(result == PixelCopy.SUCCESS ? region : null), worker());
            } catch (RuntimeException e) {
                busy = false;
                failed();
            }
        } else if (p instanceof TextureView && ((TextureView) p).isAvailable()) {
            via = "the TextureView's picture";
            if (whole == null) whole = Bitmap.createBitmap(WHOLE_W, WHOLE_H, Bitmap.Config.ARGB_8888);
            Bitmap b;
            try {
                b = ((TextureView) p).getBitmap(whole);
            } catch (RuntimeException e) {
                b = null;
            }
            if (b == null) {
                failed();
                return;
            }
            job(0f, 0f, 1f, 1f, wx0, wy0, wx1, wy1);
            busy = true;
            worker().post(() -> read(whole));
        } else {
            via = "no picture view to copy";
            failed();
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private void job(float sx0, float sy0, float sx1, float sy1, float wx0, float wy0, float wx1, float wy1) {
        job[0] = sx0;
        job[1] = sy0;
        job[2] = sx1;
        job[3] = sy1;
        job[4] = wx0;
        job[5] = wy0;
        job[6] = wx1;
        job[7] = wy1;
    }

    private static synchronized Handler worker() {
        if (worker == null) {
            thread = new HandlerThread("cover-colours", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        return worker;
    }

    /** On the worker: the copy filled inward from its ring (CoverFill), handed to the main thread with how long it took. */
    private void read(Bitmap b) {
        boolean ok = false;
        try {
            if (b != null) {
                int w = b.getWidth(), h = b.getHeight();
                b.getPixels(pixels, 0, w, 0, 0, w, h);
                if (fill.resample(pixels, w, h, job[0], job[1], job[2], job[3], job[4], job[5], job[6], job[7])) {
                    synchronized (fresh) {
                        fill.fill(fresh);
                    }
                    ok = true;
                }
            }
        } catch (RuntimeException e) {
            ok = false;
        }
        freshBlack = ok && fill.black();
        freshAverage = fill.average();
        freshOk = ok;
        took = SystemClock.uptimeMillis() - askedAt;
        busy = false;
        main.post(landed);
    }

    /** The copy couldn't even be asked for: as a failed reading. */
    private void failed() {
        freshOk = false;
        freshBlack = false;
        took = SystemClock.uptimeMillis() - askedAt;
        landed();
    }

    /**
     * Main thread: the reading taken (CoverFill.Chooser): the picture's fill faded to, only when it differs enough to
     * see, or the frosted glass in the last good reading's tint; the next reading asked for when it is due.
     */
    private void landed() {
        if (askedTurn != turn) {
            if (reading()) kick();
            return;
        }
        int ground = chooser.result(freshOk, took, freshBlack);
        if (ground != logged) {
            logged = ground;
            android.util.Log.i(TAG, (ground == CoverFill.Chooser.FILL ? "fill: " : "glass: ") + chooser.why() + " (" + via + ")");
        }
        if (freshOk && !freshBlack) lastTint = HomefieldBadge.frosted(freshAverage);
        if (ground == CoverFill.Chooser.FILL && freshOk) {
            synchronized (fresh) {
                if (fading || glassTo > 0f || !CoverFill.close(to, fresh, CELLS)) fadeTo(fresh, 0f);
            }
        } else if (ground == CoverFill.Chooser.GLASS) {
            java.util.Arrays.fill(tint, lastTint);
            if (fading || glassTo < 1f || !CoverFill.close(to, tint, CELLS)) fadeTo(tint, 1f);
        }
        if (reading()) queue(chooser.next());
        else halt();
    }

    /** The ground faded from as it shows now to target, with glass of it (0 none, 1 all). */
    private void fadeTo(int[] target, float glass) {
        long now = SystemClock.uptimeMillis();
        if (fading) {
            float t = CoverFill.fade(now, fadeAt, FADE_MS);
            CoverFill.mix(from, to, t, from, CELLS);
            glassFrom = glassFrom + (glassTo - glassFrom) * t;
        } else {
            System.arraycopy(to, 0, from, 0, CELLS);
            glassFrom = glassTo;
        }
        System.arraycopy(target, 0, to, 0, CELLS);
        glassTo = glass;
        if (host.light()) {
            fading = false;
            badge.fill(to);
            badge.glass(glassTo);
        } else {
            fading = true;
            fadeAt = now;
        }
        invalidate();
    }

    /** Tests: a reading as if copied (CoverFill's ring and cells, COPY_W x COPY_H, all on the picture), taking tookMs. */
    void copied(int[] ringAndCells, long tookMs) {
        askedTurn = turn;
        fill.ring(ringAndCells);
        synchronized (fresh) {
            fill.fill(fresh);
        }
        freshBlack = fill.black();
        freshAverage = fill.average();
        freshOk = true;
        took = tookMs;
        landed();
    }

    /** Tests: a copy that failed. */
    void copyFailed() {
        askedTurn = turn;
        freshOk = false;
        freshBlack = false;
        took = 0L;
        landed();
    }

    /** The way the ground is now (CoverFill.Chooser.FILL or GLASS) and why (tests, the log). */
    int ground() {
        return chooser.ground();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        windowShown = visibility == VISIBLE;
        if (windowShown) refresh();
        else halt();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        halt();
        main.removeCallbacks(tick);
        watch(null);
        started = false;
        show(false);
    }
}
