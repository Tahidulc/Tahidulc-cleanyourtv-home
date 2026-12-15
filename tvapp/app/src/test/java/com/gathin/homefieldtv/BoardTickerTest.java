package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.BoardColours;
import com.gathin.broadcast.MyTeam;
import com.gathin.broadcast.ScoreTicker;
import com.gathin.broadcast.UpNextCard;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The board's three extras (BoardTicker): the score ticker's items from the games read, another game's goal flashing in
 * it (and not beside the board as well while it carries the game: no pop-up twice), the Up next card once a game from the
 * 85th minute, OK switching to an ON NOW card's channel only while it is up, my team's colours on the board with its
 * words readable, and the celebration only for my team's goals. Made-up clubs and channels.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BoardTickerTest {
    private Context app;
    private FakeHost host;
    private BoardTicker x;
    private FrameLayout layer;

    /** The board as the tests set it: its game, where it is, what is up beside it. */
    static final class FakeHost implements BoardTicker.Host {
        Context c;
        Game game;
        boolean shown = true, busy, over, clear = true;
        int minute = 30;
        boolean ft;
        Rect board = new Rect(96, 54, 640, 112);
        Channel channel;
        List<Game> today = new ArrayList<>();
        View[] around = new View[0];
        int team = -1;

        @Override public Context context() { return c; }
        @Override public Game game() { return game; }
        @Override public boolean boardShown() { return shown; }
        @Override public Rect board() { return board; }
        @Override public int minute() { return minute; }
        @Override public boolean fullTime() { return ft; }
        @Override public boolean busy() { return busy || over; }
        @Override public boolean overPicture() { return over; }
        @Override public boolean clear() { return clear; }
        @Override public Channel channel() { return channel; }
        @Override public List<Game> today() { return today; }
        @Override public View[] around() { return around; }
        @Override public boolean lightMotion() { return false; }
        @Override public int[] look() { return new int[]{0xFF0B1033, 0xFFFFFFFF, 0xFFD5D8E0, 0xFF1F3AA8, 0}; }
        @Override public void teamColour(int c) { team = c; }
    }

    @Before public void setUp() {
        Exec.inline = true;
        ScoreTicker.inline = true;
        app = RuntimeEnvironment.getApplication();
        prefs().edit().clear().commit();
        MyTeam.use(0);
        host = new FakeHost();
        host.c = app;
        x = new BoardTicker(host);
        layer = new FrameLayout(app);
        x.addTo(layer, 0);
        layer.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, 1920, 1080);
    }

    @After public void tearDown() {
        prefs().edit().clear().commit();
        BoardTicker.finder = null;
        MyTeam.use(0);
    }

    /** A second of the board's, and what it handed to the main thread. */
    private void tick(long now) {
        x.tick(now);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    private android.content.SharedPreferences prefs() {
        return app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
    }

    private static ScoreTicker.Item item(String id, String slug, String h, String a, int hs, int as, int state, String detail) {
        return new ScoreTicker.Item(id, slug, h, a, hs, as, state, false, detail);
    }

    private static Game game(String id, String home, String away, int state) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.homeId = id + "h";
        g.awayId = id + "a";
        g.home = home.substring(0, 3).toUpperCase();
        g.away = away.substring(0, 3).toUpperCase();
        g.homeName = home;
        g.awayName = away;
        g.homeFull = home;
        g.awayFull = away;
        g.state = state;
        g.homeColor = "e3263d";
        g.awayColor = "1d4ed8";
        return g;
    }

    // ---- the settings ------------------------------------------------------------------------------------------------------

    @Test public void theTickerIsOffUpNextOnAndNoTeamUntilOneIsChosen() {
        assertFalse(BoardTicker.tickerOn(app));
        assertTrue(BoardTicker.upNextOn(app));
        assertNull(BoardTicker.myTeam(app));
        assertEquals("Off", BoardTicker.teamWords(null));
    }

    @Test public void theMenuHasItsThreeLinesAtTheEnd() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        x.state(m);
        String[] lines = BoardMenu.menuLines(m);
        assertEquals(BoardMenu.LINES, lines.length);
        assertTrue(lines[BoardMenu.M_TICKER], lines[BoardMenu.M_TICKER].startsWith("Score ticker:  ‹  Off"));
        assertTrue(lines[BoardMenu.M_UPNEXT], lines[BoardMenu.M_UPNEXT].startsWith("Up next:  ‹  On"));
        assertTrue(lines[BoardMenu.M_MYTEAM], lines[BoardMenu.M_MYTEAM].startsWith("My team:  ‹  Off"));
        assertTrue(x.step(BoardMenu.M_TICKER, 1));
        assertTrue(BoardTicker.tickerOn(app));
        assertTrue(x.step(BoardMenu.M_UPNEXT, 1));
        assertFalse(BoardTicker.upNextOn(app));
        assertFalse(x.step(BoardMenu.M_LOOK, 1));
    }

    @Test public void myTeamStepsThroughTodaysClubsAndOff() {
        List<Game> today = Arrays.asList(game("1", "Riverside", "Harbourside", Game.LIVE), game("2", "Eastgate City", "Westport", Game.PRE));
        // Off, then the clubs by name: Eastgate City, Harbourside, Riverside, Westport
        String first = BoardTicker.nextTeam("", today, 1);
        assertEquals("Eastgate City", MyTeam.parse(first)[1]);
        assertEquals("Harbourside", MyTeam.parse(BoardTicker.nextTeam(first, today, 1))[1]);
        String last = BoardTicker.nextTeam("", today, -1);
        assertEquals("Westport", MyTeam.parse(last)[1]);
        assertEquals("round to Off", "", BoardTicker.nextTeam(last, today, 1));
        // its ESPN id and kit colour kept with it
        String[] riverside = MyTeam.parse(BoardTicker.nextTeam("", today, 3));
        assertEquals("1h", riverside[0]);
        assertEquals("e3263d", riverside[2]);
        // a club picked on the phone, not playing today, is kept among them
        String mine = MyTeam.words("99", "Lakeview", "00ff00");
        assertEquals("Harbourside", MyTeam.parse(BoardTicker.nextTeam(mine, today, -1))[1]);
        assertEquals("Riverside", MyTeam.parse(BoardTicker.nextTeam(mine, today, 1))[1]);
    }

    // ---- the ticker -----------------------------------------------------------------------------------------------------------

    @Test public void theTickerCarriesOtherGamesFromTheScoresRead() {
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        Game read = game("9", "Northfield", "Millbrook", Game.LIVE);
        read.home = "NOR";
        read.away = "MIL";
        read.homeScore = 1;
        read.detail = "31'";
        read.period = 1;
        ScoreTicker.Item it = BoardTicker.item(read, 0, 3 * 60_000L);
        assertEquals("NOR 1–0 MIL 34'", ScoreTicker.text(it));
        List<ScoreTicker.Item> all = Arrays.asList(it, item("own", "eng.1", "RIV", "HAR", 2, 1, ScoreTicker.LIVE, "88'"),
                item("pre", "eng.1", "EAS", "WES", 0, 0, ScoreTicker.PRE, "20:00"));
        x.took(new ArrayList<>(all), new HashMap<>(), "own");
        List<ScoreTicker.Item> shown = x.ticker.items();
        assertEquals(1, shown.size());
        assertEquals("9", shown.get(0).id);
        assertFalse("the first read is no goal", x.ticker.flashing());
    }

    @Test public void anotherGamesGoalFlashesInItsItem() {
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        Map<String, Game> games = new HashMap<>();
        x.took(new ArrayList<>(Arrays.asList(item("5", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, "70'"))), games, null);
        assertFalse(x.ticker.flashing());
        Game g = game("5", "Eastgate City", "Westport", Game.LIVE);
        g.homeScore = 3;
        g.awayScore = 2;
        g.goals.add(new String[]{"G|5|71'|Halden", "Halden", "71'", "home", "", ""});
        games.put("5", g);
        x.took(new ArrayList<>(Arrays.asList(item("5", "eng.1", "EAS", "WES", 3, 2, ScoreTicker.LIVE, "71'"))), games, null);
        assertTrue(x.ticker.flashing());
        assertEquals("5", x.ticker.flashingId());
        assertEquals("GOAL · EAS 3–2 WES · Halden 71'", ScoreTicker.goalText(x.ticker.items().get(0), "Halden", "71'"));
        // laid out where place() put it: its strip drawn once for its size, not every frame
        layer.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, 1920, 1080);
        assertEquals(View.VISIBLE, x.ticker.getVisibility());
        assertTrue(x.ticker.builds > 0);
    }

    @Test public void aLaunchersGoalForAGameTheTickerCarriesIsNotPoppedUpTwice() {
        // Ticker off: the launcher's alert goes beside the board as before.
        x.ticker.items(new ArrayList<>(Arrays.asList(item("5", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, "70'"))));
        assertFalse(x.otherGoal("5", "5|3–2", "Halden  71'"));
        // On and carrying it: it flashes there instead, its score brought up to the alert's.
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        assertTrue(x.otherGoal("5", "5|3–2", "Halden  71'"));
        assertTrue(x.ticker.flashing());
        assertEquals("EAS 3–2 WES 70'", ScoreTicker.text(x.ticker.items().get(0)));
        // A game it does not carry: beside the board as before.
        assertFalse(x.otherGoal("77", "77|1–0", "Someone 5'"));
        // The scores read a moment later, still without the goal, don't take it back (or flash it again).
        x.took(new ArrayList<>(Arrays.asList(item("5", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, "71'"))), new HashMap<>(), null);
        assertEquals(3, x.ticker.items().get(0).hs);
    }

    @Test public void theAlertsWordsAreRead() {
        assertArrayEquals2(new String[]{"Halden", "71'"}, BoardTicker.alertGoal("Halden  71'"));
        assertArrayEquals2(new String[]{"Okafor", "90'+3'"}, BoardTicker.alertGoal("Okafor 90' + 3'"));
        assertArrayEquals2(new String[]{"Own goal", ""}, BoardTicker.alertGoal("Own goal"));
        int[] s = BoardTicker.alertScore("401|2–1");
        assertEquals(2, s[0]);
        assertEquals(1, s[1]);
        assertNull(BoardTicker.alertScore("401"));
    }

    private static void assertArrayEquals2(String[] want, String[] got) {
        assertEquals(Arrays.toString(want), Arrays.toString(got));
    }

    @Test public void theTickerNeverSitsOverWhatIsBesideTheBoard() {
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        host.board.set(1280, 960, 1824, 1026);
        x.took(new ArrayList<>(Arrays.asList(item("5", "eng.1", "EAS", "WES", 2, 2, ScoreTicker.LIVE, "70'"))), new HashMap<>(), null);
        layer.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, 1920, 1080);
        x.layout();
        assertEquals(View.VISIBLE, x.ticker.getVisibility());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) x.ticker.getLayoutParams();
        Rect at = new Rect(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
        assertFalse("beside the board, not under it", Rect.intersects(at, host.board));
        // a pop-up over the picture: away
        host.over = true;
        x.layout();
        assertEquals(View.GONE, x.ticker.getVisibility());
        host.over = false;
        // an alert out beside the board where the ticker would be: away
        View alert = new View(app);
        layer.addView(alert, new FrameLayout.LayoutParams(400, 60));
        ((FrameLayout.LayoutParams) alert.getLayoutParams()).leftMargin = at.left + 10;
        ((FrameLayout.LayoutParams) alert.getLayoutParams()).topMargin = at.top;
        layer.layout(0, 0, 1920, 1080);
        host.around = new View[]{alert};
        x.layout();
        assertEquals(View.GONE, x.ticker.getVisibility());
    }

    // ---- up next ----------------------------------------------------------------------------------------------------------------

    private Channel channel(String key, String name, int number) {
        return new Channel(key, name, "", "", "http://example.invalid/" + key, "", "", "", number);
    }

    @Test public void upNextComesOnceAGameFromThe85thMinuteAndOkSwitchesOnlyWhileItIsUp() {
        Channel other = channelOrNull();
        UpNextCard.Data d = new UpNextCard.Data();
        d.onNow = true;
        d.home = "Eastgate City";
        d.away = "Westport";
        d.channel = "channel 7";
        BoardTicker.finder = g -> new Object[]{d, other};
        List<Channel> tuned = new ArrayList<>();
        x.tuner = tuned::add;
        host.game = game("1", "Riverside", "Harbourside", Game.LIVE);
        host.minute = 80;
        tick(1_000L);
        assertFalse("not before the 85th minute", x.cardUp());
        assertFalse("OK is the board's", x.ok());
        host.minute = 86;
        tick(2_000L);   // found
        tick(3_000L);   // up
        assertTrue(x.cardUp());
        assertEquals(View.VISIBLE, x.upNext.getVisibility());
        // beside the board, never over it
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) x.upNext.getLayoutParams();
        assertFalse(Rect.intersects(new Rect(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height), host.board));
        assertTrue(x.ok());
        assertEquals(1, tuned.size());
        assertFalse("gone with the switch", x.cardUp());
        assertFalse(x.ok());
        // once a game: not again this game
        tick(4_000L);
        tick(5_000L);
        assertFalse(x.cardUp());
        // a new game: it may come again
        host.game = game("2", "Northfield", "Millbrook", Game.LIVE);
        tick(6_000L);
        tick(7_000L);
        assertTrue(x.cardUp());
        // away after its time
        tick(7_000L + UpNextCard.UP_MS + 1);
        assertFalse(x.cardUp());
        assertEquals(1, tuned.size());
    }

    private Channel channelOrNull() {
        try {
            return channel("c7", "Seven", 7);
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Test public void upNextOnThisChannelIsNotSwitchedToAndGivesWayToAnAlert() {
        UpNextCard.Data d = new UpNextCard.Data();
        d.home = "Eastgate City";
        d.away = "Westport";
        d.time = "20:00";
        d.channel = "on this channel";
        BoardTicker.finder = g -> new Object[]{d, null};
        List<Channel> tuned = new ArrayList<>();
        x.tuner = tuned::add;
        host.game = game("1", "Riverside", "Harbourside", Game.POST);
        host.minute = -1;
        host.ft = true;
        host.busy = true;
        tick(1_000L);
        tick(2_000L);
        assertFalse("waits while something is beside the board", x.cardUp());
        host.busy = false;
        tick(3_000L);
        assertTrue(x.cardUp());
        assertFalse("UP NEXT: OK is the board's", x.ok());
        assertTrue(tuned.isEmpty());
        host.busy = true;
        tick(4_000L);
        assertFalse("an alert comes: it goes", x.cardUp());
    }

    @Test public void upNextSwitchedOffShowsNothing() {
        prefs().edit().putBoolean(UpNextCard.KEY, false).commit();
        BoardTicker.finder = g -> new Object[]{new UpNextCard.Data(), null};
        host.game = game("1", "Riverside", "Harbourside", Game.LIVE);
        host.minute = 88;
        tick(1_000L);
        tick(2_000L);
        assertFalse(x.cardUp());
    }

    @Test public void theCardIsPlacedBesideTheBoardWithRoom() {
        Rect left = BoardTicker.cardPlace(new Rect(96, 54, 640, 230), 600, 176, 1920, 1080);
        assertTrue(left.left > 640);
        Rect right = BoardTicker.cardPlace(new Rect(1480, 850, 1824, 1026), 600, 176, 1920, 1080);
        assertTrue(right.right < 1480);
        assertEquals(850, right.top);
    }

    // ---- my team ------------------------------------------------------------------------------------------------------

    @Test public void myTeamsColoursAreOnTheBoardWhenItPlaysWithItsWordsReadable() {
        Game g = game("1", "Riverside", "Harbourside", Game.LIVE);
        g.awayColor = "ffd400";   // a yellow kit: deepened until white words read on it
        host.game = g;
        tick(1_000L);
        assertEquals("none chosen: the look's own", 0, host.team);
        prefs().edit().putString(MyTeam.KEY, MyTeam.words(g.awayId, "Harbourside", "ffd400")).commit();
        tick(2_000L);
        assertEquals(2, x.mySide());
        assertNotEquals(0, host.team);
        assertEquals(host.team, MyTeam.colour());
        assertTrue(BoardColours.contrast(BoardColours.WHITE, host.team) >= MyTeam.LEAST);
        assertTrue(x.mark.tagShown());
        // another game, not my team's: back to the look's own
        host.game = game("2", "Northfield", "Millbrook", Game.LIVE);
        tick(3_000L);
        assertEquals(0, host.team);
        assertEquals(0, MyTeam.colour());
        assertFalse(x.mark.tagShown());
    }

    @Test public void theCelebrationIsOnlyForMyTeamsGoals() {
        Game g = game("1", "Riverside", "Harbourside", Game.LIVE);
        host.game = g;
        prefs().edit().putString(MyTeam.KEY, MyTeam.words(g.homeId, "Riverside", "")).commit();
        tick(1_000L);
        assertFalse("the other side's goal", x.goal(2));
        assertEquals(0, x.mark.celebrations);
        assertTrue(x.goal(1));
        assertEquals(1, x.mark.celebrations);
        assertTrue(x.mark.celebrating());
        // covered: none
        host.clear = false;
        assertFalse(x.goal(1));
    }

    @Test public void theBoardsLookTakesMyTeamsColourWithItsWordsReadable() {
        BoardBug bug = new BoardBug(app);
        bug.style(BoardBug.Style.CLASSIC);
        int ground = bug.stripLook().ground;
        int team = MyTeam.boardColour(0xFFFFD400, 0);
        MyTeam.use(team);
        bug.teamColour(team);
        BoardBug.StripLook l = bug.stripLook();
        assertNotEquals(ground, l.ground);
        assertTrue(BoardColours.contrast(l.ink, BoardColours.opaque(l.ground)) >= 4.5);
        bug.teamColour(0);
        MyTeam.use(0);
        assertEquals(ground, bug.stripLook().ground);
    }
}
