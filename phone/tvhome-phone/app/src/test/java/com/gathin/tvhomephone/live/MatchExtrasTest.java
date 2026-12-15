package com.gathin.tvhomephone.live;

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
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The player's board's three extras (MatchExtras), as Homefield TV's: the score ticker's items from the games read and
 * another game's goal flashing there (its alert not dropped beside the board as well), Up next tapped to the channel of
 * an ON NOW card only while it is up, my team's colours and the clubs offered for it, the celebration for its goals only.
 * Made-up clubs and channels.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MatchExtrasTest {
    private Context app;
    private Fake host;
    private MatchExtras x;

    static final class Fake implements MatchExtras.Host {
        Game game;
        boolean shown = true, busy, over;
        int[] board = {40, 30, 300, 60};
        float[] picture = {0, 0, 1280, 720};
        int minute = 30, team = -1;
        boolean ft;
        Channel channel;
        List<Channel> played = new ArrayList<>();

        @Override public Game game() { return game; }
        @Override public boolean boardShown() { return shown; }
        @Override public int[] board() { return board; }
        @Override public float[] picture() { return picture; }
        @Override public int minute() { return minute; }
        @Override public boolean fullTime() { return ft; }
        @Override public boolean busy() { return busy || over; }
        @Override public boolean overPicture() { return over; }
        @Override public View[] around() { return new View[0]; }
        @Override public Channel channel() { return channel; }
        @Override public void play(Channel ch) { played.add(ch); }
        @Override public int[] look() { return new int[]{0xFF0B1033, 0xFFFFFFFF, 0xFFD5D8E0, 0xFF1F3AA8, 0}; }
        @Override public void teamColour(int c) { team = c; }
    }

    @Before public void setUp() {
        ScoreTicker.inline = true;
        app = RuntimeEnvironment.getApplication();
        prefs().edit().clear().commit();
        MyTeam.use(0);
        host = new Fake();
        x = new MatchExtras(app, host);
        FrameLayout root = new FrameLayout(app);
        x.addTo(root, 0);
        root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1280, 720);
    }

    @After public void tearDown() {
        prefs().edit().clear().commit();
        MyTeam.use(0);
    }

    private android.content.SharedPreferences prefs() {
        return app.getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    private static Game game(String id, String home, String away, int state, int hs, int as) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.homeId = id + "h";
        g.awayId = id + "a";
        g.home = home.substring(0, 3).toUpperCase();
        g.away = away.substring(0, 3).toUpperCase();
        g.homeName = home;
        g.awayName = away;
        g.state = state;
        g.homeScore = hs;
        g.awayScore = as;
        g.detail = state == Game.LIVE ? "70'" : "";
        g.homeColor = "e3263d";
        g.awayColor = "1d4ed8";
        return g;
    }

    @Test public void theDefaults() {
        assertFalse(MatchExtras.tickerOn(app));
        assertTrue(MatchExtras.upNextOn(app));
        assertNull(MatchExtras.myTeam(app));
    }

    @Test public void theTickerCarriesOtherGamesAndFlashesTheirGoals() {
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        Game eas = game("5", "Eastgate City", "Westport", Game.LIVE, 2, 2), own = game("1", "Riverside", "Harbourside", Game.LIVE, 1, 0);
        x.took(Arrays.asList(eas, own), "1");
        assertEquals(1, x.ticker.items().size());
        assertEquals("EAS 2–2 WES 70'", ScoreTicker.text(x.ticker.items().get(0)));
        assertFalse(x.ticker.flashing());
        Game scored = game("5", "Eastgate City", "Westport", Game.LIVE, 3, 2);
        scored.goals.add(new String[]{"G|5|71'|Halden", "Halden", "71'", "home", "", ""});
        x.took(Arrays.asList(scored, own), "1");
        assertTrue(x.ticker.flashing());
        assertEquals("5", x.ticker.flashingId());
    }

    @Test public void anotherGamesGoalAlertIsTakenByTheTickerOnlyWhenItCarriesIt() {
        Game eas = game("5", "Eastgate City", "Westport", Game.LIVE, 3, 2);
        eas.goals.add(new String[]{"G|5|71'|Halden", "Halden", "71'", "home", "", ""});
        Events.Alert a = new Events.Alert("goal", "G|5|71'|Halden", "GOAL", "Halden 71'", eas);
        // ticker off: dropped beside the board as before
        x.ticker.items(new ArrayList<>(Arrays.asList(MatchExtras.item(game("5", "Eastgate City", "Westport", Game.LIVE, 2, 2)))));
        assertFalse(x.otherGoal(a));
        prefs().edit().putBoolean(ScoreTicker.KEY, true).commit();
        assertTrue(x.otherGoal(a));
        assertTrue(x.ticker.flashing());
        assertEquals(3, x.ticker.items().get(0).hs);
        Events.Alert elsewhere = new Events.Alert("goal", "G|9|5'|X", "GOAL", "X 5'", game("9", "Northfield", "Millbrook", Game.LIVE, 1, 0));
        assertFalse(x.otherGoal(elsewhere));
    }

    @Test public void theClubsOfferedForMyTeam() {
        List<String[]> starred = new ArrayList<>();
        starred.add(new String[]{"361", "Riverside", ""});
        List<String[]> got = MatchExtras.teamChoices(starred, Arrays.asList(game("5", "Eastgate City", "Westport", Game.PRE, 0, 0)), "");
        assertEquals("Off", got.get(0)[1]);
        assertEquals("Riverside", got.get(1)[1]);
        assertEquals("Eastgate City", got.get(2)[1]);
        assertEquals("Westport", got.get(3)[1]);
        assertEquals("1d4ed8", MyTeam.parse(got.get(3)[0])[2]);
        // one picked elsewhere, not among them: kept
        List<String[]> kept = MatchExtras.teamChoices(starred, new ArrayList<>(), MyTeam.words("77", "Lakeview", ""));
        assertEquals("Lakeview", kept.get(kept.size() - 1)[1]);
    }

    @Test public void myTeamsColoursAndItsCelebration() {
        Game g = game("1", "Riverside", "Harbourside", Game.LIVE, 0, 0);
        g.homeColor = "ffd400";
        host.game = g;
        x.tick(1_000L);
        assertEquals(0, host.team);
        prefs().edit().putString(MyTeam.KEY, MyTeam.words(g.homeId, "Riverside", "")).commit();
        x.tick(2_000L);
        assertEquals(1, x.mySide());
        assertNotEquals(0, host.team);
        assertTrue(BoardColours.contrast(BoardColours.WHITE, host.team) >= MyTeam.LEAST);
        assertTrue(x.mark.tagShown());
        assertFalse("the player not playing: none", x.goal(1));
        x.start();
        assertFalse(x.goal(2));
        assertEquals(0, x.mark.celebrations);
        assertTrue(x.goal(1));
        assertEquals(1, x.mark.celebrations);
        x.stop();
    }

    @Test public void anOnNowCardIsTappedToItsChannelOnlyWhileItIsUp() {
        Channel seven = new Channel("c7", "Seven", "", "", "http://example.invalid/7", "", "", "", 7);
        UpNextCard.Data d = new UpNextCard.Data();
        d.onNow = true;
        d.home = "Eastgate City";
        d.away = "Westport";
        d.channel = "channel 7";
        assertFalse("nothing up", x.tapped());
        x.show(d, seven, 1_000L);
        assertTrue(x.cardUp());
        assertTrue(x.upNext.isClickable());
        Rect at = new Rect(x.upNext.getLeft(), x.upNext.getTop(), x.upNext.getRight(), x.upNext.getBottom());
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) x.upNext.getLayoutParams();
        assertFalse("beside the board", new Rect(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height)
                .intersect(new Rect(40, 30, 340, 90)));
        assertTrue(x.tapped());
        assertEquals(Arrays.asList(seven), host.played);
        assertFalse(x.cardUp());
        assertFalse(x.tapped());
        assertEquals(1, host.played.size());
        assertTrue(at.width() >= 0);
    }

    @Test public void upNextPicksTheSoonestGameAfterTheBoardsAndFollowedGamesLive() {
        long now = 1_000_000_000L;
        Game later = game("l", "Aaa", "Bbb", Game.PRE, 0, 0), sooner = game("s", "Ccc", "Ddd", Game.PRE, 0, 0);
        later.kickoff = now + 2 * 3_600_000L;
        sooner.kickoff = now + 20 * 60_000L;
        assertEquals("s", MatchExtras.upcoming(Arrays.asList(later, sooner), "board", now, UpNextCard.NEXT_WITHIN_MS).get(0).id);
        Game live = game("v", "Eee", "Fff", Game.LIVE, 0, 0);
        assertEquals(1, MatchExtras.followedLive(Arrays.asList(live, later), Arrays.asList("vh"), "board").size());
        assertTrue(MatchExtras.followedLive(Arrays.asList(live), Arrays.asList("zz"), "board").isEmpty());
    }

    @Test public void theCardsPlaceIsInsideThePictureBesideTheBoard() {
        Rect r = MatchExtras.cardPlace(new Rect(40, 30, 340, 90), 400, 110, new float[]{0, 0, 1280, 720});
        assertTrue(r.left > 340);
        assertTrue(r.right <= 1280);
    }
}
