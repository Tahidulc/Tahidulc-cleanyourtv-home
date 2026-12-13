package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** What's on now's order: watched most lately first, favourites helped, then favourites, then the recent ones. */
public class OnNowRankTest {
    private static final long H = 3600_000L, D = 24 * H, NOW = 100 * D;

    private static History.Entry e(String ch, long at) {
        return new History.Entry(ch, "Programme", 0, 0, at, false);
    }

    @Test public void eachProgrammeCountsUntilTheNextOne() {
        Map<String, Double> w = OnNowRank.watched(Arrays.asList(e("b", NOW - H), e("a", NOW - 2 * H)), NOW);
        assertEquals(H, w.get("a"), H * 0.05);
        assertEquals(H, w.get("b"), H * 0.05);
    }

    @Test public void leftOnOvernightCountsThreeHoursAtMost() {
        Map<String, Double> w = OnNowRank.watched(Collections.singletonList(e("a", NOW - 10 * H)), NOW);
        assertTrue(w.get("a") <= OnNowRank.SPELL_MS);
    }

    @Test public void recentWatchingOutweighsOlder() {
        // Two hours a week ago against one hour today.
        List<History.Entry> h = Arrays.asList(e("old", NOW - 7 * D), e("x", NOW - 7 * D + 2 * H), e("new", NOW - 2 * H), e("y", NOW - H));
        List<String> r = OnNowRank.rank(h, null, null, NOW);
        assertTrue(r.indexOf("new") < r.indexOf("old"));
    }

    @Test public void favouritesHelpedThenListedThenRecent() {
        List<History.Entry> h = Arrays.asList(e("a", NOW - 3 * H), e("b", NOW - 2 * H - 15 * 60_000L), e("z", NOW - H));
        // a watched 45 min, b 75 min, z 60 min; a is a favourite (+30 min): 75 min, ties b, before z.
        List<String> r = OnNowRank.rank(h, Arrays.asList("a", "fav"), Arrays.asList("rec", "a", ""), NOW);
        assertEquals(Arrays.asList("a", "b", "z", "fav", "rec"), r);
    }

    @Test public void nothingWatchedNothingKept() {
        assertTrue(OnNowRank.rank(null, null, null, NOW).isEmpty());
        assertEquals(Collections.singletonList("fav"), OnNowRank.rank(null, Collections.singletonList("fav"), null, NOW));
    }
}
