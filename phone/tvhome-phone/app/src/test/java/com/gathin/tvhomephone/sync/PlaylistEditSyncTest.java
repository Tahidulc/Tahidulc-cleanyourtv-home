package com.gathin.tvhomephone.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.live.Source;
import com.gathin.tvhomephone.live.Sources;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A playlist's login changed, and the playlists put in another order, as the family's other devices get them: in the
 * playlists' own items and nothing else. The one edited stays the playlist it was on every device (its id here, so its
 * channels' favourites and history), and the order is one item no device reads as a playlist. The hosts and logins
 * here are invented.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlaylistEditSyncTest {
    private static final Source XTREAM = new Source("xtream", "", "", "http://iptv.example.invalid:8080", "harbourfamily", "s3cret-Pass");
    private static final Source MOVED = new Source("xtream", "", "", "http://iptv.example.invalid:8080", "harbour2027", "n3w-Pass");
    private static final Source M3U = new Source("m3u", "http://lists.example.invalid/family.m3u", "", "", "", "");
    private Context c;

    @Before public void fresh() {
        c = RuntimeEnvironment.getApplication();
        Sources.clear(c);
        for (String p : new String[]{"sync_store", "sync_live_sent", "sync_live_base", "sync_kinds", "sync_resume_tried", "subtitles",
                "live_picks", "live_groups", "live_hidden"}) {
            c.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private void sync() {
        if (LiveSync.apply(c, true)) LiveSync.export(c);
        LiveSync.export(c);
    }

    private static JSONObject only(List<JSONObject> items, String key) {
        for (JSONObject it : items) if (key.equals(it.optString("key"))) return it;
        return null;
    }

    private List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Sources.Entry e : Sources.list(c)) out.add(e.id);
        return out;
    }

    @Test public void aLoginChangedHereGoesOutUnderItsNewKeyNamingTheOldOne() {
        Sources.Entry family = Sources.put(c, null, "Family", XTREAM);
        sync();
        String before = LiveSync.keyOf(XTREAM);
        String after = LiveSync.keyOf(MOVED);
        assertFalse(before.equals(after));
        Sources.Entry kept = Sources.put(c, family.id, "Family", MOVED);
        assertEquals("the playlist it was, not a new one", family.id, kept.id);
        assertEquals(1, Sources.list(c).size());
        // What was changed here is put in before anything is taken (as a sync does).
        LiveSync.export(c);
        JSONObject data = SyncStore.get(c, LiveSync.PLAYLIST, after);
        assertNotNull(data);
        assertEquals(Arrays.asList(before), LiveSync.wasOf(data));
        // The old key is gone from what the family holds, so no device keeps a second copy under it.
        assertNull(SyncStore.get(c, LiveSync.PLAYLIST, before));
        assertTrue(only(SyncStore.items(c, LiveSync.PLAYLIST), before).optBoolean("deleted"));
    }

    @Test public void aPasswordChangedAloneKeepsTheKeyAndSendsTheNewPassword() {
        Sources.Entry family = Sources.put(c, null, "Family", XTREAM);
        sync();
        Source again = new Source("xtream", "", "", XTREAM.server, XTREAM.user, "an0ther-Pass");
        Sources.put(c, family.id, "Family", again);
        LiveSync.export(c);
        JSONObject data = SyncStore.get(c, LiveSync.PLAYLIST, LiveSync.keyOf(XTREAM));
        assertNotNull(data);
        assertEquals("an0ther-Pass", data.optString("pass"));
        assertTrue(LiveSync.wasOf(data).isEmpty());
    }

    @Test public void aLoginChangedElsewhereChangesThePlaylistHereWhereItIs() throws Exception {
        Sources.put(c, null, "Lists", M3U);
        Sources.Entry family = Sources.put(c, null, "Family", XTREAM);
        sync();
        long at = System.currentTimeMillis() + 1000;
        String before = LiveSync.keyOf(XTREAM);
        String after = LiveSync.keyOf(MOVED);
        // As the tablet sends it: the old key's tombstone first, then the playlist under its new key.
        SyncStore.merge(c, new JSONArray()
                .put(SyncStore.item(LiveSync.PLAYLIST, before, new JSONObject(), at, true, "Tablet"))
                .put(SyncStore.item(LiveSync.PLAYLIST, after, LiveSync.playlistData("Family", MOVED, Arrays.asList(before)), at, false, "Tablet")));
        LiveSync.apply(c, true);
        List<Sources.Entry> here = Sources.list(c);
        assertEquals("changed where it is: not removed and added again", 2, here.size());
        Sources.Entry got = Sources.get(c, family.id);
        assertNotNull(got);
        assertEquals(MOVED.user, got.source.user);
        assertEquals(MOVED.pass, got.source.pass);
        assertEquals(Arrays.asList(before), got.was);
        // Not sent back as a change made here.
        LiveSync.export(c);
        assertEquals("Tablet", only(SyncStore.items(c, LiveSync.PLAYLIST), after).optString("from"));
    }

    @Test public void theOrderGoesOutOnlyOnceSomeoneArrangedThem() {
        Sources.Entry a = Sources.put(c, null, "Family", XTREAM);
        Sources.Entry b = Sources.put(c, null, "Lists", M3U);
        sync();
        assertNull("nothing arranged, nothing sent", SyncStore.get(c, LiveSync.PLAYLIST, LiveSync.ORDER));
        assertTrue(Sources.reorder(c, Arrays.asList(b.id, a.id)));
        assertEquals(Arrays.asList(b.id, a.id), ids());
        LiveSync.export(c);
        JSONObject order = SyncStore.get(c, LiveSync.PLAYLIST, LiveSync.ORDER);
        assertNotNull(order);
        assertEquals(Arrays.asList(LiveSync.keyOf(M3U), LiveSync.keyOf(XTREAM)), LiveSync.orderOf(order));
        // The two playlists are still two: the order's item is no playlist.
        assertEquals(2, Sources.list(c).size());
    }

    @Test public void theFamilysOrderIsTakenHereAndAPlaylistOnlyThisDeviceHasStays() throws Exception {
        Sources.Entry a = Sources.put(c, null, "Family", XTREAM);
        Sources.Entry b = Sources.put(c, null, "Lists", M3U);
        sync();
        long at = System.currentTimeMillis() + 1000;
        SyncStore.merge(c, new JSONArray().put(SyncStore.item(LiveSync.PLAYLIST, LiveSync.ORDER,
                LiveSync.orderData(Arrays.asList(LiveSync.keyOf(M3U), LiveSync.keyOf(XTREAM))), at, false, "Tablet")));
        LiveSync.apply(c, true);
        assertEquals(Arrays.asList(b.id, a.id), ids());
        // The playlists keep their ids (and so their channels' keys): only how they are listed changed.
        assertEquals(XTREAM.user, Sources.get(c, a.id).source.user);
        LiveSync.export(c);
        assertEquals("Tablet", only(SyncStore.items(c, LiveSync.PLAYLIST), LiveSync.ORDER).optString("from"));
    }

    @Test public void anOrderThatMissesOrRepeatsAPlaylistIsRefused() {
        Sources.Entry a = Sources.put(c, null, "Family", XTREAM);
        Sources.Entry b = Sources.put(c, null, "Lists", M3U);
        assertFalse(Sources.reorder(c, Arrays.asList(b.id)));
        assertFalse(Sources.reorder(c, Arrays.asList(b.id, b.id)));
        assertFalse(Sources.reorder(c, Arrays.asList(b.id, a.id, "p9")));
        assertEquals(Arrays.asList(a.id, b.id), ids());
    }
}
