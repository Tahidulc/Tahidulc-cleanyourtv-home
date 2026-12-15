package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.CoverSpots;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.Map;

/** The logo covers' "only during matches", shared as board.cover.matches: on one device on the other, and off again. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CoverMatchesSyncTest {
    private static SharedPreferences covers() {
        return RuntimeEnvironment.getApplication().getSharedPreferences(CoverSpots.FILE, Context.MODE_PRIVATE);
    }

    @After public void clear() {
        covers().edit().clear().commit();
    }

    @Test public void goesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse("off as it comes", CoverSpots.matchesOnly(c));
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertFalse("nothing said until it is set", said.containsKey(CoverSpots.SYNC_MATCHES));
        CoverSpots.setMatchesOnly(c, true);
        covers().edit().commit();
        said = SyncSettingsList.read(c);
        assertEquals("b", said.get(CoverSpots.SYNC_MATCHES).optString("t"));
        assertTrue(said.get(CoverSpots.SYNC_MATCHES).optBoolean("v", false));
        // The covers' places are not shared.
        CoverSpots.put(c, "harbour arena", new com.gathin.broadcast.CoverSpot(0.8f, 0.05f, 0.1f, 0.08f));
        for (String k : SyncSettingsList.read(c).keySet()) assertFalse(k, k.contains("spot"));
        covers().edit().clear().commit();
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", CoverSpots.SYNC_MATCHES).put("data", SyncSettingsList.data(true, "b"))));
        assertTrue(CoverSpots.matchesOnly(c));
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", CoverSpots.SYNC_MATCHES).put("data", SyncSettingsList.data(false, "b"))));
        assertFalse(CoverSpots.matchesOnly(c));
    }
}
