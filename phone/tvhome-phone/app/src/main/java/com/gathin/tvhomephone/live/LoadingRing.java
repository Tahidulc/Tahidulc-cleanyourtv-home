package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.media3.common.Player;

import com.gathin.tvhomephone.R;

/**
 * The wait for a picture that is genuinely stuck, as the family asked ("I don't want any loading icon with the Homefield
 * logo for channel switching ... If anything does end up loading, just have a normal loading circle"): Homefield TV's
 * plain spinner (its LoadingRing) on the phone and the tablet: a small, thin white arc turning in the middle of the
 * picture, with no logo, no words and nothing behind it. Full screen (PlayerActivity), the guide's picture (Inline), two
 * games at once and films (VodPlayerActivity) show it.
 *
 * <pre>
 *   size        RING (36 dp) across, a thin arc (loading_ring_arc); smaller over a small picture: FIT (0.3) of its
 *               shorter side at most
 *   comes       never for a change of channel or a film starting (the last picture is held): only once the first frame
 *               hasn't come for SWITCH_QUIET_MS (4 s), or the picture has stalled after its first frame for
 *               STALL_SHOW_MS (1.5 s) and not within SWITCH_QUIET_MS of the change (unless it failed outright); a
 *               change while it shows puts it away at once. Faded in over FADE_IN_MS (150 ms)
 *   goes        the moment frames flow (or it fails, pauses or is put away): faded out, its turning stopped
 *   motion      once round every TURN_MS (0.9 s), evenly; the tail lagging back up to 50° and catching up over
 *               STRETCH_MS (1.2 s) each way
 * </pre>
 *
 * Cheap: nothing of its own is drawn; the arc is an AnimatedVectorDrawable (loading_ring.xml) that Android turns on the
 * RenderThread, so the UI thread does nothing frame by frame. Hidden, it is gone and stopped.
 */
final class LoadingRing extends ViewGroup {
    /** Its size across, dp. */
    static final float RING = 36f;
    static final float FIT = 0.3f;
    static final long FADE_IN_MS = 150L, FADE_OUT_MS = 120L;
    /** A stall shows it once it has lasted this long; a start with no first frame once this long has gone by. */
    static final long STALL_SHOW_MS = 1_500L, SWITCH_QUIET_MS = 4_000L;
    static final long TURN_MS = 900L, STRETCH_MS = 1200L;

    private final ImageView arc;
    private final AnimatedVectorDrawable turning;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable show = this::show, gone = this::gone;
    private Object what;
    private boolean loading, retrying, off, framed, finding, blocked;
    private boolean wanted, up, spinning;
    /** This stream's change (uptime ms), and an error since it. */
    private boolean erred;
    private long switchedAt;
    /** Told as it comes and goes (Inline puts the channel's logo away under it). */
    private Runnable changed;

    LoadingRing(Context c) {
        super(c);
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        turning = (AnimatedVectorDrawable) c.getDrawable(R.drawable.loading_ring);
        arc = new ImageView(c);
        arc.setScaleType(ImageView.ScaleType.FIT_XY);
        arc.setImageDrawable(turning);
        addView(arc);
    }

    /** Over the whole of what it is added to: it centres and sizes itself. */
    static FrameLayout.LayoutParams over() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
    }

    /** Pure: the spinner across (px) over a picture w by h: ring, or FIT of its shorter side when that is less. */
    static int across(int w, int h, float ring) {
        return Math.max(0, Math.round(Math.min(ring, Math.min(w, h) * FIT)));
    }

    /**
     * Pure: how long a wait lasts before the spinner comes: STALL_SHOW_MS, and not before SWITCH_QUIET_MS since the change
     * or the start (sinceSwitch ms ago) unless it failed outright.
     */
    static long showAfter(long sinceSwitch, boolean erred) {
        return Math.max(STALL_SHOW_MS, erred ? 0 : SWITCH_QUIET_MS - Math.max(0, sinceSwitch));
    }

    private long delay() {
        return showAfter(SystemClock.uptimeMillis() - switchedAt, erred);
    }

    /** Told each time it comes or goes. */
    void onChange(Runnable r) {
        changed = r;
    }

    // ---- what it is told ---------------------------------------------------------------------------------------------

    /**
     * The player's state, each time it changes: what plays (another one starts the wait again), loading (starting, or
     * stalled), retrying (between tries), off (paused, put away, nothing playing, failed: no spinner).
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

    /** The picture's first frame shown: the spinner goes at once (until the next wait). */
    void firstFrame() {
        if (loading) framed = true;
        update(false);
    }

    /** The stream failed outright (the player's error): the quiet after a change is over. */
    void erred() {
        if (erred) return;
        erred = true;
        if (wanted && !up) {
            h.removeCallbacks(show);
            h.postDelayed(show, delay());
        }
    }

    /** Waiting words ("…") are a wait shown as the spinner; other words, or a page over the picture, put it away. */
    void words(String said, boolean covered) {
        boolean w = waiting(said), b = covered || said != null && !said.isEmpty() && !w;
        if (w == finding && b == blocked) return;
        finding = w;
        blocked = b;
        update(false);
    }

    /** Pure: words that only say it is on its way, which the spinner replaces: they end "…". */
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
        if (fresh) {
            switchedAt = SystemClock.uptimeMillis();
            erred = false;
            if (up) {
                // A change never has the spinner: one up for the channel before goes at once.
                hide();
            }
        }
        boolean w = waits(loading, retrying, framed, off, finding, blocked);
        if (w == wanted) {
            if (w && fresh && !up) {
                h.removeCallbacks(show);
                h.postDelayed(show, delay());
            }
            return;
        }
        wanted = w;
        h.removeCallbacks(show);
        if (w) {
            if (!up) h.postDelayed(show, delay());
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
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), s = across(w, h, Ui.dp(getContext(), RING));
        arc.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int s = arc.getMeasuredWidth(), x = (r - l - s) / 2, y = (b - t - s) / 2;
        arc.layout(x, y, x + s, y + s);
    }
}
