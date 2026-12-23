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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Collections;

/**
 * The menu's pop-out previews for every line that chooses a look ("an in menu visualiser so I can see what each option
 * looks like ... have them pop out when I hover on the section"): which line shows what, the small screens for what
 * is shown by where and how big it is, and the whole menu drawn with each (into PREVIEW_OUT/menu when set). An invented
 * match (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class MenuLooksTest {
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

    /** The remote rested on a line of a page: the menu as it then stands. */
    private static MenuPreviews on(BoardLayer l, int line) {
        l.menu.at = line;
        l.menu.refresh();
        idle();
        return l.menu.previews;
    }

    private static void save(BoardLayer l, String name) throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir, "menu");
        out.mkdirs();
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        // a picture under it: a sky over a pitch
        Paint p = new Paint();
        p.setColor(0xFF31506B);
        c.drawRect(0, 0, 1920, 600, p);
        p.setColor(0xFF2F6B3C);
        c.drawRect(0, 600, 1920, 1080, p);
        l.draw(c);
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }

    @Test public void everyLineThatChoosesALookHasItsPreview() {
        assertEquals(MenuPreviews.GOAL, MenuPreviews.kindOf(BoardMenu.M_GOAL));
        assertEquals(MenuPreviews.COVER_WHAT, MenuPreviews.kindOf(BoardMenu.M_LOGO_WHAT));
        assertEquals(MenuPreviews.COVER_CHANNEL, MenuPreviews.kindOf(BoardMenu.M_LOGO_CHANNEL));
        assertEquals(MenuPreviews.COVER_TAG, MenuPreviews.kindOf(BoardMenu.M_LOGO_TAG));
        assertEquals(MenuPreviews.COVER_GROUND, MenuPreviews.kindOf(BoardMenu.M_LOGO_GROUND));
        assertEquals(MenuPreviews.NOTIFY, MenuPreviews.kindOf(BoardMenu.M_NOTIFY));
        assertEquals(MenuPreviews.PLACE, MenuPreviews.kindOf(BoardMenu.M_NOTIFY_AT));
        assertEquals(MenuPreviews.SIZE, MenuPreviews.kindOf(BoardMenu.M_NOTIFY_SIZE));
        assertEquals(MenuPreviews.NOTIFY_LOOK, MenuPreviews.kindOf(BoardMenu.M_NOTIFY_LOOK));
        assertEquals(MenuPreviews.POPUP, MenuPreviews.kindOf(BoardMenu.M_POPUPS));
        assertEquals(MenuPreviews.REVEAL, MenuPreviews.kindOf(BoardMenu.M_REVEAL));
        // the boards and the covers in wide strips, what pops up on the picture in small screens
        for (int k : new int[]{MenuPreviews.BOARD, MenuPreviews.MINE, MenuPreviews.LOGO, MenuPreviews.STYLE, MenuPreviews.HERE,
                MenuPreviews.GOAL, MenuPreviews.COVER_WHAT, MenuPreviews.COVER_GROUND}) {
            assertTrue("kind " + k, !MenuPreviews.screens(k));
        }
        for (int k : new int[]{MenuPreviews.NOTIFY, MenuPreviews.PLACE, MenuPreviews.SIZE, MenuPreviews.NOTIFY_LOOK, MenuPreviews.POPUP,
                MenuPreviews.REVEAL}) {
            assertTrue("kind " + k, MenuPreviews.screens(k));
        }
        // switches and the lines that only open something show nothing
        assertEquals(MenuPreviews.NONE, MenuPreviews.kindOf(BoardMenu.M_LINEUPS));
        assertEquals(MenuPreviews.NONE, MenuPreviews.kindOf(BoardMenu.M_BOARD_NOW));
    }

    @Test public void thePreviewKeepsOffTheScoreboard() {
        // beside its line, inside the screen
        assertEquals(390f, BoardMenu.stripTop(540f, 300f, 1080f, 24f, 200f, 1150f, 0, 0, 0, 0), 0.01f);
        assertEquals(24f, BoardMenu.stripTop(60f, 300f, 1080f, 24f, 200f, 1150f, 0, 0, 0, 0), 0.01f);
        assertEquals(756f, BoardMenu.stripTop(1060f, 300f, 1080f, 24f, 200f, 1150f, 0, 0, 0, 0), 0.01f);
        // a board at the top left under it: the preview goes under the board
        assertEquals(181f, BoardMenu.stripTop(160f, 300f, 1080f, 24f, 200f, 1150f, 85, 55, 616, 157), 0.01f);
        // a board at the bottom: over it
        assertEquals(576f, BoardMenu.stripTop(1000f, 300f, 1080f, 24f, 200f, 1150f, 85, 900, 616, 1000), 0.01f);
        // a board clear of it (to its left, or well away from the line): as it was
        assertEquals(24f, BoardMenu.stripTop(60f, 300f, 1080f, 24f, 700f, 1150f, 85, 55, 616, 157), 0.01f);
        assertEquals(390f, BoardMenu.stripTop(540f, 300f, 1080f, 24f, 200f, 1150f, 85, 55, 616, 157), 0.01f);
    }

    @Test public void whatAStylePopsUpAsAndHowAPosterIsNamed() {
        assertEquals(BoardLayer.MAP_OFF, BoardLayer.mapOf("off"));
        assertEquals(BoardLayer.MAP_BAR, BoardLayer.mapOf("classic"));
        assertEquals(BoardLayer.MAP_PAGE, BoardLayer.mapOf("strap"));
        assertEquals(BoardLayer.MAP_PLATE, BoardLayer.mapOf("banner"));
        assertEquals(BoardLayer.MAP_PLATE, BoardLayer.mapOf("trophy"));
        assertEquals(BoardLayer.MAP_POSTER, BoardLayer.mapOf("poster_poster"));
        assertEquals(BoardLayer.MAP_POSTER, BoardLayer.mapOf("poster_auto"));
        String sofa = com.gathin.broadcast.PosterLooks.SOFA, other = com.gathin.broadcast.PosterLooks.NAMES[0].equals(sofa)
                ? com.gathin.broadcast.PosterLooks.NAMES[1] : com.gathin.broadcast.PosterLooks.NAMES[0];
        // not made yet: its name alone; made as asked; an example fixture's; another look in its place; none at all
        assertEquals("Studio sofa", BoardLayer.thumbName("Studio sofa", sofa, "", false, false));
        assertEquals("Studio sofa", BoardLayer.thumbName("Studio sofa", sofa, sofa, false, true));
        assertEquals("Studio sofa  ·  an example", BoardLayer.thumbName("Studio sofa", sofa, sofa, true, true));
        assertEquals("Studio sofa  ·  shows " + com.gathin.broadcast.FixturePosters.words(other),
                BoardLayer.thumbName("Studio sofa", sofa, other, false, true));
        assertEquals("Studio sofa  ·  no picture for it", BoardLayer.thumbName("Studio sofa", sofa, "", false, true));
    }

    @Test public void restingOnALinePopsItsPreviewOutAndFlickingThroughMakesNothing() throws Exception {
        BoardLayer l = menuOverAMatch();
        MenuPreviews p = l.menu.previews;
        // onto Pop-up position and off again before the remote has rested: nothing drawn, nothing made
        int made = p.made;
        l.menu.at = BoardMenu.M_NOTIFY_AT;
        l.menu.refresh();
        assertTrue(!p.showing());
        l.menu.at = BoardMenu.M_VAR;
        l.menu.refresh();
        idle();
        assertTrue(!p.showing());
        assertEquals(made, p.made);
        // rested on Pop-up position: three small screens, the place now in the middle, those either side
        p = on(l, BoardMenu.M_NOTIFY_AT);
        assertTrue(p.showing());
        assertEquals(MenuPreviews.PLACE, p.shownKind());
        assertTrue(p.screensShown());
        String place = BoardPrefs.notifyPlace(app, l.boardAtTop());
        assertEquals(com.gathin.broadcast.PopUps.placeWords(place), p.name(0));
        assertTrue("the screen drawn", drawn(p.bitmap(0)) > 200);
        assertNotEquals(p.name(0), p.name(1));
        int screens = p.made;
        save(l, "pop-up-position");
        // Right: the next place, drawn into the same bitmaps
        l.menu.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        idle();
        assertEquals(com.gathin.broadcast.PopUps.placeWords(BoardPrefs.notifyPlace(app, l.boardAtTop())), p.name(0));
        assertNotEquals(place, BoardPrefs.notifyPlace(app, l.boardAtTop()));
        assertEquals(screens, p.made);
        // each of the rest, as it is rested on
        p = on(l, BoardMenu.M_NOTIFY_SIZE);
        assertEquals(MenuPreviews.SIZE, p.shownKind());
        assertEquals(com.gathin.broadcast.PopUps.sizeWords(BoardPrefs.notifySize(app)), p.name(0));
        save(l, "pop-up-size");
        p = on(l, BoardMenu.M_NOTIFY);
        assertEquals(MenuPreviews.NOTIFY, p.shownKind());
        // two choices: the one now, and the other once
        assertEquals("", p.name(-1));
        assertNotEquals(p.name(0), p.name(1));
        save(l, "notifications");
        p = on(l, BoardMenu.M_NOTIFY_LOOK);
        assertEquals(MenuPreviews.NOTIFY_LOOK, p.shownKind());
        save(l, "pop-up-look");
        p = on(l, BoardMenu.M_POPUPS);
        assertEquals(MenuPreviews.POPUP, p.shownKind());
        assertEquals(BoardPrefs.popupWords(BoardPrefs.popupStyle(app)), p.name(0));
        save(l, "kick-off-and-goal-pop-ups");
        assertEquals(screens, p.made);
        // the board mid-goal in each goal animation: wide strips (the same ones Board style draws into)
        p = on(l, BoardMenu.M_GOAL);
        assertEquals(MenuPreviews.GOAL, p.shownKind());
        assertTrue(!p.screensShown());
        assertEquals(com.gathin.broadcast.GoalLooks.name(BoardPrefs.goalLook(app)), p.name(0));
        assertTrue("the board drawn", drawn(p.bitmap(0)) > 200);
        save(l, "goal-animation");
        // the cover with each choice of its details (in a look that draws the channel's words, when there is one)
        for (String look : BoardPrefs.logoLooks()) {
            if (look.toLowerCase(java.util.Locale.ROOT).contains("sport")) {
                BoardPrefs.setLogoLook(app, look);
                break;
            }
        }
        p = on(l, BoardMenu.M_LOGO_GROUND);
        assertEquals(MenuPreviews.COVER_GROUND, p.shownKind());
        assertEquals(com.gathin.broadcast.CoverLooks.groundWords(BoardPrefs.logoGround(app)), p.name(0));
        save(l, "logo-background");
        p = on(l, BoardMenu.M_LOGO_WHAT);
        assertEquals(MenuPreviews.COVER_WHAT, p.shownKind());
        save(l, "logo-what");
        p = on(l, BoardMenu.M_LOGO_TAG);
        assertEquals(MenuPreviews.COVER_TAG, p.shownKind());
        save(l, "logo-picture-tag");
        p = on(l, BoardMenu.M_LOGO_CHANNEL);
        assertEquals(MenuPreviews.COVER_CHANNEL, p.shownKind());
        assertEquals("", p.name(-1));
        save(l, "logo-channel");
        // a line with nothing to show: gone at once
        l.menu.at = BoardMenu.M_VAR;
        l.menu.refresh();
        assertTrue(!p.showing());
    }

    @Test public void thePosterLooksShowTheirPicturesOnceTheyAreIn() throws Exception {
        BoardLayer l = menuOverAMatch();
        // (tests make no posters: one put in as the posters' thread would, from the family's pack when it is there)
        File art = new File("../../overlays/art-private/posters/sofa_int_mil.webp");
        Bitmap plate = art.exists() ? android.graphics.BitmapFactory.decodeFile(art.getPath()) : null;
        Bitmap small;
        if (plate != null) {
            small = Bitmap.createScaledBitmap(plate, Math.max(8, 225 * plate.getWidth() / plate.getHeight()), 225, true);
        } else {
            small = Bitmap.createBitmap(112, 225, Bitmap.Config.ARGB_8888);
            small.eraseColor(0xFF7A2E2E);
        }
        String sofa = com.gathin.broadcast.PosterLooks.SOFA;
        l.posterThumbs.put(sofa + "|" + game().id, new Object[]{small, sofa, "1"});
        BoardPrefs.setPopupStyle(app, com.gathin.broadcast.PosterPops.PREFIX + sofa);
        MenuPreviews p = on(l, BoardMenu.M_POPUPS);
        assertEquals(MenuPreviews.POPUP, p.shownKind());
        assertEquals(BoardPrefs.popupWords(com.gathin.broadcast.PosterPops.PREFIX + sofa) + "  ·  an example", p.name(0));
        save(l, "kick-off-and-goal-pop-ups-poster");
        BoardPrefs.setCardReveal(app, sofa);
        p = on(l, BoardMenu.M_REVEAL);
        assertEquals(MenuPreviews.REVEAL, p.shownKind());
        assertEquals(com.gathin.broadcast.FixturePosters.words(sofa) + "  ·  an example", p.name(0));
        assertTrue("the card drawn", drawn(p.bitmap(0)) > 200);
        save(l, "card-reveal");
    }

    private static int drawn(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 4) for (int x = 0; x < b.getWidth(); x += 4) if ((b.getPixel(x, y) >>> 24) != 0) n++;
        return n;
    }
}
