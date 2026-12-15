package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.ComingUp;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/** Coming up's pop-ups switch, shared as board.comingup: off on one device off on the other, and on again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void goesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertFalse("nothing said until it is set", said.containsKey(ComingUp.SYNC));
        board().edit().putBoolean(ComingUp.KEY, false).commit();
        said = SyncSettingsList.read(c);
        assertEquals("b", said.get(ComingUp.SYNC).optString("t"));
        assertFalse(said.get(ComingUp.SYNC).optBoolean("v", true));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.SYNC).put("data", SyncSettingsList.data(false, "b"))));
        assertFalse(board().getBoolean(ComingUp.KEY, true));
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.SYNC).put("data", SyncSettingsList.data(true, "b"))));
        assertTrue(board().getBoolean(ComingUp.KEY, false));
    }
}
