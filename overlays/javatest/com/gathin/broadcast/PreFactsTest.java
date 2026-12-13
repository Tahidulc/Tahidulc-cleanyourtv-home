package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** The facts under the board before kick-off: only what is known, the followed side's first, their turn. */
public class PreFactsTest {

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TimeZone.getDefault());
        c.clear();
        c.set(y, mo - 1, d, h, mi);
        return c.getTimeInMillis();
    }

    private static PreFacts.Input bare() {
        PreFacts.Input in = new PreFacts.Input();
        in.home = "Riverside";
        in.away = "Harbourside";
        in.homeCode = "RIV";
        in.awayCode = "HAR";
        in.homeId = "101";
        in.awayId = "202";
        return in;
    }

    private static List<String> keys(List<PreFacts.Fact> f) {
        List<String> out = new ArrayList<>();
        for (PreFacts.Fact x : f) out.add(x.key);
        return out;
    }

    private static String text(List<PreFacts.Fact> f, String key) {
        for (PreFacts.Fact x : f) if (x.key.equals(key)) return x.text;
        return null;
    }

    private static JSONObject team(int id, boolean ours) throws Exception {
        return new JSONObject().put("id", id).put("isOurTeam", ours);
    }

    private static JSONObject meeting(int home, int away, String score, String year) throws Exception {
        return new JSONObject().put("home", new JSONObject().put("id", String.valueOf(home)))
                .put("away", new JSONObject().put("id", String.valueOf(away)))
                .put("status", new JSONObject().put("finished", true).put("scoreStr", score))
                .put("time", new JSONObject().put("utcTime", year + "-03-01T15:00:00Z"));
    }

    /** A full read, as before a game: every kind of fact known. */
    private static PreFacts.Input full() throws Exception {
        PreFacts.Input in = bare();
        in.venue = "Riverside Park";
        in.kickoff = at(2026, 12, 12, 20, 0);
        in.now = at(2026, 12, 12, 19, 45);
        in.homeTeamId = 11;
        in.awayTeamId = 22;
        // FotMob's head to head, newest first: Riverside unbeaten in the last three, Harbourside last here in 2019
        JSONArray ms = new JSONArray()
                .put(meeting(22, 11, "1 - 1", "2025"))
                .put(meeting(22, 11, "0 - 2", "2024"))
                .put(meeting(22, 11, "1 - 1", "2023"))
                .put(meeting(11, 22, "0 - 3", "2019"))
                .put(meeting(22, 11, "2 - 0", "2018"));
        in.h2h = new JSONObject().put("matches", ms);
        // Harbourside: three wins in a row (oldest first)
        JSONArray har = new JSONArray();
        String[] scores = {"0 - 1", "1 - 1", "2 - 0", "3 - 1", "1 - 0"};
        for (String s : scores) har.put(new JSONObject().put("score", s).put("home", team(22, true)).put("away", team(99, false)));
        in.awayRun = har;
        // Riverside: ESPN's last five with their scores, scoring in each
        in.homeLast.add(new String[]{"W", "2", "1", "X", "vs", "L"});
        in.homeLast.add(new String[]{"D", "1", "1", "X", "@", "L"});
        in.homeLast.add(new String[]{"L", "1", "2", "X", "vs", "L"});
        in.homeLast.add(new String[]{"W", "3", "0", "X", "@", "L"});
        in.homeLast.add(new String[]{"W", "2", "0", "X", "vs", "L"});
        in.table.add(new String[]{"101", "Riverside", "3", "31", "15"});
        in.table.add(new String[]{"202", "Harbourside", "11", "22", "15"});
        in.win = new int[]{46, 27, 27};
        in.leaders.add(new String[]{"home", "goalsLeaders", "John Smith", "Matches: 4, Goals: 5"});
        in.leaders.add(new String[]{"away", "goalsLeaders", "Ada Brown", "Matches: 15, Goals: 1"});
        in.referee = "J. Marlow";
        in.sky = BoardFx.Sky.RAIN;
        in.windKmh = 22;
        return in;
    }

    @Test public void nothingKnownNothingSaid() {
        assertTrue(PreFacts.build(bare()).isEmpty());
        assertTrue(PreFacts.build(null).isEmpty());
    }

    @Test public void onlyWhatIsKnown() {
        PreFacts.Input in = bare();
        in.venue = "Riverside Park";
        List<PreFacts.Fact> f = PreFacts.build(in);
        assertEquals(1, f.size());
        assertEquals("Riverside Park", f.get(0).text);
        in.kickoff = at(2026, 12, 12, 20, 0);
        in.now = in.kickoff - 30 * 60_000L;
        f = PreFacts.build(in);
        assertEquals("Riverside Park · KO 20:00", text(f, "venue"));
        assertEquals("Line-ups still to come", text(f, "lineups"));
        assertNull(text(f, "win"));
        assertNull(text(f, "table"));
        assertNull(text(f, "ref"));
        assertNull(text(f, "sky"));
    }

    @Test public void aFullRead() throws Exception {
        List<PreFacts.Fact> f = PreFacts.build(full());
        assertEquals("Riverside Park · KO 20:00", text(f, "venue"));
        assertEquals("Last 5 meetings: RIV 1 · 2 draws · HAR 2", text(f, "h2h"));
        assertEquals("Riverside unbeaten in 3 v Harbourside", text(f, "unbeaten"));
        assertEquals("Harbourside's first visit since 2019", text(f, "visit"));
        assertEquals("Riverside: W D L W W", text(f, "form1"));
        assertEquals("Harbourside: 3 wins in a row", text(f, "form2"));
        assertEquals("3rd v 11th · 9 points between them", text(f, "table"));
        assertEquals("Win chance: RIV 46% · Draw 27% · HAR 27%", text(f, "win"));
        assertEquals("J. Smith: 5 goals in 4 games", text(f, "scorer1"));
        assertNull("one goal is no form", text(f, "scorer2"));
        assertEquals("Riverside have scored in each of their last 5", text(f, "streak1"));
        assertNull("a run already said by the form", text(f, "streak2"));
        assertEquals("Referee: J. Marlow", text(f, "ref"));
        assertEquals("At the ground: rain · wind 22 km/h", text(f, "sky"));
        assertEquals("Line-ups still to come", text(f, "lineups"));
    }

    @Test public void theRotationOrder() throws Exception {
        List<String> k = keys(PreFacts.build(full()));
        String[] want = {"venue", "h2h", "form1", "form2", "table", "win", "scorer1", "unbeaten", "streak1", "visit", "lineups", "ref", "sky"};
        List<String> w = new ArrayList<>();
        for (String s : want) w.add(s);
        assertEquals(w, k);
    }

    @Test public void theFollowedSideFirst() throws Exception {
        PreFacts.Input in = full();
        in.mine = 2;
        List<PreFacts.Fact> f = PreFacts.build(in);
        assertEquals("mine", f.get(0).key);
        assertEquals(PreFacts.STAR, f.get(0).icon);
        assertEquals("Harbourside: 3 wins in a row", f.get(0).text);
        // said once
        assertNull(text(f, "form2"));
        in.mine = 1;
        f = PreFacts.build(in);
        assertEquals("Riverside have scored in each of their last 5", f.get(0).text);
        assertNull(text(f, "streak1"));
        // with only the table known, its place
        PreFacts.Input t = bare();
        t.table.add(new String[]{"101", "Riverside", "3", "31", "15"});
        t.mine = 1;
        assertEquals("Riverside are 3rd on 31 points", PreFacts.build(t).get(0).text);
    }

    @Test public void lineUpsInWithTheirShapes() {
        PreFacts.Input in = bare();
        in.kickoff = at(2026, 12, 12, 20, 0);
        in.now = at(2026, 12, 12, 18, 30);
        assertEquals("Line-ups at 19:00", PreFacts.lineups(in).text);
        in.lineups = true;
        assertEquals("Line-ups are in · press OK", PreFacts.lineups(in).text);
        in.homeShape = "4-3-3";
        in.awayShape = "4-2-3-1";
        assertEquals("Line-ups are in · 4-3-3 v 4-2-3-1", PreFacts.lineups(in).text);
    }

    @Test public void aWinChanceThatDoesNotAddUpIsLeftOut() {
        PreFacts.Input in = bare();
        in.win = new int[]{60, 10, 10};
        assertNull(PreFacts.win(in));
        in.win = new int[]{0, 50, 50};
        assertNull(PreFacts.win(in));
    }

    @Test public void tableWordings() {
        PreFacts.Input in = bare();
        in.table.add(new String[]{"101", "R", "1", "40", "15"});
        in.table.add(new String[]{"202", "H", "2", "40", "15"});
        assertEquals("1st v 2nd · level on 40 points", PreFacts.table(in).text);
        in.table.set(1, new String[]{"202", "H", "2", "39", "15"});
        assertEquals("1st v 2nd · 1 point between them", PreFacts.table(in).text);
    }

    @Test public void espnThisSeasonWhenFotMobHasNone() {
        PreFacts.Input in = bare();
        in.meetings.add(new String[]{"2026", "Harbourside", "1", "Riverside", "2", "2026-09-01", "9", "202", "101"});
        assertEquals("This season: Harbourside 1–2 Riverside", PreFacts.h2h(in)[0].text);
    }

    @Test public void theTurnKeepsItsPlace() {
        List<PreFacts.Fact> f = new ArrayList<>();
        f.add(new PreFacts.Fact("a", PreFacts.PIN, "A"));
        f.add(new PreFacts.Fact("b", PreFacts.PIN, "B"));
        f.add(new PreFacts.Fact("c", PreFacts.PIN, "C"));
        PreFacts.Turn t = new PreFacts.Turn();
        assertEquals(0, t.now(f));
        assertEquals(1, t.next(f));
        assertEquals(2, t.next(f));
        assertEquals(0, t.next(f));
        t.next(f);
        // read again with a new fact before it: still on "b"
        f.add(0, new PreFacts.Fact("z", PreFacts.PIN, "Z"));
        assertEquals(2, t.now(f));
        assertEquals("c", f.get(t.next(f)).key);
        // its fact gone: the one in its place
        f.remove(3);
        assertTrue(t.now(f) >= 0);
        assertFalse(new PreFacts.Turn().now(new ArrayList<>()) >= 0);
    }
}
