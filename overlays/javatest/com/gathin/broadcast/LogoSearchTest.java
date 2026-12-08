package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Search the web for a channel's logo (LogoSearch), shared by Homefield TV and the phone: the name made plain, Wikimedia
 * Commons' answer read, the packs' files searched a line at a time, the sources ranked and each address once. Small
 * made-up answers and invented channels; nothing is fetched.
 */
public class LogoSearchTest {
    /** A made-up Commons answer (formatversion=2), as its API gives it: each page after its imageinfo, out of order. */
    private static final String COMMONS = "{\"batchcomplete\":true,\"continue\":{\"gsroffset\":4,\"continue\":\"gsroffset||\"},"
            + "\"query\":{\"pages\":["
            + "{\"pageid\":3,\"ns\":6,\"title\":\"File:Kestrel One (2009).jpg\",\"index\":3,\"imageinfo\":[{\"size\":9,\"width\":800,"
            + "\"height\":600,\"thumburl\":\"https://thumb.wikimedia.org/k/400px-Kestrel_One_(2009).jpg?utm_source=commons\","
            + "\"thumbwidth\":400,\"thumbheight\":300,\"url\":\"https://upload.wikimedia.org/k/Kestrel_One_(2009).jpg\",\"mime\":\"image/jpeg\"}]},"
            + "{\"pageid\":1,\"ns\":6,\"title\":\"File:Kestrel One logo.svg\",\"index\":1,\"imageinfo\":[{\"size\":5,\"width\":300,"
            + "\"height\":120,\"thumburl\":\"https://thumb.wikimedia.org/k/400px-Kestrel_One_logo.svg.png?utm_source=commons\","
            + "\"thumbwidth\":400,\"thumbheight\":160,\"responsiveUrls\":{\"2\":\"https://thumb.wikimedia.org/k/800px.png\"},"
            + "\"thumbattribs\":{\"src\":\"x\",\"width\":400,\"height\":160},"
            + "\"url\":\"https://upload.wikimedia.org/k/Kestrel_One_logo.svg\",\"mime\":\"image/svg+xml\"}]},"
            + "{\"pageid\":2,\"ns\":6,\"title\":\"File:Kestrel One idents.webm\",\"index\":2,\"imageinfo\":[{\"thumburl\":\"https://thumb.wikimedia.org/k/a.webm.jpg\","
            + "\"url\":\"https://upload.wikimedia.org/k/a.webm\",\"mime\":\"video/webm\"}]},"
            + "{\"pageid\":4,\"ns\":6,\"title\":\"File:Fogbell News.png\",\"index\":4,\"imageinfo\":[{\"width\":90,\"height\":40,"
            + "\"url\":\"https://upload.wikimedia.org/f/Fogbell_News.png\",\"mime\":\"image/png\"}]}"
            + "]}}";

    @Test public void aPlaylistsNameIsMadePlain() {
        assertEquals("Kestrel Sports 1", LogoSearch.clean("UK: Kestrel Sports 1 FHD"));
        assertEquals("Kestrel Sports 1", LogoSearch.clean("[UK] Kestrel Sports 1 UHD +1"));
        assertEquals("Fogbell News", LogoSearch.clean("|UK| Fogbell News 4K"));
        assertEquals("Harbour & Hill", LogoSearch.clean("Harbour & Hill HD (backup)"));
        assertEquals("Millbrook One", LogoSearch.clean("UK: Millbrook One +1"));
        // Never nothing: a name that is all tags stays as it was.
        assertEquals("HD", LogoSearch.clean("HD"));
    }

