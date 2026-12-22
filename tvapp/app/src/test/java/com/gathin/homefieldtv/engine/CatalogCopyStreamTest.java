package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * A playlist's catalogue copy (CatalogCopy) made straight from its text a row at a time, as the lean store's build makes
 * it after a refresh: byte for byte the copy made from the file read whole, for a file in the provider's order, one with
 * its films and series mixed, an M3U's (its series' episodes left in the file), and the rows that make nothing. The
 * memory it saves is measured by UpdatePeakTest. Every name is invented, every address .invalid.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CatalogCopyStreamTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    private static final long STAMP = 77L;

    private File text(String name, List<String> rows) throws Exception {
        File f = tmp.newFile(name);
        try (Writer w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            for (String r : rows) w.write(r + "\n");
        }
        return f;
    }

    /** The copy made from the file read whole (as before), then made a row at a time: their bytes. */
    private byte[][] both(File f, String source) throws Exception {
        File copy = CatalogCopy.of(f);
        CatalogCopy.write(Catalog.read(f, source, null), f, STAMP);
        assertTrue(copy.exists());
        byte[] whole = Files.readAllBytes(copy.toPath());
        assertTrue(copy.delete());
        CatalogCopy.write(f, source, STAMP);
        assertTrue(copy.exists());
        assertFalse("no part left behind", new File(copy.getPath() + ".part").exists());
        return new byte[][]{whole, Files.readAllBytes(copy.toPath())};
    }

    /** What going through the copy gives: each title's key, name, category and row, the categories and the spans. */
    private static List<String> seen(File f, String source) throws Exception {
        List<String> out = new ArrayList<>();
        assertTrue(CatalogCopy.each(f, source, STAMP, new TitleStore.Sink() {
            @Override public void categories(String s, java.util.Map<String, String> filmCats, java.util.Map<String, String> seriesCats) {
                out.add("cats " + filmCats + " " + seriesCats);
            }

            @Override public void title(Catalog.Title t, String search) {
                out.add((t.series ? "s " : "m ") + t.key + " | " + t.name + " | " + t.category + " | " + t.row + " | " + search);
            }

            @Override public void span(String s, String seriesId, long from, long to) {
                out.add("span " + seriesId + " " + from + "-" + to);
            }
        }));
        return out;
    }

    @Test public void aFileInTheProvidersOrderMakesTheSameCopy() throws Exception {
        List<String> rows = new ArrayList<>();
        rows.add("v1\txtream\t1766400000000");
        rows.addAll(BigVod.rows());
        File f = text("ordered.tsv", rows);
        byte[][] b = both(f, "p0");
        assertArrayEquals(b[0], b[1]);
        List<String> got = seen(f, "p0");
        // The categories, every film, every series.
        assertEquals(1 + BigVod.FILMS + BigVod.SERIES, got.size());
        assertTrue(got.get(1), got.get(1).startsWith("m p0|m|1 | "));
        assertTrue(got.get(BigVod.FILMS + 1), got.get(BigVod.FILMS + 1).startsWith("s p0|s|1 | "));
    }

    @Test public void filmsAndSeriesMixedMakeTheSameCopy() throws Exception {
        // As the family's file is made up for the size tests: a series every few rows, among the films.
        File f = tmp.newFile("mixed.tsv");
        TheFamilysSizeTest.writeCatalogue(f, 1_766_400_000_000L, 6_000);
        byte[][] b = both(f, "p1");
        assertArrayEquals(b[0], b[1]);
        List<String> got = seen(f, "p1");
        assertEquals(1 + 6_000, got.size());
        // Films first, then series, as the copy has them, whatever their order in the text.
        boolean series = false;
        for (String s : got.subList(1, got.size())) {
            if (s.startsWith("s ")) series = true;
            else assertFalse("a film after a series in the copy", series);
        }
        assertTrue(series);
    }

    @Test public void anM3usEpisodesStayInTheFileAndTheOddRowsMakeNothing() throws Exception {
        List<String> rows = new ArrayList<>();
        rows.add("v1\tm3u\t1766400000000");
        rows.add("c\tm\t1\tFilms");
        rows.add("c\ts\t1\tDrama");
        rows.add("m\tf1\tHarbour Lights (2019)\t1\thttp://images.provider.invalid/h.jpg\t7.1\t1766000000000\tmkv\t2019\thttp://provider.invalid/movie/harbour.mkv\t\t");
        // Too few columns for a film (eleven), a row with no tab where it should be, an unknown kind, an empty line.
        rows.add("m\tf2\tShort Row\t1\t\t\t0\tmkv\t2001\t\t");
        rows.add("mm\tf3\tNot A Row\t1\t\t\t0\tmkv\t2001\t\t\t");
        rows.add("x\twhat\tis\tthis");
        rows.add("");
        rows.add("m\tf4\tQuiet Orchard (2021) 4K\t9\t\t6.0\t1766100000000\tmp4\t2021\t\t\t");
        rows.add("s\tt1\tThe Long Tide\t1\thttp://images.provider.invalid/t.jpg\t8.0\t1766200000000\t2020\tA made-up story.\t");
        // Too few for a series (nine).
        rows.add("s\tt2\tShort Series\t1\t\t\t0\t2001\t");
        rows.add("s\tt3\tCopper County\t1\t\t7.5\t1766300000000\t2018\t\thttp://images.provider.invalid/c.jpg");
        for (int e = 1; e <= 4; e++) rows.add("e\tt1\t1\t" + e + "\tEpisode " + e + "\tmkv\thttp://provider.invalid/series/tide/1/" + e + ".mkv\t\t");
        for (int e = 1; e <= 3; e++) rows.add("e\tt3\t2\t" + e + "\tEpisode " + e + "\tmkv\thttp://provider.invalid/series/county/2/" + e + ".mkv\t\t");
        // A category told of after its titles: a title is of the categories read before it, as the whole read has it.
        rows.add("c\tm\t9\tLate Films");
        rows.add("m\tf5\tPaper Signal (1999)\t9\t\t5.5\t1766150000000\tmkv\t1999\t\t\t");
        File f = text("m3u.tsv", rows);
        byte[][] b = both(f, "p2");
        assertArrayEquals(b[0], b[1]);
        List<String> got = seen(f, "p2");
        int films = 0, series = 0, spans = 0;
        for (String s : got) {
            if (s.startsWith("m ")) films++;
            else if (s.startsWith("s ")) series++;
            else if (s.startsWith("span ")) spans++;
        }
        assertEquals(got.toString(), 3, films);
        assertEquals(got.toString(), 2, series);
        assertEquals(got.toString(), 2, spans);
        // f4's category 9 came after it: none; f5's came before it.
        assertTrue(got.toString(), got.stream().anyMatch(s -> s.startsWith("m p2|m|f4 | ") && s.contains(" |  | ")));
        assertTrue(got.toString(), got.stream().anyMatch(s -> s.startsWith("m p2|m|f5 | ") && s.contains(" | Late Films | ")));
    }

    @Test public void aFileThatIsNotACatalogueMakesAnEmptyCopyEitherWay() throws Exception {
        List<String> rows = new ArrayList<>();
        rows.add("something else");
        rows.add("m\tf1\tHarbour Lights (2019)\t1\t\t7.1\t0\tmkv\t2019\t\t\t");
        File f = text("other.tsv", rows);
        byte[][] b = both(f, "p3");
        assertArrayEquals(b[0], b[1]);
        assertEquals(1, seen(f, "p3").size());
        File none = text("empty.tsv", new ArrayList<>());
        byte[][] e = both(none, "p4");
        assertArrayEquals(e[0], e[1]);
    }

    @Test public void aRowsColumnsAreCountedAsSplitCountsThem() {
        String[] lines = {"", "m", "m\t", "m\ta", "m\ta\t", "m\t\t\t\t\t\t\t\t\t\t\t", "m\ta\tb\tc\td\te\tf\tg\th\ti\tj", "m\ta\tb\tc\td\te\tf\tg\th\ti\tj\tk",
                "s\t1\t2\t3\t4\t5\t6\t7\t8", "s\t1\t2\t3\t4\t5\t6\t7\t8\t", "\t\t\t\t\t\t\t\t\t\t\t\t\t\t"};
        for (String line : lines) {
            for (int n = 1; n <= 14; n++) {
                assertEquals("'" + line.replace('\t', '>') + "' " + n, line.split("\t", -1).length >= n, CatalogCopy.columns(line, n));
            }
        }
    }
}
