package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import com.gathin.broadcast.OkKey;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** A break intro's way out on the screen: the remote's Back key and "Skip intro", at the foot's right, nowhere else. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class IntroSkipHintTest {
    @Test public void theHintNamesTheBackKeyAndSkip() {
        assertTrue(IntroOverlay.SkipHint.WORDS.startsWith(OkKey.BACK));
        assertTrue(IntroOverlay.SkipHint.WORDS.endsWith("Skip intro"));
    }

    @Test public void itIsDrawnAtTheFootsRightAndStartsUnseen() {
        Context c = RuntimeEnvironment.getApplication();
        IntroOverlay.SkipHint hint = new IntroOverlay.SkipHint(c);
        assertEquals(0f, hint.getAlpha(), 0f);
        hint.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        hint.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        hint.draw(new Canvas(b));
        int right = 0, left = 0;
        for (int y = 0; y < 1080; y += 4) {
            for (int x = 0; x < 1920; x += 4) {
                if (Color.alpha(b.getPixel(x, y)) == 0) continue;
                if (x > 1920 * 0.6f && y > 1080 * 0.8f) right++;
                else left++;
            }
        }
        assertTrue("the hint's pill at the foot's right", right > 50);
        assertEquals("nothing anywhere else", 0, left);
    }
}
