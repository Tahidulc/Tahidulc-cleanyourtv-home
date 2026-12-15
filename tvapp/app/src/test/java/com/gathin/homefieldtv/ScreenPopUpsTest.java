package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PopUps;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The scoreboard's notifications as pop-ups on screen (PopUps), Homefield TV's side: out of the board unless the family
 * sets Notifications to pop up on screen; then a card of its own in the board's look, for every look there is, where the
 * family put it for a board at the top (the lower-third centre, under the board, the opposite corner) or at the bottom
 * (above the board, a top-centre banner, the opposite corner), never over the board, one at a time with the rest waiting
 * their turn, coming in over about 300 ms, held about six seconds and fading out over about 250 ms. Made-up clubs
 * (Whitebrook v Riverside) and a made-up competition, its crests and icon drawn here. With PREVIEW_OUT set, 1080p
 * pictures of a few looks with the board at the top and at the bottom.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ScreenPopUpsTest {
    private static final int SW = 1920, SH = 1080;
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
        BoardPrefs.setLogoOn(app, false);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "popups-1";
        g.slug = "made.up";
        g.league = "Northern Shield";
        g.leagueName = "Northern Shield";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    /** A made-up crest: a shield in a club's colours, striped. */
    static Bitmap crest(int body, int stripe) {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path s = new android.graphics.Path();
        s.moveTo(12, 8);
        s.lineTo(84, 8);
        s.lineTo(84, 50);
        s.quadTo(84, 80, 48, 92);
        s.quadTo(12, 80, 12, 50);
        s.close();
        p.setColor(0xFFF4F1E6);
        c.drawPath(s, p);
        c.save();
        c.clipPath(s);
        p.setColor(body);
        c.drawRect(12, 8, 84, 92, p);
        p.setColor(stripe);
        for (int x = 22; x < 84; x += 20) c.drawRect(x, 8, x + 9, 92, p);
        c.restore();
        return b;
    }

    /** A made-up competition's icon: a five-pointed star in a ring (no one's logo). */
    static Bitmap icon() {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(10);
        c.drawCircle(64, 64, 54, p);
        p.setStyle(Paint.Style.FILL);
        android.graphics.Path star = new android.graphics.Path();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? 38 : 16;
            float x = 64 + (float) Math.cos(a) * r, y = 64 + (float) Math.sin(a) * r;
            if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
        }
        star.close();
        c.drawPath(star, p);
        return b;
    }

    /** The board at the top left (the standard place) or at the bottom left. */
    private void boardAt(boolean top) {
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        if (!top) p.by = 1f - 0.045f - p.bh;
        BoardPrefs.setPlace(app, "preview", p);
    }

    private BoardLayer layer(BoardBug.Style st, boolean top) {
        BoardPrefs.setStyle(app, st);
        boardAt(top);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        l.bug.style(st);
        l.madeUpPictures(crest(0xFF1B458F, 0xFFF2C230), crest(0xFFC8102E, 0xFF1A1A1A), icon());
        out(l, null);
        return l;
    }

    private void out(BoardLayer l, BoardDrop.Drop d) {
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
    }

    private static final String[] YELLOW = {"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"};

    /** Every kind the board says, as it builds them. */
    private static List<BoardDrop.Drop> kinds(BoardLayer l) {
        List<BoardDrop.Drop> out = new ArrayList<>();
        out.add(l.goalDrop(1, "J. Smith", "23'"));
        out.add(l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, YELLOW));
        out.add(l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"61'", "Red Card", "Eli Brandt", "away", "k2", "0"}));
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "J. Smith", "11", "T. Reyes", "12"});
        out.add(l.subsDrop(group));
        out.add(l.momentDrop("KICK-OFF", null));
        out.add(l.momentDrop("HALF TIME", "1–0"));
        out.add(l.momentDrop("FULL TIME", "2–1"));
        out.add(l.addedDrop(4));
        return out;
    }

    private static Bitmap draw(View v) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    private static int opaque(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x += 2) if ((b.getPixel(x, y) >>> 24) > 0xC0) n++;
        return n;
    }

    // ---- the setting -----------------------------------------------------------------------------------------------------

    @Test public void outOfTheBoardUnlessSetAndNothingChangesForThoseWhoHaveNotSetIt() {
        assertEquals(PopUps.OUT, BoardPrefs.notifyMode(app));
        assertEquals(PopUps.OUT, PopUps.mode(null));
        assertEquals(PopUps.OUT, PopUps.mode("something else"));
        assertFalse(PopUps.onScreen(null));
        BoardLayer l = layer(BoardBug.Style.CLASSIC, true);
        assertFalse(l.popsOnScreen());
        BoardDrop.Drop goal = l.goalDrop(1, "J. Smith", "23'");
        out(l, goal);
        // Out of the board as always: beside it, in line with it, tucked under its end.
        assertFalse(l.drop.detached());
        assertTrue(l.popAt().isEmpty());
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) l.bug.getLayoutParams(), d = (FrameLayout.LayoutParams) l.drop.getLayoutParams();
        assertEquals(b.topMargin, d.topMargin);
        assertEquals(b.leftMargin + b.width - l.dropTuck(), d.leftMargin);

        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        assertEquals(PopUps.SCREEN, BoardPrefs.notifyMode(app));
        assertTrue(l.popsOnScreen());
        out(l, l.goalDrop(1, "J. Smith", "23'"));
        assertTrue(l.drop.detached());
        assertFalse(l.popAt().isEmpty());
        // And back: out of the board again.
        BoardPrefs.setNotifyMode(app, PopUps.OUT);
        out(l, l.goalDrop(1, "J. Smith", "24'"));
        assertFalse(l.drop.detached());
        assertEquals(1f, l.drop.getAlpha(), 0f);
    }

    @Test public void theMenuSaysItAndStepsThroughTheChoicesForWhereTheBoardIs() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertEquals(BoardMenu.M_ALERTS + 1, BoardMenu.M_NOTIFY);
        assertTrue(lines[BoardMenu.M_NOTIFY], lines[BoardMenu.M_NOTIFY].startsWith("Notifications:  ‹  Pop out of the board  ›"));
        assertTrue(lines[BoardMenu.M_NOTIFY_AT], lines[BoardMenu.M_NOTIFY_AT].startsWith("Pop-ups, board at the top:  ‹  Lower-third centre  ›"));
        m.notifyTop = false;
        m.notifyAt = PopUps.placeWords(PopUps.ABOVE);
        m.notify = PopUps.modeWords(PopUps.SCREEN);
        lines = BoardMenu.menuLines(m);
        assertTrue(lines[BoardMenu.M_NOTIFY].startsWith("Notifications:  ‹  Pop up on screen  ›"));
        assertTrue(lines[BoardMenu.M_NOTIFY_AT].startsWith("Pop-ups, board at the bottom:  ‹  Above the board  ›"));
        assertEquals(PopUps.SCREEN, PopUps.step(PopUps.MODES, PopUps.OUT, 1));
        assertEquals(PopUps.OUT, PopUps.step(PopUps.MODES, PopUps.SCREEN, 1));
        assertEquals(PopUps.SCREEN, PopUps.step(PopUps.MODES, PopUps.OUT, -1));
    }

    @Test public void thePlacesFollowTheBoardEachKeptApart() {
        assertArrayEquals(new String[]{PopUps.LOWER_THIRD, PopUps.UNDER, PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_LEFT,
                PopUps.TOP_RIGHT, PopUps.CORNER}, PopUps.places(true));
        assertArrayEquals(new String[]{PopUps.ABOVE, PopUps.BANNER, PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_LEFT,
                PopUps.TOP_RIGHT, PopUps.CORNER}, PopUps.places(false));
        assertEquals(PopUps.LOWER_THIRD, BoardPrefs.notifyPlace(app, true));
        assertEquals(PopUps.ABOVE, BoardPrefs.notifyPlace(app, false));
        // A place another half has is not this half's: its default instead.
        assertEquals(PopUps.LOWER_THIRD, PopUps.place(PopUps.BANNER, true));
        assertEquals(PopUps.ABOVE, PopUps.place(PopUps.UNDER, false));
        assertEquals(PopUps.CORNER, PopUps.place(PopUps.CORNER, false));
        // Kept apart: the top's choice leaves the bottom's as it was.
        BoardPrefs.setNotifyPlace(app, true, PopUps.UNDER);
        assertEquals(PopUps.UNDER, BoardPrefs.notifyPlace(app, true));
        assertEquals(PopUps.ABOVE, BoardPrefs.notifyPlace(app, false));
        BoardPrefs.setNotifyPlace(app, false, PopUps.BANNER);
        assertEquals(PopUps.UNDER, BoardPrefs.notifyPlace(app, true));
        assertEquals(PopUps.BANNER, BoardPrefs.notifyPlace(app, false));
        assertEquals("Lower-third centre", PopUps.placeWords(PopUps.LOWER_THIRD));
        assertEquals("Under the board", PopUps.placeWords(PopUps.UNDER));
        assertEquals("Opposite corner", PopUps.placeWords(PopUps.CORNER));
        assertEquals("Above the board", PopUps.placeWords(PopUps.ABOVE));
        assertEquals("Top-centre banner", PopUps.placeWords(PopUps.BANNER));
        // The board's half says which: the standard place is at the top, one moved down is at the bottom.
        assertTrue(layer(BoardBug.Style.CLASSIC, true).boardAtTop());
        assertFalse(layer(BoardBug.Style.CLASSIC, false).boardAtTop());
    }

    @Test public void eachPlaceIsWhereItSaysInTheSafeAreaAndClearOfTheBoard() {
        int mx = Math.round(SW * PopUps.SAFE), my = Math.round(SH * PopUps.SAFE), pw = 520, ph = 48;
        // Board top left.
        int bl = 120, bt = 60, bw = 330, bh = 52;
        int[] lt = PopUps.at(PopUps.LOWER_THIRD, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals((SW - pw) / 2, lt[0]);
        assertEquals(SH - my - ph, lt[1]);
        int[] un = PopUps.at(PopUps.UNDER, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals(bl, un[0]);
        assertEquals(bt + bh + PopUps.gap(ph, SH), un[1]);
        assertTrue("a gap under the board", un[1] > bt + bh);
        int[] co = PopUps.at(PopUps.CORNER, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals(SW - mx - pw, co[0]);
        assertEquals(SH - my - ph, co[1]);
        // Board bottom left.
        bt = SH - 60 - bh;
        int[] ab = PopUps.at(PopUps.ABOVE, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals(bl, ab[0]);
        assertEquals(bt - PopUps.gap(ph, SH) - ph, ab[1]);
        int[] ba = PopUps.at(PopUps.BANNER, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals((SW - pw) / 2, ba[0]);
        assertEquals(my, ba[1]);
        co = PopUps.at(PopUps.CORNER, SW, SH, bl, bt, bw, bh, pw, ph);
        assertEquals(SW - mx - pw, co[0]);
        assertEquals(my, co[1]);
        // A board on the right: its corner's across on the left, under it lined up with its right end.
        bl = SW - 120 - bw;
        bt = 60;
        assertEquals(mx, PopUps.at(PopUps.CORNER, SW, SH, bl, bt, bw, bh, pw, ph)[0]);
        assertEquals(bl + bw - pw, PopUps.at(PopUps.UNDER, SW, SH, bl, bt, bw, bh, pw, ph)[0]);
    }

    @Test public void aPopUpNeverCoversTheBoardWhereverTheBoardIs() {
        int mx = Math.round(SW * PopUps.SAFE), my = Math.round(SH * PopUps.SAFE);
        int[][] sizes = {{300, 40}, {700, 56}, {1100, 64}};
        int[] lefts = {60, 400, 800, 1300, 1600}, tops = {30, 200, 420, 600, 860, 1000};
        int[] heights = {40, 60, 110};
        for (int bh : heights) {
            for (int bl : lefts) {
                for (int bt0 : tops) {
                    int bw = 300, bt = Math.min(bt0, SH - bh - 10);
                    boolean top = PopUps.boardAtTop(bt, bh, SH);
                    for (String place : PopUps.places(top)) {
                        for (int[] s : sizes) {
                            int[] at = PopUps.at(place, SW, SH, bl, bt, bw, bh, s[0], s[1]);
                            String what = place + " board " + bl + "," + bt + " " + bh + " pop " + s[0] + "x" + s[1] + " at " + at[0] + "," + at[1];
                            assertFalse(what, PopUps.overlaps(at[0], at[1], s[0], s[1], bl, bt, bw, bh));
                            assertTrue(what, at[0] >= mx && at[0] + s[0] <= SW - mx);
                            assertTrue(what, at[1] >= 0 && at[1] + s[1] <= SH);
                            if (at[1] >= my && at[1] + s[1] <= SH - my) continue;
                            // only off the safe area to keep clear of a board right at its edge
                            assertTrue(what, bt < my + s[1] * 2 || bt + bh > SH - my - s[1] * 2);
                        }
                    }
                }
            }
        }
        // On the screen itself: each place, for a board at the top and at the bottom, clear of it.
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (boolean top : new boolean[]{true, false}) {
            for (String place : PopUps.places(top)) {
                BoardPrefs.setNotifyPlace(app, top, place);
                BoardLayer l = layer(BoardBug.Style.TILES_V2, top);
                for (BoardDrop.Drop d : kinds(l)) {
                    out(l, d);
                    Rect pop = l.popAt(), board = l.boardBox();
                    String what = (top ? "top " : "bottom ") + place + " " + d.chip + " " + pop + " board " + board;
                    assertFalse(what, pop.isEmpty());
                    assertFalse(what, Rect.intersects(pop, board));
                    assertTrue(what, pop.left >= 0 && pop.right <= SW && pop.top >= 0 && pop.bottom <= SH);
                    if (PopUps.UNDER.equals(place)) assertTrue(what, pop.top > board.bottom);
                    if (PopUps.ABOVE.equals(place)) assertTrue(what, pop.bottom < board.top);
                    if (PopUps.LOWER_THIRD.equals(place)) assertTrue(what, pop.top > SH * 2 / 3 && Math.abs(pop.centerX() - SW / 2) <= 1);
                    if (PopUps.BANNER.equals(place)) assertTrue(what, pop.bottom < SH / 3 && Math.abs(pop.centerX() - SW / 2) <= 1);
                    if (PopUps.CORNER.equals(place)) assertTrue(what, pop.right > SW * 2 / 3 && (top ? pop.top > SH / 2 : pop.bottom < SH / 2));
                }
            }
        }
    }

    // ---- in every look ---------------------------------------------------------------------------------------------------

    @Test public void everyRegisteredLookDrawsItsPopUps() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (BoardBug.Style st : BoardBug.Style.values()) {
            for (boolean top : new boolean[]{true, false}) {
                BoardLayer l = layer(st, top);
                BoardBug.StripLook look = l.bug.popLook();
                assertNotNull(st.name(), look);
                assertNotNull(st + ": the competition's icon on its pop-ups", look.mark);
                for (BoardDrop.Drop d : kinds(l)) {
                    String name = st + " " + (top ? "top" : "bottom") + " " + d.chip;
                    out(l, d);
                    assertTrue(name, l.drop.detached());
                    assertSame(name, d, l.drop.showing());
                    Bitmap b = draw(l.drop);
                    assertTrue(name + ": drawn", opaque(b) > 50);
                    // its own ground, round at both ends: the corners' outside left clear
                    if (!look.flush) assertTrue(name, (b.getPixel(0, b.getHeight() - 1) >>> 24) < 0x80);
                }
            }
        }
    }

    @Test public void theSkyLooksWearTheirOwnWhiteAndTheCompetitionsIconAlone() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.SKY_RIBBON}) {
            BoardLayer l = layer(st, true);
            BoardBug.StripLook s = l.bug.popLook();
            assertEquals(com.gathin.broadcast.KitBoards.SKY_PANEL, s.ground);
            assertTrue(s.light);
            assertNotNull(s.mark);
            // Its icon in the look's blue, not white on white.
            assertEquals(s.block, s.markTint);
            assertEquals(com.gathin.broadcast.KitBoards.SKY_ROYAL, s.markTint);
        }
    }

    // ---- coming and going ------------------------------------------------------------------------------------------------

    @Test public void inSlideAndFadeHeldThenFadedAndPlainInLight() {
        float[] f = new float[2];
        PopUps.in(0f, 48, true, false, f);
        assertEquals(0f, f[0], 1e-4f);
        assertEquals(PopUps.slide(48), f[1], 1e-3f);
        assertTrue("about 26 px at 1080p", f[1] > 20 && f[1] < 32);
        PopUps.in(1f, 48, true, false, f);
        assertEquals(1f, f[0], 1e-4f);
        assertEquals(0f, f[1], 1e-4f);
        PopUps.in(0.3f, 48, false, false, f);
        assertTrue("down from above in the top half", f[1] < 0);
        PopUps.in(0.3f, 48, true, true, f);
        assertEquals("Light: a plain fade", 0f, f[1], 0f);
        assertTrue(f[0] > 0 && f[0] < 1);
        assertEquals(1f, PopUps.going(0f), 0f);
        assertEquals(0f, PopUps.going(1f), 0f);
        assertEquals(300L, PopUps.IN_MS);
        assertEquals(6_000L, PopUps.HOLD_MS);
        assertEquals(250L, PopUps.OUT_MS);
        assertTrue(PopUps.slidesUp(900, 48, SH));
        assertFalse(PopUps.slidesUp(60, 48, SH));
    }

    @Test public void theyQueueOneAtATimeNeverOverEachOther() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        tv.get().setContentView(l);
        idle(100);
        BoardDrop.Drop a = l.goalDrop(1, "J. Smith", "23'"), b = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, YELLOW),
                c = l.addedDrop(4);
        for (BoardDrop.Drop d : new BoardDrop.Drop[]{a, b, c}) {
            d.checked = true;
            l.drop(d);
        }
        // The first up on its own, the other two waiting their turn in order.
        assertSame(a, l.drop.showing());
        assertTrue(l.drop.detached());
        assertEquals(2, l.queued().size());
        assertSame(b, l.queued().get(0));
        // Held about six seconds (an alert of several pages its pages' time), one view, so never two over each other.
        long held = l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS);
        assertTrue(held >= PopUps.IN_MS + PopUps.HOLD_MS);
        for (long t = 0; t < held - 400; t += 100) {
            assertSame("still up at " + t, a, l.drop.showing());
            idle(100);
        }
        // Then it goes, and only then the next comes, where the family put it, the last one waiting.
        idle(PopUps.OUT_MS + 600);
        assertSame(b, l.drop.showing());
        assertEquals(1, l.queued().size());
        idle(l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS) + PopUps.OUT_MS + 600);
        assertSame(c, l.drop.showing());
        assertTrue(l.queued().isEmpty());
    }

    // ---- previews --------------------------------------------------------------------------------------------------------

    /** 1080p pictures for the family (PREVIEW_OUT only): a few looks, the board at the top and at the bottom, a goal and a card. */
    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        // the board's own strip on screen (Pop-up look: Match my scoreboard), not the broadcast pop-ups
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BOARD);
        BoardBug.Style[] looks = {BoardBug.Style.TILES_V2, BoardBug.Style.TEAM_CAPSULE, BoardBug.Style.STACK_CARD,
                BoardBug.Style.BROADCAST_BAR, BoardBug.Style.CARD, BoardBug.Style.CLASSIC, BoardBug.Style.GLASS,
                BoardBug.Style.LIGHT, BoardBug.Style.SKY_STACK, BoardBug.Style.SKY_RIBBON};
        for (BoardBug.Style st : looks) {
            for (boolean top : new boolean[]{true, false}) {
                BoardLayer l = layer(st, top);
                List<BoardDrop.Drop> k = kinds(l);
                BoardDrop.Drop d = top ? k.get(0) : k.get(1);
                out(l, d);
                Bitmap frame = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(frame);
                pitch(c);
                l.draw(c);
                try (FileOutputStream f = new FileOutputStream(new File(out, st.name().toLowerCase(java.util.Locale.ROOT)
                        + (top ? "-board-top" : "-board-bottom") + ".png"))) {
                    frame.compress(Bitmap.CompressFormat.PNG, 100, f);
                }
            }
        }
    }

    // ---- the line-ups ------------------------------------------------------------------------------------------------------

    /** A side's eleven as ESPN gives them (a 4-3-3 by place, numbered as their places) and four subs; made-up names. */
    static List<String[]> eleven(String prefix) {
        String[] places = {"G", "RB", "LB", "CM", "CD-R", "CD-L", "RM", "LM", "F", "RF", "LF"};
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            String[] p = new String[13];
            java.util.Arrays.fill(p, "");
            p[com.gathin.broadcast.LineupsBar.P_NUMBER] = String.valueOf(i + 1);
            p[com.gathin.broadcast.LineupsBar.P_SHORT] = prefix + (char) ('a' + i) + "ley";
            p[com.gathin.broadcast.LineupsBar.P_NAME] = "J. " + p[com.gathin.broadcast.LineupsBar.P_SHORT];
            p[com.gathin.broadcast.LineupsBar.P_POSITION] = i < 11 ? places[i] : "";
            p[com.gathin.broadcast.LineupsBar.P_STARTER] = i < 11 ? "1" : "0";
            p[com.gathin.broadcast.LineupsBar.P_PLACE] = i < 11 ? String.valueOf(i + 1) : "";
            out.add(p);
        }
        return out;
    }

    private static com.gathin.broadcast.LineupsBar.Data lineupsData(BoardLayer l) {
        com.gathin.broadcast.LineupsBar.Data d = new com.gathin.broadcast.LineupsBar.Data();
        d.home = com.gathin.broadcast.LineupsBar.team("Whitebrook", "4-3-3", eleven("Whit"), l.bug.lineupsKit(true), null);
        d.away = com.gathin.broadcast.LineupsBar.team("Riverside", "4-3-3", eleven("Riv"), l.bug.lineupsKit(false), null);
        d.kickoff = "15:00";
        return d;
    }

    /**
     * The line-ups are the launcher's card (LineupsCard) in the bottom-left corner of the safe area (just above the board
     * when the board is in that corner), its size from the screen's width, never over the board, in the board's style's
     * colours, up for all its pages and then gone.
     */
    @Test public void theLineUpsAreTheLaunchersCardInTheBottomLeftCornerUpForAllItsPages() {
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.CLASSIC, BoardBug.Style.SKY_RIBBON}) {
            for (boolean top : new boolean[]{true, false}) {
                BoardLayer l = layer(st, top);
                String what = st + (top ? " top" : " bottom");
                com.gathin.broadcast.LineupsBar.Data d = lineupsData(l);
                l.showBar(d);
                View up = l.lineupsBarUp();
                assertNotNull(what, up);
                assertTrue(what, up instanceof com.gathin.broadcast.LineupsCard);
                assertEquals(what, l.bug.lineupsLook(), ((com.gathin.broadcast.LineupsCard) up).look());
                l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
                l.layout(0, 0, SW, SH);
                int[] size = com.gathin.broadcast.LineupsCard.size(com.gathin.broadcast.LineupsCard.scaleFor(SW));
                Rect r = new Rect(up.getLeft(), up.getTop(), up.getRight(), up.getBottom()), board = l.boardBox();
                assertEquals(what, size[0], r.width());
                assertEquals(what, size[1], r.height());
                int[] at = com.gathin.broadcast.LineupsCard.corner(SW, SH, board.left, board.top, board.width(), board.height(),
                        com.gathin.broadcast.LineupsCard.scaleFor(SW));
                assertEquals(what, at[0], r.left);
                assertEquals(what, at[1], r.top);
                assertFalse(what + " over the board " + r + " " + board, Rect.intersects(r, board));
                int mx = Math.round(SW * com.gathin.broadcast.PopUps.SAFE), my = Math.round(SH * com.gathin.broadcast.PopUps.SAFE);
                assertTrue(what + " " + r, r.left >= mx && r.right <= SW - mx && r.top >= my && r.bottom <= SH - my);
                // the corner: its foot on the safe area's, or just above a board at the foot
                assertEquals(what, mx, r.left);
                boolean inCorner = com.gathin.broadcast.PopUps.overlaps(mx, SH - my - r.height(), r.width(), r.height(),
                        board.left - com.gathin.broadcast.LineupsCorner.gap(SH), board.top - com.gathin.broadcast.LineupsCorner.gap(SH),
                        board.width() + 2 * com.gathin.broadcast.LineupsCorner.gap(SH), board.height() + 2 * com.gathin.broadcast.LineupsCorner.gap(SH));
                assertEquals(what, inCorner ? board.top - com.gathin.broadcast.LineupsCorner.gap(SH) : SH - my, r.bottom);
                long shows = com.gathin.broadcast.LineupsCard.showFor(com.gathin.broadcast.LineupsCard.from(d, null, 0L));
                assertTrue(what, shows > 60_000L);
                idle(shows - 2_000);
                assertSame(what, up, l.lineupsBarUp());
                idle(3_000);
                assertEquals(what, null, l.lineupsBarUp());
                assertEquals(what, -1, l.indexOfChild(up));
            }
        }
    }

    /** The line-ups take the chosen board style's colours (its pop-outs'), readable, and change as the style does. */
    @Test public void theLineUpsTakeTheBoardStylesColoursAndChangeWithIt() {
        BoardLayer l = layer(BoardBug.Style.CLASSIC, true);
        java.util.Set<Integer> bands = new java.util.HashSet<>();
        com.gathin.broadcast.LineupsCard.Look before = null;
        for (BoardBug.Style st : new BoardBug.Style[]{BoardBug.Style.CLASSIC, BoardBug.Style.SKY_RIBBON, BoardBug.Style.TILES_V2,
                BoardBug.Style.CARD}) {
            l.bug.style(st);
            BoardBug.StripLook s = l.bug.stripLook();
            com.gathin.broadcast.LineupsCard.Look lk = l.bug.lineupsLook();
            assertEquals(st.name(), com.gathin.broadcast.LineupsCard.Look.of(s.ground, s.ink, s.dim, s.block, s.light, s.round), lk);
            assertTrue(st.name(), com.gathin.broadcast.BoardColours.contrast(lk.ink, lk.band) >= 4.5);
            assertTrue(st.name(), com.gathin.broadcast.BoardColours.contrast(lk.paperInk, lk.paper) >= 4.5);
            // the card shown now wears it
            l.showBar(lineupsData(l));
            assertEquals(st.name(), lk, ((com.gathin.broadcast.LineupsCard) l.lineupsBarUp()).look());
            l.showBar(lineupsData(l));
            if (before != null) assertFalse(st.name() + " differs from the style before", before.equals(lk));
            before = lk;
            bands.add(lk.band);
        }
        assertTrue("the styles' line-ups differ: " + bands, bands.size() >= 3);
    }

    /**
     * Before kick-off the line-ups' poster comes first (LineupsIntro), in the bottom-left corner whatever place the family
     * chose for the pop-ups (every place, the board at the top and the bottom), no more than half the screen's height,
     * inside the safe area and clear of the board; it folds away after LineupsIntro.SHOW_MS and the line-ups' card comes
     * straight after it, in the same corner.
     */
    @Test public void theLineUpsPosterComesFirstInTheBottomLeftCornerThenTheCard() {
        for (boolean top : new boolean[]{true, false}) {
            for (String place : com.gathin.broadcast.PopUps.places(top)) {
                BoardLayer l = layer(BoardBug.Style.SKY_STACK, top);
                String what = place + (top ? " top" : " bottom");
                BoardPrefs.setNotifyPlace(app, top, place);
                l.showLineups(lineupsData(l), null, System.currentTimeMillis() + 15 * 60_000L, false);
                View intro = l.lineupsIntroUp();
                assertNotNull(what, intro);
                assertEquals(what, null, l.lineupsBarUp());
                l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
                l.layout(0, 0, SW, SH);
                Rect r = new Rect(intro.getLeft(), intro.getTop(), intro.getRight(), intro.getBottom()), board = l.boardBox();
                int[] at = com.gathin.broadcast.LineupsIntro.place(SW, SH, board.left, board.top, board.width(), board.height(),
                        com.gathin.broadcast.LineupsIntro.scaleFor(SW));
                assertEquals(what, new Rect(at[0], at[1], at[0] + at[2], at[1] + at[3]), r);
                assertFalse(what + " over the board " + r + " " + board, Rect.intersects(r, board));
                int mx = Math.round(SW * com.gathin.broadcast.PopUps.SAFE), my = Math.round(SH * com.gathin.broadcast.PopUps.SAFE);
                assertTrue(what + " " + r, r.left >= mx && r.right <= SW - mx && r.top >= my && r.bottom <= SH - my);
                assertTrue(what + " " + r, r.height() <= SH / 2 && r.width() <= SW * 0.55f);
                assertEquals(what, mx, r.left);
                Rect first = r;
                idle(com.gathin.broadcast.LineupsIntro.SHOW_MS - 1_000L);
                assertSame(what, intro, l.lineupsIntroUp());
                idle(1_500L);
                assertEquals(what, null, l.lineupsIntroUp());
                View card = l.lineupsBarUp();
                assertTrue(what, card instanceof com.gathin.broadcast.LineupsCard);
                // the card where the poster was: the same corner, standing on the same foot
                l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
                l.layout(0, 0, SW, SH);
                assertEquals(what, mx, card.getLeft());
                assertFalse(what, Rect.intersects(new Rect(card.getLeft(), card.getTop(), card.getRight(), card.getBottom()), board));
                if (top) assertEquals(what, first.bottom, card.getBottom());
                ((com.gathin.broadcast.LineupsCard) card).stop();
            }
        }
        // after kick-off: the card alone
        BoardLayer l = layer(BoardBug.Style.CLASSIC, true);
        l.showLineups(lineupsData(l), null, System.currentTimeMillis() - 60_000L, false);
        assertEquals(null, l.lineupsIntroUp());
        assertNotNull(l.lineupsBarUp());
    }

    /**
     * Only with the scoreboard on: switched off, the line-ups (asked for, due, or another game's handed over) never come up
     * in Homefield TV; the launcher's own notifications have them then (it claims none: AlertRoute).
     */
    @Test public void noLineUpsWithTheScoreboardOff() {
        BoardLayer l = layer(BoardBug.Style.CLASSIC, true);
        BoardPrefs.setOn(app, false);
        assertFalse(l.lineupsRoom());
        l.lineups(true);
        idle(2_000);
        assertEquals(null, l.lineupsBarUp());
        assertEquals(null, l.lineupsIntroUp());
        BoardPrefs.setOn(app, true);
        BoardPrefs.setLineupsOn(app, false);
        assertFalse(l.lineupsRoom());
    }

    /** A stand-in for the picture: a pitch's green, its stripes and lines. */
    private static void pitch(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF2E7A38);
        p.setColor(0xFF2A7134);
        for (int i = 0; i < 12; i += 2) c.drawRect(i * SW / 12f, 0, (i + 1) * SW / 12f, SH, p);
        p.setColor(0xFFDEECDE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        c.drawLine(SW / 2f, 0, SW / 2f, SH, p);
        c.drawCircle(SW / 2f, SH / 2f, 190, p);
        c.drawRect(-5, 230, 300, SH - 230, p);
        c.drawRect(SW - 300, 230, SW + 5, SH - 230, p);
    }

    @Test public void anyCornerTheFamilyPicksInsideTheSafeAreaAndClearOfTheBoard() {
        int sw = 1920, sh = 1080, mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE), pw = 900, ph = 120;
        // The board top left: the bottom-left corner sits at the bottom left, the top-right at the top right.
        int bl = mx, bt = my, bw = 400, bh = 90;
        assertArrayEquals(new int[]{mx, sh - my - ph}, PopUps.at(PopUps.BOTTOM_LEFT, sw, sh, bl, bt, bw, bh, pw, ph));
        assertArrayEquals(new int[]{sw - mx - pw, sh - my - ph}, PopUps.at(PopUps.BOTTOM_RIGHT, sw, sh, bl, bt, bw, bh, pw, ph));
        assertArrayEquals(new int[]{sw - mx - pw, my}, PopUps.at(PopUps.TOP_RIGHT, sw, sh, bl, bt, bw, bh, pw, ph));
        // The board's own corner: moved off it, under it.
        int[] tl = PopUps.at(PopUps.TOP_LEFT, sw, sh, bl, bt, bw, bh, pw, ph);
        assertFalse(PopUps.overlaps(tl[0], tl[1], pw, ph, bl, bt, bw, bh));
        assertTrue(tl[1] >= bt + bh);
        assertEquals("Bottom-left corner", PopUps.placeWords(PopUps.BOTTOM_LEFT));
        assertEquals(PopUps.BOTTOM_LEFT, PopUps.place(PopUps.BOTTOM_LEFT, true));
        assertEquals(PopUps.BOTTOM_LEFT, PopUps.place(PopUps.BOTTOM_LEFT, false));
    }
}
