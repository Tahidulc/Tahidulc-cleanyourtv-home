package com.gathin.homefieldtv;

/**
 * How lifted the card the remote is on is, and the ones it left, on 07's springy Glide (Look07.LIFT_MS, BOUNCE): the
 * new one lifts toward you with the mock-ups' small overshoot as the old ones settle back, each from wherever it was
 * (back and forth quickly, a card turns smoothly, never jumping). Up to TRAIL cards left settle at once, so a run of
 * presses down a list leaves a soft wake rather than a card dropping flat mid-way (its glow and ring popping off); when
 * more are settling, the one nearest rest gives up its place. Asked once a frame by the view drawing the cards; in
 * previews and tests everything is in place at once.
 *
 * <pre>
 *   Lift07 lift = new Lift07();                        one per row (or screen), kept with the view
 *   if (lift.step(focusedItem)) postInvalidateOnAnimation();   once a frame, with what the remote is on (null: none)
 *   float up = lift.of(item);                          0 resting, 1 lifted (a little past 1 as it overshoots)
 * </pre>
 */
final class Lift07 {
    /** How many of the ones left may still be settling back, each on its own glide. */
    static final int TRAIL = 3;
    private Object on;
    private Glide up = spring();
    /** The ones left, still settling (null: a free place), each with its glide (one glide a place, never made again). */
    private final Object[] was = new Object[TRAIL];
    private final Glide[] down = new Glide[TRAIL];

    Lift07() {
        for (int i = 0; i < TRAIL; i++) down[i] = spring();
    }

    static Glide spring() {
        Glide g = new Glide(Look07.LIFT_MS, 100f).springy(Look07.BOUNCE, Look07.BOUNCE_KICK);
        g.jump(0f);
        return g;
    }

    /** The frame's step, with what the remote is on now; true while any is still moving. */
    boolean step(Object focus) {
        if (focus != on) {
            int s = -1;
            if (focus != null) for (int i = 0; i < TRAIL; i++) if (was[i] == focus) s = i;
            Glide g;
            if (s >= 0) {
                // Back to one it left: its own lift turns round, from where it is.
                g = down[s];
            } else {
                // A new one lifts from rest, on a free place's glide (else the one nearest rest gives up its place).
                s = place(was, down);
                g = down[s];
                g.jump(0f);
            }
            // The one left settles from wherever it was.
            down[s] = up;
            was[s] = on;
            if (on != null) up.to(0f);
            up = g;
            on = focus;
            up.to(focus == null ? 0f : 1f);
        }
        boolean moving = up.step();
        for (int i = 0; i < TRAIL; i++) {
            if (was[i] == null) continue;
            if (down[i].step()) moving = true;
            else if (Math.abs(down[i].value()) < 0.001f) was[i] = null;
        }
        return moving;
    }

    /** A place for one more settling: a free one, else the one nearest rest (its card lands there). */
    static int place(Object[] was, Glide[] down) {
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < was.length; i++) {
            if (was[i] == null) return i;
            float v = Math.abs(down[i].value());
            if (v < least) {
                least = v;
                best = i;
            }
        }
        return best;
    }

    /** An item's lift: 0 resting to 1 where the remote is (overshooting a little on its way). */
    float of(Object item) {
        if (item == null) return 0f;
        if (item == on) return up.value();
        for (int i = 0; i < TRAIL; i++) if (was[i] == item) return down[i].value();
        return 0f;
    }

    /** What the remote is on, as last stepped. */
    Object on() {
        return on;
    }
}
