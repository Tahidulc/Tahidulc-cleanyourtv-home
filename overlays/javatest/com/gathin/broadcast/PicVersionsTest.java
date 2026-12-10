package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Every version of a channel shows the same programme picture (PicVersions, PicFinder.Programme.versions): its names
 * one identity whatever their country tag, quality, symbols, backup or VIP tag; a +1 an hour on, borrowing the picture of
 * the same programme; different channels never one. Every page made up (PicFetch.fake): nothing is fetched.
 */
public class PicVersionsTest {
    static final long T = Catalogues.isoTime("2026-11-25T19:00:00Z"), H = 3600_000L;
    static final String[] MAIN_EVENT = {"Sky Sports Main Event", "UK: Sky Sports Main Event FHD", "SKY SPORTS MAIN EVENT HD",
            "Sky Sports Main Event UHD", "Sky Sports Main Event 4K", "Sky Sports Main Event +1", "Sky Sports Main Event ᴿᴬᵂ",
            "Sky Sports Main Event (Backup)", "Sky Sports Main Event VIP", "VIP: Sky Sports Main Event", "|UK| Sky Sports Main Event ᴴᴰ",
            "Sky Sports Main Event 1080p 50fps", "SkySpMainEvHD", "UK | SKY SPORTS MAIN EVENT FHD ᴿᴬᵂ", "Sky Sports Main Event [Backup 2]"};
    static final String LOGO = "https://logos.invalid/sky-sports.png";
    private final Map<String, String> pages = new HashMap<>();

    @Before public void pages() throws Exception {
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4002").put("t", "SkySpMainEvHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4081").put("t", "SkySpMixHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3838").put("t", "SkySp F'ball HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3940").put("t", "SkySp PL HD").put("sf", "HD"))).toString());
        sky("4002", event("Live: Arsenal v Chelsea", T, 2 * H, "ep-game"));
        sky("4081", event("Live: Netball", T, 2 * H, "ep-netball"));
        sky("3838", event("Live EFL: Leeds v Burnley", T, 2 * H, "ep-efl"));
        sky("3940", event("Live: Spurs v Everton", T, 2 * H, "ep-spurs"));
    }

    @After public void forget() {
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
    }

    private static JSONObject event(String t, long st, long d, String ep) throws Exception {
        return new JSONObject().put("t", t).put("st", st / 1000).put("d", d / 1000).put("programmeuuid", ep);
    }

    private void sky(String sid, JSONObject... events) throws Exception {
        JSONArray ev = new JSONArray();
        for (JSONObject e : events) ev.put(e);
        String date = PicFinder.days(T, T + 1).get(0);
        pages.put(String.format(SkyListing.SCHEDULE, date, sid), new JSONObject().put("schedule", new JSONArray()
                .put(new JSONObject().put("sid", sid).put("events", ev))).toString());
    }

    private static PicFinder.Programme prog(String channel, String title, long start, long stop, String epg) {
        return new PicFinder.Programme(channel, "UK | Sports", title, "", "", start, stop, epg, LOGO);
    }

    /** Each version's programme with every other version's (as the apps give them: PicVersions.sameProgramme). */
    private static List<PicFinder.Programme> withEachOther(List<PicFinder.Programme> all) {
        List<PicFinder.Programme> out = new ArrayList<>();
        for (PicFinder.Programme p : all) {
            List<PicFinder.Programme> others = new ArrayList<>(all);
            others.remove(p);
            out.add(p.withVersions(others));
        }
        return out;
    }

    @Test public void everyVersionOfAChannelIsOneChannel() {
        for (String n : MAIN_EVENT) assertEquals(n, "skysportsmainevent", PicVersions.identity(n));
        assertTrue(PicVersions.same("SKY SPORTS FOOTBALL FHD", "UK: Sky Sports Football"));
        assertTrue(PicVersions.same("Sky Sports Premier League HD", "UK: Sky Sports PL"));
    }