    @Test public void commonsAnswerIsReadInItsOrderPicturesOnly() {
        List<LogoPacks.Logo> l = LogoSearch.parseCommons(COMMONS);
        assertEquals(3, l.size());
        // The search's order (index), not the answer's; the video left out.
        assertEquals("Kestrel One logo", l.get(0).name);
        assertEquals("https://thumb.wikimedia.org/k/400px-Kestrel_One_logo.svg.png", l.get(0).url);
        assertEquals(400, l.get(0).width);
        assertEquals(160, l.get(0).height);
        assertEquals(LogoPacks.Pack.COMMONS, l.get(0).pack);
        assertEquals("Kestrel One (2009)", l.get(1).name);
        // No thumbnail: the file itself, its own size.
        assertEquals("https://upload.wikimedia.org/f/Fogbell_News.png", l.get(2).url);
        assertEquals(90, l.get(2).width);
        assertTrue(LogoSearch.parseCommons("not json").isEmpty());
        assertTrue(LogoSearch.parseCommons("{\"batchcomplete\":true}").isEmpty());
    }

    @Test public void commonsIsAskedForTheWordsAndLogoAtATilesWidth() {
        String u = LogoSearch.commonsUrl("Kestrel One");
        assertTrue(u, u.startsWith("https://commons.wikimedia.org/w/api.php?"));
        assertTrue(u, u.contains("gsrsearch=Kestrel+One+logo"));
        assertTrue(u, u.contains("gsrnamespace=6"));
        assertTrue(u, u.contains("iiurlwidth=" + LogoSearch.THUMB_WIDTH));
        assertFalse(u, u.contains("key"));
        assertFalse(LogoSearch.COMMONS_UA.contains("@"));
    }

    @Test public void theWholeNameFirstThenAPictureWorthMore() {
        List<LogoPacks.Logo> all = Arrays.asList(
                new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Kestrel One Kids", "uk", "https://e.invalid/kids.png", null, 512, 288),
                new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Kestrel One", "uk", "https://e.invalid/small.png", null, 60, 30),
                new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Kestrel One", "uk", "https://e.invalid/photo.jpg", null, 800, 450),
                new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Kestrel One", "uk", "https://e.invalid/wide.png", null, 512, 288));
        List<LogoPacks.Logo> r = LogoPacks.rank(all, LogoPacks.words("Kestrel One"), 10, new HashSet<>());
        assertEquals(4, r.size());
        assertEquals("https://e.invalid/wide.png", r.get(0).url);
        // A whole-name match before a part of one, however good the part's picture.
        assertEquals("Kestrel One", r.get(1).name);
        assertEquals("Kestrel One", r.get(2).name);
        assertEquals("Kestrel One Kids", r.get(3).name);
    }

    @Test public void theChannelsOtherNamesFindIt() {
        LogoPacks.Logo l = new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "KSN", "uk", "https://e.invalid/ksn.png",
                new String[]{"Kestrel Sports Network"}, 0, 0);
        assertTrue(LogoPacks.score(LogoPacks.words("Kestrel Sports Network"), l) > 0);
        assertEquals(0, LogoPacks.score(LogoPacks.words("Fogbell"), l));
    }

    @Test public void eachAddressOnceAcrossTheSources() {
        LogoSearch.Given g = (p, w) -> {
            if (p == LogoPacks.Pack.COMMONS) return LogoSearch.parseCommons(COMMONS);
            return Collections.singletonList(new LogoPacks.Logo(p, "Kestrel One", "uk",
                    p == LogoPacks.Pack.IPTV_ORG ? "https://thumb.wikimedia.org/k/400px-Kestrel_One_logo.svg.png" : "https://e.invalid/k1.png"));
        };
        LogoSearch.Result r = LogoSearch.run(new File("unused"), "Kestrel One", 12, g);
        assertEquals("", r.problem);
        assertFalse(r.offline);
        assertEquals(1, r.found.get(LogoPacks.Pack.TV_LOGOS).size());
        assertEquals(1, r.found.get(LogoPacks.Pack.IPTV_ORG).size());
        // Commons' SVG thumbnail was iptv-org's already: not twice. Its others: the named one, then the one it found.
        List<LogoPacks.Logo> c = r.found.get(LogoPacks.Pack.COMMONS);
        assertEquals(2, c.size());
        assertEquals("Kestrel One (2009)", c.get(0).name);
        assertEquals("Fogbell News", c.get(1).name);
        assertEquals(4, r.count());
    }

