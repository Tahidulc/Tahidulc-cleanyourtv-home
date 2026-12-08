package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.TrySamples;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.sports.Competitions;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Try scoreboards on Homefield TV: in Settings › Other and on the scoreboard menu's last line; every look and every
 * competition offered; each change on the board at once; Save keeps what the menu keeps, Back keeps nothing; each moment
 * played by the board's own code. Invented channels (MadeUpChannels) and invented clubs (TrySamples).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class TryBoardsTest {
    private ActivityController<TvActivity> tv;
    private Context app;
    private List<Channel> ch;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        clear();
        ch = MadeUpChannels.load(app);
        List<String> recent = new ArrayList<>();
        for (Channel c : ch) recent.add(c.key);
        Library.get(app).setPicks(new ArrayList<>(), recent);
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        Library.get(app).setPicks(new ArrayList<>(), new ArrayList<>());
        MadeUpChannels.unload(app);
        clear();
        tv = null;
        Exec.inline = false;
    }

    private void clear() {
        for (String p : new String[]{"scoreboard", "remote", "in_step", "sync_store"}) {
            app.getSharedPreferences(p, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private static void hold(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 100, KeyEvent.ACTION_DOWN, code, 1));
        a.dispatchKeyEvent(new KeyEvent(t, t + TvActivity.LONG_MS + 120, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private TryBoardsScreen open(String key) {
        TvActivity a = tv.get();
        TryBoardsScreen s = new TryBoardsScreen(a, key);
        a.push(s);
        idle();
        assertSame(s, a.top());
        return s;
    }

    /** The row the remote is on, by Down and Up from wherever it is. */
    private static void rowTo(TvActivity a, TryBoardsScreen s, int row) {
        while (s.row < row) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        while (s.row > row) press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(row, s.row);
    }

    private Map<String, ?> prefs() {
        return new HashMap<>(app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getAll());
    }

    // ---- where it is ----------------------------------------------------------------------------------------------------

    @Test public void itIsInSettingsOtherAndOnTheScoreboardMenu() {
        TvActivity a = tv.get();
        SettingsScreen settings = new SettingsScreen(a);
        a.push(settings);
        idle();
        boolean found = false;
        for (RowList.Row r : settings.rows("other")) if ("do:tryboards".equals(r.tag)) {
            found = true;
            assertEquals("Try scoreboards", r.title);
        }
        assertTrue("Settings › Other has Try scoreboards", found);
        a.pop();
        idle();

        // The scoreboard menu (OK held over a channel): its last line opens it for that channel.
        a.watch(ch.get(0));
        idle();
        press(a, KeyEvent.KEYCODE_BACK);
        LiveScreen live = (LiveScreen) a.top();
        BoardLayer b = (BoardLayer) ((ViewGroup) live.view()).getChildAt(0);
        hold(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(b.menuOpen());
        assertEquals(BoardMenu.TRY_LINE, BoardMenu.menuLines(b.menuState())[BoardMenu.M_TRY]);
        b.menu.at = BoardMenu.M_TRY;
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(b.menuOpen());
        assertTrue(a.top() instanceof TryBoardsScreen);
        // over the channel: its picture the whole screen behind the board
        assertEquals(a.fullScreen(), a.live.where());
    }

    // ---- what it offers -------------------------------------------------------------------------------------------------

    @Test public void everyLookAndEveryCompetitionIsOffered() {
        TryBoardsScreen s = open(null);
        assertEquals(Arrays.asList(BoardPrefs.looks()), Arrays.asList(s.styles));
        Set<String> slugs = new HashSet<>();
        for (String[] c : s.comps) slugs.add(c[0]);
        for (String[] c : Competitions.all()) if (!Competitions.F1.equals(c[0])) assertTrue(c[0], slugs.contains(c[0]));
        for (String extra : new String[]{"eng.3", "eng.4", "ned.1", "por.1", "usa.1", "mex.1"}) assertTrue(extra, slugs.contains(extra));
        // stepped through all of them, each drawn on the board
        TvActivity a = tv.get();
        rowTo(a, s, TryBoardsScreen.R_STYLE);
        for (int i = 0; i < s.styles.length; i++) {
            assertSame(s.styles[s.styleAt], s.bug.style());
            assertTrue(s.rowWords()[TryBoardsScreen.R_STYLE].contains(s.styles[s.styleAt].label));
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        rowTo(a, s, TryBoardsScreen.R_COMP);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < s.comps.size(); i++) {
            seen.add(s.comp()[0]);
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        assertEquals(slugs, seen);
        // invented clubs in different kits, crests drawn in code
        Set<String> kits = new HashSet<>();
        for (TrySamples.Pairing p : TrySamples.PAIRINGS) {
            kits.add(p.home.kit);
            kits.add(p.away.kit);
            assertTrue(p.home.id.startsWith("try-") && p.away.id.startsWith("try-"));
        }
        assertTrue(kits.containsAll(Arrays.asList("Stripes", "Hoops", "Halves", "Sash", "Solid", "Two-colour", "No colours")));
    }

    @Test public void eachChangeIsOnTheBoardAtOnce() {
        TryBoardsScreen s = open(null);
        TvActivity a = tv.get();
        // the look
        rowTo(a, s, TryBoardsScreen.R_STYLE);
        BoardBug.Style was = s.bug.style();
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertNotEquals(was, s.bug.style());
        // the competition: By competition draws its look
        while (s.style() != BoardBug.Style.COMPETITION) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        rowTo(a, s, TryBoardsScreen.R_COMP);
        while (!"eng.1".equals(s.comp()[0])) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        CompBug.Kind pl = s.bug.kind();
        while (!"uefa.champions".equals(s.comp()[0])) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertNotEquals(pl, s.bug.kind());
        // the clubs
        rowTo(a, s, TryBoardsScreen.R_TEAMS);
        String before = s.bug.look().home;
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertNotEquals(before, s.bug.look().home);
        assertEquals(s.pairing().home.code, s.bug.look().home);
        // the size, the height, the width: the board itself grows
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) s.bug.getLayoutParams();
        int h0 = lp.height, w0 = lp.width;
        rowTo(a, s, TryBoardsScreen.R_SIZE);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        lp = (FrameLayout.LayoutParams) s.bug.getLayoutParams();
        assertTrue(lp.height > h0);
        assertTrue(s.rowWords()[TryBoardsScreen.R_SIZE].contains("108%"));
        int h1 = lp.height;
        rowTo(a, s, TryBoardsScreen.R_WIDTH);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        lp = (FrameLayout.LayoutParams) s.bug.getLayoutParams();
        assertTrue(lp.width > w0);
        assertEquals(h1, lp.height);
        // the position: OK, then the arrows move it
        rowTo(a, s, TryBoardsScreen.R_MOVE);
        int x0 = lp.leftMargin;
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(s.moving);
        for (int i = 0; i < 5; i++) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertTrue(((FrameLayout.LayoutParams) s.bug.getLayoutParams()).leftMargin > x0);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(s.moving);
        // nothing kept until Save
        assertTrue(prefs().isEmpty());
    }

    /** The board drawn as it is now, its own size. */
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

    /** A made-up square logo (none of any competition's): a white disc where every rule's crop takes its icon from. */
    private static android.graphics.Bitmap madeUpLogo() {
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(500, 500, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        new android.graphics.Canvas(b).drawCircle(250, 130, 110, p);
        return b;
    }

    @Test public void everyCompetitionsLogoIsAskedForWithItsMonogramUntilItComes() {
        TryBoardsScreen s = open(null);
        TvActivity a = tv.get();
        rowTo(a, s, TryBoardsScreen.R_STYLE);
        while (s.style() != BoardBug.Style.BROADCAST_BAR) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        rowTo(a, s, TryBoardsScreen.R_COMP);
        for (int i = 0; i < s.comps.size(); i++) {
            String slug = s.comp()[0], name = s.comp()[1];
            // ESPN's logo for dark grounds asked for, at the size its icon is cut from; an icon rule and a monogram for each
            assertNotNull(slug, s.logoAsked);
            assertEquals(slug, Competitions.logo(slug), s.logoAsked);
            assertNotNull(slug, com.gathin.broadcast.CompIcons.rule(slug, name));
            assertFalse(slug, com.gathin.broadcast.CompIcons.monogram(slug, name).isEmpty());
            // nothing fetched in the tests: the monogram in the competition's endcap meanwhile, never an empty space
            assertTrue(slug + " shows its monogram", whiteIn(shot(s.bug), 0.2f) > 20);
            press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        // the logo coming in: its icon takes the monogram's place
        while (!"uefa.champions".equals(s.comp()[0])) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        android.graphics.Bitmap waiting = shot(s.bug);
        s.bug.images(null, null, madeUpLogo());
        idle();
        android.graphics.Bitmap come = shot(s.bug);
        int differ = 0;
        for (int y = 0; y < come.getHeight(); y++) {
            for (int x = 0; x < Math.round(come.getWidth() * 0.2f); x++) if (come.getPixel(x, y) != waiting.getPixel(x, y)) differ++;
        }
        assertTrue("the icon is drawn: " + differ, differ > 20);
    }

    // ---- saving --------------------------------------------------------------------------------------------------------

    @Test public void saveKeepsWhatTheMenuKeepsAndBackKeepsNothing() {
        TvActivity a = tv.get();
        String key = ch.get(0).key;
        // Back: everything tried, nothing kept
        TryBoardsScreen s = open(key);
        rowTo(a, s, TryBoardsScreen.R_STYLE);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        rowTo(a, s, TryBoardsScreen.R_SIZE);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(a.top() instanceof TryBoardsScreen);
        assertTrue(prefs().isEmpty());

        // Save: the look and the size and place, as the menu's own calls write them
        s = open(key);
        rowTo(a, s, TryBoardsScreen.R_STYLE);
        while (s.style() != BoardBug.Style.TILES_V2) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        rowTo(a, s, TryBoardsScreen.R_SIZE);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        rowTo(a, s, TryBoardsScreen.R_SAVE);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        Map<String, ?> saved = prefs();
        clear();
        BoardPrefs.setStyle(app, BoardBug.Style.TILES_V2);
        BoardPrefs.setPlace(app, key, s.place);
        assertEquals(prefs(), saved);
        assertSame(BoardBug.Style.TILES_V2, BoardPrefs.style(app));
        assertEquals(s.place.words(), BoardPrefs.place(app, key).words());
        assertEquals(new HashSet<>(Arrays.asList("style", "place.last", "place." + key)), saved.keySet());
    }

    // ---- the moments ----------------------------------------------------------------------------------------------------

    @Test public void eachMomentIsTheBoardsOwn() {
        TryBoardsScreen s = open(null);
        TvActivity a = tv.get();
        rowTo(a, s, TryBoardsScreen.R_MOMENT);
        // a goal: the board's goal moment, then its scorer beside it
        s.momentAt = TrySamples.Moment.GOAL_HOME.ordinal();
        String score = s.bug.look().score;
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue("the goal's band", s.bug.bandLeft(System.currentTimeMillis()) > 0);
        assertNotEquals(score, s.bug.look().score);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(BoardBug.GOAL_MS + 1000));
        assertEquals("GOAL", s.lastDrop.chip);
        assertNotNull("his stand-in photo", s.lastDrop.photo);
        // the cards, the substitution
        s.momentAt = TrySamples.Moment.YELLOW.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("YELLOW CARD", s.drop.showing().chip);
        s.momentAt = TrySamples.Moment.RED.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("RED CARD", s.drop.showing().chip);
        s.momentAt = TrySamples.Moment.SUB.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertNotNull(s.drop.showing().subs);
        assertNotNull("on: a photo", s.drop.showing().subs.onFaces[0]);
        // added time: +4 beside the clock, red, and out of the board
        s.momentAt = TrySamples.Moment.ADDED.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("+4", s.bug.look().added);
        assertTrue(s.bug.look().stoppage);
        assertEquals(4, s.drop.showing().addedMins);
        // half time and full time: the board turns over, and what slides out says so
        s.momentAt = TrySamples.Moment.HALF_TIME.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("HT", s.bug.look().clock);
        assertEquals("HALF TIME", s.drop.showing().chip);
        s.momentAt = TrySamples.Moment.FULL_TIME.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("FT", s.bug.look().clock);
        // the full-time table: the overlays' page over the picture, Back takes it away (the screen stays)
        s.momentAt = TrySamples.Moment.TABLE.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertNotNull(s.fullTime);
        assertSame(s.view(), s.fullTime.getParent());
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(s.fullTime == null && a.top() == s);
        // penalties: in the clock's place (the game's id is one that puts them there)
        s.momentAt = TrySamples.Moment.PENS.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(s.bug.pensInClock());
        // close and open: the board's own way out and in
        s.momentAt = TrySamples.Moment.CLOSE.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(s.up);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2000));
        assertEquals(View.INVISIBLE, s.bug.getVisibility());
        s.momentAt = TrySamples.Moment.OPEN.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(View.VISIBLE, s.bug.getVisibility());
        assertTrue(s.up);
        // still nothing kept
        assertTrue(prefs().isEmpty());
    }

    @Test public void theClockRunsAndJumpsToAddedTime() {
        TryBoardsScreen s = open(null);
        TvActivity a = tv.get();
        assertTrue(s.bug.look().clock.startsWith("00:0"));
        rowTo(a, s, TryBoardsScreen.R_CLOCK);
        s.clockAt = TrySamples.Clock.FIRST_ADDED.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(s.bug.look().clock, s.bug.look().clock.startsWith("47:0"));
        assertEquals("+3", s.bug.look().added);
        assertTrue(s.bug.look().stoppage);
        s.clockAt = TrySamples.Clock.SECOND_ADDED.ordinal();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(s.bug.look().clock, s.bug.look().clock.startsWith("94:0"));
        assertEquals("+5", s.bug.look().added);
        // pure: before the half's last minute no tab; from it the minutes put up
        assertEquals("", TrySamples.clockAt(43 * 60, 1, 3)[1]);
        assertEquals("+3", TrySamples.clockAt(44 * 60, 1, 3)[1]);
        assertEquals("", TrySamples.clockAt(44 * 60, 1, 3)[2]);
        assertEquals("1", TrySamples.clockAt(45 * 60, 1, 3)[2]);
    }
}
