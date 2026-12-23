package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * More sports' feeds: ESPN's answers (made-up ones here, in their shape) read as games and tables, what can be turned on
 * (nothing until it is ticked), and what is kept for the page's first look.
 */
public class OtherSportsTest {
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @After public void after() {
        OtherSports.getter = url -> {
            throw new IOException("no network in tests");
        };
        OtherSports.clock = System::currentTimeMillis;
        OtherSports.forget();
    }

    private static JSONObject json(String s) throws Exception {
        return new JSONObject(s.replace('\'', '"'));
    }

    private static String team(String side, String id, String name, String brief, String logo, String score, boolean won) {
        return "{'homeAway':'" + side + "','winner':" + won + ",'score':'" + score + "','team':{'id':'" + id + "','displayName':'" + name
                + "','shortDisplayName':'" + brief + "','abbreviation':'" + brief.substring(0, 3).toUpperCase() + "'"
                + (logo.isEmpty() ? "" : ",'logo':'" + logo + "'") + ",'color':'0a1b2c'}}";
    }

    private static String event(String id, String date, String state, String name, String brief, String clock, String home, String away) {
        return "{'id':'" + id + "','date':'" + date + "','competitions':[{'venue':{'fullName':'Mill Lane'},'status':{'displayClock':'" + clock
                + "','type':{'name':'" + name + "','state':'" + state + "','shortDetail':'" + brief + "'}},'competitors':[" + home + "," + away + "]}]}";
    }

    private static final String RUGBY = "{'leagues':[{'name':'Made-up Prem'}],'events':["
            + event("1", "2026-12-19T15:00Z", "post", "STATUS_FINAL", "FT", "80", team("home", "11", "Northbridge Rugby", "Northbridge", "https://x.example/n.png", "24", false),
                    team("away", "12", "Southgate Saints", "Southgate", "", "37", true)) + ","
            + event("2", "2026-12-19T17:30Z", "in", "STATUS_SECOND_HALF", "67\\u0027", "67", team("home", "13", "Eastfield", "Eastfield", "https://x.example/e.png", "10", false),
                    team("away", "14", "Westbury", "Westbury", "https://x.example/w.png", "7", false)) + ","
            + event("3", "2026-12-19T19:45Z", "pre", "STATUS_SCHEDULED", "12/19 - 2:45 PM EST", "0", team("home", "15", "Highmoor", "Highmoor", "https://x.example/h.png", "0", false),
                    team("away", "16", "Lowfield", "Lowfield", "https://x.example/l.png", "0", false)) + ","
            + event("4", "2026-12-19T20:00Z", "post", "STATUS_POSTPONED", "Postponed", "0", team("home", "17", "Ashby", "Ashby", "https://x.example/a.png", "0", false),
                    team("away", "18", "Oakham", "Oakham", "https://x.example/o.png", "0", false)) + "]}";

    @Test public void aTeamSportsScoreboardIsReadAsGames() throws Exception {
        OtherSports.Entry prem = OtherSports.of("rugby.prem");
        List<OtherSports.Fixture> g = OtherSports.games(json(RUGBY), prem);
        assertEquals(4, g.size());
        OtherSports.Fixture done = g.get(0);
        assertEquals("1", done.id);
        assertEquals("rugby.prem", done.entry);
        assertEquals("the family's name for it, with its logo", "Premiership", done.comp);
        assertEquals(prem.logo, done.compLogo);
        assertEquals("Northbridge Rugby", done.home);
        assertEquals("Northbridge", done.homeShort);
        assertEquals("24", done.homeScore);
        assertEquals("37", done.awayScore);
        assertTrue(done.over());
        assertTrue(done.awayWin);
        assertFalse(done.homeWin);
        assertEquals("FT", done.detail);
        assertEquals("Mill Lane", done.venue);
        assertEquals("0a1b2c", done.homeColour);
        assertEquals("https://x.example/n.png", done.homeLogo);
        assertEquals("a rugby side listed without its crest has it by its number",
                "https://a.espncdn.com/i/teamlogos/rugby/teams/500/12.png", done.awayLogo);
        assertEquals(1_797_692_400_000L, done.start);
        OtherSports.Fixture on = g.get(1);
        assertTrue(on.live());
        assertEquals("67'", on.detail);
        assertEquals("10", on.homeScore);
        OtherSports.Fixture later = g.get(2);
        assertEquals("pre", later.state);
        assertEquals("no score before the start", "", later.homeScore);
        assertEquals("ESPN's American date is not shown", "", later.detail);
        OtherSports.Fixture off = g.get(3);
        assertEquals("Postponed", off.detail);
        assertEquals("a game called off has no result", "", off.awayScore);
        assertTrue(OtherSports.games(null, prem).isEmpty());
        assertTrue(OtherSports.games(json("{'events':[{'id':'9'}]}"), prem).isEmpty());
    }

