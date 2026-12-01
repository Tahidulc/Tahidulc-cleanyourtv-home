package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.tvhomephone.glass.Motion;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.Duration;

/**
 * P4, the goal burst on the game cards and the scores box (GoalBurst): a goal seen between two polls, the burst with
 * its gold score and GOAL bar and where it all ends, the family's goal settings (Goals off, the game muted), and the
 * same at once with Remove animations on. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GoalBurstTest {
    @After public void phoneAsItIs() {
        Motion.forced = null;
        Kinds.set(RuntimeEnvironment.getApplication(), "goal", true);
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static Game game(String id, int home, int away) {
        Game g = new Game();
        g.id = id;
        g.state = Game.LIVE;
        g.slug = "eng.1";
        g.league = "LGE";
        g.leagueName = "League";
        g.homeId = "1";
        g.awayId = "2";
        g.homeName = "Northgate";
        g.awayName = "Castle City";
        g.homeColor = "1f6fd8";
        g.awayColor = "b8302a";
        g.homeScore = home;
        g.awayScore = away;
        return g;
    }

    @Test public void aGoalIsSeenBetweenTwoPollsAndOnlyThen() {
        GoalBurst.Memory m = new GoalBurst.Memory();
        assertEquals("first seen: nothing", 0, m.scored("g1", 1, 0));
        assertEquals(0, m.scored("g1", 1, 0));
        assertEquals(1, m.scored("g1", 2, 0));
        assertEquals(2, m.scored("g1", 2, 1));
        assertEquals(2, m.beforeHome);
        assertEquals(0, m.beforeAway);
        assertEquals(0, m.scored(null, 3, 3));
        assertEquals(2, GoalBurst.side(0, 0, 1, 1));
        assertEquals(0, GoalBurst.side(2, 1, 2, 1));
    }

    @Test public void theBarNamesTheScorerAndTheMinute() {
        Context c = RuntimeEnvironment.getApplication();
        Game g = game("g2", 2, 0);
        g.goals.add(new String[]{"G|1", "A. Early", "12'", "home", "", ""});
        g.goals.add(new String[]{"G|2", "R. Mendes", "67'", "home", "", ""});
        assertEquals("GOAL · R. Mendes 67′", GoalBurst.barWords(c, g, 1));
        assertEquals("GOAL · Castle City", GoalBurst.barWords(c, g, 2));
        assertEquals(0xFF1F6FD8, GoalBurst.colour("1f6fd8", 0));
        assertEquals(7, GoalBurst.colour("zz", 7));
    }

    @Test public void theFamilysGoalSettingsAreKept() {
        Context c = RuntimeEnvironment.getApplication();
        Game g = game("g3", 1, 0);
        assertTrue(GoalBurst.wanted(c, g));
        MuteReceiver.mute(c, "g3");
        assertFalse(GoalBurst.wanted(c, g));
        Kinds.set(c, "goal", false);
        assertFalse(GoalBurst.wanted(c, game("g4", 1, 0)));
    }

    /** A card as Home's: the score in a middle box, the bar's room under it. */
    private static LinearLayout card(Activity a, TextView score) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout mid = new LinearLayout(a);
        mid.addView(score, new LinearLayout.LayoutParams(-2, -2));
        card.addView(mid, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout root = new FrameLayout(a);
        root.addView(card, new FrameLayout.LayoutParams(-1, -2));
        a.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(844, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 390, 844);
        return card;
    }

    private static GoalBurst.Spec spec(LinearLayout card, TextView score) {
        GoalBurst.Spec s = new GoalBurst.Spec();
        s.card = card;
        s.score = score;
        s.oldScore = "1–0";
        s.barParent = card;
        s.barPlace = new LinearLayout.LayoutParams(-1, -2);
        return s;
    }

    @Test public void theCardShakesTheNewScorePopsInGoldAndTheBarComesAndGoes() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TextView score = new TextView(a);
        score.setText("2–0");
        score.setTextColor(0xFFFFFFFF);
        LinearLayout card = card(a, score);
        GoalBurst.Running r = GoalBurst.play(a, game("g5", 2, 0), 1, spec(card, score));
        assertEquals(GoalBurst.GOLD, score.getCurrentTextColor());
        assertNotNull(r.bar);
        assertNotNull("the old score leaving", r.ghost);
        assertNotNull("the burst", r.dots);
        assertEquals(card, r.bar.getParent());
        idle(GoalBurst.DOTS_MS + 50);
        assertEquals(0f, card.getTranslationX(), 0.01f);
        assertEquals(1f, score.getScaleX(), 0.01f);
        assertEquals(0f, score.getTranslationY(), 0.5f);
        assertEquals(1f, score.getAlpha(), 0.01f);
        assertEquals(1f, r.bar.getAlpha(), 0.01f);
        assertEquals(0f, r.ghost.getAlpha(), 0.01f);
        idle(GoalBurst.BAR_STAY_MS + GoalBurst.BAR_OUT_MS + 200);
        assertNull("the bar has gone", r.bar.getParent());
        assertEquals(0xFFFFFFFF, score.getCurrentTextColor());
    }

    @Test public void withRemoveAnimationsTheScoreIsGoldAndTheBarThereThenGone() {
        Motion.forced = true;
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        TextView score = new TextView(a);
        score.setText("2–0");
        score.setTextColor(0xFFFFFFFF);
        LinearLayout card = card(a, score);
        GoalBurst.Running r = GoalBurst.play(a, game("g6", 2, 0), 1, spec(card, score));
        assertEquals(GoalBurst.GOLD, score.getCurrentTextColor());
        assertNull(r.ghost);
        assertNull(r.dots);
        assertEquals(1f, r.bar.getAlpha(), 0f);
        assertEquals(0f, card.getTranslationX(), 0f);
        idle(GoalBurst.BAR_STAY_MS + 50);
        assertNull(r.bar.getParent());
        assertEquals(0xFFFFFFFF, score.getCurrentTextColor());
    }

    @Test public void theScoresBoxBurstsWhenItsGameScoresBetweenTwoShows() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout box = new FrameLayout(a);
        ScoreBug bug = new ScoreBug(a);
        box.addView(bug, new FrameLayout.LayoutParams(-1, -2));
        a.setContentView(box);
        box.measure(View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(844, View.MeasureSpec.AT_MOST));
        box.layout(0, 0, 390, box.getMeasuredHeight());
        bug.show(game("g7", 0, 0));
        assertEquals(1, box.getChildCount());
        bug.show(game("g7", 0, 1));
        idle(20);
        assertEquals("the GOAL bar under the box", 2, box.getChildCount());
        TextView bar = (TextView) box.getChildAt(1);
        assertEquals("GOAL · Castle City", bar.getText().toString());
        // Another game in the same box (Home's carousel moving on) is no goal.
        bug.show(game("g8", 3, 0));
        idle(20);
        assertEquals(2, box.getChildCount());
    }
}
