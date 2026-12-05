package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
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
 * Kick-off reminders (the family: "a reminder like when a programme is about to start, but when the match starts"):
 * set and taken off from Sports' Today (OK held, as in the guide) and from a game's page (Remind me); the card due at the
 * kick-off itself; Watch's channel looked for again first, then the one kept, then the game's page; lists kept before
 * games had reminders still read back; a game put back moves its card. Invented clubs and channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class KickOffRemindersTest {
    private static final long MIN = 60_000L, NOW = 1_800_000_000_000L;
    private ActivityController<TvActivity> controller;
    private TvActivity a;
    private Context app;

    @Before public void before() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        Reminders.reset();
        controller = Robolectric.buildActivity(TvActivity.class).setup();
        a = controller.get();
        idle();
        // The over-apps question asked already (it is the guide's, tested with it).
        ReminderCard.asked(app);
    }

    @After public void after() {
        for (Reminders.Reminder r : Reminders.list(app, 0L)) Reminders.drop(app, r.id());
        Reminders.reset();
        if (controller != null) controller.pause().stop().destroy();
        Exec.inline = false;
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

    /** OK held, as the remote sends it: down, a repeat past 600 ms, up. */
    private void holdOk() {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 700, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1));
        a.dispatchKeyEvent(new KeyEvent(t, t + 720, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0));
        idle();
    }

    /** A Premier League game later today, not started. */
    private static SportsData.Item game(long kickoff) {
        Game g = new Game();
        g.id = "990001";
        g.slug = "eng.1";
        g.leagueName = "Premier League";
        g.homeId = "30";
        g.awayId = "31";
        g.home = g.homeName = "Harbour Town";
        g.away = g.awayName = "Riverside";
        g.kickoff = kickoff;
        g.state = Game.PRE;
        SportsData.Item it = SportsData.item(g);
        it.comp = "Premier League";
        return it;
    }

    private static Channel channel(String key, String name) {
        return new Channel(key, name, "UK| Sports", "", "http://provider.invalid/" + key + ".ts", "", null, null, 0);
    }

    private static Matching.Row row(Channel ch, boolean best) {
        Matching.Row r = new Matching.Row();
        r.ch = ch;
        r.name = ch.name;
        r.best = best;
        return r;
    }

    private Reminders.Reminder only() {
        List<Reminders.Reminder> l = Reminders.list(app, System.currentTimeMillis());
        assertEquals(1, l.size());
        return l.get(0);
    }

    @Test public void setAndTakenOffFromTodayAndFromTheGamesPage() {
        long kickoff = System.currentTimeMillis() + 120 * MIN;
        SportsData.Item it = game(kickoff);
        SportsScreen hub = new SportsScreen(a);
        a.push(hub);
        idle();
        Map<String, List<Matching.Row>> rows = new HashMap<>();
        rows.put(it.key, Arrays.asList(row(channel("t:main", "Northgate Sports Main"), true)));
        hub.preview(Collections.singletonList(it), rows);
        // OK held on its row: set, with the best channel found then; the card at the kick-off itself.
        holdOk();
        assertSame(hub, a.top());
        assertTrue(Reminders.hasGame(app, it.key));
        Reminders.Reminder r = only();
        assertTrue(r.isGame());
        assertEquals("Harbour Town v Riverside", r.title);
        assertEquals("Premier League", r.comp);
        assertEquals("t:main", r.key);
        assertEquals("Northgate Sports Main", r.channel);
        assertEquals(kickoff, r.start);
        assertEquals(kickoff, r.cardAt());
        // A game's reminder is never a programme's bell in the guide.
        assertFalse(Reminders.has(app, "t:main", kickoff));
        // Held again: taken off.
        holdOk();
        assertFalse(Reminders.hasGame(app, it.key));
        // A plain OK still opens its page, where Remind me is first along the foot.
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(a.top() instanceof GameScreen);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(Reminders.hasGame(app, it.key));
        assertEquals(kickoff, only().start);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(Reminders.hasGame(app, it.key));
    }

    @Test public void aGameUnderWayOrOverTakesNone() {
        long now = System.currentTimeMillis();
        SportsData.Item it = game(now - 10 * MIN);
        it.live = true;
        assertFalse(KickOffs.upcoming(it, now));
        SportsData.Item later = game(now + 10 * MIN);
        assertTrue(KickOffs.upcoming(later, now));
        later.over = true;
        assertFalse(KickOffs.upcoming(later, now));
    }

    @Test public void theCardIsDueAtTheKickOffNotAMinuteBefore() {
        SportsData.Item it = game(NOW + 30 * MIN);
        Reminders.Reminder r = KickOffs.of(it, null);
        List<Reminders.Reminder> list = Collections.singletonList(r);
        assertTrue(Reminders.due(list, NOW + 29 * MIN).isEmpty());
        assertTrue(Reminders.due(list, NOW + 30 * MIN - 1).isEmpty());
        assertEquals(1, Reminders.due(list, NOW + 30 * MIN).size());
        assertEquals(1, Reminders.due(list, NOW + 32 * MIN).size());
        assertTrue(Reminders.due(list, NOW + 34 * MIN).isEmpty());
        // Its kick-off looked at again three minutes before, then the card at the kick-off.
        assertEquals(NOW + 27 * MIN, Reminders.nextCard(list, NOW));
        assertEquals(1, Reminders.toCheck(list, NOW + 27 * MIN).size());
        Reminders.Reminder looked = r.checkedAt(r.start);
        assertTrue(looked.checked);
        assertEquals(NOW + 30 * MIN, Reminders.nextCard(Collections.singletonList(looked), NOW + 27 * MIN));
        // Its words.
        assertEquals("Kick-off now  ·  Premier League", KickOffs.sub(r, NOW + 30 * MIN));
        assertEquals("Kick-off", KickOffs.pill(SportsData.FOOTBALL));
        assertEquals("Starting now", KickOffs.startWords(SportsData.TENNIS, NOW, NOW));
        assertEquals("Tip-off now", KickOffs.startWords(SportsData.NBA, NOW, NOW));
        assertEquals("Your reminder: Harbour Town v Riverside is kicking off now on Northgate Sports Main",
                KickOffs.message(r.title, "Northgate Sports Main", SportsData.FOOTBALL, NOW, NOW));
    }

    @Test public void aGamePutBackMovesItsCard() {
        long set = NOW + 30 * MIN;
        Reminders.Reminder r = KickOffs.of(game(set), null);
        // Put back a quarter of an hour: the card moves, and is looked at again before the new kick-off.
        long later = KickOffs.moved(set, set + 15 * MIN, NOW + 27 * MIN);
        assertEquals(set + 15 * MIN, later);
        Reminders.Reminder moved = r.checkedAt(later);
        assertEquals(set + 15 * MIN, moved.cardAt());
        assertFalse(moved.checked);
        assertEquals(r.id(), moved.id());
        // ESPN silent, or a kick-off far off (another game): as set.
        assertEquals(set, KickOffs.moved(set, -1L, NOW));
        assertEquals(set, KickOffs.moved(set, set + 20 * 3_600_000L, NOW));
        // Begun already by ESPN's account: the card at once.
        assertEquals(NOW + 28 * MIN, KickOffs.moved(set, NOW + 20 * MIN, NOW + 28 * MIN));
    }

    @Test public void watchPrefersAChannelFoundNowThenTheOneKeptThenTheGamesPage() {
        Channel fresh = channel("t:fresh", "Lakeside Sport 2"), stored = channel("t:kept", "Northgate Sports Main");
        // Found now: that one, the best of them.
        assertSame(fresh, KickOffs.pick(Arrays.asList(row(channel("t:other", "Other"), false), row(fresh, true)), stored));
        // Found none now: the one kept when it was set.
        assertSame(stored, KickOffs.pick(new ArrayList<>(), stored));
        assertSame(stored, KickOffs.pick(null, stored));
        // Neither: none, and Watch opens the game's page.
        assertNull(KickOffs.pick(new ArrayList<>(), null));
        Reminders.Reminder r = KickOffs.of(game(System.currentTimeMillis() - MIN), null);
        assertEquals("", r.key);
        assertNull(KickOffs.channelFor(a, r));
        KickOffs.watch(a, r);
        idle();
        assertTrue(a.top() instanceof GameScreen);
        // The game's page rebuilt from the reminder: the same game.
        SportsData.Item back = KickOffs.item(r);
        assertEquals("football:990001", back.key);
        assertEquals("Harbour Town", back.home);
        assertEquals("Riverside", back.away);
    }

    @Test public void gamesAndProgrammesKeptTogetherAndOldListsStillRead() {
        // A list kept before games had reminders: read back as it was.
        String old = "[{\"key\":\"x:7\",\"channel\":\"Harbour TV\",\"logo\":\"\",\"title\":\"The Long Tide\",\"start\":"
                + (NOW + 60 * MIN) + ",\"end\":" + (NOW + 120 * MIN) + "}]";
        List<Reminders.Reminder> read = Reminders.parse(old);
        assertEquals(1, read.size());
        assertFalse(read.get(0).isGame());
        assertEquals("x:7@" + (NOW + 60 * MIN), read.get(0).id());
        assertEquals(NOW + 59 * MIN, read.get(0).cardAt());
        // A game's beside it, with no channel known: kept and read back with everything.
        List<Reminders.Reminder> both = new ArrayList<>(read);
        both.add(KickOffs.of(game(NOW + 30 * MIN), null));
        List<Reminders.Reminder> back = Reminders.parse(Reminders.join(both));
        assertEquals(2, back.size());
        Reminders.Reminder g = back.get(0);
        assertTrue(g.isGame());
        assertEquals("football:990001", g.game);
        assertEquals(SportsData.FOOTBALL, g.sport);
        assertEquals("Premier League", g.comp);
        assertEquals("eng.1", KickOffs.game(g).slug);
        assertEquals("The Long Tide", back.get(1).title);
        // In the same store: both listed, each taken off on its own (as the reminders' lists cancel them).
        Reminders.add(app, back.get(0));
        Reminders.add(app, back.get(1));
        assertEquals(2, Reminders.list(app, NOW).size());
        assertTrue(ReminderSettings.cancel(a, g.id()));
        assertFalse(Reminders.hasGame(app, "football:990001"));
        assertEquals(1, Reminders.list(app, NOW).size());
        assertTrue(Reminders.has(app, "x:7", NOW + 60 * MIN));
    }
}
