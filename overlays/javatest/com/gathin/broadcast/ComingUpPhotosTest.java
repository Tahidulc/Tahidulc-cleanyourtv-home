package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Coming up's real photos (ComingUpPhotos): each sport's order of sources, the best-known player picked from a team's
 * roster, the fallback from one source and one player to the next and finally to the kit, what is kept, and the prefetch
 * running on its own thread (never the caller's) and putting each photo on its panel the moment it is found. Made-up
 * clubs, players and addresses; no network.
 */
public class ComingUpPhotosTest {

    /** A world of made-up answers: the pictures that load, each source's answers, the store; and who asked from where. */
    static final class Fake implements ComingUpPhotos.World {
        final Map<String, String> bodies = new HashMap<>(), league = new HashMap<>(), cutouts = new HashMap<>(), older = new HashMap<>();
        final Set<String> pictures = new HashSet<>();
        final Map<String, String> store = new HashMap<>();
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());
        final Set<String> threads = Collections.synchronizedSet(new HashSet<>());
        boolean offline;
        long now = 1_000_000_000L;

        private void note(String what) {
            asked.add(what);
            threads.add(Thread.currentThread().getName());
        }

        @Override public String json(String url) {
            note("json " + url);
            return offline ? null : bodies.containsKey(url) ? bodies.get(url) : "{}";
        }

        @Override public boolean loads(String url) {
            note("load " + url);
            return !offline && pictures.contains(url);
        }

        @Override public String league(String name, String club) {
            note("league " + name);
            String u = league.get(name);
            return u != null && pictures.contains(u) ? u : null;
        }

        @Override public String cutout(String name, String club) {
            note("cutout " + name);
            if (offline) return null;
            return cutouts.containsKey(name) ? cutouts.get(name) : "";
        }

        @Override public String older(String name, String club) {
            note("older " + name);
            String u = older.get(name);
            return u != null && pictures.contains(u) ? u : null;
        }

        @Override public String kept(String key) {
            return store.get(key);
        }

        @Override public void keep(String key, String value) {
            store.put(key, value);
        }

        @Override public long now() {
            return now;
        }
    }

    @Before public void clean() {
        ComingUpPhotos.forget();
    }

    @After public void after() {
        ComingUpPhotos.forget();
    }

    // ---- made-up rosters ----------------------------------------------------------------------------------------------

    private static JSONObject stats(double goals, double games) throws Exception {
        JSONArray cats = new JSONArray()
                .put(new JSONObject().put("name", "general").put("stats", new JSONArray().put(new JSONObject().put("name", "appearances").put("value", games))))
                .put(new JSONObject().put("name", "offensive").put("stats", new JSONArray().put(new JSONObject().put("name", "totalGoals").put("value", goals))));
        return new JSONObject().put("splits", new JSONObject().put("categories", cats));
    }

    private static JSONObject footballer(String id, String name, String pos, String shirt, double goals, double games) throws Exception {
        return new JSONObject().put("id", id).put("displayName", name).put("jersey", shirt)
                .put("position", new JSONObject().put("abbreviation", pos)).put("statistics", stats(goals, games));
    }

    /** Harbour Town: a goalkeeper who has played every game, a winger with 6 goals, a striker with 9, a defender with 1. */
    private static String harbour() throws Exception {
        JSONArray a = new JSONArray()
                .put(footballer("11", "Glenn Keeper", "G", "1", 0, 20))
                .put(footballer("12", "Wim Winger", "F", "7", 6, 18))
                .put(footballer("13", "Stan Striker", "F", "9", 9, 17))
                .put(footballer("14", "Dan Defender", "D", "4", 1, 20));
        return new JSONObject().put("team", new JSONObject().put("displayName", "Harbour Town")).put("athletes", a).toString();
    }

    private static final String FOOTBALL_ROSTER = "https://site.api.espn.com/apis/site/v2/sports/soccer/eng.1/teams/901/roster";

    private static ComingUp.Panel football() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "football:1";
        p.sport = ComingUp.FOOTBALL;
        p.home = "Harbour Town";
        p.away = "Kestrel Rovers";
        p.espnLeague = "soccer/eng.1";
        p.homeTeam = "901";
        return p;
    }

    // ---- the order ----------------------------------------------------------------------------------------------------

    @Test public void eachSportHasItsOrderAndTheKitLast() {
        assertEquals(Arrays.asList("league", "cutout", "older", "espn", "kit"), ComingUpPhotos.order(ComingUp.FOOTBALL));
        assertEquals(Arrays.asList("espn", "sportsdb", "kit"), ComingUpPhotos.order(ComingUp.NBA));
        assertEquals(Arrays.asList("espn", "sportsdb", "kit"), ComingUpPhotos.order(ComingUp.NFL));
        for (String s : new String[]{ComingUp.TENNIS, ComingUp.FIGHT, ComingUp.F1}) {
            assertEquals(s, Arrays.asList("own", "espn", "sportsdb", "kit"), ComingUpPhotos.order(s));
        }
    }

    @Test public void headshotsAndTeamsByTheirSport() {
        assertEquals("https://a.espncdn.com/i/headshots/tennis/players/full/77.png", ComingUpPhotos.headshot(ComingUp.TENNIS, "77"));
        assertEquals("https://a.espncdn.com/i/headshots/mma/players/full/5.png", ComingUpPhotos.headshot(ComingUp.FIGHT, "5"));
        assertEquals("https://a.espncdn.com/i/headshots/rpm/players/full/5.png", ComingUpPhotos.headshot(ComingUp.F1, "5"));
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/5.png", ComingUpPhotos.headshot(ComingUp.FOOTBALL, "5"));
        assertEquals("", ComingUpPhotos.headshot(ComingUp.GOLF, "5"));
        assertEquals("", ComingUpPhotos.headshot(ComingUp.NBA, ""));
        assertEquals("abc", ComingUpPhotos.teamFromLogo("https://a.espncdn.com/i/teamlogos/nba/500/abc.png"));
        assertEquals("xyz", ComingUpPhotos.teamFromLogo("https://a.espncdn.com/i/teamlogos/nfl/500/scoreboard/XYZ.png"));
        assertEquals("qq", ComingUpPhotos.teamFromLogo("https://a.espncdn.com/combiner/i?img=/i/teamlogos/nba/500/qq.png&h=80"));
        assertEquals("", ComingUpPhotos.teamFromLogo("https://example.com/logo.png"));
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/teams/abc/roster",
                ComingUpPhotos.rosterUrl("basketball/nba", "ABC"));
        assertEquals("", ComingUpPhotos.rosterUrl("", "abc"));
    }

    // ---- the best-known players -----------------------------------------------------------------------------------------

    @Test public void footballsStarIsTheTopScorerNeverTheKeeper() throws Exception {
        List<ComingUpPhotos.Person> s = ComingUpPhotos.stars(ComingUp.FOOTBALL, harbour(), "Harbour", 3);
        assertEquals(3, s.size());
        assertEquals("Stan Striker", s.get(0).name);
        assertEquals("Wim Winger", s.get(1).name);
        assertEquals("Dan Defender", s.get(2).name);
        assertEquals("Harbour Town", s.get(0).club);
        assertEquals("13", s.get(0).espnId);
        for (ComingUpPhotos.Person p : ComingUpPhotos.stars(ComingUp.FOOTBALL, harbour(), "", 9)) assertNotEquals("Glenn Keeper", p.name);
    }

    @Test public void withNoGoalsYetAForwardInAStarsShirtComesFirst() throws Exception {
        JSONArray a = new JSONArray()
                .put(new JSONObject().put("id", "1").put("displayName", "Mo Mid").put("jersey", "8").put("position", new JSONObject().put("abbreviation", "M")))
                .put(new JSONObject().put("id", "2").put("displayName", "Nate Nine").put("jersey", "9").put("position", new JSONObject().put("abbreviation", "F")));
        List<ComingUpPhotos.Person> s = ComingUpPhotos.stars(ComingUp.FOOTBALL, new JSONObject().put("athletes", a).toString(), "Kestrel Rovers", 1);
        assertEquals("Nate Nine", s.get(0).name);
        assertEquals("Kestrel Rovers", s.get(0).club);
    }

    @Test public void theNbasStarIsTheBestPaidAndTheNflsTheMostExperiencedQuarterback() throws Exception {
        JSONArray nba = new JSONArray()
                .put(new JSONObject().put("id", "1").put("displayName", "Rookie Guard").put("headshot", new JSONObject().put("href", "https://x.example/1.png"))
                        .put("contracts", new JSONArray().put(new JSONObject().put("salary", 2_000_000))))
                .put(new JSONObject().put("id", "2").put("displayName", "Max Contract").put("headshot", new JSONObject().put("href", "https://x.example/2.png"))
                        .put("contracts", new JSONArray().put(new JSONObject().put("salary", 50_000_000))));
        List<ComingUpPhotos.Person> b = ComingUpPhotos.stars(ComingUp.NBA, new JSONObject().put("athletes", nba).toString(), "", 2);
        assertEquals("Max Contract", b.get(0).name);
        assertEquals("https://x.example/2.png", b.get(0).headshot);
        // The NFL's roster comes in groups (offense, defense).
        JSONArray offense = new JSONArray()
                .put(new JSONObject().put("id", "7").put("displayName", "Veteran Receiver").put("experience", new JSONObject().put("years", 12))
                        .put("position", new JSONObject().put("abbreviation", "WR")))
                .put(new JSONObject().put("id", "8").put("displayName", "Young Passer").put("experience", new JSONObject().put("years", 2))
                        .put("position", new JSONObject().put("abbreviation", "QB")))
                .put(new JSONObject().put("id", "9").put("displayName", "Old Passer").put("experience", new JSONObject().put("years", 9))
                        .put("position", new JSONObject().put("abbreviation", "QB")));
        JSONArray groups = new JSONArray().put(new JSONObject().put("position", "offense").put("items", offense));
        List<ComingUpPhotos.Person> f = ComingUpPhotos.stars(ComingUp.NFL, new JSONObject().put("athletes", groups).toString(), "", 3);
        assertEquals("Old Passer", f.get(0).name);
        assertEquals("Young Passer", f.get(1).name);
        assertEquals("Veteran Receiver", f.get(2).name);
    }

    @Test public void aBrokenOrMissingRosterGivesNoOne() {
        assertTrue(ComingUpPhotos.stars(ComingUp.FOOTBALL, null, "", 3).isEmpty());
        assertTrue(ComingUpPhotos.stars(ComingUp.FOOTBALL, "not json", "", 3).isEmpty());
    }

    @Test public void sportsDbGivesTheSameSportsSamePersonsCutout() throws Exception {
        JSONArray players = new JSONArray()
                .put(new JSONObject().put("strPlayer", "Ada Server").put("strSport", "Soccer").put("strCutout", "https://db.example/soccer.png"))
                .put(new JSONObject().put("strPlayer", "Ada Server").put("strSport", "Tennis").put("strCutout", "null").put("strThumb", "https://db.example/thumb.jpg"));
        String body = new JSONObject().put("player", players).toString();
        assertEquals("https://db.example/thumb.jpg/medium", ComingUpPhotos.sportsDbPick(body, "Ada Server", ComingUp.TENNIS));
        assertEquals("", ComingUpPhotos.sportsDbPick(body, "Bea Other", ComingUp.TENNIS));
        assertEquals("", ComingUpPhotos.sportsDbPick(body, "Ada Server", ComingUp.FIGHT));
    }

    // ---- the fallback order -------------------------------------------------------------------------------------------

    @Test public void footballTakesTheLeaguesPhotoFirst() throws Exception {
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.league.put("Stan Striker", "https://league.example/13.png");
        w.cutouts.put("Stan Striker", "https://cut.example/13.png");
        w.pictures.addAll(Arrays.asList("https://league.example/13.png", "https://cut.example/13.png"));
        assertEquals("https://league.example/13.png", ComingUpPhotos.find(w, football(), false));
    }

    @Test public void footballFallsBackCutoutThenLastSeasonThenEspn() throws Exception {
        ComingUp.Panel p = football();
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.cutouts.put("Stan Striker", "https://cut.example/13.png");
        w.older.put("Stan Striker", "https://old.example/13.png");
        w.pictures.addAll(Arrays.asList("https://cut.example/13.png", "https://old.example/13.png",
                "https://a.espncdn.com/i/headshots/soccer/players/full/13.png"));
        assertEquals("https://cut.example/13.png", ComingUpPhotos.find(w, p, false));

        w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.older.put("Stan Striker", "https://old.example/13.png");
        w.pictures.addAll(Arrays.asList("https://old.example/13.png", "https://a.espncdn.com/i/headshots/soccer/players/full/13.png"));
        assertEquals("https://old.example/13.png", ComingUpPhotos.find(w, p, false));

        w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.pictures.add("https://a.espncdn.com/i/headshots/soccer/players/full/13.png");
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/13.png", ComingUpPhotos.find(w, p, false));
        // In that order: the league, the cut-out, last season, then ESPN's.
        List<String> asked = new ArrayList<>();
        for (String a : w.asked) if (a.contains("Stan Striker") || a.contains("/13.png")) asked.add(a.split(" ")[0]);
        assertEquals(Arrays.asList("league", "cutout", "older", "load"), asked);
    }

    @Test public void theNextBestPlayerWhenTheStarHasNoPhoto() throws Exception {
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.cutouts.put("Wim Winger", "https://cut.example/12.png");
        w.pictures.add("https://cut.example/12.png");
        assertEquals("https://cut.example/12.png", ComingUpPhotos.find(w, football(), false));
    }

    @Test public void theKitOnlyWhenNothingAnywhereAndThatIsKeptForAWhile() throws Exception {
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        ComingUp.Panel p = football();
        assertEquals("", ComingUpPhotos.find(w, p, false));
        String kept = w.store.get(ComingUpPhotos.sideKey(p, false));
        assertNotNull(kept);
        assertTrue(kept.startsWith("\t"));
        // Asked again within the miss's time: nothing looked up.
        int before = w.asked.size();
        assertEquals("", ComingUpPhotos.find(w, p, false));
        assertEquals(before, w.asked.size());
        // After it: looked for again.
        w.now += ComingUpPhotos.MISS_MS + 1;
        assertEquals("", ComingUpPhotos.find(w, p, false));
        assertTrue(w.asked.size() > before);
    }

    @Test public void offlineIsNeverKeptAsAMiss() throws Exception {
        Fake w = new Fake();
        w.offline = true;
        ComingUp.Panel p = football();
        assertEquals("", ComingUpPhotos.find(w, p, false));
        assertNull(w.store.get(ComingUpPhotos.sideKey(p, false)));
    }

    @Test public void aFoundPhotoIsKeptAndUsedWhileItLoads() throws Exception {
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.league.put("Stan Striker", "https://league.example/13.png");
        w.pictures.add("https://league.example/13.png");
        ComingUp.Panel p = football();
        ComingUpPhotos.find(w, p, false);
        w.asked.clear();
        assertEquals("https://league.example/13.png", ComingUpPhotos.find(w, p, false));
        assertEquals(Collections.singletonList("load https://league.example/13.png"), w.asked);
    }

    @Test public void tennisTriesTheFeedsOwnThenEspnByIdThenSportsDb() throws Exception {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "tennis:5";
        p.sport = ComingUp.TENNIS;
        p.home = "Server";
        p.away = "Volley";
        p.homeWho = "Ada Server";
        p.homeAthlete = "77";
        p.homePhoto = "https://feed.example/ada.png";
        String espn = "https://a.espncdn.com/i/headshots/tennis/players/full/77.png";
        Fake w = new Fake();
        w.pictures.addAll(Arrays.asList("https://feed.example/ada.png", espn));
        assertEquals("https://feed.example/ada.png", ComingUpPhotos.find(w, p, false));

        w = new Fake();
        w.pictures.add(espn);
        assertEquals(espn, ComingUpPhotos.find(w, p, false));

        w = new Fake();
        String db = PlayerFaces.searchUrl("Ada Server");
        w.bodies.put(db, new JSONObject().put("player", new JSONArray().put(new JSONObject().put("strPlayer", "Ada Server")
                .put("strSport", "Tennis").put("strCutout", "https://db.example/ada.png"))).toString());
        w.pictures.add("https://db.example/ada.png/medium");
        assertEquals("https://db.example/ada.png/medium", ComingUpPhotos.find(w, p, false));
    }

    @Test public void aRaceShowsItsLeadingDriversAndAGolfDayItsMark() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "f1:9";
        p.sport = ComingUp.F1;
        p.event = "Harbour Grand Prix";
        p.homeWho = "Lead Driver";
        p.homeOwn.add("https://f1.example/lead.webp");
        p.homeOwn.add("https://a.espncdn.com/i/headshots/rpm/players/full/1.png");
        Fake w = new Fake();
        w.pictures.add("https://a.espncdn.com/i/headshots/rpm/players/full/1.png");
        assertTrue(p.solo());
        assertEquals("https://a.espncdn.com/i/headshots/rpm/players/full/1.png", ComingUpPhotos.find(w, p, false));
        assertFalse(ComingUpPhotos.wanted(p, true));
        assertEquals("", ComingUpPhotos.find(w, p, true));

        ComingUp.Panel golf = new ComingUp.Panel();
        golf.key = "golf:1";
        golf.sport = ComingUp.GOLF;
        golf.event = "Harbour Open";
        Fake none = new Fake();
        assertEquals("", ComingUpPhotos.find(none, golf, false));
        assertTrue(none.asked.isEmpty());
    }

    @Test public void theNbaUsesTheRostersHeadshotThenSportsDb() throws Exception {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "nba:3";
        p.sport = ComingUp.NBA;
        p.home = "Gulls";
        p.away = "Owls";
        p.espnLeague = "basketball/nba";
        p.homeTeam = "gul";
        JSONArray a = new JSONArray().put(new JSONObject().put("id", "40").put("displayName", "Max Contract")
                .put("headshot", new JSONObject().put("href", "https://a.espncdn.com/i/headshots/nba/players/full/40.png"))
                .put("contracts", new JSONArray().put(new JSONObject().put("salary", 40_000_000))));
        Fake w = new Fake();
        w.bodies.put(ComingUpPhotos.rosterUrl("basketball/nba", "gul"), new JSONObject().put("athletes", a).toString());
        w.pictures.add("https://a.espncdn.com/i/headshots/nba/players/full/40.png");
        assertEquals("https://a.espncdn.com/i/headshots/nba/players/full/40.png", ComingUpPhotos.find(w, p, false));
        // No team to look up on the away side, nothing of its own: its kit, nothing asked.
        w.asked.clear();
        assertEquals("", ComingUpPhotos.find(w, p, true));
        assertTrue(w.asked.isEmpty());
    }

    // ---- the prefetch -------------------------------------------------------------------------------------------------

    @Test public void prefetchNeverWorksOnTheCallersThreadAndPutsEachPhotoOnItsPanel() throws Exception {
        Fake w = new Fake();
        w.bodies.put(FOOTBALL_ROSTER, harbour());
        w.league.put("Stan Striker", "https://league.example/13.png");
        w.pictures.add("https://league.example/13.png");
        ComingUp.Panel p = football();
        // The work queued, not run: nothing asked of the world while prefetch is called.
        BlockingQueue<Runnable> queued = new ArrayBlockingQueue<>(16);
        Executor later = queued::add;
        BlockingQueue<Runnable> mainQueue = new ArrayBlockingQueue<>(16);
        Executor main = mainQueue::add;
        List<String> found = new ArrayList<>();
        ComingUpPhotos.listen(found::add);
        ComingUpPhotos.prefetch(Collections.singletonList(p), w, later, main);
        assertTrue(w.asked.isEmpty());
        assertEquals("", p.homePhoto);
        // Run on a thread of its own.
        ExecutorService pool = Executors.newSingleThreadExecutor(r -> new Thread(r, "photos-test-worker"));
        CountDownLatch done = new CountDownLatch(1);
        Runnable job = queued.take();
        pool.execute(() -> {
            job.run();
            done.countDown();
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        pool.shutdown();
        assertEquals(Collections.singleton("photos-test-worker"), w.threads);
        assertFalse(w.threads.contains(Thread.currentThread().getName()));
        // Still not on the panel until the main thread's turn; then on it, and its listener told.
        assertEquals("", p.homePhoto);
        while (!mainQueue.isEmpty()) mainQueue.take().run();
        assertEquals(Arrays.asList("football:1", "football:1"), found);
        assertTrue(ComingUpPhotos.apply(p));
        assertEquals("https://league.example/13.png", p.homePhoto);
        assertEquals("", p.awayPhoto);
        // A panel made again later (the same game) has it at once.
        ComingUp.Panel again = football();
        ComingUpPhotos.apply(Collections.singletonList(again));
        assertEquals("https://league.example/13.png", again.homePhoto);
    }

    @Test public void prefetchAsksOnceForTheSamePanels() {
        Fake w = new Fake();
        List<Runnable> queued = new ArrayList<>();
        ComingUpPhotos.prefetch(Arrays.asList(football(), football()), w, queued::add, Runnable::run);
        ComingUpPhotos.prefetch(Collections.singletonList(football()), w, queued::add, Runnable::run);
        assertEquals(1, queued.size());
    }

    @Test public void thePanelsPicturesComeFromMemoryFirst() {
        List<String> asked = new ArrayList<>();
        ComingUpArt.Pics app = (url, w, h) -> {
            asked.add(url);
            return null;
        };
        assertNull(ComingUpPhotos.pics(app).get("https://league.example/13.png", 10, 10));
        assertEquals(Collections.singletonList("https://league.example/13.png"), asked);
    }
}
