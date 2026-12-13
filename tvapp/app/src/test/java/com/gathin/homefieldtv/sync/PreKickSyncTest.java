package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PreKick;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/** "Before kick-off" shared with the family's other devices as the board's other choices are (board.prekick, as text). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PreKickSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void goesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(TvSettingsList.read(c).containsKey(PreKick.SYNC));
        board().edit().putString(PreKick.KEY, PreKick.TIME).commit();
        Map<String, JSONObject> said = TvSettingsList.read(c);
        assertEquals(PreKick.TIME, said.get(PreKick.SYNC).optString("v"));
        assertEquals("s", said.get(PreKick.SYNC).optString("t"));
        board().edit().clear().commit();
        TvSettingsList.write(c, Collections.singletonList(
                new JSONObject().put("key", PreKick.SYNC).put("data", TvSettingsList.data(PreKick.COUNTDOWN, "s"))));
        assertEquals(PreKick.COUNTDOWN, board().getString(PreKick.KEY, null));
    }
}
