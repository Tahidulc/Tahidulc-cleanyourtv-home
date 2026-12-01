package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The timing harness for programme pictures, as both apps look for them (PicFinder): one screen of the guide (GuideWorld:
 * eight channels over three hours) from the UK catalogues on a made-up server as slow as a home line (FakeHttp: 60 ms
 * to first byte, 120 ms to set up a connection, 4 MB/s a connection, 12 MB/s the line). Each source alone from cold,
 * then the whole screen from cold and from warm (what was kept on disk last time, nothing in memory), one at a time (the
 * phone's worker) and three at once (the TV's). Printed for the report; only that every programme gets a picture is
 * checked.
 */
public class PicTimingTest {
    private final Map<String, Long> times = new LinkedHashMap<>();
    private FakeHttp http;
    private File dir;

    @After public void after() throws Exception {
        PicFetch.route = null;
        StringBuilder b = new StringBuilder("\nPROGRAMME PICTURES TIMING, ONE GUIDE SCREEN (ms)\n");
        for (Map.Entry<String, Long> e : times.entrySet()) b.append(String.format(Locale.ROOT, "  %-58s %8d%n", e.getKey(), e.getValue()));
        System.out.println(b);
        if (http != null) http.close();
        if (dir != null) wipe(dir);
    }

    private static void wipe(File d) {
        File[] all = d.listFiles();
        if (all != null) for (File f : all) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    static PicFinder.Programme programme(GuideWorld.Programme p) {
        return new PicFinder.Programme(GuideWorld.CHANNELS[p.channel][0], "UK| Entertainment", p.title, "", "", p.start, p.stop, "",
                "http://picons.provider.invalid/" + p.channel + ".png");
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    /**
     * The whole screen looked for as the apps do (quick: shown at once), threads at once, then the pictures shown
     * unchecked checked (vet, as in the background): {ms to all found, how many found a picture of their own, ms the
     * checks took after, how many were replaced}.
     */
    private static long[] screen(PicFinder f, GuideWorld w, int threads) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        long t0 = System.nanoTime();
        List<Future<PicFinder.Found>> all = new ArrayList<>();
        for (GuideWorld.Programme p : w.screen) all.add(pool.submit(() -> f.quick(programme(p))));
        int found = 0;
        List<PicFinder.Found> got = new ArrayList<>();
        for (Future<PicFinder.Found> x : all) {
            got.add(x.get());
            if (!x.get().chain.isEmpty()) found++;
        }
        long took = ms(t0);
        t0 = System.nanoTime();
        List<Future<PicFinder.Found>> checks = new ArrayList<>();
        for (int i = 0; i < got.size(); i++) {
            PicFinder.Found g = got.get(i);
            GuideWorld.Programme p = w.screen.get(i);
            checks.add(pool.submit(() -> f.vet(g, programme(p))));
        }
        int replaced = 0;
        for (Future<PicFinder.Found> x : checks) if (x.get() != null) replaced++;
        long checked = ms(t0);
        pool.shutdown();
        return new long[]{took, found, checked, replaced};
    }

    @Test public void aGuideScreensPicturesTimed() throws Exception {
        http = new FakeHttp(60, 120, 4_000_000L, 12_000_000L);
        GuideWorld w = new GuideWorld(http, System.currentTimeMillis());
        PicFetch.route = w.route();
        dir = Files.createTempDirectory("pic-timing").toFile();
        times.put("programmes on the screen", (long) w.screen.size());

        // Each source alone, from cold: a programme Sky has, one only Freeview has, one only Virgin Media has.
        GuideWorld.Programme sky = null, freeview = null, virgin = null;
        for (GuideWorld.Programme p : w.screen) {
            boolean ok = !GuideWorld.unavailable(p.channel, p.start);
            if (sky == null && p.channel == 4 && ok) sky = p;
            if (freeview == null && p.channel == 3) freeview = p;
            if (virgin == null && p.channel == 6) virgin = p;
        }
        String[][] alone = {{"sky", ""}, {"freeview", ""}, {"virgin", ""}};
        GuideWorld.Programme[] which = {sky, freeview, virgin};
        for (int i = 0; i < which.length; i++) {
            wipe(dir);
            PicFinder f = new PicFinder(dir, null, 640, 640);
            http.resetCounts();
            long t0 = System.nanoTime();
            PicFinder.Found got = f.find(programme(which[i]));
            times.put("cold, one programme from " + alone[i][0] + " (" + got.source + ", " + http.requests.get() + " requests)", ms(t0));
        }

        for (int threads : new int[]{1, 3}) {
            wipe(dir);
            http.resetCounts();
            PicFinder f = new PicFinder(dir, null, 640, 640);
            long[] cold = screen(f, w, threads);
            times.put("cold screen, " + threads + " at once, all found", cold[0]);
            times.put("  then checked in the background (" + cold[3] + " placeholders replaced, " + http.requests.get() + " requests)", cold[2]);
            times.put("  where the time went: " + f.stats.take(), 0L);
            assertEquals(w.screen.size(), cold[1]);
            http.resetCounts();
            long[] warm = screen(new PicFinder(dir, null, 640, 640), w, threads);
            times.put("warm screen, " + threads + " at once (" + http.requests.get() + " requests)", warm[0]);
            assertEquals(w.screen.size(), warm[1]);
            assertEquals("the checks kept from last time", 0, warm[3]);
        }
        assertTrue(times.size() > 4);
    }
}
