package com.gathin.homefieldtv.engine;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The lean catalogue (a small-memory TV: MemoryTier): the playlists' films and series kept on disk, not in the heap, with
 * only a small index of them in memory, and a title read from the disk when a screen needs it. The TCL's 215,166 titles
 * were some 70 MB of its 192 MB heap held for Movies and TV Shows alone, the collector running for over two minutes in
 * every half hour and stopping the screens for a second at a time (its memory log, 3 Dec); with this, about 10 MB.
 *
 * <p>On disk (the catalogue's folder, for the playlists it was made from: Catalog.fingerprint):
 * <pre>
 *   store.dat      every title, one after another, each whole by itself (read at its place: nothing before it needed)
 *   store.films    the films' names as search reads them, a line each, in their order (search goes through the file)
 *   store.series   the series' the same
 *   store.idx      the index below, so a start reads it back without going through the titles
 * </pre>
 * In memory: where each title starts (an int each), the titles' keys' hashes sorted (a long each: a title by its key),
 * each title's category and its name's hash (an int each: a playlist category's next titles, and a title's copies in
 * the other playlists), TMDB's matching keys (MatchIndex), and the newest few hundred of each kind (Home's and the
 * carousel's newest). The light row index (RowIndex: each category's first titles) is made with it, as it is written.
 * The titles read are kept (KEPT of them, the newest read last), so a row read again is the same titles.
 *
 * <p>It is made by going through each playlist's catalogue once (its binary copy, CatalogCopy, or its text), one playlist
 * at a time; never all of them held at once.
 */
final class TitleStore implements Closeable {
    static final int MAGIC = 0x48465453, VERSION = 2; // "HFTS"
    /** The newest of each kind kept (Home's, the carousel's: Catalog.recent asks for 120 at most). */
    static final int NEWEST = 240;
    /** Titles read from the disk kept in memory (a few screens' rows and pages): about 0.5 MB. */
    static final int KEPT = 800;

