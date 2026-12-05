package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The once-a-second ticks on Home (the score bar's live minute, Match Day's countdown) set a text only when it changes
 * (ScoresTicker.setText): an unchanged minute or hour costs no layout and no frame.
 */
public class SameTextTest {
    @Test public void sameCharactersAreTheSameText() {
        assertTrue(ScoresTicker.sameText("67'", "67'"));
        assertTrue(ScoresTicker.sameText(new StringBuilder("02"), "02"));
        assertTrue(ScoresTicker.sameText(null, ""));
        assertFalse(ScoresTicker.sameText("67'", "68'"));
        assertFalse(ScoresTicker.sameText("9", "09"));
        assertFalse(ScoresTicker.sameText(null, "HT"));
    }

    @Test public void aCountdownsHoursAndMinutesChangeRarely() {
        // An hour of Match Day's countdown, ticked each second: its three boxes set 3600, 60 and 1 times (plus the first).
        String[] was = new String[3];
        int[] sets = new int[3];
        for (long left = 7_199; left > 3_599; left--) {
            String[] now = {String.format("%02d", left / 3600), String.format("%02d", left / 60 % 60), String.format("%02d", left % 60)};
            for (int i = 0; i < 3; i++) {
                if (!ScoresTicker.sameText(was[i], now[i])) {
                    sets[i]++;
                    was[i] = now[i];
                }
            }
        }
        assertTrue(sets[0] == 1 && sets[1] == 60 && sets[2] == 3_600);
    }
}
