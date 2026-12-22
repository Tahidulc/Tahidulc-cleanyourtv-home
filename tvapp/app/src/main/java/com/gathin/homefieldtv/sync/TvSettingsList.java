package com.gathin.homefieldtv.sync;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings Homefield TV shares with the phones and tablets (phone/tvhome-phone/SYNC.md, "setting" items), by the
 * names every app knows them by, with the preferences file and key this app keeps each under. Only those every device
 * has; what belongs to this TV (its theme, buffer, decoder, screen) stays here. A new poster shape shows the next time
 * Homefield TV opens. An item's data is {"v": value, "t": "b"} (a switch) or {"v": value, "t": "s"} (a choice: where the
 * scoreboard's notifications show, PopUps).
 */
final class TvSettingsList {
    private TvSettingsList() {}

    /** {name, preferences file, key, type}. */
    static final String[][] TV = {
            {"posters.landscape", "look", "posters_wide", "b"},
            {"board.on", "scoreboard", "on", "b"},
            {"board.lineups", "scoreboard", "lineups", "b"},
            {com.gathin.broadcast.PreKick.SYNC, "scoreboard", com.gathin.broadcast.PreKick.KEY, "s"},
            {com.gathin.broadcast.FixturePosters.SYNC, "scoreboard", com.gathin.broadcast.FixturePosters.KEY, "s"},
            {com.gathin.broadcast.Spotlight.SYNC, "scoreboard", com.gathin.broadcast.Spotlight.KEY, "b"},
            {com.gathin.broadcast.Bans.SYNC, "scoreboard", com.gathin.broadcast.Bans.KEY, "b"},
            {com.gathin.broadcast.TwoLegs.SYNC, "scoreboard", com.gathin.broadcast.TwoLegs.KEY, "b"},
            {com.gathin.broadcast.ScoreTicker.SYNC, "scoreboard", com.gathin.broadcast.ScoreTicker.KEY, "b"},
            {com.gathin.broadcast.UpNextCard.SYNC, "scoreboard", com.gathin.broadcast.UpNextCard.KEY, "b"},
            {com.gathin.broadcast.MyTeam.SYNC, "scoreboard", com.gathin.broadcast.MyTeam.KEY, "s"},
            // Notifications: out of the board or up on the screen, and where (a board at the top, at the bottom).
            {com.gathin.broadcast.PopUps.SYNC_MODE, "scoreboard", com.gathin.broadcast.PopUps.KEY_MODE, "s"},
            {com.gathin.broadcast.PopUps.SYNC_TOP, "scoreboard", com.gathin.broadcast.PopUps.KEY_TOP, "s"},
            {com.gathin.broadcast.PopUps.SYNC_BOTTOM, "scoreboard", com.gathin.broadcast.PopUps.KEY_BOTTOM, "s"},
            // and how big a pop-up on screen is (the board's size, 1.5x, 2x)
            {com.gathin.broadcast.PopUps.SYNC_SIZE, "scoreboard", com.gathin.broadcast.PopUps.KEY_SIZE, "s"},
            // and their look on screen (the broadcast pop-ups, the default, or the board's own style)
            {com.gathin.broadcast.PopUps.SYNC_LOOK, "scoreboard", com.gathin.broadcast.PopUps.KEY_LOOK, "s"},
            // The match card before kick-off, at half time and at full time (MatchCard), on unless off.
            {com.gathin.broadcast.MatchCard.SYNC, "scoreboard", com.gathin.broadcast.MatchCard.KEY, "b"},
            // The pop-up sound as a pop-out comes in and goes out (Sfx.POP_SOUNDS: mixed, the default, rush, matchday or whoosh).
            {com.gathin.broadcast.Sfx.SYNC_POP, "scoreboard", com.gathin.broadcast.Sfx.KEY_POP, "s"},
            // The moments' pop-up style picked (the strap, classic, a pop-up look or off): PopLooks.
            {com.gathin.broadcast.PopLooks.SYNC, "scoreboard", com.gathin.broadcast.PopLooks.KEY_PICK, "s"},
            // The stats' quick line after a card or a substitution (SideStats.AFTER), on unless switched off.
            {"board.stat.after", "scoreboard", "stat_" + com.gathin.broadcast.SideStats.AFTER, "b"},
            // Family predictions (FamilyPicks), on unless switched off.
            {com.gathin.broadcast.FamilyPicks.SYNC, "scoreboard", com.gathin.broadcast.FamilyPicks.KEY, "b"},
            // The story cards: a goal's How it happened, the live table, the full-time summary (Stories), on unless off.
            {com.gathin.broadcast.Stories.SYNC_REPLAY, "scoreboard", com.gathin.broadcast.Stories.KEY_REPLAY, "b"},
            {com.gathin.broadcast.Stories.SYNC_TABLE, "scoreboard", com.gathin.broadcast.Stories.KEY_TABLE, "b"},
            {com.gathin.broadcast.Stories.SYNC_FT, "scoreboard", com.gathin.broadcast.Stories.KEY_FT, "b"},
            // Coming up's pop-ups: the games on the family's channels before and after a match (ComingUp), on unless off.
            {com.gathin.broadcast.ComingUp.SYNC, "scoreboard", com.gathin.broadcast.ComingUp.KEY, "b"},
            // and their look: the Studio sofa (the default), another of the matchday posters' looks or Auto (PosterLooks), the
            // compact panels with the crests, the posters with the players' photos or the collage.
            {com.gathin.broadcast.ComingUp.LOOK_SYNC, "scoreboard", com.gathin.broadcast.ComingUp.LOOK_KEY, "s"},
            // The matchday posters' artwork (PosterArt): its manifest's address, typed on the phone ("" for none).
            {com.gathin.broadcast.PosterArt.SYNC, "scoreboard", com.gathin.broadcast.PosterArt.KEY, "s"},
            // Broadcast mode: the ad breaks around a match filled (the intro, highlights, the stats), on unless off. Its finer
            // switches (Break intros, Look ahead for breaks, Highlights in breaks, Stats in breaks) stay this TV's own.
            {"board.broadcast", "scoreboard", "broadcast", "b"},
            // The logo covers only during matches (CoverSpots; the covers' places stay each device's own), off unless on.
            {com.gathin.broadcast.CoverSpots.SYNC_MATCHES, com.gathin.broadcast.CoverSpots.FILE, com.gathin.broadcast.CoverSpots.MATCHES, "b"},
    };

