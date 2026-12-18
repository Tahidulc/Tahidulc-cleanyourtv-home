package com.gathin.tvhomephone.sync;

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

/** Coming up's look, shared as board.comingup_look: said once chosen on the phone (a string), and taken in when it comes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpLookSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void theLookIsSaidAndTakenIn() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertFalse("nothing said until it is chosen", said.containsKey(ComingUp.LOOK_SYNC));
        assertEquals("the collage until another look is chosen", ComingUp.COLLAGE,
                com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        com.gathin.tvhomephone.sports.ComingUpPhone.setLook(c, ComingUp.COMPACT);
        said = SyncSettingsList.read(c);
        assertEquals("s", said.get(ComingUp.LOOK_SYNC).optString("t"));
        assertEquals(ComingUp.COMPACT, said.get(ComingUp.LOOK_SYNC).optString("v"));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.LOOK_SYNC)
                .put("data", SyncSettingsList.data(ComingUp.COMPACT, "s"))));
        assertEquals(ComingUp.COMPACT, com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        com.gathin.tvhomephone.sports.ComingUpPhone.setLook(c, ComingUp.POSTER);
        assertEquals(ComingUp.POSTER, com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        com.gathin.broadcast.ComingUpPhotos.setOn(false);
    }
}
