package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AsSeen;
import com.gathin.broadcast.MatchExtras;
import com.gathin.broadcast.TwoLegs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The match extras over Homefield TV's picture: nothing before the picture has reached a read, the spotlight in its slot
 * and gone when the board's own pop-ups come, a tab once, never two out at once, the aggregate bar by the board (gone in
 * a shootout and while something of the board's is out), and the menu's three lines.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchExtrasTest {
    private static final long T0 = 1_800_000_000_000L;
    private Context c;
    private MatchExtras x;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        x = new MatchExtras(c, null);
        FrameLayout host = new FrameLayout(c);
        for (View v : x.views()) host.addView(v, new FrameLayout.LayoutParams(1, 1));
        MatchExtras.Match m = new MatchExtras.Match();
        m.id = "g1";
        m.slug = "eng.1";
        m.homeName = "Riverside";
        m.awayName = "Harbourside";
        m.homeId = "101";
        m.awayId = "202";
        m.weeks = new int[]{0, 12, 12};
        x.game(m);
    }

    private static String[] row(String number, String name, boolean starter, String id, String rating, String shots) {
        return new String[]{number, name, "AM", starter ? "1" : "0", "", name.substring(name.lastIndexOf(' ') + 1), "", "", "0", "", "0", id,
                rating, shots};
    }

    private static AsSeen.Picture picture(long now, int minute) {
        return AsSeen.picture(now, AsSeen.PLAY, minute < 45 ? 1 : 2, minute * 60, true, 0L, 0, 0);
    }

    private MatchExtras.Now now(long t, int minute, boolean busy) {
        MatchExtras.Now n = new MatchExtras.Now();
        n.now = t;
        n.picture = picture(t, minute);
        n.clock = String.format(java.util.Locale.UK, "%02d:05", minute);
        n.live = true;
        n.home = 0;
        n.away = 0;
        n.boardUp = true;
        n.busy = busy;
        n.frameW = 1920;
        n.frameH = 1080;
        n.boardX = 86;
        n.boardY = 50;
        n.boardW = 380;
        n.boardH = 100;
        n.row = 50;
        n.popPlace = "";
        return n;
    }

    private void feed(long at, List<String[]> events) {
        List<String[]> home = Arrays.asList(row("10", "Kofi Mensah", true, "5001", "7.4", "3"), row("8", "Leo Park", true, "5004", "6.9", "1"));
        List<String[]> away = Collections.singletonList(row("5", "Tomas Okafor", true, "5002", "6.6", "0"));
        x.read(new AsSeen.Stamp(at, AsSeen.PLAY, 1, -1, -1, -1), home, away, events);
        com.gathin.broadcast.Spotlight.Stats s = new com.gathin.broadcast.Spotlight.Stats();
        s.id = "901";
        s.name = "Kofi Mensah";
        s.rating = "7.8";
        s.keyPasses = 2;
        s.passes = 40;
        s.passesTotal = 46;
        Map<String, com.gathin.broadcast.Spotlight.Stats> fm = new HashMap<>();
        fm.put("901", s);
        x.fotmob(new AsSeen.Stamp(at, AsSeen.PLAY, 1, -1, -1, -1), fm);
    }

    @Test public void theSpotlightInItsSlotAsThePictureGoes() {
        long t = T0;
        feed(t, new ArrayList<>());
        // the read just in: the picture has not reached it
        x.tick(now(t + 1_000L, 25, false));
        assertFalse(x.spot.up());
        // reached, but something of the board's own is out: it waits
        x.tick(now(t + 20_000L, 25, true));
        assertFalse(x.spot.up());
        // clear long enough: the best rated, his four numbers
        x.tick(now(t + 45_000L, 25, false));
        assertTrue(x.spot.up());
        assertEquals("Mensah", x.spot.data().player.last);
        assertEquals(4, com.gathin.broadcast.Spotlight.chips(x.spot.data().player).size());
        assertEquals(1, x.spotlights());
        // a goal's pop-up comes: away at once
        x.tick(now(t + 47_000L, 25, true));
        assertFalse(x.spot.up());
        // not again in the same slot
        x.tick(now(t + 120_000L, 27, false));
        assertFalse(x.spot.up());
        assertEquals(1, x.spotlights());
    }

    @Test public void aTabOnceAndNeverWithTheSpotlight() {
        long t = T0;
        Map<String, Integer> season = new HashMap<>();
        season.put("e5002", 4);
        x.season("g1", season);
        feed(t, new ArrayList<>());
        x.tick(now(t + 30_000L, 3, false));
        assertTrue(x.ban.up());
        assertEquals("Okafor", x.ban.data().tab.player);
        assertFalse(x.spot.up());
        // its time up, nothing more for him
        x.tick(now(t + 30_000L + com.gathin.broadcast.Bans.PLAYER_MS, 4, false));
        assertFalse(x.ban.up());
        x.tick(now(t + 60_000L, 5, false));
        assertFalse(x.ban.up());
        assertEquals(0, x.tabsWaiting());
    }

    @Test public void aSidesYellowsOnceOnlyAsThePictureShowsThem() {
        long t = T0;
        List<String[]> evs = Arrays.asList(new String[]{"10'", "Yellow Card", "A", "home", "k1", "", ""},
                new String[]{"20'", "Yellow Card", "B", "home", "k2", "", ""}, new String[]{"38'", "Yellow Card", "C", "home", "k3", "", ""});
        feed(t, evs);
        x.tick(now(t + 30_000L, 37, false));
        assertFalse(x.ban.up());
        x.tick(now(t + 31_000L, 38, false));
        assertTrue(x.ban.up());
        assertEquals(com.gathin.broadcast.Bans.TEAM, x.ban.data().tab.kind);
        x.tick(now(t + 40_000L, 40, false));
        assertFalse(x.ban.up());
        x.tick(now(t + 60_000L, 41, false));
        assertFalse(x.ban.up());
    }

    @Test public void theAggregateBarByTheBoardNotInAShootout() {
        long t = T0;
        TwoLegs.Tie tie = new TwoLegs.Tie();
        tie.leg = 2;
        tie.firstHome = 1;
        tie.firstAway = 2;
        x.tie(tie);
        MatchExtras.Now n = now(t, 10, false);
        x.tick(n);
        assertTrue(x.agg.up());
        assertEquals("1–2", x.agg.data().line.agg);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) x.agg.getLayoutParams();
        // under a board at the top, on its left edge, clear of it
        assertEquals(86, lp.leftMargin);
        assertTrue(lp.topMargin >= 150);
        // something of the board's own out: away
        x.tick(now(t + 1_000L, 10, true));
        assertFalse(x.agg.up());
        MatchExtras.Now pens = now(t + 2_000L, 120, false);
        pens.shootout = true;
        x.agg.gone();
        x.tick(pens);
        assertFalse(x.agg.up());
        // switched off
        MatchExtras.Now off = now(t + 3_000L, 11, false);
        off.aggOn = false;
        x.tick(off);
        assertFalse(x.agg.up());
    }

    @Test public void theMenusThreeLinesAndTheirSwitches() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertTrue(lines[BoardMenu.M_SPOT].startsWith("Player spotlight:  ‹  On"));
        assertTrue(lines[BoardMenu.M_BANS].startsWith("Cards and bans:  ‹  On"));
        assertTrue(lines[BoardMenu.M_AGG].startsWith("Aggregate bar:  ‹  On"));
        assertTrue(BoardPrefs.spotlightOn(c) && BoardPrefs.bansOn(c) && BoardPrefs.aggregateOn(c));
        BoardPrefs.setBansOn(c, false);
        assertFalse(BoardPrefs.bansOn(c));
        m.bans = false;
        assertTrue(BoardMenu.menuLines(m)[BoardMenu.M_BANS].startsWith("Cards and bans:  ‹  Off"));
    }
}
