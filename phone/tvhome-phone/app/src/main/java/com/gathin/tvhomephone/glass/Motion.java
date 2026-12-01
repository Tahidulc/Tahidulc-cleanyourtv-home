package com.gathin.tvhomephone.glass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.provider.Settings;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * The five animations the family chose from the mock-ups (PhoneSwipe, PhonePull, PhoneSheet, PhoneGoal, TabletMorph):
 * their curves, as the mock-ups' cubic-beziers, and their timings. The mock-ups loop slowly to be watched, so their
 * phases run on the phone at PACE of their length (the tablet's grow is the 0.45 s asked for). Each animation moves
 * only a view's transform, alpha or bounds, so the RenderThread draws it, and none makes anything per frame. With
 * Android's "Remove animations" (Accessibility) on, each goes straight to where it ends.
 */
public final class Motion {
    private Motion() {}

    /** The share of a mock-up's phase it takes on the phone. */
    public static final float PACE = 0.45f;

    /** PhoneSwipe's picture out: ease in and out. */
    public static final Interpolator OUT = new PathInterpolator(0.65f, 0f, 0.35f, 1f);
    /** PhoneSwipe's picture in: a gentle bounce past and back. */
    public static final Interpolator BOUNCE = new PathInterpolator(0.34f, 1.3f, 0.64f, 1f);
    /** PhonePull's list springing back, a slight overshoot. */
    public static final Interpolator SPRING = new PathInterpolator(0.34f, 1.2f, 0.64f, 1f);
    /** PhoneSheet's sheet springing up. */
    public static final Interpolator SHEET = new PathInterpolator(0.34f, 1.35f, 0.64f, 1f);
    /** PhoneGoal's new score popping in. */
    public static final Interpolator POP = new PathInterpolator(0.34f, 1.5f, 0.64f, 1f);
    /** TabletMorph's grow, and PhonePull's dial: quick, then settling. */
    public static final Interpolator GROW = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    /** CSS's ease-out (the words, the rows, the badge). */
    public static final Interpolator EASE_OUT = new PathInterpolator(0f, 0f, 0.58f, 1f);

    /** Tests: as if "Remove animations" were on (true) or off (false); null reads the phone. */
    public static Boolean forced;

    /** Whether the phone asks for no animations: Remove animations, or the animator duration scale at off. */
    public static boolean reduced(Context c) {
        if (forced != null) return forced;
        if (!ValueAnimator.areAnimatorsEnabled()) return true;
        if (c == null) return false;
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Pure: a mock-up's phase (seconds) on the phone, in ms. */
    public static long ms(float mockSeconds) {
        return Math.round(mockSeconds * 1000f * PACE);
    }
}
