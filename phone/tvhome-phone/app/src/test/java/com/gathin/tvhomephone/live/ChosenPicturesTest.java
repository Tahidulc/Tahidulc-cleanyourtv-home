package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFetch;
import com.gathin.broadcast.PicSources;
import com.gathin.broadcast.SkyListing;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * The phone's programme pictures the same on every version of a channel (Sky Sports Main Event UHD and HD, one with a
 * weak guide icon of its own, both Sky's picture), and the family's own: a picture chosen by hand shown first on every
 * version, for this programme or every time the show is on (any channel), until reset; a changed preference changing
 * which source is shown. Sky's pages made up (PicFetch.fake): nothing is asked of anyone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ChosenPicturesTest {
    private static final long NOW = System.currentTimeMillis();
    private Context c;
    private final Channel uhd = new Channel("p:1", "Sky Sports Main Event UHD", "UK | Sports", "", "http://example.invalid/1", "", "", "", 401);
    private final Channel hd = new Channel("p:2", "Sky Sports Main Event HD", "UK | Sports", "", "http://example.invalid/2", "", "", "", 402);
    private final Channel c4 = new Channel("p:3", "UK: Channel 4 HD", "UK | Entertainment", "", "http://example.invalid/3", "", "", "", 104);
    private final Channel more4 = new Channel("p:4", "More4", "UK | Entertainment", "", "http://example.invalid/4", "", "", "", 118);

    @Before public void setUp() throws Exception {
        c = RuntimeEnvironment.getApplication();
        Map<String, String> pages = new HashMap<>();
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4002").put("t", "SkySpMainEvHD").put("sf", "HD"))).toString());
        long t = NOW / 1000;
        JSONArray events = new JSONArray()
                .put(new JSONObject().put("st", t - 1800).put("d", 7200).put("t", "Live: Arsenal v Chelsea").put("programmeuuid", "made-up-1"));
        for (String date : new String[]{day(NOW - 1800_000L), day(NOW + 5400_000L)}) {
            pages.put(String.format(SkyListing.SCHEDULE, date, "4002"), new JSONObject().put("schedule", new JSONArray()
                    .put(new JSONObject().put("sid", "4002").put("events", events))).toString());
        }
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        //noinspection ResultOfMethodCallIgnored
        new File(new File(c.getFilesDir(), "live"), "picture-choices.tsv").delete();
        PicturePrefs.forgetForTests();
        ProgArt.newSessionForTests(c);
    }

    @After public void tearDown() {
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
        PicturePrefs.choices(c).clear();
        PicturePrefs.save(c);
        if (!PicChoice.Prefs.DEFAULT.equals(PicturePrefs.prefs(c))) ProgArt.prefsChanged(c, PicChoice.Prefs.DEFAULT);
        PicturePrefs.forgetForTests();
        ProgArt.newSessionForTests(c);
    }

    private static String day(long at) {
        return java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
    }

    private Guide.Schedule game(String guidePicture) {
        com.gathin.broadcast.PicLinks.Builder links = new com.gathin.broadcast.PicLinks.Builder();
        Guide.Builder b = new Guide.Builder();
        if (guidePicture == null) b.add(NOW - 1800_000L, NOW + 5400_000L, "Live: Arsenal v Chelsea", "");
        else b.add(NOW - 1800_000L, NOW + 5400_000L, "Live: Arsenal v Chelsea", "", links.add(guidePicture));
        return b.build(links.build());
    }

    private static Guide.Schedule show(long at) {
        Guide.Builder b = new Guide.Builder();
        b.add(at, at + 3600_000L, "Gogglebox", "");
        return b.build();
    }

    private String await(Channel ch, Guide.Schedule s) throws Exception {
        String url = null;
        for (int k = 0; k < 200 && url == null; k++) {
            url = ProgArt.of(c, ch, s, 0);
            if (url == null) {
                Thread.sleep(30);
                shadowOf(Looper.getMainLooper()).idle();
            }
        }
        assertNotNull(ch.name, url);
        return url;
    }

    private static String first(String chain) {
        return PicSources.parts(chain).get(0);
    }

    @Test public void theHdAndUhdVersionsGiveTheSamePicture() throws Exception {
        assertEquals(ProgArt.keyOf(hd, game(null), 0), ProgArt.keyOf(uhd, game(null), 0));
        String sky = SkyListing.picture("made-up-1", ProgArt.WIDTH);
        // The UHD version's guide has a weak picture of its own; Sky's still first, as on the HD version.
        String a = await(uhd, game("https://img.invalid/epg/uhd-guide-icon.png"));
        String b = await(hd, game(null));
        assertEquals(sky, first(a));
        assertEquals(sky, first(b));
        // And the other way round, from a new start (nothing kept in memory).
        ProgArt.newSessionForTests(c);
        assertEquals(sky, first(await(hd, game(null))));
        assertEquals(sky, first(await(uhd, game("https://img.invalid/epg/uhd-guide-icon.png"))));
    }

    @Test public void aGuideTitleWordedOtherwiseStillGetsSkysPictureBeforeTheGuidesOwn() throws Exception {
        // The guide calls Sky's "Live: Arsenal v Chelsea" "Premier League Football", with an icon of its own.
        String icon = "https://img.invalid/epg/plf-icon.png";
        com.gathin.broadcast.PicLinks.Builder links = new com.gathin.broadcast.PicLinks.Builder();
        Guide.Builder b = new Guide.Builder();
        b.add(NOW - 1800_000L, NOW + 5400_000L, "Premier League Football", "", links.add(icon));
        Guide.Schedule s = b.build(links.build());
        List<String> got = PicSources.parts(await(hd, s));
        assertEquals(SkyListing.picture("made-up-1", ProgArt.WIDTH), got.get(0));
        assertEquals(icon, got.get(1));
        // Kept under the new way of looking on Sky's family (what was kept before looked for again once), as before elsewhere.
        assertTrue(ProgArt.keyOf(hd, s, 0).endsWith("|v4"));
        assertTrue(ProgArt.keyOf(c4, show(NOW), 0).endsWith("|v3"));
    }

    @Test public void aChosenPictureBeatsTheAutomaticOneOnEveryVersion() throws Exception {
        Guide.Schedule onUhd = game(null), onHd = game(null);
        String auto = await(hd, onHd);
        String mine = "https://img.invalid/mine.jpg";
        ProgArt.choose(c, uhd, onUhd, 0, mine, PicChoice.GUIDE, PicChoice.THIS_AIRING);
        assertTrue(ProgArt.chosen(c, hd, onHd, 0));
        assertEquals(mine, first(await(hd, onHd)));
        assertEquals(mine, first(await(uhd, onUhd)));
        assertTrue(PicSources.parts(await(hd, onHd)).contains(first(auto)));
    }

    @Test public void everyTimeTheShowIsOnAppliesOnOtherChannels() throws Exception {
        String mine = "https://img.invalid/gogglebox-mine.jpg";
        Guide.Schedule tonight = show(NOW), later = show(NOW + 3 * 3600_000L);
        ProgArt.choose(c, c4, tonight, 0, mine, PicChoice.SKY, PicChoice.EVERY_TIME);
        assertEquals(mine, first(await(c4, tonight)));
        assertEquals(mine, first(await(more4, later)));
        assertFalse(ProgArt.chosen(c, hd, game(null), 0));
    }

    @Test public void resetGoesBackToAutomatic() throws Exception {
        Guide.Schedule s = game(null);
        String auto = await(hd, s);
        ProgArt.choose(c, hd, s, 0, "https://img.invalid/mine.jpg", PicChoice.GUIDE, PicChoice.THIS_AIRING);
        assertEquals("https://img.invalid/mine.jpg", first(await(uhd, game(null))));
        assertTrue(ProgArt.reset(c, uhd, s, 0));
        assertFalse(ProgArt.chosen(c, hd, s, 0));
        assertEquals(auto, await(hd, s));
        assertFalse(ProgArt.reset(c, uhd, s, 0));
    }

    @Test public void thePreferenceOrderChangesTheSourceShown() throws Exception {
        String guide = "https://img.invalid/epg/hd-still.jpg";
        String sky = SkyListing.picture("made-up-1", ProgArt.WIDTH);
        assertEquals(sky, first(await(hd, game(guide))));
        ProgArt.prefsChanged(c, PicChoice.Prefs.of(PicChoice.GUIDE_FIRST, ""));
        assertEquals(PicChoice.GUIDE_FIRST, PicturePrefs.prefs(c).preset);
        assertEquals(guide, first(await(hd, game(guide))));
        ProgArt.prefsChanged(c, PicChoice.Prefs.of(PicChoice.BROADCASTERS, ""));
        assertEquals(sky, first(await(hd, game(guide))));
    }
}
