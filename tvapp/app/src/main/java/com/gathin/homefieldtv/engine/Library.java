package com.gathin.homefieldtv.engine;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonToken;

import com.gathin.broadcast.PlaylistFault;
import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.prefs.GuidePrefs;
import com.gathin.homefieldtv.prefs.Parental;
import com.gathin.homefieldtv.prefs.Shown;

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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Live TV's channels and guide from the family's own playlists: read from the providers off the main thread, kept on
 * disk in the app's private files (drawn at once next time), the channels again after a day and the guide after six
 * hours. A channel in more than one playlist is shown once, the others' copies its backups. Also keeps the TV's
 * favourite channels and the last one watched (the mini TV starts on it).
 *
 * <p>With tens of thousands of channels nothing the screens ask for here goes through them all on the main thread:
 * what a load gives is worked out once as it is read (Lists.Index: each channel's guide category, its place, the
 * groups), and the lists the screens show (Lists: Settings → Categories and Parental control applied, with each
 * channel's place in them and the channels by number) are made off the main thread, again whenever what is hidden or
 * locked changes. The screens read them at once (Lineup) and are told (the listeners) when new ones are in.
 *
 * <p>One row per channel (Settings › Channels &amp; categories, on as it comes): a channel's quality versions in its
 * category (Versions) are one channel in every list, shown as its best version the family didn't hide (row()), its
 * others its Quality choice (versions()). What is kept by a channel's key follows the channel: a favourite on any
 * version is the channel's, the recent channels, the last one, History and reminders find its row (byKey), and a version
 * without the guide shows another version's programmes (schedule()).
 */
public final class Library {
    public static final String ALL = "", FAVOURITES = "★";
    /** Home's rows of channels: the most on now, and the most of them sport. */
    public static final int ON_NOW = 24, SPORT_ON_NOW = 16;
    // How often the playlists and the guide are read again: Settings → Guide (GuidePrefs; as it came, a day and 6 hours).
    private static Library instance;

    private final Context app;
    /** The channels as last read with what is worked out from them, and the lists the screens show: put in place at once. */
    private volatile Lists current = Lists.EMPTY;
    /** The channels as the playlists gave them, before the same channel in several was made one (merged): each playlist's own. */
    private volatile List<Channel> raw = Collections.emptyList();
    /** The playlists switched off as last told (playlistsShown), else as Sources keeps them. */
    private volatile Set<String> hiddenNow;
    /** Each playlist's own list (playlist()), by its id, kept for the lists they were made from. */
    private volatile PlaylistsKept playlistKept;

    /** The playlists' own lists made for one version of the lists (every playlist kept, not only the last asked for). */
    private static final class PlaylistsKept {
        final Lists lists;
        final Map<String, Playlist> byId = new java.util.concurrent.ConcurrentHashMap<>();

        PlaylistsKept(Lists lists) {
            this.lists = lists;
        }
    }
    private final AtomicBoolean listing = new AtomicBoolean();
    private volatile Map<String, Guide.Schedule> guide = Collections.emptyMap();
    private volatile String fingerprint = "", guideUrl = "", status = "";
    /** Catch-up: {channels whose provider keeps an archive, the most days kept}. */
    private volatile int[] archive = {0, 0};
    private volatile long loadedAt, guideAt;
    private volatile boolean read;
    /** The guide was cut to the hours around now to give memory back (trim): read whole again from its disk copy. */
    private volatile boolean trimmed;
    /**
     * The guide's channels watched first (guideFirst) only, read from its disk copy as the app starts: the rest read after
     * on the quiet thread (restOfGuide), a channel a screen shows meanwhile read from the copy at once (wantGuide).
     */
    private volatile boolean guidePartial;
    /** Goes up each time the guide is put in place whole: a part read for an older one is not put in. */
    private volatile int guideGen;
    /** The rest of the guide being read from its disk copy (guideBusy says so). */
    private volatile boolean guideRest;
    /** Channels a screen showed before the rest of the guide was read: read from the copy at once (fillWanted). */
    private final Set<String> guideWanted = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Looked for in the copy and not there (for this guide): not looked for again. */
    private final Set<String> guideMissing = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final AtomicBoolean guideFilling = new AtomicBoolean();
    /**
     * The channels whose programmes the last guide read left out (hidden away: their category hidden, not a favourite or a
     * recent one, or the channel hidden by the family); one shown again reads the guide again (guideShown).
     */
    private volatile Set<String> guideLeftOut = Collections.emptySet();
    private final AtomicBoolean busy = new AtomicBoolean(), guideBusy = new AtomicBoolean();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    /** The favourites and the recent channels as last read from the TV's settings (read again once the kept line changes). */
    private volatile Picks favs = Picks.NONE, recents = Picks.NONE;
    /** The favourites' channels the lists keep, for one version of the favourites and of the lists. */
    private volatile Kept kept = Kept.NONE;
    /** Home's rows of channels on now (onNow), and who asked for them while they were being found. */
    private volatile OnNow onNow = OnNow.NONE;
    private final AtomicBoolean finding = new AtomicBoolean();
    private volatile Runnable onNowTold;

    /** Told on the main thread how a test or refresh went: the channel count, or an error to show. */
    public interface Callback {
        void done(int channels, String error);
    }

    /**
     * As Callback, for a playlist tried out: end is how the trial itself ended when it wasn't kept (the login refused,
     * no answer, an account that has ended: PlaylistStatus.state says which), else null (kept, or nothing was tried
     * because a read was under way).
     */
    public interface Tried {
        void done(int channels, String error, PlaylistStatus.Outcome end);
    }

    private Library(Context app) {
        // Channels merged by hand find the channels they stand for by their keys here.
        com.gathin.homefieldtv.prefs.Merges.lookup = this::exact;
        this.app = app;
    }

    public static synchronized Library get(Context c) {
        if (instance == null) {
            instance = new Library(c.getApplicationContext());
            // A category hidden or shown, a channel locked, the PIN entered: the lists made again at once, off the main thread.
            Shown.listen(instance::relist);
            // A hidden category shown again: the guide read again if its channels were left out of it.
            Shown.listen(instance::guideShown);
        }
        return instance;
    }

    /** Home's rows of channels: those with something on now (favourites first) and the sport among them. */
    public static final class OnNow {
        static final OnNow NONE = new OnNow(Collections.emptyList(), Collections.emptyList(), null, null, null, -1);

        public final List<Channel> channels, sport;
        final Lists lists;
        final Map<String, Guide.Schedule> guide;
        final Picks favourites;
        final long minute;

        OnNow(List<Channel> channels, List<Channel> sport, Lists lists, Map<String, Guide.Schedule> guide, Picks favourites, long minute) {
            this.channels = channels;
            this.sport = sport;
            this.lists = lists;
            this.guide = guide;
            this.favourites = favourites;
            this.minute = minute;
        }
    }

    /** Channel keys kept in the TV's settings, as read from that very line (read again only once it changes). */
    static final class Picks {
        static final Picks NONE = new Picks(null, Collections.emptyList());

        final String raw;
        final List<String> keys;
        final Set<String> set;

        Picks(String raw, List<String> keys) {
            this.raw = raw;
            this.keys = Collections.unmodifiableList(keys);
            this.set = new HashSet<>(keys);
        }
    }

    /** The favourites' channels the lists keep, and what they were made from. */
    private static final class Kept {
        static final Kept NONE = new Kept(null, null, Collections.emptyList());

        final Picks picks;
        final Lists lists;
        final List<Channel> channels;

        Kept(Picks picks, Lists lists, List<Channel> channels) {
            this.picks = picks;
            this.lists = lists;
            this.channels = channels;
        }
    }

    /** The lists for the channels as they are; made again off the main thread when what is hidden or locked has changed. */
    private Lists lists() {
        Lists l = current;
        // No channels, no lists to make (nor settings to read for them).
        if (!l.fresh() && !l.index.channels.isEmpty()) {
            relist();
            // Made at once in previews and tests; else these until the new ones are in (the screens are told then).
            l = current;
        }
        return l;
    }

    /** The lists made again for what is hidden and locked now: off the main thread (at once in previews), the screens told. */
    private void relist() {
        if (current.index.channels.isEmpty()) return;
        if (Exec.inline) {
            synchronized (this) {
                current = new Lists(current.index, Shown.filter(app));
            }
            return;
        }
        if (!listing.compareAndSet(false, true)) return;
        Exec.work(() -> {
            boolean made = false;
            try {
                for (int tries = 0; tries < 4; tries++) {
                    Lists was = current;
                    if (was.fresh() || was.index.channels.isEmpty()) break;
                    Lists l = new Lists(was.index, Shown.filter(app));
                    synchronized (this) {
                        // A load meanwhile brought lists of its own.
                        if (current == was) {
                            current = l;
                            made = true;
                        }
                    }
                }
            } finally {
                listing.set(false);
            }
            if (!current.fresh()) relist();
            if (made) {
                warmPlaylists();
                changed();
            }
        });
    }

    // ---- what the screens read ----------------------------------------------------------------------------------

    public boolean hasSource() { return !Sources.list(app).isEmpty(); }
    public boolean ready() { return !current.index.channels.isEmpty(); }
    public boolean busy() { return busy.get(); }
    public String status() { return status; }
    public int count() { return current.index.channels.size(); }
    /** Catch-up: {how many channels keep programmes, for up to how many days}. */
    public int[] archive() { return archive; }
    public boolean hasGuide() { return !guide.isEmpty(); }
    /** Settings → EPG: when the guide was last read (0: not yet), for how many channels, and whether it is being read. */
    public long guideAt() { return guideAt; }

    /**
     * The guide's size, for the memory log: {channels, programmes, characters of descriptions}, the programmes as held
     * (a schedule shared by several channels, the same guide channel in each playlist, counted once). Any thread.
     */
    public long[] guideSize() {
        Map<String, Guide.Schedule> g = guide;
        long n = 0, chars = 0;
        java.util.Set<Guide.Schedule> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Guide.Schedule s : g.values()) {
            if (!seen.add(s)) continue;
            n += s.start.length;
            for (String d : s.desc) chars += d.length();
        }
        return new long[]{g.size(), n, chars};
    }
    public int guideChannels() { return guide.size(); }
    public boolean guideBusy() { return guideBusy.get() || guideRest || guideFilling.get(); }

    /** Settings → EPG → Update EPG: the guide read again now (the channels as they are). */
    public void updateGuide() {
        refreshGuide(null, GUIDE_MANUAL);
        changed();
    }

    /** Settings → EPG → Clear EPG: the guide kept on this TV let go, until it is read again. */
    public void clearGuideNow() {
        clearGuide();
        changed();
    }
    /** The playlist's own groups, in first-seen order. */
    public List<String> groups() { return current.index.groups; }
    /** How many channels each group has, hidden ones too (Settings → Categories), counted as they were read. */
    public Map<String, Integer> groupSizes() { return current.index.sizes; }
    /**
     * The channels the screens list: without hidden categories and channels locked away (Settings → Categories and
     * Parental control, prefs.Shown). Made off the main thread, read at once.
     */
    public List<Channel> all() { return lists().all; }
    /** Every channel, hidden ones too (a channel's other copies, its quality levels). */
    public List<Channel> every() { return current.index.channels; }

    // ---- one playlist at a time (the TV guide: "separate playlists rather than combining them as one") -------------------

    /**
     * One playlist's own channels as the guide lists them, never mixed with another's: its listed channels in its own
     * order (its provider's, or the sorting the family chose: never where the same channel stands in another playlist),
     * each its own playlist's copy (the same channel in an earlier playlist was made one with it for the other screens,
     * merged: here it is that playlist's own again, its own name, group, logo, guide and number); each one's number (the
     * playlist's own, else its place in the playlist) and guide category.
     */
    public static final class Playlist {
        public final String id;
        public final List<Channel> all;
        final int[] numbers;
        final byte[] genre;
        /** Each one's place in its playlist as the provider gave it (a channel in several qualities: its first version's). */
        final int[] first;
        final Lists lists;
        /** Its groups that have channels listed, in the provider's order. */
        public final List<String> groups;
        private final boolean[] kinds;

        Playlist(String id, List<Channel> all, int[] numbers, byte[] genre, int[] first, List<String> groups, Lists lists) {
            this.id = id;
            this.all = all;
            this.numbers = numbers;
            this.genre = genre;
            this.first = first;
            this.lists = lists;
            this.groups = groups;
            kinds = new boolean[Genres.ORDER.size()];
            for (int i = 0; i < all.size(); i++) {
                if (genre[i] >= 0 && genre[i] < kinds.length) kinds[genre[i]] = true;
            }
        }

        /** Whether one of the guide's categories (Genres) has channels of it. */
        public boolean hasGenre(String g) {
            int k = Genres.index(g);
            return k >= 0 && k < kinds.length && kinds[k];
        }
    }

    /** The later playlists' own copies of channels made one with an earlier playlist's (merged), by key; made once a load. */
    private volatile Map<String, Channel> copies;

    private Map<String, Channel> copies() {
        Map<String, Channel> m = copies;
        if (m != null) return m;
        m = new HashMap<>();
        for (Channel c : current.index.channels) for (Channel a : c.alternates) m.put(a.key, a);
        copies = m;
        return m;
    }

    /** Each later playlist's copy (its key) and the channel it was made one with (merged), for the index it was read from. */
    private static final class MergedInto {
        final Lists.Index index;
        final Map<String, Channel> into;

        MergedInto(Lists.Index index, Map<String, Channel> into) {
            this.index = index;
            this.into = into;
        }
    }

    private volatile MergedInto mergedInto;

    /**
     * The channel a later playlist's copy ("p1:…") was made one with, or null when the key is no such copy. The guide is
     * kept by the merged channel's key (its own and its copies' tvg-ids lead there), so a copy finds its programmes here.
     */
    Channel mergedInto(String key) {
        if (key == null) return null;
        Lists.Index ix = current.index;
        MergedInto m = mergedInto;
        if (m == null || m.index != ix) {
            Map<String, Channel> into = new HashMap<>();
            for (Channel c : ix.channels) for (Channel a : c.alternates) if (!into.containsKey(a.key)) into.put(a.key, c);
            mergedInto = m = new MergedInto(ix, into);
        }
        return m.into.get(key);
    }

    /** The playlist's channels (Playlist), made once for the lists as they are now and kept; at once after. */
    public Playlist playlist(String id) {
        Lists l = lists();
        PlaylistsKept kept = playlistKept;
        if (kept == null || kept.lists != l) playlistKept = kept = new PlaylistsKept(l);
        Playlist p = kept.byId.get(id);
        if (p != null) return p;
        p = makePlaylist(l, id);
        kept.byId.put(id, p);
        return p;
    }

    /**
     * Several playlists shown: each one's own list made now, for lists just made (off the main thread, before the screens
     * are told), so the guide's sections and channel up and down find them made rather than going through every channel.
     */
    private void warmPlaylists() {
        if (current.index.channels.isEmpty()) return;
        List<Sources.Entry> shown = Sources.visible(app);
        if (shown.size() < 2) return;
        long t0 = System.nanoTime();
        for (Sources.Entry e : shown) playlist(e.id);
        Perf.ms("library.playlists", (System.nanoTime() - t0) / 1_000_000L, shown.size() + " playlists");
    }

    /** Tests: how many playlists' own lists have been made. */
    private final java.util.concurrent.atomic.AtomicInteger playlistsMade = new java.util.concurrent.atomic.AtomicInteger();

    public int playlistsMade() {
        return playlistsMade.get();
    }

    private Playlist makePlaylist(Lists l, String id) {
        playlistsMade.incrementAndGet();
        Lists.Index ix = l.index;
        List<Channel> source = raw;
        // Each channel's place in its own playlist, for its number when the playlist gives none.
        java.util.IdentityHashMap<Channel, Integer> place = new java.util.IdentityHashMap<>();
        int n = 0;
        for (Channel c : source) if (playlistOf(c.key).equals(id)) place.put(c, n++);
        List<Channel> out = new ArrayList<>();
        List<Integer> nums = new ArrayList<>();
        List<Byte> kinds = new ArrayList<>();
        for (Channel row : l.all) {
            int e = ix.find(row);
            if (playlistOf(row.key).equals(id)) {
                add(out, nums, kinds, row, place, e >= 0 ? ix.genre[e] : (byte) Genres.index(Genres.of(row.group, row.name)));
                continue;
            }
            // Made one with a channel of an earlier playlist: this playlist's own copy, where that channel is.
            for (Channel a : row.alternates) {
                if (!playlistOf(a.key).equals(id) || !place.containsKey(a) || !Shown.listed(app, a)) continue;
                String g = Genres.byWords(a.name);
                add(out, nums, kinds, a, place, (byte) Genres.index(g != null ? g : Genres.of(a.group, "")));
                break;
            }
        }
        int m = out.size();
        int[] na = new int[m], fa = new int[m];
        byte[] ga = new byte[m];
        for (int i = 0; i < m; i++) {
            na[i] = nums.get(i);
            ga[i] = kinds.get(i);
            fa[i] = firstPlace(out.get(i), place);
        }
        // Its own order: the rows above only say which of its channels are listed (they stand where an earlier playlist's
        // copy of the same channel is); its provider's order, else the sorting the family chose, says where.
        Integer[] provider = byPlace(fa);
        LinkedHashSet<String> gs = new LinkedHashSet<>();
        for (int q : provider) if (!out.get(q).group.isEmpty()) gs.add(out.get(q).group);
        ChannelEdits.Snapshot e = l.filter == null ? null : l.filter.edits;
        int mode = e == null ? ChannelEdits.PLAYLIST : e.sort;
        Integer[] order = mode == ChannelEdits.PLAYLIST ? provider : ordered(out, na, fa, mode, e, groupRanks(gs, e, mode));
        List<Channel> all = new ArrayList<>(m);
        int[] na2 = new int[m], fa2 = new int[m];
        byte[] ga2 = new byte[m];
        for (int i = 0; i < m; i++) {
            int q = order[i];
            all.add(out.get(q));
            na2[i] = na[q];
            ga2[i] = ga[q];
            fa2[i] = fa[q];
        }
        return new Playlist(id, Collections.unmodifiableList(all), na2, ga2, fa2, Collections.unmodifiableList(new ArrayList<>(gs)), l);
    }

    /** Where a channel first comes in its own playlist (one in several qualities: its first version), from place. */
    private static int firstPlace(Channel c, Map<Channel, Integer> place) {
        Integer at = place.get(c);
        int f = at == null ? Integer.MAX_VALUE : at;
        Versions v = Versions.of(c);
        if (v != null) {
            for (Channel o : v.all) {
                Integer q = place.get(o);
                if (q != null) f = Math.min(f, q);
            }
        }
        return f;
    }

    /** Pure: the places 0..n-1 by first (the provider's order). */
    static Integer[] byPlace(int[] first) {
        Integer[] o = new Integer[first.length];
        for (int i = 0; i < o.length; i++) o[i] = i;
        java.util.Arrays.sort(o, (x, y) -> Integer.compare(first[x], first[y]));
        return o;
    }

    /** Manual over a whole playlist: its groups in the family's order of them (Categories), the rest in the provider's. */
    private static Map<String, Integer> groupRanks(java.util.Collection<String> groups, ChannelEdits.Snapshot e, int mode) {
        if (e == null || mode != ChannelEdits.MANUAL) return null;
        Map<String, Integer> rank = new HashMap<>();
        for (String g : e.groupOrder) if (!rank.containsKey(g)) rank.put(g, rank.size());
        for (String g : groups) if (!rank.containsKey(g)) rank.put(g, rank.size());
        return rank;
    }

    /**
     * Pure: one playlist's channels (with their numbers and first places) in a sorting's order, as Lists sorts all of
     * them: by the name shown (the family's own where given), by number (its own, else its place), or manual (each one's
     * place as Move channel left it, the others after; over a whole playlist, the groups in groupRank's order first);
     * the provider's order otherwise, and for ties.
     */
    static Integer[] ordered(List<Channel> cs, int[] nums, int[] first, int mode, ChannelEdits.Snapshot e, Map<String, Integer> groupRank) {
        int m = cs.size();
        Integer[] o = new Integer[m];
        for (int i = 0; i < m; i++) o[i] = i;
        java.util.Comparator<Integer> by;
        switch (mode) {
            case ChannelEdits.NAME: {
                String[] key = new String[m];
                for (int i = 0; i < m; i++) {
                    Channel c = cs.get(i);
                    String own = e == null ? null : e.nameOf(c);
                    key[i] = Names.plain(own != null ? own : c.name).toLowerCase(Locale.ROOT);
                }
                by = (x, y) -> key[x].compareTo(key[y]);
                break;
            }
            case ChannelEdits.NUMBER:
                by = (x, y) -> Integer.compare(nums[x] > 0 ? nums[x] : Integer.MAX_VALUE, nums[y] > 0 ? nums[y] : Integer.MAX_VALUE);
                break;
            case ChannelEdits.MANUAL: {
                long[] key = new long[m];
                for (int i = 0; i < m; i++) {
                    Channel c = cs.get(i);
                    Integer r = groupRank == null ? null : groupRank.get(c.group);
                    int at = e == null ? -1 : e.placeOf(c);
                    key[i] = (long) (groupRank == null ? 0 : r == null ? Integer.MAX_VALUE : r) << 32 | (at < 0 ? Integer.MAX_VALUE : at);
                }
                by = (x, y) -> Long.compare(key[x], key[y]);
                break;
            }
            default:
                by = (x, y) -> 0;
                break;
        }
        java.util.Comparator<Integer> then = by;
        java.util.Arrays.sort(o, (x, y) -> {
            int c = then.compare(x, y);
            return c != 0 ? c : Integer.compare(first[x], first[y]);
        });
        return o;
    }

    private static void add(List<Channel> out, List<Integer> nums, List<Byte> kinds, Channel c, Map<Channel, Integer> place, byte genre) {
        // A channel already there (the same copy kept under two rows) once.
        for (int i = out.size() - 1; i >= 0 && i >= out.size() - 4; i--) if (out.get(i) == c) return;
        Integer at = place.get(c);
        out.add(c);
        nums.add(c.number > 0 ? c.number : at == null ? 0 : at + 1);
        kinds.add(genre);
    }

    /**
     * A list of one playlist's channels, with where each is (and each one's number in it): all of them (group and genre
     * null), a group's or one of the guide's categories'.
     */
    public Lineup playlistLineup(String id, String group, String genre) {
        Playlist p = playlist(id);
        if (group == null && genre == null) return new Lineup(p.lists, Lineup.FEW, "", -1, p.all, p.numbers);
        int k = genre == null ? -1 : Genres.index(genre);
        List<Channel> out = new ArrayList<>();
        List<Integer> nums = new ArrayList<>(), firsts = new ArrayList<>();
        for (int i = 0; i < p.all.size(); i++) {
            Channel c = p.all.get(i);
            if (group != null ? !group.equals(c.group) : p.genre[i] != k) continue;
            out.add(c);
            nums.add(p.numbers[i]);
            firsts.add(p.first[i]);
        }
        int[] na = new int[nums.size()], fa = new int[firsts.size()];
        for (int i = 0; i < na.length; i++) {
            na[i] = nums.get(i);
            fa[i] = firsts.get(i);
        }
        // A group with its own Sort channels (Move channel makes it Manual): in that order, as Library.group has it.
        ChannelEdits.Snapshot e = p.lists.filter == null ? null : p.lists.filter.edits;
        int own = e == null || group == null ? -1 : e.sortOf(group);
        if (own >= 0 && own != e.sort) {
            Integer[] o = own == ChannelEdits.PLAYLIST ? byPlace(fa) : ordered(out, na, fa, own, e, null);
            List<Channel> s = new ArrayList<>(o.length);
            int[] sn = new int[o.length];
            for (int i = 0; i < o.length; i++) {
                s.add(out.get(o[i]));
                sn[i] = na[o[i]];
            }
            out = s;
            na = sn;
        }
        return new Lineup(p.lists, Lineup.FEW, "", -1, Collections.unmodifiableList(out), na);
    }

    /** All the channels listed, with where each is. */
    public Lineup lineup() {
        Lists l = lists();
        return new Lineup(l, Lineup.EVERY, "", -1, l.all);
    }

    /** A group's listed channels (none for a hidden group), with where each is. */
    public Lineup group(String group) {
        Lists l = lists();
        List<Channel> g = group == null ? null : l.groups.get(group);
        return g == null ? Lineup.NONE : new Lineup(l, Lineup.GROUP, group, -1, g);
    }

    /** One of the guide's categories (Genres) with its listed channels, with where each is. */
    public Lineup genre(String genre) {
        Lists l = lists();
        int g = Genres.index(genre);
        return g < 0 ? Lineup.NONE : new Lineup(l, Lineup.KIND, "", g, l.genres.get(g));
    }

    /** A short list of channels (the favourites, the recent ones), with where each is. */
    public Lineup lineup(List<Channel> few) {
        return new Lineup(lists(), Lineup.FEW, "", -1, few == null ? Collections.<Channel>emptyList() : few);
    }

    /** The groups that have listed channels, in the order they first come (the unnamed group too): Live TV's rows. */
    public List<String> rowGroups() { return lists().groupOrder; }

    /**
     * Every channel (hidden ones too) whose name reads as this one does (Names.key: "UK: KESTREL SPORTS 1 FHD" as
     * "Kestrel Sports 1"), in the list's order. The first ask after a load reads every name once: off the main thread
     * only.
     */
    public List<Channel> named(String name) {
        return withKey(Names.key(name));
    }

    /** Every channel (hidden ones too) whose name's key (Names.key) is this one, in the list's order. As named(). */
    public List<Channel> withKey(String key) {
        List<Channel> l = key == null || key.isEmpty() ? null : current.index.byName().get(key);
        return l == null ? Collections.<Channel>emptyList() : Collections.unmodifiableList(l);
    }

    /**
     * As named(), without making the index of every name when it isn't made yet (it is kept in memory once made): only
     * the names with the name's own word in them (Names.hint) are read, a quick pass over the plain names the lists keep.
     * The index when it is made, or the name has no such word. Off the main thread.
     */
    public List<Channel> sameName(String name) {
        String k = Names.key(name);
        if (k.isEmpty()) return Collections.emptyList();
        Lists.Index ix = current.index;
        String hint = ix.byNameMade() ? null : Names.hint(name);
        if (hint == null) return withKey(k);
        List<Channel> out = new ArrayList<>();
        for (int i = 0; i < ix.channels.size(); i++) {
            if (ix.lower[i].contains(hint) && k.equals(Names.key(ix.channels.get(i).name))) out.add(ix.channels.get(i));
        }
        return Collections.unmodifiableList(out);
    }

    /** Every name's key the channels have (ChannelMatch's looser readings). As named(): off the main thread the first time. */
    public java.util.Collection<String> nameKeys() {
        return Collections.unmodifiableSet(current.index.byName().keySet());
    }

    /** Whether every channel's name has been read since the channels were (named() is then a lookup: at once). */
    public boolean namesRead() {
        return current.index.byNameMade();
    }

    /** Whether a channel is in the lists (not hidden, not locked away), as the lists made last say. At once. */
    public boolean listed(Channel c) {
        Lists l = lists();
        int e = l.index.find(c);
        return e >= 0 && l.at[e] >= 0;
    }

    /**
     * Channel up or down from a channel through the lists, past those that need the PIN, as Shown.step goes: from
     * itself when there is no other; the first (or last) when it isn't listed; null when nothing is. At once.
     */
    public Channel step(Channel from, int dir) {
        // Several playlists shown, each its own list (the guide's sections): up and down through the playing channel's
        // playlist in the order it shows, never into another's.
        if (from != null && Sources.visible(app).size() > 1) {
            List<Channel> mine = playlist(playlistOf(from.key)).all;
            for (Channel c : mine) {
                if (c.key.equals(from.key)) return Shown.step(mine, from, dir, ch -> Parental.blocks(app, ch));
            }
        }
        return lists().step(from, dir);
    }

    /**
     * The channel the mini TV may start by itself (Shown.playable): the one asked for when nothing keeps it back, else
     * the first listed that needs no PIN; null when there is none. At once.
     */
    public Channel playable(Channel want) {
        want = row(want);
        if (want != null && Shown.listed(app, want) && !Parental.blocks(app, want)) return want;
        Lists l = lists();
        Channel c = l.first < 0 ? null : l.all.get(l.first);
        // Never one that needs the PIN now, even from lists not made again yet (the screens are told once they are).
        return c == null || Parental.blocks(app, c) ? null : c;
    }

    /** The first listed channel with this number, or null. At once. */
    /**
     * Whether a number typed so far (its digits, up to `most` long) could still go on to another channel's number: some
     * channel's number starts with these digits and is longer. A number that can't (typed 7 where there are no 70-79,
     * 700-799, ...) is tuned at once rather than after the remote's wait. Digits starting 0 always could.
     */
    public boolean numberGoesOn(String digits, int most) {
        if (digits == null || digits.isEmpty() || digits.charAt(0) == '0') return true;
        int d;
        try {
            d = Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return true;
        }
        Lists l = lists();
        long lo = d, span = 1;
        for (int n = digits.length() + 1; n <= most; n++) {
            lo *= 10;
            span *= 10;
            if (lo > Integer.MAX_VALUE) break;
            if (l.anyNumbered((int) lo, (int) Math.min(Integer.MAX_VALUE, lo + span - 1))) return true;
        }
        return false;
    }

    public Channel numbered(int number) {
        Lists l = lists();
        int k = l.numbered(number);
        return k < 0 ? null : l.all.get((int) l.numbers[k]);
    }

    /**
     * The channel kept under a key (a favourite, the last one, History, a reminder), as the lists show it: one row per
     * channel, a quality version's key finds its channel's row; null when the playlists don't have it. At once.
     */
    public Channel byKey(String key) {
        Channel c = exact(key);
        return c == null ? null : row(c);
    }

    /** The channel with this very key (one quality version of a channel), or null. At once. */
    public Channel exact(String key) {
        Lists.Index ix = current.index;
        int i = key == null ? -1 : ix.byKey.get(key);
        return i < 0 || i >= ix.channels.size() ? null : ix.channels.get(i);
    }

    /**
     * The row a channel is shown as: itself, or (one row per channel) its best quality version the family didn't hide. At
     * once (the lists made last).
     */
    public Channel row(Channel c) {
        if (c == null) return null;
        Lists l = lists();
        if (!l.merged || c.versions == null) return c;
        Channel r = l.row(l.index.find(c));
        return r == null ? c : r;
    }

    /**
     * A channel's versions to play, best first (4K, FHD, HD, then a name saying none, then SD; ties in the playlist's
     * order): one row per channel, its quality versions the family didn't hide; else the channel alone. At once.
     */
    public List<Channel> versions(Channel c) {
        if (c == null) return Collections.emptyList();
        List<Channel> own = ownVersions(c);
        // Channels merged into it by hand (Merges): their versions after its own, played when its own drop.
        List<Channel> in = com.gathin.homefieldtv.prefs.Merges.standIns(c);
        if (in.isEmpty()) return own;
        List<Channel> out = new ArrayList<>(own);
        for (Channel m : in) for (Channel v : ownVersions(m)) if (!out.contains(v)) out.add(v);
        return Collections.unmodifiableList(out);
    }

    /** A channel's own quality versions, best first (one row per channel), else the channel alone. */
    private List<Channel> ownVersions(Channel c) {
        Versions v = Versions.of(c);
        if (v == null) return Collections.singletonList(c);
        List<Channel> out = new ArrayList<>(v.all.length);
        for (Channel o : v.all) if (!ChannelEdits.hidden(o.key)) out.add(o);
        if (out.isEmpty()) out.add(c);
        return Collections.unmodifiableList(out);
    }

    /**
     * A channel's guide: its own; one row per channel, else one of its versions' (best first); a later playlist's copy
     * (stepped to within its own playlist), the channel's it was made one with. At once.
     */
    public Guide.Schedule schedule(String key) {
        Guide.Schedule s = ownSchedule(key);
        if (s != null || key == null) return s;
        // Only the channels watched first read yet (the start): this one a screen shows read from the copy now.
        if (guidePartial) wantGuide(key);
        Channel into = mergedInto(key);
        if (into != null) {
            key = into.key;
            s = ownSchedule(key);
            if (s != null) return s;
        }
        if (!com.gathin.homefieldtv.prefs.Merges.any()) return null;
        // None of its own: a channel merged into it by hand stands in (Merges).
        Channel c = exact(key);
        for (Channel m : com.gathin.homefieldtv.prefs.Merges.standIns(c == null ? null : row(c))) {
            s = ownSchedule(m.key);
            if (s != null) return s;
        }
        return null;
    }

    private Guide.Schedule ownSchedule(String key) {
        Map<String, Guide.Schedule> g = guide;
        Guide.Schedule s = g.get(key);
        if (s != null || key == null || !ChannelEdits.merging()) return s;
        Lists.Index ix = current.index;
        int i = ix.byKey.get(key);
        int[] vs = i < 0 ? null : ix.versionsAt[i];
        if (vs == null) return null;
        for (int m : vs) {
            s = g.get(ix.channels.get(m).key);
            if (s != null) return s;
        }
        return null;
    }

    /** The channel's place in the list (0 first), or -1. */
    public int position(String key) {
        return key == null ? -1 : current.index.byKey.get(key);
    }

    /** The number shown for a channel: the playlist's own (tvg-chno, Xtream's num), else its place in the playlist. */
    public int number(Channel c) {
        if (c.number > 0) return c.number;
        int p = position(c.key);
        return p < 0 ? 0 : p + 1;
    }

    /**
     * A group's channels (ALL, FAVOURITES or a group's name), narrowed by a search; read-only. Without a search they are
     * the lists made already; a search goes through every channel, so it is for the threads off the main one.
     */
    public List<Channel> list(String group, String query) {
        String q = query == null ? "" : Names.plain(query).toLowerCase(Locale.ROOT).trim();
        if (FAVOURITES.equals(group)) {
            List<Channel> fav = favouriteChannels();
            if (q.isEmpty()) return fav;
            List<Channel> out = new ArrayList<>();
            for (Channel c : fav) {
                // Its playlist's name, or the family's own for it (or a channel's name without its quality).
                if (Names.plain(c.name).toLowerCase(Locale.ROOT).contains(q)
                        || Names.plain(ChannelEdits.name(c)).toLowerCase(Locale.ROOT).contains(q)) out.add(c);
            }
            return out;
        }
        boolean every = group == null || group.isEmpty();
        if (q.isEmpty()) return every ? all() : group(group).channels;
        return find(every ? null : group, q, Integer.MAX_VALUE);
    }

    /** The listed channels whose names have the words typed, at most max, in the lists' order. Off the main thread. */
    public List<Channel> search(String query, int max) {
        String q = query == null ? "" : Names.plain(query).toLowerCase(Locale.ROOT).trim();
        return q.isEmpty() ? new ArrayList<>() : find(null, q, max);
    }

    private List<Channel> find(String group, String q, int max) {
        Lists l = lists();
        Lists.Index ix = l.index;
        List<Channel> out = new ArrayList<>();
        // One row per channel: any version's name finds the channel's row, once.
        Set<String> seen = l.merged ? new HashSet<>() : null;
        for (int i = 0; i < ix.channels.size() && out.size() < max; i++) {
            // By its playlist's name, or by the name the family gave it.
            if (l.at[i] < 0 || !ix.lower[i].contains(q) && !l.renamedHas(i, q)) continue;
            Channel c = seen != null ? ix.channels.get(l.rowOf[i]) : ix.channels.get(i);
            if (group != null && !group.equals(c.group)) continue;
            if (seen == null || seen.add(c.key)) out.add(c);
        }
        return out;
    }

    /**
     * Home's rows of channels: at most ON_NOW with something on now (favourites first, then the lists' order; every
     * channel when there is no guide) and at most SPORT_ON_NOW of them sport. The last found, at once; found again off
     * the main thread when the minute, the channels, the guide, the favourites or what is hidden has changed since, and
     * whenReady then told on the main thread.
     */
    public OnNow onNow(long time, Runnable whenReady) {
        OnNow o = onNow;
        Lists l = lists();
        Map<String, Guide.Schedule> g = guide;
        Picks f = picks();
        long minute = time / 60_000L;
        if (o.lists == l && o.guide == g && o.favourites == f && o.minute == minute) return o;
        if (Exec.inline) {
            onNow = o = onNow(l, g, f, time);
            return o;
        }
        onNowTold = whenReady;
        if (finding.compareAndSet(false, true)) {
            Exec.work(() -> {
                try {
                    onNow = onNow(l, g, f, time);
                } finally {
                    finding.set(false);
                }
                Runnable r = onNowTold;
                onNowTold = null;
                if (r != null) Exec.main(r);
            });
        }
        return o;
    }

    /** Tests: what the lists are made from now, and Home's rows worked out at once. */
    Lists.Index index() {
        return current.index;
    }

    OnNow onNowAt(long time) {
        return onNow(lists(), guide, picks(), time);
    }

    /** Pure: Home's rows of channels from these lists, guide and favourites at time (see onNow). */
    static OnNow onNow(Lists l, Map<String, Guide.Schedule> g, Picks f, long time) {
        List<Channel> on = new ArrayList<>(ON_NOW), sport = new ArrayList<>(SPORT_ON_NOW);
        boolean hasGuide = !g.isEmpty();
        int sportKind = Genres.index(Genres.SPORT);
        Lists.Index ix = l.index;
        Set<String> seen = new HashSet<>();
        int favourites = f.keys.size(), n = favourites + l.all.size();
        for (int k = 0; k < n && (on.size() < ON_NOW || sport.size() < SPORT_ON_NOW); k++) {
            Channel c;
            if (k < favourites) {
                int e = ix.byKey.get(f.keys.get(k));
                if (e < 0) continue;
                // One row per channel: a favourite version is its channel's row.
                c = l.row(e);
                // A favourite the family hid (Hide channel) is off Home as off every list.
                if (l.filter != null && l.filter.edits.hiddenOf(c)) continue;
                if (!seen.add(c.key)) continue;
            } else {
                c = l.all.get(k - favourites);
                if (seen.contains(c.key)) continue;
            }
            Guide.Schedule s = g.get(c.key);
            if (hasGuide && (s == null || s.at(time) < 0)) continue;
            if (on.size() < ON_NOW) on.add(c);
            int e = ix.find(c);
            if (sport.size() < SPORT_ON_NOW && e >= 0 && ix.genre[e] == sportKind) sport.add(c);
        }
        return new OnNow(Collections.unmodifiableList(on), Collections.unmodifiableList(sport), l, g, f, time / 60_000L);
    }

    // ---- favourites and the last channel -------------------------------------------------------------------------

    private SharedPreferences prefs() {
        return app.getSharedPreferences("live_tv", Context.MODE_PRIVATE);
    }

    /**
     * The key one of the profile's own things is kept under (the favourites, the recent channels, the last channel and
     * the one before): Profiles' seam, the very key as before for the TV's own profile.
     */
    private String own(String key) {
        return com.gathin.homefieldtv.prefs.Profiles.key(app, key);
    }

    /** The favourites as kept, read again only when the kept line itself has changed (here, by a sync or a backup). */
    private Picks picks() {
        String raw = prefs().getString(own("favourites"), "[]");
        Picks p = favs;
        //noinspection StringEquality: the very line read last time, or a new one
        if (raw != p.raw) {
            List<String> out = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(raw);
                for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
            } catch (JSONException ignored) {
                // none
            }
            favs = p = new Picks(raw, out);
        }
        return p;
    }

    /** The recent channels as kept, read again only when the kept line has changed. */
    private Picks recentPicks() {
        String raw = prefs().getString(own("recent"), "");
        Picks p = recents;
        //noinspection StringEquality: the very line read last time, or a new one
        if (raw != p.raw) recents = p = new Picks(raw, RecentChannels.parse(raw));
        return p;
    }

    /** The favourite channels' keys, in the order they were added (read-only). */
    public List<String> favourites() {
        return picks().keys;
    }

    /** Whether a channel is a favourite: it, or (one row per channel) any of its quality versions. */
    public boolean isFavourite(Channel c) {
        if (c == null) return false;
        Set<String> set = picks().set;
        if (set.contains(c.key)) return true;
        Versions v = Versions.of(c);
        if (v == null || set.isEmpty()) return false;
        for (Channel o : v.all) if (set.contains(o.key)) return true;
        return false;
    }

    /** The favourites' channels the lists keep (not locked away), made again only when either changes. */
    private List<Channel> favouriteChannels() {
        Picks p = picks();
        Lists l = lists();
        Kept k = kept;
        if (k.picks == p && k.lists == l) return k.channels;
        List<Channel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String key : p.keys) {
            // A favourite version is its channel's row (one row per channel), once.
            Channel c = byKey(key);
            // A later playlist's own copy of a channel (made one with an earlier one's), made a favourite in the guide.
            if (c == null) c = copies().get(key);
            if (c != null && l.filter != null && l.filter.kept(c) && seen.add(c.key)) out.add(c);
        }
        k = new Kept(p, l, Collections.unmodifiableList(out));
        kept = k;
        return k.channels;
    }

    /**
     * A channel added to the favourites, or taken off them; true when it is one now. One row per channel: taken off, every
     * one of its versions is.
     */
    public boolean toggleFavourite(Channel c) {
        Set<String> f = new LinkedHashSet<>(favourites());
        boolean now = !isFavourite(c);
        if (now) {
            f.add(c.key);
        } else {
            f.remove(c.key);
            Versions v = Versions.of(c);
            if (v != null) for (Channel o : v.all) f.remove(o.key);
        }
        prefs().edit().putString(own("favourites"), new JSONArray(f).toString()).apply();
        changed();
        com.gathin.homefieldtv.sync.TvSync.changed();
        return now;
    }

    /** The favourites in a new order (Move channel in Favourites: TiviMate's Manage Favorites); any others kept after. */
    public void orderFavourites(List<String> keys) {
        Set<String> f = new LinkedHashSet<>();
        Set<String> had = picks().set;
        for (String k : keys) {
            if (had.contains(k)) {
                f.add(k);
                continue;
            }
            // A row whose favourite is kept under one of its versions (one row per channel).
            Versions v = Versions.of(exact(k));
            if (v != null) for (Channel o : v.all) if (had.contains(o.key)) f.add(o.key);
        }
        f.addAll(favourites());
        prefs().edit().putString(own("favourites"), new JSONArray(f).toString()).apply();
        changed();
        com.gathin.homefieldtv.sync.TvSync.changed();
    }

    /** Favourites and recent channels as the family's other devices have them (sync.TvLiveSync); null leaves either be. */
    public void setPicks(List<String> favourites, List<String> recent) {
        SharedPreferences.Editor e = prefs().edit();
        if (favourites != null) e.putString(own("favourites"), new JSONArray(favourites).toString());
        if (recent != null) e.putString(own("recent"), RecentChannels.join(recent));
        e.apply();
        changed();
    }

    /** The channel last watched on this TV, or the first one when none has been. */
    /** When a channel was last watched (watched(): played a while; 0: not known, before this was kept). */
    public long lastChannelAt() {
        return prefs().getLong(own(LAST_AT), 0L);
    }

    private static final String LAST_AT = "last_at";

    /** The key of the channel tuned to last (this profile's), without the channels being read: null for none. */
    public String lastKey() {
        return prefs().getString(own("last"), null);
    }

    public Channel lastChannel() {
        Channel c = byKey(prefs().getString(own("last"), null));
        if (c != null) return c;
        List<Channel> ch = current.index.channels;
        return ch.isEmpty() ? null : ch.get(0);
    }

    /**
     * A channel watched (played RecentChannels.COUNT_MS, LiveTv): the last one, and first of the recent channels (kept on
     * this TV, and shared with the family's devices).
     */
    public void watched(Channel c) {
        if (c == null) return;
        List<String> recent = RecentChannels.add(recentPicks().keys, c.key);
        prefs().edit().putString(own("last"), c.key).putLong(own(LAST_AT), System.currentTimeMillis()).putString(own("recent"), RecentChannels.join(recent)).apply();
        com.gathin.homefieldtv.sync.TvSync.changed();
    }

    /**
     * A channel just tuned to, before it counts as watched: the last one (Start on: Last channel) at once, and the one
     * tuned to before it kept for Right (the channel before), however briefly it played.
     */
    public void tuned(Channel c) {
        if (c == null) return;
        String was = prefs().getString(own("last"), null);
        SharedPreferences.Editor e = prefs().edit().putString(own("last"), c.key);
        if (was != null && !was.equals(c.key)) e.putString(own("before"), was);
        e.apply();
    }

    /**
     * Right while watching: the channel tuned to before the one playing (its row; not it, nor one hidden or locked away),
     * else the newest of the recent channels; null when there is none.
     */
    public Channel before(Channel playing) {
        Channel now = row(playing), b = byKey(prefs().getString(own("before"), null));
        Lists l = lists();
        if (b != null && l.filter != null && l.filter.kept(b) && (now == null || !now.key.equals(b.key))) return b;
        List<Channel> r = recent(playing);
        return r.isEmpty() ? null : r.get(0);
    }

    /**
     * The channels last watched on this TV that the playlists still have, newest first: without the one playing (null
     * for none), RecentChannels.MAX at most.
     */
    public List<Channel> recent(Channel playing) {
        List<Channel> out = new ArrayList<>();
        Lists l = lists();
        // One row per channel: a version watched is its channel's row, once, and never the one playing.
        Channel now = row(playing);
        Set<String> seen = new HashSet<>();
        if (now != null) seen.add(now.key);
        // Every key kept is looked through (not only the first ten): one no longer in the playlists, hidden, or another
        // version of a channel already in the row doesn't take a place, so the row still has its ten.
        String playingKey = playing == null ? null : playing.key;
        for (String k : recentPicks().keys) {
            if (out.size() >= RecentChannels.MAX) break;
            if (k == null || k.isEmpty() || k.equals(playingKey)) continue;
            Channel c = byKey(k);
            if (c != null && (l.filter == null || l.filter.kept(c)) && seen.add(c.key)) out.add(c);
        }
        return out;
    }

    // ---- loading ----------------------------------------------------------------------------------------------

    /** The cached channels read if they haven't been, then a refresh when they or the guide are old. Any thread. */
    public void ensure() {
        if (read) {
            if (trimmed) untrim();
            // Something to show: a refresh that is due waits for the first screen (at once once it is up).
            if (current.index.channels.isEmpty()) maybeRefresh();
            else StartClock.whenPainted(refreshAfterPaint);
            return;
        }
        long asked = StreamGate.now();
        Exec.io(() -> {
            boolean channels = false;
            // The start's own line: how long the read waited for a thread, then how long it took (HFPerf).
            long t = StreamGate.now();
            synchronized (this) {
                if (!read) {
                    long locked = StreamGate.now();
                    channels = readCache();
                    StartClock.note("cache.live", StreamGate.now() - t);
                    Perf.ms("start.channels", StreamGate.now() - locked, "waited=" + (t - asked) + "ms lock=" + (locked - t) + "ms "
                            + (channels ? "n=" + current.index.channels.size() : "none"));
                    read = true;
                }
            }
            // The channels on screen at once; the guide (the larger copy) read after, the screens told again.
            changed();
            if (channels) {
                synchronized (this) {
                    readGuide(fingerprint);
                }
                changed();
            }
            // Shown from the copies: a refresh that is due waits for the first screen to be drawn (nothing on the line
            // or the TV's time before it); with nothing to show, the playlists are read at once.
            if (channels) StartClock.whenPainted(refreshAfterPaint);
            else maybeRefresh();
        });
    }

    /** Until when the playlists and the guide are not read again (a channel from the launcher starting: holdRefresh). */
    private volatile long quietUntil;
    private final AtomicBoolean quietWaiting = new AtomicBoolean();

    /**
     * A channel is starting (the launcher's PLAY_CHANNEL): for ms, the playlists and the guide are not read again from
     * their providers (the copy on the TV plays it); a read that falls due meanwhile comes once they are past. With no
     * channels on the TV yet they are read at once all the same.
     */
    public void holdRefresh(long ms) {
        quietUntil = Math.max(quietUntil, System.currentTimeMillis() + ms);
    }

    /**
     * The automatic refresh waits while a channel or a film plays (Playing), so it never takes the line or the TV's time
     * from the picture, and goes once nothing plays; at most this long all the same, so the guide doesn't run out on a
     * TV left on one channel. Asked for (Settings' Update all playlists) it goes at once; a playlist changed too.
     */
    static final long REFRESH_WAIT_MS = 90 * 60_000L;
    private volatile long refreshWaitingSince;
    private final Runnable refreshLater = this::maybeRefresh;

    /** Pure: whether a refresh that is due waits now: something playing, and not yet waited REFRESH_WAIT_MS. */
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
        if (now < quietUntil && !current.index.channels.isEmpty()) {
            if (quietWaiting.compareAndSet(false, true)) {
                Exec.main.postDelayed(() -> {
                    quietWaiting.set(false);
                    maybeRefresh();
                }, quietUntil - now + 50L);
            }
            return;
        }
        // Settings → Playlists: how often the playlists (and their films and series) are read again, or each time the app
        // opens; Settings → EPG: how often the guide is, on its own.
        boolean changed = current.index.channels.isEmpty() || !Sources.fingerprint(app).equals(fingerprint);
        boolean start = GuidePrefs.firstStart(app);
        boolean lists = changed || start || GuidePrefs.listsDue(app, loadedAt, now);
        boolean guide = !lists && !GuidePrefs.guides(app, guideUrl).isEmpty() && GuidePrefs.guideDue(app, guideAt, now);
        // A guide read that failed is tried again sooner than that, also while something plays, when the line has room.
        if (!changed && Playing.busy()) retryGuideWhilePlaying(now);
        if (!lists && !guide) {
            refreshWaitingSince = 0;
            return;
        }
        if (!changed && refreshWaits(Playing.busy(), refreshWaitingSince, now)) {
            // Due while something plays: once it stops (the start's own look kept for then), at most REFRESH_WAIT_MS on.
            if (start) GuidePrefs.startAgain();
            if (refreshWaitingSince == 0) {
                refreshWaitingSince = now;
                Exec.main.postDelayed(() -> Exec.io(refreshLater), REFRESH_WAIT_MS + 1_000L);
            }
            Playing.whenQuiet(refreshLater);
            return;
        }
        refreshWaitingSince = 0;
        StartClock.mark("refresh");
        Perf.ms("refresh.why", 0, lists ? "lists " + (changed ? "changed" : start ? "open" : "age") : "guide age");
        autoRefreshes.incrementAndGet();
        if (lists) load(null, null, null, null, start, false);
        else refreshGuide(null, GUIDE_AGE);
    }

    /** The channels of the playlists in use read again from their providers now (then the guides). */
    public void refresh(Callback cb) {
        if (Sources.inUse(app).isEmpty()) {
            if (cb != null) Exec.main(() -> cb.done(0, "No playlist yet"));
            return;
        }
        load(null, null, null, cb, false, true);
    }

    /**
     * A playlist tried out (id null or empty: a new one): saved only when it gives live channels, then the playlists in
     * use read again with it.
     */
    public void test(String id, String name, Source s, Callback cb) {
        load(id == null ? "" : id, name, s, cb, false, true);
    }

    /** As test, told how the trial ended when it wasn't kept (Settings' edit page asks whether to keep it anyway). */
    public void test(String id, String name, Source s, Tried cb) {
        loadTold(id == null ? "" : id, name, s, cb, false, true);
    }

    /**
     * force: the films and series read again with the channels however new they are (asked for, or on each open).
     * manual: asked for by the family (Update all playlists, a playlist added or tried): the guide is read again with
     * the channels; else (the automatic refresh, each open included) only when it is due by its own age or the
     * playlists' guides changed (refreshGuide's reason).
     */
    private void load(String trialId, String trialName, Source trial, Callback cb, boolean force, boolean manual) {
        loadTold(trialId, trialName, trial, cb == null ? null : (n, error, end) -> cb.done(n, error), force, manual);
    }

    /**
     * As load. How each playlist's read ended is noted as it ends (PlaylistStatus: Settings' line for it, and the
     * notice the family gets once for a problem): nothing here decides when a read happens. One that couldn't be read
     * while another could keeps the channels it had, in its place, until it can be read again.
     */
    private void loadTold(String trialId, String trialName, Source trial, Tried cb, boolean force, boolean manual) {
        if (!busy.compareAndSet(false, true)) {
            if (cb != null) Exec.main(() -> cb.done(0, "Already loading, a moment", null));
            return;
        }
        // The lists from before stay on screen while the new ones are read: the screens are told only of a change.
        boolean wasStatus = !status.isEmpty();
        status = "";
        if (wasStatus) changed();
        Exec.io(() -> {
            UpdateLog log = new UpdateLog(!current.index.channels.isEmpty());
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
                    first = fetch(trial, probeId, log, false);
                    if (first.channels.isEmpty()) throw new PlaylistFault("No live channels in it", PlaylistStatus.EMPTY);
                    String said = Sources.said(app, probeId);
                    tried = Sources.put(app, trialId, trialName, trial).id;
                    trying = false;
                    if (trialId.isEmpty()) {
                        Catalog.moved(app, "new", tried);
                        Sources.moved(app, "new", tried);
                        if (!Sources.active(app).isEmpty()) Sources.setActive(app, Sources.ALL);
                    } else if (said != null && !said.equals(saidBefore)) {
                        // (Sources.put drops what was known of an account whose address or username changed: what the
                        // trial just noted is the new one's, so it stays.)
                        Sources.say(app, tried, said);
                    }
                }
                String fp = Sources.fingerprint(app);
                // Asked again with what the servers said last time only while the TV's copy is of these very playlists.
                boolean ask = fp.equals(fingerprint) && !current.index.channels.isEmpty() && channelsKept();
                // Read and put together in the order they were added, however the family lists them (Sources.asAdded).
                List<Sources.Entry> in = Sources.asAdded(Sources.inUse(app));
                long started = System.currentTimeMillis();
                long t = StreamGate.now();
                List<Loaded> got = fetchAll(in, tried, first, log, ask);
                boolean same = ask;
                for (Loaded l : got) same &= l != null && l.unchanged;
                if (!same && ask) {
                    // Some changed: any the server said were the same read whole again (their channels are needed).
                    for (int i = 0; i < got.size(); i++) {
                        Loaded l = got.get(i);
                        if (l == null || l.channels != null) continue;
                        Sources.Entry e = in.get(i);
                        got.set(i, ApiGateTry.of(() -> fetch(e.source, e.id, log, false)));
                    }
                }
                log.step(LIVE, "get", StreamGate.now() - t, UpdateLog.size(bytes(got)));
                Perf.ms("playlist.fetch", StreamGate.now() - t, (same ? "unchanged" : "changed") + " playlists=" + in.size()
                        + " bytes=" + bytes(got));
                List<Channel> all = new ArrayList<>();
                List<String> guides = new ArrayList<>(), problems = new ArrayList<>();
                // The channels the TV has from before, and the guides they came with: one that can't be read keeps its own.
                List<Channel> before = raw;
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
                    IOException failed = l == null ? new IOException("didn't load") : l.error;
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
                    if (!l.guideUrl.isEmpty() && !guides.contains(l.guideUrl)) guides.add(l.guideUrl);
                    if (l.channels != null) {
                        for (Channel c : l.channels) all.add(e.prefix().isEmpty() ? c : c.keyed(e.prefix() + c.key));
                        fresh += l.channels.size();
                    }
                }
                long noteAt = System.currentTimeMillis();
                for (int i = 0; i < in.size(); i++) PlaylistStatus.note(app, in.get(i).id, ends.get(i), had[i] ? loadedAt : 0, noteAt);
                noted = true;
                if (!problems.isEmpty()) same = false;
                if (same && String.join(" ", guides).equals(guideUrl)) {
                    // Nothing changed: the lists on screen stay as they are (nothing made again, nothing written).
                    log.unchanged(LIVE);
                    loadedAt = System.currentTimeMillis();
                    prefs().edit().putLong(LOADED_AT, loadedAt).apply();
                } else {
                    // Nothing read now: the lists from before stay as they are (and say when they were read).
                    if (fresh == 0) throw new IOException(problems.isEmpty() ? "No live channels in it" : String.join("; ", problems));
                    if (!fp.equals(fingerprint)) clearGuide();
                    t = StreamGate.now();
                    apply(all, fp, String.join(" ", guides), System.currentTimeMillis());
                    log.step(LIVE, "group", StreamGate.now() - t, null);
                    swapped = true;
                    log.usable();
                    t = StreamGate.now();
                    writeCache();
                    prefs().edit().putLong(LOADED_AT, loadedAt).apply();
                    log.step(LIVE, "store", StreamGate.now() - t, null);
                }
                // What each server said, kept now its channels are in the TV's copy (asked again with it next time).
                for (Loaded l : got) if (l != null) for (Fetch.Answer a : l.answers) Fetch.keep(app, a);
                n = current.index.channels.size();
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
            if (swapped || err != null || !status.isEmpty()) changed();
            if (cb != null) Exec.main(() -> cb.done(count, err, end));
            // Each playlist's read noted: those showing it are told (Settings' lines, the notice for a new problem).
            if (noted) PlaylistStatus.changed();
            if (err == null) {
                log.expect(GUIDE);
                log.expect(FILMS);
                refreshGuide(log, manual ? GUIDE_MANUAL : GUIDE_WITH_LISTS);
                // The playlists' films and series read again with them (when due).
                Catalog.get(app).refresh(force, log, manual);
            }
            log.end(LIVE);
        });
    }

    /** The parts of an update, as its log line names them. */
    static final String LIVE = "live", GUIDE = "guide", FILMS = "films";
    /** When the channels were last read from the providers (as channels.tsv says, unless read since with nothing new). */
    private static final String LOADED_AT = "loadedAt";

    /** Each playlist in use read, side by side (each read takes its turn: ApiGate); null for one that failed. */
    private List<Loaded> fetchAll(List<Sources.Entry> in, String tried, Loaded first, UpdateLog log, boolean ask) {
        List<java.util.concurrent.Future<Loaded>> pending = new ArrayList<>();
        for (Sources.Entry e : in) pending.add(e.id.equals(tried) ? null : ApiGate.in(() -> fetch(e.source, e.id, log, ask)));
        List<Loaded> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            java.util.concurrent.Future<Loaded> f = pending.get(i);
            out.add(f == null ? first : ApiGateTry.get(f));
        }
        return out;
    }

    private static long bytes(List<Loaded> got) {
        long n = 0;
        for (Loaded l : got) if (l != null) for (Fetch.Answer a : l.answers) n += a.bytes();
        return n;
    }

    /** A playlist's guide address as a read of it gives it, from what is kept: for one that couldn't be read this time. */
    private String guideOf(Sources.Entry e) {
        Source s = e.source;
        if (!s.guideUrl.isEmpty()) return s.guideUrl;
        if (Source.M3U.equals(s.type)) return prefs().getString(M3U_GUIDE + e.id, "");
        String base = Xtream.base(s.server);
        return base.isEmpty() ? "" : Xtream.xmltv(base, s.user, s.pass);
    }

    /** A playlist read in the background: its result, or what went wrong (kept as a Loaded). */
    private static final class ApiGateTry {
        interface Work {
            Loaded run() throws IOException;
        }

        static Loaded of(Work w) {
            try {
                return w.run();
            } catch (IOException e) {
                return Loaded.failed(e);
            }
        }

        static Loaded get(java.util.concurrent.Future<Loaded> f) {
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
    }

    /** Everything removed from this TV: the playlists, the channels, the guide, the favourites, the catalogues. */
    public void clear() {
        Sources.clear(app);
        Catalog.get(app).clear();
        prefs().edit().clear().apply();
        Fetch.forget(app);
        synchronized (this) {
            current = Lists.EMPTY;
            raw = Collections.emptyList();
            playlistKept = null;
            copies = null;
            hiddenNow = null;
        }
        fingerprint = "";
        guideUrl = "";
        status = "";
        loadedAt = 0;
        archive = new int[]{0, 0};
        //noinspection ResultOfMethodCallIgnored
        file("channels.tsv").delete();
        //noinspection ResultOfMethodCallIgnored
        file(CHANNEL_COPY).delete();
        clearGuide();
        changed();
    }

    private void clearGuide() {
        guideWhole(Collections.emptyMap());
        guideLeftOut = Collections.emptySet();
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

    /**
     * The same channel in several playlists made one (pure, for the tests): the first playlist's, the others' as its
     * backups (Channel.alternates), matched by name, picture and +1 (Names). Two of one playlist's own stay apart, as
     * that playlist lists them.
     */
    /** Pure: the channels of the playlists shown (all of them when every one would be hidden). */
    static List<Channel> shownOnly(List<Channel> raw, Set<String> hidden) {
        if (hidden == null || hidden.isEmpty()) return raw;
        List<Channel> out = new ArrayList<>(raw.size());
        for (Channel c : raw) if (!hidden.contains(playlistOf(c.key))) out.add(c);
        return out.isEmpty() ? raw : out;
    }

    /**
     * A playlist switched on or off (Show in Homefield): the lists made again from the channels kept (nothing read from
     * a provider), off the main thread (at once in previews), the screens told; the guide read again for the channels
     * now shown.
     */
    public void playlistsShown(Context c) {
        hiddenNow = Sources.hidden(c);
        List<Channel> r = raw;
        if (r.isEmpty()) return;
        Runnable again = () -> {
            apply(r, fingerprint, guideUrl, loadedAt);
            changed();
            // The copy kept as the lists are now, so the next start reads them as they are.
            writeCache();
        };
        if (Exec.inline) again.run();
        else Exec.work(again);
        if (!Exec.inline) updateGuide();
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
    public static String playlistOf(String key) {
        if (key != null && key.length() > 2 && key.charAt(0) == 'p') {
            int colon = key.indexOf(':');
            if (colon > 1 && digits(key, 1, colon)) return key.substring(0, colon);
        }
        return "p0";
    }

    /** Pure: whether s holds only digits from start to end (no regular expression made for each channel). */
    private static boolean digits(String s, int start, int end) {
        for (int i = start; i < end; i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return end > start;
    }

    private static final class Loaded {
        /** The channels read; null when the server said nothing changed (and sent none). */
        final List<Channel> channels;
        final String guideUrl;
        /** Nothing changed since the TV's copy was made: the server said so, or each answer was the very one read then. */
        boolean unchanged;
        /** The answers read: what each server said kept once the channels are in the TV's copy. */
        final List<Fetch.Answer> answers = new ArrayList<>(3);
        /** What went wrong reading it (it gave no channels), or null. */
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
     * One playlist read (its id, for its films, series and account details to be kept under); ask: the TV's copy is of
     * it, so the servers are asked with what they said last time and an answer the same as then counts as unchanged.
     */
    private Loaded fetch(Source s, String id, UpdateLog log, boolean ask) throws IOException {
        if (Source.M3U.equals(s.type)) {
            Loaded l;
            // The guide's address its text gave last time (kept as it was parsed): with it, an unchanged playlist needs
            // nothing of its text, so it is asked with what the server said then and read into a file before it is parsed.
            String keptGuide = prefs().getString(M3U_GUIDE + id, null);
            if (ask && keptGuide != null && Catalog.file(app, id).exists()) {
                try (Fetch.Spool sp = Fetch.spool(app, s.m3uUrl, null, true, m3uSpool(id))) {
                    if (sp.notModified || sp.same) {
                        // A 304, or the very playlist parsed last time: nothing parsed, made or written again.
                        l = new Loaded(null, s.guideUrl.isEmpty() ? keptGuide : s.guideUrl);
                        l.unchanged = true;
                        l.answers.add(sp.answer);
                    } else {
                        try (InputStream in = sp.open()) {
                            l = m3u(s, id, in, sp.answer, false);
                        }
                    }
                }
            } else {
                // Its films and episodes kept for Movies and TV shows (Catalog), written to their file as they are read
                // (never all in memory: a provider's M3U can list hundreds of thousands), the channels for Live TV; one the
                // same as last time is not written again.
                try (Fetch.Answer a = Fetch.get(app, s.m3uUrl, null, false)) {
                    l = m3u(s, id, a.body, a, ask);
                }
            }
            // An Xtream server's M3U address: its account's expiry date asked for too (no matter if it doesn't answer).
            String[] x = Sources.xtreamOf(s.m3uUrl);
            if (x != null && l.channels == null) {
                // Unchanged: its catch-up as the channels kept have it; only the account's expiry date read again.
                try {
                    Sources.note(app, id, new JSONObject(text(Xtream.api(x[0], x[1], x[2], null))).optJSONObject("user_info"));
                } catch (IOException | JSONException | RuntimeException ignored) {
                    // no expiry date for it
                }
            } else if (x != null) {
                String zone = "";
                try {
                    JSONObject acct = new JSONObject(text(Xtream.api(x[0], x[1], x[2], null)));
                    Sources.note(app, id, acct.optJSONObject("user_info"));
                    zone = timezone(acct);
                } catch (IOException | JSONException | RuntimeException ignored) {
                    // no expiry date for it
                }
                // Its catch-up: as the playlist says, else as the player API says (which streams it keeps, how long).
                Map<String, Integer> days = Catchup.count(l.channels)[0] > 0 ? null : archiveDays(x[0], x[1], x[2]);
                Loaded withDays = new Loaded(Catchup.withXtream(l.channels, days, zone), l.guideUrl);
                withDays.unchanged = l.unchanged && days == null;
                withDays.answers.addAll(l.answers);
                l = withDays;
            }
            return l;
        }
        return xtream(s, id, ask);
    }

    /** How many M3U playlists' and guides' texts were parsed (the tests: an unchanged one is not). */
    static final java.util.concurrent.atomic.AtomicInteger m3uParses = new java.util.concurrent.atomic.AtomicInteger(),
            guideParses = new java.util.concurrent.atomic.AtomicInteger();

    /** Where an M3U playlist's guide address is kept (by its id), as its text gave it when last parsed. */
    private static final String M3U_GUIDE = "m3uGuide:";

    /** Where an M3U playlist is read into before it is parsed (Fetch.Spool). */
    private File m3uSpool(String id) {
        return new File(app.getCacheDir(), "m3u-" + (id == null ? "" : id.replaceAll("[^A-Za-z0-9]", "")) + ".gz");
    }

    /**
     * An M3U playlist's text parsed: the channels for Live TV, its films and episodes into their catalogue file as they
     * come (Catalog.M3uSink); ask: one whose digest is the same as last time is not written again.
     */
    private Loaded m3u(Source s, String id, InputStream body, Fetch.Answer a, boolean ask) throws IOException {
        Loaded l;
        m3uParses.incrementAndGet();
        try (Catalog.M3uSink vod = Catalog.m3uSink(app, id); Reader r = new InputStreamReader(body, StandardCharsets.UTF_8)) {
            long t = StreamGate.now();
            M3u.Result res = M3u.parse(r, vod);
            Perf.ms("playlist.parse", StreamGate.now() - t, "m3u channels=" + res.channels.size());
            // Read from the network: its end read too (its digest whole). From a spool: read whole already.
            if (body == a.body) Fetch.finish(a);
            boolean same = ask && Fetch.same(app, a) && Catalog.file(app, id).exists();
            if (!same) {
                try {
                    vod.save();
                } catch (IOException e) {
                    // the films and series kept from before, until the playlist is read again
                }
            }
            l = new Loaded(res.channels, s.guideUrl.isEmpty() ? res.guideUrl : s.guideUrl);
            l.unchanged = same;
            l.answers.add(a);
            prefs().edit().putString(M3U_GUIDE + id, res.guideUrl == null ? "" : res.guideUrl).apply();
        }
        return l;
    }

    /** A background read's result: its own errors as they were. */
    private static <T> T result(java.util.concurrent.Future<T> f) throws IOException {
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
     * An Xtream Codes account: the login checked (its expiry date kept), its live categories and its live streams, the
     * three read side by side (ApiGate); the categories and the streams asked with what the server said last time (ask).
     */
    private Loaded xtream(Source s, String id, boolean ask) throws IOException {
        String base = Xtream.base(s.server);
        if (base.isEmpty()) throw new PlaylistFault("Add the server's address", PlaylistStatus.BAD_ADDRESS);
        String catsUrl = Xtream.api(base, s.user, s.pass, "get_live_categories"), liveUrl = Xtream.api(base, s.user, s.pass, "get_live_streams");
        java.util.concurrent.Future<String> account = ApiGate.in(() -> text(Xtream.api(base, s.user, s.pass, null)));
        java.util.concurrent.Future<LiveCats> cats = ApiGate.in(() -> liveCategories(catsUrl, ask));
        java.util.concurrent.Future<LiveRows> rows = ApiGate.in(() -> liveRows(liveUrl, ask));
        String ext, zone;
        try {
            JSONObject acct = new JSONObject(result(account));
            zone = timezone(acct);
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
        LiveCats c = result(cats);
        LiveRows r = result(rows);
        // One the server said is the same, the other changed: that one read whole again (both make the channels).
        if (c.answer.notModified && !r.answer.notModified) c = liveCategories(catsUrl, false);
        else if (r.answer.notModified && !c.answer.notModified) r = liveRows(liveUrl, false);
        String guide = s.guideUrl.isEmpty() ? Xtream.xmltv(base, s.user, s.pass) : s.guideUrl;
        // The streams' addresses and times follow the account's formats and zone: those the same as last time too.
        String acctSig = ext + "|" + zone, keptSig = prefs().getString("account:" + id, null);
        Loaded l;
        if (c.answer.notModified && r.answer.notModified && acctSig.equals(keptSig)) {
            l = new Loaded(null, guide);
            l.unchanged = true;
        } else if (ask && acctSig.equals(keptSig) && Fetch.same(app, c.answer) && Fetch.same(app, r.answer)) {
            // The very lists read last time (no validators from the server, the same digest): no channels made from them.
            l = new Loaded(null, guide);
            l.unchanged = true;
        } else {
            l = new Loaded(channels(r.rows, c.cats, base, s, ext, zone), guide);
        }
        if (!acctSig.equals(keptSig)) prefs().edit().putString("account:" + id, acctSig).apply();
        l.answers.add(c.answer);
        l.answers.add(r.answer);
        return l;
    }

    /** get_live_categories' answer: id → name in the provider's order (none when it says nothing new or can't be read). */
    private static final class LiveCats {
        final Map<String, String> cats;
        final Fetch.Answer answer;

        LiveCats(Map<String, String> cats, Fetch.Answer answer) {
            this.cats = cats;
            this.answer = answer;
        }
    }

    /** get_live_streams' answer, read as it arrives: {stream_id, name, icon, guide id, category, num, archive, its days}. */
    private static final class LiveRows {
        final List<String[]> rows;
        final Fetch.Answer answer;

        LiveRows(List<String[]> rows, Fetch.Answer answer) {
            this.rows = rows;
            this.answer = answer;
        }
    }

    private LiveCats liveCategories(String url, boolean ask) throws IOException {
        Map<String, String> cats = new LinkedHashMap<>();
        try (Fetch.Answer a = Fetch.get(app, url, null, ask)) {
            if (a.notModified) return new LiveCats(cats, a);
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
            return new LiveCats(cats, a);
        }
    }

    private LiveRows liveRows(String url, boolean ask) throws IOException {
        List<String[]> out = new ArrayList<>();
        try (Fetch.Answer a = Fetch.get(app, url, null, ask)) {
            if (a.notModified) return new LiveRows(out, a);
            try (JsonReader jr = new JsonReader(new InputStreamReader(a.body, StandardCharsets.UTF_8))) {
                jr.setLenient(true);
                if (jr.peek() != JsonToken.BEGIN_ARRAY) throw new IOException("No live channels in it");
                jr.beginArray();
                while (jr.hasNext()) {
                    if (jr.peek() != JsonToken.BEGIN_OBJECT) {
                        jr.skipValue();
                        continue;
                    }
                    String sid = "", name = "", icon = "", epg = "", cat = "", type = "live", kept = "", keptFor = "", num = "";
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
                            case "tv_archive": kept = v; break;
                            case "tv_archive_duration": keptFor = v; break;
                            default: break;
                        }
                    }
                    jr.endObject();
                    if (sid.isEmpty() || (!type.isEmpty() && !type.equalsIgnoreCase("live") && !type.equalsIgnoreCase("created_live"))) continue;
                    out.add(new String[]{sid, name, icon, epg, cat, num, kept, keptFor});
                }
                jr.endArray();
                Fetch.finish(a);
            } catch (IllegalStateException | NumberFormatException e) {
                if (out.isEmpty()) throw new IOException("That server didn't answer as Xtream Codes does");
            }
            return new LiveRows(out, a);
        }
    }

    /**
     * Pure: an account's channels from its streams and categories, as the provider's own apps list them: the categories
     * in get_live_categories' order (never by name, nor as the streams first name them), and each category's channels
     * by their num, the provider's own numbering (the same num, or an account that leaves channels unnumbered, in the
     * order the server sent them: providerOrder).
     */
    static List<Channel> channels(List<String[]> rows, Map<String, String> cats, String base, Source s, String ext, String zone) {
        List<Channel> out = new ArrayList<>(rows.size());
        for (String[] r : rows) {
            int days = Catchup.xtreamDays(r[6], r[7]);
            out.add(new Channel("x:" + r[0], r[1], cats.get(r[4]), r[2], Xtream.stream(base, s.user, s.pass, r[0], ext), r[3], null, null,
                    number(r[5]), days > 0 ? Catchup.XC : "", "", days, zone));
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
     * when it already is (a copy kept by a build before the num counted is put right as it is read).
     */
    static List<Channel> providerOrder(List<Channel> list) {
        List<Channel> out = null;
        int n = list.size(), i = 0;
        while (i < n) {
            String id = playlistOf(list.get(i).key);
            int j = i;
            boolean numbered = true;
            while (j < n && playlistOf(list.get(j).key).equals(id)) {
                Channel c = list.get(j++);
                numbered &= c.number > 0 && xtream(c.key, id);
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

    /** Pure: whether a channel's key (of playlist id) is an Xtream stream's: "x:" after the playlist's prefix. */
    private static boolean xtream(String key, String id) {
        int at = key.startsWith(id + ":") ? id.length() + 1 : 0;
        return key.startsWith("x:", at);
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

    /** The Xtream server's time zone from its player API's answer (server_info.timezone), "" when it gives none. */
    static String timezone(JSONObject acct) {
        JSONObject si = acct == null ? null : acct.optJSONObject("server_info");
        return si == null ? "" : si.optString("timezone", "").trim();
    }

    /**
     * Which of an Xtream server's live streams it keeps an archive of, and for how many days (by stream id), from its
     * player API: for its M3U playlist, which doesn't say. Nothing when it doesn't answer.
     */
    private static Map<String, Integer> archiveDays(String base, String user, String pass) {
        Map<String, Integer> out = new HashMap<>();
        try (InputStream in = Fetch.open(Xtream.api(base, user, pass, "get_live_streams"), null);
             JsonReader jr = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            jr.setLenient(true);
            if (jr.peek() != JsonToken.BEGIN_ARRAY) return out;
            jr.beginArray();
            while (jr.hasNext()) {
                if (jr.peek() != JsonToken.BEGIN_OBJECT) {
                    jr.skipValue();
                    continue;
                }
                String sid = "", kept = "", keptFor = "";
                jr.beginObject();
                while (jr.hasNext()) {
                    String k = jr.nextName();
                    switch (k) {
                        case "stream_id": sid = value(jr); break;
                        case "tv_archive": kept = value(jr); break;
                        case "tv_archive_duration": keptFor = value(jr); break;
                        default: jr.skipValue(); break;
                    }
                }
                jr.endObject();
                int d = Catchup.xtreamDays(kept, keptFor);
                if (d > 0 && !sid.isEmpty()) out.put(sid, d);
            }
            jr.endArray();
        } catch (IOException | IllegalStateException | NumberFormatException e) {
            // No archive known: the channels play live as before.
        }
        return out;
    }

    static String value(JsonReader jr) throws IOException {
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

    static String text(String url) throws IOException {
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

    static int number(String s) {
        try {
            return s == null || s.isEmpty() ? 0 : (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * New channels in place, on the thread that read them: the key index, each channel's guide category, the groups,
     * and the lists the screens show, all made here, then put in place together.
     */
    private synchronized void apply(List<Channel> raw, String fp, String gUrl, long at) {
        // Each playlist in its provider's order (a copy kept before the order was the provider's: put right here).
        raw = providerOrder(raw);
        // The playlists switched off (Sources.hidden: Show in Homefield) kept, but out of every list.
        apply(raw, new Lists.Index(Collections.unmodifiableList(new ArrayList<>(merged(shownOnly(raw, hiddenOff()))))), fp, gUrl, at);
    }

    /** The playlists switched off now (Show in Homefield). */
    private Set<String> hiddenOff() {
        Set<String> h = hiddenNow;
        return h != null ? h : Sources.hidden(app);
    }

    /** As above, the channels already made one and worked out (the binary copy: ChannelCopy). */
    private synchronized void apply(List<Channel> raw, Lists.Index ix, String fp, String gUrl, long at) {
        Lists l = new Lists(ix, Shown.filter(app));
        this.raw = Collections.unmodifiableList(new ArrayList<>(raw));
        playlistKept = null;
        copies = null;
        archive = Catchup.count(ix.channels);
        current = l;
        fingerprint = fp;
        guideUrl = gUrl == null ? "" : gUrl;
        loadedAt = at;
        // On the thread that read them (never the main one, but in previews): each playlist's own list made now too.
        warmPlaylists();
    }

    /**
     * Android is short of memory (or the app has gone out of sight): the guide kept only from an hour ago to four hours on,
     * descriptions only for what starts in the next two, off the main thread; read whole again from its disk copy the next
     * time the app is used (ensure()). Nothing is fetched from the provider for it.
     */
    public void trim(long now) {
        Map<String, Guide.Schedule> g = guide;
        if (g.isEmpty() || trimmed) return;
        Exec.work(() -> {
            Map<String, Guide.Schedule> cut = new HashMap<>(g.size() * 2);
            // Each shared schedule cut once (and still shared).
            Map<Guide.Schedule, Guide.Schedule> once = new java.util.IdentityHashMap<>();
            for (Map.Entry<String, Guide.Schedule> e : g.entrySet()) {
                Guide.Schedule s = once.get(e.getValue());
                if (s == null) {
                    s = Guide.window(e.getValue(), now - Guide.BEHIND_MS, now + 4 * 3600_000L, now + 2 * 3600_000L);
                    once.put(e.getValue(), s);
                }
                if (s.start.length > 0) cut.put(e.getKey(), s);
            }
            synchronized (this) {
                if (guide != g) return;
                guideWhole(cut);
                trimmed = true;
            }
        });
    }

    /** The whole guide read back from its disk copy after a trim (off the main thread), the screens told. */
    private void untrim() {
        if (!guideBusy.compareAndSet(false, true)) return;
        Exec.io(() -> {
            try {
                if (trimmed) {
                    trimmed = false;
                    readGuide(fingerprint);
                }
            } finally {
                guideBusy.set(false);
            }
            changed();
        });
    }

    /** Tests (MemoryDietTest): the guide as it is kept, put in place, and the disk copies read again on the next ensure(). */
    static Map<String, Guide.Schedule> guideOf(Library l) {
        return l.guide;
    }

    static void setGuide(Library l, Map<String, Guide.Schedule> g) {
        l.guideWhole(g);
    }

    /** Tests: whether only the guide's first part is in yet (the rest being read from its copy). */
    static boolean guidePartialForTests(Library l) {
        return l.guidePartial;
    }

    static void forgetRead(Library l) {
        l.read = false;
    }

    /** Tests: no hold on the refresh left by an earlier test (holdRefresh), nothing waiting for a player to stop. */
    /** Tests: as a start whose channels are still being read (none in place, a read under way: nothing else starts one). */
    static void loadingForTests(Library l) {
        synchronized (l) {
            l.current = Lists.EMPTY;
            l.read = true;
        }
        l.busy.set(true);
    }

    /** Tests: that read over (the channels then put in place by the test, as useForPreview does). */
    static void loadedForTests(Library l) {
        l.busy.set(false);
    }

    static void unholdForTests(Library l) {
        l.quietUntil = 0;
        l.refreshWaitingSince = 0;
    }

    /** Tests: when the channels were read from their providers, as if it were then. */
    static void setLoadedAtForTests(Library l, long at) {
        l.loadedAt = at;
        l.prefs().edit().putLong(LOADED_AT, at).apply();
    }

    /** Tests: the guide's last read failed fails times in a row, the last at wall time at (0, 0: it worked). */
    static void setGuideFailedForTests(Library l, int fails, long at) {
        l.prefs().edit().putInt(GUIDE_FAILS, fails).putLong(GUIDE_FAILED_AT, at).apply();
    }

    /** Tests: when the guide is tried again after a failed read (Long.MAX_VALUE: its last read worked). */
    static long guideRetryAtForTests(Library l) {
        return guideRetryAt(l.prefs().getInt(GUIDE_FAILS, 0), l.prefs().getLong(GUIDE_FAILED_AT, 0L));
    }

    /** Tests: the guide in place written to its disk copy as a refresh does. */
    static void writeGuideForTests(Library l, long at) {
        l.guideAt = at;
        l.writeGuide();
    }

    /** Tests: the context the library keeps (it is made once), and its disk copies' files. */
    static Context appOf(Library l) {
        return l.app;
    }

    static File fileOf(Library l, String name) {
        return l.file(name);
    }

    /** Previews only: channels and a guide given straight in, as if read from a playlist. */
    public void useForPreview(List<Channel> list, Map<String, Guide.Schedule> schedules) {
        // As if just read from the playlists in use, so nothing is read again from a provider.
        apply(list, Sources.fingerprint(app), "", System.currentTimeMillis());
        guideWhole(schedules);
        read = true;
        changed();
    }

    /**
     * The guide read again for channels shown again (a hidden category shown: guideShown, leftOutKept): in the
     * background, after the channels; only the playlist's channels, a 13 hour window.
     */
    void refreshGuide() {
        refreshGuide(null, GUIDE_SHOWN);
    }

    /**
     * Why a guide read was asked for (the HFPerf line guide.why / guide.skip says which): the family asked (Update EPG,
     * Update all playlists, a playlist added); due by its own age (Settings › EPG: every few hours); with the playlists'
     * automatic refresh (each open, when they are set to be read on open); a category shown again.
     */
    static final int GUIDE_MANUAL = 0, GUIDE_AGE = 1, GUIDE_WITH_LISTS = 2, GUIDE_SHOWN = 3, GUIDE_RETRY = 4;
    private static final String[] GUIDE_REASONS = {"manual", "age", "lists", "shown", "retry"};
    /** A guide read that failed: when (wall), and how many in a row (0: the last one worked). Kept across starts. */
    private static final String GUIDE_FAILED_AT = "guideFailedAt", GUIDE_FAILS = "guideFails";
    /** How long after a failed read the guide is tried again while something plays: its 1st, 2nd, later failures. */
    static final long[] GUIDE_RETRY_MS = {15 * 60_000L, 30 * 60_000L, 60 * 60_000L};
    /** While a retry is due and the line has no room (PlayHealth.room), looked at again this often. */
    static final long GUIDE_RETRY_LOOK_MS = 5 * 60_000L;

    /** Pure: when the guide is tried again after its fails-th failure in a row at failedAt (Long.MAX_VALUE: never failed). */
    static long guideRetryAt(int fails, long failedAt) {
        if (fails <= 0 || failedAt <= 0) return Long.MAX_VALUE;
        return failedAt + GUIDE_RETRY_MS[Math.min(fails, GUIDE_RETRY_MS.length) - 1];
    }

    /** A guide read ended: failed (counted, timed) or not (the count cleared). */
    private void guideFailed(boolean failed) {
        SharedPreferences p = prefs();
        int fails = p.getInt(GUIDE_FAILS, 0);
        if (!failed && fails == 0) return;
        p.edit().putInt(GUIDE_FAILS, failed ? fails + 1 : 0).putLong(GUIDE_FAILED_AT, failed ? System.currentTimeMillis() : 0L).apply();
        // Looked at again when its retry comes due (a channel may be playing by then: retryGuideWhilePlaying).
        if (failed) lookForRetryIn(GUIDE_RETRY_MS[Math.min(fails + 1, GUIDE_RETRY_MS.length) - 1] + 1_000L);
    }

    /** maybeRefresh run again in ms (once at a time), for the guide's retry. */
    private void lookForRetryIn(long ms) {
        if (Exec.inline || !retryLooking.compareAndSet(false, true)) return;
        Exec.main.postDelayed(() -> {
            retryLooking.set(false);
            Exec.io(refreshLater);
        }, ms);
    }

    /** How many retries of a failed guide read were started while something played (the tests). */
    static final java.util.concurrent.atomic.AtomicInteger guideRetries = new java.util.concurrent.atomic.AtomicInteger();
    private final AtomicBoolean retryLooking = new AtomicBoolean();

    /**
     * Something plays and the guide's last read failed: read again now when its time has come (guideRetryAt) and the line
     * has room beside the picture (PlayHealth.room); else looked at again then (or in GUIDE_RETRY_LOOK_MS). Only the
     * guide, never the playlists or the films; its download let go of once the picture's buffer drains (refreshGuide).
     */
    private void retryGuideWhilePlaying(long now) {
        SharedPreferences p = prefs();
        long at = guideRetryAt(p.getInt(GUIDE_FAILS, 0), p.getLong(GUIDE_FAILED_AT, 0L));
        if (at == Long.MAX_VALUE || GuidePrefs.guides(app, guideUrl).isEmpty()) return;
        if (now >= at && !guideBusy.get() && PlayHealth.room()) {
            guideRetries.incrementAndGet();
            refreshGuide(null, GUIDE_RETRY);
            return;
        }
        lookForRetryIn(now >= at ? GUIDE_RETRY_LOOK_MS : Math.min(at - now + 1_000L, GUIDE_RETRY_MS[GUIDE_RETRY_MS.length - 1]));
    }
    /** When the guide's servers were last asked and answered (changed or not): its age counts from then. */
    private static final String GUIDE_CHECKED_AT = "guideCheckedAt";
    /** What the guide was last read from (its addresses, the time shift, the playlists): changed, it is read again. */
    private static final String GUIDE_SOURCE = "guideSource";

    /**
     * Pure: why the guide is read from its servers now (a GUIDE_REASONS word), or null when it is not: the family asked,
     * or channels shown again: always; with nothing on the TV: "first"; read from other addresses or playlists than last
     * time: "changed"; else only once due by its age (hours: Settings › EPG, 0 never): "age". A guide read on one open is
     * never read again on the next a few minutes later (the device's 97 s parse on every open).
     */
    static String guideWhy(int reason, boolean haveGuide, boolean sameSource, long ageMs, int hours) {
        if (reason == GUIDE_MANUAL || reason == GUIDE_SHOWN || reason == GUIDE_RETRY) return GUIDE_REASONS[reason];
        if (!haveGuide) return "first";
        if (!sameSource) return "changed";
        if (hours > 0 && ageMs > hours * 3600_000L) return "age";
        return null;
    }

    /**
     * A guide read whole reaches AHEAD_MS on; while it was read less than this long ago, its servers are asked with what
     * they said then (a 304, or the same guide again, keeps the one on the TV: it still reaches 9 hours on).
     */
    static final long GUIDE_FRESH_MS = 3 * 3600_000L;
    private static final String GUIDE_URLS = "guideUrls";

    /** As above, timed for an update's log line (null: on its own), for a reason (GUIDE_MANUAL ...). */
    private void refreshGuide(UpdateLog log, int reason) {
        // The playlists' own guides, then Settings → Guide's (each read in the guide's own time when it is shifted).
        String urls = GuidePrefs.guides(app, guideUrl);
        long shift = GuidePrefs.shiftMs(app);
        List<Channel> channels = current.index.channels;
        if (urls.isEmpty() || channels.isEmpty() || !guideBusy.compareAndSet(false, true)) {
            if (log != null) log.end(GUIDE);
            return;
        }
        // A retry beside the picture: its download let go of once the buffer that was there has drained.
        long bufferWas = PlayHealth.bufferedNow();
        java.util.function.BooleanSupplier stop = reason != GUIDE_RETRY ? null
                : () -> Playing.busy() && PlayHealth.draining(bufferWas, PlayHealth.bufferedNow());
        Exec.io(() -> {
            long t0 = StreamGate.now();
            List<Fetch.Spool> spools = new ArrayList<>();
            boolean asked = false;
            try {
                // Only the channels the screens can show: one hidden away (its category hidden and not a favourite or a
                // recent one, or hidden by the family) is never parsed into memory (guideShown reads it again if shown).
                Set<String> leftOut = leftOutNow(channels);
                // The channels watched first (favourites, recent, the last one, the guide's first rows): parsed first when
                // there is no guide on screen at all, so those show while the rest is read.
                Set<String> first = guide.isEmpty() ? guideFirst() : Collections.emptySet();
                Map<String, List<String>> ids = new HashMap<>(), names = new HashMap<>();
                Map<String, List<String>> firstIds = new HashMap<>(), firstNames = new HashMap<>();
                int kept = 0, firstCount = 0;
                for (Channel main : channels) {
                    if (leftOut.contains(main.key)) continue;
                    kept++;
                    boolean early = first.contains(main.key);
                    if (early) firstCount++;
                    guideKeys(main, ids, names);
                    if (early) guideKeys(main, firstIds, firstNames);
                }
                IOException last = null;
                long now = System.currentTimeMillis();
                Map<String, Long> since = GuideShift.since(since(channels, now), shift);
                String sig = Fetch.key(urls + "|" + shift + "|" + fingerprint + "|" + leftOutKey(leftOut));
                // Read again only for a reason (guideWhy): never on an open soon after the last read, which the copy on
                // the TV (GuideCopy, a few seconds) covers.
                String source = Fetch.key(urls + "|" + shift + "|" + fingerprint);
                long checked = Math.max(guideAt, prefs().getLong(GUIDE_CHECKED_AT, 0L));
                long age = checked <= 0 ? Long.MAX_VALUE : Math.max(0L, now - checked);
                // (Nothing kept yet, from a build before this was: as the guide on the TV's.)
                String keptSource = prefs().getString(GUIDE_SOURCE, "");
                String why = guideWhy(reason, !guide.isEmpty(), keptSource.isEmpty() || source.equals(keptSource), age,
                        GuidePrefs.guideHours(app));
                String ageWords = "age=" + (age == Long.MAX_VALUE ? "none" : (age / 60_000L) + "min");
                if (why == null) {
                    Perf.ms("guide.skip", StreamGate.now() - t0, "fresh " + ageWords + " asked=" + GUIDE_REASONS[reason]);
                    return;
                }
                Perf.ms("guide.why", StreamGate.now() - t0, why + " " + ageWords);
                asked = true;
                // The servers asked with what they said last time while the guide on the TV is theirs and still new enough.
                boolean ask = !guide.isEmpty() && !trimmed && now - guideAt < GUIDE_FRESH_MS && guideKept()
                        && sig.equals(prefs().getString(GUIDE_URLS, ""));
                List<String> list = new ArrayList<>();
                for (String url : urls.split(" ")) if (!url.isEmpty() && !list.contains(url)) list.add(url);
                boolean same = ask;
                for (int pass = 0; pass < 2; pass++) {
                    boolean again = false;
                    for (int i = 0; i < list.size(); i++) {
                        // Each read whole into a file first (Fetch.Spool): one the same as last time is never parsed.
                        try {
                            Fetch.Spool sp = Fetch.spool(app, list.get(i), null, pass == 0 && ask, spoolFile(i), true, stop);
                            spools.add(sp);
                            if (sp.notModified) {
                                if (log != null) log.notModified();
                                again = true;
                                continue;
                            }
                            same &= sp.same;
                        } catch (IOException e) {
                            last = e;
                            same = false;
                        }
                    }
                    // Every server said nothing changed (or gave the same guide again): the TV's guide stays as it is.
                    if (same || !again) break;
                    // Some changed, some said not: the guide is made of them all, in their order, so all read whole again.
                    for (Fetch.Spool sp : spools) sp.close();
                    spools.clear();
                    last = null;
                }
                long bytes = 0;
                for (Fetch.Spool sp : spools) bytes += sp.answer.bytes();
                long got = StreamGate.now() - t0;
                if (log != null) log.step(GUIDE, "get", got, UpdateLog.size(bytes));
                Perf.ms("guide.fetch", got, same ? "unchanged" : "changed");
                if (same) {
                    if (log != null) log.unchanged(GUIDE);
                } else {
                    // Parsed and stored at background priority (nobody waits on it; Exec.IO is shared, so put back after).
                    int was = Exec.lower();
                    try {
                        // Nothing on screen yet: the channels watched first parsed alone and shown, then the whole guide.
                        // Only while there is still nothing (the disk copy may have come in during the download): a pass
                        // whose answer isn't used is a whole guide parsed for nothing.
                        if (firstCount > 0 && firstCount < kept && guide.isEmpty()) {
                            long t = StreamGate.now();
                            Map<String, Guide.Schedule> early = parseGuide(spools, firstIds, firstNames, now, shift, since);
                            if (!early.isEmpty() && guide.isEmpty()) {
                                guideWhole(early);
                                changed();
                                Perf.ms("guide.first", StreamGate.now() - t, "net channels=" + early.size());
                            }
                        }
                        long tp = StreamGate.now();
                        Map<String, Guide.Schedule> g = parseGuide(spools, ids, names, now, shift, since);
                        if (g.isEmpty() && last != null) throw last;
                        Perf.ms("guide.full", StreamGate.now() - tp, "net channels=" + g.size() + " leftOut=" + leftOut.size());
                        long t = StreamGate.now();
                        guideWhole(g);
                        guideLeftOut = leftOut;
                        trimmed = false;
                        guideAt = System.currentTimeMillis();
                        writeGuide();
                        if (log != null) log.step(GUIDE, "store", StreamGate.now() - t, null);
                        changed();
                    } finally {
                        Exec.restore(was);
                    }
                }
                for (Fetch.Spool sp : spools) Fetch.keep(app, sp.answer);
                SharedPreferences.Editor done = prefs().edit().putString(GUIDE_URLS, sig).putString(GUIDE_LEFT_OUT, leftOutKey(leftOut));
                // Asked and answered (changed or the same): its age counts from now, and from these addresses.
                if (last == null) done.putLong(GUIDE_CHECKED_AT, System.currentTimeMillis()).putString(GUIDE_SOURCE, source);
                done.apply();
                guideFailed(last != null);
                if (log != null) {
                    long[] n = guideSize();
                    log.count(GUIDE, "n=" + n[0] + "/" + n[1]);
                }
            } catch (IOException | RuntimeException e) {
                // The channels play without it; tried again at the next refresh, or sooner while something plays
                // (retryGuideWhilePlaying). Never the address (it holds the login).
                android.util.Log.w("HomefieldTv", "guide not read: " + e.getClass().getSimpleName());
                if (asked) {
                    guideFailed(true);
                    Perf.ms("guide.failed", StreamGate.now() - t0, e instanceof Fetch.Stopped ? "stopped: the picture's buffer drained" : "");
                }
            } finally {
                for (Fetch.Spool sp : spools) sp.close();
                guideBusy.set(false);
                if (log != null) log.end(GUIDE);
            }
        });
    }

    /** What the leftOut channels were, kept with the guide's copy (a start finds a category shown since: guideShown). */
    private static final String GUIDE_LEFT_OUT = "guideLeftOut";

    /** Where the i-th guide is read into before it is parsed (Fetch.Spool). */
    private File spoolFile(int i) {
        return new File(app.getCacheDir(), "guide-" + i + ".xml.gz");
    }

    /** A channel's guide ids (its own, or its backups': another playlist's guide may have it), else its name, into ids/names. */
    private static void guideKeys(Channel main, Map<String, List<String>> ids, Map<String, List<String>> names) {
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
                String k = Names.key(c.name);
                if (k.isEmpty()) continue;
                List<String> l = names.get(k);
                if (l == null) names.put(k, l = new ArrayList<>(1));
                if (!l.contains(main.key)) l.add(main.key);
            }
        }
    }

    /** The guides read (spools, in their order) parsed for these channels: the first guide with a channel wins it. */
    private static Map<String, Guide.Schedule> parseGuide(List<Fetch.Spool> spools, Map<String, List<String>> ids,
                                                          Map<String, List<String>> names, long now, long shift,
                                                          Map<String, Long> since) throws IOException {
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (Fetch.Spool sp : spools) {
            try (InputStream in = sp.open()) {
                if (in == null) continue;
                guideParses.incrementAndGet();
                Map<Guide.Schedule, Guide.Schedule> shifted = new java.util.IdentityHashMap<>();
                for (Map.Entry<String, Guide.Schedule> e : Guide.read(in, ids, names, now - shift, since).entrySet()) {
                    if (g.containsKey(e.getKey())) continue;
                    // A shared schedule shifted once, still shared.
                    Guide.Schedule sh = shifted.get(e.getValue());
                    if (sh == null) shifted.put(e.getValue(), sh = GuideShift.by(e.getValue(), shift));
                    g.put(e.getKey(), sh);
                }
            }
        }
        return g;
    }

    /**
     * The channels whose programmes the guide leaves out now (never parsed into memory): those hidden by the family, and
     * those in a hidden category that aren't a favourite or a recent channel (Favourites and Recent keep showing them).
     * Locked channels are kept (the PIN shows them). Off the main thread.
     */
    private Set<String> leftOutNow(List<Channel> channels) {
        Set<String> hiddenGroups;
        try {
            ChannelEdits.load(app);
            hiddenGroups = com.gathin.homefieldtv.prefs.Categories.hidden(app);
        } catch (RuntimeException e) {
            return Collections.emptySet();
        }
        boolean anyHidden = ChannelEdits.snapshot(app).anyHidden();
        if (hiddenGroups.isEmpty() && !anyHidden) return Collections.emptySet();
        Set<String> recent = new HashSet<>(recentPicks().keys);
        Set<String> out = new HashSet<>();
        for (Channel c : channels) {
            if (anyHidden && ChannelEdits.hidden(c)) out.add(c.key);
            else if (hiddenGroups.contains(c.group) && !recent.contains(c.key) && !isFavourite(c)) out.add(c.key);
        }
        return out;
    }

    /** Pure: a short key for a set of channel keys (the same set, the same key, in any order). */
    static String leftOutKey(Set<String> keys) {
        if (keys.isEmpty()) return "";
        long h = 0;
        for (String k : keys) h += k.hashCode() * 0x9E3779B97F4A7C15L + (k.length() << 7);
        return keys.size() + ":" + Long.toHexString(h);
    }

    /**
     * What is hidden changed (Shown): a channel the guide left out (leftOutNow) now shown reads the guide again, so it
     * has its programmes; nothing is done when channels were only hidden. Quick on the caller's thread.
     */
    private void guideShown() {
        if (Exec.inline || guide.isEmpty()) return;
        Exec.work(() -> {
            Set<String> was = guideLeftOut;
            List<Channel> channels = current.index.channels;
            if (was.isEmpty() || channels.isEmpty()) return;
            Set<String> now = leftOutNow(channels);
            for (String k : was) {
                if (!now.contains(k)) {
                    refreshGuide();
                    return;
                }
            }
        });
    }

    /**
     * The guide's channels watched first: the favourites, the recent channels, the last channel and the one before it,
     * and the guide's first rows and those around the last channel (the rows the guide opens on). Its disk copy keeps
     * these ahead of the rest (GuideCopy), so a start reads them alone first.
     */
    Set<String> guideFirst() {
        Set<String> out = new HashSet<>();
        try {
            for (String k : picks().keys) firstRow(out, k);
            for (String k : recentPicks().keys) firstRow(out, k);
            String lastKey = prefs().getString(own("last"), null);
            firstRow(out, lastKey);
            firstRow(out, prefs().getString(own("before"), null));
            List<Channel> all = lists().all;
            for (int i = 0; i < Math.min(FIRST_ROWS, all.size()); i++) out.add(all.get(i).key);
            Channel last = lastKey == null ? null : byKey(lastKey);
            int at = last == null ? -1 : all.indexOf(last);
            for (int i = Math.max(0, at - FIRST_ROWS / 2); at >= 0 && i < Math.min(all.size(), at + FIRST_ROWS / 2); i++) {
                out.add(all.get(i).key);
            }
        } catch (RuntimeException ignored) {
            // what there is of them
        }
        return out;
    }

    /** How many of the guide's first rows (and around the last channel) count as watched first. */
    static final int FIRST_ROWS = 40;

    private void firstRow(Set<String> out, String key) {
        if (key == null || key.isEmpty()) return;
        out.add(key);
        Channel c = byKey(key);
        if (c != null) out.add(c.key);
    }

    /** The guide put in place whole (any part still being read for the one before is not put in after it). */
    private synchronized void guideWhole(Map<String, Guide.Schedule> g) {
        guide = g;
        guidePartial = false;
        guideGen++;
        guideMissing.clear();
        guideWanted.clear();
    }

    /** A part of the guide read for guide gen put in beside what is there (never over it); false once it is another. */
    private boolean guideMore(Map<String, Guide.Schedule> part, int gen) {
        synchronized (this) {
            if (gen != guideGen) return false;
            Map<String, Guide.Schedule> m = new HashMap<>(guide.size() + part.size() * 2);
            m.putAll(guide);
            for (Map.Entry<String, Guide.Schedule> e : part.entrySet()) m.putIfAbsent(e.getKey(), e.getValue());
            guide = m;
        }
        changed();
        return true;
    }

    /** One channel's guide put in place of what it had (GuideFill: its run-out row filled); the listeners told. Any thread. */
    void guideFilled(String key, Guide.Schedule s) {
        if (key == null || s == null) return;
        synchronized (this) {
            Map<String, Guide.Schedule> m = new HashMap<>(guide.size() * 2 + 2);
            m.putAll(guide);
            m.put(key, s);
            guide = m;
        }
        changed();
    }

    /** A channel a screen shows while only the guide's first part is in: read from the copy now, with others asked meanwhile. */
    private void wantGuide(String key) {
        if (guideMissing.contains(key) || !guideWanted.add(key)) return;
        if (guideFilling.compareAndSet(false, true)) Exec.io(this::fillWanted);
    }

    /** The channels asked for (wantGuide) read from the guide's copy, at the ordinary priority, and put in. */
    private void fillWanted() {
        try {
            // The rest being read meanwhile on the quiet thread: at the ordinary priority too, someone is waiting.
            Exec.hurryQuiet();
            while (guidePartial && !guideWanted.isEmpty()) {
                Set<String> keys = new HashSet<>(guideWanted);
                guideWanted.removeAll(keys);
                int gen = guideGen;
                long t = StreamGate.now(), wall = System.currentTimeMillis();
                GuideCopy.Got got = GuideCopy.readKeys(file(GUIDE_COPY), fingerprint, since(current.index.channels, wall),
                        wall - Guide.BEHIND_MS, keys);
                if (got == null) break;
                for (String k : keys) if (!got.guide.containsKey(k)) guideMissing.add(k);
                if (!got.guide.isEmpty()) guideMore(got.guide, gen);
                Perf.ms("guide.onDemand", StreamGate.now() - t, "asked=" + keys.size() + " found=" + got.guide.size());
            }
        } finally {
            guideFilling.set(false);
        }
        if (guidePartial && !guideWanted.isEmpty() && guideFilling.compareAndSet(false, true)) Exec.io(this::fillWanted);
    }

    /** How many guide channels the rest of the guide is put in at a time (restOfGuide: the screens told after each). */
    static final int GUIDE_CHUNK = 2_000;

    /**
     * The rest of the guide after its first part, read from its copy once the live picture has settled (StartQuiet), on
     * the quiet thread, GUIDE_CHUNK channels first and then twice as many each time (the screens told after each part,
     * a few times rather than a dozen), each put in beside what is there; not when the guide was put in place whole
     * meanwhile (a refresh, a trim). Read once the picture has settled already (the channels read after it: the
     * Streamer's 100,000), it goes at once at background priority on its own thread, not behind the quiet thread's other
     * work: there it waited for the films' read, and the guide showed only its first part a minute on.
     */
    private void restOfGuide(String fp, int gen) {
        Runnable rest = () -> {
            if (gen != guideGen) return;
            guideRest = true;
            long t = StreamGate.now();
            try {
                long wall = System.currentTimeMillis();
                boolean whole = GuideCopy.readRest(file(GUIDE_COPY), fp, since(current.index.channels, wall), wall - Guide.BEHIND_MS,
                        GUIDE_CHUNK, true, part -> guideMore(part, gen));
                synchronized (this) {
                    if (gen == guideGen) guidePartial = false;
                }
                if (whole) {
                    long ms = StreamGate.now() - t;
                    StartClock.note("cache.guide.rest", ms);
                    Perf.ms("guide.full", ms, "disk channels=" + guide.size());
                }
            } finally {
                guideRest = false;
            }
            changed();
        };
        if (StartQuiet.holding()) {
            StartQuiet.after(rest);
            return;
        }
        guideRest = true;
        Exec.alone("homefield-guide", () -> {
            try {
                rest.run();
            } finally {
                guideRest = false;
            }
        });
    }

    /**
     * How far back the guide is kept for each channel with catch-up (by key): its archive, at most Guide.PAST_DAYS;
     * the others keep the last hour (Guide.BEHIND_MS).
     */
    private static Map<String, Long> since(List<Channel> channels, long now) {
        Map<String, Long> out = new HashMap<>();
        for (Channel c : channels) {
            Channel s = Catchup.source(c);
            if (s != null) out.put(c.key, now - Math.min(s.archiveDays, Guide.PAST_DAYS) * 86_400_000L);
        }
        return out;
    }

    // ---- the disk copy (the app's private files) --------------------------------------------------------------------

    private File file(String name) {
        File dir = new File(app.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, name);
    }

    static String cell(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    /** The channels' disk copy: Packed's binary form (ChannelCopy), or the text one from before it, read once. */
    static final String CHANNEL_COPY = "channels.bin";

    private boolean channelsKept() {
        return file(CHANNEL_COPY).exists() || file("channels.tsv").exists();
    }

    private void writeCache() {
        try {
            ChannelCopy.write(file(CHANNEL_COPY), BuildStamp.of(app), fingerprint, ChannelCopy.hiddenKey(hiddenOff()), loadedAt, guideUrl,
                    raw, current.index);
            //noinspection ResultOfMethodCallIgnored
            file("channels.tsv").delete();
            return;
        } catch (IOException e) {
            // the text copy as before
        }
        writeCacheText();
    }

    /** The channels' text copy (channels.tsv): only when the binary one couldn't be written. */
    private void writeCacheText() {
        File f = file("channels.tsv"), tmp = file("channels.tsv.tmp");
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8), 64 * 1024)) {
            w.write("v2\t" + fingerprint + "\t" + loadedAt + "\t" + cell(guideUrl) + "\n");
            // Every channel as the playlists gave them (the hidden playlists' too): read back, they are made one again
            // (merged), the hidden ones left out then.
            for (Channel main : raw.isEmpty() ? current.index.channels : raw) {
                List<Channel> rows = new ArrayList<>(1 + (raw.isEmpty() ? main.alternates.size() : 0));
                rows.add(main);
                if (raw.isEmpty()) rows.addAll(main.alternates);
                for (Channel c : rows) {
                    w.write(cell(c.key) + "\t" + cell(c.name) + "\t" + cell(c.group) + "\t" + cell(c.logo) + "\t" + cell(c.url) + "\t"
                            + cell(c.tvgId) + "\t" + cell(c.userAgent) + "\t" + cell(c.referrer) + "\t" + c.number + "\t"
                            + cell(c.catchup) + "\t" + cell(c.catchupSource) + "\t" + c.archiveDays + "\t" + cell(c.zone) + "\n");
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
        long t = StreamGate.now();
        try {
            // The channels watched first ahead of the rest, so the next start reads those alone first (readGuide).
            GuideCopy.write(file(GUIDE_COPY), fingerprint, guideAt, guide, System.currentTimeMillis(), guideFirst());
            //noinspection ResultOfMethodCallIgnored
            file("guide.tsv").delete();
            StartClock.note("guide.write", StreamGate.now() - t);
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
            // v3: each programme's own picture and its kind after its description (the pictures shown at once next time).
            w.write("v3\t" + fingerprint + "\t" + guideAt + "\n");
            for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) {
                Guide.Schedule s = e.getValue();
                String key = cell(e.getKey());
                for (int i = 0; i < s.start.length; i++) {
                    w.write(key);
                    w.write('\t');
                    w.write(Long.toString(s.start[i]));
                    w.write('\t');
                    w.write(Long.toString(s.stop[i]));
                    w.write('\t');
                    w.write(cell(s.title[i]));
                    w.write('\t');
                    w.write(cell(s.desc[i]));
                    w.write('\t');
                    w.write(cell(s.pic(i)));
                    w.write('\t');
                    w.write(Integer.toString(s.kind == null || i >= s.kind.length ? 0 : s.kind[i]));
                    w.write('\n');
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

    /** The channels' disk copy read (the guide's after: readGuide), true when there was one for these playlists. */
    private boolean readCache() {
        if (Sources.inUse(app).isEmpty()) return false;
        String fp = Sources.fingerprint(app);
        // A text copy there is newer than any binary one (writing the binary takes the text away).
        long t0 = StreamGate.now();
        ChannelCopy.Got got = file("channels.tsv").exists() ? null
                : ChannelCopy.read(file(CHANNEL_COPY), BuildStamp.of(app), fp, ChannelCopy.hiddenKey(hiddenOff()));
        long readMs = StreamGate.now() - t0;
        if (got != null) {
            // Read again since with nothing new (the copy not written again): when that was.
            long at = Math.max(got.at, prefs().getLong(LOADED_AT, 0));
            long t1 = StreamGate.now();
            String how;
            // Made with these playlists hidden: the lists as they were; else made again from the channels. A copy whose
            // channels aren't in their providers' order (kept by an older build) is made again in it, and kept so.
            if (providerOrder(got.raw) != got.raw) {
                apply(got.raw, fp, got.guideUrl, at);
                writeCache();
                how = "reordered";
            } else if (got.mains != null) {
                apply(got.raw, new Lists.Index(Collections.unmodifiableList(got.mains), got.lower, got.genre), fp, got.guideUrl, at);
                how = "kept";
            } else {
                // Made by a build with other rules (BuildStamp: the install time, before DATA) or with other playlists
                // hidden: the lists made again from the channels (every name matched: seconds on the Streamer, and most of
                // the start's garbage) and the copy written again, so the next start reads them as they are. Before
                // this the copy was never written again here, and every start made them again (Streamer: 13 s).
                apply(got.raw, fp, got.guideUrl, at);
                writeCache();
                how = "remade";
            }
            Perf.ms("channels.copy", readMs, how + " lists=" + (StreamGate.now() - t1) + "ms n=" + got.raw.size());
            return true;
        }
        Perf.ms("channels.copy", readMs, "none");
        if (!readCacheText(fp)) return false;
        // Read from the text copy once (or one made by another build): kept in the binary form from now on.
        writeCache();
        return true;
    }

    private boolean readCacheText(String fp) {
        File f = file("channels.tsv");
        if (!f.exists()) return false;
        List<Channel> list = new ArrayList<>();
        String gUrl;
        long at;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            String head = r.readLine();
            String[] h = head == null ? new String[0] : head.split("\t", -1);
            // v1 (before catch-up): shown at once, and read again from the providers straight away for the archive.
            boolean v1 = h.length >= 3 && "v1".equals(h[0]);
            if (h.length < 3 || !(v1 || "v2".equals(h[0])) || !fp.equals(h[1])) return false;
            at = v1 ? 0 : Long.parseLong(h[2]);
            // Read again since with nothing new (the copy not written again): when that was.
            if (!v1) at = Math.max(at, prefs().getLong(LOADED_AT, 0));
            gUrl = h.length > 3 ? h[3] : "";
            String[] c = new String[13];
            for (String line; (line = r.readLine()) != null; ) {
                int n = cells(line, c);
                if (n < 9) continue;
                if (n >= 13) {
                    list.add(new Channel(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], number(c[8]), c[9], c[10], number(c[11]), c[12]));
                } else {
                    list.add(new Channel(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], number(c[8])));
                }
            }
        } catch (IOException | NumberFormatException e) {
            return false;
        }
        apply(list, fp, gUrl, at);
        return true;
    }

    /** Pure: a line's tab-separated cells into out (as many as fit), how many it has; no array made a line. */
    static int cells(String line, String[] out) {
        int n = 0, from = 0, len = line.length();
        while (n < out.length) {
            int tab = line.indexOf('\t', from);
            out[n++] = tab < 0 ? line.substring(from) : line.substring(from, tab);
            if (tab < 0) return n;
            from = tab + 1;
        }
        return from <= len ? n + 1 : n;
    }

    private void readGuide(String fp) {
        long t = StreamGate.now(), now = System.currentTimeMillis();
        if (!file("guide.tsv").exists()) {
            Map<String, Long> since = since(current.index.channels, now);
            // The channels watched first alone (the copy keeps them ahead), the rest after the live picture has settled,
            // on the quiet thread (restOfGuide); a copy with nothing after them (or an older one) read whole as before.
            GuideCopy.Got got = GuideCopy.readFirst(file(GUIDE_COPY), fp, since, now - Guide.BEHIND_MS);
            if (got != null) {
                int gen;
                synchronized (this) {
                    guideWhole(got.guide);
                    guidePartial = got.rest;
                    gen = guideGen;
                    guideAt = got.at;
                }
                long ms = StreamGate.now() - t;
                StartClock.note(got.rest ? "cache.guide.first" : "cache.guide", ms);
                Perf.ms(got.rest ? "guide.first" : "guide.full", ms, "disk channels=" + got.guide.size());
                if (got.rest) restOfGuide(fp, gen);
                leftOutKept();
                return;
            }
        }
        readGuideText(fp);
        StartClock.note("cache.guide.tsv", StreamGate.now() - t);
        // Read from the text copy once: kept in the binary form from now on.
        if (!guide.isEmpty() && file("guide.tsv").exists()) {
            try {
                GuideCopy.write(file(GUIDE_COPY), fp, guideAt, guide, now, guideFirst());
                //noinspection ResultOfMethodCallIgnored
                file("guide.tsv").delete();
            } catch (IOException ignored) {
                // read from the text copy again next time
            }
        }
    }

    /**
     * The guide read from its copy: which channels it left out (leftOutNow), as they are now when the copy was made with
     * the same ones hidden; else a category shown since it was made has no programmes in it, so the guide is read again
     * once the first screen is up (and the live picture has settled). Off the main thread, after the start's own work.
     */
    private void leftOutKept() {
        if (Exec.inline) return;
        StartQuiet.after(() -> {
            List<Channel> channels = current.index.channels;
            Set<String> now = leftOutNow(channels);
            String was = prefs().getString(GUIDE_LEFT_OUT, null);
            // Kept by a build that left nothing out (none said): every channel is in it.
            if (was == null) return;
            if (leftOutKey(now).equals(was)) {
                guideLeftOut = now;
                return;
            }
            // Made with other channels hidden: those shown now read in again.
            StartClock.whenPainted(this::refreshGuide);
        });
    }

    private void readGuideText(String fp) {
        File f = file("guide.tsv");
        if (!f.exists()) return;
        Map<String, Guide.Builder> b = new HashMap<>();
        com.gathin.broadcast.PicLinks.Builder links = new com.gathin.broadcast.PicLinks.Builder();
        long at;
        long now = System.currentTimeMillis();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            String head = r.readLine();
            String[] h = head == null ? new String[0] : head.split("\t", -1);
            // v2 had no pictures or kinds (read again from the guide when it is next due).
            boolean v3 = h.length >= 3 && "v3".equals(h[0]);
            if (h.length < 3 || !(v3 || "v2".equals(h[0])) || !fp.equals(h[1])) return;
            at = Long.parseLong(h[2]);
            Map<String, String> pool = new HashMap<>();
            Map<String, Long> since = since(current.index.channels, now);
            String[] c = new String[7];
            for (String line; (line = r.readLine()) != null; ) {
                int n = cells(line, c);
                if (n < 4) continue;
                long stop = Long.parseLong(c[2]);
                Long from = since.get(c[0]);
                if (stop < (from != null ? from : now - Guide.BEHIND_MS)) continue;
                Guide.Builder bl = b.get(c[0]);
                if (bl == null) b.put(c[0], bl = new Guide.Builder());
                int pic = v3 && n > 5 && links.bytes() <= Guide.PIC_BUDGET ? links.add(c[5]) : -1;
                byte kind = v3 && n > 6 ? kindOf(c[6]) : 0;
                bl.add(Long.parseLong(c[1]), stop, shared(pool, c[3]), n > 4 ? shared(pool, c[4]) : "", pic, kind);
            }
        } catch (IOException | NumberFormatException e) {
            return;
        }
        com.gathin.broadcast.PicLinks all = links.build();
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (Map.Entry<String, Guide.Builder> e : b.entrySet()) g.put(e.getKey(), e.getValue().build(all));
        guideWhole(g);
        guideAt = at;
    }

    /** A programme's kind as kept (its code), 0 for none or anything else. */
    private static byte kindOf(String s) {
        try {
            return s.isEmpty() ? 0 : Byte.parseByte(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String shared(Map<String, String> pool, String s) {
        if (s.isEmpty()) return "";
        String had = pool.get(s);
        if (had != null) return had;
        pool.put(s, s);
        return s;
    }

    // ---- listeners ------------------------------------------------------------------------------------------

    /** A listener's time on the main thread over this (ms) is written to the HFPerf log with its name (library.listener). */
    public static final long SLOW_LISTENER_MS = 16;

    /** Each listener's name for the HFPerf log (a constant word: the class that listens), by the listener itself. */
    private final Map<Runnable, String> names = new java.util.concurrent.ConcurrentHashMap<>();
    /** The main thread's message that tells the listeners (its what; its obj the library): one waiting at a time. */
    private static final int TELL = 0x4c43;
    /** Tests: how many times the listeners have been told (each telling: every listener once). */
    private final java.util.concurrent.atomic.AtomicInteger tellings = new java.util.concurrent.atomic.AtomicInteger();

    public void addListener(Runnable r) { listeners.add(r); }

    /** A listener with its name for the HFPerf log (the class that listens: a constant word, never a channel's). */
    public void addListener(String name, Runnable r) {
        if (name != null) names.put(r, name);
        listeners.add(r);
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
        // (Kept while the same listener is still added under another call: a listener is added once.)
        if (!listeners.contains(r)) names.remove(r);
    }

    /** Tests: the tellings so far. */
    public int tellings() {
        return tellings.get();
    }

    /**
     * The screens told the channels or the guide changed, on the main thread: once for a burst of changes (the channels
     * read, the lists made again, the guide read: told once, with what is there by then), each listener in a message of
     * its own (so a frame can be drawn between two), timed: one over SLOW_LISTENER_MS is written with its name.
     */
    private void changed() {
        android.os.Handler h = Exec.main;
        synchronized (tell) {
            // A telling already waiting: this change goes with it (it is taken off the queue as it starts, so a change
            // while the listeners are being told is told again).
            if (h.hasMessages(TELL, this)) return;
            android.os.Message m = android.os.Message.obtain(h, Exec.guardMain ? Exec.onMain(tell) : tell);
            m.what = TELL;
            m.obj = this;
            h.sendMessage(m);
        }
    }

    private final Runnable tell = this::tell;

    /**
     * The playlists were renamed or put in another order (Settings): the screens that list them are told, as for any
     * change. Nothing is read or made again for it.
     */
    public void listed() {
        changed();
    }

    private void tell() {
        tellings.incrementAndGet();
        for (Runnable r : listeners) Exec.main(() -> {
            // Taken away meanwhile (a screen closed, a once-only listener done): not told.
            if (listeners.contains(r)) told(r, names.get(r));
        });
    }

    /** One listener told (main thread), what a stall's line says the main thread was doing (MainWatch) set around it. */
    private static void told(Runnable r, String name) {
        String who = name != null ? name : nameOf(r);
        Perf.tag("library.changed " + who);
        long t0 = System.nanoTime();
        try {
            r.run();
        } finally {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (ms > SLOW_LISTENER_MS) Perf.ms("library.listener", ms, who);
            // A stall after it (a frame drawn with what it changed) says so.
            Perf.tag("library.changed.after " + who);
        }
    }

    /** A listener's class for the log when it has no name of its own (a lambda: the class it was written in). */
    static String nameOf(Object r) {
        String n = r.getClass().getName();
        int d = n.indexOf('$');
        if (d > 0) n = n.substring(0, d);
        return n.substring(n.lastIndexOf('.') + 1);
    }
}
