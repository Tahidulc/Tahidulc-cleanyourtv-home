package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpCollageArt;
import com.gathin.broadcast.ComingUpCollages;
import com.gathin.broadcast.ComingUpPoster;
import com.gathin.broadcast.ComingUpShelf;
import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.EditorialData;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.FrameCostData;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Coming up's rows on the TV (ComingUpRow: Sports' front page and Home): a game whose poster is kept on the shelf
 * (ComingUpShelf) is shown at once, drawn as kept, before its photos are ready; one neither ready nor kept waits; the
 * compact look shows every game. With PREVIEW_OUT set, Home (style New: LoungePage) and Sports drawn with the row in the
 * collage look, from the shelf as a restart would find it; the "pics" folder of ComingUpCollagePreviewTest gives the
 * players and the ground. The games and channels are made up.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ComingUpRowsTest {
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private Context app;

    @After public void after() {
        Motion.forceLight(false);
        Exec.inline = false;
        if (app != null) {
            Library.get(app).clear();
            Sources.clear(app);
        }
        EditorialData.clear();
        EditorialData.freshCatalog();
    }

    /** A club game (its sides' ESPN ids: its posters wait for match photos) on a channel. */
    private static ComingUp.Panel game(String key, String home, String away, String hc, String ac, long start) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = key;
        p.sport = ComingUp.FOOTBALL;
        p.home = home;
        p.away = away;
        p.homeCode = hc;
        p.awayCode = ac;
        p.comp = "Premier League";
        p.compSlug = "eng.1";
        p.homeTeam = "364";
        p.awayTeam = "367";
        p.start = start;
        p.channel = "Sky Sports Main Event";
        return p;
    }

    @Test public void aGameKeptOnTheShelfIsThereAtOnce() {
        Context c = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        long soon = System.currentTimeMillis() + 3_600_000L;
        ComingUp.Panel kept = game("football:rows-1", "Liverpool", "Tottenham Hotspur", "LIV", "TOT", soon),
                waiting = game("football:rows-2", "Arsenal", "Chelsea", "ARS", "CHE", soon + 60_000L);
        float k = SportsScreen.COMING_K;
        ComingUpRow row = new ComingUpRow(c, ComingUpTv.SPORTS_ROW, () -> { });
        List<ComingUp.Panel> both = new ArrayList<>();
        both.add(kept);
        both.add(waiting);
        // nothing ready, nothing kept: the collage and poster looks wait; the compact look shows both
        assertTrue(row.shown(both, ComingUp.COLLAGE, k).isEmpty());
        assertEquals(2, row.shown(both, ComingUp.COMPACT, k).size());
        // the first's poster kept as a row drew it before (at another size: scaled to this one)
        Bitmap drawn = Bitmap.createBitmap(100, 150, Bitmap.Config.ARGB_8888);
        drawn.eraseColor(0xFF2B5DE0);
        ComingUpShelf.put(c, ComingUpShelf.name(ComingUp.COLLAGE, kept, ComingUpTv.SPORTS_ROW, false), drawn);
        assertEquals(Collections.singletonList(kept), row.shown(both, ComingUp.COLLAGE, k));
        Bitmap b = row.bitmap(kept, ComingUp.COLLAGE, k, false, System.currentTimeMillis());
        assertNotNull(b);
        int[] size = ComingUpRow.size(k);
        assertEquals(size[0], b.getWidth());
        assertEquals(size[1], b.getHeight());
        assertSame(b, row.bitmap(kept, ComingUp.COLLAGE, k, true, System.currentTimeMillis()));
        // Home's row keeps its own
        assertTrue(new ComingUpRow(c, ComingUpTv.HOME_ROW, () -> { }).shown(both, ComingUp.COLLAGE, k).isEmpty());
    }

    /**
     * A panel keeps two bitmaps, its own and the remote's (5.01): moving along the row draws nothing once both are made,
     * where to 5.00 every move drew two posters whole inside a frame (70 ms of it on the Streamer).
     */
    @Test public void aMoveAlongTheRowDrawsNothingOnceBothLooksAreKept() {
        Context c = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        long soon = System.currentTimeMillis() + 3_600_000L, now = System.currentTimeMillis();
        float k = SportsScreen.COMING_K;
        List<ComingUp.Panel> games = new ArrayList<>();
        for (int i = 0; i < 7; i++) games.add(game("football:two-" + i, "Home " + i, "Away " + i, "HO" + i, "AW" + i, soon + i * 60_000L));
        ComingUp.Panel a = games.get(0), b = games.get(1);
        ComingUpRow row = new ComingUpRow(c, ComingUpTv.SPORTS_ROW, () -> { });
        // The row as it opens: every panel's own, the remote's on the first.
        Bitmap a0 = row.bitmap(a, ComingUp.COMPACT, k, false, now), b0 = row.bitmap(b, ComingUp.COMPACT, k, false, now);
        assertNotNull(a0);
        assertNotNull(b0);
        assertEquals(2, row.draws);
        Bitmap a1 = row.bitmap(a, ComingUp.COMPACT, k, true, now);
        assertNotNull(a1);
        assertTrue("the remote's is another bitmap", a1 != a0);
        assertEquals(3, row.draws);
        assertTrue("its own is kept beside it", !a0.isRecycled());
        // At rest: the panel beside it made ready in the remote's look, once.
        assertTrue(row.warm(b, ComingUp.COMPACT, k, now));
        assertEquals(4, row.draws);
        assertTrue("made already: nothing more", !row.warm(b, ComingUp.COMPACT, k, now));
        Bitmap b1 = row.bitmap(b, ComingUp.COMPACT, k, true, now);
        assertEquals(4, row.draws);
        // The remote going right and back, again and again: the same four bitmaps, nothing drawn.
        for (int i = 0; i < 6; i++) {
            assertSame(a0, row.bitmap(a, ComingUp.COMPACT, k, false, now));
            assertSame(b1, row.bitmap(b, ComingUp.COMPACT, k, true, now));
            assertSame(a1, row.bitmap(a, ComingUp.COMPACT, k, true, now));
            assertSame(b0, row.bitmap(b, ComingUp.COMPACT, k, false, now));
        }
        assertEquals("a move draws nothing", 4, row.draws);
        // A reminder set on one: both of its bitmaps drawn again, the other game's let be.
        row.changed(a);
        assertTrue(row.bitmap(a, ComingUp.COMPACT, k, false, now) != null && row.bitmap(a, ComingUp.COMPACT, k, true, now) != null);
        assertEquals(6, row.draws);
        assertSame(b1, row.bitmap(b, ComingUp.COMPACT, k, true, now));
        assertEquals(6, row.draws);
        // Only a few of the remote's are kept: along a long row the oldest goes (its own bitmap stays), drawn again if
        // the remote comes back to it.
        for (ComingUp.Panel p : games) row.bitmap(p, ComingUp.COMPACT, k, false, now);
        int before = row.draws;
        Bitmap first = row.bitmap(games.get(2), ComingUp.COMPACT, k, true, now);
        for (int i = 3; i < 3 + ComingUpRow.LIT_KEPT; i++) row.bitmap(games.get(i), ComingUp.COMPACT, k, true, now);
        assertEquals(before + 1 + ComingUpRow.LIT_KEPT, row.draws);
        assertTrue("the oldest of the remote's let go", first.isRecycled());
        assertTrue("its own kept", !row.bitmap(games.get(2), ComingUp.COMPACT, k, false, now).isRecycled());
        assertEquals("(and not drawn again for that)", before + 1 + ComingUpRow.LIT_KEPT, row.draws);
        // A game gone from the list: both of its bitmaps go.
        Bitmap own = row.bitmap(games.get(6), ComingUp.COMPACT, k, false, now), lit = row.bitmap(games.get(6), ComingUp.COMPACT, k, true, now);
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < 6; i++) keys.add(games.get(i).key);
        row.keepOnly(keys);
        assertTrue(own.isRecycled() && lit.isRecycled());
        assertTrue("the others kept", !row.bitmap(games.get(5), ComingUp.COMPACT, k, false, now).isRecycled());
        row.forget();
    }

    // ---- previews ------------------------------------------------------------------------------------------------------

    /** The players of the preview's pics folder: file, eyes (cx, cy, eye distance) as measured. */
    private static final Object[][] PLAYERS = {
            {"wirtz-photo.jpg", 451f, 351f, 107f}, {"maddison-photo.jpg", 504f, 593f, 63f},
            {"vandijk-photo.jpg", 511.5f, 307f, 85.2f}, {"udogie-photo.jpg", 559.6f, 310.2f, 86f}};

    private static ComingUpCollageArt.Inputs inputs(int home, int away, boolean liverpoolHome, long start, String channel, boolean logo) {
        ComingUpCollageArt.Inputs in = ComingUpCollagePreviewTest.inputs(logo);
        Object[] h = PLAYERS[home], a = PLAYERS[away];
        in.homePhoto = ComingUpCollagePreviewTest.pic((String) h[0]);
        in.homeCx = (float) h[1];
        in.homeCy = (float) h[2];
        in.homeEd = (float) h[3];
        in.awayPhoto = ComingUpCollagePreviewTest.pic((String) a[0]);
        in.awayCx = (float) a[1];
        in.awayCy = (float) a[2];
        in.awayEd = (float) a[3];
        if (!liverpoolHome) {
            Bitmap t = in.homeCrest;
            in.homeCrest = in.awayCrest;
            in.awayCrest = t;
            in.homeKit = 0xFFFFFF;
            in.awayKit = 0xC8102E;
        }
        in.start = start;
        in.now = System.currentTimeMillis();
        in.channel = channel;
        return in;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void press(TvActivity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private static void shot(TvActivity a, File out, String name) throws Exception {
        idle();
        View root = a.getWindow().getDecorView();
        FrameMeter.layout(root);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        File out = new File(dir);
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        EditorialData.freshCatalog();
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        File pics = new File(app.getCacheDir(), "frame-cost");
        FrameCostData.load(app, pics);
        Library lib = Library.get(app);
        for (int ci = 0; ci < FrameCostData.MADE.size(); ci++) {
            Channel ch = FrameCostData.MADE.get(ci);
            Guide.Schedule s = lib.schedule(ch.key);
            if (s == null) continue;
            for (int i = 0; i < s.start.length; i++) ProgrammePictures.preview(ch, s, i, FrameCostData.programmeOf(pics, ci, i));
        }
        EditorialData.load(Catalog.get(app).films(), Catalog.get(app).series());
        // Four games to come, their collages kept on the shelf as an earlier run drew them (Home's and Sports' sizes).
        ZonedDateTime today = ZonedDateTime.now(LONDON).withHour(21).withMinute(0).withSecond(0).withNano(0);
        long t0 = today.toInstant().toEpochMilli();
        Object[][] games = {
                {"Liverpool", "Tottenham Hotspur", "LIV", "TOT", 0, 1, true, t0, "Sky Sports Main Event"},
                {"Tottenham Hotspur", "Liverpool", "TOT", "LIV", 3, 2, false, t0 + 86_400_000L - 3 * 3_600_000L, "TNT Sports 1"},
                {"Liverpool", "Tottenham Hotspur", "LIV", "TOT", 2, 1, true, t0 + 3 * 86_400_000L - 4 * 3_600_000L, "Sky Sports Premier League"},
                {"Tottenham Hotspur", "Liverpool", "TOT", "LIV", 1, 0, false, t0 + 5 * 86_400_000L - 5 * 3_600_000L, "Sky Sports Main Event"},
                {"Liverpool", "Tottenham Hotspur", "LIV", "TOT", 0, 3, true, t0 + 6 * 86_400_000L - 6 * 3_600_000L, "TNT Sports 2"}};
        List<ComingUp.Panel> list = new ArrayList<>();
        ComingUpPoster poster = new ComingUpPoster(app, LONDON);
        float[] ks = {Ui.f(1f) * LoungeView.COMING_K, Ui.f(1f) * SportsScreen.COMING_K};
        String[] rows = {ComingUpTv.HOME_ROW, ComingUpTv.SPORTS_ROW};
        for (int i = 0; i < games.length; i++) {
            Object[] g = games[i];
            ComingUp.Panel p = game("football:preview-" + i, (String) g[0], (String) g[1], (String) g[2], (String) g[3], (long) g[7]);
            p.channel = (String) g[8];
            list.add(p);
            for (int r = 0; r < rows.length; r++) {
                int[] size = ComingUpCollages.size(ks[r]);
                Bitmap art = ComingUpCollageArt.poster(app, inputs((int) g[4], (int) g[5], (boolean) g[6], p.start, p.channel, i % 2 == 0),
                        size[0], ComingUpCollageArt.PANEL);
                Bitmap b = poster.collagePanel(art, p, ks[r], false, false, true, false);
                assertEquals(ComingUpRow.size(ks[r])[0], b.getWidth());
                ComingUpShelf.put(app, ComingUpShelf.name(ComingUp.COLLAGE, p, rows[r], false), b);
            }
        }
        com.gathin.homefieldtv.prefs.HomeStyle.set(app, com.gathin.homefieldtv.prefs.HomeStyle.NEW);
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        idle();
        a.home();
        idle();
        if (a.tabs().active()) press(a, KeyEvent.KEYCODE_DPAD_DOWN);
        LoungePage page = a.homeScreen().lounge();
        assertNotNull("Home style New", page);
        page.previewComing(list);
        page.previewFocus(LoungeView.LIVE, 0);
        shot(a, out, "home-row-in-sight");
        page.previewFocus(LoungeView.COMING, 0);
        shot(a, out, "home-coming-up");
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        press(a, KeyEvent.KEYCODE_DPAD_RIGHT);
        shot(a, out, "home-coming-up-along");
        // Sports' front page, the same games from the shelf
        SportsScreen sports = new SportsScreen(a);
        a.push(sports);
        idle();
        sports.previewComing(list);
        shot(a, out, "sports-coming-up");
        assertTrue(ComingUpArt.W > 0);
    }
}
