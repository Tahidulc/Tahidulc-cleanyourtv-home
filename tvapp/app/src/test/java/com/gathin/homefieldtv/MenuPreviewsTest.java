package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Collections;

/**
 * The scoreboard menu's previews (MenuPreviews), the family's "give me a preview for each scoreboard and logo when
 * scrolling through which one I want": on Board style and Logo look, the one chosen and those either side drawn with the
 * match, each step drawn again into the same bitmaps (none made as the remote steps), the choice made on the board as
 * before; the menu drawn without making anything. An invented match (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class MenuPreviewsTest {
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "770019";
        g.slug = "eng.1";
        g.league = "Premier League";
        g.leagueName = "Premier League";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    private BoardLayer menuOverAMatch() {
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 2, 1, Game.LIVE, false, 67 * 60, "68'")), now, 0, null, true, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
        assertTrue(l.menu.open);
        return l;
    }

    private static void key(BoardLayer l, int code) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER) l.menu.ok();
        else if (code == KeyEvent.KEYCODE_BACK) l.menu.back();
        else l.menu.key(code);
        idle();
    }

    @Test public void steppingBoardStyleChangesThePreviewInTheSameBitmaps() {
        BoardLayer l = menuOverAMatch();
        MenuPreviews p = l.menu.previews;
        assertNotNull(p);
        // On Scoreboard, nothing to preview.
        assertEquals(MenuPreviews.NONE, p.shownKind());
        // Right to Board style: the look chosen in the middle, the ones either side.
        key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(BoardMenu.M_LOOK, l.menu.at);
        assertTrue(p.showing());
        assertEquals(MenuPreviews.BOARD, p.shownKind());
        l.menu.ok();
        BoardBug.Style was = BoardPrefs.style(app);
        assertEquals(was.label, p.name(0));
        Bitmap mid = p.bitmap(0);
        assertTrue("the board drawn into it", drawn(mid) > 200);
        int made = p.made;
        java.util.Set<Bitmap> six = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int s = -1; s <= 1; s++) six.add(p.bitmap(s));
        // Right: the next look on the board at once (as before), and in the preview.
        for (int i = 0; i < 4; i++) {
            key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
            BoardBug.Style now = BoardPrefs.style(app);
            assertNotEquals(was, now);
            assertEquals(now, l.bug.style());
            assertEquals(now.label, p.name(0));
            for (int s = -1; s <= 1; s++) six.add(p.bitmap(s));
            was = now;
        }
        // the same six bitmaps all along (three on the screen, three drawn into), none made as it stepped
        assertEquals(made, p.made);
        assertEquals(6, six.size());
        key(l, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(BoardPrefs.style(app).label, p.name(0));
        assertEquals(made, p.made);
        // Away from it (down to the tiles): no preview; closed, the bitmaps let go.
        key(l, KeyEvent.KEYCODE_DPAD_DOWN);
        key(l, KeyEvent.KEYCODE_DPAD_DOWN);
        assertTrue(!p.showing());
        l.menu.close();
        assertEquals(null, p.bitmap(0));
    }

    @Test public void steppingLogoLookChangesThePreviewedCover() {
        BoardLayer l = menuOverAMatch();
        MenuPreviews p = l.menu.previews;
        key(l, KeyEvent.KEYCODE_DPAD_DOWN);
        key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(BoardMenu.M_LOGO_LOOK, l.menu.at);
        l.menu.ok();
        assertEquals(MenuPreviews.LOGO, p.shownKind());
        String look = BoardPrefs.logoLook(app);
        assertEquals(BoardPrefs.logoLookWords(look), p.name(0));
        Bitmap before = p.bitmap(0);
        key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(BoardPrefs.nextLogoLook(look, 1), BoardPrefs.logoLook(app));
        assertEquals(BoardPrefs.logoLookWords(BoardPrefs.logoLook(app)), p.name(0));
        assertNotEquals(before, p.bitmap(0));
        assertTrue("the cover drawn into it", drawn(p.bitmap(0)) > 100);
        // Whitebrook Road style and This channel's logo, on Logo details.
        MenuWalk.to(l.menu, BoardMenu.M_LOGO_STYLE, c -> key(l, c));
        assertEquals(MenuPreviews.STYLE, p.shownKind());
        assertEquals(com.gathin.broadcast.BrandStyles.name(BoardPrefs.logoStyle(app)), p.name(0));
        key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(com.gathin.broadcast.BrandStyles.name(1), p.name(0));
    }

    /** The bytes this thread has made so far (the JVM's own count; read by reflection: not in Android's API). */
    private static long allocated() throws Exception {
        Object mx = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
        return (Long) Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes").invoke(mx);
    }

    /**
     * A canvas whose drawing does nothing, so the count is the menu's own work: Robolectric's
     * canvas makes a few bytes of its own on every call, which would drown it.
     */
    private static final class Quiet extends Canvas {
        Quiet(Bitmap b) { super(b); }
        @Override public void drawText(String t, float x, float y, Paint p) { }
        @Override public void drawText(String t, int a, int b, float x, float y, Paint p) { }
        @Override public void drawText(CharSequence t, int a, int b, float x, float y, Paint p) { }
        @Override public void drawText(char[] t, int a, int b, float x, float y, Paint p) { }
        @Override public void drawRoundRect(RectF r, float rx, float ry, Paint p) { }
        @Override public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, Paint p) { }
        @Override public void drawRect(RectF r, Paint p) { }
        @Override public void drawRect(float l, float t, float r, float b, Paint p) { }
        @Override public void drawCircle(float x, float y, float r, Paint p) { }
        @Override public void drawLine(float a, float b, float c, float d, Paint p) { }
        @Override public void drawPath(Path path, Paint p) { }
        @Override public void drawBitmap(Bitmap b, Rect from, RectF to, Paint p) { }
        @Override public void drawBitmap(Bitmap b, Rect from, Rect to, Paint p) { }
        @Override public void drawBitmap(Bitmap b, float x, float y, Paint p) { }
    }

    /** The bytes one frame of v makes, over 50 frames after 5 to settle. */
    private static long perFrame(View v, Canvas c) throws Exception {
        for (int i = 0; i < 5; i++) v.draw(c);
        allocated();
        long before = allocated();
        for (int i = 0; i < 50; i++) v.draw(c);
        return (allocated() - before) / 50;
    }

    @Test public void theMenuIsDrawnWithoutMakingAnything() throws Exception {
        BoardLayer l = menuOverAMatch();
        key(l, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(l.menu.previews.showing());
        Canvas c = new Quiet(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888));
        // What View.draw makes on its own here (a few hundred bytes of Robolectric's), taken off.
        View empty = new View(RuntimeEnvironment.getApplication());
        empty.layout(0, 0, 100, 100);
        long base = perFrame(empty, c);
        // The home page with the boards' strip, then a page with its preview beside it: the same
        // panel shade and preview bitmaps frame after frame.
        int made = l.menu.previews.made;
        long home = perFrame(l.menu, c) - base;
        Object shade = l.menu.panelShade;
        l.menu.draw(c);
        assertSame(shade, l.menu.panelShade);
        MenuWalk.to(l.menu, BoardMenu.M_LOGO_STYLE, code -> key(l, code));
        assertTrue(l.menu.previews.showing());
        long page = perFrame(l.menu, c) - base;
        assertEquals(made, l.menu.previews.made);
        // What is left is the shared OK key glyph's few dozen bytes and the JVM's warming up; a
        // bitmap or a layout made each frame would be far over this.
        assertTrue("bytes made per frame on the home page: " + home, home < 2_048);
        assertTrue("bytes made per frame on a page: " + page, page < 2_048);
    }

    /** How many of a bitmap's pixels (every 4th) are not see-through. */
    private static int drawn(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 4) for (int x = 0; x < b.getWidth(); x += 4) if ((b.getPixel(x, y) >>> 24) != 0) n++;
        return n;
    }

    /** Pure: the lines that preview. */
    @Test public void theLinesThatPreview() {
        assertEquals(MenuPreviews.BOARD, MenuPreviews.kindOf(BoardMenu.M_LOOK));
        assertEquals(MenuPreviews.MINE, MenuPreviews.kindOf(BoardMenu.M_MINE));
        assertEquals(MenuPreviews.LOGO, MenuPreviews.kindOf(BoardMenu.M_LOGO_LOOK));
        assertEquals(MenuPreviews.STYLE, MenuPreviews.kindOf(BoardMenu.M_LOGO_STYLE));
        assertEquals(MenuPreviews.HERE, MenuPreviews.kindOf(BoardMenu.M_LOGO_HERE));
        assertEquals(MenuPreviews.NONE, MenuPreviews.kindOf(BoardMenu.M_BOARD));
        assertSame(MenuPreviews.NONE, MenuPreviews.kindOf(BoardMenu.TILE));
    }
}
