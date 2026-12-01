package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;

import com.gathin.homefieldtv.prefs.Shown;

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
import java.io.InputStreamReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The timing harness: a playlist update at the family's own size (FamilyProvider: 25,044 channels, a guide of 4,705
 * channels, 201,000 films and series) from a made-up Xtream provider as slow as a home line (FakeHttp: 70 ms to first
 * byte, 150 ms to set up a connection, 3 MB/s a connection, 10 MB/s the line, gzip). Each step timed and printed: the
 * first read with nothing on the TV, the daily read with nothing changed, the app opened again with its lists from disk;
 * then each step on its own (download, parse, sort and group). Numbers for the report; only what must hold is checked.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class UpdateTimingTest {
    static final int LATENCY_MS = 70, CONNECT_MS = 150;
    static final long CONN_BPS = 3_000_000L, LINE_BPS = 10_000_000L;
    private static FamilyProvider.Answers answers;

    private final Map<String, Long> times = new LinkedHashMap<>();
    private final List<String> lines = java.util.Collections.synchronizedList(new ArrayList<>());
    private Context app;
    private FakeHttp http;

    @After public void after() throws Exception {
        StringBuilder b = new StringBuilder("\nPLAYLIST UPDATE TIMING (ms)\n");
        for (Map.Entry<String, Long> e : times.entrySet()) b.append(String.format(Locale.ROOT, "  %-58s %8d%n", e.getKey(), e.getValue()));
        b.append("THE LOG'S LINES\n");
        for (String l : lines) b.append("  ").append(l).append('\n');
        System.out.println(b);
        UpdateLog.sink = null;
        Catalog.refreshMs = Catalog.REFRESH_MS;
        if (app != null) {
            Catalog.get(app).clear();
            Library.get(app).clear();
            Sources.clear(app);
        }
        if (http != null) http.close();
    }

    static synchronized FamilyProvider.Answers answers() {
        if (answers == null) answers = FamilyProvider.make(System.currentTimeMillis());
        return answers;
    }

    /** What changed when, from the call on (ms). */
    static final class Timeline {
        long live = -1, guide = -1, films = -1, done = -1;
    }

    private Timeline update(Library lib, Catalog cat) throws Exception {
        Timeline t = new Timeline();
        Object ix = lib.index();
        Object g = Library.guideOf(lib);
        Object f = cat.films();
        long t0 = System.nanoTime();
        lib.refresh(null);
        long quietSince = -1;
        while (true) {
            long now = (System.nanoTime() - t0) / 1_000_000L;
            if (t.live < 0 && lib.index() != ix) t.live = now;
            if (t.guide < 0 && Library.guideOf(lib) != g) t.guide = now;
            if (t.films < 0 && cat.films() != f) t.films = now;
            boolean idle = Exec.busy() == 0 && !lib.busy() && !lib.guideBusy() && !cat.busy();
            if (idle) {
                if (quietSince < 0) quietSince = now;
                if (now - quietSince > 300) {
                    t.done = quietSince;
                    break;
                }
            } else {
                quietSince = -1;
            }
            if (now > 600_000) throw new AssertionError("the update never ended");
            Thread.sleep(2);
        }
        return t;
    }

    private void note(String what, Timeline t) {
        times.put(what + ": channels swapped in", t.live);
        times.put(what + ": guide in", t.guide);
        times.put(what + ": films and series in", t.films);
        times.put(what + ": all done", t.done);
    }

    /** The films and series due to be read again, as a day later (their files as they are). */
    private static void ageCatalogue(Context app) {
        Catalog.refreshMs = 0;
    }

    @Test public void theFamilysUpdateTimed() throws Exception {
        FamilyProvider.Answers a = answers();
        http = new FakeHttp(LATENCY_MS, CONNECT_MS, CONN_BPS, LINE_BPS);
        FamilyProvider.serve(http, a, true, true, a.now - 3600_000L);
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        UpdateLog.sink = lines::add;
        Library lib = Library.get(app);
        Catalog cat = Catalog.get(app);
        lib.clear();
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));

        // 1. Nothing on the TV yet.
        Timeline first = update(lib, cat);
        note("1 first read", first);
        times.put("1 first read: requests", (long) http.requests.get());
        times.put("1 first read: most at once", (long) http.mostOpen.get());
        assertEquals(FamilyProvider.LIVE, lib.count());
        assertTrue(lib.guideChannels() > 4_000);
        assertEquals(FamilyProvider.FILMS + FamilyProvider.SERIES, cat.size());

        // 2. The daily read, nothing changed at the provider (the catalogue due again too).
        ageCatalogue(app);
        http.resetCounts();
        Timeline same = update(lib, cat);
        note("2 daily, unchanged", same);
        times.put("2 daily, unchanged: requests", (long) http.requests.get());
        times.put("2 daily, unchanged: 304s", (long) http.notModified.get());
        times.put("2 daily, unchanged: KB sent", http.bytes.get() / 1024);
        assertEquals(FamilyProvider.LIVE, lib.count());

        // 2b. A usual day: 40 new films, the rest as it was.
        byte[] more = FamilyProvider.vod(a.now, 40);
        http.put(FamilyProvider.api("get_vod_streams"), more, "application/json", true, "\"day2\"", a.now, FamilyProvider.FILMS / 50);
        ageCatalogue(app);
        http.resetCounts();
        Timeline day = update(lib, cat);
        note("2b daily, 40 new films", day);
        times.put("2b daily, 40 new films: KB sent", http.bytes.get() / 1024);
        assertEquals(FamilyProvider.FILMS + FamilyProvider.SERIES + 40, cat.size());

        // 3. The app opened again: the channels and the guide from the TV's own copy.
        Object ix = lib.index(), g = Library.guideOf(lib);
        Library.forgetRead(lib);
        Library.get(app).holdRefresh(60_000L);
        long t0 = System.nanoTime();
        lib.ensure();
        long ch = -1, gd = -1;
        while (ch < 0 || gd < 0) {
            long now = (System.nanoTime() - t0) / 1_000_000L;
            if (ch < 0 && lib.index() != ix) ch = now;
            if (gd < 0 && Library.guideOf(lib) != g) gd = now;
            if (now > 60_000) break;
            Thread.sleep(1);
        }
        times.put("3 opened again: channels from disk", ch);
        times.put("3 opened again: guide from disk", gd);
        while (Exec.busy() > 0) Thread.sleep(5);
        cat.sleep();
        while (Exec.busy() > 0 || !cat.asleep()) Thread.sleep(5);
        t0 = System.nanoTime();
        cat.ensure();
        while (!cat.ready()) Thread.sleep(1);
        times.put("3 opened again: films and series from disk", (System.nanoTime() - t0) / 1_000_000L);
        while (Exec.busy() > 0) Thread.sleep(5);

        steps(a);
    }

    /** Each step alone: the download (drained), the parse from memory, the sort and group, as the update does them. */
    private void steps(FamilyProvider.Answers a) throws Exception {
        String base = http.base();
        String[][] eps = {{"live", "get_live_streams"}, {"films", "get_vod_streams"}, {"series", "get_series"}};
        for (String[] e : eps) times.put("step download " + e[0], download(Xtream.api(base, FamilyProvider.USER, FamilyProvider.PASS, e[1])));
        times.put("step download guide", download(Xtream.xmltv(base, FamilyProvider.USER, FamilyProvider.PASS)));

        long t0 = System.nanoTime();
        List<Channel> live = parseLive(a.live);
        times.put("step parse live (" + live.size() + ")", ms(t0));
        Writer none = new java.io.Writer() {
            @Override public void write(char[] c, int o, int n) { }
            @Override public void flush() { }
            @Override public void close() { }
        };
        t0 = System.nanoTime();
        int films = Catalog.readList(new ByteArrayInputStream(a.vod), false, none);
        times.put("step parse films (" + films + ")", ms(t0));
        t0 = System.nanoTime();
        int series = Catalog.readList(new ByteArrayInputStream(a.series), true, none);
        times.put("step parse series (" + series + ")", ms(t0));
        Map<String, List<String>> ids = new HashMap<>();
        for (Channel c : live) if (!c.tvgId.isEmpty()) ids.put(c.tvgId.toLowerCase(Locale.ROOT), Collections.singletonList(c.key));
        t0 = System.nanoTime();
        Map<String, Guide.Schedule> g = Guide.read(new ByteArrayInputStream(a.xmltv), ids, new HashMap<>(), System.currentTimeMillis());
        long progs = 0;
        for (Guide.Schedule s : g.values()) progs += s.start.length;
        times.put("step parse guide (" + g.size() + " ch, " + progs + " progs)", ms(t0));

        t0 = System.nanoTime();
        Lists.Index ix = new Lists.Index(Collections.unmodifiableList(new ArrayList<>(Library.merged(live))));
        new Lists(ix, Shown.filter(app));
        times.put("step sort and group live", ms(t0));
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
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

    /** get_live_streams read as the update reads it (Library.xtream's loop). */
    static List<Channel> parseLive(byte[] body) throws Exception {
        List<Channel> out = new ArrayList<>();
        try (JsonReader jr = new JsonReader(new InputStreamReader(new ByteArrayInputStream(body), StandardCharsets.UTF_8))) {
            jr.setLenient(true);
            jr.beginArray();
            while (jr.hasNext()) {
                if (jr.peek() != JsonToken.BEGIN_OBJECT) {
                    jr.skipValue();
                    continue;
                }
                String sid = "", name = "", icon = "", epg = "", cat = "";
                int num = 0;
                jr.beginObject();
                while (jr.hasNext()) {
                    String k = jr.nextName();
                    String v = Library.value(jr);
                    switch (k) {
                        case "stream_id": sid = v; break;
                        case "name": name = v; break;
                        case "stream_icon": icon = v; break;
                        case "epg_channel_id": epg = v; break;
                        case "category_id": cat = v; break;
                        case "num": num = Library.number(v); break;
                        default: break;
                    }
                }
                jr.endObject();
                out.add(new Channel("x:" + sid, name, "UK| " + cat, icon, "http://provider.invalid/live/" + sid + ".ts", epg, null, null, num,
                        "", "", 0, ""));
            }
            jr.endArray();
        }
        return out;
    }
}
