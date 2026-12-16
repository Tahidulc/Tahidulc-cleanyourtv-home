package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.Stories;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The story cards on Homefield TV: their three switches (on unless switched off; shared as board.story.*: StoriesSyncTest), the stats beside the board leaving their "As it stands" to the live table's card, and the full-time
 * table and stats waiting for the full-time card.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StoryCardsTest {
    private static Context c() {
        return RuntimeEnvironment.getApplication();
    }

    private static SharedPreferences board() {
        return c().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        board().edit().clear().commit();
    }

    /** Any host: every answer its type's nothing (false, 0, null). */
    @SuppressWarnings("unchecked")
    private static <T> T nothing(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> {
            Class<?> r = m.getReturnType();
            if (r == boolean.class) return false;
            if (r == int.class) return 0;
            if (r == long.class) return 0L;
            if (r == float.class) return 0f;
            return null;
        });
    }

    @Test public void onUnlessSwitchedOff() {
        for (String[] sw : Stories.SWITCHES) {
            String k = sw[0];
            // the full-time summary is off unless chosen (the fixture poster says full time)
            if (Stories.KEY_FT.equals(k)) {
                assertFalse(k, BoardPrefs.storyOn(c(), k));
                BoardPrefs.setStoryOn(c(), k, true);
            }
            assertTrue(k, BoardPrefs.storyOn(c(), k));
            BoardPrefs.setStoryOn(c(), k, false);
            assertFalse(k, BoardPrefs.storyOn(c(), k));
        }
    }

    @Test public void theStatsLeaveTheirTableToTheCard() {
        BoardStatsRun run = new BoardStatsRun(c(), nothing(BoardStatsRun.Host.class));
        List<String[]> pick = new ArrayList<>(Arrays.asList(new String[]{"Possession", "54", "46"}, new String[]{"As it stands", "3rd", "7th"}));
        List<String[]> out = run.filter(pick);
        for (String[] s : out) assertFalse("As it stands".equals(s[0]));
        BoardPrefs.setStoryOn(c(), Stories.KEY_TABLE, false);
        boolean kept = false;
        for (String[] s : run.filter(pick)) kept |= "As it stands".equals(s[0]);
        assertTrue("the live table off: the stats keep their own", kept);
    }

    @Test public void theFullTimeRunWaitsForTheCard() {
        BoardStories s = new BoardStories(c(), nothing(BoardStories.Host.class));
        Game g = new Game();
        g.id = "g1";
        // switched off once on its first read (the fixture poster says full time): on again as if chosen in the menu
        BoardPrefs.storyOn(c(), Stories.KEY_FT);
        BoardPrefs.setStoryOn(c(), Stories.KEY_FT, true);
        assertFalse(s.holdsFullTime("g1"));
        s.fullTime(g, System.currentTimeMillis());
        assertTrue(s.holdsFullTime("g1"));
        assertFalse(s.holdsFullTime("g2"));
        BoardPrefs.setStoryOn(c(), Stories.KEY_FT, false);
        assertFalse("off: nothing waits", s.holdsFullTime("g1"));
        assertNull(BoardStories.facts(null, null, null));
    }
}
