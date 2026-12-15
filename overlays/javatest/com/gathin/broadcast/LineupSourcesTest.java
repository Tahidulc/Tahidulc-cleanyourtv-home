package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/**
 * The line-ups' photo sources' pure parts (LineupSources, the TV launcher's own, shared with Homefield TV and the phone):
 * the Premier League's list matched by name at a club, its older address, TheSportsDB's best match, the flags, the names
 * and clubs, and the order the players are looked up in. Made-up players and clubs.
 */
public class LineupSourcesTest {
    private static final List<String[]> LEAGUE = Arrays.asList(
            new String[]{"1001", "Whitebrook", "Tomas", "Okoro", "Okoro"},
            new String[]{"1002", "Whitebrook", "Diogo", "Lindqvist Teixeira", "Lindqvist"},
            new String[]{"1003", "Riverside", "José María", "Andrés", "Chema"},
            new String[]{"1004", "Riverside", "Ao", "Batista", "Batista"},
            new String[]{"1005", "Calder Town", "Fatawu", "Issahaku", "Fatawu"});

    @Test public void thePremierLeaguesOwnPhotoByNameAtHisClub() {
        assertEquals("https://resources.premierleague.com/premierleague25/photos/players/110x140/1001.png",
                LineupSources.plMatch(LEAGUE, "Tomas Okoro", "Whitebrook"));
        // any of his surnames, or the name the app shows
        assertTrue(LineupSources.plMatch(LEAGUE, "Diogo Lindqvist", "Whitebrook").endsWith("/1002.png"));
        // at his club, the only one by that surname
        assertTrue(LineupSources.plMatch(LEAGUE, "Chema Andrés", "Riverside").endsWith("/1003.png"));
        // the name the app shows is one of his names
        assertTrue(LineupSources.plMatch(LEAGUE, "Fatawu", "Calder Town").endsWith("/1005.png"));
        // not at another club, not someone else
        assertNull(LineupSources.plMatch(LEAGUE, "Tomas Okoro", "Riverside"));
        assertNull(LineupSources.plMatch(LEAGUE, "Kai Nakamura", "Whitebrook"));
        // last season's, on the older address
        assertEquals("https://resources.premierleague.com/premierleague/photos/players/250x250/p1001.png",
                LineupSources.olderPhoto("https://resources.premierleague.com/premierleague25/photos/players/110x140/1001.png"));
        assertNull(LineupSources.olderPhoto(null));
    }

    @Test public void theSportsDbsBestMatchSameClubFirst() throws Exception {
        JSONObject answer = new JSONObject("{\"player\":["
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Tomas Okoro\",\"strTeam\":\"Eastmoor\",\"strCutout\":\"https://x/a.png\",\"strNationality\":\"Ghana\"},"
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"T. Okoro\",\"strTeam\":\"Whitebrook FC\",\"strCutout\":\"https://x/b.png\",\"strNationality\":\"Nigeria\"},"
                + "{\"strSport\":\"Basketball\",\"strPlayer\":\"Tomas Okoro\",\"strTeam\":\"Whitebrook\",\"strCutout\":\"https://x/c.png\"}]}");
        assertArrayEquals(new String[]{"https://x/b.png/medium", "Nigeria"}, LineupSources.bestCutout(answer, "Tomas Okoro", "Whitebrook"));
        // no same club: the same name; no one: ""
        assertArrayEquals(new String[]{"https://x/a.png/medium", "Ghana"}, LineupSources.bestCutout(answer, "Tomas Okoro", "Marsh Vale"));
        assertArrayEquals(new String[]{"", ""}, LineupSources.bestCutout(new JSONObject("{\"player\":null}"), "Tomas Okoro", "Whitebrook"));
    }

    @Test public void namesClubsAndFlags() {
        assertTrue(LineupSources.sameName("Tomás Okoro", "T. Okoro"));
        assertFalse(LineupSources.sameName("Ben White", "Benjamin Whiteman"));
        assertTrue(LineupSources.sameClub("Brighton and Hove Albion", "Brighton & Hove Albion"));
        assertTrue(LineupSources.sameClub("Whitebrook FC", "Whitebrook"));
        assertFalse(LineupSources.sameClub("Riverside", "Whitebrook"));
        assertEquals("https://flagcdn.com/w80/gb-eng.png", LineupSources.flagUrl("England"));
        assertEquals("https://flagcdn.com/w80/ci.png", LineupSources.flagUrl("Côte d'Ivoire"));
        assertNull(LineupSources.flagUrl("Atlantis"));
        assertNull(LineupSources.flagUrl(""));
    }

