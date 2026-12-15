package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PopUps;
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;

/**
 * The board's notifications as pop-ups on screen (PopUps), the phone's side: out of the board unless the family sets
 * Notifications to pop up on screen; then a card of its own in the board's look for every look there is, placed in the
 * player's picture where the family put it for a board at the top or at the bottom, clear of the board, one at a time with
 * the rest waiting their turn. Made-up clubs (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class ScreenPopUpsTest {
    private static final int W = 1920, H = 1080, BOARD_X = 120, BOARD_TOP = 60;

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @After public void clear() {
        app().getSharedPreferences("score_overlay", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static ScoreBoard.Drop drop(String chip, String title, String line) {
        ScoreBoard.Drop d = new ScoreBoard.Drop();
        d.chip = chip;
        d.title = title;
        d.line = line;
        d.homeColour = 0xFF1B458F;
        d.awayColour = 0xFFC8102E;
        d.side = 1;
        return d;
    }

    private static Game game() {
        Game g = new Game();
        g.id = "popups-1";
        g.slug = "made.up";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.period = 2;
        return g;
    }

    private static OverlayBug.Look look() {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "WHI";
        l.away = "RIV";
        l.score = "1–0";
        l.clock = "67:03";
        l.live = true;
        l.tag = "LIVE";
        l.homeColour = 0xFF1B458F;
        l.awayColour = 0xFFC8102E;
        return l;
    }

    // ---- the setting -----------------------------------------------------------------------------------------------------

    @Test public void outOfTheBoardUnlessSetEachHalfsPlaceKeptApart() {
        Context c = app();
        assertEquals(PopUps.OUT, ScoreBoard.notifyMode(c));
        assertEquals(PopUps.LOWER_THIRD, ScoreBoard.notifyPlace(c, true));
        assertEquals(PopUps.ABOVE, ScoreBoard.notifyPlace(c, false));
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        assertEquals(PopUps.SCREEN, ScoreBoard.notifyMode(c));
        ScoreBoard.setNotifyPlace(c, true, PopUps.CORNER);
        assertEquals(PopUps.CORNER, ScoreBoard.notifyPlace(c, true));
        assertEquals(PopUps.ABOVE, ScoreBoard.notifyPlace(c, false));
        ScoreBoard.setNotifyPlace(c, false, PopUps.BANNER);
        assertEquals(PopUps.CORNER, ScoreBoard.notifyPlace(c, true));
        assertEquals(PopUps.BANNER, ScoreBoard.notifyPlace(c, false));
        // A place of the other half's is not this one's: its default instead.
        ScoreBoard.setNotifyPlace(c, true, PopUps.BANNER);
        assertEquals(PopUps.LOWER_THIRD, ScoreBoard.notifyPlace(c, true));
    }

    // ---- in every look ---------------------------------------------------------------------------------------------------

    @Test public void everyLookDrawsItsPopUps() {
        Context ctx = app();
        int h = 48;
        for (OverlayBug.Style st : OverlayBug.Style.values()) {
            OverlayBug b = new OverlayBug(ctx);
            b.style(st);
            b.competition("made.up", "Northern Shield");
            b.names("Whitebrook", "Riverside");
            b.set(look());
            OverlayBug.StripLook pl = b.popLook();
            assertNotNull(st.name(), pl);
            for (ScoreBoard.Drop d : new ScoreBoard.Drop[]{drop("GOAL", "J. Smith 23'", ""), drop("YELLOW CARD", "Marco Okafor", "34'"),
                    drop("HALF TIME", "1–0", ""), ScoreBoard.addedDrop(game(), "+4")}) {
                String name = st + " " + d.chip;
                BoardDrop p = new BoardDrop(ctx);
                p.place(pl, h * ScoreBoard.TEXT, 0, false, 0);
                p.detach(true, true, false);
                assertTrue(name, p.detached());
                int w = p.widthFor(d, h, 1100);
                assertTrue(name, w > h);
                FrameLayout root = new FrameLayout(ctx);
                root.addView(p, new FrameLayout.LayoutParams(w, h));
                root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, W, H);
                p.show(d);
                root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, W, H);
                idle(PopUps.IN_MS + 100);
                Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                p.draw(new Canvas(bm));
                int n = 0;
                for (int y = 0; y < h; y += 2) for (int x = 0; x < w; x += 2) if ((bm.getPixel(x, y) >>> 24) > 0xC0) n++;
                assertTrue(name + ": drawn", n > 50);
            }
        }
    }

    // ---- on the player -----------------------------------------------------------------------------------------------------

    private static ScoreBoard board(Context c, FrameLayout root, int boardTop) {
        ScoreBoard b = new ScoreBoard(c, new ScoreBoard.Source() {
            @Override public com.gathin.tvhomephone.live.Channel channel() { return null; }

            @Override public Game game() { return null; }

            @Override public long behindMs(boolean channelGame) { return 0; }

            @Override public void tapped() {}

            @Override public void held() {}

            @Override public void alertTapped(Events.Alert a) {}
        });
        root.addView(b.view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(b.pop, root.indexOfChild(b.view) + 1);
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        b.frame(0, 0, W, H, BOARD_X, boardTop);
        return b;
    }

    @Test public void outOfTheBoardStillWhenNotSet() {
        Context c = app();
        ScoreBoard b = board(c, new FrameLayout(c), BOARD_TOP);
        assertFalse(b.popsOnScreen());
        b.show(drop("GOAL", "J. Smith 23'", ""));
        assertSame(b.strip, b.current());
        assertTrue(b.popAt().isEmpty());
    }

    @Test public void oneAtATimeWhereTheFamilyPutItClearOfTheBoard() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        for (int boardTop : new int[]{BOARD_TOP, H - BOARD_TOP - 60}) {
            boolean top = boardTop < H / 2;
            for (String place : PopUps.places(top)) {
                ScoreBoard.setNotifyPlace(c, top, place);
                ScoreBoard b = board(c, new FrameLayout(c), boardTop);
                assertTrue(b.popsOnScreen());
                assertEquals(top, b.boardAtTop());
                ScoreBoard.Drop a = drop("GOAL", "J. Smith 23'", ""), n = drop("YELLOW CARD", "Marco Okafor", "34'");
                b.show(a);
                b.show(n);
                String what = (top ? "top " : "bottom ") + place;
                // The first up on its own as a pop-up, the next waiting its turn.
                assertSame(what, b.pop, b.current());
                assertTrue(what, b.pop.detached());
                assertSame(what, a, b.pop.drop());
                assertEquals(what, 1, b.waiting().size());
                Rect pop = b.popAt();
                assertFalse(what, pop.isEmpty());
                assertTrue(what, pop.left >= 0 && pop.right <= W && pop.top >= 0 && pop.bottom <= H);
                // Clear of the board, on the side the choice says.
                if (PopUps.LOWER_THIRD.equals(place) || PopUps.CORNER.equals(place) && top) assertTrue(what, pop.top > H / 2);
                if (PopUps.BANNER.equals(place) || PopUps.CORNER.equals(place) && !top) assertTrue(what, pop.bottom < H / 2);
                if (PopUps.UNDER.equals(place)) assertTrue(what, pop.top > boardTop);
                if (PopUps.ABOVE.equals(place)) assertTrue(what, pop.bottom < boardTop);
                // (the lower third is about 600 px wide at 1080p: in a corner it stands across from the board, past the middle)
                if (PopUps.CORNER.equals(place)) assertTrue(what, pop.centerX() > W / 2 && pop.right >= W - Math.round(W * PopUps.SAFE) - 1);
                // Held its time, then gone, and only then the next, in the same place.
                idle(ScoreBoard.POP_LEAST - 1_500);
                assertSame(what, a, b.pop.drop());
                idle(b.pop.showFor(ScoreBoard.POP_LEAST) + PopUps.OUT_MS + 1_500);
                assertSame(what, n, b.pop.drop());
                assertTrue(what, b.waiting().isEmpty());
                b.stop();
            }
        }
    }

    // ---- the line-ups ------------------------------------------------------------------------------------------------------

    /**
     * The line-ups are the TV launcher's card (LineupsCard), in the picture's bottom-left corner (just above a board in that
     * corner), sized from the picture's width, wherever the family put the pop-ups, never over the board, up for all its
     * pages and then gone.
     */
    @Test public void theLineUpsAreTheLaunchersCardInTheBottomLeftCornerUpForAllItsPages() {
        Context c = app();
        for (String mode : new String[]{PopUps.SCREEN, PopUps.OUT}) {
            ScoreBoard.setNotifyMode(c, mode);
            for (int boardTop : new int[]{BOARD_TOP, H - BOARD_TOP - 60}) {
                FrameLayout root = new FrameLayout(c);
                ScoreBoard b = board(c, root, boardTop);
                b.bug.setVisibility(View.VISIBLE);
                b.bug.set(look());
                root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, W, H);
                String what = mode + " board at " + boardTop;
                com.gathin.broadcast.LineupsBar.Data d = com.gathin.broadcast.LineupsBarTest.data();
                Rect board = new Rect(BOARD_X, boardTop, BOARD_X + b.bug.getWidth(), boardTop + b.bug.getHeight());
                b.testLineupsPop(d);
                View up = b.lineupsPopUp();
                assertNotNull(what, up);
                assertEquals(what, "LineupsCard", up.getClass().getSimpleName());
                assertSame(what, root, up.getParent());
                root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, W, H);
                int[] size = com.gathin.broadcast.LineupsCard.size(com.gathin.broadcast.LineupsCard.scaleFor(W));
                Rect r = new Rect(up.getLeft(), up.getTop(), up.getRight(), up.getBottom());
                assertEquals(what, size[0], r.width());
                assertEquals(what, size[1], r.height());
                int[] at = com.gathin.broadcast.LineupsCard.corner(W, H, board.left, board.top, board.width(), board.height(),
                        com.gathin.broadcast.LineupsCard.scaleFor(W));
                assertEquals(what, at[0], r.left);
                assertEquals(what, at[1], r.top);
                int mx = Math.round(W * PopUps.SAFE), my = Math.round(H * PopUps.SAFE);
                assertEquals(what, mx, r.left);
                // the corner's foot over a board at the top; just above one at the bottom left
                assertEquals(what, boardTop == BOARD_TOP ? H - my : board.top - com.gathin.broadcast.LineupsCorner.gap(H), r.bottom);
                assertFalse(what + " over the board " + r + " " + board, Rect.intersects(r, board));
                assertTrue(what + " " + r, r.left >= 0 && r.right <= W && r.top >= 0 && r.bottom <= H);
                // up for every page, then gone
                long shows = com.gathin.broadcast.LineupsCard.showFor(com.gathin.broadcast.LineupsCard.from(d, null, 0L));
                assertTrue(what, shows > 60_000L);
                idle(shows - 2_000);
                assertSame(what, up, b.lineupsPopUp());
                idle(3_000);
                assertEquals(what, null, b.lineupsPopUp());
                b.stop();
            }
        }
    }

    /**
     * Before kick-off the line-ups' poster (LineupsIntro) comes first in the picture's bottom-left corner whatever place
     * the family chose for the pop-ups, clear of the board and inside the safe area, as on the TV; it folds away after
     * LineupsIntro.SHOW_MS and the card comes straight after, in the same corner.
     */
    @Test public void theLineUpsPosterComesFirstInTheBottomLeftCornerThenTheCard() {
        Context c = app();
        ScoreBoard.setNotifyMode(c, PopUps.SCREEN);
        for (String place : new String[]{PopUps.LOWER_THIRD, PopUps.BOTTOM_RIGHT, PopUps.CORNER, PopUps.UNDER}) {
            ScoreBoard.setNotifyPlace(c, true, place);
            FrameLayout root = new FrameLayout(c);
            ScoreBoard b = board(c, root, BOARD_TOP);
            b.bug.setVisibility(View.VISIBLE);
            b.bug.set(look());
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
            b.testLineupsIntro(com.gathin.broadcast.LineupsBarTest.data(), System.currentTimeMillis() + 15 * 60_000L);
            View intro = b.lineupsIntroUp();
            assertNotNull(place, intro);
            assertEquals(place, null, b.lineupsPopUp());
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
            Rect r = new Rect(intro.getLeft(), intro.getTop(), intro.getRight(), intro.getBottom());
            Rect board = new Rect(BOARD_X, BOARD_TOP, BOARD_X + b.bug.getWidth(), BOARD_TOP + b.bug.getHeight());
            assertFalse(place + " over the board " + r + " " + board, Rect.intersects(r, board));
            int mx = Math.round(W * PopUps.SAFE), my = Math.round(H * PopUps.SAFE);
            assertTrue(place + " " + r, r.left >= mx && r.right <= W - mx && r.top >= my && r.bottom <= H - my);
            // the bottom-left corner, no more than half the picture's height
            int[] at = com.gathin.broadcast.LineupsIntro.place(W, H, board.left, board.top, board.width(), board.height(),
                    com.gathin.broadcast.LineupsIntro.scaleFor(W));
            assertEquals(place, new Rect(at[0], at[1], at[0] + at[2], at[1] + at[3]), r);
            assertEquals(place, mx, r.left);
            assertEquals(place, H - my, r.bottom);
            assertTrue(place + " " + r, r.height() <= H / 2 && r.width() <= W * 0.55f);
            idle(com.gathin.broadcast.LineupsIntro.SHOW_MS - 1_000L);
            assertSame(place, intro, b.lineupsIntroUp());
            idle(1_500L);
            assertEquals(place, null, b.lineupsIntroUp());
            View card = b.lineupsPopUp();
            assertNotNull(place, card);
            // the card in the same corner
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
            assertEquals(place, mx, card.getLeft());
            assertEquals(place, H - my, card.getBottom());
            b.stop();
        }
    }

    /** The line-ups take the chosen board style's colours (its pop-outs'), and change as the style does. */
    @Test public void theLineUpsTakeTheBoardStylesColoursAndChangeWithIt() {
        Context c = app();
        FrameLayout root = new FrameLayout(c);
        ScoreBoard b = board(c, root, BOARD_TOP);
        java.util.Set<Integer> bands = new java.util.HashSet<>();
        for (OverlayBug.Style st : new OverlayBug.Style[]{OverlayBug.Style.CLASSIC, OverlayBug.Style.LIGHT, OverlayBug.Style.CLUB,
                OverlayBug.Style.CARD}) {
            b.bug.style(st);
            OverlayBug.StripLook s = b.bug.stripLook();
            com.gathin.broadcast.LineupsCard.Look l = b.bug.lineupsLook();
            assertEquals(st.name(), com.gathin.broadcast.LineupsCard.Look.of(s.ground, s.ink, s.dim, s.block, s.light, s.round), l);
            assertEquals(st.name(), com.gathin.broadcast.BoardColours.over(s.ground, com.gathin.broadcast.BoardColours.NIGHT), l.band);
            assertTrue(st.name(), com.gathin.broadcast.BoardColours.contrast(l.ink, l.band) >= 4.5);
            assertTrue(st.name(), com.gathin.broadcast.BoardColours.contrast(l.paperInk, l.paper) >= 4.5);
            bands.add(l.band);
        }
        assertTrue("the styles' line-ups differ: " + bands, bands.size() >= 3);
        b.stop();
    }
}
