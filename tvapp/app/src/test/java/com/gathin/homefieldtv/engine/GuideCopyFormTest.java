package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.Packed;
import com.gathin.broadcast.PicLinks;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * The guide's copy in its own form (HFG4): read back as the copies before it (Packed's HFG2 and HFG3, still read after an
 * update) read back, every way a start reads it; its descriptions one string again as they were from the guide; and a
 * string passed over (a channel not asked for) read from its place in the file when one asked for refers to it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GuideCopyFormTest {
    private static File dir() {
        return RuntimeEnvironment.getApplication().getCacheDir();
    }

    /** The bench's guide at a small size, as a refresh reads it. */
    private static Map<String, Guide.Schedule> guide(GuideBench b) throws IOException {
        File spool = new File(dir(), "form-guide.xml.gz");
        b.write(spool);
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(spool), 1 << 16))) {
            return Guide.read(in, b.byId, b.byName, b.now, b.since);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            spool.delete();
        }
    }

    /** A copy as the app wrote it before HFG4 (Packed's form; HFG2 has no first part). */
    static void writeOld(File f, int magic, String fp, long at, Map<String, Guide.Schedule> guide, long now, Set<String> first)
            throws IOException {
        Map<Guide.Schedule, List<String>> keys = new IdentityHashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : guide.entrySet()) keys.computeIfAbsent(e.getValue(), x -> new ArrayList<>(2)).add(e.getKey());
        List<Map.Entry<Guide.Schedule, List<String>>> ahead = new ArrayList<>(), after = new ArrayList<>();
        for (Map.Entry<Guide.Schedule, List<String>> e : keys.entrySet()) {
            boolean wanted = false;
            for (String k : e.getValue()) if (first.contains(k)) wanted = true;
            (wanted && magic == GuideCopy.MAGIC_V3 ? ahead : after).add(e);
        }
        try (Packed.Out o = new Packed.Out(f)) {
            o.i(magic);
            o.s(fp);
            o.l(at);
            o.i(keys.size());
            if (magic == GuideCopy.MAGIC_V3) o.i(ahead.size());
            long to = now + GuideCopy.WINDOW_MS;
            for (List<Map.Entry<Guide.Schedule, List<String>>> part : List.of(ahead, after)) {
                for (Map.Entry<Guide.Schedule, List<String>> e : part) {
                    o.i(e.getValue().size());
                    for (String k : e.getValue()) o.s(k);
                    Guide.Schedule s = e.getKey();
                    int n = 0;
                    while (n < s.start.length && s.start[n] < to) n++;
                    o.i(n);
                    long last = 0;
                    for (int i = 0; i < n; i++) {
                        o.l(s.start[i] - last);
                        o.l(s.stop[i] - s.start[i]);
                        last = s.start[i];
                        o.s(s.title[i]);
                        o.s(s.desc[i]);
                        o.s(s.pic(i));
                        o.b(s.kind == null || i >= s.kind.length ? 0 : s.kind[i] & 0xff);
                    }
                }
            }
            o.commit();
        }
    }

    private static Map<String, Guide.Schedule> rest(File f, Map<String, Long> since, long behind, boolean growing) {
        Map<String, Guide.Schedule> all = new HashMap<>();
        int[] parts = {0};
        assertTrue(GuideCopy.readRest(f, "fp", since, behind, 25, growing, p -> {
            parts[0]++;
            all.putAll(p);
            return true;
        }));
        assertTrue(parts[0] > 1);
        return all;
    }

    @Test public void theNewCopyReadsAsTheOldOnesRead() throws Exception {
        GuideBench b = new GuideBench(0.02, System.currentTimeMillis());
        Map<String, Guide.Schedule> g = guide(b);
        List<String> keys = new ArrayList<>(new java.util.TreeSet<>(g.keySet()));
        Set<String> first = new HashSet<>();
        for (int i = 0; i < keys.size(); i += 9) first.add(keys.get(i));
        Set<String> late = new HashSet<>();
        for (int i = keys.size() - 2; i >= 0 && late.size() < 12; i -= 5) if (!first.contains(keys.get(i))) late.add(keys.get(i));
        long behind = b.now - Guide.BEHIND_MS;

        File v3 = new File(dir(), "form-v3.bin"), v4 = new File(dir(), "form-v4.bin"), v2 = new File(dir(), "form-v2.bin");
        writeOld(v3, GuideCopy.MAGIC_V3, "fp", 7L, g, b.now, first);
        writeOld(v2, GuideCopy.MAGIC, "fp", 7L, g, b.now, first);
        GuideCopy.write(v4, "fp", 7L, g, b.now, first);
        assertTrue("smaller with every description once: " + v4.length() + " < " + v3.length(), v4.length() < v3.length());

        GuideCopy.Got old = GuideCopy.read(v3, "fp", b.since, behind), now = GuideCopy.read(v4, "fp", b.since, behind);
        assertNotNull(now);
        assertEquals(7L, now.at);
        XmltvScanTest.same(old.guide, now.guide);
        XmltvScanTest.same(GuideCopy.read(v2, "fp", b.since, behind).guide, now.guide);

        GuideCopy.Got oldFirst = GuideCopy.readFirst(v3, "fp", b.since, behind), newFirst = GuideCopy.readFirst(v4, "fp", b.since, behind);
        assertTrue(newFirst.rest);
        XmltvScanTest.same(oldFirst.guide, newFirst.guide);
        for (String k : first) assertTrue(k, !g.containsKey(k) || newFirst.guide.containsKey(k));

        XmltvScanTest.same(rest(v3, b.since, behind, false), rest(v4, b.since, behind, false));
        XmltvScanTest.same(rest(v3, b.since, behind, false), rest(v4, b.since, behind, true));

        GuideCopy.Got oldKeys = GuideCopy.readKeys(v3, "fp", b.since, behind, late), newKeys = GuideCopy.readKeys(v4, "fp", b.since, behind, late);
        assertTrue(newKeys.guide.keySet().containsAll(late));
        XmltvScanTest.same(oldKeys.guide, newKeys.guide);

        // Another playlists' copy, or none.
        assertNull(GuideCopy.read(v4, "other", b.since, behind));
        assertNull(GuideCopy.read(new File(dir(), "form-none.bin"), "fp", b.since, behind));
        for (File f : new File[] {v2, v3, v4}) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    @Test public void descriptionsAreOneStringReadBackAsFromTheGuide() throws Exception {
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half;
        String desc = "A long made-up description, longer than the eighty bytes Packed shared, shown on a channel and its +1 alike.";
        Map<String, Guide.Schedule> g = new HashMap<>();
        for (int c = 0; c < 2; c++) {
            Guide.Builder bl = new Guide.Builder();
            for (int i = 0; i < 4; i++) bl.add(from + (c + i) * half, from + (c + i + 1) * half, "Show " + i, new String(desc));
            g.put("x:" + c, bl.build(new PicLinks.Builder().build()));
        }
        File v3 = new File(dir(), "share-v3.bin"), v4 = new File(dir(), "share-v4.bin");
        writeOld(v3, GuideCopy.MAGIC_V3, "fp", 1L, g, now, new HashSet<>());
        GuideCopy.write(v4, "fp", 1L, g, now);
        Map<String, Guide.Schedule> old = GuideCopy.read(v3, "fp", new HashMap<>(), now - Guide.BEHIND_MS).guide;
        Map<String, Guide.Schedule> got = GuideCopy.read(v4, "fp", new HashMap<>(), now - Guide.BEHIND_MS).guide;
        assertEquals(desc, got.get("x:0").desc[0]);
        assertNotSame("Packed made it again each time", old.get("x:0").desc[0], old.get("x:1").desc[0]);
        assertSame("one string", got.get("x:0").desc[0], got.get("x:1").desc[0]);
        assertSame("one string", got.get("x:0").desc[0], got.get("x:0").desc[3]);
        //noinspection ResultOfMethodCallIgnored
        v3.delete();
        //noinspection ResultOfMethodCallIgnored
        v4.delete();
    }

    /**
     * A channel asked for whose strings were first written on channels passed over: each read from its place in the file,
     * the short and the long (past the reader's small buffer, and across its big one), the pictures each their own.
     */
    @Test public void aStringPassedOverIsReadFromItsPlace() throws Exception {
        long now = System.currentTimeMillis(), half = 30 * 60_000L, from = now - now % half;
        Random r = new Random(5);
        StringBuilder huge = new StringBuilder();
        while (huge.length() < 9000) huge.append("Ünïcödé text ").append(r.nextInt(1000)).append(' ');
        String[] shared = {"News", "Weather for the week ahead", huge.toString(), "Ünïcödé €"};
        Map<String, Guide.Schedule> g = new HashMap<>();
        PicLinks.Builder links = new PicLinks.Builder();
        int pic = links.add("https://img.invalid/same.jpg");
        PicLinks all = links.build();
        for (int c = 0; c < 1000; c++) {
            Guide.Builder bl = new Guide.Builder();
            for (int i = 0; i < 6; i++) {
                StringBuilder d = new StringBuilder();
                for (int k = 0; k < 20; k++) d.append((char) ('a' + r.nextInt(26)));
                String desc = c == 0 || c == 999 ? shared[i % shared.length] : d.toString();
                bl.add(from + i * half, from + (i + 1) * half, c == 0 || c == 999 ? shared[(i + 1) % shared.length] : "T" + c, desc,
                        c % 2 == 0 ? pic : -1, (byte) (i % 3));
            }
            g.put("x:" + c, bl.build(all));
        }
        File f = new File(dir(), "far.bin");
        // x:0 first in the file: its strings passed over, then referred to by x:999.
        GuideCopy.write(f, "fp", 1L, g, now, Set.of("x:0"));
        assertTrue("past the reader's buffer: " + f.length(), f.length() > 2 << 16);
        Set<String> want = new HashSet<>(List.of("x:999", "x:7"));
        GuideCopy.Got got = GuideCopy.readKeys(f, "fp", new HashMap<>(), now - Guide.BEHIND_MS, want);
        assertEquals(want, got.guide.keySet());
        Map<String, Guide.Schedule> whole = GuideCopy.read(f, "fp", new HashMap<>(), now - Guide.BEHIND_MS).guide;
        for (String k : want) {
            Map<String, Guide.Schedule> a = new HashMap<>(), b = new HashMap<>();
            a.put(k, whole.get(k));
            b.put(k, got.guide.get(k));
            XmltvScanTest.same(a, b);
        }
        assertEquals(huge.toString(), got.guide.get("x:999").desc[2]);
        assertEquals("https://img.invalid/same.jpg", got.guide.get("x:999").pic(0));
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** A copy cut short or spoiled reads as none (never a part of a guide, never a crash). */
    @Test public void aBrokenCopyReadsAsNone() throws Exception {
        long now = System.currentTimeMillis();
        GuideBench b = new GuideBench(0.005, now);
        Map<String, Guide.Schedule> g = guide(b);
        File f = new File(dir(), "broken.bin");
        GuideCopy.write(f, "fp", 1L, g, now);
        byte[] all = java.nio.file.Files.readAllBytes(f.toPath());
        java.nio.file.Files.write(f.toPath(), java.util.Arrays.copyOf(all, all.length / 2));
        assertNull(GuideCopy.read(f, "fp", b.since, now - Guide.BEHIND_MS));
        byte[] spoiled = all.clone();
        for (int i = all.length / 3; i < all.length / 3 + 64; i++) spoiled[i] = (byte) 0xff;
        java.nio.file.Files.write(f.toPath(), spoiled);
        GuideCopy.read(f, "fp", b.since, now - Guide.BEHIND_MS);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
