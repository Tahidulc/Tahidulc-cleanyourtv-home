package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.PicSources;
import com.gathin.broadcast.SkyListing;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.MadeUpGuide;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Homefield TV's programme pictures kept quick: the look-ups' order (what a screen asks for first, the newest first;
 * the warm-up and the checks after, waiting while a stream starts or the remote moves fast), each picture read at the
 * width it is drawn (a larger copy already on disk used instead of fetching), and the pictures found last time shown at
 * once when the app is opened again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class QuickPicturesTest {
    @Test public void askedFirstNewestFirstThenTheWarmUpThenTheChecksUnlessPaused() {
        PicQueue q = new PicQueue();
        Runnable warm1 = () -> { }, warm2 = () -> { }, check = () -> { }, asked1 = () -> { }, asked2 = () -> { };
        q.warm(warm1);
        q.check(check);
        q.warm(warm2);
        q.ask(asked1);
        q.ask(asked2);
        // Paused (a stream starting, the remote moving fast): only what a screen asked for, the newest first.
        assertSame(asked2, q.next(true));
        assertSame(asked1, q.next(true));
        assertNull(q.next(true));
        assertTrue(q.waitingForPause());
        // Then the warm-up in its order, then the checks.
        assertSame(warm1, q.next(false));
        assertSame(warm2, q.next(false));
        assertSame(check, q.next(false));
        assertNull(q.next(false));
        // The warm-up keeps its newest WARM_MAX.
        Runnable first = () -> { };
        q.warm(first);
        Runnable dropped = null;
        for (int i = 0; i < PicQueue.WARM_MAX; i++) {
            Runnable r = q.warm(() -> { });
            if (r != null) dropped = r;
        }
        assertSame(first, dropped);
    }

    @Test public void theRemoteMovingOrAStreamStartingPausesTheWarmUp() {
        ProgrammePictures.remoteMoved();
        assertTrue(ProgrammePictures.paused());
    }

    @Test public void aPictureIsReadAtTheWidthDrawnOrFromALargerCopyOnDisk() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Pics.init(app);
        String sky = SkyListing.picture("made-up-id", 640);
        // A guide cell: Sky's smallest.
        assertEquals(SkyListing.picture("made-up-id", 320), Pics.sized(sky, 600, 86));
        // The 1280 already on disk (the panel read it): the cell reads that one, nothing fetched.
        java.lang.reflect.Method name = Pics.class.getDeclaredMethod("name", String.class);
        name.setAccessible(true);
        // Pics' own folder (made once, by the first test to start it).
        java.lang.reflect.Field disk = Pics.class.getDeclaredField("disk");
        disk.setAccessible(true);
        File dir = (File) disk.get(null);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File f = new File(dir, (String) name.invoke(null, SkyListing.picture("made-up-id", 1280)));
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(new byte[]{1, 2, 3});
        }
        assertEquals(SkyListing.picture("made-up-id", 1280), Pics.sized(sky, 600, 86));
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        // Others as they are.
        assertEquals("https://img.invalid/a.jpg", Pics.sized("https://img.invalid/a.jpg", 600, 86));
    }

    @Test public void thePicturesFoundLastTimeAreShownAtOnce() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Channel ch = new Channel("g:9001", "UK: Made Up One", "UK| Entertainment", "", "http://provider.invalid/1.ts", "", null, null, 1);
        long t = System.currentTimeMillis() - System.currentTimeMillis() % 3600_000L;
        Guide.Schedule s = MadeUpGuide.titled(new long[]{t}, new long[]{t + 3600_000L}, new String[]{"Harbour Lights"});
        String chain = PicSources.chain("https://img.invalid/epg/harbour.jpg", PicSources.genre(PicSources.NEWS));
        ProgrammePictures.newSessionForTests(app);
        File dir = new File(app.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, "pictures.tsv"))) {
            o.write((ProgrammePictures.keptKey(ch, s, 0) + "\t" + chain + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        // Not read yet: asked for; its look-up finds it kept, nothing asked of any catalogue.
        assertNull(ProgrammePictures.get(app, ch, s, 0, null));
        long t0 = System.currentTimeMillis();
        String got = null;
        while (got == null && System.currentTimeMillis() - t0 < 10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            got = ProgrammePictures.peek(ch, s, 0);
            Thread.sleep(5);
        }
        assertEquals(chain, got);
        // The next session reads it at once, without asking.
        ProgrammePictures.newSessionForTests(app);
        ProgrammePictures.get(app, ch, s, 0, null);
        t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < 2_000 && ProgrammePictures.peek(ch, s, 0) == null) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            Thread.sleep(5);
        }
        assertEquals(chain, ProgrammePictures.peek(ch, s, 0));
    }
}
