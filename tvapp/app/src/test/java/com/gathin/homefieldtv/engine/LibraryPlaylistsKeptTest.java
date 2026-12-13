package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Several playlists shown: each one's own list (the guide's sections, channel up and down in it) made with the lists, on
 * the thread that made them, and every one of them kept: the guide asking for one after the other no longer makes each
 * again from every channel on the main thread (one was kept, the last asked for). And the names listeners are logged by.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LibraryPlaylistsKeptTest {
    private Context c;

    @After public void after() {
        if (c != null) {
            Library.get(c).clear();
            Sources.clear(c);
        }
        Exec.inline = false;
    }

    private static Channel ch(String key, String name, String group, int number) {
        return new Channel(key, name, group, "", "http://provider.invalid/" + number + ".ts", "", null, null, number);
    }

    @Test public void eachPlaylistsListIsMadeWithTheListsAndKept() {
        Exec.inline = true;
        c = RuntimeEnvironment.getApplication();
        Sources.clear(c);
        Sources.put(c, "p0", "First", new Source(Source.XTREAM, null, null, "http://first.invalid:8080", "family", "made-up"));
        Sources.put(c, "p1", "Second", new Source(Source.XTREAM, null, null, "http://second.invalid:8080", "family", "made-up"));
        List<Channel> chans = new ArrayList<>();
        for (int i = 0; i < 3_000; i++) chans.add(ch("x:" + i, "Kestrel " + i, "Group " + i / 100, i + 1));
        for (int i = 0; i < 2_000; i++) chans.add(ch("p1:x:" + i, "Lantern " + i, "Second " + i / 100, i + 1));
        Library lib = Library.get(c);
        lib.useForPreview(chans, new HashMap<>());
        int before = lib.playlistsMade();
        Library.Playlist first = lib.playlist("p0"), second = lib.playlist("p1");
        // (Made as the lists were, on their thread, where the library's playlists are these: then none made here.)
        int made = lib.playlistsMade() - before;
        assertTrue("made: " + made, made <= 2);
        // The guide's sections: one after the other, again and again, nothing made again.
        for (int i = 0; i < 3; i++) {
            assertSame(first, lib.playlist("p0"));
            assertSame(second, lib.playlist("p1"));
        }
        assertEquals(before + made, lib.playlistsMade());
        assertEquals(3_000, first.all.size());
        assertEquals(2_000, second.all.size());
        assertTrue(second.all.get(0).key.startsWith("p1:"));
    }

    @Test public void aListenerWithoutANameIsNamedByItsClass() {
        Runnable r = () -> { };
        assertEquals("LibraryPlaylistsKeptTest", Library.nameOf(r));
        assertEquals("String", Library.nameOf("a"));
    }
}
