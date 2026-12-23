package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.OtherSports;

import org.junit.Test;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** More sports on the phone, the pure decisions: the order of a sport's games, its guide sport, the columns that fit. */
public class MoreFeedsPhoneTest {
    private static final ZoneId UTC = ZoneId.of("UTC");
    /** Midday on a made-up day. */
    private static final long NOON = 1_700_049_600_000L - (1_700_049_600_000L % 86_400_000L) + 12 * 3_600_000L;

    private static OtherSports.Fixture game(String id, String state, long start) {
        OtherSports.Fixture f = new OtherSports.Fixture();
        f.id = id;
        f.state = state;
        f.start = start;
        return f;
    }

    private static List<String> ids(List<OtherSports.Fixture> games) {
        List<String> out = new ArrayList<>();
        for (OtherSports.Fixture f : games) out.add(f.id);
        return out;
    }

    @Test public void liveFirstThenTodaysToComeThenTheLatestResultsThenTomorrows() {
        long h = 3_600_000L, d = 24 * h;
        List<OtherSports.Fixture> all = Arrays.asList(
                game("tomorrow", "pre", NOON + d),
                game("yesterday-result", "post", NOON - d),
                game("tonight", "pre", NOON + 7 * h),
                game("this-morning-result", "post", NOON - 3 * h),
                game("on-now", "in", NOON - h),
                game("this-afternoon", "pre", NOON + 2 * h),
                // out of the page's three days: left out
                game("next-week", "pre", NOON + 7 * d),
                game("last-week", "post", NOON - 7 * d),
                // put off yesterday and never played: left out
                game("yesterday-never", "pre", NOON - d));
        assertEquals(Arrays.asList("on-now", "this-afternoon", "tonight", "this-morning-result", "yesterday-result", "tomorrow"),
                ids(MoreFeeds.order(all, NOON, UTC)));
    }

    @Test public void aGameOnNowCountsWheneverItBegan() {
        // a Test match's fourth day: begun three days ago, on now
        List<OtherSports.Fixture> all = Arrays.asList(game("test-match", "in", NOON - 3 * 86_400_000L));
        assertEquals(Arrays.asList("test-match"), ids(MoreFeeds.order(all, NOON, UTC)));
    }

    @Test public void eachSportsGamesAreLookedForUnderTheGuidesOwnSport() {
        assertEquals(OnTv.RUGBY, MoreFeeds.guideSport(OtherSports.of("rugby.prem")));
        assertEquals(OnTv.RUGBY, MoreFeeds.guideSport(OtherSports.of("league.nrl")));
        assertEquals(OnTv.CRICKET, MoreFeeds.guideSport(OtherSports.of("cricket")));
        assertEquals(OnTv.NHL, MoreFeeds.guideSport(OtherSports.of("nhl")));
        assertEquals(OnTv.MLB, MoreFeeds.guideSport(OtherSports.of("mlb")));
        // rankings and leaderboards list no games: nothing to look for
        assertNull(MoreFeeds.guideSport(OtherSports.of("tennis.atp")));
        assertNull(MoreFeeds.guideSport(null));
    }

    @Test public void aSidesFirstWordIsWhatTheGuideTitleHas() {
        assertEquals("Gloucester", MoreFeeds.firstWord("Gloucester Rugby"));
        assertEquals("Saracens", MoreFeeds.firstWord("Saracens"));
        assertEquals("Perth", MoreFeeds.firstWord("  Perth Scorchers "));
        assertEquals("", MoreFeeds.firstWord(null));
    }

    @Test public void aNarrowPageShowsTheFirstTwoAndTheLastTwoColumns() {
        // rugby's P W D L +/- BP Pts on a phone: P, W, BP, Pts
        assertArrayEquals(new int[]{0, 1, 5, 6}, MoreFeeds.columns(7, 4));
        // they all fit (a tablet's column; a ranking's two)
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6}, MoreFeeds.columns(7, 8));
        assertArrayEquals(new int[]{0, 1}, MoreFeeds.columns(2, 4));
        assertArrayEquals(new int[]{}, MoreFeeds.columns(0, 4));
    }

    @Test public void theCardSaysWhatIsOnOrHowMany() {
        assertEquals("2 live", SportsScreen.moreCount(2, 6, "2026-27"));
        assertEquals("6 games", SportsScreen.moreCount(0, 6, "2026-27"));
        assertEquals("1 game", SportsScreen.moreCount(0, 1, ""));
        // a table alone (a ranking): its own note
        assertEquals("Updated 17 Dec", SportsScreen.moreCount(0, 0, "Updated 17 Dec"));
        assertEquals("", SportsScreen.moreCount(0, 0, null));
    }

    @Test public void aRowsWordsComeFromTheFeed() {
        OtherSports.Fixture f = game("g", "in", NOON);
        f.detail = "2nd Half";
        assertEquals("2nd Half", SportCards.fixtureState(f, "15:00"));
        f.detail = "";
        assertEquals("Live", SportCards.fixtureState(f, "15:00"));
        f.state = "post";
        assertEquals("FT", SportCards.fixtureState(f, "15:00"));
        f.detail = "Result";
        assertEquals("Result", SportCards.fixtureState(f, "15:00"));
        f.state = "pre";
        assertEquals("15:00", SportCards.fixtureState(f, "15:00"));
        // a club by its short name, a country or a cricket side (a three-letter short name) by its own
        assertEquals("Saracens", SportCards.sideName("Saracens Rugby Club", "Saracens"));
        assertEquals("England", SportCards.sideName("England", "ENG"));
        assertEquals("", SportCards.sideName(null, null));
    }

    @Test public void aLogoTooDarkForTheGlassIsToldFromABrightOne() {
        int clear = 0x00000000, navy = 0xFF161A4A, black = 0xFF101010, red = 0xFFD0102A, white = 0xFFFFFFFF;
        // a navy wordmark, a black crest: dark (what is see-through does not count)
        assertTrue(SportCards.dark(new int[]{clear, navy, navy, clear, navy}));
        assertTrue(SportCards.dark(new int[]{black, black, clear}));
        // a red crest, a white logo, a dark one with plenty of white: not
        assertFalse(SportCards.dark(new int[]{red, red, clear}));
        assertFalse(SportCards.dark(new int[]{white, white}));
        assertFalse(SportCards.dark(new int[]{black, white, white}));
        // nothing to see
        assertFalse(SportCards.dark(new int[]{clear, clear}));
    }

    @Test public void thePostersSizeIsTheScreensShortSideSixteenByNine() {
        assertArrayEquals(new int[]{1072, 603}, SportsStills.size(1080, 2340));
        assertArrayEquals(new int[]{1072, 603}, SportsStills.size(2340, 1080));
        // a tablet: never wider than the widest
        assertArrayEquals(new int[]{1280, 720}, SportsStills.size(1600, 2560));
        // never nothing
        assertArrayEquals(new int[]{320, 180}, SportsStills.size(0, 0));
    }
}
