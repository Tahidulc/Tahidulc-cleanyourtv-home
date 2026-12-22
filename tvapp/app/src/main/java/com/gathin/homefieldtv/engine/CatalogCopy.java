package com.gathin.homefieldtv.engine;

import com.gathin.broadcast.Packed;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/**
 * A playlist's catalogue file (Catalog.file: the provider's rows as text) as its titles were made from it, in Packed's
 * binary form beside it (".bin"): each title with what its name says already worked out (its name without the
 * providers' tags, its year, its picture, HDR and sound) and its name as search finds it, so a start reads the titles
 * back without going through their names again. Kept only for the very text file it was made from (its size and time
 * in its head) under the same data rules (BuildStamp.DATA): a refresh that writes a new text file makes the next start make a new copy.
 */
final class CatalogCopy {
    private CatalogCopy() {}

    static final int MAGIC = 0x48464333; // "HFC3" (Packed's table with SHARE_MAX)

    static File of(File text) {
        return new File(text.getPath() + ".bin");
    }

    /** The titles read from text written beside it. */
    static void write(Catalog.Read r, File text, long stamp) throws IOException {
        if (!text.exists()) return;
        long len = text.length(), mod = text.lastModified();
        try (Packed.Out o = new Packed.Out(of(text))) {
            o.i(MAGIC);
            o.l(stamp);
            o.l(len);
            o.l(mod);
            o.s(r.source);
            cats(o, r.filmCats);
            cats(o, r.seriesCats);
            titles(o, r.films);
            titles(o, r.series);
            o.i(r.spans.size());
            for (Map.Entry<String, long[]> e : r.spans.entrySet()) {
                o.s(e.getKey());
                o.l(e.getValue()[0]);
                o.l(e.getValue()[1]);
            }
            o.commit();
        }
    }

    /**
     * The copy made straight from the text, a row at a time, nothing of the catalogue held: byte for byte the copy
     * write(Read) makes of the same file. The text is gone through twice: once only counting (its categories and its
     * series' spans kept, a few thousand at most; a title's row only counted, no string made of its columns), since the
     * copy has each kind's count before its titles; then each title made from its row, written and let go. A file with
     * a film after a series (none is written so) is gone through once for each kind.
     */
    static void write(File text, String source, long stamp) throws IOException {
        if (!text.exists()) return;
        long len = text.length(), mod = text.lastModified();
        Catalog.Read heads = new Catalog.Read(source);
        heads.file = text;
        int films = 0, series = 0;
        boolean mixed = false;
        try (Rows rows = new Rows(text)) {
            String head = rows.next();
            if (head != null && head.startsWith("v1\t")) {
                Map<String, String> pool = new java.util.HashMap<>();
                for (String line; (line = rows.next()) != null; ) {
                    if (line.indexOf('\t') != 1) continue;
                    char kind = line.charAt(0);
                    if (kind == 'm') {
                        if (columns(line, Catalog.FILM_COLS)) {
                            films++;
                            mixed |= series > 0;
                        }
                    } else if (kind == 's') {
                        if (columns(line, Catalog.SERIES_COLS)) series++;
                    } else {
                        // A category, or where a series' episodes are: kept as read() keeps them.
                        Catalog.row(heads, line, pool, null, null, rows.start(), rows.end());
                    }
                }
            }
        }
        try (Packed.Out o = new Packed.Out(of(text))) {
            o.i(MAGIC);
            o.l(stamp);
            o.l(len);
            o.l(mod);
            o.s(source);
            cats(o, heads.filmCats);
            cats(o, heads.seriesCats);
            int[] wrote = new int[2];
            if (mixed) {
                titles(o, text, source, true, false, films, series, wrote);
                titles(o, text, source, false, true, films, series, wrote);
            } else {
                titles(o, text, source, true, true, films, series, wrote);
            }
            // Counted and written the same, or no copy: the file changed between the two, and the next start makes it.
            if (wrote[0] != films || wrote[1] != series || text.length() != len || text.lastModified() != mod) {
                throw new IOException("the catalogue changed as its copy was made");
            }
            o.i(heads.spans.size());
            for (Map.Entry<String, long[]> e : heads.spans.entrySet()) {
                o.s(e.getKey());
                o.l(e.getValue()[0]);
                o.l(e.getValue()[1]);
            }
            o.commit();
        }
    }

    /** Pure: whether a row has at least n tab-separated columns (as String.split("\t", -1) would count them). */
    static boolean columns(String line, int n) {
        int tabs = 0;
        for (int i = line.indexOf('\t'); i >= 0; i = line.indexOf('\t', i + 1)) if (++tabs >= n - 1) return true;
        return n <= 1;
    }

    /**
     * The text gone through once, its titles of the kinds asked for written as their rows are read (each kind's count
     * before its first), none kept: a row makes its title as read() makes it (the categories read so far, the row's hash).
     */
    private static void titles(Packed.Out o, File text, String source, boolean films, boolean series, int filmCount, int seriesCount,
                               int[] wrote) throws IOException {
        Catalog.Read r = new Catalog.Read(source);
        r.file = text;
        if (films) o.i(filmCount);
        boolean seriesHead = false;
        try (Rows rows = new Rows(text)) {
            String head = rows.next();
            if (head != null && head.startsWith("v1\t")) {
                Map<String, String> pool = new java.util.HashMap<>();
                for (String line; (line = rows.next()) != null; ) {
                    Catalog.row(r, line, pool, null, null, rows.start(), rows.end());
                    if (!r.films.isEmpty()) {
                        if (films) {
                            // Its count is written already: one more than counted and the copy would be read wrong.
                            if (seriesHead || wrote[0] >= filmCount) throw new IOException("the catalogue changed as its copy was made");
                            title(o, r.films.get(0));
                            wrote[0]++;
                        }
                        r.films.clear();
                    }
                    if (!r.series.isEmpty()) {
                        if (series) {
                            if (!seriesHead) {
                                o.i(seriesCount);
                                seriesHead = true;
                            }
                            if (wrote[1] >= seriesCount) throw new IOException("the catalogue changed as its copy was made");
                            title(o, r.series.get(0));
                            wrote[1]++;
                        }
                        r.series.clear();
                    }
                }
            }
        }
        if (series && !seriesHead) o.i(seriesCount);
    }

