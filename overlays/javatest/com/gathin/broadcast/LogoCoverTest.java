package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The logo cover (CoverSpot, CoverWords, CoverSpots, HomefieldBadge, BadgeCoverView), shared by Homefield TV and the
 * phone: its place as shares of the video frame mapped through where the frame really is (Fit's bars, Zoom's crop,
 * stretched), its words from a made-up playlist's names, kept per channel and shared by the channel's versions, lined
 * up and put back, and drawn with nothing made per frame. Made-up channels only.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LogoCoverTest {
    private static final float E = 0.01f;

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @Before public void clear() {
        app().getSharedPreferences(CoverSpots.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
    }

    // ---- the place, mapped through the picture's rectangle ----------------------------------------------------------

    @Test public void theStartIsTheTopRightOfAWholeScreenPicture() {
        RectF r = new RectF();
        CoverSpot.START.place(0, 0, 1920, 1080, r);
        assertEquals(1649.3f, r.left, 0.5f);
        assertEquals(56.2f, r.top, 0.5f);
        assertEquals(217f, r.width(), 0.5f);
        assertEquals(101.5f, r.height(), 0.5f);
    }

    @Test public void fitWithBarsKeepsItOnTheLogo() {
        // A 16:9 picture fitted on a 4:3 screen (1440 x 1080): bars above and below, the picture 1440 x 810 from y 135.
        RectF r = new RectF();
        CoverSpot s = new CoverSpot(0.8f, 0.1f, 0.1f, 0.1f);
        s.place(0, 135, 1440, 810, r);
        assertEquals(1152f, r.left, E);
        assertEquals(135f + 81f, r.top, E);
        assertEquals(144f, r.width(), E);
        assertEquals(81f, r.height(), E);
        // A 4:3 channel fitted on a 16:9 screen: bars at the sides, the picture 1440 x 1080 from x 240.
        s.place(240, 0, 1440, 1080, r);
        assertEquals(240f + 1152f, r.left, E);
        assertEquals(108f, r.top, E);
    }

    @Test public void zoomCropsTheFrameButTheCoverFollowsIt() {
        // A 16:9 picture zoomed to fill a 2.17:1 phone (2576 x 1186): 2576 x 1449, its top 131.5 px off the screen.
        RectF r = new RectF();
        CoverSpot s = new CoverSpot(0.859f, 0.1335f, 0.113f, 0.0773f);
        float h = 2576f / (16f / 9f);
        s.place(0, (1186f - h) / 2f, 2576, h, r);
        assertEquals(2212.8f, r.left, 1f);
        assertEquals(62f, r.top, 1f);
        assertEquals(112f, r.height(), 1f);
        // The same channel on a 16:9 TV, whole: the same part of the picture.
        s.place(0, 0, 1920, 1080, r);
        assertEquals(0.1335f * 1080f, r.top, E);
    }

    @Test public void stretchedTheBoxStretchesWithThePicture() {
        RectF r = new RectF();
        CoverSpot.START.place(0, 0, 2400, 1080, r);
        assertEquals(0.113f * 2400f, r.width(), E);
        assertEquals(0.094f * 1080f, r.height(), E);
    }

    @Test public void itStaysInsideTheFrameAndWithinItsSizes() {
        CoverSpot s = CoverSpot.START.moved(0.5f, -0.5f);
        assertEquals(1f - s.width, s.left, 1e-6f);
        assertEquals(0f, s.top, 1e-6f);
        CoverSpot big = CoverSpot.START.sized(100f, 100f);
        assertEquals(CoverSpot.MAX, big.width, 1e-6f);
        CoverSpot small = CoverSpot.START.sized(0.001f, 0.001f);
        assertEquals(CoverSpot.MIN, small.height, 1e-6f);
        // Sized about its middle.
        CoverSpot wider = new CoverSpot(0.4f, 0.4f, 0.1f, 0.1f).sized(1.2f, 1f);
        assertEquals(0.45f, wider.left + wider.width / 2f, 1e-5f);
        assertEquals(0.12f, wider.width, 1e-5f);
    }

    @Test public void itIsKeptAsTextAndReadBack() {
        CoverSpot s = new CoverSpot(0.81234f, 0.04321f, 0.1f, 0.09f);
        assertEquals(s.text(), CoverSpot.of(s.text()).text());
        assertNull(CoverSpot.of("rubbish"));
        assertNull(CoverSpot.of("1,2,3"));
        assertNull(CoverSpot.of("NaN,0,0.1,0.1"));
        assertNull(CoverSpot.of(null));
    }

    // ---- the words, from the playlist's names -----------------------------------------------------------------------

    @Test public void theQualityTagComesFromTheName() {
        assertEquals("UHD", CoverWords.quality("UK: Harbour Arena Prime UHD"));
        assertEquals("UHD", CoverWords.quality("Harbour Arena Prime 4K"));
        assertEquals("UHD", CoverWords.quality("Harbour Arena ᵁᴴᴰ"));
        assertEquals("FHD", CoverWords.quality("|EN| Riverside One FHD"));
        assertEquals("FHD", CoverWords.quality("Riverside One 1080p"));
        assertEquals("HD", CoverWords.quality("Kestrel News HD"));
        assertEquals("", CoverWords.quality("Kestrel News"));
        assertEquals("", CoverWords.quality("Hdrama"));
        assertEquals("", CoverWords.quality(null));
    }

    @Test public void theSecondLineIsTheNameWithoutItsTags() {
        assertEquals("harbour arena prime", CoverWords.line("UK: Harbour Arena Prime UHD"));
        assertEquals("riverside one", CoverWords.line("|EN| Riverside One FHD (Backup)"));
        assertEquals("riverside one", CoverWords.line("[UK] Riverside One HD 50fps"));
        assertEquals("kestrel news", CoverWords.line("UK | Kestrel News HEVC"));
        assertEquals("harbour arena", CoverWords.line("Harbour Arena ᵁᴴᴰ"));
        assertEquals("harbour arena", CoverWords.line("Harbour Arena +1 HD"));
        // Nothing left: no line.
        assertEquals("", CoverWords.line("UK: 4K"));
        assertEquals("", CoverWords.line("UHD"));
        assertEquals("", CoverWords.line(null));
    }

    @Test public void theSecondLineNeverNamesTheBroadcaster() {
        // The brand at the start left off: only what tells the channel apart.
        assertEquals("main event", CoverWords.line("Sky Sports Main Event UHD"));
        assertEquals("main event", CoverWords.line("UK: SKY SPORTS MAIN EVENT ᵁᴴᴰ"));
        assertEquals("premier league", CoverWords.line("Sky Sports Premier League HD"));
        assertEquals("premier league", CoverWords.line("|UK| SkySports Premier League FHD (Backup)"));
        assertEquals("f1", CoverWords.line("Sky Sports F1 4K"));
        assertEquals("news", CoverWords.line("Sky Sports News +1"));
        assertEquals("max 3", CoverWords.line("beIN Sports MAX 3 HD"));
        assertEquals("action", CoverWords.line("Sky Cinema Action HD"));
        // A number alone keeps the brand's plain word, never its name.
        assertEquals("sports 2", CoverWords.line("TNT Sports 2 HD"));
        assertEquals("sport 1", CoverWords.line("BT Sport 1"));
        assertEquals("sport 1", CoverWords.line("Eurosport 1 FHD"));
        assertEquals("sports 1", CoverWords.line("DAZN 1 (Backup)"));
        assertEquals("sports 1", CoverWords.line("Premier Sports 1 +1"));
        // The brand alone: its plain word, or no line.
        assertEquals("cinema", CoverWords.line("Sky Cinema"));
        assertEquals("", CoverWords.line("Sky UHD"));
        // Not a brand: as it was.
        assertEquals("skyline drama", CoverWords.line("Skyline Drama HD"));
        assertEquals("harbour sports 2", CoverWords.line("Harbour Sports 2"));
        assertEquals("", CoverWords.distinct(null));
    }

    @Test public void theBadgeTakesItsWordsFromTheVersionPlaying() {
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("UK: Harbour Arena Prime UHD");
        assertEquals("UHD", b.tag());
        assertEquals("harbour arena prime", b.second());
        b.words("Kestrel News");
        assertEquals("", b.tag());
        assertEquals("kestrel news", b.second());
    }

    // ---- kept per channel, shared by its versions -------------------------------------------------------------------

    @Test public void aChannelsVersionsShareOneCover() {
        String uhd = CoverSpots.id("UK: Harbour Arena Prime UHD", "k1");
        assertEquals(uhd, CoverSpots.id("Harbour Arena Prime HD", "k2"));
        assertEquals(uhd, CoverSpots.id("HARBOUR ARENA PRIME FHD (Backup)", "k3"));
        assertEquals(uhd, CoverSpots.id("|UK| Harbour Arena Prime ᵁᴴᴰ", "k4"));
        assertNotEquals(uhd, CoverSpots.id("Harbour Arena Football HD", "k5"));
        // A name that says nothing: its own key.
        assertEquals("key:k6", CoverSpots.id("", "k6"));
    }

    @Test public void savedAndRemovedPerChannel() {
        Context c = app();
        String a = CoverSpots.id("UK: Harbour Arena Prime UHD", "k1"), b = CoverSpots.id("Kestrel News", "k2");
        assertNull(CoverSpots.get(c, a));
        CoverSpot s = new CoverSpot(0.8f, 0.05f, 0.12f, 0.1f);
        CoverSpots.put(c, a, s);
        assertEquals(s.text(), CoverSpots.get(c, CoverSpots.id("Harbour Arena Prime HD", "other")).text());
        assertNull(CoverSpots.get(c, b));
        CoverSpots.remove(c, CoverSpots.id("Harbour Arena Prime FHD", "x"));
        assertNull(CoverSpots.get(c, a));
    }

    @Test public void theSwitchIsOnAsItComes() {
        assertTrue(CoverSpots.on(app()));
        CoverSpots.setOn(app(), false);
        assertFalse(CoverSpots.on(app()));
    }

    // ---- the picture's colours --------------------------------------------------------------------------------------

    @Test public void colourChangesSmallerThanASeeingStepAreLeftAlone() {
        int n = CoverFill.GW * CoverFill.GH;
        int[] a = new int[n], b = new int[n];
        java.util.Arrays.fill(a, 0xFF405060);
        java.util.Arrays.fill(b, 0xFF425262);
        assertTrue(CoverFill.close(a, b, n));
        b[3] = 0xFF607080;
        assertFalse(CoverFill.close(a, b, n));
        assertEquals(0xFF808080, HomefieldBadge.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
    }

    /** CoverFill's cells all one colour. */
    static int[] cells(int colour) {
        int[] c = new int[CoverFill.GW * CoverFill.GH];
        java.util.Arrays.fill(c, colour);
        return c;
    }

    /** A copy round the cover (CoverFill's ring and cells): the ring in ring, the logo's own colour inside it. */
    static int[] copy(int ring, int logo) {
        int w = CoverFill.COPY_W, h = CoverFill.COPY_H, r = CoverFill.RING;
        int[] c = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) c[y * w + x] = x < r || x >= w - r || y < r || y >= h - r ? ring : logo;
        }
        return c;
    }

    // ---- drawn ------------------------------------------------------------------------------------------------------

    @Test public void theBadgeDrawsInThePicturesColoursWithItsMarkAtTheLeft() {
        Bitmap bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF306030);
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("Harbour Arena Prime UHD");
        b.fill(cells(0xFFA05050));
        b.glass(0f);
        RectF box = new RectF(50, 40, 342, 152);
        b.draw(c, box, 1f);
        // The patch just inside the box's bottom left corner: the picture's colour, nearly solid.
        int p = bmp.getPixel(60, 146);
        assertEquals(0xA0, (p >> 16) & 0xFF, 12);
        assertEquals(0x50, (p >> 8) & 0xFF, 12);
        // The mark's amber at its top left part (inside the rounded square, outside the house).
        float s = (HomefieldBadge.ROW_B - HomefieldBadge.ROW_T) * box.height();
        int m = bmp.getPixel(Math.round(box.left + HomefieldBadge.IN_L * box.width() + s * 0.5f),
                Math.round(box.top + HomefieldBadge.ROW_T * box.height() + s * 0.1f));
        assertEquals(0xFF, (m >> 16) & 0xFF, 20);
        assertEquals(0xB5, (m >> 8) & 0xFF, 25);
        // Outside the patch and its soft edge the picture is untouched.
        assertEquals(0xFF306030, bmp.getPixel(5, 5));
    }

    @Test public void thePatchIsTightAndSoftEdged() {
        // A 1080p picture (unit 1): solid just past the box, faded out a few pixels further, nothing beyond.
        Bitmap bmp = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF000000);
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("Harbour Arena Prime");
        b.fill(cells(0xFFFFFFFF));
        b.glass(0f);
        b.unit(1f);
        RectF box = new RectF(100, 80, 316, 181);
        b.draw(c, box, 1f);
        int y = 170;
        // MARGIN (2 px) past the box's left edge: as good as solid.
        assertTrue(red(bmp.getPixel(Math.round(box.left - HomefieldBadge.MARGIN) - 1, y)) > 0xE0);
        // Fading out past it, and nothing at all a pixel past its reach.
        int mid = red(bmp.getPixel(Math.round(box.left - HomefieldBadge.EDGE - 1f), y));
        assertTrue("soft edge " + mid, mid > 0x10 && mid < 0xE0);
        assertEquals(0, red(bmp.getPixel(Math.round(box.left - HomefieldBadge.REACH) - 2, y)));
        assertEquals(0, red(bmp.getPixel(Math.round(box.right + HomefieldBadge.REACH) + 2, y)));
        assertEquals(0, red(bmp.getPixel(200, Math.round(box.bottom + HomefieldBadge.REACH) + 2)));
        // The extent the view outlines while lining up: the box and REACH round it, scaled with the picture.
        RectF e = new RectF();
        HomefieldBadge.extent(box, 2f, e);
        assertEquals(box.left - 2f * HomefieldBadge.REACH, e.left, 1e-4f);
        assertTrue(HomefieldBadge.REACH < 10f);
    }

    @Test public void theQualityBoxIsSeeThroughLightNeverRed() {
        Bitmap bmp = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF000000);
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("Sky Sports Main Event UHD");
        assertEquals("UHD", b.tag());
        assertEquals("main event", b.second());
        b.fill(cells(0xFF204080));
        b.glass(0f);
        RectF box = new RectF(100, 80, 316, 181);
        b.draw(c, box, 1f);
        // The quality box's top right corner, inside it, clear of its letters: the patch's blue lightened, grey-blue, not red.
        float s = (HomefieldBadge.ROW_B - HomefieldBadge.ROW_T) * box.height();
        int p = bmp.getPixel(Math.round(box.left + HomefieldBadge.IN_R * box.width() - s * 0.15f),
                Math.round(box.top + HomefieldBadge.ROW_T * box.height() + s * 0.15f));
        int r = red(p), g = (p >> 8) & 0xFF, bl = p & 0xFF;
        assertTrue("quality box " + Integer.toHexString(p), r > 0x50 && bl > r && bl > g);
        assertEquals(0x5C, HomefieldBadge.TAG >>> 24, 8);
        assertEquals(0xFFFFFF, HomefieldBadge.TAG & 0xFFFFFF);
    }

    private static int red(int c) {
        return (c >> 16) & 0xFF;
    }

    @Test public void drawingMakesNothingPerFrame() {
        Bitmap bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("UK: Harbour Arena Prime UHD");
        int[] from = cells(0xFF203040), to = cells(0xFF804020), shown = new int[from.length];
        RectF box = new RectF();
        CoverSpot.START.place(0, 0, 1920, 1080, box);
        // Warmed up (the sizes worked out once for the box, the faces' caches filled).
        for (int i = 0; i < 300; i++) {
            CoverFill.mix(from, to, (i % 20) / 20f, shown, shown.length);
            b.fill(shown);
            b.glass(1f - (i % 20) / 20f);
            b.draw(c, box, 1f);
        }
        long before = allocated();
        for (int i = 0; i < 200; i++) {
            CoverFill.mix(from, to, (i % 25) / 25f, shown, shown.length);
            b.fill(shown);
            b.glass(1f - (i % 25) / 25f);
            b.draw(c, box, 1f);
        }
        long per = (allocated() - before) / 200;
        assertTrue("bytes made per frame: " + per, per < 64);
    }

    // ---- the view: lined up, kept, put back -------------------------------------------------------------------------

    /** A made-up player: a picture view where the whole frame is, and a channel playing. */
    static final class FakeHost implements BadgeCoverView.Host {
        final View picture;
        String name = "UK: Harbour Arena Prime UHD", key = "k1";
        boolean shows = true, paused, match = true;

        FakeHost(View picture) {
            this.picture = picture;
        }

        @Override public View picture() { return picture; }

        @Override public int[] videoPixels() { return new int[]{1920, 1080}; }

        @Override public boolean shows() { return shows; }

        @Override public String channelName() { return name; }

        @Override public String channelKey() { return key; }

        @Override public boolean light() { return false; }

        @Override public boolean paused() { return paused; }

        @Override public boolean matchOn() { return match; }
    }

    private static BadgeCoverView laidOut(FakeHost[] hostOut) {
        // In a window, as in the apps (a view in none makes its position's working out anew each time).
        android.app.Activity c = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        FrameLayout root = new FrameLayout(c);
        c.setContentView(root);
        View picture = new View(c);
        root.addView(picture, new FrameLayout.LayoutParams(1920, 1080));
        FakeHost host = new FakeHost(picture);
        hostOut[0] = host;
        BadgeCoverView v = new BadgeCoverView(c, host, null, null, null);
        root.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        return v;
    }

    private static KeyEvent key(int code, int repeat) {
        return new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat);
    }

    @Test public void linedUpWithTheRemoteAndKeptForTheChannel() {
        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        v.refresh();
        assertFalse("no cover until one is lined up", v.showing());
        v.align();
        assertTrue(v.aligning());
        assertTrue(v.showing());
        assertEquals(CoverSpot.START, v.spot());
        v.key(KeyEvent.KEYCODE_DPAD_LEFT, key(KeyEvent.KEYCODE_DPAD_LEFT, 0));
        assertEquals(CoverSpot.START.left - BadgeCoverView.STEP, v.spot().left, 1e-5f);
        // Held: faster.
        float was = v.spot().left;
        v.key(KeyEvent.KEYCODE_DPAD_LEFT, key(KeyEvent.KEYCODE_DPAD_LEFT, 9));
        assertTrue(was - v.spot().left > 3 * BadgeCoverView.STEP);
        // OK: sizing; Right wider, Channel up larger.
        v.ok();
        assertEquals(BadgeCoverView.SIZE, v.mode());
        float w = v.spot().width;
        v.key(KeyEvent.KEYCODE_DPAD_RIGHT, key(KeyEvent.KEYCODE_DPAD_RIGHT, 0));
        assertTrue(v.spot().width > w);
        float hh = v.spot().height;
        v.key(KeyEvent.KEYCODE_CHANNEL_UP, key(KeyEvent.KEYCODE_CHANNEL_UP, 0));
        assertTrue(v.spot().height > hh);
        // The volume stays the TV's.
        assertFalse(v.key(KeyEvent.KEYCODE_VOLUME_UP, key(KeyEvent.KEYCODE_VOLUME_UP, 0)));
        CoverSpot lined = v.spot();
        v.ok();
        assertFalse(v.aligning());
        assertEquals(lined.text(), CoverSpots.get(app(), v.id()).text());
        assertTrue(v.showing());

        // Its HD version plays: the same cover.
        h[0].name = "Harbour Arena Prime HD";
        h[0].key = "k2";
        v.refresh();
        assertEquals(lined.text(), v.spot().text());

        // Hidden while the picture is covered, back after.
        h[0].shows = false;
        v.refresh();
        assertFalse(v.showing());
        h[0].shows = true;
        v.refresh();
        assertTrue(v.showing());

        // Settings' switch off: none shows.
        CoverSpots.setOn(app(), false);
        v.refresh();
        assertFalse(v.showing());
        CoverSpots.setOn(app(), true);

        // Remove logo cover: off for every version.
        v.remove();
        assertNull(v.spot());
        assertFalse(v.showing());
        assertNull(CoverSpots.get(app(), CoverSpots.id("UK: Harbour Arena Prime UHD", "k1")));
        v.stop();
    }

    @Test public void backPutsItBackAsItWas() {
        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        // Just turned on, Back: none again.
        v.align();
        v.key(KeyEvent.KEYCODE_DPAD_DOWN, key(KeyEvent.KEYCODE_DPAD_DOWN, 0));
        assertTrue(v.back());
        assertFalse(v.aligning());
        assertNull(v.spot());
        assertNull(CoverSpots.get(app(), v.id()));
        // One kept, moved, Back: where it was kept.
        v.align();
        v.done();
        CoverSpot kept = v.spot();
        v.align();
        v.key(KeyEvent.KEYCODE_DPAD_UP, key(KeyEvent.KEYCODE_DPAD_UP, 0));
        assertNotEquals(kept, v.spot());
        v.key(KeyEvent.KEYCODE_BACK, key(KeyEvent.KEYCODE_BACK, 0));
        assertEquals(kept, v.spot());
        assertEquals(kept.text(), CoverSpots.get(app(), v.id()).text());
        // Another channel while lining up: let go.
        v.align();
        h[0].name = "Kestrel News";
        h[0].key = "k9";
        v.refresh();
        assertFalse(v.aligning());
        assertNull(v.spot());
        v.stop();
    }

    @Test public void theViewDrawsWithNothingMadePerFrame() {
        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        v.align();
        v.done();
        v.copied(copy(0xFF5A3030, 0xFFFF00FF), 5L);
        assertEquals(CoverFill.Chooser.FILL, v.ground());
        assertNotNull(v.spot());
        Bitmap bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        // Its frames while the colours fade (the clock held): the patch's colours set in place, nothing made but what
        // the test's own clock and frame requests make (Robolectric's; none on a device).
        for (int i = 0; i < 300; i++) v.onDraw(c);
        long before = allocated();
        for (int i = 0; i < 200; i++) v.onDraw(c);
        long per = (allocated() - before) / 200;
        assertTrue("bytes made per fading frame: " + per, per < 160);
        // The fade over: a frame as it stays, drawn again (a move of the picture, the board coming and going).
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(BadgeCoverView.FADE_MS + 100));
        v.draw(c);
        before = allocated();
        for (int i = 0; i < 200; i++) v.onDraw(c);
        per = (allocated() - before) / 200;
        assertTrue("bytes made per frame: " + per, per < 16);
        // It drew where the channel's logo is: the picture's colour round it inside the box's lower left, none of the logo's.
        RectF box = new RectF();
        v.spot().place(0, 0, 1920, 1080, box);
        int p = bmp.getPixel(Math.round(box.left + 4), Math.round(box.bottom - 4));
        assertEquals(0x5A, (p >> 16) & 0xFF, 14);
        v.stop();
    }

    @Test public void onlyDuringMatchesShowsTheCoverOnlyWhileAMatchIsOn() {
        // Off (as it comes): today's behaviour, the cover whenever the channel plays clear.
        assertFalse(CoverSpots.matchesOnly(app()));
        assertTrue(CoverSpots.wanted(false, true, true, true, false, false));
        // On: only with a match on the channel as the picture has it.
        assertFalse(CoverSpots.wanted(false, true, true, true, true, false));
        assertTrue(CoverSpots.wanted(false, true, true, true, true, true));
        // Never without a cover lined up, with the covers off, or with the picture covered; always while lining up.
        assertFalse(CoverSpots.wanted(false, false, true, true, true, true));
        assertFalse(CoverSpots.wanted(false, true, false, true, true, true));
        assertFalse(CoverSpots.wanted(false, true, true, false, true, true));
        assertTrue(CoverSpots.wanted(true, false, false, false, true, false));

        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        v.align();
        v.done();
        assertTrue(v.showing());
        CoverSpots.setMatchesOnly(app(), true);
        h[0].match = false;
        v.refresh();
        // Going (faded out over SHOW_MS) and nothing read from the moment it goes.
        assertFalse(v.showing());
        assertFalse(v.sampling());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(BadgeCoverView.SHOW_MS + 100, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(View.GONE, v.getVisibility());
        int asked = v.asks;
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("no reading between matches", asked, v.asks);
        // The match on: back, faded in, read again.
        h[0].match = true;
        v.refresh();
        assertTrue(v.showing());
        assertEquals(View.VISIBLE, v.getVisibility());
        assertTrue(v.sampling());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(BadgeCoverView.SHOW_MS + 100, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(1f, v.getAlpha(), 0.01f);
        // Lining up shows it between matches too.
        h[0].match = false;
        v.refresh();
        v.align();
        assertTrue(v.showing());
        v.cancel();
        // Off again: whenever the channel plays.
        CoverSpots.setMatchesOnly(app(), false);
        v.refresh();
        assertTrue(v.showing());
        v.stop();
    }

    @Test public void thePictureIsReadOnlyWhileTheCoverShowsAndNothingIsOverIt() {
        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        v.refresh();
        // No cover lined up: nothing read.
        assertFalse(v.sampling());
        v.align();
        v.done();
        assertTrue(v.showing());
        assertTrue("read while it shows", v.sampling());
        // The picture covered (a panel up): hidden, nothing read.
        h[0].shows = false;
        v.refresh();
        assertFalse(v.showing());
        assertFalse(v.sampling());
        int asked = v.asks;
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("no reading while hidden", asked, v.asks);
        h[0].shows = true;
        v.refresh();
        assertTrue(v.sampling());
        // The scoreboard menu up: the cover stays as it is, nothing read.
        h[0].paused = true;
        v.refresh();
        assertTrue(v.showing());
        assertFalse(v.sampling());
        asked = v.asks;
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("no reading under the menu", asked, v.asks);
        h[0].paused = false;
        v.refresh();
        assertTrue(v.sampling());
        // The app away: nothing.
        v.stop();
        assertFalse(v.sampling());
        asked = v.asks;
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(asked, v.asks);
    }

    @Test public void aPictureThatCantBeReadGetsFrostedGlassThatStillHidesTheLogo() {
        FakeHost[] h = new FakeHost[1];
        BadgeCoverView v = laidOut(h);
        v.start();
        v.align();
        v.done();
        // A good reading: the fill.
        v.copied(copy(0xFF3070A0, 0xFFFF00FF), 6L);
        assertEquals(CoverFill.Chooser.FILL, v.ground());
        // Slow twice: glass for good on this channel, no more readings.
        v.copied(copy(0xFF3070A0, 0xFFFF00FF), CoverFill.Chooser.SLOW_MS + 5);
        assertEquals(CoverFill.Chooser.FILL, v.ground());
        v.copied(copy(0xFF3070A0, 0xFFFF00FF), CoverFill.Chooser.SLOW_MS + 5);
        assertEquals(CoverFill.Chooser.GLASS, v.ground());
        assertFalse(v.sampling());
        // Drawn: the glass in the last reading's tint, frosted, over a logo of its own colour: none of it shows.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(BadgeCoverView.FADE_MS + 50));
        Bitmap bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        RectF box = new RectF();
        v.spot().place(0, 0, 1920, 1080, box);
        android.graphics.Paint logo = new android.graphics.Paint();
        logo.setColor(0xFFFF00FF);
        c.drawRect(box, logo);
        v.onDraw(c);
        v.onDraw(c);
        int p = bmp.getPixel(Math.round(box.left + 4), Math.round(box.bottom - 4));
        assertFalse("logo shows: " + Integer.toHexString(p), red(p) > 0xC0 && (p & 0xFF) > 0xC0 && ((p >> 8) & 0xFF) < 0x60);
        int tint = HomefieldBadge.frosted(0xFF3070A0);
        assertEquals((tint & 0xFF), p & 0xFF, 40);
        // A new channel: read afresh.
        h[0].name = "Kestrel News";
        h[0].key = "k9";
        v.refresh();
        v.stop();
    }

    @Test public void theFillHidesTheLogoAndTheLettersHaveASoftShadow() {
        // A bright frame (white), a logo in the box; the ground filled from a white ring: no logo left, and just above the
        // top row, clear of its letters, the shadow's soft edge darkens the white a little; far from the letters, none.
        Bitmap bmp = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFFFFFFFF);
        RectF box = new RectF(100, 80, 316, 181);
        android.graphics.Paint logo = new android.graphics.Paint();
        logo.setColor(0xFFFF00FF);
        c.drawRect(box.left + 4, box.top + 4, box.right - 4, box.bottom - 4, logo);
        HomefieldBadge b = new HomefieldBadge(null, null, null);
        b.words("Harbour Arena Prime UHD");
        CoverFill f = new CoverFill();
        f.ring(copy(0xFFFFFFFF, 0xFFFF00FF));
        int[] grid = new int[CoverFill.GW * CoverFill.GH];
        f.fill(grid);
        b.fill(grid);
        b.glass(0f);
        b.draw(c, box, 1f);
        for (int y = Math.round(box.top); y < box.bottom; y += 3) {
            for (int x = Math.round(box.left); x < box.right; x += 3) {
                int p = bmp.getPixel(x, y);
                assertFalse("logo at " + x + "," + y, red(p) > 0xC0 && ((p >> 8) & 0xFF) < 0x40 && (p & 0xFF) > 0xC0);
            }
        }
        // The shadow: dark behind the top row's middle, line two's and LIVE's; none at the box's foot corner or past it.
        float s = (HomefieldBadge.ROW_B - HomefieldBadge.ROW_T) * box.height();
        assertTrue(b.shadowAt(box.centerX(), box.top + HomefieldBadge.ROW_T * box.height() + s / 2f) > 80);
        assertTrue(b.shadowAt(box.centerX(), box.top + HomefieldBadge.LINE_Y * box.height()) > 80);
        assertTrue(b.shadowAt(box.centerX(), box.top + HomefieldBadge.LIVE_Y * box.height()) > 30);
        assertTrue(b.shadowAt(box.left + 2, box.bottom - 2) < 8);
        assertEquals(0, b.shadowAt(box.left - 60, box.top));
        assertEquals(0x59, HomefieldBadge.SHADOW >>> 24);
        assertTrue(red(bmp.getPixel(Math.round(box.left + 2), Math.round(box.bottom - 2))) > 0xF4);
    }

    /** The JVM's count of the bytes this thread has made (com.sun.management.ThreadMXBean, through a kept handle). */
    private static java.lang.invoke.MethodHandle allocatedBytes;

    static long allocated() {
        try {
            if (allocatedBytes == null) {
                Class<?> mf = Class.forName("java.lang.management.ManagementFactory");
                Object bean = mf.getMethod("getThreadMXBean").invoke(null);
                Class<?> api = Class.forName("com.sun.management.ThreadMXBean");
                allocatedBytes = java.lang.invoke.MethodHandles.publicLookup()
                        .findVirtual(api, "getThreadAllocatedBytes", java.lang.invoke.MethodType.methodType(long.class, long.class))
                        .bindTo(bean);
            }
            return (long) allocatedBytes.invokeExact(Thread.currentThread().getId());
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }
}
