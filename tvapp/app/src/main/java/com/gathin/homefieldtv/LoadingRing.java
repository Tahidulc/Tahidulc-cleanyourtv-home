package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;

/**
 * The wait for a picture, in place of words ("Reconnecting…", "Loading…", "Finding it…"): a thin white arc with a soft
 * tail turning round Homefield's mark (the top bar's, Dark.mark), on a very soft dark halo, in the middle of the picture.
 * The live picture (LiveTv: a channel starting, a stall, a try again, a programme from the archive) and the film player
 * (VodActivity) show it; the phone has the same ring.
 *
 * <pre>
 *   sizes (design px)   the ring RING (112) across with a 5 wide arc, the mark MARK (48) inside it, the halo HALO (240);
 *                       smaller over a small picture (the guide's): the halo FIT (0.45) of its shorter side at most
 *   comes               the film player's: once a wait has lasted SHOW_AFTER_MS (380 ms). Live TV's (live(): the
 *                       family, "I don't like it when I'm switching channels that the Homefield logo comes up"): never
 *                       for a channel change (the wipe's ending or the last picture is held instead), only for a real
 *                       stall (a reconnect, or the picture stalling after its first frame) once it has lasted
 *                       STALL_SHOW_MS (1.5 s), and never within SWITCH_QUIET_MS (4 s) of a change unless the change
 *                       failed outright (an error); a change while it shows puts it away at once. Faded in over
 *                       FADE_IN_MS (240 ms)
 *   goes                the moment the first frame shows (or the picture plays on, fails, pauses or is put away): faded
 *                       out over FADE_OUT_MS (160 ms), its turning stopped
 *   motion              once round every TURN_MS (0.9 s), evenly; the tail lagging back up to 50° behind the head and
 *                       catching up over STRETCH_MS (1.2 s) each way, so the arc's length eases in and out. The mark
 *                       stays still (breathing it would be the UI thread's work every frame)
 *   words               none while it waits, however long: the ring turning says something is going on; a real failure
 *                       has its words, as before ("This channel isn't working right now", "It didn't play. OK to try
 *                       again.")
 * </pre>
 *
 * Cheap on the TCL, in Full and Lite alike: the halo and the mark are drawn once (the view's display list, never recorded
 * again while it turns: only its opacity changes as it fades); the arc is an AnimatedVectorDrawable (loading_ring.xml),
 * whose turn and stretch Android runs on the RenderThread on a hardware canvas, so the UI thread does nothing frame by
 * frame. Hidden, it is stopped.
 */
final class LoadingRing extends ViewGroup {
    /** Its sizes, design px at 1080p: the ring across, the mark inside it, the halo behind them. */
    static final float RING = 112f, MARK = 48f, HALO = 240f;
    /** Over a small picture: the halo this share of its shorter side at most. */
    static final float FIT = 0.45f;
    /** The wait before it comes, and its fades. */
    static final long SHOW_AFTER_MS = 380L, FADE_IN_MS = 240L, FADE_OUT_MS = 160L;
    /** Live TV: a stall shows the ring once it has lasted this long, and never this soon after a change (no error). */
    static final long STALL_SHOW_MS = 1_500L, SWITCH_QUIET_MS = 4_000L;
    /** Once round, and the tail's lag one way (loading_ring_turn.xml, loading_ring_stretch.xml). */
    static final long TURN_MS = 900L, STRETCH_MS = 1200L;
    /** The halo's darkness from its middle out: dark enough under the arc for a bright picture, gone at its edge. */
    static final int[] HALO_COLOURS = {0x8C000000, 0x73000000, 0x33000000, 0x00000000};
    static final float[] HALO_STOPS = {0f, 0.55f, 0.78f, 1f};

    private final ImageView arc;
    private final AnimatedVectorDrawable turning;
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG), amber = Ui.fill(Cine.AMBER), ink = Ui.fill(Cine.AMBER_INK);
    private float haloFor = -1f;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable show = this::show, gone = this::gone;
    /** What it waits on, as last told (a new stream starts the wait again), and what it was told of it. */
    private Object what;
    private boolean loading, retrying, off, framed, finding, blocked;
    /** Waiting now (it comes once SHOW_AFTER_MS have passed); up: shown, or fading in. */
    private boolean wanted, up;
    /** Its arc started and not stopped since. */
    private boolean spinning;
    /** Live TV's rule (live()); this stream's change (uptime ms), its first frame shown, an error since the change. */
    private boolean live, everFramed, erred;
    private long switchedAt;

    LoadingRing(Context c) {
        super(c);
        setWillNotDraw(false);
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

    /** Pure: the halo across (screen px) over a picture w by h: HALO, or FIT of its shorter side when that is less. */
    static int across(int w, int h, float halo) {
        return Math.max(0, Math.round(Math.min(halo, Math.min(w, h) * FIT)));
    }

    private int across() {
        return across(getWidth(), getHeight(), Ui.f(HALO));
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

    /** Live TV's rule: no ring for a channel change, only for a real stall (STALL_SHOW_MS, never within SWITCH_QUIET_MS). */
    void live() {
        live = true;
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
     * Pure: how long a wait lasts before the ring comes. The film player's: SHOW_AFTER_MS. Live TV's: STALL_SHOW_MS, and
     * not before SWITCH_QUIET_MS since the change (sinceSwitch ms ago) unless it failed outright.
     */
    static long showAfter(boolean live, long sinceSwitch, boolean erred) {
        if (!live) return SHOW_AFTER_MS;
        return Math.max(STALL_SHOW_MS, erred ? 0 : SWITCH_QUIET_MS - Math.max(0, sinceSwitch));
    }

    private long delay() {
        return showAfter(live, android.os.SystemClock.uptimeMillis() - switchedAt, erred);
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
            if (live && up) {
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
        // Faded as it comes and goes without an offscreen layer: its parts are faded each by itself.
        return false;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        int s = Math.round(across(w, h, Ui.f(HALO)) * RING / HALO);
        arc.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        setMeasuredDimension(w, h);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int s = arc.getMeasuredWidth(), x = (r - l - s) / 2, y = (b - t - s) / 2;
        arc.layout(x, y, x + s, y + s);
    }

    /** The halo and the mark, drawn once: the arc (a child) turns over them by itself. */
    @Override protected void onDraw(@NonNull Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, a = across();
        if (a <= 0) return;
        float r = a / 2f;
        if (haloFor != r) {
            halo.setShader(new RadialGradient(cx, cy, r, HALO_COLOURS, HALO_STOPS, Shader.TileMode.CLAMP));
            haloFor = r;
        }
        c.drawCircle(cx, cy, r, halo);
        float s = a * MARK / HALO;
        Dark.mark(c, cx - s / 2f, cy - s / 2f, s, amber, ink);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        haloFor = -1f;
    }

    /** Tests: the view that turns (its AnimatedVectorDrawable runs on the RenderThread on the TV). */
    View arc() {
        return arc;
    }
}
