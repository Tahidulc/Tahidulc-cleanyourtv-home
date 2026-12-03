package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.prefs.Look;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The guide's channel tiles in the family's chosen reference look (Settings › Appearance › TV guide › Channel tiles:
 * Tinted): a dark panel tinted by the logo's own colour, the logo bare (nothing behind it but the tint), the quality in a
 * pill at the top right as Quality labels says; Classic as before, as it comes; the setting kept and switching it
 * changes the tiles.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class TintedTilesTest {
    @After public void after() {
        Look.channelTiles = Look.TILES_CLASSIC;
        Look.qualityNames = false;
        Exec.inline = false;
    }

    /** A made-up logo: a thick bar of its colour across its middle, on clear. */
    static Bitmap logo(int colour, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        c.drawRoundRect(w * 0.1f, h * 0.3f, w * 0.9f, h * 0.7f, h * 0.1f, h * 0.1f, p);
        return b;
    }

    static String file(Bitmap b) throws Exception {
        File f = File.createTempFile("logo", ".png");
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return "file:" + f.getPath();
    }

    /** A canvas that keeps the words drawn. */
    static final class Words extends Canvas {
        final List<String> said = new ArrayList<>();

        Words(Bitmap b) {
            super(b);
        }

        @Override public void drawText(String t, float x, float y, Paint p) {
            said.add(t);
            super.drawText(t, x, y, p);
        }

        @Override public void drawText(String t, int s, int e, float x, float y, Paint p) {
            said.add(t.substring(s, e));
            super.drawText(t, s, e, x, y, p);
        }

        @Override public void drawText(CharSequence t, int s, int e, float x, float y, Paint p) {
            said.add(t.subSequence(s, e).toString());
            super.drawText(t, s, e, x, y, p);
        }

        @Override public void drawText(char[] t, int i, int n, float x, float y, Paint p) {
            said.add(new String(t, i, n));
            super.drawText(t, i, n, x, y, p);
        }
    }

    private Context start() {
        Context c = RuntimeEnvironment.getApplication();
        Ui.init(c);
        Type.init(c);
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().clear().commit();
        Logos.load(c);
        Look.load(c);
        Exec.inline = true;
        return c;
    }

    @Test public void tintedIsADarkTintOfTheLogoWithTheLogoBareAndItsPill() throws Exception {
        Context c = start();
        assertEquals("Classic as it comes", Look.TILES_CLASSIC, Look.channelTiles);
        Look.setChannelTiles(c, Look.TILES_TINTED);
        Look.channelTiles = Look.TILES_CLASSIC;
        Look.load(c);
        assertEquals("kept", Look.TILES_TINTED, Look.channelTiles);
        int red = 0xFFE2231A;
        Channel ch = new Channel("t:red", "Lantern One HD", "", file(logo(red, 400, 160)), "", "", null, null, 101);
        Bitmap b = Bitmap.createBitmap(520, 130, Bitmap.Config.ARGB_8888);
        RectF cell = new RectF(20, 20, 446, 104);
        // Once to read its logo (and so its colour), then as it is drawn from then on.
        ChannelLook.cell(new Canvas(b), cell, 20f, ch, 0f, 0, "HD", true, null);
        b.eraseColor(ChannelLook.TINT_GROUND);
        Words w = new Words(b);
        ChannelLook.cell(w, cell, 20f, ch, 0f, ChannelLook.ARCHIVE, "HD", true, null);
        // The panel near its left edge: a dark red (the logo's), not the ground, not a box's colour.
        int left = b.getPixel(32, 62);
        assertTrue("red: " + Integer.toHexString(left), Color.red(left) > Color.green(left) + 20 && Color.red(left) > Color.blue(left) + 20);
        assertTrue("dark: " + Integer.toHexString(left), Color.red(left) < 120);
        Logos.Tint t = Logos.tint(com.gathin.homefieldtv.engine.LogoPack.url(ch));
        int want = Theme.mix(ChannelLook.TINT_GROUND, ChannelLook.tintColour(t), ChannelLook.TINT_LEFT);
        assertTrue("the logo's colour at about a third (" + Integer.toHexString(left) + ", " + Integer.toHexString(want) + ")",
                GuideGroundTest.apart(left, want) <= 12);
        // Fading a little to the right.
        int right = b.getPixel(436, 62);
        assertTrue("fades to the right", Color.red(right) < Color.red(left));
        // The logo bare: in its box, beside its shape, only the tint (no box round it).
        int above = b.getPixel(72, (int) cell.centerY());
        assertTrue("no box round the logo: " + Integer.toHexString(above), GuideGroundTest.apart(above, left) <= 10);
        // The logo itself, bright, in the middle.
        int mid = b.getPixel((int) cell.centerX(), (int) cell.centerY());
        assertTrue("the logo: " + Integer.toHexString(mid), Color.red(mid) > 180);
        // Its pill: the quality as Quality labels says (lines: 1080p), and no name (the logo says it).
        assertTrue(w.said.toString(), w.said.contains("1080p"));
        assertFalse(w.said.contains("Lantern One HD"));
        Look.qualityNames = true;
        Words w2 = new Words(b);
        ChannelLook.cell(w2, cell, 20f, ch, 0f, 0, "4K", true, null);
        assertTrue(w2.said.toString(), w2.said.contains("4K UHD"));
        assertEquals("HD", ChannelLook.pillWords("HD", true));
        assertEquals("2160p", ChannelLook.pillWords("4K", false));
        // Where the remote is: brighter.
        b.eraseColor(ChannelLook.TINT_GROUND);
        ChannelLook.cell(new Canvas(b), cell, 20f, ch, 1f, 0, "HD", true, null);
        int on = b.getPixel(32, 62);
        assertTrue("brighter on focus: " + Integer.toHexString(on), Color.red(on) > Color.red(left) + 20);
        // No logo: the name, bold, centred.
        Channel bare = new Channel("t:none", "Harbour Plain", "", "", "", "", null, null, 102);
        Words w3 = new Words(b);
        ChannelLook.cell(w3, cell, 20f, bare, 0f, 0, "", true, null);
        assertTrue(w3.said.toString(), w3.said.contains("Harbour Plain"));
    }

    @Test public void switchingChangesTheTilesClassicAsBefore() throws Exception {
        Context c = start();
        int teal = 0xFF00A19A;
        Channel ch = new Channel("t:teal", "Lantern Two", "", file(logo(teal, 400, 160)), "", "", null, null, 102);
        RectF cell = new RectF(20, 20, 446, 104);
        Bitmap classic = Bitmap.createBitmap(520, 130, Bitmap.Config.ARGB_8888), tinted = Bitmap.createBitmap(520, 130, Bitmap.Config.ARGB_8888),
                again = Bitmap.createBitmap(520, 130, Bitmap.Config.ARGB_8888);
        ChannelLook.cell(new Canvas(classic), cell, 20f, ch, 0f, 0, "HD", true, null);
        classic.eraseColor(0);
        ChannelLook.cell(new Canvas(classic), cell, 20f, ch, 0f, 0, "HD", true, null);
        Look.setChannelTiles(c, Look.TILES_TINTED);
        ChannelLook.cell(new Canvas(tinted), cell, 20f, ch, 0f, 0, "HD", true, null);
        tinted.eraseColor(0);
        ChannelLook.cell(new Canvas(tinted), cell, 20f, ch, 0f, 0, "HD", true, null);
        assertTrue("the tiles changed", GuideGroundTest.apart(classic.getPixel(32, 62), tinted.getPixel(32, 62)) > 8);
        // Back to Classic: exactly as it was.
        Look.setChannelTiles(c, Look.TILES_CLASSIC);
        ChannelLook.cell(new Canvas(again), cell, 20f, ch, 0f, 0, "HD", true, null);
        assertTrue("Classic as before", classic.sameAs(again));
    }
}
