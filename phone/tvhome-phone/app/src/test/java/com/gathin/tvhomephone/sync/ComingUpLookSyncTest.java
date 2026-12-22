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
        assertEquals("the Studio sofa until another look is chosen", ComingUp.DEFAULT,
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

    @Test public void aPhoneOnTheCollageSaysTheSofaOnceThenWhatIsChosen() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        // the collage, the old default, saved before the sofa came (a phone updated from an older build: no move made yet;
        // this test's own app start made it with nothing saved): the sofa is what the phone says to the TVs
        board().edit().putString(ComingUp.LOOK_KEY, ComingUp.COLLAGE).remove(ComingUp.SOFA_MOVED_KEY).commit();
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertEquals(ComingUp.DEFAULT, said.get(ComingUp.LOOK_SYNC).optString("v"));
        assertEquals(ComingUp.DEFAULT, com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        // the collage chosen again (here or from a TV) stays
        SyncSettingsList.write(c, Collections.singletonList(new JSONObject().put("key", ComingUp.LOOK_SYNC)
                .put("data", SyncSettingsList.data(ComingUp.COLLAGE, "s"))));
        assertEquals(ComingUp.COLLAGE, com.gathin.tvhomephone.sports.ComingUpPhone.look(c));
        assertEquals(ComingUp.COLLAGE, SyncSettingsList.read(c).get(ComingUp.LOOK_SYNC).optString("v"));
        com.gathin.broadcast.ComingUpPhotos.setOn(false);
    }

    @Test public void thePosterArtworksAddressIsSaidToTheTvs() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(SyncSettingsList.read(c).containsKey(com.gathin.broadcast.PosterArt.SYNC));
        board().edit().putString(com.gathin.broadcast.PosterArt.KEY, "https://art.example.org/posters_manifest.json").commit();
        JSONObject said = SyncSettingsList.read(c).get(com.gathin.broadcast.PosterArt.SYNC);
        assertEquals("s", said.optString("t"));
        assertEquals("https://art.example.org/posters_manifest.json", said.optString("v"));
        assertEquals("https://art.example.org/posters_manifest.json", com.gathin.broadcast.PosterArt.url(c));
    }
}
