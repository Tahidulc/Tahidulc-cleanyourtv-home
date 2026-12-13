package com.gathin.homefieldtv.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who is watching: up to MAX profiles on this TV, each with a name, a colour and an avatar (its name's first letter, or
 * one of a few drawn icons), one of them in use. What each one watches is its own: the favourite channels, the recent
 * channels and the last one, History, Continue watching (the resume points) and My list. Everything else (the
 * playlists, the player, the scoreboard, the look) is the TV's, as before.
 *
 * <p>The first profile (DEFAULT, id 0) is the TV as it was before profiles: its things are kept under the very keys
 * they always were, so nothing is moved or changed for a TV that has only it. Another profile's are kept beside them in
 * the same preferences files, each key with the profile's prefix ("p3.favourites"): the stores ask for their keys
 * through key(), the one seam, and backups (which copy those files whole) carry every profile's.
 *
 * <p>A profile can be a Kids profile (prefs.Kids: only the approved channels, films and series; the PIN to leave it or
 * open Settings). The default profile can't be one, nor be deleted.
 */
public final class Profiles {
    private Profiles() {}

    static final String PREFS = "profiles";
    private static final String LIST = "list", ACTIVE = "active", ASK = "ask", NEXT = "next";
    /** The most profiles a TV keeps. */
    public static final int MAX = 5;
    /** The TV's own profile, as it was before profiles. */
    public static final int DEFAULT = 0;
    /** The preferences files whose keys are kept per profile (through key()): channels' picks, History, resume, My list. */
    public static final String[] FILES = {"live_tv", "history", "resume", "my_list"};

    /** The avatars: the name's first letter, or a drawn icon. */
    public static final String LETTER = "", KITE = "kite", STAR = "star", HEART = "heart", ROCKET = "rocket";
    public static final String[] ICONS = {LETTER, KITE, STAR, HEART, ROCKET};
    public static final String[] ICON_NAMES = {"First letter", "Kite", "Star", "Heart", "Rocket"};
    /** The colours: each a gradient, top left to bottom right. */
    public static final String[] COLOUR_NAMES = {"Amber", "Teal", "Purple", "Mint", "Rose", "Blue"};
    public static final int[][] COLOURS = {{0xFFFFC266, 0xFFFF8F3D}, {0xFF46B0A8, 0xFF2F6F9A}, {0xFF8C6CE0, 0xFF6233C4},
            {0xFF5CC08A, 0xFF2A9DB0}, {0xFFF0647E, 0xFFC13A7A}, {0xFF5A9BF5, 0xFF3155C9}};

    /** One profile. */
    public static final class Profile {
        public final int id;
        public final String name, icon;
        public final int colour;
        public final boolean kids;

        public Profile(int id, String name, int colour, String icon, boolean kids) {
            this.id = id;
            this.name = name == null || name.trim().isEmpty() ? (id == DEFAULT ? "Family" : "Profile") : name.trim();
            this.colour = Math.floorMod(colour, COLOURS.length);
            this.icon = icon == null ? LETTER : icon;
            this.kids = kids && id != DEFAULT;
        }

        /** What its avatar shows: the icon's name, or (LETTER) its name's first letter in capitals. */
        public String letter() {
            int cp = name.codePointAt(0);
            return new String(Character.toChars(cp)).toUpperCase(Locale.getDefault());
        }

        Profile with(String name, int colour, String icon, boolean kids) {
            return new Profile(id, name, colour, icon, kids);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put("id", id).put("name", name).put("colour", colour).put("icon", icon).put("kids", kids);
        }
    }

    private static volatile List<Profile> list;
    private static volatile int active = -1;
    private static volatile Boolean ask;
    private static final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The preferences, to write to: noted, so a later read never skips them before they reach the disk. */
    private static SharedPreferences writing(Context c) {
        inMemory = true;
        return prefs(c);
    }

    /** Told (on the thread that switched) when the profile in use changes. */
    public static void listen(Runnable r) {
        if (!listeners.contains(r)) listeners.add(r);
    }

    /** Read again on next use (a backup restored, the tests). */
    public static synchronized void forget() {
        list = null;
        active = -1;
        ask = null;
    }

