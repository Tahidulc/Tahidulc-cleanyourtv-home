package com.gathin.homefieldtv.sync;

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
 * Broadcast mode, shared as board.broadcast: said once switched, taken in when it comes from the family's other devices;
 * its finer switches (break intros, look-ahead, highlights and stats in breaks) stay this TV's own.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BroadcastModeSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void saidAndTakenIn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, JSONObject> said = TvSettingsList.read(c);
        assertFalse("nothing said until it is switched", said.containsKey("board.broadcast"));
        board().edit().putBoolean("broadcast", false).commit();
        said = TvSettingsList.read(c);
        assertEquals("b", said.get("board.broadcast").optString("t"));
        assertFalse(said.get("board.broadcast").optBoolean("v", true));
        // the finer switches are not shared: nothing more is said with them switched
        java.util.Set<String> keys = new java.util.HashSet<>(said.keySet());
        board().edit().putBoolean("break_clips", false).putBoolean("break_stats", false).putBoolean("break_intros", false)
                .putBoolean("look_ahead", false).commit();
        assertEquals(keys, TvSettingsList.read(c).keySet());
        board().edit().clear().commit();
        TvSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", "board.broadcast")
                .put("data", TvSettingsList.data(false, "b"))));
        assertFalse(board().getBoolean("broadcast", true));
        TvSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", "board.broadcast")
                .put("data", TvSettingsList.data(true, "b"))));
        assertTrue(board().getBoolean("broadcast", false));
    }
}
