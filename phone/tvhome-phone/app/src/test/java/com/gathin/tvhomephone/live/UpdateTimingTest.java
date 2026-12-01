package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The timing harness on the phone: a playlist update at the family's own size (FamilyProvider: 25,044 channels, a guide
 * of 4,705 channels, 201,000 films and series) from a made-up Xtream provider as slow as a home line (FakeHttp: 70 ms to
 * first byte, 150 ms to set up a connection, 3 MB/s a connection, 10 MB/s the line, gzip). Each step timed and printed:
 * the first read, the daily read with nothing changed, the films' and series' index (Vod) and Home's catalogue of them,
 * the app opened again with its lists from disk; then the downloads and the guide's parse on their own.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class UpdateTimingTest {
    static final int LATENCY_MS = 70, CONNECT_MS = 150;
    static final long CONN_BPS = 3_000_000L, LINE_BPS = 10_000_000L;
    private static FamilyProvider.Answers answers;

    private final Map<String, Long> times = new LinkedHashMap<>();
    private final List<String> lines = new java.util.ArrayList<>();
    private Context app;
    private FakeHttp http;

    @After public void after() throws Exception {
        StringBuilder b = new StringBuilder("\nPHONE PLAYLIST UPDATE TIMING (ms)\n");
        for (Map.Entry<String, Long> e : times.entrySet()) b.append(String.format(Locale.ROOT, "  %-58s %8d%n", e.getKey(), e.getValue()));
        b.append("THE LOG'S LINES\n");
        for (String l : lines) b.append("  ").append(l).append('\n');
        System.out.println(b);
        Vod.dayMs = 24 * 3600_000L;
        if (app != null) Library.get(app).clear();
        if (http != null) http.close();
    }

    static synchronized FamilyProvider.Answers answers() {
        if (answers == null) answers = FamilyProvider.make(System.currentTimeMillis());
        return answers;
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    /** The channels read again: {channels read (swapped in when changed), guide swapped in (-1: unchanged), all done} (ms). */
    private long[] update(Library lib) throws Exception {
        long loaded = lib.loadedAt();
        Object g = lib.schedule("x:100000");
        String before = UpdateLog.last;
        long t0 = System.nanoTime();
        long live = -1, guide = -1, done = -1;
        lib.refresh(null);
        while (done < 0) {
            long now = ms(t0);
            if (live < 0 && lib.loadedAt() != loaded && !lib.busy()) live = now;
            if (guide < 0 && lib.schedule("x:100000") != g && lib.schedule("x:100000") != null) guide = now;
            //noinspection StringEquality: the line the update writes as it ends, a new one
            if (UpdateLog.last != before) done = now;
            if (now > 600_000) throw new AssertionError("the update never ended");
            Thread.sleep(2);
        }
        return new long[]{live, guide, done};
    }

    @Test public void theFamilysUpdateTimed() throws Exception {
        FamilyProvider.Answers a = answers();
        http = new FakeHttp(LATENCY_MS, CONNECT_MS, CONN_BPS, LINE_BPS);
        FamilyProvider.serve(http, a, true, true, a.now - 3600_000L);
        app = libraryContext();
        Library lib = Library.get(app);
        lib.clear();
        Sources.Entry e = Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));

        long[] first = update(lib);
        times.put("1 first read: channels swapped in", first[0]);
        times.put("1 first read: guide in", first[1]);
        times.put("1 first read: update done", first[2]);
        assertEquals(FamilyProvider.LIVE, lib.count());
        assertTrue(lib.guideCount() > 4_000);
        long t0 = System.nanoTime();
        File idx = Vod.index(app, e);
        times.put("1 first read: films and series index", ms(t0));
        t0 = System.nanoTime();
        Catalogue cat = Catalogue.of(app);
        times.put("1 first read: Home's catalogue (" + cat.size() + ")", ms(t0));
        times.put("1 first read: requests", (long) http.requests.get());

        lines.add(UpdateLog.last);
        http.resetCounts();
        long[] same = update(lib);
        times.put("2 daily, unchanged: channels read", same[0]);
        times.put("2 daily, unchanged: guide swapped in (-1: kept)", same[1]);
        times.put("2 daily, unchanged: update done", same[2]);
        // Due again as a day later (the index as it is).
        Vod.dayMs = 0;
        t0 = System.nanoTime();
        Vod.index(app, e);
        times.put("2 daily, unchanged: films and series index", ms(t0));
        Vod.dayMs = 24 * 3600_000L;
        t0 = System.nanoTime();
        cat = Catalogue.of(app);
        times.put("2 daily, unchanged: Home's catalogue (" + cat.size() + ")", ms(t0));
        times.put("2 daily, unchanged: requests", (long) http.requests.get());
        times.put("2 daily, unchanged: 304s", (long) http.notModified.get());
        times.put("2 daily, unchanged: KB sent", http.bytes.get() / 1024);
        lines.add(UpdateLog.last);

        // A usual day: 40 new films, the rest as it was.
        http.put(FamilyProvider.api("get_vod_streams"), FamilyProvider.vod(a.now, 40), "application/json", true, "\"day2\"", a.now,
                FamilyProvider.FILMS / 50);
        http.resetCounts();
        Vod.dayMs = 0;
        t0 = System.nanoTime();
        Vod.index(app, e);
        times.put("2b daily, 40 new films: films and series index", ms(t0));
        Vod.dayMs = 24 * 3600_000L;
        t0 = System.nanoTime();
        cat = Catalogue.of(app);
        times.put("2b daily, 40 new films: Home's catalogue (" + cat.size() + ")", ms(t0));
        times.put("2b daily, 40 new films: KB sent", http.bytes.get() / 1024);
        Vod.dayMs = 24 * 3600_000L;

        // The app opened again: the channels and the guide from the phone's own copy.
        java.lang.reflect.Field read = Library.class.getDeclaredField("read");
        read.setAccessible(true);
        read.setBoolean(lib, false);
        t0 = System.nanoTime();
        lib.ensureNow();
        times.put("3 opened again: channels and guide from disk", ms(t0));
        // As the app opens: the channels on screen first, the guide after.
        read.setBoolean(lib, false);
        Object ch = lib.byKey("x:100000"), gd = lib.schedule("x:100000");
        t0 = System.nanoTime();
        lib.ensure();
        long chAt = -1, gdAt = -1;
        while ((chAt < 0 || gdAt < 0) && ms(t0) < 60_000) {
            if (chAt < 0 && lib.byKey("x:100000") != ch) chAt = ms(t0);
            if (gdAt < 0 && lib.schedule("x:100000") != gd) gdAt = ms(t0);
            Thread.sleep(1);
        }
        times.put("3 opened again: channels on screen", chAt);
        times.put("3 opened again: guide on screen", gdAt);

        steps(a);
    }

    private void steps(FamilyProvider.Answers a) throws Exception {
        String base = http.base();
        String[][] eps = {{"live", "get_live_streams"}, {"films", "get_vod_streams"}, {"series", "get_series"}};
        for (String[] x : eps) times.put("step download " + x[0], download(Xtream.api(base, FamilyProvider.USER, FamilyProvider.PASS, x[1])));
        times.put("step download guide", download(Xtream.xmltv(base, FamilyProvider.USER, FamilyProvider.PASS)));
        Map<String, List<String>> ids = new HashMap<>();
        for (int i = 0; i < FamilyProvider.GUIDE_CHANNELS; i++) ids.put(FamilyProvider.epgId(i), Collections.singletonList("x:" + (100_000 + i)));
        long t0 = System.nanoTime();
        Map<String, Guide.Schedule> g = Guide.read(new ByteArrayInputStream(a.xmltv), ids, new HashMap<>(), System.currentTimeMillis());
        times.put("step parse guide (" + g.size() + " ch)", ms(t0));
    }

    private static long download(String url) throws Exception {
        long t0 = System.nanoTime();
        try (InputStream in = Fetch.open(url, null)) {
            byte[] buf = new byte[64 * 1024];
            //noinspection StatementWithEmptyBody
            while (in.read(buf) > 0) { }
        }
        return ms(t0);
    }

    /** The context the library keeps (it is made once, by the first test to ask): its files and settings. */
    static Context libraryContext() throws Exception {
        Library lib = Library.get(RuntimeEnvironment.getApplication());
        java.lang.reflect.Field f = Library.class.getDeclaredField("app");
        f.setAccessible(true);
        return (Context) f.get(lib);
    }
}
