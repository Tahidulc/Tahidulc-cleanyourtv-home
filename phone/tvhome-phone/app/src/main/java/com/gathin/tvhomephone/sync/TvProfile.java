package com.gathin.tvhomephone.sync;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.tvhomephone.SyncStore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Which of the TVs' profiles this phone follows (Settings, Sync, TV profile; SYNC.md). Homefield TV keeps favourites,
 * recent channels and Continue watching per profile: the TV's own profile is the family's items as before, another one's
 * carry its tag ("list@sam", "@sam/mv:dune"). This phone shares one profile's: as it comes the TV's own (tag ""), so
 * nothing changes until a profile is chosen. Its own favourites, recents and Continue watching are kept per profile too
 * (key), so choosing another never mixes one person's into another's.
 */
public final class TvProfile {
    private TvProfile() {}

    /** The setting the TVs name their profiles in ("tag\tname" a line, the TV's own first). */
    public static final String SETTING = "profiles.tv";
    private static final String PREFS = "tv_profile", TAG = "tag";

    /** One of the TVs' profiles: its tag ("" for the TV's own) and name. */
    public static final class Choice {
        public final String tag, name;

        Choice(String tag, String name) {
            this.tag = tag;
            this.name = name;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The profile followed: its tag ("" for the TV's own). */
    public static String tag(Context c) {
        return prefs(c).getString(TAG, "");
    }

    /** A store's key for the profile followed ("fav", "fav@sam"): the seam the phone's own stores read and write through. */
    public static String key(Context c, String base) {
        return keyFor(tag(c), base);
    }

    /** Pure: a store's key for a tag. */
    public static String keyFor(String tag, String base) {
        return tag == null || tag.isEmpty() ? base : base + tag;
    }

    /** Another profile followed: at the next sync this phone takes in that profile's before it sends anything of its own. */
    public static void set(Context c, String tag) {
        String t = tag == null ? "" : tag;
        if (t.equals(tag(c))) return;
        prefs(c).edit().putString(TAG, t).apply();
        LiveSync.profileChanged(c);
    }

    /** The TVs' profiles as the last sync brought them (the TV's own first; just it before any sync). */
    public static List<Choice> choices(Context c) {
        JSONObject d = SyncStore.get(c, LiveSync.SETTING, SETTING);
        return parse(d == null ? "" : d.optString("v"));
    }

    /** Pure: the setting's lines as choices; the TV's own is always there, first. */
    static List<Choice> parse(String lines) {
        List<Choice> out = new ArrayList<>();
        for (String line : (lines == null ? "" : lines).split("\n")) {
            int tab = line.indexOf('\t');
            if (tab < 0) continue;
            String tag = line.substring(0, tab), name = line.substring(tab + 1).trim();
            if (!tag.isEmpty() && (!tag.startsWith("@") || tag.length() > 40)) continue;
            boolean seen = false;
            for (Choice o : out) seen |= o.tag.equals(tag);
            if (seen) continue;
            if (tag.isEmpty()) out.add(0, new Choice("", name.isEmpty() ? "The TV's own" : name));
            else out.add(new Choice(tag, name.isEmpty() ? tag.substring(1) : name));
        }
        if (out.isEmpty() || !out.get(0).tag.isEmpty()) out.add(0, new Choice("", "The TV's own"));
        return out;
    }

    /** The name of the profile followed ("" when the TVs haven't named it yet). */
    public static String name(Context c) {
        String t = tag(c);
        for (Choice ch : choices(c)) if (ch.tag.equals(t)) return ch.name;
        return t.isEmpty() ? "The TV's own" : t.substring(1);
    }
}
