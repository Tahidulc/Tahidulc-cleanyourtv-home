package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.Bans;
import com.gathin.broadcast.Spotlight;
import com.gathin.broadcast.TwoLegs;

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
 * "Player spotlight", "Cards and bans" and "Aggregate bar" shared with the family's other devices as the board's other
 * switches are (board.spotlight, board.bans, board.aggregate, each on unless switched off).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchExtrasSyncTest {
    private static final String[][] SWITCHES = {{Spotlight.SYNC, Spotlight.KEY}, {Bans.SYNC, Bans.KEY}, {TwoLegs.SYNC, TwoLegs.KEY}};

    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void eachGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        for (String[] s : SWITCHES) {
            assertFalse(s[0], SyncSettingsList.read(c).containsKey(s[0]));
            board().edit().putBoolean(s[1], false).commit();
            Map<String, JSONObject> said = SyncSettingsList.read(c);
            assertFalse(s[0], said.get(s[0]).optBoolean("v", true));
            assertEquals("b", said.get(s[0]).optString("t"));
            board().edit().clear().commit();
            SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", s[0]).put("data", SyncSettingsList.data(false, "b"))));
            assertFalse(s[0], board().getBoolean(s[1], true));
            SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", s[0]).put("data", SyncSettingsList.data(true, "b"))));
            assertTrue(s[0], board().getBoolean(s[1], false));
            board().edit().clear().commit();
        }
    }
}
