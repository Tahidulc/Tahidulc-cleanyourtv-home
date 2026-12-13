package com.gathin.tvhomephone.live;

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
 * The clubs' full names on the phone's boards with a name's room (Sky Stack, Sky Ribbon, Stacked card, Broadcast Bar;
 * Classic's row and Stacked), as on Homefield TV: the codes at the board's own width, the short names as it is made wider,
 * then the full names, and back as it is made narrower; never cut short, the board's width never changed for them.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class TeamNamesOnBoardsTest {
    private static final List<String> HOME = Arrays.asList("Harbourside Athletic", "Harbourside", "HAR"),
            AWAY = Arrays.asList("Kestrel Town", "Kestrel", "KES");

    @Test public void widerBoardsSpellTheNamesOut() {
        Context ctx = RuntimeEnvironment.getApplication();
        for (OverlayBug.Style s : new OverlayBug.Style[]{OverlayBug.Style.SKY_STACK, OverlayBug.Style.SKY_RIBBON,
                OverlayBug.Style.STACK_CARD, OverlayBug.Style.BROADCAST_BAR, OverlayBug.Style.CLASSIC, OverlayBug.Style.STACKED}) {
            OverlayBug b = board(s);
            int bh = Math.round(30 * s.tall * ctx.getResources().getDisplayMetrics().density), w = b.natural(bh);
            assertEquals(s + " at its own width", "HAR", draw(b, w, bh, s)[0]);
            List<Integer> seen = new ArrayList<>();
            int at = -1;
            for (float k = 1f; k <= 4.01f; k += 0.05f) {
                String[] n = draw(b, Math.round(w * k), bh, s);
                int h = HOME.indexOf(n[0]), a = AWAY.indexOf(n[1]);
                assertTrue(s + " " + n[0], h >= 0);
                assertTrue(s + " " + n[1], a >= 0);
                assertFalse(n[0].endsWith("…") || n[1].endsWith("…"));
                assertEquals(s + " " + k, h == 2, a == 2);
                boolean rows = s == OverlayBug.Style.SKY_STACK || s == OverlayBug.Style.STACK_CARD || s == OverlayBug.Style.STACKED;
                if (!rows) assertEquals(s + " " + k, h, a);
                assertTrue(s + " " + k + " " + n[0], at < 0 || h <= at);
                at = h;
                if (seen.isEmpty() || seen.get(seen.size() - 1) != h) seen.add(h);
                assertEquals(s.name(), w, b.natural(bh));
            }
            assertEquals(s + " " + seen, Arrays.asList(2, 1, 0), seen);
            // narrower again: the codes back
            assertEquals(s.name(), "HAR", draw(b, w, bh, s)[0]);
        }
    }

    private static OverlayBug board(OverlayBug.Style s) {
        OverlayBug b = new OverlayBug(RuntimeEnvironment.getApplication());
        b.style(s);
        b.competition("eng.1", "Premier League");
        // the phone's game gives ESPN's short name as its name, the full one beside it
        b.names("Harbourside", "Kestrel");
        b.clubNames("Harbourside Athletic", "Harbourside", "Kestrel Town", "Kestrel");
        OverlayBug.Look l = new OverlayBug.Look();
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

    private static String[] draw(OverlayBug b, int w, int h, OverlayBug.Style s) {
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
