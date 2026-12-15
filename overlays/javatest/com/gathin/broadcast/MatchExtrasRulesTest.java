package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rules of the board's three extras, the same in every app: the score ticker's words, which games it carries and
 * where it goes (ScoreTicker), the Up next card's moment and words (UpNextCard), and my team's setting, side and colour
 * (MyTeam). Made-up clubs.
 */
public class MatchExtrasRulesTest {
    private static ScoreTicker.Item item(String id, String slug, String h, String a, int hs, int as, int state, boolean ht, String detail, long ko) {
        ScoreTicker.Item it = new ScoreTicker.Item(id, slug, h, a, hs, as, state, ht, detail);
        it.kickoff = ko;
        return it;
    }

    // ---- the ticker ----------------------------------------------------------------------------------------------------------

    @Test public void anItemSaysTheClubsTheScoreAndTheMinute() {
        assertEquals("NOR 1–0 MIL 34'", ScoreTicker.text(item("1", "eng.1", "NOR", "MIL", 1, 0, ScoreTicker.LIVE, false, "34'", 0)));
        assertEquals("NOR 1–0 MIL HT", ScoreTicker.text(item("1", "eng.1", "NOR", "MIL", 1, 0, ScoreTicker.LIVE, true, "45'+2'", 0)));
        assertEquals("NOR 2–2 MIL FT", ScoreTicker.text(item("1", "eng.1", "NOR", "MIL", 2, 2, ScoreTicker.POST, false, "FT", 0)));
        ScoreTicker.Item g = item("2", "eng.1", "EAS", "WES", 3, 2, ScoreTicker.LIVE, false, "71'", 0);
        assertEquals("GOAL · EAS 3–2 WES · Halden 71'", ScoreTicker.goalText(g, "Halden", "71'"));
        assertEquals("GOAL · EAS 3–2 WES", ScoreTicker.goalText(g, "", ""));
    }

