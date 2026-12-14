package com.gathin.homefieldtv;

import android.content.Context;

import com.gathin.broadcast.FamilyPicks;
import com.gathin.homefieldtv.prefs.Profiles;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sync.SyncItems;
import com.gathin.homefieldtv.sync.TvSync;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Family predictions on Homefield TV (FamilyPicks): the picks and results kept in this app's sync store (SyncItems, type
 * "predict"), so they go to the phones and the other TVs with everything else the family shares, and nowhere else. This
 * TV writes a game's result as its board showed full time (the TV is the one source of results); a pick is one of this
 * TV's profiles' (Profiles, by its sync tag), made here before the real kick-off. "Family predictions" in the scoreboard's
 * menu switches it all on and off (on unless off; synced as board.predict).
 */
final class PicksStore {
    private PicksStore() {}

    private static final String PREFS = "scoreboard";

    static boolean on(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(FamilyPicks.KEY, true);
    }

    static void setOn(Context c, boolean on) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(FamilyPicks.KEY, on).apply();
        TvSync.changed();
    }

    /** Every pick and result kept here (off the main thread when it can be: it reads the sync store). */
    static FamilyPicks.Book book(Context c) {
        Map<String, JSONObject> live = new LinkedHashMap<>();
        for (JSONObject it : SyncItems.items(c, FamilyPicks.TYPE)) {
            if (!it.optBoolean("deleted")) live.put(it.optString("key"), it.optJSONObject("data"));
        }
        return FamilyPicks.Book.of(live);
    }

    /** The profile's sync tag ("" for the TV's own). */
    static String tag(Profiles.Profile p) {
        return Profiles.syncTag(p);
    }

    /** A pick for the profile in use, before the kick-off only: false when it is too late (or there is no game). */
    static boolean pick(Context c, Game g, Profiles.Profile p, int h, int a, long now) {
        if (g == null || p == null || g.id == null || !FamilyPicks.open(g.kickoff, now) || g.state != Game.PRE) return false;
        SyncItems.put(c, FamilyPicks.TYPE, FamilyPicks.pickKey(g.id, tag(p)),
                FamilyPicks.pick(g.id, tag(p), p.name, h, a, now, g.kickoff, name(g, true), name(g, false)));
        TvSync.changed();
        return true;
    }

    /**
     * Full time as the board showed it: the result kept for the game when anyone picked it (this TV's word on it from now,
     * whatever another device says). True when it was written.
     */
    static boolean result(Context c, FamilyPicks.Book b, Game g, int h, int a) {
        if (g == null || g.id == null || b.forGame(g.id).isEmpty()) return false;
        int[] had = b.results.get(g.id);
        if (had != null && had[0] == h && had[1] == a) return false;
        SyncItems.put(c, FamilyPicks.TYPE, FamilyPicks.resultKey(g.id), FamilyPicks.result(g.id, h, a, g.kickoff, name(g, true), name(g, false)));
        b.results.put(g.id, new int[]{h, a});
        b.resultKo.put(g.id, g.kickoff);
        TvSync.changed();
        return true;
    }

    /** A side's name as the family says it ("Riverside"). */
    static String name(Game g, boolean home) {
        String n = home ? g.homeName : g.awayName;
        if (n == null || n.isEmpty()) n = home ? g.home : g.away;
        return n == null ? "" : n;
    }

    /** The facts' line before kick-off ("3 family picks in · make yours on the phone"), or null when switched off. */
    static com.gathin.broadcast.PreFacts.Fact fact(Context c, Game g) {
        if (g == null || g.id == null || !on(c)) return null;
        List<FamilyPicks.Pick> picks = book(c).forGame(g.id);
        return new com.gathin.broadcast.PreFacts.Fact("picks", com.gathin.broadcast.PreFacts.STAR, FamilyPicks.factLine(picks.size()));
    }
}
