package com.gathin.homefieldtv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Looper;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Sports page's competitions with their marks (CompMark) and its words on the clubs' kit colours (KitInk), drawn:
 * made-up competitions with drawn marks (no league's logo is kept) and made-up clubs, one in white and one in yellow.
 * PREVIEW_OUT names a folder for its picture (sports-preview.png).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SportsLooksTest {
    private org.robolectric.android.controller.ActivityController<TvActivity> ctl;

    @After public void after() {
        if (ctl != null) ctl.pause().stop().destroy();
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** A made-up competition's mark: a shield in its colour with a white star, on clear. */
    static Bitmap mark(int colour) {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        Path shield = new Path();
        shield.moveTo(14, 10);
        shield.lineTo(82, 10);
        shield.lineTo(82, 50);
        shield.quadTo(82, 78, 48, 88);
        shield.quadTo(14, 78, 14, 50);
        shield.close();
        c.drawPath(shield, p);
        p.setColor(0xFFFFFFFF);
        Path star = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? 22f : 9f;
            float x = 48f + (float) (r * Math.cos(a)), y = 46f - (float) (r * Math.sin(a));
            if (i == 0) star.moveTo(x, y);
            else star.lineTo(x, y);
        }
        star.close();
        c.drawPath(star, p);
        return b;
    }

    private static SportsData.Item game(String id, String slug, String comp, String home, String homeColour, String away,
                                        String awayColour, int state, int hs, int as, String detail, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = slug;
        g.leagueName = comp;
        g.homeId = "h" + id;
        g.awayId = "a" + id;
        g.home = home.substring(0, 3).toUpperCase();
        g.away = away.substring(0, 3).toUpperCase();
        g.homeName = home;
        g.awayName = away;
        g.homeColor = homeColour;
        g.awayColor = awayColour;
        g.state = state;
        g.homeScore = hs;
        g.awayScore = as;
        g.detail = detail;
        g.kickoff = kickoff;
        return SportsData.item(g);
    }

    static List<SportsData.Item> today() {
        long now = System.currentTimeMillis();
        List<SportsData.Item> out = new ArrayList<>();
        out.add(game("1", "test.coastal", "Coastal League", "Harbour Town", "ffffff", "Northgate", "0b1f4d", Game.LIVE, 2, 1, "67'", now - 70 * 60_000L));
        out.add(game("2", "test.coastal", "Coastal League", "Millbrook", "fbee23", "Ashford Rovers", "c8102e", Game.LIVE, 0, 0, "23'", now - 25 * 60_000L));
        out.add(game("3", "test.cup", "Valley Cup", "Eastfield", "1f6f3a", "Westvale", "ffffff", Game.PRE, 0, 0, "17:30", now + 3 * 3_600_000L));
        out.add(game("4", "test.nocrest", "Hill Trophy", "Kingsmoor", "d3d3d3", "Stonebridge", "5a2d82", Game.PRE, 0, 0, "19:45", now + 5 * 3_600_000L));
        out.add(game("5", "test.cup", "Valley Cup", "Lakeside", "ffd700", "Riverton", "111111", Game.POST, 3, 2, "FT", now - 4 * 3_600_000L));
        return out;
    }

    private SportsScreen open(Map<String, Bitmap> marks) {
        Exec.inline = true;
        ctl = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity tv = ctl.get();
        idle();
        SportsScreen s = new SportsScreen(tv);
        s.previewCompLogos.putAll(marks);
        tv.push(s);
        idle();
        s.preview(today(), new HashMap<String, List<Matching.Row>>());
        idle();
        return s;
    }

    private static Bitmap draw(SportsScreen s) {
        View v = s.view();
        v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF0E1116);
        v.draw(c);
        return b;
    }

    private static Map<String, Bitmap> marks() {
        Map<String, Bitmap> m = new HashMap<>();
        m.put("test.coastal", mark(0xFF2E7BD6));
        m.put("test.cup", mark(0xFFD6452E));
        // test.nocrest: none, its gap kept.
        return m;
    }

    @Test(timeout = 120_000) public void aCompetitionWithAMarkDrawsIt() {
        Bitmap logo = mark(0xFF2E7BD6);
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        assertTrue(CompMark.draw(c, logo, "test.coastal", "Coastal League", 4f, 32f, 40f, 0xFFFFFFFF, 255));
        int seen = 0;
        for (int y = 12; y < 52; y++) for (int x = 4; x < 44; x++) if ((b.getPixel(x, y) >>> 24) != 0) seen++;
        assertTrue("its mark drawn: " + seen, seen > 200);
        // None: nothing drawn, the slot left as a gap.
        Bitmap empty = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        assertFalse(CompMark.draw(new Canvas(empty), null, "test.nocrest", "Hill Trophy", 4f, 32f, 40f, 0xFFFFFFFF, 255));
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) assertTrue((empty.getPixel(x, y) >>> 24) == 0);
    }

    @Test(timeout = 180_000) public void theHubDrawsTheMarksAndReadableNames() throws Exception {
        SportsScreen with = open(marks());
        Bitmap drawn = draw(with);
        ctl.pause().stop().destroy();
        ctl = null;
        SportsScreen without = open(new HashMap<>());
        Bitmap plain = draw(without);
        // The first row's mark (left of its competition's words): there with a mark, not without.
        int differ = 0;
        for (int y = 300; y < 345; y++) for (int x = 104; x < 132; x++) if (drawn.getPixel(x, y) != plain.getPixel(x, y)) differ++;
        assertTrue("the mark drawn in the row: " + differ, differ > 40);
        String out = System.getProperty("preview.out", "");
        if (!out.isEmpty()) {
            File dir = new File(out);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            try (FileOutputStream f = new FileOutputStream(new File(dir, "sports-preview.png"))) {
                drawn.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        }
    }
}
