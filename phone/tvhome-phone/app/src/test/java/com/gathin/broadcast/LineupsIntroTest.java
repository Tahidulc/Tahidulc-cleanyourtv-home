package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The poster before the line-ups (LineupsIntro), the same in Homefield TV and the phone: its countdown, the player each
 * side shows, its place at every pop-up place for a board at the top and the bottom at 1080 and 720 lines (inside the safe
 * area, clear of the board), and a frame drawn. Made-up clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupsIntroTest {
    @Test public void theCountdownIsMinutesAndSecondsToKickOff() {
        long k = 1_000_000_000L;
        assertEquals("15:00", LineupsIntro.countdown(k, k - 15 * 60_000L));
        assertEquals("14:59", LineupsIntro.countdown(k, k - 15 * 60_000L + 1_000L));
        assertEquals("00:01", LineupsIntro.countdown(k, k - 400L));
        assertEquals("00:00", LineupsIntro.countdown(k, k + 5_000L));
        assertEquals("1:05:00", LineupsIntro.countdown(k, k - 65 * 60_000L));
        assertEquals("", LineupsIntro.countdown(0L, k));
    }

    @Test public void eachSideShowsItsCaptainElseItsFirstAttacker() {
        LineupsBar.Data d = LineupsBarTest.data();
        LineupsBar.Team t = d.home;
        LineupsBar.Player striker = t.lines.get(t.lines.size() - 1).get(0);
        assertSame(striker, LineupsIntro.face(t));
        LineupsBar.Player cap = t.lines.get(2).get(1);
        cap.captain = true;
        assertSame(cap, LineupsIntro.face(t));
        assertEquals(null, LineupsIntro.face(null));
        LineupsIntro.Data i = LineupsIntro.from(d, 123L);
        assertEquals(cap.number, i.homeNumber);
        assertEquals(LineupsIntro.face(d.away).number, i.awayNumber);
        assertSame(d.home.crest, i.homeCrest);
        assertEquals(123L, i.kickoffAt);
    }

    @Test public void itGoesInTheBottomLeftCornerInsideTheSafeAreaClearOfTheBoardWhereverThePopUpsGo() {
        for (int[] screen : new int[][]{{1920, 1080}, {1280, 720}}) {
            int sw = screen[0], sh = screen[1];
            int mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE);
            for (boolean top : new boolean[]{true, false}) {
                int bw = Math.round(sw * 0.3f), bh = Math.round(sh * 0.06f), bl = Math.round(sw * 0.05f);
                int bt = top ? Math.round(sh * 0.05f) : sh - Math.round(sh * 0.05f) - bh;
                String what = sw + (top ? " top" : " bottom");
                int[] at = LineupsIntro.place(sw, sh, bl, bt, bw, bh, LineupsIntro.scaleFor(sw));
                assertTrue(what, at[0] >= mx && at[1] >= my && at[0] + at[2] <= sw - mx && at[1] + at[3] <= sh - my);
                assertFalse(what, PopUps.overlaps(at[0], at[1], at[2], at[3], bl, bt, bw, bh));
                // the poster's shape kept
                assertEquals(what, LineupsIntro.W / (float) LineupsIntro.H, at[2] / (float) at[3], 0.01f);
                // the bottom-left corner over a board at the top; just above one in that corner
                assertEquals(what, mx, at[0]);
                if (top) assertEquals(what, sh - my, at[1] + at[3]);
                else assertEquals(what, bt - PopUps.gap(at[3], sh), at[1] + at[3]);
            }
        }
        // at 1080 lines its own 0.85 of the mock-up would be 646 high, more than half the screen: 540 high, in proportion
        int[] at = LineupsIntro.place(1920, 1080, 1920 - 96 - 600, 54, 600, 64, LineupsIntro.scaleFor(1920));
        assertEquals(540, at[3]);
        assertEquals(Math.round(LineupsIntro.W * 540f / LineupsIntro.H), at[2]);
    }

    @Test public void aFrameIsDrawnWithTheCountdown() {
        Context c = RuntimeEnvironment.getApplication();
        LineupsBar.Data d = LineupsBarTest.data();
        long now = System.currentTimeMillis();
        LineupsIntro v = new LineupsIntro(c, LineupsIntro.from(d, now + 15 * 60_000L), null, () -> now);
        int w = 561, h = 646;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        assertNotNull(b);
        // the blue ground at its top corner's inside, the white pill in its middle, the red pill at its foot
        int ground = b.getPixel(w / 2, 20);
        assertTrue(Integer.toHexString(ground), (ground & 0xFF) > (ground >> 16 & 0xFF));
        int pill = b.getPixel(w / 2 - Math.round(100f * w / LineupsIntro.W), Math.round(h * 0.33f));
        assertTrue(Integer.toHexString(pill), BoardColours.luminance(pill) > 0.6);
        int foot = b.getPixel(w / 2 - Math.round(w * 0.18f), h - Math.round(41 * w / (float) LineupsIntro.W));
        assertTrue(Integer.toHexString(foot), (foot >> 16 & 0xFF) > 150 && (foot & 0xFF) < 100);
    }
}
