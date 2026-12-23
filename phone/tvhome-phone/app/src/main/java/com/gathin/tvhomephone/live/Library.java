package com.gathin.tvhomephone.live;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;

import com.gathin.broadcast.PicLinks;
import com.gathin.broadcast.PlaylistFault;
import com.gathin.broadcast.PlaylistStatus;
import com.gathin.tvhomephone.App;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Live TV's channels and guide from the family's own source: read from the provider off the main thread, kept on disk in
 * the app's private files (drawn at once next time, nothing read from the provider before the first screen is up), the
 * channels again as Refresh playlists says (every 12 hours as it comes) and the guide after six hours. Holds
 * the index that finds a broadcaster's channel by name (LiveLinks), and the guide's search index (ProgrammeSearch).
 * Channels hidden on this phone (Hidden) are left out of every list, search and Similar channels it gives.
 */
public final class Library {
    public static final String ALL = "", FAVOURITES = "★", RECENT = "↺";
    /** The guide read again on its own schedule; the playlists as Settings › Live TV › Refresh playlists says (RefreshPrefs). */
    static final long GUIDE_MS = 6 * 3600_000L;
    private static Library instance;

    private final Context app;
    private volatile List<Channel> channels = Collections.emptyList();
    private volatile String[] lower = new String[0];
    private volatile List<String> groups = Collections.emptyList();
    private volatile Map<String, Integer> byKey = Collections.emptyMap();
    private volatile Map<String, int[]> byName = Collections.emptyMap();
    private volatile Names.Info[] infos = new Names.Info[0];
    /** Each channel's lasting key for Hidden, and whether it is hidden (both line up with channels). */
    private volatile String[] hideKeys = new String[0];
    private volatile boolean[] hidden = new boolean[0];
    /** Hidden by the channel itself (Hidden), not by its category (Groups): for Favourites and the Hidden sheet. */
    private volatile boolean[] ownHidden = new boolean[0];
    private volatile int visible;
    /**
     * The channels as the playlists give them (each the same in several playlists made one), before the family's own
     * names and logos (ChannelEdits): channels is made from it, again whenever those change.
     */
    private volatile List<Channel> plain = Collections.emptyList();
    /** Every channel as the playlists gave them, the hidden playlists' too (Sources.hidden): shown again at once. */
    private volatile List<Channel> rawAll = Collections.emptyList();
    /** One row per channel: each channel's versions by place, best first (null for one in a single version, or off). */
    private volatile int[][] families = new int[0][];
    /** Whether each channel is its channel's row in the lists (the version picked, else the best one shown). */
    private volatile boolean[] rows = new boolean[0];
    /** Each channel's name as By name sorts it: plain and lower case. */
    private volatile String[] sortNames = new String[0];
    private volatile Map<String, Guide.Schedule> guide = Collections.emptyMap();
    private volatile ProgrammeSearch.Index programmes = ProgrammeSearch.Index.EMPTY;
    private volatile String fingerprint = "", guideUrl = "", status = "";
    private volatile long loadedAt, guideAt;
    private volatile boolean read;
    private volatile Set<String> fav;
    private final AtomicBoolean busy = new AtomicBoolean(), guideBusy = new AtomicBoolean();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> matches = new ConcurrentHashMap<>();

    /** Told on the main thread how a test or refresh went: the channel count, or an error to show. */
    public interface Callback {
        void done(int channels, String error);
    }

    private Library(Context app) {
        this.app = app;
    }

    public static synchronized Library get(Context c) {
        if (instance == null) instance = new Library(c.getApplicationContext());
        return instance;
    }

    // ---- what the screens read ----------------------------------------------------------------------------------

    public boolean hasSource() { return !Sources.list(app).isEmpty(); }
    public boolean ready() { return !channels.isEmpty(); }
    public boolean busy() { return busy.get(); }
    public String status() { return status; }
    public long loadedAt() { return loadedAt; }
    public int count() { return channels.size(); }
    /** The channels not hidden. */
    public int visibleCount() { return visible; }
    public int guideCount() { return guide.size(); }
    public List<String> groups() { return groups; }

    /** Every channel as the lists have them (each quality version its own), as one list until the playlists change. */
    public List<Channel> every() { return channels; }

    public Channel byKey(String key) {
        Integer i = key == null ? null : byKey.get(key);
        List<Channel> ch = channels;
        return i == null || i >= ch.size() ? null : ch.get(i);
    }

    /**
     * A channel by its key, or the channel it was merged into when the key is one of the other playlists' copies of it
     * (merged: its alternates), as a recent channel kept on another device can be; null when the playlists have neither.
     */
    public Channel resolve(String key) {
        Channel c = byKey(key);
        if (c != null || key == null) return rowOf(c);
        List<Channel> ch = channels;
        for (Channel m : ch) {
            if (m.alternates.isEmpty()) continue;
            for (Channel a : m.alternates) if (key.equals(a.key)) return rowOf(m);
        }
        return null;
    }

    // ---- one row per channel (Versions, ChannelEdits) ------------------------------------------------------------

    /** The versions of a channel shown as one row (its places, best first), or null: one version, or the setting off. */
    private int[] familyAt(int i) {
        int[][] f = families;
        return i >= 0 && i < f.length ? f[i] : null;
    }

    /** The row a channel is shown as: itself, or the version of its channel the lists show (one row per channel). */
    public Channel rowOf(Channel c) {
        if (c == null) return null;
        int[] fam = familyAt(position(c.key));
        if (fam == null) return c;
        boolean[] r = rows;
        List<Channel> ch = channels;
        for (int p : fam) if (p < r.length && r[p] && p < ch.size()) return ch.get(p);
        return c;
    }

    /** A channel's versions, best first, as its Quality lists them (the channel alone when it comes in one). */
    public List<Channel> versions(Channel c) {
        List<Channel> out = new ArrayList<>();
        if (c == null) return out;
        int[] fam = familyAt(position(c.key));
        List<Channel> ch = channels;
        if (fam == null) {
            out.add(c);
            return out;
        }
        for (int p : fam) if (p < ch.size()) out.add(ch.get(p));
        return out;
    }

    /** The keys of a channel's versions (its own first), for what is kept for the channel as a whole. */
    public List<String> familyKeys(String key) {
        List<String> out = new ArrayList<>(3);
        if (key == null) return out;
        out.add(key);
        int[] fam = familyAt(position(key));
        List<Channel> ch = channels;
        if (fam != null) for (int p : fam) if (p < ch.size() && !ch.get(p).key.equals(key)) out.add(ch.get(p).key);
        return out;
    }

    /** The name a channel shows without one of the family's: its channel's without the quality (one row), else the playlist's. */
    public String defaultName(Channel c) {
        int[] fam = familyAt(position(c.key));
        List<Channel> ch = channels;
        return fam != null && fam[0] < ch.size() ? Versions.title(ch.get(fam[0]).playlistName) : c.playlistName;
    }

    /** Whether the family gave the channel a name of their own (Rename channel). */
    public boolean renamed(Channel c) {
        return c != null && ChannelEdits.name(app, familyKeys(c.key)) != null;
    }

    /** The channels the family renamed, as the lists show them (each once), by name. */
    List<Channel> renamedChannels() {
        List<Channel> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String k : ChannelEdits.state(app).names.keySet()) {
            Channel c = rowOf(byKey(k));
            if (c != null && seen.add(c.key)) out.add(c);
        }
        out.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** Whether the version is its channel's row now (shown and played: the one picked, else the best shown). */
    private boolean rowAt(int i) {
        boolean[] r = rows;
        return i < 0 || i >= r.length || r[i];
    }

    public Guide.Schedule schedule(String key) { return guide.get(key); }

    /** Whether the channel is hidden on this phone. */
    public boolean isHidden(Channel c) {
        return c != null && hiddenAt(position(c.key));
    }

    /** The playlist's hidden channels, by their Hidden key. */
    Map<String, Channel> hiddenChannels() {
        List<Channel> ch = channels;
        boolean[] m = ownHidden;
        String[] k = hideKeys;
        Map<String, Channel> out = new HashMap<>();
        for (int i = 0; i < Math.min(ch.size(), Math.min(m.length, k.length)); i++) if (m[i]) out.put(k[i], ch.get(i));
        return out;
    }

    private boolean hiddenAt(int i) {
        boolean[] m = hidden;
        return i >= 0 && i < m.length && m[i];
    }

    /** Whether the channel itself is hidden (a channel in a hidden category isn't, for Favourites and Recent). */
    private boolean ownHiddenAt(Channel c) {
        int i = c == null ? -1 : position(c.key);
        boolean[] m = ownHidden;
        return i >= 0 && i < m.length && m[i];
    }

    /** How many channels a category has (all of them, hidden or not). */
    public int groupSize(String group) {
        int n = 0;
        for (Channel c : channels) if (c.group.equals(group)) n++;
        return n;
    }

    /** The channel's place in the playlist (0 first), or -1. */
    public int position(String key) {
        Integer i = key == null ? null : byKey.get(key);
        return i == null ? -1 : i;
    }

    /** The number shown for a channel: the playlist's own (tvg-chno, Xtream's num), else its place in the playlist. */
    public int number(Channel c) {
        if (c.number > 0) return c.number;
        int p = position(c.key);
        return p < 0 ? 0 : p + 1;
    }

    /** The earliest start and latest end the guide has, or {0, 0} with no guide. */
    public long[] guideSpan() {
        ProgrammeSearch.Index ix = programmes;
        return new long[]{ix.from, ix.to};
    }

    /** Programmes whose title (or description) has the search in it, best first (none on hidden channels). Off the main thread. */
    public List<ProgrammeSearch.Hit> searchProgrammes(String query, long now, int limit) {
        return ProgrammeSearch.search(programmes, query, now, limit, hidden);
    }

