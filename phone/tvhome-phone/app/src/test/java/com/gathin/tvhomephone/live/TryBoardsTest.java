package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.TrySamples;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Competitions;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Try scoreboards on the phone: under Settings' scoreboard heading; every look and every competition offered as chips;
 * each change on the board at once; Save keeps what the scoreboard's menu keeps, leaving keeps nothing; each moment played
 * by the board's own code. Invented clubs (TrySamples) and an invented channel key.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w891dp-h411dp-land-xhdpi")
public class TryBoardsTest {
    private static final String KEY = "test.northbridge";
    private static final String[] FILES = {"score_overlay", "channel_overlays", "board_places"};
    private Context app;

    @Before public void setUp() {
        TryBoardsActivity.testing = true;
        app = RuntimeEnvironment.getApplication();
        clear();
    }

    @After public void after() {
        clear();
        TryBoardsActivity.testing = false;
    }

    private void clear() {
        for (String f : FILES) app.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
    }

    private Map<String, Object> prefs() {
        Map<String, Object> all = new HashMap<>();
        for (String f : FILES) for (Map.Entry<String, ?> e : app.getSharedPreferences(f, Context.MODE_PRIVATE).getAll().entrySet()) {
            all.put(f + "/" + e.getKey(), e.getValue());
        }
        return all;
    }

    private static void settle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private TryBoardsActivity open(String key) {
        Intent i = new Intent(RuntimeEnvironment.getApplication(), TryBoardsActivity.class);
        if (key != null) i.putExtra(TryBoardsActivity.CHANNEL, key);
        ActivityController<TryBoardsActivity> c = Robolectric.buildActivity(TryBoardsActivity.class, i).setup();
        settle(300);
        return c.get();
    }

    /** The chips under a heading (Style, Competition, Teams, Size, Play, Clock), in order. */
    private static List<View> chips(TryBoardsActivity a, String heading) {
        View[] head = {null};
        find(a.getWindow().getDecorView(), v -> {
            if (head[0] == null && v instanceof TextView && heading.toUpperCase(java.util.Locale.UK).contentEquals(((TextView) v).getText())) head[0] = v;
        });
        assertNotNull(heading, head[0]);
        ViewGroup col = (ViewGroup) head[0].getParent();
        ViewGroup scroll = (ViewGroup) col.getChildAt(col.indexOfChild(head[0]) + 1);
        LinearLayout line = (LinearLayout) scroll.getChildAt(0);
        View[] out = new View[line.getChildCount()];
        for (int i = 0; i < out.length; i++) out[i] = line.getChildAt(i);
        return Arrays.asList(out);
    }

    private static View named(TryBoardsActivity a, String words) {
        View[] got = {null};
        find(a.getWindow().getDecorView(), v -> {
            if (got[0] == null && v instanceof TextView && words.contentEquals(((TextView) v).getText())) got[0] = v;
        });
        assertNotNull(words, got[0]);
        return got[0];
    }

