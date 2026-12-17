package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * The guide's data path timed at the family's size (GuideBench): the XMLTV read from its spool as a refresh reads it, its
 * disk copy written, and the copy read back as a start reads it (the channels watched first, then the rest, and a channel
 * a screen asks for meanwhile), each with its time, what it allocated and what it left held. The ordinary run is a tenth
 * of the size; GUIDE_BENCH=1 in the environment runs it whole (some 250 MB of XML) and prints the table.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class GuideSpeedTest {
    private final Map<String, String> table = new LinkedHashMap<>();

    @After public void after() {
        Exec.inline = false;
        StringBuilder b = new StringBuilder("\nGUIDE DATA PATH (JVM; time ms, allocated MB, held MB)\n");
        for (Map.Entry<String, String> e : table.entrySet()) b.append(String.format(Locale.ROOT, "  %-58s %s%n", e.getKey(), e.getValue()));
        System.out.println(b);
    }

    static boolean whole() {
        return "1".equals(System.getenv("GUIDE_BENCH"));
    }

    /** What one step took: its time, the bytes it allocated on this thread, and the heap it left held. */
    static final class Took {
        double ms, allocatedMb, heldMb;

        @Override public String toString() {
            return String.format(Locale.ROOT, "%9.0f ms %9.1f MB alloc %7.1f MB held", ms, allocatedMb, heldMb);
        }
    }

    /** The bytes this thread has allocated (the JVM's own count, reached by reflection: the tests build against android.jar). */
    static long allocated() {
        try {
            Object bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            java.lang.reflect.Method m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getCurrentThreadAllocatedBytes");
            return (Long) m.invoke(bean);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    interface Step<T> {
        T run() throws Exception;
    }

    /** step run once (after one warm-up run when warm), timed; held: what its answer keeps in the heap. */
    static <T> T measure(Map<String, String> table, String what, boolean warm, Step<T> step) throws Exception {
        if (warm) step.run();
        Object[] keep = new Object[1];
        long base = MemoryDietTest.used();
        long a = allocated(), t = System.nanoTime();
        T out = step.run();
        Took took = new Took();
        took.ms = (System.nanoTime() - t) / 1e6;
        took.allocatedMb = (allocated() - a) / 1048576.0;
        keep[0] = out;
        took.heldMb = (MemoryDietTest.used() - base) / 1048576.0;
        table.put(what, took.toString());
        return out;
    }

    /** The spool read as a refresh reads it (Fetch.Spool.open), by the byte scan or (pull) by the pull parser as before. */
    static Map<String, Guide.Schedule> parse(File spool, GuideBench b, boolean pull) throws Exception {
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(spool), 64 * 1024), 64 * 1024)) {
            return pull ? Guide.readPull(in, b.byId, b.byName, b.now, b.since) : Guide.read(in, b.byId, b.byName, b.now, b.since);
        }
    }

    /** The spool only inflated (what any reader of it costs at least). */
    static long inflate(File spool) throws Exception {
        long n = 0;
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(spool), 64 * 1024), 64 * 1024)) {
            for (int r; (r = in.read(buf)) >= 0; ) n += r;
        }
        return n;
    }

    @Test public void theGuidesDataPathAtTheFamilysSize() throws Exception {
        Exec.inline = true;
        long now = System.currentTimeMillis();
        GuideBench b = new GuideBench(whole() ? 1.0 : 0.1, now);
        File dir = RuntimeEnvironment.getApplication().getCacheDir();
        File spool = b.write(new File(dir, "bench-guide.xml.gz"));
        table.put("guide (XML MB / programmes / guide channels / keys)", String.format(Locale.ROOT, "%.0f MB / %d / %d / %d",
                b.xmlBytes / 1048576.0, b.programmes, b.guideChannels, b.keys));
        try {
            measure(table, "refresh: the spool only inflated", !whole(), () -> inflate(spool));
            Map<String, Guide.Schedule> before = measure(table, "refresh: XMLTV parsed, pull parser (before)", !whole(), () -> parse(spool, b, true));
            long[] was = size(before);
            before = null;
            Map<String, Guide.Schedule> g = measure(table, "refresh: XMLTV parsed, byte scan (Guide.read)", !whole(), () -> parse(spool, b, false));
            long[] size = size(g);
            assertEquals("the same programmes either way", was[1], size[1]);
            table.put("  kept (keys / schedules / programmes)", g.size() + " / " + size[0] + " / " + size[1]);
            assertTrue(g.size() > b.keys / 2);

            File copy = new File(dir, "bench-guide.bin");
            Set<String> first = new HashSet<>();
            List<String> keys = new ArrayList<>(g.keySet());
            Collections.sort(keys);
            for (int i = 0; i < keys.size(); i += Math.max(1, keys.size() / 400)) first.add(keys.get(i));
            measure(table, "copy written (GuideCopy.write)", false, () -> {
                GuideCopy.write(copy, "fp", now, g, now, first);
                return null;
            });
            table.put("  copy size (MB)", String.format(Locale.ROOT, "%.1f", copy.length() / 1048576.0));
            long behind = now - Guide.BEHIND_MS;
            GuideCopy.Got head = measure(table, "start: first part read (readFirst)", true,
                    () -> GuideCopy.readFirst(copy, "fp", b.since, behind));
            assertNotNull(head);
            int[] parts = {0};
            Map<String, Guide.Schedule> rest = new java.util.HashMap<>();
            // Warmed once, then timed into an empty map.
            GuideCopy.readRest(copy, "fp", b.since, behind, Library.GUIDE_CHUNK, p -> true);
            measure(table, "start: the rest read (readRest, in chunks)", false, () -> {
                GuideCopy.readRest(copy, "fp", b.since, behind, Library.GUIDE_CHUNK, p -> {
                    parts[0]++;
                    rest.putAll(p);
                    return true;
                });
                return rest;
            });
            table.put("  parts", String.valueOf(parts[0]));
            assertEquals(g.size(), head.guide.size() + rest.size());
            Set<String> late = new HashSet<>();
            for (int i = keys.size() - 1; i >= 0 && late.size() < 20; i -= 7) if (!first.contains(keys.get(i))) late.add(keys.get(i));
            measure(table, "start: 20 channels a screen asks for (readKeys)", true,
                    () -> GuideCopy.readKeys(copy, "fp", b.since, behind, late));
            GuideCopy.Got all = measure(table, "copy read whole (read)", true, () -> GuideCopy.read(copy, "fp", b.since, behind));
            assertEquals(g.size(), all.guide.size());
            assertEquals(size[1], size(all.guide)[1]);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            spool.delete();
        }
    }

    /** {schedules held once, programmes in them}. */
    static long[] size(Map<String, Guide.Schedule> g) {
        Map<Guide.Schedule, Boolean> seen = new IdentityHashMap<>();
        long n = 0;
        for (Guide.Schedule s : g.values()) if (seen.put(s, Boolean.TRUE) == null) n += s.start.length;
        return new long[]{seen.size(), n};
    }
}