    /** Channels like this one (its family, then its group) for Similar channels; none that are hidden. */
    public List<Channel> similar(Channel c, int limit) {
        List<Channel> ch = channels;
        List<Channel> out = new ArrayList<>();
        int self = position(c.key);
        if (self < 0 || self >= ch.size()) return out;
        for (int i : Similar.pick(ch, infos, self, limit + 16)) {
            if (hiddenAt(i)) continue;
            out.add(ch.get(i));
            if (out.size() >= limit) break;
        }
        return out;
    }

    /** A group's channels (ALL, FAVOURITES, RECENT or a group's name), narrowed by a search; hidden ones left out. */
    public List<Channel> list(String group, String query) {
        List<Channel> ch = channels;
        String[] low = lower;
        boolean[] hid = hidden;
        String q = query == null ? "" : Names.plain(query).toLowerCase(Locale.ROOT).trim();
        List<Channel> out = new ArrayList<>();
        if (RECENT.equals(group)) {
            // Newest first, each merged channel once (Recents), whichever playlist's copy was the one watched.
            for (Channel c : Recents.list(Picks.recent(app), this::resolve, this::ownHiddenAt, null, Integer.MAX_VALUE)) {
                if (q.isEmpty() || Names.plain(c.name).toLowerCase(Locale.ROOT).contains(q)) out.add(c);
            }
            return out;
        }
        Set<String> f = FAVOURITES.equals(group) ? favourites() : null;
        if (f != null) {
            // Your channels in their own order (any not placed yet after, in the playlist's order), each channel shown
            // as one row once (a favourite on any of its versions is the channel's).
            List<Channel> placed = new ArrayList<>();
            java.util.HashSet<String> seen = new java.util.HashSet<>();
            for (String k : Picks.order(app)) {
                Channel c = byKey(k);
                if (c != null && seen.add(k)) placed.add(c);
            }
            for (Channel c : ch) if (f.contains(c.key) && !seen.contains(c.key)) placed.add(c);
            java.util.HashSet<String> rowsSeen = new java.util.HashSet<>();
            for (Channel c : placed) {
                if (ownHiddenAt(c)) continue;
                Channel r = rowOf(c);
                if (r != c && ownHiddenAt(r) || !rowsSeen.add(r.key)) continue;
                if (q.isEmpty() || Names.plain(r.name).toLowerCase(Locale.ROOT).contains(q)) out.add(r);
            }
            return out;
        }
        for (int at : rowPlaces(ch.size(), families, rows, hid)) {
            Channel c = ch.get(at);
            if (group != null && !group.isEmpty() && !group.equals(c.group)) continue;
            if (!q.isEmpty() && (at >= low.length || !low[at].contains(q))) continue;
            out.add(c);
        }
        return sorted(out, group);
    }

    /**
     * A category's channels (or all of them) in the order its Sort channels says, else Channels sorting's: as the
     * playlist has them, by name, by number, or the family's own (Move channel; All channels: each category's, the
     * categories as arranged).
     */
    private List<Channel> sorted(List<Channel> out, String group) {
        boolean all = group == null || group.isEmpty();
        int own = all ? -1 : Groups.sortOf(group);
        int mode = own >= 0 ? own : ChannelEdits.sort(app);
        if (mode == ChannelEdits.PLAYLIST || out.size() < 2) return out;
        List<Channel> channels = this.channels;
        String[] names = sortNames;
        int n = channels.size();
        if (names.length < n) return out;
        Integer[] places = new Integer[out.size()];
        for (int i = 0; i < places.length; i++) {
            places[i] = position(out.get(i).key);
            // Made again meanwhile: as they are.
            if (places[i] < 0 || places[i] >= n || channels.get(places[i]) != out.get(i)) return out;
        }
        int[] numbers = null, manual = null;
        if (mode == ChannelEdits.NUMBER) {
            numbers = new int[n];
            for (Integer p : places) if (p >= 0 && p < n) numbers[p] = number(channels.get(p));
        } else if (mode == ChannelEdits.MANUAL) {
            manual = new int[n];
            java.util.Map<String, Integer> rank = new HashMap<>();
            if (all) {
                List<String> arranged = Groups.arranged(groups);
                for (int i = 0; i < arranged.size(); i++) rank.put(arranged.get(i), i);
            }
            java.util.Map<String, java.util.Map<String, Integer>> at = new HashMap<>();
            for (Integer p : places) {
                if (p < 0 || p >= n) continue;
                Channel c = channels.get(p);
                java.util.Map<String, Integer> o = at.get(c.group);
                if (o == null) {
                    o = new HashMap<>();
                    List<String> keys = ChannelEdits.order(app, c.group);
                    for (int i = 0; i < keys.size(); i++) o.put(keys.get(i), i);
                    at.put(c.group, o);
                }
                int place = 99_999;
                for (String k : familyKeys(c.key)) {
                    Integer i = o.get(k);
                    if (i != null) place = Math.min(place, i);
                }
                Integer r = rank.get(c.group);
                manual[p] = (all ? (r == null ? 9_999 : r) : 0) * 100_000 + place;
            }
        }
        Integer[] order = ChannelEdits.sorted(places, mode, names, numbers, manual);
        List<Channel> s = new ArrayList<>(order.length);
        for (Integer p : order) s.add(channels.get(p));
        return s;
    }

    // ---- finding a broadcaster's channel ----------------------------------------------------------------------------

    /** The playlist's channel for a listing's broadcaster ("Sky Sports Main Event / Sky Sports Premier League"), or null. */
    public Channel match(String listing) {
        if (listing == null || channels.isEmpty()) return null;
        Integer had = matches.get(listing);
        if (had != null) return had < 0 ? null : channels.get(had);
        int found = -1;
        for (String part : Names.parts(listing)) {
            if (Names.isService(part)) continue;
            int[] idx = byName.get(Names.info(part, null).key);
            if (idx == null || idx.length == 0) continue;
            found = best(idx);
            break;
        }
        matches.put(listing, found);
        return found < 0 ? null : channels.get(found);
    }

    /**
     * For a listing's broadcaster, the playlist's channel at HD or less and its 4K/UHD one, each the best of its kind
     * (best()), either null: so "Also Showing On" lists the 4K channel beside the HD one, not only one of them.
     */
    public Channel[] tiers(String listing) {
        Channel[] out = new Channel[2];
        if (listing == null || channels.isEmpty()) return out;
        for (String part : Names.parts(listing)) {
            if (Names.isService(part)) continue;
            int[] idx = byName.get(Names.info(part, null).key);
            if (idx == null || idx.length == 0) continue;
            Names.Info[] in = infos;
            boolean[] hid = hidden;
            java.util.List<Integer> plain = new java.util.ArrayList<>(), uhd = new java.util.ArrayList<>();
            for (int i : idx) {
                if (i < hid.length && hid[i]) continue;
                (i < in.length && in[i].quality >= 4 ? uhd : plain).add(i);
            }
            if (!plain.isEmpty()) out[0] = channels.get(best(toInts(plain)));
            if (!uhd.isEmpty()) out[1] = channels.get(best(toInts(uhd)));
            if (out[0] != null || out[1] != null) break;
        }
        return out;
    }

    /**
     * A channel's versions in each picture quality, best first (for adaptive and fixed quality): the channels with its
     * name, its +1 and its backup tag, one for each quality (the chosen one for its own; otherwise not hidden and the
     * best of the rest, best()). Always holds the channel itself.
     */
    public List<Channel> variants(Channel ch) {
        List<Channel> out = new ArrayList<>();
        if (ch == null) return out;
        Names.Info mine = Names.info(ch.playlistName, ch.group);
        int[] idx = mine.key.isEmpty() ? null : byName.get(mine.key);
        Names.Info[] in = infos;
        boolean[] hid = hidden;
        java.util.Map<Integer, java.util.List<Integer>> byQuality = new java.util.TreeMap<>(java.util.Collections.reverseOrder());
        if (idx != null) {
            for (int i : idx) {
                if (i >= in.length || i >= channels.size()) continue;
                Names.Info n = in[i];
                if (n.backup != mine.backup || n.quality == mine.quality) continue;
                if (i < hid.length && hid[i]) continue;
                java.util.List<Integer> l = byQuality.get(n.quality);
                if (l == null) byQuality.put(n.quality, l = new java.util.ArrayList<>(2));
                l.add(i);
            }
        }
        boolean placed = false;
        for (java.util.Map.Entry<Integer, java.util.List<Integer>> e : byQuality.entrySet()) {
            if (!placed && e.getKey() < mine.quality) {
                out.add(ch);
                placed = true;
            }
            out.add(channels.get(best(toInts(e.getValue()))));
        }
        if (!placed) out.add(ch);
        return out;
    }

    /** A channel's picture quality as Names reads it from the playlist's name (4 UHD … 0 SD). */
    static int level(Channel ch) {
        return ch == null ? 1 : Names.info(ch.playlistName, ch.group).quality;
    }

