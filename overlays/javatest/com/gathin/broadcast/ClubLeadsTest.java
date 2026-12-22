package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The trophy alert's clubs and players kept a season (ClubLeads): each club's lead a real player of its roster with a
 * photo (its top scorer; never its goalkeeper, a coach or a manager), the clubs in the table's order, the match's two
 * wanted first, kept a week and read again for a new season. Made-up clubs and players.
 */
public class ClubLeadsTest {

    private static long at(int year, int month, int day) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(year, month, day, 12, 0);
        return c.getTimeInMillis();
    }

    @Test public void aSeasonRunsFromJulyAndWhatIsKeptHoldsAWeek() {
        assertEquals(2026, ClubLeads.season(at(2026, Calendar.DECEMBER, 21)));
        assertEquals(2026, ClubLeads.season(at(2027, Calendar.MARCH, 2)));
        assertEquals(2026, ClubLeads.season(at(2027, Calendar.JUNE, 30)));
        assertEquals(2027, ClubLeads.season(at(2027, Calendar.JULY, 1)));
        long now = at(2026, Calendar.DECEMBER, 21);
        ClubLeads.Kept k = new ClubLeads.Kept();
        k.season = 2026;
        k.checked = now - 6 * 86_400_000L;
        assertTrue(ClubLeads.fresh(k, now));
        k.checked = now - 8 * 86_400_000L;
        assertFalse(ClubLeads.fresh(k, now));
        k.checked = now;
        k.season = 2025;
        assertFalse(ClubLeads.fresh(k, now));
        k.season = 2026;
        k.checked = now + 60_000L;
        assertFalse(ClubLeads.fresh(k, now));
        assertFalse(ClubLeads.fresh(null, now));
        assertEquals(7L * 24 * 3_600_000L, ClubLeads.RECHECK_MS);
    }

    private static FixturePosters.Starter starter(String name, String pos, boolean keeper, double goals, String id, String headshot) {
        FixturePosters.Starter s = new FixturePosters.Starter(name, pos, keeper);
        s.goals = goals;
        s.id = id;
        s.headshot = headshot;
        return s;
    }

    @Test public void aClubsLeadIsItsTopScorerWithAPhotoNeverAKeeperACoachOrAManager() {
        List<FixturePosters.Starter> roster = new ArrayList<>(Arrays.asList(
                starter("Coach Person", "Head Coach", false, 40, "900", ""),
                starter("Manager Person", "Manager", false, 35, "", "https://example.invalid/m.png"),
                starter("Keeper Person", "Goalkeeper", true, 30, "901", ""),
                starter("No Photo", "Forward", false, 12, "", ""),
                starter("Top Scorer", "Forward", false, 9, "123", ""),
                starter("Other Player", "Midfielder", false, 3, "124", "https://example.invalid/124.png")));
        ClubLeads.Lead l = ClubLeads.lead("t9", "Riverside", roster);
        assertEquals("Top Scorer", l.name);
        assertEquals("t9", l.club);
        assertEquals("Riverside", l.clubName);
        assertEquals("123", l.id);
        // his ESPN headshot (the app's own pipeline: FixturePosters), never a picture made up
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/123.png", l.headshot);
        assertEquals(9, l.goals, 0);
        // the ones tried in turn for a photo (PlayerFaces then finds it): the top scorers, best first, no keeper or staff
        List<ClubLeads.Lead> tried = ClubLeads.candidates("t9", "Riverside", roster, ClubLeads.CANDIDATES);
        List<String> names = new ArrayList<>();
        for (ClubLeads.Lead c : tried) names.add(c.name);
        assertEquals(Arrays.asList("No Photo", "Top Scorer", "Other Player"), names);
        assertEquals("", tried.get(0).headshot);
        assertEquals("https://example.invalid/124.png", tried.get(2).headshot);
        assertEquals(1, ClubLeads.candidates("t9", "Riverside", roster, 1).size());
        // the staff's positions as ESPN writes them
        for (String pos : new String[]{"Head Coach", "Manager", "Assistant Coach", "HC", "coach"}) assertTrue(pos, ClubLeads.staff(pos));
        for (String pos : new String[]{"Forward", "Midfielder", "M", "D", "", null}) assertFalse(pos, ClubLeads.staff(pos));
        // none to show: none (the club is passed over, never filled with another's)
        assertNull(ClubLeads.lead("t9", "Riverside", roster.subList(0, 4)));
        assertNull(ClubLeads.lead("t9", "Riverside", new ArrayList<>()));
        assertNull(ClubLeads.lead("t9", "Riverside", null));
    }

    @Test public void theClubsComeInTheTablesOrderTheMatchsTwoWantedFirst() throws Exception {
        // ESPN's standings: one table, its entries not in their order
        JSONObject st = new JSONObject("{\"children\":[{\"standings\":{\"entries\":["
                + "{\"team\":{\"id\":\"3\",\"displayName\":\"Third FC\"},\"stats\":[{\"name\":\"rank\",\"value\":3}]},"
                + "{\"team\":{\"id\":\"1\",\"displayName\":\"First FC\"},\"stats\":[{\"name\":\"rank\",\"value\":1}]},"
                + "{\"team\":{\"id\":\"2\",\"displayName\":\"Second FC\"},\"stats\":[{\"name\":\"points\",\"value\":30},{\"name\":\"rank\",\"value\":2}]},"
                + "{\"team\":{\"id\":\"\"}}]}}]}");
        Map<String, String> names = new HashMap<>();
        assertEquals(Arrays.asList("1", "2", "3"), ClubLeads.order(st, names));
        assertEquals("Second FC", names.get("2"));
        // groups: each group's in order, the groups as listed, a club once
        JSONObject groups = new JSONObject("{\"children\":["
                + "{\"standings\":{\"entries\":[{\"team\":{\"id\":\"b\"},\"stats\":[{\"name\":\"rank\",\"value\":2}]},{\"team\":{\"id\":\"a\"},\"stats\":[{\"name\":\"rank\",\"value\":1}]}]}},"
                + "{\"standings\":{\"entries\":[{\"team\":{\"id\":\"c\"}},{\"team\":{\"id\":\"a\"}}]}}]}");
        assertEquals(Arrays.asList("a", "b", "c"), ClubLeads.order(groups, null));
        assertTrue(ClubLeads.order(null, null).isEmpty());
        // a cup's teams, as listed
        JSONObject teams = new JSONObject("{\"sports\":[{\"leagues\":[{\"teams\":[{\"team\":{\"id\":\"7\",\"displayName\":\"Seven\"}},{\"team\":{\"id\":\"5\",\"name\":\"Five\"}}]}]}]}");
        names.clear();
        assertEquals(Arrays.asList("7", "5"), ClubLeads.teams(teams, names));
        assertEquals("Five", names.get("5"));
        // wanted: the match's two first, then the top TOP (each once)
        List<String> order = new ArrayList<>();
        for (int i = 1; i <= 20; i++) order.add("t" + i);
        assertEquals(Arrays.asList("t14", "t9", "t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8"), ClubLeads.wanted(order, "t14", "t9"));
        assertEquals(Arrays.asList("t2", "t1", "t3", "t4", "t5", "t6", "t7", "t8"), ClubLeads.wanted(order, "t2", "t1"));
        assertEquals(Arrays.asList("t14", "t9"), ClubLeads.wanted(null, "t14", "t9"));
        // enough clubs for six different ones beyond the match's two
        assertTrue(ClubLeads.TOP >= LivePopUpPlates.SIX);
    }

    @Test public void whatIsKeptIsReadBackAndALeadWithNoPhotoIsDropped() throws Exception {
        ClubLeads.Kept k = new ClubLeads.Kept();
        k.season = 2026;
        k.checked = 1234L;
        k.order.addAll(Arrays.asList("t1", "t2"));
        k.names.put("t1", "First FC");
        ClubLeads.Lead l = new ClubLeads.Lead();
        l.club = "t1";
        l.clubName = "First FC";
        l.name = "Top Scorer";
        l.id = "123";
        l.headshot = "https://a.espncdn.com/i/headshots/soccer/players/full/123.png";
        l.goals = 9;
        k.leads.put("t1", l);
        ClubLeads.Lead none = new ClubLeads.Lead();
        none.club = "t2";
        none.name = "No Photo";
        k.leads.put("t2", none);
        ClubLeads.Kept back = ClubLeads.kept(ClubLeads.json(k));
        assertEquals(2026, back.season);
        assertEquals(1234L, back.checked);
        assertEquals(Arrays.asList("t1", "t2"), back.order);
        assertEquals("First FC", back.names.get("t1"));
        assertEquals(1, back.leads.size());
        assertEquals("Top Scorer", back.leads.get("t1").name);
        assertEquals("t1", back.leads.get("t1").club);
        assertEquals(9, back.leads.get("t1").goals, 0);
        assertNull(ClubLeads.kept((JSONObject) null));
    }
}
