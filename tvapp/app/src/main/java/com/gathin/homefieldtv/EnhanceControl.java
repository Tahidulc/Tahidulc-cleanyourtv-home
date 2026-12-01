package com.gathin.homefieldtv;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;

import com.gathin.homefieldtv.prefs.Enhance;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

import java.util.Collections;
import java.util.function.BooleanSupplier;

/**
 * Enhance picture on one player: reads the picture's size, whether it is HDR, whether playback is tunnelled and how the
 * TV is coping (frames dropped, the app's frames late), asks Enhance whether it should be on, and hands the player the
 * effects (or none). Turns itself off for the rest of the sitting when the TV can't keep up. Main thread.
 */
@OptIn(markerClass = UnstableApi.class)
final class EnhanceControl implements AnalyticsListener {
    /** Why Enhance is not applied to the picture now, as the setting shows it ("" when it is, or is off). */
    private static volatile String why = "";

    private final Context app;
    private final ExoPlayer player;
    private final BooleanSupplier lite;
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

    /** Held off on this channel (it was given a new player for going off: adaptive streams change size, never again). */
    private boolean heldOff;

    /** Held off (or let be) on the channel playing now. */
    void holdOff(boolean on) {
        if (heldOff == on) return;
        heldOff = on;
        evaluate();
    }

    /** Run when Enhance goes off after being on: the host's chance to play on with a new player, straight to the screen. */
    void onFreshPlayer(Runnable r) {
        fresh = r;
    }

    EnhanceControl(Context c, ExoPlayer player, BooleanSupplier lite) {
        this.app = c.getApplicationContext();
        this.player = player;
        this.lite = lite;
        player.addAnalyticsListener(this);
    }

    /** What the setting's value says besides the mode: why it isn't applied to the picture on now. */
    static String why() {
        return why;
    }

    /** Settings changed (or a new picture started): decided afresh, the Guard's verdict forgotten. */
    void changed() {
        guard = new Enhance.Guard(SystemClock.elapsedRealtime());
        evaluate();
    }

    void detach() {
        player.removeAnalyticsListener(this);
    }

    /** Whether Enhance is applied to the picture now. */
    boolean on() {
        return applied != null && applied.on;
    }

    @Override public void onVideoInputFormatChanged(@NonNull EventTime t, @NonNull Format f,
                                                    androidx.media3.exoplayer.DecoderReuseEvaluation reuse) {
        evaluate();
    }

    @Override public void onDroppedVideoFrames(@NonNull EventTime t, int count, long elapsedMs) {
        if (!on()) return;
        long now = SystemClock.elapsedRealtime();
        float[] ui = FrameStats.overNow();
        if (guard.onDropped(now, count) | guard.onUi(now, ui[0], (int) ui[1])) evaluate();
    }

    /** Decides from the picture and the TV as they are, and changes the player's effects only if the decision changed. */
    void evaluate() {
        if (heldOff) {
            why = "Enhance stays off on this channel (its picture changes size)";
            return;
        }
        Format f = player.getVideoFormat();
        int w = f == null ? 0 : f.width, h = f == null ? 0 : f.height;
        boolean hdr = f != null && (androidx.media3.common.ColorInfo.isTransferHdr(f.colorInfo)
                || MimeTypes.VIDEO_DOLBY_VISION.equals(f.sampleMimeType));
        boolean tunnelled = PlayerPrefs.tunnelled(app);
        int[] screen = screen();
        // Pixels that aren't square (an anamorphic copy) would come out the wrong shape.
        boolean odd = f != null && Math.abs(f.pixelWidthHeightRatio - 1f) > 0.02f && f.pixelWidthHeightRatio > 0f;
        Enhance.Plan p = odd ? Enhance.decide(PlayerPrefs.enhance(app), 0, 0, screen[0], screen[1], hdr, tunnelled, lite.getAsBoolean(), false)
                : Enhance.decide(PlayerPrefs.enhance(app), w, h, screen[0], screen[1], hdr, tunnelled, lite.getAsBoolean(), guard.tripped());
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

    /** The screen's pixels {width, height}, as the TV's output is set (3840 by 2160 on a 4K TV). */
    private int[] screen() {
        try {
            DisplayManager dm = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
            Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
            Display.Mode m = d.getMode();
            return new int[]{Math.max(m.getPhysicalWidth(), m.getPhysicalHeight()), Math.min(m.getPhysicalWidth(), m.getPhysicalHeight())};
        } catch (RuntimeException e) {
            android.util.DisplayMetrics dm = app.getResources().getDisplayMetrics();
            return new int[]{Math.max(dm.widthPixels, dm.heightPixels), Math.min(dm.widthPixels, dm.heightPixels)};
        }
    }
}
