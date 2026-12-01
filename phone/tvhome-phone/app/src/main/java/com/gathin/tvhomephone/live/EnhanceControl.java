package com.gathin.tvhomephone.live;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;

import java.util.Collections;
import java.util.function.Supplier;

/**
 * Enhance picture on one player: reads the picture's size, whether it is HDR and how the phone is coping (frames
 * dropped), asks Enhance whether it should be on, and hands the player the effects (or none). Turns itself off for the
 * rest of the sitting when the phone can't keep up. Main thread.
 */
@OptIn(markerClass = UnstableApi.class)
final class EnhanceControl implements AnalyticsListener {
    private static final String KEY = "enhance";
    /** Why Enhance is not applied to the picture now, as the setting shows it ("" when it is, or is off). */
    private static volatile String why = "";

    private final Context app;
    private final ExoPlayer player;
    private final Supplier<int[]> screen;
    private Enhance.Guard guard = new Enhance.Guard(SystemClock.elapsedRealtime());
    private Enhance.Plan applied;
    /** Whether effects have ever been handed to this player (Media3 then keeps its effects path for it). */
    private boolean effectsSet;
    /** Asked for a new player when Enhance goes off after being on (null: none asked for). */
    private Runnable fresh;

    /** What the player is told: nothing, the effects, or none any more (and a new player wanted). */
    static final int LEAVE = 0, SET = 1, CLEAR = 2;

    /**
     * Pure: what to tell the player for a plan that is now on or off, given whether effects were ever set on it. Media3
     * sends every frame through OpenGL once any list of effects has been set, an empty one too (its video sink is made
     * whenever the effects are not null), which a 4K picture on a TV's chip can't keep up with: so the effects are only
     * ever set when Enhance is on, and cleared only after they were set.
     */
    static int effectsCall(boolean on, boolean everSet) {
        if (on) return SET;
        return everSet ? CLEAR : LEAVE;
    }

    /** Run when Enhance goes off after being on: the host's chance to play on with a new player, straight to the screen. */
    void onFreshPlayer(Runnable r) {
        fresh = r;
    }

    /** screen: the picture's room in pixels {width, height} (the player view's), or null for the phone's screen. */
    EnhanceControl(Context c, ExoPlayer player, Supplier<int[]> screen) {
        this.app = c.getApplicationContext();
        this.player = player;
        this.screen = screen;
        player.addAnalyticsListener(this);
    }

    /** Enhance picture's choice (Enhance.OFF, AUTO or STRONG): off until turned on. */
    static int mode(Context c) {
        String v = Aspect.prefs(c).get(KEY);
        try {
            return Math.max(Enhance.OFF, Math.min(Enhance.STRONG, v == null ? Enhance.OFF : Integer.parseInt(v)));
        } catch (NumberFormatException e) {
            return Enhance.OFF;
        }
    }

    static void setMode(Context c, int mode) {
        Aspect.prefs(c).put(KEY, String.valueOf(Math.max(Enhance.OFF, Math.min(Enhance.STRONG, mode))));
    }

    /** Why it isn't applied to the picture on now ("" when it is, or is off). */
    static String why() {
        return why;
    }

    /** The choice changed (or a new picture started): decided afresh, the Guard's verdict forgotten. */
    void changed() {
        guard = new Enhance.Guard(SystemClock.elapsedRealtime());
        evaluate();
    }

    void detach() {
        player.removeAnalyticsListener(this);
    }

    boolean on() {
        return applied != null && applied.on;
    }

    @Override public void onVideoInputFormatChanged(@NonNull EventTime t, @NonNull Format f,
                                                    androidx.media3.exoplayer.DecoderReuseEvaluation reuse) {
        evaluate();
    }

    @Override public void onDroppedVideoFrames(@NonNull EventTime t, int count, long elapsedMs) {
        if (on() && guard.onDropped(SystemClock.elapsedRealtime(), count)) evaluate();
    }

    /** Decides from the picture as it is, and changes the player's effects only if the decision changed. */
    void evaluate() {
        Format f = player.getVideoFormat();
        int w = f == null ? 0 : f.width, h = f == null ? 0 : f.height;
        boolean hdr = f != null && (ColorInfo.isTransferHdr(f.colorInfo) || MimeTypes.VIDEO_DOLBY_VISION.equals(f.sampleMimeType));
        // Pixels that aren't square (an anamorphic copy) would come out the wrong shape.
        boolean odd = f != null && f.pixelWidthHeightRatio > 0f && Math.abs(f.pixelWidthHeightRatio - 1f) > 0.02f;
        int[] s = screen == null ? null : screen.get();
        if (s == null || s[0] <= 0 || s[1] <= 0) {
            android.util.DisplayMetrics dm = app.getResources().getDisplayMetrics();
            s = new int[]{Math.max(dm.widthPixels, dm.heightPixels), Math.min(dm.widthPixels, dm.heightPixels)};
        }
        Enhance.Plan p = Enhance.decide(mode(app), odd ? 0 : w, odd ? 0 : h, s[0], s[1], hdr, false, false, guard.tripped());
        why = p.why;
        if (p.equals(applied)) return;
        applied = p;
        switch (effectsCall(p.on, effectsSet)) {
            case SET:
                player.setVideoEffects(EnhanceGl.effects(p));
                effectsSet = true;
                break;
            case CLEAR:
                player.setVideoEffects(Collections.emptyList());
                if (fresh != null) fresh.run();
                break;
            default:
                // Never on for this player: no effects at all, so the picture goes straight to the screen.
                break;
        }
    }
}