    private static int[] toInts(java.util.List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /** Of the channels sharing a name: not hidden, a favourite, then tagged British, the best picture, not a backup. */
    private int best(int[] idx) {
        Set<String> f = favourites();
        Names.Info[] in = infos;
        List<Channel> ch = channels;
        boolean[] hid = hidden;
        int best = idx[0];
        for (int i : idx) if (better(i, best, f, in, ch, hid)) best = i;
        return best;
    }

    private static boolean better(int a, int b, Set<String> f, Names.Info[] in, List<Channel> ch, boolean[] hid) {
        boolean ha = a < hid.length && hid[a], hb = b < hid.length && hid[b];
        if (ha != hb) return !ha;
        boolean fa = f.contains(ch.get(a).key), fb = f.contains(ch.get(b).key);
        if (fa != fb) return fa;
        if (in[a].uk != in[b].uk) return in[a].uk;
        if (in[a].quality != in[b].quality) return in[a].quality > in[b].quality;
        if (in[a].backup != in[b].backup) return !in[a].backup;
        return a < b;
    }

    Set<String> favourites() {
        Set<String> f = fav;
        if (f == null) fav = f = Picks.favourites(app);
        return f;
    }

    void picksChanged() {
        fav = null;
        matches.clear();
        changed();
        com.gathin.tvhomephone.sync.SyncStartup.soon();
    }

    /** Categories were hidden, shown or starred (Groups): the lists and the chips again. */
    public void groupsChanged() {
        remask();
        matches.clear();
        changed();
        com.gathin.tvhomephone.sync.SyncStartup.soon();
    }

    /** A channel's logo picked or let go (ChannelLogos): the channels dressed again with it, off the main thread. */
    void logosChanged() {
        if (plain.isEmpty()) return;
        App.io.execute(() -> {
            build();
            changed();
        });
    }

    /** Channels were hidden or unhidden (Hidden): the lists again. */
    void hiddenChanged() {
        remask();
        matches.clear();
        changed();
        com.gathin.tvhomephone.sync.SyncStartup.soon();
    }

    private synchronized void remask() {
        boolean[] own = Hidden.mask(hideKeys, Hidden.keys(app));
        boolean[] m = withGroups(own, channels, Groups.hidden(app));
        boolean[] r = rows(channels, families, m, ChannelEdits.state(app).picks);
        int n = 0;
        for (int i = 0; i < m.length; i++) if (!m[i] && (i >= r.length || r[i])) n++;
        ownHidden = own;
        hidden = m;
        rows = r;
        visible = n;
    }

    /** The Quality picked for a channel (ChannelEdits): its row again, the lists drawn again. */
    void picksOfQualityChanged() {
        remask();
        matches.clear();
        changed();
    }

    /** The family's names, logos or one row per channel changed (ChannelEdits): the channels made again from plain. */
    void editsChanged() {
        App.io.execute(() -> {
            build();
            reindex();
            matches.clear();
            changed();
        });
    }

    /** Channels sorting, a category's Sort channels, or a channel moved: the lists again. */
    void orderChanged() {
        changed();
    }

    /**
     * Pure: which channels are their channel's row (one row per channel): one in a single version always; of a channel's
     * versions, the one picked (picks: a version's key to the picked one's key) when it isn't hidden, else the best one
     * that isn't. hidden lines up with channels.
     */
    static boolean[] rows(List<Channel> ch, int[][] families, boolean[] hidden, Map<String, String> picks) {
        int n = ch.size();
        boolean[] r = new boolean[n];
        java.util.Arrays.fill(r, true);
        for (int i = 0; i < Math.min(n, families.length); i++) {
            int[] fam = families[i];
            // Each channel once: from the first of its versions met (its versions share one array).
            if (fam == null || min(fam) != i) continue;
            int pick = -1;
            for (int p : fam) {
                r[p] = false;
                String k = picks.get(ch.get(p).key);
                if (k == null || pick >= 0) continue;
                for (int q : fam) if (ch.get(q).key.equals(k) && !(q < hidden.length && hidden[q])) pick = q;
            }
            if (pick < 0) for (int p : fam) if (!(p < hidden.length && hidden[p])) { pick = p; break; }
            if (pick >= 0) r[pick] = true;
        }
        return r;
    }

    /**
     * The places of the channels to list, in the playlist's order: a channel in several qualities (one row) stands where
     * the first of its versions stands, whichever version is its row (the best, or the one picked) — so merging never
     * moves a channel down the list (5.33's mistake: the row stood where its best version was). Hidden ones left out.
     */
    static int[] rowPlaces(int n, int[][] families, boolean[] rows, boolean[] hidden) {
        int[] out = new int[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            int at = i;
            int[] fam = i < families.length ? families[i] : null;
            if (fam != null && fam.length > 1) {
                if (min(fam) != i) continue;
                at = -1;
                for (int p : fam) {
                    boolean row = p >= rows.length || rows[p], hid = p < hidden.length && hidden[p];
                    if (row && !hid) { at = p; break; }
                }
                if (at < 0) continue;
            } else if ((i < rows.length && !rows[i]) || (i < hidden.length && hidden[i])) {
                continue;
            }
            out[k++] = at;
        }
        return java.util.Arrays.copyOf(out, k);
    }

    private static int min(int[] a) {
        int m = Integer.MAX_VALUE;
        for (int x : a) m = Math.min(m, x);
        return m;
    }

    /** Pure: the hidden channels and, besides, those in a hidden category. */
    static boolean[] withGroups(boolean[] own, List<Channel> ch, Set<String> hiddenGroups) {
        boolean[] m = own.clone();
        if (hiddenGroups.isEmpty()) return m;
        for (int i = 0; i < Math.min(m.length, ch.size()); i++) if (hiddenGroups.contains(ch.get(i).group)) m[i] = true;
        return m;
    }

    // ---- loading ----------------------------------------------------------------------------------------------

    /** The cached channels read if they haven't been, then a refresh when they or the guide are old. Any thread. */
    public void ensure() {
        if (read) {
            // Something to show: a refresh that is due waits for the first screen (at once once it is up).
            if (channels.isEmpty()) maybeRefresh();
            else StartClock.whenPainted(refreshAfterPaint);
            return;
        }
        App.io.execute(() -> {
            boolean listed = false;
            synchronized (this) {
                if (!read) {
                    long t = UpdateLog.now();
                    listed = readChannels();
                    StartClock.note("cache.live", UpdateLog.now() - t);
                    read = true;
                }
            }
            // The channels on screen at once; the guide (the larger copy) read after, the screens told again.
            changed();
            if (listed) {
                synchronized (this) {
                    readGuide(fingerprint);
                    reindex();
                }
                changed();
            }
            // Shown from the copies: a refresh that is due waits for the first screen to be drawn; with nothing to show,
            // the playlists are read at once.
            if (listed) StartClock.whenPainted(refreshAfterPaint);
            else maybeRefresh();
        });
    }

    /** As ensure(), the phone's copy read now (off the main thread): for an alert's Watch while the app is closed. */
    public void ensureNow() {
        boolean was;
        synchronized (this) {
            was = read;
            if (!read) {
                readCache();
                read = true;
            }
        }
        if (!was) changed();
    }

    /**
     * The automatic refresh (the playlists, and the guide's large download and reading) waits while a stream plays
     * (PlayLock), so it never takes the line or the phone's time from the picture, and goes once nothing plays; at most
     * REFRESH_WAIT_MS all the same, so a guide watched all day doesn't run out. Asked for (pull, the menu, Settings) it
     * goes at once; a playlist changed goes at once too.
     */
    static final long REFRESH_WAIT_MS = 90 * 60_000L;
    private volatile long refreshWaitingSince;
    private final Runnable refreshLater = () -> App.io.execute(this::maybeRefresh);

    /** Pure: whether a refresh that is due waits now: a stream playing, and not yet waited REFRESH_WAIT_MS. */
    static boolean refreshWaits(boolean playing, long waitingSince, long now) {
        return playing && (waitingSince == 0 || now - waitingSince < REFRESH_WAIT_MS);
    }

    /** How many automatic refreshes were started (the tests). */
    static final java.util.concurrent.atomic.AtomicInteger autoRefreshes = new java.util.concurrent.atomic.AtomicInteger();

    /** maybeRefresh as one runnable: asked for several times before the first screen, it waits there once. */
    private final Runnable refreshAfterPaint = this::maybeRefresh;

    private void maybeRefresh() {
        // A read under way already: it is the refresh.
        if (Sources.inUse(app).isEmpty() || busy.get()) return;
        long now = System.currentTimeMillis();
        boolean changed = channels.isEmpty() || !Sources.fingerprint(app).equals(fingerprint);
        // Settings › Live TV › Refresh playlists: every 6, 12 or 24 hours, or each time the app opens.
        boolean start = RefreshPrefs.firstStart(app);
        boolean lists = changed || start || RefreshPrefs.due(RefreshPrefs.hours(app), loadedAt, now);
        boolean guide = !lists && !guideUrl.isEmpty() && now - guideAt > GUIDE_MS;
        if (!lists && !guide) {
            refreshWaitingSince = 0;
            return;
        }
        if (!changed && refreshWaits(PlayLock.busy(), refreshWaitingSince, now)) {
            if (start) RefreshPrefs.startAgain();
            if (refreshWaitingSince == 0) {
                refreshWaitingSince = now;
                // Still playing then: it goes all the same.
                App.main.postDelayed(refreshLater, REFRESH_WAIT_MS + 1_000L);
            }
            PlayLock.whenQuiet(refreshLater);
            return;
        }
        refreshWaitingSince = 0;
        StartClock.mark("refresh");
        autoRefreshes.incrementAndGet();
        if (lists) {
            refresh(null);
            // The films and series Home picks from, read again with them (their own age: Vod.dayMs, the same setting).
            App.io.execute(() -> Vod.refreshStale(app, start));
        } else refreshGuide();
    }

    /** The channels of the playlists in use read again from their providers now (then the guides). */
    public void refresh(Callback cb) {
        if (Sources.inUse(app).isEmpty()) {
            if (cb != null) App.main.post(() -> cb.done(0, "No playlist yet"));
            return;
        }
        load(null, null, null, cb);
    }

    /**
     * Asked for (Refresh now, Home pulled down): the channels and guide read again now, and the films and series Home and
     * Watch pick from (the playlists' indexes) however new, in the background; nothing waits for a stream to stop.
     */
    public void refreshNow(Callback cb) {
        refresh(cb);
        if (!Sources.inUse(app).isEmpty()) App.io.execute(() -> Vod.refreshStale(app, true));
    }

    /**
     * A playlist tried out (id null or empty: a new one): saved only when it gives live channels, then the playlists in
     * use read again with it.
     */
    public void test(String id, String name, Source s, Callback cb) {
        load(id == null ? "" : id, name, s, cb);
    }

    /**
     * As Callback, for a playlist tried out: end is how the trial itself ended when it wasn't kept (the login refused,
     * no answer, an account that has ended: PlaylistStatus.state says which), else null (kept, or nothing was tried
     * because a read was under way).
     */
    public interface Tried {
        void done(int channels, String error, PlaylistStatus.Outcome end);
    }

    /** As test, told how the trial ended when it wasn't kept (Settings asks whether to keep the login anyway). */
    public void test(String id, String name, Source s, Tried cb) {
        loadTold(id == null ? "" : id, name, s, cb);
    }

    /** The playlists in use now changed (Live TV's chip, Settings): their channels read again. */
    public void switched() {
        matches.clear();
        load(null, null, null, null);
    }

    private void load(String trialId, String trialName, Source trial, Callback cb) {
        loadTold(trialId, trialName, trial, cb == null ? null : (n, error, end) -> cb.done(n, error));
    }

    /**
     * As load. How each playlist's read ended is noted as it ends (PlaylistStatus: Settings' line for it, and the
     * notice the family gets once for a problem): nothing here decides when a read happens. One that couldn't be read
     * while another could keeps the channels it had, in its place, until it can be read again. As Homefield TV's.
     */
    private void loadTold(String trialId, String trialName, Source trial, Tried cb) {
        if (!busy.compareAndSet(false, true)) {
            if (cb != null) App.main.post(() -> cb.done(0, "Already loading, a moment", null));
            return;
        }
        // The lists from before stay on screen while the new ones are read ("· Loading" beside the count).
        status = "";
        changed();
        App.io.execute(() -> {
            UpdateLog log = new UpdateLog(app, !channels.isEmpty());
            log.expect(LIVE);
            int n = 0;
            String error = null;
            boolean swapped = false, noted = false;
            // Until a playlist tried out has been kept, what goes wrong is the trial's own, not a kept playlist's.
            boolean trying = trial != null;
            String probeId = trial == null ? null : trialId.isEmpty() ? "new" : trialId;
            // What the provider had said of the account under that id before the trial (a trial notes its own).
            String saidBefore = trial == null ? null : Sources.said(app, probeId);
            PlaylistStatus.Outcome trialEnd = null;
            try {
                String tried = null;
                Loaded first = null;
                if (trial != null) {
                    // Checked on its own first: kept only when it gives live channels.
                    first = fetch(trial, probeId, false);
                    if (first.channels.isEmpty()) throw new PlaylistFault("No live channels in it", PlaylistStatus.EMPTY);
                    String said = Sources.said(app, probeId);
                    tried = Sources.put(app, trialId, trialName, trial).id;
                    trying = false;
                    if (trialId.isEmpty()) {
                        Vod.moved(app, "new", tried);
                        Sources.moved(app, "new", tried);
                        // A playlist just added is in use at once: all of them together, when one alone was chosen.
                        if (!Sources.active(app).isEmpty()) Sources.setActive(app, Sources.ALL);
                    } else if (said != null && !said.equals(saidBefore)) {
                        // (Sources.put drops what was known of an account whose address or username changed: what the
                        // trial just noted is the new one's, so it stays.)
                        Sources.say(app, tried, said);
                    }
                }
                String fp = Sources.fingerprint(app);
                // Asked again with what the servers said last time only while the phone's copy is of these very playlists.
                boolean ask = fp.equals(fingerprint) && !channels.isEmpty() && file("channels.tsv").exists();
                // Read and put together in the order they were added, however the family lists them (Sources.asAdded).
                List<Sources.Entry> in = Sources.asAdded(Sources.inUse(app));
                long started = System.currentTimeMillis();
                long t = UpdateLog.now();
                // Each playlist read side by side (each read takes its turn: ApiGate).
                List<java.util.concurrent.Future<Loaded>> pending = new ArrayList<>();
                for (Sources.Entry e : in) {
                    boolean mine = e.id.equals(tried);
                    pending.add(mine ? null : ApiGate.in(() -> fetch(e.source, e.id, ask)));
                }
                List<Loaded> got = new ArrayList<>();
                for (int i = 0; i < in.size(); i++) got.add(pending.get(i) == null ? first : result(pending.get(i)));
                boolean same = ask;
                for (Loaded l : got) same &= l.error == null && l.unchanged;
                if (!same && ask) {
                    // Some changed: any the server said were the same read whole again (their channels are needed).
                    for (int i = 0; i < got.size(); i++) {
                        if (got.get(i).channels != null) continue;
                        Sources.Entry e = in.get(i);
                        try {
                            got.set(i, fetch(e.source, e.id, false));
                        } catch (IOException x) {
                            got.set(i, Loaded.failed(x));
                        }
                    }
                }
                long bytes = 0;
                for (Loaded l : got) for (Fetch.Answer a : l.answers) bytes += a.bytes();
                log.step(LIVE, "get", UpdateLog.now() - t, UpdateLog.size(bytes));
                List<Channel> all = new ArrayList<>();
                List<String> guides = new ArrayList<>(), problems = new ArrayList<>();
                // The channels the phone has from before, and the guides they came with: one that can't be read keeps its own.
                List<Channel> before = rawAll;
                List<String> guidesBefore = java.util.Arrays.asList(guideUrl.split(" "));
                List<PlaylistStatus.Outcome> ends = new ArrayList<>(in.size());
                boolean[] had = new boolean[in.size()];
                Boolean offline = null;
                int fresh = 0;
                for (int i = 0; i < in.size(); i++) {
                    Sources.Entry e = in.get(i);
                    Loaded l = got.get(i);
                    Sources.Info info = Sources.info(app, e.id);
                    for (Channel c : before) {
                        if (playlistOf(c.key).equals(e.id)) {
                            had[i] = true;
                            break;
                        }
                    }
                    IOException failed = l.error;
                    // One that had channels and comes back with none wasn't read properly (a page that isn't its list).
                    if (failed == null && had[i] && l.channels != null && l.channels.isEmpty()) {
                        failed = new PlaylistFault("It came back with no channels", PlaylistStatus.EMPTY);
                    }
                    if (failed != null) {
                        if (offline == null) offline = PlaylistStatus.offline(app);
                        ends.add(PlaylistStatus.failed(failed, info == null ? 0 : info.expires, offline));
                        problems.add(e.name + ": " + (failed.getMessage() == null ? "didn't load" : failed.getMessage()));
                        // Its channels from before stay where they were, with its guide (the family is told it wasn't read).
                        if (had[i]) {
                            for (Channel c : before) if (playlistOf(c.key).equals(e.id)) all.add(c);
                            String g = guideOf(e);
                            if (!g.isEmpty() && guidesBefore.contains(g) && !guides.contains(g)) guides.add(g);
                        }
                        continue;
                    }
                    // What its provider said of the account at this read (its word for it only when said just now).
                    ends.add(PlaylistStatus.read(info != null && info.checkedAt >= started ? info.status : "", info == null ? 0 : info.expires));
                    if (l.channels != null) {
                        for (Channel c : l.channels) {
                            all.add(e.prefix().isEmpty() ? c : new Channel(e.prefix() + c.key, c.name, c.group, c.logo, c.url, c.tvgId,
                                    c.userAgent, c.referrer, c.number));
                        }
                        fresh += l.channels.size();
                    }
                    if (!l.guideUrl.isEmpty() && !guides.contains(l.guideUrl)) guides.add(l.guideUrl);
                }
                long noteAt = System.currentTimeMillis();
                for (int i = 0; i < in.size(); i++) PlaylistStatus.note(app, in.get(i).id, ends.get(i), had[i] ? loadedAt : 0, noteAt);
                noted = true;
                if (same && problems.isEmpty() && String.join(" ", guides).equals(guideUrl)) {
                    // Nothing changed: the lists on screen stay as they are (nothing made again, nothing written).
                    log.unchanged(LIVE);
                    loadedAt = System.currentTimeMillis();
                    app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).edit().putLong(LOADED_AT, loadedAt).apply();
                } else {
                    // Nothing read now: the lists from before stay as they are (and say when they were read).
                    if (fresh == 0) throw new IOException(problems.isEmpty() ? "No live channels in it" : String.join("; ", problems));
                    if (!fp.equals(fingerprint)) clearGuide();
                    t = UpdateLog.now();
                    apply(all, fp, String.join(" ", guides), System.currentTimeMillis());
                    reindex();
                    log.step(LIVE, "group", UpdateLog.now() - t, null);
                    swapped = true;
                    log.usable();
                    t = UpdateLog.now();
                    writeCache();
                    app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).edit().putLong(LOADED_AT, loadedAt).apply();
                    log.step(LIVE, "store", UpdateLog.now() - t, null);
                }
                for (Loaded l : got) for (Fetch.Answer a : l.answers) Fetch.keep(app, a);
                n = channels.size();
                log.count(LIVE, "n=" + n);
                if (!problems.isEmpty()) status = String.join("; ", problems);
            } catch (IOException | RuntimeException e) {
                error = e instanceof IOException && e.getMessage() != null ? e.getMessage() : "That didn't work";
                status = error;
                if (trying) {
                    // The trial's own end, for whoever asked; what was known of the kept playlist's account stays its own.
                    trialEnd = PlaylistStatus.failed(e, 0, PlaylistStatus.offline(app));
                    Sources.say(app, probeId, trialId.isEmpty() ? null : saidBefore);
                }
            } finally {
                busy.set(false);
            }
            int count = n;
            String err = error;
            PlaylistStatus.Outcome end = trialEnd;
            log.usable();
            changed();
            if (cb != null) App.main.post(() -> cb.done(count, err, end));
            // Each playlist's read noted: those showing it are told (Settings' lines, the notice for a new problem).
            if (noted) PlaylistStatus.changed();
            if (err == null) {
                log.expect(GUIDE);
                refreshGuide(log);
            }
            log.end(LIVE);
        });
    }

    /** The parts of an update, as its log line names them. */
    static final String LIVE = "live", GUIDE = "guide";
    private static final String LOADED_AT = "loadedAt";

    /** Where an M3U playlist's guide address is kept (by its id), as its text gave it when last read. */
    private static final String M3U_GUIDE = "m3uGuide:";

    /** A playlist's guide address as a read of it gives it, from what is kept: for one that couldn't be read this time. */
    private String guideOf(Sources.Entry e) {
        Source s = e.source;
        if (!s.guideUrl.isEmpty()) return s.guideUrl;
        if (Source.M3U.equals(s.type)) {
            return app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).getString(M3U_GUIDE + e.id, "");
        }
        String base = Xtream.base(s.server);
        return base.isEmpty() ? "" : Xtream.xmltv(base, s.user, s.pass);
    }

    /** A background read's result: what went wrong kept in it. */
    private static Loaded result(java.util.concurrent.Future<Loaded> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Loaded.failed(new IOException("asked to stop"));
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof RuntimeException) throw (RuntimeException) c;
            return Loaded.failed(c instanceof IOException ? (IOException) c : new IOException("didn't load"));
        }
    }

    private static <T> T wait(java.util.concurrent.Future<T> f) throws IOException {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("asked to stop");
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof IOException) throw (IOException) c;
            if (c instanceof RuntimeException) throw (RuntimeException) c;
            throw new IOException("didn't load");
        }
    }

    /**
     * Everything removed from this phone: the source, the channels, the guide, the favourites, the hidden channels and
     * Home's Recently watched.
     */
    public void clear() {
        Source.clear(app);
        Sources.clear(app);
        Vod.clear(app);
        Picks.clear(app);
        Watched.clear(app);
        Hidden.clear(app);
        Groups.clear(app);
        ChannelEdits.clear(app);
        Fetch.forget(app);
        app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).edit().clear().apply();
        Playback.get(app).forget();
        channels = Collections.emptyList();
        plain = Collections.emptyList();
        rawAll = Collections.emptyList();
        families = new int[0][];
        rows = new boolean[0];
        sortNames = new String[0];
        perPlaylist = Collections.emptyMap();
        lower = new String[0];
        groups = Collections.emptyList();
        byKey = Collections.emptyMap();
        byName = Collections.emptyMap();
        infos = new Names.Info[0];
        hideKeys = new String[0];
        hidden = new boolean[0];
        ownHidden = new boolean[0];
        visible = 0;
        guide = Collections.emptyMap();
        programmes = ProgrammeSearch.Index.EMPTY;
        fingerprint = "";
        guideUrl = "";
        status = "";
        loadedAt = 0;
        guideAt = 0;
        matches.clear();
        fav = null;
        //noinspection ResultOfMethodCallIgnored
        file("channels.tsv").delete();
        clearGuide();
        changed();
    }

    private void clearGuide() {
        guide = Collections.emptyMap();
        programmes = ProgrammeSearch.Index.EMPTY;
        guideAt = 0;
        //noinspection ResultOfMethodCallIgnored
        file("guide.tsv").delete();
        //noinspection ResultOfMethodCallIgnored
        file(GUIDE_COPY).delete();
    }

    /** The guide's disk copy: Packed's binary form (GuideCopy), or the text one from before it, read once. */
    static final String GUIDE_COPY = "guide.bin";

    private boolean guideKept() {
        return file(GUIDE_COPY).exists() || file("guide.tsv").exists();
    }

    /** How many channels the playlists gave before the ones in several were made one. */
    private volatile int rawCount;

    /** Every stream the playlists gave, a channel in several of them counted once for each. */
    public int streamCount() { return rawCount; }

    /** How many channels each playlist in use gave, by its id. */
    private volatile Map<String, Integer> perPlaylist = Collections.emptyMap();

    /** How many channels a playlist gave (0 when it isn't in use, or hasn't loaded). */
    public int countIn(String id) {
        Integer n = perPlaylist.get(id);
        return n == null ? 0 : n;
    }

    /**
     * The same channel in several playlists made one (pure, for the tests): the first playlist's, the others' as its
     * backups (Channel.alternates), matched by name, picture and +1 (Names). Two of one playlist's own stay apart, as
     * that playlist lists them.
     */
    /** Pure: the channels of the playlists shown (all of them when every one would be hidden). */
    static List<Channel> shownOnly(List<Channel> raw, java.util.Set<String> hidden) {
        if (hidden == null || hidden.isEmpty()) return raw;
        List<Channel> out = new ArrayList<>(raw.size());
        for (Channel c : raw) if (!hidden.contains(playlistOf(c.key))) out.add(c);
        return out.isEmpty() ? raw : out;
    }

    /**
     * A playlist switched on or off (Show in Homefield): the lists made again from the channels kept (nothing read from
     * a provider), off the main thread, the screens told; the guide read again for the channels now shown.
     */
    public void playlistsShown() {
        List<Channel> r = rawAll;
        if (r.isEmpty()) return;
        new Thread(() -> {
            apply(r, fingerprint, guideUrl, loadedAt);
            changed();
            refreshGuide();
        }, "playlists-shown").start();
    }

    /** The playlist each group is first of (its id), in the channels' order: the categories panel's sections. */
    public java.util.Map<String, String> groupPlaylists() {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (Channel c : channels) if (!c.group.isEmpty() && !out.containsKey(c.group)) out.put(c.group, playlistOf(c.key));
        return out;
    }

    static List<Channel> merged(List<Channel> list) {
        // Made one again from the start (a playlist shown or hidden merges them anew).
        for (Channel c : list) c.alternates.clear();
        Map<String, Channel> first = new HashMap<>();
        List<Channel> out = new ArrayList<>(list.size());
        for (Channel c : list) {
            Names.Info i = Names.info(c.name, c.group);
            if (i.key.isEmpty()) {
                out.add(c);
                continue;
            }
            String k = i.key + "|" + i.quality + (i.backup ? "|b" : "");
            Channel f = first.get(k);
            if (f != null && !playlistOf(f.key).equals(playlistOf(c.key))) {
                f.alternates.add(c);
                continue;
            }
            if (f == null) first.put(k, c);
            out.add(c);
        }
        return out;
    }

    /** Which playlist a channel's key is from: "p0" for the first (no prefix), else its prefix's id. */
    static String playlistOf(String key) {
        if (key != null && key.length() > 2 && key.charAt(0) == 'p') {
            int colon = key.indexOf(':');
            if (colon > 1 && key.substring(1, colon).matches("\\d+")) return key.substring(0, colon);
        }
        return "p0";
    }

    private static final class Loaded {
        /** The channels read; null when the server said nothing changed (and sent none). */
        final List<Channel> channels;
        final String guideUrl;
        /** Nothing changed since the phone's copy was made: the server said so, or each answer was the very one read then. */
        boolean unchanged;
        /** The answers read: what each server said kept once the channels are in the phone's copy. */
        final List<Fetch.Answer> answers = new ArrayList<>(3);
        IOException error;

        Loaded(List<Channel> channels, String guideUrl) {
            this.channels = channels;
            this.guideUrl = guideUrl == null ? "" : guideUrl;
        }

        static Loaded failed(IOException e) {
            Loaded l = new Loaded(Collections.emptyList(), "");
            l.error = e;
            return l;
        }
    }

    /**
     * One playlist read (its id, for its films, series and account details to be kept under); ask: the phone's copy is
     * of it, so the servers are asked with what they said last time and an answer the same as then counts as unchanged.
     */
    private Loaded fetch(Source s, String id, boolean ask) throws IOException {
        if (Source.M3U.equals(s.type)) {
            Loaded l;
            try (Fetch.Answer a = Fetch.get(app, s.m3uUrl, null, false); Reader r = new InputStreamReader(a.body, StandardCharsets.UTF_8)) {
                M3u.Result res = M3u.parse(r);
                Fetch.finish(a);
                boolean same = ask && Fetch.same(app, a);
                // Its films and episodes kept for Watch (Vod), the channels for Live TV (not written again when the same).
                if (!same) Vod.saveM3u(app, id, res.vod);
                l = new Loaded(res.channels, s.guideUrl.isEmpty() ? res.guideUrl : s.guideUrl);
                l.unchanged = same;
                l.answers.add(a);
                // (Its own guide address kept, for a time it can't be read: guideOf.)
                app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).edit()
                        .putString(M3U_GUIDE + id, res.guideUrl == null ? "" : res.guideUrl).apply();
            }
            // An Xtream server's M3U address: its account's expiry date asked for too (no matter if it doesn't answer).
            String[] x = Sources.xtreamOf(s.m3uUrl);
            if (x != null) {
                try {
                    Sources.note(app, id, new JSONObject(text(Xtream.api(x[0], x[1], x[2], null))).optJSONObject("user_info"));
                } catch (IOException | JSONException | RuntimeException ignored) {
                    // no expiry date for it
                }
            }
            return l;
        }
        return xtream(s, id, ask);
    }

    /**
     * An Xtream Codes account: the login checked (its expiry date kept), its live categories and its live streams, the
     * three read side by side (ApiGate); the categories and the streams asked with what the server said last time (ask).
     */
    private Loaded xtream(Source s, String id, boolean ask) throws IOException {
        String base = Xtream.base(s.server);
        if (base.isEmpty()) throw new PlaylistFault("Add the server's address", PlaylistStatus.BAD_ADDRESS);
        String catsUrl = Xtream.api(base, s.user, s.pass, "get_live_categories"), liveUrl = Xtream.api(base, s.user, s.pass, "get_live_streams");
        java.util.concurrent.Future<String> account = ApiGate.in(() -> text(Xtream.api(base, s.user, s.pass, null)));
        java.util.concurrent.Future<Object[]> cats = ApiGate.in(() -> liveCategories(catsUrl, ask));
        java.util.concurrent.Future<Object[]> rows = ApiGate.in(() -> liveRows(liveUrl, ask));
        String ext;
        try {
            JSONObject acct = new JSONObject(wait(account));
            JSONObject ui = acct.optJSONObject("user_info");
            // Refused, or an account that has run out or been stopped: said with its kind (PlaylistFault), for its state.
            if (ui == null || !"1".equals(ui.optString("auth"))) {
                throw PlaylistFault.account("The login wasn't accepted", 0, ui == null ? "" : ui.optString("status", ""), Sources.expiresOf(ui));
            }
            Sources.note(app, id, ui);
            String st = ui.optString("status", "Active");
            if (!st.isEmpty() && !st.equalsIgnoreCase("Active")) {
                throw PlaylistFault.account("The account says it is " + st.toLowerCase(Locale.ROOT), 1, st, Sources.expiresOf(ui));
            }
            List<String> formats = new ArrayList<>();
            JSONArray f = ui.optJSONArray("allowed_output_formats");
            for (int i = 0; f != null && i < f.length(); i++) formats.add(f.optString(i));
            ext = Xtream.pickFormat(formats);
        } catch (JSONException e) {
            throw new PlaylistFault("That server didn't answer as Xtream Codes does", PlaylistStatus.NOT_A_PLAYLIST);
        }
        Object[] c = wait(cats), r = wait(rows);
        Fetch.Answer ca = (Fetch.Answer) c[1], ra = (Fetch.Answer) r[1];
        // One the server said is the same, the other changed: that one read whole again (both make the channels).
        if (ca.notModified && !ra.notModified) {
            c = liveCategories(catsUrl, false);
            ca = (Fetch.Answer) c[1];
        } else if (ra.notModified && !ca.notModified) {
            r = liveRows(liveUrl, false);
            ra = (Fetch.Answer) r[1];
        }
        String guide = s.guideUrl.isEmpty() ? Xtream.xmltv(base, s.user, s.pass) : s.guideUrl;
        // The streams' addresses follow the account's formats: those the same as last time too.
        android.content.SharedPreferences p = app.getSharedPreferences("live_lists", Context.MODE_PRIVATE);
        String keptExt = p.getString("account:" + id, null);
        Loaded l;
        if (ca.notModified && ra.notModified && ext.equals(keptExt)) {
            l = new Loaded(null, guide);
            l.unchanged = true;
        } else {
            @SuppressWarnings("unchecked") Map<String, String> catMap = (Map<String, String>) c[0];
            @SuppressWarnings("unchecked") List<String[]> rowList = (List<String[]>) r[0];
            l = new Loaded(channels(rowList, catMap, base, s, ext), guide);
            l.unchanged = ask && ext.equals(keptExt) && Fetch.same(app, ca) && Fetch.same(app, ra);
        }
        if (!ext.equals(keptExt)) p.edit().putString("account:" + id, ext).apply();
        l.answers.add(ca);
        l.answers.add(ra);
        return l;
    }

    /** get_live_categories' answer: {id → name in the provider's order (empty when nothing new), its answer}. */
    private Object[] liveCategories(String url, boolean ask) throws IOException {
        Map<String, String> cats = new LinkedHashMap<>();
        try (Fetch.Answer a = Fetch.get(app, url, null, ask)) {
            if (a.notModified) return new Object[]{cats, a};
            String text = read(a.body);
            try {
                JSONArray arr = new JSONArray(text);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) cats.put(o.optString("category_id"), o.optString("category_name"));
                }
            } catch (JSONException e) {
                // channels without groups
            }
            return new Object[]{cats, a};
        }
    }

    /** get_live_streams' answer, read as it arrives: {its rows {id, name, icon, guide id, category, num}, its answer}. */
    private Object[] liveRows(String url, boolean ask) throws IOException {
        List<String[]> out = new ArrayList<>();
        try (Fetch.Answer a = Fetch.get(app, url, null, ask)) {
            if (a.notModified) return new Object[]{out, a};
            try (JsonReader jr = new JsonReader(new InputStreamReader(a.body, StandardCharsets.UTF_8))) {
                jr.setLenient(true);
                if (jr.peek() != JsonToken.BEGIN_ARRAY) throw new IOException("No live channels in it");
                jr.beginArray();
                while (jr.hasNext()) {
                    if (jr.peek() != JsonToken.BEGIN_OBJECT) {
                        jr.skipValue();
                        continue;
                    }
                    String sid = "", name = "", icon = "", epg = "", cat = "", type = "live", num = "";
                    jr.beginObject();
                    while (jr.hasNext()) {
                        String k = jr.nextName();
                        String v = value(jr);
                        switch (k) {
                            case "stream_id": sid = v; break;
                            case "name": name = v; break;
                            case "stream_icon": icon = v; break;
                            case "epg_channel_id": epg = v; break;
                            case "category_id": cat = v; break;
                            case "stream_type": type = v; break;
                            case "num": num = v; break;
                            default: break;
                        }
                    }
                    jr.endObject();
                    if (sid.isEmpty() || (!type.isEmpty() && !type.equalsIgnoreCase("live") && !type.equalsIgnoreCase("created_live"))) continue;
                    out.add(new String[]{sid, name, icon, epg, cat, num});
                }
                jr.endArray();
                Fetch.finish(a);
            } catch (IllegalStateException | NumberFormatException e) {
                if (out.isEmpty()) throw new IOException("That server didn't answer as Xtream Codes does");
            }
            return new Object[]{out, a};
        }
    }

    /** Pure: an account's channels from its streams and categories, in the categories' order (the provider's own apps'). */
    static List<Channel> channels(List<String[]> rows, Map<String, String> cats, String base, Source s, String ext) {
        List<Channel> out = new ArrayList<>(rows.size());
        for (String[] r : rows) {
            out.add(new Channel("x:" + r[0], r[1], cats.get(r[4]), r[2], Xtream.stream(base, s.user, s.pass, r[0], ext), r[3], null, null,
                    number(r[5])));
        }
        if (!cats.isEmpty()) {
            List<String> order = new ArrayList<>(cats.values());
            Map<String, Integer> rank = new HashMap<>();
            for (int i = 0; i < order.size(); i++) if (!rank.containsKey(order.get(i))) rank.put(order.get(i), i);
            List<Channel> sorted = new ArrayList<>(out);
            sorted.sort((a, b) -> {
                Integer ra = rank.get(a.group), rb = rank.get(b.group);
                return Integer.compare(ra == null ? Integer.MAX_VALUE : ra, rb == null ? Integer.MAX_VALUE : rb);
            });
            out = sorted;
        }
        return providerOrder(out);
    }

    /**
     * Pure: the channels in their providers' order, each playlist on its own (one's channels never among another's): an
     * M3U's as its file has them; an Xtream account's (keys "x:") whose every channel has a num, each category's channels
     * by it, the same num in the order the server sent them; one that leaves some unnumbered as sent. The very list given
     * when it already is (a copy kept by a version before the num counted is put right as it is read).
     */
    static List<Channel> providerOrder(List<Channel> list) {
        List<Channel> out = null;
        int n = list.size(), i = 0;
        while (i < n) {
            String id = prefix(list.get(i).key);
            int j = i;
            boolean numbered = true;
            while (j < n && prefix(list.get(j).key).equals(id)) {
                Channel c = list.get(j++);
                numbered &= c.number > 0 && c.key.startsWith("x:", id.length());
            }
            for (int a = i; numbered && a < j; ) {
                String g = list.get(a).group;
                int b = a + 1;
                boolean inOrder = true;
                for (; b < j && list.get(b).group.equals(g); b++) inOrder &= list.get(b - 1).number <= list.get(b).number;
                if (!inOrder) {
                    if (out == null) out = new ArrayList<>(list);
                    // A stable sort: the same num stays in the order the server sent it.
                    out.subList(a, b).sort((x, y) -> Integer.compare(x.number, y.number));
                }
                a = b;
            }
            i = j;
        }
        return out == null ? list : out;
    }

    /** Pure: a key's playlist prefix ("p2:"), "" for the first playlist's (playlistOf, without a regular expression). */
    private static String prefix(String key) {
        if (key.length() > 2 && key.charAt(0) == 'p') {
            int colon = key.indexOf(':');
            boolean digits = colon > 1;
            for (int k = 1; digits && k < colon; k++) digits = key.charAt(k) >= '0' && key.charAt(k) <= '9';
            if (digits) return key.substring(0, colon + 1);
        }
        return "";
    }

    /** A small answer's text (at most 8 million characters), read to its end. */
    private static String read(InputStream in) throws IOException {
        Reader r = new InputStreamReader(in, StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder();
        char[] buf = new char[8192];
        for (int n; (n = r.read(buf)) > 0; ) {
            b.append(buf, 0, n);
            if (b.length() > 8_000_000) break;
        }
        return b.toString();
    }

    private static String value(JsonReader jr) throws IOException {
        JsonToken t = jr.peek();
        switch (t) {
            case STRING:
            case NUMBER:
                return jr.nextString();
            case BOOLEAN:
                return String.valueOf(jr.nextBoolean());
            case NULL:
                jr.nextNull();
                return "";
            default:
                jr.skipValue();
                return "";
        }
    }

    private static String text(String url) throws IOException {
        try (InputStream in = Fetch.open(url, null); Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            StringBuilder b = new StringBuilder();
            char[] buf = new char[8192];
            for (int n; (n = r.read(buf)) > 0; ) {
                b.append(buf, 0, n);
                if (b.length() > 8_000_000) break;
            }
            return b.toString();
        }
    }

    private static int number(String s) {
        try {
            return s == null || s.isEmpty() ? 0 : (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** New channels in place: the groups in first-seen order, the key and name indexes built once. */
    private synchronized void apply(List<Channel> raw, String fp, String gUrl, long at) {
        // Each playlist in its provider's order (a copy kept before the order was the provider's: put right here).
        raw = providerOrder(raw);
        rawCount = raw.size();
        Map<String, Integer> per = new HashMap<>();
        for (Channel c : raw) {
            String id = playlistOf(c.key);
            Integer n = per.get(id);
            per.put(id, n == null ? 1 : n + 1);
        }
        perPlaylist = per;
        rawAll = Collections.unmodifiableList(new ArrayList<>(raw));
        // The playlists switched off (Show in Homefield) kept, but out of every list.
        plain = Collections.unmodifiableList(new ArrayList<>(merged(shownOnly(raw, Sources.hidden(app)))));
        build();
        fingerprint = fp;
        guideUrl = gUrl == null ? "" : gUrl;
        loadedAt = at;
        matches.clear();
    }

    /**
     * The channels as the family has them, from the playlists' (plain): one row per channel (Versions), their own names
     * and logos (ChannelEdits), the names without their quality for a channel shown as one row; then the indexes.
     */
    private synchronized void build() {
        List<Channel> base = plain;
        Groups.load(app);
        ChannelEdits.State ed = ChannelEdits.state(app);
        int size = base.size();
        Names.Info[] in = new Names.Info[size];
        for (int i = 0; i < size; i++) in[i] = Names.info(base.get(i).playlistName, base.get(i).group);
        int[][] fam = ed.merge ? Versions.group(base, in) : new int[size][];
        List<Channel> dressed = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            Channel c = base.get(i);
            List<String> ks = new ArrayList<>(3);
            ks.add(c.key);
            if (fam[i] != null) for (int p : fam[i]) if (p != i) ks.add(base.get(p).key);
            String own = ChannelEdits.State.first(ed.names, ks), logo = ChannelEdits.State.first(ed.logos, ks);
            String title = fam[i] != null ? Versions.title(base.get(fam[i][0]).playlistName) : null;
            String name = ChannelEdits.shown(c.playlistName, own, title);
            String shownLogo = logo != null ? logo : c.playlistLogo;
            dressed.add(name.equals(c.name) && shownLogo.equals(c.logo) ? c : c.dressed(name, shownLogo));
        }
        // The logos picked from the catalogue or made here (ChannelLogos) over everything else.
        List<Channel> ch = Collections.unmodifiableList(new ArrayList<>(ChannelLogos.apply(app, dressed, new HashMap<>())));
        String[] low = new String[ch.size()];
        String[] sorts = new String[ch.size()];
        String[] hk = new String[ch.size()];
        Map<String, Integer> keys = new HashMap<>(ch.size() * 2);
        Map<String, List<Integer>> names = new HashMap<>(ch.size() * 2);
        LinkedHashMap<String, Boolean> gs = new LinkedHashMap<>();
        for (int i = 0; i < ch.size(); i++) {
            Channel c = ch.get(i);
            sorts[i] = Names.plain(c.name).toLowerCase(Locale.ROOT);
            // Found by search under its own name and the playlist's.
            low[i] = c.name.equals(c.playlistName) ? sorts[i] : sorts[i] + "\n" + Names.plain(c.playlistName).toLowerCase(Locale.ROOT);
            hk[i] = Hidden.key(c);
            keys.put(c.key, i);
            if (!in[i].key.isEmpty()) {
                List<Integer> l = names.get(in[i].key);
                if (l == null) names.put(in[i].key, l = new ArrayList<>(2));
                l.add(i);
            }
            if (!c.group.isEmpty()) gs.put(c.group, Boolean.TRUE);
        }
        Map<String, int[]> idx = new HashMap<>(names.size() * 2);
        for (Map.Entry<String, List<Integer>> e : names.entrySet()) {
            int[] a = new int[e.getValue().size()];
            for (int i = 0; i < a.length; i++) a[i] = e.getValue().get(i);
            idx.put(e.getKey(), a);
        }
        lower = low;
        sortNames = sorts;
        infos = in;
        hideKeys = hk;
        families = fam;
        boolean[] own = Hidden.mask(hk, Hidden.keys(app));
        boolean[] m = withGroups(own, ch, Groups.hidden(app));
        boolean[] r = rows(ch, fam, m, ed.picks);
        int vis = 0;
        for (int i = 0; i < m.length; i++) if (!m[i] && r[i]) vis++;
        ownHidden = own;
        hidden = m;
        rows = r;
        visible = vis;
        byKey = keys;
        byName = idx;
        groups = Collections.unmodifiableList(new ArrayList<>(gs.keySet()));
        channels = ch;
    }

    /** The guide read again (in the background, after the channels): only the playlist's channels, a 13 hour window. */
    void refreshGuide() {
        refreshGuide(null);
    }

    /**
     * A guide read whole reaches 12 hours on; while it was read less than this long ago, its servers are asked with what
     * they said then (a 304, or the same guide again, keeps the one on the phone: it still reaches 9 hours on).
     */
    static final long GUIDE_FRESH_MS = 3 * 3600_000L;

    /** As above, timed for an update's log line (null: on its own). */
    private void refreshGuide(UpdateLog log) {
        String urls = guideUrl;
        if (urls.isEmpty() || channels.isEmpty() || !guideBusy.compareAndSet(false, true)) {
            if (log != null) log.end(GUIDE);
            return;
        }
        App.io.execute(() -> {
            long t0 = UpdateLog.now();
            try {
                Map<String, List<String>> ids = new HashMap<>(), names = new HashMap<>();
                for (Channel main : channels) {
                    // A channel's guide by its own guide id, or one of its backups' (another playlist's guide may have it).
                    List<Channel> all = new ArrayList<>(1 + main.alternates.size());
                    all.add(main);
                    all.addAll(main.alternates);
                    boolean named = false;
                    for (Channel c : all) {
                        if (!c.tvgId.isEmpty()) {
                            String k = c.tvgId.toLowerCase(Locale.ROOT);
                            List<String> l = ids.get(k);
                            if (l == null) ids.put(k, l = new ArrayList<>(1));
                            if (!l.contains(main.key)) l.add(main.key);
                        } else if (!named) {
                            named = true;
                            String k = Names.key(c.playlistName);
                            if (k.isEmpty()) continue;
                            List<String> l = names.get(k);
                            if (l == null) names.put(k, l = new ArrayList<>(1));
                            if (!l.contains(main.key)) l.add(main.key);
                        }
                    }
                }
                // Each playlist's guide, the first to have a channel giving its programmes.
                Map<String, Guide.Schedule> g = new HashMap<>();
                IOException last = null;
                long now = System.currentTimeMillis();
                android.content.SharedPreferences p = app.getSharedPreferences("live_lists", Context.MODE_PRIVATE);
                String sig = Fetch.key(urls + "|" + fingerprint);
                // The servers asked with what they said last time while the guide on the phone is theirs and new enough.
                boolean ask = !guide.isEmpty() && now - guideAt < GUIDE_FRESH_MS && guideKept()
                        && sig.equals(p.getString("guideUrls", ""));
                List<String> list = new ArrayList<>();
                for (String url : urls.split(" ")) if (!url.isEmpty() && !list.contains(url)) list.add(url);
                List<Fetch.Answer> got = new ArrayList<>();
                boolean same = ask;
                for (int pass = 0; pass < 2; pass++) {
                    boolean again = false;
                    for (String url : list) {
                        try (Fetch.Answer a = Fetch.get(app, url, null, pass == 0 && ask)) {
                            got.add(a);
                            if (a.notModified) {
                                if (log != null) log.notModified();
                                again = true;
                                continue;
                            }
                            for (Map.Entry<String, Guide.Schedule> e : Guide.read(a.body, ids, names, now).entrySet()) {
                                if (!g.containsKey(e.getKey())) g.put(e.getKey(), e.getValue());
                            }
                            Fetch.finish(a);
                            same &= Fetch.same(app, a);
                        } catch (IOException e) {
                            last = e;
                            same = false;
                        }
                    }
                    // Every server said nothing changed (or gave the same guide again): the phone's guide stays as it is.
                    if (same || !again) break;
                    // Some changed, some said not: the guide is made of them all, in their order, so all read whole again.
                    g.clear();
                    got.clear();
                    last = null;
                }
                long bytes = 0;
                for (Fetch.Answer a : got) bytes += a.bytes();
                if (log != null) log.step(GUIDE, "get", UpdateLog.now() - t0, UpdateLog.size(bytes));
                if (same) {
                    if (log != null) log.unchanged(GUIDE);
                } else {
                    if (g.isEmpty() && last != null) throw last;
                    long t = UpdateLog.now();
                    guide = g;
                    guideAt = System.currentTimeMillis();
                    reindex();
                    writeGuide();
                    if (log != null) log.step(GUIDE, "store", UpdateLog.now() - t, null);
                    changed();
                }
                for (Fetch.Answer a : got) Fetch.keep(app, a);
                p.edit().putString("guideUrls", sig).apply();
                if (log != null) log.count(GUIDE, "n=" + guide.size());
            } catch (IOException | RuntimeException e) {
                // The channels play without it; tried again at the next refresh.
                android.util.Log.w("LiveTv", "guide not read: " + e.getClass().getSimpleName());
            } finally {
                guideBusy.set(false);
                if (log != null) log.end(GUIDE);
            }
        });
    }

    // ---- the disk copy (the app's private files) --------------------------------------------------------------------

    private File file(String name) {
        File dir = new File(app.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, name);
    }

    private static String cell(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private void writeCache() {
        File f = file("channels.tsv"), tmp = file("channels.tsv.tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 64 * 1024)) {
            w.write("v1\t" + fingerprint + "\t" + loadedAt + "\t" + cell(guideUrl) + "\n");
            // Each channel with its backups after it: read back, they are made one again (merged). As the playlists give
            // them: the family's names and logos are made again from ChannelEdits.
            // Every channel as the playlists gave them (the hidden playlists' too); read back, made one again.
            boolean raw = !rawAll.isEmpty();
            for (Channel main : raw ? rawAll : plain) {
                List<Channel> all = new ArrayList<>(1 + (raw ? 0 : main.alternates.size()));
                all.add(main);
                if (!raw) all.addAll(main.alternates);
                for (Channel c : all) {
                    w.write(cell(c.key) + "\t" + cell(c.playlistName) + "\t" + cell(c.group) + "\t" + cell(c.playlistLogo) + "\t" + cell(c.url) + "\t"
                            + cell(c.tvgId) + "\t" + cell(c.userAgent) + "\t" + cell(c.referrer) + "\t" + c.number + "\n");
                }
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    private void writeGuide() {
        try {
            GuideCopy.write(file(GUIDE_COPY), fingerprint, guideAt, guide, System.currentTimeMillis());
            //noinspection ResultOfMethodCallIgnored
            file("guide.tsv").delete();
            return;
        } catch (IOException e) {
            // the text copy as before
        }
        writeGuideText();
    }

    /** The guide's text copy (guide.tsv): only when the binary one couldn't be written. */
    private void writeGuideText() {
        File f = file("guide.tsv"), tmp = file("guide.tsv.tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 64 * 1024)) {
            // v3: each programme's picture after its description; v4: then its kind (PicSources.categoryCode).
            w.write("v4\t" + fingerprint + "\t" + guideAt + "\n");
            for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) {
                Guide.Schedule s = e.getValue();
                for (int i = 0; i < s.start.length; i++) {
                    w.write(cell(e.getKey()) + "\t" + s.start[i] + "\t" + s.stop[i] + "\t" + cell(s.title[i]) + "\t"
                            + cell(s.desc[i]) + "\t" + cell(s.pic(i)) + "\t" + s.kindCode(i) + "\n");
                }
            }
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    private void readCache() {
        if (!readChannels()) return;
        readGuide(fingerprint);
        reindex();
    }

    /** The channels' disk copy read (the guide's after: readGuide), true when there was one for these playlists. */
    private boolean readChannels() {
        if (Sources.inUse(app).isEmpty()) return false;
        String fp = Sources.fingerprint(app);
        File f = file("channels.tsv");
        if (!f.exists()) return false;
        List<Channel> list = new ArrayList<>();
        String gUrl = "";
        long at = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            String head = r.readLine();
            String[] h = head == null ? new String[0] : head.split("\t", -1);
            if (h.length < 3 || !"v1".equals(h[0]) || !fp.equals(h[1])) return false;
            // Read again since with nothing new (the copy not written again): when that was.
            at = Math.max(Long.parseLong(h[2]), app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).getLong(LOADED_AT, 0));
            gUrl = h.length > 3 ? h[3] : "";
            String[] c = new String[9];
            for (String line; (line = r.readLine()) != null; ) {
                if (cells(line, c) < 9) continue;
                list.add(new Channel(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], number(c[8])));
            }
        } catch (IOException | NumberFormatException e) {
            return false;
        }
        apply(list, fp, gUrl, at);
        // Kept by a version before the provider's order counted: kept in it from now on.
        if (providerOrder(list) != list) writeCache();
        reindex();
        return true;
    }

    /** Pure: a line's tab-separated cells into out (as many as fit), how many it has; no array made a line. */
    static int cells(String line, String[] out) {
        int n = 0, from = 0;
        while (n < out.length) {
            int tab = line.indexOf('\t', from);
            out[n++] = tab < 0 ? line.substring(from) : line.substring(from, tab);
            if (tab < 0) return n;
            from = tab + 1;
        }
        return n + 1;
    }

    /** A programme's kind as kept (its code), 0 for none or anything else. */
    private static byte kindOf(String s) {
        try {
            return Byte.parseByte(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void readGuide(String fp) {
        long t = UpdateLog.now(), now = System.currentTimeMillis();
        // A text copy there is newer than any binary one (writing the binary takes the text away).
        GuideCopy.Got got = file("guide.tsv").exists() ? null : GuideCopy.read(file(GUIDE_COPY), fp, now - Guide.BEHIND_MS);
        if (got != null) {
            guide = got.guide;
            guideAt = got.at;
            StartClock.note("cache.guide", UpdateLog.now() - t);
            return;
        }
        readGuideText(fp);
        StartClock.note("cache.guide.tsv", UpdateLog.now() - t);
        if (!guide.isEmpty() && file("guide.tsv").exists()) {
            try {
                GuideCopy.write(file(GUIDE_COPY), fp, guideAt, guide, now);
                //noinspection ResultOfMethodCallIgnored
                file("guide.tsv").delete();
            } catch (IOException ignored) {
                // read from the text copy again next time
            }
        }
    }

    private void readGuideText(String fp) {
        File f = file("guide.tsv");
        if (!f.exists()) return;
        Map<String, Guide.Builder> b = new HashMap<>();
        PicLinks.Builder links = new PicLinks.Builder();
        long at;
        long now = System.currentTimeMillis();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            String head = r.readLine();
            String[] h = head == null ? new String[0] : head.split("\t", -1);
            // v1 had no descriptions, v2 no pictures.
            boolean v4 = h.length >= 3 && "v4".equals(h[0]), v3 = v4 || h.length >= 3 && "v3".equals(h[0]);
            boolean v2 = v3 || h.length >= 3 && "v2".equals(h[0]);
            if (h.length < 3 || !(v2 || "v1".equals(h[0])) || !fp.equals(h[1])) return;
            at = Long.parseLong(h[2]);
            Map<String, String> pool = new HashMap<>();
            for (String line; (line = r.readLine()) != null; ) {
                String[] c = line.split("\t", v4 ? 7 : v3 ? 6 : v2 ? 5 : 4);
                if (c.length < 4) continue;
                long stop = Long.parseLong(c[2]);
                if (stop < now - Guide.BEHIND_MS) continue;
                Guide.Builder bl = b.get(c[0]);
                if (bl == null) b.put(c[0], bl = new Guide.Builder());
                bl.add(Long.parseLong(c[1]), stop, shared(pool, c[3]), c.length > 4 ? shared(pool, c[4]) : "",
                        c.length > 5 ? links.add(c[5]) : -1, c.length > 6 ? kindOf(c[6]) : 0);
            }
        } catch (IOException | NumberFormatException e) {
            return;
        }
        PicLinks all = links.build();
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (Map.Entry<String, Guide.Builder> e : b.entrySet()) g.put(e.getKey(), e.getValue().build(all));
        guide = g;
        guideAt = at;
    }

    private static String shared(Map<String, String> pool, String s) {
        if (s.isEmpty()) return "";
        String had = pool.get(s);
        if (had != null) return had;
        pool.put(s, s);
        return s;
    }

    /** The guide's search index for the channels as they are now (after either changes). */
    private synchronized void reindex() {
        List<Channel> ch = channels;
        Map<String, Guide.Schedule> g = guide;
        Guide.Schedule[] s = new Guide.Schedule[ch.size()];
        if (!g.isEmpty()) for (int i = 0; i < s.length; i++) s[i] = g.get(ch.get(i).key);
        programmes = new ProgrammeSearch.Index(ch, s);
    }

    // ---- the tests ------------------------------------------------------------------------------------------

    /** Tests: as a new start of the app: nothing read yet (the disk copies read again on the next ensure()). */
    static void forgetRead(Library l) {
        synchronized (l) {
            l.read = false;
            l.guide = Collections.emptyMap();
            l.guideAt = 0;
        }
    }

    /** Tests: when the channels were read from their providers, as if it were then. */
    static void setLoadedAtForTests(Library l, long at) {
        l.loadedAt = at;
        l.app.getSharedPreferences("live_lists", Context.MODE_PRIVATE).edit().putLong(LOADED_AT, at).apply();
    }

    static File fileOf(Library l, String name) {
        return l.file(name);
    }

    // ---- listeners ------------------------------------------------------------------------------------------

    public void addListener(Runnable r) { listeners.add(r); }

    public void removeListener(Runnable r) { listeners.remove(r); }

    private void changed() {
        for (Runnable r : listeners) App.main.post(r);
    }

    /**
     * The playlists were renamed or put in another order (Settings): the screens that list them are told, as for any
     * change. Nothing is read or made again for it.
     */
    public void listed() {
        changed();
    }
}