    private static synchronized void load(Context c) {
        if (list != null && active >= 0 && ask != null) return;
        long t0 = System.nanoTime();
        if (!kept(c)) {
            // Never more than the one profile (most TVs): nothing to read, the TV's own in use, Who's watching? never asked.
            list = Collections.singletonList(new Profile(DEFAULT, null, 0, LETTER, false));
            active = DEFAULT;
            ask = true;
            com.gathin.homefieldtv.engine.Perf.ms("profiles.load", (System.nanoTime() - t0) / 1_000_000L, "none kept");
            return;
        }
        SharedPreferences p = prefs(c);
        List<Profile> l = parse(p.getString(LIST, ""));
        list = Collections.unmodifiableList(l);
        int a = p.getInt(ACTIVE, DEFAULT);
        active = find(l, a) == null ? DEFAULT : a;
        ask = p.getBoolean(ASK, true);
        com.gathin.homefieldtv.engine.Perf.ms("profiles.load", (System.nanoTime() - t0) / 1_000_000L, "n=" + l.size());
    }

    /**
     * Whether anything was ever kept for profiles (its preferences' file is there): a look at the file's name only, so a
     * TV with the one profile reads and parses nothing at start. Read anyway when it can't be told.
     */
    private static boolean kept(Context c) {
        try {
            java.io.File dir = new java.io.File(c.getApplicationInfo().dataDir, "shared_prefs");
            return !dir.isDirectory() || new java.io.File(dir, PREFS + ".xml").exists() || inMemory;
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Set once this process has written to the profiles' preferences (a write may not be on disk yet). */
    private static volatile boolean inMemory;

    // ---- the seam ---------------------------------------------------------------------------------------------------

    /**
     * The key a store keeps one of its things under for the profile in use: base itself for the default profile (as it
     * always was), else the profile's prefix and base ("p3.favourites").
     */
    public static String key(Context c, String base) {
        return keyFor(activeId(c), base);
    }

    /** Pure: the key for a profile's base key. */
    public static String keyFor(int id, String base) {
        return id == DEFAULT ? base : prefix(id) + base;
    }

    /** Pure: a profile's prefix ("p3."): every key kept for it starts with it. */
    static String prefix(int id) {
        return "p" + id + ".";
    }

    // ---- the profiles -----------------------------------------------------------------------------------------------

    /** Every profile, the default one first (read-only). */
    public static List<Profile> all(Context c) {
        List<Profile> l = list;
        if (l == null) {
            load(c);
            l = list;
        }
        return l;
    }

    public static Profile get(Context c, int id) {
        return find(all(c), id);
    }

    /** The profile in use. */
    public static Profile active(Context c) {
        Profile p = get(c, activeId(c));
        return p != null ? p : all(c).get(0);
    }

    public static int activeId(Context c) {
        int a = active;
        if (a < 0) {
            load(c);
            a = active;
        }
        return a;
    }

    /** Whether the profile in use is a Kids profile. */
    public static boolean kids(Context c) {
        return active(c).kids;
    }

    /** Whether any profile is a Kids profile (the parents' PIN then stays: it is the way out). */
    public static boolean hasKids(Context c) {
        for (Profile p : all(c)) if (p.kids) return true;
        return false;
    }

    /** Whether more than one profile is kept. */
    public static boolean several(Context c) {
        return all(c).size() > 1;
    }

    /** Settings › Profiles › Ask who's watching at start (on as it comes; off: the last profile always). */
    public static boolean asks(Context c) {
        Boolean b = ask;
        if (b == null) {
            load(c);
            b = ask;
        }
        return b;
    }

    public static synchronized void setAsks(Context c, boolean on) {
        writing(c).edit().putBoolean(ASK, on).apply();
        ask = on;
    }

    /** Pure: whether Who's watching? opens as the app starts: several profiles, the setting on, and not from Kids (PIN to leave). */
    public static boolean asksAtStart(int profiles, boolean asks, boolean kidsInUse) {
        return profiles > 1 && asks && !kidsInUse;
    }

    /** A new profile, or null when there are MAX already. Not put in use. */
    public static synchronized Profile add(Context c, String name, int colour, String icon, boolean kids) {
        List<Profile> l = new ArrayList<>(all(c));
        if (l.size() >= MAX) return null;
        SharedPreferences p = prefs(c);
        int id = Math.max(p.getInt(NEXT, 1), 1);
        for (Profile o : l) id = Math.max(id, o.id + 1);
        Profile made = new Profile(id, name, colour, icon, kids);
        l.add(made);
        save(c, l, id + 1);
        return made;
    }

    /** A profile's name, colour, avatar and whether it is a Kids profile changed. */
    public static synchronized void edit(Context c, int id, String name, int colour, String icon, boolean kids) {
        List<Profile> l = new ArrayList<>(all(c));
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id != id) continue;
            boolean wasKids = l.get(i).kids;
            l.set(i, l.get(i).with(name, colour, icon, kids));
            save(c, l, -1);
            // The lists the screens show follow a Kids profile in use being made one, or not.
            if (id == activeId(c) && wasKids != l.get(i).kids) Shown.changed();
            return;
        }
    }

