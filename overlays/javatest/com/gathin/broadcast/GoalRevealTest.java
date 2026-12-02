package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/** The choice of goal animation (GoalLooks) and the new animations' timeline (GoalReveal), as pure sums. */
public class GoalRevealTest {

    // ---- the choice --------------------------------------------------------------------------------------------------

    @Test
    public void theChoiceOffersTodaysAnimationsThenTheNewOnesAndKeepsTodayByDefault() {
        assertEquals(7, GoalLooks.ALL.length);
        assertEquals(GoalLooks.TODAY, GoalLooks.DEFAULT);
        assertEquals(GoalLooks.TODAY, GoalLooks.of(null));
        assertEquals(GoalLooks.TODAY, GoalLooks.of(""));
        assertEquals(GoalLooks.TODAY, GoalLooks.of("fireworks"));
        Set<String> names = new HashSet<>();
        for (String k : GoalLooks.ALL) {
            assertEquals(k, GoalLooks.of(k));
            assertTrue(names.add(GoalLooks.name(k)));
            assertFalse(GoalLooks.note(k).isEmpty());
        }
        assertEquals("As today", GoalLooks.name(GoalLooks.TODAY));
        assertEquals("Club animations", GoalLooks.name(GoalLooks.CLUBS));
        assertEquals("Generic", GoalLooks.name(GoalLooks.GENERIC));
        assertEquals("3D shirt", GoalLooks.name(GoalLooks.SHIRT));
        assertEquals("As today", GoalLooks.name("anything"));
    }

    @Test
    public void theChoiceStepsRoundBothWays() {
        String k = GoalLooks.DEFAULT;
        for (int i = 0; i < GoalLooks.ALL.length; i++) k = GoalLooks.next(k, 1);
        assertEquals(GoalLooks.DEFAULT, k);
        assertEquals(GoalLooks.BAND, GoalLooks.next(GoalLooks.TODAY, 1));
        assertEquals(GoalLooks.GENERIC, GoalLooks.next(GoalLooks.TODAY, -1));
        assertEquals(GoalLooks.TODAY, GoalLooks.next(GoalLooks.GENERIC, 1));
        assertEquals(GoalLooks.CLUBS, GoalLooks.next(GoalLooks.GENERIC, -1));
        assertEquals(GoalLooks.BAND, GoalLooks.next("nonsense", 1));
        // an app with no 3D shirt (Homefield TV) never offers it
        assertEquals(GoalLooks.ALL.length, GoalLooks.offered(true).length);
        assertEquals(GoalLooks.ALL.length - 1, GoalLooks.offered(false).length);
        for (String o : GoalLooks.offered(false)) assertNotEquals(GoalLooks.SHIRT, o);
        assertEquals(GoalLooks.CLUBS, GoalLooks.next(GoalLooks.BURST, 1, false));
        assertEquals(GoalLooks.SHIRT, GoalLooks.next(GoalLooks.BURST, 1, true));
        assertEquals(GoalLooks.BURST, GoalLooks.next(GoalLooks.CLUBS, -1, false));
        assertEquals(GoalLooks.TODAY, GoalLooks.next(GoalLooks.GENERIC, 1, false));
        String round = GoalLooks.DEFAULT;
        for (int i = 0; i < GoalLooks.offered(false).length; i++) round = GoalLooks.next(round, 1, false);
        assertEquals(GoalLooks.DEFAULT, round);
    }

