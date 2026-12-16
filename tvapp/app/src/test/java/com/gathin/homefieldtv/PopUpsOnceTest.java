package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.View;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.KitBoards;
import com.gathin.broadcast.LineupPhotos;
import com.gathin.broadcast.LineupsBar;
import com.gathin.broadcast.LowerThird;
import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.SideStats;
import com.gathin.broadcast.TilesBoard;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Game;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The in-game pop-ups' bugs seen on a TV (a League Cup game) and the sweep's rules: every event said once however it
 * comes (the launcher's two half-time paths 35 s apart, a new board after a channel change); the quick facts after a card
 * or a substitution said in that pop-up, never a "Match stats" panel after every notification; the stats' panels never
 * pushing an event out of the queue, and each stats moment once a game; shots and shots on target from one source and
 * adding up; the League Cup's green on the pop-ups as on the board; the players' photos the line-ups fetched ahead on
 * every pop-up naming them, the crest only without one. Made-up clubs and players (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PopUpsOnceTest {
    private static final int SW = 1920, SH = 1080;
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle(400);
        BoardPrefs.setLogoOn(app, false);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
        BoardOnce.clear();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "pop-once";
        g.slug = "eng.league_cup";
        g.leagueName = "Carabao Cup";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "c8102e";
        g.awayColor = "1b458f";
        g.state = Game.LIVE;
        g.period = 2;
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    private BoardLayer layer() {
        BoardPrefs.setStyle(app, BoardBug.Style.COMPETITION);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, null, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        return l;
    }

    /** Another game's half time as the launcher's card hands it over (ScoreCard via BoardCover.dropOf). */
    private static BoardDrop.Drop htCard() {
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.gameId = "401932163";
        d.chip = "HALF TIME";
        d.title = "Eastvale 1 - 0 Northgate";
        d.line = "Half time";
        d.what = "HALF TIME " + d.title;
        d.checked = true;
        return d;
    }

    /** The same half time as the launcher's whistle line hands it over (BoardCover.dropOfLine, sound "halftime"). */
    private static BoardDrop.Drop htLine() {
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.gameId = "401932163";
        d.chip = "HALF TIME";
        d.title = "Eastvale 1–0 Northgate";
        d.line = "HT  Eastvale 1-0";
        d.what = "HALF TIME " + d.title;
        d.checked = true;
        return d;
    }

    private static int said(BoardLayer l, BoardDrop.Drop d) {
        int n = l.drop.showing() == d ? 1 : 0;
        for (BoardDrop.Drop q : l.queued()) if (q == d) n++;
        return n;
    }

    // ---- each event once ---------------------------------------------------------------------------------------------

    @Test public void anotherGamesHalfTimeFromTheLaunchersTwoPathsIsSaidOnce() {
        // the TV's log: "ht for game 401932163 (out of the scoreboard)" at 20:20:20 and again at 20:20:55
        assertEquals(BoardOnce.eventKey(htCard()), BoardOnce.eventKey(htLine()));
        BoardLayer l = layer();
        BoardDrop.Drop first = htCard(), again = htLine();
        l.drop(first);
        assertEquals(1, said(l, first));
        idle(35_000);
        l.drop(again);
        assertEquals(0, said(l, again));
        // a new board (the channel changed and back, the app back from the background): still not again
        BoardLayer l2 = layer();
        BoardDrop.Drop third = htCard();
        l2.drop(third);
        assertEquals(0, said(l2, third));
        // its full time later is its own event
        BoardDrop.Drop ft = htCard();
        ft.chip = "FULL TIME";
        l2.drop(ft);
        assertEquals(1, said(l2, ft));
    }

    @Test public void anEventsIdentityIsWhatHappenedNotTheWordsAPathUsed() {
        // a goal by its game and score, whichever path and dash
        BoardDrop.Drop g1 = htCard(), g2 = htLine();
        g1.chip = g2.chip = "GOAL";
        g1.key = "401932163|1-0";
        g2.key = "401932163|1–0";
        assertEquals(BoardOnce.eventKey(g1), BoardOnce.eventKey(g2));
        // a red card for the same player at the same minute, said two ways
        BoardDrop.Drop r1 = htCard(), r2 = htLine();
        r1.chip = r2.chip = "RED CARD";
        r1.line = "Marco Okafor 61'";
        r2.line = "🟥 Okafor 61'";
        assertEquals(BoardOnce.eventKey(r1), BoardOnce.eventKey(r2));
        // two players booked at one minute are two events
        BoardDrop.Drop y1 = htCard(), y2 = htCard();
        y1.chip = y2.chip = "YELLOW CARD";
        y1.line = "Marco Okafor 61'";
        y2.line = "Eli Brandt 61'";
        assertNotEquals(BoardOnce.eventKey(y1), BoardOnce.eventKey(y2));
        // both clubs changing at the same minute are two substitutions
        BoardDrop.Drop s1 = htCard(), s2 = htCard();
        s1.chip = s2.chip = "SUBSTITUTION";
        s1.title = s2.title = "Substitution 63'";
        s1.line = s2.line = "63'";
        s1.side = 1;
        s2.side = 2;
        assertNotEquals(BoardOnce.eventKey(s1), BoardOnce.eventKey(s2));
        // VAR and the stats' panels go by their own rules
        BoardDrop.Drop v = htCard();
        v.chip = "VAR";
        assertNull(BoardOnce.eventKey(v));
        BoardDrop.Drop p = htCard();
        p.panel = BroadcastPop.panel("Match stats", "", null, null, null, "", "");
        assertNull(BoardOnce.eventKey(p));
        // remembered for the game's length; forgotten for a new start
        long now = 1_000_000L;
        assertTrue(BoardOnce.first("k", now));
        assertFalse(BoardOnce.first("k", now + 35_000L));
        assertTrue(BoardOnce.said("k", now + 60_000L));
        assertTrue(BoardOnce.first("k", now + BoardOnce.KEEP_MS + 1));
        BoardOnce.clear();
        assertTrue(BoardOnce.first("k", now));
    }

    // ---- the stats: at their moments, never after every notification -------------------------------------------------

    @Test public void theQuickFactsAfterACardRideInItsPopUpNeverAMatchStatsPanelAfterIt() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BROADCAST);
        BoardLayer l = layer();
        Map<String, String[]> by = new HashMap<>();
        by.put("Possession", new String[]{"Possession", "55%", "45%", "bar"});
        by.put("Fouls", new String[]{"Fouls", "9", "12", "bar"});
        l.statsRun.readNow(by);
        for (String[] e : new String[][]{{"61'", "Yellow Card", "Marco Okafor", "away", "c1", "0"},
                {"66'", "Yellow Card", "Eli Brandt", "away", "c2", "0"}}) {
            BoardDrop.Drop card = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, e);
            card.nth = 3;
            l.drop(card);
            for (int t = 0; t < 600; t++) {
                idle(25);
                l.statsRun.tick(System.currentTimeMillis());
                BoardDrop.Drop out = l.drop.showing();
                assertFalse("no Match stats panel after the card " + t, out != null && out.panel != null);
                for (BoardDrop.Drop q : l.queued()) assertNull("none waiting either", q.panel);
            }
            assertTrue(card.broadcastShown);
            // its facts said in the card's own pop-up
            assertEquals("3rd booking · 12 fouls", card.quickNote);
        }
        BroadcastPop.Spec s = new BroadcastPop.Spec();
        s.type = BroadcastPop.CARD;
        s.sub = "Yellow Card  ·  61 mins";
        BroadcastPop.note(s, "3rd booking · 12 fouls");
        assertEquals("Yellow Card  ·  61 mins  ·  3rd booking · 12 fouls", s.sub);
        BroadcastPop.Spec sub = new BroadcastPop.Spec();
        sub.type = BroadcastPop.SUBS;
        BroadcastPop.note(sub, "2 of 5 subs used");
        assertEquals("2 of 5 subs used", sub.foot);
        BroadcastPop.note(sub, null);
        assertEquals("2 of 5 subs used", sub.foot);
    }

    @Test public void theStatsPanelsNeverPushAnEventOutOfTheQueue() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardPrefs.setNotifyLook(app, PopUps.LOOK_BROADCAST);
        BoardLayer l = layer();
        BoardDrop.Drop up = htCard();
        l.drop(up);
        assertSame(up, l.drop.showing());
        l.panelDrop(BroadcastPop.panel("Match stats", "Whitebrook v Riverside", Collections.singletonList(new String[]{"55%", "Possession", "45%"}),
                null, null, "eng.league_cup", ""), game(), false);
        List<BoardDrop.Drop> events = new ArrayList<>();
        for (int i = 1; i <= BoardLayer.QUEUE_MOST; i++) {
            BoardDrop.Drop d = htCard();
            d.gameId = "40193216" + i;
            d.chip = "FULL TIME";
            events.add(d);
            l.drop(d);
        }
        assertEquals(events, l.queued());
    }

    @Test public void eachStatsMomentComesOnceAGameEvenOnANewBoard() {
        BoardOnce.clear();
        long now = System.currentTimeMillis();
        BoardStatsBesideTest.Board b = new BoardStatsBesideTest.Board();
        b.game = game();
        b.game.state = Game.PRE;
        b.game.kickoff = now + 8 * 60_000L;
        b.picture.now = now;
        BoardStatsRun r = new BoardStatsRun(app, b);
        r.readsOn = false;
        b.view = r.view;
        Map<String, String[]> by = new HashMap<>();
        by.put("Win chance", new String[]{"Win chance", "54%", "21%", "bar"});
        r.readNow(by);
        r.tick(now);
        assertEquals(1, b.out.size());
        // the board made anew (a channel change, the app back): the same moment is not said again
        BoardStatsBesideTest.Board b2 = new BoardStatsBesideTest.Board();
        b2.game = b.game;
        b2.picture.now = now;
        BoardStatsRun r2 = new BoardStatsRun(app, b2);
        r2.readsOn = false;
        b2.view = r2.view;
        r2.readNow(by);
        r2.tick(now + 2_000L);
        assertTrue(b2.out.isEmpty());
    }

    // ---- shots and shots on target -----------------------------------------------------------------------------------

    @Test public void shotsAndShotsOnTargetComeFromOneSourceAndAddUp() {
        Map<String, String[]> by = new HashMap<>();
        // ESPN's pair whole: its own, never its shots with FotMob's on target
        SideStats.shotsPair(by, new String[]{"Shots", "9", "4"}, new String[]{"On target", "3", "1"},
                new String[]{"Shots", "11", "5"}, new String[]{"Shots on target", "5", "2"});
        assertEquals(Arrays.asList("9", "4"), Arrays.asList(by.get("Shots")[1], by.get("Shots")[2]));
        assertEquals(Arrays.asList("3", "1"), Arrays.asList(by.get("On target")[1], by.get("On target")[2]));
        // ESPN's half missing: FotMob's pair whole
        SideStats.shotsPair(by, new String[]{"Shots", "9", "4"}, null, new String[]{"Shots", "11", "5"}, new String[]{"Shots on target", "5", "2"});
        assertEquals("11", by.get("Shots")[1]);
        assertEquals("5", by.get("On target")[1]);
        // more on target than shots: neither shown
        SideStats.shotsPair(by, new String[]{"Shots", "2", "4"}, new String[]{"On target", "3", "1"}, null, null);
        assertNull(by.get("Shots"));
        assertNull(by.get("On target"));
        assertTrue(SideStats.shotsAddUp(new String[]{"Shots", "7", "0"}, new String[]{"On target", "7", "0"}));
        assertFalse(SideStats.shotsAddUp(new String[]{"Shots", "7", "—"}, new String[]{"On target", "2", "0"}));
        // a summary's list: the pair left out together when it cannot be, the rest kept in order
        List<String[]> stats = Arrays.asList(new String[]{"Possession", "58%", "42%"}, new String[]{"Shots", "3", "4"},
                new String[]{"On target", "5", "1"}, new String[]{"Corners", "5", "2"});
        List<String> names = new ArrayList<>();
        for (String[] s : SideStats.coherent(stats)) names.add(s[0]);
        assertEquals(Arrays.asList("Possession", "Corners"), names);
        assertEquals(4, SideStats.coherent(Arrays.asList(new String[]{"Shots", "9", "4"}, new String[]{"On target", "3", "1"},
                new String[]{"Possession", "58%", "42%"}, new String[]{"Corners", "5", "2"})).size());
        // the panel says it in full, home's figure on the left
        List<String[]> rows = BroadcastPop.statRows(Arrays.asList(new String[]{"Shots", "9", "4"}, new String[]{"On target", "3", "1"}), 5);
        assertEquals("Shots on target", rows.get(1)[1]);
        assertEquals("3", rows.get(1)[0]);
        assertEquals("1", rows.get(1)[2]);
    }

    // ---- the competition's colours -----------------------------------------------------------------------------------

    @Test public void theLeagueCupsPopUpsAreItsGreenAsTheBoardIs() {
        int green = 0xFF0B7A3E;
        for (String name : new String[]{"Carabao Cup", "EFL Cup", "League Cup"}) {
            assertEquals(name, green, BroadcastPop.compColour("eng.league_cup", name));
        }
        assertEquals(green, KitBoards.ownColour("eng.league_cup", ""));
        assertNotEquals(BroadcastPop.compColour("eng.league_cup", "Carabao Cup"), BroadcastPop.compColour("eng.2", "Championship"));
    }

    // ---- players' photos ---------------------------------------------------------------------------------------------

    private static Bitmap face(int colour) {
        Bitmap b = Bitmap.createBitmap(40, 48, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static LineupsBar.Player player(String full, String shortName, String club, String id) {
        LineupsBar.Player p = new LineupsBar.Player();
        p.fullName = full;
        p.name = shortName;
        p.club = club;
        p.espnId = id;
        return p;
    }

    @Test public void aPopUpsPlayerHasThePhotoTheLineUpsFetchedAhead() {
        Bitmap smith = face(0xFF336699), reyes = face(0xFF993366);
        LineupPhotos.keep(player("Jordan Smithwick", "Smithwick", "Whitebrook", "77001"), smith);
        LineupPhotos.keep(player("Theo Reyesmoor", "Reyesmoor", "Whitebrook", ""), reyes);
        // by his id, his whole name, or as an event names him ("J. Smithwick") at his club
        assertSame(smith, LineupPhotos.inMemory("77001", "", ""));
        assertSame(smith, LineupPhotos.inMemory(null, "Jordan Smithwick", "Whitebrook"));
        assertSame(smith, LineupPhotos.inMemory(null, "J. Smithwick", "Whitebrook"));
        assertSame(reyes, LineupPhotos.inMemory("", "Theo Reyesmoor", ""));
        assertNull(LineupPhotos.inMemory(null, "J. Smithwick", "Riverside"));
        assertNull(LineupPhotos.inMemory(null, "Nobody Known", "Whitebrook"));
        // the board's pop-ups find it at once, the network never asked
        BoardLayer l = layer();
        BoardDrop.Drop card = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"61'", "Yellow Card", "J. Smithwick", "home", "c1", "0"});
        l.face(card, "J. Smithwick", "", "Whitebrook");
        assertSame(smith, card.photo);
        assertEquals(0, card.facesLeft.get());
    }

    @Test public void everyPopUpNamingAPlayerShowsHisPhotoTheCrestOnlyWithoutOne() {
        LowerThird.Match m = new LowerThird.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.homeKit = new TilesBoard.Kit("home", 0xFFC8102E, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        m.awayKit = new TilesBoard.Kit("away", 0xFF1B458F, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        m.homeCrest = face(0xFFFF0000);
        m.awayCrest = face(0xFF0000FF);
        Bitmap scorer = face(0xFF00FF00), on = face(0xFF00FFFF), off = face(0xFFFFFF00);
        // a goal: the scorer's photo on his kit
        LowerThird.Alert goal = new LowerThird.Alert();
        goal.chip = "GOAL";
        goal.own = true;
        goal.side = 1;
        goal.player = "Jordan Smithwick";
        goal.title = goal.line = "Jordan Smithwick 23'";
        goal.minute = "23'";
        goal.photo = scorer;
        BroadcastPop.Spec g = BroadcastPop.of(LowerThird.note(goal, m));
        assertEquals(BroadcastPop.GOAL, g.type);
        assertSame(scorer, g.left);
        assertTrue(g.leftPhoto);
        // without one: the crest of the side it counted for
        goal.photo = null;
        g = BroadcastPop.of(LowerThird.note(goal, m));
        assertSame(m.homeCrest, g.left);
        assertFalse(g.leftPhoto);
        // a substitution: both players' photos, off and on, in their rows
        LowerThird.Alert sub = new LowerThird.Alert();
        sub.chip = "SUBSTITUTION";
        sub.own = true;
        sub.side = 2;
        sub.title = sub.line = "63'";
        sub.on = new String[]{"Theo Reyesmoor"};
        sub.off = new String[]{"Ari Longfield"};
        sub.onFaces = new Bitmap[]{on};
        sub.offFaces = new Bitmap[]{off};
        sub.subsMinute = "63'";
        BroadcastPop.Spec s = BroadcastPop.of(LowerThird.note(sub, m));
        assertEquals(BroadcastPop.SUBS, s.type);
        assertEquals(2, s.rows.size());
        assertEquals("OFF", s.rows.get(0)[1]);
        assertSame(off, s.rowPics.get(0));
        assertSame(on, s.rowPics.get(1));
        // one without: his club's crest in his disc
        sub.onFaces = new Bitmap[]{null};
        s = BroadcastPop.of(LowerThird.note(sub, m));
        assertNull(s.rowPics.get(1));
        assertSame(m.awayCrest, s.crestA);
        // none at all: no discs
        sub.offFaces = new Bitmap[]{null};
        s = BroadcastPop.of(LowerThird.note(sub, m));
        assertTrue(s.rowPics.isEmpty());
        assertNotNull(s.left);
    }
}
