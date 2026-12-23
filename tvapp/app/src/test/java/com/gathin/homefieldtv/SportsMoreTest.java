package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.broadcast.OtherSports;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.MoreFeeds;
import com.gathin.homefieldtv.sports.SportsData;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * The Sports page's More sports with the remote: the seventh pill, its list of what can be turned on (nothing on until it
 * is ticked), OK on a row turning it on and off, and a ticked sport's table joining Tables' list after the football.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SportsMoreTest {
    private ActivityController<TvActivity> controller;
    private TvActivity a;
    private SportsScreen hub;

    @Before public void before() {
        Exec.inline = true;
        controller = Robolectric.buildActivity(TvActivity.class).setup();
        a = controller.get();
        idle();
        hub = new SportsScreen(a);
        a.push(hub);
        idle();
        hub.preview(new ArrayList<SportsData.Item>(), new HashMap<String, List<Matching.Row>>());
    }

    @After public void after() {
        if (controller != null) controller.pause().stop().destroy();
        Exec.inline = false;
        MoreFeeds.use((File) null, null);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private void toSection(int section) {
        hub.zone = SportsScreen.PILLS;
        hub.pill = hub.section;
        while (hub.section < section) press(KeyEvent.KEYCODE_DPAD_RIGHT);
        while (hub.section > section) press(KeyEvent.KEYCODE_DPAD_LEFT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
    }

    @Test public void moreSportsIsTheLastPillAndNothingIsOnUntilTicked() {
        assertEquals(SportsScreen.SECTIONS.length, SportsScreen.SECTION_NAMES.length);
        assertEquals("More sports", SportsScreen.SECTION_NAMES[SportsScreen.MORE]);
        assertEquals(SportsScreen.SECTIONS.length - 1, SportsScreen.MORE);
        for (OtherSports.Entry e : OtherSports.ALL) assertFalse(e.key + " is off until it is ticked", MoreFeeds.on(a, e.key));
        assertTrue(MoreFeeds.ticked().isEmpty());
        toSection(SportsScreen.MORE);
        assertEquals(SportsScreen.MORE, hub.section);
        assertEquals("Down from the pills is on the list", SportsScreen.SPORTS, hub.zone);
        assertEquals(0, hub.sport);
        // Right past the last pill stays on it
        hub.zone = SportsScreen.PILLS;
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(SportsScreen.MORE, hub.section);
    }

    @Test public void okOnARowTurnsItOnAndItsTableJoinsTablesList() {
        toSection(SportsScreen.MORE);
        // the second row is the Premiership (rugby union)
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(1, hub.sport);
        assertEquals("rugby.prem", OtherSports.ALL[hub.sport].key);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(MoreFeeds.on(a, "rugby.prem"));
        assertEquals(1, MoreFeeds.ticked().size());
        assertEquals("the remote stays on the list", SportsScreen.SPORTS, hub.zone);
        // Tables: the football leagues, then the Premiership; Down goes on to it and Right into its table once read
        OtherSports.Table t = new OtherSports.Table();
        t.title = "Premiership";
        t.heads = new String[]{"P", "Pts"};
        for (int i = 0; i < 3; i++) {
            OtherSports.Row r = new OtherSports.Row();
            r.rank = String.valueOf(i + 1);
            r.name = "Club " + (i + 1);
            r.cells = new String[]{"8", String.valueOf(30 - i)};
            t.rows.add(r);
        }
        hub.previewOther("rugby.prem", t, null);
        toSection(SportsScreen.TABLES);
        assertEquals(SportsScreen.LEAGUES, hub.zone);
        for (int i = 0; i < Espn.TABLES.length + 3; i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("one more league than football's", Espn.TABLES.length, hub.league);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(SportsScreen.TABLE, hub.zone);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("no further than its last row", 2, hub.row);
        // OK on another sport's row opens nothing (a club's page is football's)
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.isTop(hub));
        // turned off again: Tables is football's alone, the remote back on a league that is there
        toSection(SportsScreen.MORE);
        hub.sport = 1;
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(MoreFeeds.on(a, "rugby.prem"));
        assertTrue(MoreFeeds.ticked().isEmpty());
        toSection(SportsScreen.TABLES);
        for (int i = 0; i < Espn.TABLES.length + 3; i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(Espn.TABLES.length - 1, hub.league);
    }

    @Test public void aLongNameIsDrawnALittleNarrowerBeforeItIsCut() {
        // it fits: as it is
        assertEquals(1f, SportsScreen.squeeze(180f, 190f), 0.0001f);
        assertEquals(1f, SportsScreen.squeeze(190f, 190f), 0.0001f);
        // a little too wide: just narrow enough to fit
        assertEquals(190f / 210f, SportsScreen.squeeze(210f, 190f), 0.0001f);
        // far too wide: never under the narrowest (the name is cut from there)
        assertEquals(SportsScreen.NARROWEST, SportsScreen.squeeze(400f, 190f), 0.0001f);
        // nothing to draw
        assertEquals(1f, SportsScreen.squeeze(0f, 190f), 0.0001f);
    }

    @Test public void theCardSaysWhereATickedSportShows() {
        List<String> rugby = MoreSportsPanel.about(OtherSports.of("rugby.prem"));
        assertEquals(2, rugby.size());
        assertTrue(rugby.get(0).contains("Live, Today, Tomorrow and Yesterday"));
        assertEquals("Its table is under Tables.", rugby.get(1));
        assertEquals("The rankings are under Tables.", MoreSportsPanel.about(OtherSports.of("tennis.atp")).get(0));
        assertEquals("The leaderboard is under Tables.", MoreSportsPanel.about(OtherSports.of("golf.pga")).get(0));
        assertEquals(1, MoreSportsPanel.about(OtherSports.of("cricket")).size());
        android.graphics.Paint p = new android.graphics.Paint();
        p.setTextSize(20f);
        List<String> lines = MoreSportsPanel.wrap("one two three four five six seven eight nine ten", p, p.measureText("one two three four"));
        assertTrue(lines.size() >= 3);
        for (String l : lines) assertTrue(l, p.measureText(l) <= p.measureText("one two three four") + 0.5f);
        assertEquals("one two three four five six seven eight nine ten", String.join(" ", lines));
    }
}
