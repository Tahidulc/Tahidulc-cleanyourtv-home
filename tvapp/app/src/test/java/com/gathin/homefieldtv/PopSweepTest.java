package com.gathin.homefieldtv;

import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Looper;
import android.view.View;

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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * With PREVIEW_OUT set: every in-game notification the board says, at 1080p over a pitch, in each pop-up place and look
 * (popping out of the board; on screen in the broadcast look and in the board's own look), on the default scoreboard and
 * where the layout differs (a board at the bottom, a Sky board, the places the family can pick). Made-up clubs and players
 * (Whitebrook v Riverside, a League Cup tie for its green), their photos drawn stand-ins. Each kind is checked to draw.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PopSweepTest {
    private static final int SW = 1920, SH = 1080;
    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        BoardPrefs.setLogoOn(app, false);
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
        BoardOnce.clear();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "sweep-1";
        g.slug = "eng.league_cup";
        g.league = "League Cup";
        g.leagueName = "League Cup";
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

    /** A made-up crest: a shield in two colours. */
    static Bitmap crest(int body, int trim) {
        Bitmap b = Bitmap.createBitmap(120, 140, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path s = new android.graphics.Path();
        s.moveTo(8, 8);
        s.lineTo(112, 8);
        s.lineTo(112, 70);
        s.quadTo(112, 118, 60, 136);
        s.quadTo(8, 118, 8, 70);
        s.close();
        p.setColor(trim);
        c.drawPath(s, p);
        p.setColor(body);
        c.save();
        c.scale(0.84f, 0.84f, 60, 66);
        c.drawPath(s, p);
        c.restore();
        return b;
    }

    /** A made-up player's photo: head and shoulders in his kit on a grey ground. */
    static Bitmap face(int kit, int skin) {
        Bitmap b = Bitmap.createBitmap(200, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFFB9C2CC);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(kit);
        c.drawOval(new android.graphics.RectF(10, 150, 190, 330), p);
        p.setColor(skin);
        c.drawRect(82, 120, 118, 165, p);
        c.drawOval(new android.graphics.RectF(58, 40, 142, 140), p);
        p.setColor(0xFF2B1D14);
        c.drawArc(new android.graphics.RectF(56, 30, 144, 104), 180, 180, true, p);
        return b;
    }

    private static final Bitmap HOME = crest(0xFFC8102E, 0xFFFFFFFF), AWAY = crest(0xFF1B458F, 0xFFF2C230),
            OTHER_A = crest(0xFF2E7D32, 0xFFFFFFFF), OTHER_B = crest(0xFF6A1B9A, 0xFFFFD54F);

    private BoardLayer layer(BoardBug.Style st, boolean top) {
        BoardPrefs.setStyle(app, st);
        BoardPrefs.Place p = BoardPrefs.Place.standard();
        if (!top) p.by = 1f - 0.045f - p.bh;
        BoardPrefs.setPlace(app, "preview", p);
        BoardLayer l = new BoardLayer(tv.get());
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
        l.bug.style(st);
        l.madeUpPictures(HOME, AWAY, crest(0xFF0B7A3E, 0xFFFFFFFF));
        out(l, null);
        return l;
    }

    private void out(BoardLayer l, BoardDrop.Drop d) {
        long now = System.currentTimeMillis();
        l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d, false, false);
        l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        l.layout(0, 0, SW, SH);
    }

    /** Another game's alert as the launcher hands it over (BoardCover.dropOf), both crests with it. */
    private static BoardDrop.Drop other(String chip, String title, String line, int side) {
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.gameId = "sweep-other";
        d.chip = chip;
        d.title = title;
        d.line = line;
        d.side = side;
        d.what = (chip + " " + title + " " + line).trim();
        d.homeCrest = OTHER_A;
        d.awayCrest = OTHER_B;
        d.homeColour = 0xFF2E7D32;
        d.awayColour = 0xFF6A1B9A;
        d.checked = true;
        if ("GOAL".equals(chip)) d.key = d.gameId + "|2-1";
        return d;
    }

    /** Every kind, named, as the board builds it (its photos as they would have come). */
    private static List<Object[]> kinds(BoardLayer l) {
        List<Object[]> out = new ArrayList<>();
        Bitmap smith = face(0xFFC8102E, 0xFFE0AC8A), reyes = face(0xFFC8102E, 0xFF8D5A3B), long_ = face(0xFFC8102E, 0xFFF1C9A5),
                okafor = face(0xFF1B458F, 0xFF6B4226), brandt = face(0xFF1B458F, 0xFFEAC0A0);
        BoardDrop.Drop goal = l.goalDrop(1, "Jordan Smithwick", "23'");
        goal.photo = smith;
        goal.assist = "Theo Reyesmoor";
        goal.assistPhoto = reyes;
        out.add(new Object[]{"goal", goal});
        BoardDrop.Drop pen = l.goalDrop(1, "Jordan Smithwick", "45'+2'");
        pen.mark = "pen";
        pen.photo = smith;
        out.add(new Object[]{"goal-penalty", pen});
        BoardDrop.Drop og = l.goalDrop(1, "Eli Brandt", "71'");
        og.mark = "og";
        og.photo = brandt;
        out.add(new Object[]{"own-goal", og});
        BoardDrop.Drop nophoto = l.goalDrop(2, "Marco Okafor", "88'");
        out.add(new Object[]{"goal-no-photo", nophoto});
        BoardDrop.Drop yellow = l.cardDrop("YELLOW CARD", BoardPrefs.YELLOW, new String[]{"34'", "Yellow Card", "Marco Okafor", "away", "k1", "0"});
        yellow.photo = okafor;
        yellow.side = 2;
        yellow.quickNote = "3rd booking · 12 fouls";
        out.add(new Object[]{"yellow-with-facts", yellow});
        BoardDrop.Drop second = l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"61'", "Red Card", "Eli Brandt", "away", "k2", "0"});
        second.mark = "second yellow";
        second.what = "RED CARD second yellow " + second.line;
        second.photo = brandt;
        out.add(new Object[]{"second-yellow", second});
        BoardDrop.Drop red = l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"77'", "Red Card", "Ari Longfield", "home", "k3", "0"});
        out.add(new Object[]{"red-no-photo", red});
        List<String[]> group = new ArrayList<>();
        group.add(new String[]{"sub", "63", "home", "Theo Reyesmoor", "11", "Ari Longfield", "12"});
        group.add(new String[]{"sub", "63", "home", "Sam Oduya", "13", "Jordan Smithwick", "14"});
        BoardDrop.Drop subs = l.subsDrop(group);
        if (subs != null && subs.subs != null) {
            if (subs.subs.onFaces.length > 0) subs.subs.onFaces[0] = reyes;
            if (subs.subs.offFaces.length > 0) subs.subs.offFaces[0] = long_;
            if (subs.subs.offFaces.length > 1) subs.subs.offFaces[1] = smith;
            subs.quickNote = "4 of 5 subs used";
        }
        out.add(new Object[]{"substitutions", subs});
        BoardDrop.Drop var = new BoardDrop.Drop();
        var.gameId = "sweep-1";
        var.own = true;
        var.chip = "VAR";
        var.colour = VarExplained.CYAN;
        var.title = "No penalty";
        var.line = "Penalty overturned";
        var.pages = new String[][]{{"No penalty", "Penalty overturned"},
                {"Why", "The contact on Smithwick began outside the area, so the decision is a free kick to Whitebrook on the edge of the box."}};
        var.what = "VAR No penalty";
        var.photo = smith;
        var.side = 1;
        out.add(new Object[]{"var-decision", var});
        out.add(new Object[]{"kick-off", l.momentDrop("KICK-OFF", null)});
        out.add(new Object[]{"half-time", l.momentDrop("HALF TIME", "1–0")});
        out.add(new Object[]{"second-half", l.momentDrop("SECOND HALF", "1–0")});
        out.add(new Object[]{"full-time", l.momentDrop("FULL TIME", "2–1")});
        out.add(new Object[]{"added-time", l.addedDrop(4)});
        out.add(new Object[]{"other-goal", other("GOAL", "Eastvale 2 - 1 Northgate", "Ravi Castellan 58'", 1)});
        out.add(new Object[]{"other-half-time", other("HALF TIME", "Eastvale 1 - 0 Northgate", "Half time", 0)});
        out.add(new Object[]{"other-full-time", other("FULL TIME", "Eastvale 2 - 1 Northgate", "Full time", 0)});
        out.add(new Object[]{"other-red", other("RED CARD", "Eastvale 2 - 1 Northgate", "Dario Pellucci 80'", 2)});
        BoardDrop.Drop standouts = new BoardDrop.Drop();
        standouts.gameId = "sweep-1";
        standouts.own = true;
        standouts.chip = "STANDOUTS";
        standouts.title = "Standouts";
        standouts.line = "Jordan Smithwick 8.4";
        standouts.pages = new String[][]{{"Jordan Smithwick", "8.4 · 1 goal"}, {"Marco Okafor", "7.9 · 6 tackles"}, {"Theo Reyesmoor", "7.6 · 1 assist"}};
        standouts.photos = new Bitmap[]{smith, okafor, reyes};
        standouts.what = "STANDOUTS";
        standouts.checked = true;
        out.add(new Object[]{"standouts", standouts});
        BoardDrop.Drop spot = new BoardDrop.Drop();
        spot.gameId = "sweep-1";
        spot.own = true;
        spot.chip = "PLAYER SPOTLIGHT";
        spot.title = "Jordan Smithwick";
        spot.line = "6 goals in his last 5 games";
        spot.pages = new String[][]{{"Jordan Smithwick", "6 goals in his last 5 games"}};
        spot.photo = smith;
        spot.side = 1;
        spot.what = "PLAYER SPOTLIGHT Jordan Smithwick";
        spot.checked = true;
        out.add(new Object[]{"spotlight", spot});
        BoardDrop.Drop predict = new BoardDrop.Drop();
        predict.gameId = "sweep-1";
        predict.own = true;
        predict.chip = "PREDICTIONS";
        predict.title = "Family predictions";
        predict.line = "Sam: 2-1 · Alex: 1-1";
        predict.pages = new String[][]{{"Sam", "2-1 Whitebrook"}, {"Alex", "1-1"}, {"Jo", "0-2 Riverside"}};
        predict.what = "PREDICTIONS";
        predict.checked = true;
        out.add(new Object[]{"family-predictions", predict});
        return out;
    }

    private static void pitch(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(0xFF2E7A38);
        p.setColor(0xFF2A7134);
        for (int i = 0; i < 12; i += 2) c.drawRect(i * SW / 12f, 0, (i + 1) * SW / 12f, SH, p);
        p.setColor(0xFFDEECDE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5);
        c.drawLine(SW / 2f, 0, SW / 2f, SH, p);
        c.drawCircle(SW / 2f, SH / 2f, 190, p);
    }

    private void shoot(BoardLayer l, File to) throws Exception {
        Bitmap frame = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(frame);
        pitch(c);
        l.draw(c);
        try (FileOutputStream f = new FileOutputStream(to)) {
            frame.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
        frame.recycle();
    }

    /** One look and place: every kind in turn on its own board (a new board each, as each pop-up is said once). */
    private void every(String folder, String mode, String look, String place, BoardBug.Style st, boolean top) throws Exception {
        File dir = new File(System.getProperty("preview.out", ""), folder);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        BoardPrefs.setNotifyMode(app, mode);
        if (look != null) BoardPrefs.setNotifyLook(app, look);
        if (place != null) BoardPrefs.setNotifyPlace(app, top, place);
        int n = 0;
        for (int i = 0; ; i++) {
            BoardOnce.clear();
            BoardLayer l = layer(st, top);
            List<Object[]> all = kinds(l);
            if (i >= all.size()) break;
            Object[] k = all.get(i);
            BoardDrop.Drop d = (BoardDrop.Drop) k[1];
            if (d == null) continue;
            out(l, d);
            shoot(l, new File(dir, String.format(Locale.ROOT, "%02d-%s.png", i + 1, k[0])));
            n++;
        }
        assertTrue(n > 20);
    }

    @Test public void previews() throws Exception {
        if (System.getProperty("preview.out", "").isEmpty()) return;
        BoardBug.Style def = BoardBug.Style.COMPETITION;
        // the default: popping out of the board (the default scoreboard at the top left)
        every("out-default", PopUps.OUT, null, null, def, true);
        // on screen, the broadcast look (the default look), its default place for a board at the top and at the bottom
        every("screen-broadcast", PopUps.SCREEN, PopUps.LOOK_BROADCAST, null, def, true);
        every("screen-broadcast-board-bottom", PopUps.SCREEN, PopUps.LOOK_BROADCAST, null, def, false);
        // on screen, Match my scoreboard
        every("screen-board-look", PopUps.SCREEN, PopUps.LOOK_BOARD, null, def, true);
        // a Sky board, which lays its pop-ups out its own way
        every("out-sky-stack", PopUps.OUT, null, null, BoardBug.Style.SKY_STACK, true);
        every("screen-broadcast-sky-stack", PopUps.SCREEN, PopUps.LOOK_BROADCAST, null, BoardBug.Style.SKY_STACK, true);
        // the places the family can pick, a goal and a substitution in each (the broadcast look)
        for (String place : new String[]{PopUps.UNDER, PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_RIGHT, PopUps.CORNER, PopUps.LOWER_THIRD}) {
            File dir = new File(System.getProperty("preview.out", ""), "places");
            assertTrue(dir.isDirectory() || dir.mkdirs());
            BoardPrefs.setNotifyMode(app, PopUps.SCREEN);
            BoardPrefs.setNotifyLook(app, PopUps.LOOK_BROADCAST);
            BoardPrefs.setNotifyPlace(app, true, place);
            for (int i : new int[]{0, 7}) {
                BoardOnce.clear();
                BoardLayer l = layer(def, true);
                Object[] k = kinds(l).get(i);
                out(l, (BoardDrop.Drop) k[1]);
                shoot(l, new File(dir, place + "-" + k[0] + ".png"));
            }
        }
    }
}
