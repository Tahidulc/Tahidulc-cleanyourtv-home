package com.gathin.homefieldtv;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.LogoPack;

/**
 * The channel change's colour wipe, the family's pick of the mock-ups (T1, "Channel change colour wipe", its keyframes
 * t1band and t1reveal): as a channel is changed to full screen, a wide soft-edged band of its own colour (its logo's
 * tile colour, as the guide's channel column has it: ChannelLook.colour), about half the screen, sweeps across from
 * left to right, its logo large on a white rounded tile at its middle; behind its trailing edge the new channel is
 * revealed: its picture once its first frame is up, until then a dark ground in the channel's tint (the ground, a plain
 * view moved with the band). Ahead of the band the picture before stays as it was. A band that has left before the
 * first frame leaves the ground over the screen until it comes (GROUND_HOLD_MS at most; then the last picture, or the
 * ring for a real stall: LoadingRing): no Homefield ring for a change. Then the information panel springs up from the
 * foot as it always does (LiveScreen's pop, a slight overshoot), started as the band leaves (cardDelay). No big channel
 * number or name (the family said no): nothing here draws any words.
 *
 * <pre>
 *   the band     BAND_W 840 x 1080 design px, clear at its edges, the colour from 40 % across, a lighter shade at
 *                80 % (one LinearGradient); its left edge from x -880 to 2100 in WIPE_MS 550 on cubic-bezier(.65, 0,
 *                .35, 1) (the mock-up's ease-in-out)
 *   the reveal   the ground's right edge REVEAL (45 %) into the band, under its full colour, so no hard line shows; it
 *                fades away over FRAME_FADE_MS once the first frame is up (the band sweeping on)
 *   its tile     180 x 180, rounded 36, white, a soft shadow (0 20 60 black 35 %), the channel's logo on its own colour
 *                inside it (Pics.TINT, 144 x 144)
 *   zapping      a change within ZAP_GAP of the one before (Up or Down pressed quickly): no band for it, the one going
 *                lets go at once (its ground stays for the channel landed on until its first frame); once the changes
 *                have stopped for SETTLE_MS, one short band (SHORT_MS 320) for the channel landed on (Gate)
 *   Lite         no sweep and no ground: the colour's soft glow fades up and away at the screen's middle with the tile
 *                in it, LITE_MS 300, drawn as it is (no layer); the last picture held until the new one comes
 * </pre>
 *
 * The stream is never held back for it: LiveScreen starts the channel first and the band only covers the change. Full's
 * band is drawn once into a hardware layer and only moved (its translation: nothing drawn again, nothing made a frame),
 * the ground a plain colour moved with it on the same curve; Lite's few calls are drawn again each frame with kept
 * paints. Idle, both are gone (nothing drawn). Only live channels changed full screen have it, never catch-up or films.
 */
final class ChannelWipe extends View {
    /** The band's sweep, a short band once zapping has stopped, Lite's fade (ms). */
    static final long WIPE_MS = 550, SHORT_MS = 320, LITE_MS = 300;
    /** The ground goes this quickly once the first frame is up, and stays at most this long after a change (ms). */
    static final long FRAME_FADE_MS = 140, GROUND_HOLD_MS = LoadingRing.SWITCH_QUIET_MS;
    /** A change this soon after the one before is zapping; one short band once none has come for SETTLE_MS (ms). */
    static final long ZAP_GAP = 600, SETTLE_MS = 450;
    /** A band let go by zapping fades away this quickly (ms). */
    static final long LET_GO_MS = 90;
    /** The band (design px): its width, where it starts and ends (its left edge), the tile and the logo in it. */
    static final float BAND_W = 840f, FROM_X = -880f, TO_X = 2100f, TILE = 180f, TILE_R = 36f, LOGO = 144f;
    /** The ground's right edge this share into the band (under its full colour), and its width: the whole screen
     *  covered once the band has left. */
    static final float REVEAL = 0.45f, GROUND_W = TO_X + REVEAL * BAND_W;
    /** The ground: near black, a touch of the channel's colour. */
    static final int GROUND_BASE = 0xFF05060A;
    static final float GROUND_TINT = 0.14f;
    /** Lite's glow (design px across) and its tile's place: the screen's middle. */
    static final float GLOW = 640f;
    static final float[] TILE_SHADOW = {20f, 60f, 0f, 89f};
    /** The information panel springs up this far through the band (it starts as the band leaves). */
    static final float CARD_AT = 0.8f;

    /** What a change gets: nothing (zapping), the band, or the short band once zapping has stopped. */
    static final int NONE = 0, BAND = 1, SHORT = 2;

