package com.gathin.tvhomephone.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Home style Cover on the phone's screen (CoverHomeScreen), with made-up titles, clubs and channels and no pictures read:
 * the tall picture's words and dots, its buttons and a tap on it going where they should for a film and for a game, the
 * picture moving on by itself until it is swiped, each tile's tap, the Matchday card in the picture's place while a club of
 * the family's plays (its buttons, the scores list, the count to kick-off in minutes and seconds), nothing ticking once
 * Home is off the screen; and the style as it comes, shown once over an earlier choice.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w360dp-h780dp-port-xxhdpi")
public class CoverHomeScreenTest {
    private static final long MIN = 60_000L;
    private final List<String> did = new ArrayList<>();
    private boolean reminderSet, inList;
    private CoverHomeScreen s;
    private long now;

    private final CoverHomeScreen.Host host = new CoverHomeScreen.Host() {
        @Override public void play(Pick p) {
            did.add("play " + p.title);
        }

        @Override public void open(Pick p) {
            did.add("open " + p.title);
        }

        @Override public boolean list(Pick p) {
            did.add("list " + p.title);
            inList = !inList;
            return inList;
        }

        @Override public boolean remind(ComingUp.Panel p) {
            did.add("remind " + p.key);
            reminderSet = !reminderSet;
            return reminderSet;
        }

        @Override public void matchPage(ComingUp.Panel p) {
            did.add("match page " + p.key);
        }

        @Override public void game(Game g) {
            did.add("game " + g.id);
        }

        @Override public void watch(String channel) {
            did.add("watch " + channel);
        }

        @Override public void tune(LiveNow l) {
            did.add("tune " + l.key);
        }

        @Override public void resume(Resume.Card k) {
            did.add("resume " + k.title);
        }

        @Override public void myList() {
            did.add("my list");
        }

        @Override public void sports() {
            did.add("sports");
        }
    };

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private String last() {
        return did.isEmpty() ? "" : did.get(did.size() - 1);
    }

