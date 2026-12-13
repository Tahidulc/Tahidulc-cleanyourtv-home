package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The films and series catalogue as it was last built (Catalog.build: every playlist's titles made one, a title in
 * several playlists shown once with the others its copies, the categories, each playlist's own categories, the titles
 * newest first, the names as search reads them), kept whole in Packed's binary form (catalog/merged.bin) so the next
 * start reads it straight back: no playlist's copy opened, nothing merged, sorted or matched again.
 *
 * <p>Kept for what it was made from: the same data rules (BuildStamp.DATA: a change to them makes it again) and each playlist's
 * catalogue file, its size and time (Catalog.filesOf: a refresh that writes a playlist's file anew makes it stale). A
 * stale one of the same playlists may still be shown while the catalogue is built again behind it (stale()). Written to a
 * part file and put in place whole (Packed.Out), its end marked, so a file cut short or broken is never used: it is
 * thrown away and the catalogue built as before. Read as it streams, each title made once straight into the lists the
 * screens read (never a second copy of the catalogue while it is read).
 */
final class CatalogCache {
    private CatalogCache() {}

    static final int MAGIC = 0x48464d31; // "HFM1"
    /** After the last section: a file without it was cut short. */
    static final int END = 0x454e4421;

    /** What a read gave: the catalogue, and whether it was made from other files than the playlists' now (stale). */
    static final class Got {
        final Catalog.Model model;
        final boolean stale;
        /** The files it was made from (Catalog.filesOf, as it was then). */
        final String from;

        Got(Catalog.Model model, boolean stale, String from) {
            this.model = model;
            this.stale = stale;
            this.from = from;
        }
    }

    /** Pure: the playlists' ids alone out of Catalog.filesOf's "id:size:time;" (a stale copy must be of the same ones). */
    static String ids(String files) {
        StringBuilder b = new StringBuilder();
        for (String part : files.split(";")) {
            if (part.isEmpty()) continue;
            int colon = part.indexOf(':');
            b.append(colon < 0 ? part : part.substring(0, colon)).append(';');
        }
        return b.toString();
    }

    /** m written to f, kept for this build (stamp) and these files (from). False when it can't be kept (nothing written). */
    static boolean write(File f, long stamp, String from, Catalog.Model m) throws IOException {
        if (m.spans == null || m.films.isEmpty() && m.series.isEmpty()) return false;
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(MAGIC);
            o.l(stamp);
            o.s(from);
            o.s(ids(from));
            Map<Catalog.Title, Integer> fAt = titles(o, m.films, m.filmNames), sAt = titles(o, m.series, m.seriesNames);
            categories(o, m.filmCategories, fAt);
            categories(o, m.seriesCategories, sAt);
            categories(o, m.filmByPlaylist, fAt);
            categories(o, m.seriesByPlaylist, sAt);
            order(o, m.datedFilms, fAt);
            order(o, m.datedSeries, sAt);
            o.i(m.spans.size());
            for (Map.Entry<String, Object[]> e : m.spans.entrySet()) {
                Object[] s = e.getValue();
                long[] span = (long[]) s[2];
                o.s(e.getKey());
                o.s((String) s[3]);
                o.s((String) s[1]);
                o.l(span[0]);
                o.l(span[1]);
            }
            o.i(END);
            o.commit();
        }
        return true;
    }

    /** The titles shown, each with its copies and its name as search reads it; where each is in the list. */
    private static Map<Catalog.Title, Integer> titles(Packed.Out o, List<Catalog.Title> l, TitleIndex.Names names) throws IOException {
        Map<Catalog.Title, Integer> at = new IdentityHashMap<>(l.size() * 2);
        boolean named = names != null && names.size() == l.size();
        o.i(l.size());
        for (int i = 0; i < l.size(); i++) {
            Catalog.Title t = l.get(i);
            at.put(t, i);
            title(o, t);
            o.s(named ? names.name(i) : Catalog.searchable(t.name));
            List<Catalog.Title> copies = t.copies;
            o.i(copies.size());
            for (Catalog.Title c : copies) title(o, c);
        }
        return at;
    }

    private static void title(Packed.Out o, Catalog.Title t) throws IOException {
        o.s(t.source);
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

    /** Categories as their playlist, name and titles' places (each a step from the one before). */
    private static void categories(Packed.Out o, List<Catalog.Category> cats, Map<Catalog.Title, Integer> at) throws IOException {
        o.i(cats.size());
        for (Catalog.Category k : cats) {
            o.s(k.playlist);
            o.s(k.name);
            o.i(k.titles.size());
            int last = 0;
            for (Catalog.Title t : k.titles) {
                Integer i = at.get(t);
                if (i == null) throw new IOException("a category's title isn't in the list");
                o.l(i - last);
                last = i;
            }
        }
    }

    private static void order(Packed.Out o, List<Catalog.Title> l, Map<Catalog.Title, Integer> at) throws IOException {
        o.i(l.size());
        for (Catalog.Title t : l) {
            Integer i = at.get(t);
            if (i == null) throw new IOException("a dated title isn't in the list");
            o.i(i);
        }
    }

    /**
     * The copy read back for this build and these files (from), or, when allowStale, one of this build for the same
     * playlists made from older files (Got.stale: build again behind it). Null when there is none for them, or it is
     * broken or cut short (it is then deleted).
     */
    static Got read(File f, long stamp, String from, boolean allowStale, java.util.function.Function<String, File> fileOf) {
        if (!f.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            if (in.i() != MAGIC || in.l() != stamp) return null;
            String madeFrom = in.s(), ids = in.s();
            boolean stale = !madeFrom.equals(from);
            if (stale && (!allowStale || !ids.equals(ids(from)))) return null;
            List<String> fFind = new ArrayList<>(), sFind = new ArrayList<>();
            int[] count = {0};
            List<Catalog.Title> films = titles(in, false, fFind, count), series = titles(in, true, sFind, count);
            TitleIndex.Table byKey = new TitleIndex.Table(count[0]);
            index(films, byKey);
            index(series, byKey);
            List<Catalog.Category> fc = categories(in, films), sc = categories(in, series);
            List<Catalog.Category> fby = categories(in, films), sby = categories(in, series);
            List<Catalog.Title> df = order(in, films), ds = order(in, series);
            int n = in.i();
            Map<String, Object[]> spans = new HashMap<>(Math.max(16, n * 2));
            for (int i = 0; i < n; i++) {
                String key = in.s(), source = in.s(), sid = in.s();
                long a = in.l(), b = in.l();
                spans.put(key, new Object[]{fileOf.apply(source), sid, new long[]{a, b}, source});
            }
            if (in.i() != END) throw new IOException("cut short");
            Catalog.Episodes eps = key -> {
                Object[] s = spans.get(key);
                if (s == null) return null;
                long[] span = (long[]) s[2];
                return Catalog.episodesFrom((File) s[0], (String) s[1], span[0], span[1]);
            };
            Catalog.Model m = new Catalog.Model(films, series, fc, sc, byKey, eps, TitleIndex.Names.ofNames(fFind),
                    TitleIndex.Names.ofNames(sFind), df, ds);
            m.filmByPlaylist = Collections.unmodifiableList(fby);
            m.seriesByPlaylist = Collections.unmodifiableList(sby);
            m.spans = spans;
            return new Got(m, stale, madeFrom);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            // Broken, cut short, or of no use: gone, the catalogue built from the playlists' own copies instead.
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return null;
        }
    }

    private static List<Catalog.Title> titles(Packed.In in, boolean series, List<String> find, int[] count) throws IOException {
        int n = in.i();
        List<Catalog.Title> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Catalog.Title t = title(in, series);
            find.add(in.s());
            int c = in.i();
            if (c > 0) {
                List<Catalog.Title> copies = new ArrayList<>(c);
                for (int k = 0; k < c; k++) copies.add(title(in, series));
                t.copies = Collections.unmodifiableList(copies);
                count[0] += c;
            }
            out.add(t);
        }
        count[0] += n;
        return out;
    }

    private static Catalog.Title title(Packed.In in, boolean series) throws IOException {
        String source = in.s(), id = in.s(), name = in.s(), year = in.s(), cat = in.s(), poster = in.s(), backdrop = in.s(),
                rating = in.s(), plot = in.s();
        long added = in.l();
        int bits = in.b();
        String hdr = in.s(), sound = in.s(), ext = in.s(), url = in.s(), ua = in.s(), ref = in.s();
        int row = in.i();
        return new Catalog.Title(source, series, id, name, year, cat, poster, backdrop, rating, plot, added, bits & 0x0f,
                (bits & 0x10) != 0, (bits & 0x20) != 0, hdr, sound, ext, url, ua, ref, row);
    }

    /** Each title by its key, each copy's key giving the title shown (as merge() makes it). */
    private static void index(List<Catalog.Title> l, TitleIndex.Table byKey) {
        for (Catalog.Title t : l) {
            byKey.put(t.key, t);
            for (Catalog.Title c : t.copies) byKey.put(c.key, t);
        }
    }

    private static List<Catalog.Category> categories(Packed.In in, List<Catalog.Title> titles) throws IOException {
        int n = in.i();
        List<Catalog.Category> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String playlist = in.s(), name = in.s();
            int k = in.i();
            if (k < 0 || k > titles.size()) throw new IOException("bad category");
            List<Catalog.Title> l = new ArrayList<>(k);
            int at = 0;
            for (int j = 0; j < k; j++) {
                at += (int) in.l();
                l.add(titles.get(at));
            }
            out.add(new Catalog.Category(playlist, name, l));
        }
        return out;
    }

    private static List<Catalog.Title> order(Packed.In in, List<Catalog.Title> titles) throws IOException {
        int n = in.i();
        if (n < 0 || n > titles.size()) throw new IOException("bad order");
        List<Catalog.Title> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(titles.get(in.i()));
        return Collections.unmodifiableList(out);
    }
}