    /**
     * Pure: which changes get a band. The first change after a quiet spell gets the whole band at once; a change within
     * ZAP_GAP of the one before is zapping (no band, the one going let go); once no change has come for SETTLE_MS, one
     * short band for the channel landed on.
     */
    static final class Gate {
        private long last = Long.MIN_VALUE / 4;
        private boolean zapping;

        /** A channel changed to at now (ms): BAND, or NONE while zapping. */
        int changed(long now) {
            boolean quick = now - last < ZAP_GAP;
            last = now;
            zapping = quick;
            return quick ? NONE : BAND;
        }

        /** Checked SETTLE_MS after a change: SHORT once zapping has stopped (once), else NONE. */
        int settled(long now) {
            if (!zapping || now - last < SETTLE_MS) return NONE;
            zapping = false;
            return SHORT;
        }

        boolean zapping() {
            return zapping;
        }

        void reset() {
            last = Long.MIN_VALUE / 4;
            zapping = false;
        }
    }

    /** Pure: the band's left edge (design px) at a share t (0 to 1) of its time, on the mock-up's ease-in-out. */
    static float bandX(float t) {
        return FROM_X + (TO_X - FROM_X) * Bezier.at(Bezier.WIPE, t);
    }

    /** Pure: the ground's left edge (design px) for the band's left edge at x: its right edge REVEAL into the band. */
    static float groundX(float x) {
        return x + REVEAL * BAND_W - GROUND_W;
    }

    /** Pure: Lite's opacity at a share t of its time: up in the first 30 %, held, away over the last 40 %. */
    static float liteAlpha(float t) {
        if (t <= 0f || t >= 1f) return 0f;
        if (t < 0.3f) return Fade.ease(t / 0.3f);
        if (t > 0.6f) return Fade.ease((1f - t) / 0.4f);
        return 1f;
    }

    /** How long after the change the information panel springs up (ms) for a band of this kind on this tier. */
    static long cardDelay(int kind, boolean lite) {
        if (kind != BAND) return 0;
        return Math.round((lite ? LITE_MS * 0.5f : WIPE_MS * CARD_AT));
    }

