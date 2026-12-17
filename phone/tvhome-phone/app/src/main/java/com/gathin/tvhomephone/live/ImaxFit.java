package com.gathin.tvhomephone.live;

import android.animation.ValueAnimator;
import android.view.SurfaceView;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.OptIn;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.PlayerView;

/**
 * IMAX on a phone's player view: the picture fitted as ever, then grown about its middle (over about 300 ms) until it
 * fills the view at IMAX's 1.90:1 reframing (Imax.layout, with the view as the frame: a phone's screen is wider than
 * 1.90:1 on its side and the view clips what is grown past it). While it is on, the picture is looked at every few
 * seconds for bars baked into the video (ImaxScan), and grown past them. Main thread.
 */
@OptIn(markerClass = UnstableApi.class)
final class ImaxFit implements ImaxScan.Host {
    private final PlayerView view;
    private ImaxScan scan;
    private boolean on;
    private float shape, scale = 1f;
    private ValueAnimator anim;

    ImaxFit(PlayerView view) {
        this.view = view;
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (on && (r - l != or - ol || b - t != ob - ot)) apply(false);
        });
    }

    /** The grown size now (1 when IMAX is off). */
    float scale() {
        return scale;
    }

    /** IMAX turned on or off (animated when asked). */
    void set(boolean imax, boolean animate) {
        if (imax == on) return;
        on = imax;
        shape = 0f;
        if (on) {
            if (scan == null && view.getVideoSurfaceView() instanceof SurfaceView) {
                scan = new ImaxScan((SurfaceView) view.getVideoSurfaceView(), this);
            }
            if (scan != null) {
                scan.reset();
                scan.start();
            }
        } else if (scan != null) {
            scan.stop();
        }
        apply(animate);
    }

    /** The player closing: the scan stopped and its thread ended (one was left behind for every film otherwise). */
    void stop() {
        if (scan != null) scan.release();
        scan = null;
        if (anim != null) anim.cancel();
    }

    /** The picture's shape or size changed (a new stream, another copy): its bars looked for afresh. */
    void videoChanged() {
        shape = 0f;
        if (scan != null) scan.reset();
        if (on) apply(false);
    }

    @Override public float videoAspect() {
        Player p = view.getPlayer();
        if (p == null) return 0f;
        VideoSize v = p.getVideoSize();
        return v.width > 0 && v.height > 0 ? v.width * v.pixelWidthHeightRatio / v.height : 0f;
    }

    @Override public void shape(float contentAspect) {
        shape = contentAspect;
        apply(true);
    }

    /** The size the picture should be, against the size it is fitted at. */
    private float target() {
        if (!on) return 1f;
        int w = view.getWidth(), h = view.getHeight();
        float va = videoAspect();
        if (w <= 0 || h <= 0 || va <= 0f) return 1f;
        Imax.Layout l = Imax.layout(true, va, shape, w, h);
        float fitW = Math.min(w, h * va);
        return Math.max(1f, l.videoW / fitW);
    }

    private void apply(boolean animate) {
        View f = view.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        if (f == null) return;
        float to = target();
        if (anim != null) anim.cancel();
        if (!animate || Math.abs(to - scale) < 0.001f || !view.isAttachedToWindow()) {
            scale = to;
            f.setScaleX(to);
            f.setScaleY(to);
            return;
        }
        float from = scale;
        anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(Imax.ANIMATE_MS);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            scale = (float) a.getAnimatedValue();
            f.setScaleX(scale);
            f.setScaleY(scale);
        });
        anim.start();
    }
}
