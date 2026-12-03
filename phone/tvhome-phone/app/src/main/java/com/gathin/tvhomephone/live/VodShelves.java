package com.gathin.tvhomephone.live;

import android.content.Context;

import com.gathin.broadcast.VodRows;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Watch's Movies, TV shows and Discover from the family's IPTV playlists' own categories (VodRows, as the TVs make
 * them): each playlist's film and series categories in its provider's order, with its names, read from the playlists'
 * indexes (Vod: an Xtream account's get_vod_categories and get_series_categories, an M3U's group-title), and each
 * category's titles when it is chosen. A category for adults is never shown, nor one hidden from Live TV's groups. The
 * categories last read are kept (in memory and in a small file), so Watch opens with them at once and reads them again
 * in the background. TMDB gives the pictures and words of a title only once it is opened. Off the main thread, but
 * cached().
 */
public final class VodShelves {
    private VodShelves() {}

    private static final String FILE = "vod_categories.json";
    /** A category shows at most this many titles (the first, in the provider's order). */
    public static final int MOST = 600;

    /** One title of a category, as the index has it: films or series, its name, TMDB's id (0: not given), year, poster. */
    public static final class Row {
        public final boolean series;
        public final String name, year, poster, source;
        public final int tmdb;

        Row(boolean series, String name, int tmdb, String year, String poster, String source) {
            this.series = series;
            this.name = name;
            this.tmdb = tmdb;
            this.year = year == null ? "" : year;
            this.poster = poster == null ? "" : poster;
            this.source = source;
        }
    }

