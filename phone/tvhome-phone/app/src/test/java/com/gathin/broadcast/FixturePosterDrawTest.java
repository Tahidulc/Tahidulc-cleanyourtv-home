package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The fixture poster drawn by its own code off any TV or phone: made at 1080p and 720p and drawn at its key moments, its
 * middle before kick-off (VS), at half time and at full time (the score as the picture has it, shrunk to fit), the run
 * falling back to the classic card when nothing is ready, and its bitmaps let go. Made-up sides only: silhouettes, crests
 * drawn here, a made-up ground. The pictures are written only when PREVIEW_OUT names a folder (preview.out); a
 * stadium.jpg already in that folder stands in for the ground (never kept in the repo).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class FixturePosterDrawTest {

    private static Context ctx() {
        return RuntimeEnvironment.getApplication();
    }

    private static File out() {
        String o = System.getProperty("preview.out", "");
        if (o == null || o.isEmpty()) return null;
        File d = new File(o);
        d.mkdirs();
        return d;
    }

    /** A made-up one-colour mark (a shield in a dark red): drawn solid white. */
    private static Bitmap markCrest() {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF9E1B32);
        Path s = new Path();
        s.moveTo(40, 30);
        s.lineTo(216, 30);
        s.lineTo(216, 140);
        s.cubicTo(216, 200, 160, 230, 128, 246);
        s.cubicTo(96, 230, 40, 200, 40, 140);
        s.close();
        c.drawPath(s, p);
        return b;
    }

    /** A made-up crest with its own light lines (a navy roundel, white rings and a star): the lines kept white. */
    private static Bitmap linedCrest() {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF14285A);
        c.drawCircle(128, 128, 120, p);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(10);
        c.drawCircle(128, 128, 104, p);
        c.drawCircle(128, 128, 60, p);
        p.setStyle(Paint.Style.FILL);
        Path star = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.PI / 2 + i * Math.PI / 5;
            float r = i % 2 == 0 ? 40 : 16;
            float x = 128 + (float) (Math.cos(a) * r), y = 128 - (float) (Math.sin(a) * r);
            if (i == 0) star.moveTo(x, y);
            else star.lineTo(x, y);
        }
        star.close();
        c.drawPath(star, p);
        return b;
    }

    /** A made-up competition logo in its own colours (a lion-purple badge). */
    private static Bitmap compLogo() {
        Bitmap b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(10, 10, 190, 190, 40, 40, p);
        p.setColor(0xFF3D195B);
        c.drawRoundRect(26, 26, 174, 174, 30, 30, p);
        p.setColor(0xFF00FF85);
        c.drawCircle(100, 100, 42, p);
        return b;
    }

    /** A made-up ground at night (a bowl of stands, a lit pitch), or the folder's stadium.jpg. */
    private static Bitmap ground() {
        File d = out();
        File real = d == null ? null : new File(d, "stadium.jpg");
        if (real != null && real.isFile()) {
            Bitmap b = BitmapFactory.decodeFile(real.getPath());
            if (b != null) return b;
        }
        Bitmap b = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 900, 0xFF2B3B5C, 0xFF8A93A8, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 1600, 900, p);
        p.setShader(null);
        p.setColor(0xFF6E2430);
        c.drawRect(0, 300, 1600, 560, p);
        p.setColor(0xFF2F7A3A);
        Path pitch = new Path();
        pitch.moveTo(200, 900);
        pitch.lineTo(500, 560);
        pitch.lineTo(1100, 560);
        pitch.lineTo(1400, 900);
        pitch.close();
        c.drawPath(pitch, p);
        p.setColor(0xFFFFFFE0);
        for (int i = 0; i < 6; i++) c.drawCircle(150 + i * 260, 250, 16, p);
        return b;
    }

    /** Two made-up sides: Northbridge (red, the one-colour mark) at home to Southgate (navy, the lined crest), silhouettes. */
    private static FixturePoster.Model model(boolean withGround) {
        FixturePoster.Model m = new FixturePoster.Model();
        m.gameId = "made-up";
        m.home.name = "Northbridge";
        m.home.body = 0xFFC8102E;
        m.home.crest = markCrest();
        m.away.name = "Southgate";
        m.away.body = 0xFF14285A;
        m.away.crest = linedCrest();
        m.venue = "Kingsway";
        m.stadium = withGround ? ground() : null;
        m.compLogo = compLogo();
        m.comp = FixturePoster.compShades(CompBug.Kind.PL, "eng.1", "English Premier League");
        return m;
    }

    private static Bitmap frame(FixturePoster p, int w, int h, long ms) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        // the picture under it: a plain match-ish green
        c.drawColor(0xFF2E5E35);
        p.draw(c, ms);
        return b;
    }

    private static void save(Bitmap b, String name) throws Exception {
        File d = out();
        if (d == null) return;
        try (FileOutputStream f = new FileOutputStream(new File(d, name))) {
            b.compress(name.endsWith(".png") ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 90, f);
        }
    }

    // ---- the layout, drawn ---------------------------------------------------------------------------------------------

    private static void drawsAt(int w, int h) throws Exception {
        FixturePoster.Model m = model(true);
        FixturePoster p = FixturePoster.prepare(ctx(), m, w, h);
        m.recycle();
        try {
            assertTrue(p.fits(w, h));
            assertFalse(p.fits(w + 1, h));
            // made once: well under the memory a 1 GB TV can spare
            assertTrue("bytes " + p.bytes(), p.bytes() < 24L << 20);
            FixturePoster.Layout l = p.layout();
            Bitmap all = frame(p, w, h, 2_400);
            // the column down, the strips in, the picture under the last of them at the foot
            int col = all.getPixel(l.cx + l.cw / 2, Math.round(l.px(120)));
            assertTrue(Integer.toHexString(col), col != 0xFF2E5E35);
            for (int i = 0; i < 4; i++) {
                int s = all.getPixel(l.xs[i] + l.sw / 2, Math.round(l.px(40)));
                assertTrue("strip " + i + " " + Integer.toHexString(s), s != 0xFF2E5E35);
            }
            // nothing at the very start, the picture back at the end
            Bitmap first = frame(p, w, h, 0), last = frame(p, w, h, FixturePoster.DURATION_MS);
            assertEquals(0xFF2E5E35, first.getPixel(l.cx + l.cw / 2, Math.round(l.px(120))));
            assertEquals(0xFF2E5E35, last.getPixel(l.xs[1] + l.sw / 2, h / 2));
            save(all, "poster-" + h + "p.png");
        } finally {
            p.recycle();
        }
        assertTrue(p.recycled());
        assertEquals(0L, p.bytes());
    }

    @Test public void drawsAt1080p() throws Exception {
        drawsAt(1920, 1080);
    }

    @Test public void drawsAt720p() throws Exception {
        drawsAt(1280, 720);
    }

    // ---- the middle at each moment ------------------------------------------------------------------------------------------

    @Test public void theMiddleAtEachMomentAndTheScoreShrunkToFit() throws Exception {
        FixturePoster.Model m = model(true);
        FixturePoster p = FixturePoster.prepare(ctx(), m, 1920, 1080);
        m.recycle();
        try {
            int room = Math.round(p.layout().cw - p.layout().px(40));
            p.setMoment(ctx(), FixturePosters.PRE, 0, 0);
            assertEquals(FixturePosters.PRE, p.moment());
            assertEquals(0, p.scoreWidth());
            save(frame(p, 1920, 1080, 2_400), "poster-pre.png");
            p.setMoment(ctx(), FixturePosters.HT, 1, 0);
            assertEquals(FixturePosters.HT, p.moment());
            assertTrue(p.scoreWidth() > 0 && p.scoreWidth() <= room + 2);
            save(frame(p, 1920, 1080, 2_400), "poster-ht.png");
            p.setMoment(ctx(), FixturePosters.FT, 2, 3);
            assertEquals(FixturePosters.FT, p.moment());
            save(frame(p, 1920, 1080, 2_400), "poster-ft.png");
            // a wide score shrinks to the column
            p.setMoment(ctx(), FixturePosters.FT, 10, 12);
            assertTrue("wide " + p.scoreWidth(), p.scoreWidth() <= room + 2);
            // not known: the label alone
            p.setMoment(ctx(), FixturePosters.HT, -1, -1);
            assertEquals(FixturePosters.HT, p.moment());
            assertEquals(0, p.scoreWidth());
        } finally {
            p.recycle();
        }
    }

    // ---- previews: the key frames, the whole reveal, the night sky ---------------------------------------------------------

    @Test public void previews() throws Exception {
        FixturePoster.Model m = model(true);
        FixturePoster p = FixturePoster.prepare(ctx(), m, 1920, 1080);
        m.recycle();
        try {
            for (long ms : new long[]{500, 1_000, 1_500, 2_500, 3_200}) {
                Bitmap b = frame(p, 1920, 1080, ms);
                assertNotNull(b);
                save(b, String.format(java.util.Locale.ROOT, "key-%.1fs.png", ms / 1000f));
            }
            File d = out();
            if (d != null) {
                File seq = new File(d, "seq");
                seq.mkdirs();
                for (int i = 0; i * 40L <= FixturePoster.DURATION_MS; i++) {
                    Bitmap b = frame(p, 1920, 1080, i * 40L);
                    try (FileOutputStream f = new FileOutputStream(new File(seq, String.format(java.util.Locale.ROOT, "f%03d.jpg", i)))) {
                        b.compress(Bitmap.CompressFormat.JPEG, 88, f);
                    }
                    b.recycle();
                }
            }
        } finally {
            p.recycle();
        }
        FixturePoster.Model none = model(false);
        FixturePoster sky = FixturePoster.prepare(ctx(), none, 1920, 1080);
        none.recycle();
        try {
            save(frame(sky, 1920, 1080, 2_400), "poster-no-stadium.png");
        } finally {
            sky.recycle();
        }
    }

    // ---- the run: made ahead, taken at the moment, else the classic card ------------------------------------------------------

    /** A world with no pictures at all. */
    private static final FixturePosters.World NONE = new FixturePosters.World() {
        @Override public String json(String url) {
            return null;
        }

        @Override public List<String[]> photos(FixturePosters.Starter who, String club, String clubId) {
            return new ArrayList<>();
        }

        @Override public Bitmap picture(String url, int px) {
            return null;
        }

        @Override public Bitmap stadium(String venue, String homeClub, String homeId) {
            return null;
        }
    };

    private static FixturePosters.Inputs inputs() {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = "g1";
        in.match.homeName = "Northbridge";
        in.match.awayName = "Southgate";
        in.match.compId = "eng.1";
        in.match.venue = "Kingsway";
        return in;
    }

    @Test public void notReadyMeansTheClassicCardAtOnce() {
        List<FixturePoster.Model> made = new ArrayList<>();
        FixturePosters.Run r = new FixturePosters.Run(NONE, (m, w, h) -> {
            made.add(m);
            return null;
        }, Runnable::run, Runnable::run);
        // too early: nothing built, nothing to take
        r.tick(inputs(), true, true, 40 * 60_000L, false, false, 0, -1, 1920, 1080, 0L);
        assertEquals(0, r.builds);
        assertNull(r.take("g1", FixturePosters.PRE, 1920, 1080));
        // built, its making failed: still nothing to take, the classic card
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1920, 1080, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1920, 1080, 2L);
        assertEquals(1, r.builds);
        assertTrue(r.makes >= 1);
        assertFalse(r.ready("g1", 1920, 1080));
        assertNull(r.take("g1", FixturePosters.PRE, 1920, 1080));
        assertFalse(FixturePosters.usePoster(FixturePosters.POSTER, FixturePosters.PRE, r.ready("g1", 1920, 1080)));
    }

    @Test public void madeAheadTakenOnceAtEachMomentThenLetGo() {
        FixturePosters.Run r = new FixturePosters.Run(NONE, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), Runnable::run, Runnable::run);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 2L);
        assertTrue(r.ready("g1", 1280, 720));
        // another size: not this one
        assertFalse(r.ready("g1", 1920, 1080));
        FixturePoster p = r.take("g1", FixturePosters.PRE, 1280, 720);
        assertNotNull(p);
        assertNull(r.take("g1", FixturePosters.PRE, 1280, 720));
        // made again for half time, not again for the moment already played
        r.tick(inputs(), true, true, 5 * 60_000L, false, false, 0, -1, 1280, 720, 3L);
        assertFalse(r.ready("g1", 1280, 720));
        r.tick(inputs(), true, false, -50 * 60_000L, true, false, 1, 45, 1280, 720, 4L);
        assertTrue(r.ready("g1", 1280, 720));
        FixturePoster ht = r.take("g1", FixturePosters.HT, 1280, 720);
        assertNotNull(ht);
        p.recycle();
        ht.recycle();
        // the poster switched off: everything let go
        r.tick(null, false, false, 0, false, false, 0, -1, 0, 0, 5L);
        assertNull(r.model());
    }

    @Test public void anotherGameLetsTheOldOneGo() {
        FixturePosters.Run r = new FixturePosters.Run(NONE, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), Runnable::run, Runnable::run);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 2L);
        assertTrue(r.ready("g1", 1280, 720));
        FixturePosters.Inputs other = inputs();
        other.gameId = "g2";
        r.tick(other, true, true, 40 * 60_000L, false, false, 0, -1, 1280, 720, 3L);
        assertFalse(r.ready("g1", 1280, 720));
        assertFalse(r.ready("g2", 1280, 720));
    }

    @Test public void theViewHandsBackStraightAfterTheReveal() {
        FixturePoster.Model m = model(false);
        FixturePoster p = FixturePoster.prepare(ctx(), m, 640, 360);
        m.recycle();
        FixturePosterView v = new FixturePosterView(ctx());
        boolean[] done = {false};
        List<Boolean> swishes = new ArrayList<>();
        v.play(p, swishes::add, () -> done[0] = true);
        assertTrue(v.playing());
        v.stop();
        assertFalse(v.playing());
        assertFalse("stopped: not handed back", done[0]);
        p.recycle();
    }
}
