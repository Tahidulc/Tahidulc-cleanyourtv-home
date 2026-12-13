package com.gathin.homefieldtv.sync;

import android.content.Context;

import com.gathin.homefieldtv.engine.Resume;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Where a Continue watching card was last watched, when that was on another of the family's devices: the sync's resume
 * item for it (SYNC.md: "resume", by the title's name made plain) names the device that changed it last ("from"). A
 * point this TV took in unchanged from that item ("at" the same) was last watched there: "From phone" (a phone or a
 * tablet), or "From TV" (Homefield TV on another TV). Nothing is said for one watched here, or with no item. Only the
 * device's kind is shown, never its name.
 */
public final class Origins {
    private Origins() {}

    public static final String PHONE = "From phone", TV = "From TV";

    /** The card's mark for a point ("" for none): one look in the sync's store, nothing read from the network. */
    public static String of(Context c, Resume.Point p) {
        if (p == null || p.name.isEmpty()) return "";
        try {
            String raw = SyncItems.raw(c, TvLiveSync.RESUME, SyncKeys.resume(TvLiveSync.isSeries(p.title), p.name));
            return raw == null ? "" : label(new JSONObject(raw), p.at, SyncItems.device());
        } catch (JSONException | RuntimeException e) {
            return "";
        }
    }

    /** Pure: the mark a sync item gives a point watched at at, on the device me ("" for none). */
    public static String label(JSONObject item, long at, String me) {
        if (item == null || item.optBoolean("deleted")) return "";
        String from = item.optString("from");
        if (from.isEmpty() || from.equals(me)) return "";
        JSONObject d = item.optJSONObject("data");
        if (d == null || d.optLong("at") != at || at <= 0) return "";
        return from.startsWith("Homefield TV") ? TV : PHONE;
    }
}
