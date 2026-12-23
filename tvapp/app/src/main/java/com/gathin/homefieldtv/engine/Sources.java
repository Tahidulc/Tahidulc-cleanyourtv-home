package com.gathin.homefieldtv.engine;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import com.gathin.broadcast.PlaylistOrder;
import com.gathin.broadcast.PlaylistStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The family's playlists, one or several: each an M3U playlist or an Xtream Codes login (Source) with a name, listed
 * in the order the family put them in (the order added, until one is moved: reorder; they are still read and put
 * together in the order added, asAdded). Live TV, Movies and TV shows use all of them together, a channel or film in
 * more than one of them shown once with the others as its backups, or just the one chosen (in Live TV's playlist chip
 * or Settings). What each provider says of its account is kept here too: when it runs out, its status, its
 * connections. The first playlist (the one set up before there could be several) keeps its channels' keys as they
 * were, so its favourites and hidden channels stay; the others' keys start with their id. Kept on this TV only, never
 * sent anywhere.
 */
public final class Sources {
    private Sources() {}

    /** All the playlists together (the active choice). */
    public static final String ALL = "";
    private static final String PREFS = "live_sources";

    /** One playlist: its id ("p0", "p1"…), its name, and the source. */
    public static final class Entry {
        public final String id, name;
        public final Source source;
        /**
         * The names the family's other devices knew it by before its address or username was changed (its earlier sync
         * keys, the newest last): sent with it, so each of them changes the playlist it has rather than taking a new one.
         */
        public final List<String> was;

        public Entry(String id, String name, Source source) {
            this(id, name, source, null);
        }

        public Entry(String id, String name, Source source, List<String> was) {
            this.id = id;
            this.name = name == null || name.trim().isEmpty() ? Source.host(source.type.equals(Source.M3U) ? source.m3uUrl : source.server) : name.trim();
            this.source = source;
            this.was = was == null || was.isEmpty() ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<>(was));
        }

