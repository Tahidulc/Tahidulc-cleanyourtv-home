package com.gathin.tvhomephone.sports;

import android.content.Context;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.sync.TvProfile;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Family predictions on the phone (FamilyPicks): the picks and the TVs' results kept in the phone's sync store
 * (SyncStore, type "predict"), so a pick made here reaches the TVs at the next sync, and the results the TVs wrote at full
 * time come back. Who picks is one of the TVs' profiles (TvProfile.choices: the TV's own and the others by name); the
 * phone never writes a result. "Family predictions" in the scoreboard's settings switches it on and off (synced).
 */
public final class Predictions {
    private Predictions() {}

    private static final String PREFS = "score_overlay";

    public static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(FamilyPicks.KEY, true);
    }

    public static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(FamilyPicks.KEY, on).apply();
        com.gathin.tvhomephone.sync.SyncStartup.soon();
    }

    /** Every pick and result kept here. */
    public static FamilyPicks.Book book(Context c) {
        Map<String, JSONObject> live = new LinkedHashMap<>();
        for (JSONObject it : SyncStore.items(c, FamilyPicks.TYPE)) {
            if (!it.optBoolean("deleted")) live.put(it.optString("key"), it.optJSONObject("data"));
        }
        return FamilyPicks.Book.of(live);
    }

    /** Who can pick: the TVs' profiles (the TV's own first). */
    public static List<TvProfile.Choice> who(Context c) {
        return TvProfile.choices(c);
    }

    /** A pick for one profile (tag, name), before kick-off only: false when it is too late. */
    public static boolean save(Context c, Game g, String tag, String name, int h, int a, long now) {
        if (g == null || g.id == null || !FamilyPicks.open(g.kickoff, now) || g.state != Game.PRE) return false;
        SyncStore.put(c, FamilyPicks.TYPE, FamilyPicks.pickKey(g.id, tag),
                FamilyPicks.pick(g.id, tag, name, h, a, now, g.kickoff, g.homeName, g.awayName));
        return true;
    }

    /** How many of the family have picked a game ("" when none or switched off): a game card's line. */
    public static int picksIn(Context c, String gameId) {
        return book(c).forGame(gameId).size();
    }
}