    private static final String CRICKET = "{'sports':[{'leagues':["
            + "{'id':'8044','name':'Big Bash League','events':[{'id':'c1','date':'2026-12-22T08:15Z','status':'post','title':'9th Match',"
            + "'location':'Perth','fullStatus':{'summary':'Scorchers won by 6 wickets','type':{'state':'post','description':'Result'}},"
            + "'competitors':[{'homeAway':'home','winner':true,'score':'158/4 (18.2/20 ov, target 157)','logo':'https://x.example/ps.png',"
            + "'displayName':'Perth Scorchers','abbreviation':'PS','color':'#f05a28'},"
            + "{'homeAway':'away','winner':false,'score':'156/8','logo':'','displayName':'Hobart Hurricanes','abbreviation':'HH','color':'#674398'}]}]},"
            + "{'id':'9000','name':'Made-up Test Series','events':[{'id':'c2','date':'2026-12-23T00:30Z','status':'in','title':'2nd Test',"
            + "'fullStatus':{'summary':'Day 1: Northland lead by 20 runs','type':{'state':'in','shortDetail':'Stumps'}},"
            + "'competitors':[{'homeAway':'home','score':'245','displayName':'Northland','abbreviation':'NOR'},"
            + "{'homeAway':'away','score':'225 & 40/1','displayName':'Southland','abbreviation':'SOU'}]},"
            + "{'id':'c3','date':'2026-12-26T10:00Z','status':'pre','title':'3rd Test','fullStatus':{'summary':'Match starts in 3 days','type':{'state':'pre'}},"
            + "'competitors':[{'homeAway':'home','score':'','displayName':'Northland','abbreviation':'NOR'},"
            + "{'homeAway':'away','score':'','displayName':'Southland','abbreviation':'SOU'}]}]}]}]}";

    @Test public void cricketsFeedIsReadAsGamesUnderTheirSeries() throws Exception {
        OtherSports.Entry e = OtherSports.of("cricket");
        List<OtherSports.Fixture> g = OtherSports.cricket(json(CRICKET), e);
        assertEquals(3, g.size());
        OtherSports.Fixture bbl = g.get(0);
        assertEquals("Big Bash League", bbl.comp);
        assertEquals("cricket", bbl.entry);
        assertEquals("the overs and the target are left off the score", "158/4", bbl.homeScore);
        assertEquals("156/8", bbl.awayScore);
        assertEquals("Result", bbl.detail);
        assertEquals("Scorchers won by 6 wickets", bbl.note);
        assertEquals("f05a28", bbl.homeColour);
        assertEquals("Perth", bbl.venue);
        assertTrue(bbl.homeWin);
        OtherSports.Fixture test = g.get(1);
        assertTrue(test.live());
        assertEquals("Stumps", test.detail);
        assertEquals("225 & 40/1", test.awayScore);
        assertEquals("Day 1: Northland lead by 20 runs", test.note);
        OtherSports.Fixture next = g.get(2);
        assertEquals("", next.homeScore);
        assertEquals("before it starts, which match it is", "3rd Test", next.note);
        // by day: a match on now counts for today whenever it began
        LocalDate today = LocalDate.of(2026, 12, 23);
        List<OtherSports.Fixture> on = OtherSports.onDay(g, today, LONDON, today);
        assertEquals(1, on.size());
        assertEquals("c2", on.get(0).id);
        assertEquals("c1", OtherSports.onDay(g, today.minusDays(1), LONDON, today).get(0).id);
        assertEquals(1, OtherSports.onDay(g, today.minusDays(1), LONDON, today).size());
        assertEquals("224", OtherSports.innings("224 (38.3/50 ov, target 379)"));
        assertEquals("", OtherSports.innings(null));
    }

