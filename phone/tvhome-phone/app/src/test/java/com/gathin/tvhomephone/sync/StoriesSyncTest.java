package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.Stories;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/** The story cards' switches (a goal's card, the live table, the full-time summary) shared as board.story.*, each a switch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StoriesSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void eachGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        String[][] pairs = {{Stories.SYNC_REPLAY, Stories.KEY_REPLAY}, {Stories.SYNC_TABLE, Stories.KEY_TABLE}, {Stories.SYNC_FT, Stories.KEY_FT}};
        for (String[] p : pairs) {
            board().edit().putBoolean(p[1], false).commit();
            Map<String, JSONObject> said = SyncSettingsList.read(c);
            assertEquals(p[0], "b", said.get(p[0]).optString("t"));
            assertFalse(p[0], said.get(p[0]).optBoolean("v", true));
            board().edit().clear().commit();
            SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", p[0]).put("data", SyncSettingsList.data(false, "b"))));
            assertFalse(p[0], board().getBoolean(p[1], true));
            SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", p[0]).put("data", SyncSettingsList.data(true, "b"))));
            assertTrue(p[0], board().getBoolean(p[1], false));
        }
    }
}
