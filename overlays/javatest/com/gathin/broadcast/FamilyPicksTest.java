package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Family predictions, the same on Homefield TV and the phone: 3 for the exact score and 1 for the right result, picks
 * that lock at the real kick-off (never taken in once made after it), a result only from a TV (a TV keeping its own),
 * the season's totals from 1 August, and the full-time card's lines.
 */
public class FamilyPicksTest {
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private static final long KO = LocalDateTime.of(2026, 12, 12, 20, 0).atZone(LONDON).toInstant().toEpochMilli();

    private static JSONObject item(String key, JSONObject data, long updated, String from, boolean deleted) throws Exception {
        return new JSONObject().put("type", FamilyPicks.TYPE).put("key", key).put("data", data).put("updated", updated)
                .put("from", from).put("deleted", deleted);
    }

    private static Map<String, JSONObject> picks(String game, long ko, Object[][] who) {
        Map<String, JSONObject> m = new LinkedHashMap<>();
        long at = ko - 3_600_000L;
        for (Object[] w : who) {
            String tag = (String) w[0];
            m.put(FamilyPicks.pickKey(game, tag), FamilyPicks.pick(game, tag, (String) w[1], (Integer) w[2], (Integer) w[3], at++, ko, "Riverside", "Harbourside"));
        }
        return m;
    }

    @Test public void threeForTheExactScoreOneForTheResult() {
        assertEquals(3, FamilyPicks.points(2, 1, 2, 1));
        assertEquals(1, FamilyPicks.points(2, 0, 2, 1));
        assertEquals(1, FamilyPicks.points(0, 0, 1, 1));
        assertEquals(0, FamilyPicks.points(1, 1, 2, 1));
        assertEquals(0, FamilyPicks.points(0, 2, 2, 1));
        assertEquals(3, FamilyPicks.points(0, 0, 0, 0));
        assertEquals("exact +3", FamilyPicks.pointsWords(3));
        assertEquals("result +1", FamilyPicks.pointsWords(1));
        assertEquals("no points", FamilyPicks.pointsWords(0));
    }

    @Test public void picksLockAtTheRealKickOff() throws Exception {
        assertTrue(FamilyPicks.open(KO, KO - 1));
        assertFalse(FamilyPicks.open(KO, KO));
        assertFalse(FamilyPicks.open(KO, KO + 60_000L));
        assertFalse(FamilyPicks.open(0, KO));
        // one made before kick-off is taken in; one made at or after it never is, wherever it comes from
        JSONObject before = item(FamilyPicks.pickKey("9001", "@sam"), FamilyPicks.pick("9001", "@sam", "Sam", 2, 0, KO - 1, KO, "", ""), KO - 1, "Pixel", false);
        JSONObject after = item(FamilyPicks.pickKey("9001", "@sam"), FamilyPicks.pick("9001", "@sam", "Sam", 3, 0, KO, KO, "", ""), KO, "Pixel", false);
        assertTrue(FamilyPicks.accept(before, null, true, "Homefield TV"));
        assertTrue(FamilyPicks.accept(before, null, false, null));
        assertFalse(FamilyPicks.accept(after, null, true, "Homefield TV"));
        assertFalse(FamilyPicks.accept(after, null, false, null));
        // a score out of bounds is refused; a removal always goes
        JSONObject silly = item(FamilyPicks.pickKey("9001", "@sam"), new JSONObject().put("h", 99).put("a", 0).put("at", KO - 5).put("ko", KO), KO - 5, "x", false);
        assertFalse(FamilyPicks.accept(silly, null, false, null));
        assertTrue(FamilyPicks.accept(item(FamilyPicks.pickKey("9001", "@sam"), new JSONObject(), KO + 9, "x", true), null, true, "tv"));
        // other kinds of item are not this rule's business
        assertTrue(FamilyPicks.accept(new JSONObject().put("type", "setting").put("key", "board.on"), null, true, "tv"));
    }

