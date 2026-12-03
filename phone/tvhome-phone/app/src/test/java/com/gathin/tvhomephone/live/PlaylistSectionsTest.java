package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * The phone as the TV (the family: "if I have multiple playlists, make them separated, similar to how TiviMate does it.
 * Give me the option to show and hide each playlist"): Live TV's categories panel lists each playlist's own categories
 * under its name, one playlist with no sections as before; Show in Homefield hides a playlist's channels from every list
 * (kept, back at once), never the last one shown.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlaylistSectionsTest {
    private Context app;

    @After public void after() {
        if (app != null) Sources.clear(app);
    }

    private static List<String> rows(List<String[]> items) {
        List<String> out = new ArrayList<>();
        for (String[] it : items) out.add((it.length > 3 ? it[3] + ": " : "") + it[1]);
        return out;
    }

    @Test public void theCategoriesUnderEachPlaylist() {
        Map<String, String> sections = new HashMap<>();
        sections.put("UK | News", "Riverside");
        sections.put("UK | Movies", "Riverside");
        sections.put("Hilltop Sport", "Hilltop");
        List<String> groups = Arrays.asList("Hilltop Sport", "UK | News", "UK | Movies");
        List<String[]> items = CategoryPanel.items("Favourites", "All", "Recent", "Sport", groups, Collections.<String>emptySet(),
                Collections.<String>emptyList(), sections, Arrays.asList("Riverside", "Hilltop"));
        List<String> r = rows(items);
        assertEquals(Arrays.asList(Library.FAVOURITES, Library.ALL, Library.RECENT, SportGuide.GROUP,
                "Riverside: UK | News", "Riverside: UK | Movies", "Hilltop: Hilltop Sport"), r);
        // One playlist: as before, no names.
        List<String[]> one = CategoryPanel.items("Favourites", "All", "Recent", "Sport", groups, Collections.<String>emptySet(),
                Collections.<String>emptyList(), sections, Collections.singletonList("Riverside"));
        for (String[] it : one) assertTrue(it.length <= 3);
    }

    @Test public void showAndHideEachPlaylist() {
        app = RuntimeEnvironment.getApplication();
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.XTREAM, null, null, "http://provider.invalid:8080", "family", "test"));
        Sources.put(app, "p1", "Hilltop", new Source(Source.XTREAM, null, null, "http://other.invalid:8080", "family", "test"));
        assertTrue(Sources.shown(app, "p1"));
        assertTrue(Sources.setShown(app, "p1", false));
        assertFalse(Sources.shown(app, "p1"));
        assertEquals(1, Sources.visible(app).size());
        assertEquals("p0", Sources.visible(app).get(0).id);
        assertFalse("never the last one shown", Sources.setShown(app, "p0", false));
        // The channels: Hilltop's out of the lists, kept.
        List<Channel> raw = Arrays.asList(ch("r:1", "Lantern One HD", "UK | News"), ch("p1:h:1", "Meadow Sport", "Hilltop Sport"));
        List<String> keys = new ArrayList<>();
        for (Channel c : Library.shownOnly(raw, Sources.hidden(app))) keys.add(c.key);
        assertEquals(Collections.singletonList("r:1"), keys);
        assertEquals("all of them when every one would be hidden", 2, Library.shownOnly(raw, new HashSet<>(Arrays.asList("p0", "p1"))).size());
        assertTrue(Sources.setShown(app, "p1", true));
        assertEquals(2, Sources.visible(app).size());
    }

    private static Channel ch(String key, String name, String group) {
        return new Channel(key, name, group, "", "http://provider.invalid/live/" + key + ".ts", "", null, null, 0);
    }
}
