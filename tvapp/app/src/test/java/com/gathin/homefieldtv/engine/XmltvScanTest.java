package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * The guide read from its bytes (XmltvScan) gives what Android's pull parser gave (Guide.readPull): the same channel keys,
 * the same schedules shared the same way, the same times, titles, descriptions, pictures and kinds, on a made-up guide of
 * the family's kind and on the odd corners of XML (entities, CDATA, comments, line breaks, quotes, empty elements, other
 * encodings), whatever size pieces the bytes arrive in. Where the pull parser gave up on a broken guide (a stray '&amp;',
 * an unknown entity), the scan keeps what it had and reads on.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class XmltvScanTest {
    private static final long NOW = 1_796_760_000_000L; // 8 Dec 2026 20:00 UTC

    @Before public void inline() {
        Exec.inline = true;
    }

    @After public void after() {
        Exec.inline = false;
    }

    /** want and got the same guide: keys, schedules shared alike, and every programme's every field. */
    static void same(Map<String, Guide.Schedule> want, Map<String, Guide.Schedule> got) {
        assertEquals(new java.util.TreeSet<>(want.keySet()), new java.util.TreeSet<>(got.keySet()));
        Map<Guide.Schedule, Guide.Schedule> pair = new IdentityHashMap<>();
        for (Map.Entry<String, Guide.Schedule> e : want.entrySet()) {
            Guide.Schedule w = e.getValue(), g = got.get(e.getKey());
            Guide.Schedule had = pair.get(w);
            if (had != null) {
                assertSame("shared as before: " + e.getKey(), had, g);
                continue;
            }
            pair.put(w, g);
            String k = e.getKey();
            assertArrayEquals(k, w.start, g.start);
            assertArrayEquals(k, w.stop, g.stop);
            assertArrayEquals(k, w.title, g.title);
            assertArrayEquals(k, w.desc, g.desc);
            for (int i = 0; i < w.start.length; i++) {
                assertEquals(k + " pic " + i, w.pic(i), g.pic(i));
                assertEquals(k + " kind " + i, w.category(i), g.category(i));
            }
        }
    }

    private static Map<String, Guide.Schedule> scan(byte[] xml, Map<String, List<String>> ids, Map<String, List<String>> names,
                                                    Map<String, Long> since) throws IOException {
        return Guide.read(new ByteArrayInputStream(xml), copy(ids), copy(names), NOW, since);
    }

    private static Map<String, Guide.Schedule> pull(byte[] xml, Map<String, List<String>> ids, Map<String, List<String>> names,
                                                    Map<String, Long> since) throws IOException {
        return Guide.readPull(new ByteArrayInputStream(xml), copy(ids), copy(names), NOW, since);
    }

    /** The maps' lists copied (the readers add to the lists a name joins). */
    private static Map<String, List<String>> copy(Map<String, List<String>> m) {
        Map<String, List<String>> out = new HashMap<>();
        for (Map.Entry<String, List<String>> e : m.entrySet()) out.put(e.getKey(), new ArrayList<>(e.getValue()));
        return out;
    }

    /** Bytes handed over a few at a time (every refill and boundary in the scan's buffer tried). */
    private static final class Trickle extends FilterInputStream {
        private final Random r = new Random(7);

        Trickle(InputStream in) {
            super(in);
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            return super.read(b, off, Math.min(len, 1 + r.nextInt(9)));
        }
    }

    @Test public void theBenchGuideReadsAsThePullParserReadIt() throws Exception {
        long now = NOW;
        GuideBench bench = new GuideBench(0.02, now);
        File f = bench.write(new File(RuntimeEnvironment.getApplication().getCacheDir(), "scan-bench.xml.gz"));
        try {
            Map<String, Guide.Schedule> want, got, trickled;
            try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(f)))) {
                want = Guide.readPull(in, copy(bench.byId), copy(bench.byName), now, bench.since);
            }
            try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(f)))) {
                got = Guide.read(in, copy(bench.byId), copy(bench.byName), now, bench.since);
            }
            try (InputStream in = new Trickle(new GZIPInputStream(new BufferedInputStream(new FileInputStream(f))))) {
                trickled = Guide.read(in, copy(bench.byId), copy(bench.byName), now, bench.since);
            }
            assertTrue("a guide to compare: " + want.size(), want.size() > bench.keys / 2);
            same(want, got);
            same(want, trickled);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** One programme for guide channel "a" (key k:a) around NOW, its inside as given. */
    private static String prog(String attrs, String inside) {
        return "<programme start=\"" + GuideBench.time(NOW - 600_000L) + "\" stop=\"" + GuideBench.time(NOW + 1800_000L)
                + "\" channel=\"a\"" + attrs + ">" + inside + "</programme>";
    }

    private static Map<String, List<String>> ids(String... idKey) {
        Map<String, List<String>> m = new HashMap<>();
        for (int i = 0; i < idKey.length; i += 2) m.computeIfAbsent(idKey[i], x -> new ArrayList<>()).add(idKey[i + 1]);
        return m;
    }

    @Test public void theOddCornersOfXmlReadTheSame() throws Exception {
        Map<String, List<String>> ids = ids("a", "k:a", "b", "k:b", "mixed.id", "k:m");
        Map<String, List<String>> names = new HashMap<>();
        names.computeIfAbsent(Names.key("Named Channel HD"), x -> new ArrayList<>()).add("k:n");
        String t0 = GuideBench.time(NOW - 600_000L), t1 = GuideBench.time(NOW + 1800_000L), t2 = GuideBench.time(NOW + 3600_000L);
        String[] docs = {
                // Entities, CDATA, comments, processing instructions, line breaks, whitespace.
                "<tv>" + prog("", "<title>Tom &amp; Jerry&#8217;s &lt;Big&gt; &quot;Day&quot; &apos;Out&apos;</title>"
                        + "<desc>One<!-- not this -->Two <![CDATA[<raw> & stuff]]>\r\nThree\rFour\n\n  Five</desc>") + "</tv>",
                "<tv>" + prog("", "<title>  <![CDATA[ Spaced ]]>  </title><desc></desc><desc>  Second   desc  </desc>") + "</tv>",
                "<tv>" + prog("", "<title/><title>Second title</title><desc/>") + "</tv>",
                "<tv>" + prog("", "<title>&#x1F600; smile &#169; &#65;</title><category>News</category><category> Sports </category>") + "</tv>",
                // Attributes: single quotes, spaces around '=', a quoted '>', line breaks and tabs, entities, other order.
                "<tv><programme channel = 'A' stop='" + t1 + "'\n start=\"" + t0 + "\" note=\"a>b\"><title a='x>y'>Quoted</title>"
                        + "<icon src=' https://img.invalid/a b.jpg '/></programme></tv>",
                "<tv><programme start=\"" + t0 + "\" stop=\"" + t1 + "\" channel=\"mixed&#46;ID\"><title>Entity id</title></programme></tv>",
                "<tv><programme start=\"" + t0 + "\"\tstop=\"" + t1 + "\"\r\nchannel=\"a\"><title>Tabs</title><icon src=\"http://img.invalid/x\ry.jpg\"/></programme></tv>",
                // Times: without seconds, without an offset, other offsets, spaces, out of range, garbage.
                "<tv><programme start=\"" + t0.substring(0, 12) + " +0000\" stop=\"" + t1.substring(0, 14) + "\" channel=\"a\"><title>Short times</title></programme>"
                        + "<programme start=\" " + GuideBench.time(NOW + 1800_000L).substring(0, 14) + " +0100 \" stop=\"" + t2.substring(0, 14) + "  -0030\" channel=\"a\"><title>Offsets</title></programme>"
                        + "<programme start=\"nonsense\" stop=\"" + t1 + "\" channel=\"a\"><title>Bad</title></programme>"
                        + "<programme start=\"20261208196000 +0000\" stop=\"" + t1 + "\" channel=\"a\"><title>Rolled</title></programme></tv>",
                // Pictures: icon, images of each kind, empty ones, relative and other schemes.
                "<tv>" + prog("", "<title>Pics</title><icon src=\"\"/><icon src=\"//img.invalid/p/1.jpg\"/>"
                        + "<image type=\"poster\">https://img.invalid/poster.jpg</image><image type=\"backdrop\" orient=\"L\">"
                        + " https://img.invalid/back.jpg </image><image>ftp://img.invalid/no.jpg</image><image/>") + "</tv>",
                // Channels matched by name, an empty programme, programmes out of order, nested elements read past.
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><!-- made <up> --><tv><channel id=\"N1\"><display-name lang=\"en\">Named Channel HD</display-name>"
                        + "<display-name>Other</display-name><icon src=\"https://logo.invalid/n.png\"/></channel><channel id=\"x\"/>"
                        + "<programme start=\"" + t1 + "\" stop=\"" + t2 + "\" channel=\"n1\"><title>Later</title></programme>"
                        + "<programme start=\"" + t0 + "\" stop=\"" + t1 + "\" channel=\"N1\"><title>Sooner</title><credits><actor role=\"x\">A</actor>"
                        + "<title>not the title</title></credits></programme><programme start=\"" + t0 + "\" stop=\"" + t1 + "\" channel=\"b\"/></tv>",
                // A UTF-8 byte order mark, characters past ASCII, a DTD outside.
                "\uFEFF<?xml version='1.0' encoding='utf-8'?>\n<!DOCTYPE tv SYSTEM \"xmltv.dtd\">\n<tv>" + prog("", "<title>Café Münster – 東京</title>"
                        + "<desc>Crème brûlée &nbsp; and more</desc>") + "</tv>",
                // Not the playlist's channel, outside the window, whole elements in between.
                "<tv><programme start=\"" + t0 + "\" stop=\"" + t1 + "\" channel=\"zz\"><title>Not ours</title></programme>"
                        + "<programme start=\"20201208190000 +0000\" stop=\"20201208200000 +0000\" channel=\"a\"><title>Old</title></programme>"
                        + "<other><programme start=\"" + t0 + "\" stop=\"" + t1 + "\" channel=\"b\"><title>Inside other</title></programme></other></tv>",
        };
        for (String d : docs) {
            byte[] xml = d.getBytes(StandardCharsets.UTF_8);
            Map<String, Guide.Schedule> want = pull(xml, ids, names, Collections.emptyMap());
            same(want, scan(xml, ids, names, Collections.emptyMap()));
            same(want, Guide.read(new Trickle(new ByteArrayInputStream(xml)), copy(ids), copy(names), NOW, Collections.emptyMap()));
            assertTrue(d, !want.isEmpty());
        }
    }

    @Test public void otherEncodingsReadTheSame() throws Exception {
        Map<String, List<String>> ids = ids("a", "k:a");
        String body = "<tv>" + prog("", "<title>Café Noël</title><desc>Ça va très bien – merci</desc>") + "</tv>";
        // ISO-8859-1 and windows-1252, read here; UTF-16, handed to the pull parser.
        for (String enc : new String[]{"ISO-8859-1", "windows-1252", "UTF-16"}) {
            byte[] xml = ("<?xml version=\"1.0\" encoding=\"" + enc + "\"?>" + body).getBytes(java.nio.charset.Charset.forName(enc));
            Map<String, Guide.Schedule> want = pull(xml, ids, new HashMap<>(), Collections.emptyMap());
            assertEquals(enc, "Café Noël", want.get("k:a").title[0]);
            same(want, scan(xml, ids, new HashMap<>(), Collections.emptyMap()));
        }
        // A DTD of its own: read by the pull parser, its entity known.
        byte[] own = ("<?xml version=\"1.0\"?><!DOCTYPE tv [<!ENTITY show \"Own Entity\">]><tv>" + prog("", "<title>&show;</title>") + "</tv>")
                .getBytes(StandardCharsets.UTF_8);
        Map<String, Guide.Schedule> want = pull(own, ids, new HashMap<>(), Collections.emptyMap());
        same(want, scan(own, ids, new HashMap<>(), Collections.emptyMap()));
    }

    @Test public void aBrokenGuideIsReadOnWhereThePullParserStopped() throws Exception {
        Map<String, List<String>> ids = ids("a", "k:a");
        String later = "<programme start=\"" + GuideBench.time(NOW + 1800_000L) + "\" stop=\"" + GuideBench.time(NOW + 3600_000L)
                + "\" channel=\"a\"><title>After it</title></programme>";
        byte[] stray = ("<tv>" + prog("", "<title>Tom & Jerry</title>") + later + "</tv>").getBytes(StandardCharsets.UTF_8);
        assertTrue("the pull parser stops at a stray &", pull(stray, ids, new HashMap<>(), Collections.emptyMap()).isEmpty());
        Guide.Schedule s = scan(stray, ids, new HashMap<>(), Collections.emptyMap()).get("k:a");
        assertEquals("Tom & Jerry", s.title[0]);
        assertEquals("After it", s.title[1]);
        byte[] unknown = ("<tv>" + prog("", "<title>A&nbsp;B</title>") + later + "</tv>").getBytes(StandardCharsets.UTF_8);
        s = scan(unknown, ids, new HashMap<>(), Collections.emptyMap()).get("k:a");
        assertEquals("A&nbsp;B", s.title[0]);
        assertEquals(2, s.start.length);
        // Cut short: what was read whole kept.
        byte[] cut = ("<tv>" + prog("", "<title>Whole</title>") + later.substring(0, later.length() - 20)).getBytes(StandardCharsets.UTF_8);
        same(pull(cut, ids, new HashMap<>(), Collections.emptyMap()), scan(cut, ids, new HashMap<>(), Collections.emptyMap()));
    }

    @Test public void aLongElementGrowsTheBuffer() throws Exception {
        Map<String, List<String>> ids = ids("a", "k:a");
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 30_000; i++) huge.append("word").append(i % 10).append(' ');
        byte[] xml = ("<tv>" + prog("", "<title>Huge</title><desc>" + huge + "</desc><category>Movie</category>") + "</tv>")
                .getBytes(StandardCharsets.UTF_8);
        assertTrue(xml.length > 128 * 1024);
        Map<String, Guide.Schedule> want = pull(xml, ids, new HashMap<>(), Collections.emptyMap());
        same(want, scan(xml, ids, new HashMap<>(), Collections.emptyMap()));
        assertTrue(want.get("k:a").desc[0].endsWith("…"));
    }

    @Test public void timesFromTheBytesAreGuideTimes() {
        String[] fixed = {"20261104193000 +0000", "20261104193000", "202611041930", "202611041930 +0100", "20261104193000  -0530",
                "20261104193000 +0000 extra", "20261104193000+0000", "2026110419300 +0000", "20260231000000", "20261304193000",
                "15991231235959", "20261104246000", "+0261104193000", "2026 104193000", "20261104193000 +", "20261104193000 +00",
                "20261104193000 -1x00", "000000000000", "99991231235959 -2359", "20261104193000 0100", "20261104193000 ++100"};
        for (String s : fixed) check(s);
        Random r = new Random(11);
        String alphabet = "0123456789 +-";
        for (int i = 0; i < 200_000; i++) {
            StringBuilder b = new StringBuilder();
            if (r.nextBoolean()) {
                b.append(String.format(Locale.ROOT, "%04d%02d%02d%02d%02d", 1590 + r.nextInt(500), r.nextInt(14), r.nextInt(33), r.nextInt(26), r.nextInt(62)));
                if (r.nextBoolean()) b.append(String.format(Locale.ROOT, "%02d", r.nextInt(62)));
                if (r.nextBoolean()) b.append(r.nextBoolean() ? " " : "  ").append(r.nextBoolean() ? '+' : '-')
                        .append(String.format(Locale.ROOT, "%04d", r.nextInt(2500)));
            }
            int extra = r.nextInt(4);
            for (int k = 0; k < extra; k++) b.insert(r.nextInt(b.length() + 1), alphabet.charAt(r.nextInt(alphabet.length())));
            check(b.toString());
        }
    }

    private static void check(String s) {
        byte[] b = s.getBytes(StandardCharsets.US_ASCII);
        int i = 0, e = b.length;
        while (i < e && b[i] <= ' ') i++;
        while (e > i && b[e - 1] <= ' ') e--;
        long fast = XmltvScan.timeOf(b, i, e);
        if (fast != Long.MIN_VALUE) assertEquals(s, Guide.time(s), fast);
    }
}
