package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;

import com.gathin.tvhomephone.R;

/**
 * The wait for a picture, in place of "Reconnecting…" and a stock spinner: Homefield TV's ring (its LoadingRing, the
 * same arc and motion) on the phone and the tablet: a thin white arc with a soft tail turning round Homefield's mark (the
 * one beside "Homefield" in Live TV's top bar, R.drawable.ic_app, rounded as there), on a very soft dark halo, in the
 * middle of the picture. Full screen (PlayerActivity), the guide's picture (Inline), two games at once and films
 * (VodPlayerActivity) show it.
 *
 * <pre>
 *   sizes (dp)   the ring RING (72) across, the mark MARK (30) inside it, the halo HALO (154); smaller over a small
 *                picture: the halo FIT (0.45) of its shorter side at most
 *   comes        only once a wait has lasted SHOW_AFTER_MS (380 ms), so a quick change of channel shows nothing; faded in
 *                over FADE_IN_MS (240 ms); a new channel starts its wait again
 *   goes         the moment the first frame shows (or it plays on, fails, pauses or is put away): faded out over
 *                FADE_OUT_MS (160 ms), its turning stopped
 *   motion       once round every TURN_MS (0.9 s), evenly; the tail lagging back up to 50° and catching up over
 *                STRETCH_MS (1.2 s) each way, so the arc's length eases in and out; the mark stays still
 *   words        none while it waits; a real failure has its words, as before
 * </pre>
 *
 * Cheap: the halo is drawn once and the mark is a still picture; the arc is an AnimatedVectorDrawable
 * (loading_ring.xml) that Android turns on the RenderThread, so the UI thread does nothing frame by frame. Hidden, it is
 * stopped.
 */
final class LoadingRing extends ViewGroup {
    /** Its sizes, dp: the ring across, the mark inside it, the halo behind them. */
    static final float RING = 72f, MARK = 30f, HALO = 154f;
    /** The top bar's mark: 30 dp with 8 dp corners; kept in that proportion. */
    static final float MARK_CORNER = 8f / 30f;
    static final float FIT = 0.45f;
    static final long SHOW_AFTER_MS = 380L, FADE_IN_MS = 240L, FADE_OUT_MS = 160L;
    static final long TURN_MS = 900L, STRETCH_MS = 1200L;
    static final int[] HALO_COLOURS = {0x8C000000, 0x73000000, 0x33000000, 0x00000000};
    static final float[] HALO_STOPS = {0f, 0.55f, 0.78f, 1f};

    private final ImageView arc, mark;
    private final AnimatedVectorDrawable turning;
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float haloFor = -1f;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable show = this::show, gone = this::gone;
    private Object what;
    private boolean loading, retrying, off, framed, finding, blocked;
    private boolean wanted, up, spinning;
    /** Told as it comes and goes (Inline puts the channel's logo away under it). */
    private Runnable changed;

