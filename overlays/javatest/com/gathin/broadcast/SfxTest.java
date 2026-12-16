package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SfxTest {
    @Test
    public void theGoalSoundsComeRoundInTurnAndAreNamed() {
        assertEquals("swoosh", Sfx.nextGoal("off"));
        assertEquals("roar", Sfx.nextGoal("swoosh"));
        assertEquals("Your swoosh", Sfx.goalName(Sfx.GOAL_DEFAULT));
        assertEquals("hit", Sfx.nextGoal("roar"));
        assertEquals("boom", Sfx.nextGoal("stab"));
        // the six made for the new goal animations after them, then round to off
        assertEquals("ting", Sfx.nextGoal("sting"));
        assertEquals("brass", Sfx.nextGoal("ting"));
        assertEquals("off", Sfx.nextGoal("thunder"));
        assertEquals("thunder", Sfx.previousGoal("off"));
        assertEquals("sting", Sfx.previousGoal("ting"));
        assertEquals("off", Sfx.previousGoal("swoosh"));
        assertEquals("off", Sfx.previousGoal("nothing like it"));
        assertEquals("Whoosh and ting", Sfx.goalName("ting"));
        assertEquals("Thunder and sparkle", Sfx.goalName("thunder"));
        for (String k : Sfx.REVEAL_GOALS) assertFalse(k, "Off".equals(Sfx.goalName(k)));
        // the default stays the family's swoosh
        assertEquals("swoosh", Sfx.GOAL_DEFAULT);
        assertEquals("off", Sfx.nextGoal("nothing like it"));
        assertEquals("Broadcast hit", Sfx.goalName("hit"));
        assertEquals("Off", Sfx.goalName(null));
        assertEquals(Sfx.GOALS.length, Sfx.GOAL_NAMES.length);
    }

    @Test
    public void thePopUpSoundIsMixedUnlessOneIsChosenForAll() {
        assertEquals("mixed", Sfx.POP_DEFAULT);
        // nothing chosen, or one not known: Mixed: Rush for a stats page (detailed), the swish for a card (quick)
        for (String none : new String[]{null, "", "nothing like it", "mixed"}) {
            assertEquals(Sfx.POP_MIXED, Sfx.popSetting(none));
            assertEquals(Sfx.RUSH_IN, Sfx.popSound(none, true, true));
            assertEquals(Sfx.RUSH_OUT, Sfx.popSound(none, true, false));
            assertEquals(Sfx.SWISH, Sfx.popSound(none, false, true));
            assertEquals(Sfx.SWISH, Sfx.popSound(none, false, false));
            assertEquals("Mixed", Sfx.popWords(none));
        }
        assertEquals("rush-in", Sfx.RUSH_IN);
        assertEquals("rush-out", Sfx.RUSH_OUT);
        assertEquals("matchday-in", Sfx.MATCHDAY_IN);
        assertEquals("matchday-out", Sfx.MATCHDAY_OUT);
        // each "for all" overrides the kind
        for (boolean detailed : new boolean[]{true, false}) {
            assertEquals(Sfx.RUSH_IN, Sfx.popSound("rush", detailed, true));
            assertEquals(Sfx.RUSH_OUT, Sfx.popSound("rush", detailed, false));
            assertEquals(Sfx.MATCHDAY_IN, Sfx.popSound("matchday", detailed, true));
            assertEquals(Sfx.MATCHDAY_OUT, Sfx.popSound("matchday", detailed, false));
            // Whoosh: the tab swish both ways, as before
            assertEquals(Sfx.SWISH, Sfx.popSound("whoosh", detailed, true));
            assertEquals(Sfx.SWISH, Sfx.popSound("whoosh", detailed, false));
        }
        assertEquals("Rush for all", Sfx.popWords("rush"));
        assertEquals("Matchday for all", Sfx.popWords("matchday"));
        assertEquals("Whoosh for all", Sfx.popWords("whoosh"));
        // offered in turn, round
        assertEquals("rush", Sfx.nextPop("mixed", 1));
        assertEquals("matchday", Sfx.nextPop("rush", 1));
        assertEquals("whoosh", Sfx.nextPop("matchday", 1));
        assertEquals("mixed", Sfx.nextPop("whoosh", 1));
        assertEquals("whoosh", Sfx.nextPop("mixed", -1));
        assertEquals(Sfx.POP_SOUNDS.length, Sfx.POP_SOUND_NAMES.length);
        assertEquals("board.pop.sound", Sfx.SYNC_POP);
        assertEquals("pop_sound", Sfx.KEY_POP);
    }

    @Test
    public void everyPopUpSoundIsInTheBundle() {
        for (String s : Sfx.POPS) {
            for (String dir : new String[]{"src/sfx/", "assets/broadcast/sfx/"}) {
                assertTrue(dir + s, StrapLooksTest.overlays(dir + s + ".ogg").length() > 2_000);
            }
        }
        // each one a choice plays is in the bundle and warmed with it
        for (String k : Sfx.POP_SOUNDS) {
            java.util.List<String> warm = java.util.Arrays.asList(Sfx.popWarm(k));
            for (boolean detailed : new boolean[]{true, false}) {
                for (boolean in : new boolean[]{true, false}) {
                    String s = Sfx.popSound(k, detailed, in);
                    assertTrue(k + " " + s, java.util.Arrays.asList(Sfx.POPS).contains(s));
                    assertTrue(k + " warms " + s, warm.contains(s));
                }
            }
        }
    }
}
