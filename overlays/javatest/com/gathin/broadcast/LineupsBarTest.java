package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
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
import java.util.List;

/**
 * The pre-match line-ups' bar for a scoreboard whose Notifications pop up on the screen (LineupsBar): each side's eleven
 * in its lines from ESPN's rows, five pages (each side's keeper and defence, its midfield and attack, then the subs), as
 * long as all its pages take, in the board's look (Sky Ribbon a slim bar in the Broadcast Bar's Champions League blue),
 * each player's photo with his club's crest in its place without one, the next page behind a wipe over the players only,
 * fading only with lighter motion. Made-up clubs (Northfield Rovers v Marsh Vale).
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

    public static LineupsBar.Data data() {
        LineupsBar.Data d = new LineupsBar.Data();
        TilesBoard.Kit home = new TilesBoard.Kit("home", 0xFF0F6E6A, 0xFFF2C230, TilesBoard.Pattern.STRIPES, 5, false);
        TilesBoard.Kit away = TilesBoard.orPlain(null, 0x5B2A86, false);
        d.home = LineupsBar.team("Northfield Rovers", "4-3-3", rows(100), home, solid(0xFF00FF00));
        d.away = LineupsBar.team("Marsh Vale", "4-3-3", rows(200), away, solid(0xFF00FFFF));
        d.kickoff = "15:00";
        return d;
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

    @Test public void fivePagesOfFiveSecondsAndUpForAllOfThem() {
        LineupsBar.Data d = data();
        assertEquals(Arrays.asList(
                "Northfield Rovers: 1 2 5 6 3 | KEEPER · DEFENCE",
                "Northfield Rovers: 7 4 8 10 9 11 | MIDFIELD · ATTACK",
                "Marsh Vale: 1 2 5 6 3 | KEEPER · DEFENCE",
                "Marsh Vale: 7 4 8 10 9 11 | MIDFIELD · ATTACK",
                "SUBS"), LineupsBar.describe(d));
        assertEquals(5_000L, LineupsBar.PAGE_MS);
        long all = LineupsBar.IN_MS + 5 * LineupsBar.PAGE_MS + 4 * LineupsBar.TURN_MS + LineupsBar.OUT_MS;
        assertEquals(all, LineupsBar.showFor(d));
        // longer than a pop-up's six seconds, so held as long as it takes
        assertEquals(all, PopUps.hold(all));
        // no subs: four pages; nothing: none
        d.home.subs.clear();
        d.away.subs.clear();
        assertEquals(4, LineupsBar.describe(d).size());
        assertEquals(0, LineupsBar.showFor(new LineupsBar.Data()));
    }

    @Test public void inTheBoardsLookSkyRibbonSlimInTheBroadcastBarsChampionsLeagueBlue() {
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
        // one row on the slim bar, the full one otherwise; inside the picture's safe area
        int[] slim = LineupsBar.size(1920, 1080, ribbon), full = LineupsBar.size(1920, 1080, LineupsBar.theme("CLASSIC", null, "", ""));
        assertTrue(slim[1] < full[1]);
        assertEquals(1628, full[0]);
        assertTrue(LineupsBar.size(1280, 1080, ribbon)[0] <= Math.round(1280 * (1 - 2 * PopUps.SAFE)) + 28);
    }

    private static Bitmap render(LineupsBar.Data d, LineupsBar.Theme t, boolean lite, long ms) {
        Context c = RuntimeEnvironment.getApplication();
        int[] size = LineupsBar.size(1920, 1080, t);
        LineupsBar bar = new LineupsBar(c);
        bar.showAt(d, t, lite, ms);
        bar.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, size[0], size[1]);
        Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(b));
        return b;
    }

    /** The first player's photo's middle on the classic bar at 1080 lines (its team block 300 wide from its 14 pad, 92 high under a 30 tab). */
    private static final int PX = 14 + 300 + 14 + 30 + 8, PY = 30 + 6 + 46;

    @Test public void eachPlayersPhotoElseHisClubsCrestAndTheNextPageBehindAWipe() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        long mid1 = LineupsBar.IN_MS + LineupsBar.PAGE_MS / 2;
        // no photos: the crest (green) in the round
        assertEquals(0xFF00FF00, render(d, t, false, mid1).getPixel(PX, PY));
        // photos: page 1's red, page 2's blue
        for (LineupsBar.Player p : d.home.lines.get(0)) p.photo = solid(0xFFFF0000);
        for (List<LineupsBar.Player> line : d.home.lines.subList(1, 2)) for (LineupsBar.Player p : line) p.photo = solid(0xFFFF0000);
        for (List<LineupsBar.Player> line : d.home.lines.subList(2, 4)) for (LineupsBar.Player p : line) p.photo = solid(0xFF0000FF);
        assertEquals(0xFFFF0000, render(d, t, false, mid1).getPixel(PX, PY));
        long turn = LineupsBar.IN_MS + LineupsBar.PAGE_MS;
        // the wipe passes left to right: the first player already the next page's while the last is still this one's
        Bitmap during = render(d, t, false, turn + LineupsBar.TURN_MS / 4);
        assertEquals(0xFF0000FF, during.getPixel(PX, PY));
        // with lighter motion the pages only cross-fade
        int lite = render(d, t, true, turn + LineupsBar.TURN_MS / 2).getPixel(PX, PY);
        assertNotEquals(0xFF0000FF, lite);
        assertNotEquals(0xFFFF0000, lite);
        assertEquals(0xFF0000FF, render(d, t, true, turn + LineupsBar.TURN_MS + 10).getPixel(PX, PY));
    }

    @Test public void buildsInFromTheMiddleOrFadesWithLighterMotion() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = data();
        // early in: the panel opens from the bar's middle, its ends not yet there
        Bitmap early = render(d, t, false, 100);
        int w = early.getWidth();
        assertTrue((early.getPixel(w / 2, PY) >>> 24) > 0xF0);
        assertEquals(0, early.getPixel(20, PY) >>> 24);
        // lighter motion: all of it there at once, half faded
        Bitmap faded = render(d, t, true, LineupsBar.IN_MS / 2);
        int a = faded.getPixel(20, PY) >>> 24;
        assertTrue("alpha " + a, a > 60 && a < 200);
        // up: the team block solid in the kit, gone after its time
        assertEquals(0xFF, render(d, t, false, LineupsBar.IN_MS + 1000).getPixel(40, PY) >>> 24);
        assertEquals(0, render(d, t, false, LineupsBar.showFor(d)).getPixel(40, PY) >>> 24);
    }
}
