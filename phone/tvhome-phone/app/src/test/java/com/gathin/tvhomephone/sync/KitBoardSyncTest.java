package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;

/** The kit boards' looks pass between the family's devices by name (board.style), as every other look does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class KitBoardSyncTest {
    @Test public void eachKitBoardIsTakenInAndPassedOn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        for (String look : new String[]{"TILES_V2", "STACK_CARD", "BROADCAST_BAR", "TEAM_CAPSULE", "SKY_STACK", "SKY_RIBBON"}) {
            JSONObject item = new JSONObject().put("type", "setting").put("key", "board.style").put("data", SyncSettingsList.data(look, "s"));
            SyncSettingsList.write(c, Collections.singletonList(item));
            assertEquals(look, c.getSharedPreferences("score_overlay", Context.MODE_PRIVATE).getString("style", ""));
            JSONObject mine = SyncSettingsList.read(c).get("board.style");
            assertEquals(look, mine.getString("v"));
            assertEquals("s", mine.getString("t"));
        }
    }
}
