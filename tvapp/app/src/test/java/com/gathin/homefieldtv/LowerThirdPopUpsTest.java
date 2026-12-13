package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;

import com.gathin.broadcast.BoardAlert;
import com.gathin.broadcast.LowerThird;
import com.gathin.broadcast.PopUps;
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
import java.util.Collections;
import java.util.List;

/**
 * Homefield TV's notifications popping up on screen as the broadcast lower third (LowerThird): every kind the board says,
 * in every look, drawn whole for the screen before it comes, about 600 px wide at 1080p where the family put it, never
 * over the board; the line-ups keeping their own bar; out of the board as before unless Pop up on screen is set; one at a
 * time, the rest waiting their turn; the board up all the while and after. Made-up clubs (Whitebrook v Riverside).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class LowerThirdPopUpsTest {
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
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "lowerthird-1";
        g.slug = "made.up";
        g.league = "Northern Shield";
        g.leagueName = "Northern Shield";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        g.goals.add(new String[]{"G|lowerthird-1|23'|J. Smith", "J. Smith", "23'", "home", "pen", "11"});
        return g;
    }

    private BoardLayer layer(BoardBug.Style st, boolean top) {
        BoardPrefs.setStyle(app, st);
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        if (!top) p.by = 1f - 0.045f - p.bh;
        BoardPrefs.setPlace(app, "preview", p);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        l.bug.style(st);
        l.madeUpPictures(ScreenPopUpsTest.crest(0xFF1B458F, 0xFFF2C230), ScreenPopUpsTest.crest(0xFFC8102E, 0xFF1A1A1A), ScreenPopUpsTest.icon());
        out(l, null);
        return l;
    }

    private void out(BoardLayer l, BoardDrop.Drop d) {
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
    }

    /** Every kind the board says, as it builds them, and a VAR check and decision. */
    private static List<BoardDrop.Drop> kinds(BoardLayer l) {
        List<BoardDrop.Drop> out = new ArrayList<>();
        out.add(l.goalDrop(1, "J. Smith", "23'"));
        out.add(l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "", "21"}));
        out.add(l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"61'", "Red Card", "Eli Brandt", "away", "k2", "", "22"}));
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "J. Smith", "11", "T. Reyes", "12"});
        group.add(new String[]{"sub", "63", "home", "A. Long", "13", "B. Short", "14"});
        out.add(l.subsDrop(group));
        out.add(l.momentDrop("KICK-OFF", null));
        out.add(l.momentDrop("HALF TIME", "1–0"));
        out.add(l.momentDrop("FULL TIME", "2–1"));
        out.add(l.addedDrop(4));
        VarExplained.Seen check = new VarExplained.Seen();
        check.key = "v1";
        check.about = new String[]{"penalty", "Eli Brandt", "Riverside"};
        BoardDrop.Drop c = l.varDrop(check);
        if (c != null) out.add(c);
        return out;
    }

    private static BoardDrop.Drop lineups() {
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.chip = "LINE-UPS";
        d.lineups = true;
        d.colour = BoardDrop.PLAIN;
        d.line = "Whitebrook 4-3-3: Okoro, Lindqvist, Batista, Moreau, Haddad, Kowal, Ferreira, Nakamura, Adeyemi, Castell, Brennan";
        d.line2 = "Riverside 4-4-2: Sato, Varga, Diallo, Ruiz, Novak, Mensah, Petit, Rossi, Silva, Weber, Young";
        return d;
    }

    private static Bitmap draw(View v) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    private static int opaque(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 3) for (int x = 0; x < b.getWidth(); x += 3) if ((b.getPixel(x, y) >>> 24) > 0xC0) n++;
        return n;
    }

    @Test public void everyKindInEveryLookPopsUpAsTheLowerThirdWhereTheFamilyPutIt() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        for (BoardBug.Style st : BoardBug.Style.values()) {
            BoardLayer l = layer(st, true);
            LowerThird.Skin skin = l.bug.lowerThirdSkin();
            assertNotNull(st.name(), skin);
            for (BoardDrop.Drop d : kinds(l)) {
                String what = st + " " + d.chip;
                out(l, d);
                LowerThird.Frames f = l.drop.lowerThirdNow();
                assertNotNull(what, f);
                assertSame(what, d, l.drop.showing());
                // about 900 px of bar at 1080p, its frames drawn for this screen before it came, its view their size
                Rect pop = l.popAt(), board = l.boardBox();
                assertEquals(what, f.width, pop.width());
                assertEquals(what, f.height, pop.height());
                assertEquals(what, Math.round((LowerThird.NW + 2 * LowerThird.PAD_X) * LowerThird.scale(SW, SH)), pop.width());
                assertFalse(what, Rect.intersects(pop, board));
                // the lower-third centre: centred, in the bottom third, inside the safe area
                assertTrue(what + " " + pop, Math.abs(pop.centerX() - SW / 2) <= 1 && pop.top > SH * 2 / 3);
                assertTrue(what + " " + pop, pop.bottom <= SH - Math.round(SH * PopUps.SAFE));
                assertTrue(what + ": drawn", opaque(draw(l.drop)) > 400);
            }
        }
    }

    @Test public void theLineUpsKeepTheirOwnBarAndOutOfTheBoardStaysAsItWas() {
        BoardLayer l = layer(BoardBug.Style.BROADCAST_BAR, true);
        // Pop out of the board (the default): no lower third, the strip beside the board as always
        out(l, l.goalDrop(1, "J. Smith", "23'"));
        assertFalse(l.drop.detached());
        assertNull(l.drop.lowerThirdNow());
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        out(l, lineups());
        assertTrue(l.drop.detached());
        assertNull("the line-ups: their own smaller bar", l.drop.lowerThirdNow());
        assertFalse(BoardDrop.lowerThird(lineups()));
        out(l, l.goalDrop(1, "J. Smith", "23'"));
        assertNotNull(l.drop.lowerThirdNow());
    }

    @Test public void theBoardsGoalReadsAsTheLowerThirdHasIt() {
        BoardLayer l = layer(BoardBug.Style.TILES_V2, true);
        BoardDrop.Drop d = l.goalDrop(1, "J. Smith", "23'");
        d.mark = "pen";
        d.assist = "Theo Reyes";
        LowerThird.Alert a = BoardLayer.alertOf(d, ScreenPopUpsTest.eleven("Whit"), ScreenPopUpsTest.eleven("Riv"));
        assertEquals(LowerThird.GOAL, LowerThird.kindOf(a));
        LowerThird.Note n = LowerThird.note(a, null);
        assertEquals("23'", n.minute);
        assertEquals("Smith", n.page(0).who.last);
        assertEquals("Penalty", n.page(0).note);
        assertEquals("Reyes", n.page(0).second.last);
        String[] row = BoardLayer.goalRow(game().goals, 1, "J. Smith");
        assertNotNull(row);
        assertEquals("pen", row[4]);
        assertNull(BoardLayer.goalRow(game().goals, 2, "J. Smith"));
        // a substitution's players by their whole names, both pages
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "J. Smith", "11", "T. Reyes", "12"});
        group.add(new String[]{"sub", "63", "home", "A. Long", "13", "B. Short", "14"});
        LowerThird.Note subs = LowerThird.note(BoardLayer.alertOf(l.subsDrop(group), null, null), null);
        assertEquals(LowerThird.SUB, subs.kind);
        assertEquals(2, subs.pages.size());
    }

    @Test public void oneAtATimeTheRestWaitingAndTheBoardUpAllTheWhileAndAfter() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardLayer l = layer(BoardBug.Style.SKY_STACK, true);
        tv.get().setContentView(l);
        idle(100);
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "J. Smith", "11", "T. Reyes", "12"});
        group.add(new String[]{"sub", "63", "home", "A. Long", "13", "B. Short", "14"});
        BoardDrop.Drop a = l.goalDrop(1, "J. Smith", "23'"), b = l.subsDrop(group),
                c = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "", "21"});
        for (BoardDrop.Drop d : new BoardDrop.Drop[]{a, b, c}) {
            d.checked = true;
            l.drop(d);
        }
        assertSame(a, l.drop.showing());
        assertNotNull(l.drop.lowerThirdNow());
        assertEquals(2, l.queued().size());
        // one page: in, about six seconds, then out; the board up beside it all the while
        long held = l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS);
        assertEquals(PopUps.IN_MS + PopUps.HOLD_MS, held);
        for (long t = 0; t < held - 200; t += 200) {
            assertSame("still up at " + t, a, l.drop.showing());
            assertEquals("the board up at " + t, View.VISIBLE, l.bug.getVisibility());
            idle(200);
        }
        idle(PopUps.OUT_MS + 600);
        // the two substitutions: a page each, held for both
        assertSame(b, l.drop.showing());
        assertEquals(2, l.drop.lowerThirdNow().pageCount());
        long both = l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS);
        assertEquals(LowerThird.showFor(2) - LowerThird.OUT_MS, both);
        idle(both + PopUps.OUT_MS + 600);
        assertSame(c, l.drop.showing());
        assertTrue(l.queued().isEmpty());
        idle(l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS) + PopUps.OUT_MS + 600);
        // all said: nothing up, nothing waiting, the board where it was
        assertFalse(l.drop.isOut());
        assertNull(l.drop.lowerThirdNow());
        assertEquals(View.VISIBLE, l.bug.getVisibility());
    }

    @Test public void aVarDecisionsWholeReasonIsReadBeforeTheNextPopUpComes() {
        BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
        BoardLayer l = layer(BoardBug.Style.TEAM_CAPSULE, true);
        tv.get().setContentView(l);
        idle(100);
        String why = "Offside in the build-up: Riverside's number 9 was beyond the last defender when the ball was played through,"
                + " and he then set up the scorer, so he was involved in the move and the goal can't count.";
        BoardDrop.Drop v = l.cardDrop("VAR", VarExplained.CYAN, new String[]{"67'", "VAR", "Jordan Smith", "home", "v1", "", "9"});
        v.title = "No goal";
        v.line = "Goal disallowed";
        v.pages = new String[][]{{"No goal", "Goal disallowed"}, {"Why", why}};
        v.what = "VAR No goal";
        BoardDrop.Drop c = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"68'", "Yellow Card", "Marco Okafor", "away", "k1", "", "21"});
        for (BoardDrop.Drop d : new BoardDrop.Drop[]{v, c}) {
            d.checked = true;
            l.drop(d);
        }
        assertSame(v, l.drop.showing());
        LowerThird.Frames f = l.drop.lowerThirdNow();
        assertNotNull(f);
        // its first step, then the whole reason in the panel under the bar: up for its reading time more
        assertEquals(1, f.explainAt);
        assertEquals(2, f.pageCount());
        long held = l.drop.showFor(PopUps.IN_MS + PopUps.HOLD_MS);
        assertEquals(LowerThird.showFor(1) - LowerThird.OUT_MS + LowerThird.readMs(why), held);
        assertTrue(held > PopUps.IN_MS + PopUps.HOLD_MS + LowerThird.READ_MIN_MS - 1);
        // the card waits its turn until the reason has been read
        // the card waits its turn: the decision up for its first step and the whole reading time after it
        // (less the half second it takes to fold away and the next to come)
        long read = PopUps.HOLD_MS + LowerThird.readMs(why) - 500L;
        for (long t = 0; t < read; t += 200) {
            assertSame("still up at " + t, v, l.drop.showing());
            idle(200);
        }
        idle(Math.max(VarExplained.WHY_MS, held) - read);
        idle(PopUps.OUT_MS + 600);
        assertSame(c, l.drop.showing());
    }

    @Test public void theOverAppsNotificationStillLeavesTheBoardsOwnGameToTheBoard() {
        // the de-dup rule as it was: the board's own game's goal is the board's to say, another game's is shown
        assertEquals(BoardAlert.SAID, BoardAlert.decide(true, "g1", "g1", "goal", false, false));
        assertEquals(BoardAlert.SHOWN, BoardAlert.decide(true, "g1", "g2", "goal", false, false));
        assertEquals(BoardAlert.NOT_UP, BoardAlert.decide(false, "g1", "g1", "goal", false, false));
    }
}
