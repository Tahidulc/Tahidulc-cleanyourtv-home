package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.Predictions;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/**
 * Family predictions on the phone: a pick only before the kick-off, sent with the next sync; the family's picks as they
 * come (last writer wins per profile and game, never one made after its kick-off); a result only from a TV; and the
 * "Family predictions" switch shared with the TVs (board.predict).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PredictionsSyncTest {
    private static final long KO = 1_800_000_000_000L;

    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
        RuntimeEnvironment.getApplication().getSharedPreferences("sync_store", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "9001";
        g.homeName = "Riverside";
        g.awayName = "Harbourside";
        g.kickoff = KO;
        g.state = Game.PRE;
        return g;
    }

    @Test public void theSwitchGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(Predictions.on(c));
        assertFalse(SyncSettingsList.read(c).containsKey(FamilyPicks.SYNC));
        Predictions.setOn(c, false);
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertFalse(said.get(FamilyPicks.SYNC).optBoolean("v", true));
        SyncSettingsList.write(c, Collections.singletonList(
                new JSONObject().put("key", FamilyPicks.SYNC).put("data", SyncSettingsList.data(true, "b"))));
        assertTrue(Predictions.on(c));
    }

    @Test public void aPickBeforeKickOffGoesWithTheNextSync() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertTrue(Predictions.save(c, game(), "@sam", "Sam", 2, 1, KO - 60_000L));
        assertFalse(Predictions.save(c, game(), "@sam", "Sam", 5, 0, KO));
        FamilyPicks.Pick p = Predictions.book(c).of("9001", "@sam");
        assertEquals(2, p.h);
        assertEquals("Sam", p.name);
        JSONArray out = SyncStore.changedSince(c, 0);
        assertEquals(1, out.length());
        assertEquals(FamilyPicks.TYPE, out.getJSONObject(0).optString("type"));
        assertEquals("p:9001|@sam", out.getJSONObject(0).optString("key"));
        assertEquals(1, Predictions.picksIn(c, "9001"));
    }

    @Test public void theFamilysPicksAndTheTvsResultsComeIn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        JSONObject dad = SyncStore.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", ""),
                FamilyPicks.pick("9001", "", "Dad", 2, 1, KO - 100, KO, "", ""), now, false, "Homefield TV");
        JSONObject late = SyncStore.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", "@mum"),
                FamilyPicks.pick("9001", "@mum", "Mum", 1, 1, KO + 100, KO, "", ""), now, false, "Homefield TV");
        JSONObject older = SyncStore.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", ""),
                FamilyPicks.pick("9001", "", "Dad", 0, 0, KO - 200, KO, "", ""), now - 5_000L, false, "Pixel");
        SyncStore.merge(c, new JSONArray().put(dad).put(late));
        SyncStore.merge(c, new JSONArray().put(older));
        FamilyPicks.Book b = Predictions.book(c);
        assertEquals(2, b.of("9001", "").h);
        assertNull(b.of("9001", "@mum"));
        // a result only from a TV
        JSONObject bogus = SyncStore.item(FamilyPicks.TYPE, FamilyPicks.resultKey("9001"), new JSONObject().put("g", "9001").put("h", 9).put("a", 0),
                now, false, "Pixel");
        SyncStore.merge(c, new JSONArray().put(bogus));
        assertNull(Predictions.book(c).results.get("9001"));
        JSONObject tv = SyncStore.item(FamilyPicks.TYPE, FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 2, 1, KO, "", ""),
                now, false, "Homefield TV");
        SyncStore.merge(c, new JSONArray().put(tv));
        assertEquals(1, Predictions.book(c).results.get("9001")[1]);
    }
}
