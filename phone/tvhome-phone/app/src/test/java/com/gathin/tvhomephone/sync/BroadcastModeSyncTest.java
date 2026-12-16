package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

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
 * Homefield TV's Broadcast mode (board.broadcast): the phone switches nothing of its own with it, but keeps it as it comes
 * and passes it on, so every TV of the family has it as the last one switched it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BroadcastModeSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void keptAndPassedOn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse("nothing said until a TV switches it", SyncSettingsList.read(c).containsKey("board.broadcast"));
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", "board.broadcast")
                .put("data", SyncSettingsList.data(false, "b"))));
        assertFalse(board().getBoolean("broadcast", true));
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertEquals("b", said.get("board.broadcast").optString("t"));
        assertFalse(said.get("board.broadcast").optBoolean("v", true));
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", "board.broadcast")
                .put("data", SyncSettingsList.data(true, "b"))));
        assertTrue(board().getBoolean("broadcast", false));
        // a value of the wrong type is left alone
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", "board.broadcast")
                .put("data", SyncSettingsList.data("off", "s"))));
        assertTrue(board().getBoolean("broadcast", false));
    }
}
