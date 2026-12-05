package com.gathin.homefieldtv.engine;

import android.content.Context;

import com.gathin.broadcast.Packed;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The light row index Home, Movies and TV Shows draw from at once: each playlist category's name, its size and its first
 * Shelves.ROW titles (names, posters, what plays them), and the family's own titles (Continue Watching, My List), kept in
 * memory while the whole catalogue is let go for live TV (Catalog.sleep: some 70 MB on a big playlist) and on disk in
 * Packed's binary form, so a cold start and every visit after live TV show the rows and their posters before (and
 * without) the catalogue being read back. Made again each time the catalogue is built; kept only for the playlists it was
 * made from (Catalog.fingerprint). A few thousand titles at most, a few MB: never the catalogue itself.
 *
 * <p>Before it (the family's report: "It's still taking ages for the Movies, TV Shows and Home sections to load"): after
 * 30 s of live TV, every Movies visit waited for every playlist's catalogue to be read back and merged (tens of thousands
 * of titles) before its first row could even be picked, and a cold start the same.
 */
public final class RowIndex {
    private RowIndex() {}

    static final int MAGIC = 0x48465232, MAGIC_V1 = 0x48465249; // "HFR2"; "HFRI": Packed's table before SHARE_MAX
    /** At most this many categories are kept (each its first Shelves.ROW titles), and personal titles. */
    static final int MOST_CATEGORIES = 600, MOST_PERSONAL = 300;
    /**
     * Each kind's first BIG categories keep their first Shelves.ROW titles (Home's and the first screens of Movies and TV
     * Shows), the rest their first FEW (a screen's width of posters until the catalogue is back): with 400 categories,
     * some 6,000 titles of a few fields each, about 1 MB, not the 70 MB the catalogue was.
     */
    static final int BIG = 24, FEW = 12;
    /** Tests: the index not used (the rows wait for the catalogue, as before). */
    public static volatile boolean off;

    /** What it holds: each kind's categories (titles: the first ones only, count: how many in all) and titles by key. */
    private static final class State {
        final String from;
        final List<Catalog.Category> films, series;
        final Map<String, Catalog.Title> byKey;

        State(String from, List<Catalog.Category> films, List<Catalog.Category> series, Map<String, Catalog.Title> byKey) {
            this.from = from;
            this.films = Collections.unmodifiableList(films);
            this.series = Collections.unmodifiableList(series);
            this.byKey = byKey;
        }
    }

    private static volatile State state;

    static File file(Context c) {
        return new File(new File(c.getFilesDir(), "catalog"), "rows.bin");
    }

    /** Whether it has rows (for these playlists, when from is given). */
    public static boolean ready(String from) {
        State s = state;
        return !off && s != null && (from == null || s.from.equals(from)) && (!s.films.isEmpty() || !s.series.isEmpty());
    }

    /** Each playlist's categories as the index has them (empty when it has none). */
    static List<Catalog.Category> categories(boolean series) {
        State s = state;
        if (off || s == null) return Collections.emptyList();
        return series ? s.series : s.films;
    }

    /** A title the index holds by its key, or null. */
    static Catalog.Title title(String key) {
        State s = state;
        return off || s == null || key == null ? null : s.byKey.get(key);
    }

    /** Tests: forgotten (memory only). */
    public static void forget() {
        state = null;
    }

    /**
     * Made from a catalogue just built (the playlists' categories, the family's own titles), kept in memory and written to
     * disk off the main thread. Any thread but the main one.
     */
    static void from(Context c, Catalog.Model m, String from) {
        from(c, m.filmByPlaylist, m.seriesByPlaylist, m.byKey::get, from);
    }

    /**
     * As from(Model), from each playlist's categories (each with at least its first Shelves.ROW titles, and its count) and
     * a title by its key (the family's own: Continue Watching's and My List's): the lean store makes it so (TitleStore).
     */
    static void from(Context c, List<Catalog.Category> filmCats, List<Catalog.Category> seriesCats,
                     java.util.function.Function<String, Catalog.Title> lookUp, String from) {
        if (filmCats.isEmpty() && seriesCats.isEmpty()) return;
        Map<String, Catalog.Title> byKey = new HashMap<>();
        List<Catalog.Category> films = first(filmCats, byKey), series = first(seriesCats, byKey);
        for (String k : personal(c)) {
            if (byKey.size() > MOST_CATEGORIES * Shelves.ROW + MOST_PERSONAL) break;
            Catalog.Title t = byKey.containsKey(k) ? null : lookUp.apply(k);
            if (t != null) byKey.put(k, slim(t));
        }
        State s = new State(from, films, series, byKey);
        state = s;
        try {
            write(file(c), s);
        } catch (IOException | RuntimeException ignored) {
            // memory only this time
        }
    }

    /** The family's own titles' keys: Continue Watching's and My List's, the newest first. */
    private static List<String> personal(Context c) {
        List<String> out = new ArrayList<>();
        try {
            for (Resume.Point p : Resume.all(c)) if (out.size() < MOST_PERSONAL) out.add(p.title);
            for (String k : MyList.keys(c)) if (out.size() < MOST_PERSONAL) out.add(k);
        } catch (RuntimeException ignored) {
            // none
        }
        return out;
    }

