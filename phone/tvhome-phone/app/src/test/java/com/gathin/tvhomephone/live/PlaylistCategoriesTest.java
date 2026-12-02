package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.FamilyProvider;
import com.gathin.broadcast.VodRows;
import com.gathin.tvhomephone.watch.Lists;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Watch's Movies, TV shows and Discover from the playlist's own categories (VodShelves, Lists): a made-up Xtream provider
 * with three film categories, one for adults and two series ones, read as a real one is. Movies is exactly its three
 * film categories in its order, TV shows its two series ones, Discover only those beside Continue watching and My list;
 * the adult one never shows; a title from it plays from the playlist and from the family's TorBox, and TorBox is looked
 * in only for the title opened.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class PlaylistCategoriesTest {
    private FakeHttp http;
    private Context app;

    private static final String VOD_CATEGORIES = "[{\"category_id\":\"11\",\"category_name\":\"Action Movies\"},"
            + "{\"category_id\":\"66\",\"category_name\":\"XXX Adults\"},{\"category_id\":\"12\",\"category_name\":\"Family Films\"},"
            + "{\"category_id\":\"13\",\"category_name\":\"Comedy\"}]";
    private static final String SERIES_CATEGORIES = "[{\"category_id\":\"21\",\"category_name\":\"Crime Drama\"},"
            + "{\"category_id\":\"22\",\"category_name\":\"Kids TV\"}]";
    private static final String VOD_STREAMS = "[{\"stream_id\":101,\"name\":\"EN - Ember Road (2018)\",\"category_id\":\"11\",\"stream_icon\":\"http://pics.invalid/101.jpg\",\"container_extension\":\"mkv\",\"tmdb\":\"\"},"
            + "{\"stream_id\":102,\"name\":\"EN - Iron Bay (2019)\",\"category_id\":\"11\"},"
            + "{\"stream_id\":104,\"name\":\"Late Velvet (2020)\",\"category_id\":\"66\"},"
            + "{\"stream_id\":105,\"name\":\"Paper Kites (2022)\",\"category_id\":\"12\"},"
            + "{\"stream_id\":107,\"name\":\"Lantern Street (2015)\",\"category_id\":\"13\"}]";
    private static final String SERIES = "[{\"series_id\":201,\"name\":\"Signal Lost\",\"category_id\":\"21\",\"cover\":\"\"},"
            + "{\"series_id\":203,\"name\":\"Fern & Fable\",\"category_id\":\"22\",\"cover\":\"\"}]";

    @Before public void provider() throws Exception {
        app = QuickUpdatesTest.libraryContext();
        http = new FakeHttp(20, 0, 0, 0);
        String json = "application/json";
        http.put(FamilyProvider.api(null), FamilyProvider.account(System.currentTimeMillis()), json, true);
        http.put(FamilyProvider.api("get_vod_categories"), VOD_CATEGORIES.getBytes(StandardCharsets.UTF_8), json, true);
        http.put(FamilyProvider.api("get_series_categories"), SERIES_CATEGORIES.getBytes(StandardCharsets.UTF_8), json, true);
        http.put(FamilyProvider.api("get_vod_streams"), VOD_STREAMS.getBytes(StandardCharsets.UTF_8), json, true);
        http.put(FamilyProvider.api("get_series"), SERIES.getBytes(StandardCharsets.UTF_8), json, true);
        Vod.clear(app);
        new File(app.getFilesDir(), "vod_categories.json").delete();
        VodShelves.forget();
        Sources.clear(app);
        Sources.put(app, "", "Family", new Source(Source.XTREAM, "", "", http.base(), FamilyProvider.USER, FamilyProvider.PASS));
        assertTrue(VodShelves.refresh(app));
    }

    @After public void after() throws Exception {
        TorBox.forget(app);
        Sources.clear(app);
        Vod.clear(app);
        http.close();
    }

    private static List<String> names(List<Lists.Spec> specs) {
        List<String> out = new ArrayList<>();
        for (Lists.Spec s : specs) out.add(s.name);
        return out;
    }

    @Test public void moviesAndTvShowsAreExactlyThePlaylistsCategoriesInItsOrder() {
        assertEquals(Arrays.asList("Action Movies", "Family Films", "Comedy"), names(Lists.section(app, 1)));
        assertEquals(Arrays.asList("Crime Drama", "Kids TV"), names(Lists.section(app, 2)));
        // A category's titles, in the provider's order, with the playlist's poster and the year from the name.
        String id = Sources.inUse(app).get(0).id;
        List<VodShelves.Row> action = VodShelves.titles(app, id, false, "Action Movies");
        assertEquals(2, action.size());
        assertEquals("Ember Road", action.get(0).name);
        assertEquals("2018", action.get(0).year);
        assertEquals("http://pics.invalid/101.jpg", action.get(0).poster);
        assertEquals("Iron Bay", action.get(1).name);
    }

    @Test public void discoverIsOnlyThoseCategoriesBesideTheFamilysOwnLists() {
        assertEquals(Arrays.asList("Continue watching", "My list", "Action Movies", "Crime Drama", "Family Films", "Kids TV", "Comedy"),
                names(Lists.section(app, 0)));
    }

    @Test public void adultCategoriesStayHidden() {
        for (int s = 0; s < 3; s++) for (String n : names(Lists.section(app, s))) assertFalse(n, n.contains("XXX"));
        // Read, but never shown.
        boolean read = false;
        for (VodRows.Cat k : VodShelves.cached(app)) read |= k.name.equals("XXX Adults");
        assertTrue(read);
        // A live group the family hid by the same name stays hidden here too.
        Groups.setHidden(app, "Comedy", true);
        assertFalse(names(Lists.section(app, 1)).contains("Comedy"));
        Groups.setHidden(app, "Comedy", false);
    }

    @Test public void aPlaylistFilmPlaysFromThePlaylistAndTorBoxWhichWaitsForItsPage() {
        TorBox.setKey(app, "made-up-test-key");
        List<TorBox.File> lib = new ArrayList<>();
        lib.add(new TorBox.File("torrent", 901, 1, "Ember.Road.2018.1080p.WEB-DL.mkv", "Ember.Road.2018.1080p.WEB-DL.mkv",
                "Ember.Road.2018.1080p.WEB-DL", 6L << 30));
        TorBox.useLibraryForTests(app, lib);
        int before = TorBox.LOOKUPS.get();
        // Every list read: TorBox not looked in for any of their titles.
        for (int s = 0; s < 3; s++) Lists.section(app, s);
        String id = Sources.inUse(app).get(0).id;
        VodShelves.titles(app, id, false, "Action Movies");
        assertEquals(before, TorBox.LOOKUPS.get());
        // Its page opened: the playlist's stream and TorBox's copy.
        Vod.Item it = Vod.find(app, "Ember Road", null, "2018", 0, false);
        assertEquals(before + 1, TorBox.LOOKUPS.get());
        assertNotNull(it);
        List<String[]> plays = it.plays();
        assertEquals(2, plays.size());
        boolean torbox = false, playlist = false;
        for (String[] p : plays) {
            torbox |= TorBox.ours(p[0]);
            playlist |= p[0].contains("x:movie:101");
        }
        assertTrue(torbox);
        assertTrue(playlist);
    }

    @Test public void theSharedRowsArePure() {
        assertTrue(VodRows.adult("XXX Adults"));
        assertTrue(VodRows.adult("18+ Movies"));
        assertTrue(VodRows.adult("FOR ADULTS"));
        assertFalse(VodRows.adult("Adventure"));
        assertFalse(VodRows.adult("Family Films"));
        List<VodRows.Cat> two = Arrays.asList(new VodRows.Cat("p0", "Riverside", "Action", false, 3),
                new VodRows.Cat("p1", "Hilltop", "Drama", false, 2), new VodRows.Cat("p1", "Hilltop", "Empty", false, 0));
        List<VodRows.Cat> shown = VodRows.shown(two, n -> false);
        assertEquals(2, shown.size());
        assertTrue(VodRows.several(shown));
        assertEquals("Hilltop · Drama", VodRows.label(shown.get(1), true));
    }
}
