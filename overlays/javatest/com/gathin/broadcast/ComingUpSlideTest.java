package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The slide between Coming up's panels (ComingUp.Slide): Left and Right glide the ring, the lift and the row in
 * SLIDE_MS, fast at first and slowing to a stop, from wherever they are when sent again, and are there at once in the
 * lighter tier; how much each panel is lit as the focus passes.
 */
public class ComingUpSlideTest {
    private static final float E = 1e-4f;

    @Test public void theEaseSlowsToAStop() {
        assertEquals(0f, ComingUp.decel(0f), E);
        assertEquals(0.75f, ComingUp.decel(0.5f), E);
        assertEquals(1f, ComingUp.decel(1f), E);
        assertEquals(0f, ComingUp.decel(-1f), E);
        assertEquals(1f, ComingUp.decel(2f), E);
        // Each step covers less ground than the one before.
        float last = Float.MAX_VALUE;
        for (int i = 0; i < 10; i++) {
            float step = ComingUp.decel((i + 1) / 10f) - ComingUp.decel(i / 10f);
            assertTrue(step < last);
            assertTrue(step > 0f);
            last = step;
        }
    }

    @Test public void itGlidesInTwoHundredAndTwentyMilliseconds() {
        assertEquals(220L, ComingUp.SLIDE_MS);
        ComingUp.Slide s = new ComingUp.Slide(0f);
        s.to(400f, 1000L);
        assertEquals(0f, s.at(1000L), E);
        assertEquals(400f * 0.75f, s.at(1110L), E);
        assertEquals(400f * ComingUp.decel(55f / 220f), s.at(1055L), E);
        assertEquals(400f * ComingUp.decel(165f / 220f), s.at(1165L), E);
        assertTrue(s.moving(1219L));
        assertEquals(400f, s.at(1220L), E);
        assertFalse(s.moving(1220L));
        assertEquals(400f, s.at(5000L), E);
        assertEquals(400f, s.target(), E);
    }

    @Test public void aSecondPressGlidesOnFromWhereItIs() {
        ComingUp.Slide s = new ComingUp.Slide(0f);
        s.to(1f, 0L);
        float mid = s.at(110L);
        assertEquals(0.75f, mid, E);
        s.to(2f, 110L);
        // No jump: it carries on from 0.75.
        assertEquals(mid, s.at(110L), E);
        assertEquals(mid + (2f - mid) * 0.75f, s.at(220L), E);
        assertEquals(2f, s.at(330L), E);
        // Sent where it is going already: nothing starts again.
        float was = s.at(300L);
        s.to(2f, 300L);
        assertEquals(was, s.at(300L), E);
        assertEquals(2f, s.at(330L), E);
        // Back the other way at once.
        s.to(1f, 400L);
        assertTrue(s.at(450L) < 2f && s.at(450L) > 1f);
    }

    @Test public void thereAtOnceWhenJumped() {
        ComingUp.Slide s = new ComingUp.Slide(3f);
        s.to(5f, 0L);
        s.jump(1f);
        assertEquals(1f, s.at(10L), E);
        assertFalse(s.moving(10L));
    }

    @Test public void aLengthOfItsOwn() {
        ComingUp.Slide s = new ComingUp.Slide(0f).length(100L);
        s.to(10f, 0L);
        assertEquals(7.5f, s.at(50L), E);
        assertEquals(10f, s.at(100L), E);
    }

    @Test public void thePanelsLiftFollowsTheGlidingFocus() {
        assertEquals(1f, ComingUp.lit(2, 2f), E);
        assertEquals(0f, ComingUp.lit(1, 2f), E);
        assertEquals(0.25f, ComingUp.lit(1, 1.75f), E);
        assertEquals(0.75f, ComingUp.lit(2, 1.75f), E);
        assertEquals(0f, ComingUp.lit(0, 3f), E);
        // Halfway, both panels half lit: the ring between them.
        ComingUp.Slide f = new ComingUp.Slide(0f);
        f.to(1f, 0L);
        float at = f.at(110L);
        assertEquals(1f, ComingUp.lit(0, at) + ComingUp.lit(1, at), E);
    }

    @Test public void theRowSlidesToKeepTheFocusInSight() {
        // Three across in the TV's corner, eight panels: moving right past the third slides the row by one panel's step.
        assertEquals(3, ComingUp.ACROSS);
        int first = ComingUp.first(3, 8, ComingUp.ACROSS, 0);
        assertEquals(1, first);
        float step = (ComingUpArt.W + 2 * ComingUpArt.RING + ComingUp.GAP) * ComingUp.POP_SCALE;
        ComingUp.Slide row = new ComingUp.Slide(0f);
        row.to(first * step, 0L);
        assertEquals(0f, row.at(0L), E);
        assertEquals(step * 0.75f, row.at(110L), E);
        assertEquals(step, row.at(220L), E);
    }
}
