package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.KeyEvent;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpView;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.F1;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coming up on Homefield TV (ComingUpTv, ComingUpView): which games are looked for (on now or to come, each once, live
 * first, soonest), a panel only on a channel found the hub's way, the reminder set from a panel being the hub's own kick-off
 * reminder (the row and the pop-up read the same state, its card five minutes ahead and Coming up's own), the next Grand
 * Prix as a panel, and the pop-up's keys: Left and Right, OK, Back, and its 20 seconds. Made-up clubs and channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class ComingUpTvTest {
    private static final long MIN = 60_000L, HOUR = 60 * MIN;
    private Context app;

    @Before public void before() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        Reminders.reset();
        ComingUpTv.forget();
    }

    @After public void after() {
        for (Reminders.Reminder r : Reminders.list(app, 0L)) Reminders.drop(app, r.id());
        Reminders.reset();
        ComingUpTv.forget();
        Exec.inline = false;
    }

    private static SportsData.Item item(String id, long kickoff, int state) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.leagueName = "Premier League";
        g.home = g.homeName = "Harbour Town";
        g.away = g.awayName = "Riverside";
        g.homeColor = "c8102e";
        g.awayColor = "#1b3f8f";
        g.kickoff = kickoff;
        g.state = state;
        return SportsData.item(g);
    }

    private static Matching.Row row(String name, String logo) {
        Matching.Row r = new Matching.Row();
        r.ch = new Channel("k:" + name, name, "Sports", "", "http://provider.invalid/" + name.length() + ".ts", "", null, null, 1);
        r.name = name;
        r.logo = logo;
        r.best = true;
        return r;
    }

    @Test public void theGamesLookedForAreOnNowOrToComeLiveFirstSoonest() {
        long now = System.currentTimeMillis();
        SportsData.Item later = item("3", now + 5 * HOUR, Game.PRE), soon = item("2", now + HOUR, Game.PRE),
                live = item("1", now - 30 * MIN, Game.LIVE), over = item("4", now - 3 * HOUR, Game.POST),
                begun = item("5", now - MIN, Game.PRE), far = item("6", now + ComingUp.AHEAD_MS + HOUR, Game.PRE),
                again = item("2", now + HOUR, Game.PRE);
        List<SportsData.Item> got = ComingUpTv.candidates(Arrays.asList(later, soon, live, over, begun, far, again), now, 14);
        assertEquals(Arrays.asList(live, soon, later), got);
        assertEquals(1, ComingUpTv.candidates(Arrays.asList(later, soon, live), now, 1).size());
    }

    @Test public void aPanelOnlyWithTheChannelFoundForIt() {
        long now = System.currentTimeMillis();
        SportsData.Item it = item("7", now + HOUR, Game.PRE);
        ComingUp.Panel none = ComingUpTv.panel(it, null);
        assertEquals("", none.channel);
        assertTrue(ComingUp.pick(Collections.singletonList(none), null, now, 8).isEmpty());
        ComingUp.Panel p = ComingUpTv.panel(it, row("Northgate Sports 1", "http://logos.example/ng1.png"));
        assertEquals("football:7", p.key);
        assertEquals("Northgate Sports 1", p.channel);
        assertEquals("http://logos.example/ng1.png", p.channelLogo);
        assertEquals("Harbour Town v Riverside", p.title());
        assertEquals(0xFFC8102E, p.homeKit);
        assertEquals(0xFF1B3F8F, p.awayKit);
        assertEquals(1, ComingUp.pick(Collections.singletonList(p), null, now, 8).size());
    }

    @Test public void theNextGrandPrixIsAPanelOfItsOwn() {
        long now = System.currentTimeMillis();
        F1.Weekend w = new F1.Weekend();
        w.name = "Harbour Grand Prix";
        w.race = now + 2 * HOUR;
        SportsData.Item it = ComingUpTv.f1(w, now);
        assertNotNull(it);
        assertEquals(SportsData.F1, it.kind);
        assertNotNull("a game's shape, for the hub's channels", it.game);
        ComingUp.Panel p = ComingUpTv.panel(it, row("Harbour Motors", ""));
        assertTrue(p.solo());
        assertEquals("Harbour Grand Prix", p.title());
        assertEquals(ComingUp.F1, p.sport);
        w.race = now - 3 * HOUR;
        assertNull("over", ComingUpTv.f1(w, now));
    }

    @Test public void eachPanelSaysWhoseRealPhotoToLookFor() {
        long now = System.currentTimeMillis();
        // Football: each club's ESPN roster (its best-known player's photo), never the match picture.
        SportsData.Item it = item("8", now + HOUR, Game.PRE);
        it.game.homeId = "901";
        it.game.awayId = "902";
        ComingUp.Panel p = ComingUpTv.panel(it, row("Northgate Sports 1", ""));
        assertEquals("soccer/eng.1", p.espnLeague);
        assertEquals("901", p.homeTeam);
        assertEquals("902", p.awayTeam);
        assertEquals("", p.homePhoto);
        // A tennis match: each player's own photo, ESPN id and name.
        com.gathin.broadcast.SportBoard b = new com.gathin.broadcast.SportBoard();
        b.a.name = "Ada Server";
        b.a.photoUrl = "http://photos.example/ada.png";
        b.a.athleteId = "77";
        b.b.name = "Bea Volley";
        b.b.athleteId = "78";
        SportsData.Item t = new SportsData.Item();
        t.kind = SportsData.TENNIS;
        t.key = "tennis:1";
        t.board = b;
        t.home = "Server";
        t.away = "Volley";
        t.start = now + HOUR;
        ComingUp.Panel tp = ComingUpTv.panel(t, row("Northgate Sports 2", ""));
        assertEquals("http://photos.example/ada.png", tp.homePhoto);
        assertEquals("Ada Server", tp.homeWho);
        assertEquals("77", tp.homeAthlete);
        assertEquals("Bea Volley", tp.awayWho);
        // The NBA: each team's roster by its code (from its logo).
        SportsData.Item n = new SportsData.Item();
        n.kind = SportsData.NBA;
        n.key = "nba:1";
        n.match = new com.gathin.homefieldtv.sports.MoreSports.Match();
        n.match.homeLogo = "https://a.espncdn.com/i/teamlogos/nba/500/gul.png";
        n.match.awayLogo = "https://a.espncdn.com/i/teamlogos/nba/500/owl.png";
        ComingUp.Panel np = ComingUpTv.panel(n, row("Northgate Sports 3", ""));
        assertEquals("basketball/nba", np.espnLeague);
        assertEquals("gul", np.homeTeam);
        assertEquals("owl", np.awayTeam);
        // A race: its two leading drivers (formula1.com's photo, then ESPN's headshot).
        ComingUp.Panel race = new ComingUp.Panel();
        F1.Standing lead = new F1.Standing(), second = new F1.Standing();
        lead.name = "Lead Driver";
        lead.headshot = "https://a.espncdn.com/i/headshots/rpm/players/full/1.png";
        second.name = "Second Driver";
        ComingUpTv.drivers(race, Arrays.asList(lead, second, new F1.Standing()));
        assertEquals("Lead Driver", race.homeWho);
        assertEquals("Second Driver", race.awayWho);
        assertTrue(race.homeOwn.contains("https://a.espncdn.com/i/headshots/rpm/players/full/1.png"));
        assertEquals(race.homeOwn.get(race.homeOwn.size() - 1), lead.headshot);
    }

    @Test public void theRowAndThePopUpShareTheReminder() {
        long now = System.currentTimeMillis();
        SportsData.Item it = item("8", now + 3 * HOUR, Game.PRE);
        Map<String, List<Matching.Row>> rows = new HashMap<>();
        rows.put(it.key, Collections.singletonList(row("Northgate Sports 2", "")));
        ComingUp.Panel inRow = ComingUpTv.panel(it, rows.get(it.key).get(0));
        ComingUpTv.keep(Collections.singletonList(inRow), rows, now);
        // The pop-up's panel for the same game: another panel, the same reminder.
        ComingUp.Panel inPopUp = ComingUpTv.panel(it, rows.get(it.key).get(0));
        assertFalse(ComingUpTv.isSet(app, inPopUp));
        assertTrue(ComingUpTv.toggle(app, inRow));
        assertTrue(ComingUpTv.isSet(app, inPopUp));
        assertTrue("the hub's own kick-off reminder", KickOffs.has(app, it));
        Reminders.Reminder r = Reminders.list(app, now).get(0);
        assertEquals("its card five minutes before", it.start - ComingUp.LEAD_MS, r.cardAt());
        assertEquals("Northgate Sports 2", r.channel);
        assertTrue("Coming up's card", ComingUpTv.marked(app, r.game));
        ComingUp.Panel card = ComingUpTv.of(r);
        assertEquals("Harbour Town v Riverside", card.title());
        assertEquals("Northgate Sports 2", card.channel);
        // Taken off from the pop-up: gone from the row too.
        assertFalse(ComingUpTv.toggle(app, inPopUp));
        assertFalse(ComingUpTv.isSet(app, inRow));
        assertFalse(ComingUpTv.marked(app, r.game));
    }

    @Test public void aLiveGameHasNoReminder() {
        long now = System.currentTimeMillis();
        ComingUp.Panel p = ComingUpTv.panel(item("9", now - 20 * MIN, Game.LIVE), row("Northgate Sports 1", ""));
        assertTrue(p.live);
        assertFalse(ComingUpTv.isSet(app, p));
    }

    @Test public void comingUpSitsUnderLiveNow() {
        long now = System.currentTimeMillis();
        List<SportsData.Item> l = new ArrayList<>(Arrays.asList(item("1", now, Game.LIVE), item("2", now, Game.LIVE), item("3", now + HOUR, Game.PRE)));
        assertEquals(2, SportsScreen.comingAt(l));
        assertEquals(0, SportsScreen.comingAt(Collections.singletonList(item("3", now + HOUR, Game.PRE))));
        assertEquals(0, SportsScreen.comingAt(new ArrayList<>()));
    }

    // ---- the pop-up's keys ----------------------------------------------------------------------------------------

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void leftRightOkBackAndItsTwentySeconds() {
        long now = System.currentTimeMillis();
        List<ComingUp.Panel> list = new ArrayList<>();
        for (int i = 0; i < 6; i++) list.add(ComingUpTv.panel(item("p" + i, now + (i + 1) * HOUR, Game.PRE), row("Northgate Sports 1", "")));
        ComingUpView v = new ComingUpView(app, ComingUpView.POPUP, true);
        v.setSound(false);
        List<String> pressed = new ArrayList<>();
        v.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return false;
            }

            @Override public void press(ComingUp.Panel p) {
                pressed.add(p.key);
            }

            @Override public void closed() {
            }
        });
        assertFalse("not up: Back is the screen's", v.back());
        assertFalse(v.key(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(v.show(list));
        assertTrue(v.isOut());
        assertTrue(v.key(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(v.key(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(v.key(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(1, v.focus());
        assertTrue(v.ok());
        assertEquals(Collections.singletonList("football:p1"), pressed);
        // Back: away (all together).
        assertTrue(v.back());
        assertTrue(v.closing());
        // Up again: twenty seconds from the last key, then away by itself.
        assertTrue(v.show(list));
        idle(ComingUp.SHOW_MS - 2_000L);
        assertFalse(v.closing());
        v.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        idle(ComingUp.SHOW_MS - 2_000L);
        assertFalse("a key starts its time again", v.closing());
        idle(3_000L);
        assertTrue(v.closing());
        assertFalse("nothing to show: not up", new ComingUpView(app, ComingUpView.POPUP, true).show(new ArrayList<>()));
    }

    @Test public void theChannelIsTheOneSurestToShowTheGameEvenWhenItIsTheOneBeingWatched() {
        Matching.Row listed = row("Sports Two HD", ""), watched = row("Sports One HD", ""), foreign = row("AR: Sports Event 1", "");
        listed.score = 3;
        listed.best = true;
        listed.english = 2;
        watched.score = 7;
        watched.now = true;
        watched.best = false;
        watched.english = 2;
        foreign.score = 9;
        foreign.english = 0;
        List<Matching.Row> rows = new ArrayList<>(java.util.Arrays.asList(listed, foreign, watched));
        assertEquals("the game is in the guide of the channel being watched: that one, not the one only listed",
                "Sports One HD", ComingUpTv.channelFor(rows).name);
        assertNull(ComingUpTv.channelFor(new ArrayList<>()));
    }
}
