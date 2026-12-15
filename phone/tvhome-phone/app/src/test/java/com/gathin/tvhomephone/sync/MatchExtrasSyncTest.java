package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.MyTeam;
import com.gathin.broadcast.ScoreTicker;
import com.gathin.broadcast.UpNextCard;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Map;

/** The score ticker, Up next and my team shared with the family's other devices (board.ticker, board.upnext, board.myteam). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchExtrasSyncTest {
    private static SharedPreferences board() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    @Test public void goAndComeBack() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Map<String, JSONObject> none = SyncSettingsList.read(c);
        assertFalse(none.containsKey(ScoreTicker.SYNC));
        assertFalse(none.containsKey(MyTeam.SYNC));
        String team = MyTeam.words("361", "Riverside", "e3263d");
        board().edit().putBoolean(ScoreTicker.KEY, true).putBoolean(UpNextCard.KEY, false).putString(MyTeam.KEY, team).commit();
        Map<String, JSONObject> said = SyncSettingsList.read(c);
        assertEquals(true, said.get(ScoreTicker.SYNC).get("v"));
        assertEquals("b", said.get(ScoreTicker.SYNC).optString("t"));
        assertEquals(false, said.get(UpNextCard.SYNC).get("v"));
        assertEquals(team, said.get(MyTeam.SYNC).optString("v"));
        assertEquals("s", said.get(MyTeam.SYNC).optString("t"));
        board().edit().clear().commit();
        SyncSettingsList.write(c, Arrays.asList(
                new JSONObject().put("key", ScoreTicker.SYNC).put("data", SyncSettingsList.data(true, "b")),
                new JSONObject().put("key", UpNextCard.SYNC).put("data", SyncSettingsList.data(false, "b")),
                new JSONObject().put("key", MyTeam.SYNC).put("data", SyncSettingsList.data(team, "s"))));
        assertTrue(board().getBoolean(ScoreTicker.KEY, false));
        assertFalse(board().getBoolean(UpNextCard.KEY, true));
        assertEquals(team, board().getString(MyTeam.KEY, ""));
    }
}
