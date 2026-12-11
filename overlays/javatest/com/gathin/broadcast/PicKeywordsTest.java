package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
import java.util.Set;

/**
 * A programme's picture found by its keywords (PicKeywords, PicFinder's step after the title search, and Change picture's
 * Search by keywords): the keywords UK guides' titles give (sport too), every answer scored so another show's picture is
 * never taken, the keyword search in the family's order of sources, a few searches at most, each kept. Every page made
 * up (PicFetch.fake): nothing is fetched.
 */
public class PicKeywordsTest {
    static final long T = Catalogues.isoTime("2026-12-13T17:00:00Z"), H = 3600_000L;
    /** The pages, and every address read (to count the searches). */
    private final List<String> asked = new ArrayList<>();
    private final HashMap<String, String> pages = new HashMap<String, String>() {
        @Override public String get(Object k) {
            asked.add((String) k);
            return super.get(k);
        }
    };

    @Before public void pages() {
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
    }

    @After public void forget() {
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
    }

    private static PicFinder.Programme prog(String channel, String group, String title, String desc) {
        return new PicFinder.Programme(channel, group, title, desc, "", T, T + H, "", "https://logos.invalid/ch.png");
    }

    private static String maze(String q) {
        return String.format(PicKeywords.TVMAZE_SEARCH, q.replace(' ', '+'));
    }

    private static String mazeAnswer(String... nameAndPicture) throws Exception {
        JSONArray a = new JSONArray();
        for (int i = 0; i < nameAndPicture.length; i += 2) {
            a.put(new JSONObject().put("score", 1.0).put("show", new JSONObject().put("name", nameAndPicture[i])
                    .put("image", new JSONObject().put("original", nameAndPicture[i + 1]))));
        }
        return a.toString();
    }

    private static String league(String name, String... fanart) throws Exception {
        JSONObject l = new JSONObject().put("strLeague", name);
        for (int i = 0; i < fanart.length; i++) l.put("strFanart" + (i + 1), fanart[i]);
        return new JSONObject().put("leagues", new JSONArray().put(l)).toString();
    }

    private static int count(List<String> asked, String prefix) {
        int n = 0;
        for (String a : asked) if (a.startsWith(prefix)) n++;
        return n;
    }

    // ---- the keywords ------------------------------------------------------------------------------------------------