    private static SharedPreferences prefs(Context c, String file) {
        return c.getApplicationContext().getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    /** Pure: a setting's value as an item's data. */
    static JSONObject data(Object v, String type) {
        JSONObject d = new JSONObject();
        try {
            d.put("v", v).put("t", type);
        } catch (JSONException ignored) {
            // plain values
        }
        return d;
    }

    /** The shared settings set on this TV, as items' data by name. */
    static Map<String, JSONObject> read(Context c) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        for (String[] s : TV) {
            Object v = prefs(c, s[1]).getAll().get(s[2]);
            if ("b".equals(s[3]) ? v instanceof Boolean : v instanceof String) out.put(s[0], data(v, s[3]));
        }
        return out;
    }

    /** Settings from another device written here (those this app has; any other left alone). */
    static void write(Context c, List<JSONObject> items) {
        for (JSONObject it : items) {
            if (it.optBoolean("deleted")) continue;
            JSONObject d = it.optJSONObject("data");
            if (d == null || !d.has("v")) continue;
            for (String[] s : TV) {
                if (!s[0].equals(it.optString("key")) || !s[3].equals(d.optString("t"))) continue;
                SharedPreferences p = prefs(c, s[1]);
                if ("s".equals(s[3])) {
                    String v = d.optString("v");
                    if (!v.equals(p.getAll().get(s[2]))) p.edit().putString(s[2], v).apply();
                    continue;
                }
                boolean v = d.optBoolean("v");
                if (!Boolean.valueOf(v).equals(p.getAll().get(s[2]))) p.edit().putBoolean(s[2], v).apply();
            }
        }
    }
}
