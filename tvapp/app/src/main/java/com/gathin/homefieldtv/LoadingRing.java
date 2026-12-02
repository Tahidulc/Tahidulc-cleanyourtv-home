package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.media3.common.Player;

/**
 * The wait for a picture that is genuinely stuck, as the family asked ("I don't want any loading icon with the Homefield
 * logo for channel switching ... If anything does end up loading, just have a normal loading circle"): a plain, small,
 * thin white spinner in the middle of the picture, with no logo, no words and nothing behind it. The live picture
 * (LiveTv: live, catch-up, the archive) and the film player (VodActivity) show it alike; the phone has the same one.
 *
 * <pre>
 *   size        RING (48) across with a 3 wide arc (loading_ring_arc); smaller over a small picture (the guide's):
 *               FIT (0.3) of its shorter side at most
 *   comes       never for a change of channel or a film starting (the last picture is held): only once the first frame
 *               hasn't come for SWITCH_QUIET_MS (4 s), or the picture has stalled after its first frame for
 *               STALL_SHOW_MS (1.5 s) and not within SWITCH_QUIET_MS of the change (unless it failed outright: an
 *               error); a change while it shows puts it away at once. Faded in over FADE_IN_MS (150 ms)
 *   goes        the moment frames flow (the first frame, the picture playing on, a failure with its words, a pause or
 *               the picture put away): faded out over FADE_OUT_MS, its turning stopped
 *   motion      once round every TURN_MS (0.9 s), evenly; the tail lagging back up to 50° behind the head and catching
 *               up over STRETCH_MS (1.2 s) each way
 * </pre>
 *
 * Cheap: nothing of its own is drawn (the view draws no frame of its own); the arc is an AnimatedVectorDrawable
 * (loading_ring.xml), which Android turns on the RenderThread, so the UI thread does nothing frame by frame and nothing is
 * made a frame. Hidden, it is gone and stopped.
 */
final class LoadingRing extends ViewGroup {
    /** Its size across, design px at 1080p. */
    static final float RING = 48f;
    /** Over a small picture: this share of its shorter side at most. */
    static final float FIT = 0.3f;
    /** Its fades. */
    static final long FADE_IN_MS = 150L, FADE_OUT_MS = 120L;
    /** A stall shows it once it has lasted this long; a start with no first frame once this long has gone by. */
    static final long STALL_SHOW_MS = 1_500L, SWITCH_QUIET_MS = 4_000L;
    /** Once round, and the tail's lag one way (loading_ring_turn.xml, loading_ring_stretch.xml). */
    static final long TURN_MS = 900L, STRETCH_MS = 1200L;

    private final ImageView arc;
    private final AnimatedVectorDrawable turning;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable show = this::show, gone = this::gone;
    /** What it waits on, as last told (a new stream starts the wait again), and what it was told of it. */
    private Object what;
    private boolean loading, retrying, off, framed, finding, blocked;
    /** Waiting now (it comes once its wait has passed: showAfter); up: shown, or fading in. */
    private boolean wanted, up;
    /** Its arc started and not stopped since. */
    private boolean spinning;
    /** This stream's change (uptime ms), its first frame shown, an error since the change. */
    private boolean everFramed, erred;
    private long switchedAt;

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

