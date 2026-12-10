package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A programme's own pictures looked for in the shared order (PicFinder): the guide's own, Sky's episode, Freeview's,
 * Virgin Media's, Sky's series, a game's, then by title; a +1 channel an hour on; never another programme's picture in
 * the same slot, never a placeholder or the channel's logo. Every page made up (PicFetch.fake): nothing is fetched.
 */
public class PicFinderTest {
    static final long T = Catalogues.isoTime("2026-11-25T19:00:00Z"), H = 3600_000L;
    private final Map<String, String> pages = new HashMap<>();

    @Before public void pages() throws Exception {
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4002").put("t", "SkySpMainEvHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3007").put("t", "BBC One NW HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4075").put("t", "Channel 4 HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3809").put("t", "U&Dave HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3625").put("t", "TNTSports1 HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4053").put("t", "Sky Atlantic HD").put("sf", "HD"))).toString());
        sky("4002", event("Live: UCL Goals Show Xtra", T - 2 * H, 2 * H, "ep-goals", "", "series-goals"),
                event("Live: Test Cricket", T, 3 * H, "ep-cricket", "", "series-cricket"),
                event("Live: Arsenal v Chelsea", T + 3 * H, 2 * H, "ep-game", "", ""));
        sky("3625", event("Live: Premiership Rugby: Bath v Saracens", T, 2 * H + 15 * 60_000L, "ep-rugby", "", "series-rugby"),
                event("TNT Sports Reports", T + 2 * H + 15 * 60_000L, 45 * 60_000L, "ep-reports", "", ""));
        sky("4053", event("The Long Harbour", T, H, "ep-harbour", "", "series-harbour"),
                event("Harbour Extra", T + H, 20 * 60_000L, "ep-extra", "", ""),
                event("Night Film", T + H + 20 * 60_000L, H + 40 * 60_000L, "ep-film", "", ""));
        sky("3007", event("Bargain Hunt", T, H, "ep-bargain", "season-bargain", "series-bargain"),
                event("Escape to the Country", T + H, H, "ep-escape", "", ""));
        sky("4075", event("The Lantern House", T, H, "ep-lantern", "", ""));
        sky("3809", event("Taskmaster", T, H, "ep-task", "", "series-task"));
    }

    @After public void forget() {
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
    }

    private static JSONObject event(String t, long st, long d, String ep, String season, String series) throws Exception {
        JSONObject e = new JSONObject().put("t", t).put("st", st / 1000).put("d", d / 1000).put("programmeuuid", ep);
        if (!season.isEmpty()) e.put("seasonuuid", season);
        if (!series.isEmpty()) e.put("seriesuuid", series);
        return e;
    }

    private void sky(String sid, JSONObject... events) throws Exception {
        JSONArray ev = new JSONArray();
        for (JSONObject e : events) ev.put(e);
        String date = PicFinder.days(T, T + 1).get(0);
        pages.put(String.format(SkyListing.SCHEDULE, date, sid), new JSONObject().put("schedule", new JSONArray()
                .put(new JSONObject().put("sid", sid).put("events", ev))).toString());
    }

    private static String skyPic(String id) {
        return SkyListing.picture(id, 640);
    }

    private static PicFinder.Programme prog(String channel, String title, long start, long stop, String epg) {
        return new PicFinder.Programme(channel, "UK | Entertainment", title, "", "", start, stop, epg, "https://logos.invalid/ch.png");
    }

    private static List<String> parts(PicFinder.Found f) {
        return PicSources.parts(f.chain);
    }

