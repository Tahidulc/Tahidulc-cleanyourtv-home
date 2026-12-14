package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.FamilyPicks;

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
 * Family predictions in Homefield TV's sync: the picks and results kept and sent on as the family's other items are, a pick
 * made after its kick-off never taken in, this TV's own result standing, and the "Family predictions" switch shared.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PredictionsSyncTest {
    private static final long KO = 1_800_000_000_000L;

    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
        SyncItems.clear(RuntimeEnvironment.getApplication());
    }

    @Test public void theSwitchGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(TvSettingsList.read(c).containsKey(FamilyPicks.SYNC));
        board().edit().putBoolean(FamilyPicks.KEY, false).commit();
        Map<String, JSONObject> said = TvSettingsList.read(c);
        assertFalse(said.get(FamilyPicks.SYNC).optBoolean("v", true));
        assertEquals("b", said.get(FamilyPicks.SYNC).optString("t"));
        TvSettingsList.write(c, Collections.singletonList(
                new JSONObject().put("key", FamilyPicks.SYNC).put("data", TvSettingsList.data(true, "b"))));
        assertTrue(board().getBoolean(FamilyPicks.KEY, false));
    }

    @Test public void keptAndSentOnWithTheTvsOwnResultStanding() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        JSONObject pick = SyncItems.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", "@sam"),
                FamilyPicks.pick("9001", "@sam", "Sam", 2, 0, KO - 60_000L, KO, "Riverside", "Harbourside"), KO - 60_000L, false, "Pixel 8");
        JSONObject late = SyncItems.item(FamilyPicks.TYPE, FamilyPicks.pickKey("9001", "@ava"),
                FamilyPicks.pick("9001", "@ava", "Ava", 0, 2, KO + 1, KO, "Riverside", "Harbourside"), KO + 1, false, "Pixel 8");
        assertTrue(SyncItems.merge(c, new JSONArray().put(pick).put(late)));
        assertEquals(1, SyncItems.items(c, FamilyPicks.TYPE).size());
        // this TV's result, then another TV's later one: this one's stands; a phone's never comes in
        SyncItems.put(c, FamilyPicks.TYPE, FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 2, 1, KO, "", ""));
        JSONObject other = SyncItems.item(FamilyPicks.TYPE, FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 3, 3, KO, "", ""),
                System.currentTimeMillis() + 10_000L, false, "Homefield TV (Kitchen)");
        assertFalse(SyncItems.merge(c, new JSONArray().put(other)));
        assertEquals(2, SyncItems.get(c, FamilyPicks.TYPE, FamilyPicks.resultKey("9001")).optInt("h"));
        // what goes to the launcher: this TV's result (the pick came from it, and is not sent back)
        JSONArray out = SyncItems.changedSince(c, 0);
        int predict = 0;
        for (int i = 0; i < out.length(); i++) if (FamilyPicks.TYPE.equals(out.getJSONObject(i).optString("type"))) predict++;
        assertEquals(1, predict);
    }
}
