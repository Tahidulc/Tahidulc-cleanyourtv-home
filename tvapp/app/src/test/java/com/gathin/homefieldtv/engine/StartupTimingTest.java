package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A cold start timed at the size asked for (StartBench: 20,000 channels, 30,000 films, 10,000 series, a 50 MB guide),
 * printed step by step: each disk copy read back as the app starts, from the text copies as before (each name gone
 * through again) and from the binary ones (ChannelCopy, GuideCopy, CatalogCopy), and the guide's refresh. The binary
 * copies must be read in well under the time of the text ones (relative: the JVM's times are not the TV's).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class StartupTimingTest {
    private final Map<String, Double> took = new LinkedHashMap<>();
    private Context app;

    @After public void after() {
        StringBuilder b = new StringBuilder("\nCOLD START (ms, JVM, best of 3)\n");
        for (Map.Entry<String, Double> e : took.entrySet()) b.append(String.format(Locale.ROOT, "  %-60s %9.1f%n", e.getKey(), e.getValue()));
        System.out.println(b);
        if (app != null) StartBench.clean(app);
    }

    private static double ms(long ns) {
        return ns / 1e6;
    }

    /** The best of a few runs (the JIT warmed by the first); before runs ahead of each, not timed. */
    private double best(String what, int runs, Runnable before, Runnable r) {
        double min = Double.MAX_VALUE;
        for (int i = 0; i < runs; i++) {
            if (before != null) before.run();
            long t = System.nanoTime();
            r.run();
            min = Math.min(min, ms(System.nanoTime() - t));
        }
        took.put(what, min);
        return min;
    }

    @Test public void coldStartAtTheAskedSize() throws Exception {
        Exec.inline = true;
        StartClock.reset();
        Library lib = Library.get(RuntimeEnvironment.getApplication());
        app = Library.appOf(lib);
        lib.clear();
        Catalog cat = Catalog.get(app);
        cat.clear();
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "made-up"));
        String fp = Sources.fingerprint(app);
        long now = System.currentTimeMillis();
        File catalogue = Catalog.file(app, "p0");
        StartBench.catalogue(catalogue, now);
        File epg = StartBench.xmltv(app.getCacheDir(), now);
        took.put("epg size (MB)", epg.length() / 1048576.0);
        assertTrue(epg.length() > 45L << 20);

        // The channels: from the text copy as before (each name gone through again; its binary copy written after,
        // not timed apart), then from the binary one.
        Runnable cold = () -> {
            Library.forgetRead(lib);
            lib.ensure();
            lib.all();
        };
        double text = best("channels: text copy (channels.tsv) read, lists made", 3, () -> {
            //noinspection ResultOfMethodCallIgnored
            Library.fileOf(lib, Library.CHANNEL_COPY).delete();
            try {
                StartBench.channels(lib, fp, now);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }, cold);
        assertEquals(StartBench.CHANNELS, lib.count());
        assertTrue(Library.fileOf(lib, Library.CHANNEL_COPY).exists());
        double copy = best("channels: binary copy (channels.bin) read, lists made", 3, null, cold);
        assertEquals(StartBench.CHANNELS, lib.count());
        assertTrue("the binary copy " + took, copy < text * 0.75);

        // The guide's refresh: the 50 MB XMLTV read (in the background, after the first screen).
        Map<String, List<String>> ids = new HashMap<>();
        for (Channel c : lib.every()) {
            if (c.tvgId.isEmpty()) continue;
            List<String> l = new ArrayList<>(1);
            l.add(c.key);
            ids.put(c.tvgId.toLowerCase(Locale.ROOT), l);
        }
        @SuppressWarnings("unchecked") Map<String, Guide.Schedule>[] g = new Map[1];
        best("epg: 50 MB XMLTV parsed (refresh, in the background)", 1, null, () -> {
            try (InputStream in = new java.io.BufferedInputStream(new FileInputStream(epg), 1 << 16)) {
                g[0] = Guide.read(in, ids, new HashMap<>(), now);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        Library.setGuide(lib, g[0]);
        best("guide: binary copy written", 1, null, () -> Library.writeGuideForTests(lib, now));
        long[] size = lib.guideSize();
        took.put("guide: programmes kept (the window)", (double) size[1]);
        took.put("guide: binary copy size (MB)", Library.fileOf(lib, Library.GUIDE_COPY).length() / 1048576.0);
        double guided = best("cold: channels + guide from the binary copies", 3, null, cold);
        assertEquals(size[1], lib.guideSize()[1]);
        took.put("guide: its own part", guided - copy);

        // The films and series: from the text file as before (the copy written after, as the first start does), then
        // from the binary copy.
        Runnable films = () -> {
            Catalog.forgetForTests(cat);
            cat.ensure();
        };
        // The playlists' own copies first (the merged catalogue's copy left out), then the merged one (CatalogCache).
        Catalog.useCache = false;
        try {
            double ctext = best("catalogue: text file read, titles made (30k + 10k)", 3,
                    () -> CatalogCopy.of(catalogue).delete(), films);
            assertEquals(StartBench.FILMS + StartBench.SERIES, cat.films().size() + cat.series().size());
            double ccopy = best("catalogue: binary copy read, titles made (30k + 10k)", 3, null, films);
            assertEquals(StartBench.FILMS + StartBench.SERIES, cat.films().size() + cat.series().size());
            assertTrue("the binary copy " + took, ccopy < ctext * 0.6);
            assertTrue(StartClock.line(), StartClock.step("cache.films") >= 0);
        } finally {
            Catalog.useCache = true;
        }
        best("catalogue: merged copy read (CatalogCache, 30k + 10k)", 3, null, films);
        assertEquals(StartBench.FILMS + StartBench.SERIES, cat.films().size() + cat.series().size());
        assertTrue(StartClock.line(), StartClock.step("cache.films.merged") >= 0);
    }
}
