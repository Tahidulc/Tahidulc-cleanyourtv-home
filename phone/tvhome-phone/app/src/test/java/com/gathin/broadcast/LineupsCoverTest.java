package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.List;

/**
 * The line-ups' cover (LineupsIntro) and the card after it (LineupsCard): each player filling his half of the cover from
 * near the top to its foot, his head never cut, his crest without a photo; the cover at every pop-up place, on the
 * screen and clear of the board; the fixture page only when the cover has not said it; and the kit each side is shown
 * in, its away one only when the game's data names it or the clash rule changes it. Made-up clubs and colours.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupsCoverTest {
    private static final float E = 1e-3f;

    @After public void forget() {
        Worn.forget();
    }

    // ---- the fill -----------------------------------------------------------------------------------------------------

    /** Every photo shape fills its box: no bare side, top or foot, its top never above the box's (the head kept). */
    @Test public void aPhotoFillsItsBoxHeadNeverCut() {
        float[][] boxes = {LineupsIntro.box(true, 561, 646), LineupsIntro.box(false, 561, 646), {0, 20, 200, 700}, {10, 0, 300, 230}};
        // the Premier League's upright 110 x 140, a square cut-out, a wide headshot, a narrow full-length photo
        float[][] photos = {{110, 140}, {250, 250}, {260, 190}, {100, 300}, {138, 160}};
        for (float[] b : boxes) {
            float l = b[0], t = b[1], r = b[2], bt = b[3], h = bt - t;
            for (float[] ph : photos) {
                String what = ph[0] + "x" + ph[1] + " in " + l + "," + t + "," + r + "," + bt;
                float[] f = LineupsIntro.fillBox(ph[0], ph[1], l, t, r, bt);
                assertTrue(what + " head kept", f[1] >= t - E);
                assertTrue(what + " near the top", f[1] <= t + h * 0.021f);
                assertTrue(what + " down to the foot", f[3] >= bt - E);
                assertTrue(what + " no bare side", f[0] <= l + E && f[2] >= r - E);
                assertEquals(what + " its shape kept", ph[0] / ph[1], (f[2] - f[0]) / (f[3] - f[1]), 1e-3f);
                assertEquals(what + " centred", (l + r) / 2f, (f[0] + f[2]) / 2f, E);
            }
        }
    }

    /** Where Coming up's own fill keeps the head in, the cover's is the same. */
    @Test public void itIsComingUpsFill() {
        float[] b = LineupsIntro.box(true, 660, 760);
        float[] f = LineupsIntro.fillBox(110, 140, b[0], b[1], b[2], b[3]);
        float[] c = ComingUpArt.fillRect(110, 140, b[0], b[1], b[2], b[3]);
        for (int i = 0; i < 4; i++) assertEquals(c[i], f[i], E);
        assertEquals(760f, f[3], E);
    }

    /** Each side's half: from the panel's edge to a little under the pill, near the top to the foot, the two mirrored. */
    @Test public void eachSideHasItsHalf() {
        float[] h = LineupsIntro.box(true, 660, 760), a = LineupsIntro.box(false, 660, 760);
        assertEquals(0f, h[0], E);
        assertEquals(660f, a[2], E);
        assertEquals(760f, h[3], E);
        assertTrue(h[1] > 0 && h[1] < 760 * 0.06f);
        assertTrue("under the pill a little", h[2] > 330 - LineupsIntro.PILL_W / 2f && h[2] < 330);
        assertEquals(h[2] - h[0], a[2] - a[0], E);
    }

    /** The photos drawn big: a player's colour at the top of his half and at its foot; no photo: his crest, not a silhouette. */
    @Test public void theCoverDrawsThePlayersBigElseTheirCrests() {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        LineupsIntro.Data d = new LineupsIntro.Data();
        d.homePhoto = LineupsBarTest.solid(0xFFFF00FF);
        d.awayPhoto = LineupsBarTest.solid(0xFFFFFF00);
        d.homeKit = 0xFFC8102E;
        d.awayKit = 0xFF0B3CA8;
        d.kickoffAt = now + 15 * 60_000L;
        Bitmap b = draw(new LineupsIntro(c, d, null, () -> now), 561, 646);
        int x = Math.round(561 * 0.06f);
        assertEquals(0xFFFF00FF, b.getPixel(x, Math.round(646 * 0.08f)));
        assertEquals(0xFFFF00FF, b.getPixel(x + 20, 646 - 90));
        assertEquals(0xFFFFFF00, b.getPixel(561 - x, Math.round(646 * 0.08f)));

        LineupsIntro.Data n = new LineupsIntro.Data();
        n.homeCrest = LineupsBarTest.solid(0xFF00FF00);
        n.awayCrest = LineupsBarTest.solid(0xFF00FFFF);
        n.homeKit = 0xFFC8102E;
        n.awayKit = 0xFF0B3CA8;
        n.kickoffAt = d.kickoffAt;
        Bitmap m = draw(new LineupsIntro(c, n, null, () -> now), 561, 646);
        float open = (LineupsIntro.W / 2f - LineupsIntro.PILL_W / 2f) * 561f / LineupsIntro.W;
        float[] hb = LineupsIntro.box(true, 561, 646);
        int cy = Math.round(hb[1] + (hb[3] - hb[1]) * 0.44f);
        assertEquals(0xFF00FF00, m.getPixel(Math.round(open / 2f), cy));
        assertEquals(0xFF00FFFF, m.getPixel(Math.round(561 - open / 2f), cy));
    }

    private static Bitmap draw(View v, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    // ---- the place ----------------------------------------------------------------------------------------------------

    /**
     * At every pop-up place (lower-third centre, the corners, top centre, above or under the board) for a board in each
     * corner, at 1080 and 720 lines: where the pop-ups' own rule puts one its size, inside the safe area, clear of the
     * board and its gap.
     */
    @Test public void itGoesWhereThePopUpsGo() {
        String[] all = {PopUps.LOWER_THIRD, PopUps.UNDER, PopUps.ABOVE, PopUps.BANNER, PopUps.CORNER, PopUps.BOTTOM_LEFT,
                PopUps.BOTTOM_RIGHT, PopUps.TOP_LEFT, PopUps.TOP_RIGHT};
        for (int[] screen : new int[][]{{1920, 1080}, {1280, 720}}) {
            int sw = screen[0], sh = screen[1], mx = Math.round(sw * PopUps.SAFE), my = Math.round(sh * PopUps.SAFE);
            int bw = Math.round(sw * 0.16f), bh = Math.round(sh * 0.1f);
            for (int corner = 0; corner < 4; corner++) {
                boolean top = corner < 2, left = corner % 2 == 0;
                int bl = left ? mx : sw - mx - bw, bt = top ? my : sh - my - bh;
                for (String place : all) {
                    String what = sw + " " + place + " board " + (top ? "top" : "bottom") + (left ? "-left" : "-right");
                    int[] at = LineupsIntro.place(place, sw, sh, bl, bt, bw, bh, LineupsIntro.scaleFor(sw));
                    assertTrue(what, LineupsIntro.fits(at[0], at[1], at[2], at[3], sw, sh, bl, bt, bw, bh));
                    int[] pop = PopUps.at(place, sw, sh, bl, bt, bw, bh, at[2], at[3]);
                    assertEquals(what, pop[0], at[0]);
                    assertEquals(what, pop[1], at[1]);
                }
            }
        }
    }

    @Test public void theLowerThirdCentreAndTheBottomRightCorner() {
        int[] lt = LineupsIntro.place(PopUps.LOWER_THIRD, 1920, 1080, 96, 54, 300, 110, LineupsIntro.scaleFor(1920));
        assertEquals("centred", 1920 / 2f, lt[0] + lt[2] / 2f, 1f);
        assertEquals("on the safe area's foot", 1080 - 54, lt[1] + lt[3]);
        int[] br = LineupsIntro.place(PopUps.BOTTOM_RIGHT, 1920, 1080, 96, 54, 300, 110, LineupsIntro.scaleFor(1920));
        assertEquals(1920 - 96, br[0] + br[2]);
        assertEquals(1080 - 54, br[1] + br[3]);
    }

    /** No room anywhere at its place (a board filling most of a small screen): still whole on the screen, off the board. */
    @Test public void withNoRoomItStaysOnTheScreen() {
        int sw = 640, sh = 360, bl = 32, bt = 18, bw = 576, bh = 250;
        int[] at = LineupsIntro.place(PopUps.UNDER, sw, sh, bl, bt, bw, bh, LineupsIntro.scaleFor(sw));
        assertTrue(at[0] >= 0 && at[1] >= 0 && at[0] + at[2] <= sw && at[1] + at[3] <= sh);
    }

    // ---- the fixture page ---------------------------------------------------------------------------------------------

    @Test public void theFixturePageOnlyWithoutTheCover() {
        LineupsBar.Data b = LineupsBarTest.data();
        LineupsCard.Data plain = LineupsCard.from(b, "Ground", 0L);
        LineupsCard.Data after = LineupsCard.from(b, "Ground", 0L);
        after.afterCover = true;
        assertTrue(LineupsCard.fixture(plain));
        assertFalse(LineupsCard.fixture(after));
        List<Long> with = LineupsCard.times(plain), without = LineupsCard.times(after);
        assertEquals(with.size() - 1, without.size());
        assertEquals((long) LineupsCard.FIRST_MS, (long) with.get(0));
        assertEquals(with.subList(1, with.size()), without);
        assertEquals(LineupsCard.showFor(plain) - LineupsCard.FIRST_MS, LineupsCard.showFor(after));
        // no players at all: the fixture is kept, the card is never empty
        LineupsCard.Data empty = new LineupsCard.Data();
        empty.home = new LineupsCard.Team();
        empty.away = new LineupsCard.Team();
        empty.afterCover = true;
        assertTrue(LineupsCard.fixture(empty));
        assertEquals(1, LineupsCard.times(empty).size());
    }

    @Test public void theCardBuiltAfterTheCoverOpensOnTheFirstEleven() {
        Context c = RuntimeEnvironment.getApplication();
        LineupsCard.Data after = LineupsCard.from(LineupsBarTest.data(), "Ground", 0L);
        after.afterCover = true;
        LineupsCard card = new LineupsCard(c, after, null, null, 0.88f);
        assertEquals(LineupsCard.times(after).size(), card.pageCount());
        assertEquals(LineupsCard.KEEPER_MS, card.pageTime(0));
    }

    // ---- the kits -----------------------------------------------------------------------------------------------------

    private static final int PALACE_BLUE = 0xFF0202FB, PALACE_ALT = 0xFF000000, UNITED_RED = 0xFFDA020E, UNITED_ALT = 0xFF4169E1;

    /** ESPN's line-ups naming the away side's away kit: its players, silhouettes, number boxes and cover in it. */
    @Test public void theAwayKitWhenTheGamesDataNamesIt() throws Exception {
        JSONArray rosters = new JSONArray()
                .put(new JSONObject().put("homeAway", "home").put("uniform", new JSONObject().put("type", "home").put("color", "f8f8ff").put("alternateColor", "0a7fcc")))
                .put(new JSONObject().put("homeAway", "away").put("uniform", new JSONObject().put("type", "away").put("color", "0b3ca8")));
        Worn.note("g", Worn.of(rosters, "1"));
        TilesBoard.Kit[] kits = board("g", PALACE_BLUE, PALACE_ALT, UNITED_RED, UNITED_ALT);
        assertEquals("away", kits[1].type);
        assertEquals(0xFF0B3CA8, 0xFF000000 | kits[1].body);
        assertEquals(0xFFF8F8FF, 0xFF000000 | kits[0].body);
        LineupsBar.Data b = lineups(kits);
        assertEquals(0xFF0B3CA8, LineupsBar.wornColour(b.away, 0));
        assertEquals(0xFF0B3CA8, LineupsCard.from(b, null, 0L).away.kit);
        assertEquals(0xFF0B3CA8, LineupsIntro.from(b, 1L).awayKit);
        assertEquals(0xFFF8F8FF, LineupsIntro.from(b, 1L).homeKit);
    }

    /** Nothing named and no clash: both sides in their home kits, never a guessed away one. */
    @Test public void theHomeKitWhenNothingSaysOtherwise() {
        Worn.infer("h", PALACE_BLUE, PALACE_ALT, UNITED_RED, UNITED_ALT);
        TilesBoard.Kit[] kits = board("h", PALACE_BLUE, PALACE_ALT, UNITED_RED, UNITED_ALT);
        assertEquals("home", kits[1].type);
        LineupsBar.Data b = lineups(kits);
        assertEquals(UNITED_RED, LineupsBar.wornColour(b.away, 0));
        assertEquals(UNITED_RED, LineupsIntro.from(b, 1L).awayKit);
        assertEquals(UNITED_RED, LineupsCard.from(b, null, 0L).away.kit);
    }

    /** Nothing named, the colours clash: the Tiles scoreboard's rule puts the away side in its change kit, and so do the line-ups. */
    @Test public void theAwayKitWhenTheClashRuleChangesIt() {
        int red = 0xFFC8102E, nearRed = 0xFFD01030, white = 0xFFF4F5FA;
        Worn.infer("c", red, 0xFFFFFFFF, nearRed, white);
        TilesBoard.Kit[] kits = board("c", red, 0xFFFFFFFF, nearRed, white);
        assertEquals("away", kits[1].type);
        LineupsBar.Data b = lineups(kits);
        assertEquals(white, LineupsBar.wornColour(b.away, 0));
        assertEquals(white, LineupsIntro.from(b, 1L).awayKit);
    }

    /** No kit given at all (a game the board has no colours for): the fallback, not a colour of our own. */
    @Test public void noKitTheFallback() {
        LineupsBar.Team t = LineupsBar.team("X", "4-3-3", LineupsBarTest.rows(1), null, null);
        assertEquals(0, LineupsBar.wornColour(t, 0));
        assertEquals(0, LineupsCard.from(lineups(new TilesBoard.Kit[]{null, null}), null, 0L).away.kit);
    }

    /** The kits as the scoreboards choose them (BoardBug.tileKits): the game's colours picked (Espn.wornOn), then TilesBoard.choose. */
    private static TilesBoard.Kit[] board(String id, int homeClub, int homeAlt, int awayClub, int awayAlt) {
        int[] col = Worn.pick(Worn.get(id), homeClub, homeAlt, awayClub, awayAlt);
        return TilesBoard.choose(Worn.typesOf(id), col[0], col[1], col[2], col[3], "Home Club", "Away Club");
    }

    private static LineupsBar.Data lineups(TilesBoard.Kit[] kits) {
        LineupsBar.Data d = new LineupsBar.Data();
        d.home = LineupsBar.team("Home Club", "4-3-3", LineupsBarTest.rows(100), kits[0], null);
        d.away = LineupsBar.team("Away Club", "4-3-3", LineupsBarTest.rows(200), kits[1], null);
        return d;
    }
}