    @Test public void ukGuideTitlesGiveTheirKeywords() {
        PicKeywords.Keys ucl = PicKeywords.of("Live: UCL Goals Show Xtra", "", "Sky Sports Main Event HD", PicSources.FOOTBALL);
        assertEquals("UCL Goals Show", ucl.words);
        assertEquals(Collections.singletonList("UCL Goals Show"), ucl.queries);
        assertEquals(Collections.singletonList("4480"), ucl.leagues);
        assertNull(ucl.sides);
        assertTrue(ucl.sport);

        PicKeywords.Keys game = PicKeywords.of("Premier League Football: Arsenal v Chelsea", "", "Sky Sports Main Event", PicSources.FOOTBALL);
        assertEquals("Premier League Football: Arsenal v Chelsea", game.words);
        assertEquals(Arrays.asList("Arsenal", "Chelsea"), Arrays.asList(game.sides));
        assertEquals(Collections.singletonList("4328"), game.leagues);
        // A game is looked for as a game, never by its name.
        assertTrue(game.queries.isEmpty());

        PicKeywords.Keys bang = PicKeywords.of("The Big Bang Theory - S5 E3", "Sheldon and Leonard...", "E4 HD", null);
        assertEquals("The Big Bang Theory", bang.words);
        assertEquals(Collections.singletonList("The Big Bang Theory"), bang.queries);
        assertTrue(bang.leagues.isEmpty());
        assertFalse(bang.sport);

        assertEquals(Collections.singletonList("Ski Sunday"), PicKeywords.of("Ski Sunday Special", "", "BBC Two", null).queries);
        assertEquals("Gogglebox", PicKeywords.of("New: Gogglebox (HD)", "", "Channel 4", null).words);
        assertEquals("Gardeners' World", PicKeywords.clean("BBC Two: Gardeners' World [S] (2026)", "BBC Two HD"));
        assertEquals("Transfer Show", PicKeywords.clean("Sky Sports News: Transfer Show", "UK: Sky Sports News FHD"));
        assertEquals("Doctor Who", PicKeywords.clean("Doctor Who: Series 14, Episode 2", "BBC One"));
        assertEquals("Countryfile Winter", PicKeywords.clean("Countryfile Winter Special 2026", "BBC One"));
        assertEquals(Arrays.asList("Countryfile Winter", "Countryfile"), PicKeywords.of("Countryfile Winter Special 2026", "", "BBC One", null).queries);
        // "Live at the Apollo" and "New Tricks" are names; a guide's "LIVE" in capitals is not.
        assertEquals("Live at the Apollo", PicKeywords.clean("Live at the Apollo", "BBC Two"));
        assertEquals("New Tricks", PicKeywords.clean("New Tricks", "Drama"));
        assertEquals("Premier League Darts", PicKeywords.clean("LIVE Premier League Darts", "Sky Sports Arena"));

        // The more particular competition, its words used once: the darts', not the Premier League's too.
        assertEquals(Collections.singletonList("4554"), PicKeywords.of("LIVE Premier League Darts", "", "Sky Sports Arena", PicSources.DARTS).leagues);
        assertEquals(Collections.singletonList("4849"), PicKeywords.of("Live: Women's Super League: Arsenal v Chelsea", "", "Sky Sports Football",
                PicSources.FOOTBALL).leagues);
        assertEquals(Collections.singletonList("4370"), PicKeywords.of("Formula 1: Abu Dhabi Grand Prix - Race", "", "Sky Sports F1", PicSources.MOTOR).leagues);

        // A colon's head searched after the whole: "The One Show: Christmas Special".
        assertEquals(Arrays.asList("The One Show Christmas", "The One Show"), PicKeywords.of("The One Show: Christmas Special", "", "BBC One", null).queries);

        // A game named only in the description (a sports channel), and its competition there.
        PicKeywords.Keys desc = PicKeywords.of("Live Football", "Arsenal v Chelsea in the Premier League, from the Emirates Stadium.",
                "Sky Sports Main Event", PicSources.FOOTBALL);
        assertEquals(Arrays.asList("Arsenal", "Chelsea"), Arrays.asList(desc.sides));
        assertEquals(Collections.singletonList("4328"), desc.leagues);
        // Names from the description may explain an answer's words.
        assertTrue(desc.support.contains("emirates"));

        // Nothing worth searching: a bulletin on a news channel, a closedown, the channel's own name.
        assertTrue(PicKeywords.of("BBC News at Six", "", "BBC News", PicSources.NEWS).isEmpty());
        assertTrue(PicKeywords.of("Closedown", "", "BBC Four", null).isEmpty());
        assertTrue(PicKeywords.of("Dave", "", "Dave HD", null).isEmpty());
        // "Alien v Predator" is a film's name, not a game: by its name.
        PicKeywords.Keys film = PicKeywords.of("Alien v Predator", "", "Film4", PicSources.FILM);
        assertNull(film.sides);
        assertEquals(Collections.singletonList("Alien v Predator"), film.queries);
    }

    @Test public void theSameKeywordsAreKeptTogether() {
        String a = PicKeywords.of("Ski Sunday Special", "", "BBC Two", null).cacheKey();
        assertEquals(a, PicKeywords.of("Live: Ski Sunday (HD)", "", "BBC Two HD", null).cacheKey());
        assertFalse(a.equals(PicKeywords.of("Ski School", "", "BBC Two", null).cacheKey()));
    }

    // ---- the scoring -------------------------------------------------------------------------------------------------

