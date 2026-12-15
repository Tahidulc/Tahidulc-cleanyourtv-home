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
 * <p>Its patch takes the picture's colours round the logo: about every SAMPLE_MS while it shows (never per frame) a
 * strip just above the box and one just below are copied small from the video's own surface (PixelCopy of the
 * SurfaceView, or the TextureView's picture), read on a thread of their own, and the patch fades to them over FADE_MS
 * (at once in the Light motion tier); a picture that can't be read gives the neutral dark patch. Shown only while the
 * channel plays and nothing covers the picture (Host.shows), the cover is on for the channel and Settings' "Logo covers"
 * is on.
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
    }

    static final long SAMPLE_MS = 3000L, LOOK_MS = 1000L, FADE_MS = 400L, SETTLE_MS = 300L;
    public static final int MOVE = 0, SIZE = 1;
    /** A step of the arrows, as a share of the frame's width (about 4 px on a 1080p screen); sizing's, a factor. */
    static final float STEP = 0.002f, SIZE_STEP = 0.015f, SCALE_STEP = 0.04f;
    /** The copy of the strips round the cover: columns by rows (SurfaceView), and the whole picture's (TextureView). */
    static final int REGION_W = HomefieldBadge.COLS * 2, REGION_H = 24, WHOLE_W = 160, WHOLE_H = 90;
    /** The strips read for the patch, above the box and below it, in the box's heights past its edge. */
    static final float NEAR = 0.14f, FAR = 0.29f;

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

    // The colours: what shows (to), what it fades from, and the last reading (landed from the worker).
    private final int[] from = new int[HomefieldBadge.COLS * 2], to = new int[HomefieldBadge.COLS * 2],
            read = new int[HomefieldBadge.COLS * 2];
    private boolean fading, readOk;
    private long fadeAt;
    private volatile boolean busy;

    // The copy: its bitmaps and the region (shares of the frame) and strips it was asked for (worker reads these).
    private final Bitmap region = Bitmap.createBitmap(REGION_W, REGION_H, Bitmap.Config.ARGB_8888);
    private Bitmap whole;
    private final int[] pixels = new int[Math.max(REGION_W * REGION_H, WHOLE_W * WHOLE_H)];
    private final float[] job = new float[10];
    private final Rect src = new Rect();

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
            if (showing) sample();
            main.postDelayed(this, showing ? SAMPLE_MS : LOOK_MS);
        }
    };
    private final Runnable sampleNow = this::sample;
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
        main.removeCallbacks(sampleNow);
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
            badge.neutral();
            readOk = false;
            fading = false;
        }
        badge.words(name);
        watch(host.picture());
        show(aligning || spot != null && CoverSpots.on(getContext()) && host.shows());
        if (showing) invalidate();
    }

    private void show(boolean on) {
        if (on == showing) return;
        showing = on;
        setVisibility(on ? VISIBLE : GONE);
        if (on) {
            main.removeCallbacks(sampleNow);
            main.postDelayed(sampleNow, readOk ? SETTLE_MS : 0L);
        }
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
        // The colours round its new place, once it has stopped moving.
        main.removeCallbacks(sampleNow);
        main.postDelayed(sampleNow, SETTLE_MS);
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
        if (spot == null || !showing || !frame(frame)) return;
        spot.place(frame.left, frame.top, frame.width(), frame.height(), box);
        badge.unit(frame.height() / 1080f);
        if (fading) {
            float t = (SystemClock.uptimeMillis() - fadeAt) / (float) FADE_MS;
            badge.patch(from, to, t);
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

    // ---- the picture's colours ------------------------------------------------------------------------------------

    /** A small copy of the picture round the cover asked for (main thread; read on the worker). */
    void sample() {
        if (!showing || busy || spot == null) return;
        View p = host.picture();
        int[] vp = host.videoPixels();
        CoverSpot s = spot;
        // The region: the box and its patch across, the strips above and below it down; as shares of the frame (the
        // patch's reach is a 1080p picture's pixels: a share of the frame's height, across by its shape).
        float aspect = vp != null && vp[0] > 0 && vp[1] > 0 ? vp[0] / (float) vp[1] : frame.height() > 0 ? frame.width() / frame.height() : 16f / 9f;
        float padX = HomefieldBadge.REACH / 1080f / aspect;
        float cx0 = s.left - padX, cx1 = s.left + s.width + padX;
        float a0 = s.top - FAR * s.height, a1 = s.top - NEAR * s.height;
        float b0 = s.top + s.height * (1f + NEAR), b1 = s.top + s.height * (1f + FAR);
        float rx0 = clamp01(cx0), rx1 = clamp01(cx1), ry0 = clamp01(a0), ry1 = clamp01(b1);
        if (p instanceof SurfaceView && vp != null && vp[0] > 0 && vp[1] > 0) {
            SurfaceView sv = (SurfaceView) p;
            if (sv.getHolder().getSurface() == null || !sv.getHolder().getSurface().isValid()) {
                failed();
                return;
            }
            src.set(Math.round(rx0 * vp[0]), Math.round(ry0 * vp[1]), Math.round(rx1 * vp[0]), Math.round(ry1 * vp[1]));
            if (src.width() < 1 || src.height() < 1) {
                failed();
                return;
            }
            // The region as copied (rounded to whole pixels).
            rx0 = src.left / (float) vp[0];
            rx1 = src.right / (float) vp[0];
            ry0 = src.top / (float) vp[1];
            ry1 = src.bottom / (float) vp[1];
            job(rx0, ry0, rx1, ry1, cx0, cx1, a0, a1, b0, b1);
            busy = true;
            try {
                PixelCopy.request(sv, src, region, result -> read(result == PixelCopy.SUCCESS ? region : null), worker());
            } catch (RuntimeException e) {
                busy = false;
                failed();
            }
        } else if (p instanceof TextureView && ((TextureView) p).isAvailable()) {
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
            job(0f, 0f, 1f, 1f, cx0, cx1, a0, a1, b0, b1);
            busy = true;
            worker().post(() -> read(whole));
        } else {
            failed();
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private void job(float rx0, float ry0, float rx1, float ry1, float cx0, float cx1, float a0, float a1, float b0, float b1) {
        job[0] = rx0;
        job[1] = ry0;
        job[2] = rx1;
        job[3] = ry1;
        job[4] = cx0;
        job[5] = cx1;
        job[6] = a0;
        job[7] = a1;
        job[8] = b0;
        job[9] = b1;
    }

    private static synchronized Handler worker() {
        if (worker == null) {
            thread = new HandlerThread("cover-colours", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        return worker;
    }

    /** On the worker: the copy read into the strips' colours, handed to the main thread. */
    private void read(Bitmap b) {
        boolean ok = false;
        try {
            if (b != null) {
                int w = b.getWidth(), h = b.getHeight();
                b.getPixels(pixels, 0, w, 0, 0, w, h);
                synchronized (read) {
                    ok = strips(pixels, w, h, job[0], job[1], job[2], job[3], job[4], job[5], job[6], job[7], job[8], job[9], read);
                }
            }
        } catch (RuntimeException e) {
            ok = false;
        } finally {
            busy = false;
        }
        readOk = ok;
        main.post(landed);
    }

    private void failed() {
        readOk = false;
        if (!badge.isNeutral() || fading) {
            fading = false;
            badge.neutral();
            invalidate();
        }
    }

    /** Main thread: the new colours faded to (at once in the Light tier), only when they differ enough to see. */
    private void landed() {
        if (!readOk) {
            failed();
            return;
        }
        boolean was = !badge.isNeutral();
        synchronized (read) {
            if (was && !fading && close(to, read)) return;
            if (fading) {
                float t = Math.min(1f, (SystemClock.uptimeMillis() - fadeAt) / (float) FADE_MS);
                for (int i = 0; i < from.length; i++) from[i] = HomefieldBadge.mix(from[i], to[i], t);
            } else if (was) {
                System.arraycopy(to, 0, from, 0, to.length);
            } else {
                java.util.Arrays.fill(from, HomefieldBadge.NEUTRAL);
            }
            System.arraycopy(read, 0, to, 0, to.length);
        }
        if (host.light() || !was && aligning) {
            fading = false;
            badge.patch(to);
        } else {
            fading = true;
            fadeAt = SystemClock.uptimeMillis();
            badge.patch(from, to, 0f);
        }
        invalidate();
    }

    /** Pure: two sets of colours too close to tell apart (each channel within a few steps). */
    static boolean close(int[] a, int[] b) {
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = b[i];
            if (Math.abs(((x >> 16) & 0xFF) - ((y >> 16) & 0xFF)) > 6 || Math.abs(((x >> 8) & 0xFF) - ((y >> 8) & 0xFF)) > 6
                    || Math.abs((x & 0xFF) - (y & 0xFF)) > 6) return false;
        }
        return true;
    }

    /**
     * Pure: the patch's colours from a copy of part of the frame (bw x bh pixels showing the frame from rx0, ry0 to rx1,
     * ry1, as shares of it): for each of COLS columns across cx0 to cx1, the average of the rows within a0 to a1 (just
     * above the box), then of those within b0 to b1 (just below); a strip off the copy takes its nearest row. Into out
     * (COLS above, then COLS below); false when the copy has nothing to read.
     */
    static boolean strips(int[] px, int bw, int bh, float rx0, float ry0, float rx1, float ry1, float cx0, float cx1,
                          float a0, float a1, float b0, float b1, int[] out) {
        int cols = HomefieldBadge.COLS;
        if (bw <= 0 || bh <= 0 || rx1 <= rx0 || ry1 <= ry0) return false;
        for (int i = 0; i < cols; i++) {
            float x0 = cx0 + (cx1 - cx0) * i / cols, x1 = cx0 + (cx1 - cx0) * (i + 1) / cols;
            int p0 = (int) Math.floor((x0 - rx0) / (rx1 - rx0) * bw), p1 = (int) Math.ceil((x1 - rx0) / (rx1 - rx0) * bw);
            p0 = Math.max(0, Math.min(bw - 1, p0));
            p1 = Math.max(p0 + 1, Math.min(bw, p1));
            out[i] = average(px, bw, bh, p0, p1, ry0, ry1, a0, a1);
            out[cols + i] = average(px, bw, bh, p0, p1, ry0, ry1, b0, b1);
        }
        return true;
    }

    /** The average colour of columns p0 to p1 over the rows whose middles are within y0 to y1 (else the nearest row). */
    private static int average(int[] px, int bw, int bh, int p0, int p1, float ry0, float ry1, float y0, float y1) {
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (int row = 0; row < bh; row++) {
            float y = ry0 + (ry1 - ry0) * (row + 0.5f) / bh;
            if (y < y0 || y > y1) continue;
            for (int x = p0; x < p1; x++) {
                int c = px[row * bw + x];
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        if (n == 0) {
            int row = Math.round(((y0 + y1) / 2f - ry0) / (ry1 - ry0) * bh - 0.5f);
            row = Math.max(0, Math.min(bh - 1, row));
            for (int x = p0; x < p1; x++) {
                int c = px[row * bw + x];
                r += (c >> 16) & 0xFF;
                g += (c >> 8) & 0xFF;
                b += c & 0xFF;
                n++;
            }
        }
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** Tests: the colours as if read from the picture (at once). */
    void colours(int[] c) {
        synchronized (read) {
            System.arraycopy(c, 0, read, 0, read.length);
        }
        readOk = true;
        landed();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        main.removeCallbacks(sampleNow);
        main.removeCallbacks(tick);
        watch(null);
        started = false;
        show(false);
    }
}