    private final Gate gate = new Gate();
    /** Behind the band: the new channel's dark ground until its first frame (LiveScreen adds it under the band). */
    private final View ground;
    private final Runnable reveal = this::reveal;
    /** The ground is up, waiting for the first frame. */
    private boolean holding;
    private final Paint band = new Paint(Paint.DITHER_FLAG), tile = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG),
            logo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), inner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Runnable redraw = this::invalidate;
    private final Runnable settle = this::settle;
    private final TimeInterpolator curve = t -> Bezier.at(Bezier.WIPE, t);
    private final ValueAnimator lite = ValueAnimator.ofFloat(0f, 1f);
    /** Lite's share of its time (drawn from it), and whether the band is drawn the Lite way. */
    private float liteK;
    private boolean liteNow;
    private Channel channel;
    private String logoUrl = "";
    private int colour, shaderFor;
    private boolean running;
    /** Tests: the bands and short bands started, and the moment the last began. */
    int bands, shorts;
    long startedAt;
    /** Tests: onDraw's calls. */
    int draws;

    ChannelWipe(Context c) {
        super(c);
        ground = new View(c) {
            // A plain colour faded by itself: no offscreen layer for its fade.
            @Override public boolean hasOverlappingRendering() {
                return false;
            }
        };
        ground.setVisibility(GONE);
        ground.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Shadows.prepare(TILE_SHADOW, TILE_R);
        tile.setColor(0xFFFFFFFF);
        lite.setInterpolator(null);
        lite.addUpdateListener(a -> {
            liteK = (float) a.getAnimatedValue();
            invalidate();
        });
        lite.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (liteNow) done();
            }
        });
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Full's band is one layer, moved; Lite's is drawn as it is, its opacity in its paints (no offscreen pass). */
    @Override public boolean hasOverlappingRendering() {
        return !liteNow;
    }

    /** The ground, for LiveScreen to add under the band (GROUND_W wide, the screen's height). */
    View ground() {
        return ground;
    }

    /** Whether the ground is up, waiting for the new channel's first frame (tests). */
    boolean holding() {
        return holding;
    }

    /**
     * A live channel changed to full screen (its stream already started: the band only covers the change; framed: its
     * first frame already up). Returns how long the information panel waits before it springs up (ms): 0 when no band
     * starts now.
     */
    long changed(Channel c, boolean framed) {
        if (c == null) return 0;
        channel = c;
        int kind = gate.changed(SystemClock.uptimeMillis());
        removeCallbacks(settle);
        if (kind == NONE) {
            // Zapping: no band for this step; the one going lets go (its ground stays for the channel landed on, until
            // its first frame); one short band once it stops.
            letGo();
            if (framed) reveal();
            else if (holding) {
                removeCallbacks(reveal);
                postDelayed(reveal, GROUND_HOLD_MS);
            }
            postDelayed(settle, SETTLE_MS);
            return 0;
        }
        start(c, WIPE_MS, false, framed);
        return cardDelay(BAND, Motion.lite());
    }

    /** The new channel's first frame is up (LiveTv): the ground goes, showing it (the band sweeps on if still going). */
    void framed() {
        reveal();
    }

    /** The ground away: the new picture (or the last one, or the ring for a real stall) shows. */
    void reveal() {
        removeCallbacks(reveal);
        if (!holding) return;
        holding = false;
        if (Exec.inline || !ground.isAttachedToWindow()) {
            groundGone();
            return;
        }
        // Only its opacity fades: its sweep, if still going, goes on with the band's.
        ground.animate().alpha(0f).setDuration(FRAME_FADE_MS).setStartDelay(0).withEndAction(this::groundGone).start();
    }

    private void groundGone() {
        if (holding) return;
        ground.animate().cancel();
        ground.setVisibility(GONE);
        ground.setAlpha(1f);
    }

    private void settle() {
        long now = SystemClock.uptimeMillis();
        int kind = gate.settled(now);
        if (kind == SHORT && channel != null) start(channel, SHORT_MS, true, !holding);
        else if (gate.zapping()) postDelayed(settle, SETTLE_MS);
    }

    /** Whether a band is on the screen now. */
    boolean running() {
        return running;
    }

    /** Gone at once (the screen hidden, catch-up or a film over it). */
    void stop() {
        removeCallbacks(settle);
        removeCallbacks(reveal);
        gate.reset();
        animate().cancel();
        lite.cancel();
        done();
        holding = false;
        groundGone();
    }

    private void start(Channel c, long ms, boolean isShort, boolean framed) {
        if (isShort) shorts++;
        else bands++;
        startedAt = SystemClock.uptimeMillis();
        com.gathin.homefieldtv.engine.ZapClock.mark(com.gathin.homefieldtv.engine.ZapClock.WIPE);
        prepare(c);
        animate().cancel();
        lite.cancel();
        liteNow = Motion.lite();
        running = true;
        setAlpha(1f);
        setVisibility(VISIBLE);
        invalidate();
        if (Exec.inline) {
            if (!framed && !liteNow) holdGround();
            if (!liteNow) ground.setTranslationX(Ui.f(groundX(FROM_X)));
            return;
        }
        if (liteNow) {
            setLayerType(LAYER_TYPE_NONE, null);
            setTranslationX(Ui.f((1920f - BAND_W) / 2f));
            liteK = 0f;
            lite.setDuration(isShort ? Math.min(ms, LITE_MS) : LITE_MS);
            lite.start();
        } else {
            setTranslationX(Ui.f(FROM_X));
            // On its own layer, drawn once and moved (withLayer: a hardware layer for the sweep, let go after).
            animate().translationX(Ui.f(TO_X)).setDuration(ms).setStartDelay(0).setInterpolator(curve).withLayer().withEndAction(this::done).start();
            // The ground behind its trailing edge, moved with it on the same curve (a plain colour: nothing drawn again).
            if (!framed && !holding) holdGround();
            if (holding) {
                ground.setTranslationX(Ui.f(groundX(FROM_X)));
                ground.animate().translationX(Ui.f(groundX(TO_X))).setDuration(ms).setStartDelay(0).setInterpolator(curve).withEndAction(null).start();
            }
        }
    }

    /** The ground up for a change still waiting for its first frame (GROUND_HOLD_MS at most). */
    private void holdGround() {
        holding = true;
        ground.animate().cancel();
        ground.setBackgroundColor(Theme.mix(GROUND_BASE, colour, GROUND_TINT) | 0xFF000000);
        ground.setAlpha(1f);
        ground.setVisibility(VISIBLE);
        removeCallbacks(reveal);
        postDelayed(reveal, GROUND_HOLD_MS);
    }

    /** Zapping: the band on screen fades away at once. */
    private void letGo() {
        if (!running) return;
        animate().cancel();
        lite.cancel();
        if (Exec.inline) {
            done();
            return;
        }
        animate().alpha(0f).setDuration(LET_GO_MS).setStartDelay(0).withLayer().withEndAction(this::done).start();
        // Its ground, if up, stops where it got to and covers the screen for the channel landed on.
        if (holding) {
            ground.animate().cancel();
            ground.setTranslationX(0f);
        }
    }

    private void done() {
        running = false;
        liteK = 0f;
        setVisibility(GONE);
        setAlpha(1f);
    }

    /** The band's colours and logo for a channel: its shader made when the colour changes (never while it moves). */
    private void prepare(Channel c) {
        int base = ChannelLook.colour(c);
        if (base == 0) {
            Logos.Tint t = ChannelLook.tint(c);
            base = t != null ? t.row : Logos.Tint.WAITING.row;
        }
        colour = base | 0xFF000000;
        logoUrl = LogoPack.url(c);
        int key = colour ^ (Motion.lite() ? 0x5A5A5A5A : 0) ^ Math.round(Ui.f(BAND_W)) * 31;
        if (key != shaderFor) {
            shaderFor = key;
            float w = Ui.f(BAND_W);
            int light = Theme.mix(colour, 0xFFFFFFFF, 0.16f) | 0xFF000000;
            band.setShader(new LinearGradient(0, 0, w, 0, new int[]{colour & 0x00FFFFFF, colour, light, light & 0x00FFFFFF},
                    new float[]{0f, 0.4f, 0.8f, 1f}, Shader.TileMode.CLAMP));
            float g = Ui.f(GLOW) / 2f;
            glow.setShader(new RadialGradient(w / 2f, Ui.f(540f), g, new int[]{Palette.alpha(colour, 0xE6), Palette.alpha(colour, 0x8C), colour & 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        }
        inner.setColor(colour);
        if (!Exec.inline) Logos.prefetch(logoUrl, Ui.f(LOGO), Ui.f(LOGO));
    }

    /** Previews and tests: the band as it is ms into a sweep (Full) or a fade (Lite), without the animators. */
    void previewAt(Channel c, long ms, boolean liteTier) {
        // The band's colours made once for its channel (as a sweep makes them once as it starts).
        if (c != channel || liteTier != liteNow) prepare(c);
        channel = c;
        liteNow = liteTier;
        running = true;
        setVisibility(VISIBLE);
        setAlpha(1f);
        if (liteTier) {
            setTranslationX(Ui.f((1920f - BAND_W) / 2f));
            liteK = Math.max(0f, Math.min(1f, ms / (float) LITE_MS));
        } else {
            float x = bandX(Math.min(1f, ms / (float) WIPE_MS));
            setTranslationX(Ui.f(x));
            ground.setTranslationX(Ui.f(groundX(x)));
        }
    }

    /** Previews: the ground up (as for a change still without its first frame) or away. */
    void previewGround(boolean up) {
        if (up) {
            holdGround();
            removeCallbacks(reveal);
        } else {
            holding = false;
            groundGone();
        }
    }

    @Override protected void onDraw(Canvas c) {
        draws++;
        if (!running) return;
        float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
        int a = 255;
        if (liteNow) {
            a = Math.round(255 * liteAlpha(liteK));
            if (a <= 0) return;
            float g = Ui.f(GLOW) / 2f;
            glow.setAlpha(a);
            c.drawRect(cx - g, Ui.f(540f) - g, cx + g, Ui.f(540f) + g, glow);
        } else {
            c.drawRect(0, 0, w, h, band);
        }
        // The white tile at the band's middle, the logo on its own colour in it.
        float t = Ui.f(TILE), tr = Ui.f(TILE_R);
        r.set(cx - t / 2f, cy - t / 2f, cx + t / 2f, cy + t / 2f);
        Shadows.draw(c, r, tr, TILE_SHADOW, a / 255f);
        tile.setAlpha(a);
        c.drawRoundRect(r, tr, tr, tile);
        float l = Ui.f(LOGO);
        r.set(cx - l / 2f, cy - l / 2f, cx + l / 2f, cy + l / 2f);
        Bitmap b = logoUrl.isEmpty() ? null : Pics.get(logoUrl, Math.round(l), Math.round(l), Pics.TINT, redraw);
        if (b != null) {
            logo.setAlpha(a);
            c.drawBitmap(b, r.centerX() - b.getWidth() / 2f, r.centerY() - b.getHeight() / 2f, logo);
        } else {
            // No logo (or not read yet): its colour's tile alone, no name or number.
            inner.setAlpha(a);
            c.drawRoundRect(r, l * Logos.RADIUS, l * Logos.RADIUS, inner);
        }
    }
}
