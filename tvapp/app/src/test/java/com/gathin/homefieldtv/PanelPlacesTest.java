package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import com.gathin.broadcast.FullTime;
import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.Stories;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The big panels that used to sit in the middle or at one fixed corner (the goal's replay card, the live table, the
 * full-time summary card, the full-time table and stats): at the family's pop-up place now, and a little smaller.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PanelPlacesTest {
    private static final Rect BOARD = new Rect(56, 40, 386, 132);

    @Test public void theStoryCardsAreAFifthSmallerAndGoWhereThePopUpsGo() {
        int[] ft = Stories.size(Stories.FT, 1080);
        int[] small = BoardStories.smaller(ft);
        assertEquals(Math.round(ft[0] * 0.8f), small[0]);
        assertEquals(Math.round(ft[1] * 0.8f), small[1]);
        // the summary card used to be in the middle; at the family's place now (bottom left here), clear of the board
        int[] at = BoardStories.where(PopUps.BOTTOM_LEFT, true, 1920, 1080, BOARD, small[0], small[1]);
        assertArrayEquals(PopUps.at(PopUps.BOTTOM_LEFT, 1920, 1080, BOARD.left, BOARD.top, BOARD.width(), BOARD.height(), small[0], small[1]), at);
        assertTrue(at[0] < 200);
        assertTrue(at[1] + small[1] > 900);
        for (String place : new String[]{PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_RIGHT, PopUps.LOWER_THIRD, PopUps.UNDER, PopUps.CORNER}) {
            int[] p = BoardStories.where(place, true, 1920, 1080, BOARD, small[0], small[1]);
            assertTrue(place, p[0] >= 0 && p[1] >= 0 && p[0] + small[0] <= 1920 && p[1] + small[1] <= 1080);
            assertFalse(place, PopUps.overlaps(p[0], p[1], small[0], small[1], BOARD.left, BOARD.top, BOARD.width(), BOARD.height()));
        }
        // without a place (the phone's cards, the tests' hosts): their own places, as before
        assertArrayEquals(Stories.at(true, 1920, 1080, BOARD.left, BOARD.top, BOARD.width(), BOARD.height(), 400, 200),
                BoardStories.where(null, true, 1920, 1080, BOARD, 400, 200));
    }

    @Test public void theFullTimeBoxFollowsThePlaceOnTheStage() throws Exception {
        JSONObject cfg = new JSONObject().put("boxRows", 7).put("table", new JSONArray().put(1).put(2).put(3).put(4).put(5));
        assertEquals(76 + 22 + 7 * 31 + 10 + 16, FullTime.boxHeight(cfg));
        FullTime.box(cfg, null, 1920, 1080, 56, 40, 330, 92);
        assertFalse(cfg.has("box"));
        FullTime.box(cfg, PopUps.TOP_RIGHT, 1920, 1080, 56, 40, 330, 92);
        JSONObject b = cfg.getJSONObject("box");
        int w = Math.round(FullTime.BOX_W * FullTime.BOX_SCALE), h = Math.round(FullTime.boxHeight(cfg) * FullTime.BOX_SCALE);
        assertTrue(b.getInt("x") + w <= 1920 && b.getInt("x") + w > 1700);
        assertTrue(b.getInt("y") < 200);
        assertEquals(FullTime.BOX_SCALE, (float) b.getDouble("s"), 0.001f);
        // a 4K screen: the same place on the stage (the page scales the stage to fit)
        JSONObject big = new JSONObject().put("boxRows", 7);
        FullTime.box(big, PopUps.LOWER_THIRD, 3840, 2160, 112, 80, 660, 184);
        assertEquals(960, big.getJSONObject("box").getInt("x") + w / 2, 2);
        assertTrue(big.getJSONObject("box").getInt("y") + h <= 1080);
        assertTrue(FullTime.BOX_SCALE < 1f);
    }

    /** With PREVIEW_OUT: the full-time page's settings at two places, for a browser to draw (ft-bottom_left.json...). */
    @Test public void fullTimeSettingsForThePreviews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        for (String place : new String[]{PopUps.BOTTOM_LEFT, PopUps.LOWER_THIRD, PopUps.TOP_RIGHT}) {
            JSONObject cfg = com.gathin.broadcast.TrySamples.fullTime(com.gathin.broadcast.TrySamples.PAIRINGS[0], "eng.1", "Premier League", 2, 1, "", 96);
            FullTime.box(cfg, place, 1920, 1080, BOARD.left, BOARD.top, BOARD.width(), BOARD.height());
            cfg.put("freeze", 5000);
            java.nio.file.Files.write(new java.io.File(dir, "ft-" + place + ".json").toPath(), cfg.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }
}