    @Test public void differentChannelsAreNeverOne() {
        assertFalse(PicVersions.same("Sky Sports Football", "Sky Sports Premier League"));
        assertFalse(PicVersions.same("UK: SKY SPORTS FOOTBALL FHD", "UK: SKY SPORTS PREMIER LEAGUE FHD"));
        assertFalse(PicVersions.same("Sky Sports Main Event", "Sky Sports Mix"));
        assertFalse(PicVersions.same("Sky Sports Main Event HD", "Sky Sports Mix HD"));
        assertFalse(PicVersions.same("TNT Sports 1", "TNT Sports 2"));
        assertFalse(PicVersions.same("", ""));

        List<String[]> chans = Arrays.asList(new String[]{"a", "Sky Sports Main Event"}, new String[]{"b", "UK: Sky Sports Main Event FHD"},
                new String[]{"c", "Sky Sports Mix"}, new String[]{"d", "Sky Sports Football"}, new String[]{"e", "Sky Sports Premier League"},
                new String[]{"f", "Sky Sports Main Event +1"}, new String[]{"g", "UK: SKY SPORTS PREMIER LEAGUE HD"});
        PicVersions.Index<String[]> ix = new PicVersions.Index<>(chans, c -> c[0], c -> c[1]);
        assertEquals(Arrays.asList("b", "f"), keys(ix.others("a")));
        assertEquals(Arrays.asList("a", "b"), keys(ix.others("f")));
        assertEquals(Collections.emptyList(), keys(ix.others("c")));
        assertEquals(Collections.emptyList(), keys(ix.others("d")));
        assertEquals(Arrays.asList("g"), keys(ix.others("e")));
    }

    private static List<String> keys(List<String[]> l) {
        List<String> out = new ArrayList<>();
        for (String[] c : l) out.add(c[0]);
        return out;
    }

    @Test public void aPlusOneIsAnHourOn() {
        assertEquals(H, PicVersions.offset("Sky Sports Main Event", "Sky Sports Main Event +1"));
        assertEquals(-H, PicVersions.offset("Sky Sports Main Event +1", "UK: Sky Sports Main Event FHD"));
        assertEquals(0, PicVersions.offset("Sky Sports Main Event", "SKY SPORTS MAIN EVENT HD"));
        // Its guide's programme found an hour on, by title; or in the very same slot when its guide calls it otherwise.
        long[] st = {T, T + 2 * H, T + 3 * H}, en = {T + 2 * H, T + 3 * H, T + 4 * H};
        String[] ti = {"Soccer Special", "Live: Arsenal v Chelsea", "Sky Sports News"};
        long d = PicVersions.offset("Sky Sports Main Event", "Sky Sports Main Event +1");
        assertEquals(1, PicVersions.sameProgramme(st, en, ti, T + H + d, T + 3 * H + d, "Live: Arsenal v Chelsea"));
        assertEquals(1, PicVersions.sameProgramme(st, en, ti, T + 2 * H + 60_000L, T + 3 * H, "Premier League Football"));
        // Never a programme only partly in the slot under another title.
        assertEquals(-1, PicVersions.sameProgramme(st, en, ti, T + 2 * H + 30 * 60_000L, T + 3 * H, "Premier League Football"));
    }

    @Test public void theSameProgrammeGivesTheSamePictureOnEveryVersion() {
        String epg = "https://img.invalid/epg/arsenal-chelsea.jpg";
        // Three guides: one with the programme's picture, one without, one calling it something else a minute off.
        List<PicFinder.Programme> versions = withEachOther(Arrays.asList(
                prog("Sky Sports Main Event", "Live: Arsenal v Chelsea", T, T + 2 * H, ""),
                prog("UK: Sky Sports Main Event FHD", "Premier League Football", T + 60_000L, T + 2 * H, epg),
                prog("SKY SPORTS MAIN EVENT HD", "Live: Arsenal v Chelsea", T, T + 2 * H, ""),
                prog("Sky Sports Main Event UHD", "Arsenal v Chelsea", T, T + 2 * H, LOGO),
                prog("Sky Sports Main Event ᴿᴬᵂ", "Live: Arsenal v Chelsea", T, T + 2 * H, ""),
                prog("Sky Sports Main Event (Backup)", "Live: Arsenal v Chelsea", T, T + 2 * H, ""),
                prog("Sky Sports Main Event VIP", "Live: Arsenal v Chelsea", T, T + 2 * H, ""),
                prog("Sky Sports Main Event 4K", "Football", T, T + 2 * H, ""),
                prog("Sky Sports Main Event +1", "Live: Arsenal v Chelsea", T + H, T + 3 * H, "")));
        String want = null;
        for (PicFinder.Programme p : versions) {
            // Each on a finder of its own (nothing shared): the same answer whichever version asks.
            PicFinder.Found got = new PicFinder(null, null, 640, 640).find(p);
            List<String> parts = PicSources.parts(got.chain);
            assertEquals(p.channel, SkyListing.picture("ep-game", 640), parts.get(0));
            assertTrue(p.channel, parts.contains(epg));
            if (want == null) want = got.chain;
            assertEquals(p.channel, want, got.chain);
        }
        // And on one finder: the first version's answer is every other's.
        PicFinder one = new PicFinder(null, null, 640, 640);
        for (PicFinder.Programme p : versions) assertEquals(p.channel, want, one.quick(p).chain);
    }

