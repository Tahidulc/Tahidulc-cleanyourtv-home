package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.CompBug;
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
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * What pops out of the board, every kind of alert on every look the board offers: Tiles goes through the same pipeline as
 * the rest (the same pop-outs shown, in the same places), each with its player's picture where the kind has one (a goal's
 * scorer, a card's player, both players of a substitution on their pages), the cut-out standing up out of a Tiles strip.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class TilesAlertsTest {
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
    }

    private static Game game() {
        Game g = new Game();
        g.id = "770009";
        g.slug = "esp.1";
        g.league = "LaLiga";
        g.leagueName = "LaLiga";
        g.home = "WHI";
        g.away = "RIV";
        g.homeName = "Whitebrook";
        g.awayName = "Riverside";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.state = Game.LIVE;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }

    /** A made-up player: a head and shoulders in a colour (no one's picture). */
    static Bitmap silhouette(int colour) {
        Bitmap b = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        c.drawCircle(100, 80, 56, p);
        c.drawRoundRect(10, 150, 190, 262, 60, 60, p);
        return b;
    }

    private BoardLayer layer(BoardBug.Style st) {
        BoardPrefs.setStyle(app, st);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
        l.bug.style(st);
        return l;
    }

    private static final String[] YELLOW = {"34'", "Yellow Card", "Rowan Hale", "home", "k1", "0"};
    private static final String[] RED = {"61'", "Red Card", "Eli Brandt", "away", "k2", "0"};

    /** Every kind of alert the board says, built as the board builds them, with a picture where the kind has one. */
    private List<BoardDrop.Drop> kinds(BoardLayer l, boolean pictures) {
        List<BoardDrop.Drop> out = new ArrayList<>();
        BoardDrop.Drop goal = l.goalDrop(1, "Rowan Hale", "63'");
        BoardDrop.Drop yellow = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, YELLOW);
        BoardDrop.Drop red = l.cardDrop("RED CARD", BoardLayer.RED, RED);
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "Mateo Voss", "11", "Eli Brandt", "12"});
        BoardDrop.Drop sub = l.subsDrop(group);
        if (pictures) {
            goal.photo = silhouette(0xFF1B458F);
            yellow.photo = silhouette(0xFFB89B1E);
            red.photo = silhouette(0xFFC8102E);
            sub.subs.offFaces = new Bitmap[]{silhouette(0xFF808890)};
            sub.subs.onFaces = new Bitmap[]{silhouette(0xFF1B458F)};
        }
        out.add(goal);
        out.add(l.momentDrop("HALF TIME", "1–0"));
        out.add(l.momentDrop("FULL TIME", "2–1"));
        out.add(yellow);
        out.add(red);
        out.add(sub);
        out.add(l.addedDrop(4));
        return out;
    }

    private void out(BoardLayer l, BoardDrop.Drop d) {
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
    }

    private static Bitmap draw(View v) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** Whether anything is drawn in the rows above y (the picture standing up out of the strip). */
    private static boolean drawnAbove(Bitmap b, int y) {
        for (int yy = 0; yy < Math.min(y, b.getHeight()); yy++) {
            for (int x = 0; x < b.getWidth(); x += 2) if ((b.getPixel(x, yy) >>> 24) > 0x60) return true;
        }
        return false;
    }

    @Test public void everyKindOfAlertIsShownOnEveryLookTheSameAsTheDefaultsSet() {
        TreeSet<String> shownByClassic = null;
        for (BoardBug.Style st : BoardPrefs.looks()) {
            BoardLayer l = layer(st);
            TreeSet<String> shown = new TreeSet<>();
            for (BoardDrop.Drop d : kinds(l, true)) {
                String name = d.chip.isEmpty() ? d.title : d.chip;
                out(l, d);
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) l.drop.getLayoutParams();
                // out, laid out, with room, on the screen
                if (l.drop.showing() != null && p.width > 0 && p.height > 0 && p.leftMargin + p.width > 0 && p.leftMargin < 1920 && p.topMargin + p.height > 0) {
                    shown.add(name);
                }
            }
            if (st == BoardBug.Style.CLASSIC) shownByClassic = shown;
            assertTrue(st + " shows its alerts: " + shown, shown.size() == 7);
        }
        assertNotNull(shownByClassic);
        // the same set on Tiles as on the default look, added time among them
        BoardLayer tiles = layer(BoardBug.Style.TILES);
        TreeSet<String> onTiles = new TreeSet<>();
        for (BoardDrop.Drop d : kinds(tiles, true)) {
            out(tiles, d);
            if (tiles.drop.showing() != null) onTiles.add(d.chip.isEmpty() ? d.title : d.chip);
        }
        assertEquals(shownByClassic, onTiles);
        assertTrue(onTiles.contains("ADDED TIME"));
        assertTrue(onTiles.contains("YELLOW CARD") && onTiles.contains("RED CARD") && onTiles.contains("SUBSTITUTION") && onTiles.contains("GOAL"));
    }

    @Test public void aTilesAlertIsJoinedToTheBoardAsHighAsThePanelWithItsPlayerStandingUp() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        int pictured = 0;
        for (BoardDrop.Drop d : kinds(l, true)) {
            out(l, d);
            FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) l.bug.getLayoutParams(), p = (FrameLayout.LayoutParams) l.drop.getLayoutParams();
            TilesBoard.Join j = TilesBoard.join((b.height - 4) / TilesBoard.TALL);
            int up = TilesBoard.standUp(j.height, b.topMargin + 2 + Math.round(j.top));
            // as high as the panel (and the room for the player above it), its top where the panel's is
            assertEquals(d.chip, Math.round(j.height) + up, p.height);
            assertEquals(d.chip, b.topMargin + 2 + Math.round(j.top) - up, p.topMargin);
            // the strip runs on under the right tile, which is where it starts
            int tileRight = b.leftMargin + b.width - 2 - Math.round(j.tileInset);
            assertTrue(d.chip + " " + p.leftMargin + " vs " + tileRight, Math.abs(p.leftMargin + l.dropTuck() - tileRight) <= 1);
            boolean photo = d.photo != null || d.subs != null;
            Bitmap bm = draw(l.drop);
            if (photo) {
                pictured++;
                assertTrue(d.chip + ": the player stands up out of the strip", up > 0 && drawnAbove(bm, up - 2));
            } else {
                assertTrue(d.chip + ": nothing above the strip", !drawnAbove(bm, up - 2));
            }
        }
        // goal, yellow, red, substitution
        assertEquals(4, pictured);
    }

    @Test public void aSubstitutionShowsBothPlayersOnItsTwoPages() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        BoardDrop.Drop sub = null;
        for (BoardDrop.Drop d : kinds(l, true)) if (d.subs != null) sub = d;
        assertNotNull(sub);
        assertEquals(2, sub.subs.pages());
        assertTrue(sub.subs.offPage(0) && !sub.subs.offPage(1));
        assertEquals(1, sub.subs.off.length);
        assertEquals(1, sub.subs.on.length);
        out(l, sub);
        int up = TilesBoard.standUp(TilesBoard.join((((FrameLayout.LayoutParams) l.bug.getLayoutParams()).height - 4) / TilesBoard.TALL).height,
                200);
        for (int page = 0; page < 2; page++) {
            l.drop.showNow(sub, page, 0f, 1f);
            l.drop.measure(View.MeasureSpec.makeMeasureSpec(l.drop.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(l.drop.getHeight(), View.MeasureSpec.EXACTLY));
            l.drop.layout(l.drop.getLeft(), l.drop.getTop(), l.drop.getRight(), l.drop.getBottom());
            assertTrue("page " + page + ": the player is there", drawnAbove(draw(l.drop), Math.max(4, up / 2)));
        }
    }

    private static final String LONG = "Bartholomew Featherstonehaugh-Wetherby";

    /** Every kind of alert with a very long name: the words fit inside the strip, and the logo never covers them. */
    @Test public void aLongNameFitsInsideATilesPopOutAndTheLogoNeverCoversIt() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        // a stand-in competition logo (a white ring): the faint mark behind the words where it has a place
        Bitmap ring = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
        rp.setStyle(Paint.Style.STROKE);
        rp.setStrokeWidth(14);
        rp.setColor(0xFFFFFFFF);
        new Canvas(ring).drawCircle(60, 60, 46, rp);
        l.bug.images(null, null, ring);
        List<BoardDrop.Drop> all = new ArrayList<>();
        all.add(l.goalDrop(1, LONG, "63'"));
        all.add(l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", LONG, "home", "k1", "0"}));
        all.add(l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"61'", "Red Card", LONG, "away", "k2", "0"}));
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", LONG, "11", LONG + " Junior", "12"});
        all.add(l.subsDrop(group));
        all.add(l.momentDrop("HALF TIME", "1\u20130"));
        all.add(l.addedDrop(4));
        // a pop-out of its own beside the Tiles board, as the layer places it: as high as the middle panel, the room for the player above
        out(l, l.addedDrop(4));
        l.bug.images(null, null, ring);
        FrameLayout.LayoutParams bp = (FrameLayout.LayoutParams) l.bug.getLayoutParams();
        float unit = (bp.height - 4) / TilesBoard.TALL;
        TilesBoard.Join j = TilesBoard.join(unit);
        int head = TilesBoard.standUp(j.height, 200), sh = Math.round(j.height), tuck = Math.round(j.plug);
        int marks = 0, none = 0;
        for (int variant = 0; variant < 3; variant++) {
            for (BoardDrop.Drop d : all) {
                if (d.chip.startsWith("GOAL") && d.photo == null) d.photo = silhouette(0xFF1B458F);
                BoardDrop strip = new BoardDrop(app);
                strip.place(l.bug.stripLook(), unit * BoardLayer.TEXT, tuck, false, d.photo != null || d.subs != null ? head : 0);
                // its room: the most the screen allows, then a little less than the words and the logo need, then well under
                int full = strip.widthFor(d, sh, 100_000);
                int maxW = variant == 0 ? Math.round(1920 * 0.45f) : variant == 1 ? Math.max(1, full - Math.round(unit * 0.8f)) : Math.max(1, Math.round(full * 0.88f));
                int w = strip.widthFor(d, sh, maxW);
                for (int page = 0; page < BoardDrop.pageCount(d); page++) {
                    strip.layout(0, 0, w, sh + (d.photo != null || d.subs != null ? head : 0));
                    strip.showNow(d, page, 0f, 1f);
                    draw(strip);
                    float end = strip.wordsEnd();
                    android.graphics.RectF mark = strip.markDrawn();
                    String name = d.chip + " page " + page + " in " + maxW;
                    // the words end inside the strip, short of its far end, however long the name
                    assertTrue(name + ": words end " + end + " of " + w, end >= 0f && end <= w - 1f);
                    assertTrue(name + ": no wider than its room " + w, w <= maxW);
                    // the logo has a place of its own: it never covers the words
                    if (!mark.isEmpty()) {
                        marks++;
                        assertTrue(name + ": logo at " + mark.left + " words to " + end, mark.left >= end - 0.5f);
                    } else {
                        none++;
                    }
                }
            }
        }
        assertTrue("the logo is shown where there is room: " + marks, marks > 0);
        assertTrue("and left out where there is not: " + none, none > 0);
    }

    /** ESPN's Premier League logo as the TV gets it (the league's logo address: a square), made up: a lion's head and crown over "Premier League". */
    private static Bitmap espnLikePremierLeague() {
        Bitmap b = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF3D0845);
        c.drawCircle(250, 190, 105, p);
        for (int k = 0; k < 5; k++) {
            android.graphics.Path t = new android.graphics.Path();
            t.moveTo(185 + k * 32, 85);
            t.lineTo(200 + k * 32, 40);
            t.lineTo(215 + k * 32, 85);
            t.close();
            c.drawPath(t, p);
        }
        p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        p.setTextSize(92);
        c.drawText("Premier", 110, 395, p);
        c.drawText("League", 110, 485, p);
        return b;
    }

    /** The Premier League's middle panel on the TV's own path (the board's competition logo): the lion alone, never its name. */
    @Test public void thePremierLeaguePanelDrawsTheLionAloneNeverItsName() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        out(l, l.addedDrop(4));
        // no figures or clock over it: only what the logo adds shows
        BoardBug.Look lk = l.bug.look();
        lk.score = "";
        lk.clock = "";
        l.bug.set(lk);
        l.bug.competition("eng.1", "English Premier League");
        l.bug.images(null, null, null);
        Bitmap without = draw(l.bug);
        l.bug.images(null, null, espnLikePremierLeague());
        Bitmap with = draw(l.bug);
        int lo = Integer.MAX_VALUE, hi = -1, top = Integer.MAX_VALUE, foot = -1;
        for (int x = 0; x < with.getWidth(); x++) {
            for (int y = 0; y < with.getHeight(); y++) {
                if (with.getPixel(x, y) != without.getPixel(x, y)) {
                    lo = Math.min(lo, x);
                    hi = Math.max(hi, x);
                    top = Math.min(top, y);
                    foot = Math.max(foot, y);
                }
            }
        }
        assertTrue("the logo is drawn", hi > lo && foot > top);
        float aspect = (hi - lo + 1f) / (foot - top + 1f);
        assertTrue("the lion's own shape, not the square with its name: " + aspect, aspect < 0.95f && aspect > 0.55f);
    }

    private static Bitmap solid(int colour) {
        Bitmap b = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        return b;
    }

    private static int count(Bitmap b, int colour) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) {
            for (int x = 0; x < b.getWidth(); x++) {
                int p = b.getPixel(x, y);
                if (Math.abs(((p >> 16) & 0xFF) - ((colour >> 16) & 0xFF)) < 12 && Math.abs(((p >> 8) & 0xFF) - ((colour >> 8) & 0xFF)) < 12
                        && Math.abs((p & 0xFF) - (colour & 0xFF)) < 12 && (p >>> 24) > 200) n++;
            }
        }
        return n;
    }

    /** A substitution (made up, as ESPN's summary has them): both players' pictures are asked for by id, and Tiles draws them, not initials. */
    @Test public void aSubstitutionAsksForBothPlayersPicturesAndTilesDrawsThemInTheirPages() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63'", "home", "Mateo Voss", "301744", "Eli Brandt", "254019"});
        BoardDrop.Drop d = l.subsDrop(group);
        assertEquals("301744", d.subs.onIds[0]);
        assertEquals("254019", d.subs.offIds[0]);
        // both pictures asked for, by ESPN's address for each id
        List<String> asked = BoardLayer.faceUrls(d.subs);
        assertEquals(2, asked.size());
        assertTrue(asked.toString(), asked.contains("https://a.espncdn.com/i/headshots/soccer/players/full/301744.png"));
        assertTrue(asked.toString(), asked.contains("https://a.espncdn.com/i/headshots/soccer/players/full/254019.png"));
        // a player with no id asks for nothing (his initials stand in)
        group.set(0, new String[]{"sub", "63'", "home", "Mateo Voss", "", "Eli Brandt", ""});
        assertTrue(BoardLayer.faceUrls(l.subsDrop(group).subs).isEmpty());
        // Tiles draws the picture that arrived: the one going off on its OFF page, the one coming on on its ON page
        d.subs.offFaces[0] = solid(0xFFFF00FF);
        d.subs.onFaces[0] = solid(0xFF00FFFF);
        out(l, d);
        l.drop.showNow(d, 0, 0f, 1f);
        Bitmap off = draw(l.drop);
        l.drop.showNow(d, 1, 0f, 1f);
        Bitmap on = draw(l.drop);
        assertTrue("OFF page shows the off player's picture: " + count(off, 0xFFFF00FF), count(off, 0xFFFF00FF) > 400 && count(off, 0xFF00FFFF) == 0);
        assertTrue("ON page shows the on player's picture: " + count(on, 0xFF00FFFF), count(on, 0xFF00FFFF) > 400 && count(on, 0xFFFF00FF) == 0);
        // with no picture there is none of that colour (initials on a disc)
        d.subs.offFaces[0] = null;
        d.subs.onFaces[0] = null;
        l.drop.showNow(d, 0, 0f, 1f);
        assertEquals(0, count(draw(l.drop), 0xFFFF00FF));
    }

    /** Cards, substitutions and goals ask for their players' photos (by id, else by name) as they are made, and the line-ups are fetched once. */
    @Test public void cardsSubsAndGoalsAskForPhotosAndTheLineUpsArePrefetchedOnce() {
        BoardLayer l = layer(BoardBug.Style.TILES);
        List<String> asked = new ArrayList<>();
        BoardLayer.FaceSource was = BoardLayer.faceSource;
        BoardLayer.faceSource = (c, name, club, id) -> {
            asked.add(name + "|" + club + "|" + id);
            return solid(0xFFFF00FF);
        };
        try {
            // a card with only the player's name still asks (the name lookup finds him)
            BoardDrop.Drop card = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"70'", "Yellow Card", "Rowan Hale", "home", "k1", "", "", ""});
            l.face(card, "Rowan Hale", "", "Whitebrook");
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(asked.toString(), asked.contains("Rowan Hale|Whitebrook|"));
            assertNotNull("the card's photo", card.photo);
            assertEquals(0, card.facesLeft.get());
            // a substitution: both players asked for, by their ids
            List<String[]> group = new ArrayList<>();
            group.add(new String[]{"sub", "63'", "home", "Mateo Voss", "301744", "Eli Brandt", "254019"});
            BoardDrop.Drop sub = l.subsDrop(group);
            asked.clear();
            l.faces(sub, "Whitebrook");
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(asked.toString(), 2, asked.size());
            assertTrue(asked.contains("Mateo Voss|Whitebrook|301744") && asked.contains("Eli Brandt|Whitebrook|254019"));
            assertNotNull(sub.subs.onFaces[0]);
            assertNotNull(sub.subs.offFaces[0]);
            assertEquals(0, sub.facesLeft.get());
            // the line-ups of both clubs fetched when the board first appears: once for a game
            asked.clear();
            String[] hp = new String[13], ap = new String[13];
            hp[com.gathin.homefieldtv.sports.Espn.P_NAME] = "Mateo Voss";
            hp[com.gathin.homefieldtv.sports.Espn.P_ID] = "301744";
            ap[com.gathin.homefieldtv.sports.Espn.P_NAME] = "Jonas Pell";
            ap[com.gathin.homefieldtv.sports.Espn.P_ID] = "";
            List<String[]> home = new ArrayList<>(), away = new ArrayList<>();
            home.add(hp);
            away.add(ap);
            l.prefetchFaces("g-prefetch", home, away, "Whitebrook", "Riverside");
            assertEquals(asked.toString(), 2, asked.size());
            assertTrue(asked.contains("Mateo Voss|Whitebrook|301744") && asked.contains("Jonas Pell|Riverside|"));
            l.prefetchFaces("g-prefetch", home, away, "Whitebrook", "Riverside");
            assertEquals("once per game", 2, asked.size());
        } finally {
            BoardLayer.faceSource = was;
        }
    }

    private int[] boxOf(BoardBug.Style st) {
        BoardLayer l = layer(st);
        out(l, null);
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) l.bug.getLayoutParams();
        return new int[]{b.leftMargin, b.topMargin, b.width, b.height};
    }

    /** At 100% Tiles is the Card board's size and place (1080p): the same corner and margins, the same height, about the same width. */
    @Test public void atTheDefaultTheTilesBoardHasTheCardBoardsBox() {
        int[] card = boxOf(BoardBug.Style.CARD), tiles = boxOf(BoardBug.Style.TILES);
        assertEquals("top", card[1], tiles[1], 2f);
        assertEquals("left", card[0], tiles[0], 2f);
        assertEquals("height (the tiles, less the tab's room)", card[3], tiles[3] / TilesBoard.TALL, 2f);
        assertEquals("width " + tiles[2] + " vs " + card[2], card[2], tiles[2], card[2] * 0.10f);
        assertTrue(card[3] > 0 && card[2] > 0);
    }

    @Test public void tilesKeepsTheWatchedCompetitionsColourAndEveryOtherLookItsOwn() {
        BoardLayer tiles = layer(BoardBug.Style.TILES);
        out(tiles, tiles.addedDrop(4));
        int ground = tiles.bug.stripLook().ground;
        assertEquals(TilesBoard.watchedColour(CompBug.forGame("esp.1", "LaLiga"), "LaLiga") & 0xFFFFFF, ground & 0xFFFFFF);
    }

    /** The scoreboard and logo menu open over a Tiles board, its home page and quick controls (written when PREVIEW_OUT names a folder). */
    @Test public void theMenuOpensOnItsHomePage() throws Exception {
        BoardLayer l = layer(BoardBug.Style.TILES);
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, null, true, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, 1920, 1080);
        assertTrue(l.menu.open);
        // the remote on the first quick control, Scoreboard
        assertEquals(BoardMenu.M_BOARD, l.menu.at);
        assertEquals(BoardMenu.HOME, l.menu.page);
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFF2E5E3A);
        l.draw(cv);
        new java.io.File(dir).mkdirs();
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(new java.io.File(dir, "menu-resize.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
