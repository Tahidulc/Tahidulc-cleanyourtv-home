package com.gathin.tvhome;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The theme's config.json read once and kept until it changes (JsonFile, behind Config.themeFlag and its kin). */
public class JsonFileTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Before public void fresh() {
        JsonFile.forget();
    }

    /** A theme like a family's: a few hundred switches and lists, some 15 KB. */
    private static String bigTheme(String marker) {
        StringBuilder s = new StringBuilder("{\"launcher\":\"v2\",\"lite_home\":true,\"marker\":\"").append(marker).append('"');
        for (int i = 0; i < 300; i++) s.append(",\"switch_").append(i).append("\":").append(i % 2 == 0);
        s.append(",\"guide_channels\":[");
        for (int i = 0; i < 120; i++) s.append(i == 0 ? "" : ",").append("\"Channel number ").append(i).append("|http://x/").append(i).append('"');
        return s.append("]}").toString();
    }

    private static File write(File f, String text, long modified) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        assertTrue(f.setLastModified(modified));
        return f;
    }

    @Test public void manyLookupsParseTheFileOnce() throws IOException {
        File f = write(tmp.newFile("config.json"), bigTheme("a"), System.currentTimeMillis() - 60_000L);
        long before = JsonFile.parses();
        JSONObject first = JsonFile.read(f, 0, null);
        for (int i = 1; i < 500; i++) {
            // 500 lookups over ten minutes: the file looked at again each second, parsed only the once.
            JSONObject again = JsonFile.read(f, i * 1_200L, null);
            assertSame(first, again);
            assertTrue(again.optBoolean("lite_home", false));
        }
        assertEquals(1, JsonFile.parses() - before);
    }

    @Test public void aChangedFileIsReadAgainOnceTheLookIsDue() throws IOException {
        long old = System.currentTimeMillis() - 60_000L;
        File f = write(tmp.newFile("config.json"), bigTheme("a"), old);
        assertEquals("a", JsonFile.read(f, 0, null).optString("marker"));
        write(f, bigTheme("bb"), old + 5_000L);
        // Within a second of the last look the storage is not asked again.
        assertEquals("a", JsonFile.read(f, JsonFile.RECHECK_MS - 1, null).optString("marker"));
        assertEquals("bb", JsonFile.read(f, JsonFile.RECHECK_MS, null).optString("marker"));
    }

    @Test public void aFileJustWrittenIsReadAgainEachTime() throws IOException {
        // Two writes in one second can leave the same time and length: a young file is not trusted to be the same.
        File f = write(tmp.newFile("config.json"), "{\"k\":1}", System.currentTimeMillis());
        assertEquals(1, JsonFile.read(f, 0, null).optInt("k"));
        write(f, "{\"k\":2}", f.lastModified());
        assertEquals(2, JsonFile.read(f, 1, null).optInt("k"));
    }

    @Test public void missingTooBigOrBrokenGiveNullAndSaySo() throws IOException {
        List<String> said = new ArrayList<>();
        File missing = new File(tmp.getRoot(), "none.json");
        assertNull(JsonFile.read(missing, 0, (f, why) -> said.add(why)));
        assertTrue("a missing file is no problem", said.isEmpty());
        StringBuilder big = new StringBuilder("{\"x\":\"");
        while (big.length() <= JsonFile.MAX_BYTES) big.append("0123456789");
        File huge = write(tmp.newFile("huge.json"), big.append("\"}").toString(), System.currentTimeMillis() - 60_000L);
        assertNull(JsonFile.read(huge, 0, (f, why) -> said.add(why)));
        File broken = write(tmp.newFile("broken.json"), "{not json", System.currentTimeMillis() - 60_000L);
        assertNull(JsonFile.read(broken, 0, (f, why) -> said.add(why)));
        assertEquals(2, said.size());
        // Written later, the missing one is read once it is looked at again.
        write(missing, "{\"k\":3}", System.currentTimeMillis() - 60_000L);
        assertEquals(3, JsonFile.read(missing, JsonFile.RECHECK_MS, null).optInt("k"));
    }

    @Test public void aKeptLookupCostsAFractionOfAParse() throws IOException {
        File f = write(tmp.newFile("config.json"), bigTheme("a"), System.currentTimeMillis() - 60_000L);
        int n = 300;
        // As before: the whole file read and parsed for each switch.
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            JsonFile.forget();
            assertTrue(JsonFile.read(f, 0, null).optBoolean("lite_home"));
        }
        long parsed = System.nanoTime() - t0;
        JsonFile.forget();
        t0 = System.nanoTime();
        for (int i = 0; i < n; i++) assertTrue(JsonFile.read(f, i, null).optBoolean("lite_home"));
        long kept = System.nanoTime() - t0;
        System.out.printf("JsonFile: %d lookups of a %d-byte theme: %.2f ms parsing each time, %.3f ms kept%n",
                n, f.length(), parsed / 1e6, kept / 1e6);
        assertFalse("kept lookups at least five times quicker", kept * 5 > parsed);
    }
}
