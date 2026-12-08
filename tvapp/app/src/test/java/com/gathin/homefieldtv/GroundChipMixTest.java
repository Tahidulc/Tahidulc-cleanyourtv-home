package com.gathin.homefieldtv;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The page's ground cross-fading (Full): mixed by the graphics chip as it fills the screen (AGSL, Android 13 on) looks the
 * same as mixed on the processor into one small picture first (the way before, and still on older TVs): a picture to a
 * picture, a colour to a picture and a picture to a colour, at the start, the middle and the end of the fade, every pixel
 * within a step or two of the other.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class GroundChipMixTest {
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
                int col = Theme.mix(Theme.mix(a, b, u), c, v);
                p.setPixel(x, y, col | 0xFF000000);
            }
        }
        return p;
    }

    private static Bitmap draw(boolean chip, Bitmap under, int colour, Bitmap over, int overColour, int alpha) {
        Ground.Mixer.noChip = !chip;
        Ground.Mixer m = new Ground.Mixer();
        // As the ground lies: past the screen's edges and grown 1.1, the page's dim over it.
        float spill = 22f, cw = (W + 2 * spill) * 1.1f, ch = (H + 2 * spill) * 1.1f;
        m.placed(new RectF(W / 2f - cw / 2f, H / 2f - ch / 2f, W / 2f + cw / 2f, H / 2f + ch / 2f),
                new LinearGradient(0, 0, 0, H, Look07.DIM, Look07.DIM_AT, Shader.TileMode.CLAMP));
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        // The chip's: as the TV's hardware canvas (Skia draws the AGSL here on the processor all the same).
        Canvas c = chip ? new Canvas(out) {
            @Override public boolean isHardwareAccelerated() {
                return true;
            }
        } : new Canvas(out);
        Ground.End from = new Ground.End(), to = new Ground.End();
        from.pic = under;
        from.colour = colour;
        to.pic = over;
        to.colour = overColour;
        assertTrue(m.draw(c, W, H, from, to, alpha));
        assertTrue("the chip's mix was made", !chip || !Ground.Mixer.noChip);
        return out;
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

    @Test public void theChipsMixLooksAsTheProcessorsDid() {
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
                Bitmap cpu = draw(false, (Bitmap) f[1], (int) f[2], (Bitmap) f[3], (int) f[4], alpha);
                Bitmap gpu = draw(true, (Bitmap) f[1], (int) f[2], (Bitmap) f[3], (int) f[4], alpha);
                int d = worst(cpu, gpu);
                String out = System.getProperty("preview.out", "");
                if (!out.isEmpty()) {
                    try (java.io.FileOutputStream s = new java.io.FileOutputStream(new java.io.File(out, "mix-" + f[0].toString().replace(' ', '-') + "-" + alpha + "-cpu.png"))) {
                        cpu.compress(Bitmap.CompressFormat.PNG, 100, s);
                    } catch (java.io.IOException ignored) {
                        // (only a look)
                    }
                    try (java.io.FileOutputStream s = new java.io.FileOutputStream(new java.io.File(out, "mix-" + f[0].toString().replace(' ', '-') + "-" + alpha + "-chip.png"))) {
                        gpu.compress(Bitmap.CompressFormat.PNG, 100, s);
                    } catch (java.io.IOException ignored) {
                        // (only a look)
                    }
                }
                assertTrue(f[0] + " at " + alpha + ": a pixel " + d + " steps from the processor's mix", d <= 4);
            }
        }
    }
}
