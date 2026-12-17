package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** CopiesAhead's pure parts: what is kept and for how long, the rest and the waiting titles, the list put right in place. */
public class CopiesAheadTest {
    private static final long MIN = 60_000L;

    private static TorBox.File file(int item, String name) {
        return new TorBox.File("torrent", item, 1, name, name, name, 4L << 30);
    }

    private static CopiesAhead.Entry entry(int gen, long at, String... names) {
        List<TorBox.File> fs = new ArrayList<>();
        for (int i = 0; i < names.length; i++) fs.add(file(100 + i, names[i]));
        return new CopiesAhead.Entry(fs, gen, at);
    }

    private static Catalog.Play play(String url, boolean torbox) {
        Catalog.Play p = new Catalog.Play(url, null, null);
        p.torbox = torbox;
        return p;
    }

    private static List<String> urls(List<Catalog.Play> l) {
        List<String> out = new ArrayList<>();
        for (Catalog.Play p : l) out.add(p.url);
        return out;
    }

    // ---- kept --------------------------------------------------------------------------------------------------------

    @Test public void keptIsBoundedTheLeastLatelyUsedLetGo() {
        CopiesAhead.Kept k = new CopiesAhead.Kept(3);
        k.put("a", entry(1, 1));
        k.put("b", entry(1, 1));
        k.put("c", entry(1, 1));
        assertNotNull(k.get("a"));
        k.put("d", entry(1, 1));
        assertEquals(3, k.size());
        assertNull("b was used least lately", k.get("b"));
        assertNotNull(k.get("a"));
        assertNotNull(k.get("d"));
        for (int i = 0; i < 500; i++) k.put("t" + i, entry(1, 1));
        assertEquals(3, k.size());
        assertEquals(48, CopiesAhead.KEPT);
    }

    @Test public void matchedInTheLibraryHeldIsListedAsItIs() {
        long now = 100 * MIN;
        CopiesAhead.Entry e = entry(7, now - 30 * MIN, "Ember.Road.2018.1080p.mkv");
        assertSame(e, CopiesAhead.known(e, 7, true, now, TorBox.KEEP_MS));
        assertTrue(e.exact(7));
        assertFalse(e.exact(8));
        assertFalse("never for a library not read", entry(0, now).exact(0));
    }

    @Test public void anOlderLibrarysMatchWaitsForTheOneHeldNow() {
        long now = 100 * MIN;
        // A library is held, read since: matched again in it (no network), not listed from the older one.
        assertNull(CopiesAhead.known(entry(6, now - MIN), 7, true, now, TorBox.KEEP_MS));
    }

    @Test public void keptFromBeforeIsListedAtOnceUpToKeepThenNot() {
        long now = 1000 * MIN;
        // None held yet (the app just started): a kept one up to KEEP_MS old is listed at once.
        assertNotNull(CopiesAhead.known(entry(0, now - 44 * MIN), 3, false, now, TorBox.KEEP_MS));
        assertNull("too old", CopiesAhead.known(entry(0, now - 46 * MIN), 3, false, now, TorBox.KEEP_MS));
        assertNull("from the future (the clock moved)", CopiesAhead.known(entry(0, now + MIN), 3, false, now, TorBox.KEEP_MS));
        assertNull(CopiesAhead.known(null, 3, false, now, TorBox.KEEP_MS));
        assertTrue("kept 30 to 60 minutes", TorBox.KEEP_MS >= 30 * MIN && TorBox.KEEP_MS <= 60 * MIN);
        assertTrue("read again behind the page sooner", TorBox.FRESH_MS < TorBox.KEEP_MS);
    }

    @Test public void theDisksCopyLeavesOutTheStaleAndComesBackWhole() {
        long now = 1000 * MIN;
        LinkedHashMap<String, CopiesAhead.Entry> in = new LinkedHashMap<>();
        CopiesAhead.Entry fresh = entry(5, now - 10 * MIN, "Ember.Road.2018.2160p.mkv", "Ember.Road.2018.1080p.mkv");
        fresh.files.get(0).single = true;
        fresh.files.get(0).added = 1234L;
        in.put("p0|m|101", fresh);
        in.put("p0|m|102", entry(5, now - 50 * MIN, "Old.Film.2001.mkv"));
        String body = CopiesAhead.write(new ArrayList<>(in.entrySet()), now, TorBox.KEEP_MS);
        assertFalse("never a key", body.toLowerCase(java.util.Locale.ROOT).contains("key"));
        Map<String, CopiesAhead.Entry> back = CopiesAhead.read(body);
        assertEquals(1, back.size());
        CopiesAhead.Entry e = back.get("p0|m|101");
        assertEquals(0, e.generation);
        assertEquals(now - 10 * MIN, e.at);
        assertEquals(2, e.files.size());
        TorBox.File f = e.files.get(0);
        assertEquals("Ember.Road.2018.2160p.mkv", f.name);
        assertEquals("torbox:torrent:100:1", f.stored());
        assertTrue(f.single);
        assertEquals(1234L, f.added);
        assertEquals(4L << 30, f.size);
        assertTrue(CopiesAhead.read("not json").isEmpty());
    }

    // ---- the rest and the waiting titles ----------------------------------------------------------------------------

