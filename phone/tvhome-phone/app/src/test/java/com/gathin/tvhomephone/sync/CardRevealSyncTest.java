package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.FixturePosters;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/** "Card reveal" (the fixture poster or the classic card) shared with the family's other devices as the board's other choices are (board.card_reveal, as text). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CardRevealSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void goesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(SyncSettingsList.read(c).containsKey(FixturePosters.SYNC));
        board().edit().putString(FixturePosters.KEY, FixturePosters.CLASSIC).commit();
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertEquals(FixturePosters.CLASSIC, said.get(FixturePosters.SYNC).optString("v"));
        assertEquals("s", said.get(FixturePosters.SYNC).optString("t"));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Collections.singletonList(
                new JSONObject().put("key", FixturePosters.SYNC).put("data", SyncSettingsList.data(FixturePosters.POSTER, "s"))));
        assertEquals(FixturePosters.POSTER, board().getString(FixturePosters.KEY, null));
    }
}
