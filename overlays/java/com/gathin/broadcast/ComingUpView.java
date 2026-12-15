package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coming up on screen (ComingUp: what and when; ComingUpArt: how it looks), the same view on Homefield TV and the phone.
 *
 * <p>As the pop-up (POPUP): the picture dimmed under it, COMING UP with the hint and the homefield sports lockup along the
 * top, the panels side by side under it (up to four across on the TV, centred; more come into sight as the remote moves),
 * each rising and fading in one after another with a swish, and going out all together with another. Left and Right move
 * between them, OK sets a reminder (or watches one on now), Back closes it; it goes by itself 20 seconds after the last
 * key. On the phone the same panels slide under a finger (one in the middle, the next peeking in), each snapping into
 * place, and a tap does what OK does.
 *
 * <p>As a row (ROW, the phone's Sports): the phone's own cards (ComingUpArt.card), about three quarters of the screen
 * wide, sliding the same way, a tap setting a reminder or watching. Each panel is drawn onto a bitmap once a state (and
 * again when its pictures come); nothing is made while it moves.
 */
public final class ComingUpView extends View {
    /** What it asks of the app. */
    public interface Host {
        /** Whether a reminder is set for it. */
        boolean isSet(ComingUp.Panel p);

        /** OK on it, or a tap: a reminder set or taken off (changed() after), or a game on now watched. */
        void press(ComingUp.Panel p);

        /** It has gone (Back, its time, a game watched). */
        void closed();
    }

    public static final int POPUP = 0, ROW = 1;

    private final int mode;
    private final boolean tv;
    private final ComingUpArt art;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), dim = new Paint(Paint.DITHER_FLAG);
    private final Map<Integer, Bitmap> drawn = new HashMap<>();
    private final Map<Integer, String> drawnFor = new HashMap<>();
    private final java.util.Set<Integer> missing = new java.util.HashSet<>();
    private List<ComingUp.Panel> panels = new ArrayList<>();
    private Host host;
    private ComingUpArt.Pics pics;
    private ComingUp.Run run;
    private boolean sound = true, still, out, going;
    private long shownAt, goneAt;
    private int first;
    /** Where the row is slid to (px), and where it is going. */
    private float offset, target;
    private Bitmap header;
    private int headerW = -1;
    private final Runnable check = this::check;
    /** The phone card's width (dp) and the px a dp; a TV panel's px a design px. */
    private float cardW = 300f, dp;

    public ComingUpView(Context c, int mode, boolean tv) {
        super(c);
        this.mode = mode;
        this.tv = tv;
        art = new ComingUpArt(c, ZoneId.systemDefault());
        dp = c.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setWillNotDraw(false);
        if (mode == POPUP) setVisibility(GONE);
    }

    public void setHost(Host host) {
        this.host = host;
    }

    /** Where the pictures come from (the app's own cache, decoded at the size shown). */
    public void setPics(ComingUpArt.Pics pics) {
        this.pics = pics;
    }

    /** The swish as it comes and goes (the board's swishes' switch). */
    public void setSound(boolean on) {
        sound = on;
    }

    /** The lighter tier: a plain fade, nothing rising. */
    public void setStill(boolean still) {
        this.still = still;
    }

    /** The panels shown (the row's, or the pop-up's before show()). */
    public void setPanels(List<ComingUp.Panel> list) {
        panels = list == null ? new ArrayList<>() : new ArrayList<>(list);
        forget();
        if (run != null) run = new ComingUp.Run(panels.size(), SystemClock.uptimeMillis());
        first = 0;
        offset = target = 0f;
        if (mode == ROW) requestLayout();
        invalidate();
    }

    public List<ComingUp.Panel> panels() {
        return new ArrayList<>(panels);
    }

    /** A panel's state changed (a reminder set or taken off): drawn again. */
    public void changed(ComingUp.Panel p) {
        int i = panels.indexOf(p);
        if (i >= 0) drop(i);
        invalidate();
    }

    /** Pictures came: the panels drawn without one of theirs drawn again. */
    public void picturesChanged() {
        for (Integer i : new ArrayList<>(missing)) drop(i);
        missing.clear();
        invalidate();
    }

    private void drop(int i) {
        Bitmap b = drawn.remove(i);
        drawnFor.remove(i);
        if (b != null) b.recycle();
    }

    private void forget() {
        for (Bitmap b : drawn.values()) b.recycle();
        drawn.clear();
        drawnFor.clear();
        missing.clear();
        if (header != null) header.recycle();
        header = null;
        headerW = -1;
    }

    // ---- the pop-up -------------------------------------------------------------------------------------------------

    /** Up now with these (nothing to show: nothing happens; false). */
    public boolean show(List<ComingUp.Panel> list) {
        if (list == null || list.isEmpty()) return false;
        setPanels(list);
        long now = SystemClock.uptimeMillis();
        run = new ComingUp.Run(panels.size(), now);
        out = true;
        going = false;
        shownAt = now;
        setVisibility(VISIBLE);
        if (sound) Sfx.play(getContext(), Sfx.SWISH, 0f, 0.7f);
        h.removeCallbacks(check);
        h.postDelayed(check, 500);
        invalidate();
        return true;
    }

    /** Whether it is up (or going). */
    public boolean isOut() {
        return mode == POPUP && (out || getVisibility() == VISIBLE);
    }

    /** Going away now (Back, its time): every panel fading out together. */
    public boolean closing() {
        return out && going;
    }

    /** The panel the remote is on (-1: none). */
    public int focus() {
        return run == null ? -1 : run.focus;
    }

    /** Away, all together, with a swish (Back, its time). */
    public void close() {
        if (!out || going) return;
        if (run != null) run.back();
        going = true;
        goneAt = SystemClock.uptimeMillis();
        h.removeCallbacks(check);
        if (sound) Sfx.play(getContext(), Sfx.SWISH, 0f, 0.6f);
        invalidate();
    }

    /** Away at once (the channel changed, something else came up): nothing heard. */
    public void gone() {
        h.removeCallbacks(check);
        boolean was = out;
        out = false;
        going = false;
        setVisibility(mode == POPUP ? GONE : VISIBLE);
        forget();
        if (was && host != null) host.closed();
    }

    private void check() {
        if (!out || going) return;
        if (run != null && run.over(SystemClock.uptimeMillis())) close();
        else h.postDelayed(check, 500);
    }

    /** The remote (TV): Left and Right, OK, Back; true when it took the key. */
    public boolean key(int code) {
        if (mode != POPUP || !out || going || run == null) return false;
        long now = SystemClock.uptimeMillis();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (run.move(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1, now)) invalidate();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                run.touch(now);
                press(run.focus);
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                close();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                run.touch(now);
                return true;
            default:
                return false;
        }
    }

    /** OK on the panel the remote is on. */
    public boolean ok() {
        return key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    /** Back (the phone's button or gesture, the TV's key): closed; false when it wasn't up. */
    public boolean back() {
        if (!isOut()) return false;
        close();
        return true;
    }

    private void press(int i) {
        if (i < 0 || i >= panels.size() || host == null) return;
        host.press(panels.get(i));
        drop(i);
        invalidate();
    }

    // ---- sizes ------------------------------------------------------------------------------------------------------

    /** A TV panel's px a design px: the screen's height over 1080 (on a phone, so the panels fill 62 % of it). */
    private float k() {
        if (tv) return getHeight() / 1080f;
        return Math.min(getHeight() * 0.62f / (ComingUpArt.H + 2 * ComingUpArt.RING), getWidth() * 0.6f / (ComingUpArt.W + 2 * ComingUpArt.RING));
    }

    private float slotW() {
        return mode == ROW ? cardW * dp : (ComingUpArt.W + 2 * ComingUpArt.RING) * k();
    }

    private float gap() {
        return mode == ROW ? 12f * dp : 28f * k();
    }

    /** The row's first card's left (px). */
    private float lead() {
        if (mode == ROW) return 16f * dp;
        if (tv) {
            int across = Math.min(ComingUp.ACROSS, panels.size());
            return (getWidth() - across * slotW() - (across - 1) * gap()) / 2f;
        }
        // The phone's pop-up. Upright, the panel sits in the middle with its neighbours peeking; on its side,
        // as many as fit are centred, and when there are more they start at the margin and scroll in.
        float side = 16f * dp, room = getWidth() - 2f * side;
        int fit = Math.max(1, (int) ((room + gap()) / (slotW() + gap())));
        if (fit <= 1) return (getWidth() - slotW()) / 2f;
        if (panels.size() > fit) return side;
        int across = panels.size();
        return (getWidth() - across * slotW() - (across - 1) * gap()) / 2f;
    }

    @Override protected void onMeasure(int ws, int hs) {
        if (mode == ROW) {
            int w = MeasureSpec.getSize(ws);
            cardW = Math.max(220f, Math.min(380f, w / dp * 0.76f));
            setMeasuredDimension(w, Math.round(ComingUpArt.CARD_H * dp));
            return;
        }
        super.onMeasure(ws, hs);
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        forget();
        dim.setShader(new LinearGradient(0, 0, 0, hh, 0x33000000, 0xA6000000, Shader.TileMode.CLAMP));
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private Bitmap bitmap(int i, boolean focused) {
        ComingUp.Panel p = panels.get(i);
        boolean set = host != null && host.isSet(p);
        String state = focused + "|" + set + "|" + getWidth() + "x" + getHeight();
        Bitmap b = drawn.get(i);
        if (b != null && state.equals(drawnFor.get(i)) && !b.isRecycled()) return b;
        if (b != null) b.recycle();
        boolean[] miss = {false};
        ComingUpArt.Pics noted = pics == null ? null : (url, w, hh) -> {
            Bitmap got = pics.get(url, w, hh);
            if (got == null) miss[0] = true;
            return got;
        };
        long now = System.currentTimeMillis();
        b = mode == ROW ? art.card(p, cardW, dp, set, now, noted) : art.panel(p, k(), focused, set, tv, now, noted);
        drawn.put(i, b);
        drawnFor.put(i, state);
        if (miss[0]) missing.add(i);
        else missing.remove(i);
        return b;
    }

    @Override protected void onDraw(Canvas c) {
        if (panels.isEmpty() || getWidth() <= 0) return;
        long t = SystemClock.uptimeMillis();
        boolean moving = false;
        float fade = 1f;
        if (mode == POPUP) {
            if (!out) return;
            if (going) {
                fade = ComingUp.out(t - goneAt);
                if (fade <= 0f) {
                    out = false;
                    going = false;
                    setVisibility(GONE);
                    forget();
                    if (host != null) host.closed();
                    return;
                }
                moving = true;
            }
            float in = Math.min(1f, (t - shownAt) / (float) ComingUp.IN_MS);
            dim.setAlpha(Math.round(255 * Math.min(in, fade)));
            c.drawRect(0, 0, getWidth(), getHeight(), dim);
            // COMING UP, the hint and the Homefield sports lockup over the panels (the TV's at its place, the phone's just
            // above the panel, its sides at the screen's margins).
            float k = tv ? k() : Math.min(k() * 1.15f, 1.6f * dp);
            if (header == null || headerW != getWidth()) {
                if (header != null) header.recycle();
                header = Bitmap.createBitmap(getWidth(), Math.round(70f * k), Bitmap.Config.ARGB_8888);
                float side = tv ? 120f * k : 16f * dp;
                art.header(new Canvas(header), side, getWidth() - side, 35f * k, k, tv);
                headerW = getWidth();
            }
            bmp.setAlpha(Math.round(255 * Math.min(Math.max(0f, (t - shownAt - 200f) / 300f), fade)));
            float hy = tv ? 155f * k : Math.max(8f * dp, (getHeight() - (ComingUpArt.H + 2 * ComingUpArt.RING) * k()) / 2f - 76f * k);
            c.drawBitmap(header, 0, hy, bmp);
            if (t - shownAt < 520L) moving = true;
        }
        int focus = run == null ? -1 : run.focus;
        // Where the row is slid to: the remote's panel kept in sight (TV), or the finger's place / its snap (phone).
        float step = slotW() + gap();
        if (mode == POPUP && tv) {
            first = ComingUp.first(focus, panels.size(), ComingUp.ACROSS, first);
            target = first * step;
        } else if (!dragging) {
            if (mode == POPUP && focus >= 0) target = focus * step;
        }
        if (!dragging && Math.abs(target - offset) > 0.5f) {
            offset += (target - offset) * 0.25f;
            moving = true;
        } else if (!dragging) {
            offset = target;
        }
        float lead = lead(), top = mode == ROW ? 0f : tv ? 220f * k() - ComingUpArt.RING * k() : (getHeight() - (ComingUpArt.H + 2 * ComingUpArt.RING) * k()) / 2f;
        float rise = still ? 0f : ComingUp.RISE * (mode == ROW ? 0f : tv ? k() : k());
        for (int i = 0; i < panels.size(); i++) {
            float x = lead + i * step - offset;
            if (x > getWidth() || x + slotW() < 0) continue;
            float e = mode == POPUP ? ComingUp.in(i, panels.size(), t - shownAt) : 1f;
            if (mode == POPUP && e < 1f) moving = true;
            float a = Math.min(e, fade);
            if (a <= 0f) continue;
            Bitmap b = bitmap(i, tv && i == focus && !going);
            bmp.setAlpha(Math.round(255 * a));
            float dy = going ? (1f - fade) * rise * 0.5f : (1f - e) * rise;
            c.drawBitmap(b, x, top + dy, bmp);
        }
        if (moving || dragging) postInvalidateOnAnimation();
    }

    // ---- the finger (the phone) -------------------------------------------------------------------------------------

    private boolean dragging;
    private float downX, downY, downOffset;
    private VelocityTracker vt;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (tv || panels.isEmpty() || mode == POPUP && (!out || going)) return mode == POPUP && out;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        float step = slotW() + gap(), max = Math.max(0f, (panels.size() - 1) * step);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downOffset = offset;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                if (run != null) run.touch(SystemClock.uptimeMillis());
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (vt != null) vt.addMovement(e);
                float dx = e.getX() - downX;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(e.getY() - downY)) {
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    offset = Math.max(-step * 0.3f, Math.min(max + step * 0.3f, downOffset - dx));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (run != null) run.touch(SystemClock.uptimeMillis());
                if (!dragging) {
                    // A tap: the panel under it.
                    int i = (int) Math.floor((e.getX() - lead() + offset) / step);
                    float within = e.getX() - (lead() + i * step - offset);
                    if (i >= 0 && i < panels.size() && within <= slotW()) {
                        performClick();
                        press(i);
                    } else if (mode == POPUP && out) {
                        close();
                    }
                    release();
                    return true;
                }
                float v = 0f;
                if (vt != null) {
                    vt.addMovement(e);
                    vt.computeCurrentVelocity(1000);
                    v = vt.getXVelocity();
                }
                int at = Math.round(offset / step);
                if (Math.abs(v) > 600f * dp) at = Math.round(downOffset / step) + (v < 0 ? 1 : -1);
                at = Math.max(0, Math.min(panels.size() - 1, at));
                if (run != null) run.focus = at;
                target = at * step;
                release();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                target = Math.max(0f, Math.min(max, Math.round(offset / step) * step));
                release();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void release() {
        dragging = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacks(check);
        super.onDetachedFromWindow();
    }
}
