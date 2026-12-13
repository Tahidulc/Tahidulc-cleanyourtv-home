package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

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
 * The line-ups' player photos (LineupPhotos, PlayerFaces): most players get one from a made-up source where some have no
 * headshot by id but are found by name; the bar shows at once with the crest and a photo that comes later is drawn on its
 * player; a player asked for twice is fetched once; the bar has no loading or time bar. Made-up clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LineupPhotosTest {
    @Before public void fresh() {
        LineupPhotos.forget();
    }

    /** ESPN's headshots by id answering for some ids only; the name search finding some players by name at their club. */
    private static final class Net implements PlayerFaces.Http {
        final List<String> noHeadshot = new ArrayList<>();
        final Map<String, String> byName = new HashMap<>();
        final List<String> searched = new ArrayList<>();

        @Override public String get(String url) throws IOException {
            String q = URLDecoder.decode(url.substring(url.indexOf("?p=") + 3), "UTF-8");
            searched.add(q);
            String club = byName.get(q);
            if (club == null) return "{\"player\":null}";
            return "{\"player\":[{\"strPlayer\":\"" + q + "\",\"strTeam\":\"" + club + "\",\"strSport\":\"Soccer\","
                    + "\"strCutout\":\"https://example.org/cutout/" + q.hashCode() + ".png\"}]}";
        }

        @Override public int status(String url) {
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
        return (c, name, shortName, club, id, px) -> {
            asked.incrementAndGet();
            String url = PlayerFaces.resolve(net, keep, 1_000L, name, shortName, club, id, null);
            return url.isEmpty() ? null : LineupsBarTest.solid(0xFFFF0000);
        };
    }

    private static int withPhotos(LineupsBar.Data d) {
        int n = 0;
        for (LineupsBar.Player p : LineupPhotos.wanted(d)) if (p.photo != null) n++;
        return n;
    }

    private static LineupsBar.Player byId(LineupsBar.Data d, String id) {
        for (LineupsBar.Player p : LineupPhotos.wanted(d)) if (p.espnId.equals(id)) return p;
        throw new AssertionError(id);
    }

    /** The made-up line-ups with three players whose names differ from what the scores give: one accented, one short. */
    private static LineupsBar.Data named() {
        LineupsBar.Data d = LineupsBarTest.data();
        byId(d, "107").fullName = "Ádám Nakamura";
        byId(d, "204").name = "K. Haddad";
        return d;
    }

    @Test public void mostPlayersGetPhotosByIdOrByName() {
        LineupsBar.Data d = named();
        assertEquals(22, LineupPhotos.wanted(d).size());
        Net net = new Net();
        // four have no headshot by id; three of them are found by name at their club: one by his full name, one by it
        // without its accents, one by the short name the scores give him
        net.noHeadshot.addAll(Arrays.asList("103", "107", "204", "209"));
        net.byName.put("A. Moreau", "Northfield Rovers");
        net.byName.put("Adam Nakamura", "Northfield Rovers FC");
        net.byName.put("K. Haddad", "Marsh Vale");
        AtomicInteger asked = new AtomicInteger(), redrawn = new AtomicInteger();
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), d, source(net, new Mem(), asked), Runnable::run, redrawn::incrementAndGet);
        assertEquals(22, asked.get());
        assertEquals(21, withPhotos(d));
        assertEquals(21, redrawn.get());
        assertNotNull(byId(d, "103").photo);
        assertNotNull(byId(d, "107").photo);
        assertNotNull(byId(d, "204").photo);
        // the one nobody has: the crest stays
        assertNull(byId(d, "209").photo);
        // the bar coming up after the fetch ahead of time: those found are in memory at once
        assertEquals(21, LineupPhotos.fill(RuntimeEnvironment.getApplication(), named(), source(net, new Mem(), asked), Runnable::run, null));
    }

    @Test public void theBarShowsAtOnceAndALatePhotoIsDrawnOnItsPlayer() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = LineupsBarTest.data();
        List<Runnable> later = new ArrayList<>();
        AtomicInteger redrawn = new AtomicInteger();
        LineupPhotos.Source slow = (c, name, shortName, club, id, px) -> LineupsBarTest.solid(0xFFFF0000);
        assertEquals(0, LineupPhotos.fill(RuntimeEnvironment.getApplication(), d, slow, later::add, redrawn::incrementAndGet));
        long mid1 = LineupsBar.IN_MS + LineupsBar.PAGE_MS / 2;
        LineupsBar bar = bar(t);
        bar.showAt(d, t, false, mid1);
        // straight away, the crest (green) where the photo hasn't come
        assertEquals(0xFF00FF00, draw(bar, t).getPixel(PX, PY));
        assertEquals(22, later.size());
        for (Runnable r : later) r.run();
        assertTrue(redrawn.get() > 0);
        assertNotNull(d.home.lines.get(0).get(0).photo);
        // the same bar drawn again: the photo (red) on its player
        assertEquals(0xFFFF0000, draw(bar, t).getPixel(PX, PY));
    }

    @Test public void aPlayerAskedForTwiceIsFetchedOnce() {
        LineupsBar.Data a = LineupsBarTest.data(), b = LineupsBarTest.data();
        List<Runnable> later = new ArrayList<>();
        AtomicInteger asked = new AtomicInteger();
        LineupPhotos.Source src = (c, name, shortName, club, id, px) -> {
            asked.incrementAndGet();
            return LineupsBarTest.solid(0xFFFF0000);
        };
        // ahead of time (nothing to redraw), then the bar coming up while those are still out
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), a, src, later::add, null);
        AtomicInteger redrawn = new AtomicInteger();
        LineupPhotos.fill(RuntimeEnvironment.getApplication(), b, src, later::add, redrawn::incrementAndGet);
        assertEquals(22, later.size());
        for (Runnable r : new ArrayList<>(later)) r.run();
        assertEquals(22, asked.get());
        assertEquals(22, withPhotos(a));
        assertEquals(22, withPhotos(b));
        assertEquals(22, redrawn.get());
    }

    @Test public void noLoadingOrTimeBarOnTheLineups() {
        LineupsBar.Theme t = LineupsBar.theme("CLASSIC", null, "", "");
        LineupsBar.Data d = LineupsBarTest.data();
        LineupsBar bar = bar(t);
        // early and late on the same page: nothing on it moves or fills as the page runs
        bar.showAt(d, t, false, LineupsBar.IN_MS + 200);
        Bitmap early = draw(bar, t);
        bar.showAt(d, t, false, LineupsBar.IN_MS + LineupsBar.PAGE_MS - 200);
        Bitmap late = draw(bar, t);
        assertTrue(early.sameAs(late));
        // and between its moves it is drawn again only at the next one, not every frame
        assertEquals(LineupsBar.PAGE_MS - 100, LineupsBar.nextMove(LineupsBar.IN_MS + 100, 5));
        long last = LineupsBar.IN_MS + 4 * (LineupsBar.PAGE_MS + LineupsBar.TURN_MS) + 100;
        assertEquals(LineupsBar.showFor(5) - LineupsBar.OUT_MS - last, LineupsBar.nextMove(last, 5));
    }

    @Test public void theLookupsOrder() {
        // a miss by id alone (no name to search) is not kept: a later ask with his name goes on to the search
        Net net = new Net();
        net.noHeadshot.add("55");
        Mem keep = new Mem();
        assertEquals("", PlayerFaces.resolve(net, keep, 1_000L, null, null, null, "55", null));
        assertTrue(keep.m.isEmpty());
        net.byName.put("Rowan Hale", "Whitebrook");
        assertFalse(PlayerFaces.resolve(net, keep, 2_000L, "Rowan Hale", null, "Whitebrook", "55", null).isEmpty());
        // other names: the short one when it is a name, the full one without its accents
        assertEquals(Arrays.asList("Vini Jr.", "Vinicius Junior"), PlayerFaces.otherNames("Vinícius Júnior", "Vini Jr."));
        assertEquals(new ArrayList<String>(), PlayerFaces.otherNames("Rowan Hale", "Hale"));
        // decoded down to the size drawn, never under it
        assertEquals(1, PlayerFaces.sampleFor(350, 254, 128));
        assertEquals(2, PlayerFaces.sampleFor(350, 254, 100));
        assertEquals(1, PlayerFaces.sampleFor(200, 200, 128));
        assertEquals(8, PlayerFaces.sampleFor(1024, 1024, 128));
        // a player kept by his id, else by his name at his club
        LineupsBar.Player p = new LineupsBar.Player();
        p.fullName = "Ádám Castell";
        p.club = "Northfield Rovers";
        assertEquals("nadam castell|northfield rovers", LineupPhotos.key(p));
        p.espnId = "7";
        assertEquals("e7", LineupPhotos.key(p));
    }

    private static final int PX = 14 + 300 + 14 + 30 + 8, PY = 30 + 6 + 46;

    private static LineupsBar bar(LineupsBar.Theme t) {
        Context c = RuntimeEnvironment.getApplication();
        int[] size = LineupsBar.size(1920, 1080, t);
        LineupsBar bar = new LineupsBar(c);
        bar.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, size[0], size[1]);
        return bar;
    }

    private static Bitmap draw(LineupsBar bar, LineupsBar.Theme t) {
        int[] size = LineupsBar.size(1920, 1080, t);
        Bitmap b = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(b));
        return b;
    }
}