    @Test public void onlyAGoodMatchIsTaken() {
        Set<String> bang = new HashSet<>(PicKeywords.tokens("The Big Bang Theory - S5 E3"));
        assertEquals(1f, PicKeywords.score("The Big Bang Theory", "The Big Bang Theory", bang, false), 0.001f);
        assertEquals(1f, PicKeywords.score("The Big Bang Theory (US)", "The Big Bang Theory", bang, false), 0.001f);
        // Another show with some of its words, or more of its own, is never taken.
        assertEquals(0f, PicKeywords.score("The Big Bang", "The Big Bang Theory", bang, false), 0f);
        assertEquals(0f, PicKeywords.score("Big Bang Theory: Secrets Revealed", "The Big Bang Theory", bang, false), 0f);
        assertEquals(0f, PicKeywords.score("Bang", "The Big Bang Theory", bang, false), 0f);
        Set<String> ski = new HashSet<>(PicKeywords.tokens("Ski Sunday Special"));
        assertEquals(1f, PicKeywords.score("Ski Sunday", "Ski Sunday", ski, false), 0.001f);
        assertEquals(0f, PicKeywords.score("Sunday Brunch", "Ski Sunday", ski, false), 0f);
        assertEquals(0f, PicKeywords.score("Ski School", "Ski Sunday", ski, false), 0f);
        assertEquals(0f, PicKeywords.score("Sunday", "Ski Sunday", ski, false), 0f);
        assertEquals(0f, PicKeywords.score("Arsenal Fan TV", "Arsenal", new HashSet<>(PicKeywords.tokens("Arsenal")), false), 0f);
        // The airing's own words set aside: "Countryfile" for "Countryfile Winter Special", not "Countryfile Winter Diaries".
        Set<String> cf = new HashSet<>(PicKeywords.tokens("Countryfile Winter Special"));
        assertTrue(PicKeywords.score("Countryfile", "Countryfile Winter", cf, false) >= PicKeywords.AUTO);
        assertEquals(0f, PicKeywords.score("Countryfile Winter Diaries", "Countryfile Winter", cf, false), 0f);
        // A name from the description may explain an answer's word.
        Set<String> withDesc = new HashSet<>(PicKeywords.tokens("Ramsay's Kitchen"));
        assertEquals(0f, PicKeywords.score("Ramsay's Kitchen Nightmares", "Ramsay's Kitchen", withDesc, false), 0f);
        withDesc.add("nightmares");
        assertTrue(PicKeywords.score("Ramsay's Kitchen Nightmares", "Ramsay's Kitchen", withDesc, false) >= PicKeywords.AUTO);
        // By hand, looser: "big bang" finds The Big Bang Theory, still not "Bang Bang".
        Set<String> typed = new HashSet<>(PicKeywords.tokens("big bang"));
        assertTrue(PicKeywords.score("The Big Bang Theory", "big bang", typed, true) >= PicKeywords.BY_HAND);
        assertEquals(0f, PicKeywords.score("Bang Bang", "big bang", typed, true), 0f);
        assertEquals(0f, PicKeywords.score("Big Brother", "big bang", typed, true), 0f);
    }

    @Test public void answersParsedAndRanked() throws Exception {
        Set<String> bang = new HashSet<>(PicKeywords.tokens("The Big Bang Theory"));
        List<PicKeywords.Hit> m = PicKeywords.tvmaze(mazeAnswer("The Big Bang", "https://img.invalid/maze/other.jpg", "The Big Bang Theory",
                "https://img.invalid/maze/tbbt.jpg"), "The Big Bang Theory", bang, false);
        assertEquals(1, m.size());
        assertEquals("https://img.invalid/maze/tbbt.jpg", m.get(0).url);
        JSONObject tmdb = new JSONObject().put("results", new JSONArray()
                .put(new JSONObject().put("media_type", "person").put("name", "The Big Bang Theory").put("profile_path", "/p.jpg"))
                .put(new JSONObject().put("media_type", "tv").put("name", "The Big Bang Theory").put("backdrop_path", "/tbbt.jpg"))
                .put(new JSONObject().put("media_type", "movie").put("title", "The Big Bang").put("backdrop_path", "/bb.jpg")));
        List<PicKeywords.Hit> t = PicKeywords.tmdb(tmdb, "The Big Bang Theory", bang, false);
        assertEquals(1, t.size());
        assertEquals(PicKeywords.TMDB_IMAGES + "/tbbt.jpg", t.get(0).url);
        // A game: the same two sides either way round, any day, the nearest first; another game never.
        String ev = new JSONObject().put("event", new JSONArray()
                .put(new JSONObject().put("strHomeTeam", "Arsenal").put("strAwayTeam", "Chelsea").put("dateEvent", "2025-01-10")
                        .put("strThumb", "https://img.invalid/tsdb/old.jpg"))
                .put(new JSONObject().put("strHomeTeam", "Chelsea").put("strAwayTeam", "Arsenal").put("dateEvent", "2026-09-06")
                        .put("strThumb", "https://img.invalid/tsdb/near.jpg"))
                .put(new JSONObject().put("strHomeTeam", "Arsenal").put("strAwayTeam", "Brighton").put("dateEvent", "2026-12-12")
                        .put("strThumb", "https://img.invalid/tsdb/other.jpg"))).toString();
        List<PicKeywords.Hit> e = PicKeywords.events(ev, "Arsenal", "Chelsea", T);
        assertEquals(2, e.size());
        assertEquals("https://img.invalid/tsdb/near.jpg", e.get(0).url);
        assertEquals(2, PicKeywords.league(league("UEFA Champions League", "https://img.invalid/l/1.jpg", "https://img.invalid/l/2.jpg")).size());
    }