    @Test
    public void eachChoiceIsTheBoardsSetForIt() {
        int todays = BoardFx.goalSet("any game");
        assertEquals(todays, GoalLooks.set(GoalLooks.TODAY, todays));
        assertEquals(BoardFx.GOAL_SEQUENCE, GoalLooks.set(GoalLooks.TODAY, BoardFx.GOAL_SEQUENCE));
        assertEquals(BoardFx.GOAL_BAND, GoalLooks.set(GoalLooks.BAND, todays));
        assertEquals(BoardFx.GOAL_FLIP, GoalLooks.set(GoalLooks.FLIP, todays));
        assertEquals(BoardFx.GOAL_BURST, GoalLooks.set(GoalLooks.BURST, todays));
        assertEquals(BoardFx.GOAL_BAND, GoalLooks.set(GoalLooks.SHIRT, todays));
        assertEquals(BoardFx.GOAL_REVEAL, GoalLooks.set(GoalLooks.CLUBS, todays));
        assertEquals(BoardFx.GOAL_REVEAL, GoalLooks.set(GoalLooks.GENERIC, todays));
        assertEquals(todays, GoalLooks.set("unknown", todays));
        assertTrue(GoalLooks.reveal(GoalLooks.CLUBS) && GoalLooks.reveal(GoalLooks.GENERIC));
        assertFalse(GoalLooks.reveal(GoalLooks.TODAY) || GoalLooks.reveal(GoalLooks.SHIRT));
        assertTrue(GoalLooks.shirt(GoalLooks.SHIRT));
        assertFalse(GoalLooks.shirt(GoalLooks.TODAY));
        // the new set is none of the old ones, and never a game's own
        for (int s : new int[]{BoardFx.GOAL_BAND, BoardFx.GOAL_FLIP, BoardFx.GOAL_BURST, BoardFx.GOAL_SEQUENCE}) assertNotEquals(s, BoardFx.GOAL_REVEAL);
        assertNotEquals(BoardFx.GOAL_REVEAL, BoardFx.goalSet("game 1"));
    }

    // ---- the timeline ------------------------------------------------------------------------------------------------

    @Test
    public void theFiveStagesComeInOrderInAboutFiveSeconds() {
        assertTrue(GoalReveal.TOTAL_MS >= 4000 && GoalReveal.TOTAL_MS <= 5200);
        assertEquals(GoalReveal.STAGE_SWEEP, GoalReveal.stage(0));
        assertEquals(GoalReveal.STAGE_SWEEP, GoalReveal.stage(GoalReveal.CREST_FROM - 1));
        assertEquals(GoalReveal.STAGE_CREST, GoalReveal.stage(GoalReveal.CREST_FROM));
        assertEquals(GoalReveal.STAGE_CREST, GoalReveal.stage(GoalReveal.MOTIF_FROM - 1));
        assertEquals(GoalReveal.STAGE_MOTIF, GoalReveal.stage(GoalReveal.MOTIF_FROM));
        assertEquals(GoalReveal.STAGE_MOTIF, GoalReveal.stage(GoalReveal.MORPH_FROM - 1));
        assertEquals(GoalReveal.STAGE_GOAL, GoalReveal.stage(GoalReveal.MORPH_FROM));
        assertEquals(GoalReveal.STAGE_GOAL, GoalReveal.stage(GoalReveal.DIM_FROM - 1));
        assertEquals(GoalReveal.STAGE_OUT, GoalReveal.stage(GoalReveal.DIM_FROM));
        assertEquals(GoalReveal.STAGE_OUT, GoalReveal.stage(GoalReveal.TOTAL_MS - 1));
        assertEquals(GoalReveal.STAGE_DONE, GoalReveal.stage(GoalReveal.TOTAL_MS));
        assertEquals(GoalReveal.STAGE_DONE, GoalReveal.stage(-1));
        int last = -1;
        for (long t = 0; t < GoalReveal.TOTAL_MS; t += 10) {
            int s = GoalReveal.stage(t);
            assertTrue(s >= last);
            last = s;
        }
        for (int s = GoalReveal.STAGE_SWEEP; s < GoalReveal.STAGE_DONE; s++) assertTrue(GoalReveal.stageAt(s) < GoalReveal.stageAt(s + 1));
        // each part inside the stage it belongs to, nothing overlapping that should not
        assertTrue(GoalReveal.CREST_EDGE < GoalReveal.CREST_FACED && GoalReveal.CREST_FACED < GoalReveal.DARK_FROM);
        assertTrue(GoalReveal.DARK_FROM + GoalReveal.DARK_MS <= GoalReveal.MOTIF_FROM + 200);
        assertTrue(GoalReveal.MOTIF_FROM + GoalReveal.MOTIF_MS < GoalReveal.MORPH_FROM);
        assertTrue(GoalReveal.LETTERS_FROM + GoalReveal.LETTERS_MS <= GoalReveal.BURST_FROM + 50);
        assertTrue(GoalReveal.BURST_FROM + GoalReveal.BURST_MS <= GoalReveal.EXIT_FROM);
        assertEquals(GoalReveal.EXIT_FROM + GoalReveal.EXIT_MS, GoalReveal.TOTAL_MS);
    }