    private static void cats(Packed.Out o, Map<String, String> cats) throws IOException {
        o.i(cats.size());
        for (Map.Entry<String, String> e : cats.entrySet()) {
            o.s(e.getKey());
            o.s(e.getValue());
        }
    }

    private static void titles(Packed.Out o, java.util.List<Catalog.Title> l) throws IOException {
        o.i(l.size());
        for (Catalog.Title t : l) title(o, t);
    }

    /** One title as the copy has it. */
    private static void title(Packed.Out o, Catalog.Title t) throws IOException {
        o.s(t.id());
        o.s(t.name);
        o.s(Catalog.searchable(t.name));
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

    /**
     * The copy beside text read back (null when there is none for this very file, or it is broken): the same row as
     * last time keeps last time's very title (before), as Catalog.read does.
     */
    static Catalog.Read read(File text, String source, TitleIndex.Keys before, long stamp) {
        File f = of(text);
        if (!f.exists() || !text.exists()) return null;
        try (Packed.In in = new Packed.In(f)) {
            if (in.i() != MAGIC || in.l() != stamp || in.l() != text.length() || in.l() != text.lastModified()) return null;
            if (!source.equals(in.s())) return null;
            Catalog.Read out = new Catalog.Read(source);
            out.file = text;
            cats(in, out.filmCats);
            cats(in, out.seriesCats);
            out.filmFind = new java.util.ArrayList<>();
            out.seriesFind = new java.util.ArrayList<>();
            titles(in, source, false, out.films, out.filmFind, before);
            titles(in, source, true, out.series, out.seriesFind, before);
            int spans = in.i();
            for (int i = 0; i < spans; i++) {
                String sid = in.s();
                out.spans.put(sid, new long[]{in.l(), in.l()});
            }
            return out;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * The copy beside text gone through title by title into sink (TitleStore: nothing of it held), as read() would read it;
     * false when there is none for this very file (or it is broken part way: the sink is then thrown away whole).
     */
    static boolean each(File text, String source, long stamp, TitleStore.Sink sink) throws IOException {
        File f = of(text);
        if (!f.exists() || !text.exists()) return false;
        try (Packed.In in = new Packed.In(f)) {
            if (in.i() != MAGIC || in.l() != stamp || in.l() != text.length() || in.l() != text.lastModified()) return false;
            if (!source.equals(in.s())) return false;
            Map<String, String> fc = new java.util.LinkedHashMap<>(), sc = new java.util.LinkedHashMap<>();
            cats(in, fc);
            cats(in, sc);
            sink.categories(source, fc, sc);
            for (int pass = 0; pass < 2; pass++) {
                boolean series = pass == 1;
                int n = in.i();
                for (int i = 0; i < n; i++) {
                    String id = in.s(), name = in.s(), search = in.s(), year = in.s(), cat = in.s(), poster = in.s(), backdrop = in.s(),
                            rating = in.s(), plot = in.s();
                    long added = in.l();
                    int bits = in.b();
                    String hdr = in.s(), sound = in.s(), ext = in.s(), url = in.s(), ua = in.s(), ref = in.s();
                    int row = in.i();
                    sink.title(new Catalog.Title(source, series, id, name, year, cat, poster, backdrop, rating, plot, added, bits & 0x0f,
                            (bits & 0x10) != 0, (bits & 0x20) != 0, hdr, sound, ext, url, ua, ref, row), search);
                }
            }
            int spans = in.i();
            for (int i = 0; i < spans; i++) {
                String sid = in.s();
                sink.span(source, sid, in.l(), in.l());
            }
            return true;
        }
    }

    private static void cats(Packed.In in, Map<String, String> out) throws IOException {
        int n = in.i();
        for (int i = 0; i < n; i++) {
            String id = in.s();
            out.put(id, in.s());
        }
    }

    private static void titles(Packed.In in, String source, boolean series, java.util.List<Catalog.Title> out,
                               java.util.List<String> find, TitleIndex.Keys before) throws IOException {
        int n = in.i();
        String kind = series ? "|s|" : "|m|";
        for (int i = 0; i < n; i++) {
            String id = in.s(), name = in.s(), search = in.s(), year = in.s(), cat = in.s(), poster = in.s(), backdrop = in.s(),
                    rating = in.s(), plot = in.s();
            long added = in.l();
            int bits = in.b();
            String hdr = in.s(), sound = in.s(), ext = in.s(), url = in.s(), ua = in.s(), ref = in.s();
            int row = in.i();
            Catalog.Title t = null;
            if (before != null) {
                Catalog.Title had = before.get(source + kind + id);
                if (had != null && had.row == row) t = had;
            }
            if (t == null) {
                t = new Catalog.Title(source, series, id, name, year, cat, poster, backdrop, rating, plot, added, bits & 0x0f,
                        (bits & 0x10) != 0, (bits & 0x20) != 0, hdr, sound, ext, url, ua, ref, row);
            }
            out.add(t);
            find.add(search);
        }
    }
}