    @Test public void theTvIsTheSourceOfResults() throws Exception {
        String me = "Homefield TV (Living room)";
        JSONObject fromTv = item(FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 2, 1, KO, "Riverside", "Harbourside"), KO + 7_000_000L, "Homefield TV (Bedroom)", false);
        JSONObject fromPhone = item(FamilyPicks.resultKey("9001"), new JSONObject().put("g", "9001").put("h", 5).put("a", 0), KO + 8_000_000L, "Pixel", false);
        // the phone takes a TV's result, never one that isn't a TV's
        assertTrue(FamilyPicks.accept(fromTv, null, false, null));
        assertFalse(FamilyPicks.accept(fromPhone, null, false, null));
        assertFalse(FamilyPicks.accept(fromPhone, null, true, me));
        // a TV takes another TV's result when it has none of its own, but keeps the one it wrote at full time itself
        assertTrue(FamilyPicks.accept(fromTv, null, true, me));
        JSONObject mine = item(FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 2, 1, KO, "", ""), KO + 6_000_000L, me, false);
        assertFalse(FamilyPicks.accept(fromTv, mine, true, me));
        JSONObject theirs = item(FamilyPicks.resultKey("9001"), FamilyPicks.result("9001", 2, 1, KO, "", ""), KO + 6_000_000L, "Homefield TV (Kitchen)", false);
        assertTrue(FamilyPicks.accept(fromTv, theirs, true, me));
        // a result is never taken back
        assertFalse(FamilyPicks.accept(item(FamilyPicks.resultKey("9001"), new JSONObject(), KO + 9_000_000L, "x", true), null, false, null));
    }

    @Test public void theSeasonRunsFromTheFirstOfAugust() {
        long aug1 = LocalDateTime.of(2026, 8, 1, 0, 0).atZone(LONDON).toInstant().toEpochMilli();
        assertEquals(aug1, FamilyPicks.seasonStart(KO, LONDON));
        assertEquals(aug1, FamilyPicks.seasonStart(aug1, LONDON));
        long jul31 = aug1 - 1;
        assertEquals(LocalDateTime.of(2025, 8, 1, 0, 0).atZone(LONDON).toInstant().toEpochMilli(), FamilyPicks.seasonStart(jul31, LONDON));
        assertEquals("2026/27", FamilyPicks.seasonName(KO, LONDON));
        assertEquals("2025/26", FamilyPicks.seasonName(jul31, LONDON));
        assertEquals("2099/00", FamilyPicks.seasonName(LocalDateTime.of(2100, 3, 1, 0, 0).atZone(LONDON).toInstant().toEpochMilli(), LONDON));
    }

    @Test public void totalsAddUpOverTheSeasonAndStartAgainInAugust() {
        long last = LocalDateTime.of(2026, 5, 20, 15, 0).atZone(LONDON).toInstant().toEpochMilli();
        long first = LocalDateTime.of(2026, 8, 15, 15, 0).atZone(LONDON).toInstant().toEpochMilli();
        Map<String, JSONObject> all = new LinkedHashMap<>();
        all.putAll(picks("old", last, new Object[][]{{"", "Dad", 1, 0}, {"@sam", "Sam", 1, 0}}));
        all.put(FamilyPicks.resultKey("old"), FamilyPicks.result("old", 1, 0, last, "", ""));
        all.putAll(picks("g1", first, new Object[][]{{"", "Dad", 2, 2}, {"@sam", "Sam", 3, 1}}));
        all.put(FamilyPicks.resultKey("g1"), FamilyPicks.result("g1", 1, 1, first, "", ""));
        all.putAll(picks("g2", KO, new Object[][]{{"", "Dad", 2, 1}}));
        FamilyPicks.Book b = FamilyPicks.Book.of(all);
        long from = FamilyPicks.seasonStart(KO, LONDON), to = FamilyPicks.seasonStart(KO + 400L * 86_400_000L, LONDON);
        Map<String, Integer> t = b.totals(from, to);
        // last season's exact scores don't count; this season Dad has a draw right (1), Sam nothing; g2 not over yet
        assertEquals(Integer.valueOf(1), t.get(""));
        assertEquals(Integer.valueOf(0), t.get("@sam"));
        // and last season's table had 3 each
        long lastFrom = FamilyPicks.seasonStart(last, LONDON);
        assertEquals(Integer.valueOf(3), b.totals(lastFrom, from).get(""));
        List<String[]> table = FamilyPicks.table(b, KO, LONDON);
        assertEquals("Dad", table.get(0)[0]);
        assertEquals("1", table.get(0)[1]);
        assertEquals("Sam", table.get(1)[0]);
    }

    @Test public void theFullTimeCardAsTheMockUp() {
        Map<String, JSONObject> all = new LinkedHashMap<>();
        all.putAll(picks("9001", KO, new Object[][]{{"@ava", "Ava", 0, 2}, {"@mum", "Mum", 1, 1}, {"", "Dad", 2, 1}, {"@sam", "Sam", 2, 0}}));
        // an earlier game this season (3–0): Dad exact (3), Mum the result (1), Sam and Ava nothing
        long earlier = KO - 7L * 86_400_000L;
        all.putAll(picks("8000", earlier, new Object[][]{{"", "Dad", 3, 0}, {"@sam", "Sam", 2, 2}, {"@mum", "Mum", 2, 0}, {"@ava", "Ava", 1, 2}}));
        all.put(FamilyPicks.resultKey("8000"), FamilyPicks.result("8000", 3, 0, earlier, "", ""));
        FamilyPicks.Book b = FamilyPicks.Book.of(all);
        List<FamilyPicks.Row> rows = FamilyPicks.card(b, "9001", 2, 1, KO, LONDON);
        assertEquals(4, rows.size());
        assertEquals("*Dad 2–1 exact +3 6", rows.get(0).toString());
        assertEquals("Sam 2–0 result +1 1", rows.get(1).toString());
        assertEquals("Mum 1–1 no points 1", rows.get(2).toString());
        assertEquals("Ava 0–2 no points 0", rows.get(3).toString());
        assertTrue(rows.get(0).right);
        assertFalse(rows.get(3).right);
        assertEquals("D", rows.get(0).letter());
        // nobody picked: no card
        assertTrue(FamilyPicks.card(b, "7777", 1, 0, KO, LONDON).isEmpty());
        // a tie for the best: both starred; nobody scored: no star
        Map<String, JSONObject> tie = picks("t", KO, new Object[][]{{"", "Dad", 1, 0}, {"@sam", "Sam", 1, 0}, {"@mum", "Mum", 0, 1}});
        List<FamilyPicks.Row> tr = FamilyPicks.card(FamilyPicks.Book.of(tie), "t", 1, 0, KO, LONDON);
        assertTrue(tr.get(0).star && tr.get(1).star);
        assertFalse(tr.get(2).star);
        for (FamilyPicks.Row r : FamilyPicks.card(FamilyPicks.Book.of(tie), "t", 2, 2, KO, LONDON)) assertFalse(r.star);
    }

    @Test public void hiddenUntilKickOff() {
        Map<String, JSONObject> all = picks("9001", KO, new Object[][]{{"", "Dad", 2, 1}});
        FamilyPicks.Book b = FamilyPicks.Book.of(all);
        FamilyPicks.Pick dad = b.of("9001", "");
        assertNotNull(dad);
        assertNull(b.of("9001", "@ava"));
        assertEquals("hidden until kick-off", FamilyPicks.othersWords(dad, KO, KO - 1, null));
        assertEquals("Not yet", FamilyPicks.othersWords(null, KO, KO - 1, null));
        assertEquals("No pick", FamilyPicks.othersWords(null, KO, KO + 1, null));
        assertEquals("picked 2–1", FamilyPicks.othersWords(dad, KO, KO + 1, null));
        assertEquals("picked 2–1 · exact +3", FamilyPicks.othersWords(dad, KO, KO + 9_000_000L, new int[]{2, 1}));
    }

    @Test public void theWords() {
        assertEquals("3 family picks in · make yours on the phone", FamilyPicks.factLine(3));
        assertEquals("1 family pick in · make yours on the phone", FamilyPicks.factLine(1));
        assertEquals("Family predictions open · make yours on the phone", FamilyPicks.factLine(0));
        assertEquals("Your pick: Riverside to win 2–1", FamilyPicks.pickWords("Riverside", "Harbourside", 2, 1));
        assertEquals("Your pick: Harbourside to win 3–0", FamilyPicks.pickWords("Riverside", "Harbourside", 0, 3));
        assertEquals("Your pick: a 1–1 draw", FamilyPicks.pickWords("Riverside", "Harbourside", 1, 1));
        assertEquals("in 1 h 12 min", FamilyPicks.untilWords(KO, KO - 72 * 60_000L));
        assertEquals("in 8 min", FamilyPicks.untilWords(KO, KO - 8 * 60_000L));
        assertEquals("in 2 h", FamilyPicks.untilWords(KO, KO - 120 * 60_000L));
        assertEquals("locked", FamilyPicks.untilWords(KO, KO));
        assertEquals(FamilyPicks.colour("Sam"), FamilyPicks.colour(" sam "));
        assertEquals("p:9001|@sam", FamilyPicks.pickKey("9001", "@sam"));
        assertEquals("p:9001|", FamilyPicks.pickKey("9001", ""));
        assertTrue(FamilyPicks.isPick("p:9001|"));
        assertTrue(FamilyPicks.isResult("r:9001"));
    }
}
