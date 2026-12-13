package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.RectF;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The line-ups' player photos (LineupPhotos, PlayerFaces): every player is asked for (both elevens, then both benches),
 * by his ids first (ESPN's, then FotMob's from FotMob's rows), then by his name (as given, without accents, the scores'
 * short name, his surname alone at his club), then his Wikipedia article; a miss is kept an hour at most; each photo is
 * cut to a head-and-shoulders tile at the size drawn; the line-ups show at once with a silhouette and a photo that comes
 * later is drawn on its player; a player asked for twice is fetched once. Made-up clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupPhotosTest {
    @Before public void fresh() {
        LineupPhotos.forget();
    }

    /** ESPN's headshots by id answering for some ids only, FotMob's for some; the name search and Wikipedia knowing some names. */
    private static final class Net implements PlayerFaces.Http {
        final List<String> noHeadshot = new ArrayList<>();
        final List<String> fotmob = new ArrayList<>();
        final Map<String, String> byName = new HashMap<>();
        final Map<String, String> wiki = new HashMap<>();
        final List<String> searched = new ArrayList<>(), asked = new ArrayList<>();

        @Override public String get(String url) throws IOException {
            asked.add(url);
            if (url.contains("wikipedia.org")) {
                String title = URLDecoder.decode(url.substring(url.lastIndexOf('/') + 1), "UTF-8").replace('_', ' ');
                String about = wiki.get(title);
                if (about == null) throw new IOException("HTTP 404");
                return "{\"title\":\"" + title + "\",\"description\":\"" + about + "\",\"thumbnail\":{\"source\":"
                        + "\"https://upload.example.org/thumb/" + title.hashCode() + ".jpg\"}}";
            }
            String q = URLDecoder.decode(url.substring(url.indexOf("?p=") + 3), "UTF-8");
            searched.add(q);
            String club = byName.get(q);
            if (club == null) return "{\"player\":null}";
            String[] cl = club.split("=");
            String who = cl.length > 1 ? cl[1] : q;
            return "{\"player\":[{\"strPlayer\":\"" + who + "\",\"strTeam\":\"" + cl[0] + "\",\"strSport\":\"Soccer\","
                    + "\"strCutout\":\"https://example.org/cutout/" + q.hashCode() + ".png\"}]}";
        }

        @Override public int status(String url) {
            asked.add(url);
            if (url.contains("fotmob")) {
                for (String id : fotmob) if (url.endsWith("/" + id + ".png")) return 200;
                return 404;
            }
            for (String id : noHeadshot) if (url.endsWith("/" + id + ".png")) return 404;
            return 200;
        }
    }

    private static final class Mem implements PlayerFaces.Store {
        final Map<String, String> m = new HashMap<>();

        @Override public String get(String key) {
            return m.get(key);
        }

        @Override public void put(String key, String value) {
            m.put(key, value);
        }
    }

    /** A source as the device's: PlayerFaces' whole order on the made-up network, a small picture for an address found. */
    private static LineupPhotos.Source source(Net net, Mem keep, AtomicInteger asked) {
        return new LineupPhotos.Source() {
            @Override public Bitmap photo(android.content.Context c, String name, String shortName, String club, String espnId, int px) {
                throw new AssertionError("asked without the player");
            }

            @Override public Bitmap photo(android.content.Context c, LineupsBar.Player p, int px) {
                asked.incrementAndGet();
                String url = PlayerFaces.resolve(net, keep, 1_000L, p.fullName.isEmpty() ? p.name : p.fullName, p.name, p.club,
                        p.espnId, p.fotmobId);
                return url.isEmpty() ? null : LineupsBarTest.solid(0xFFFF0000);
            }
        };
    }

    private static int withPhotos(LineupsBar.Data d) {
        int n = 0;
        for (LineupsBar.Player p : LineupPhotos.wanted(d)) if (p.photo != null) n++;
        return n;
    }

    private static String without(LineupsBar.Data d) {
        StringBuilder sb = new StringBuilder();
        for (LineupsBar.Player p : LineupPhotos.wanted(d)) if (p.photo == null) sb.append(p.fullName).append(' ');
        return sb.toString().trim();
    }

    private static LineupsBar.Player byId(LineupsBar.Data d, String id) {
        for (LineupsBar.Player p : LineupPhotos.wanted(d)) if (p.espnId.equals(id)) return p;
        throw new AssertionError(id);
    }

    private static LineupsBar.Player sub(LineupsBar.Data d, boolean home, int i) {
        return (home ? d.home : d.away).subs.get(i);
    }

    /** The made-up line-ups with players whose names differ from what the scores give: one accented, one short. */
    private static LineupsBar.Data named() {
        LineupsBar.Data d = LineupsBarTest.data();
        byId(d, "107").fullName = "Ádám Nakamura";
        byId(d, "204").name = "K. Haddad";
        return d;
    }

    @Test public void everyPlayerGetsAPhotoByIdByFotmobsIdByNameBySurnameAtHisClubOrFromWikipedia() {
        LineupsBar.Data d = named();
        // both elevens, then both benches
        assertEquals(32, LineupPhotos.wanted(d).size());
        assertEquals("100", LineupPhotos.wanted(d).get(0).espnId);
        assertEquals("Sub0", LineupPhotos.wanted(d).get(22).name);
        Net net = new Net();
        // no headshot by ESPN's id for six; of them one has FotMob's by its id (from FotMob's rows), one is found by his full
        // name, one by it without its accents, one by the short name the scores give him, one by his surname at his club;
        // the subs have no ids: one found on Wikipedia (an article about a footballer), the rest by name
        net.noHeadshot.addAll(Arrays.asList("103", "106", "107", "204", "209", "210"));
        net.fotmob.add("77106");
        net.byName.put("A. Moreau", "Northfield Rovers");
        net.byName.put("Adam Nakamura", "Northfield Rovers FC");
        net.byName.put("K. Haddad", "Marsh Vale");
        net.byName.put("Castell", "Marsh Vale=Abu Castell");
        for (int i = 0; i < 5; i++) net.byName.put("B. Sub" + i, "Northfield Rovers");
        net.wiki.put("C. Sub0 (footballer)", "Footballer (born 2001)");
        sub(d, false, 0).fullName = "C. Sub0";
        for (int i = 1; i < 5; i++) net.byName.put("C. Sub" + i, "Marsh Vale");
        for (int i = 1; i < 5; i++) sub(d, false, i).fullName = "C. Sub" + i;
        // 210: the away number 11, a surname nobody has: a silhouette
        d.fotmob = () -> {
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{"1", "7", "A. Ferreira", "77106", "1"});
            return rows;
        };
        AtomicInteger asked = new AtomicInteger(), redrawn = new AtomicInteger();
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), d, source(net, new Mem(), asked), Runnable::run, redrawn::incrementAndGet);
        assertEquals(32, asked.get());
        assertEquals(without(d), 31, withPhotos(d));
        assertNotNull(byId(d, "103").photo);
        assertNotNull(byId(d, "106").photo);
        assertEquals("77106", byId(d, "106").fotmobId);
        assertTrue(byId(d, "106").captain);
        assertNotNull(byId(d, "107").photo);
        assertNotNull(byId(d, "204").photo);
        assertNotNull(byId(d, "209").photo);
        assertNotNull(sub(d, false, 0).photo);
        assertTrue(net.asked.contains(PlayerFaces.fotmobUrl("77106")));
        assertTrue(net.searched.contains("Castell"));
        // the one nobody has: a silhouette (no photo), never the crest
        assertNull(byId(d, "210").photo);
        // tiles at the size drawn
        assertEquals(LineupPhotos.TILE_H, byId(d, "100").photo.getHeight());
        assertEquals(LineupPhotos.TILE_W, byId(d, "100").photo.getWidth());
        // the line-ups coming up after the fetch ahead of time: those found are in memory at once
        LineupsBar.Data again = named();
        for (int i = 0; i < 5; i++) sub(again, false, i).fullName = "C. Sub" + i;
        assertEquals(31, LineupPhotos.fill(RuntimeEnvironment.getApplication(), again, source(net, new Mem(), asked), Runnable::run, null));
    }

    @Test public void theNameMatching() {
        // by id first: a found headshot asks nothing else
        Net net = new Net();
        Mem keep = new Mem();
        assertEquals(PlayerFaces.espnUrl("5"), PlayerFaces.resolve(net, keep, 1_000L, "Rowan Hale", "Hale", "Whitebrook", "5", null));
        assertEquals(1, net.asked.size());
        // accents: the name without them, and the club's own words left out ("FC")
        net = new Net();
        net.noHeadshot.add("6");
        net.byName.put("Joao Felix Sottomaior", "Whitebrook FC");
        assertFalse(PlayerFaces.resolve(net, new Mem(), 1_000L, "João Félix Sottomaior", "Félix", "Whitebrook", "6", null).isEmpty());
        assertEquals(Arrays.asList("João Félix Sottomaior", "Joao Felix Sottomaior"), net.searched);
        // surname and club: only his club's player of that surname, not a namesake elsewhere
        assertEquals("https://x/a.png/small", PlayerFaces.pickClub("{\"player\":[{\"strPlayer\":\"Ian Hale\",\"strTeam\":\"Riverside\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x/b.png\"},{\"strPlayer\":\"Rowan Hale\",\"strTeam\":\"Whitebrook FC\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x/a.png\"}]}", "R. Hale", "Whitebrook"));
        assertEquals("", PlayerFaces.pickClub("{\"player\":[{\"strPlayer\":\"Ian Hale\",\"strTeam\":\"Riverside\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x/b.png\"}]}", "R. Hale", "Whitebrook"));
        assertEquals("", PlayerFaces.pickClub("{\"player\":[{\"strPlayer\":\"Ian Moss\",\"strTeam\":\"Whitebrook\","
                + "\"strSport\":\"Soccer\",\"strCutout\":\"https://x/b.png\"}]}", "R. Hale", "Whitebrook"));
        // the known short forms: a "Jr." as Junior and without it, the first name and surname without the middle ones
        assertEquals(Arrays.asList("Vinícius José Júnior", "Vini Jr.", "Vinicius Jose Junior", "Vinicius Jose"),
                PlayerFaces.searchNames("Vinícius José Júnior", "Vini Jr."));
        assertEquals(Arrays.asList("Rowan Hale Jr.", "Rowan Hale Junior", "Rowan Hale"), PlayerFaces.searchNames("Rowan Hale Jr.", "Hale"));
        assertEquals(Arrays.asList("Pedro Gonzalez Lopez", "Pedro Lopez", "Pedro Gonzalez"), PlayerFaces.searchNames("Pedro Gonzalez Lopez", "Pedri"));
        assertEquals("Pedri", PlayerFaces.surnameOf("Pedro Gonzalez Lopez", "Pedri"));
        assertEquals("Hale", PlayerFaces.surnameOf("Rówan Hale", "R. Hale"));
        // other names: the short one when it is a name, the full one without its accents
        assertEquals(Arrays.asList("Vini Jr.", "Vinicius Junior"), PlayerFaces.otherNames("Vinícius Júnior", "Vini Jr."));
        assertEquals(new ArrayList<String>(), PlayerFaces.otherNames("Rowan Hale", "Hale"));
        // Wikipedia: only an article about a footballer, with its picture
        assertEquals("https://u/x.jpg", PlayerFaces.wikiPick("{\"description\":\"English footballer\",\"thumbnail\":{\"source\":\"https://u/x.jpg\"}}"));
        assertEquals("", PlayerFaces.wikiPick("{\"description\":\"English cricketer\",\"thumbnail\":{\"source\":\"https://u/x.jpg\"}}"));
        assertEquals("", PlayerFaces.wikiPick("{\"description\":\"Footballer\"}"));
        assertTrue(PlayerFaces.wikiUrl("Rowan Hale (footballer)").endsWith("/Rowan_Hale_%28footballer%29"));
        assertTrue(PlayerFaces.agentFor(PlayerFaces.wikiUrl("X")).startsWith("HomefieldTV/"));
    }

    @Test public void aMissIsKeptAnHourAtMostAndNeverByIdAlone() {
        // a miss by id alone (no name to search) is not kept: a later ask with his name goes on to the search
        Net net = new Net();
        net.noHeadshot.add("55");
        Mem keep = new Mem();
        assertEquals("", PlayerFaces.resolve(net, keep, 1_000L, null, null, null, "55", null));
        assertTrue(keep.m.isEmpty());
        net.byName.put("Rowan Hale", "Whitebrook");
        assertFalse(PlayerFaces.resolve(net, keep, 2_000L, "Rowan Hale", null, "Whitebrook", "55", null).isEmpty());
        // nobody anywhere: kept as a miss for an hour, then asked again
        Net none = new Net();
        none.noHeadshot.add("56");
        Mem k2 = new Mem();
        assertEquals("", PlayerFaces.resolve(none, k2, 1_000L, "Nobody Known", "Known", "Whitebrook", "56", null));
        int n = none.asked.size();
        PlayerFaces.resolve(none, k2, 1_000L + 30 * 60_000L, "Nobody Known", "Known", "Whitebrook", "56", null);
        assertEquals(n, none.asked.size());
        PlayerFaces.resolve(none, k2, 1_000L + 61 * 60_000L, "Nobody Known", "Known", "Whitebrook", "56", null);
        assertTrue(none.asked.size() > n);
        assertTrue(PlayerFaces.MISS_MS <= 3_600_000L);
        // a player kept by his id, else by his name at his club; his FotMob id keeps his answer apart
        LineupsBar.Player p = new LineupsBar.Player();
        p.fullName = "Ádám Castell";
        p.club = "Northfield Rovers";
        assertEquals("nadam castell|northfield rovers", LineupPhotos.key(p));
        p.espnId = "7";
        assertEquals("e7", LineupPhotos.key(p));
        assertEquals("e7f9", PlayerFaces.storeKey("x", "y", "7", "9"));
        assertEquals("f9", PlayerFaces.storeKey("x", "y", "", "9"));
    }

    @Test public void theLineupsShowAtOnceAndALatePhotoIsDrawnOnItsPlayer() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = LineupsBarTest.data();
        List<Runnable> later = new ArrayList<>();
        AtomicInteger redrawn = new AtomicInteger();
        LineupPhotos.Source slow = (c, name, shortName, club, id, px) -> LineupsBarTest.solid(0xFFFF0000);
        assertEquals(0, LineupPhotos.fill(RuntimeEnvironment.getApplication(), d, slow, later::add, redrawn::incrementAndGet));
        long mid1 = LineupsBar.IN_MS + LineupsBar.PAGE_MS / 2;
        RectF keeper = LineupsBarTest.tiles(d, 0).get(0);
        int[] shirt = LineupsBarTest.shirtSpot(keeper), photo = LineupsBarTest.photoSpot(keeper);
        // straight away, a silhouette in the kit where the photo hasn't come
        assertEquals(0xFF000000 | LineupsBarTest.HOME_KIT.body, LineupsBarTest.render(d, t, false, mid1).getPixel(shirt[0], shirt[1]));
        assertEquals(32, later.size());
        for (Runnable r : later) r.run();
        assertTrue(redrawn.get() > 0);
        assertNotNull(d.home.lines.get(0).get(0).photo);
        // drawn again: the photo (red) on its player
        assertEquals(0xFFFF0000, LineupsBarTest.render(d, t, false, mid1).getPixel(photo[0], photo[1]));
    }

    @Test public void aPlayerAskedForTwiceIsFetchedOnceAndKeptOnTheDiskAtItsSize() {
        LineupsBar.Data a = LineupsBarTest.data(), b = LineupsBarTest.data();
        List<Runnable> later = new ArrayList<>();
        AtomicInteger asked = new AtomicInteger();
        LineupPhotos.Source src = (c, name, shortName, club, id, px) -> {
            asked.incrementAndGet();
            return LineupsBarTest.solid(0xFFFF0000);
        };
        // ahead of time (nothing to redraw), then the line-ups coming up while those are still out
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), a, src, later::add, null);
        AtomicInteger redrawn = new AtomicInteger();
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), b, src, later::add, redrawn::incrementAndGet);
        assertEquals(32, later.size());
        for (Runnable r : new ArrayList<>(later)) r.run();
        assertEquals(32, asked.get());
        assertEquals(32, withPhotos(a));
        assertEquals(32, withPhotos(b));
        assertEquals(32, redrawn.get());
        // memory let go (the app again later): read from the disk at the size drawn, the source not asked
        java.io.File dir = new java.io.File(RuntimeEnvironment.getApplication().getCacheDir(), "lineup_tiles");
        assertTrue(dir.listFiles() != null && dir.listFiles().length >= 32);
        clearMemoryOnly();
        LineupsBar.Data c = LineupsBarTest.data();
        later.clear();
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), c, src, later::add, null);
        for (Runnable r : new ArrayList<>(later)) r.run();
        assertEquals(32, asked.get());
        assertEquals(32, withPhotos(c));
        assertEquals(LineupPhotos.TILE_H, c.home.lines.get(0).get(0).photo.getHeight());
    }

    /** Memory emptied, the disk kept. */
    private static void clearMemoryOnly() {
        java.io.File dir = new java.io.File(RuntimeEnvironment.getApplication().getCacheDir(), "lineup_tiles");
        java.io.File keep = new java.io.File(RuntimeEnvironment.getApplication().getCacheDir(), "lineup_keep");
        keep.mkdirs();
        java.io.File[] all = dir.listFiles();
        for (java.io.File f : all) f.renameTo(new java.io.File(keep, f.getName()));
        LineupPhotos.forget();
        dir.mkdirs();
        for (java.io.File f : keep.listFiles()) f.renameTo(new java.io.File(dir, f.getName()));
    }

    @Test public void aPhotoIsCutToItsHeadAndShoulders() {
        // a cut-out (see-through round him, his head off to the right): the tile about his head, from just over it
        int w = 200, h = 240;
        int[] px = new int[w * h];
        for (int y = 30; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean head = y < 110 && Math.abs(x - 130) < 35, body = y >= 110 && x >= 40 && x < 200;
                if (head || body) px[y * w + x] = 0xFFAA7755;
            }
        }
        int[] box = LineupPhotos.content(px, w, h);
        assertNotNull(box);
        assertEquals(30, box[1]);
        assertEquals(130, box[4], 2);
        int[] win = LineupPhotos.window(w, h, new int[]{box[0], box[1], box[2], box[3]}, box[4]);
        assertTrue(Arrays.toString(win), win[1] <= 30 && win[1] >= 20);
        assertEquals(130, win[0] + win[2] / 2, 2);
        assertEquals(LineupPhotos.ASPECT, win[2] / (float) win[3], 0.02f);
        // a photo (no see-through): its top middle
        int[] flat = new int[w * h];
        Arrays.fill(flat, 0xFF808080);
        assertNull(LineupPhotos.content(flat, w, h));
        int[] top = LineupPhotos.window(400, 600, null, 200);
        assertEquals(200, top[0] + top[2] / 2, 1);
        assertTrue(top[1] < 600 * 0.1f);
        // the tile itself: the size drawn, see-through kept
        Bitmap cut = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        cut.setPixels(px, 0, w, 0, 0, w, h);
        Bitmap t = LineupPhotos.tile(cut, LineupPhotos.TILE_H);
        assertEquals(LineupPhotos.TILE_H, t.getHeight());
        assertEquals(LineupPhotos.TILE_W, t.getWidth());
        assertEquals(0, t.getPixel(2, 2) >>> 24);
        assertArrayEquals(new int[]{0, 0, 1, 1}, LineupPhotos.window(0, 0, null, 0));
    }
}
