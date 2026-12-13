package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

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
 * The pre-match line-ups for a scoreboard whose Notifications pop up on the screen (LineupsBar), as a broadcast line-up
 * panel: each side's eleven in its formation's rows from ESPN's rows, three pages (each side, then the benches) up as long
 * as the five pages before them were, in the board's look; every player a big head-and-shoulders tile (about twice the
 * round photo before), his photo else a silhouette in his kit (never the crest); the pages fitting the panel at 1080 and
 * 720 lines in the common formations; the next page sliding in; fading only with lighter motion. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupsBarTest {
    private static final String[] PLACES = {"G", "RB", "LB", "CM", "CD-R", "CD-L", "RM", "LM", "F", "RF", "LF"};
    private static final String[] NAMES = {"Okoro", "Lindqvist", "Batista", "Moreau", "Haddad", "Kowal", "Ferreira", "Nakamura",
            "Adeyemi", "Castell", "Brennan"};

    /** A side's rows as ESPN gives them: eleven starters in a 4-3-3 by place, numbered as their places, and five subs. */
    public static List<String[]> rows(int base) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            String[] p = new String[13];
            Arrays.fill(p, "");
            p[LineupsBar.P_NUMBER] = String.valueOf(i + 1);
            p[LineupsBar.P_NAME] = "A. " + NAMES[i];
            p[LineupsBar.P_SHORT] = NAMES[i];
            p[LineupsBar.P_POSITION] = i == 0 ? "G" : "D";
            p[LineupsBar.P_STARTER] = "1";
            p[LineupsBar.P_PLACE] = String.valueOf(i + 1);
            p[LineupsBar.P_ID] = String.valueOf(base + i);
            out.add(p);
        }
        for (int i = 0; i < 5; i++) {
            String[] p = new String[13];
            Arrays.fill(p, "");
            p[LineupsBar.P_NUMBER] = String.valueOf(12 + i);
            p[LineupsBar.P_NAME] = "B. Sub" + i;
            p[LineupsBar.P_SHORT] = "Sub" + i;
            p[LineupsBar.P_STARTER] = "0";
            out.add(p);
        }
        return out;
    }

    public static Bitmap solid(int colour) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    static final TilesBoard.Kit HOME_KIT = new TilesBoard.Kit("home", 0xFF0F6E6A, 0xFFF2C230, TilesBoard.Pattern.STRIPES, 5, false);

    public static LineupsBar.Data data() {
        LineupsBar.Data d = new LineupsBar.Data();
        TilesBoard.Kit away = TilesBoard.orPlain(null, 0x5B2A86, false);
        d.home = LineupsBar.team("Northfield Rovers", "4-3-3", rows(100), HOME_KIT, solid(0xFF00FF00));
        d.away = LineupsBar.team("Marsh Vale", "4-3-3", rows(200), away, solid(0xFF00FFFF));
        d.kickoff = "15:00";
        return d;
    }

    /** Rows in a formation's places (ESPN's), numbered as their places. */
    private static List<String[]> shaped(String[] places) {
        List<String[]> out = rows(500);
        for (int i = 0; i < 11; i++) out.get(i)[LineupsBar.P_POSITION] = places[i];
        return out;
    }

    @Test public void eachSideInItsLinesRightToLeftAsItPlaysWithItsPositions() {
        LineupsBar.Team t = data().home;
        List<String> numbers = new ArrayList<>(), positions = new ArrayList<>();
        for (List<LineupsBar.Player> line : t.lines) {
            StringBuilder n = new StringBuilder(), p = new StringBuilder();
            for (LineupsBar.Player pl : line) {
                n.append(pl.number).append(' ');
                p.append(pl.pos).append(' ');
            }
            numbers.add(n.toString().trim());
            positions.add(p.toString().trim());
        }
        assertEquals(Arrays.asList("1", "2 5 6 3", "7 4 8", "10 9 11"), numbers);
        assertEquals(Arrays.asList("GK", "RB CB CB LB", "RM CM LM", "RW ST LW"), positions);
        assertEquals(LineupsBar.GK, t.lines.get(0).get(0).line);
        assertEquals(LineupsBar.DEF, t.lines.get(1).get(0).line);
        assertEquals(LineupsBar.MID, t.lines.get(2).get(0).line);
        assertEquals(LineupsBar.ATT, t.lines.get(3).get(0).line);
        assertEquals("Okoro", t.lines.get(0).get(0).name);
        assertEquals("100", t.lines.get(0).get(0).espnId);
        assertEquals(5, t.subs.size());
        assertEquals("12 Sub0  ·  13 Sub1  ·  14 Sub2  ·  15 Sub3  ·  16 Sub4", LineupsBar.subsLine(t));
    }

    @Test public void threePagesUpAsLongAsTheFiveBefore() {
        LineupsBar.Data d = data();
        assertEquals(Arrays.asList(
                "Northfield Rovers: 1 2 5 6 3 7 4 8 10 9 11 | STARTING XI",
                "Marsh Vale: 1 2 5 6 3 7 4 8 10 9 11 | STARTING XI",
                "SUBS"), LineupsBar.describe(d));
        assertEquals(5_000L, LineupsBar.PAGE_MS);
        long all = LineupsBar.IN_MS + 5 * LineupsBar.PAGE_MS + 4 * LineupsBar.TURN_MS + LineupsBar.OUT_MS;
        assertEquals(all, LineupsBar.showFor(d));
        // longer than a pop-up's six seconds, so held as long as it takes
        assertEquals(all, PopUps.hold(all));
        // no subs: the two sides' pages; nothing: none
        d.home.subs.clear();
        d.away.subs.clear();
        assertEquals(2, LineupsBar.describe(d).size());
        assertEquals(0, LineupsBar.showFor(new LineupsBar.Data()));
        // still between its moves: drawn again only at the next one
        long[] ms = {2 * LineupsBar.PAGE_MS + LineupsBar.TURN_MS, 2 * LineupsBar.PAGE_MS + LineupsBar.TURN_MS, LineupsBar.PAGE_MS};
        assertEquals(ms[0] - 100, LineupsBar.nextMove(LineupsBar.IN_MS + 100, ms));
        long last = LineupsBar.IN_MS + ms[0] + ms[1] + 2 * LineupsBar.TURN_MS + 100;
        assertEquals(LineupsBar.showFor(ms) - LineupsBar.OUT_MS - last, LineupsBar.nextMove(last, ms));
    }

    @Test public void inTheBoardsLookSkyRibbonInTheBroadcastBarsChampionsLeagueBlue() {
        LineupsBar.Theme ribbon = LineupsBar.theme("SKY_RIBBON", CompBug.Kind.UCL, "uefa.champions", "UEFA Champions League");
        assertEquals(LineupsBar.Theme.RIBBON, ribbon.shape);
        assertTrue(ribbon.light);
        assertEquals(0xFF132A86, ribbon.tab);
        assertEquals(KitBoards.compColour(CompBug.Kind.UCL, "UEFA Champions League"), ribbon.end);
        LineupsBar.Theme stack = LineupsBar.theme("SKY_STACK", CompBug.Kind.UCL, "uefa.champions", "UEFA Champions League");
        assertEquals(KitBoards.skyColour(CompBug.Kind.UCL, "uefa.champions", "UEFA Champions League"), stack.tab);
        assertEquals(LineupsBar.Theme.SLANT, LineupsBar.theme("BROADCAST_BAR", CompBug.Kind.PL, "eng.1", "Premier League").shape);
        assertEquals(KitBoards.compColour(CompBug.Kind.PL, "Premier League"), LineupsBar.theme("TILES", CompBug.Kind.PL, "eng.1", "Premier League").groundTop);
        assertTrue(LineupsBar.theme("CARD", null, "", "").light);
        assertEquals(LineupsBar.Theme.ROUND, LineupsBar.theme("GLASS", null, "", "").shape);
        assertEquals("classic", LineupsBar.theme("CLASSIC", null, "", "").key);
        assertEquals("comp", LineupsBar.theme("LALIGA", CompBug.Kind.LALIGA, "esp.1", "LaLiga").key);
        // the same panel in every look, 1588 by 808 at 1080 lines
        int[] full = LineupsBar.size(1920, 1080, LineupsBar.theme("CLASSIC", null, "", ""));
        assertArrayEquals2(new int[]{1588, 808}, LineupsBar.size(1920, 1080, ribbon));
        assertArrayEquals2(new int[]{1588, 808}, full);
    }

    private static void assertArrayEquals2(int[] a, int[] b) {
        assertEquals(Arrays.toString(a), Arrays.toString(b));
    }

    @Test public void thePagesFitAt1080And720InTheCommonFormationsWithTilesAboutTwiceTheOldPhoto() {
        String[][] shapes = {PLACES, {"G", "RB", "LB", "LM", "CD-R", "CD-L", "AM-R", "RM", "F", "AM", "AM-L"},
                {"G", "RM", "LM", "CD-L", "CD", "CD-R", "CM-R", "CM-L", "CF-L", "CF-R", "AM"}};
        String[] names = {"4-3-3", "4-2-3-1", "3-5-2"};
        int[][] lines = {{1, 4, 3, 3}, {1, 4, 2, 3, 1}, {1, 3, 5, 2}};
        for (int[] screen : new int[][]{{1920, 1080}, {1280, 720}}) {
            int[] size = LineupsBar.size(screen[0], screen[1], new LineupsBar.Theme());
            // inside the picture's safe area, clear of a board at the top left, both ways round
            for (int[] board : new int[][]{{96, 54, 420, 64}, {96, 962, 420, 64}}) {
                float s = screen[1] / 1080f;
                int bx = Math.round(board[0] * s), by = Math.round(board[1] * s), bw = Math.round(board[2] * s), bh = Math.round(board[3] * s);
                int[] at = LineupsBar.at(PopUps.LOWER_THIRD, screen[0], screen[1], bx, by, bw, bh, size[0], size[1]);
                int mx = Math.round(screen[0] * PopUps.SAFE), my = Math.round(screen[1] * PopUps.SAFE);
                String where = Arrays.toString(screen) + " board " + Arrays.toString(board) + " at " + Arrays.toString(at);
                assertTrue(where, at[0] >= mx && at[0] + size[0] <= screen[0] - mx);
                assertTrue(where, at[1] >= my && at[1] + size[1] <= screen[1] - my);
                assertFalse(where, PopUps.overlaps(at[0], at[1], size[0], size[1], bx, by, bw, bh));
            }
            float k = LineupsBar.kOf(size[0], size[1]);
            RectF panel = LineupsBar.panel(k), pitch = LineupsBar.pitch(k);
            for (int f = 0; f < shapes.length; f++) {
                LineupsBar.Team t = LineupsBar.team("Northfield Rovers", names[f], shaped(shapes[f]), HOME_KIT, null);
                int[] got = new int[t.lines.size()];
                for (int i = 0; i < got.length; i++) got[i] = t.lines.get(i).size();
                assertEquals(names[f], Arrays.toString(lines[f]), Arrays.toString(got));
                LineupsBar bar = bar(data(), new LineupsBar.Theme(), size);
                LineupsBar.Data d = data();
                d.home = t;
                bar.showAt(d, new LineupsBar.Theme(), false, LineupsBar.IN_MS + 100);
                List<RectF> tiles = bar.tilesOf(0), bars = bar.barsOf(0);
                assertEquals(11 + 5, tiles.size());
                String what = names[f] + " at " + screen[1];
                for (int i = 0; i < 11; i++) {
                    RectF a = tiles.get(i), na = bars.get(i);
                    // on the pitch, inside the panel, about twice the old photo's 60 across (1.7 times at least in five rows)
                    assertTrue(what + " " + a, pitch.contains(a));
                    assertTrue(what + " " + na, panel.contains(na));
                    assertTrue(what + " " + a.height(), a.height() >= 1.7f * LineupsBar.BEFORE * k);
                    for (int j = 0; j < i; j++) {
                        assertFalse(what + " tiles " + i + " " + j, RectF.intersects(a, tiles.get(j)));
                        assertFalse(what + " bars " + i + " " + j, RectF.intersects(na, bars.get(j)));
                        assertFalse(what + " bar on tile " + i + " " + j, RectF.intersects(na, tiles.get(j)));
                    }
                }
                // the keeper at the foot, the attack at the top
                assertTrue(what, tiles.get(0).top > tiles.get(10).top);
                // the bench's small tiles in the strip under the pitch
                RectF strip = LineupsBar.strip(k);
                for (int i = 11; i < tiles.size(); i++) assertTrue(what, strip.contains(tiles.get(i)) && tiles.get(i).top > pitch.bottom);
            }
            // four rows: the tiles their biggest, twice the old photo
            List<RectF> four = LineupsBar.eleven(data().home, k);
            assertEquals(LineupsBar.TILE_MAX * k, four.get(0).height(), 0.5f);
            assertTrue(four.get(0).height() >= 2 * LineupsBar.BEFORE * k);
        }
    }

    private static LineupsBar bar(LineupsBar.Data d, LineupsBar.Theme t, int[] size) {
        Context c = RuntimeEnvironment.getApplication();
        LineupsBar bar = new LineupsBar(c);
        bar.showAt(d, t, false, 0);
        bar.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, size[0], size[1]);
        return bar;
    }

    static Bitmap render(LineupsBar.Data d, LineupsBar.Theme t, boolean lite, long ms) {
        int[] size = LineupsBar.size(1920, 1080, t);
        LineupsBar bar = bar(d, t, size);
        bar.showAt(d, t, lite, ms);
        Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(b));
        return b;
    }

    /** Page i's tiles at 1080 lines. */
    static List<RectF> tiles(LineupsBar.Data d, int page) {
        int[] size = LineupsBar.size(1920, 1080, new LineupsBar.Theme());
        return bar(d, new LineupsBar.Theme(), size).tilesOf(page);
    }

    /** Where a tile shows its photo (its middle), and where a silhouette's shirt is (low in its middle). */
    static int[] photoSpot(RectF tile) {
        return new int[]{Math.round(tile.centerX()), Math.round(tile.top + tile.height() * 0.45f)};
    }

    static int[] shirtSpot(RectF tile) {
        return new int[]{Math.round(tile.left + tile.width() * 0.22f), Math.round(tile.top + tile.height() * 0.8f)};
    }

    static final long MID1 = LineupsBar.IN_MS + LineupsBar.PAGE_MS;

    @Test public void eachPlayersPhotoElseASilhouetteInHisKitNeverTheCrest() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        RectF keeper = tiles(d, 0).get(0);
        // no photo: a silhouette, its shirt the kit's body, not the crest's green
        Bitmap none = render(d, t, false, MID1);
        int[] s = shirtSpot(keeper);
        assertEquals(0xFF000000 | HOME_KIT.body, none.getPixel(s[0], s[1]));
        for (int x = Math.round(keeper.left) + 2; x < keeper.right - 2; x += 3) {
            for (int y = Math.round(keeper.top) + 2; y < keeper.bottom - 2; y += 3) assertNotEquals(0xFF00FF00, none.getPixel(x, y));
        }
        // a photo: drawn on the tile
        d.home.lines.get(0).get(0).photo = solid(0xFFFF0000);
        int[] p = photoSpot(keeper);
        assertEquals(0xFFFF0000, render(d, t, false, MID1).getPixel(p[0], p[1]));
        // a sub without one: a silhouette in the strip too
        RectF sub = tiles(d, 0).get(11);
        int[] ss = shirtSpot(sub);
        assertEquals(0xFF000000 | HOME_KIT.body, render(d, t, false, MID1).getPixel(ss[0], ss[1]));
    }

    @Test public void theNextPageSlidesInFromTheRightOrFadesWithLighterMotion() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        for (List<LineupsBar.Player> line : d.home.lines) for (LineupsBar.Player p : line) p.photo = solid(0xFFFF0000);
        for (List<LineupsBar.Player> line : d.away.lines) for (LineupsBar.Player p : line) p.photo = solid(0xFF0000FF);
        RectF keeper = tiles(d, 0).get(0);
        int[] p = photoSpot(keeper);
        assertEquals(0xFFFF0000, render(d, t, false, MID1).getPixel(p[0], p[1]));
        long turn = LineupsBar.IN_MS + 2 * LineupsBar.PAGE_MS + LineupsBar.TURN_MS;
        // half way through the change: the home keeper gone left, the away keeper on his way in from the right
        Bitmap during = render(d, t, false, turn + LineupsBar.TURN_MS / 2);
        assertNotEquals(0xFFFF0000, during.getPixel(p[0], p[1]));
        boolean leftOfIt = false, rightOfIt = false;
        for (int x = 0; x < during.getWidth(); x += 4) {
            int c = during.getPixel(x, p[1]);
            if (c == 0xFFFF0000 && x < p[0]) leftOfIt = true;
            if (c == 0xFF0000FF && x > p[0]) rightOfIt = true;
        }
        assertTrue(leftOfIt);
        assertTrue(rightOfIt);
        assertEquals(0xFF0000FF, render(d, t, false, turn + LineupsBar.TURN_MS + 10).getPixel(p[0], p[1]));
        // with lighter motion the pages only cross-fade where they are
        int lite = render(d, t, true, turn + LineupsBar.TURN_MS / 2).getPixel(p[0], p[1]);
        assertNotEquals(0xFF0000FF, lite);
        assertNotEquals(0xFFFF0000, lite);
        assertEquals(0xFF0000FF, render(d, t, true, turn + LineupsBar.TURN_MS + 10).getPixel(p[0], p[1]));
    }

    @Test public void opensFromTheMiddleOrFadesWithLighterMotion() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        int py = 400;
        // early in: the panel opens from its middle, its ends not yet there
        Bitmap early = render(d, t, false, 80);
        int w = early.getWidth();
        assertTrue((early.getPixel(w / 2, py) >>> 24) > 0xF0);
        assertEquals(0, early.getPixel(30, py) >>> 24);
        // lighter motion: all of it there at once, half faded
        Bitmap faded = render(d, t, true, LineupsBar.IN_MS / 2);
        int a = faded.getPixel(30, py) >>> 24;
        assertTrue("alpha " + a, a > 60 && a < 200);
        // up: solid, gone after its time
        assertEquals(0xFF, render(d, t, false, LineupsBar.IN_MS + 1000).getPixel(30, py) >>> 24);
        assertEquals(0, render(d, t, false, LineupsBar.showFor(d)).getPixel(30, py) >>> 24);
        // and nothing on a page moves or fills as it runs (no loading or time bar)
        assertTrue(render(d, t, false, LineupsBar.IN_MS + 200).sameAs(render(d, t, false, LineupsBar.IN_MS + 2 * LineupsBar.PAGE_MS)));
    }

    @Test public void fotmobsRowsGiveTheIdsAndTheCaptainByNumberAndNameThenByName() {
        LineupsBar.Data d = data();
        List<String[]> rows = new ArrayList<>();
        // home: the keeper by his number and surname; the number 9 by name alone (FotMob has another number); away: by name
        // with an accent; a row whose number fits but whose name does not is not taken by number
        rows.add(new String[]{"1", "1", "Abel Okoro", "9001", "0"});
        rows.add(new String[]{"1", "99", "Ama Adeyemi", "9009", "1"});
        rows.add(new String[]{"1", "4", "Somebody Else", "9004", "0"});
        rows.add(new String[]{"0", "", "Ádám Haddad", "9205", "0"});
        assertEquals(3, LineupsBar.fotmob(d, rows));
        LineupsBar.Player keeper = d.home.lines.get(0).get(0);
        assertEquals("9001", keeper.fotmobId);
        LineupsBar.Player nine = null, four = null;
        for (List<LineupsBar.Player> l : d.home.lines) for (LineupsBar.Player p : l) {
            if (p.number.equals("9")) nine = p;
            if (p.number.equals("4")) four = p;
        }
        assertEquals("9009", nine.fotmobId);
        assertTrue(nine.captain);
        assertEquals("", four.fotmobId);
        LineupsBar.Player haddad = null;
        for (List<LineupsBar.Player> l : d.away.lines) for (LineupsBar.Player p : l) if (p.name.equals("Haddad")) haddad = p;
        assertEquals("9205", haddad.fotmobId);
        assertEquals("Haddad", LineupsBar.surname("K. Haddad"));
        assertEquals("Vini Jr.", LineupsBar.surname("Vini Jr."));
    }
}
