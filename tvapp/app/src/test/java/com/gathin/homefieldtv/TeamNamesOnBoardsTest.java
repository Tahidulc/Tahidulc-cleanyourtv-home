package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The clubs' full names on the boards with a name's room (Sky Stack, Sky Ribbon, Stacked card, Broadcast Bar; Classic's row
 * and Stacked): as the board is made wider the codes give way to the short names, then the full names, and back as it is
 * made narrower; never cut short, and the board's width never changes for them.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class TeamNamesOnBoardsTest {
    private static final List<String> HOME = Arrays.asList("Harbourside Athletic", "Harbourside", "HAR"),
            AWAY = Arrays.asList("Kestrel Town", "Kestrel", "KES");

    @Test public void widerBoardsSpellTheNamesOut() {
        for (BoardBug.Style s : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.SKY_RIBBON, BoardBug.Style.STACK_CARD,
                BoardBug.Style.BROADCAST_BAR, BoardBug.Style.CLASSIC, BoardBug.Style.STACKED}) {
            BoardBug b = board(s);
            int bh = Math.round(60 * b.tall()), w = b.natural(bh);
            List<Integer> seen = new ArrayList<>();
            int at = -1;
            for (float k = 1f; k <= 4.01f; k += 0.05f) {
                String[] n = draw(b, Math.round(w * k), bh, s);
                int h = HOME.indexOf(n[0]), a = AWAY.indexOf(n[1]);
                assertTrue(s + " " + n[0], h >= 0);
                assertTrue(s + " " + n[1], a >= 0);
                assertFalse(n[0].endsWith("…") || n[1].endsWith("…"));
                // codes go together
                assertEquals(s + " " + k, h == 2, a == 2);
                // one row: both alike; Sky Stack's rows may differ (each its own longest)
                boolean rows = s == BoardBug.Style.SKY_STACK || s == BoardBug.Style.STACK_CARD || s == BoardBug.Style.STACKED;
                if (!rows) assertEquals(s + " " + k, h, a);
                // never back to a shorter form as it widens
                assertTrue(s + " " + k + " " + n[0], at < 0 || h <= at);
                at = h;
                if (seen.isEmpty() || seen.get(seen.size() - 1) != h) seen.add(h);
                // the board's width is still its own for its words (the codes')
                assertEquals(s.name(), w, b.natural(bh));
            }
            assertEquals(s + " " + seen, Arrays.asList(2, 1, 0), seen);
            // narrower again: the codes back
            assertEquals(s.name(), "HAR", draw(b, w, bh, s)[0]);
        }
    }

    @Test public void theBarsAtTheirOwnWidthKeepTheCodes() {
        for (BoardBug.Style s : new BoardBug.Style[]{BoardBug.Style.SKY_RIBBON, BoardBug.Style.BROADCAST_BAR, BoardBug.Style.CLASSIC}) {
            BoardBug b = board(s);
            int bh = Math.round(60 * b.tall()), w = b.natural(bh);
            String[] n = draw(b, w, bh, s);
            assertEquals(s.name(), "HAR", n[0]);
            assertEquals(s.name(), "KES", n[1]);
            // narrower than its own width (squeezed): the codes too
            if (s.kind != null) assertEquals(s.name(), "HAR", draw(b, Math.round(w * 0.8f), bh, s)[0]);
        }
    }

    @Test public void changingTheWidthDecidesAgain() {
        BoardBug b = board(BoardBug.Style.SKY_RIBBON);
        int bh = Math.round(60 * b.tall()), w = b.natural(bh);
        assertEquals("Harbourside Athletic", draw(b, w * 4, bh, BoardBug.Style.SKY_RIBBON)[0]);
        assertEquals("HAR", draw(b, w, bh, BoardBug.Style.SKY_RIBBON)[0]);
        assertEquals("Harbourside Athletic", draw(b, w * 4, bh, BoardBug.Style.SKY_RIBBON)[0]);
        // a game with no names: the codes, however wide
        b.names("", "");
        b.clubNames("", "", "", "");
        assertEquals("HAR", draw(b, w * 4, bh, BoardBug.Style.SKY_RIBBON)[0]);
        // the names arriving: spelled out again
        b.names("Harbourside Athletic", "Kestrel Town");
        b.clubNames("Harbourside Athletic", "Harbourside", "Kestrel Town", "Kestrel");
        assertEquals("Kestrel Town", draw(b, w * 4, bh, BoardBug.Style.SKY_RIBBON)[1]);
    }

    private static BoardBug board(BoardBug.Style s) {
        BoardBug b = new BoardBug(RuntimeEnvironment.getApplication());
        b.style(s);
        b.competition("eng.1", "Premier League");
        b.names("Harbourside Athletic", "Kestrel Town");
        b.clubNames("Harbourside Athletic", "Harbourside", "Kestrel Town", "Kestrel");
        BoardBug.Look l = new BoardBug.Look();
        l.home = "HAR";
        l.away = "KES";
        l.score = "1–0";
        l.clock = "23:41";
        l.live = true;
        l.homeColour = 0xFF0E3A6E;
        l.awayColour = 0xFFE2B33C;
        b.set(l);
        b.animAt(100_000L);
        b.shownAt(1f);
        return b;
    }

    /** The board drawn w by h: the names it drew ({home, away}). */
    private static String[] draw(BoardBug b, int w, int h, BoardBug.Style s) {
        Context ctx = RuntimeEnvironment.getApplication();
        if (b.getParent() == null) new FrameLayout(ctx).addView(b, new FrameLayout.LayoutParams(w, h));
        b.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        b.layout(0, 0, w, h);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.draw(new Canvas(out));
        out.recycle();
        return s.kind != null ? b.kitNamesDrawn() : b.ownNamesDrawn();
    }
}