    @Test public void whatStoodInTheWayIsSaidQuietly() {
        LogoSearch.Result none = LogoSearch.run(new File("unused"), "Kestrel One", 12, (p, w) -> null);
        assertTrue(none.offline);
        assertTrue(none.empty());
        assertEquals(LogoSearch.OFFLINE, none.problem);
        assertTrue(LogoSearch.says(none, "Kestrel One").startsWith("Couldn't reach the internet"));
        LogoSearch.Result some = LogoSearch.run(new File("unused"), "Zzqx", 12,
                (p, w) -> p == LogoPacks.Pack.COMMONS ? null : new ArrayList<>());
        assertFalse(some.offline);
        assertTrue(some.problem.contains("Wikimedia Commons"));
        assertTrue(LogoSearch.says(some, "Zzqx").startsWith("No logos found for \"Zzqx\""));
    }

    @Test public void thePacksFilesAreSearchedALineAtATime() throws Exception {
        File dir = Files.createTempDirectory("logo-packs").toFile();
        try {
            List<LogoPacks.Logo> logos = new ArrayList<>();
            for (int i = 0; i < 500; i++) logos.add(new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Filler " + i, "xx", "https://e.invalid/" + i + ".png"));
            logos.add(new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "KSN", "uk", "https://e.invalid/ksn.png",
                    new String[]{"Kestrel Sports Network", "Kestrel Sport"}, 400, 225));
            logos.add(new LogoPacks.Logo(LogoPacks.Pack.IPTV_ORG, "Kestrel Sports Network 2", "uk", "https://e.invalid/ksn2.png"));
            File f = LogoPacks.file(dir, LogoPacks.Pack.IPTV_ORG);
            LogoPacks.write(dir, f, logos);
            List<LogoPacks.Logo> r = LogoPacks.searchFile(f, LogoPacks.Pack.IPTV_ORG, LogoPacks.words("UK: Kestrel Sports Network HD"), 5, new HashSet<>());
            assertEquals(2, r.size());
            assertEquals("KSN", r.get(0).name);
            assertEquals(400, r.get(0).width);
            assertEquals(Arrays.asList("Kestrel Sports Network", "Kestrel Sport"), Arrays.asList(r.get(0).alts));
            // A fresh file is not fetched again: the same file comes back, nothing asked of the web.
            assertEquals(f, LogoPacks.ready(dir, LogoPacks.Pack.IPTV_ORG));
            Map<LogoPacks.Pack, List<LogoPacks.Logo>> none = LogoSearch.run(dir, "", 5, null).found;
            assertTrue(none.get(LogoPacks.Pack.IPTV_ORG).isEmpty());
        } finally {
            for (File x : dir.listFiles()) assertTrue(x.delete());
            assertTrue(dir.delete());
        }
    }

    @Test public void aLineIsOnlyReadWhenItsNamesCanMatch() {
        List<String> want = LogoPacks.words("Kestrel One");
        assertTrue(LogoPacks.mayMatch("Kestrel One\tuk\thttps://e.invalid/x.png", want, "kestrelone"));
        assertTrue(LogoPacks.mayMatch("KestrelOne\tuk\thttps://e.invalid/x.png", Collections.singletonList("zzz"), "kestrelone"));
        assertTrue(LogoPacks.mayMatch("K1\tuk\thttps://e.invalid/x.png\tKestrel One|K-1\t0\t0", want, "kestrelone"));
        // The address is never what matched.
        assertFalse(LogoPacks.mayMatch("Fogbell\tuk\thttps://e.invalid/kestrel.png", want, "kestrelone"));
    }
}