    @Test public void homeAndAwayInTurn() {
        // the launcher's: the list split in two halves, taken a player from each in turn
        assertEquals(Arrays.asList("h1", "a1", "h2", "a2", "h3", "a3"),
                LineupSources.turns(Arrays.asList("h1", "h2", "h3", "a1", "a2", "a3")));
        assertEquals(Arrays.asList("h1", "a1", "a2"), LineupSources.turns(Arrays.asList("h1", "a1", "a2")));
        assertTrue(LineupSources.turns(Arrays.<String>asList()).isEmpty());
    }

    @Test public void fetchedAheadFromEightyMinutesBeforeKickOff() {
        long min = 60_000L;
        assertTrue(LineupSources.prefetchDue(80 * min));
        assertTrue(LineupSources.prefetchDue(min));
        assertFalse(LineupSources.prefetchDue(81 * min));
        assertFalse(LineupSources.prefetchDue(0));
        assertEquals(60_000L, LineupSources.FILL_MS);
        assertEquals(2_000L, LineupSources.RETRY_MS);
        // ahead of time a refused lookup waits out TheSportsDB's rest, else a moment
        assertEquals(2_000L, LineupSources.retryWait(0));
        assertEquals(40_000L, LineupSources.retryWait(40_000L));
    }

    /** ESPN's names for this season's Premier League clubs, and the ones just down: {full, short, ESPN id, the league's own}. */
    static final String[][] PL = {
            {"Arsenal", "Arsenal", "359", "Arsenal"},
            {"Aston Villa", "Aston Villa", "362", "Aston Villa"},
            {"AFC Bournemouth", "Bournemouth", "349", "Bournemouth"},
            {"Brentford", "Brentford", "337", "Brentford"},
            {"Brighton & Hove Albion", "Brighton", "331", "Brighton"},
            {"Chelsea", "Chelsea", "363", "Chelsea"},
            {"Coventry City", "Coventry", "388", "Coventry City"},
            {"Crystal Palace", "C Palace", "384", "Crystal Palace"},
            {"Everton", "Everton", "368", "Everton"},
            {"Fulham", "Fulham", "370", "Fulham"},
            {"Hull City", "Hull", "306", "Hull City"},
            {"Ipswich Town", "Ipswich", "373", "Ipswich Town"},
            {"Leeds United", "Leeds", "357", "Leeds"},
            {"Liverpool", "Liverpool", "364", "Liverpool"},
            {"Manchester City", "Man City", "382", "Man City"},
            {"Manchester United", "Man Utd", "360", "Man Utd"},
            {"Newcastle United", "Newcastle", "361", "Newcastle"},
            {"Nottingham Forest", "Nottm Forest", "393", "Nott'm Forest"},
            {"Sunderland", "Sunderland", "366", "Sunderland"},
            {"Tottenham Hotspur", "Spurs", "367", "Spurs"},
            {"West Ham United", "West Ham", "371", "West Ham"},
            {"Wolverhampton Wanderers", "Wolves", "380", "Wolves"},
            {"Burnley", "Burnley", "379", "Burnley"},
            {"Leicester City", "Leicester", "375", "Leicester"},
            {"Southampton", "Southampton", "376", "Southampton"}};

    @Test public void everyPremierLeagueClubByEspnsShortAndFullNamesAndId() {
        for (String[] c : PL) {
            PlClubs.Club club = PlClubs.byName(c[0]);
            assertTrue(c[0], club != null);
            assertSame(c[1], club, PlClubs.byName(c[1]));
            assertSame(c[2], club, PlClubs.byEspnId(c[2]));
            assertSame(c[3], club, PlClubs.byName(c[3]));
            assertEquals(c[2], club.espnId);
            assertEquals(c[0], club.name);
            // the league's list (its own short name made full as it is read) and TheSportsDB's names match either
            assertTrue(c[1], LineupSources.sameClub(PlClubs.fullName(c[3]), c[1]));
            assertTrue(c[0], LineupSources.sameClub(c[3], c[0]));
            assertEquals(club.name, LineupSources.clubFor(c[1], null));
            assertEquals(club.name, LineupSources.clubFor("someone", c[2]));
            // and no other club
            for (String[] o : PL) if (o != c) assertFalse(c[1] + "/" + o[1], LineupSources.sameClub(o[0], c[1]));
        }
        // the ways names are written: "&" or "and", FC, AFC, apostrophes, Utd or United, City
        assertTrue(LineupSources.sameClub("Brighton and Hove Albion", "Brighton & Hove Albion FC"));
        assertTrue(LineupSources.sameClub("Nott'm Forest", "Nottingham Forest FC"));
        assertTrue(LineupSources.sameClub("Manchester United FC", "Man United"));
        assertTrue(LineupSources.sameClub("Leeds Utd", "Leeds United"));
        assertTrue(LineupSources.sameClub("Bournemouth", "AFC Bournemouth"));
        assertTrue(LineupSources.sameClub("Man. City", "Manchester City FC"));
        assertFalse(LineupSources.sameClub("Manchester City", "Man Utd"));
        assertFalse(LineupSources.sameClub("Sheffield Wednesday", "Sheffield Utd"));
        assertEquals("Hull City", PlClubs.fullName("Hull"));
        assertEquals("Whitebrook", PlClubs.fullName("Whitebrook"));
        assertNull(PlClubs.byName("Real Madrid"));
        assertEquals("nottm forest", PlClubs.key("Nott’m Forest FC"));
    }

