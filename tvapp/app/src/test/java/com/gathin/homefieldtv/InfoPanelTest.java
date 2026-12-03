package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpGuide;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The information panel (InfoCard), from the family: "make the channel logos transparent and not in a box" (the logo
 * alone, no tile behind it, its initials in white where it has none) and "make sure the information panel shows the full
 * programme description, because right now it's blank" (the guide's whole description over the lines the card has; the
 * server's own short guide where the guide has none). Invented channels and programmes.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class InfoPanelTest {
    static final String ABOUT = "A lighthouse keeper on a remote northern island finds a message in a bottle that seems to have been written by "
            + "her grandmother sixty years ago, and sets out across the winter sea to learn who sent it and why it has only now "
            + "washed ashore, with the help of a retired ferry captain and his very talkative parrot.";

    private Context app;

    @Before public void before() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        Type.init(app);
        Ui.init(app);
    }

    @After public void after() {
        MadeUpGuide.shortGuide(null);
        MadeUpGuide.unload(app);
        Exec.inline = false;
    }

    /** A canvas that keeps the words drawn and the boxes filled on it. */
    static final class Seen extends Canvas {
        final StringBuilder words = new StringBuilder();
        final List<RectF> boxes = new ArrayList<>();

        Seen(Bitmap b) {
            super(b);
        }

        @Override public void drawText(String t, float x, float y, Paint p) {
            words.append(t).append(' ');
            super.drawText(t, x, y, p);
        }

        @Override public void drawText(String t, int s, int e, float x, float y, Paint p) {
            words.append(t, s, e).append(' ');
            super.drawText(t, s, e, x, y, p);
        }

        @Override public void drawText(CharSequence t, int s, int e, float x, float y, Paint p) {
            words.append(t, s, e).append(' ');
            super.drawText(t, s, e, x, y, p);
        }

        @Override public void drawText(char[] t, int i, int n, float x, float y, Paint p) {
            words.append(t, i, n).append(' ');
            super.drawText(t, i, n, x, y, p);
        }

        @Override public void drawTextRun(char[] t, int i, int n, int cs, int cc, float x, float y, boolean rtl, Paint p) {
            words.append(t, i, n).append(' ');
            super.drawTextRun(t, i, n, cs, cc, x, y, rtl, p);
        }

        @Override public void drawTextRun(CharSequence t, int s, int e, int cs, int ce, float x, float y, boolean rtl, Paint p) {
            words.append(t, s, e).append(' ');
            super.drawTextRun(t, s, e, cs, ce, x, y, rtl, p);
        }

        private void box(float l, float t, float r, float b) {
            float[] pts = {l, t, r, b};
            getMatrix().mapPoints(pts);
            boxes.add(new RectF(pts[0], pts[1], pts[2], pts[3]));
        }

        @Override public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
            box(r.left, r.top, r.right, r.bottom);
            super.drawRoundRect(r, rx, ry, p);
        }

        @Override public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) {
            box(l, t, r, b);
            super.drawRoundRect(l, t, r, b, rx, ry, p);
        }

        @Override public void drawRect(float l, float t, float r, float b, Paint p) {
            box(l, t, r, b);
            super.drawRect(l, t, r, b, p);
        }

        @Override public void drawRect(RectF r, Paint p) {
            box(r.left, r.top, r.right, r.bottom);
            super.drawRect(r, p);
        }
    }

    /** One channel (an Xtream address, so the server's short guide can be asked) on now with this description. */
    private Channel channel(String desc) {
        return channel(desc, "");
    }

    /** A logo file w by h: a coloured rounded mark with clear edges. */
    private static String logo(int w, int h) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFE0503A);
        c.drawRoundRect(4, 4, w - 4, h - 4, 20, 20, p);
        java.io.File f = java.io.File.createTempFile("logo-" + w + "x" + h, ".png");
        f.deleteOnExit();
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return "file:" + f.getPath();
    }

    private Channel channel(String desc, String logo) {
        long now = System.currentTimeMillis(), half = 30 * 60_000L;
        Channel c = new Channel("k:950", "Harbour Lights TV", "Entertainment", logo, "http://provider.example:8080/live/family/test/950.ts", "", null, null, 120);
        long[] st = new long[4], en = new long[4];
        for (int k = 0; k < st.length; k++) {
            st[k] = now - now % half - half + k * half;
            en[k] = st[k] + half;
        }
        Map<String, Guide.Schedule> guide = new HashMap<>();
        guide.put(c.key, MadeUpGuide.described(st, en, new String[]{"Before", "The Bottle and the Lighthouse", "After", "Later"},
                new String[]{"", desc, "", ""}));
        Library.get(app).useForPreview(Collections.singletonList(c), guide);
        return c;
    }

    private static Seen card(Context app, Channel c, float top) {
        View owner = new View(app);
        InfoCard card = new InfoCard(owner);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Seen s = new Seen(b);
        card.draw(s, top, c, System.currentTimeMillis(), false, null);
        return s;
    }

    @Test public void theWholeDescriptionIsOnTheCard() {
        Channel c = channel(ABOUT);
        Seen s = card(app, c, InfoCard.STACK_Y);
        String drawn = s.words.toString().replaceAll("\\s+", " ");
        assertTrue(drawn, drawn.contains("The Bottle and the Lighthouse"));
        // Its whole description: every word, through its last, with no ellipsis (it fits the card's four lines).
        assertTrue(drawn, drawn.contains("lighthouse keeper"));
        assertTrue(drawn, drawn.contains("talkative parrot."));
        assertFalse(drawn, drawn.contains("…"));
        assertTrue("four lines' room with no badges", InfoCard.descLines(false) >= 4);
        assertTrue("three over the badge row", InfoCard.descLines(true) >= 3);
    }

    @Test public void withNoDescriptionInTheGuideTheServersShortGuideFillsIt() {
        Channel c = channel("");
        long now = System.currentTimeMillis(), half = 30 * 60_000L, start = now - now % half;
        String b64 = java.util.Base64.getEncoder().encodeToString("Two old friends race homemade boats across the bay for a trophy neither remembers winning."
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        List<String> asked = new ArrayList<>();
        MadeUpGuide.shortGuide(url -> {
            asked.add(url.contains("action=get_short_epg") && url.contains("stream_id=950") ? "short" : "other");
            return "{\"epg_listings\":[{\"title\":\"\",\"description\":\"" + b64 + "\",\"start_timestamp\":\"" + start / 1000
                    + "\",\"stop_timestamp\":\"" + (start + half) / 1000 + "\"}]}";
        });
        // The first frame asks (once); the next shows it.
        card(app, c, InfoCard.STACK_Y);
        Seen s = card(app, c, InfoCard.STACK_Y);
        assertEquals(Collections.singletonList("short"), asked);
        String drawn = s.words.toString().replaceAll("\\s+", " ");
        assertTrue(drawn, drawn.contains("homemade boats"));
    }

    @Test public void theLogoHasNoTileBehindIt() {
        Channel c = channel(ABOUT);
        Seen s = card(app, c, InfoCard.STACK_Y);
        // Nothing filled inside the logo's room (the card itself and its shadow are bigger than it).
        RectF room = InfoCard.logoBox(InfoCard.STACK_Y, new RectF());
        room.inset(-4f, -4f);
        for (RectF r : s.boxes) {
            boolean inside = r.left >= room.left && r.right <= room.right && r.top >= room.top && r.bottom <= room.bottom;
            assertFalse("a box behind the logo: " + r, inside);
        }
        // No logo: the channel's name in its place, large and bold.
        if (com.gathin.homefieldtv.engine.LogoPack.url(c).isEmpty()) {
            String drawn = s.words.toString().replaceAll("\\s+", " ");
            assertTrue(drawn, drawn.contains("Harbour Lights") && drawn.contains("TV"));
        }
        // A dark logo has a soft light shadow (made once for it); a light one none.
        Bitmap dark = Bitmap.createBitmap(60, 30, Bitmap.Config.ARGB_8888), light = Bitmap.createBitmap(60, 30, Bitmap.Config.ARGB_8888);
        dark.eraseColor(0xFF101010);
        light.eraseColor(0xFFF0F0F0);
        assertTrue(ChannelLook.luminance(dark) < ChannelLook.DARK_LOGO);
        assertTrue(ChannelLook.luminance(light) > ChannelLook.DARK_LOGO);
        Bitmap sh = ChannelLook.shadowFor(dark);
        assertSame("made once", sh, ChannelLook.shadowFor(dark));
        assertTrue("a soft edge round it", sh.getWidth() > dark.getWidth());
        assertNotSame(sh, ChannelLook.shadowFor(light));
        assertEquals("none for a light logo", 1, ChannelLook.shadowFor(light).getWidth());
    }

    @Test public void theCardIsItsSizeAsBefore() {
        // The family: "make the information panel the same size as it was before" (4.21's: 1824 x 322 at the foot).
        assertEquals(322f, InfoCard.H, 0f);
        assertEquals(1080f - 40f - 322f, InfoCard.FOOT_Y, 0f);
        assertEquals(352f, InfoCard.STACK_Y, 0f);
        assertEquals(21f, InfoCard.DESC_SIZE, 0f);
        assertEquals(30f, InfoCard.BADGE_H, 0f);
        assertTrue(InfoCard.TITLE_Y < InfoCard.LINE_Y && InfoCard.LINE_Y < InfoCard.DESC_Y);
        assertTrue("what's next in the card", 64f + InfoCard.NEXT_H + 58f <= InfoCard.H);
        assertTrue("the words clear of what's next", InfoCard.TEXT_R < InfoCard.NEXT_X);
    }

    @Test public void theFormatBoxesHaveTheirOwnRowUnderTheDescription() {
        Channel c = channel(ABOUT);
        View owner = new View(app);
        InfoCard card = new InfoCard(owner);
        Seen s = new Seen(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
        card.draw(s, InfoCard.FOOT_Y, c, System.currentTimeMillis(), false, java.util.Arrays.asList("1080p", "50 FPS", "STEREO"));
        String drawn = s.words.toString().replaceAll("\\s+", " ");
        assertTrue(drawn, drawn.contains("1080p"));
        // Its description still there, over the lines left above the row.
        assertTrue(drawn, drawn.contains("lighthouse keeper"));
    }

    @Test public void theLogoIsBigFillsTheLeftColumnAndHasNoNameUnderIt() throws Exception {
        // B: fitted inside 280 x 200, at least twice the old drawn box (the 150 x 150 cell less its padding: 114 x 114).
        float old = 150f - 2 * 0.12f * 150f;
        assertTrue(InfoCard.LOGO_W * InfoCard.LOGO_H >= 2 * old * old);
        RectF box = InfoCard.logoBox(InfoCard.FOOT_Y, new RectF());
        assertEquals("centred top to foot", InfoCard.FOOT_Y + InfoCard.H / 2f, box.centerY(), 0.5f);
        assertTrue("clear of the words", InfoCard.LOGO_X + InfoCard.LOGO_W < InfoCard.TEXT_X);
        assertTrue("inside the card", InfoCard.LOGO_X > InfoCard.X);
        assertTrue("the words still have their room before what's next", InfoCard.TEXT_X + InfoCard.WORDS_MIN < InfoCard.NEXT_X);
        assertTrue("three lines or more", InfoCard.descLines(true) >= 3);
        // A wide logo and a square one: drawn, each at its own shape inside the box; no name drawn with a logo.
        for (int[] wh : new int[][]{{480, 160}, {300, 300}}) {
            Channel c = channel(ABOUT, logo(wh[0], wh[1]));
            Seen s = card(app, c, InfoCard.FOOT_Y);
            String drawn = s.words.toString();
            assertFalse("no name under the logo: " + drawn, drawn.contains("Harbour Lights TV"));
            assertFalse(drawn, drawn.contains("Harbour Lights"));
        }
    }

    @Test public void aChannelWithNoLogoHasItsNameInItsPlace() {
        Channel c = channel(ABOUT, "");
        if (!com.gathin.homefieldtv.engine.LogoPack.url(c).isEmpty()) return;
        View owner = new View(app);
        InfoCard card = new InfoCard(owner);
        Seen s = new Seen(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
        card.draw(s, InfoCard.FOOT_Y, c, System.currentTimeMillis(), false, null);
        String drawn = s.words.toString().replaceAll("\\s+", " ");
        assertTrue(drawn, drawn.contains("Harbour Lights"));
        assertTrue("large", card.nameSize() >= InfoCard.NAME_MIN);
    }
}
