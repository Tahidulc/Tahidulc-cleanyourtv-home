package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.broadcast.VodRows;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A playlist edited, put in another place, and read when its provider is in trouble (Sources, Library, PlaylistStatus):
 * an edited login is the same playlist, so its channels keep their keys and with them the favourites and the last
 * channel; a login that doesn't work is not kept; a playlist that can't be read keeps its channels and says once what
 * is wrong; the family's order changes how playlists are listed and nothing about how they are read. A made-up
 * provider on this machine (PlaylistWorld).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PlaylistEditTest {
    private PlaylistWorld w;
    private Context app;
    private Library lib;
    private long now;

    @Before public void setUp() throws Exception {
        w = new PlaylistWorld();
        app = w.app;
        lib = Library.get(app);
        now = System.currentTimeMillis();
    }

    @After public void tearDown() throws Exception {
        w.close();
    }

    /** Until the reads are over and what they handed to the main thread has run. */
    private void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            w.waitIdle();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static List<String> keys(List<Channel> l) {
        List<String> out = new ArrayList<>();
        for (Channel c : l) out.add(c.key);
        return out;
    }

    private static List<String> ids(List<Sources.Entry> l) {
        List<String> out = new ArrayList<>();
        for (Sources.Entry e : l) out.add(e.id);
        return out;
    }

    /** Sofa TV (an Xtream login, 6 channels) and Garden (an M3U list, 4), both read. */
    private void twoPlaylists() throws Exception {
        w.serveXtream("sofa", "cushion", 1, "Active", now / 1000 + 200L * 86400, "Sofa", 6);
        w.serveM3u("/garden.m3u", "Garden", 4);
        Sources.put(app, "", "Sofa TV", w.xtream("sofa", "cushion"));
        Sources.put(app, "", "Garden", w.m3u("/garden.m3u"));
        lib.refresh(null);
        settle();
        assertEquals("status: " + lib.status(), 10, lib.count());
    }

    /** A login tried for a playlist: {the channels, the error, how it ended}. */
    private Object[] tryLogin(String id, String name, Source s) throws Exception {
        Object[] got = {-1, "never told", null};
        lib.test(id, name, s, (n, error, end) -> {
            got[0] = n;
            got[1] = error;
            got[2] = end;
        });
        settle();
        return got;
    }

    @Test public void anEditedLoginIsTheSamePlaylistWithItsFavouritesAndLastChannel() throws Exception {
        twoPlaylists();
        List<String> before = keys(lib.every());
        Channel sofa = lib.byKey("x:503"), garden = null;
        for (Channel c : lib.every()) if (c.key.startsWith("p1:") && garden == null) garden = c;
        assertNotNull("keys: " + before, sofa);
        assertNotNull("keys: " + before, garden);
        assertTrue(lib.toggleFavourite(sofa));
        assertTrue(lib.toggleFavourite(garden));
        lib.watched(sofa);
        String oldKey = Sources.syncKey(w.xtream("sofa", "cushion"));
        // The provider gives the family a new username and password: the old ones stop answering.
        w.forgetXtream("sofa", "cushion");
        w.serveXtream("sofa-2", "bolster", 1, "Active", now / 1000 + 300L * 86400, "Sofa", 6);
        Object[] got = tryLogin("p0", "Sofa TV", w.xtream("sofa-2", "bolster"));
        assertNull("error: " + got[1], got[1]);
        assertTrue((Integer) got[0] > 0);
        // The same playlist, in the same place, with the new login.
        assertEquals(Arrays.asList("p0", "p1"), ids(Sources.list(app)));
        Sources.Entry e = Sources.get(app, "p0");
        assertEquals("sofa-2", e.source.user);
        assertEquals("bolster", e.source.pass);
        // The family's other devices are told what it was called, so they change theirs rather than take a new one.
        assertTrue(e.was.contains(oldKey));
        assertFalse(e.was.contains(Sources.syncKey(e.source)));
        // Its channels are the very same ones: the favourites and the last channel stay.
        assertEquals(before, keys(lib.every()));
        assertTrue(lib.isFavourite(lib.byKey(sofa.key)));
        assertTrue(lib.isFavourite(lib.byKey(garden.key)));
        assertEquals(Arrays.asList(sofa.key, garden.key), lib.favourites());
        assertEquals(sofa.key, lib.lastKey());
        assertNotNull(lib.byKey(lib.lastKey()));
        // The new account's end date is the one kept, and the playlist is fine.
        assertTrue(Sources.info(app, "p0").expires > now + 250L * 86_400_000L);
        PlaylistStatus.Kept k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.OK, k.state);
        assertTrue(k.okAt > 0);
        assertFalse(PlaylistStatus.tell(k));
    }

    @Test public void aLoginThatIsRefusedIsNotKeptAndNothingChanges() throws Exception {
        twoPlaylists();
        long ends = Sources.info(app, "p0").expires;
        // The password typed wrongly: the server says no.
        w.serveXtream("sofa", "wrong-word", 0, "", 0, "Sofa", 0);
        Object[] got = tryLogin("p0", "Sofa TV", w.xtream("sofa", "wrong-word"));
        assertNotNull(got[1]);
        PlaylistStatus.Outcome end = (PlaylistStatus.Outcome) got[2];
        assertNotNull(end);
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.state(end, now));
        String[] words = PlaylistStatus.tried(end, now);
        assertEquals("The login was refused", words[0]);
        assertFalse((got[1] + words[0] + words[1]).contains("wrong-word"));
        // Nothing changed: the login as it was, its channels, how it stands and when it ends.
        assertEquals("cushion", Sources.get(app, "p0").source.pass);
        assertTrue(Sources.get(app, "p0").was.isEmpty());
        assertEquals(10, lib.count());
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(app, "p0").state);
        assertEquals(ends, Sources.info(app, "p0").expires);
        // A server that doesn't know the login at all (nothing at its address): it couldn't be checked.
        got = tryLogin("p0", "Sofa TV", w.xtream("nobody", "nothing"));
        end = (PlaylistStatus.Outcome) got[2];
        assertNotNull(end);
        assertEquals(PlaylistStatus.UNREACHABLE, PlaylistStatus.state(end, now));
        assertEquals(404, end.http);
        assertEquals("Couldn't check the login", PlaylistStatus.tried(end, now)[0]);
        assertEquals("sofa", Sources.get(app, "p0").source.user);
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(app, "p0").state);
    }

    @Test public void aPlaylistThatCannotBeReadKeepsItsChannelsAndIsToldOnce() throws Exception {
        twoPlaylists();
        List<String> before = keys(lib.every());
        // Garden's list goes from its address.
        w.http.remove("/garden.m3u");
        lib.refresh(null);
        settle();
        assertEquals("its channels stay", before, keys(lib.every()));
        PlaylistStatus.Kept k = PlaylistStatus.kept(app, "p1");
        assertEquals(PlaylistStatus.UNREACHABLE, k.state);
        assertEquals(PlaylistStatus.SERVER_ERROR, k.why);
        assertTrue(k.okAt > 0);
        assertTrue(PlaylistStatus.tell(k));
        String words = PlaylistStatus.notice(k, "Garden", System.currentTimeMillis());
        assertTrue(words, words.startsWith("Couldn't refresh Garden: the server answered with an error. Still showing the channels from "));
        assertFalse(words, words.contains("garden.m3u") || words.contains("127.0.0.1"));
        // The other playlist was read: nothing to say of it.
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(app, "p0").state);
        assertFalse(PlaylistStatus.tell(PlaylistStatus.kept(app, "p0")));
        // Told: the next refresh fails the same way and is not told again.
        PlaylistStatus.told(app, "p1");
        lib.refresh(null);
        settle();
        k = PlaylistStatus.kept(app, "p1");
        assertEquals(PlaylistStatus.UNREACHABLE, k.state);
        assertFalse(PlaylistStatus.tell(k));
        assertEquals(before, keys(lib.every()));
        // It comes back, then goes again: that is a new problem, told again.
        w.serveM3u("/garden.m3u", "Garden", 4);
        lib.refresh(null);
        settle();
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(app, "p1").state);
        w.http.remove("/garden.m3u");
        lib.refresh(null);
        settle();
        assertTrue(PlaylistStatus.tell(PlaylistStatus.kept(app, "p1")));
    }

    @Test public void aLoginRefusedAnAccountEndedOrAboutToEndSaysSo() throws Exception {
        twoPlaylists();
        List<String> before = keys(lib.every());
        // The login stops being accepted (the provider changed it): the server says no.
        w.serveXtream("sofa", "cushion", 0, "", 0, "Sofa", 0);
        lib.refresh(null);
        settle();
        PlaylistStatus.Kept k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.REFUSED, k.state);
        assertTrue(PlaylistStatus.tell(k));
        assertEquals("The login for Sofa TV was refused. It may have changed: edit it in Settings.",
                PlaylistStatus.notice(k, "Sofa TV", System.currentTimeMillis()));
        assertEquals("its channels are still listed", before, keys(lib.every()));
        // (Nothing an answer that refused the login says of the account is kept as the account's.)
        assertTrue(Sources.info(app, "p0").expires > now);
        PlaylistStatus.told(app, "p0");
        lib.refresh(null);
        settle();
        assertFalse("told once", PlaylistStatus.tell(PlaylistStatus.kept(app, "p0")));
        // Accepted again, but the subscription ran out three days ago: another problem, told again.
        w.serveXtream("sofa", "cushion", 1, "Expired", now / 1000 - 3L * 86400, "Sofa", 6);
        lib.refresh(null);
        settle();
        k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.ENDED, k.state);
        assertTrue(PlaylistStatus.tell(k));
        String words = PlaylistStatus.notice(k, "Sofa TV", System.currentTimeMillis());
        assertTrue(words, words.startsWith("Your Sofa TV subscription ended on "));
        assertEquals(before, keys(lib.every()));
        PlaylistStatus.told(app, "p0");
        // The provider then refuses the login of the account that ended: the same problem, not told again.
        w.serveXtream("sofa", "cushion", 0, "", 0, "Sofa", 0);
        lib.refresh(null);
        settle();
        k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.ENDED, k.state);
        assertFalse(PlaylistStatus.tell(k));
        // Renewed, but only for five more days: fine, with one quiet warning.
        w.serveXtream("sofa", "cushion", 1, "Active", now / 1000 + 5L * 86400, "Sofa", 6);
        lib.refresh(null);
        settle();
        k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.EXPIRING, k.state);
        assertFalse(k.troubled());
        assertTrue(PlaylistStatus.tell(k));
        words = PlaylistStatus.notice(k, "Sofa TV", System.currentTimeMillis());
        assertTrue(words, words.startsWith("Your Sofa TV subscription ends "));
        PlaylistStatus.told(app, "p0");
        lib.refresh(null);
        settle();
        assertFalse("once for that date", PlaylistStatus.tell(PlaylistStatus.kept(app, "p0")));
    }

    @Test public void whenNothingCanBeReadTheChannelsStayAndThePlaylistSaysSo() throws Exception {
        w.serveM3u("/garden.m3u", "Garden", 4);
        Sources.put(app, "", "Garden", w.m3u("/garden.m3u"));
        lib.refresh(null);
        settle();
        assertEquals(4, lib.count());
        long read = PlaylistStatus.kept(app, "p0").okAt;
        assertTrue(read > 0);
        w.http.remove("/garden.m3u");
        lib.refresh(null);
        settle();
        assertEquals(4, lib.count());
        PlaylistStatus.Kept k = PlaylistStatus.kept(app, "p0");
        assertEquals(PlaylistStatus.UNREACHABLE, k.state);
        assertEquals("the channels shown are from the last read that worked", read, k.okAt);
        assertTrue(PlaylistStatus.line(k, System.currentTimeMillis()).startsWith("Couldn't refresh: the server answered with an error"));
    }

    @Test public void theFamilysOrderIsHowTheyAreListedNotHowTheyAreRead() throws Exception {
        twoPlaylists();
        List<String> before = keys(lib.every());
        String print = Sources.fingerprint(app);
        assertNull("no order of the family's own yet", Sources.arranged(app));
        assertTrue(Sources.reorder(app, Arrays.asList("p1", "p0")));
        // Listed in the family's order, everywhere the playlists are listed.
        assertEquals(Arrays.asList("p1", "p0"), ids(Sources.list(app)));
        assertEquals(Arrays.asList("p1", "p0"), ids(Sources.inUse(app)));
        assertEquals(Arrays.asList("p1", "p0"), ids(Sources.visible(app)));
        assertEquals(Arrays.asList(Sources.syncKey(w.m3u("/garden.m3u")), Sources.syncKey(w.xtream("sofa", "cushion"))), Sources.arranged(app));
        // Read as they were added: the same fingerprint (nothing is read again for it), the same channels in the same order.
        assertEquals(Arrays.asList("p0", "p1"), ids(Sources.asAdded(Sources.list(app))));
        assertEquals(print, Sources.fingerprint(app));
        lib.refresh(null);
        settle();
        assertEquals(before, keys(lib.every()));
        // The same order asked for again changes nothing; nor does a list that isn't every playlist once.
        assertFalse(Sources.reorder(app, Arrays.asList("p1", "p0")));
        assertFalse(Sources.reorder(app, Arrays.asList("p0", "p9", "p1")));
        assertFalse(Sources.reorder(app, Arrays.asList("p0")));
        assertEquals(Arrays.asList("p1", "p0"), ids(Sources.list(app)));
        assertTrue(Sources.reorder(app, Arrays.asList("p0", "p1")));
        assertEquals(Arrays.asList("p0", "p1"), ids(Sources.list(app)));
    }

    @Test public void categoriesFollowThePlaylistsOrder() {
        List<VodRows.Cat> cats = new ArrayList<>();
        cats.add(new VodRows.Cat("p0", "Sofa TV", "Action", false, 3));
        cats.add(new VodRows.Cat("p0", "Sofa TV", "Comedy", false, 2));
        cats.add(new VodRows.Cat("p1", "Garden", "Drama", false, 5));
        cats.add(new VodRows.Cat("p2", "Attic", "Family", false, 1));
        java.util.Map<String, Integer> place = new java.util.HashMap<>();
        place.put("p0", 0);
        place.put("p1", 1);
        place.put("p2", 2);
        // Already in order: the very list.
        assertTrue(cats == PlaylistRows.inOrder(cats, place));
        // Garden moved to the top: its categories first, each playlist's own as they came.
        place.put("p1", 0);
        place.put("p0", 1);
        List<String> names = new ArrayList<>();
        for (VodRows.Cat k : PlaylistRows.inOrder(cats, place)) names.add(k.name);
        assertEquals(Arrays.asList("Drama", "Action", "Comedy", "Family"), names);
    }
}