    @Test public void theGuidesOwnThenSkysEpisode() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        PicFinder.Found got = f.find(prog("UK: BBC One North West HD", "Bargain Hunt", T + 2 * 60_000L, T + H, "https://img.invalid/epg/bh.jpg"));
        assertEquals(Arrays.asList("https://img.invalid/epg/bh.jpg", skyPic("ep-bargain")), parts(got));
        assertEquals(PicFinder.EPG, got.source);
        // A placeholder or the channel's own logo given by the guide is passed over.
        got = f.find(prog("UK: BBC One North West HD", "Bargain Hunt", T, T + H, "https://logos.invalid/ch.png"));
        assertEquals(Arrays.asList(skyPic("ep-bargain")), parts(got));
        assertEquals(PicFinder.SKY, got.source);
    }

    @Test public void neverAnotherProgrammesPictureInTheSameSlot() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        PicFinder.Found got = f.find(prog("BBC One HD", "Homes Under the Hammer", T, T + H, ""));
        assertTrue(got.chain, parts(got).isEmpty());
    }

    @Test public void skysPlaceholderGivesWayToFreeviewThenVirginMediaThenSkysSeries() throws Exception {
        PicFetch.fakeMissing.add(skyPic("ep-bargain"));
        long day = Catalogues.dayStart(T);
        pages.put(String.format(Locale.ROOT, Catalogues.FREEVIEW, day), new JSONObject().put("data", new JSONObject().put("programs", new JSONArray()
                .put(new JSONObject().put("title", "BBC ONE Lon").put("events", new JSONArray().put(new JSONObject()
                        .put("main_title", "Bargain Hunt").put("start_time", "2026-11-25T19:00:00+0000").put("duration", "PT1H")
                        .put("image_url", "https://img.invalid/fv/bh")))))).toString());
        PicFinder f = new PicFinder(null, null, 640, 640);
        PicFinder.Found got = f.find(prog("BBC One", "Bargain Hunt", T, T + H, ""));
        assertEquals(Arrays.asList("https://img.invalid/fv/bh?w=800"), parts(got));
        assertEquals(PicFinder.FREEVIEW, got.source);

        // Dave isn't Freeview's here: Virgin Media's picture by the programme's id.
        PicFetch.fakeMissing.add(skyPic("ep-task"));
        pages.put(Catalogues.VIRGIN_CHANNELS, new JSONArray().put(new JSONObject().put("id", "1571").put("name", "U&Dave HD")).toString());
        pages.put(String.format(Catalogues.VIRGIN_SEGMENT, Catalogues.virginSegment(T)), new JSONObject().put("entries", new JSONArray()
                .put(new JSONObject().put("channelId", "1571").put("events", new JSONArray().put(new JSONObject().put("title", "Taskmaster")
                        .put("startTime", T / 1000).put("endTime", (T + H) / 1000).put("id", "crid:~~2F~~2Fmade.up~~2F7,imi:x"))))).toString());
        got = f.find(prog("UK: Dave HD", "Taskmaster", T, T + H, ""));
        assertEquals(Arrays.asList(Catalogues.virginImage("crid:~~2F~~2Fmade.up~~2F7", 640)), parts(got));
        assertEquals(PicFinder.VIRGIN, got.source);

        // Virgin Media has none either: Sky's series picture.
        PicFetch.fakeMissing.add(Catalogues.virginImage("crid:~~2F~~2Fmade.up~~2F7", 640));
        got = new PicFinder(null, null, 640, 640).find(prog("UK: Dave HD", "Taskmaster", T, T + H, ""));
        assertEquals(Arrays.asList(skyPic("series-task")), parts(got));
        assertEquals(PicFinder.SKY_SERIES, got.source);
    }

    @Test public void onARealSkyChannelSkysPictureComesBeforeTheGuidesOwn() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        PicFinder.Found got = f.find(prog("UK: Sky Sports Main Event FHD", "Live: Test Cricket", T, T + 3 * H, "https://img.invalid/epg/c.jpg"));
        assertEquals(Arrays.asList(skyPic("ep-cricket"), "https://img.invalid/epg/c.jpg"), parts(got));
        assertEquals(PicFinder.SKY, got.source);
        // Shown at once the same way (quick), before Sky's picture is checked.
        got = new PicFinder(null, null, 640, 640).quick(prog("UK: Sky Sports Main Event FHD", "Live: Test Cricket", T, T + 3 * H,
                "https://img.invalid/epg/c.jpg"));
        assertEquals(skyPic("ep-cricket"), parts(got).get(0));
        // Any other channel: the guide's own first, as before.
        got = f.find(prog("UK: BBC One North West HD", "Bargain Hunt", T, T + H, "https://img.invalid/epg/bh.jpg"));
        assertEquals("https://img.invalid/epg/bh.jpg", parts(got).get(0));
        assertTrue(PicFinder.skyChannel(Catalogues.channelKey("Sky Atlantic HD")));
        assertFalse(PicFinder.skyChannel(Catalogues.channelKey("BBC One")));
    }

    @Test public void aPlusOneChannelIsItsOwnAnHourOn() {
        PicFinder.Found got = new PicFinder(null, null, 640, 640).find(prog("Channel 4+1 HD", "The Lantern House", T + H, T + 2 * H, ""));
        assertEquals(Arrays.asList(skyPic("ep-lantern")), parts(got));
    }

    @Test public void aGameTakesSkysPictureElseItsOwnFromTheSportsDb() throws Exception {
        PicFinder.Found got = new PicFinder(null, null, 640, 640).find(prog("Sky Sports Main Event", "Live: Arsenal v Chelsea", T + 3 * H,
                T + 5 * H, ""));
        assertEquals(Arrays.asList(skyPic("ep-game")), parts(got));
        PicFetch.fakeMissing.add(skyPic("ep-game"));
        pages.put(String.format(Catalogues.SPORTSDB_EVENTS, "Arsenal_vs_Chelsea"), new JSONObject().put("event", new JSONArray().put(new JSONObject()
                .put("strHomeTeam", "Arsenal").put("strAwayTeam", "Chelsea").put("strTimestamp", "2026-11-25T22:00:00")
                .put("strThumb", "https://img.invalid/tsdb/game.jpg"))).toString());
        got = new PicFinder(null, null, 640, 640).find(prog("Sky Sports Main Event", "Live: Arsenal v Chelsea", T + 3 * H, T + 5 * H, ""));
        assertEquals(Arrays.asList("https://img.invalid/tsdb/game.jpg"), parts(got));
        assertEquals(PicFinder.SPORTSDB, got.source);
    }

    @Test public void onSkysFamilyAGuideTitleWordedOtherwiseStillGetsSkysPicture() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        String icon = "https://img.invalid/epg/icon.jpg";
        // Sky Sports: the guide's "Premier League Football" is Sky's "Live: Arsenal v Chelsea" in the same slot.
        PicFinder.Found got = f.find(prog("UK: Sky Sports Main Event FHD", "Premier League Football", T + 3 * H, T + 5 * H, icon));
        assertEquals(Arrays.asList(skyPic("ep-game"), icon), parts(got));
        assertEquals(PicFinder.SKY, got.source);
        // "UEFA Champions League Goals Show" for Sky's "Live: UCL Goals Show Xtra", starting a few minutes apart.
        got = f.find(prog("Sky Sports Main Event HD", "UEFA Champions League Goals Show", T - 2 * H + 5 * 60_000L, T, ""));
        assertEquals(Arrays.asList(skyPic("ep-goals")), parts(got));
        // TNT Sports (and its old name, BT Sport): the guide's own wording, Sky's picture first, then the guide's.
        for (String ch : new String[]{"UK: TNT Sports 1 HD", "TNT Sports 1 UHD", "BT Sport 1 HD", "|UK| TNT SPORTS 1 FHD"}) {
            got = new PicFinder(null, null, 640, 640).find(prog(ch, "Gallagher Premiership Rugby Union", T, T + 2 * H, icon));
            assertEquals(ch, Arrays.asList(skyPic("ep-rugby"), icon), parts(got));
        }
        // Sky's episode picture its "Image unavailable" card: Sky's series picture, still before the guide's own.
        PicFetch.fakeMissing.add(skyPic("ep-rugby"));
        got = new PicFinder(null, null, 640, 640).find(prog("TNT Sports 1", "Rugby Union", T, T + 2 * H, icon));
        assertEquals(Arrays.asList(skyPic("series-rugby"), icon), parts(got));
        assertEquals(PicFinder.SKY_SERIES, got.source);
    }

    @Test public void theSameTitleIsPreferredOverTheSlot() {
        // The guide's "Harbour Extra" runs on into Sky's film's slot: Sky's programme of the same title (a third of it
        // overlapping) wins over the film, though the film covers most of the guide's slot.
        PicFinder.Found got = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Atlantic HD", "Harbour Extra",
                T + H + 12 * 60_000L, T + 2 * H + 40 * 60_000L, ""));
        assertEquals(Arrays.asList(skyPic("ep-extra")), parts(got));
        // Called otherwise: the film in that slot.
        got = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Atlantic HD", "Movie Night", T + H + 12 * 60_000L,
                T + 2 * H + 40 * 60_000L, ""));
        assertEquals(Arrays.asList(skyPic("ep-film")), parts(got));
    }

    @Test public void aGuideIconLosesToSkyOnSkysFamilyButWinsElsewhere() {
        String icon = "https://img.invalid/epg/icon.jpg";
        PicFinder f = new PicFinder(null, null, 640, 640);
        assertEquals(skyPic("ep-harbour"), parts(f.find(prog("UK: Sky Atlantic HD", "Long Harbour", T, T + H, icon))).get(0));
        assertEquals(skyPic("ep-rugby"), parts(f.find(prog("TNT Sports 1 HD", "Rugby", T, T + 2 * H, icon))).get(0));
        // Not one of Sky's family: the guide's own first, and Sky's only with a title that agrees.
        assertEquals(Arrays.asList(icon, skyPic("ep-task")), parts(f.find(prog("UK: Dave HD", "Taskmaster", T, T + H, icon))));
        assertEquals(Arrays.asList(icon), parts(f.find(prog("UK: Dave HD", "Comedy Panel", T, T + H, icon))));
        assertEquals(Arrays.asList(icon), parts(f.find(prog("Channel 4 HD", "Countdown", T, T + H, icon))));
    }

    @Test public void theFamilysOwnOrderStillWinsOnSkysFamily() {
        String icon = "https://img.invalid/epg/icon.jpg";
        PicFinder.Programme rugby = prog("TNT Sports 1 HD", "Rugby Union", T, T + 2 * H, icon);
        PicFinder f = new PicFinder(null, null, 640, 640);
        f.prefer(PicChoice.Prefs.of(PicChoice.GUIDE_FIRST, ""));
        assertEquals(Arrays.asList(icon, skyPic("ep-rugby")), parts(f.find(rugby)));
        f.prefer(PicChoice.Prefs.custom(Arrays.asList(PicChoice.GUIDE, PicChoice.SKY)));
        assertEquals(Arrays.asList(icon, skyPic("ep-rugby")), parts(f.find(rugby)));
        // Matched by its slot whatever the order: Sky's picture is there to choose from (Change picture).
        List<PicFinder.Candidate> all = f.candidates(rugby);
        assertEquals(PicChoice.GUIDE, all.get(0).source);
        assertEquals(skyPic("ep-rugby"), all.get(1).url);
    }

    @Test public void neverAProgrammeFromAnotherSlotOnSkysFamily() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        // Half an hour after Sky's game began: another slot.
        assertTrue(parts(f.find(prog("Sky Sports Main Event", "Football", T + 3 * H + 30 * 60_000L, T + 5 * H, ""))).isEmpty());
        // Ten minutes either side of Sky's change-over, half on each: neither covers most of it.
        assertTrue(parts(f.find(prog("Sky Sports Main Event", "Build-up", T + 3 * H - 10 * 60_000L, T + 3 * H + 10 * 60_000L, "")))
                .isEmpty());
        // Starting with Sky's game but three times as long: most of it is not the game.
        assertTrue(parts(f.find(prog("Sky Sports Main Event", "Football Special", T + 3 * H, T + 9 * H, ""))).isEmpty());
        // A short slot inside a long Sky programme, starting an hour in: not the programme's slot.
        assertTrue(parts(f.find(prog("TNT Sports 1", "Rugby Highlights", T + H, T + H + 30 * 60_000L, ""))).isEmpty());
    }

    @Test public void aPlusOneOnSkysFamilyIsItsOwnAnHourOn() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        assertEquals(Arrays.asList(skyPic("ep-harbour")), parts(f.find(prog("Sky Atlantic +1 HD", "Harbour: Episode 1", T + H, T + 2 * H, ""))));
        // At the channel's own time the +1 shows what the channel showed an hour before: not Sky's programme at T.
        assertTrue(parts(new PicFinder(null, null, 640, 640).find(prog("Sky Atlantic +1", "Harbour", T, T + H, ""))).isEmpty());
    }

    @Test public void theAppsKeptPicturesOfSkysFamilyAreLookedForAgainOnce() {
        for (String ch : new String[]{"Sky Sports Main Event UHD", "UK: Sky Atlantic HD", "TNT Sports 2", "BT Sport 3 HD", "Sky Cinema Premiere +1"}) {
            assertEquals(ch, "v4", PicFinder.keptVersion(ch));
        }
        for (String ch : new String[]{"BBC One HD", "UK: Dave", "Channel 4 +1", "Premier Sports 1"}) assertEquals(ch, "v3", PicFinder.keptVersion(ch));
    }

    @Test public void byTitleTheEpisodesThenTheSeries() throws Exception {
        pages.put(String.format(Catalogues.TVMAZE_SHOW, "Night+Shift"), new JSONObject().put("id", 42).put("name", "Night Shift")
                .put("image", new JSONObject().put("original", "https://img.invalid/maze/poster.jpg")).toString());
        pages.put(String.format(Locale.ROOT, Catalogues.TVMAZE_DAY, 42, "2026-11-25"), new JSONArray().put(new JSONObject()
                .put("airstamp", "2026-11-25T21:00:00+00:00").put("image", new JSONObject().put("original", "https://img.invalid/maze/ep.jpg"))).toString());
        int[] asked = new int[2];
        PicFinder f = new PicFinder(null, (p, s, e) -> {
            asked[0] = s;
            asked[1] = e;
            return new String[]{"https://img.invalid/tmdb/still.jpg", "https://img.invalid/tmdb/backdrop.jpg"};
        }, 640, 640);
        PicFinder.Programme p = new PicFinder.Programme("Harbour One", "UK | Entertainment", "Night Shift", "S3 E2. The ward fills up.", "",
                T + 2 * H, T + 3 * H, "", "");
        PicFinder.Found got = f.find(p);
        assertEquals(Arrays.asList("https://img.invalid/maze/ep.jpg", "https://img.invalid/tmdb/still.jpg", "https://img.invalid/tmdb/backdrop.jpg",
                "https://img.invalid/maze/poster.jpg"), parts(got));
        assertEquals(PicFinder.TVMAZE, got.source);
        assertEquals(3, asked[0]);
        assertEquals(2, asked[1]);
        assertFalse(got.later);
        // TMDB can't be asked now: asked again later.
        got = new PicFinder(null, (q, s, e) -> null, 640, 640).find(p);
        assertTrue(got.later);
    }
}