    /**
     * A profile taken away with everything kept for it (its favourites, History, resume points, My list, what its Kids
     * profile allows). Never the default one; the one in use gives way to the default one.
     */
    public static synchronized boolean delete(Context c, int id) {
        if (id == DEFAULT) return false;
        List<Profile> l = new ArrayList<>(all(c));
        boolean gone = false;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id == id) {
                l.remove(i);
                gone = true;
            }
        }
        if (!gone) return false;
        String pre = prefix(id);
        for (String f : FILES) {
            SharedPreferences p = c.getApplicationContext().getSharedPreferences(f, Context.MODE_PRIVATE);
            SharedPreferences.Editor e = p.edit();
            for (String k : p.getAll().keySet()) if (k.startsWith(pre)) e.remove(k);
            e.apply();
        }
        SharedPreferences.Editor e = writing(c).edit();
        for (String k : prefs(c).getAll().keySet()) if (k.startsWith(Kids.prefixOf(id))) e.remove(k);
        e.apply();
        save(c, l, -1);
        if (activeId(c) == id) use(c, DEFAULT);
        return true;
    }

    /** A profile put in use (kept for the next start); the lists made again, the listeners told. */
    public static void use(Context c, int id) {
        synchronized (Profiles.class) {
            if (get(c, id) == null) return;
            if (activeId(c) == id) return;
            writing(c).edit().putInt(ACTIVE, id).apply();
            active = id;
        }
        // A Kids profile: what the PIN opened is locked again, and the lists show only what it allows.
        if (get(c, id).kids) Parental.relock();
        Shown.changed();
        for (Runnable r : listeners) r.run();
    }

    private static void save(Context c, List<Profile> l, int next) {
        SharedPreferences.Editor e = writing(c).edit().putString(LIST, join(l));
        if (next > 0) e.putInt(NEXT, next);
        e.apply();
        list = Collections.unmodifiableList(l);
    }

    // ---- pure -------------------------------------------------------------------------------------------------------

    private static Profile find(List<Profile> l, int id) {
        for (Profile p : l) if (p.id == id) return p;
        return null;
    }

    /** Pure: the profiles as kept; the default one first, made when none is kept (a TV from before profiles). */
    static List<Profile> parse(String raw) {
        List<Profile> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length() && out.size() < MAX; i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o == null || find(out, o.optInt("id", -1)) != null || o.optInt("id", -1) < 0) continue;
                    out.add(new Profile(o.optInt("id"), o.optString("name"), o.optInt("colour"), o.optString("icon"), o.optBoolean("kids")));
                }
            } catch (JSONException ignored) {
                // none readable: the default one below
            }
        }
        Profile d = find(out, DEFAULT);
        if (d == null) {
            if (out.size() >= MAX) out.remove(out.size() - 1);
            d = new Profile(DEFAULT, "", 0, LETTER, false);
        } else {
            out.remove(d);
        }
        out.add(0, d);
        return out;
    }

    static String join(List<Profile> l) {
        JSONArray a = new JSONArray();
        try {
            for (Profile p : l) a.put(p.json());
        } catch (JSONException ignored) {
            // what was made so far
        }
        return a.toString();
    }

    /**
     * Pure: a profile's name as the family's sync keeps its things apart ("" for the default profile: the family's own
     * lists as before; "@sam" for Sam's), so the same name on another TV, or a phone that picks it, shares them.
     */
    public static String syncTag(Profile p) {
        if (p == null || p.id == DEFAULT) return "";
        StringBuilder b = new StringBuilder("@");
        for (char ch : p.name.toLowerCase(Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(ch)) b.append(ch);
        return b.length() == 1 ? "@p" + p.id : b.toString();
    }

    /** The keys kept for one profile in a store's file (tests). */
    static int keysOf(Context c, String file, int id) {
        int n = 0;
        Map<String, ?> all = c.getApplicationContext().getSharedPreferences(file, Context.MODE_PRIVATE).getAll();
        for (String k : all.keySet()) if (id == DEFAULT ? !k.matches("p\\d+\\..*") : k.startsWith(prefix(id))) n++;
        return n;
    }
}
