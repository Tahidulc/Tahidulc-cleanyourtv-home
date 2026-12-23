package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Settings › Playlists on the TV: each playlist's line saying how its last refresh went (the amber dot on a problem,
 * and on Settings' Playlists), a playlist lifted and carried up and down the list, and the edit page, where a password
 * shows as dots and an address by its server alone. Invented playlists (MadeUpGuide's Riverside and two more).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistPagesTest {
    private static final long HOUR = 3600_000L, DAY = 24 * HOUR;
    private static final String GARDEN = "http://lists.example/get.php?username=sofa&password=cushion&type=m3u_plus";
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        // Riverside (p0, an Xtream login), then Garden (p1, an M3U address with a login in it) and Attic (p2).
        MadeUpGuide.load(app);
        Sources.put(app, "", "Garden", new Source(Source.M3U, GARDEN, "", null, null, null));
        Sources.put(app, "", "Attic", new Source(Source.XTREAM, null, null, "http://attic.example:8080", "attic", "rafters-9"));
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
        PlaylistStatus.clear(app);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        MadeUpGuide.unload(app);
        GuideScreen.forgetList();
        tv = null;
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private SettingsScreen open(String page) {
        TvActivity a = tv.get();
        a.push(new SettingsScreen(a, page));
        idle();
        return (SettingsScreen) a.top();
    }

    private static RowList.Row row(List<RowList.Row> rows, String tag) {
        for (RowList.Row r : rows) if (tag.equals(r.tag)) return r;
        return null;
    }

    /** The playlists' names as Settings › Playlists lists them (its first rows). */
    private static List<String> playlists(SettingsScreen set) {
        List<String> out = new ArrayList<>();
        for (RowList.Row r : set.rows("playlists")) {
            if (r.tag instanceof String && ((String) r.tag).startsWith("page:playlist:")) out.add(r.title);
        }
        return out;
    }

    private static List<String> ids(List<Sources.Entry> l) {
        List<String> out = new ArrayList<>();
        for (Sources.Entry e : l) out.add(e.id);
        return out;
    }

    private static String all(List<RowList.Row> rows) {
        StringBuilder b = new StringBuilder();
        for (RowList.Row r : rows) b.append(r.title).append('\n').append(r.value).append('\n');
        return b.toString();
    }

    @Test public void eachPlaylistsLineSaysHowItsLastRefreshWent() {
        long now = System.currentTimeMillis();
        PlaylistStatus.note(app, "p0", PlaylistStatus.read("Active", now + 200 * DAY), now, now);
        PlaylistStatus.note(app, "p1", PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now - 3 * HOUR, now);
        PlaylistStatus.note(app, "p2", PlaylistStatus.failed(PlaylistStatus.NONE, 0, 0, "", 0), now - 3 * HOUR, now);
        SettingsScreen set = open("playlists");
        List<RowList.Row> rows = set.rows("playlists");
        RowList.Row riverside = row(rows, "page:playlist:p0"), garden = row(rows, "page:playlist:p1"), attic = row(rows, "page:playlist:p2");
        assertEquals("Riverside", riverside.title);
        assertTrue(riverside.value, riverside.value.startsWith("Refreshed "));
        assertFalse(riverside.dot);
        assertTrue(garden.value, garden.value.startsWith("Couldn't refresh: the server didn't answer  ·  Channels from "));
        assertTrue(garden.dot);
        assertEquals("Login refused: it may have changed", attic.value);
        assertTrue(attic.dot);
        // Settings' own list: the dot on Playlists.
        assertTrue(row(set.rows(SettingsScreen.ROOT), "page:playlists").dot);
        // Nothing of a login is on the page.
        String words = all(rows);
        assertFalse(words, words.contains("cushion") || words.contains("rafters") || words.contains("username="));
        // A playlist's own page: how it is first; OK on a problem opens the page to put it right.
        List<RowList.Row> page = set.rows("playlist:p2");
        assertEquals("Status", page.get(0).title);
        assertEquals("Login refused: it may have changed", page.get(0).value);
        assertNotNull(row(page, "page:playlist.edit:p2"));
        set.open("playlist:p2");
        idle();
        set.chosen(null, page.get(0));
        idle();
        assertTrue(set.on("playlist.edit:p2"));
        // One that is fine: its status is only said.
        assertEquals("info:status", set.rows("playlist:p0").get(0).tag);
        // All well again: no dot anywhere.
        PlaylistStatus.note(app, "p1", PlaylistStatus.read("", 0), 0, now);
        PlaylistStatus.note(app, "p2", PlaylistStatus.read("Active", now + 200 * DAY), 0, now);
        assertFalse(row(set.rows("playlists"), "page:playlist:p1").dot);
        assertFalse(row(set.rows(SettingsScreen.ROOT), "page:playlists").dot);
        // One with nothing known of it yet says what it is, and its page has no status to give.
        PlaylistStatus.forget(app, "p0");
        assertEquals("Xtream Codes · provider.example:8080", row(set.rows("playlists"), "page:playlist:p0").value);
        assertEquals("info:kind", set.rows("playlist:p0").get(0).tag);
    }

    @Test public void aSubscriptionAboutToEndIsAQuietLine() {
        long now = System.currentTimeMillis();
        PlaylistStatus.note(app, "p0", PlaylistStatus.read("Active", now + 5 * DAY), now, now);
        SettingsScreen set = open("playlists");
        RowList.Row riverside = row(set.rows("playlists"), "page:playlist:p0");
        assertTrue(riverside.value, riverside.value.startsWith("Ends "));
        assertTrue(riverside.value, riverside.value.contains("  ·  Refreshed "));
        assertFalse("no dot: nothing is wrong yet", riverside.dot);
        assertFalse(row(set.rows(SettingsScreen.ROOT), "page:playlists").dot);
    }

    @Test public void aPlaylistIsLiftedAndCarriedUpAndDownTheList() {
        TvActivity a = tv.get();
        SettingsScreen set = open("playlists");
        String print = Sources.fingerprint(app);
        assertEquals(Arrays.asList("Riverside", "Garden", "Attic"), playlists(set));
        // Attic's page, Move playlist: back on the list with Attic lifted, the remote on it.
        set.open("playlist:p2");
        idle();
        RowList.Row move = row(set.rows("playlist:p2"), "do:move");
        assertNotNull(move);
        set.chosen(null, move);
        idle();
        assertTrue(set.on("playlists"));
        assertTrue(set.lifting());
        assertTrue(row(set.rows("playlists"), "page:playlist:p2").lifted);
        assertFalse(row(set.rows("playlists"), "page:playlist:p0").lifted);
        assertEquals(2, set.focusAt());
        // Up carries it; at the top it stays there.
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(Arrays.asList("Riverside", "Attic", "Garden"), playlists(set));
        assertEquals(1, set.focusAt());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(Arrays.asList("Attic", "Riverside", "Garden"), playlists(set));
        assertEquals(0, set.focusAt());
        // Left and Right do nothing while it is lifted, and nothing is kept until it is put down.
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(set.lifting());
        assertTrue(set.on("playlists"));
        assertEquals(Arrays.asList("p0", "p1", "p2"), ids(Sources.list(app)));
        // OK puts it there.
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(set.lifting());
        assertEquals(Arrays.asList("p2", "p0", "p1"), ids(Sources.list(app)));
        assertFalse(row(set.rows("playlists"), "page:playlist:p2").lifted);
        assertEquals(0, set.focusAt());
        assertNotNull("an order of the family's own, for their other devices", Sources.arranged(app));
        // Only how they are listed: nothing is read again for it.
        assertEquals(print, Sources.fingerprint(app));
        // Lifted again, carried down, Back: left where it was.
        set.open("playlist:p2");
        idle();
        set.chosen(null, row(set.rows("playlist:p2"), "do:move"));
        idle();
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(Arrays.asList("Riverside", "Attic", "Garden"), playlists(set));
        press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(set.lifting());
        assertTrue("Back put it down; Settings is still open on the list", set.on("playlists"));
        assertEquals(Arrays.asList("Attic", "Riverside", "Garden"), playlists(set));
        assertEquals(Arrays.asList("p2", "p0", "p1"), ids(Sources.list(app)));
    }

    @Test public void onePlaylistAloneHasNowhereToMove() {
        Sources.remove(app, "p1");
        Sources.remove(app, "p2");
        SettingsScreen set = open("playlists");
        assertNull(row(set.rows("playlist:p0"), "do:move"));
        assertNotNull(row(set.rows("playlist:p0"), "page:playlist.edit:p0"));
    }

    @Test public void theEditPageShowsAPasswordAsDotsAndAnAddressByItsServer() {
        SettingsScreen set = open("playlist.edit:p2");
        assertTrue(set.on("playlist.edit:p2"));
        assertEquals("Edit Attic", set.lists().title("playlist.edit:p2"));
        List<RowList.Row> rows = set.rows("playlist.edit:p2");
        assertEquals("Attic", row(rows, "type:name").value);
        assertEquals("http://attic.example:8080", row(rows, "type:server").value);
        assertEquals("attic", row(rows, "type:user").value);
        assertEquals("•••••••••", row(rows, "type:pass").value);
        assertFalse(all(rows), all(rows).contains("rafters"));
        assertEquals(Boolean.FALSE, row(rows, "tog:reveal").toggle);
        assertEquals("Nothing has been changed", row(rows, "do:save").value);
        // Hidden, the password is typed afresh: what is kept is never put in the keyboard's field.
        assertEquals("", set.lists().value("pe:pass"));
        assertEquals("attic", set.lists().value("pe:user"));
        // Show password: there on the page and in the field.
        set.chosen(null, row(rows, "tog:reveal"));
        rows = set.rows("playlist.edit:p2");
        assertEquals("rafters-9", row(rows, "type:pass").value);
        assertEquals("rafters-9", set.lists().value("pe:pass"));
        // A password typed: the login is checked first.
        set.previewTyped("pe:pass", "joists-4");
        rows = set.rows("playlist.edit:p2");
        assertEquals("joists-4", row(rows, "type:pass").value);
        assertEquals("The login is checked first", row(rows, "do:save").value);
        // Nothing is kept until Save changes.
        assertEquals("rafters-9", Sources.get(app, "p2").source.pass);
    }

    @Test public void anM3uAddressWithALoginInItIsShownByItsServerAlone() {
        SettingsScreen set = open("playlist.edit:p1");
        List<RowList.Row> rows = set.rows("playlist.edit:p1");
        assertEquals("http://lists.example/…", row(rows, "type:url").value);
        assertEquals("Optional: the playlist's own is used", row(rows, "type:guide").value);
        assertFalse(all(rows), all(rows).contains("cushion") || all(rows).contains("username="));
        // Hidden, it is typed afresh; and nothing typed leaves the address as it was.
        assertEquals("", set.lists().value("pe:url"));
        set.previewTyped("pe:url", "http://");
        assertEquals("Nothing has been changed", row(set.rows("playlist.edit:p1"), "do:save").value);
        // Shown in full when the family asks.
        set.chosen(null, row(rows, "tog:reveal"));
        assertEquals(GARDEN, row(set.rows("playlist.edit:p1"), "type:url").value);
        assertEquals(GARDEN, set.lists().value("pe:url"));
        assertEquals(GARDEN, Sources.get(app, "p1").source.m3uUrl);
    }

    @Test public void aNameAloneIsSavedAtOnce() {
        SettingsScreen set = open("playlist.edit:p2");
        set.rows("playlist.edit:p2");
        set.previewTyped("pe:name", "Loft");
        RowList.Row save = row(set.rows("playlist.edit:p2"), "do:save");
        assertEquals("Only its name has changed", save.value);
        set.chosen(null, save);
        idle();
        Sources.Entry e = Sources.get(app, "p2");
        assertEquals("Loft", e.name);
        assertEquals("attic", e.source.user);
        assertEquals("rafters-9", e.source.pass);
        assertEquals(Arrays.asList("p0", "p1", "p2"), ids(Sources.list(app)));
        assertTrue("back on the playlist's page", set.on("playlist:p2"));
        assertEquals("Saved.", ShadowToast.getTextOfLatestToast());
        assertEquals("Loft", set.rows("playlists").get(2).title);
    }

    @Test public void aLoginWithSomethingMissingIsNotTried() {
        SettingsScreen set = open("playlist.edit:p1");
        set.rows("playlist.edit:p1");
        // (An address can't be emptied by typing nothing; a name can.)
        set.previewTyped("pe:name", "");
        set.chosen(null, row(set.rows("playlist.edit:p1"), "do:save"));
        idle();
        assertTrue(set.on("playlist.edit:p1"));
        assertEquals("Garden", Sources.get(app, "p1").name);
    }
}