    private static String entry(String id, String name, String... stats) {
        StringBuilder b = new StringBuilder("{'team':{'id':'" + id + "','displayName':'" + name + "','logos':[{'href':'https://x.example/" + id + ".png'}]},'stats':[");
        for (int i = 0; i + 1 < stats.length; i += 2) {
            if (i > 0) b.append(',');
            b.append("{'name':'").append(stats[i]).append("','displayValue':'").append(stats[i + 1]).append("'}");
        }
        return b.append("]}").toString();
    }

    @Test public void aLeaguesStandingsAreATableInItsPlaces() throws Exception {
        // ESPN's order is not the table's: the rank says
        String body = "{'children':[{'name':'Made-up Prem','standings':{'seasonDisplayName':'2026-27','entries':["
                + entry("2", "Southgate Saints", "rank", "2", "gamesPlayed", "8", "gamesWon", "5", "gamesDrawn", "1", "gamesLost", "2",
                        "pointsDifference", "+41", "bonusPoints", "4", "points", "26") + ","
                + entry("1", "Northbridge Rugby", "rank", "1", "gamesPlayed", "8", "gamesWon", "7", "gamesDrawn", "0", "gamesLost", "1",
                        "pointsDifference", "+96", "bonusPoints", "5", "points", "33") + "]}}]}";
        OtherSports.Table t = OtherSports.standings(json(body), OtherSports.of("rugby.prem"));
        assertEquals("Premiership", t.title);
        assertEquals("2026-27", t.note);
        assertArrayEquals(new String[]{"P", "W", "D", "L", "+/-", "BP", "Pts"}, t.heads);
        assertEquals(2, t.rows.size());
        assertEquals("1", t.rows.get(0).rank);
        assertEquals("Northbridge Rugby", t.rows.get(0).name);
        assertEquals("https://x.example/1.png", t.rows.get(0).logo);
        assertFalse(t.rows.get(0).flag);
        assertEquals("", t.rows.get(0).group);
        assertArrayEquals(new String[]{"8", "7", "0", "1", "+96", "5", "33"}, t.rows.get(0).cells);
        assertEquals("Southgate Saints", t.rows.get(1).name);
        assertTrue(OtherSports.standings(null, OtherSports.of("rugby.prem")).rows.isEmpty());
    }

    @Test public void conferencesAreGroupsAndAColumnNobodyHasIsLeftOut() throws Exception {
        String body = "{'children':["
                + "{'name':'East','standings':{'entries':[" + entry("b", "Bayside", "playoffSeed", "2", "wins", "9", "losses", "5", "winPercent", ".643", "streak", "L1") + ","
                + entry("a", "Ashford", "playoffSeed", "1", "wins", "12", "losses", "2", "winPercent", ".857", "streak", "W4") + "]}},"
                + "{'name':'West','standings':{'entries':[" + entry("c", "Calder", "playoffSeed", "1", "wins", "10", "losses", "4", "winPercent", ".714", "streak", "W1") + "]}}]}";
        OtherSports.Table t = OtherSports.standings(json(body), OtherSports.of("nfl"));
        // no ties and no points difference in this answer: those columns are not drawn
        assertArrayEquals(new String[]{"W", "L", "Pct", "Strk"}, t.heads);
        assertEquals(3, t.rows.size());
        assertEquals("Ashford", t.rows.get(0).name);
        assertEquals("East", t.rows.get(0).group);
        assertEquals("1", t.rows.get(0).rank);
        assertArrayEquals(new String[]{"12", "2", ".857", "W4"}, t.rows.get(0).cells);
        assertEquals("Bayside", t.rows.get(1).name);
        assertEquals("West", t.rows.get(2).group);
        assertEquals("1", t.rows.get(2).rank);
    }

