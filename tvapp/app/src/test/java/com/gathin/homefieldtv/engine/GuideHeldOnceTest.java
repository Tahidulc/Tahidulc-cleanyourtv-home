package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Streamer's regression (4 Dec, 4.46): 53,554 channels in two playlists, the guide held for 15,124 channel keys with
 * 271,899 programmes, the heap at its 384 MB limit, the guide at 65 ms a frame. Each guide channel's programmes are now
 * held once, shared by every key showing it (each playlist's copy, each quality), and capped; the copy on disk the
 * same. And the two crashes beside it: a playlist category's titles a view of a list that changed after
 * (ConcurrentModificationException in Home's and Browse's rows), and Home opening with no rows from the row index.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class GuideHeldOnceTest {
    static final int KEYS = 15_000, IDS = 5_000, PER_ID = 60;
    static final double GUIDE_MB = 60;

    @After public void after() {
        Exec.inline = false;
        // The context the library was made with (the catalogue made with any other reads other files).
        Context app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        Catalog.get(app).clear();
        Library.get(app).clear();
        Sources.clear(app);
        RowIndex.forget();
    }

    private static double mb(long b) {
        return b / 1048576.0;
    }

    /** An XMLTV guide: IDS channels, PER_ID half-hour programmes each (300,000), each with a description and picture. */
    private static byte[] xmltv(long now) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(80 << 20);
        long half = 30 * 60_000L, from = now - now % half - 4 * half;
        try (Writer w = new OutputStreamWriter(bytes, StandardCharsets.UTF_8)) {
            w.write("<?xml version=\"1.0\"?><tv>");
            for (int i = 0; i < IDS; i++) {
                for (int k = 0; k < PER_ID; k++) {
                    long at = from + k * half;
                    w.write("<programme start=\"" + FamilyProvider.time(at) + "\" stop=\"" + FamilyProvider.time(at + half) + "\" channel=\"g" + i
                            + ".uk\"><title>Show " + (i % 700) + " " + (k % 9) + "</title><desc>Episode " + k + " of a made-up show on channel " + i
                            + ".</desc><icon src=\"https://img.invalid/e/" + i + "/" + k + ".jpg\"/></programme>");
                }
            }
            w.write("</tv>");
        }
        return bytes.toByteArray();
    }

    @Test public void eachGuideChannelIsHeldOnceAndCapped() throws Exception {
        long now = System.currentTimeMillis();
        // 15,000 channel keys showing 5,000 guide channels: each in two playlists' sections and in a second quality.
        Map<String, List<String>> ids = new HashMap<>();
        for (int k = 0; k < KEYS; k++) {
            String id = "g" + (k % IDS) + ".uk";
            ids.computeIfAbsent(id, x -> new ArrayList<>(3)).add((k < KEYS / 2 ? "" : "p1:") + "x:" + k);
        }
        long base = MemoryDietTest.used();
        byte[] guideXml = xmltv(now);
        assertTrue(guideXml.length > 40 << 20);
        Map<String, Guide.Schedule> g = Guide.read(new ByteArrayInputStream(guideXml), ids, new HashMap<>(), now);
        guideXml = null;
        long held = MemoryDietTest.used() - base;
        assertEquals("every key has its guide", KEYS, g.size());
        assertSame("one schedule for a guide channel's keys", g.get("x:0"), g.get("x:" + IDS));
        Map<Guide.Schedule, Boolean> unique = new IdentityHashMap<>();
        long programmes = 0, perKey = 0;
        for (Guide.Schedule s : g.values()) {
            perKey += s.start.length;
            if (unique.put(s, Boolean.TRUE) == null) programmes += s.start.length;
        }
        assertEquals(IDS, unique.size());
        assertTrue("programmes held, capped: " + programmes, programmes <= Guide.MOST);

        // As 4.46 held it: a schedule of its own for every key.
        long beforeBase = MemoryDietTest.used();
        Map<String, Guide.Schedule> each = new HashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : g.entrySet()) {
            Guide.Schedule s = e.getValue();
            each.put(e.getKey(), Guide.window(s, Long.MIN_VALUE / 4, Long.MAX_VALUE / 4, Long.MAX_VALUE / 4));
        }
        long perKeyHeld = MemoryDietTest.used() - beforeBase;
        System.out.printf(Locale.ROOT, "%nGUIDE HELD: %d keys, %d programmes once (%d a key): %.1f MB; a schedule a key adds %.1f MB%n",
                g.size(), programmes, perKey, mb(held), mb(perKeyHeld));
        assertFalse(each.isEmpty());
        assertTrue("the guide held: " + mb(held) + " MB", mb(held) < GUIDE_MB);

        // The copy on disk keeps them shared.
        File f = new File(RuntimeEnvironment.getApplication().getCacheDir(), "held-once.bin");
        GuideCopy.write(f, "fp", now, g, now);
        GuideCopy.Got got = GuideCopy.read(f, "fp", Collections.emptyMap(), now - Guide.BEHIND_MS);
        assertNotNull(got);
        assertEquals(KEYS, got.guide.size());
        assertSame(got.guide.get("x:0"), got.guide.get("x:" + IDS));
        assertTrue("the copy is of each schedule once: " + f.length(), f.length() < 40L << 20);
    }

    /**
     * Writing a copy keeps only the short, repeating strings in its table: a 228,000-title catalogue's addresses and plots
     * (some 1.5 million different strings) were all held in a map while it was written, as the app started.
     */
    @Test public void writingACopyDoesNotHoldEveryString() throws Exception {
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < 2000; i++) titles.add("Show " + i);
        long base = MemoryDietTest.used();
        long[] after = new long[1];
        try (com.gathin.broadcast.Packed.Out o = new com.gathin.broadcast.Packed.Out(new java.io.OutputStream() {
            @Override public void write(int b) { }
            @Override public void write(byte[] b, int off, int len) { }
        })) {
            for (int i = 0; i < 1_000_000; i++) {
                o.s("http://images.provider.invalid/t/p/w600_and_h900_bestv2/" + i + "-a-long-made-up-poster-name.jpg");
                o.s(titles.get(i % titles.size()));
            }
            after[0] = MemoryDietTest.used();
        }
        double held = mb(after[0] - base);
        System.out.printf(Locale.ROOT, "%nPACKED WRITER: 1,000,000 addresses and 2,000 titles: %.1f MB held while writing%n", held);
        assertTrue("held while writing: " + held + " MB", held < 25);
        // Read back the same.
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (com.gathin.broadcast.Packed.Out o = new com.gathin.broadcast.Packed.Out(bytes)) {
            for (int i = 0; i < 1000; i++) {
                o.s("http://x.invalid/" + i + "-" + "y".repeat(90));
                o.s(titles.get(i % 10));
            }
        }
        try (com.gathin.broadcast.Packed.In in = new com.gathin.broadcast.Packed.In(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (int i = 0; i < 1000; i++) {
                assertEquals("http://x.invalid/" + i + "-" + "y".repeat(90), in.s());
                assertEquals(titles.get(i % 10), in.s());
            }
        }
    }

    @Test public void aCategorysTitlesAreNeverAViewOfAListThatChanges() throws Exception {
        // Two playlists, a category by the same name in each: the second's titles are added to its list after the first's.
        List<Catalog.Read> reads = new ArrayList<>();
        for (String p : new String[]{"p0", "p1"}) {
            String rows = "v1\txtream\t1\nc\tm\t1\tAction\n";
            for (int i = 0; i < 5; i++) rows += "m\t" + i + "\tFilm " + p + i + " (2020)\t1\t\t7\t0\tmkv\t2020\t\t\t\n";
            reads.add(Catalog.read(new java.io.BufferedReader(new java.io.StringReader(rows)), p));
        }
        Catalog.Model m = Catalog.merge(reads);
        assertEquals(2, m.filmByPlaylist.size());
        for (Catalog.Category k : m.filmByPlaylist) {
            // 4.40-4.44: ConcurrentModificationException here (an unmodifiable view of a subList).
            assertEquals(5, k.titles.size());
            for (Catalog.Title t : k.titles) assertEquals(k.playlist, t.playlist());
        }
        // A view handed in is copied.
        List<Catalog.Title> src = new ArrayList<>(m.films);
        Catalog.Category view = new Catalog.Category("p0", "x", src.subList(0, 3));
        src.add(m.films.get(0));
        assertEquals(3, view.titles.size());
    }

    @Test public void homeOpensWithRowsFromTheIndex() throws Exception {
        Exec.inline = true;
        Library lib = Library.get(RuntimeEnvironment.getApplication());
        Context app = Library.appOf(lib);
        Catalog cat = Catalog.get(app);
        cat.clear();
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "made-up"));
        StringBuilder rows = new StringBuilder("v1\txtream\t1\nc\tm\t1\tAction\nc\ts\t1\tBritish\n");
        for (int i = 0; i < 40; i++) rows.append("m\t").append(i).append("\tFilm ").append(i).append(" (2020)\t1\thttp://img.invalid/").append(i)
                .append(".jpg\t7\t0\tmkv\t2020\t\t\t\n");
        java.nio.file.Files.write(Catalog.file(app, "p0").toPath(), rows.toString().getBytes(StandardCharsets.UTF_8));
        // Built once: the row index kept on disk.
        cat.rebuildForTests();
        assertFalse(cat.playlistCategories(false).isEmpty());
        // A cold start: nothing in memory, the page made before the catalogue is read.
        Catalog.forgetForTests(cat);
        RowIndex.forget();
        assertTrue(cat.playlistCategories(false).isEmpty());
        assertTrue("the index read before Home is made", cat.indexNow());
        assertTrue(cat.fromIndex());
        assertEquals("Action", cat.playlistCategories(false).get(0).name);
        assertFalse(cat.playlistCategories(false).get(0).titles.isEmpty());
    }
}