    // ---- in the finder -----------------------------------------------------------------------------------------------

    @Test public void aTitleWithExtraWordsFindsItsShowByKeywords() throws Exception {
        pages.put(maze("Ski Sunday"), mazeAnswer("Sunday Brunch", "https://img.invalid/maze/brunch.jpg", "Ski Sunday",
                "https://img.invalid/maze/ski.jpg"));
        PicFinder.Found f = new PicFinder(null, null, 640, 640).find(prog("BBC Two HD", "UK | Entertainment", "Ski Sunday Special", ""));
        assertEquals("https://img.invalid/maze/ski.jpg", PicSources.parts(f.chain).get(0));
        assertEquals(PicFinder.KEYWORDS, f.source);
        assertEquals(PicChoice.KEYWORDS, f.kinds.get(0));
        assertFalse(f.later);
    }

    @Test public void anUnrelatedShowIsNeverTaken() throws Exception {
        pages.put(maze("Ski Sunday"), mazeAnswer("Sunday Brunch", "https://img.invalid/maze/brunch.jpg", "Ski School",
                "https://img.invalid/maze/school.jpg", "Sunday", "https://img.invalid/maze/sunday.jpg"));
        PicFinder.Found f = new PicFinder(null, null, 640, 640).find(prog("BBC Two HD", "UK | Entertainment", "Ski Sunday Special", ""));
        for (String u : PicSources.parts(f.chain)) assertFalse(u, u.startsWith("https://img.invalid/maze/"));
        assertFalse(f.kinds.contains(PicChoice.KEYWORDS));
    }

    @Test public void sportTakesTheGameOrItsCompetitionsPicture() throws Exception {
        pages.put(String.format(PicKeywords.SPORTSDB_LEAGUE, "4480"), league("UEFA Champions League", "https://img.invalid/l/ucl1.jpg",
                "https://img.invalid/l/ucl2.jpg"));
        int[] tmdb = {0};
        PicFinder finder = new PicFinder(null, null, 640, 640);
        finder.keywords(words -> {
            tmdb[0]++;
            return new JSONObject();
        });
        PicFinder.Found f = finder.find(prog("TNT Sports 1 HD", "UK | Sports", "Live: UCL Goals Show Xtra", ""));
        assertEquals("https://img.invalid/l/ucl1.jpg", PicSources.parts(f.chain).get(0));
        assertEquals(PicChoice.KEYWORDS, f.kinds.get(0));
        // The competition's picture found: no search by name.
        assertEquals(0, tmdb[0]);

        // A game TheSportsDB has on another day: that game's picture (the same two sides), with its crests.
        String ev = new JSONObject().put("event", new JSONArray()
                .put(new JSONObject().put("strHomeTeam", "Arsenal").put("strAwayTeam", "Chelsea").put("dateEvent", "2026-09-06")
                        .put("strTimestamp", "2026-09-06T15:30:00").put("strThumb", "https://img.invalid/tsdb/ars-che.jpg"))).toString();
        pages.put(String.format(Catalogues.SPORTSDB_EVENTS, "Arsenal_vs_Chelsea"), ev);
        PicFinder.Found g = finder.find(prog("Premier Sports 1", "UK | Sports", "Premier League Football: Arsenal v Chelsea", ""));
        assertTrue(g.chain, PicSources.parts(g.chain).contains("https://img.invalid/tsdb/ars-che.jpg"));
        assertTrue(g.kinds.contains(PicChoice.KEYWORDS));
        assertEquals(0, tmdb[0]);
    }

