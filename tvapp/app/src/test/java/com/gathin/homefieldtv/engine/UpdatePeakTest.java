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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a playlist update holds in memory at its most, class by class: the family's playlist (FamilyProvider: 25,044
 * channels, a guide of 4,705 of them, 201,000 films and series, the titles in the lean store as on the Streamer) read
 * for the first time, then read again with everything changed at the provider (as theirs is on every read: its channel
 * count moves by thousands). While each update runs, the heap is collected and its classes counted every moment (the
 * JVM's own histogram); the moment that held the most is kept, printed beside what is held once the update is over,
 * and held to a budget.
 *
 * <p>The Streamer's memory log (21 and 22 Dec 2026) has the heap at its 384 MB limit all through an update, the
 * collector stopping the app for seconds at a time, and the films' build ended for want of memory: after a refresh the
 * lean store's build read every title of the playlist into memory to write its binary copy (CatalogCopy). At this size
 * that was 82 MB over what an update leaves held (18 MB of it the titles themselves), and at the Streamer's own
 * (84,416 channels, 604,523 titles, the same test with FamilyProvider's sizes put up) 212 to 240 MB; with the copy
 * made a row at a time, 25 to 53 MB there.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class UpdatePeakTest {
    /** One collection and count: each class's live bytes, and their sum. */
    static final class Histo {
        final Map<String, Long> bytes = new HashMap<>();
        long total;
        String at = "";
    }

    /**
     * The heap's classes counted after a collection: the smaller of two counts, one after the other. The JVM skips the
     * collection when a thread is in a critical section just then (its "GC locker is held" warning), and such a count
     * has the dead in it too (a parser's garbage, a hundred MB of it).
     */
    static Histo histo() throws Exception {
        Histo a = count(), b = count();
        return a.total <= b.total ? a : b;
    }

    private static Histo count() throws Exception {
        // The JVM's own count (jcmd's GC.class_histogram), asked for by name: the tests are compiled against Android's
        // classes, which have no java.lang.management.
        Object server = Class.forName("java.lang.management.ManagementFactory").getMethod("getPlatformMBeanServer").invoke(null);
        Class<?> on = Class.forName("javax.management.ObjectName");
        Object name = on.getConstructor(String.class).newInstance("com.sun.management:type=DiagnosticCommand");
        String s = (String) Class.forName("javax.management.MBeanServer").getMethod("invoke", on, String.class, Object[].class, String[].class)
                .invoke(server, name, "gcClassHistogram", new Object[]{null}, new String[]{String[].class.getName()});
        Histo h = new Histo();
        for (String line : s.split("\n")) {
            String[] p = line.trim().split("\\s+");
            if (p.length < 4 || !p[0].endsWith(":")) continue;
            try {
                long b = Long.parseLong(p[2]);
                h.bytes.merge(p[3], b, Long::sum);
                h.total += b;
            } catch (NumberFormatException ignored) {
                // the header, the total
            }
        }
        return h;
    }

    /** Counts while an update runs; keeps the moment that held the most. */
    static final class Watch extends Thread {
        volatile boolean stop;
        volatile Histo most;
        final List<String> trace = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<Histo> all = java.util.Collections.synchronizedList(new ArrayList<>());
        final java.util.function.Supplier<String> where;
        final long t0 = System.nanoTime();

        Watch(java.util.function.Supplier<String> where) {
            this.where = where;
            setDaemon(true);
        }

        @Override public void run() {
            while (!stop) {
                try {
                    Histo h = histo();
                    h.at = String.format(Locale.ROOT, "%.1fs %s", (System.nanoTime() - t0) / 1e9, where.get());
                    trace.add(String.format(Locale.ROOT, "%6.1f MB  %s", h.total / 1048576.0, h.at));
                    all.add(h);
                    if (most == null || h.total > most.total) most = h;
                    Thread.sleep(200);
                } catch (Exception e) {
                    return;
                }
            }
        }
    }

    /**
     * The most an update may hold over what it leaves held, and the titles' own share of that (MB, JVM heap): the old
     * and the new channels and guide side by side as they are swapped, the new store's index beside the old one's, the
     * copies' tables of strings; never every title of a playlist.
     */
    static final double PEAK_MB = 60, TITLES_MB = 4;

    private static double mb(long bytes) {
        return bytes / 1048576.0;
    }

    private final List<String> out = new ArrayList<>(), lines = java.util.Collections.synchronizedList(new ArrayList<>());
    private Context app;
    private FakeHttp http;

    @After public void after() throws Exception {
        StringBuilder b = new StringBuilder("\nUPDATE PEAK (JVM heap, MB, after a collection)\n");
        for (String l : out) b.append(l).append('\n');
        b.append("THE LOG'S LINES\n");
        for (String l : lines) b.append("  ").append(l).append('\n');
        System.out.println(b);
        UpdateLog.sink = null;
        Catalog.refreshMs = Catalog.REFRESH_MS;
        Catalog.leanForTests = null;
        if (app != null) {
            Catalog.get(app).clear();
            Library.get(app).clear();
            Sources.clear(app);
        }
        if (http != null) http.close();
    }

    private static String name(String cls) {
        // the JVM's names for arrays
        switch (cls) {
            case "[B": return "byte[]";
            case "[C": return "char[]";
            case "[I": return "int[]";
            case "[J": return "long[]";
            case "[Ljava.lang.Object;": return "Object[]";
            case "[Ljava.lang.String;": return "String[]";
            default: return cls.replace("com.gathin.homefieldtv.engine.", "engine.").replace("com.gathin.homefieldtv.", "tv.");
        }
    }

    /** The classes that hold the most more in a than in b, a line each. */
    private void top(String title, Histo a, Histo b, int n) {
        out.add(String.format(Locale.ROOT, "  %s: %.1f MB more (%s)", title, (a.total - b.total) / 1048576.0, a.at));
        List<Map.Entry<String, Long>> d = new ArrayList<>();
        for (Map.Entry<String, Long> e : a.bytes.entrySet()) {
            long more = e.getValue() - b.bytes.getOrDefault(e.getKey(), 0L);
            if (more > 0) d.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), more));
        }
        d.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        for (int i = 0; i < Math.min(n, d.size()); i++) {
            out.add(String.format(Locale.ROOT, "      %8.1f  %s", d.get(i).getValue() / 1048576.0, name(d.get(i).getKey())));
        }
    }

    /** What an update held at its most over what it left held: all of it, and the titles' own share (bytes). */
    static final class Peak {
        long over, titles;
    }

    private Peak update(String what, Library lib, Catalog cat, Histo base) throws Exception {
        Histo before = histo();
        Watch w = new Watch(() -> (lib.busy() ? "live " : "") + (lib.guideBusy() ? "guide " : "") + (cat.busy() ? "films " : ""));
        w.start();
        long t0 = System.nanoTime();
        lib.refresh(null);
        long quietSince = -1;
        while (true) {
            long now = (System.nanoTime() - t0) / 1_000_000L;
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !cat.busy();
            if (idle) {
                if (quietSince < 0) quietSince = now;
                if (now - quietSince > 600) break;
            } else {
                quietSince = -1;
            }
            if (now > 900_000) throw new AssertionError("the update never ended");
            Thread.sleep(5);
        }
        w.stop = true;
        w.join(20_000);
        Histo after = histo();
        after.at = "once it is over";
        out.add(what + String.format(Locale.ROOT, ": %.1fs; held before %.1f MB, at its most %.1f MB, after %.1f MB (over the test's own %.1f MB)",
                (System.nanoTime() - t0) / 1e9, (before.total - base.total) / 1048576.0, (w.most.total - base.total) / 1048576.0,
                (after.total - base.total) / 1048576.0, base.total / 1048576.0));
        for (String t : w.trace) out.add("    . " + t);
        top("at its most, over what is held after", w.most, after, 12);
        top("held after, over the test's own", after, base, 12);
        Peak p = new Peak();
        p.over = w.most.total - after.total;
        String title = Catalog.Title.class.getName();
        for (Histo h : w.all) p.titles = Math.max(p.titles, h.bytes.getOrDefault(title, 0L) - after.bytes.getOrDefault(title, 0L));
        out.add(String.format(Locale.ROOT, "  the titles at their most, over what is held after: %.1f MB", p.titles / 1048576.0));
        return p;
    }

    @Test public void whatAnUpdateHoldsAtItsMost() throws Exception {
        FamilyProvider.Answers a = UpdateTimingTest.answers();
        // A quick line: the reads side by side as they are on the TV, without the test waiting on a made-up line's speed.
        http = new FakeHttp(5, 5, 400_000_000L, 800_000_000L);
        FamilyProvider.serve(http, a, true, true, a.now - 3600_000L);
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        UpdateLog.sink = lines::add;
        Catalog.leanForTests = true;
        Library lib = Library.get(app);
        Catalog cat = Catalog.get(app);
        lib.clear();
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        Histo base;
        try {
            base = histo();
        } catch (Exception e) {
            // A JVM without the histogram command: nothing to measure with.
            org.junit.Assume.assumeNoException(e);
            return;
        }

        Peak first = update("1 first read, nothing on the TV", lib, cat, base);
        assertEquals(FamilyProvider.LIVE, lib.count());
        assertEquals(FamilyProvider.FILMS + FamilyProvider.SERIES, cat.size());
        assertTrue(cat.lean());

        // Everything changed at the provider: every channel's name, the guide an hour and a bit on, 500 new films.
        Histo pre = histo();
        byte[] live = new String(a.live, StandardCharsets.UTF_8).replace("\"name\":\"UK: ", "\"name\":\"GB: ").getBytes(StandardCharsets.UTF_8);
        http.put(FamilyProvider.api("get_live_streams"), live, "application/json", true, "\"live2\"", a.now, FamilyProvider.LIVE / 50);
        http.put(FamilyProvider.xmltvPath(), FamilyProvider.xmltv(a.now + FamilyProvider.PROGRAMME_MS), "application/xml", true, "\"guide2\"",
                a.now, 600);
        http.put(FamilyProvider.api("get_vod_streams"), FamilyProvider.vod(a.now, 500), "application/json", true, "\"vod2\"", a.now,
                FamilyProvider.FILMS / 50);
        Catalog.refreshMs = 0;
        // The test's own share now: as before the first read, and the changed answers added since.
        Histo own = plus(base, histo(), pre);
        out.add(String.format(Locale.ROOT, "(the changed answers add %.1f MB to the test's own)", (own.total - base.total) / 1048576.0));
        Peak again = update("2 read again, everything changed", lib, cat, own);
        assertEquals(FamilyProvider.LIVE, lib.count());
        assertEquals(FamilyProvider.FILMS + FamilyProvider.SERIES + 500, cat.size());

        // Never the catalogue held whole to make the store (18 MB of titles at this size, 82 MB with their strings).
        assertTrue("the first read's titles " + out, mb(first.titles) < TITLES_MB);
        assertTrue("the read again's titles " + out, mb(again.titles) < TITLES_MB);
        assertTrue("the first read's most " + out, mb(first.over) < PEAK_MB);
        assertTrue("the read again's most " + out, mb(again.over) < PEAK_MB);
    }

    /** base, with what b holds more than a added class by class (the answers put in between the two counts). */
    private static Histo plus(Histo base, Histo b, Histo a) {
        Histo h = new Histo();
        h.bytes.putAll(base.bytes);
        for (Map.Entry<String, Long> e : b.bytes.entrySet()) {
            long more = e.getValue() - a.bytes.getOrDefault(e.getKey(), 0L);
            if (more != 0) h.bytes.merge(e.getKey(), more, Long::sum);
        }
        h.total = base.total + (b.total - a.total);
        return h;
    }
}
