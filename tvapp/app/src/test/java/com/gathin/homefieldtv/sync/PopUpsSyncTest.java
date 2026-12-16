package com.gathin.homefieldtv.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

/** The board's Notifications and where they pop up, shared with the family's other devices as board.style is (by name, as text). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PopUpsSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    private static JSONObject item(String key, Object v, String t) throws Exception {
        return new JSONObject().put("key", key).put("data", TvSettingsList.data(v, t));
    }

    @Test public void theThreeGoAndComeBackAsText() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        // Nothing set: nothing said, so another device's choice is not overwritten by a default.
        Map<String, JSONObject> none = TvSettingsList.read(c);
        assertFalse(none.containsKey(PopUps.SYNC_MODE) || none.containsKey(PopUps.SYNC_TOP) || none.containsKey(PopUps.SYNC_BOTTOM));
        board().edit().putString(PopUps.KEY_MODE, PopUps.SCREEN).putString(PopUps.KEY_TOP, PopUps.CORNER)
                .putString(PopUps.KEY_BOTTOM, PopUps.BANNER).commit();
        Map<String, JSONObject> said = TvSettingsList.read(c);
        assertEquals(PopUps.SCREEN, said.get(PopUps.SYNC_MODE).optString("v"));
        assertEquals("s", said.get(PopUps.SYNC_MODE).optString("t"));
        assertEquals(PopUps.CORNER, said.get(PopUps.SYNC_TOP).optString("v"));
        assertEquals(PopUps.BANNER, said.get(PopUps.SYNC_BOTTOM).optString("v"));

        board().edit().clear().commit();
        TvSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_MODE, PopUps.SCREEN, "s"), item(PopUps.SYNC_TOP, PopUps.UNDER, "s"),
                item(PopUps.SYNC_BOTTOM, PopUps.ABOVE, "s"), item("board.on", false, "b")));
        assertEquals(PopUps.SCREEN, board().getString(PopUps.KEY_MODE, null));
        assertEquals(PopUps.UNDER, board().getString(PopUps.KEY_TOP, null));
        assertEquals(PopUps.ABOVE, board().getString(PopUps.KEY_BOTTOM, null));
        assertFalse(board().getBoolean("on", true));
        // A value of the wrong type is left alone, as is a name this app does not have.
        TvSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_MODE, true, "b"), item("board.something", "x", "s")));
        assertEquals(PopUps.SCREEN, board().getString(PopUps.KEY_MODE, null));
        assertTrue(board().getAll().size() == 4);
    }

    @Test public void theNamesAreThePhonesAndTheKeysThePrefs() {
        assertEquals("board.notify", PopUps.SYNC_MODE);
        assertEquals("board.notify.top", PopUps.SYNC_TOP);
        assertEquals("board.notify.bottom", PopUps.SYNC_BOTTOM);
        assertEquals("board.notify.size", PopUps.SYNC_SIZE);
        int found = 0;
        for (String[] s : TvSettingsList.TV) {
            if (!s[0].startsWith("board.notify")) continue;
            found++;
            assertEquals("scoreboard", s[1]);
            assertEquals("s", s[3]);
        }
        assertEquals(5, found);
    }

    /** The pop-ups' size (the board's, 1.5x, 2x) goes and comes back as the places do; nothing until one is chosen. */
    @Test public void thePopUpSizeGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(TvSettingsList.read(c).containsKey(PopUps.SYNC_SIZE));
        board().edit().putString(PopUps.KEY_SIZE, PopUps.SIZE_TWICE).commit();
        assertEquals(PopUps.SIZE_TWICE, TvSettingsList.read(c).get(PopUps.SYNC_SIZE).optString("v"));
        board().edit().clear().commit();
        TvSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_SIZE, PopUps.SIZE_BOARD, "s")));
        assertEquals(PopUps.SIZE_BOARD, board().getString(PopUps.KEY_SIZE, null));
        board().edit().clear().commit();
    }

    /** The pop-up style picked (a pop-up look among them) goes and comes back by name; nothing until one is picked. */
    @Test public void thePopUpStylePickedGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        board().edit().putString("popup_style", "classic").commit();
        assertFalse("not picked: not said", TvSettingsList.read(c).containsKey(com.gathin.broadcast.PopLooks.SYNC));
        board().edit().putString(com.gathin.broadcast.PopLooks.KEY_PICK, "look_angled").commit();
        assertEquals("look_angled", TvSettingsList.read(c).get("board.popup").optString("v"));
        board().edit().clear().commit();
        TvSettingsList.write(c, Arrays.asList(item("board.popup", "look_glossy", "s")));
        assertEquals("look_glossy", board().getString(com.gathin.broadcast.PopLooks.KEY_PICK, null));
    }

    /** The pop-ups' look and the match card's switch go and come back as the other board settings do. */
    @Test public void theLookAndTheMatchCardAreSynced() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        board().edit().clear().commit();
        assertFalse(TvSettingsList.read(c).containsKey(PopUps.SYNC_LOOK));
        assertFalse(TvSettingsList.read(c).containsKey(com.gathin.broadcast.MatchCard.SYNC));
        board().edit().putString(PopUps.KEY_LOOK, PopUps.LOOK_BOARD).putBoolean(com.gathin.broadcast.MatchCard.KEY, false).commit();
        assertEquals(PopUps.LOOK_BOARD, TvSettingsList.read(c).get(PopUps.SYNC_LOOK).optString("v"));
        assertFalse(TvSettingsList.read(c).get(com.gathin.broadcast.MatchCard.SYNC).optBoolean("v", true));
        board().edit().clear().commit();
        TvSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_LOOK, PopUps.LOOK_BROADCAST, "s"), item(com.gathin.broadcast.MatchCard.SYNC, false, "b")));
        assertEquals(PopUps.LOOK_BROADCAST, board().getString(PopUps.KEY_LOOK, null));
        assertFalse(board().getBoolean(com.gathin.broadcast.MatchCard.KEY, true));
        assertEquals("board.notify.look", PopUps.SYNC_LOOK);
        assertEquals("board.matchcard", com.gathin.broadcast.MatchCard.SYNC);
    }

    /** The pop-up sound goes and comes back as the other board settings do. */
    @Test public void thePopUpSoundIsSynced() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        board().edit().clear().commit();
        assertFalse("the default: not said", TvSettingsList.read(c).containsKey(com.gathin.broadcast.Sfx.SYNC_POP));
        board().edit().putString(com.gathin.broadcast.Sfx.KEY_POP, com.gathin.broadcast.Sfx.POP_WHOOSH).commit();
        assertEquals("whoosh", TvSettingsList.read(c).get("board.pop.sound").optString("v"));
        board().edit().clear().commit();
        TvSettingsList.write(c, Arrays.asList(item("board.pop.sound", "matchday", "s")));
        assertEquals("matchday", board().getString("pop_sound", null));
        board().edit().clear().commit();
    }
}
