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
        assertEquals("board.notify.size", PopUps.SYNC_SIZE);
    }

    /** The pop-ups' size (the board's, 1.5x, 2x) goes and comes back as the places do; nothing until one is chosen. */
    @Test public void thePopUpSizeGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(SyncSettingsList.read(c).containsKey(PopUps.SYNC_SIZE));
        board().edit().putString(PopUps.KEY_SIZE, PopUps.SIZE_TWICE).commit();
        assertEquals(PopUps.SIZE_TWICE, SyncSettingsList.read(c).get(PopUps.SYNC_SIZE).getString("v"));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_SIZE, PopUps.SIZE_BOARD, "s")));
        assertEquals(PopUps.SIZE_BOARD, board().getString(PopUps.KEY_SIZE, null));
        board().edit().clear().commit();
    }

    /** The pop-up style picked (a pop-up look among them) goes and comes back by name, as Homefield TV's does. */
    @Test public void thePopUpStylePickedGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        SharedPreferences intro = c.getSharedPreferences("classic_intro", Context.MODE_PRIVATE);
        try {
            intro.edit().putString("popup_style", "classic").commit();
            assertFalse("not picked: not said", SyncSettingsList.read(c).containsKey(com.gathin.broadcast.PopLooks.SYNC));
            intro.edit().putString(com.gathin.broadcast.PopLooks.KEY_PICK, "look_mint").commit();
            assertEquals("look_mint", SyncSettingsList.read(c).get("board.popup").optString("v"));
            intro.edit().clear().commit();
            SyncSettingsList.write(c, Arrays.asList(item("board.popup", "look_purple", "s")));
            assertEquals("look_purple", intro.getString(com.gathin.broadcast.PopLooks.KEY_PICK, null));
        } finally {
            intro.edit().clear().commit();
        }
    }

    /** The pop-ups' look and the match card's switch go and come back as the other board settings do. */
    @Test public void theLookAndTheMatchCardGoAndComeBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        assertFalse(SyncSettingsList.read(c).containsKey(PopUps.SYNC_LOOK));
        board().edit().putString(PopUps.KEY_LOOK, PopUps.LOOK_BOARD).putBoolean(com.gathin.broadcast.MatchCard.KEY, false).commit();
        Map<String, JSONObject> mine = SyncSettingsList.read(c);
        assertEquals(PopUps.LOOK_BOARD, mine.get(PopUps.SYNC_LOOK).getString("v"));
        assertFalse(mine.get(com.gathin.broadcast.MatchCard.SYNC).getBoolean("v"));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Arrays.asList(item(PopUps.SYNC_LOOK, PopUps.LOOK_BROADCAST, "s"), item(com.gathin.broadcast.MatchCard.SYNC, false, "b")));
        assertEquals(PopUps.LOOK_BROADCAST, board().getString(PopUps.KEY_LOOK, null));
        assertFalse(board().getBoolean(com.gathin.broadcast.MatchCard.KEY, true));
    }

    /** The pop-up sound goes and comes back as the other board settings do, kept beside the swish's switch. */
    @Test public void thePopUpSoundGoesAndComesBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        SharedPreferences intro = c.getSharedPreferences("classic_intro", Context.MODE_PRIVATE);
        try {
            intro.edit().clear().commit();
            assertFalse("the default: not said", SyncSettingsList.read(c).containsKey(com.gathin.broadcast.Sfx.SYNC_POP));
            intro.edit().putString(com.gathin.broadcast.Sfx.KEY_POP, com.gathin.broadcast.Sfx.POP_WHOOSH).commit();
            assertEquals("whoosh", SyncSettingsList.read(c).get("board.pop.sound").getString("v"));
            intro.edit().clear().commit();
            SyncSettingsList.write(c, Arrays.asList(item("board.pop.sound", "matchday", "s")));
            assertEquals("matchday", intro.getString("pop_sound", null));
        } finally {
            intro.edit().clear().commit();
        }
    }
}