    @Test public void itCarriesLiveHalfTimeAndFullTimeGamesButNotTheBoardsOrOnesNotStarted() {
        List<ScoreTicker.Item> all = Arrays.asList(
                item("ft", "eng.1", "AAA", "BBB", 1, 1, ScoreTicker.POST, false, "FT", 1),
                item("own", "eng.1", "RIV", "HAR", 2, 1, ScoreTicker.LIVE, false, "88'", 2),
                item("pre", "eng.1", "EAS", "WES", 0, 0, ScoreTicker.PRE, false, "20:00", 3),
                item("ht", "esp.1", "CCC", "DDD", 0, 0, ScoreTicker.LIVE, true, "HT", 4),
                item("live", "eng.1", "NOR", "MIL", 1, 0, ScoreTicker.LIVE, false, "34'", 5));
        List<ScoreTicker.Item> got = ScoreTicker.pick(all, "own");
        List<String> ids = new ArrayList<>();
        for (ScoreTicker.Item it : got) ids.add(it.id);
        // a competition's games together, the one with a game in play first, live before full time
        assertEquals(Arrays.asList("live", "ft", "ht"), ids);
        List<ScoreTicker.Item> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) many.add(item("g" + i, "eng.1", "AAA", "BBB", 0, 0, ScoreTicker.LIVE, false, "10'", i));
        assertEquals(ScoreTicker.MOST, ScoreTicker.pick(many, null).size());
    }

    @Test public void aGoalIsAScoreGoneUpSinceTheLastReadNeverTheFirst() {
        Map<String, int[]> before = new HashMap<>();
        List<ScoreTicker.Item> now = new ArrayList<>(Arrays.asList(item("a", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, false, "70'", 0)));
        assertTrue(ScoreTicker.scored(before, now).isEmpty());
        now.set(0, item("a", "eng.1", "EAS", "WES", 3, 2, ScoreTicker.LIVE, false, "71'", 0));
        assertEquals(Arrays.asList("a"), ScoreTicker.scored(before, now));
        assertTrue("told once", ScoreTicker.scored(before, now).isEmpty());
        // one ruled out: no goal
        now.set(0, item("a", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, false, "73'", 0));
        assertTrue(ScoreTicker.scored(before, now).isEmpty());
    }

    @Test public void itRunsAlongTheBottomInsideTheSafeAreaNeverUnderTheBoard() {
        int barH = Math.round(1080 * ScoreTicker.BAR);
        // the board at the top: the whole width inside the safe area
        assertArrayEquals(new int[]{96, 1026 - barH, 1824, 1026}, ScoreTicker.place(1920, 1080, 96, 54, 640, 112, barH));
        // the board bottom right: beside it on the left
        int[] at = ScoreTicker.place(1920, 1080, 1280, 960, 1824, 1026, barH);
        assertEquals(96, at[0]);
        assertTrue(at[2] < 1280);
        // a board across the bottom: over it
        int[] over = ScoreTicker.place(1920, 1080, 500, 960, 1500, 1026, barH);
        assertTrue(over[3] < 960);
    }

    @Test public void cupsAndLeaguesHaveTheirOwnMarks() {
        assertTrue(ScoreTicker.cup("eng.fa"));
        assertTrue(ScoreTicker.cup("uefa.champions"));
        assertFalse(ScoreTicker.cup("eng.1"));
    }

    // ---- up next --------------------------------------------------------------------------------------------------------------

    @Test public void upNextComesFromThe85thMinuteOrAtFullTime() {
        assertFalse(UpNextCard.due(84, false));
        assertTrue(UpNextCard.due(85, false));
        assertTrue(UpNextCard.due(-1, true));
        assertFalse(UpNextCard.due(-1, false));
    }

    @Test public void itsWords() {
        long now = 1_000_000L;
        assertEquals("in 12 min", UpNextCard.soon(now + 12 * 60_000L, now));
        assertEquals("in 1 h 05", UpNextCard.soon(now + 65 * 60_000L, now));
        assertEquals("starting now", UpNextCard.soon(now - 1, now));
        assertEquals("20:00", UpNextCard.clock(java.time.LocalDate.of(2026, 12, 13).atTime(20, 0).atZone(ZoneId.of("Europe/London")).toInstant().toEpochMilli(),
                ZoneId.of("Europe/London")));
        assertEquals("channel 7", UpNextCard.channelWords(7, "Seven"));
        assertEquals("Seven", UpNextCard.channelWords(0, " Seven "));
        int[] s = UpNextCard.size(58f);
        assertEquals(603, s[0]);
        assertEquals(177, s[1]);
    }

    @Test public void onceAGame() {
        UpNextCard.Once once = new UpNextCard.Once();
        assertTrue(once.may("1"));
        once.shown("1");
        assertFalse(once.may("1"));
        assertTrue(once.may("2"));
        once.again("1");
        assertTrue(once.may("1"));
        assertFalse(once.may(null));
    }

    // ---- my team -------------------------------------------------------------------------------------------------------------

    @Test public void theSettingIsTheClubsIdNameAndColour() {
        assertNull(MyTeam.parse(""));
        assertNull(MyTeam.parse(null));
        assertArrayEquals(new String[]{"361", "Riverside", "e3263d"}, MyTeam.parse(MyTeam.words("361", "Riverside", "e3263d")));
        assertArrayEquals(new String[]{"", "Riverside", ""}, MyTeam.parse(MyTeam.words(null, "Riverside", null)));
        assertEquals("FOLLOWING RIVERSIDE", MyTeam.tag("Riverside"));
    }

    @Test public void itsSideByIdElseByName() {
        String[] t = {"361", "Riverside", ""};
        assertEquals(1, MyTeam.side(t, "361", "362", null, null));
        assertEquals(2, MyTeam.side(t, "100", "361", null, null));
        assertEquals(0, MyTeam.side(t, "100", "101", new String[]{"Riverside"}, null));
        String[] byName = {"", "Riverside", ""};
        assertEquals(2, MyTeam.side(byName, "100", "101", new String[]{"Harbourside"}, new String[]{"riverside"}));
        assertEquals(0, MyTeam.side(null, "361", "362", null, null));
        assertTrue(MyTeam.ours(1, 1));
        assertFalse(MyTeam.ours(1, 2));
        assertFalse(MyTeam.ours(0, 0));
    }

    @Test public void theBoardsColourKeepsWhiteWordsReadable() {
        int red = MyTeam.boardColour(0xFFE3263D, 0);
        assertEquals(0xFFE3263D, red);
        // a yellow kit: its second colour where white reads on it, else deepened until it does
        assertEquals(0xFF123499, MyTeam.boardColour(0xFFFFD400, 0xFF123499));
        int gold = MyTeam.boardColour(0xFFFFD400, 0xFFFFFFFF);
        assertTrue(BoardColours.contrast(BoardColours.WHITE, gold) >= MyTeam.LEAST);
        int white = MyTeam.boardColour(0xFFFFFFFF, 0);
        assertTrue(BoardColours.contrast(BoardColours.WHITE, white) >= MyTeam.LEAST);
    }

    @Test public void theBoardsTakeItWhileItIsSet() {
        try {
            MyTeam.use(0xE3263D);
            assertEquals(0xFFE3263D, MyTeam.colour());
            MyTeam.use(0);
            assertEquals(0, MyTeam.colour());
        } finally {
            MyTeam.use(0);
        }
    }
}
