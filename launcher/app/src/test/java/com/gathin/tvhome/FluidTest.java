package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.view.View;
import android.widget.FrameLayout;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;

/**
 * Fluid's springs belong to their view. A spring holds the view it moves, so a table of them in a static of the class
 * (even one with weak keys) kept every view ever sprung, and the page around it with its pictures, for as long as the
 * launcher ran (5.10 to 5.83: its memory grew by a page's posters each time one was opened).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FluidTest {
    @Test
    public void aSpringIsKeptOnItsViewAndRetargetedNotMadeAgain() {
        View v = new View(RuntimeEnvironment.getApplication());
        assertNull(Fluid.springs(v, false));
        SpringAnimation a = Fluid.spring(v, DynamicAnimation.SCALE_X, 1.07f);
        SpringAnimation b = Fluid.spring(v, DynamicAnimation.SCALE_X, 1f);
        assertSame("the same property's spring carries on to the new end", a, b);
        SpringAnimation c = Fluid.spring(v, DynamicAnimation.SCALE_Y, 1.07f);
        Map<DynamicAnimation.ViewProperty, SpringAnimation> mine = Fluid.springs(v, false);
        assertNotNull(mine);
        assertEquals(2, mine.size());
        assertSame(a, mine.get(DynamicAnimation.SCALE_X));
        assertSame(c, mine.get(DynamicAnimation.SCALE_Y));
        // another view's springs are its own
        View w = new View(RuntimeEnvironment.getApplication());
        assertNull(Fluid.springs(w, false));
        Fluid.stop(w, DynamicAnimation.SCALE_X);   // none: nothing to stop, nothing made
        assertNull(Fluid.springs(w, false));
        a.cancel();
        c.cancel();
    }

    @Test
    public void stopEndsARunningSpringWhereItIs() {
        View v = new View(RuntimeEnvironment.getApplication());
        SpringAnimation s = Fluid.spring(v, DynamicAnimation.TRANSLATION_Y, -40f);
        Fluid.stop(v, DynamicAnimation.TRANSLATION_Y);
        assertFalse(s.isRunning());
    }

    /** Nothing of a view is held by the class: no static of Fluid's is a table or a list (its springs are on the views). */
    @Test
    public void fluidHasNoTableOfItsOwn() {
        for (Field f : Fluid.class.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            assertFalse(f.getName() + " would hold the views it is given", Map.class.isAssignableFrom(f.getType())
                    || Collection.class.isAssignableFrom(f.getType()) || View.class.isAssignableFrom(f.getType()));
        }
    }

    /** A page that was sprung in, and a poster in it that was sprung on focus, are let go once nothing else holds them. */
    @Test
    public void aSprungPageIsCollectedOnceItIsClosed() throws Exception {
        WeakReference<View> page = sprungPage();
        for (int i = 0; i < 40 && page.get() != null; i++) {
            System.gc();
            System.runFinalization();
            Thread.sleep(25);
        }
        assertNull("the page a spring moved is still held after it closed", page.get());
    }

    private static WeakReference<View> sprungPage() {
        FrameLayout layer = new FrameLayout(RuntimeEnvironment.getApplication());
        View poster = new View(RuntimeEnvironment.getApplication());
        layer.addView(poster);
        SpringAnimation a = Fluid.spring(layer, DynamicAnimation.TRANSLATION_Y, 0f);
        SpringAnimation b = Fluid.spring(poster, DynamicAnimation.SCALE_X, 1.07f, Fluid.STIFF_SMALL, Fluid.DAMP_SMALL);
        // the page closes: its springs end (as they do by themselves a moment after they start)
        a.cancel();
        b.cancel();
        return new WeakReference<>(layer);
    }
}
