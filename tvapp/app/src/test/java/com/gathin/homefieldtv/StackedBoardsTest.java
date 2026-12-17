package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AddedTime;
import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FullTimeSkin;
import com.gathin.broadcast.KitBoards;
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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Collections;
import java.util.Locale;

/**
 * The stacked boards on Homefield TV (Holographic Cyber Glass, Swiss Minimalist): offered by name with the kit boards, given the kit
 * boards' data, as wide whatever the clock, the minutes added, a goal or a red card says, laid out from the width and
 * height they are drawn at (the menu's Width and Height), their glass drawn once and not again for a clock's tick.
 * With PREVIEW_OUT set, pictures for the family into a folder a style (made-up clubs, crests and competition icon):
 * a red home side v a sky-blue away side at 45:00 +6 on a pitch, the board stretched wide and short and narrow and tall,
 * another competition, a red card, and a pop-up on screen and a pop-out in its look.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class StackedBoardsTest {
    /** The stacked boards, and the folder name each one's previews go in. */
    static final BoardBug.Style[] STYLES = {BoardBug.Style.CYBER_GLASS, BoardBug.Style.SWISS, BoardBug.Style.SKY_STUDIO, BoardBug.Style.TNT_PRIME, BoardBug.Style.LIQUID_GLASS, BoardBug.Style.BROADCAST_SATIN};
    static final String[] FOLDERS = {"cyber-glass", "swiss", "styles4/sky-sports-studio", "styles4/tnt-sports-primetime", "styles4/apple-tvos-liquid-glass", "styles4/official-broadcast-satin"};
    static final String[] LABELS = {"Holographic Cyber Glass", "Swiss Minimalist", "Sky Sports Studio", "TNT Sports Primetime", "Apple tvOS Liquid Glass", "Official Broadcast Satin"};
    private static final int SW = 1920, SH = 1080;

    private ActivityController<TvActivity> tv;
    private Context app;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
        tv = null;
        Exec.inline = false;
    }

    @Test public void theyAreOfferedByNameAsKitBoards() {
        for (int i = 0; i < STYLES.length; i++) {
            BoardBug.Style s = STYLES[i];
            assertEquals(LABELS[i], s.label);
            assertSame(s, BoardBug.Style.of(s.name()));
            assertTrue(java.util.Arrays.asList(BoardPrefs.looks()).contains(s));
            BoardPrefs.setStyle(app, s);
            assertSame(s, BoardPrefs.style(app));
            assertTrue(s.kind.kitted());
            assertTrue(KitBoards.is(s.kind));
            assertTrue(AddedTime.drawsOwn(s.kind));
            FullTimeSkin.Skin skin = FullTimeSkin.of(s.name(), CompBug.Kind.PL);
            assertTrue(skin.kits && skin.mark);
            assertFalse(FullTimeSkin.DEFAULT.equals(skin.id));
            assertFalse("classic".equals(LowerThird.skin(s.name(), CompBug.Kind.PL, "eng.1", "Premier League").key));
        }
    }

    @Test public void aClockTickAGoalOrARedCardNeverLaysThemOutAgain() {
        Context ctx = app;
        for (BoardBug.Style s : STYLES) {
            BoardBug b = board(ctx, s, "eng.1", "Premier League");
            b.set(look("01:30", "", "0–0", 0, 0));
            int bh = Math.round(60 * b.tall()), w = b.natural(bh);
            FrameLayout root = new FrameLayout(ctx);
            root.addView(b, new FrameLayout.LayoutParams(w, bh));
            root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1920, 1080);
            String[][] cases = {{"01:31", "", "0–0"}, {"44:59", "", "1–0"}, {"45:00", "+6", "1–0"}, {"88:08", "+10", "10–11"}, {"HT", "", "2–2"}};
            for (String[] c : cases) {
                b.set(look(c[0], c[1], c[2], 1, 2));
                assertEquals(s + " " + c[0], w, b.natural(bh));
                assertFalse(s + " " + c[0], b.isLayoutRequested());
            }
        }
    }

    /** Pure: the stacked boards' sums (StackedBoard): taller or wider, everything in it grows with that side alone. */
    @Test public void theirLayoutFollowsTheirWidthAndHeight() {
        com.gathin.broadcast.StackedBoard.Geo a = com.gathin.broadcast.StackedBoard.geo(400, 150, 0.045f, 0.075f);
        com.gathin.broadcast.StackedBoard.Geo tall = com.gathin.broadcast.StackedBoard.geo(400, 300, 0.045f, 0.075f);
        com.gathin.broadcast.StackedBoard.Geo wide = com.gathin.broadcast.StackedBoard.geo(800, 150, 0.045f, 0.075f);
        assertTrue(tall.rowH > a.rowH * 1.9f && tall.codeSize > a.codeSize * 1.9f);
        assertEquals(a.rowH, wide.rowH, 1e-3f);
        assertTrue(wide.codeR - wide.codeL > (a.codeR - a.codeL) + 350f);
    }

    // ---- previews ---------------------------------------------------------------------------------------------------

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        for (int i = 0; i < STYLES.length; i++) {
            BoardBug.Style s = STYLES[i];
            File out = new File(dir, FOLDERS[i]);
            assertTrue(out.isDirectory() || out.mkdirs());
            int bh = 150;
            // (a) the Premier League, a red home side v a sky-blue away side, 45:00 +6
            BoardBug pl = premier(s);
            int w = pl.natural(bh);
            save(onPitch(drawn(pl, w, bh)), new File(out, "a-premier-league-45-00-plus-6.png"));
            // (b) stretched wide and short, narrow and tall (the menu's Width and Height, each alone)
            save(onPitch(drawn(premier(s), Math.round(w * 1.8f), Math.round(bh * 0.6f))), new File(out, "b-wide-short.png"));
            save(onPitch(drawn(premier(s), Math.round(w * 0.8f), Math.round(bh * 1.7f))), new File(out, "b-narrow-tall.png"));
            save(onPitch(drawn(premier(s), Math.round(w * 0.45f), Math.round(bh * 0.5f))), new File(out, "b-small.png"));
            // (c) the Champions League: its own colour on the header
            BoardBug ucl = board(app, s, "uefa.champions", "UEFA Champions League");
            ucl.set(look("67:12", "", "2–1", 0, 0));
            save(onPitch(drawn(ucl, ucl.natural(bh), bh)), new File(out, "c-champions-league.png"));
            BoardBug efl = board(app, s, "eng.league_cup", "Carabao Cup");
            efl.set(look("ET 101:12", "", "1–1", 0, 0));
            save(onPitch(drawn(efl, efl.natural(bh), bh)), new File(out, "c-league-cup.png"));
            // (e) red cards: one for the home side, two for the away side
            BoardBug red = premier(s);
            red.set(look("45:00", "+6", "1–0", 1, 2));
            save(onPitch(drawn(red, w, bh)), new File(out, "e-red-cards.png"));
            // a white kit and a two-figure score
            BoardBug white = board(app, s, "eng.1", "Premier League");
            BoardBug.Look wl = look("88:59", "+10", "10–11", 0, 0);
            wl.homeBody = 0xFFF4F5FA;
            wl.homeAlt = 0xFF1B458F;
            white.set(wl);
            save(onPitch(drawn(white, white.natural(bh), bh)), new File(out, "f-white-kit-two-figures.png"));
            // (d) a pop-up on screen in the board's look, and a pop-out from the board
            popUps(s, out);
        }
        overview(new File(dir, "styles4"));
    }

    /** One sheet of every stacked board side by side (the same game, 45:00 +6), each named under it. */
    private void overview(File out) throws Exception {
        assertTrue(out.isDirectory() || out.mkdirs());
        int bh = 150, cols = 3, rows = (STYLES.length + cols - 1) / cols, cw = 560, ch = 300;
        Bitmap sheet = Bitmap.createBitmap(cw * cols, ch * rows, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sheet);
        c.drawColor(0xFF2E7A38);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2A7134);
        for (int x = 0; x < sheet.getWidth(); x += 120) c.drawRect(x, 0, x + 60, sheet.getHeight(), p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(22f);
        p.setFakeBoldText(true);
        p.setShadowLayer(3f, 0f, 1f, 0xCC000000);
        for (int i = 0; i < STYLES.length; i++) {
            BoardBug b = premier(STYLES[i]);
            Bitmap one = drawn(b, b.natural(bh), bh);
            int x = (i % cols) * cw, y = (i / cols) * ch;
            c.drawBitmap(one, x + (cw - one.getWidth()) / 2f, y + 30, null);
            c.drawText(LABELS[i], x + (cw - p.measureText(LABELS[i])) / 2f, y + ch - 50, p);
        }
        try (FileOutputStream o = new FileOutputStream(new File(out, "overview.jpg"))) {
            sheet.compress(Bitmap.CompressFormat.JPEG, 92, o);
        }
    }

    private BoardBug premier(BoardBug.Style s) {
        BoardBug b = board(app, s, "eng.1", "Premier League");
        b.set(look("45:00", "+6", "1–0", 0, 0));
        return b;
    }

    /** A board for a made-up game (Redwater v Skyvale), with made-up crests and a made-up icon for the competition. */
    static BoardBug board(Context ctx, BoardBug.Style s, String slug, String comp) {
        BoardBug b = new BoardBug(ctx);
        b.style(s);
        b.competition(slug, comp);
        b.names("Redwater", "Skyvale");
        b.crests(true);
        b.images(ScreenPopUpsTest.crest(0xFFC8102E, 0xFFF2C230), ScreenPopUpsTest.crest(0xFF6CABDD, 0xFFFFFFFF), ScreenPopUpsTest.icon());
        return b;
    }

    static BoardBug.Look look(String clock, String added, String score, int homeReds, int awayReds) {
        BoardBug.Look l = new BoardBug.Look();
        l.home = "RED";
        l.away = "SKY";
        l.score = score;
        l.clock = clock;
        l.added = added;
        l.stoppage = !added.isEmpty();
        l.et = clock.startsWith("ET ") ? "ET 1ST HALF" : "";
        if (!l.et.isEmpty()) l.clock = clock.substring(3);
        l.live = true;
        l.tag = "PL";
        l.homeColour = 0xFFC8102E;
        l.awayColour = 0xFF6CABDD;
        l.homeBody = 0xFFC8102E;
        l.homeAlt = 0xFFFFFFFF;
        l.awayBody = 0xFF6CABDD;
        l.awayAlt = 0xFFFFFFFF;
        l.homeReds = homeReds;
        l.awayReds = awayReds;
        return l;
    }

    static Bitmap drawn(BoardBug b, int w, int h) {
        b.animAt(100_000L);
        b.shownAt(1f);
        FrameLayout root = new FrameLayout(b.getContext());
        root.addView(b, new FrameLayout.LayoutParams(w, h));
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.draw(new Canvas(out));
        return out;
    }

    /** The board over a stand-in for the picture (a pitch's green, its stripes and a line). */
    static Bitmap onPitch(Bitmap board) {
        int pad = 40, w = board.getWidth() + pad * 2, h = board.getHeight() + pad * 2;
        Bitmap f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(f);
        c.drawColor(0xFF2E7A38);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2A7134);
        for (int x = 0; x < w; x += 120) c.drawRect(x, 0, x + 60, h, p);
        p.setColor(0xFFDEECDE);
        c.drawRect(0, h * 0.7f, w, h * 0.7f + 4, p);
        c.drawBitmap(board, pad, pad, null);
        return f;
    }

    static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    // ---- the pop-ups, with the player's layer ------------------------------------------------------------------------

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void popUps(BoardBug.Style s, File out) throws Exception {
        Exec.inline = true;
        if (tv == null) {
            tv = Robolectric.buildActivity(TvActivity.class).setup();
            idle(400);
        }
        BoardPrefs.setLogoOn(app, false);
        String[][] ways = {{PopUps.SCREEN, PopUps.LOOK_BOARD}, {PopUps.OUT, PopUps.LOOK_BOARD}};
        for (String[] way : ways) {
            String mode = way[0];
            BoardPrefs.setNotifyMode(app, mode);
            BoardPrefs.setNotifyLook(app, way[1]);
            BoardPrefs.setStyle(app, s);
            BoardPrefs.setPlace(app, "preview", BoardPrefs.Place.standard());
            BoardLayer l = new BoardLayer(tv.get());
            l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
            l.layout(0, 0, SW, SH);
            l.bug.style(s);
            l.madeUpPictures(ScreenPopUpsTest.crest(0xFFC8102E, 0xFFF2C230), ScreenPopUpsTest.crest(0xFF6CABDD, 0xFFFFFFFF), ScreenPopUpsTest.icon());
            BoardDrop.Drop d = l.cardDrop("RED CARD", BoardLayer.RED, new String[]{"61'", "Red Card", "Eli Brandt", "away", "k2", "0"});
            long now = System.currentTimeMillis();
            l.preview(game(), Collections.singletonList(new BoardClock.Reading(now - 3_000L, 1, 0, Game.LIVE, false, 67 * 60, "68'")), now, 0, d,
                    false, false);
            l.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
            l.layout(0, 0, SW, SH);
            Bitmap frame = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(frame);
            c.drawColor(0xFF2E7A38);
            l.draw(c);
            save(frame, new File(out, "d-red-card-pop-up-" + mode.toLowerCase(Locale.ROOT) + "-" + way[1] + ".png"));
        }
    }

    private static Game game() {
        Game g = new Game();
        g.id = "stacked-1";
        g.slug = "eng.1";
        g.league = "Premier League";
        g.leagueName = "Premier League";
        g.home = "RED";
        g.away = "SKY";
        g.homeName = "Redwater";
        g.awayName = "Skyvale";
        g.homeColor = "c8102e";
        g.awayColor = "6cabdd";
        g.state = Game.LIVE;
        g.homeScore = 1;
        g.kickoff = System.currentTimeMillis() - 70 * 60_000L;
        return g;
    }
}