    @Test public void aToursRankingsAreATableWithFlags() throws Exception {
        String body = "{'rankings':[{'name':'ATP','update':'2026-12-17T08:00Z','ranks':["
                + "{'current':1,'previous':1,'points':10350.0,'athlete':{'displayName':'Aldo Marin','flag':'https://x.example/esp.png'}},"
                + "{'current':2,'previous':4,'points':8120.0,'athlete':{'displayName':'Ben Okafor','flag':{'href':'https://x.example/gbr.png'}}},"
                + "{'current':3,'previous':2,'points':7990.0,'athlete':{'displayName':'Carl Weiss'}}]}]}";
        OtherSports.Table t = OtherSports.rankings(json(body), OtherSports.of("tennis.atp"), 2);
        assertEquals("ATP rankings", t.title);
        assertEquals("Updated 17 Dec", t.note);
        assertArrayEquals(new String[]{"Points", "Move"}, t.heads);
        assertEquals("no more than asked for", 2, t.rows.size());
        assertEquals("1", t.rows.get(0).rank);
        assertEquals("Aldo Marin", t.rows.get(0).name);
        assertTrue(t.rows.get(0).flag);
        assertEquals("https://x.example/esp.png", t.rows.get(0).logo);
        assertArrayEquals(new String[]{"10,350", ""}, t.rows.get(0).cells);
        assertEquals("https://x.example/gbr.png", t.rows.get(1).logo);
        assertArrayEquals(new String[]{"8,120", "+2"}, t.rows.get(1).cells);
        assertEquals("-1", OtherSports.move(2, 3));
        assertEquals("", OtherSports.move(0, 3));
        assertEquals("", OtherSports.thousands(0));
    }

    @Test public void ufcsListsAreGroupsOfFighters() throws Exception {
        String body = "{'rankings':[{'name':'Men\\u0027s Pound for Pound Rankings','ranks':["
                + "{'current':1,'recordSummary':'21-5-0','athlete':{'displayName':'Ade Bello','flag':'https://x.example/ngr.png'}},"
                + "{'current':2,'recordSummary':'18-1-0','athlete':{'displayName':'Ivan Petrov','flag':'https://x.example/rus.png'}},"
                + "{'current':3,'recordSummary':'25-3-0','athlete':{'displayName':'Leo Costa'}}]},"
                + "{'name':'Heavyweight Division Champions (Up to 265 pounds)','ranks':["
                + "{'current':1,'recordSummary':'12-0-0','athlete':{'displayName':'Tom Hale','flag':'https://x.example/eng.png'}}]}]}";
        OtherSports.Table t = OtherSports.fighters(json(body), OtherSports.of("ufc"), 2, 120);
        assertArrayEquals(new String[]{"Record"}, t.heads);
        assertEquals("two of a list at most", 3, t.rows.size());
        assertEquals("Men's pound for pound", t.rows.get(0).group);
        assertEquals("1", t.rows.get(0).rank);
        assertArrayEquals(new String[]{"21-5-0"}, t.rows.get(0).cells);
        assertEquals("Heavyweight champion", t.rows.get(2).group);
        assertEquals("a champion is marked, not numbered", "C", t.rows.get(2).rank);
        assertEquals("Tom Hale", t.rows.get(2).name);
        assertEquals("the most rows in all", 1, OtherSports.fighters(json(body), OtherSports.of("ufc"), 10, 1).rows.size());
    }