    @Test public void thePremierLeaguesPhotoForEspnsShortClubNames() {
        // the league's list as read: its clubs made full ("Man Utd": "Manchester United")
        List<String[]> league = Arrays.asList(
                new String[]{"5001", PlClubs.fullName("Crystal Palace"), "Jean-Philippe", "Mateta", "Mateta"},
                new String[]{"5002", PlClubs.fullName("Man Utd"), "Bruno Miguel", "Borges Fernandes", "B.Fernandes"},
                new String[]{"5003", PlClubs.fullName("Nott'm Forest"), "Morgan", "Gibbs-White", "Gibbs-White"},
                new String[]{"5004", PlClubs.fullName("Spurs"), "Pedro", "Porro Sauceda", "Pedro Porro"},
                new String[]{"5005", PlClubs.fullName("Brighton"), "Kaoru", "Mitoma", "Mitoma"});
        assertTrue(LineupSources.plMatch(league, "Jean-Philippe Mateta", "C Palace").endsWith("/5001.png"));
        assertTrue(LineupSources.plMatch(league, "Bruno Fernandes", "Man Utd").endsWith("/5002.png"));
        assertTrue(LineupSources.plMatch(league, "Morgan Gibbs-White", "Nottm Forest").endsWith("/5003.png"));
        assertTrue(LineupSources.plMatch(league, "Pedro Porro", "Spurs").endsWith("/5004.png"));
        assertTrue(LineupSources.plMatch(league, "Kaoru Mitoma", "Brighton & Hove Albion").endsWith("/5005.png"));
        assertNull(LineupSources.plMatch(league, "Jean-Philippe Mateta", "Man Utd"));
    }

    @Test public void theSportsDbAskedOneAtATimeAndRestedLongerEachRefusal() {
        SdbGate g = new SdbGate();
        long t = 1_000_000L;
        // the first at once, the next no sooner than the gap (never two in 1.2 s)
        assertEquals(0, g.waitFor(t));
        g.sent(t);
        assertEquals(SdbGate.GAP_MS, g.waitFor(t));
        assertTrue(SdbGate.GAP_MS >= 1_200L);
        assertEquals(SdbGate.GAP_MS - 500, g.waitFor(t + 500));
        assertEquals(0, g.waitFor(t + SdbGate.GAP_MS));
        // refused: 20 s, then 40, 80, 160 and no longer, not ten minutes
        assertEquals(20_000L, g.refused(t));
        assertEquals(20_000L, g.restLeft(t));
        assertEquals(20_000L, g.waitFor(t));
        assertEquals(0, g.restLeft(t + 20_000L));
        assertEquals(40_000L, g.refused(t + 20_000L));
        assertEquals(80_000L, g.refused(t + 60_000L));
        assertEquals(160_000L, g.refused(t + 140_000L));
        assertEquals(160_000L, g.refused(t + 300_000L));
        assertEquals(5, g.refusals());
        // an answer: the next refusal rests it 20 s again
        g.answered();
        assertEquals(20_000L, g.refused(t + 500_000L));
        assertEquals(20_000L, SdbGate.rest(0));
        assertEquals(160_000L, SdbGate.rest(9));
        // what counts as a refusal
        assertTrue(LineupSources.refusal(429));
        assertTrue(LineupSources.refusal(404));
        assertTrue(LineupSources.refusal(503));
        assertFalse(LineupSources.refusal(200));
    }

