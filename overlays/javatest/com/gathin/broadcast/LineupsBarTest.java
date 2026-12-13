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
 * The pre-match line-ups for a scoreboard whose Notifications pop up on the screen (LineupsBar), as one lower-third bar:
 * each side's eleven in its formation's lines from ESPN's rows, five at most to a page, then its bench, in the board's look;
 * every player a head-and-shoulders tile standing on the bar's foot (more than twice the round photo before), his photo
 * else a silhouette in his kit (never the crest), his number, surname and position beside it; the pages fitting the bar
 * at 1080 and 720 lines in the common formations, names whole; the next page sliding in; fading only with lighter motion;
 * inside the safe area off the board. Made-up clubs.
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

    @Test public void eachSidesLinesFiveAtMostToAPageThenItsBench() {
        LineupsBar.Data d = data();
        assertEquals(Arrays.asList(
                "Northfield Rovers: 1 2 5 6 3 | GOALKEEPER · DEFENCE",
                "Northfield Rovers: 7 4 8 | MIDFIELD",
                "Northfield Rovers: 10 9 11 | ATTACK",
                "Northfield Rovers: 12 13 14 15 16 | BENCH",
                "Marsh Vale: 1 2 5 6 3 | GOALKEEPER · DEFENCE",
                "Marsh Vale: 7 4 8 | MIDFIELD",
                "Marsh Vale: 10 9 11 | ATTACK",
                "Marsh Vale: 12 13 14 15 16 | BENCH"), LineupsBar.describe(d));
        long all = LineupsBar.IN_MS + 6 * LineupsBar.PAGE_MS + 2 * LineupsBar.BENCH_MS + 7 * LineupsBar.TURN_MS + LineupsBar.OUT_MS;
        assertEquals(all, LineupsBar.showFor(d));
        // longer than a pop-up's six seconds, so held as long as it takes
        assertEquals(all, PopUps.hold(all));
        // other formations: a line too long for a page split evenly, neighbours that fit together
        LineupsBar.Team t = LineupsBar.team("Northfield Rovers", "4-2-3-1", shaped(new String[]{"G", "RB", "LB", "LM", "CD-R", "CD-L",
                "AM-R", "RM", "F", "AM", "AM-L"}), HOME_KIT, null);
        LineupsBar.Data o = new LineupsBar.Data();
        o.home = t;
        o.away = null;
        List<String> pages = new ArrayList<>();
        for (String p : LineupsBar.describe(o)) pages.add(p.substring(p.indexOf('|') + 2));
        assertEquals(Arrays.asList("GOALKEEPER · DEFENCE", "MIDFIELD", "ATTACK", "BENCH"), pages);
        for (LineupsBar.Page p : LineupsBar.pages(o)) assertTrue(p.players.size() <= LineupsBar.PER_PAGE);
        // a bench of nine: five and four, each page six at most
        for (int i = 0; i < 4; i++) t.subs.add(t.subs.get(i));
        List<LineupsBar.Page> ps = LineupsBar.pages(o);
        assertEquals(5, ps.get(ps.size() - 2).players.size());
        assertEquals(4, ps.get(ps.size() - 1).players.size());
        assertEquals(Arrays.asList(5, 4), sizes(LineupsBar.even(t.subs, LineupsBar.BENCH_PER_PAGE)));
        assertEquals(Arrays.asList(6, 6), sizes(LineupsBar.even(new ArrayList<>(java.util.Collections.nCopies(12, new LineupsBar.Player())), 6)));
        // each page knows its place among its side's, for the dots
        assertEquals(ps.size(), ps.get(0).count);
        assertEquals(2, ps.get(2).of);
        // no subs: the lines alone; nothing: none
        d.home.subs.clear();
        d.away.subs.clear();
        assertEquals(6, LineupsBar.describe(d).size());
        assertEquals(0, LineupsBar.showFor(new LineupsBar.Data()));
        // still between its moves: drawn again only at the next one
        long[] ms = {LineupsBar.PAGE_MS, LineupsBar.PAGE_MS, LineupsBar.BENCH_MS};
        assertEquals(ms[0] - 100, LineupsBar.nextMove(LineupsBar.IN_MS + 100, ms));
        long last = LineupsBar.IN_MS + ms[0] + ms[1] + 2 * LineupsBar.TURN_MS + 100;
        assertEquals(LineupsBar.showFor(ms) - LineupsBar.OUT_MS - last, LineupsBar.nextMove(last, ms));
    }

    private static List<Integer> sizes(List<List<LineupsBar.Player>> pages) {
        List<Integer> out = new ArrayList<>();
        for (List<LineupsBar.Player> p : pages) out.add(p.size());
        return out;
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
        // the same bar in every look, 1628 by 202 at 1080 lines: as wide as before, its bar about 1.6 times as high
        assertArrayEquals2(new int[]{1628, 202}, LineupsBar.size(1920, 1080, ribbon));
        assertArrayEquals2(new int[]{1628, 202}, LineupsBar.size(1920, 1080, LineupsBar.theme("CLASSIC", null, "", "")));
        assertTrue(LineupsBar.H >= 1.6f * LineupsBar.BEFORE_H && LineupsBar.H <= 1.8f * LineupsBar.BEFORE_H);
    }

    private static void assertArrayEquals2(int[] a, int[] b) {
        assertEquals(Arrays.toString(a), Arrays.toString(b));
    }

    @Test public void thePagesFitTheBarAt1080And720WithPhotosTwiceTheOldOnes() {
        String[][] shapes = {PLACES, {"G", "RB", "LB", "LM", "CD-R", "CD-L", "AM-R", "RM", "F", "AM", "AM-L"},
                {"G", "RM", "LM", "CD-L", "CD", "CD-R", "CM-R", "CM-L", "CF-L", "CF-R", "AM"}};
        String[] names = {"4-3-3", "4-2-3-1", "3-5-2"};
        for (int[] screen : new int[][]{{1920, 1080}, {1280, 720}}) {
            int[] size = LineupsBar.size(screen[0], screen[1], new LineupsBar.Theme());
            // inside the picture's safe area, clear of a board at the top left or the foot, a bar along the lower part
            for (int[] board : new int[][]{{96, 54, 420, 64}, {96, 962, 420, 64}}) {
                float s = screen[1] / 1080f;
                int bx = Math.round(board[0] * s), by = Math.round(board[1] * s), bw = Math.round(board[2] * s), bh = Math.round(board[3] * s);
                boolean top = PopUps.boardAtTop(by, bh, screen[1]);
                int[] at = LineupsBar.at(PopUps.byDefault(top), screen[0], screen[1], bx, by, bw, bh, size[0], size[1]);
                int mx = Math.round(screen[0] * PopUps.SAFE), my = Math.round(screen[1] * PopUps.SAFE);
                String where = Arrays.toString(screen) + " board " + Arrays.toString(board) + " at " + Arrays.toString(at);
                assertTrue(where, at[0] >= mx && at[0] + size[0] <= screen[0] - mx);
                assertTrue(where, at[1] >= my && at[1] + size[1] <= screen[1] - my);
                assertFalse(where, PopUps.overlaps(at[0], at[1], size[0], size[1], bx, by, bw, bh));
                assertTrue(where, at[1] > screen[1] / 2);
                assertTrue(where, size[1] < screen[1] / 4);
            }
            for (int f = 0; f < shapes.length; f++) {
                LineupsBar.Data d = data();
                d.home = LineupsBar.team("Northfield Rovers", names[f], shaped(shapes[f]), HOME_KIT, null);
                LineupsBar bar = bar(d, new LineupsBar.Theme(), size);
                RectF strip = LineupsBar.barOf(size[0], size[1]);
                float[] win = bar.window();
                float k = win[2];
                List<LineupsBar.Page> pages = LineupsBar.pages(d);
                for (int i = 0; i < pages.size(); i++) {
                    List<RectF> tiles = bar.tilesOf(i), words = bar.namesOf(i);
                    List<String> shown = bar.shownNames(i);
                    float[] sizes = bar.nameSizes(i);
                    boolean bench = pages.get(i).bench;
                    String what = names[f] + " at " + screen[1] + " page " + i;
                    assertTrue(what, tiles.size() <= (bench ? LineupsBar.BENCH_PER_PAGE : LineupsBar.PER_PAGE));
                    for (int j = 0; j < tiles.size(); j++) {
                        RectF a = tiles.get(j), w = words.get(j);
                        // standing on the bar's foot, about twice the old photo's 60 (more than twice as high), the
                        // starters' rising a little over the bar's top, inside the view, in the players' part
                        assertEquals(what, strip.bottom, a.bottom, 0.5f);
                        assertTrue(what + " " + a, a.height() >= 2 * LineupsBar.BEFORE * k);
                        if (!bench) assertTrue(what + " " + a, a.top < strip.top && a.top >= 0);
                        else assertTrue(what + " " + a, a.top >= strip.top);
                        assertTrue(what + " " + a, a.left >= win[0] && a.right <= win[1]);
                        // the name beside the photo, whole and not squashed, clear of the next card
                        assertTrue(what + " " + w, w.left > a.right && w.right <= win[1]);
                        if (j + 1 < tiles.size()) assertTrue(what + " " + w, w.right < tiles.get(j + 1).left);
                        assertFalse(what + " " + shown.get(j), shown.get(j).endsWith("…"));
                        assertTrue(what + " " + sizes[j], sizes[j] >= 0.74f * 30 * k * (bench ? LineupsBar.BENCH_SCALE : 1f));
                    }
                }
                // the bench's cards a little smaller than the starters'
                List<RectF> starters = bar.tilesOf(0), subs = bar.tilesOf(3);
                assertTrue(subs.get(0).height() < starters.get(0).height() && subs.get(0).height() > 0.75f * starters.get(0).height());
            }
        }
    }

    @Test public void onlyAVeryLongNameIsCutShort() {
        LineupsBar.Data d = data();
        d.home.lines.get(1).get(0).name = "Featherstonehaugh-Montgomery";
        int[] size = LineupsBar.size(1920, 1080, new LineupsBar.Theme());
        LineupsBar bar = bar(d, new LineupsBar.Theme(), size);
        List<String> shown = bar.shownNames(0);
        assertEquals("OKORO", shown.get(0));
        assertTrue(shown.get(1), shown.get(1).startsWith("FEATHER") && shown.get(1).endsWith("…"));
        assertEquals("HADDAD", shown.get(2));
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

    /** Into page i at its middle. */
    static long onPage(LineupsBar.Data d, int i) {
        long[] ms = LineupsBar.times(LineupsBar.pages(d));
        long t = LineupsBar.IN_MS;
        for (int j = 0; j < i; j++) t += ms[j] + LineupsBar.TURN_MS;
        return t + ms[i] / 2;
    }

    static final long MID1 = LineupsBar.IN_MS + LineupsBar.PAGE_MS / 2;

    @Test public void eachPlayersPhotoElseASilhouetteInHisKitNeverTheCrest() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        RectF keeper = tiles(d, 0).get(0);
        // bigger than the old round photo: twice as high and more
        assertTrue(keeper.height() >= 2 * LineupsBar.BEFORE && keeper.width() > LineupsBar.BEFORE);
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
        // a sub without one: a silhouette on the bench's page too
        RectF sub = tiles(d, 3).get(0);
        int[] ss = shirtSpot(sub);
        assertEquals(0xFF000000 | HOME_KIT.body, render(d, t, false, onPage(d, 3)).getPixel(ss[0], ss[1]));
    }

    @Test public void theNextPageSlidesInFromTheRightOrFadesWithLighterMotion() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        // the first page's players red, the next page's (the midfield) blue
        for (int l = 0; l < 2; l++) for (LineupsBar.Player p : d.home.lines.get(l)) p.photo = solid(0xFFFF0000);
        for (LineupsBar.Player p : d.home.lines.get(2)) p.photo = solid(0xFF0000FF);
        RectF first = tiles(d, 0).get(0);
        assertEquals(first, tiles(d, 1).get(0));
        int[] p = photoSpot(first);
        assertEquals(0xFFFF0000, render(d, t, false, MID1).getPixel(p[0], p[1]));
        long turn = LineupsBar.IN_MS + LineupsBar.PAGE_MS;
        // a quarter of the way through the change: the first page's players moving out to the left (the first one partly
        // gone past the block), the next's coming in from the right
        Bitmap during = render(d, t, false, turn + LineupsBar.TURN_MS / 4);
        boolean leftOfIt = false, rightOfIt = false;
        for (int x = 0; x < during.getWidth(); x += 2) {
            int c = during.getPixel(x, p[1]);
            if (c == 0xFFFF0000 && x < first.left - 4) leftOfIt = true;
            if (c == 0xFF0000FF && x > first.right + 200) rightOfIt = true;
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

    @Test public void buildsInFromTheMiddleOrFadesWithLighterMotionAndHasNoLoadingBar() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        int[] size = LineupsBar.size(1920, 1080, t);
        RectF strip = LineupsBar.barOf(size[0], size[1]);
        int py = Math.round(strip.centerY()), px = Math.round(strip.left + 16);
        // early in: the bar opens from its middle, its ends not yet there
        Bitmap early = render(d, t, false, 80);
        int w = early.getWidth();
        assertTrue((early.getPixel(w / 2, py) >>> 24) > 0xF0);
        assertEquals(0, early.getPixel(px, py) >>> 24);
        // lighter motion: all of it there at once, half faded
        Bitmap faded = render(d, t, true, LineupsBar.IN_MS / 2);
        int a = faded.getPixel(px, py) >>> 24;
        assertTrue("alpha " + a, a > 60 && a < 200);
        // up: solid, gone after its time
        assertEquals(0xFF, render(d, t, false, LineupsBar.IN_MS + 1000).getPixel(px, py) >>> 24);
        assertEquals(0, render(d, t, false, LineupsBar.showFor(d)).getPixel(px, py) >>> 24);
        // and nothing on a page moves or fills as it runs (no loading or time bar)
        assertTrue(render(d, t, false, LineupsBar.IN_MS + 200).sameAs(render(d, t, false, LineupsBar.IN_MS + LineupsBar.PAGE_MS - 200)));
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
