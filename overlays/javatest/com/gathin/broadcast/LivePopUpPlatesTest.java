package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The live pop-up plates (LivePopUpPlates): the trophy alert's six players from six different clubs, both of the match's
 * always; the scorer's photo when it comes in time, else his side's lead; the plates at the family's pop-up place, never
 * half the screen; the looks for every sport the banner draws (the trophy football's alone); every plate drawn without an
 * exception. Made-up clubs (Whitebrook, Riverside) and players; plain colour blocks stand in for the crests and photos.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LivePopUpPlatesTest {
    private static final int SW = 1920, SH = 1080;

    // ---- the six ---------------------------------------------------------------------------------------------------------

    /** Twenty clubs in the table's order, t1 top; each with one player and his photo's address. */
    private static List<String> order() {
        List<String> o = new ArrayList<>();
        for (int i = 1; i <= 20; i++) o.add("t" + i);
        return o;
    }

    private static Map<String, LivePopUpPlates.Pick> byClub(List<String> clubs) {
        Map<String, LivePopUpPlates.Pick> m = new LinkedHashMap<>();
        for (String id : clubs) m.put(id, new LivePopUpPlates.Pick(id, "Player of " + id, "https://example.invalid/" + id + ".png"));
        return m;
    }

    private static void sixDifferent(List<LivePopUpPlates.Pick> six) {
        Set<String> clubs = new HashSet<>(), players = new HashSet<>();
        for (LivePopUpPlates.Pick p : six) {
            assertTrue("one player a club: " + six, clubs.add(p.club));
            assertTrue(players.add(p.player));
            assertFalse(p.player.isEmpty());
        }
    }

    @Test public void sixPlayersFromSixDifferentClubsBothOfTheMatchAlwaysThenTheTop() {
        List<String> order = order();
        // the match: 14th at home to 9th; the away side scored
        List<LivePopUpPlates.Pick> six = LivePopUpPlates.six(order, "t14", "t9", 2, byClub(order));
        assertEquals(LivePopUpPlates.SIX, six.size());
        sixDifferent(six);
        // the side that scored first, the other of the match next, then the table's top clubs
        assertEquals("t9", six.get(0).club);
        assertEquals("t14", six.get(1).club);
        assertEquals(Arrays.asList("t1", "t2", "t3", "t4"), Arrays.asList(six.get(2).club, six.get(3).club, six.get(4).club, six.get(5).club));
        assertTrue(six.get(0).match && six.get(1).match);
        assertFalse(six.get(2).match);
        // the home side scored: it leads; a match of two top clubs never takes one twice
        six = LivePopUpPlates.six(order, "t1", "t2", 1, byClub(order));
        assertEquals(Arrays.asList("t1", "t2", "t3", "t4", "t5", "t6"), clubs(six));
        sixDifferent(six);
        // no goal (a kick-off's plate): the home side first
        assertEquals("t1", LivePopUpPlates.six(order, "t1", "t20", 0, byClub(order)).get(0).club);
        assertEquals("t20", LivePopUpPlates.six(order, "t1", "t20", 0, byClub(order)).get(1).club);
    }

    @Test public void aClubWithNoPlayerOrPhotoIsPassedOverNeverFilledWithAnotherOfOneClub() {
        List<String> order = order();
        Map<String, LivePopUpPlates.Pick> by = byClub(order);
        by.remove("t1");                                            // nobody read for the top club
        by.get("t2").photoUrl = "";                                 // a player but no photo to show
        by.put("t3", new LivePopUpPlates.Pick("t7", "Someone of t7", "https://example.invalid/x.png")); // another club's player
        List<LivePopUpPlates.Pick> six = LivePopUpPlates.six(order, "t14", "t9", 1, by);
        assertEquals(6, six.size());
        sixDifferent(six);
        assertEquals(Arrays.asList("t14", "t9", "t4", "t5", "t6", "t7"), clubs(six));
        for (LivePopUpPlates.Pick p : six) assertNotEquals("Someone of t7", p.player);
        // fewer clubs than six with players: as many as there are, each once (never two of one club to make up six)
        Map<String, LivePopUpPlates.Pick> few = byClub(Arrays.asList("t14", "t9", "t1"));
        List<LivePopUpPlates.Pick> three = LivePopUpPlates.six(order, "t14", "t9", 2, few);
        assertEquals(Arrays.asList("t9", "t14", "t1"), clubs(three));
        // the match's clubs come first even when the table has not been read
        assertEquals(Arrays.asList("t14", "t9", "t1"), clubs(LivePopUpPlates.six(null, "t14", "t9", 1, few)));
        assertTrue(LivePopUpPlates.six(order, "t14", "t9", 1, null).isEmpty());
    }

    private static List<String> clubs(List<LivePopUpPlates.Pick> six) {
        List<String> out = new ArrayList<>();
        for (LivePopUpPlates.Pick p : six) out.add(p.club);
        return out;
    }

    @Test public void theClusterRisesTowardTheBeamFrontLast() {
        int[] order = LivePopUpPlates.drawOrder();
        assertEquals(6, order.length);
        assertEquals(6, new HashSet<>(Arrays.asList(order[0], order[1], order[2], order[3], order[4], order[5])).size());
        PosterTheme t = PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP;
        for (int i = 1; i < 6; i++) assertTrue(t.slot(0, order[i - 1])[1] <= t.slot(0, order[i])[1]);
        // the slots are the poster contract's: the right 52 %, clear of the left panel
        for (int i = 0; i < 6; i++) assertTrue(t.slot(0, i)[0] >= LivePopUpPlates.LEFT);
        // each of the six has a slot of its own; the one most wanted (the side that scored) the front's, lowest of all
        Set<Integer> slots = new HashSet<>();
        for (int s : LivePopUpPlates.SLOT_OF) assertTrue(s >= 0 && s < 6 && slots.add(s));
        assertEquals(order[5], LivePopUpPlates.SLOT_OF[0]);
        // the match's other side in the front row (among the three drawn last), never the peak drawn first and hidden most
        int drawn = -1;
        for (int i = 0; i < 6; i++) if (order[i] == LivePopUpPlates.SLOT_OF[1]) drawn = i;
        assertTrue(drawn >= 3);
        assertEquals(order[0], LivePopUpPlates.SLOT_OF[5]);
    }

    // ---- the scorer's photo, else his side's lead ---------------------------------------------------------------------------

    @Test public void theScorersPhotoWhenItComesWithinASecondAndAHalfElseTheSidesLead() throws Exception {
        assertEquals(1_500L, LivePopUpPlates.SCORER_WAIT_MS);
        assertEquals("scorer", LivePopUpPlates.sidePhoto("scorer", 0, "lead"));
        assertEquals("scorer", LivePopUpPlates.sidePhoto("scorer", 1_500, "lead"));
        assertEquals("lead", LivePopUpPlates.sidePhoto("scorer", 1_501, "lead"));
        assertEquals("lead", LivePopUpPlates.sidePhoto(null, 200, "lead"));
        assertNull(LivePopUpPlates.sidePhoto(null, 200, null));
        Bitmap b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        long now = 10_000L;
        // in time: taken; asked too long ago and not here yet: none (the lead then); never waited for past the time
        assertSame(b, LivePopUpPlates.scorerIn(CompletableFuture.completedFuture(b), now - 300, now));
        assertSame(b, LivePopUpPlates.scorerIn(CompletableFuture.completedFuture(b), now - 5_000, now));
        assertNull(LivePopUpPlates.scorerIn(new CompletableFuture<>(), now - 1_600, now));
        long t0 = System.nanoTime();
        assertNull(LivePopUpPlates.scorerIn(new CompletableFuture<>(), now - 1_300, now));
        long waited = (System.nanoTime() - t0) / 1_000_000L;
        assertTrue("waited " + waited, waited < 1_200);
        assertNull(LivePopUpPlates.scorerIn(null, now, now));
        CompletableFuture<Bitmap> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("no photo"));
        assertNull(LivePopUpPlates.scorerIn(failed, now, now));
    }

    @Test public void aGoalsRowIsFoundByItsScorerForTheSideThatScored() {
        List<String[]> goals = Arrays.asList(new String[]{"1", "Bruno Fernandes", "12'", "home", "", "4321"},
                new String[]{"2", "Erling Haaland", "40'", "away", "pen", "9876"}, new String[]{"3", "Bruno Fernandes", "63'", "home", "", "4321"});
        assertEquals("63'", LivePopUps.goalRow(goals, "Bruno Fernandes")[2]);
        assertEquals("63'", LivePopUps.goalRow(goals, "Fernandes")[2]);
        assertEquals("away", LivePopUps.goalRow(goals, "Haaland (pen)")[3]);
        assertNull(LivePopUps.goalRow(goals, "Someone Else"));
        assertNull(LivePopUps.goalRow(goals, ""));
        assertNull(LivePopUps.goalRow(null, "Haaland"));
    }

    // ---- where and how big ------------------------------------------------------------------------------------------------

    @Test public void thePlatesGoWhereTheFamilyPutsThePopUpsAndNeverTakeHalfTheScreen() {
        int[] banner = LivePopUpPlates.size(LivePopUpPlates.BANNER, SW, SH, false), trophy = LivePopUpPlates.size(LivePopUpPlates.TROPHY, SW, SH, false);
        // about 45 % of the TV's width (21:9), the trophy about 40 % (16:9)
        assertEquals(Math.round(SW * 0.45f), banner[0]);
        assertEquals(PosterTheme.SCOREBOARD_DIAGONAL_BANNER.heightFor(banner[0]), banner[1]);
        assertEquals(Math.round(SW * 0.40f), trophy[0]);
        assertEquals(PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP.heightFor(trophy[0]), trophy[1]);
        int mx = Math.round(SW * PopUps.SAFE), my = Math.round(SH * PopUps.SAFE);
        // the board at the top left, then at the bottom right; every place the family can choose
        int[][] boards = {{mx, my, 420, 96}, {SW - mx - 420, SH - my - 96, 420, 96}};
        List<String> places = new ArrayList<>(Arrays.asList(PopUps.TOP));
        for (String p : PopUps.BOTTOM) if (!places.contains(p)) places.add(p);
        for (int[] bd : boards) {
            for (String place : places) {
                for (int[] wh : new int[][]{banner, trophy}) {
                    int[] at = LivePopUpPlates.place(place, SW, SH, bd[0], bd[1], bd[2], bd[3], wh[0], wh[1]);
                    // exactly where the family's pop-ups go
                    assertEquals(Arrays.toString(PopUps.at(place, SW, SH, bd[0], bd[1], bd[2], bd[3], wh[0], wh[1])), Arrays.toString(at));
                    // on the screen, never over half of it
                    assertTrue(place + " " + Arrays.toString(at), at[0] >= 0 && at[1] >= 0 && at[0] + wh[0] <= SW && at[1] + wh[1] <= SH);
                    assertTrue(wh[1] < SH / 2 && (long) wh[0] * wh[1] < (long) SW * SH / 2);
                }
            }
        }
        // the corners chosen are the corners used (the board elsewhere)
        int[] bl = LivePopUpPlates.place(PopUps.BOTTOM_LEFT, SW, SH, SW - mx - 420, my, 420, 96, banner[0], banner[1]);
        assertEquals(mx, bl[0]);
        assertEquals(SH - my - banner[1], bl[1]);
        int[] tr = LivePopUpPlates.place(PopUps.TOP_RIGHT, SW, SH, mx, SH - my - 96, 420, 96, trophy[0], trophy[1]);
        assertEquals(SW - mx - trophy[0], tr[0]);
        assertEquals(my, tr[1]);
        // it springs from its corner nearest the screen's
        assertArrayEquals(new float[]{0f, 1f}, LivePopUpPlates.pivot(bl[0], bl[1], banner[0], banner[1], SW, SH));
        assertArrayEquals(new float[]{1f, 0f}, LivePopUpPlates.pivot(tr[0], tr[1], trophy[0], trophy[1], SW, SH));
        // the phone's: a share of the picture, under half its height; a short wide picture keeps the plate's shape
        int[] phone = LivePopUpPlates.size(LivePopUpPlates.BANNER, 1080, 608, true);
        assertEquals(540, phone[0]);
        assertTrue(phone[1] < 608 / 2);
        int[] squat = LivePopUpPlates.size(LivePopUpPlates.TROPHY, 2400, 400, true);
        assertTrue(squat[1] <= 400 * LivePopUpPlates.MOST_H);
        assertEquals(16f / 9f, squat[0] / (float) squat[1], 0.02f);
        assertArrayEquals(new int[]{0, 0}, LivePopUpPlates.size("classic", SW, SH, false));
    }

    private static void assertArrayEquals(float[] a, float[] b) {
        assertEquals(Arrays.toString(a), Arrays.toString(b));
    }

    private static void assertArrayEquals(int[] a, int[] b) {
        assertEquals(Arrays.toString(a), Arrays.toString(b));
    }

    @Test public void aGoalStaysNineSecondsAndEveryPlateSpringsInToRest() {
        assertEquals(9_000L, LivePopUpPlates.hold("restart"));
        assertEquals(PopUps.HOLD_MS, LivePopUpPlates.hold("half"));
        assertEquals(0f, LivePopUpPlates.spring(0f), 0f);
        assertEquals(1f, LivePopUpPlates.spring(1f), 0f);
        float most = 0f;
        for (int i = 1; i < 100; i++) most = Math.max(most, LivePopUpPlates.spring(i / 100f));
        // a touch over, never a bounce that shows
        assertTrue("overshoot " + most, most > 1f && most < 1.15f);
        assertTrue(LivePopUpPlates.spring(0.1f) > 0f);
        assertTrue(LivePopUpView.IN_MS <= 500 && LivePopUpView.OUT_MS <= 300);
    }

    // ---- the looks and the sports ------------------------------------------------------------------------------------------

    @Test public void theBannerDrawsEverySportTheTrophyFootballAloneElseTheExistingPopUp() {
        int[] sports = {LivePopUpPlates.FOOTBALL, LivePopUpPlates.BASKETBALL, LivePopUpPlates.GRIDIRON, LivePopUpPlates.TENNIS,
                LivePopUpPlates.FIGHT, LivePopUpPlates.F1};
        for (int s : sports) {
            assertEquals(LivePopUpPlates.BANNER, LivePopUpPlates.plateFor(LivePopUpPlates.BANNER, s));
            assertEquals(s == LivePopUpPlates.FOOTBALL ? LivePopUpPlates.TROPHY : null, LivePopUpPlates.plateFor(LivePopUpPlates.TROPHY, s));
            assertNull(LivePopUpPlates.plateFor("classic", s));
            assertNull(LivePopUpPlates.plateFor("look_mint", s));
            assertNull(LivePopUpPlates.plateFor(null, s));
        }
        assertSame(PosterTheme.SCOREBOARD_DIAGONAL_BANNER, LivePopUpPlates.theme(LivePopUpPlates.BANNER));
        assertSame(PosterTheme.SCOREBOARD_TROPHY_GOAL_POPUP, LivePopUpPlates.theme(LivePopUpPlates.TROPHY));
        // the choices, never the default
        assertTrue(PopLooks.isPlate("banner") && PopLooks.isPlate("trophy"));
        assertFalse(PopLooks.isPlate("classic") || PopLooks.isPlate("strap"));
    }

    @Test public void aGoalsWordsAreTheScoreTheScorerAndTheClock() {
        LivePopUpPlates.Banner d = football("restart");
        LivePopUpPlates.Words w = LivePopUpPlates.centreWords(d);
        assertEquals("2", w.a);
        assertEquals("1", w.b);
        assertEquals("GOAL", w.chip);
        assertEquals("B. Fernandes 63'", w.line);
        assertEquals("GOAL · B. Fernandes 63'", w.ticker);
        assertEquals("LIVE · 63'", w.pill);
        assertTrue(w.live && w.goal);
        assertEquals("Saka (pen) 45'+2", LivePopUpPlates.scorerLine("Saka", "pen", "45'+2"));
        assertEquals("Gabriel (og)", LivePopUpPlates.scorerLine("Gabriel", "og", ""));
        assertEquals("", LivePopUpPlates.scorerLine("", "pen", "12'"));
        assertEquals("HALF-TIME", LivePopUpPlates.centreWords(football("half")).pill);
        assertEquals("FULL TIME", LivePopUpPlates.centreWords(football("full")).pill);
        assertFalse(LivePopUpPlates.centreWords(football("full")).live);
        LivePopUpPlates.Words live = LivePopUpPlates.centreWords(football("live"));
        assertEquals("", live.chip);
        assertEquals("PREMIER LEAGUE", live.line);
        assertEquals("GOAL!", LivePopUpPlates.words("restart", "", "Saka", "", "", "").headline);
        assertEquals("LIVE · GOAL ALERT", LivePopUpPlates.words("restart", "", "Saka", "", "", "").kicker);
        // the clubs' own three letters where the feed's differ, as the match intro writes them; a player's surname whole
        assertEquals("MCI", LivePopUpPlates.code(side("MNC", "Manchester City", 0), false));
        assertEquals("MUN", LivePopUpPlates.code(side("MAN", "Manchester United", 0), false));
        assertEquals("ARS", LivePopUpPlates.code(side("ARS", "Arsenal", 0), false));
        assertEquals("KOUAME", LivePopUpPlates.code(side("", "Moise Kouame", 0), true));
        // the pill's shorter forms for a narrow banner: the red dot says LIVE, a round is its letter
        assertEquals("Q3 4:12", LivePopUpPlates.shorter("LIVE · Q3 4:12", true));
        assertNull(LivePopUpPlates.shorter("LIVE · Q3 4:12", false));
        assertEquals("R2 · 3:41", LivePopUpPlates.shorter("ROUND 2 · 3:41", true));
        assertEquals("BREAK", LivePopUpPlates.shorter("BETWEEN ROUNDS", true));
        assertNull(LivePopUpPlates.shorter("FULL TIME", false));
        assertNull(LivePopUpPlates.shorter("LIVE", true));
    }

    @Test public void aChannelsLogoForDarkGroundsHasTheBadgesInkBehindIt() {
        Bitmap white = Bitmap.createBitmap(120, 40, Bitmap.Config.ARGB_8888), blue = Bitmap.createBitmap(120, 40, Bitmap.Config.ARGB_8888);
        new Canvas(white).drawColor(Color.WHITE);
        new Canvas(blue).drawColor(0xFF1530C0);
        assertTrue(LivePopUpPlates.lightShare(white) >= LivePopUpPlates.LIGHT_LOGO);
        assertTrue(LivePopUpPlates.lightShare(blue) < LivePopUpPlates.LIGHT_LOGO);
        assertEquals(0f, LivePopUpPlates.lightShare(null), 0f);
        // drawn: a white logo on the deep ink, a blue one on white
        Bitmap b = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        LivePopUpPlates.channelBadge(new Canvas(b), white, "TNT Sports 1", 50, 50, 90, 0xFFFFD27A, new LivePopUpPlates.Fonts(RuntimeEnvironment.getApplication()));
        assertEquals(LivePopUpPlates.BADGE_INK, b.getPixel(50, 12) | 0xFF000000);
        b.eraseColor(0);
        LivePopUpPlates.channelBadge(new Canvas(b), blue, "Sky Sports", 50, 50, 90, 0xFFFFD27A, new LivePopUpPlates.Fonts(RuntimeEnvironment.getApplication()));
        assertEquals(0xFFFFFFFF, b.getPixel(50, 12));
    }

    @Test public void aFlagOnItsSeeThroughSquareIsSolidAWideLogoIsNot() {
        // a flag as ESPN sends it: a solid rectangle in the middle of a see-through square
        Bitmap flag = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        new Canvas(flag).drawRect(5, 30, 95, 70, paint(0xFF009246));
        int[] fb = LivePopUpPlates.bounds(flag);
        assertEquals(5, fb[0]);
        assertEquals(30, fb[1]);
        assertTrue(fb[2] - fb[0] >= (fb[3] - fb[1]) * 1.25f);
        assertTrue(LivePopUpPlates.solid(flag, fb));
        // a wide logo: shapes with see-through ground between them
        Bitmap logo = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888);
        Canvas lc = new Canvas(logo);
        lc.drawCircle(30, 30, 28, paint(0xFFFDB927));
        lc.drawRect(64, 10, 118, 50, paint(0xFF552583));
        lc.drawRect(80, 20, 100, 40, paint(0x00000000, true));
        assertFalse(LivePopUpPlates.solid(logo, LivePopUpPlates.bounds(logo)));
    }

    private static android.graphics.Paint paint(int colour) {
        return paint(colour, false);
    }

    private static android.graphics.Paint paint(int colour, boolean clear) {
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(colour);
        if (clear) p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        return p;
    }

    @Test public void anAmericanGameARaceAFightAndATennisMatchHaveTheirOwnWords() {
        LivePopUpPlates.Side lal = side("LAL", "Los Angeles Lakers", 0xFF552583), bos = side("BOS", "Boston Celtics", 0xFF007A33);
        LivePopUpPlates.Banner nba = LivePopUpPlates.teams(LivePopUpPlates.BASKETBALL, lal, bos, 0xFFFDB927, 0xFFFFFFFF, "98", "102",
                "Q3 4:12", true, false, "NBA");
        assertEquals(LivePopUpPlates.BASKETBALL, nba.sport);
        assertEquals("LAL", nba.a.code);                               // the away team on the left, as American boards have it
        assertEquals("98", nba.scoreA);
        assertEquals("102", nba.scoreB);
        assertEquals("LIVE · Q3 4:12", nba.pill);
        assertEquals("FINAL", LivePopUpPlates.teams(LivePopUpPlates.GRIDIRON, lal, bos, 0, 0, "21", "24", "", false, true, "NFL").pill);
        // two teams in one colour: the away side in its other (Worn's rule)
        LivePopUpPlates.Side red1 = side("KC", "Kansas City Chiefs", 0xFFE31837), red2 = side("TB", "Tampa Bay Buccaneers", 0xFFD50A0A);
        LivePopUpPlates.Banner nfl = LivePopUpPlates.teams(LivePopUpPlates.GRIDIRON, red2, red1, 0xFF34302B, 0xFFFFB81C, "7", "3", "2nd 10:01",
                true, false, "NFL");
        assertEquals(0xFFE31837, nfl.b.colour);
        assertEquals(0xFF34302B, nfl.a.colour);
        // a race: places big, the gap between, a team's two drivers told apart
        LivePopUpPlates.Side ver = side("VER", "Max Verstappen", 0xFF3671C6), per = side("PER", "Sergio Perez", 0xFF3671C6);
        LivePopUpPlates.Banner f1 = LivePopUpPlates.race(ver, per, 1, 2, "+1.204", "Lap 34/57", false, "Austrian Grand Prix");
        assertEquals("P1", f1.scoreA);
        assertEquals("P2", f1.scoreB);
        assertEquals("+1.204", f1.between);
        assertEquals("LAP 34/57", f1.pill);
        assertNotEquals(f1.a.colour, f1.b.colour);
        assertEquals("WIN", LivePopUpPlates.race(ver, per, 1, 2, "", "", true, "Austrian Grand Prix").chip);
        // a fight: the red corner on the left, the blue on the right, VS between; the winner and how
        SportBoard fight = new SportBoard();
        fight.sport = SportBoard.UFC;
        fight.state = "post";
        fight.event = "UFC 310";
        fight.a.name = "Fighter Redcorner";
        fight.b.name = "Fighter Bluecorner";
        fight.a.winner = true;
        fight.method = "KO/TKO";
        fight.finish = "R2 3:41";
        LivePopUpPlates.Banner ufc = LivePopUpPlates.fromBoard(fight, null);
        assertEquals(LivePopUpPlates.FIGHT, ufc.sport);
        assertEquals(SportBoard.RED_CORNER, ufc.a.colour);
        assertEquals(SportBoard.BLUE_CORNER, ufc.b.colour);
        assertEquals("VS", ufc.between);
        assertEquals("FINAL", ufc.pill);
        assertEquals("WIN", ufc.chip);
        assertTrue(ufc.line, ufc.line.startsWith("REDCORNER"));
        // tennis: the sets big, each set's games under them, the pill the set in play
        SportBoard tennis = new SportBoard();
        tennis.sport = SportBoard.TENNIS;
        tennis.state = "in";
        tennis.set = 2;
        tennis.event = "Australian Open";
        tennis.a.name = "Player One";
        tennis.b.name = "Player Two";
        tennis.a.games = new int[]{6, 3};
        tennis.b.games = new int[]{4, 2};
        LivePopUpPlates.Banner t = LivePopUpPlates.fromBoard(tennis, null);
        assertEquals(LivePopUpPlates.TENNIS, t.sport);
        assertEquals("1", t.scoreA);
        assertEquals("0", t.scoreB);
        assertEquals("LIVE · SET 2", t.pill);
        assertTrue(t.line, t.line.startsWith("6-4"));
        assertEquals("ONE", t.a.code);
        assertNotNull(LivePopUpPlates.fromBoard(null, null));
    }

    // ---- drawn ---------------------------------------------------------------------------------------------------------------

    @Test public void everyLookIsDrawnWithoutAnExceptionWithOrWithoutItsPictures() {
        Context c = RuntimeEnvironment.getApplication();
        int w = 864, h = PosterTheme.SCOREBOARD_DIAGONAL_BANNER.heightFor(w);
        for (String kind : new String[]{"live", "restart", "half", "full", "kickoff", "second"}) {
            for (boolean pictures : new boolean[]{true, false}) {
                LivePopUpPlates.Banner d = football(kind);
                if (pictures) dress(d.a, d.b);
                d.scoring = "restart".equals(kind) ? 1 : 0;
                Bitmap b = LivePopUpPlates.banner(c, d, w);
                assertNotNull(kind, b);
                assertEquals(w, b.getWidth());
                assertEquals(h, b.getHeight());
                // the sides' colours on their halves: the left nearer side A's than the right is, and the other way round
                int left = average(b, 0.04f, 0.34f), right = average(b, 0.66f, 0.96f);
                assertTrue(kind, apart(left, d.a.colour) < apart(right, d.a.colour));
                assertTrue(kind, apart(right, d.b.colour) < apart(left, d.b.colour));
                b.recycle();
            }
        }
        // the other sports
        LivePopUpPlates.Side lal = side("LAL", "Los Angeles Lakers", 0xFF552583), bos = side("BOS", "Boston Celtics", 0xFF007A33);
        dress(lal, bos);
        List<LivePopUpPlates.Banner> others = new ArrayList<>();
        others.add(LivePopUpPlates.teams(LivePopUpPlates.BASKETBALL, lal, bos, 0, 0, "98", "102", "Q3 4:12", true, false, "NBA"));
        others.add(LivePopUpPlates.teams(LivePopUpPlates.GRIDIRON, lal, bos, 0, 0, "21", "24", "", false, true, "NFL"));
        others.add(LivePopUpPlates.race(side("VER", "Max Verstappen", 0xFF3671C6), side("NOR", "Lando Norris", 0xFFFF8000), 1, 2,
                "+0.8", "Lap 12/57", false, "British Grand Prix"));
        SportBoard fight = new SportBoard();
        fight.sport = SportBoard.BOXING;
        fight.state = "in";
        fight.round = 4;
        fight.rounds = 12;
        fight.a.name = "Fighter One";
        fight.b.name = "Fighter Two";
        others.add(LivePopUpPlates.fromBoard(fight, null));
        SportBoard tennis = new SportBoard();
        tennis.sport = SportBoard.TENNIS;
        tennis.state = "post";
        tennis.a.name = "Player One";
        tennis.b.name = "Player Two";
        tennis.a.winner = true;
        tennis.a.games = new int[]{7, 6};
        tennis.b.games = new int[]{6, 4};
        others.add(LivePopUpPlates.fromBoard(tennis, null));
        for (LivePopUpPlates.Banner d : others) {
            Bitmap b = LivePopUpPlates.banner(c, d, 640);
            assertNotNull(b);
            assertEquals(PosterTheme.SCOREBOARD_DIAGONAL_BANNER.heightFor(640), b.getHeight());
            b.recycle();
        }
        // the trophy alert: six, fewer, none (its pictures still to come); at a goal and at another moment
        for (int n : new int[]{6, 3, 0}) {
            for (String kind : new String[]{"restart", "full"}) {
                LivePopUpPlates.Trophy t = trophy(kind, n);
                Bitmap b = LivePopUpPlates.trophy(c, t, 768);
                assertNotNull(b);
                assertEquals(768, b.getWidth());
                assertEquals(432, b.getHeight());
                // pitch black on the left, its matte panel
                int px = b.getPixel(Math.round(768 * 0.02f), Math.round(432 * 0.97f));
                assertTrue(Integer.toHexString(px), Color.red(px) < 60 && Color.green(px) < 60 && Color.blue(px) < 60);
                b.recycle();
            }
        }
    }

    @Test public void aPlateSourcesArtworkIsUsedAndAnyTroubleWithItFallsBackToTheDrawnPlate() {
        Context c = RuntimeEnvironment.getApplication();
        try {
            LivePopUpPlates.plates((theme, fixture, comp, w, h) -> {
                throw new IllegalStateException("no artwork");
            });
            assertNotNull(LivePopUpPlates.banner(c, football("live"), 420));
            int[] asked = new int[1];
            LivePopUpPlates.plates((theme, fixture, comp, w, h) -> {
                asked[0]++;
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                b.eraseColor(0xFF102030);
                return b;
            });
            assertNotNull(LivePopUpPlates.banner(c, football("live"), 420));
            assertNotNull(LivePopUpPlates.trophy(c, trophy("restart", 2), 420));
            assertEquals(2, asked[0]);
        } finally {
            LivePopUpPlates.plates(null);
        }
    }

    // ---- the made-up match -----------------------------------------------------------------------------------------------------

    static LivePopUpPlates.Banner football(String kind) {
        LivePopUpPlates.Banner d = new LivePopUpPlates.Banner();
        d.kind = kind;
        d.a.id = "t14";
        d.a.code = "WHI";
        d.a.name = "Whitebrook";
        d.a.colour = 0xFFC8102E;
        d.b.id = "t9";
        d.b.code = "RIV";
        d.b.name = "Riverside";
        d.b.colour = 0xFF6CABDD;
        d.homeGoals = 2;
        d.awayGoals = 1;
        d.clock = "63'";
        d.scorer = "B. Fernandes";
        d.minute = "63'";
        d.compSlug = "eng.1";
        d.compName = "Premier League";
        d.channelName = "Sky Sports Main Event UHD";
        return d;
    }

    static LivePopUpPlates.Side side(String code, String name, int colour) {
        LivePopUpPlates.Side s = new LivePopUpPlates.Side();
        s.id = code.toLowerCase();
        s.code = code;
        s.name = name;
        s.player = name;
        s.colour = colour;
        return s;
    }

    /** Plain blocks for the crests and photos (never anyone's likeness). */
    private static void dress(LivePopUpPlates.Side... sides) {
        for (LivePopUpPlates.Side s : sides) {
            s.crest = block(64, 64, 0xFFFFFFFF);
            s.photo = block(96, 128, 0xFF808890);
        }
    }

    static Bitmap block(int w, int h, int colour) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(colour);
        return b;
    }

    static LivePopUpPlates.Trophy trophy(String kind, int n) {
        LivePopUpPlates.Trophy t = new LivePopUpPlates.Trophy();
        LivePopUpPlates.Banner d = football(kind);
        t.kind = kind;
        t.a.code = d.a.code;
        t.a.name = d.a.name;
        t.a.colour = d.a.colour;
        t.b.code = d.b.code;
        t.b.name = d.b.name;
        t.b.colour = d.b.colour;
        t.homeGoals = 2;
        t.awayGoals = 1;
        t.scoring = 1;
        t.scorer = "B. Fernandes";
        t.minute = "63'";
        t.compSlug = "eng.1";
        t.compName = "Premier League";
        t.channelName = "Sky Sports Main Event";
        for (int i = 0; i < n; i++) {
            LivePopUpPlates.Pick p = new LivePopUpPlates.Pick("t" + (i + 1), "Player " + (i + 1), "");
            p.photo = block(120, 160, 0xFF707680);
            t.six.add(p);
        }
        return t;
    }

    /** The average colour of a band of the picture, from x0 to x1 of its width (all its height). */
    private static int average(Bitmap b, float x0, float x1) {
        long r = 0, g = 0, bl = 0, n = 0;
        for (int x = Math.round(b.getWidth() * x0); x < Math.round(b.getWidth() * x1); x += 3) {
            for (int y = 0; y < b.getHeight(); y += 3) {
                int px = b.getPixel(x, y);
                r += Color.red(px);
                g += Color.green(px);
                bl += Color.blue(px);
                n++;
            }
        }
        return Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
    }

    private static int apart(int x, int y) {
        return Math.abs(Color.red(x) - Color.red(y)) + Math.abs(Color.green(x) - Color.green(y)) + Math.abs(Color.blue(x) - Color.blue(y));
    }
}