    @Test public void bothSidesInTurnSoNeitherGetsAllThePhotosFirst() {
        List<String[]> all = Arrays.asList(new String[]{"h1", "C Palace"}, new String[]{"h2", "Crystal Palace"},
                new String[]{"h3", "C Palace"}, new String[]{"a1", "Man Utd"}, new String[]{"a2", "Man Utd"});
        StringBuilder b = new StringBuilder();
        for (String[] p : LineupSources.interleave(all, p -> p[1])) b.append(p[0]).append(' ');
        assertEquals("h1 a1 h2 a2 h3 ", b.toString());
        // the jobs of a line-up, home's then away's: one of each in turn
        List<LineupSources.Job> jobs = new java.util.ArrayList<>();
        for (int i = 0; i < 11; i++) jobs.add(LineupSources.job("Home " + i, "C Palace", "384", null, "eng.1", null));
        for (int i = 0; i < 11; i++) jobs.add(LineupSources.job("Away " + i, "Man Utd", "360", null, "eng.1", null));
        List<LineupSources.Job> order = LineupSources.inTurn(jobs);
        assertEquals(22, order.size());
        for (int i = 0; i < 22; i++) assertEquals((i % 2 == 0 ? "Home " : "Away ") + i / 2, order.get(i).fullName);
        // no sides named: the halves in turn
        assertEquals(Arrays.asList("x", "y", "z"), LineupSources.interleave(Arrays.asList("x", "y", "z"), s -> null));
    }

    @Test public void oneLookupForAClubsPlayers() throws Exception {
        JSONObject answer = new JSONObject("{\"player\":["
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Tomás Okoro\",\"strCutout\":\"https://x/a.png\",\"strNationality\":\"Ghana\"},"
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Ade Lindqvist\",\"strCutout\":null,\"strNationality\":\"Sweden\"},"
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Kai Batista\",\"strCutout\":\"https://x/k.png\",\"strNationality\":\"Brazil\"},"
                + "{\"strSport\":\"Soccer\",\"strPlayer\":\"Kevin Batista\",\"strCutout\":\"https://x/v.png\",\"strNationality\":\"Brazil\"}]}");
        List<String[]> team = LineupSources.teamRoster(answer);
        assertEquals(4, team.size());
        assertArrayEquals(new String[]{"https://x/a.png/medium", "Ghana"}, LineupSources.inTeam(team, "Tomas Okoro"));
        assertArrayEquals(new String[]{"", "Sweden"}, LineupSources.inTeam(team, "Ade Lindqvist"));
        assertArrayEquals(new String[]{"https://x/k.png/medium", "Brazil"}, LineupSources.inTeam(team, "Kai Batista"));
        // two by that name and initial, or none: looked up on his own
        assertNull(LineupSources.inTeam(team, "K. Batista"));
        assertNull(LineupSources.inTeam(team, "Remy Ferreira"));
        assertNull(LineupSources.inTeam(null, "Tomas Okoro"));
        // kept on disk three days, then asked for again
        long now = 1_700_000_000_000L;
        String kept = LineupSources.packTeam(team, now);
        List<String[]> back = LineupSources.unpackTeam(kept, now + LineupSources.TEAM_KEEP_MS - 1, LineupSources.TEAM_KEEP_MS);
        assertEquals(4, back.size());
        assertArrayEquals(team.get(1), back.get(1));
        assertNull(LineupSources.unpackTeam(kept, now + LineupSources.TEAM_KEEP_MS + 1, LineupSources.TEAM_KEEP_MS));
        assertNull(LineupSources.unpackTeam("rubbish", now, LineupSources.TEAM_KEEP_MS));
        assertEquals(3 * 24 * 3_600_000L, LineupSources.TEAM_KEEP_MS);
        // a club's id: ESPN's the same, else by name; women's sides and other sports aside
        JSONObject teams = new JSONObject("{\"teams\":["
                + "{\"idTeam\":\"1\",\"strTeam\":\"Whitebrook\",\"strSport\":\"Netball\",\"idESPN\":\"0\"},"
                + "{\"idTeam\":\"2\",\"strTeam\":\"Whitebrook Women\",\"strSport\":\"Soccer\",\"strGender\":\"Female\"},"
                + "{\"idTeam\":\"3\",\"strTeam\":\"Whitebrook FC\",\"strSport\":\"Soccer\",\"idESPN\":\"77\"},"
                + "{\"idTeam\":\"4\",\"strTeam\":\"Whitebrook Athletic\",\"strSport\":\"Soccer\",\"idESPN\":\"88\"}]}");
        assertEquals("3", LineupSources.pickTeam(teams, "Whitebrook", null));
        assertEquals("4", LineupSources.pickTeam(teams, "Whitebrook", "88"));
        assertEquals("", LineupSources.pickTeam(teams, "Riverside", null));
        // the Premier League's clubs need no asking
        assertEquals("133632", PlClubs.byName("C Palace").sportsDbId);
        assertEquals("133612", PlClubs.byEspnId("360").sportsDbId);
    }
}
