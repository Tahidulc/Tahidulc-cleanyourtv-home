package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Locale;
import java.util.Map;

/** Sky's public schedule read the same in both apps (SkyListing): names spelt out, the list, the programme on, its picture. */
public class SkyListingTest {
    /** A stand-in for the apps' Names.key: lower case, letters and figures, no HD. */
    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).replace(" hd", "").replaceAll("[^a-z0-9]", "");
    }

    @Test public void skysShortNamesSpeltOut() {
        assertEquals("Sky Sports Main Event HD", SkyListing.skyName("SkySpMainEvHD"));
        assertEquals("Sky Sports Premier League", SkyListing.skyName("SkySp PL"));
        assertEquals("Dave", SkyListing.skyName("U&Dave"));
        assertEquals("BBC One HD", SkyListing.skyName("BBC One NW HD"));
        assertEquals("", SkyListing.skyName(null));
        assertEquals("natgeowildjr", SkyListing.keyOf("nationalgeographicwildjunior"));
    }

    @Test public void theListByNameTheFamilysRegionAndHdFirst() throws Exception {
        JSONArray a = new JSONArray()
                .put(new JSONObject().put("sid", "1").put("t", "SkySpMainEv").put("sf", "SD"))
                .put(new JSONObject().put("sid", "2").put("t", "SkySpMainEvHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "3").put("t", "BBC One Lon HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4").put("t", "BBC One NW HD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "5").put("t", "Late Night").put("adult", true));
        Map<String, String> m = SkyListing.services(new JSONObject().put("services", a).toString(), SkyListingTest::key);
        assertEquals("2", m.get("skysportsmainevent"));
        assertEquals("4", m.get("bbcone"));
        assertFalse(m.containsKey("latenight"));
        assertTrue(SkyListing.services("not json", SkyListingTest::key).isEmpty());
    }

    /** Sky's list of channels as it names them (its short names, its genre: 3 entertainment, 6 films, 7 sport). */
    private static final Object[][] LIVE = {
            {"4002", "SkySpMainEvHD", 7}, {"4010", "SkySp PL HD", 7}, {"3939", "SkySp F'ball HD", 7}, {"3940", "SkySp+ HD", 7},
            {"4081", "SkySpCricket HD", 7}, {"4026", "SkySp Golf HD", 7}, {"3835", "SkySp DartsHD", 7}, {"1284", "SkySp Tennis HD", 7},
            {"4049", "SkySp News HD", 7}, {"1314", "SkySp News", 7}, {"4022", "SkySp NFL HD", 7}, {"4032", "SkySp Racing HD", 7},
            {"4090", "SkySp Mix HD", 7}, {"4091", "SkySp Mix", 7}, {"1035", "SkySpBoxOffHD", 7}, {"3625", "TNTSports1 HD", 7},
            {"3627", "TNTSports2 HD", 7}, {"3629", "TNTSports3 HD", 7}, {"4040", "TNTSports4 HD", 7}, {"1210", "TNTSBoxOffHD", 7},
            {"1099", "TNTSBoxOff2HD", 7}, {"4061", "Sky One HD", 3}, {"4066", "Sky Witness HD", 3}, {"4053", "Sky Atlantic HD", 3},
            {"1412", "Sky Atlantic", 3}, {"1143", "Sky Comedy HD", 3}, {"1177", "Sky Comedy", 3}, {"1136", "SkyDocmntrsHD", 11},
            {"1127", "SkyDocumntrs", 11}, {"1212", "Sky Crime HD", 11}, {"4063", "Sky Arts HD", 3}, {"4086", "Sky HistoryHD", 11},
            {"1165", "Sky Nature HD", 11}, {"4074", "Sky Sci-Fi HD", 3}, {"1831", "Sky Mix HD", 3}, {"4050", "Sky News HD", 5},
            {"1147", "Sky Kids HD", 2}, {"4021", "SkyPremiereHD", 6}, {"4020", "Sky Christmas HD", 6}, {"4033", "SkyAnimationHD", 6},
            {"4018", "Sky Family HD", 6}, {"4014", "Sky Fast HD", 6}, {"4015", "Favourites HD", 6}, {"4019", "Sky Comedy HD", 6},
            {"4062", "Sky Thriller HD", 6}, {"4016", "Sky Drama HD", 6}, {"4017", "Sky ScFi/HorHD", 6}, {"1190", "Disney+CineHD", 6},
            {"3809", "U&Dave HD", 3}, {"1289", "Premier 1 HD", 7}};

    /** Every form a playlist names Sky's and TNT Sports' channels by, and Sky's number for it. */
    private static final String[][] FORMS = {
            {"4002", "Sky Sports Main Event", "UK: Sky Sports Main Event FHD", "SKY SPORTS MAIN EVENT UHD", "|UK| Sky Sports Main Event HD",
                    "Sky Sports Main Event +1", "Sky Sports Main Event ᴿᴬᵂ"},
            {"4010", "Sky Sports Premier League", "Sky Sports PL HD", "UK: Sky Sports Premier League UHD", "Sky Sports Prem League"},
            {"3939", "Sky Sports Football HD", "UK: Sky Sports Football", "Sky Sports F'ball"},
            {"3940", "Sky Sports+", "Sky Sports Plus HD", "UK: Sky Sports + HD", "SKY SPORTS+ FHD"},
            {"4081", "Sky Sports Cricket", "UK: Sky Sports Cricket HD"}, {"4026", "Sky Sports Golf HD", "Sky Sports Golf"},
            {"3835", "Sky Sports Darts", "UK: Sky Sports Darts HD"}, {"1284", "Sky Sports Tennis HD"},
            {"4049", "Sky Sports News HD", "Sky Sports News", "Sky Sports News HQ"}, {"4022", "Sky Sports NFL", "Sky Sports NFL HD"},
            {"4032", "Sky Sports Racing HD"}, {"4090", "Sky Sports Mix", "UK: Sky Sports Mix HD"}, {"1035", "Sky Sports Box Office HD"},
            {"3625", "TNT Sports 1", "UK: TNT Sports 1 HD", "BT Sport 1", "TNT Sport 1 UHD"}, {"3627", "TNT Sports 2 HD", "BT Sport 2 HD"},
            {"3629", "TNT Sports 3", "BT Sport 3"}, {"4040", "TNT Sports 4 HD", "BT Sport 4", "TNT Sport 4"},
            {"1210", "TNT Sports Box Office", "BT Sport Box Office HD"}, {"1099", "TNT Sports Box Office 2"},
            {"4053", "Sky Atlantic", "UK: Sky Atlantic FHD", "Sky Atlantic +1", "SKY ATLANTIC HD"}, {"4066", "Sky Witness HD"},
            {"1143", "Sky Comedy", "UK: Sky Comedy HD"}, {"1136", "Sky Documentaries", "Sky Documentaries HD"}, {"1212", "Sky Crime"},
            {"4063", "Sky Arts HD"}, {"4086", "Sky History", "Sky History HD"}, {"1165", "Sky Nature"}, {"1831", "Sky Mix HD"},
            {"4050", "Sky News", "UK: Sky News HD"}, {"1147", "Sky Kids"},
            {"4021", "Sky Cinema Premiere", "UK: Sky Cinema Premiere HD", "Sky Premiere HD", "Sky Cinema Premiere +1"},
            {"4019", "Sky Cinema Comedy", "Sky Cinema Comedy HD"}, {"4062", "Sky Cinema Thriller HD"}, {"4016", "Sky Cinema Drama"},
            {"4017", "Sky Cinema Sci-Fi & Horror", "Sky Cinema Sci-Fi/Horror HD", "Sky Cinema SciFi Horror"},
            {"4033", "Sky Cinema Animation"}, {"4018", "Sky Cinema Family HD"}, {"4020", "Sky Cinema Christmas"},
            {"4014", "Sky Cinema Fast HD"}, {"4015", "Sky Cinema Favourites"}};

    @Test public void everyNameOfSkysAndTntSportsChannelsFindsItsSkyService() throws Exception {
        JSONArray a = new JSONArray();
        for (Object[] l : LIVE) {
            a.put(new JSONObject().put("sid", l[0]).put("t", l[1]).put("sf", ((String) l[1]).endsWith("HD") ? "HD" : "SD")
                    .put("sg", l[2]).put("adult", false));
        }
        Map<String, String> m = SkyListing.services(new JSONObject().put("services", a).toString(), Catalogues::channelKey);
        for (String[] f : FORMS) {
            for (int i = 1; i < f.length; i++) {
                assertEquals(f[i], f[0], m.get(SkyListing.keyOf(PicVersions.identity(f[i]))));
                assertTrue(f[i], PicVersions.skyFamily(f[i]));
            }
        }
        // Sky's own short names spelt out.
        assertEquals("Sky Sports Plus HD", SkyListing.skyName("SkySp+ HD"));
        assertEquals("Sky Sports Darts HD", SkyListing.skyName("SkySp DartsHD"));
        assertEquals("TNT Sports 4 HD", SkyListing.skyName("TNTSports4 HD"));
        assertEquals("TNT Sports Box Office 2 HD", SkyListing.skyName("TNTSBoxOff2HD"));
        assertEquals("Sky Documentaries", SkyListing.skyName("SkyDocumntrs"));
        // Not Sky's family, and not taken for one of them.
        assertEquals("1289", m.get(SkyListing.keyOf(PicVersions.identity("Premier Sports 1 HD"))));
        assertEquals("3809", m.get(SkyListing.keyOf(PicVersions.identity("UK: Dave"))));
        assertFalse(PicVersions.skyFamily("Premier Sports 1"));
        assertFalse(PicVersions.skyFamily("Disney Cinema"));
    }

    @Test public void theProgrammeOnItsTitleFirstAndItsPicture() throws Exception {
        long t = 1_800_000_000L;
        JSONArray ev = new JSONArray()
                .put(new JSONObject().put("st", t - 600).put("d", 3600).put("t", "Live Super Sunday").put("programmeuuid", "a1"))
                .put(new JSONObject().put("st", t - 600).put("d", 3600).put("t", "Soccer Talk").put("programmeuuid", "b2"))
                .put(new JSONObject().put("st", t + 7200).put("d", 3600).put("t", "Later").put("programmeuuid", "c3"));
        assertEquals("b2", SkyListing.uuidAt(ev, t * 1000, "Soccer Talk"));
        assertEquals("a1", SkyListing.uuidAt(ev, t * 1000, "Something Else"));
        assertEquals("", SkyListing.uuidAt(ev, (t + 4000) * 1000, ""));
        assertEquals("https://images.metadata.sky.com/pd-image/b2/16-9/1280", SkyListing.picture("b2", 1280));
        assertEquals("", SkyListing.picture("", 640));
        JSONObject day = new JSONObject().put("schedule", new JSONArray().put(new JSONObject().put("sid", "2").put("events", ev)));
        assertEquals(3, SkyListing.events(day.toString(), "2").length());
        assertEquals(0, SkyListing.events(day.toString(), "9").length());
        // The time looked at: now for the one on now, else ten minutes in (or half way through a short one).
        assertEquals(500L, SkyListing.lookAt(0, 1000, 500));
        assertEquals(10 * 60_000L, SkyListing.lookAt(0, 3600_000L, 5_000_000L));
    }
}