    @Test
    public void theStripComesOutOfTheScorersSideInAboutHalfASecondEasedAndShorterOnLite() {
        assertTrue(GoalReveal.enterMs(false) >= 400 && GoalReveal.enterMs(false) <= 500);
        assertTrue(GoalReveal.enterMs(true) >= 250 && GoalReveal.enterMs(true) <= 350);
        for (boolean lite : new boolean[]{false, true}) {
            long ms = GoalReveal.enterMs(lite);
            assertEquals(0f, GoalReveal.enter(0, lite), 1e-6);
            assertEquals(1f, GoalReveal.enter(ms, lite), 1e-6);
            float was = 0f;
            for (long t = 0; t <= ms; t += 5) {
                float e = GoalReveal.enter(t, lite);
                assertTrue(e >= was);
                was = e;
            }
            // eased: a fast start, a gentle stop
            assertTrue(GoalReveal.enter(ms / 3, lite) > 0.5f);
            assertTrue(1f - GoalReveal.enter(ms - ms / 10, lite) < 0.05f);
            // out, held across, then back in: one shape from nothing to the whole and back to nothing
            assertEquals(0f, GoalReveal.out(0, lite), 1e-6);
            assertEquals(1f, GoalReveal.out(ms, lite), 1e-6);
            assertEquals(1f, GoalReveal.out(GoalReveal.EXIT_FROM - 1, lite), 1e-6);
            assertEquals(1f, GoalReveal.out(GoalReveal.EXIT_FROM, lite), 1e-6);
            assertEquals(0f, GoalReveal.out(GoalReveal.EXIT_FROM + GoalReveal.exitMs(lite), lite), 1e-6);
            float mid = GoalReveal.out(GoalReveal.EXIT_FROM + GoalReveal.exitMs(lite) / 5, lite);
            assertTrue(mid > 0.2f && mid < 0.8f);
        }
        assertTrue(GoalReveal.enterMs(true) < GoalReveal.enterMs(false));
        // the entrance is done before the crest has turned, the motif and GOAL! after it
        assertTrue(GoalReveal.ENTER_MS <= GoalReveal.CREST_EDGE + 100 && GoalReveal.ENTER_MS < GoalReveal.CREST_FACED);
        // no second sweep, and the letters never fade
        for (long t = 0; t < GoalReveal.TOTAL_MS; t += 25) assertEquals(1f, GoalReveal.codeAlpha(t), 1e-6);
    }

    @Test
    public void theTileCatchesTheStripWithASmallPulseAsItGoesIn() {
        long end = GoalReveal.TOTAL_MS;
        assertEquals(0f, GoalReveal.catchPulse(end - GoalReveal.PULSE_MS - 1, end), 1e-6);
        assertEquals(0f, GoalReveal.catchPulse(end - GoalReveal.PULSE_MS, end), 1e-6);
        assertEquals(1f, GoalReveal.catchPulse(end - GoalReveal.PULSE_MS / 2, end), 1e-5);
        assertEquals(0f, GoalReveal.catchPulse(end, end), 1e-6);
        assertEquals(200, GoalReveal.PULSE_MS);
        // 1.0 up to 1.08 and back: the pulse's top is 8 % of the tile's size
        float most = 0f;
        for (long t = end - GoalReveal.PULSE_MS; t < end; t += 5) most = Math.max(most, GoalReveal.catchPulse(t, end));
        assertEquals(1f, most, 1e-3f);
        // for each set of goals that cover the board; none for the ones that do not
        long band = 3800;
        assertEquals(1f, GoalSide.pulse(BoardFx.GOAL_REVEAL, end - GoalReveal.PULSE_MS / 2, band), 1e-5);
        assertEquals(1f, GoalSide.pulse(BoardFx.GOAL_BAND, band - GoalReveal.PULSE_MS / 2, band), 1e-5);
        assertEquals(1f, GoalSide.pulse(BoardFx.GOAL_SEQUENCE, band - GoalReveal.PULSE_MS / 2, band), 1e-5);
        assertEquals(0f, GoalSide.pulse(BoardFx.GOAL_FLIP, band - GoalReveal.PULSE_MS / 2, band), 0f);
        assertEquals(0f, GoalSide.pulse(BoardFx.GOAL_BURST, band - GoalReveal.PULSE_MS / 2, band), 0f);
    }

