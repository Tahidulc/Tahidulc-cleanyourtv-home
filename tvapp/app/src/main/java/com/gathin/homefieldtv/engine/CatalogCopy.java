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

    private static void cats(Packed.Out o, Map<String, String> cats) throws IOException {
        o.i(cats.size());
        for (Map.Entry<String, String> e : cats.entrySet()) {
            o.s(e.getKey());
            o.s(e.getValue());
        }
    }

    private static void titles(Packed.Out o, java.util.List<Catalog.Title> l) throws IOException {
        o.i(l.size());
        for (Catalog.Title t : l) {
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