    private static String golfer(int order, String name, String score, String... rounds) {
        StringBuilder b = new StringBuilder("{'order':" + order + ",'score':'" + score + "','athlete':{'displayName':'" + name
                + "','flag':{'href':'https://x.example/f" + order + ".png'}},'linescores':[");
        for (int i = 0; i < rounds.length; i++) b.append(i > 0 ? "," : "").append("{'value':").append(rounds[i]).append(".0,'displayValue':'-2','period':").append(i + 1).append("}");
        return b.append("]}").toString();
    }

    @Test public void aGolfToursTournamentIsALeaderboard() throws Exception {
        String body = "{'events':["
                + "{'name':'Last Week Open','date':'2026-12-10T05:00Z','status':{'type':{'state':'post','shortDetail':'Final'}},'competitions':[{'competitors':[]}]},"
                + "{'name':'Kingsway Classic','date':'2026-12-17T05:00Z','status':{'type':{'state':'in','shortDetail':'Round 3 - In Progress'}},'competitions':[{'competitors':["
                + golfer(3, "Cy Dunn", "-9", "67", "70") + "," + golfer(1, "Abe Frost", "-14", "66", "64", "69") + "," + golfer(2, "Bo Grant", "-9", "68", "69") + ","
                + golfer(4, "Di Hart", "-7", "70", "69") + "]}]}]}";
        OtherSports.Table t = OtherSports.leaderboard(json(body), OtherSports.of("golf.pga"), 3);
        assertEquals("the tournament being played", "Kingsway Classic", t.title);
        assertEquals("Round 3 - In Progress", t.note);
        assertArrayEquals(new String[]{"Par", "R1", "R2", "R3"}, t.heads);
        assertEquals(3, t.rows.size());
        assertEquals("1", t.rows.get(0).rank);
        assertEquals("Abe Frost", t.rows.get(0).name);
        assertTrue(t.rows.get(0).flag);
        assertArrayEquals(new String[]{"-14", "66", "64", "69"}, t.rows.get(0).cells);
        assertEquals("tied places as a leaderboard writes them", "T2", t.rows.get(1).rank);
        assertEquals("T2", t.rows.get(2).rank);
        assertArrayEquals(new String[]{"-9", "68", "69", ""}, t.rows.get(1).cells);
        // one still to come: no players, the day it starts
        String soon = "{'events':[{'name':'Desert Classic','date':'2027-01-21T05:00Z','status':{'type':{'state':'pre'}},'competitions':[{'competitors':[]}]}]}";
        OtherSports.Table next = OtherSports.leaderboard(json(soon), OtherSports.of("golf.dpworld"), 40);
        assertEquals("Desert Classic", next.title);
        assertEquals("Starts 21 Jan", next.note);
        assertTrue(next.rows.isEmpty());
        assertTrue(OtherSports.leaderboard(json("{}"), OtherSports.of("golf.pga"), 5).rows.isEmpty());
    }