        /** What its channels' keys start with: nothing for the first playlist, "p1:" and so on for the rest. */
        public String prefix() {
            return "p0".equals(id) ? "" : id + ":";
        }
    }

    /** What a provider says of an account: when it runs out (0 unknown, -1 never), its status, its connections. */
    public static final class Info {
        public final long expires, checkedAt;
        public final String status;
        public final int maxConnections, activeConnections;

        Info(long expires, String status, int maxConnections, int activeConnections, long checkedAt) {
            this.expires = expires;
            this.status = status == null ? "" : status;
            this.maxConnections = maxConnections;
            this.activeConnections = activeConnections;
            this.checkedAt = checkedAt;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Every playlist, in the order the family lists them; the one set up before (Source's own) moved in as the first. */
    /** The list as last read, and the saved words it was read from (the screens ask often: read again only when changed). */
    private static String readFrom;
    private static List<Entry> read;

    public static synchronized List<Entry> list(Context c) {
        SharedPreferences p = prefs(c);
        String raw = p.getString("list", null);
        if (raw == null) return new ArrayList<>();
        if (raw.equals(readFrom) && read != null) return new ArrayList<>(read);
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Source s = new Source(o.optString("type"), o.optString("m3u"), o.optString("guide"), o.optString("server"),
                        o.optString("user"), o.optString("pass"));
                if (s.usable()) out.add(new Entry(o.optString("id"), o.optString("name"), s, strings(o.optJSONArray("was"))));
            }
        } catch (JSONException ignored) {
            // none readable
        }
        readFrom = raw;
        read = new ArrayList<>(out);
        return out;
    }

    private static void save(Context c, List<Entry> list) {
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list) {
                JSONObject o = new JSONObject().put("id", e.id).put("name", e.name).put("type", e.source.type).put("m3u", e.source.m3uUrl)
                        .put("guide", e.source.guideUrl).put("server", e.source.server).put("user", e.source.user)
                        .put("pass", e.source.pass);
                if (!e.was.isEmpty()) o.put("was", new JSONArray(e.was));
                a.put(o);
            }
        } catch (JSONException ignored) {
            // not saved
        }
        prefs(c).edit().putString("list", a.toString()).apply();
    }

    public static Entry get(Context c, String id) {
        for (Entry e : list(c)) if (e.id.equals(id)) return e;
        return null;
    }

    /**
     * A playlist added (a new id) or changed (the same id). Changed, it is the same playlist as before, in the same
     * place: its channels keep their keys (they are the playlist's id and the channel's own id or name, never its
     * address or login), so its favourites, hidden channels, order, history, reminders and recordings stay with it.
     */
    public static synchronized Entry put(Context c, String id, String name, Source s) {
        return put(c, id, name, s, null);
    }

    /** At most this many earlier names are kept for a playlist (the newest). */
    static final int WAS_MAX = 6;

    /**
     * As put; was: the earlier names the family's other devices sent with it (sync), or null to keep the ones it has,
     * with the one it had until now when this changes its address or username.
     */
    public static synchronized Entry put(Context c, String id, String name, Source s, List<String> was) {
        List<Entry> all = list(c);
        if (id == null || id.isEmpty()) id = nextId(all);
        Entry old = null;
        for (Entry e : all) if (e.id.equals(id)) old = e;
        boolean another = old != null && !syncKey(old.source).equals(syncKey(s));
        List<String> names = new ArrayList<>(was != null ? was : old != null ? old.was : Collections.<String>emptyList());
        if (another && was == null) names.add(syncKey(old.source));
        Entry e = new Entry(id, name, s, earlier(names, syncKey(s)));
        boolean replaced = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(id)) {
                all.set(i, e);
                replaced = true;
            }
        }
        if (!replaced) all.add(e);
        save(c, all);
        if (another) {
            // Another account now: what the old one's provider said of it (its date, its connections) is not this one's.
            prefs(c).edit().remove("info." + id).apply();
            // The order the family arranged names it by its key: by its new one from now on.
            List<String> order = arranged(c);
            int at = order == null ? -1 : order.indexOf(syncKey(old.source));
            if (at >= 0) {
                order.set(at, syncKey(s));
                setArranged(c, order);
            }
        }
        // The family's other devices get it at the next sync, ten seconds on (sync.TvSync).
        com.gathin.homefieldtv.sync.TvSync.changed();
        return e;
    }

    private static String nextId(List<Entry> all) {
        int n = 0;
        for (Entry e : all) {
            try {
                n = Math.max(n, Integer.parseInt(e.id.substring(1)) + 1);
            } catch (RuntimeException ignored) {
                // another kind of id
            }
        }
        return "p" + n;
    }

    public static synchronized void remove(Context c, String id) {
        List<Entry> all = list(c);
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).id.equals(id)) all.remove(i);
        save(c, all);
        prefs(c).edit().remove("info." + id).apply();
        PlaylistStatus.forget(c, id);
        Catalog.forget(c, id);
        if (id.equals(active(c))) setActive(c, ALL);
        com.gathin.homefieldtv.sync.TvSync.changed();
    }

    public static synchronized void clear(Context c) {
        prefs(c).edit().clear().putString("list", "[]").apply();
        PlaylistStatus.clear(c);
    }

    // ---- their order -------------------------------------------------------------------------------------------------

    /** Pure: a playlist's name among the family's devices (its sync key: its kind, address and username, never its password). */
    public static String syncKey(Source s) {
        return com.gathin.homefieldtv.sync.SyncKeys.playlist(s.type, s.m3uUrl, s.server, s.user);
    }

    /** Pure: earlier names tidied: each once, the newest last, never the name it has now, at most WAS_MAX. */
    public static List<String> earlier(List<String> names, String now) {
        List<String> out = new ArrayList<>();
        for (String n : names) {
            if (n == null || n.isEmpty() || n.equals(now)) continue;
            out.remove(n);
            out.add(n);
        }
        while (out.size() > WAS_MAX) out.remove(0);
        return out;
    }

    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    /**
     * Pure: the playlists in the order they were added (their ids' numbers), however the family lists them: the order
     * they are read and put together in, so moving one changes no channel's number or backup and nothing has to be
     * read or made again (PlaylistOrder). The very list given when it already is.
     */
    public static List<Entry> asAdded(List<Entry> list) {
        if (list.size() < 2) return list;
        List<String> ids = new ArrayList<>(list.size());
        for (Entry e : list) ids.add(e.id);
        int[] at = PlaylistOrder.added(ids);
        boolean same = true;
        for (int i = 0; i < at.length; i++) same &= at[i] == i;
        if (same) return list;
        List<Entry> out = new ArrayList<>(list.size());
        for (int i : at) out.add(list.get(i));
        return out;
    }

    /**
     * The family put the playlists in this order (every id, each once; anything else changes nothing): how they are
     * listed from now on, here and (at the next sync) on the family's other devices. False when nothing changed.
     */
    public static synchronized boolean reorder(Context c, List<String> ids) {
        if (!arrange(c, ids)) return false;
        List<String> keys = new ArrayList<>();
        for (Entry e : list(c)) keys.add(syncKey(e.source));
        setArranged(c, keys);
        com.gathin.homefieldtv.sync.TvSync.changed();
        return true;
    }

    /** As reorder, for an order that came from the family's other devices (nothing to send back). */
    public static synchronized boolean arrange(Context c, List<String> ids) {
        List<Entry> all = list(c);
        List<String> have = new ArrayList<>(all.size());
        for (Entry e : all) have.add(e.id);
        if (ids == null || have.equals(ids) || !PlaylistOrder.same(have, ids)) return false;
        List<Entry> out = new ArrayList<>(all.size());
        for (String id : ids) for (Entry e : all) if (e.id.equals(id)) out.add(e);
        save(c, out);
        return true;
    }

    /**
     * The order as last arranged by hand here or taken from the family (the playlists' sync keys): what this device
     * sends as the family's order. Null until either has happened: adding or removing a playlist arranges nothing.
     */
    public static List<String> arranged(Context c) {
        String raw = prefs(c).getString("arranged", null);
        if (raw == null) return null;
        try {
            return strings(new JSONArray(raw));
        } catch (JSONException e) {
            return null;
        }
    }

    public static void setArranged(Context c, List<String> keys) {
        prefs(c).edit().putString("arranged", new JSONArray(keys).toString()).apply();
    }

    /** The choice: ALL (every playlist together) or one playlist's id. */
    public static String active(Context c) {
        return prefs(c).getString("active", ALL);
    }

    public static void setActive(Context c, String id) {
        prefs(c).edit().putString("active", id == null ? ALL : id).apply();
    }

    /** The playlists in use now: the one chosen, or all of them (all when the chosen one has gone). */
    public static List<Entry> inUse(Context c) {
        List<Entry> all = list(c);
        String a = active(c);
        if (!a.isEmpty()) for (Entry e : all) if (e.id.equals(a)) return Collections.singletonList(e);
        return all;
    }

    // ---- Show in Homefield (each playlist's switch) -------------------------------------------------------------------

    /**
     * The playlists the family switched off (Settings › Playlists › a playlist › Show in Homefield): kept and read as
     * the others are (so switching one back on is at once), but out of the guide, the channel lists, Search, Movies, TV
     * Shows, Home, Recently watched, channel up and down and the launcher's cards. Kept on this TV.
     */
    public static Set<String> hidden(Context c) {
        return new java.util.HashSet<>(prefs(c).getStringSet("hidden", Collections.<String>emptySet()));
    }

    public static boolean shown(Context c, String id) {
        return id == null || !hidden(c).contains(id);
    }

    /** A playlist shown or hidden. False (nothing changed) when hiding it would hide every playlist in use. */
    public static synchronized boolean setShown(Context c, String id, boolean on) {
        Set<String> h = hidden(c);
        if (on) {
            h.remove(id);
        } else {
            int left = 0;
            for (Entry e : inUse(c)) if (!e.id.equals(id) && !h.contains(e.id)) left++;
            if (left == 0) return false;
            h.add(id);
        }
        prefs(c).edit().putStringSet("hidden", h).apply();
        return true;
    }

    /** Pure: the playlists to show out of those in use: all but the hidden ones (all of them, if every one is hidden). */
    public static List<Entry> visible(List<Entry> in, Set<String> hidden) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : in) if (!hidden.contains(e.id)) out.add(e);
        return out.isEmpty() ? new ArrayList<>(in) : out;
    }

    /** The playlists in use and shown: what the screens show (inUse is what is read). */
    public static List<Entry> visible(Context c) {
        return visible(inUse(c), hidden(c));
    }

    /** A fingerprint of the playlists in use, for the cached channels to know they belong to them. */
    public static String fingerprint(Context c) {
        StringBuilder b = new StringBuilder();
        // In the order added, whatever order they are listed in: moving a playlist is not a change to read again for.
        for (Entry e : asAdded(inUse(c))) b.append(e.id).append('=').append(e.source.fingerprint()).append(';');
        return b.length() == 0 ? "" : Integer.toHexString(b.toString().hashCode()) + b.length();
    }

    // ---- what the provider says of the account -------------------------------------------------------------------

    /** Kept from an Xtream account's user_info (exp_date in seconds, or none for an account that never runs out). */
    public static void note(Context c, String id, JSONObject userInfo) {
        if (userInfo == null) return;
        // A login the server refused says nothing of the account: what was known of it stays.
        if (userInfo.has("auth") && !"1".equals(userInfo.optString("auth"))) return;
        String exp = userInfo.optString("exp_date", "");
        long expires = exp.isEmpty() || "null".equals(exp) ? -1 : parse(exp) * 1000L;
        try {
            JSONObject o = new JSONObject().put("expires", expires).put("status", userInfo.optString("status", ""))
                    .put("max", (int) parse(userInfo.optString("max_connections", "0")))
                    .put("active", (int) parse(userInfo.optString("active_cons", "0")))
                    .put("at", System.currentTimeMillis());
            prefs(c).edit().putString("info." + id, o.toString()).apply();
        } catch (JSONException ignored) {
            // not kept
        }
    }

    /** Pure: when an account's answer says it runs out (ms), or 0 when it gives no date (a refused login gives none). */
    static long expiresOf(JSONObject userInfo) {
        if (userInfo == null || !userInfo.has("exp_date") || userInfo.isNull("exp_date")) return 0;
        return Math.max(0, parse(userInfo.optString("exp_date", ""))) * 1000L;
    }

    /** What the provider said of an account as it is kept (null: nothing), to put back or carry over as it was (say). */
    static String said(Context c, String id) {
        return prefs(c).getString("info." + id, null);
    }

    static void say(Context c, String id, String said) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (said == null) e.remove("info." + id);
        else e.putString("info." + id, said);
        e.apply();
    }

    /** A playlist checked before it was added ("new"): what its provider said kept under the id it was given. */
    static void moved(Context c, String from, String to) {
        SharedPreferences p = prefs(c);
        String raw = p.getString("info." + from, null);
        SharedPreferences.Editor e = p.edit().remove("info." + from);
        if (raw != null) e.putString("info." + to, raw);
        e.apply();
    }

    /** What is known of a playlist's account, or null when its provider has said nothing (an M3U that isn't Xtream's). */
    public static Info info(Context c, String id) {
        String raw = prefs(c).getString("info." + id, null);
        if (raw == null) return null;
        try {
            JSONObject o = new JSONObject(raw);
            return new Info(o.optLong("expires"), o.optString("status"), o.optInt("max"), o.optInt("active"), o.optLong("at"));
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * An M3U address from an Xtream server (get.php?username=…&password=…): the account's API for its expiry date, as
     * {base, user, pass}; null for any other playlist. Pure.
     */
    static String[] xtreamOf(String m3uUrl) {
        if (m3uUrl == null || !m3uUrl.contains("username=") || !m3uUrl.contains("password=")) return null;
        try {
            Uri u = Uri.parse(m3uUrl);
            String user = u.getQueryParameter("username"), pass = u.getQueryParameter("password");
            if (user == null || pass == null || user.isEmpty()) return null;
            return new String[]{Xtream.base(m3uUrl), user, pass};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** "Runs out 12 Mar 2027 · 128 days left", "Doesn't run out", "Ran out on 2 Nov"; "" when not known. */
    public static String expiry(Info i, long now) {
        if (i == null || i.expires == 0) return "";
        if (i.expires < 0) return "Doesn't run out";
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.UK);
        String day = java.time.Instant.ofEpochMilli(i.expires).atZone(java.time.ZoneId.systemDefault()).format(f);
        long days = (long) Math.ceil((i.expires - now) / 86_400_000.0);
        if (days < 0) return "Ran out on " + day;
        if (days == 0) return "Runs out today";
        return "Runs out " + day + " · " + days + (days == 1 ? " day left" : " days left");
    }

    private static long parse(String v) {
        try {
            return Long.parseLong(v.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
