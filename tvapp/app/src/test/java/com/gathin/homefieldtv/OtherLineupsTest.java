package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import com.gathin.broadcast.LineupsBar;
import com.gathin.broadcast.TilesBoard;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Another game's line-ups in the same bar as the game being watched (OtherLineups): made the same way, so the same
 * pages, size, photo places and timing; only the teams differ. Made-up clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class OtherLineupsTest {
    private static List<String[]> rows(int base, String prefix) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            String[] p = new String[13];
            Arrays.fill(p, "");
            p[Espn.P_NUMBER] = String.valueOf(i + 1);
            p[Espn.P_NAME] = prefix + " Player" + i;
            p[Espn.P_SHORT] = "Player" + i;
            p[Espn.P_POSITION] = i == 0 ? "G" : "D";
            p[Espn.P_STARTER] = i < 11 ? "1" : "0";
            p[Espn.P_PLACE] = i < 11 ? String.valueOf(i + 1) : "";
            p[Espn.P_ID] = String.valueOf(base + i);
            out.add(p);
        }
        return out;
    }

    private static Bitmap solid(int colour) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static LineupsBar.Data watched() {
        return OtherLineups.data("Northfield Rovers", "4-3-3", rows(100, "N"), TilesBoard.orPlain(null, 0x0F6E6A, true), solid(0xFF00FF00),
                "Marsh Vale", "4-3-3", rows(200, "M"), TilesBoard.orPlain(null, 0x5B2A86, false), solid(0xFF00FFFF), "15:00", null);
    }

    private static LineupsBar.Data other() {
        return OtherLineups.data("Eastgate Town", "4-3-3", rows(300, "E"), TilesBoard.orPlain(null, 0x8A1C1C, true), solid(0xFFFF00FF),
                "Hollow Bay", "4-3-3", rows(400, "H"), TilesBoard.orPlain(null, 0x1C3C8A, false), solid(0xFFFFFF00), "17:30", null);
    }

    private static Bitmap draw(LineupsBar.Data d, long ms) {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        int[] size = LineupsBar.size(1920, 1080, t);
        LineupsBar bar = new LineupsBar(RuntimeEnvironment.getApplication());
        bar.showAt(d, t, false, ms);
        bar.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, size[0], size[1]);
        Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(b));
        return b;
    }

    /** Pure: the bar's pages without the clubs' names. */
    private static List<String> shape(LineupsBar.Data d) {
        List<String> out = new ArrayList<>();
        for (String p : LineupsBar.describe(d)) out.add(p.contains(":") ? p.substring(p.indexOf(':')) : p);
        return out;
    }

    @Test public void anotherGamesLineupsDrawTheSameLayoutAsTheWatchedGames() {
        LineupsBar.Data a = watched(), b = other();
        assertEquals(shape(a), shape(b));
        assertEquals(LineupsBar.showFor(a), LineupsBar.showFor(b));
        long mid = LineupsBar.IN_MS + LineupsBar.PAGE_MS / 2;
        Bitmap wa = draw(a, mid), wb = draw(b, mid);
        assertEquals(wa.getWidth(), wb.getWidth());
        assertEquals(wa.getHeight(), wb.getHeight());
        // each player's round in the same place: the crest (no photos yet) where the first player's photo goes, each club's own
        int px = 14 + 300 + 14 + 30 + 8, py = 30 + 6 + 46;
        assertEquals(0xFF00FF00, wa.getPixel(px, py));
        assertEquals(0xFFFF00FF, wb.getPixel(px, py));
        // a photo in both: the same place shows it
        a.home.lines.get(0).get(0).photo = solid(0xFFFF0000);
        b.home.lines.get(0).get(0).photo = solid(0xFFFF0000);
        assertEquals(draw(a, mid).getPixel(px, py), draw(b, mid).getPixel(px, py));
        // and no loading or time bar on either: early and late on a page look the same
        assertTrue(draw(b, LineupsBar.IN_MS + 200).sameAs(draw(b, LineupsBar.IN_MS + LineupsBar.PAGE_MS - 200)));
    }

    @Test public void theLaunchersTitleAndTheGamesLeague() {
        assertArrayEquals(new String[]{"Eastgate Town", "Hollow Bay", "17:30"}, OtherLineups.names("Eastgate Town v Hollow Bay · 17:30"));
        assertArrayEquals(new String[]{"Eastgate Town", "Hollow Bay", ""}, OtherLineups.names("Eastgate Town v Hollow Bay"));
        assertArrayEquals(new String[]{"", "", ""}, OtherLineups.names(null));
        Game g = new Game();
        g.id = "g1";
        g.slug = "eng.2";
        assertEquals("eng.2", OtherLineups.slugFor(Collections.singletonList(g), "g1"));
        assertEquals("all", OtherLineups.slugFor(Collections.singletonList(g), "g2"));
        assertTrue(OtherLineups.full(rows(1, "A"), rows(2, "B")));
        assertFalse(OtherLineups.full(rows(1, "A"), new ArrayList<>()));
    }

    @Test public void everyPlayerFetchedAheadOfTime() {
        LineupsBar.Data d = OtherLineups.everyone("Northfield Rovers", rows(100, "N"), "Marsh Vale", rows(200, "M"));
        assertEquals(16, d.home.lines.get(0).size());
        LineupsBar.Player p = d.away.lines.get(0).get(3);
        assertEquals("M Player3", p.fullName);
        assertEquals("Player3", p.name);
        assertEquals("203", p.espnId);
        assertEquals("Marsh Vale", p.club);
    }
}