    @Test public void withoutItsVersionsAChannelCouldMissThePicture() {
        // The cause: a version whose guide names the programme otherwise found nothing of Sky's, and drew a generic picture.
        // On Sky's family it is found by its slot on Sky's own schedule now; a slot of its own still finds nothing.
        PicFinder.Found alone = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Sports Main Event FHD", "Premier League Football",
                T + 60_000L, T + 2 * H, ""));
        assertEquals(SkyListing.picture("ep-game", 640), PicSources.parts(alone.chain).get(0));
        alone = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Sports Main Event FHD", "Premier League Football",
                T + 30 * 60_000L, T + 2 * H, ""));
        assertFalse(PicSources.parts(alone.chain).contains(SkyListing.picture("ep-game", 640)));
        PicFinder.Found with = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Sports Main Event FHD", "Premier League Football",
                T + 60_000L, T + 2 * H, "").withVersions(Collections.singletonList(prog("Sky Sports Main Event", "Live: Arsenal v Chelsea", T,
                T + 2 * H, ""))));
        assertEquals(SkyListing.picture("ep-game", 640), PicSources.parts(with.chain).get(0));
    }

    @Test public void aPlusOneOnItsOwnFindsItsProgrammeAnHourOn() {
        PicFinder.Found got = new PicFinder(null, null, 640, 640).find(prog("UK: Sky Sports Main Event +1 FHD", "Live: Arsenal v Chelsea",
                T + H, T + 3 * H, ""));
        assertEquals(SkyListing.picture("ep-game", 640), PicSources.parts(got.chain).get(0));
        // Not the programme an hour earlier on the channel itself.
        got = new PicFinder(null, null, 640, 640).find(prog("Sky Sports Main Event +1", "Live: Arsenal v Chelsea", T - H, T + H, ""));
        assertFalse(PicSources.parts(got.chain).contains(SkyListing.picture("ep-game", 640)));
    }

    @Test public void differentChannelsKeepTheirOwnPictures() {
        PicFinder f = new PicFinder(null, null, 640, 640);
        String main = PicSources.parts(f.find(prog("UK: Sky Sports Main Event FHD", "Live: Arsenal v Chelsea", T, T + 2 * H, "")).chain).get(0);
        String mix = PicSources.parts(f.find(prog("UK: Sky Sports Mix FHD", "Live: Netball", T, T + 2 * H, "")).chain).get(0);
        String football = PicSources.parts(f.find(prog("SKY SPORTS FOOTBALL HD", "Live EFL: Leeds v Burnley", T, T + 2 * H, "")).chain).get(0);
        String pl = PicSources.parts(f.find(prog("Sky Sports Premier League ᴿᴬᵂ", "Live: Spurs v Everton", T, T + 2 * H, "")).chain).get(0);
        assertEquals(SkyListing.picture("ep-game", 640), main);
        assertEquals(SkyListing.picture("ep-netball", 640), mix);
        assertEquals(SkyListing.picture("ep-efl", 640), football);
        assertEquals(SkyListing.picture("ep-spurs", 640), pl);
        assertNotEquals(main, mix);
        assertNotEquals(football, pl);
        // Sharing is by channel: the Mix at the same time and with the same title never takes the Main Event's.
        PicFinder g = new PicFinder(null, null, 640, 640);
        g.find(prog("Sky Sports Main Event", "Live: Arsenal v Chelsea", T, T + 2 * H, ""));
        assertFalse(PicSources.parts(g.find(prog("Sky Sports Mix", "Live: Arsenal v Chelsea", T, T + 2 * H, "")).chain)
                .contains(SkyListing.picture("ep-game", 640)));
    }

    /** Versions of one channel, for every kind of channel: entertainment, films, kids, news, documentaries, every sport. */
    static final String[][] ONE = {
            {"BBC One", "UK: BBC One HD", "BBC ONE FHD", "[UK] BBC One ᴴᴰ", "BBC1", "BBC One +1", "BBC One (Backup)"},
            {"BBC Two", "UK | BBC Two HD", "BBC2 HD", "GB: BBC TWO"},
            {"ITV1", "UK: ITV HD", "ITV1 HD ᴿᴬᵂ", "ITV 1 +1", "ITVX"},
            {"Channel 4", "UK: Channel 4 HD", "CHANNEL 4 FHD", "Channel 4 +1", "C4"},
            {"E4", "UK: E4 HD", "E4 +1"},
            {"More4", "UK: More4 HD", "More4 +1"},
            {"Channel 5", "5", "UK: Channel 5 HD", "5 +1", "Five"},
            {"Sky Atlantic", "UK: Sky Atlantic FHD", "SKY ATLANTIC HD", "Sky Atlantic 4K"},
            {"Sky Showcase", "UK: Sky Showcase HD"},
            {"Sky Cinema Premiere", "UK: Sky Cinema Premiere HD", "Sky Premiere"},
            {"Dave", "U&Dave", "UK: Dave HD", "Dave +1"},
            {"Gold", "U&GOLD HD", "UK Gold"},
            {"Discovery", "UK: Discovery Channel HD", "Discovery UK"},
            {"National Geographic", "UK: National Geographic HD"},
            {"CBBC", "UK: CBBC HD", "CBBC ᴴᴰ"},
            {"TNT Sports 1", "UK: TNT Sports 1 HD", "BT Sport 1", "TNT SPORT 1 FHD", "TNT Sports 1 (Backup)", "TNT Sports 1 VIP"},
            {"TNT Sports 2", "BT Sport 2 HD", "UK: TNT Sports 2 UHD"},
            {"Premier Sports 1", "UK: Premier Sports 1 HD", "IE: Premier Sports 1"},
            {"Amazon Prime Sport 1", "UK: Amazon Prime Sport 1 HD"},
            {"DAZN 1", "UK: DAZN 1 HD", "DAZN 1 FHD ᴿᴬᵂ"},
            {"Eurosport 1", "UK: Eurosport 1 HD", "EUROSPORT 1 4K"},
            {"LaLiga TV", "UK: LaLiga TV HD", "LALIGA TV FHD"},
            {"beIN Sports 1", "UK: beIN Sports 1 HD", "BEIN SPORTS 1 FHD"},
            {"ESPN", "US: ESPN HD", "ESPN 1080p"},
            {"Viaplay Sports 1", "UK: Viaplay Sports 1 HD"},
            {"Sky Sports Football", "UK: SKY SPORTS FOOTBALL FHD"},
            {"Sky Sports Premier League", "Sky Sports PL HD"}};

    @Test public void versionsOfEveryKindOfChannelAreOneAndDifferentChannelsNever() {
        List<String> ids = new ArrayList<>();
        for (String[] names : ONE) {
            String id = PicVersions.identity(names[0]);
            assertFalse(names[0], id.isEmpty());
            for (String n : names) assertEquals(n, id, PicVersions.identity(n));
            assertFalse(names[0] + " is another channel's", ids.contains(id));
            ids.add(id);
        }
        String[][] apart = {{"BBC One", "BBC Two"}, {"BBC One HD", "BBC Two HD"}, {"TNT Sports 1", "TNT Sports 2"}, {"BT Sport 1", "TNT Sports 2"},
                {"Channel 4", "More4"}, {"Channel 4", "E4"}, {"E4", "More4"}, {"Channel 4", "Channel 5"}, {"ITV1", "ITV2"}, {"ITV1", "ITV3"},
                {"Sky Cinema Premiere", "Sky Cinema Action"}, {"Eurosport 1", "Eurosport 2"}, {"DAZN 1", "DAZN 2"},
                {"Premier Sports 1", "Premier Sports 2"}, {"CBBC", "CBeebies"}, {"Dave", "Drama"}, {"Sky Atlantic", "Sky Showcase"}};
        for (String[] a : apart) assertFalse(a[0] + " / " + a[1], PicVersions.same(a[0], a[1]));
    }

    @Test public void regionsAndCountriesShareAPictureOnlyForTheSameProgramme() {
        // One channel...
        assertTrue(PicVersions.same("BBC One London", "BBC One Scotland HD"));
        assertTrue(PicVersions.same("UK: BBC One North West", "BBC One HD"));
        assertTrue(PicVersions.same("ITV1 Granada", "ITV1 London HD"));
        assertTrue(PicVersions.same("US: ESPN", "UK: ESPN HD"));
        // ...shown in different places.
        assertNotEquals(PicVersions.place("BBC One London"), PicVersions.place("BBC One Scotland HD"));
        assertNotEquals(PicVersions.place("US: ESPN"), PicVersions.place("UK: ESPN"));
        assertEquals(PicVersions.place("BBC One London"), PicVersions.place("UK: BBC One London FHD"));
        assertEquals(PicVersions.place("UK: Dave HD"), PicVersions.place("Dave"));
        assertEquals(PicVersions.place("GB: Dave"), PicVersions.place("[UK] Dave ᴴᴰ"));
        long[] st = {T, T + H / 2}, en = {T + H / 2, T + H};
        String[] scotland = {"Reporting Scotland", "The One Show"};
        // The same title at the same time: the same programme in every region.
        assertEquals(1, PicVersions.sameProgramme("BBC One London", "BBC One Scotland", st, en, scotland, T + H / 2, T + H, "The One Show"));
        // A region's own programme in the slot is another programme.
        assertEquals(-1, PicVersions.sameProgramme("BBC One London", "BBC One Scotland", st, en, scotland, T, T + H / 2, "BBC London News"));
        // The same place in another guide calling it otherwise: the same slot is the same programme.
        assertEquals(0, PicVersions.sameProgramme("BBC One Scotland", "UK: BBC One Scotland HD", st, en, scotland, T, T + H / 2,
                "Scotland News"));
    }

    @Test public void aChannelOtherThanSkySportsGivesEveryVersionTheSamePicture() throws Exception {
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4011").put("t", "TNTSports1HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4012").put("t", "TNTSports2HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "1621").put("t", "More4 HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4075").put("t", "Channel 4 HD").put("sf", "HD"))).toString());
        sky("4011", event("Live: Premiership Rugby", T, 2 * H, "ep-rugby"));
        sky("4012", event("Live: UFC", T, 2 * H, "ep-ufc"));
        sky("1621", event("Grand Designs", T, H, "ep-grand"));
        sky("4075", event("Gogglebox", T, H, "ep-goggle"));
        String epg = "https://img.invalid/epg/rugby.jpg";
        List<PicFinder.Programme> tnt = withEachOther(Arrays.asList(
                prog("TNT Sports 1", "Premiership Rugby", T, T + 2 * H, ""),
                prog("UK: TNT Sports 1 HD", "Live: Premiership Rugby", T, T + 2 * H, epg),
                prog("BT Sport 1", "Rugby Union", T + 60_000L, T + 2 * H, ""),
                prog("TNT Sports 1 (Backup)", "Live: Premiership Rugby", T, T + 2 * H, "")));
        String want = null;
        for (PicFinder.Programme p : tnt) {
            PicFinder.Found got = new PicFinder(null, null, 640, 640).find(p);
            assertTrue(p.channel, PicSources.parts(got.chain).contains(SkyListing.picture("ep-rugby", 640)));
            assertTrue(p.channel, PicSources.parts(got.chain).contains(epg));
            if (want == null) want = got.chain;
            assertEquals(p.channel, want, got.chain);
        }
        PicFinder f = new PicFinder(null, null, 640, 640);
        assertEquals(SkyListing.picture("ep-ufc", 640), PicSources.parts(f.find(prog("BT Sport 2 HD", "Live: UFC", T, T + 2 * H, "")).chain).get(0));
        assertEquals(SkyListing.picture("ep-grand", 640), PicSources.parts(f.find(prog("UK: More4 FHD", "Grand Designs", T, T + H, "")).chain).get(0));
        assertEquals(SkyListing.picture("ep-goggle", 640), PicSources.parts(f.find(prog("CHANNEL 4 HD ᴿᴬᵂ", "Gogglebox", T, T + H, "")).chain).get(0));
        // A +1 an hour on.
        assertEquals(SkyListing.picture("ep-goggle", 640), PicSources.parts(f.find(prog("Channel 4 +1", "Gogglebox", T + H, T + 2 * H, "")).chain).get(0));
    }
}
