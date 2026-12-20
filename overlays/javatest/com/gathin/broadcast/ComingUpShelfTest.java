package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Coming up's shelf (ComingUpShelf): the panels and posters kept so a row is there the moment it opens. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class ComingUpShelfTest {
    private static final long NOW = 1_800_000_000_000L, MIN = 60_000L;

    @After public void after() {
        ComingUpShelf.forget();
    }

    private static ComingUp.Panel game(String key, long start) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = key;
        p.start = start;
        p.home = "Liverpool";
        p.away = "Tottenham Hotspur";
        p.homeCode = "LIV";
        p.awayCode = "TOT";
        p.venue = "Anfield";
        p.comp = "Premier League";
        p.compSlug = "eng.1";
        p.homeTeam = "364";
        p.awayTeam = "367";
        p.homeKit = 0xFFC8102E;
        p.channel = "Sky Sports Main Event";
        p.channelLogo = "https://example.invalid/sky.png";
        p.homeOwn.add("https://example.invalid/a.png");
        return p;
    }

    @Test public void thePanelsAreKeptWithEveryWordAndLookup() {
        ComingUp.Panel p = game("football:1", NOW + 90 * MIN);
        p.live = true;
        p.status = "67'";
        p.fullHome = "Harbour Town";
        p.constructorB = "West Racing";
        p.familyA = "Example";
        List<ComingUp.Panel> back = ComingUpShelf.unpack(ComingUpShelf.pack(Collections.singletonList(p)));
        assertEquals(1, back.size());
        ComingUp.Panel q = back.get(0);
        assertEquals(p.fullHome,q.fullHome);
        assertEquals(p.constructorB,q.constructorB);
        assertEquals(p.familyA,q.familyA);
        assertEquals(p.key, q.key);
        assertEquals(p.start, q.start);
        assertTrue(q.live);
        assertEquals("67'", q.status);
        assertEquals("LIV", q.homeCode);
        assertEquals("Anfield", q.venue);
        assertEquals("eng.1", q.compSlug);
        assertEquals("367", q.awayTeam);
        assertEquals(0xFFC8102E, q.homeKit);
        assertEquals(p.channelLogo, q.channelLogo);
        assertEquals(p.homeOwn, q.homeOwn);
        // never its photos or what the app made it from
        assertNull(q.homePhoto);
        assertNull(q.tag);
        assertTrue(ComingUpShelf.unpack("not json").isEmpty());
    }

    @Test public void aFinishedGameIsLeftOut() {
        ComingUp.Panel later = game("football:1", NOW + 60 * MIN), justBegun = game("football:2", NOW - 30 * MIN),
                long_ago = game("football:3", NOW - ComingUpShelf.FOOTBALL_MS - MIN), over = game("football:4", NOW + 10 * MIN);
        over.over = true;
        ComingUp.Panel race = game("f1:1", NOW - ComingUpShelf.FOOTBALL_MS - MIN);
        race.sport = ComingUp.F1;
        List<ComingUp.Panel> kept = ComingUpShelf.fresh(Arrays.asList(later, justBegun, long_ago, over, race, null), NOW);
        assertEquals(Arrays.asList(later, justBegun, race), kept);
    }

    @Test public void aPostersNameChangesWithWhatItShows() {
        ComingUp.Panel p = game("football:1", NOW + 60 * MIN);
        String a = ComingUpShelf.name(ComingUp.COLLAGE, p, "tv-home", false);
        assertEquals(a, ComingUpShelf.name(ComingUp.COLLAGE, game("football:1", NOW + 60 * MIN), "tv-home", false));
        assertNotEquals(a, ComingUpShelf.name(ComingUp.COLLAGE, p, "tv-home", true));
        assertNotEquals(a, ComingUpShelf.name(ComingUp.POSTER, p, "tv-home", false));
        assertNotEquals(a, ComingUpShelf.name(ComingUp.COLLAGE, p, "tv-sports", false));
        p.channel = "TNT Sports 1";
        assertNotEquals(a, ComingUpShelf.name(ComingUp.COLLAGE, p, "tv-home", false));
    }

    @Test public void aPosterKeptIsThereAtOnceAtAnySizeAndAfterARestart() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        String name = ComingUpShelf.name(ComingUp.COLLAGE, game("football:1", NOW), "tv-home", false);
        Bitmap drawn = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888);
        drawn.eraseColor(0xFF123456);
        ComingUpShelf.put(c, name, drawn);
        // the row may let its own go: the shelf's is a copy
        drawn.recycle();
        Bitmap kept = ComingUpShelf.picture(c, name, 40, 60);
        assertNotNull(kept);
        assertEquals(0xFF123456, kept.getPixel(20, 30));
        Bitmap bigger = ComingUpShelf.picture(c, name, 80, 120);
        assertEquals(80, bigger.getWidth());
        assertSame(bigger, ComingUpShelf.picture(c, name, 80, 120));
        // the scaled one kept in the first's place: drawn anew at the new size, it is saved at that size
        assertTrue(ComingUpShelf.has(name));
        Bitmap again = Bitmap.createBitmap(80, 120, Bitmap.Config.ARGB_8888);
        ComingUpShelf.put(c, name, again);
        File f = new File(new File(c.getCacheDir(), "coming_up_shelf"), name + ".png");
        for (int i = 0; i < 100 && (!f.isFile() || android.graphics.BitmapFactory.decodeFile(f.getPath()).getWidth() != 80); i++) Thread.sleep(50);
        assertEquals(80, android.graphics.BitmapFactory.decodeFile(f.getPath()).getWidth());
        // after a restart, read back
        ComingUpShelf.forget();
        assertFalse(ComingUpShelf.has(name));
        ComingUpShelf.warm(c, Collections.singletonList(name));
        assertTrue(ComingUpShelf.has(name));
    }

    @Test public void thePanelsKeptAreReadBackAfterARestart() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long soon = System.currentTimeMillis() + 60 * MIN;
        List<ComingUp.Panel> list = new ArrayList<>(Arrays.asList(game("football:1", soon), game("football:2", soon + MIN)));
        ComingUpShelf.keep(c, list);
        assertEquals(2, ComingUpShelf.panels(c, System.currentTimeMillis()).size());
        File f = new File(c.getFilesDir(), "coming_up_shelf.json");
        for (int i = 0; i < 100 && !f.isFile(); i++) Thread.sleep(50);
        assertTrue(f.isFile());
        ComingUpShelf.forget();
        assertTrue(ComingUpShelf.read(c));
        List<ComingUp.Panel> back = ComingUpShelf.panels(c, System.currentTimeMillis());
        assertEquals("football:1", back.get(0).key);
        assertEquals("football:2", back.get(1).key);
    }

    @Test public void oldPostersAreLetGo() throws Exception {
        File dir = new File(RuntimeEnvironment.getApplication().getCacheDir(), "prune-test");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File old = new File(dir, "old.png"), fresh = new File(dir, "fresh.png");
        assertTrue(old.createNewFile() || old.isFile());
        assertTrue(fresh.createNewFile() || fresh.isFile());
        long now = System.currentTimeMillis();
        assertTrue(old.setLastModified(now - ComingUpShelf.FILE_DAYS_MS - 60_000L));
        ComingUpShelf.prune(dir, now);
        assertFalse(old.exists());
        assertTrue(fresh.exists());
    }
}