    @Before public void start() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        a.setTheme(R.style.Theme_TvHome);
        s = new CoverHomeScreen(a, host);
        s.pictures = (v, url, w, h, crop) -> { };
        a.setContentView(s.view());
        // (on a whole second, so the seconds' ticks fall where the test looks)
        now = System.currentTimeMillis() / 1000 * 1000;
        s.previewNow(now);
        idle(50);
    }

    private List<Cover.Feature> titles() throws Exception {
        List<Cover.Feature> out = new ArrayList<>();
        out.add(Cover.title(CoverData.pick(null, 1, false, "The Long Harbour", "Drama"), false));
        out.add(Cover.title(CoverData.pick(null, 2, true, "Harbour Lights", "Mystery"), false));
        out.add(Cover.title(CoverData.pick(null, 3, false, "Glass River", "Thriller"), false));
        return out;
    }

    private void tap(View v) {
        long t = SystemClock.uptimeMillis();
        float x = v.getWidth() / 2f, y = v.getHeight() / 5f;
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        idle(50);
    }

    @Test public void aFilmsPictureItsWordsAndWhereItsButtonsGo() throws Exception {
        s.features(titles());
        assertEquals(View.VISIBLE, s.hero.getVisibility());
        assertEquals(View.GONE, s.matchBox.getVisibility());
        assertEquals("TONIGHT'S FILM", s.label.getText().toString());
        assertEquals("The Long Harbour", s.title.getText().toString());
        assertEquals("Drama", s.sub.getText().toString());
        assertEquals("74%  ·  2029  ·  1h 50m  ·  12A", s.facts.getText().toString());
        assertEquals("Play", s.first.getText().toString());
        assertEquals("My List", s.second.getText().toString());
        assertEquals("a dot for each featured thing", 3, s.dots.getChildCount());
        assertEquals("the app's own name at the top", "Homefield", s.brand.getText().toString());
        assertFalse(s.date.getText().toString().isEmpty());
        s.first.performClick();
        assertEquals("play The Long Harbour", last());
        s.second.performClick();
        assertEquals("list The Long Harbour", last());
        assertTrue("its tick follows My list", s.current().listed);
        s.second.performClick();
        assertFalse(s.current().listed);
        // a tap on the picture: its page
        tap(s.hero);
        assertEquals("open The Long Harbour", last());
        // the next and the one before; past the ends it stays
        s.show(1);
        assertEquals("NEW SERIES", s.label.getText().toString());
        assertEquals("Harbour Lights", s.title.getText().toString());
        s.show(3);
        assertEquals(1, s.at());
        s.show(-1);
        assertEquals(1, s.at());
        // given again (a read came back): the one on show stays
        s.features(titles());
        assertEquals(1, s.at());
        assertEquals("Harbour Lights", s.title.getText().toString());
    }

    @Test public void aGameLeadsWithRemindMeAndMatchPage() throws Exception {
        s.features(titles());
        s.show(1);
        Game g = CoverData.game(null, "9001", 0, 1, Game.PRE, now + 3 * 60 * MIN + 12 * MIN);
        ComingUp.Panel p = CoverData.panel(g, "Harbour Sports 1");
        List<Cover.Feature> with = Cover.featured(Cover.game(p, now, java.time.ZoneId.systemDefault(), false), titles());
        s.features(with);
        assertEquals("a game that newly leads is shown", 0, s.at());
        assertEquals("COMING UP  ·  HARBOUR LEAGUE", s.label.getText().toString());
        assertEquals("Harbour City\nv Northfield", s.title.getText().toString());
        assertTrue(s.sub.getText().toString(), s.sub.getText().toString().contains("  ·  "));
        assertEquals("Kicks off in 3 h 12 min", s.facts.getText().toString());
        assertEquals("Harbour Sports 1", s.channel.getText().toString());
        assertEquals(View.VISIBLE, s.channel.getVisibility());
        assertEquals("no poster of its own: its crests on the clubs' colours", View.VISIBLE, s.crests.getVisibility());
        assertEquals("Remind me", s.first.getText().toString());
        assertEquals("Match page", s.second.getText().toString());
        s.first.performClick();
        assertEquals("remind game:9001", last());
        assertEquals("Reminder set", s.first.getText().toString());
        s.first.performClick();
        assertEquals("Remind me", s.first.getText().toString());
        s.second.performClick();
        assertEquals("match page game:9001", last());
        did.clear();
        tap(s.hero);
        assertEquals("match page game:9001", last());

        // inside its last hour the count goes on in minutes and seconds
        g.kickoff = p.start = now + 43 * MIN + 7_000L;
        s.features(Cover.featured(Cover.game(p, now, java.time.ZoneId.systemDefault(), false), titles()));
        assertEquals("Kicks off in 43:07", s.facts.getText().toString());
        s.setShowing(true);
        assertTrue(s.ticking());
        idle(2_100);
        assertEquals("Kicks off in 43:05", s.facts.getText().toString());
        s.setShowing(false);
        assertFalse(s.ticking());
        idle(3_000);
        assertEquals("off the screen it stands", "Kicks off in 43:05", s.facts.getText().toString());
    }

    @Test public void thePictureMovesOnByItselfUntilItIsSwiped() throws Exception {
        s.features(titles());
        s.setShowing(true);
        assertEquals(0, s.at());
        idle(CoverHomeScreen.HOLD_MS + 200);
        assertEquals(1, s.at());
        idle(CoverHomeScreen.HOLD_MS + 200);
        assertEquals(2, s.at());
        idle(CoverHomeScreen.HOLD_MS + 200);
        assertEquals("round to the first", 0, s.at());
        // off the screen it stays where it is
        s.setShowing(false);
        idle(CoverHomeScreen.HOLD_MS * 2);
        assertEquals(0, s.at());
        s.setShowing(true);
        // a swipe across it: the next, and it is left to them from then on
        long t = SystemClock.uptimeMillis();
        float y = s.hero.getHeight() / 3f, w = s.hero.getWidth();
        s.hero.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, w * 0.8f, y, 0));
        for (int i = 1; i <= 4; i++) {
            s.hero.dispatchTouchEvent(MotionEvent.obtain(t, t + i * 10, MotionEvent.ACTION_MOVE, w * (0.8f - i * 0.15f), y, 0));
        }
        s.hero.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, w * 0.2f, y, 0));
        idle(50);
        assertEquals(1, s.at());
        idle(CoverHomeScreen.HOLD_MS * 2);
        assertEquals(1, s.at());
    }

    @Test public void eachTileGoesWhereItShould() throws Exception {
        long t = System.currentTimeMillis();
        Game g = CoverData.game(null, "9002", 4, 5, Game.PRE, t + 26 * 60 * MIN);
        ComingUp.Panel p = CoverData.panel(g, "Harbour Sports 2");
        s.tiles(Cover.tiles(Cover.live(CoverData.live(null)), Cover.resume(CoverData.resume(null)),
                Cover.coming(p, t, java.time.ZoneId.systemDefault()), Cover.list(CoverData.list(null))));
        assertEquals(4, s.tilesRow.getChildCount());
        assertEquals(View.VISIBLE, s.tilesScroll.getVisibility());
        s.tilesRow.getChildAt(0).performClick();
        assertEquals("tune ch1", last());
        s.tilesRow.getChildAt(1).performClick();
        assertEquals("resume Harbour Lights", last());
        s.tilesRow.getChildAt(2).performClick();
        assertEquals("match page game:9002", last());
        s.tilesRow.getChildAt(3).performClick();
        assertEquals("my list", last());
        assertTrue(s.tilesRow.getChildAt(3).getContentDescription().toString().contains("Salt & Starlight and 3 more"));
        // one with nothing to show gives its place to the next; none at all: no row
        s.tiles(Cover.tiles(null, Cover.resume(CoverData.resume(null)), null, Cover.list(CoverData.list(null))));
        assertEquals(2, s.tilesRow.getChildCount());
        s.tilesRow.getChildAt(0).performClick();
        assertEquals("resume Harbour Lights", last());
        s.tiles(new ArrayList<>());
        assertEquals(View.GONE, s.tilesScroll.getVisibility());
    }

    @Test public void matchdayHasThePicturesPlaceWhileAClubOfTheFamilysPlays() throws Exception {
        s.features(titles());
        s.tiles(Cover.tiles(Cover.live(CoverData.live(null)), null, null, null));
        Game g = CoverData.game(null, "9101", 0, 1, Game.PRE, now + 38 * MIN + 14_000L);
        Game other = CoverData.game(null, "9102", 2, 3, Game.PRE, now - 60 * MIN);
        CoverData.playing(other, 2, 64, 0, 0);

        // before kick-off: its time, and the count to it going on second by second
        s.match(g, "Harbour Sports 1");
        assertSame(g, s.match());
        assertEquals(View.GONE, s.hero.getVisibility());
        assertEquals(View.VISIBLE, s.matchBox.getVisibility());
        assertEquals("Matchday", s.matchTitle.getText().toString());
        assertEquals("Harbour League", s.comp.getText().toString());
        assertEquals("KICK-OFF", s.pill.getText().toString());
        assertEquals("Harbour City", s.homeName.getText().toString());
        assertEquals("Northfield", s.awayName.getText().toString());
        assertEquals("Kicks off in", s.kick.getText().toString());
        assertEquals("38:14", s.count.getText().toString());
        assertEquals(View.GONE, s.clock.getVisibility());
        s.setShowing(true);
        assertTrue(s.ticking());
        idle(1_100);
        assertEquals("38:13", s.count.getText().toString());
        // on a matchday the fixtures come before the tiles
        assertTrue(s.col.indexOfChild(s.comingBox) < s.col.indexOfChild(s.tilesScroll));

        // being played: LIVE, its clock in minutes and seconds, the score, the scorers, where it is, the other games
        CoverData.playing(g, 2, 67, 2, 1);
        s.match(g, "Harbour Sports 1");
        s.scores(Arrays.asList(other));
        assertEquals("LIVE", s.pill.getText().toString());
        assertEquals("2–1", s.score.getText().toString());
        assertEquals("Second half", s.period.getText().toString());
        assertEquals("Okoro 20'", s.homeScorer.getText().toString());
        assertEquals("Dunne 17'", s.awayScorer.getText().toString());
        assertEquals(View.VISIBLE, s.clock.getVisibility());
        assertTrue("minutes and seconds: " + s.clock.getText(), s.clock.getText().toString().matches("6[6-9]:[0-5][0-9]"));
        assertNotNull("its clock is kept going", s.clock.getTag(R.id.live_clock));
        assertEquals(View.GONE, s.count.getVisibility());
        assertEquals(View.VISIBLE, s.scoresBox.getVisibility());
        assertEquals(1, s.scoresList.getChildCount());
        assertTrue(s.scoreClock(0).getText().toString(), s.scoreClock(0).getText().toString().matches("6[3-6]:[0-5][0-9]"));
        assertNotNull(s.scoreClock(0).getTag(R.id.live_clock));
        assertEquals("Watch on Harbour Sports 1", s.watch.getText().toString());
        s.watch.performClick();
        assertEquals("watch Harbour Sports 1", last());
        s.page.performClick();
        assertEquals("game 9101", last());
        did.clear();
        s.card.performClick();
        assertEquals("game 9101", last());
        s.scoresList.getChildAt(0).performClick();
        assertEquals("game 9102", last());

        // off the screen no clock is kept going; back on it they are
        s.setShowing(false);
        assertNull(s.clock.getTag(R.id.live_clock));
        assertNull(s.scoreClock(0).getTag(R.id.live_clock));
        assertFalse(s.ticking());
        s.setShowing(true);
        assertNotNull(s.clock.getTag(R.id.live_clock));
        assertNotNull(s.scoreClock(0).getTag(R.id.live_clock));

        // half time: no clock; no channel of the family's has it: Match page alone
        g.halftime = true;
        s.match(g, "");
        assertEquals("Half time", s.period.getText().toString());
        assertEquals(View.GONE, s.clock.getVisibility());
        assertEquals("Match page", s.watch.getText().toString());
        assertEquals(View.GONE, s.page.getVisibility());
        s.watch.performClick();
        assertEquals("game 9101", last());

        // full time: the final score; then the Cover again, the tiles back under the picture
        g.halftime = false;
        g.state = Game.POST;
        g.homeScore = 3;
        s.match(g, "Harbour Sports 1");
        s.scores(null);
        assertEquals("FULL TIME", s.pill.getText().toString());
        assertEquals("3–1", s.score.getText().toString());
        assertEquals(View.GONE, s.clock.getVisibility());
        assertNull(s.clock.getTag(R.id.live_clock));
        assertEquals(View.GONE, s.scoresBox.getVisibility());
        s.match(null, "");
        assertNull(s.match());
        assertEquals(View.VISIBLE, s.hero.getVisibility());
        assertEquals(View.GONE, s.matchBox.getVisibility());
        assertTrue(s.col.indexOfChild(s.tilesScroll) < s.col.indexOfChild(s.comingBox));
        assertEquals("The Long Harbour", s.title.getText().toString());
    }

    @Test public void theCoverIsTheStyleAsItComesShownOnceOverAnEarlierChoice() {
        Context c = RuntimeEnvironment.getApplication();
        // an earlier version's choice of Classic: the Cover is shown once all the same
        c.getSharedPreferences(HomeStyle.PREFS, Context.MODE_PRIVATE).edit().putInt(HomeStyle.KEY, HomeStyle.CLASSIC).commit();
        assertEquals(HomeStyle.COVER, HomeStyle.get(c));
        assertTrue(HomeStyle.cover(c));
        // their own choice after that is kept
        HomeStyle.set(c, HomeStyle.CLASSIC);
        assertEquals(HomeStyle.CLASSIC, HomeStyle.get(c));
        assertTrue(HomeStyle.classic(c));
        HomeStyle.set(c, HomeStyle.NEW);
        assertEquals(HomeStyle.NEW, HomeStyle.get(c));
        HomeStyle.set(c, HomeStyle.COVER);
        assertEquals(HomeStyle.COVER, HomeStyle.get(c));
        // Settings offers the Cover first
        assertEquals(0, HomeStyle.place(HomeStyle.COVER));
        assertEquals(HomeStyle.CLASSIC, HomeStyle.ORDER[HomeStyle.place(HomeStyle.CLASSIC)]);
    }
}
