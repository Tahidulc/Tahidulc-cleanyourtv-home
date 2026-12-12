package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentCallbacks2;
import android.graphics.Bitmap;
import android.util.LruCache;
import android.webkit.WebView;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * What live TV holds while a channel plays for hours: the pictures in memory within their budget in bytes (a share of
 * the Java heap, PicSize.memoryBudget: 19 MB on the TCL's 192, 54 MB on the streamer's 384) and let go as Android asks; the trailers' YouTube page (a WebView,
 * with its scripts and player in the app's own native memory) let go once a channel has played full screen a while, or
 * when memory runs low, instead of being kept from Home or a title page for the rest of the evening (the streamer's log:
 * native memory at 450 MB and the app at nearly 1 GB after the films' pages, swinging by 100 MB back on live TV).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MemoryLetGoTest {
    @After public void after() {
        Trailer.release();
        Pics.trim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
    }

    @Test public void thePicturesKeepToABudgetInBytesTiedToTheHeap() throws Exception {
        long max = Runtime.getRuntime().maxMemory();
        // PicSize.memoryBudget: a tenth of a small heap (the TCL's 192 MB), an eighth to 256 MB, a seventh above; 56 MB most.
        assertTrue("a seventh of the heap at most (or 12 MB): " + Pics.BUDGET, Pics.BUDGET <= Math.max(12L << 20, max / 7));
        assertTrue("56 MB at most: " + Pics.BUDGET, Pics.BUDGET <= 56L << 20);
        // Many more pictures than fit, as the guide and Home would read them: kept to the budget by their bytes.
        java.lang.reflect.Field memF = Pics.class.getDeclaredField("mem");
        memF.setAccessible(true);
        @SuppressWarnings("unchecked") LruCache<Object, Bitmap> mem = (LruCache<Object, Bitmap>) memF.get(null);
        Class<?> keyC = Class.forName("com.gathin.homefieldtv.Pics$Key");
        java.lang.reflect.Constructor<?> make = keyC.getDeclaredConstructor();
        make.setAccessible(true);
        java.lang.reflect.Method set = keyC.getDeclaredMethod("set", String.class, int.class, int.class, int.class);
        set.setAccessible(true);
        long each = 0;
        for (int i = 0; i < 400; i++) {
            Bitmap b = Bitmap.createBitmap(480, 270, Bitmap.Config.RGB_565);
            each = b.getAllocationByteCount();
            mem.put(set.invoke(make.newInstance(), "https://pictures.invalid/" + i + ".jpg", 0, 480, 270), b);
        }
        assertTrue("held within the budget: " + Pics.bytes(), Pics.bytes() <= Pics.BUDGET);
        assertTrue("the budget filled, most of them let go", Pics.bytes() > Pics.BUDGET - 2 * each);
        // Memory running low: half of them let go; the app out of sight: all of them.
        int full = Pics.bytes();
        Pics.trim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);
        assertTrue("half let go: " + Pics.bytes(), Pics.bytes() <= full / 2);
        Pics.trim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
        assertEquals(0, Pics.bytes());
    }

    /** The trailer's WebView left over from Home, a channel then played full screen: let go, destroyed, made again later. */
    @Test public void theTrailersWebViewIsLetGoUnderLiveTv() {
        Trailer.Web web = new Trailer.Web(RuntimeEnvironment.getApplication());
        FrameLayout box = new FrameLayout(RuntimeEnvironment.getApplication());
        box.addView(web.view());
        Trailer.shareForTests(web);
        assertTrue(Trailer.made());
        // What Guard lets go once a channel has played full screen WATCHING_MS.
        Guard.letGo();
        assertFalse("the one player let go", Trailer.made());
        assertEquals("its view out of the window", null, web.view().getParent());
        assertTrue("its WebView destroyed", shadowOf((WebView) web.view()).wasDestroyCalled());
    }

    /** Memory running low: the trailer's WebView let go too, unless a trailer is on the screen. */
    @Test public void memoryRunningLowLetsTheTrailersWebViewGo() {
        Trailer.Web web = new Trailer.Web(RuntimeEnvironment.getApplication());
        Trailer.shareForTests(web);
        assertFalse("not on the screen", Trailer.onScreen());
        com.gathin.homefieldtv.engine.Exec.inline = true;
        org.robolectric.android.controller.ActivityController<TvActivity> tv = org.robolectric.Robolectric.buildActivity(TvActivity.class).setup();
        try {
            tv.get().onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);
            assertFalse(Trailer.made());
            assertTrue(shadowOf((WebView) web.view()).wasDestroyCalled());
        } finally {
            tv.pause().stop().destroy();
            com.gathin.homefieldtv.engine.Exec.inline = false;
        }
    }
}
