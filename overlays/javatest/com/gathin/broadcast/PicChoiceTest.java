package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * The family's say over programme pictures (PicChoice): Sky Sports Main Event UHD and HD (and every other version, a weak
 * guide icon of its own or not) give the same picture, ranked by source whichever version asks; the order of the
 * sources changes which is shown; a picture chosen by hand beats the automatic one on every version, for this airing or
 * every time the show is on (any channel), until reset. Every page made up (PicFetch.fake): nothing is fetched.
 */
public class PicChoiceTest {
    static final long T = Catalogues.isoTime("2026-11-25T19:00:00Z"), H = 3600_000L;
    static final String LOGO = "https://logos.invalid/sky-sports.png";
    static final String UHD = "Sky Sports Main Event UHD", HD = "Sky Sports Main Event HD";
    static final String GAME = "Live: Arsenal v Chelsea";
    private final Map<String, String> pages = new HashMap<>();

    @Before public void pages() throws Exception {
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4002").put("t", "SkySpMainEvHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4011").put("t", "TNTSports1HD").put("sf", "HD"))).toString());
        sky("4002", event(GAME, T, 2 * H, "ep-game"));
        sky("4011", event("Live: Premiership Rugby", T, 2 * H, "ep-rugby"));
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

    private static List<PicFinder.Programme> withEachOther(List<PicFinder.Programme> all) {
        List<PicFinder.Programme> out = new ArrayList<>();
        for (PicFinder.Programme p : all) {
            List<PicFinder.Programme> others = new ArrayList<>(all);
            others.remove(p);
            out.add(p.withVersions(others));
        }
        return out;
    }

    private static String first(PicFinder.Found f) {
        return PicSources.parts(f.chain).get(0);
    }

    @Test public void uhdAndHdAreOneChannelInEveryForm() {
        String[] forms = {UHD, HD, "Sky Sports Main Event ᵁᴴᴰ", "Sky Sports Main Event 4K UHD", "Sky Sports Main Event UHD 4K",
                "Sky Sports Main Event (UHD)", "Sky Sports Main Event UHD/4K", "Sky Sports Main Event UHD HDR", "Sky Sports Main Event 50fps",
                "Sky Sports Main Event UHD 50fps", "Sky Sports Main Event UHD⁵⁰", "Sky Sports Main Event HDR", "Sky Sports Main Event SDR",
                "Sky Sports Main Event HLG", "Sky Sports Main Event HD 1080", "Sky Sports Main Event 2160p", "UK: Sky Sports Main Event UHD HDR10",
                "Sky Sports Main Event Dolby Vision"};
        for (String n : forms) assertEquals(n, "skysportsmainevent", PicVersions.identity(n));
        // Never at the cost of another channel's name.
        assertFalse(PicVersions.same("Sky Sports Main Event UHD", "Sky Sports Mix UHD"));
        assertFalse(PicVersions.same("Channel 4 HD", "Channel 5 HD"));
    }

    @Test public void uhdAndHdGiveTheSamePictureWhicheverAsksFirstAndWhateverTheirOwnGuideHas() {
        String weak = "https://img.invalid/epg/uhd-guide-icon.png", other = "https://img.invalid/epg/hdr-guide-still.jpg";
        // The UHD version's guide has a weak picture of its own; the HD version's guide has none; others each a different one.
        List<PicFinder.Programme> versions = withEachOther(Arrays.asList(
                prog(UHD, GAME, T, T + 2 * H, weak),
                prog(HD, GAME, T, T + 2 * H, ""),
                prog("Sky Sports Main Event UHD HDR", "Arsenal v Chelsea", T, T + 2 * H, other),
                prog("Sky Sports Main Event UHD⁵⁰", GAME, T, T + 2 * H, LOGO),
                prog("Sky Sports Main Event HD 1080", "Premier League Football", T + 60_000L, T + 2 * H, "")));
        String want = SkyListing.picture("ep-game", 640), chain = null;
        // Each on a finder of its own, then the other way round on one: the same answer, Sky's first by its rank.
        for (PicFinder.Programme p : versions) {
            PicFinder.Found got = new PicFinder(null, null, 640, 640).find(p);
            assertEquals(p.channel, want, first(got));
            if (chain == null) chain = got.chain;
            assertEquals(p.channel, chain, got.chain);
        }
        for (int order = 0; order < 2; order++) {
            PicFinder one = new PicFinder(null, null, 640, 640);
            List<PicFinder.Programme> l = new ArrayList<>(versions);
            if (order == 1) java.util.Collections.reverse(l);
            for (PicFinder.Programme p : l) assertEquals(p.channel, chain, one.find(p).chain);
        }
        // Just the two of them, each knowing the other, each asking first.
        PicFinder.Programme uhd = prog(UHD, GAME, T, T + 2 * H, weak), hd = prog(HD, GAME, T, T + 2 * H, "");
        PicFinder a = new PicFinder(null, null, 640, 640), b = new PicFinder(null, null, 640, 640);
        String uhdFirst = a.find(uhd.withVersions(Arrays.asList(hd))).chain;
        String hdFirst = b.find(hd.withVersions(Arrays.asList(uhd))).chain;
        assertEquals(want, PicSources.parts(uhdFirst).get(0));
        assertEquals(uhdFirst, hdFirst);
        assertEquals(uhdFirst, a.find(hd.withVersions(Arrays.asList(uhd))).chain);
        assertEquals(hdFirst, b.find(uhd.withVersions(Arrays.asList(hd))).chain);
    }

    @Test public void theOrderOfTheSourcesChangesWhichIsShown() {
        String epg = "https://img.invalid/epg/rugby.jpg";
        List<PicFinder.Programme> tnt = withEachOther(Arrays.asList(
                prog("TNT Sports 1 HD", "Live: Premiership Rugby", T, T + 2 * H, epg),
                prog("TNT Sports 1 UHD", "Live: Premiership Rugby", T, T + 2 * H, "")));
        String sky = SkyListing.picture("ep-rugby", 640);
        // As it comes: Sky's first on TNT Sports (one of Sky's family), the guide's own after it...
        for (PicFinder.Programme p : tnt) {
            List<String> got = PicSources.parts(new PicFinder(null, null, 640, 640).find(p).chain);
            assertEquals(p.channel, Arrays.asList(sky, epg), got);
        }
        // ...the guide's own first when the family prefers it...
        for (PicFinder.Programme p : tnt) {
            PicFinder f = new PicFinder(null, null, 640, 640);
            f.prefer(PicChoice.Prefs.of(PicChoice.GUIDE_FIRST, ""));
            assertEquals(p.channel, epg, first(f.find(p)));
        }
        // ...broadcasters' pictures first...
        for (PicFinder.Programme p : tnt) {
            PicFinder f = new PicFinder(null, null, 640, 640);
            f.prefer(PicChoice.Prefs.of(PicChoice.BROADCASTERS, ""));
            PicFinder.Found got = f.find(p);
            assertEquals(p.channel, sky, first(got));
            assertTrue(PicSources.parts(got.chain).contains(epg));
        }
        // ...and on Sky's own channel, the guide's own first when the family prefers it.
        String hdGuide = "https://img.invalid/epg/hd-still.jpg";
        List<PicFinder.Programme> main = withEachOther(Arrays.asList(prog(UHD, GAME, T, T + 2 * H, ""), prog(HD, GAME, T, T + 2 * H, hdGuide)));
        for (PicFinder.Programme p : main) {
            assertEquals(SkyListing.picture("ep-game", 640), first(new PicFinder(null, null, 640, 640).find(p)));
            PicFinder f = new PicFinder(null, null, 640, 640);
            f.prefer(PicChoice.Prefs.of(PicChoice.GUIDE_FIRST, ""));
            assertEquals(p.channel, hdGuide, first(f.find(p)));
        }
        // An order of the family's own: the guide's moved to the top.
        List<String> mine = PicChoice.move(PicChoice.preset(PicChoice.BROADCASTERS), PicChoice.preset(PicChoice.BROADCASTERS)
                .indexOf(PicChoice.GUIDE), 0);
        assertEquals(PicChoice.GUIDE, mine.get(0));
        PicFinder f = new PicFinder(null, null, 640, 640);
        f.prefer(PicChoice.Prefs.custom(mine));
        assertEquals(epg, first(f.find(tnt.get(1))));
        // A changed order lets go of what was found before.
        f.prefer(PicChoice.Prefs.of(PicChoice.BROADCASTERS, ""));
        assertEquals(sky, first(f.find(tnt.get(1))));
    }

    @Test public void preferencesKeepAndReadBack() {
        PicChoice.Prefs p = PicChoice.Prefs.custom(Arrays.asList(PicChoice.MATCH, PicChoice.GUIDE));
        assertEquals(PicChoice.CUSTOM, p.preset);
        // Every source in it, those left out after in their own order.
        assertEquals(PicChoice.SOURCES.size(), p.order.size());
        assertEquals(Arrays.asList(PicChoice.MATCH, PicChoice.GUIDE), p.order.subList(0, 2));
        assertEquals(p, PicChoice.Prefs.of(PicChoice.CUSTOM, p.orderString()));
        assertEquals(PicChoice.Prefs.DEFAULT, PicChoice.Prefs.of(PicChoice.AUTO, ""));
        assertEquals(PicChoice.SOURCES, PicChoice.Prefs.DEFAULT.order);
        assertEquals(PicChoice.MATCH, PicChoice.preset(PicChoice.MATCH_FIRST).get(0));
        assertEquals(PicChoice.SKY, PicChoice.preset(PicChoice.BROADCASTERS).get(0));
        for (String s : PicChoice.SOURCES) assertFalse(s, PicChoice.label(s).isEmpty());
    }

    @Test public void automaticPutsSkysEpisodeThenSeriesThenTheGuideFirstOnSkysFamilyOnly() {
        List<String> family = Arrays.asList(PicChoice.SKY, PicChoice.SERIES, PicChoice.GUIDE, PicChoice.FREEVIEW, PicChoice.VIRGIN,
                PicChoice.MATCH, PicChoice.TITLE, PicChoice.KEYWORDS, PicChoice.GENERIC);
        for (String ch : new String[]{"Sky Sports Main Event UHD", "UK: Sky Sports Golf HD", "Sky Sports+", "Sky Cinema Premiere +1",
                "Sky Atlantic", "Sky Showcase HD", "Sky Max", "Sky Replay", "Sky News", "Sky Kids", "TNT Sports 4 HD", "TNT Sports Ultimate",
                "TNT Sports Box Office", "BT Sport 2", "BT Sport Ultimate"}) {
            assertTrue(ch, PicVersions.skyFamily(ch));
            assertEquals(ch, family, PicChoice.Prefs.DEFAULT.orderFor(PicVersions.identity(ch)));
        }
        for (String ch : new String[]{"BBC One HD", "UK: Dave", "Premier Sports 1", "Channel 4 +1", "Eurosport 1"}) {
            assertFalse(ch, PicVersions.skyFamily(ch));
            assertEquals(ch, PicChoice.SOURCES, PicChoice.Prefs.DEFAULT.orderFor(PicVersions.identity(ch)));
        }
        // A preset or the family's own order is kept as it is on Sky's family too.
        String sky = PicVersions.identity("Sky Sports Main Event");
        for (int p : new int[]{PicChoice.BROADCASTERS, PicChoice.GUIDE_FIRST, PicChoice.MATCH_FIRST}) {
            assertEquals(PicChoice.preset(p), PicChoice.Prefs.of(p, "").orderFor(sky));
        }
        List<String> mine = PicChoice.parseOrder("guide,title");
        assertEquals(mine, PicChoice.Prefs.custom(mine).orderFor(sky));
    }

    @Test public void everyCandidateOfEveryVersionLabelledBySource() {
        String epg = "https://img.invalid/epg/hd-still.jpg";
        PicFinder.Programme uhd = prog(UHD, GAME, T, T + 2 * H, "").withVersions(Arrays.asList(prog(HD, GAME, T, T + 2 * H, epg)));
        List<PicFinder.Candidate> all = new PicFinder(null, null, 640, 640).candidates(uhd);
        Map<String, String> by = new HashMap<>();
        for (PicFinder.Candidate c : all) by.put(c.url, c.source);
        assertEquals(PicChoice.SKY, by.get(SkyListing.picture("ep-game", 640)));
        assertEquals(PicChoice.GUIDE, by.get(epg));
        assertFalse(by.containsKey(LOGO));
        // The same list from the other version.
        PicFinder.Programme hd = prog(HD, GAME, T, T + 2 * H, epg).withVersions(Arrays.asList(prog(UHD, GAME, T, T + 2 * H, "")));
        List<String> a = new ArrayList<>(), b = new ArrayList<>();
        for (PicFinder.Candidate c : all) a.add(c.url);
        for (PicFinder.Candidate c : new PicFinder(null, null, 640, 640).candidates(hd)) b.add(c.url);
        assertEquals(a, b);
    }

    @Test public void aChosenPictureBeatsTheAutomaticOneOnEveryVersion() {
        PicChoice.Choices ch = new PicChoice.Choices();
        String mine = "https://img.invalid/mine.jpg";
        String auto = new PicFinder(null, null, 640, 640).find(prog(UHD, GAME, T, T + 2 * H, "")
                .withVersions(Arrays.asList(prog(HD, GAME, T, T + 2 * H, "")))).chain;
        assertNull(ch.of(UHD, T, GAME));
        assertEquals(auto, PicChoice.apply(ch.of(UHD, T, GAME), auto));
        ch.choose(HD, T, GAME, mine, PicChoice.GUIDE, PicChoice.THIS_AIRING, T);
        for (String v : new String[]{UHD, HD, "Sky Sports Main Event", "UK: Sky Sports Main Event FHD", "Sky Sports Main Event UHD HDR"}) {
            PicChoice.Chosen c = ch.of(v, T, GAME);
            assertNotNull(v, c);
            assertEquals(v, mine, PicSources.parts(PicChoice.apply(c, auto)).get(0));
            // The automatic ones after it, in case it can't be read.
            assertTrue(v, PicSources.parts(PicChoice.apply(c, auto)).contains(SkyListing.picture("ep-game", 640)));
        }
        // A +1 an hour on is the same airing.
        assertNotNull(ch.of("Sky Sports Main Event +1", T + H, GAME));
        // This airing only: not the next time, nor another channel.
        assertNull(ch.of(HD, T + 24 * H, GAME));
        assertNull(ch.of("Sky Sports Mix HD", T, GAME));
    }

    @Test public void everyTimeTheShowIsOnAppliesOnOtherChannels() {
        PicChoice.Choices ch = new PicChoice.Choices();
        String mine = "https://img.invalid/gogglebox.jpg";
        ch.choose("Channel 4 HD", T, "Gogglebox", mine, PicChoice.SKY, PicChoice.EVERY_TIME, T);
        assertEquals(mine, ch.of("Channel 4", T + 7 * 24 * H, "Gogglebox").url);
        assertEquals(mine, ch.of("More4 HD", T + 3 * H, "Gogglebox").url);
        assertEquals(mine, ch.of("E4 +1", T - 24 * H, "Gogglebox").url);
        assertEquals(PicChoice.EVERY_TIME, ch.of("More4", T, "Gogglebox").scope);
        assertNull(ch.of("Channel 4 HD", T, "Grand Designs"));
        // This airing's own choice comes before the show's.
        ch.choose("Channel 4 HD", T, "Gogglebox", "https://img.invalid/tonight.jpg", PicChoice.GUIDE, PicChoice.THIS_AIRING, T);
        assertEquals("https://img.invalid/tonight.jpg", ch.of("Channel 4", T, "Gogglebox").url);
        assertEquals(mine, ch.of("Channel 4", T + 24 * H, "Gogglebox").url);
    }

    @Test public void resetGoesBackToAutomatic() {
        PicChoice.Choices ch = new PicChoice.Choices();
        ch.choose(UHD, T, GAME, "https://img.invalid/a.jpg", PicChoice.SKY, PicChoice.THIS_AIRING, T);
        ch.choose("Channel 4 HD", T, "Gogglebox", "https://img.invalid/b.jpg", PicChoice.GUIDE, PicChoice.EVERY_TIME, T);
        int v = ch.version();
        // Reset from another version of the channel.
        assertTrue(ch.reset(HD, T, GAME));
        assertTrue(ch.version() != v);
        assertNull(ch.of(UHD, T, GAME));
        String auto = "https://img.invalid/auto.jpg";
        assertEquals(auto, PicChoice.apply(ch.of(UHD, T, GAME), auto));
        assertFalse(ch.reset(HD, T, GAME));
        // A show's reset from any airing of it.
        assertTrue(ch.reset("More4", T + 48 * H, "Gogglebox"));
        assertNull(ch.of("Channel 4 HD", T, "Gogglebox"));
        assertTrue(ch.isEmpty());
    }

    @Test public void choicesKeepAndReadBack() {
        PicChoice.Choices ch = new PicChoice.Choices();
        ch.choose(UHD, T, GAME, "https://img.invalid/a.jpg", PicChoice.SKY, PicChoice.THIS_AIRING, T);
        ch.choose("Channel 4 HD", T, "Gogglebox", "https://img.invalid/b.jpg", PicChoice.GUIDE, PicChoice.EVERY_TIME, T);
        PicChoice.Choices back = new PicChoice.Choices();
        back.parse(ch.format(), T + H);
        assertEquals(2, back.size());
        assertEquals("https://img.invalid/a.jpg", back.of(HD, T, GAME).url);
        assertEquals(PicChoice.SKY, back.of(HD, T, GAME).source);
        assertEquals("https://img.invalid/b.jpg", back.of("E4", T, "Gogglebox").url);
        // An airing long past is let go; a show's is kept.
        PicChoice.Choices later = new PicChoice.Choices();
        later.parse(ch.format(), T + 30L * 24 * H);
        assertNull(later.of(HD, T, GAME));
        assertNotNull(later.of("E4", T, "Gogglebox"));
    }
}
