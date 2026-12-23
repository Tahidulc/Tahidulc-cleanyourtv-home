package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.broadcast.ComingUp;
import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FrameCostData;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.MyList;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.engine.Sources;
import com.gathin.homefieldtv.prefs.HomeStyle;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.GameClock;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home style Cover on the screen (FrontPage, FrontView), with the frame-cost tests' made-up family playlist and made-up
 * clubs: it is Home as it comes, the remote starting on the shell's bar; Down on to the first button, Left and Right
 * along the buttons and on to the next and the last featured thing, Down to the strip and along its tiles, Up back, Up
 * past the buttons and Back up to the bar; OK on each button and tile going where it should; a game coming up leading
 * with Remind me and Match page; the Matchday panel while a club the family follows plays, its clock ticking second by
 * second as the scoreboard's does, and The Cover back a quarter of an hour after full time; the big picture moving on by
 * itself only on the bar or the buttons; nothing ticking once Home is out of sight.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class FrontPageTest {
    private static final long MIN = 60_000L;
    private Context app;

    @After public void after() {
        Exec.inline = false;
        if (app != null) {
            for (Reminders.Reminder r : Reminders.list(app, 0L)) Reminders.drop(app, r.id());
            Library.get(app).clear();
            Sources.clear(app);
        }
        Reminders.reset();
        ComingUpTv.forget();
        FrontPage.forgetEnds();
        EditorialData.clear();
        EditorialData.freshCatalog();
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

    private TvActivity start() throws Exception {
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        FrameCostData.load(app, new File(app.getCacheDir(), "front"));
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        ReminderCard.asked(app);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        return a;
    }

    /** Back from a page opened over Home (a game's page first lets go of its own row). */
    private static void backHome(TvActivity a) {
        for (int i = 0; i < 3 && !(a.top() instanceof HomeScreen); i++) press(a, KeyEvent.KEYCODE_BACK);
    }

    private static int tileOf(FrontView v, int kind) {
        Front.Tile[] t = v.tiles();
        for (int i = 0; i < t.length; i++) if (t[i].kind == kind) return i;
        return -1;
    }

    /** The remote taken from wherever it is on to tile i of the strip. */
    private static void toTile(TvActivity a, FrontView v, int i) {
        if (a.tabs().active()) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        if (v.area() == FrontView.HERO) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        for (int n = 0; n < 6 && v.tileAt() > i; n++) press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        for (int n = 0; n < 6 && v.tileAt() < i; n++) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(FrontView.STRIP, v.area());
        assertEquals(i, v.tileAt());
    }

    @Test public void theCoverIsHomeAsItComesWithTheRemoteOnTheBar() throws Exception {
        TvActivity a = start();
        assertEquals(HomeStyle.COVER, HomeStyle.get(app));
        FrontPage page = a.homeScreen().cover();
        assertNotNull(page);
        assertNull(a.homeScreen().lounge());
        assertTrue(a.top() instanceof HomeScreen);
        FrontView v = page.view();
        assertTrue("the app starts with the remote on the bar", a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertFalse(v.isActive());
        // the featured things: the spotlight's films and series, five at most, each with a picture and its three buttons
        List<Front.Feature> f = v.features();
        assertFalse(f.isEmpty());
        assertTrue(f.size() <= Front.MOST);
        assertTrue(f.get(0).kind == Front.FILM || f.get(0).kind == Front.SERIES);
        assertFalse(f.get(0).picture.isEmpty());
        assertEquals(3, f.get(0).buttons().length);
        // the strip: four tiles, Continue watching and My List among them, none left empty
        Front.Tile[] tiles = v.tiles();
        assertEquals(Front.TILES, tiles.length);
        assertTrue(tileOf(v, Front.T_CONTINUE) >= 0);
        assertTrue(tileOf(v, Front.T_LIST) >= 0);
        for (Front.Tile t : tiles) assertFalse(t.head.isEmpty());
        Front.Tile list = tiles[tileOf(v, Front.T_LIST)];
        assertEquals("MY LIST", list.label);
        assertTrue(list.head, list.head.contains(" and ") && list.head.endsWith(" more"));
        assertTrue(list.detail, list.detail.endsWith(" films and shows"));
        assertNull("no game of the family's: no Matchday panel", v.match());
    }

    @Test public void theRemoteMovesAlongTheButtonsTheFeaturedThingsAndTheStrip() throws Exception {
        TvActivity a = start();
        FrontView v = a.homeScreen().cover().view();
        assertTrue(v.features().size() >= 2);
        // Down from the bar: the first button
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertFalse(a.tabs().active());
        assertTrue(v.isActive());
        assertEquals(FrontView.HERO, v.area());
        assertEquals(0, v.button());
        // Right along the buttons; past the last, the next featured thing on its first button
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(2, v.button());
        assertEquals(0, v.at());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.at());
        assertEquals(0, v.button());
        // Left before the first: the one before; at the first of all it stays
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(0, v.at());
        assertEquals(0, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(0, v.at());
        // Down: the strip; along its tiles to its end, where it stays; Up: the buttons again
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.STRIP, v.area());
        assertEquals(0, v.tileAt());
        for (int i = 0; i < 5; i++) press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(v.tiles().length - 1, v.tileAt());
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.STRIP, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(FrontView.HERO, v.area());
        // Up past the buttons: the bar, on Home's tab
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(a.tabs().active());
        assertEquals(TabBar.HOME, a.tabs().focus());
        assertFalse(v.isActive());
        // Back on the page: the bar too, as on the other Home styles
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.STRIP, v.area());
        press(a, KeyEvent.KEYCODE_BACK);
        assertTrue(a.tabs().active());
        assertTrue(a.top() instanceof HomeScreen);
        // and Down again comes on to the first button
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.HERO, v.area());
        assertEquals(0, v.button());
    }

    @Test public void okOnAFilmsButtonsPlaysItKeepsItAndOpensItsPage() throws Exception {
        TvActivity a = start();
        FrontView v = a.homeScreen().cover().view();
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        Front.Feature f = v.current();
        Catalog.Title t = (Catalog.Title) f.what;
        // My List: a toggle, the button's tick following it
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        boolean was = MyList.has(app, t.key);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(!was, MyList.has(app, t.key));
        assertEquals(t.key, v.current().key);
        assertEquals(!was, v.current().listed);
        assertEquals("the remote stays on the button", 1, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(was, MyList.has(app, t.key));
        // Details: its page; Back: Home again, on the same button
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof TitleScreen);
        backHome(a);
        assertEquals(2, v.button());
        // Play: the player (a film), or a series' episode or its page
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(0, v.button());
        shadowOf(a).clearNextStartedActivities();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        Intent started = shadowOf(a).getNextStartedActivity();
        if (started != null) {
            assertEquals(VodActivity.class.getName(), started.getComponent().getClassName());
            assertEquals(t.key, started.getStringExtra(VodActivity.TITLE));
        } else {
            assertTrue(a.top() instanceof TitleScreen);
        }
    }

    @Test public void okOnEachTileGoesWhereItShould() throws Exception {
        TvActivity a = start();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        Game later = FrontData.game(null, "9001", 2, 3, Game.PRE, now + 26 * 60 * MIN);
        page.previewComing(Arrays.asList(FrontData.panel(later, "Harbour Sports 1")));
        assertEquals(Front.TILES, v.tiles().length);
        // Coming up: more than a day off, so it does not lead the picture, but its tile has it; OK: the game's page
        assertTrue(v.features().get(0).kind != Front.GAME);
        int coming = tileOf(v, Front.T_COMING);
        assertTrue(coming >= 0);
        assertEquals("COMING UP", v.tiles()[coming].label);
        assertEquals("Eastmoor v Valdora", v.tiles()[coming].head);
        assertTrue(v.tiles()[coming].detail, v.tiles()[coming].detail.endsWith("Harbour Sports 1"));
        toTile(a, v, coming);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GameScreen);
        backHome(a);
        // My List: its page
        toTile(a, v, tileOf(v, Front.T_LIST));
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof MyListScreen);
        backHome(a);
        // Live now (or the channel standing in for it): watched, Home kept under it so Back returns
        int live = tileOf(v, Front.T_LIVE);
        assertTrue("a channel on now has the first place", live >= 0);
        Channel ch = (Channel) v.tiles()[live].what;
        toTile(a, v, live);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof LiveScreen);
        assertEquals(ch.key, a.live.channel().key);
        backHome(a);
        // Continue watching: resumed in the player (or, an episode not known yet, its page with Resume one press away)
        int resume = tileOf(v, Front.T_CONTINUE);
        assertTrue(resume >= 0);
        assertEquals("CONTINUE WATCHING", v.tiles()[resume].label);
        assertTrue(v.tiles()[resume].detail, v.tiles()[resume].detail.endsWith(" left"));
        toTile(a, v, resume);
        shadowOf(a).clearNextStartedActivities();
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        Intent started = shadowOf(a).getNextStartedActivity();
        if (started != null) assertEquals(VodActivity.class.getName(), started.getComponent().getClassName());
        else assertTrue(a.top() instanceof TitleScreen);
    }

    @Test public void aGameWithinADayLeadsWithRemindMeAndMatchPage() throws Exception {
        TvActivity a = start();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        Game soon = FrontData.game(null, "9002", 0, 1, Game.PRE, now + 3 * 60 * MIN);
        Game after = FrontData.game(null, "9003", 4, 5, Game.PRE, now + 5 * 60 * MIN);
        ComingUp.Panel p = FrontData.panel(soon, "Harbour Sports 1");
        page.previewComing(Arrays.asList(FrontData.panel(after, "Harbour Sports 2"), p));
        Front.Feature f = v.features().get(0);
        assertEquals(Front.GAME, f.kind);
        assertEquals("COMING UP  ·  HARBOUR LEAGUE", f.label);
        assertEquals("Harbour City\nv Northfield", f.title);
        assertTrue(f.sub, f.sub.endsWith("Harbour Sports 1"));
        assertTrue(f.facts[0], f.facts[0].startsWith("Kicks off in 2 h 5") || f.facts[0].equals("Kicks off in 3 h"));
        assertTrue(v.features().size() >= 2);
        assertEquals("the picture shows it", f.key, v.current().key);
        // Remind me: a toggle
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(0, v.button());
        assertEquals("Remind me", v.current().words(Front.REMIND));
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idle();
        assertTrue(Reminders.hasGame(app, p.key));
        assertEquals("Reminder set", v.current().words(Front.REMIND));
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        idle();
        assertFalse(Reminders.hasGame(app, p.key));
        assertEquals("Remind me", v.current().words(Front.REMIND));
        // Match page: the game's page; Back: Home
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GameScreen);
        backHome(a);
        // the strip's Coming up tile has the next fixture
        assertEquals("Harbour City v Northfield", v.tiles()[tileOf(v, Front.T_COMING)].head);
    }

    @Test public void theCountToKickOffTicksInsideItsLastHour() throws Exception {
        TvActivity a = start();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        // a game of no club of the family's, 43 minutes off: it leads The Cover, its count ticking
        Game soon = FrontData.game(null, "9004", 2, 3, Game.PRE, now + 43 * MIN + 7_000L);
        page.previewComing(Arrays.asList(FrontData.panel(soon, "Harbour Sports 1")));
        assertEquals(Front.GAME, v.current().kind);
        assertEquals("Kicks off in", v.current().facts[0]);
        v.previewNow(now);
        v.tick(now);
        assertEquals("43:07", v.mainClock().text());
        v.tick(now + 1000);
        assertEquals("43:06", v.mainClock().text());
        v.tick(now + 43 * MIN);
        assertEquals("00:07", v.mainClock().text());
        v.previewNow(0);
    }

    @Test public void matchdayTakesThePictureWhileAClubOfTheFamilysPlays() throws Exception {
        TvActivity a = start();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        List<String> clubs = FrontData.clubs(0);
        Channel ch = FrameCostData.MADE.get(2);
        Game mine = FrontData.game(null, "9101", 0, 1, Game.PRE, now + 40 * MIN);
        Game other = FrontData.game(null, "9102", 2, 3, Game.PRE, now + 40 * MIN);
        Game next = FrontData.game(null, "9103", 4, 5, Game.PRE, now + 4 * 60 * MIN);
        page.previewComing(Arrays.asList(FrontData.panel(mine, "Harbour Sports 1"), FrontData.panel(next, "Harbour Sports 2")));

        // more than an hour before: The Cover
        mine.kickoff = now + 90 * MIN;
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        assertNull(v.match());

        // forty minutes before: the panel, the kick-off time and the count to it ticking
        mine.kickoff = now + 40 * MIN;
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        Front.Match m = v.match();
        assertNotNull(m);
        assertSame(mine, m.game);
        assertEquals("Harbour League", m.comp);
        assertEquals("Harbour City", m.home);
        assertEquals("Northfield", m.away);
        assertEquals("Harbour Sports 1", m.channel);
        assertEquals("40:00", v.mainClock().text());
        v.tick(now + 1000);
        assertEquals("39:59", v.mainClock().text());
        assertEquals("no other game being played: no scores line", 0, v.scoreCount());
        // the strip stays, its Coming up tile on the next fixture after this one
        assertEquals("Kestria v Lowmark", v.tiles()[tileOf(v, Front.T_COMING)].head);

        // being played: LIVE, the clock in minutes and seconds as the scoreboard's, the scorers, the other game's score
        FrontData.playing(mine, 2, 67, 2, 1);
        FrontData.playing(other, 2, 64, 0, 0);
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        m = v.match();
        assertEquals("Second half", m.period);
        assertEquals("2", m.homeGoals);
        assertEquals("1", m.awayGoals);
        assertEquals(2, m.homeScorers.length);
        assertEquals("Vale 9'", m.homeScorers[0]);
        assertEquals("66:00", v.mainClock().text());
        assertEquals(GameClock.show(mine, now)[0], v.mainClock().text());
        v.tick(now + 23_000L);
        assertEquals("66:23", v.mainClock().text());
        assertEquals(GameClock.show(mine, now + 23_000L)[0], v.mainClock().text());
        assertEquals(1, v.scoreCount());
        assertEquals("63:23", v.lineClock(0).text());

        // its buttons: Watch on the channel (Home kept under it), and the game's page
        if (a.tabs().active()) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.HERO, v.area());
        assertEquals(0, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof LiveScreen);
        assertEquals(ch.key, a.live.channel().key);
        backHome(a);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(1, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("no featured thing to go on to here", 1, v.button());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GameScreen);
        backHome(a);
        // Down: the strip under it, Up: the panel's buttons again
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(FrontView.STRIP, v.area());
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(FrontView.HERO, v.area());

        // half time: no clock runs; added time: the clock stands at the period's end
        mine.halftime = true;
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        assertEquals("Half time", v.match().period);
        assertEquals("", v.mainClock().text());
        mine.halftime = false;
        mine.period = 1;
        mine.clock = 45 * 60;
        mine.displayClock = "45'+2'";
        mine.detail = "45'+2'";
        page.previewGames(Arrays.asList(mine, other), clubs, FrontData.on(mine, ch, "Harbour Sports 1"), now);
        assertEquals("45:00", v.match().fixed);
        assertEquals("+2", v.match().added);

        // full time: the final score for a quarter of an hour after it was first seen, then The Cover again
        mine.state = Game.POST;
        page.previewGames(Arrays.asList(mine), clubs, null, now + 5 * MIN);
        assertNotNull(v.match());
        assertEquals("Full time", v.match().period);
        assertEquals("no channel found: Match page alone", "", v.match().channel);
        assertEquals("", v.mainClock().text());
        page.previewGames(Arrays.asList(mine), clubs, null, now + 19 * MIN);
        assertNotNull(v.match());
        page.previewGames(Arrays.asList(mine), clubs, null, now + 20 * MIN);
        assertNull(v.match());
        assertNotNull(v.current());
        v.previewNow(0);
    }

    @Test public void theBigPictureMovesOnByItselfOnlyOnTheBarOrTheButtons() throws Exception {
        TvActivity a = start();
        FrontView v = a.homeScreen().cover().view();
        int n = v.features().size();
        assertTrue(n >= 2);
        assertTrue(v.showing());
        assertEquals(0, v.at());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FrontView.HOLD_MS + 200));
        assertEquals("left untouched on the bar: the next", 1, v.at());
        // on the buttons too; a press puts it off
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FrontView.HOLD_MS - 1000));
        assertEquals(1, v.at());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
        assertEquals(2 % n, v.at());
        // on the strip it stays
        int at = v.at();
        press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FrontView.HOLD_MS * 2));
        assertEquals(at, v.at());
        // and after the last it comes round to the first
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        v.show(n - 1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FrontView.HOLD_MS + 200));
        assertEquals(0, v.at());
    }

    @Test public void nothingTicksOnceHomeIsOutOfSight() throws Exception {
        TvActivity a = start();
        FrontPage page = a.homeScreen().cover();
        FrontView v = page.view();
        long now = System.currentTimeMillis();
        Game mine = FrontData.game(null, "9201", 0, 1, Game.PRE, now - 70 * MIN);
        FrontData.playing(mine, 2, 67, 1, 0);
        page.previewGames(Arrays.asList(mine), FrontData.clubs(1), null, now);
        assertNotNull(v.match());
        assertTrue("its clock ticks while Home shows", v.ticking());
        String was = v.mainClock().text();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2100));
        assertFalse(was.equals(v.mainClock().text()));
        assertTrue(v.ticking());
        // another page over Home: no tick left waiting
        if (a.tabs().active()) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GameScreen);
        assertFalse(v.showing());
        assertFalse(v.ticking());
        String held = v.mainClock().text();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3000));
        assertEquals(held, v.mainClock().text());
        // back on Home it ticks again
        backHome(a);
        assertTrue(v.showing());
        assertTrue(v.ticking());
        List<Game> none = new ArrayList<>();
        page.previewGames(none, FrontData.clubs(1), null, now);
        assertNull(v.match());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
        assertFalse("no game, no time on the page: nothing ticks", v.ticking());
    }
}