    @Test public void onlyARestedOnPosterIsGathered() {
        CopiesAhead.Rest r = new CopiesAhead.Rest();
        long t = 1000;
        assertEquals(t + CopiesAhead.REST_MS, r.on("a", t));
        assertNull(r.due(t + 100));
        // Passed on to b, then c: each starts the rest again; a is never given.
        r.on("b", t + 150);
        r.on("c", t + 300);
        assertNull(r.due(t + 500));
        assertEquals("c", r.due(t + 300 + CopiesAhead.REST_MS));
        assertNull("once", r.due(t + 2000));
        // The same poster again keeps its first time (a redraw is no move).
        r.on("d", 5000);
        r.on("d", 5300);
        assertEquals("d", r.due(5000 + CopiesAhead.REST_MS));
        r.on("e", 9000);
        r.off();
        assertNull(r.due(20_000));
        assertTrue("a rest of 350 to 500 ms", CopiesAhead.REST_MS >= 350 && CopiesAhead.REST_MS <= 500);
    }

    @Test public void theNewestWaitsFirstAndTheOldAreLetGo() {
        CopiesAhead.Queue<String> q = new CopiesAhead.Queue<>(2);
        q.want("a", "A");
        q.want("b", "B");
        q.want("c", "C");
        assertEquals(2, q.size());
        assertFalse("let go", q.waiting("a"));
        // b rested on again: first.
        q.want("b", "B2");
        assertEquals("B2", q.next());
        assertEquals("C", q.next());
        assertNull(q.next());
        q.want("x", "X");
        q.clear();
        assertNull(q.next());
        assertEquals(2, CopiesAhead.WAITING);
    }

    @Test public void neverInTheStartWhileAStreamPlaysOrStartsOrAFilmIsFullScreen() {
        assertTrue(CopiesAhead.allowed(false, false, false, true));
        assertFalse("the start's first seconds", CopiesAhead.allowed(true, false, false, true));
        assertFalse("a stream starting or playing", CopiesAhead.allowed(false, true, false, true));
        assertFalse("a film full screen", CopiesAhead.allowed(false, false, true, true));
        assertFalse("TorBox not in use: the playlists' copies need nothing ahead", CopiesAhead.allowed(false, false, false, false));
    }

    // ---- the list put right in place -----------------------------------------------------------------------------------

    @Test public void playlistsFirstThenTorBoxsInTheirPlaceWhereTheRemoteHasntMoved() {
        Catalog.Play home = play("http://p/home/1.mkv", false), other = play("http://p/other/1.mkv", false);
        List<Catalog.Play> shown = Arrays.asList(home, other);
        // TorBox's come (first, as Settings have them), new objects for the same playlist copies.
        List<Catalog.Play> want = Arrays.asList(play("torbox:torrent:1:1", true), play("torbox:torrent:2:1", true),
                play("http://p/home/1.mkv", false), play("http://p/other/1.mkv", false));
        List<Catalog.Play> m = CopiesAhead.merge(shown, want, -1);
        assertEquals(Arrays.asList("torbox:torrent:1:1", "torbox:torrent:2:1", "http://p/home/1.mkv", "http://p/other/1.mkv"), urls(m));
        assertSame("the same copy kept (its facts with it)", home, m.get(2));
        assertSame(other, m.get(3));
    }

    @Test public void torBoxsAddedWithoutMovingTheRowsDownToTheRemotes() {
        Catalog.Play home = play("http://p/home/1.mkv", false), other = play("http://p/other/1.mkv", false),
                third = play("http://p/third/1.mkv", false);
        List<Catalog.Play> shown = Arrays.asList(home, other, third);
        List<Catalog.Play> want = Arrays.asList(play("torbox:torrent:1:1", true), play("http://p/home/1.mkv", false),
                play("http://p/other/1.mkv", false), play("http://p/third/1.mkv", false));
        // The remote on the second source: it and the one above stay put; TorBox's after them.
        List<Catalog.Play> m = CopiesAhead.merge(shown, want, 1);
        assertEquals(Arrays.asList("http://p/home/1.mkv", "http://p/other/1.mkv", "torbox:torrent:1:1", "http://p/third/1.mkv"), urls(m));
        assertSame(other, m.get(1));
        assertFalse(CopiesAhead.same(shown, m));
        assertTrue(CopiesAhead.same(m, CopiesAhead.merge(m, want, 1)));
    }

    @Test public void aCopyGoneIsLeftOutAndNoneTwice() {
        Catalog.Play home = play("http://p/home/1.mkv", false), gone = play("torbox:torrent:9:1", true);
        List<Catalog.Play> want = Arrays.asList(play("http://p/home/1.mkv", false), play("http://p/home/1.mkv", false),
                play("torbox:torrent:3:1", true));
        List<Catalog.Play> m = CopiesAhead.merge(Arrays.asList(gone, home), want, 1);
        assertEquals(Arrays.asList("http://p/home/1.mkv", "torbox:torrent:3:1"), urls(m));
        assertSame(home, m.get(0));
        assertEquals(want.size() - 1, CopiesAhead.merge(new ArrayList<>(), want, -1).size());
    }

    @Test public void factsReRankedLeaveTheRowsAboveTheRemoteAlone() {
        Catalog.Play a = play("http://p/a.mkv", false), b = play("http://p/b.mkv", false), c = play("http://p/c.mkv", false);
        List<Catalog.Play> shown = Arrays.asList(a, b, c);
        List<Catalog.Play> ranked = Arrays.asList(c, a, b);
        assertEquals(Arrays.asList("http://p/a.mkv", "http://p/c.mkv", "http://p/b.mkv"), urls(CopiesAhead.merge(shown, ranked, 0)));
        assertEquals(Arrays.asList("http://p/c.mkv", "http://p/a.mkv", "http://p/b.mkv"), urls(CopiesAhead.merge(shown, ranked, -1)));
    }
}
