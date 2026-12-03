package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What pops out of a Tiles board: joined to it with no gap, as high as the middle panel and in line with it, its outer
 * corners the tiles', coming out from behind the right tile and going back the same way, in the colour of the competition
 * being watched, every kind of alert the board says (a goal, another game's score, a substitution's two players, yellow and
 * red cards, VAR, added time, half and full time) with its player standing up out of the strip where the kind has one.
 * Pictures only when PREVIEW_OUT names a folder. Made-up players (silhouettes) and stand-in crests and logo: nobody's own.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class TilesAlertPreviewTest {
    private static Game game() {
        Game g = new Game();
        g.id = "preview-tiles-alert";
        g.home = "OTH";
        g.away = "ERS";
        g.homeName = "Other Town";
        g.awayName = "Elsewhere";
        g.homeColor = "1b458f";
        g.awayColor = "c8102e";
        g.homeScore = 1;
        g.awayScore = 0;
        return g;
    }

    private static Bitmap disc(int colour, int size) {
        // a shield-shaped stand-in crest (no circle): the crests are drawn bare now
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path sh = new android.graphics.Path();
        sh.moveTo(size * 0.12f, size * 0.08f);
        sh.lineTo(size * 0.88f, size * 0.08f);
        sh.lineTo(size * 0.88f, size * 0.55f);
        sh.quadTo(size * 0.88f, size * 0.85f, size * 0.5f, size * 0.96f);
        sh.quadTo(size * 0.12f, size * 0.85f, size * 0.12f, size * 0.55f);
        sh.close();
        p.setColor(0xFFFFFFFF);
        c.drawPath(sh, p);
        p.setColor(colour);
        c.save();
        c.scale(0.8f, 0.8f, size / 2f, size * 0.45f);
        c.drawPath(sh, p);
        c.restore();
        return b;
    }

    private static Bitmap logo(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.12f);
        c.drawCircle(size / 2f, size / 2f, size * 0.36f, p);
        return b;
    }

    /** A made-up player: head and shoulders in a colour (no one's picture). */
    static Bitmap silhouette(int colour) {
        Bitmap b = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        c.drawCircle(100, 80, 56, p);
        c.drawRoundRect(10, 150, 190, 262, 60, 60, p);
        return b;
    }

    /** The alerts the board says, as it builds them, made-up players with silhouettes for pictures. */
    static List<ScoreBoard.Drop> kinds(boolean pictures) {
        Game g = game();
        List<ScoreBoard.Drop> out = new ArrayList<>();
        ScoreBoard.Drop goal = ScoreBoard.goalDrop(g, new String[]{"k-goal", "Rowan Hale", "63'", "home", ""});
        goal.title = "Other Town 1–0 Elsewhere";
        // another game's score: an alert from the feed, not this game's own caption
        ScoreBoard.Drop other = ScoreBoard.drop(new Events.Alert("goal", "A|1", "GOAL · Harbour 2–1 Northfield", "Mateo Voss 77'", g));
        ScoreBoard.Drop yellow = ScoreBoard.yellowDrop(g, new String[]{"34'", "Yellow Card", "Rowan Hale", "home"}, 0);
        ScoreBoard.Drop red = ScoreBoard.drop(new Events.Alert("red", "R|1", "RED CARD · Eli Brandt", "Eli Brandt 61'", g));
        ScoreBoard.Drop sub = ScoreBoard.subDrop(g, Collections.singletonList(new String[]{"sub", "63", "1", "Mateo Voss", "11", "Eli Brandt", "12"}));
        if (pictures) {
            goal.photo = silhouette(0xFF1B458F);
            other.photo = silhouette(0xFF7A3E8E);
            yellow.photo = silhouette(0xFFB89B1E);
            red.photo = silhouette(0xFFC8102E);
            sub.subs.offFaces = new Bitmap[]{silhouette(0xFF808890)};
            sub.subs.onFaces = new Bitmap[]{silhouette(0xFF1B458F)};
        }
        out.add(goal);
        out.add(other);
        out.add(sub);
        out.add(yellow);
        out.add(red);
        out.add(ScoreBoard.drop(new Events.Alert("ht", "H|1", "HALF TIME · Other Town 1–0 Elsewhere", "", g)));
        out.add(ScoreBoard.drop(new Events.Alert("ft", "F|1", "FULL TIME · Other Town 2–1 Elsewhere", "", g)));
        out.add(ScoreBoard.drop(new Events.Alert("var", "V|1", "VAR · Goal checked", "Checking for offside", g)));
        out.add(ScoreBoard.addedDrop(g, "+4"));
        return out;
    }

    /** A Tiles (or other) board for a watched game and a pop-out joined to it, out this far (0 in, 1 out). */
    static final class Scene {
        final OverlayBug bug;
        final FrameLayout broot;
        final int bh, bw;
        final Context ctx;
        final OverlayBug.Style style;
        /** The widest its pop-out may be (the room beside the board). */
        int maxW = 900;

        Scene(Context ctx, OverlayBug.Style style, String slug, String name, int boardH) {
            this.ctx = ctx;
            this.style = style;
            bh = boardH;
            bug = new OverlayBug(ctx);
            bug.style(style);
            bug.competition(slug, name);
            bug.names("Whitebrook", "Riverside");
            bug.crests(disc(0xFF1B458F, 160), disc(0xFFC8102E, 160), logo(200));
            broot = new FrameLayout(ctx);
            broot.addView(bug, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, bh));
            OverlayBug.Look l = new OverlayBug.Look();
            l.home = "WHI";
            l.away = "RIV";
            l.score = "2–1";
            l.clock = "61:20";
            l.live = true;
            l.homeColour = 0xFF1B458F;
            l.awayColour = 0xFFC8102E;
            l.homeBody = 0xFFFFFFFF;
            l.homeAlt = 0xFF1B458F;
            l.awayBody = 0xFFC8102E;
            bug.set(l);
            bug.animAt(100_000L);
            bug.shownAt(1f);
            broot.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
            broot.layout(0, 0, broot.getMeasuredWidth(), bh);
            bw = bug.getWidth();
        }

        boolean tiles() {
            return bug.kind() == CompBug.Kind.TILES;
        }

        float unit() {
            return tiles() ? bh / TilesBoard.TALL : bh / Math.max(1f, bug.tall());
        }

        /** How far the cut-out stands up above the strip, the room above the board being room px. */
        int up(int room) {
            return tiles() ? TilesBoard.standUp(TilesBoard.join(unit()).height, room) : 0;
        }

        /** The strip's view for a drop as the board lays it out: {left, top, width, height, head}; and the view itself. */
        BoardDrop strip;
        FrameLayout sroot;
        int[] at;

        void layoutDrop(ScoreBoard.Drop d, int page, int room) {
            OverlayBug.StripLook sl = bug.stripLook();
            float u = unit();
            TilesBoard.Join j = TilesBoard.join(u);
            int tuck = tiles() ? Math.round(j.plug) : Math.round(bh * sl.round) + 1;
            boolean pictured = d.photo != null || d.subs != null;
            int head = pictured ? up(room) : 0;
            int height = tiles() ? Math.round(j.height) : bh, top = tiles() ? Math.round(j.top) : 0;
            strip = new BoardDrop(ctx);
            strip.place(sl, u * ScoreBoard.TEXT, tuck, false, head);
            int w = strip.widthFor(d, height, maxW);
            sroot = new FrameLayout(ctx);
            sroot.addView(strip, new FrameLayout.LayoutParams(w, height + head));
            strip.showNow(d, page, 0f, 1f);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
            int left = (tiles() ? Math.round(TilesBoard.stripLeft(bw, u)) : bw) - tuck;
            at = new int[]{left, top - head, w, height + head, head};
        }

        /** The board and its pop-out out this far, on a picture (the strip under the board). */
        Bitmap draw(ScoreBoard.Drop d, int page, float out, int picW, int room) {
            layoutDrop(d, page, room);
            strip.showNow(d, page, 0f, out);
            sroot.measure(View.MeasureSpec.makeMeasureSpec(at[2], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(at[3], View.MeasureSpec.EXACTLY));
            sroot.layout(0, 0, at[2], at[3]);
            Bitmap b = Bitmap.createBitmap(picW, bh + room + 8, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.translate(0, room);
            cv.save();
            cv.translate(at[0], at[1]);
            sroot.draw(cv);
            cv.restore();
            bug.draw(cv);
            return b;
        }
    }

    private static boolean drawnIn(Bitmap b, int x0, int y0, int x1, int y1) {
        for (int y = Math.max(0, y0); y < Math.min(b.getHeight(), y1); y++) {
            for (int x = Math.max(0, x0); x < Math.min(b.getWidth(), x1); x += 2) if ((b.getPixel(x, y) >>> 24) > 0x60) return true;
        }
        return false;
    }

    @Test
    public void aTilesPopOutIsJoinedToTheBoardInTheWatchedCompetitionsColour() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 120, room = 70;
        String[][] watched = {{"esp.1", "Spanish LaLiga"}, {"eng.1", "English Premier League"}};
        Bitmap[] rows = new Bitmap[watched.length];
        for (int i = 0; i < watched.length; i++) {
            Scene sc = new Scene(ctx, OverlayBug.Style.TILES, watched[i][0], watched[i][1], bh);
            ScoreBoard.Drop d = ScoreBoard.addedDrop(game(), "+4");
            rows[i] = sc.draw(d, 0, 1f, sc.at == null ? 900 : 900, room);
            assertEquals(TilesBoard.watchedColour(CompBug.forGame(watched[i][0], watched[i][1]), watched[i][1]), sc.bug.stripLook().ground);
            TilesBoard.Join j = TilesBoard.join(bh / TilesBoard.TALL);
            // joined: the strip's visible edge is the tile's right edge (the board's right less the shadow's room), within a pixel
            assertEquals(sc.bw - j.tileInset, sc.at[0] + Math.round(j.plug), 1.5f);
            // as high as the middle panel, in line with it
            assertEquals(Math.round(j.height), sc.at[3] - sc.at[4]);
            assertEquals(Math.round(j.top), sc.at[1] + sc.at[4]);
            // its corners the board's, no bar on its end
            assertEquals(TilesBoard.RADIUS * bh / TilesBoard.TALL, sc.bug.stripLook().round * (sc.at[3] - sc.at[4]), 0.5f);
            assertTrue(sc.bug.stripLook().flush);
        }
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        int gap = 36, w = 0;
        for (Bitmap b : rows) w = Math.max(w, b.getWidth());
        Bitmap all = Bitmap.createBitmap(w + gap * 2, rows.length * (rows[0].getHeight() + gap) + gap, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(all);
        cv.drawColor(0xFF2E5E3A);
        for (int i = 0; i < rows.length; i++) cv.drawBitmap(rows[i], gap, gap + i * (rows[0].getHeight() + gap), null);
        new File(out).mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(out, "tiles-alert.png"))) {
            all.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    @Test
    public void everyKindOfAlertDrawsOnTilesAndOnTheDefaultLookTheSame() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 120, room = 70;
        List<String> tilesShown = new ArrayList<>(), classicShown = new ArrayList<>();
        int pictured = 0;
        for (OverlayBug.Style st : new OverlayBug.Style[]{OverlayBug.Style.TILES, OverlayBug.Style.CLASSIC}) {
            Scene sc = new Scene(ctx, st, "esp.1", "Spanish LaLiga", bh);
            for (ScoreBoard.Drop d : kinds(true)) {
                assertNotNull(d);
                Bitmap b = sc.draw(d, 0, 1f, 1100, room);
                int stripTop = room + sc.at[1] + sc.at[4];
                // drawn: the strip's body past the board's end
                boolean shown = drawnIn(b, sc.bw + 10, stripTop + 4, sc.bw + 20, stripTop + 10);
                (st == OverlayBug.Style.TILES ? tilesShown : classicShown).add(d.chip + (shown ? "" : "!"));
                assertTrue(st + " " + d.chip + " is shown", shown);
                if (st == OverlayBug.Style.TILES && (d.photo != null || d.subs != null)) {
                    pictured++;
                    // the player stands up out of the strip: drawn above its top edge, in its near end just after the tile
                    int up = sc.up(room);
                    assertTrue(d.chip + ": room for the player", up > 0);
                    assertTrue(d.chip + ": the player stands up", drawnIn(b, sc.bw, stripTop - up + 2, sc.bw + 220, stripTop - 2));
                    if (d.subs != null) {
                        // both players: its OFF page and its ON page each with theirs
                        assertEquals(2, d.subs.pages());
                        Bitmap on = sc.draw(d, 1, 1f, 1100, room);
                        assertTrue("the player coming on", drawnIn(on, sc.bw, stripTop - up + 2, sc.bw + 220, stripTop - 2));
                    }
                }
            }
        }
        // the same set of alerts on both
        assertEquals(tilesShown, classicShown);
        assertTrue(tilesShown.toString().contains("ADDED TIME") && tilesShown.toString().contains("YELLOW CARD"));
        // goal, another game's score, a substitution, yellow, red
        assertEquals(5, pictured);
    }

    private static final String LONG = "Bartholomew Featherstonehaugh-Wetherby";

    /** Every kind of alert with a very long name: the words fit inside the strip, and the logo never covers them. */
    @Test
    public void aLongNameFitsInsideATilesPopOutAndTheLogoNeverCoversIt() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 120, room = 70;
        Game g = game();
        g.homeName = "Wolverhampton Wanderers";
        g.awayName = "Brighton and Hove Albion";
        List<ScoreBoard.Drop> all = new ArrayList<>();
        ScoreBoard.Drop goal = ScoreBoard.goalDrop(g, new String[]{"k-goal", LONG, "63'", "home", ""});
        goal.photo = silhouette(0xFF1B458F);
        all.add(goal);
        all.add(ScoreBoard.drop(new Events.Alert("goal", "A|1", "GOAL \u00b7 Wolverhampton Wanderers 2\u20131 Brighton and Hove Albion", LONG + " 77'", g)));
        all.add(ScoreBoard.yellowDrop(g, new String[]{"34'", "Yellow Card", LONG, "home"}, 0));
        all.add(ScoreBoard.drop(new Events.Alert("red", "R|1", "RED CARD \u00b7 " + LONG, LONG + " 61'", g)));
        ScoreBoard.Drop sub = ScoreBoard.subDrop(g, Collections.singletonList(new String[]{"sub", "63", "1", LONG, "11", LONG + " Junior", "12"}));
        sub.subs.offFaces = new Bitmap[]{silhouette(0xFF808890)};
        sub.subs.onFaces = new Bitmap[]{silhouette(0xFF1B458F)};
        all.add(sub);
        all.add(ScoreBoard.drop(new Events.Alert("var", "V|1", "VAR \u00b7 Goal checked", "Checking " + LONG + " for offside", g)));
        all.add(ScoreBoard.addedDrop(g, "+4"));
        int logos = 0, none = 0;
        for (int maxW : new int[]{640, 900}) {
            Scene sc = new Scene(ctx, OverlayBug.Style.TILES, "eng.1", "English Premier League", bh);
            sc.maxW = maxW;
            for (ScoreBoard.Drop d : all) {
                for (int page = 0; page < BoardDrop.pages(d); page++) {
                    sc.draw(d, page, 1f, 1100, room);
                    String name = d.chip + " page " + page + " in " + maxW;
                    float end = sc.strip.wordsEnd();
                    android.graphics.RectF mark = sc.strip.markDrawn();
                    // the words end inside the strip, short of its far end, however long the name
                    assertTrue(name + ": words end " + end + " of " + sc.at[2], end >= 0f && end <= sc.at[2] - 1f);
                    assertTrue(name + ": no wider than its room " + sc.at[2], sc.at[2] <= maxW);
                    // the logo has a place of its own: it never covers the words
                    if (!mark.isEmpty()) {
                        logos++;
                        assertTrue(name + ": logo at " + mark.left + " words to " + end, mark.left >= end - 0.5f);
                    } else {
                        none++;
                    }
                }
            }
        }
        assertTrue("the logo is shown where there is room: " + logos, logos > 0);
        assertTrue("and left out where there is not: " + none, none > 0);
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

    /** A substitution (made up, as FotMob's match data has them): both players' ids are read, and Tiles draws their pictures, not initials. */
    @Test
    public void aSubstitutionKeepsBothPlayersIdsAndTilesDrawsTheirPictures() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        Game g = game();
        // {type, minute, home ("1"), on, on id, off, off id}
        ScoreBoard.Drop d = ScoreBoard.subDrop(g, Collections.singletonList(new String[]{"Substitution", "63", "1", "Mateo Voss", "301744", "Eli Brandt", "254019"}));
        assertEquals("301744", d.subs.onIds[0]);
        assertEquals("254019", d.subs.offIds[0]);
        d.subs.offFaces[0] = solid(0xFFFF00FF);
        d.subs.onFaces[0] = solid(0xFF00FFFF);
        Scene sc = new Scene(ctx, OverlayBug.Style.TILES, "eng.1", "English Premier League", 120);
        Bitmap off = sc.draw(d, 0, 1f, 1100, 70), on = sc.draw(d, 1, 1f, 1100, 70);
        assertTrue("OFF page: " + count(off, 0xFFFF00FF), count(off, 0xFFFF00FF) > 300 && count(off, 0xFF00FFFF) == 0);
        assertTrue("ON page: " + count(on, 0xFF00FFFF), count(on, 0xFF00FFFF) > 300 && count(on, 0xFFFF00FF) == 0);
    }

    /** A close of a board already gone leaves it not closing (a stuck flag kept the next show from opening it); one left half way is seen. */
    @Test
    public void aCloseWhenAlreadyGoneLeavesTheBoardNotClosingAndAHalfWayOneIsSeen() {
        Context ctx = RuntimeEnvironment.getApplication();
        Scene s = new Scene(ctx, OverlayBug.Style.TILES, "eng.1", "English Premier League", 240);
        s.bug.shownAt(0f);
        boolean[] ran = {false};
        s.bug.close(() -> ran[0] = true);
        assertTrue(ran[0]);
        assertFalse(s.bug.closing());
        s.bug.shownAt(0.4f);
        assertTrue(s.bug.stuck());
        s.bug.shownAt(1f);
        assertFalse(s.bug.stuck());
    }

    /** At 100% Tiles is as high as the Card board and about as wide (the phone's: the same place follows from the same size). */
    @Test
    public void atTheDefaultTheTilesBoardIsTheCardBoardsSize() {
        Context ctx = RuntimeEnvironment.getApplication();
        int row = 120;
        Scene card = new Scene(ctx, OverlayBug.Style.CARD, "eng.1", "English Premier League", Math.round(row * OverlayBug.Style.CARD.tall));
        Scene tiles = new Scene(ctx, OverlayBug.Style.TILES, "eng.1", "English Premier League", Math.round(row * OverlayBug.Style.CARD.tall * TilesBoard.TALL));
        // the same height factor, so the same height at the same size setting
        assertEquals(card.bh, tiles.bh / TilesBoard.TALL, 2f);
        // about the same width (a tenth)
        assertEquals("width " + tiles.bw + " vs " + card.bw, card.bw, tiles.bw, card.bw * 0.10f);
        assertTrue(card.bw > 0 && tiles.bw > 0);
    }

    /** Tiles' alerts on a contact sheet: a goal, another game's score, a substitution (off, on), yellow and red; silhouettes. */
    @Test
    public void theAlertsContactSheet() throws Exception {
        String out = System.getProperty("preview.out", "");
        Context ctx = RuntimeEnvironment.getApplication();
        int bh = 130, room = 80;
        Scene sc = new Scene(ctx, OverlayBug.Style.TILES, "eng.1", "English Premier League", bh);
        List<String> names = new ArrayList<>();
        List<Bitmap> rows = new ArrayList<>();
        List<ScoreBoard.Drop> all = kinds(true);
        int[] pick = {0, 1, 2, 2, 3, 4};
        for (int i = 0; i < pick.length; i++) {
            ScoreBoard.Drop d = all.get(pick[i]);
            names.add(i == 0 ? "Goal  [stand-in photo; real: name lookup (TheSportsDB), or his id's picture]" : i == 1 ? "Another game's score  [stand-in; real: name lookup]" : i == 2 ? "Substitution: off  [stand-in; real: his id's picture (FotMob), else name lookup]" : i == 3 ? "Substitution: on  [stand-in; real: his id's picture (FotMob), else name lookup]" : i == 4 ? "Yellow card  [stand-in; real: his id's picture (FotMob / ESPN), else name lookup]" : "Red card  [stand-in; real: his id's picture (FotMob / ESPN), else name lookup]");
            rows.add(sc.draw(d, i == 3 ? 1 : 0, 1f, 1500, room));
        }
        if (out.isEmpty()) return;
        int gap = 28, label = 26, h = rows.get(0).getHeight();
        Bitmap sheet = Bitmap.createBitmap(1500 + gap * 2, rows.size() * (h + label + gap) + gap, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(sheet);
        cv.drawColor(0xFF2E5E3A);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xDDFFFFFF);
        p.setTextSize(20);
        for (int i = 0; i < rows.size(); i++) {
            int y = gap + i * (h + label + gap);
            cv.drawText(names.get(i), gap, y + 18, p);
            cv.drawBitmap(rows.get(i), gap, y + label, null);
        }
        new File(out).mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(out, "tiles-alerts-all.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    /** The pop-out coming out from behind the right tile and going back the same way, frame by frame (30 a second). */
    @Test
    public void thePopOutComesOutAndGoesBack() throws Exception {
        String out = System.getProperty("preview.out", "");
        Context ctx = RuntimeEnvironment.getApplication();
        Scene sc = new Scene(ctx, OverlayBug.Style.TILES, "esp.1", "Spanish LaLiga", 150);
        ScoreBoard.Drop d = ScoreBoard.addedDrop(game(), "+4");
        int room = 20, picW = 1000, pad = 60;
        int n = 0, lead = 8, slide = 12, hold = 36, tail = 8;
        Bitmap first = null, mid = null;
        for (int i = 0; i < lead + slide + hold + slide + tail; i++) {
            float f = i < lead ? 0f : i < lead + slide ? (i - lead + 1) / (float) slide : i < lead + slide + hold ? 1f
                    : i < lead + slide + hold + slide ? 1f - (i - lead - slide - hold + 1) / (float) slide : 0f;
            float e = 1f - (1f - f) * (1f - f) * (1f - f);
            Bitmap b = sc.draw(d, 0, f > 0f && f < 1f ? e : f, picW, room);
            if (i == lead + slide / 2) mid = b;
            if (i == 0) first = b;
            if (out.isEmpty()) continue;
            Bitmap frame = Bitmap.createBitmap(picW + pad * 2, b.getHeight() + pad * 2, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(frame);
            cv.drawColor(0xFF2E5E3A);
            cv.drawBitmap(b, pad, pad, null);
            File to = new File(out, String.format("alert/a%04d.png", n++));
            to.getParentFile().mkdirs();
            try (FileOutputStream fo = new FileOutputStream(to)) {
                frame.compress(Bitmap.CompressFormat.PNG, 100, fo);
            }
        }
        assertTrue(first.getWidth() > 0 && mid.getWidth() > 0);
    }
}
