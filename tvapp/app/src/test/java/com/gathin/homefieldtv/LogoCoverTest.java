package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;

import com.gathin.broadcast.CoverSpot;
import com.gathin.broadcast.HomefieldBadge;
import com.gathin.homefieldtv.prefs.Picture;
import com.gathin.homefieldtv.prefs.PlayerPrefs;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The logo cover in Homefield TV's player (CoverHere): its place, kept as shares of the video frame, follows the channel's
 * logo through every display shape the player has (Picture.place: the picture's view is the whole video frame), and it
 * is drawn with nothing made per frame. The shared rules and the lining up are tested with the phone (overlays'
 * LogoCoverTest). Made-up channels only.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LogoCoverTest {
    private static final CoverSpot LOGO = new CoverSpot(0.86f, 0.06f, 0.11f, 0.09f);

    /** The cover's box on a 1920 x 1080 screen for a video of vw x vh in a display mode. */
    private static RectF onScreen(int mode, int vw, int vh) {
        int[] p = Picture.place(mode, vw, vh, 0, 0, 1920, 1080);
        RectF r = new RectF();
        LOGO.place(p[0], p[1], p[2], p[3], r);
        return r;
    }

    /** Where the logo is in the video's own pixels, mapped through a mode's placing: a fixed point of the picture. */
    private static float[] logoInPicture(RectF box, int mode, int vw, int vh) {
        int[] p = Picture.place(mode, vw, vh, 0, 0, 1920, 1080);
        return new float[]{(box.left - p[0]) / p[2] * vw, (box.top - p[1]) / p[3] * vh};
    }

    @Test public void aWholeScreenChannelHasItWhereItWasLinedUp() {
        RectF r = onScreen(PlayerPrefs.FIT, 1920, 1080);
        assertEquals(0.86f * 1920f, r.left, 0.5f);
        assertEquals(0.06f * 1080f, r.top, 0.5f);
    }

    @Test public void fitZoomAndStretchAllKeepItOnTheSamePartOfThePicture() {
        // A 4:3 channel: Fit (bars at the sides), Zoom (its top and bottom off the screen), Full (stretched), 16:9 forced.
        int vw = 720, vh = 576;
        for (int mode : new int[]{PlayerPrefs.FIT, PlayerPrefs.ZOOM, PlayerPrefs.FILL, PlayerPrefs.WIDE, PlayerPrefs.REDUCED}) {
            RectF r = onScreen(mode, vw, vh);
            float[] at = logoInPicture(r, mode, vw, vh);
            assertEquals("mode " + mode, 0.86f * vw, at[0], 0.5f);
            assertEquals("mode " + mode, 0.06f * vh, at[1], 0.5f);
        }
        // Fit: inside the picture's bars; Zoom: lower on the screen than Fit's (the picture grown past the screen's top).
        int[] fit = Picture.place(PlayerPrefs.FIT, vw, vh, 0, 0, 1920, 1080);
        assertTrue(onScreen(PlayerPrefs.FIT, vw, vh).right <= fit[0] + fit[2]);
        assertTrue(onScreen(PlayerPrefs.ZOOM, vw, vh).width() > onScreen(PlayerPrefs.FIT, vw, vh).width());
    }

    @Test public void aLetterboxedFilmKeepsItInsideThePicture() {
        // A 2.35:1 picture fitted on 16:9: bars above and below; the cover inside the picture's band.
        int[] p = Picture.place(PlayerPrefs.FIT, 2350, 1000, 0, 0, 1920, 1080);
        RectF r = onScreen(PlayerPrefs.FIT, 2350, 1000);
        assertTrue(r.top >= p[1]);
        assertTrue(r.bottom <= p[1] + p[3]);
    }

    @Test public void drawnOverThePlayerWithNothingMadePerFrame() {
        Bitmap bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        HomefieldBadge b = new HomefieldBadge(Type.face(Type.SEMIBOLD), Type.face(Type.MEDIUM), Type.face(Type.REGULAR));
        b.words("UK: Harbour Arena Prime UHD");
        int[] cells = new int[com.gathin.broadcast.CoverFill.GW * com.gathin.broadcast.CoverFill.GH];
        java.util.Arrays.fill(cells, 0xFF6A4040);
        b.fill(cells);
        b.glass(0f);
        RectF box = onScreen(PlayerPrefs.FIT, 1920, 1080);
        // Warmed up first (the faces' caches, the JIT), as a TV is a moment into playing.
        for (int i = 0; i < 300; i++) b.draw(c, box, 1f);
        long before = FrameMeter.allocated();
        for (int i = 0; i < 200; i++) b.draw(c, box, 1f);
        long per = (FrameMeter.allocated() - before) / 200;
        assertTrue("bytes made per frame: " + per, per < 16);
    }
}