    @Test
    public void theStripSlidesBackInHalfASecondEasedAndShorterOnLite() {
        assertTrue(GoalReveal.exitMs(false) >= 450 && GoalReveal.exitMs(false) <= 550);
        assertTrue(GoalReveal.exitMs(true) >= 250 && GoalReveal.exitMs(true) <= 350);
        for (boolean lite : new boolean[]{false, true}) {
            long from = GoalReveal.EXIT_FROM, ms = GoalReveal.exitMs(lite);
            // covering the board until it goes, gone by the end, never back
            assertEquals(0f, GoalReveal.exit(from - 1, lite), 1e-6);
            assertEquals(0f, GoalReveal.exit(from, lite), 1e-6);
            assertEquals(1f, GoalReveal.exit(from + ms, lite), 1e-6);
            assertEquals(1f, GoalReveal.exit(GoalReveal.TOTAL_MS - 1, lite), 1e-6);
            float was = 0f;
            for (long t = from; t <= from + ms; t += 5) {
                float e = GoalReveal.exit(t, lite);
                assertTrue(e >= was);
                was = e;
            }
            // eased: a fast start (past a half in the first third), a gentle stop (under a twentieth in the last)
            assertTrue(GoalReveal.exit(from + ms / 3, lite) > 0.5f);
            assertTrue(1f - GoalReveal.exit(from + ms - ms / 10, lite) < 0.05f);
        }
        assertTrue(GoalReveal.exitMs(true) < GoalReveal.exitMs(false));
        // the letters never fade on the way
        for (long t = 0; t < GoalReveal.TOTAL_MS; t += 25) assertEquals(1f, GoalReveal.codeAlpha(t), 1e-6);
    }

    @Test
    public void theScoreIsTheNewOneUnderTheStripFromTheStartOfItsSlide() {
        assertTrue(GoalReveal.newScore(-1));
        assertFalse(GoalReveal.newScore(0));
        assertFalse(GoalReveal.newScore(GoalReveal.MORPH_FROM));
        assertFalse(GoalReveal.newScore(GoalReveal.SCORE_AT - 1));
        assertTrue(GoalReveal.newScore(GoalReveal.SCORE_AT));
        assertEquals(GoalReveal.EXIT_FROM, GoalReveal.SCORE_AT);
        assertTrue(GoalReveal.newScore(GoalReveal.TOTAL_MS));
        // covered whole at that moment, so the change is never seen
        assertTrue(GoalReveal.dark(GoalReveal.SCORE_AT - 1));
        assertEquals(0f, GoalReveal.exit(GoalReveal.SCORE_AT - 1, false), 1e-6);
        // the strip down from the start until it has gone back in
        assertFalse(GoalReveal.dark(-1));
        assertTrue(GoalReveal.dark(0));
        assertTrue(GoalReveal.dark(GoalReveal.TOTAL_MS - 1));
        assertFalse(GoalReveal.dark(GoalReveal.TOTAL_MS));
        // the family's swish peaks as the strip finishes sliding off
        long peak = GoalReveal.swishAt() + Sfx.SCORE_PEAK_MS;
        assertEquals(GoalReveal.EXIT_FROM + GoalReveal.EXIT_MS, peak);
        assertTrue(GoalReveal.swishAt() >= GoalReveal.EXIT_FROM && peak <= GoalReveal.TOTAL_MS);
    }