    final String from;
    private final Context app;
    private final File data, filmFind, seriesFind;
    private final int n;
    /** Where each title starts in store.dat (n + 1: the last its end). */
    private final int[] at;
    /** Each title's key's hash and its place (hash << 32 | place), sorted. */
    private final long[] keys;
    /** Each title's category (an index into the tables below), and its name and year's hash (its copies'). */
    private final int[] cat, nameYear;
    private final String[] catPlaylist, catName;
    private final boolean[] catSeries;
    /** Series among the titles; the films' and the series' places, in their order (search's lines). */
    private final BitSet series;
    private final int[] films, shows;
    private final long[] matchFilms, matchShows;
    /** The newest dated (places, newest first), how many of each kind are dated, and each kind's last ones (in order). */
    private final int[] newestFilms, newestShows, lastFilms, lastShows;
    private final int datedFilms, datedShows;
    /** An M3U's series: where each one's episodes are in its playlist's file (its place, sorted; from; to). */
    private final int[] spanAt;
    private final long[] spanFrom, spanTo;
    /** More than one playlist: a title's copies in the others are looked for (by its name and year). */
    private final boolean several;
    private final Map<Integer, Catalog.Title> kept = new LinkedHashMap<Integer, Catalog.Title>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Catalog.Title> e) {
            return size() > KEPT;
        }
    };
    private RandomAccessFile raf;
    private volatile MatchIndex match;
    /** The newest titles read (made once, kept). */
    private volatile List<Catalog.Title> newestF, newestS, lastF, lastS;

    private TitleStore(Context app, File dir, String from, int n, int[] at, long[] keys, int[] cat, int[] nameYear, String[] catPlaylist,
                       String[] catName, boolean[] catSeries, BitSet series, int[] films, int[] shows, long[] matchFilms, long[] matchShows,
                       int[] newestFilms, int[] newestShows, int[] lastFilms, int[] lastShows, int datedFilms, int datedShows,
                       int[] spanAt, long[] spanFrom, long[] spanTo, boolean several) {
        this.spanAt = spanAt;
        this.spanFrom = spanFrom;
        this.spanTo = spanTo;
        this.app = app;
        this.from = from;
        this.data = new File(dir, "store.dat");
        this.filmFind = new File(dir, "store.films");
        this.seriesFind = new File(dir, "store.series");
        this.n = n;
        this.at = at;
        this.keys = keys;
        this.cat = cat;
        this.nameYear = nameYear;
        this.catPlaylist = catPlaylist;
        this.catName = catName;
        this.catSeries = catSeries;
        this.series = series;
        this.films = films;
        this.shows = shows;
        this.matchFilms = matchFilms;
        this.matchShows = matchShows;
        this.newestFilms = newestFilms;
        this.newestShows = newestShows;
        this.lastFilms = lastFilms;
        this.lastShows = lastShows;
        this.datedFilms = datedFilms;
        this.datedShows = datedShows;
        this.several = several;
    }

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "catalog");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** How many titles it has. */
    int size() {
        return n;
    }

    /** How many films, and how many series. */
    int films() {
        return films.length;
    }

    int series() {
        return shows.length;
    }

    /** The bytes its index holds in memory (the memory log, the tests). */
    long bytes() {
        int[] by = byNameYear;
        return 4L * (at.length + cat.length + nameYear.length + films.length + shows.length + (by == null ? 0 : by.length))
                + 8L * (keys.length + matchFilms.length + matchShows.length) + n / 8;
    }

    // ---- reading titles ---------------------------------------------------------------------------------------------

    /** A title by its key (a copy's own key gives that copy), or null. */
    Catalog.Title title(String key) {
        if (key == null || key.isEmpty()) return null;
        long h = (long) key.hashCode() << 32;
        int i = lower(keys, h);
        for (; i < keys.length && (keys[i] & 0xFFFFFFFF00000000L) == h; i++) {
            Catalog.Title t = get((int) keys[i]);
            if (t != null && t.key.equals(key)) return t;
        }
        return null;
    }

    private static int lower(long[] a, long want) {
        int lo = 0, hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (a[mid] < want) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    /** The title at place i (kept once read), its copies in the other playlists with it; null when it can't be read. */
    Catalog.Title get(int i) {
        if (i < 0 || i >= n) return null;
        synchronized (kept) {
            Catalog.Title t = kept.get(i);
            if (t != null) return t;
        }
        Catalog.Title t = read(i);
        if (t == null) return null;
        if (several) t.copies = copiesOf(i, t);
        synchronized (kept) {
            Catalog.Title had = kept.get(i);
            if (had != null) return had;
            kept.put(i, t);
        }
        return t;
    }

    /**
     * The places sorted by their name and year's hash (then by place), made the first time a title's copies are looked for:
     * its copies are then found at once, not by going through every title (215,166 on the TCL, for every title read: the
     * Streamer's Home held its main thread past five seconds, 10 Dec).
     */
    private volatile int[] byNameYear;

    private int[] byNameYear() {
        int[] b = byNameYear;
        if (b != null) return b;
        synchronized (this) {
            if (byNameYear != null) return byNameYear;
            long[] pairs = new long[n];
            for (int j = 0; j < n; j++) pairs[j] = (long) nameYear[j] << 32 | (j & 0xFFFFFFFFL);
            Arrays.sort(pairs);
            b = new int[n];
            for (int j = 0; j < n; j++) b[j] = (int) pairs[j];
            byNameYear = b;
            return b;
        }
    }

    /** Its copies: the other playlists' titles of the same name and year (as the whole catalogue's merge finds them). */
    private List<Catalog.Title> copiesOf(int i, Catalog.Title t) {
        int h = nameYear[i];
        List<Catalog.Title> out = null;
        String k = null;
        int[] by = byNameYear();
        int lo = 0, hi = by.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (nameYear[by[mid]] < h) lo = mid + 1;
            else hi = mid;
        }
        // Those of the same hash, in their places' order (as going through them all found them).
        for (int x = lo; x < by.length && nameYear[by[x]] == h; x++) {
            int j = by[x];
            if (j == i || series.get(j) != t.series) continue;
            Catalog.Title o = read(j);
            if (o == null || o.source.equals(t.source)) continue;
            if (k == null) k = Catalog.key(t.name);
            if (!k.equals(Catalog.key(o.name)) || !o.year.equals(t.year)) continue;
            if (out == null) out = new ArrayList<>(2);
            out.add(o);
        }
        return out == null ? Collections.emptyList() : Collections.unmodifiableList(out);
    }

    private final byte[] one = new byte[0];

    /** The title at place i read from store.dat. */
    private Catalog.Title read(int i) {
        Runnable r = Catalog.titleRead;
        if (r != null) r.run();
        int len = at[i + 1] - at[i];
        byte[] b = new byte[len];
        synchronized (one) {
            try {
                if (raf == null) raf = new RandomAccessFile(data, "r");
                raf.seek(at[i]);
                raf.readFully(b);
            } catch (IOException e) {
                return null;
            }
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(b))) {
            return record(in);
        } catch (IOException e) {
            return null;
        }
    }

    /** A title's record: as write() put it. */
    private static Catalog.Title record(DataInputStream in) throws IOException {
        int bits = in.readUnsignedByte();
        String source = in.readUTF(), id = in.readUTF(), name = in.readUTF(), year = in.readUTF(), category = in.readUTF(),
                poster = in.readUTF(), backdrop = in.readUTF(), rating = in.readUTF(), plot = in.readUTF();
        long added = in.readLong();
        int pic = in.readUnsignedByte();
        String hdr = in.readUTF(), sound = in.readUTF(), ext = in.readUTF(), url = in.readUTF(), ua = in.readUTF(), ref = in.readUTF();
        int row = in.readInt();
        return new Catalog.Title(source, (bits & 1) != 0, id, name, year, category, poster, backdrop, rating, plot, added, pic & 0x0f,
                (pic & 0x10) != 0, (pic & 0x20) != 0, hdr, sound, ext, url, ua, ref, row);
    }

    /** An M3U series' episodes by its key (from its playlist's file, where they are), or null. */
    List<Catalog.Episode> episodes(String key) {
        Catalog.Title t = title(key);
        if (t == null || !t.series) return null;
        int i = placeOf(t);
        int k = i < 0 ? -1 : Arrays.binarySearch(spanAt, i);
        if (k < 0) return null;
        return Catalog.episodesFrom(Catalog.file(app, t.source), t.id(), spanFrom[k], spanTo[k]);
    }

    private int placeOf(Catalog.Title t) {
        long h = (long) t.key.hashCode() << 32;
        for (int i = lower(keys, h); i < keys.length && (keys[i] & 0xFFFFFFFF00000000L) == h; i++) {
            Catalog.Title o = get((int) keys[i]);
            if (o != null && o.key.equals(t.key)) return (int) keys[i];
        }
        return -1;
    }

    /** One playlist category's titles from place from (inclusive) to to (exclusive), in its order. */
    List<Catalog.Title> categoryTitles(boolean isSeries, String playlist, String name, int from, int to) {
        List<Catalog.Title> out = new ArrayList<>(Math.max(0, Math.min(to - from, 400)));
        int k = -1;
        for (int c = 0; c < catName.length; c++) {
            if (catSeries[c] == isSeries && catPlaylist[c].equals(playlist) && catName[c].equals(name)) {
                k = c;
                break;
            }
        }
        if (k < 0 || to <= from) return out;
        int seen = 0;
        for (int i = 0; i < n && seen < to; i++) {
            if (cat[i] != k) continue;
            if (seen++ < from) continue;
            Catalog.Title t = get(i);
            if (t != null) out.add(t);
        }
        return out;
    }

    /** The newest titles first, as Catalog.newest picks them (by date when enough are dated, else the list's last). */
    List<Catalog.Title> recent(boolean isSeries, int max) {
        List<Catalog.Title> dated = isSeries ? newestS : newestF, last = isSeries ? lastS : lastF;
        if (dated == null || last == null) {
            dated = read(isSeries ? newestShows : newestFilms);
            last = read(isSeries ? lastShows : lastFilms);
            if (isSeries) {
                newestS = dated;
                lastS = last;
            } else {
                newestF = dated;
                lastF = last;
            }
        }
        int all = isSeries ? shows.length : films.length, datedN = isSeries ? datedShows : datedFilms;
        if (datedN >= Math.min(max, all) / 2 && !dated.isEmpty()) return new ArrayList<>(dated.subList(0, Math.min(max, dated.size())));
        List<Catalog.Title> out = new ArrayList<>(Math.min(max, last.size()));
        for (int i = last.size() - 1; i >= 0 && out.size() < max; i--) out.add(last.get(i));
        return out;
    }

    private List<Catalog.Title> read(int[] places) {
        List<Catalog.Title> out = new ArrayList<>(places.length);
        for (int p : places) {
            Catalog.Title t = get(p);
            if (t != null) out.add(t);
        }
        return Collections.unmodifiableList(out);
    }

    /** TMDB's matching (MatchIndex) over the store: its keys made as it was written, a title read when one is found. */
    MatchIndex match() {
        MatchIndex m = match;
        if (m == null) match = m = new MatchIndex(matchFilms, matchShows, p -> p < films.length ? get(films[p]) : null,
                p -> p < shows.length ? get(shows[p]) : null);
        return m;
    }

    // ---- search: through the names' file -------------------------------------------------------------------------

    /**
     * Titles whose name has the words (searchable already: Catalog.searchable), those starting with them first, as
     * Catalog.search finds them, by going through the kind's names on disk (a few MB, nothing held after); the same title
     * in two playlists once.
     */
    List<Catalog.Title> search(String q, boolean isSeries, int max) {
        List<Catalog.Title> out = new ArrayList<>();
        if (q.isEmpty() || max <= 0) return out;
        byte[] want = q.getBytes(StandardCharsets.UTF_8), the = ("the " + q).getBytes(StandardCharsets.UTF_8),
                word = (" " + q).getBytes(StandardCharsets.UTF_8);
        boolean inside = q.length() > 2;
        int[] places = isSeries ? shows : films;
        List<Integer> first = new ArrayList<>(), later = new ArrayList<>();
        byte[] buf = new byte[1 << 16], line = new byte[256];
        int len = 0, li = 0;
        try (InputStream in = new FileInputStream(isSeries ? seriesFind : filmFind)) {
            for (int got; (got = in.read(buf)) > 0 && first.size() < max; ) {
                for (int p = 0; p < got; p++) {
                    byte c = buf[p];
                    if (c != '\n') {
                        if (len == line.length) line = Arrays.copyOf(line, len * 2);
                        line[len++] = c;
                        continue;
                    }
                    if (li < places.length) {
                        if (starts(line, len, want) || starts(line, len, the)) first.add(places[li]);
                        else if (later.size() < max && (has(line, len, word) || inside && has(line, len, want))) later.add(places[li]);
                    }
                    li++;
                    len = 0;
                    if (first.size() >= max) break;
                }
            }
        } catch (IOException e) {
            return out;
        }
        Set<Integer> had = several ? new HashSet<>() : null;
        for (List<Integer> l : Arrays.asList(first, later)) {
            for (int p : l) {
                if (out.size() >= max) return out;
                if (had != null && !had.add(nameYear[p])) continue;
                Catalog.Title t = get(p);
                if (t != null) out.add(t);
            }
        }
        return out;
    }

    private static boolean starts(byte[] line, int len, byte[] q) {
        if (len < q.length) return false;
        for (int i = 0; i < q.length; i++) if (line[i] != q[i]) return false;
        return true;
    }

    private static boolean has(byte[] line, int len, byte[] q) {
        outer:
        for (int s = 0; s + q.length <= len; s++) {
            for (int i = 0; i < q.length; i++) if (line[s + i] != q[i]) continue outer;
            return true;
        }
        return false;
    }

    @Override public void close() {
        synchronized (one) {
            try {
                if (raf != null) raf.close();
            } catch (IOException ignored) {
                // gone already
            }
            raf = null;
        }
        synchronized (kept) {
            kept.clear();
        }
    }

    /** The titles read kept let go (memory running low). */
    void trim() {
        synchronized (kept) {
            kept.clear();
        }
        newestF = newestS = lastF = lastS = null;
    }

    // ---- made, and read back ------------------------------------------------------------------------------------------

    /** What a playlist's catalogue is gone through with, one title at a time (Catalog.each: its binary copy, CatalogCopy). */
    interface Sink {
        /** Its categories (id to name), films' and series', in the provider's order: before its titles. */
        void categories(String source, Map<String, String> films, Map<String, String> series) throws IOException;

        /** A title (films first, then series), with its name as search reads it. */
        void title(Catalog.Title t, String search) throws IOException;

        /** An M3U series' episodes' place in its playlist's file (after the titles). */
        void span(String source, String seriesId, long from, long to);
    }

    /** Each playlist's catalogue gone through once (Catalog: its binary copy, made first from its text if need be). */
    interface Reads {
        /** False when the playlist has no catalogue to go through. */
        boolean each(Sources.Entry e, Sink sink) throws IOException;
    }

    /**
     * Made from the playlists' catalogues (each gone through once, title by title: none of them held), written to disk
     * with its index, and the light row index made from it (RowIndex). Off the main thread. Null when there are no titles.
     */
    static TitleStore make(Context c, List<Sources.Entry> in, Reads reads, String from, long stamp) throws IOException {
        File dir = dir(c);
        File dat = new File(dir, "store.dat"), ff = new File(dir, "store.films"), sf = new File(dir, "store.series");
        Maker m = new Maker();
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(dat), 1 << 16));
             OutputStream fo = new BufferedOutputStream(new FileOutputStream(ff), 1 << 16);
             OutputStream so = new BufferedOutputStream(new FileOutputStream(sf), 1 << 16)) {
            m.out = out;
            m.fo = fo;
            m.so = so;
            for (Sources.Entry e : in) if (reads.each(e, m)) m.playlists++;
            m.at.add(out.size());
        }
        int n = m.at.size() - 1;
        if (n <= 0) return null;
        long[] k = m.keys.toArray();
        Arrays.sort(k);
        long[] matchF = Arrays.copyOf(m.mf, m.nmf), matchS = Arrays.copyOf(m.ms, m.nms);
        Arrays.sort(matchF);
        Arrays.sort(matchS);
        boolean[] cs = new boolean[m.catSeries.size()];
        for (int i = 0; i < cs.length; i++) cs[i] = m.catSeries.get(i);
        // The M3U series' episodes' places, by their series' place (in order: sorted already).
        Ints spanAt = new Ints();
        Longs spanFrom = new Longs(), spanTo = new Longs();
        for (int i = 0; i < m.spanKeys.size(); i++) {
            Integer place = m.seriesPlace.get(m.spanKeys.get(i));
            if (place == null) continue;
            spanAt.add(place);
            spanFrom.add(m.spanFrom.get(i));
            spanTo.add(m.spanTo.get(i));
        }
        int[] sa = spanAt.toArray();
        long[] sfr = spanFrom.toArray(), sto = spanTo.toArray();
        sortBy(sa, sfr, sto);
        TitleStore s = new TitleStore(c.getApplicationContext(), dir, from, n, m.at.toArray(), k, m.cats.toArray(), m.nameYear.toArray(),
                m.catPlaylist.toArray(new String[0]), m.catName.toArray(new String[0]), cs, m.series, m.films.toArray(), m.shows.toArray(),
                matchF, matchS, m.nf.newest(), m.ns.newest(), m.nf.last(), m.ns.last(), m.nf.dated, m.ns.dated, sa, sfr, sto,
                m.playlists > 1);
        s.writeIndex(new File(dir, "store.idx"), stamp);
        // The light row index: each category (in its provider's order, none empty) with its first titles and its count.
        List<Catalog.Category> filmRows = new ArrayList<>(), seriesRows = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < m.order.size(); i++) {
            int kk = m.order.get(i);
            if (!seen.add(kk) || m.catCount.get(kk) == 0) continue;
            List<Catalog.Title> f = m.firstOf.get(kk);
            Catalog.Category row = new Catalog.Category(m.catPlaylist.get(kk), m.catName.get(kk), f == null ? new ArrayList<>() : f,
                    m.catCount.get(kk));
            (cs[kk] ? seriesRows : filmRows).add(row);
        }
        m.firstOf.clear();
        RowIndex.from(c, filmRows, seriesRows, s::title, from);
        return s;
    }

    /** The places of the M3U series' spans sorted, their spans with them (a few thousand: a plain sort). */
    private static void sortBy(int[] at, long[] a, long[] b) {
        Integer[] idx = new Integer[at.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        Arrays.sort(idx, (x, y) -> Integer.compare(at[x], at[y]));
        int[] at2 = new int[at.length];
        long[] a2 = new long[a.length], b2 = new long[b.length];
        for (int i = 0; i < idx.length; i++) {
            at2[i] = at[idx[i]];
            a2[i] = a[idx[i]];
            b2[i] = b[idx[i]];
        }
        System.arraycopy(at2, 0, at, 0, at.length);
        System.arraycopy(a2, 0, a, 0, a.length);
        System.arraycopy(b2, 0, b, 0, b.length);
    }

    /** What making the store keeps as the titles go by: their places, keys, categories and the rest of the index. */
    private static final class Maker implements Sink {
        DataOutputStream out;
        OutputStream fo, so;
        int playlists;
        final Ints at = new Ints(), cats = new Ints(), nameYear = new Ints(), films = new Ints(), shows = new Ints(), catCount = new Ints(),
                order = new Ints();
        final Longs keys = new Longs();
        long[] mf = new long[1024], ms = new long[1024];
        int nmf, nms;
        final BitSet series = new BitSet();
        final Map<String, Integer> catIds = new HashMap<>();
        final List<String> catPlaylist = new ArrayList<>(), catName = new ArrayList<>();
        final List<Boolean> catSeries = new ArrayList<>();
        /** Each category's first titles (Shelves.ROW: the row index's). */
        final Map<Integer, List<Catalog.Title>> firstOf = new HashMap<>();
        final Newest nf = new Newest(), ns = new Newest();
        /** The M3U series' places by "source|id", and their spans as they come (after the titles). */
        final Map<String, Integer> seriesPlace = new HashMap<>();
        final List<String> spanKeys = new ArrayList<>();
        final Longs spanFrom = new Longs(), spanTo = new Longs();

        @Override public void categories(String source, Map<String, String> filmCats, Map<String, String> seriesCats) {
            for (int pass = 0; pass < 2; pass++) {
                boolean isSeries = pass == 1;
                // The provider's order of its categories, then its uncategorised titles' ("Movies", "TV shows").
                LinkedHashSet<String> names = new LinkedHashSet<>(isSeries ? seriesCats.values() : filmCats.values());
                names.add(isSeries ? "TV shows" : "Movies");
                for (String name : names) order.add(catOf(source, isSeries, name));
            }
        }

        @Override public void title(Catalog.Title t, String search) throws IOException {
            boolean isSeries = t.series;
            int i = at.size();
            at.add(out.size());
            write(out, t);
            if (isSeries) series.set(i);
            String cn = t.category.isEmpty() ? (isSeries ? "TV shows" : "Movies") : t.category;
            int k = catOf(t.source, isSeries, cn);
            cats.add(k);
            catCount.set(k, catCount.get(k) + 1);
            List<Catalog.Title> f = firstOf.get(k);
            if (f == null) firstOf.put(k, f = new ArrayList<>());
            if (f.size() < Shelves.ROW) f.add(t);
            keys.add((long) t.key.hashCode() << 32 | (i & 0xFFFFFFFFL));
            nameYear.add(nameYearOf(t));
            int place = (isSeries ? shows : films).size();
            (isSeries ? shows : films).add(i);
            if (isSeries) {
                if (nms + 2 > ms.length) ms = Arrays.copyOf(ms, ms.length * 2);
                nms = MatchIndex.keysOf(t.name, place, ms, nms);
                seriesPlace.put(t.source + "|" + t.id(), i);
            } else {
                if (nmf + 2 > mf.length) mf = Arrays.copyOf(mf, mf.length * 2);
                nmf = MatchIndex.keysOf(t.name, place, mf, nmf);
            }
            String s = search == null ? Catalog.searchable(t.name) : search;
            OutputStream names = isSeries ? so : fo;
            names.write(s.replace('\n', ' ').getBytes(StandardCharsets.UTF_8));
            names.write('\n');
            (isSeries ? ns : nf).add(i, t.added);
        }

        @Override public void span(String source, String seriesId, long from, long to) {
            spanKeys.add(source + "|" + seriesId);
            spanFrom.add(from);
            spanTo.add(to);
        }

        /** The last category asked for (titles come category by category: no key string made for each of them). */
        private String lastSource, lastName;
        private boolean lastSeries;
        private int lastCat = -1;

        private int catOf(String source, boolean isSeries, String n) {
            if (lastCat >= 0 && isSeries == lastSeries && n.equals(lastName) && source.equals(lastSource)) return lastCat;
            int k = catKey(source, isSeries, n);
            lastSource = source;
            lastName = n;
            lastSeries = isSeries;
            lastCat = k;
            return k;
        }

        private int catKey(String source, boolean isSeries, String n) {
            String key = (isSeries ? "s\u0001" : "m\u0001") + source + "\u0001" + n;
            Integer k = catIds.get(key);
            if (k != null) return k;
            k = catName.size();
            catIds.put(key, k);
            catPlaylist.add(source);
            catName.add(n);
            catSeries.add(isSeries);
            catCount.add(0);
            return k;
        }
    }

    /** A title's name and year as one number (its copies in the other playlists have the same). */
    private static int nameYearOf(Catalog.Title t) {
        long h = MatchIndex.hash(t.name, false);
        return (int) (h ^ h >>> 32) * 31 + t.year.hashCode();
    }

    /** writeUTF's limit, with room: a longer field (it shouldn't be: a plot is cut to PLOT_MAX) is cut. */
    private static String fit(String s) {
        if (s == null) return "";
        return s.length() > 16_000 ? s.substring(0, 16_000) : s;
    }

    private static void write(DataOutputStream o, Catalog.Title t) throws IOException {
        o.writeByte(t.series ? 1 : 0);
        o.writeUTF(fit(t.source));
        o.writeUTF(fit(t.id()));
        o.writeUTF(fit(t.name));
        o.writeUTF(fit(t.year));
        o.writeUTF(fit(t.category));
        o.writeUTF(fit(t.poster));
        o.writeUTF(fit(t.backdrop));
        o.writeUTF(fit(t.rating));
        o.writeUTF(fit(t.plot));
        o.writeLong(t.added);
        o.writeByte(t.picture | (t.dolbyVision ? 0x10 : 0) | (t.atmos ? 0x20 : 0));
        o.writeUTF(fit(t.hdr));
        o.writeUTF(fit(t.sound));
        o.writeUTF(fit(t.ext));
        o.writeUTF(fit(t.url));
        o.writeUTF(fit(t.userAgent));
        o.writeUTF(fit(t.referrer));
        o.writeInt(t.row);
    }

    private void writeIndex(File f, long stamp) throws IOException {
        File part = new File(f.getPath() + ".part");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(part), 1 << 16))) {
            o.writeInt(MAGIC);
            o.writeInt(VERSION);
            o.writeLong(stamp);
            o.writeUTF(from);
            o.writeLong(data.length());
            o.writeInt(n);
            o.writeBoolean(several);
            ints(o, at);
            longs(o, keys);
            ints(o, cat);
            ints(o, nameYear);
            o.writeInt(catName.length);
            for (int i = 0; i < catName.length; i++) {
                o.writeUTF(catPlaylist[i]);
                o.writeUTF(catName[i]);
                o.writeBoolean(catSeries[i]);
            }
            ints(o, films);
            ints(o, shows);
            longs(o, matchFilms);
            longs(o, matchShows);
            ints(o, newestFilms);
            ints(o, newestShows);
            ints(o, lastFilms);
            ints(o, lastShows);
            o.writeInt(datedFilms);
            o.writeInt(datedShows);
            ints(o, spanAt);
            longs(o, spanFrom);
            longs(o, spanTo);
        }
        if (!part.renameTo(f)) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            if (!part.renameTo(f)) throw new IOException("index not put in place");
        }
    }

    /** The store on disk read back when it is for these playlists (from) and these data rules (stamp: BuildStamp.DATA); else null. */
    static TitleStore open(Context c, String from, long stamp) {
        File dir = dir(c), f = new File(dir, "store.idx");
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION || in.readLong() != stamp || !from.equals(in.readUTF())) return null;
            long dataLen = in.readLong();
            if (new File(dir, "store.dat").length() != dataLen) return null;
            int n = in.readInt();
            boolean several = in.readBoolean();
            int[] at = ints(in);
            long[] keys = longs(in);
            int[] cat = ints(in), nameYear = ints(in);
            int cn = in.readInt();
            String[] cp = new String[cn], cname = new String[cn];
            boolean[] cs = new boolean[cn];
            for (int i = 0; i < cn; i++) {
                cp[i] = in.readUTF();
                cname[i] = in.readUTF();
                cs[i] = in.readBoolean();
            }
            int[] films = ints(in), shows = ints(in);
            long[] mf = longs(in), ms = longs(in);
            int[] nf = ints(in), ns = ints(in), lf = ints(in), ls = ints(in);
            int df = in.readInt(), ds = in.readInt();
            int[] sa = ints(in);
            long[] sfr = longs(in), sto = longs(in);
            BitSet series = new BitSet(n);
            for (int s : shows) series.set(s);
            if (at.length != n + 1 || cat.length != n || nameYear.length != n) return null;
            return new TitleStore(c.getApplicationContext(), dir, from, n, at, keys, cat, nameYear, cp, cname, cs, series, films, shows, mf, ms,
                    nf, ns, lf, ls, df, ds, sa, sfr, sto, several);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The store's files gone (Catalog.clear removes the whole folder; a playlist's change makes it again). */
    static void forget(Context c) {
        File dir = dir(c);
        for (String name : new String[]{"store.dat", "store.idx", "store.films", "store.series"}) {
            //noinspection ResultOfMethodCallIgnored
            new File(dir, name).delete();
        }
    }

    private static void ints(DataOutputStream o, int[] a) throws IOException {
        o.writeInt(a.length);
        for (int v : a) o.writeInt(v);
    }

    private static void longs(DataOutputStream o, long[] a) throws IOException {
        o.writeInt(a.length);
        for (long v : a) o.writeLong(v);
    }

    private static int[] ints(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1 << 26) throw new IOException("bad length");
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = in.readInt();
        return a;
    }

    private static long[] longs(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1 << 26) throw new IOException("bad length");
        long[] a = new long[n];
        for (int i = 0; i < n; i++) a[i] = in.readLong();
        return a;
    }

    /** A growing int array (no boxing: 215,000 titles). */
    static final class Ints {
        private int[] a = new int[1024];
        private int n;

        void add(int v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        int get(int i) {
            return a[i];
        }

        void set(int i, int v) {
            a[i] = v;
        }

        int size() {
            return n;
        }

        int[] toArray() {
            return Arrays.copyOf(a, n);
        }
    }

    static final class Longs {
        private long[] a = new long[1024];
        private int n;

        void add(long v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        long get(int i) {
            return a[i];
        }

        int size() {
            return n;
        }

        long[] toArray() {
            return Arrays.copyOf(a, n);
        }
    }

    /** A kind's newest dated titles (the NEWEST latest by when added, kept as they come) and its last ones. */
    static final class Newest {
        private final long[] added = new long[NEWEST];
        private final int[] place = new int[NEWEST];
        private int size, oldest;
        private final int[] last = new int[NEWEST];
        private int lastN, lastAt;
        int dated;

        void add(int i, long when) {
            last[lastAt] = i;
            lastAt = (lastAt + 1) % NEWEST;
            lastN = Math.min(NEWEST, lastN + 1);
            if (when <= 0) return;
            dated++;
            if (size < NEWEST) {
                added[size] = when;
                place[size++] = i;
                if (size == NEWEST) oldest = oldestKept();
                return;
            }
            // Over the oldest kept (most titles are older than it: one comparison), the next oldest found again.
            if (when > added[oldest]) {
                added[oldest] = when;
                place[oldest] = i;
                oldest = oldestKept();
            }
        }

        private int oldestKept() {
            int o = 0;
            for (int k = 1; k < size; k++) if (added[k] < added[o]) o = k;
            return o;
        }

        /** Places newest first (the same date: the list's order, as a stable sort keeps it). */
        int[] newest() {
            Integer[] idx = new Integer[size];
            for (int k = 0; k < size; k++) idx[k] = k;
            Arrays.sort(idx, (x, y) -> added[x] != added[y] ? Long.compare(added[y], added[x]) : Integer.compare(place[x], place[y]));
            int[] out = new int[size];
            for (int k = 0; k < size; k++) out[k] = place[idx[k]];
            return out;
        }

        /** The last ones, in the list's order. */
        int[] last() {
            int[] out = new int[lastN];
            int start = lastN < NEWEST ? 0 : lastAt;
            for (int k = 0; k < lastN; k++) out[k] = last[(start + k) % NEWEST];
            return out;
        }
    }
}
