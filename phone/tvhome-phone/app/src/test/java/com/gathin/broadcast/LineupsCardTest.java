package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The line-ups as the TV launcher shows them over apps (LineupsCard), shared by the launcher, Homefield TV and the phone:
 * the fixture, each side's eleven a line a page (the keeper, the defence, the midfield, the attack), both elevens on one
 * pitch; the launcher's times for each; the launcher's navy, or a scoreboard style's own colours kept readable; its size
 * from the screen's width, beside the board inside the screen at 1080 and 720 lines; another match the same pages. Made-up
 * clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupsCardTest {
    private static LineupsCard.Data data() {
        return LineupsCard.from(LineupsBarTest.data(), "Marsh Lane", System.currentTimeMillis() + 10 * 60_000L);
    }

    @Test public void theLaunchersPagesAndTimes() {
        LineupsCard.Data d = data();
        // the fixture, a 4-3-3's keeper, defence, midfield, attack for each side, the pitch
        List<Long> t = LineupsCard.times(d);
        assertEquals(1 + 4 + 4 + 1, t.size());
        assertEquals(LineupsCard.FIRST_MS, (long) t.get(0));
        assertEquals(LineupsCard.KEEPER_MS, (long) t.get(1));
        assertEquals(LineupsCard.PLAYERS_MS - 1_500L, (long) t.get(2));
        assertEquals(LineupsCard.PITCH_MS, (long) t.get(t.size() - 1));
        long sum = LineupsCard.IN_MS + LineupsCard.OUT_MS;
        for (long x : t) sum += x;
        assertEquals(sum, LineupsCard.showFor(d));
        assertTrue(LineupsCard.showFor(d) > 60_000L && LineupsCard.showFor(d) < 90_000L);
        // the launcher's: 11 s, 5 s, 8 s (6.5 s with four lines), 16 s; the wipe, in and out
        assertEquals(11_000L, LineupsCard.FIRST_MS);
        assertEquals(5_000L, LineupsCard.KEEPER_MS);
        assertEquals(8_000L, LineupsCard.PLAYERS_MS);
        assertEquals(16_000L, LineupsCard.PITCH_MS);
        assertEquals(900L, LineupsCard.WIPE_MS);
        assertEquals(340L, LineupsCard.IN_MS);
        assertEquals(260L, LineupsCard.OUT_MS);
    }

    @Test public void eachSideFromTheLineUpsReadKeeperFirstEveryPlayerAPhotoOrHisKit() {
        LineupsCard.Data d = data();
        assertEquals("Northfield Rovers", d.home.name);
        assertEquals("4-3-3", d.home.formation);
        assertEquals(11, d.home.players.size());
        assertEquals("GK", d.home.players.get(0).position);
        assertEquals("Okoro", d.home.players.get(0).last);
        assertTrue(d.silhouettes);
        for (LineupsCard.Player p : d.home.players) assertTrue(p.tile && p.from != null);
        List<String> caps = new ArrayList<>();
        List<List<LineupsCard.Player>> lines = LineupsCard.byLines(d.home, caps);
        assertEquals(Arrays.asList("GOALKEEPER", "DEFENCE", "MIDFIELD", "ATTACK"), caps);
        assertEquals(Arrays.asList(1, 4, 3, 3), Arrays.asList(lines.get(0).size(), lines.get(1).size(), lines.get(2).size(), lines.get(3).size()));
        // a photo once it comes, the kit's silhouette till then
        LineupsCard.Player p = d.home.players.get(3);
        assertEquals(null, p.photoNow());
        p.from.photo = Bitmap.createBitmap(138, 160, Bitmap.Config.ARGB_8888);
        assertEquals(p.from.photo, p.photoNow());
        Bitmap s = LineupsCard.silhouette(0xFF5B2A86, "7");
        assertEquals(138, s.getWidth());
        assertEquals(160, s.getHeight());
    }

    @Test public void anotherMatchHasTheSamePages() {
        LineupsBar.Data b = LineupsBarTest.data();
        b.home.name = "Calder Town";
        b.away.name = "Eastmoor";
        LineupsCard.Data other = LineupsCard.from(b, null, 0L);
        assertEquals(LineupsCard.times(data()), LineupsCard.times(other));
        Context c = RuntimeEnvironment.getApplication();
        LineupsCard a = new LineupsCard(c, data(), null, null, LineupsCard.scaleFor(1920));
        LineupsCard o = new LineupsCard(c, other, null, null, LineupsCard.scaleFor(1920));
        assertEquals(a.pageCount(), o.pageCount());
        assertEquals(LineupsCard.Look.LAUNCHER, o.look());
    }

    @Test public void theLaunchersOwnNavy() {
        LineupsCard.Look l = LineupsCard.Look.LAUNCHER;
        assertEquals(0xFF0D1360, l.card);
        assertEquals(0xFF1B2591, l.band);
        assertEquals(0xFF3D4BD6, l.accent);
        assertEquals(0xFFF4F5FD, l.paper);
        assertEquals(0xFF151A63, l.paperInk);
        assertEquals(14f, l.radius, 0f);
    }

    /** Sample pop-out looks (StripLook): a dark navy, a see-through black, a white Light one, a red, a pale yellow, a teal. */
    private static final int[][] STRIPS = {
            {0xF20B1033, 0xFFFFFFFF, 0xB3FFFFFF, 0xFF1F3AA8, 0},
            {0xCC000000, 0xFFFFFFFF, 0x99FFFFFF, 0x33FFFFFF, 0},
            {0xF7FFFFFF, 0xFF0B0E16, 0xFF5A6070, 0xFF0B0E16, 1},
            {0xFFC8102E, 0xFFFFFFFF, 0xCCFFFFFF, 0xFFC8102E, 0},
            {0xFFF2D04A, 0xFFFFFFFF, 0xCCFFFFFF, 0xFF1A1A1A, 0},
            {0xFF0E6E6A, 0xFF0E6E6A, 0xFF0E6E6A, 0xFF0E6E6A, 0},
    };

    @Test public void aStylesColoursKeptReadable() {
        Set<Integer> bands = new HashSet<>();
        for (int[] s : STRIPS) {
            LineupsCard.Look l = LineupsCard.Look.of(s[0], s[1], s[2], s[3], s[4] == 1, 0.2f);
            String what = Integer.toHexString(s[0]);
            assertEquals(what, BoardColours.over(s[0], BoardColours.NIGHT), l.band);
            assertTrue(what + " words", BoardColours.contrast(l.ink, l.band) >= 4.5);
            assertTrue(what + " quieter words", BoardColours.contrast(l.dim, l.band) >= 3.0);
            assertTrue(what + " players' page", BoardColours.contrast(l.paperInk, l.paper) >= 4.5);
            assertTrue(what + " the accent shows", BoardColours.contrast(l.accent, l.band) >= 1.3);
            assertEquals(what, 0xFF, l.card >>> 24);
            assertEquals(what, 0xFF, l.paper >>> 24);
            bands.add(l.band);
        }
        assertEquals(STRIPS.length, bands.size());
        // its corners its own: square stays square, a pill's capped
        assertEquals(0f, LineupsCard.Look.of(STRIPS[0][0], -1, -1, 0, false, 0f).radius, 0f);
        assertTrue(LineupsCard.Look.of(STRIPS[0][0], -1, -1, 0, false, 0.5f).radius <= 36f);
        assertNotEquals(LineupsCard.Look.of(STRIPS[0][0], -1, -1, 0, false, 0f), LineupsCard.Look.of(STRIPS[3][0], -1, -1, 0, false, 0f));
    }

    @Test public void itFitsBesideTheBoardInsideTheScreenAt1080And720() {
        for (int[] screen : new int[][]{{1920, 1080}, {1280, 720}}) {
            int sw = screen[0], sh = screen[1];
            float k = LineupsCard.scaleFor(sw);
            int[] size = LineupsCard.size(k);
            assertEquals(Math.round(700 * k), size[0]);
            assertEquals(Math.round(232 * k), size[1]);
            assertTrue(size[0] < sw / 2 && size[1] < sh / 3);
            int bw = Math.round(sw * 0.24f), bh = Math.round(sh * 0.06f), m = Math.round(sw * 0.045f);
            // the board top left, top right, bottom left, and one as wide as most of the screen
            int[][] boards = {{m, m, m + bw, m + bh}, {sw - m - bw, m, sw - m, m + bh}, {m, sh - m - bh, m + bw, sh - m},
                    {m, m, sw - m, m + bh}};
            for (int[] b : boards) {
                int[] at = LineupsCard.beside(b[0], b[1], b[2], b[3], sw, sh, size[0], size[1]);
                String what = sw + "x" + sh + " board " + Arrays.toString(b) + " at " + Arrays.toString(at);
                assertTrue(what, at[0] >= 0 && at[0] + size[0] <= sw && at[1] >= 0 && at[1] + size[1] <= sh);
                boolean over = at[0] < b[2] && at[0] + size[0] > b[0] && at[1] < b[3] && at[1] + size[1] > b[1];
                assertFalse(what, over);
            }
            // the board top left: on its right, level with it
            int[] at = LineupsCard.beside(boards[0][0], boards[0][1], boards[0][2], boards[0][3], sw, sh, size[0], size[1]);
            assertTrue(at[0] > boards[0][2]);
            assertEquals(boards[0][1], at[1]);
            // every page drawn whole at that size
            LineupsCard card = new LineupsCard(RuntimeEnvironment.getApplication(), data(), null, null, k);
            for (int i = 0; i < card.pageCount(); i++) {
                card.pageStill(i);
                card.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
                card.layout(0, 0, size[0], size[1]);
                Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
                card.draw(new Canvas(b));
                assertEquals(sw + " page " + i, 0xFF, b.getPixel(size[0] / 2, size[1] / 2) >>> 24);
            }
            card.stop();
        }
    }

    @Test public void startsInAsTheLaunchersCard() {
        long now = 1_000_000_000L;
        assertTrue(LineupsCard.startsIn(now + 10 * 60_000L, now).contains("10"));
    }
}