    @Test
    public void theMiddleIsCoveredFromTheSweepOverItUntilTheSlidingStripLeavesIt() {
        assertFalse(GoalReveal.middleCovered(-1));
        assertFalse(GoalReveal.middleCovered(0));
        // the first sweep reaches the middle early, and covers it from then
        long from = -1, to = -1;
        for (long t = 0; t <= GoalReveal.TOTAL_MS; t += 5) {
            boolean on = GoalReveal.middleCovered(t);
            if (on && from < 0) from = t;
            if (!on && from >= 0 && to < 0) to = t;
            if (from >= 0 && to < 0) assertTrue(t + " ms", GoalReveal.dark(t));
        }
        assertTrue(from > 0 && from < GoalReveal.ENTER_MS);
        // through the strip, until it begins to slide off (the board's own score is drawn under it from then)
        assertEquals(GoalReveal.EXIT_FROM, to);
        for (long t = from; t < to; t += 5) assertTrue(t + " ms", GoalReveal.middleCovered(t));
        for (long t = to; t <= GoalReveal.TOTAL_MS + 100; t += 5) assertFalse(t + " ms", GoalReveal.middleCovered(t));
        // the new score is under it by the time it is uncovered
        assertTrue(GoalReveal.newScore(to));
    }

    @Test
    public void theCrestTurnsToFaceUsThenSlidesBesideTheLetters() {
        assertEquals(0f, GoalReveal.crestEdge(GoalReveal.CREST_FROM), 1e-6);
        assertEquals(1f, GoalReveal.crestEdge(GoalReveal.CREST_EDGE), 1e-6);
        assertEquals(90f, GoalReveal.crestTurn(GoalReveal.CREST_FROM), 1e-6);
        assertEquals(90f, GoalReveal.crestTurn(GoalReveal.CREST_EDGE), 1e-6);
        assertEquals(0f, GoalReveal.crestTurn(GoalReveal.CREST_FACED), 1e-4);
        // past facing us a little on the way, then back
        float least = 90f;
        for (long t = GoalReveal.CREST_EDGE; t <= GoalReveal.CREST_FACED; t += 5) least = Math.min(least, GoalReveal.crestTurn(t));
        assertTrue(least < -2f && least > -25f);
        assertEquals(0f, GoalReveal.crestSlide(GoalReveal.DARK_FROM), 1e-6);
        assertEquals(1f, GoalReveal.crestSlide(GoalReveal.DARK_FROM + GoalReveal.DARK_MS), 1e-6);
    }

    @Test
    public void theMotifTurnsIntoGoalWhoseLettersPullTogether() {
        assertEquals(0f, GoalReveal.motifIn(GoalReveal.MOTIF_FROM), 1e-6);
        assertEquals(1f, GoalReveal.motifIn(GoalReveal.MOTIF_FROM + GoalReveal.MOTIF_MS), 1e-6);
        assertEquals(0f, GoalReveal.motifOut(GoalReveal.MORPH_FROM), 1e-6);
        assertEquals(1f, GoalReveal.motifOut(GoalReveal.MORPH_FROM + GoalReveal.MORPH_MS), 1e-6);
        // the letters come in while the motif goes
        assertTrue(GoalReveal.LETTERS_FROM > GoalReveal.MORPH_FROM && GoalReveal.LETTERS_FROM < GoalReveal.MORPH_FROM + GoalReveal.MORPH_MS);
        assertEquals(1f, GoalReveal.spread(GoalReveal.letters(GoalReveal.LETTERS_FROM)), 1e-6);
        assertEquals(0f, GoalReveal.spread(GoalReveal.letters(GoalReveal.LETTERS_FROM + GoalReveal.LETTERS_MS)), 1e-5);
        float least = 1f;
        for (float p = 0; p <= 1f; p += 0.01f) least = Math.min(least, GoalReveal.spread(p));
        assertTrue(least < 0f && least > -0.2f);
        assertEquals(1f, GoalReveal.panel(GoalReveal.BURST_FROM), 1e-6);
        assertEquals(-1f, GoalReveal.burst(GoalReveal.BURST_FROM - 1), 1e-6);
        assertEquals(0f, GoalReveal.burst(GoalReveal.BURST_FROM), 1e-6);
        assertEquals(-1f, GoalReveal.burst(GoalReveal.BURST_FROM + GoalReveal.BURST_MS), 1e-6);
    }

    @Test
    public void everyShapeAMotifNamesIsDrawn() {
        for (ClubGoals.Club c : ClubGoals.all()) if (c.kind() == 's') assertTrue(c.motif, GoalShapes.has(c.what()));
        assertTrue(GoalShapes.has("ball"));
        assertFalse(GoalShapes.has("dragon"));
    }
}
