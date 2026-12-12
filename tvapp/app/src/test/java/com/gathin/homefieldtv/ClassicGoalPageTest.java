package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.BroadcastData;
import com.gathin.homefieldtv.sports.Game;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A goal's pop-up in the classic style is the classic page (kickoff.html) made quick: routed there (my scoreboard's look
 * stays native), given the score before the goal, the side, the assist and lighter motion, and timed to hand its bar back
 * to the board in about 5.6 s rather than the kick-off's 8.3 s.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ClassicGoalPageTest {

    @Test public void routing() {
        assertEquals(BoardLayer.GOAL_CLASSIC_PAGE, BoardLayer.goalRoute("restart", "classic"));
        assertEquals(BoardLayer.GOAL_NATIVE, BoardLayer.goalRoute("restart", "strap"));
        // every pop-up look: its own page (looks.html)
        for (String l : com.gathin.broadcast.PopLooks.LOOKS) {
            assertEquals(l, BoardLayer.GOAL_LOOK_PAGE, BoardLayer.goalRoute("restart", "look_" + l));
            for (String k : new String[]{"kickoff", "second", "full"}) assertEquals(l, BoardLayer.GOAL_NONE, BoardLayer.goalRoute(k, "look_" + l));
        }
        for (String k : new String[]{"kickoff", "second", "full"}) {
            assertEquals(k, BoardLayer.GOAL_NONE, BoardLayer.goalRoute(k, "classic"));
            assertEquals(k, BoardLayer.GOAL_NONE, BoardLayer.goalRoute(k, "strap"));
        }
    }

    @Test public void theSideThatScored() {
        Game g = new Game();
        g.id = "g1";
        BoardLayer.GoalInfo gi = new BoardLayer.GoalInfo();
        gi.game = "g1";
        gi.side = 2;
        assertEquals(2, BoardLayer.goalSide(g, gi));
        gi.side = 0;
        assertEquals(0, BoardLayer.goalSide(g, gi));
        gi.side = 1;
        gi.game = "another";
        assertEquals("another game's goal", 0, BoardLayer.goalSide(g, gi));
        assertEquals(0, BoardLayer.goalSide(g, null));
    }

    @Test public void itsSettings() throws Exception {
        JSONObject o = new JSONObject().put("kind", "restart").put("score", new org.json.JSONArray("[2,1]"));
        BroadcastData.quickGoal(o, 1, GoalPop.before(new int[]{2, 1}, 1), " Alex Sample ", null, true);
        assertTrue(o.getBoolean("goal"));
        assertTrue(o.getBoolean("handback"));
        assertTrue(o.getBoolean("light"));
        assertEquals(1, o.getInt("side"));
        assertEquals("[1,1]", o.getJSONArray("prev").toString());
        assertEquals("Alex Sample", o.getString("assist"));
        assertFalse("no photo: the crest", o.has("photo"));
        // the side not known: no tick, the score after from the start
        JSONObject u = BroadcastData.quickGoal(new JSONObject().put("kind", "restart"), 0, null, "", null, false);
        assertFalse(u.has("side"));
        assertFalse(u.has("prev"));
        assertFalse(u.has("assist"));
        assertFalse(u.getBoolean("light"));
        // a photo goes as a data: URL
        android.graphics.Bitmap p = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
        JSONObject w = BroadcastData.quickGoal(new JSONObject(), 2, new int[]{0, 0}, "", p, false);
        assertTrue(w.getString("photo").startsWith("data:image/"));
    }

    private static String asset(String name) throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static float timeOf(String js, String name) {
        Matcher m = Pattern.compile("\\b" + name + ":\\s*([0-9.]+)").matcher(js);
        assertTrue(name + " in the page's timeline", m.find());
        return Float.parseFloat(m.group(1));
    }

    /** Its timeline: the old score up, then the tick, the scorer readable about three seconds, handed back by about 5.6 s. */
    @Test public void itsTiming() throws Exception {
        String js = asset("broadcast/kickoff.js"), host = asset("broadcast/kickoff-host.js");
        assertTrue("the page knows the quick goal", js.contains("function goalLayers(") && host.contains("tick: 0.04"));
        float boxIn = timeOf(js, "BOX1"), tickOut = timeOf(js, "TICK_OUT0"), tickIn1 = timeOf(js, "TICK_IN1");
        float words = timeOf(js, "WORDS1"), wordsBack = timeOf(js, "TAB_BACK0"), close = timeOf(js, "CLOSE");
        assertTrue("the old score is up before it ticks", boxIn < tickOut);
        assertTrue("the tick is quick", tickIn1 - tickOut <= 0.6f);
        assertTrue("the scorer is up after the tick", words > tickIn1);
        float readable = wordsBack - words;
        assertTrue("the scorer readable about 3 s (" + readable + ")", readable >= 2.8f && readable <= 3.4f);
        assertTrue("the trophy and the tab gone before the hand-back", timeOf(js, "TROPHY_BACK1") <= close && timeOf(js, "TAB_BACK1") <= close);
        float total = 0.04f + close + (GoalPop.MORPH1 - GoalPop.MORPH0);
        assertTrue("about 5.6 s in all (" + total + ")", total >= 5f && total <= 6f);
        assertTrue("quicker than the kick-off page's goal (8.3 s)", total < 8.3f - 2f);
        // lighter motion: shorter distances, no flash, as the native pop-up's
        assertEquals(GoalPop.LIGHT, timeOf(js, "LIGHT"), 1e-6f);
        assertTrue(js.contains("!light && ticks"));
    }

    /** The page's built assets are its sources put together (overlays/build.sh: scene-part.js and popup-part.js). */
    @Test public void builtFromItsSources() throws Exception {
        File src = null;
        for (String d : new String[]{"../../overlays/src", "../overlays/src", "overlays/src"}) {
            if (new File(d, "kickoff/popup-part.js").isFile()) src = new File(d);
        }
        if (src == null) return;   // run from elsewhere: nothing to compare
        String built = new String(Files.readAllBytes(new File(src, "kickoff/scene-part.js").toPath()), StandardCharsets.UTF_8)
                + new String(Files.readAllBytes(new File(src, "kickoff/popup-part.js").toPath()), StandardCharsets.UTF_8);
        assertEquals("kickoff.js as built", built, asset("broadcast/kickoff.js"));
        assertEquals("kickoff-host.js as built",
                new String(Files.readAllBytes(new File(src, "host/kickoff-host.js").toPath()), StandardCharsets.UTF_8),
                asset("broadcast/kickoff-host.js"));
    }
}
