package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.FullTime;
import com.gathin.broadcast.Moments;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.OnScreen;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * The phone's full-time table and stats (PlayerIntro.tick, FullTime): due once as the board's own full time reaches the
 * picture, in the player; "Full-time table and stats" on unless switched off. A made-up second half replayed second by second.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FullTimeGraphicsTest {
    private static Game read(int minute, boolean over) {
        Game g = new Game();
        g.id = "g-nor-riv";
        g.homeName = "Northfield";
        g.awayName = "Riverside";
        g.state = over ? Game.POST : Game.LIVE;
        g.clock = minute * 60;
        g.period = 2;
        g.homeScore = 2;
        g.awayScore = 1;
        g.detail = over ? "FT" : minute + "'";
        return g;
    }

    @Test
    public void theRunIsDueOnceAsTheWhistleReachesThePicture() {
        OnScreen s = new OnScreen();
        long t0 = 70_000_000, delay = 60_000;
        s.behind(delay);
        String was = "h2";
        int due = 0;
        long first = 0;
        for (long wall = t0 + 5600_000L; wall <= t0 + 5900_000L; wall += 1000) {
            long real = (wall - t0) / 1000;
            if (real % 15 == 0) s.add(real < 5700 ? read((int) (real / 60), false) : read(95, true), wall);
            s.boardClock(wall);
            Game g = s.game(wall);
            if (g == null) continue;
            String now = PlayerIntro.phase(g, was);
            if (FullTime.due(Moments.moment(was, now), true)) {
                due++;
                if (first == 0) first = wall;
            }
            if (!now.isEmpty()) was = now;
        }
        assertEquals(1, due);
        // as the board's own full time reaches the picture, never the data's flip a minute early
        assertTrue(first >= t0 + 5700_000L + delay);
    }

    @Test
    public void onUnlessSwitchedOffAndTheLaunchersAbsenceChangesNothing() {
        android.content.Context c = RuntimeEnvironment.getApplication();
        assertTrue(PlayerIntro.fullTimeOn(c));
        assertTrue(FullTime.wanted(PlayerIntro.fullTimeOn(c), null));
        PlayerIntro.setFullTimeOn(c, false);
        assertFalse(PlayerIntro.fullTimeOn(c));
        assertFalse(FullTime.wanted(PlayerIntro.fullTimeOn(c), null));
        PlayerIntro.setFullTimeOn(c, true);
        assertTrue(PlayerIntro.fullTimeOn(c));
    }
}