    @Test public void skysDayOnTheSameChannelWithTheSameKeywords() throws Exception {
        pages.put(SkyListing.SERVICES, new JSONObject().put("services", new JSONArray()
                .put(new JSONObject().put("sid", "4002").put("t", "SkySpMainEvHD").put("sf", "HD"))
                .put(new JSONObject().put("sid", "4053").put("t", "Sky Atlantic HD").put("sf", "HD"))).toString());
        sky("4002", event("Live: Test Cricket", T - 3 * H, 3 * H, "ep-cricket"), event("Live: Arsenal v Chelsea", T + H, 2 * H, "ep-game"),
                event("UCL Goals Show", T + 4 * H, H, "ep-goals"));
        sky("4053", event("The Long Harbour", T + 2 * H, H, "ep-harbour"), event("Harbour Extra", T + 3 * H, 20 * 60_000L, "ep-extra"));
        PicFinder f = new PicFinder(null, null, 640, 640);
        // At 5pm the guide's "Live: UCL Goals Show Xtra" (nothing on Sky's list then): Sky's UCL Goals Show at 9pm, no search.
        PicFinder.Programme goals = new PicFinder.Programme("Sky Sports Main Event HD", "UK | Sports", "Live: UCL Goals Show Xtra", "", "",
                T, T + H, "", "");
        PicFinder.Found g = f.find(goals);
        assertEquals(SkyListing.picture("ep-goals", 640), PicSources.parts(g.chain).get(0));
        assertEquals(PicChoice.KEYWORDS, g.kinds.get(0));
        assertEquals(0, count(asked, "https://www.thesportsdb.com/api/v1/json/123/lookupleague"));
        // "Harbour Extra" is another programme than "Harbour", "The Long Harbour" another show.
        PicFinder.Found h = f.find(new PicFinder.Programme("Sky Atlantic HD", "UK | Entertainment", "Harbour", "", "", T, T + H, "", ""));
        for (String u : PicSources.parts(h.chain)) assertFalse(u, u.contains("ep-extra") || u.contains("ep-harbour"));
        assertTrue(PicKeywords.companion("Harbour Extra", "Harbour"));
        assertFalse(PicKeywords.companion("UCL Goals Show", "Live: UCL Goals Show Xtra"));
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

    @Test public void theTitleSearchFirstAndTheKeywordsOnlyWhenItFindsNothing() throws Exception {
        pages.put(String.format(Catalogues.TVMAZE_SHOW, "Gogglebox"), new JSONObject().put("id", 7).put("name", "Gogglebox")
                .put("image", new JSONObject().put("original", "https://img.invalid/maze/goggle.jpg")).toString());
        pages.put(maze("Gogglebox"), mazeAnswer("Gogglebox", "https://img.invalid/maze/goggle-kw.jpg"));
        PicFinder.Found f = new PicFinder(null, null, 640, 640).find(prog("Channel 4 HD", "UK | Entertainment", "Gogglebox", ""));
        assertEquals("https://img.invalid/maze/goggle.jpg", PicSources.parts(f.chain).get(0));
        assertEquals(PicFinder.TVMAZE, f.source);
        assertEquals(0, count(asked, String.format(PicKeywords.TVMAZE_SEARCH, "")));
    }

    @Test public void aFewSearchesAtMostEachKeptByItsKeywords() throws Exception {
        int[] tmdb = {0};
        PicFinder finder = new PicFinder(null, null, 640, 640);
        finder.keywords(words -> {
            tmdb[0]++;
            return new JSONObject();
        });
        // Two searches by name (the whole, the colon's head), each of TMDB and TVMaze: three at most.
        finder.find(prog("BBC One HD", "UK | Entertainment", "The One Show: Christmas Special", ""));
        int first = tmdb[0] + count(asked, String.format(PicKeywords.TVMAZE_SEARCH, ""));
        assertEquals(PicKeywords.MOST_ASKED, first);
        // The same keywords on another channel another day: nothing asked again.
        finder.find(new PicFinder.Programme("BBC One Scotland", "UK | Entertainment", "The One Show: Christmas Special (HD)", "", "",
                T + 24 * H, T + 25 * H, "", ""));
        assertEquals(first, tmdb[0] + count(asked, String.format(PicKeywords.TVMAZE_SEARCH, "")));
    }

    @Test public void tmdbNotNowIsAskedAgainLater() {
        PicFinder finder = new PicFinder(null, null, 640, 640);
        finder.keywords(words -> null);
        PicFinder.Found f = finder.find(prog("BBC Two HD", "UK | Entertainment", "Ski Sunday Special", ""));
        assertTrue(f.later);
    }

    @Test public void searchedByHandWithTheFamilysWords() throws Exception {
        pages.put(maze("big bang"), mazeAnswer("Bang Bang", "https://img.invalid/maze/bangbang.jpg", "The Big Bang Theory",
                "https://img.invalid/maze/tbbt.jpg", "Young Sheldon", "https://img.invalid/maze/young.jpg"));
        PicFinder finder = new PicFinder(null, null, 640, 640);
        finder.keywords(words -> {
            try {
                return new JSONObject().put("results", new JSONArray().put(new JSONObject().put("media_type", "tv")
                        .put("name", "The Big Bang Theory").put("backdrop_path", "/tbbt.jpg")));
            } catch (Exception e) {
                return null;
            }
        });
        PicFinder.Programme p = prog("E4 HD", "UK | Entertainment", "The Big Bang Theory - S5 E3", "");
        assertEquals("The Big Bang Theory", PicFinder.keywordsOf(p));
        List<PicFinder.Candidate> got = finder.searchKeywords(p, "big bang");
        List<String> urls = new ArrayList<>();
        for (PicFinder.Candidate c : got) {
            assertEquals(PicChoice.KEYWORDS, c.source);
            urls.add(c.url);
        }
        assertEquals(Arrays.asList(PicKeywords.TMDB_IMAGES + "/tbbt.jpg", "https://img.invalid/maze/tbbt.jpg"), urls);
        // A competition typed: its pictures.
        pages.put(String.format(PicKeywords.SPORTSDB_LEAGUE, "4328"), league("English Premier League", "https://img.invalid/l/pl.jpg"));
        List<PicFinder.Candidate> pl = finder.searchKeywords(p, "premier league");
        assertEquals("https://img.invalid/l/pl.jpg", pl.get(0).url);
        assertTrue(finder.searchKeywords(p, "  ").isEmpty());
    }

    // ---- the family's order and their own choice ----------------------------------------------------------------------

    @Test public void theKeywordSearchHasItsPlaceInTheOrder() {
        List<String> s = PicChoice.SOURCES;
        assertEquals(s.indexOf(PicChoice.TITLE) + 1, s.indexOf(PicChoice.KEYWORDS));
        assertEquals(s.size() - 1, s.indexOf(PicChoice.GENERIC));
        assertEquals("The keyword search", PicChoice.label(PicChoice.KEYWORDS));
        assertEquals(PicChoice.KEYWORDS, PicChoice.sourceOf(PicFinder.KEYWORDS));
        for (int p : new int[]{PicChoice.BROADCASTERS, PicChoice.MATCH_FIRST, PicChoice.GUIDE_FIRST}) {
            List<String> o = PicChoice.preset(p);
            assertEquals(o.indexOf(PicChoice.TITLE) + 1, o.indexOf(PicChoice.KEYWORDS));
        }
        List<String> sky = PicChoice.Prefs.DEFAULT.orderFor(PicVersions.identity("Sky Sports Main Event"));
        assertEquals(sky.indexOf(PicChoice.TITLE) + 1, sky.indexOf(PicChoice.KEYWORDS));
        // An order kept before the keyword search: it goes after the title search, before the generic picture.
        List<String> kept = PicChoice.parseOrder("match,sky,title,guide,freeview,virgin,series,generic");
        assertEquals(Arrays.asList("match", "sky", "title", "keywords", "guide", "freeview", "virgin", "series", "generic"), kept);
        // Moved by the family: kept where they put it.
        List<String> first = PicChoice.move(PicChoice.SOURCES, s.indexOf(PicChoice.KEYWORDS), 0);
        assertEquals(PicChoice.KEYWORDS, first.get(0));
        assertEquals(first, PicChoice.Prefs.of(PicChoice.CUSTOM, String.join(",", first)).order);
    }

    @Test public void keywordsFirstWhenTheFamilyPutsThemFirst() throws Exception {
        pages.put(maze("Ski Sunday"), mazeAnswer("Ski Sunday", "https://img.invalid/maze/ski.jpg"));
        PicFinder finder = new PicFinder(null, null, 640, 640);
        finder.prefer(PicChoice.Prefs.custom(PicChoice.move(PicChoice.SOURCES, PicChoice.SOURCES.indexOf(PicChoice.KEYWORDS), 0)));
        PicFinder.Programme p = new PicFinder.Programme("BBC Two HD", "UK | Entertainment", "Ski Sunday Special", "", "", T, T + H,
                "https://img.invalid/epg/ski-guide.jpg", "");
        List<PicFinder.Candidate> all = finder.candidates(p);
        assertEquals(PicChoice.KEYWORDS, all.get(0).source);
        assertEquals(PicChoice.GUIDE, all.get(1).source);
        // A picture chosen by hand still comes first.
        PicChoice.Choices mine = new PicChoice.Choices();
        mine.choose(p.channel, p.start, p.title, "https://img.invalid/mine.jpg", PicChoice.GUIDE, PicChoice.THIS_AIRING, T);
        String chain = PicChoice.apply(mine.of(p.channel, p.start, p.title), finder.find(p).chain);
        assertEquals("https://img.invalid/mine.jpg", PicSources.parts(chain).get(0));
    }
}