    private static void find(View v, java.util.function.Consumer<View> each) {
        each.accept(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) find(g.getChildAt(i), each);
        }
    }

    private static void play(TryBoardsActivity a, TrySamples.Moment m) {
        chips(a, "Play").get(m.ordinal()).performClick();
        settle(100);
    }

    // ---- where it is ----------------------------------------------------------------------------------------------------

    @Test public void settingsScoreboardHeadingOpensIt() {
        ActivityController<Activity> ctl = Robolectric.buildActivity(Activity.class);
        ctl.get().setTheme(R.style.Theme_TvHome);
        Activity act = ctl.setup().get();
        LinearLayout col = new LinearLayout(act);
        BoardSettings.add(act, col);
        View[] tryIt = {null};
        find(col, v -> {
            if (v instanceof TextView && "Try scoreboards".contentEquals(((TextView) v).getText())) tryIt[0] = v;
        });
        assertNotNull(tryIt[0]);
        tryIt[0].performClick();
        Intent started = shadowOf(act).getNextStartedActivity();
        assertEquals(TryBoardsActivity.class.getName(), started.getComponent().getClassName());
        assertFalse("from Settings: no channel's own place", started.hasExtra(TryBoardsActivity.CHANNEL));
    }

    // ---- what it offers -------------------------------------------------------------------------------------------------

    @Test public void everyLookAndEveryCompetitionIsAChip() {
        TryBoardsActivity a = open(null);
        assertEquals(Arrays.asList(OverlayBug.Style.values()), Arrays.asList(a.styles));
        assertEquals(a.styles.length, chips(a, "Style").size());
        Set<String> slugs = new HashSet<>();
        for (String[] c : a.comps) slugs.add(c[0]);
        for (String[] c : Competitions.all()) if (!Competitions.F1.equals(c[0])) assertTrue(c[0], slugs.contains(c[0]));
        for (String extra : new String[]{"eng.3", "eng.4", "ned.1", "por.1", "usa.1", "mex.1"}) assertTrue(extra, slugs.contains(extra));
        assertEquals(a.comps.size(), chips(a, "Competition").size());
        assertEquals(TrySamples.PAIRINGS.length, chips(a, "Teams").size());
        assertEquals(TrySamples.Moment.values().length, chips(a, "Play").size());
        assertEquals(TrySamples.Clock.values().length, chips(a, "Clock").size());
        // each look tapped is the board's look
        List<View> looks = chips(a, "Style");
        for (int i = 0; i < looks.size(); i++) {
            looks.get(i).performClick();
            assertSame(a.styles[i], a.bug.style());
        }
    }

    private static android.graphics.Bitmap shot(View v) {
        assertTrue(v.getWidth() > 0 && v.getHeight() > 0);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(v.getWidth(), v.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        v.draw(new android.graphics.Canvas(b));
        return b;
    }

    /** How many near-white pixels a picture has in its left part (the Broadcast Bar's competition endcap). */
    private static int whiteIn(android.graphics.Bitmap b, float share) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < Math.round(b.getWidth() * share); x++) {
                int c = b.getPixel(x, y);
                if ((c >>> 24) > 200 && ((c >> 16) & 0xFF) > 220 && ((c >> 8) & 0xFF) > 220 && (c & 0xFF) > 220) n++;
            }
        }
        return n;
    }

    @Test public void everyCompetitionsLogoIsAskedForWithItsMonogramUntilItComes() {
        TryBoardsActivity a = open(null);
        chips(a, "Style").get(Arrays.asList(a.styles).indexOf(OverlayBug.Style.BROADCAST_BAR)).performClick();
        List<View> comps = chips(a, "Competition");
        for (int i = 0; i < comps.size(); i++) {
            comps.get(i).performClick();
            settle(50);
            String slug = a.comp()[0], name = a.comp()[1];
            // ESPN's logo for dark grounds asked for; an icon rule and a monogram for each
            assertEquals(slug, Competitions.logo(slug), a.logoAsked);
            assertNotNull(slug, com.gathin.broadcast.CompIcons.rule(slug, name));
            assertFalse(slug, com.gathin.broadcast.CompIcons.monogram(slug, name).isEmpty());
            // nothing fetched in the tests: the monogram in the competition's endcap meanwhile, never an empty space
            assertTrue(slug + " shows its monogram", whiteIn(shot(a.bug), 0.2f) > 20);
        }
        // the logo coming in: its icon takes the monogram's place
        for (int i = 0; i < a.comps.size(); i++) if ("uefa.champions".equals(a.comps.get(i)[0])) comps.get(i).performClick();
        settle(50);
        android.graphics.Bitmap waiting = shot(a.bug);
        android.graphics.Bitmap logo = android.graphics.Bitmap.createBitmap(500, 500, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        new android.graphics.Canvas(logo).drawCircle(250, 130, 110, p);
        a.bug.crests(null, null, logo);
        settle(50);
        android.graphics.Bitmap come = shot(a.bug);
        int differ = 0;
        for (int y = 0; y < come.getHeight(); y++) {
            for (int x = 0; x < Math.round(come.getWidth() * 0.2f); x++) if (come.getPixel(x, y) != waiting.getPixel(x, y)) differ++;
        }
        assertTrue("the icon is drawn: " + differ, differ > 20);
    }

    @Test public void eachChangeIsOnTheBoardAtOnce() {
        TryBoardsActivity a = open(KEY);
        // By competition: the competition's own look
        chips(a, "Style").get(Arrays.asList(a.styles).indexOf(OverlayBug.Style.COMPETITION)).performClick();
        List<View> comps = chips(a, "Competition");
        int pl = -1, ucl = -1;
        for (int i = 0; i < a.comps.size(); i++) {
            if ("eng.1".equals(a.comps.get(i)[0])) pl = i;
            if ("uefa.champions".equals(a.comps.get(i)[0])) ucl = i;
        }
        comps.get(pl).performClick();
        CompBug.Kind k = a.bug.kind();
        comps.get(ucl).performClick();
        assertNotEquals(k, a.bug.kind());
        // the clubs
        String home = a.bug.look().home;
        chips(a, "Teams").get(1).performClick();
        assertNotEquals(home, a.bug.look().home);
        assertEquals(TrySamples.PAIRINGS[1].home.code, a.bug.look().home);
        // the size named: taller
        settle(100);
        int h0 = ((FrameLayout.LayoutParams) a.bug.getLayoutParams()).height;
        chips(a, "Size").get(3).performClick();
        settle(100);
        assertTrue(((FrameLayout.LayoutParams) a.bug.getLayoutParams()).height > h0);
        // by hand on a channel: its height and its place
        a.pickUp();
        assertTrue(a.place.board());
        a.place.moveBoard(0.5f, 0.5f, 0.2f);
        a.layoutBoard();
        assertTrue(((FrameLayout.LayoutParams) a.bug.getLayoutParams()).leftMargin > a.stage.getWidth() / 3);
        // nothing kept yet
        assertTrue(prefs().isEmpty());
    }

    // ---- saving --------------------------------------------------------------------------------------------------------

    @Test public void saveKeepsWhatTheMenuKeepsAndLeavingKeepsNothing() {
        // leaving: nothing
        TryBoardsActivity a = open(null);
        chips(a, "Style").get(Arrays.asList(a.styles).indexOf(OverlayBug.Style.GLASS)).performClick();
        chips(a, "Size").get(3).performClick();
        a.onBackPressed();
        assertTrue(a.isFinishing());
        assertTrue(prefs().isEmpty());

        // from Settings: the look and the size, for every channel (ScoreBoard.setStyle, setSize: the menu's calls)
        a = open(null);
        chips(a, "Style").get(Arrays.asList(a.styles).indexOf(OverlayBug.Style.GLASS)).performClick();
        chips(a, "Size").get(3).performClick();
        named(a, "Save as my scoreboard").performClick();
        Map<String, Object> saved = prefs();
        clear();
        ScoreBoard.setStyle(app, OverlayBug.Style.GLASS);
        ScoreBoard.setSize(app, ScoreBoard.SIZES[3]);
        assertEquals(prefs(), saved);

        // from a channel's menu: its own size and its place by hand (setHere's and Move and resize's)
        clear();
        a = open(KEY);
        chips(a, "Style").get(Arrays.asList(a.styles).indexOf(OverlayBug.Style.CARD)).performClick();
        chips(a, "Size").get(2).performClick();
        a.pickUp();
        a.place.moveBoard(0.4f, 0.3f, 0.2f);
        a.placeChanged = true;
        named(a, "Save as my scoreboard").performClick();
        saved = prefs();
        BoardPlace p = a.place;
        clear();
        ScoreBoard.setStyle(app, OverlayBug.Style.CARD);
        ChannelOverlays.setOpt(app, KEY, "size", Float.toString(ScoreBoard.SIZES[2]));
        BoardPlace.put(app, KEY, p);
        assertEquals(prefs(), saved);
    }

    // ---- the moments ----------------------------------------------------------------------------------------------------

    @Test public void eachMomentIsTheBoardsOwn() {
        TryBoardsActivity a = open(null);
        String score = a.bug.look().score;
        play(a, TrySamples.Moment.GOAL_HOME);
        assertTrue("the goal's band", a.bug.bandLeft(System.currentTimeMillis()) > 0);
        assertNotEquals(score, a.bug.look().score);
        settle(a.bug.bandLeft(System.currentTimeMillis()) + 1500);
        assertEquals("GOAL", a.lastDrop.chip);
        assertNotNull(a.lastDrop.photo);
        play(a, TrySamples.Moment.YELLOW);
        assertEquals("YELLOW CARD", a.drop.drop().chip);
        play(a, TrySamples.Moment.RED);
        assertEquals("RED CARD", a.drop.drop().chip);
        play(a, TrySamples.Moment.SUB);
        assertNotNull(a.drop.drop().subs);
        assertNotNull("on: a photo", a.drop.drop().subs.onFaces[0]);
        play(a, TrySamples.Moment.ADDED);
        assertEquals("+4", a.bug.look().added);
        assertTrue(a.bug.look().stoppage);
        assertEquals(4, a.drop.drop().addedMins);
        play(a, TrySamples.Moment.HALF_TIME);
        assertEquals("HT", a.bug.look().clock);
        assertEquals("HALF TIME", a.drop.drop().chip);
        play(a, TrySamples.Moment.FULL_TIME);
        assertEquals("FT", a.bug.look().clock);
        assertEquals("FULL TIME", a.drop.drop().chip);
        play(a, TrySamples.Moment.TABLE);
        assertNotNull(a.fullTime);
        a.onBackPressed();
        assertTrue(a.fullTime == null && !a.isFinishing());
        play(a, TrySamples.Moment.PENS);
        assertTrue(a.bug.pensShown() && a.bug.pensInClock());
        play(a, TrySamples.Moment.CLOSE);
        assertFalse(a.up);
        settle(2000);
        assertEquals(View.INVISIBLE, a.bug.getVisibility());
        play(a, TrySamples.Moment.OPEN);
        assertEquals(View.VISIBLE, a.bug.getVisibility());
        // the clock: 45+2 in the first half's added time
        chips(a, "Clock").get(TrySamples.Clock.FIRST_ADDED.ordinal()).performClick();
        assertTrue(a.bug.look().clock, a.bug.look().clock.startsWith("47:0"));
        assertTrue(a.bug.look().stoppage);
        assertTrue(prefs().isEmpty());
    }
}