    private static List<Catalog.Category> first(List<Catalog.Category> cats, Map<String, Catalog.Title> byKey) {
        List<Catalog.Category> out = new ArrayList<>();
        for (Catalog.Category k : cats) {
            if (out.size() >= MOST_CATEGORIES) break;
            int keep = out.size() < BIG ? Shelves.ROW : FEW;
            List<Catalog.Title> first = new ArrayList<>(Math.min(keep, k.titles.size()));
            for (Catalog.Title t : k.titles.subList(0, Math.min(keep, k.titles.size()))) {
                Catalog.Title light = slim(t);
                first.add(light);
                byKey.put(light.key, light);
            }
            out.add(new Catalog.Category(k.playlist, k.name, first, k.count));
        }
        return out;
    }

    /**
     * A title as the index keeps it: its own copy, without its story (the row's words come when the catalogue is back),
     * so the index never holds the catalogue's titles (or anything they hold) while it is let go.
     */
    private static Catalog.Title slim(Catalog.Title t) {
        return new Catalog.Title(t.source, t.series, t.id(), t.name, t.year, t.category, t.poster, t.backdrop, t.rating, "", t.added,
                t.picture, t.dolbyVision, t.atmos, t.hdr, t.sound, t.ext, t.url, t.userAgent, t.referrer, t.row);
    }

    /** The copy on disk read back into memory, when it is for these playlists (from) and none is held. Off the main thread. */
    static boolean read(Context c, String from) {
        if (off) return false;
        State had = state;
        if (had != null && had.from.equals(from)) return true;
        File f = file(c);
        if (!f.exists()) return false;
        try (Packed.In in = new Packed.In(f)) {
            int magic = in.i();
            if (magic == MAGIC_V1) in.legacy();
            else if (magic != MAGIC) return false;
            if (!from.equals(in.s())) return false;
            Map<String, Catalog.Title> byKey = new HashMap<>();
            List<Catalog.Category> films = cats(in, false, byKey), series = cats(in, true, byKey);
            int n = in.i();
            for (int i = 0; i < n; i++) {
                Catalog.Title t = title(in);
                byKey.put(t.key, t);
            }
            state = new State(from, films, series, byKey);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static List<Catalog.Category> cats(Packed.In in, boolean series, Map<String, Catalog.Title> byKey) throws IOException {
        int n = in.i();
        List<Catalog.Category> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String playlist = in.s(), name = in.s();
            int count = in.i(), k = in.i();
            List<Catalog.Title> first = new ArrayList<>(k);
            for (int j = 0; j < k; j++) {
                Catalog.Title t = title(in);
                byKey.put(t.key, t);
                first.add(t);
            }
            out.add(new Catalog.Category(playlist, name, first, count));
        }
        return out;
    }

    private static void write(File f, State s) throws IOException {
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        java.util.Set<String> inRows = new java.util.HashSet<>();
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.s(s.from);
            for (List<Catalog.Category> l : java.util.Arrays.asList(s.films, s.series)) {
                o.i(l.size());
                for (Catalog.Category k : l) {
                    o.s(k.playlist);
                    o.s(k.name);
                    o.i(k.count);
                    o.i(k.titles.size());
                    for (Catalog.Title t : k.titles) {
                        title(o, t);
                        inRows.add(t.key);
                    }
                }
            }
            List<Catalog.Title> rest = new ArrayList<>();
            for (Catalog.Title t : s.byKey.values()) if (!inRows.contains(t.key)) rest.add(t);
            o.i(rest.size());
            for (Catalog.Title t : rest) title(o, t);
            o.commit();
        }
    }

    private static void title(Packed.Out o, Catalog.Title t) throws IOException {
        o.s(t.source);
        o.b(t.series ? 1 : 0);
        o.s(t.id());
        o.s(t.name);
        o.s(t.year);
        o.s(t.category);
        o.s(t.poster);
        o.s(t.backdrop);
        o.s(t.rating);
        o.s(t.plot);
        o.l(t.added);
        o.b(t.picture | (t.dolbyVision ? 0x10 : 0) | (t.atmos ? 0x20 : 0));
        o.s(t.hdr);
        o.s(t.sound);
        o.s(t.ext);
        o.s(t.url);
        o.s(t.userAgent);
        o.s(t.referrer);
        o.i(t.row);
    }

    private static Catalog.Title title(Packed.In in) throws IOException {
        String source = in.s();
        boolean series = in.b() == 1;
        String id = in.s(), name = in.s(), year = in.s(), cat = in.s(), poster = in.s(), backdrop = in.s(), rating = in.s(), plot = in.s();
        long added = in.l();
        int bits = in.b();
        String hdr = in.s(), sound = in.s(), ext = in.s(), url = in.s(), ua = in.s(), ref = in.s();
        int row = in.i();
        return new Catalog.Title(source, series, id, name, year, cat, poster, backdrop, rating, plot, added, bits & 0x0f,
                (bits & 0x10) != 0, (bits & 0x20) != 0, hdr, sound, ext, url, ua, ref, row);
    }
}
