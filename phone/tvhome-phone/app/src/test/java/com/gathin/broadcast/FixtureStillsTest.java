package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sports' fixture stills: which moment a fixture's poster shows and what its middle says, what a picture is kept under,
 * the few kept (the one used longest ago let go), and the making itself with made-up art: only the latest asked for is
 * made, a goal makes the score again on the poster held (its pictures made once), a fixture with no poster is not tried
 * again at once.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class FixtureStillsTest {
    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @After public void after() {
        FixtureStills.clock = System::currentTimeMillis;
    }

    @Test public void theMomentFollowsTheGame() {
        assertEquals(FixturePosters.PRE, FixtureStills.moment(false, false, false));
        assertEquals(FixtureStills.LIVE, FixtureStills.moment(true, false, false));
        assertEquals(FixturePosters.HT, FixtureStills.moment(true, true, false));
        assertEquals(FixturePosters.FT, FixtureStills.moment(false, false, true));
        // over wins: a finished game is never shown as live
        assertEquals(FixturePosters.FT, FixtureStills.moment(true, true, true));
    }

    @Test public void aLiveGameSaysLiveAndItsMinute() {
        assertEquals("LIVE 67'", FixtureStills.liveLabel("67'"));
        assertEquals("LIVE 45'+2'", FixtureStills.liveLabel(" 45'+2' "));
        assertEquals("LIVE", FixtureStills.liveLabel(""));
        assertEquals("LIVE", FixtureStills.liveLabel(null));
        assertEquals("LIVE", FixtureStills.liveLabel("Live"));
    }

    @Test public void theMiddleSaysVsThenTheScoreUnderItsLabel() {
        assertArrayEquals(new String[]{null, null}, FixtureStills.middle(FixturePosters.PRE, "", -1, -1));
        assertArrayEquals(new String[]{"HALF TIME", "1 \u2013 0"}, FixtureStills.middle(FixturePosters.HT, "HT", 1, 0));
        assertArrayEquals(new String[]{"FULL TIME", "2 \u2013 1"}, FixtureStills.middle(FixturePosters.FT, "FT", 2, 1));
        assertArrayEquals(new String[]{"LIVE 67'", "1 \u2013 0"}, FixtureStills.middle(FixtureStills.LIVE, "67'", 1, 0));
        // a score not known is never made up
        assertArrayEquals(new String[]{"LIVE", null}, FixtureStills.middle(FixtureStills.LIVE, "", -1, -1));
        assertArrayEquals(new String[]{"FULL TIME", null}, FixtureStills.middle(FixturePosters.FT, "", -1, 2));
    }

    @Test public void aPictureIsKeptUnderWhatItsMiddleSays() {
        String base = FixtureStills.base("g1", "poster", "Sky Sports", 740, 416);
        assertEquals(base + "|pre", FixtureStills.key(base, FixturePosters.PRE, "67'", 3, 1));
        assertEquals(FixtureStills.key(base, null, "", -1, -1), FixtureStills.key(base, FixturePosters.PRE, "", 0, 0));
        // a goal, or the next minute, is another picture; the same again is the one kept
        assertNotEquals(FixtureStills.key(base, FixtureStills.LIVE, "67'", 1, 0), FixtureStills.key(base, FixtureStills.LIVE, "67'", 2, 0));
        assertNotEquals(FixtureStills.key(base, FixtureStills.LIVE, "67'", 1, 0), FixtureStills.key(base, FixtureStills.LIVE, "68'", 1, 0));
        assertEquals(FixtureStills.key(base, FixtureStills.LIVE, "67'", 1, 0), FixtureStills.key(base, FixtureStills.LIVE, " 67' ", 1, 0));
        assertNotEquals(FixtureStills.key(base, FixturePosters.HT, "", 1, 0), FixtureStills.key(base, FixturePosters.FT, "", 1, 0));
        // another look, channel or size is another poster
        assertNotEquals(base, FixtureStills.base("g1", "classic", "Sky Sports", 740, 416));
        assertNotEquals(base, FixtureStills.base("g1", "poster", "TNT Sports", 740, 416));
        assertNotEquals(base, FixtureStills.base("g1", "poster", "Sky Sports", 1280, 720));
    }

    @Test public void theFewKeptLetTheOneUsedLongestAgoGo() {
        FixtureStills.Lru<String> l = new FixtureStills.Lru<>(3);
        assertTrue(l.put("a", "A").isEmpty());
        assertTrue(l.put("b", "B").isEmpty());
        assertTrue(l.put("c", "C").isEmpty());
        // a asked for again: b is now the oldest
        assertEquals("A", l.get("a"));
        assertEquals(Arrays.asList("B"), l.put("d", "D"));
        assertEquals(Arrays.asList("c", "a", "d"), l.keys());
        assertNull(l.get("b"));
        // one put again under its key takes the old one's place, and that one is let go
        assertEquals(Arrays.asList("C"), l.put("c", "C2"));
        assertEquals(3, l.size());
        assertEquals(3, l.clear().size());
        assertEquals(0, l.size());
    }

    private static FixtureStills.Want want(String game, String moment, String clock, int home, int away) {
        FixtureStills.Want w = new FixtureStills.Want();
        w.in = new FixturePosters.Inputs();
        w.in.gameId = game;
        w.moment = moment;
        w.clock = clock;
        w.home = home;
        w.away = away;
        w.w = 740;
        w.h = 416;
        return w;
    }

    @Test public void aPosterIsMadeOnceAndAGoalOnlyMakesItsScoreAgain() {
        int[] made = {0}, told = {0};
        FixtureStills.Maker maker = (in, w, h) -> {
            made[0]++;
            FixturePoster.Model m = FixturePosterDrawTest.model(true);
            try {
                return FixturePoster.prepare(app(), m, w, h);
            } finally {
                m.recycle();
            }
        };
        FixtureStills s = new FixtureStills(app(), maker, Runnable::run, Runnable::run, 3);
        s.listener(() -> told[0]++);
        FixtureStills.Want live = want("g1", FixtureStills.LIVE, "67'", 1, 0);
        assertNull(s.kept(live.key()));
        s.want(live);
        Bitmap one = s.kept(live.key());
        assertNotNull("made and kept", one);
        assertEquals(740, one.getWidth());
        assertEquals(416, one.getHeight());
        assertEquals(1, made[0]);
        assertEquals(1, told[0]);
        // asked again as it stands: the one kept, nothing made
        s.want(want("g1", FixtureStills.LIVE, "67'", 1, 0));
        assertEquals(1, made[0]);
        assertSame(one, s.kept(live.key()));
        // a goal: another picture, from the poster held (its pictures are not made again)
        FixtureStills.Want goal = want("g1", FixtureStills.LIVE, "68'", 2, 0);
        s.want(goal);
        Bitmap two = s.kept(goal.key());
        assertNotNull(two);
        assertEquals("the poster held is used again", 1, made[0]);
        assertFalse("the middle changed", one.sameAs(two));
        // full time, and before kick-off, differ from both
        FixtureStills.Want ft = want("g1", FixturePosters.FT, "", 2, 0);
        s.want(ft);
        assertFalse(two.sameAs(s.kept(ft.key())));
        assertEquals(3, s.size());
        // a fourth: the one used longest ago is let go and recycled
        s.kept(goal.key());
        s.kept(ft.key());
        FixtureStills.Want other = want("g2", FixturePosters.PRE, "", -1, -1);
        s.want(other);
        assertEquals(2, made[0]);
        assertEquals(3, s.size());
        assertNull(s.kept(live.key()));
        assertTrue(one.isRecycled());
        assertNotNull(s.kept(other.key()));
        // the page left: everything let go
        s.forget();
        assertEquals(0, s.size());
        assertTrue(two.isRecycled());
    }

    @Test public void aFixtureWithNoPosterKeepsItsPlainLookAndIsNotTriedAgainAtOnce() {
        long[] now = {1_000_000L};
        FixtureStills.clock = () -> now[0];
        int[] made = {0}, told = {0};
        FixtureStills s = new FixtureStills(app(), (in, w, h) -> {
            made[0]++;
            return null;
        }, Runnable::run, Runnable::run, 3);
        s.listener(() -> told[0]++);
        FixtureStills.Want w = want("g1", FixturePosters.FT, "", 2, 1);
        s.want(w);
        assertNull(s.kept(w.key()));
        assertTrue(s.none(w.base()));
        assertEquals(1, made[0]);
        assertEquals(1, told[0]);
        s.want(want("g1", FixturePosters.FT, "", 2, 1));
        assertEquals("not tried again at once", 1, made[0]);
        now[0] += FixtureStills.MISS_MS + 1;
        assertFalse(s.none(w.base()));
        s.want(want("g1", FixturePosters.FT, "", 2, 1));
        assertEquals(2, made[0]);
    }

    @Test public void onlyTheLatestAskedForIsMade() {
        // the making thread held back: three fixtures passed while the first is made
        List<Runnable> queued = new ArrayList<>();
        List<String> made = new ArrayList<>();
        FixtureStills s = new FixtureStills(app(), (in, w, h) -> {
            made.add(in.gameId);
            return null;
        }, queued::add, Runnable::run, 3);
        s.want(want("a", FixturePosters.PRE, "", -1, -1));
        s.want(want("b", FixturePosters.PRE, "", -1, -1));
        s.want(want("c", FixturePosters.PRE, "", -1, -1));
        s.want(want("d", FixturePosters.PRE, "", -1, -1));
        assertEquals("one at a time", 1, queued.size());
        queued.remove(0).run();
        assertEquals(1, queued.size());
        queued.remove(0).run();
        assertTrue(queued.isEmpty());
        assertEquals("the ones passed on the way are never made", Arrays.asList("a", "d"), made);
        // the remote moved off before its turn came: not made at all
        s.want(want("e", FixturePosters.PRE, "", -1, -1));
        s.want(want("f", FixturePosters.PRE, "", -1, -1));
        s.rest();
        queued.remove(0).run();
        assertTrue(queued.isEmpty());
        assertEquals(Arrays.asList("a", "d", "e"), made);
    }
}