    private static volatile List<VodRows.Cat> kept;
    /**
     * Each category's first FIRST titles as last read (by "s|name" or "m|name" and playlist), kept with the categories so
     * a category shows its posters at once, before (and without) its playlist's whole index being read through.
     */
    private static volatile Map<String, List<Row>> firsts = Collections.emptyMap();
    /** What the categories were read from (each playlist's index's size and time): not read through again while the same. */
    private static volatile String stamp = "";
    /** A category's first titles kept with it. */
    static final int FIRST = 40;
    /** The last categories' titles read (a few, by category), so going back to one is at once. */
    private static final Map<String, List<Row>> TITLES = new LinkedHashMap<String, List<Row>>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<Row>> e) {
            return size() > 6;
        }
    };

    /** Tests, and a playlist removed: what was kept let go (read again from the file, or the indexes, next time). */
    static void forget() {
        kept = null;
        firsts = Collections.emptyMap();
        stamp = "";
        synchronized (TITLES) {
            TITLES.clear();
        }
    }

    /** The categories read last (every one: VodRows.shown leaves out what may not show), at once; empty before any. */
    public static List<VodRows.Cat> cached(Context c) {
        List<VodRows.Cat> k = kept;
        if (k != null) return k;
        List<VodRows.Cat> out = new ArrayList<>();
        Map<String, List<Row>> first = new java.util.HashMap<>();
        String from = "";
        try (Reader r = new InputStreamReader(new FileInputStream(new File(c.getFilesDir(), FILE)), StandardCharsets.UTF_8)) {
            StringBuilder b = new StringBuilder();
            char[] buf = new char[8192];
            for (int n; (n = r.read(buf)) > 0; ) b.append(buf, 0, n);
            String text = b.toString().trim();
            // Before 5.67 a plain list of categories; now with what they were read from and their first titles.
            JSONObject root = text.startsWith("[") ? new JSONObject().put("cats", new JSONArray(text)) : new JSONObject(text);
            from = root.optString("stamp");
            JSONArray a = root.getJSONArray("cats");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                VodRows.Cat cat = new VodRows.Cat(o.optString("p"), o.optString("pn"), o.optString("n"), o.optBoolean("s"), o.optInt("c"));
                out.add(cat);
                JSONArray f = o.optJSONArray("f");
                if (f == null) continue;
                List<Row> rows = new ArrayList<>(f.length());
                for (int j = 0; j < f.length(); j++) {
                    JSONArray t = f.getJSONArray(j);
                    rows.add(new Row(cat.series, t.optString(0), t.optInt(1), t.optString(2), t.optString(3), cat.playlist));
                }
                first.put(firstKey(cat.playlist, cat.series, cat.name), Collections.unmodifiableList(rows));
            }
        } catch (Exception ignored) {
            // none yet
        }
        firsts = first;
        stamp = from;
        kept = Collections.unmodifiableList(out);
        return kept;
    }

    /** The categories that may show now: none for adults, none Live TV hides, none empty. */
    public static List<VodRows.Cat> shown(Context c) {
        Set<String> hidden = Groups.hidden(c);
        return VodRows.shown(cached(c), hidden::contains);
    }

    /**
     * Every playlist's categories read again from its index (an Xtream account's asked of its provider once a day), kept;
     * whether they changed. Off the main thread.
     */
    public static boolean refresh(Context c) {
        List<Sources.Entry> in = Sources.visible(c);
        List<File> files = new ArrayList<>();
        StringBuilder st = new StringBuilder();
        for (Sources.Entry e : in) {
            // As kept: an old index is read again in the background, and its categories at the next look.
            File f = Vod.indexNow(c, e);
            files.add(f);
            st.append(e.id).append(':').append(e.name).append(':').append(f.exists() ? f.length() + ":" + f.lastModified() : "-").append(';');
        }
        String now = st.toString();
        cached(c);
        // The indexes as they were when last read through: nothing to read (before, every look at Watch read every
        // playlist's whole index, tens of thousands of lines, to count its categories again).
        if (now.equals(stamp) && kept != null && !kept.isEmpty()) return false;
        List<VodRows.Cat> out = new ArrayList<>();
        Map<String, List<Row>> first = new java.util.HashMap<>();
        for (int i = 0; i < in.size(); i++) {
            Sources.Entry e = in.get(i);
            File f = files.get(i);
            if (!f.exists()) continue;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
                out.addAll(categoriesOf(r, e.id, e.name, first));
            } catch (IOException ignored) {
                // that playlist's left out this time
            }
        }
        List<VodRows.Cat> was = cached(c);
        boolean changed = !same(was, out);
        firsts = first;
        stamp = now;
        kept = Collections.unmodifiableList(out);
        // Read through again: a category's whole list too, next time it is asked for.
        synchronized (TITLES) {
            TITLES.clear();
        }
        JSONArray a = new JSONArray();
        try {
            for (VodRows.Cat k : out) {
                JSONArray f = new JSONArray();
                List<Row> rows = first.get(firstKey(k.playlist, k.series, k.name));
                if (rows != null) for (Row t : rows) f.put(new JSONArray().put(t.name).put(t.tmdb).put(t.year).put(t.poster));
                a.put(new JSONObject().put("p", k.playlist).put("pn", k.playlistName).put("n", k.name).put("s", k.series).put("c", k.size)
                        .put("f", f));
            }
            try (FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), FILE))) {
                o.write(new JSONObject().put("stamp", now).put("cats", a).toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            // kept in memory only
        }
        return changed;
    }

    private static String firstKey(String playlist, boolean series, String name) {
        return playlist + (series ? "|s|" : "|m|") + name;
    }

    /**
     * A category's first titles as kept with the categories (at once, any thread: no file read), or null when none are
     * kept; its whole list comes from titles().
     */
    public static List<Row> first(String playlist, boolean series, String name) {
        String key = playlist + "|" + series + "|" + name;
        synchronized (TITLES) {
            List<Row> had = TITLES.get(key);
            if (had != null) return had;
        }
        return firsts.get(firstKey(playlist, series, name));
    }

    /** A line for the performance log (Watch opened: how long its lists and first posters took). Off the main thread. */
    public static void timing(Context c, String line) {
        com.gathin.tvhomephone.App.io.execute(() -> PerfLog.note(c.getApplicationContext(), line));
    }

    private static boolean same(List<VodRows.Cat> a, List<VodRows.Cat> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            VodRows.Cat x = a.get(i), y = b.get(i);
            if (!x.id().equals(y.id()) || x.size != y.size || !x.playlistName.equals(y.playlistName)) return false;
        }
        return true;
    }

    /** A category's titles (at most MOST, in the provider's order), read from its playlist's index. Off the main thread. */
    public static List<Row> titles(Context c, String playlist, boolean series, String name) {
        String key = playlist + "|" + series + "|" + name;
        synchronized (TITLES) {
            List<Row> had = TITLES.get(key);
            if (had != null) return had;
        }
        List<Row> out = new ArrayList<>();
        Sources.Entry e = null;
        for (Sources.Entry s : Sources.inUse(c)) if (s.id.equals(playlist)) e = s;
        if (e == null) return out;
        // As kept, at once: an old index is read again in the background (Vod.indexNow).
        File f = Vod.indexNow(c, e);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 64 * 1024)) {
            out = titlesOf(r, series, name, MOST, e.id);
        } catch (IOException ignored) {
            // none
        }
        List<Row> done = Collections.unmodifiableList(out);
        synchronized (TITLES) {
            TITLES.put(key, done);
        }
        return done;
    }

    // ---- an index read (pure, for the tests) ----------------------------------------------------------------------

    /**
     * Pure: an index's categories, films' then series', each in the provider's order ("cat" rows, an Xtream account's) or
     * as they first come (an M3U's group-title), each with how many titles it has (a series once, however many episodes).
     */
    static List<VodRows.Cat> categoriesOf(BufferedReader r, String playlist, String playlistName) throws IOException {
        return categoriesOf(r, playlist, playlistName, null);
    }

    /** The same, each category's first FIRST titles put in first (by firstKey) as it goes, when given. */
    static List<VodRows.Cat> categoriesOf(BufferedReader r, String playlist, String playlistName, Map<String, List<Row>> first)
            throws IOException {
        Map<String, Set<String>> films = new LinkedHashMap<>(), shows = new LinkedHashMap<>();
        Map<String, Integer> filmCount = new LinkedHashMap<>();
        r.readLine();
        for (String line; (line = r.readLine()) != null; ) {
            String[] p = line.split("\t", -1);
            if (p.length >= 3 && p[0].equals("cat")) {
                (p[1].equals("s") ? shows : films).computeIfAbsent(p[2], k -> new LinkedHashSet<>());
                if (!p[1].equals("s")) filmCount.putIfAbsent(p[2], 0);
                continue;
            }
            if (p.length < 12) continue;
            String group = p[11].isEmpty() ? (p[0].equals("movie") ? "Movies" : "TV shows") : p[11];
            switch (p[0]) {
                case "movie":
                    films.computeIfAbsent(group, k -> new LinkedHashSet<>());
                    filmCount.merge(group, 1, Integer::sum);
                    if (first != null) keepFirst(first, playlist, false, group, p);
                    break;
                case "series":
                case "episode": {
                    boolean added = shows.computeIfAbsent(group, k -> new LinkedHashSet<>()).add(Vod.key(p[1]));
                    if (added && first != null) keepFirst(first, playlist, true, group, p);
                    break;
                }
                default:
                    break;
            }
        }
        List<VodRows.Cat> out = new ArrayList<>();
        for (String n : films.keySet()) {
            Integer k = filmCount.get(n);
            out.add(new VodRows.Cat(playlist, playlistName, n, false, k == null ? 0 : k));
        }
        for (Map.Entry<String, Set<String>> e : shows.entrySet()) out.add(new VodRows.Cat(playlist, playlistName, e.getKey(), true, e.getValue().size()));
        return out;
    }

    private static void keepFirst(Map<String, List<Row>> first, String playlist, boolean series, String group, String[] p) {
        List<Row> l = first.computeIfAbsent(firstKey(playlist, series, group), k -> new ArrayList<>());
        if (l.size() >= FIRST) return;
        String year = p[9].isEmpty() ? Vod.year(p[1]) : p[9];
        l.add(new Row(series, shown(p[1]), number(p[8]), year, p.length > 12 ? p[12] : "", playlist));
    }

    /** Pure: one category's titles from an index, in its order (a series once, under its name), at most max. */
    static List<Row> titlesOf(BufferedReader r, boolean series, String name, int max, String source) throws IOException {
        List<Row> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        r.readLine();
        for (String line; (line = r.readLine()) != null && out.size() < max; ) {
            String[] p = line.split("\t", -1);
            if (p.length < 12) continue;
            boolean isSeries = p[0].equals("series") || p[0].equals("episode");
            if (isSeries != series || !(p[0].equals("movie") || isSeries)) continue;
            String group = p[11].isEmpty() ? (series ? "TV shows" : "Movies") : p[11];
            if (!group.equals(name)) continue;
            if (isSeries && !seen.add(Vod.key(p[1]))) continue;
            String year = p[9].isEmpty() ? Vod.year(p[1]) : p[9];
            out.add(new Row(isSeries, shown(p[1]), number(p[8]), year, p.length > 12 ? p[12] : "", source));
        }
        return out;
    }

    private static final Pattern LEAD = Pattern.compile("^\\s*[\\[(|]?\\s*[A-Za-z0-9+]{1,6}\\s*[\\])|:]\\s*-?\\s*|^\\s*[A-Z]{2,3}\\s+-\\s+");
    private static final Pattern YEAR = Pattern.compile("\\s*[\\[(]?(?:19|20)\\d{2}[\\])]?\\s*$");

    /** Pure: a title's name as shown: the providers' tags before it ("EN - ", "|UK| ") and its year after it set aside. */
    static String shown(String raw) {
        String n = raw == null ? "" : raw.trim();
        for (int i = 0; i < 3; i++) {
            Matcher m = LEAD.matcher(n);
            if (!m.lookingAt() || m.end() >= n.length()) break;
            n = n.substring(m.end()).trim();
        }
        String y = YEAR.matcher(n).replaceFirst("").trim();
        return y.isEmpty() ? n : y;
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