    /** Over the whole of what it is added to (the film's screen); it centres and sizes itself. */
    static FrameLayout.LayoutParams over() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
    }

    /** Pure: the spinner across (screen px) over a picture w by h: ring, or FIT of its shorter side when that is less. */
    static int across(int w, int h, float ring) {
        return Math.max(0, Math.round(Math.min(ring, Math.min(w, h) * FIT)));
    }

    // ---- what it is told ---------------------------------------------------------------------------------------------

    /**
     * The player's state, each time it changes: what plays (another one starts the wait again), loading (starting, or
     * stalled: a stall waits; a start waits until its first frame), retrying (between tries), off (paused, put away, or
     * nothing playing: no ring).
     */
    void follow(Object stream, boolean loading, boolean retrying, boolean off) {
        boolean fresh = stream != what;
        what = stream;
        // A wait's first frame counts for that wait only: a stall or a try again waits for a picture of its own.
        if (!loading || fresh) framed = false;
        this.loading = loading;
        this.retrying = retrying;
        this.off = off;
        update(fresh);
    }

    /** The picture's first frame shown: the ring goes at once (until the next wait). */
    void firstFrame() {
        if (loading) framed = true;
        everFramed = true;
        update(false);
    }

    /** The stream failed outright (the player's error): the quiet after a change is over; a wait due comes sooner. */
    void erred() {
        if (erred) return;
        erred = true;
        if (wanted && !up) {
            h.removeCallbacks(show);
            h.postDelayed(show, delay());
        }
    }

    /**
     * Pure: how long a wait lasts before the spinner comes: STALL_SHOW_MS, and not before SWITCH_QUIET_MS since the change
     * or the start (sinceSwitch ms ago) unless it failed outright.
     */
    static long showAfter(long sinceSwitch, boolean erred) {
        return Math.max(STALL_SHOW_MS, erred ? 0 : SWITCH_QUIET_MS - Math.max(0, sinceSwitch));
    }

    private long delay() {
        return showAfter(android.os.SystemClock.uptimeMillis() - switchedAt, erred);
    }

    /**
     * What the screen says in the middle (the film player's): words that only say it is on its way ("Finding it…",
     * "Looking in your TorBox…": waiting()) are a wait, shown as the ring instead; any other words (it didn't play) put the
     * ring away, as does covered (a page over the picture).
     */
    void words(String said, boolean covered) {
        boolean w = waiting(said), b = covered || said != null && !said.isEmpty() && !w;
        if (w == finding && b == blocked) return;
        finding = w;
        blocked = b;
        update(false);
    }

    /** Pure: words that only say it is on its way, which the ring replaces: they end "…" ("Finding it…"). */
    static boolean waiting(String said) {
        return said != null && said.endsWith("…");
    }

    /** Pure: whether it waits: not off nor put away, and finding, between tries, or loading without its first frame. */
    static boolean waits(boolean loading, boolean retrying, boolean framed, boolean off, boolean finding, boolean blocked) {
        return !off && !blocked && (finding || retrying || loading && !framed);
    }

    /** A film's player (VodActivity): its own states followed, as the live picture's are by LiveTv. */
    Player.Listener follower() {
        follow(new Object(), false, false, false);
        return new Player.Listener() {
            @Override public void onPlaybackStateChanged(int s) {
                // Idle (an error, a stop) isn't the wait's end: the next copy may follow at once; words say when it is.
                if (s != Player.STATE_IDLE) follow(what, s == Player.STATE_BUFFERING, false, false);
            }

            @Override public void onRenderedFirstFrame() {
                firstFrame();
            }
        };
    }

    /** At once, no fade: the picture put away. */
    void hide() {
        wanted = false;
        h.removeCallbacks(show);
        up = false;
        animate().cancel();
        gone();
    }

    /** Shown now, or fading in (tests and previews). */
    boolean up() {
        return up;
    }

    /** Waiting now, the ring due or up (tests). */
    boolean wanted() {
        return wanted;
    }

    /** Its arc turning now (started, not stopped since). */
    boolean spinning() {
        return spinning;
    }

    /** Tests and previews: the arc. */
    AnimatedVectorDrawable turning() {
        return turning;
    }

    private void update(boolean fresh) {
        if (fresh) {
            switchedAt = android.os.SystemClock.uptimeMillis();
            everFramed = false;
            erred = false;
            if (up) {
                // Live TV: a channel change never has the ring; one up for the channel before goes at once.
                up = false;
                wanted = false;
                h.removeCallbacks(show);
                animate().cancel();
                gone();
            }
        }
        boolean w = waits(loading, retrying, framed, off, finding, blocked);
        if (w == wanted) {
            // Still waiting, on another stream not yet shown: its wait starts again (a quick change shows nothing).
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
        // The screen gone: nothing left to come, nothing turning.
        h.removeCallbacks(show);
        wanted = up = false;
        animate().cancel();
        gone();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override public boolean hasOverlappingRendering() {
        // Faded as it comes and goes without an offscreen layer: it is the arc alone.
        return false;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        int s = across(w, h, Ui.f(RING));
        arc.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int s = arc.getMeasuredWidth(), x = (r - l - s) / 2, y = (b - t - s) / 2;
        arc.layout(x, y, x + s, y + s);
    }

    /** Tests: the view that turns (its AnimatedVectorDrawable runs on the RenderThread on the TV). */
    View arc() {
        return arc;
    }
}
