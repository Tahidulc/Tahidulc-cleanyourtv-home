package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The page's ground as one small picture stretched over the screen (Ground.Face, 5.01): it looks as the ground did when
 * it was worked out a pixel (the picture, the dim's gradient and a second picture mixed in), within a step or two, at
 * rest and at every point of a cross-fade; it is one plain opaque picture drawn once; and it is put together again only
 * when what it shows changes, never while the ground rests.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GroundFaceTest {
    private static final int W = 480, H = 270, SMALL_W = 60, SMALL_H = 34;

    @After public void after() {
        Ground.Mixer.noChip = false;
    }

    /** A blurred picture stand-in: colours across and down (what a blurred picture is like). */
    private static Bitmap picture(int a, int b, int c) {
        Bitmap p = Bitmap.createBitmap(SMALL_W, SMALL_H, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < SMALL_H; y++) {
            for (int x = 0; x < SMALL_W; x++) {
                float u = x / (float) (SMALL_W - 1), v = y / (float) (SMALL_H - 1);
                p.setPixel(x, y, Theme.mix(Theme.mix(a, b, u), c, v) | 0xFF000000);
            }
        }
        return p;
    }

    /** Where the ground lies: past the screen's edges and grown 1.1. */
    private static RectF where() {
        float spill = 22f, cw = (W + 2 * spill) * 1.1f, ch = (H + 2 * spill) * 1.1f;
        return new RectF(W / 2f - cw / 2f, H / 2f - ch / 2f, W / 2f + cw / 2f, H / 2f + ch / 2f);
    }

    /** As it was: the two mixed on the processor at the small size, the dim worked out a pixel over them. */
    private static Bitmap shaded(Bitmap under, int colour, Bitmap over, int overColour, int alpha) {
        Ground.Mixer.noChip = true;
        Ground.Mixer m = new Ground.Mixer();
        m.placed(where(), new LinearGradient(0, 0, 0, H, Look07.DIM, Look07.DIM_AT, Shader.TileMode.CLAMP));
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Ground.End from = new Ground.End(), to = new Ground.End();
        from.pic = under;
        from.colour = colour;
        to.pic = over;
        to.colour = overColour;
        assertTrue(m.draw(new Canvas(out), W, H, from, to, alpha));
        return out;
    }

    private static Bitmap faced(Ground.Face f, Bitmap under, int colour, Bitmap over, int overColour, int alpha) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        assertTrue(f.draw(new Canvas(out), W, H, under, colour, over, overColour, alpha));
        return out;
    }

    private static Ground.Face face() {
        Ground.Face f = new Ground.Face();
        f.placed(where(), H);
        return f;
    }

    /** The largest difference in any channel of any pixel (away from the outermost pixels, where filtering differs). */
    private static int worst(Bitmap a, Bitmap b) {
        int worst = 0;
        for (int y = 2; y < H - 2; y++) {
            for (int x = 2; x < W - 2; x++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y);
                for (int s = 0; s < 24; s += 8) worst = Math.max(worst, Math.abs((p >> s & 0xFF) - (q >> s & 0xFF)));
            }
        }
        return worst;
    }

    private static void save(Bitmap b, String name) {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        try (java.io.FileOutputStream s = new java.io.FileOutputStream(new java.io.File(out, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, s);
        } catch (java.io.IOException ignored) {
            // (only a look)
        }
    }

    @Test public void theSmallPictureLooksAsTheGroundWorkedOutAPixelDid() {
        Bitmap one = picture(0xFF8A2BE2, 0xFF20B2AA, 0xFFFF8C00), two = picture(0xFF1E90FF, 0xFFDC143C, 0xFF2E8B57);
        int colour = 0xFF3A2A55, other = 0xFF0F3D2E;
        Object[][] fades = {
                {"a picture to another", one, colour, two, other},
                {"a colour to a picture", null, colour, two, other},
                {"a picture to a colour", one, colour, null, other},
                {"a colour to another", null, colour, null, other},
        };
        for (Object[] f : fades) {
            for (int alpha : new int[]{0, 64, 128, 200, 255}) {
                Bitmap was = shaded((Bitmap) f[1], (int) f[2], (Bitmap) f[3], (int) f[4], alpha);
                Bitmap now = faced(face(), (Bitmap) f[1], (int) f[2], (Bitmap) f[3], (int) f[4], alpha);
                String name = "face-" + f[0].toString().replace(' ', '-') + "-" + alpha;
                save(was, name + "-shaded.png");
                save(now, name + "-face.png");
                int d = worst(was, now);
                assertTrue(f[0] + " at " + alpha + ": a pixel " + d + " steps from the ground worked out a pixel", d <= 5);
            }
        }
    }

    @Test public void itIsOpaqueAndHasTheDimInIt() {
        // A plain mid grey under the dim: darker than itself everywhere, and darkest at the foot (the dim's last stop).
        Bitmap grey = picture(0xFF808080, 0xFF808080, 0xFF808080);
        Bitmap now = faced(face(), null, 0, grey, 0, 255);
        int top = now.getPixel(W / 2, 4) & 0xFF, mid = now.getPixel(W / 2, Math.round(H * 0.38f)) & 0xFF, foot = now.getPixel(W / 2, H - 4) & 0xFF;
        for (int y = 0; y < H; y += 9) assertEquals("opaque at " + y, 0xFF, now.getPixel(W / 3, y) >>> 24);
        int at038 = Palette.over(0xFF808080, Look07.DIM[1]) & 0xFF, atFoot = Palette.over(0xFF808080, Look07.DIM[3]) & 0xFF;
        assertTrue("the dim's lightest part (" + mid + ", " + at038 + " worked out)", Math.abs(mid - at038) <= 3);
        assertTrue("its foot (" + foot + ", " + atFoot + " worked out)", Math.abs(foot - atFoot) <= 3);
        assertTrue("darker at the top than its lightest part", top < mid);
        assertTrue("darkest at the foot", foot < top);
    }

    /** A canvas that counts what is drawn into it. */
    private static final class Counted extends Canvas {
        int pictures, others;
        Bitmap last;
        final Matrix placed = new Matrix();

        Counted(Bitmap into) {
            super(into);
        }

        @Override public void drawBitmap(Bitmap b, Matrix m, Paint p) {
            pictures++;
            last = b;
            placed.set(m);
            assertTrue("filtered as it is stretched", p != null && p.isFilterBitmap());
            assertEquals("drawn whole", 255, p.getAlpha());
            assertTrue("nothing worked out a pixel", p.getShader() == null);
            super.drawBitmap(b, m, p);
        }

        @Override public void drawRect(float l, float t, float r, float b, Paint p) {
            others++;
            super.drawRect(l, t, r, b, p);
        }

        @Override public void drawPaint(Paint p) {
            others++;
            super.drawPaint(p);
        }
    }

    @Test public void itIsOnePlainPictureDrawnOnceAndCoversTheScreen() {
        Ground.Face f = face();
        Bitmap one = picture(0xFF8A2BE2, 0xFF20B2AA, 0xFFFF8C00), two = picture(0xFF1E90FF, 0xFFDC143C, 0xFF2E8B57);
        Counted c = new Counted(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        assertTrue(f.draw(c, W, H, one, 0, two, 0, 120));
        assertEquals("one picture", 1, c.pictures);
        assertEquals("and nothing else", 0, c.others);
        assertFalse("an opaque picture (nothing blended as it is drawn)", c.last.hasAlpha());
        assertEquals("at the blurred pictures' small size", SMALL_W, c.last.getWidth());
        assertEquals(SMALL_H, c.last.getHeight());
        // Stretched to where the ground lies: past every edge of the screen.
        RectF at = new RectF(0, 0, SMALL_W, SMALL_H);
        c.placed.mapRect(at);
        assertTrue("past the left and the top (" + at + ")", at.left <= 0f && at.top <= 0f);
        assertTrue("past the right and the foot (" + at + ")", at.right >= W && at.bottom >= H);
        RectF lies = where();
        assertEquals("its middle at the ground's", lies.centerX(), at.centerX(), 0.5f);
        assertEquals(lies.centerY(), at.centerY(), 0.5f);
    }

    @Test public void itIsPutTogetherOnlyWhenWhatItShowsChanges() {
        Ground.Face f = face();
        Bitmap one = picture(0xFF8A2BE2, 0xFF20B2AA, 0xFFFF8C00), two = picture(0xFF1E90FF, 0xFFDC143C, 0xFF2E8B57);
        Canvas c = new Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        // At rest on a picture: put together once, then drawn as it is, frame after frame.
        for (int i = 0; i < 30; i++) assertTrue(f.draw(c, W, H, null, 0, one, 0, 255));
        assertEquals("at rest: made once", 1, f.made);
        // (What would be under a picture wholly in doesn't count: it doesn't show.)
        assertTrue(f.draw(c, W, H, two, 0x123456, one, 0, 255));
        assertEquals(1, f.made);
        // Cross-fading: once for each step of the fade, not again for a frame at the same step.
        int before = f.made;
        for (int a = 0; a <= 250; a += 25) {
            assertTrue(f.draw(c, W, H, one, 0, two, 0, a));
            assertTrue(f.draw(c, W, H, one, 0, two, 0, a));
        }
        assertEquals("one for each step", before + 11, f.made);
        // A picture drawn into again (the mix caught as a new fade began) is another picture, though the same object.
        before = f.made;
        assertTrue(f.draw(c, W, H, one, 0, two, 0, 100));
        Ground.touched(two);
        assertTrue(f.draw(c, W, H, one, 0, two, 0, 100));
        assertEquals("the changed picture taken up", before + 2, f.made);
        // A colour under or over: another colour is another ground.
        before = f.made;
        assertTrue(f.draw(c, W, H, null, 0xFF102030, two, 0, 100));
        assertTrue(f.draw(c, W, H, null, 0xFF102030, two, 0, 100));
        assertTrue(f.draw(c, W, H, null, 0xFF302010, two, 0, 100));
        assertEquals(before + 2, f.made);
        // The screen another size: placed again, made again.
        before = f.made;
        f.placed(where(), H);
        assertTrue(f.draw(c, W, H, null, 0xFF302010, two, 0, 100));
        assertEquals(before + 1, f.made);
    }

    @Test public void notPlacedItDrawsNothing() {
        Ground.Face f = new Ground.Face();
        Bitmap one = picture(0xFF8A2BE2, 0xFF20B2AA, 0xFFFF8C00);
        Counted c = new Counted(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888));
        assertFalse("the ground not placed yet: the way before draws it", f.draw(c, W, H, null, 0, one, 0, 255));
        assertEquals(0, c.pictures);
    }
}
