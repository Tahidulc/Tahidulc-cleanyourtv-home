package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * The league table's look (SkyTable): the ten rows round the match's two clubs, both kept whenever they fit; each
 * competition's colours (the Premier League's Sky royal blue) with white words that read on them; the pop-up about a
 * third of the screen, never half its height; the live table card's rows; the full-time page's colours; every table
 * drawn without an exception, the match's clubs on white rows. Made-up clubs (Club 1 to Club 20).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class SkyTableTest {

    private static List<SkyTable.Row> table(int n) {
        List<SkyTable.Row> rows = new ArrayList<>();
        for (int i = 1; i <= n; i++) rows.add(new SkyTable.Row("c" + i, "Club " + i, "", i, "17", String.valueOf(60 - 2 * i), String.valueOf(20 - 2 * i)));
        return rows;
    }

    private static List<Integer> places(List<SkyTable.Row> rows) {
        List<Integer> out = new ArrayList<>();
        for (SkyTable.Row r : rows) out.add(r == null ? 0 : r.pos);
        return out;
    }

    private static List<Integer> run(int from, int to) {
        List<Integer> out = new ArrayList<>();
        for (int i = from; i <= to; i++) out.add(i);
        return out;
    }

    @Test public void theTenRowsKeepBothOfTheMatchsClubsWheneverTheyFit() {
        List<SkyTable.Row> rows = table(20);
        // both in the top ten: the top ten
        assertEquals(run(1, 10), places(SkyTable.window(rows, Arrays.asList("c5", "c8"), 10)));
        // both lower down: a run of ten with both, the lower with a row under it
        List<Integer> mid = places(SkyTable.window(rows, Arrays.asList("c12", "c15"), 10));
        assertEquals(run(7, 16), mid);
        // the bottom two: the bottom ten
        assertEquals(run(11, 20), places(SkyTable.window(rows, Arrays.asList("c20", "c19"), 10)));
        // nine apart (just fits): both kept, the higher at the top
        assertEquals(run(3, 12), places(SkyTable.window(rows, Arrays.asList("c3", "c12"), 10)));
        // every pair that fits in ten: both kept, ten rows, in order, no gap
        for (int a = 1; a <= 20; a++) {
            for (int b = a + 1; b <= 20 && b - a < 10; b++) {
                List<SkyTable.Row> w = SkyTable.window(rows, Arrays.asList("c" + a, "c" + b), 10);
                List<Integer> p = places(w);
                assertEquals(a + "," + b, 10, w.size());
                assertTrue(a + "," + b + " " + p, p.contains(a) && p.contains(b) && !p.contains(0));
                for (int i = 1; i < p.size(); i++) assertEquals(p.get(i - 1) + 1, (int) p.get(i));
            }
        }
        // too far apart for ten: a run round each with a gap (one of the ten) between
        List<Integer> far = places(SkyTable.window(rows, Arrays.asList("c1", "c20"), 10));
        assertEquals(Arrays.asList(1, 2, 3, 4, 5, 0, 17, 18, 19, 20), far);
        List<Integer> apart = places(SkyTable.window(rows, Arrays.asList("c4", "c17"), 10));
        assertEquals(Arrays.asList(3, 4, 5, 6, 7, 0, 15, 16, 17, 18), apart);
        // neither in it (a cup tie): the top ten; a short table: all of it
        assertEquals(run(1, 10), places(SkyTable.window(rows, Collections.singletonList("x"), 10)));
        assertEquals(run(1, 10), places(SkyTable.window(rows, null, 10)));
        assertEquals(run(1, 6), places(SkyTable.window(table(6), Arrays.asList("c2", "c5"), 10)));
        assertTrue(SkyTable.window(null, null, 10).isEmpty());
    }

    @Test public void eachCompetitionHasItsColoursThePremierLeagueSkysRoyalBlue() {
        assertEquals(Arrays.toString(new int[]{0xFF2A4BE8, 0xFF0C1EA3}), Arrays.toString(SkyTable.colours("eng.1", "Premier League")));
        // by its name alone too
        assertEquals(0xFF2A4BE8, SkyTable.colours("", "Premier League")[0]);
        assertEquals(Arrays.toString(new int[]{0xFF1A2F8C, 0xFF08103E}), Arrays.toString(SkyTable.colours("uefa.champions", "")));
        assertEquals(Arrays.toString(new int[]{0xFFE23E34, 0xFF8C101E}), Arrays.toString(SkyTable.colours("esp.1", "LaLiga")));
        assertEquals(Arrays.toString(new int[]{0xFF1E4696, 0xFF0A1C46}), Arrays.toString(SkyTable.colours("ita.1", "Serie A")));
        // every other one its own colour, deepened until white reads on it, its foot deeper still
        for (String slug : new String[]{"ger.1", "fra.1", "eng.2", "eng.league_cup", "uefa.europa", "sco.1", "ned.1", "usa.1", "", "xyz.9"}) {
            int[] c = SkyTable.colours(slug, "");
            assertTrue(slug, BoardColours.contrast(0xFFFFFFFF, c[0]) >= 4.5);
            assertTrue(slug, BoardColours.contrast(0xFFFFFFFF, c[1]) > BoardColours.contrast(0xFFFFFFFF, c[0]));
            assertEquals(0xFF, c[0] >>> 24);
        }
        // a light colour is deepened; one already dark kept
        assertTrue(BoardColours.contrast(0xFFFFFFFF, SkyTable.readable(0xFFFFE14D)) >= 4.5);
        assertEquals(0xFF101820, SkyTable.readable(0xFF101820));
        // the lit rows' words: the deep colour, deeper
        assertEquals(0xFF0B1B93, SkyTable.litInk(SkyTable.colours("eng.1", "")));
        assertEquals("#2A4BE8", SkyTable.css(0xFF2A4BE8));
    }

    @Test public void goalDifferencesAreSignedAsTheTableWritesThem() {
        assertEquals("+7", SkyTable.signed("7"));
        assertEquals("+7", SkyTable.signed("+7"));
        assertEquals("-4", SkyTable.signed("-4.0"));
        assertEquals("-4", SkyTable.signed("\u22124"));
        assertEquals("0", SkyTable.signed("0"));
        assertEquals("", SkyTable.signed(null));
        assertEquals("n/a", SkyTable.signed("n/a"));
        String[] espn = {"3", "359", "Arsenal", "https://example.invalid/359.png", "17", "11", "4", "2", "+19", "37", ""};
        SkyTable.Row r = SkyTable.ofEspn(espn, 0, 1, 2, 3, 4, 8, 9, 10, 5, 6, 7);
        assertEquals(3, r.pos);
        assertEquals("359", r.id);
        assertEquals("17", r.played);
        assertEquals("37", r.pts);
        assertEquals("+19", r.gd);
        assertEquals("11", r.won);
        assertEquals("4", r.drawn);
        assertEquals("2", r.lost);
        assertEquals("", SkyTable.ofEspn(espn, 0, 1, 2, -1, 4, 8, 9, -1).logo);
    }

    @Test public void thePopUpIsAThirdOfTheScreenAndNeverHalfItsHeight() {
        for (int[] s : new int[][]{{1920, 1080}, {1280, 720}, {3840, 2160}, {1080, 608}, {2400, 1080}}) {
            float k = SkyTable.popScale(s[0], s[1]);
            float w = SkyTable.width(k), h = SkyTable.height(table(10), k);
            assertTrue(Arrays.toString(s) + " " + w, w <= s[0] * 0.34f && w >= s[0] * 0.25f);
            assertTrue(Arrays.toString(s) + " " + h, h <= s[1] * 0.5f);
            // the pop-up's bitmap (its shadow's room in) is no bigger than half the screen either way
            SkyTable.Data d = new SkyTable.Data();
            d.rows.addAll(table(20));
            int[] wh = SkyTable.popSize(d, k);
            assertTrue((long) wh[0] * wh[1] < (long) s[0] * s[1] / 2);
        }
        // a 1080p TV: the mock-ups' 0.92
        assertEquals(0.92f, SkyTable.popScale(1920, 1080), 0.01f);
        // a gap is half a row
        List<SkyTable.Row> gap = new ArrayList<>(table(2));
        gap.add(1, null);
        assertEquals((SkyTable.HEAD + SkyTable.FOOT + 2.5f * SkyTable.ROW) * 2f, SkyTable.height(gap, 2f), 0.01f);
    }

    @Test public void theLiveTableCardsWholeTableIsDrawnWithTheMatchsClubsLit() throws Exception {
        Stories.Table t = new Stories.Table();
        t.homeId = "c14";
        t.awayId = "c9";
        for (int i = 1; i <= 20; i++) {
            FullTime.Club c = new FullTime.Club();
            c.id = "c" + i;
            c.name = "Club " + i;
            c.rank = i;
            c.p = 17;
            c.pts = 60 - 2 * i;
            if (i >= 8 && i <= 15) t.rows.add(c);
            t.all.add(c);
        }
        SkyTable.Data d = SkyTable.ofStory(t, "eng.1", "Premier League", null);
        assertEquals(20, d.rows.size());
        assertEquals(new HashSet<>(Arrays.asList("c14", "c9")), d.lit);
        assertEquals(run(6, 15), places(SkyTable.window(d.rows, d.lit, SkyTable.WINDOW)));
        // with only the card's slice, its rows
        t.all.clear();
        assertEquals(8, SkyTable.ofStory(t, "eng.1", "Premier League", null).rows.size());
        assertTrue(SkyTable.ofStory(null, "eng.1", "", null).rows.isEmpty());
        // the full-time page's colours (fulltime.js: cfg.sky)
        JSONObject sky = FullTime.sky("eng.1", "Premier League");
        assertEquals("#2A4BE8", sky.getString("top"));
        assertEquals("#0C1EA3", sky.getString("foot"));
        assertEquals("#0B1B93", sky.getString("lit"));
        assertEquals("#E23E34", FullTime.sky("esp.1", "").getString("top"));
    }

    @Test public void everyTableIsDrawnWithoutAnExceptionInItsCompetitionsColour() {
        Context c = RuntimeEnvironment.getApplication();
        for (String slug : new String[]{"eng.1", "esp.1", "uefa.champions", "ita.1", "ger.1", "eng.league_cup"}) {
            SkyTable.Data d = new SkyTable.Data();
            d.slug = slug;
            d.name = "A League";
            d.logo = block(80, 80, 0xFF3D195B);
            d.rows.addAll(table(20));
            d.lit.add("c14");
            d.lit.add("c9");
            d.crests.put("c14", block(32, 32, 0xFFC8102E));
            float k = SkyTable.popScale(1920, 1080);
            Bitmap b = SkyTable.popUp(c, d, k);
            assertNotNull(slug, b);
            int[] wh = SkyTable.popSize(d, k);
            assertEquals(wh[0], b.getWidth());
            assertEquals(wh[1], b.getHeight());
            float pad = SkyTable.SHADOW * k;
            // the body's ground in the competition's colour: blue for the Premier League's, red for LaLiga's
            int ground = average(b, pad + (SkyTable.STRIP + 0.6f * SkyTable.BODY) * k, pad + (SkyTable.STRIP + 0.95f * SkyTable.BODY) * k,
                    pad + 4 * k, pad + 30 * k);
            int want = SkyTable.colours(slug, "")[0];
            assertTrue(slug + " " + Integer.toHexString(ground), apart(ground, want) < apart(ground, 0xFFFFFFFF) && apart(ground, want) < 200);
            if ("eng.1".equals(slug)) assertTrue(Integer.toHexString(ground), Color.blue(ground) > Color.red(ground) + 80);
            if ("esp.1".equals(slug)) assertTrue(Integer.toHexString(ground), Color.red(ground) > Color.blue(ground) + 80);
            // the match's clubs on white rows (the rows 6 to 15: Club 9 the fourth, Club 14 the ninth)
            for (int i : new int[]{3, 8}) {
                float y = pad + (SkyTable.HEAD + (i + 0.5f) * SkyTable.ROW) * k;
                int lit = average(b, pad + (SkyTable.STRIP + 0.56f * SkyTable.BODY) * k, pad + (SkyTable.STRIP + 0.62f * SkyTable.BODY) * k,
                        y - 12 * k, y + 12 * k);
                assertTrue(slug + " " + Integer.toHexString(lit), Color.red(lit) > 235 && Color.green(lit) > 235 && Color.blue(lit) > 235);
                float below = y + SkyTable.ROW * k;
                int dark = average(b, pad + (SkyTable.STRIP + 0.56f * SkyTable.BODY) * k, pad + (SkyTable.STRIP + 0.62f * SkyTable.BODY) * k,
                        below - 12 * k, below + 12 * k);
                if (i == 3) assertTrue(slug + " " + Integer.toHexString(dark), apart(dark, 0xFFFFFFFF) > 150);
            }
            b.recycle();
        }
        // a page's wide table, every row, scrolled part way (drawn where it is asked)
        SkyTable.Data d = new SkyTable.Data();
        d.slug = "eng.1";
        d.name = "Premier League";
        for (SkyTable.Row r : table(20)) {
            r.won = "9";
            r.drawn = "3";
            r.lost = "5";
            d.rows.add(r);
        }
        d.lit.add("c3");
        Bitmap page = Bitmap.createBitmap(1380, 900, Bitmap.Config.ARGB_8888);
        float drawn = new SkyTable.Painter(c).wide(true).draw(new Canvas(page), 0, -200, 1380, 1.15f, d, d.rows, null, 4, 0.6f);
        assertEquals(SkyTable.height(d.rows, 1.15f), drawn, 0.01f);
        // nothing to show: no pop-up
        assertNull(SkyTable.popUp(c, new SkyTable.Data(), 1f));
    }

    static Bitmap block(int w, int h, int colour) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static int average(Bitmap b, float x0, float x1, float y0, float y1) {
        long r = 0, g = 0, bl = 0, n = 0;
        for (int x = Math.round(x0); x < Math.round(x1); x++) {
            for (int y = Math.round(y0); y < Math.round(y1); y++) {
                int px = b.getPixel(x, y);
                r += Color.red(px);
                g += Color.green(px);
                bl += Color.blue(px);
                n++;
            }
        }
        return Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
    }

    private static int apart(int x, int y) {
        return Math.abs(Color.red(x) - Color.red(y)) + Math.abs(Color.green(x) - Color.green(y)) + Math.abs(Color.blue(x) - Color.blue(y));
    }
}
