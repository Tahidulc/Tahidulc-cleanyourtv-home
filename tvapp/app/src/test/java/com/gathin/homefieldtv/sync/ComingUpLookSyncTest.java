package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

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

/**
 * Coming up's look, shared as board.comingup_look: the posters until chosen, the phone's compact look coming to the TV
 * and the posters again after it, and anything not known read as the posters.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpLookSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    /** The look as the TV reads it (BoardPrefs.comingUpLook). */
    private static String look() {
        return ComingUp.look(board().getString(ComingUp.LOOK_KEY, null));
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void thePosterUntilCompactComesFromThePhone() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertEquals(ComingUp.POSTER, look());
        Map<String, JSONObject> said = TvSettingsList.read(c);
        assertFalse("nothing said until it is set", said.containsKey(ComingUp.LOOK_SYNC));
        TvSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.LOOK_SYNC)
                .put("data", TvSettingsList.data(ComingUp.COMPACT, "s"))));
        assertEquals(ComingUp.COMPACT, board().getString(ComingUp.LOOK_KEY, ""));
        assertEquals(ComingUp.COMPACT, look());
        said = TvSettingsList.read(c);
        assertEquals("s", said.get(ComingUp.LOOK_SYNC).optString("t"));
        assertEquals(ComingUp.COMPACT, said.get(ComingUp.LOOK_SYNC).optString("v"));
        TvSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.LOOK_SYNC)
                .put("data", TvSettingsList.data(ComingUp.POSTER, "s"))));
        assertEquals(ComingUp.POSTER, look());
        board().edit().putString(ComingUp.LOOK_KEY, "something else").commit();
        assertEquals(ComingUp.POSTER, look());
    }
}
