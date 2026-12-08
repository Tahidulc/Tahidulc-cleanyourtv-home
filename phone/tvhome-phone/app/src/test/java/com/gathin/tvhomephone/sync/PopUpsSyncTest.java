package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PopUps;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Map;

/** The board's Notifications and where they pop up pass between the family's devices by name, as text, as board.style does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PopUpsSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    private static JSONObject item(String key, Object v, String t) throws Exception {
        return new JSONObject().put("type", "setting").put("key", key).put("data", SyncSettingsList.data(v, t));
    }

    @Test public void theThreeGoAndComeBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, JSONObject> none = SyncSettingsList.read(c);
        assertFalse(none.containsKey(PopUps.SYNC_MODE) || none.containsKey(PopUps.SYNC_TOP) || none.containsKey(PopUps.SYNC_BOTTOM));
        board().edit().putString(PopUps.KEY_MODE, PopUps.SCREEN).putString(PopUps.KEY_TOP, PopUps.UNDER)
                .putString(PopUps.KEY_BOTTOM, PopUps.CORNER).commit();
        Map<String, JSONObject> mine = SyncSettingsList.read(c);
        assertEquals(PopUps.SCREEN, mine.get(PopUps.SYNC_MODE).getString("v"));
        assertEquals("s", mine.get(PopUps.SYNC_MODE).getString("t"));
        assertEquals(PopUps.UNDER, mine.get(PopUps.SYNC_TOP).getString("v"));
        assertEquals(PopUps.CORNER, mine.get(PopUps.SYNC_BOTTOM).getString("v"));
        clear();
        SyncSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_MODE, PopUps.SCREEN, "s"), item(PopUps.SYNC_TOP, PopUps.CORNER, "s"),
                item(PopUps.SYNC_BOTTOM, PopUps.BANNER, "s")));
        assertEquals(PopUps.SCREEN, board().getString(PopUps.KEY_MODE, null));
        assertEquals(PopUps.CORNER, board().getString(PopUps.KEY_TOP, null));
        assertEquals(PopUps.BANNER, board().getString(PopUps.KEY_BOTTOM, null));
        // The same names as Homefield TV's.
        assertEquals("board.notify", PopUps.SYNC_MODE);
        assertEquals("board.notify.top", PopUps.SYNC_TOP);
        assertEquals("board.notify.bottom", PopUps.SYNC_BOTTOM);
    }
}