    @Test public void formulaOnesConstructorsAndCalendar() throws Exception {
        String standings = "{'children':[{'name':'Driver Standings','standings':{'entries':[{'athlete':{'displayName':'Someone'},'stats':[]}]}},"
                + "{'name':'Constructor Standings','standings':{'season':2026,'entries':["
                + "{'team':{'displayName':'Kingsway Racing'},'stats':[{'name':'rank','displayValue':'1'},{'name':'points','displayValue':'640'}]},"
                + "{'team':{'displayName':'Mill Lane GP'},'stats':[{'name':'rank','displayValue':'2'},{'name':'points','displayValue':'512'}]}]}}]}";
        OtherSports.Table teams = OtherSports.f1Teams(json(standings), OtherSports.of("f1.teams"));
        assertEquals("Constructors' championship", teams.title);
        assertEquals("2026", teams.note);
        assertEquals(2, teams.rows.size());
        assertEquals("Kingsway Racing", teams.rows.get(0).name);
        assertArrayEquals(new String[]{"640"}, teams.rows.get(0).cells);
        String board = "{'leagues':[{'calendar':["
                + "{'label':'First Grand Prix','startDate':'2026-03-06T04:30Z','endDate':'2026-03-08T07:00Z'},"
                + "{'label':'Second Grand Prix','startDate':'2026-03-27T10:00Z','endDate':'2026-03-29T15:00Z'},"
                + "{'label':'Third Grand Prix','startDate':'2026-04-30T10:00Z','endDate':'2026-05-02T15:00Z'}]}]}";
        long now = OtherSports.time("2026-03-20T12:00Z");
        OtherSports.Table cal = OtherSports.f1Calendar(json(board), OtherSports.of("f1.calendar"), LONDON, now);
        assertEquals(3, cal.rows.size());
        assertTrue("already run: drawn fainter", cal.rows.get(0).dim);
        assertFalse(cal.rows.get(1).dim);
        assertEquals("1", cal.rows.get(0).rank);
        assertArrayEquals(new String[]{"6\u20138 Mar"}, cal.rows.get(0).cells);
        assertArrayEquals(new String[]{"30 Apr\u20132 May"}, cal.rows.get(2).cells);
        assertEquals("Next: Second Grand Prix \u00b7 27\u201329 Mar", cal.note);
        assertEquals("The season has finished", OtherSports.f1Calendar(json(board), OtherSports.of("f1.calendar"), LONDON, OtherSports.time("2026-12-22T12:00Z")).note);
        assertEquals("8 Mar", OtherSports.span(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 3, 8)));
    }

    @Test public void theDaysWhoseGamesCanBeOnNow() {
        // an afternoon in London: its own day
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 22)), OtherSports.days(OtherSports.time("2026-12-22T15:00Z"), LONDON));
        // one in the morning: an American night's games are still on ESPN's yesterday
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 22)), OtherSports.days(OtherSports.time("2026-12-23T01:00Z"), LONDON));
        // a TV set far from Britain: its own day and GMT's
        assertEquals(Arrays.asList(LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 22)),
                OtherSports.days(OtherSports.time("2026-12-22T15:00Z"), ZoneId.of("Pacific/Auckland")));
    }

    @Test public void nothingIsOnUntilItIsTicked() {
        Set<String> keys = new HashSet<>();
        for (OtherSports.Entry e : OtherSports.ALL) {
            assertTrue("each key once: " + e.key, keys.add(e.key));
            assertTrue(e.key + " shows something", e.hasGames() || e.hasTable());
            assertFalse(e.shows().isEmpty());
            assertFalse(e.sport.isEmpty());
            if (e.hasTable()) assertTrue(OtherSports.tableUrl(e).startsWith("https://site.api.espn.com/apis/"));
        }
        assertTrue(OtherSports.ticked(null).isEmpty());
        assertTrue(OtherSports.ticked(new HashMap<String, Object>()).isEmpty());
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("eng.1", true);
        prefs.put("more.nhl", true);
        prefs.put("more.rugby.prem", true);
        prefs.put("more.cricket", false);
        prefs.put("more.nba", "yes");
        List<OtherSports.Entry> on = OtherSports.ticked(prefs);
        assertEquals("in the list's order", 2, on.size());
        assertEquals("rugby.prem", on.get(0).key);
        assertEquals("nhl", on.get(1).key);
        assertEquals("more.nhl", OtherSports.pref("nhl"));
        assertNull(OtherSports.of("darts"));
        assertEquals("Fixtures, results and table", OtherSports.of("rugby.prem").shows());
        assertEquals("Fixtures and results", OtherSports.of("cricket").shows());
        assertEquals("Rankings", OtherSports.of("tennis.atp").shows());
        assertEquals("Leaderboard", OtherSports.of("golf.pga").shows());
        assertEquals("Race calendar", OtherSports.of("f1.calendar").shows());
        assertEquals("PGA Tour leaderboard", OtherSports.of("golf.pga").tableName());
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/rugby/267979/scoreboard?dates=20261219",
                OtherSports.gamesUrl(OtherSports.of("rugby.prem"), LocalDate.of(2026, 12, 19)));
        assertEquals("https://site.api.espn.com/apis/v2/sports/hockey/nhl/standings", OtherSports.tableUrl(OtherSports.of("nhl")));
        assertEquals("https://site.api.espn.com/apis/site/v2/sports/tennis/wta/rankings", OtherSports.tableUrl(OtherSports.of("tennis.wta")));
    }

    @Test public void whatWasReadIsKeptForThePagesFirstLook() throws Exception {
        File dir = tmp.newFolder("cache");
        long[] now = {OtherSports.time("2026-12-19T18:00Z")};
        OtherSports.clock = () -> now[0];
        int[] asked = {0};
        OtherSports.getter = url -> {
            asked[0]++;
            return RUGBY.replace('\'', '"');
        };
        OtherSports.Entry prem = OtherSports.of("rugby.prem");
        LocalDate day = LocalDate.of(2026, 12, 19);
        assertTrue("nothing kept yet", OtherSports.keptGames(dir, prem, day).isEmpty());
        assertEquals(4, OtherSports.games(dir, prem, day, LONDON, 60_000L).size());
        assertEquals(1, asked[0]);
        // within its minute: as kept, not asked again
        now[0] += 30_000L;
        assertEquals(4, OtherSports.games(dir, prem, day, LONDON, 60_000L).size());
        assertEquals(1, asked[0]);
        // after a restart: from its file, whole
        OtherSports.forget();
        List<OtherSports.Fixture> kept = OtherSports.keptGames(dir, prem, day);
        assertEquals(4, kept.size());
        assertEquals("Northbridge Rugby", kept.get(0).home);
        assertEquals("37", kept.get(0).awayScore);
        assertTrue(kept.get(0).awayWin);
        assertEquals("67'", kept.get(1).detail);
        assertEquals(1_797_692_400_000L, kept.get(0).start);
        // the feed down: what was kept stands
        now[0] += 10 * 60_000L;
        OtherSports.getter = url -> {
            throw new IOException("down");
        };
        assertEquals(4, OtherSports.games(dir, prem, day, LONDON, 60_000L).size());
        assertTrue("another day has nothing", OtherSports.games(dir, prem, day.plusDays(1), LONDON, 60_000L).isEmpty());
        // a table the same way
        OtherSports.Entry atp = OtherSports.of("tennis.atp");
        assertNull(OtherSports.keptTable(dir, atp));
        assertNull("nothing kept and the feed down", OtherSports.table(dir, atp, LONDON, 60_000L));
        OtherSports.getter = url -> "{\"rankings\":[{\"update\":\"2026-12-17T08:00Z\",\"ranks\":[{\"current\":1,\"previous\":2,\"points\":9000,"
                + "\"athlete\":{\"displayName\":\"Aldo Marin\",\"flag\":\"https://x.example/esp.png\"}}]}]}";
        OtherSports.Table t = OtherSports.table(dir, atp, LONDON, 60_000L);
        assertNotNull(t);
        OtherSports.forget();
        OtherSports.Table back = OtherSports.keptTable(dir, atp);
        assertNotNull(back);
        assertEquals("ATP rankings", back.title);
        assertEquals("Updated 17 Dec", back.note);
        assertArrayEquals(new String[]{"Points", "Move"}, back.heads);
        assertEquals("Aldo Marin", back.rows.get(0).name);
        assertTrue(back.rows.get(0).flag);
        assertArrayEquals(new String[]{"9,000", "+1"}, back.rows.get(0).cells);
        // old files are let go
        now[0] += OtherSports.KEEP_MS + 3_600_000L;
        for (File f : new File(dir, OtherSports.DIR).listFiles()) assertTrue(f.setLastModified(now[0] - OtherSports.KEEP_MS - 1_000L));
        OtherSports.prune(dir);
        assertEquals(0, new File(dir, OtherSports.DIR).listFiles().length);
    }
}