    LoadingRing(Context c) {
        super(c);
        setWillNotDraw(false);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        turning = (AnimatedVectorDrawable) c.getDrawable(R.drawable.loading_ring);
        arc = new ImageView(c);
        arc.setScaleType(ImageView.ScaleType.FIT_XY);
        arc.setImageDrawable(turning);
        mark = new ImageView(c);
        mark.setImageResource(R.drawable.ic_app);
        mark.setScaleType(ImageView.ScaleType.FIT_XY);
        mark.setClipToOutline(true);
        mark.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * MARK_CORNER);
            }
        });
        addView(mark);
        addView(arc);
    }

    /** Over the whole of what it is added to: it centres and sizes itself. */
    static FrameLayout.LayoutParams over() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
    }

    /** Pure: the halo across (px) over a picture w by h: halo, or FIT of its shorter side when that is less. */
    static int across(int w, int h, float halo) {
        return Math.max(0, Math.round(Math.min(halo, Math.min(w, h) * FIT)));
    }

    private int across(int w, int h) {
        return across(w, h, Ui.dp(getContext(), HALO));
    }

    /** Told each time it comes or goes. */
    void onChange(Runnable r) {
        changed = r;
    }

    // ---- what it is told ---------------------------------------------------------------------------------------------

    /**
     * The player's state, each time it changes: what plays (another one starts the wait again), loading (starting, or
     * stalled), retrying (between tries), off (paused, put away, nothing playing, failed: no ring).
     */
    void follow(Object stream, boolean loading, boolean retrying, boolean off) {
        boolean fresh = stream != what;
        what = stream;
        if (!loading || fresh) framed = false;
        this.loading = loading;
        this.retrying = retrying;
        this.off = off;
        update(fresh);
    }

    /** The picture's first frame shown: the ring goes at once (until the next wait). */
    void firstFrame() {
        if (loading) framed = true;
        update(false);
    }

    /** Waiting words ("…") are a wait shown as the ring; other words, or a page over the picture, put it away. */
    void words(String said, boolean covered) {
        boolean w = waiting(said), b = covered || said != null && !said.isEmpty() && !w;
        if (w == finding && b == blocked) return;
        finding = w;
        blocked = b;
        update(false);
    }

    /** Pure: words that only say it is on its way, which the ring replaces: they end "…". */
    static boolean waiting(String said) {
        return said != null && said.endsWith("…");
    }

    /** Pure: whether it waits: not off nor put away, and finding, between tries, or loading without its first frame. */
    static boolean waits(boolean loading, boolean retrying, boolean framed, boolean off, boolean finding, boolean blocked) {
        return !off && !blocked && (finding || retrying || loading && !framed);
    }

    /** A player of its own (a film, one of two games): its states followed. */
    Player.Listener follower() {
        follow(new Object(), false, false, false);
        return new Player.Listener() {
            @Override public void onPlaybackStateChanged(int s) {
                // Idle (an error, a stop) isn't the wait's end by itself: the next copy may follow at once.
                if (s != Player.STATE_IDLE) follow(what, s == Player.STATE_BUFFERING, false, false);
            }

            @Override public void onRenderedFirstFrame() {
                firstFrame();
            }
        };
    }

    /** At once, no fade: the picture put away, or it has failed. */
    void hide() {
        wanted = false;
        h.removeCallbacks(show);
        boolean was = up;
        up = false;
        animate().cancel();
        gone();
        if (was && changed != null) changed.run();
    }

    boolean up() {
        return up;
    }

    boolean wanted() {
        return wanted;
    }

    boolean spinning() {
        return spinning;
    }

    private void update(boolean fresh) {
        boolean w = waits(loading, retrying, framed, off, finding, blocked);
        if (w == wanted) {
            if (w && fresh && !up) {
                h.removeCallbacks(show);
                h.postDelayed(show, SHOW_AFTER_MS);
            }
            return;
        }
        wanted = w;
        h.removeCallbacks(show);
        if (w) {
            if (!up) h.postDelayed(show, SHOW_AFTER_MS);
        } else if (up) {
            up = false;
            animate().cancel();
            if (changed != null) changed.run();
            if (!isAttachedToWindow()) {
                gone();
                return;
            }
            animate().alpha(0f).setDuration(FADE_OUT_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(gone).start();
        }
    }

    private void show() {
        if (!wanted || up) return;
        up = true;
        animate().cancel();
        if (getVisibility() != VISIBLE) {
            setAlpha(0f);
            setVisibility(VISIBLE);
        }
        turning.start();
        spinning = true;
        if (changed != null) changed.run();
        if (!isAttachedToWindow()) {
            setAlpha(1f);
            return;
        }
        animate().alpha(1f).setDuration(FADE_IN_MS).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();
    }

    private void gone() {
        if (up) return;
        setVisibility(GONE);
        setAlpha(0f);
        turning.stop();
        spinning = false;
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        h.removeCallbacks(show);
        wanted = up = false;
        animate().cancel();
        gone();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override public boolean hasOverlappingRendering() {
        return false;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), a = across(w, h);
        int s = Math.round(a * RING / HALO), m = Math.round(a * MARK / HALO);
        arc.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        mark.measure(MeasureSpec.makeMeasureSpec(m, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (View v : new View[]{arc, mark}) {
            int s = v.getMeasuredWidth(), x = (r - l - s) / 2, y = (b - t - s) / 2;
            v.layout(x, y, x + s, y + s);
        }
    }

    /** The halo, drawn once: the mark and the arc (children) over it. */
    @Override protected void onDraw(@NonNull Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, a = across(getWidth(), getHeight());
        if (a <= 0) return;
        float r = a / 2f;
        if (haloFor != r) {
            halo.setShader(new RadialGradient(cx, cy, r, HALO_COLOURS, HALO_STOPS, Shader.TileMode.CLAMP));
            haloFor = r;
        }
        c.drawCircle(cx, cy, r, halo);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        haloFor = -1f;
    }
}
