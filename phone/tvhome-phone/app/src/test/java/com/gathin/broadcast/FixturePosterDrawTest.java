package com.gathin.broadcast;

import static org.junit.Assert.assertArrayEquals;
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
 * falling back to the classic card when nothing is ready or a photo is short of perfect, and its bitmaps let go. Made-up
 * sides only: mannequin cut-outs, crests drawn here, a made-up ground (never a real photo). The pictures are written only when PREVIEW_OUT names a folder (preview.out); a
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

    /**
     * A made-up cut-out W pixels across (a mannequin: no one's face), see-through round him, in a shirt of the colour
     * given; his eyes {middle x, middle y, apart} are at (W/2, 0.34 W), 0.2 W apart.
     */
    static Bitmap mannequin(int w, int shirt) {
        int h = Math.round(w * 1.2f);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float u = w / 500f;
        p.setShader(new LinearGradient(0, 380 * u, 0, h, shirt, 0xFF000000 | (shirt & 0xFEFEFE) >> 1, Shader.TileMode.CLAMP));
        Path sh = new Path();
        sh.moveTo(20 * u, h);
        sh.cubicTo(30 * u, 470 * u, 120 * u, 420 * u, 200 * u, 405 * u);
        sh.lineTo(300 * u, 405 * u);
        sh.cubicTo(380 * u, 420 * u, 470 * u, 470 * u, 480 * u, h);
        sh.close();
        c.drawPath(sh, p);
        p.setShader(null);
        p.setColor(0xFFC69C7E);
        c.drawRect(205 * u, 280 * u, 295 * u, 420 * u, p);
        c.drawOval(140 * u, 40 * u, 360 * u, 330 * u, p);
        p.setColor(0xFF2A1E18);
        c.drawArc(135 * u, 25 * u, 365 * u, 220 * u, 180, 180, true, p);
        c.drawCircle(200 * u, 170 * u, 9 * u, p);
        c.drawCircle(300 * u, 170 * u, 9 * u, p);
        p.setColor(0xFF9A6E55);
        c.drawRect(244 * u, 175 * u, 256 * u, 228 * u, p);
        return b;
    }

    /** The mannequin's eyes as FaceDetector would give them: {middle x, middle y, apart, confidence, faces}. */
    static float[] mannequinEyes(Bitmap b, int faces) {
        float u = b.getWidth() / 500f;
        return new float[]{250 * u, 170 * u, 100 * u, 0.55f, faces};
    }

    private static void cast(FixturePoster.Side s, int shirt) {
        for (FixturePoster.Player p : s.players) {
            p.photo = mannequin(500, shirt);
            p.eyes = mannequinEyes(p.photo, 1);
        }
    }

    /** Two made-up sides: Northbridge (red, the one-colour mark) at home to Southgate (navy, the lined crest), mannequins. */
    private static FixturePoster.Model model(boolean withGround) {
        FixturePoster.Model m = new FixturePoster.Model();
        m.gameId = "made-up";
        m.home.name = "Northbridge";
        m.home.body = 0xFFC8102E;
        m.home.crest = markCrest();
        m.away.name = "Southgate";
        m.away.body = 0xFF14285A;
        m.away.crest = linedCrest();
        cast(m.home, 0xFFC8102E);
        cast(m.away, 0xFF14285A);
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
    private static final FixturePosters.World NONE = new World(null, null);

    /** A made-up world: each club's roster (a forward, two midfielders, a defender, the goalkeeper), mannequin cut-outs. */
    private static final class World implements FixturePosters.World {
        /** Players whose photos find two faces (short of perfect), and how wide the cut-outs are; null: no photos. */
        final List<String> twoFaces;
        final Integer width;
        final List<String> tried = new ArrayList<>();

        World(List<String> twoFaces, Integer width) {
            this.twoFaces = twoFaces;
            this.width = width;
        }

        @Override public String json(String url) {
            if (width == null) return null;
            String club = url.contains("/teams/1/") ? "N" : "S";
            return "{\"athletes\":["
                    + athlete(club + "1", "Tom " + club + "orward", "F", 9)
                    + "," + athlete(club + "2", "Ben " + club + "idfield", "M", 6)
                    + "," + athlete(club + "3", "Luke " + club + "econd", "M", 3)
                    + "," + athlete(club + "4", "Sam " + club + "efender", "D", 1)
                    + "," + athlete(club + "5", "Joe " + club + "eeper", "G", 0) + "]}";
        }

        private static String athlete(String id, String name, String pos, int goals) {
            return "{\"id\":\"" + id + "\",\"displayName\":\"" + name + "\",\"position\":{\"abbreviation\":\"" + pos
                    + "\"},\"statistics\":{\"splits\":{\"categories\":[{\"stats\":[{\"name\":\"totalGoals\",\"value\":" + goals + "}]}]}}}";
        }

        @Override public List<String[]> photos(FixturePosters.Starter who, String club, String clubId) {
            List<String[]> out = new ArrayList<>();
            tried.add(who.name);
            if (width != null) out.add(new String[]{"made-up:" + who.name, "home"});
            return out;
        }

        @Override public float[] eyes(Bitmap photo) {
            String name = names.get(photo);
            return mannequinEyes(photo, twoFaces != null && twoFaces.contains(name) ? 2 : 1);
        }

        private final java.util.Map<Bitmap, String> names = new java.util.IdentityHashMap<>();

        @Override public Bitmap picture(String url, int px) {
            if (width == null || !url.startsWith("made-up:")) return null;
            Bitmap b = mannequin(width, url.contains(" N") ? 0xFFC8102E : 0xFF14285A);
            names.put(b, url.substring("made-up:".length()));
            return b;
        }

        @Override public Bitmap stadium(String venue, String homeClub, String homeId) {
            return null;
        }
    }

    private static final FixturePosters.World GOOD = new World(new ArrayList<>(), 500);

    private static FixturePosters.Inputs inputs() {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = "g1";
        in.match.homeName = "Northbridge";
        in.match.awayName = "Southgate";
        in.match.compId = "eng.1";
        in.match.homeId = "1";
        in.match.awayId = "2";
        in.espnLeague = "soccer/eng.1";
        in.match.venue = "Kingsway";
        return in;
    }

    @Test public void notReadyMeansTheClassicCardAtOnce() {
        List<FixturePoster.Model> made = new ArrayList<>();
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> {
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
        // tried once for this screen, not again every second: again a while later
        assertEquals(1, r.makes);
        assertFalse(r.ready("g1", 1920, 1080));
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1920, 1080, 3L + FixturePosters.Run.RETRY_MS);
        assertEquals(2, r.makes);
        assertNull(r.take("g1", FixturePosters.PRE, 1920, 1080));
        assertFalse(FixturePosters.usePoster(FixturePosters.POSTER, FixturePosters.PRE, r.ready("g1", 1920, 1080)));
    }

    @Test public void madeAheadTakenOnceAtEachMomentThenLetGo() {
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), Runnable::run, Runnable::run);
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

    // ---- the settings' preview: a one-off beside the run's own posters ------------------------------------------------------

    @Test public void aPreviewIsMadeAndHandedOverWithoutTouchingTheMoments() {
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), Runnable::run, Runnable::run);
        // the match's own poster made ahead, as ever
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 2L);
        assertTrue(r.ready("g1", 1280, 720));
        int builds = r.builds, makes = r.makes;
        List<FixturePoster> got = new ArrayList<>();
        r.preview(inputs(), 1280, 720, got::add);
        assertEquals(1, got.size());
        FixturePoster p = got.get(0);
        assertNotNull(p);
        assertTrue(p.fits(1280, 720));
        // the fixture poster's own look, set for any moment
        assertEquals(FixturePosters.POSTER, p.lookName());
        p.setMoment(ctx(), FixturePosters.FT, 2, 1);
        assertEquals(FixturePosters.FT, p.moment());
        // nothing of the run's own was built, made, taken or let go for it
        assertEquals(builds, r.builds);
        assertEquals(makes, r.makes);
        assertTrue(r.ready("g1", 1280, 720));
        assertNotNull(r.model());
        FixturePoster own = r.take("g1", FixturePosters.PRE, 1280, 720);
        assertNotNull(own);
        assertFalse(own.recycled());
        own.recycle();
        p.recycle();
    }

    @Test public void aPreviewThatCannotBeMadeHandsOverNothing() {
        // its making fails: null, the classic card then (as at the moment itself)
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> null, Runnable::run, Runnable::run);
        List<FixturePoster> got = new ArrayList<>();
        r.preview(inputs(), 1280, 720, got::add);
        assertEquals(1, got.size());
        assertNull(got.get(0));
        // no game, or no screen: none either, at once
        r.preview(null, 1280, 720, got::add);
        r.preview(inputs(), 0, 720, got::add);
        assertEquals(3, got.size());
        assertNull(got.get(1));
        assertNull(got.get(2));
    }

    @Test public void aPreviewLetGoOrAskedAgainDropsTheOneBefore() {
        // the work held back, as on its own thread: let go before it comes back
        List<Runnable> work = new ArrayList<>();
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), work::add, Runnable::run);
        List<FixturePoster> got = new ArrayList<>();
        r.preview(inputs(), 1280, 720, got::add);
        r.previewGone();
        work.remove(0).run();
        assertTrue(got.isEmpty());
        // asked twice: only the second is handed over
        r.preview(inputs(), 1280, 720, p -> got.add(null));
        r.preview(inputs(), 1280, 720, got::add);
        work.remove(0).run();
        assertTrue(got.isEmpty());
        work.remove(0).run();
        assertEquals(1, got.size());
        assertNotNull(got.get(0));
        got.get(0).recycle();
    }

    @Test public void thePreviewsMomentsScoreNoteAndGame() {
        // the moments, in the menus' order and words, round both ways
        assertArrayEquals(new String[]{FixturePosters.PRE, FixturePosters.HT, FixturePosters.FT}, FixturePosters.MOMENTS);
        assertEquals("Kick-off", FixturePosters.momentWords(FixturePosters.PRE));
        assertEquals("Half time", FixturePosters.momentWords(FixturePosters.HT));
        assertEquals("Full time", FixturePosters.momentWords(FixturePosters.FT));
        assertEquals("Kick-off", FixturePosters.momentWords(null));
        assertEquals(FixturePosters.PRE, FixturePosters.momentOf("nonsense"));
        assertEquals(FixturePosters.HT, FixturePosters.stepMoment(FixturePosters.PRE, 1));
        assertEquals(FixturePosters.FT, FixturePosters.stepMoment(FixturePosters.HT, 1));
        assertEquals(FixturePosters.PRE, FixturePosters.stepMoment(FixturePosters.FT, 1));
        assertEquals(FixturePosters.FT, FixturePosters.stepMoment(FixturePosters.PRE, -1));
        // before kick-off no score (VS); the board's own when the match is on it, else a made-up one
        assertNull(FixturePosters.previewScore(FixturePosters.PRE, new int[]{3, 2}));
        assertArrayEquals(new int[]{3, 2}, FixturePosters.previewScore(FixturePosters.HT, new int[]{3, 2}));
        assertArrayEquals(new int[]{0, 0}, FixturePosters.previewScore(FixturePosters.FT, new int[]{0, 0}));
        assertArrayEquals(new int[]{1, 0}, FixturePosters.previewScore(FixturePosters.HT, null));
        assertArrayEquals(new int[]{2, 1}, FixturePosters.previewScore(FixturePosters.FT, null));
        assertArrayEquals(new int[]{2, 1}, FixturePosters.previewScore(FixturePosters.FT, new int[]{-1, -1}));
        // nothing to say when the look chosen came up, or Auto chose; else which stood in, short enough for a small note
        assertNull(FixturePosters.previewNote(FixturePosters.POSTER, FixturePosters.POSTER));
        assertNull(FixturePosters.previewNote(FixturePosters.CLASSIC, FixturePosters.CLASSIC));
        assertNull(FixturePosters.previewNote(PosterLooks.AUTO, PosterLooks.SOFA));
        assertNull(FixturePosters.previewNote(PosterLooks.SOFA, PosterLooks.SOFA));
        String[] note = FixturePosters.previewNote(PosterLooks.SOFA, FixturePosters.POSTER);
        assertEquals(FixturePosters.words(PosterLooks.SOFA) + " can't be made", note[0]);
        assertEquals("Fixture poster instead for this match", note[1]);
        assertEquals("Classic card instead for this match", FixturePosters.previewNote(FixturePosters.POSTER, FixturePosters.CLASSIC)[1]);
        for (String look : FixturePosters.MODES) {
            String[] n = FixturePosters.previewNote(look, FixturePosters.CLASSIC);
            if (n != null) assertTrue(look, n[0].length() <= 40 && n[1].length() <= 40);
        }
        // the game for a channel with no match: a big league first, then one on now, the next, one finished; the nearest
        long min = 60_000L;
        long plLater = FixturePosters.previewRank("eng.1", false, true, 300 * min), plLive = FixturePosters.previewRank("eng.1", true, false, -20 * min);
        long otherLive = FixturePosters.previewRank("sco.1", true, false, -20 * min), plDone = FixturePosters.previewRank("eng.1", false, false, -200 * min);
        assertTrue(plLive < plLater);
        assertTrue(plLater < plDone);
        assertTrue(plDone < otherLive);
        assertTrue(FixturePosters.previewRank("eng.1", false, true, 30 * min) < FixturePosters.previewRank("eng.1", false, true, 90 * min));
        assertTrue(FixturePosters.previewRank(null, false, true, 30 * min) > plDone);
    }

    @Test public void anotherGameLetsTheOldOneGo() {
        FixturePosters.Run r = new FixturePosters.Run(GOOD, (m, w, h) -> FixturePoster.prepare(ctx(), m, w, h), Runnable::run, Runnable::run);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1280, 720, 2L);
        assertTrue(r.ready("g1", 1280, 720));
        FixturePosters.Inputs other = inputs();
        other.gameId = "g2";
        r.tick(other, true, true, 40 * 60_000L, false, false, 0, -1, 1280, 720, 3L);
        assertFalse(r.ready("g1", 1280, 720));
        assertFalse(r.ready("g2", 1280, 720));
    }

    // ---- only perfect photos: the next player, else the classic card -------------------------------------------------------------

    @Test public void aPhotoShortOfPerfectTriesTheNextPlayerNeverTheKeeper() {
        // the home side's top scorer's photo finds two faces: the next one in the order takes his place
        World w = new World(java.util.Arrays.asList("Tom Norward"), 500);
        FixturePoster.Model m = FixturePosters.build(inputs(), w);
        try {
            assertTrue(FixturePoster.complete(m));
            assertEquals("Ben Nidfield", m.home.players[0].name);
            assertEquals("Luke Necond", m.home.players[1].name);
            assertEquals("Tom Sorward", m.away.players[0].name);
            assertFalse(w.tried.contains("Joe Neeper"));
        } finally {
            m.recycle();
        }
    }

    @Test public void aPosterWithAFailingPhotoFallsBackToTheClassicCard() {
        // all but one of the away side's photos fail (two faces; the keeper never tried): three perfect photos, no poster
        World w = new World(java.util.Arrays.asList("Tom Sorward", "Ben Sidfield", "Luke Second"), 500);
        FixturePoster.Model m = FixturePosters.build(inputs(), w);
        assertFalse(FixturePoster.complete(m));
        assertNull("never a poster with a stand-in", FixturePoster.prepare(ctx(), m, 1920, 1080));
        m.recycle();
        FixturePosters.Run r = new FixturePosters.Run(w, (md, ww, hh) -> FixturePoster.prepare(ctx(), md, ww, hh), Runnable::run, Runnable::run);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1920, 1080, 1L);
        r.tick(inputs(), true, true, 15 * 60_000L, false, false, 0, -1, 1920, 1080, 2L);
        assertEquals(1, r.incomplete);
        assertNull(r.model());
        assertFalse(r.ready("g1", 1920, 1080));
        assertNull(r.take("g1", FixturePosters.PRE, 1920, 1080));
        assertFalse(FixturePosters.usePoster(FixturePosters.POSTER, FixturePosters.PRE, r.ready("g1", 1920, 1080)));
        // too small a cut-out (under 400 across) fails the same way
        World small = new World(new ArrayList<>(), 360);
        FixturePoster.Model sm = FixturePosters.build(inputs(), small);
        assertFalse(FixturePoster.complete(sm));
        sm.recycle();
        // no photos at all: no poster, never a silhouette
        FixturePoster.Model none = FixturePosters.build(inputs(), NONE);
        assertFalse(FixturePoster.complete(none));
        assertNull(FixturePoster.prepare(ctx(), none, 1280, 720));
        none.recycle();
    }

    @Test public void theEyeLineAndGapAreTheSameForEveryPhotoSize() {
        for (int width : new int[]{500, 640}) {
            FixturePoster.Model m = model(true);
            for (FixturePoster.Side s : new FixturePoster.Side[]{m.home, m.away}) {
                for (FixturePoster.Player p : s.players) {
                    p.photo.recycle();
                    p.photo = mannequin(width, s.body);
                    p.eyes = mannequinEyes(p.photo, 1);
                }
            }
            FixturePoster p = FixturePoster.prepare(ctx(), m, 1920, 1080);
            m.recycle();
            try {
                FixturePoster.Layout l = p.layout();
                Bitmap b = frame(p, 1920, 1080, 2_400);
                // the inner home strip: the left eye (the right one is past the column's edge) on the eye line
                int y = Math.round(l.stripH * FixturePoster.EYE_LINE);
                int x = l.xs[1] + l.sw - Math.round(l.sw * FixturePoster.EYE_GAP / 2f);
                int dark = b.getPixel(x, y);
                assertTrue(width + ": the eye at " + x + "," + y + " " + Integer.toHexString(dark), luma(dark) < 70);
            } finally {
                p.recycle();
            }
        }
    }

    private static int luma(int c) {
        return (((c >> 16) & 0xFF) * 299 + ((c >> 8) & 0xFF) * 587 + (c & 0xFF) * 114) / 1000;
    }

    @Test public void theViewHandsBackStraightAfterTheReveal() {
        FixturePoster.Model m = model(false);
        FixturePoster p = FixturePoster.prepare(ctx(), m, 640, 360);
        m.recycle();
        FixturePosterView v = new FixturePosterView(ctx());
        boolean[] done = {false};
        List<String> sounds = new ArrayList<>();
        v.play(p, sounds::add, () -> done[0] = true);
        assertTrue(v.playing());
        v.stop();
        assertFalse(v.playing());
        assertFalse("stopped: not handed back", done[0]);
        p.recycle();
    }

    @Test public void thePosterAsksForPosterRushOnceAndTheCardDoesNot() throws Exception {
        FixturePoster.Model m = model(false);
        FixturePoster p = FixturePoster.prepare(ctx(), m, 640, 360);
        m.recycle();
        FixturePosterView v = new FixturePosterView(ctx());
        v.layout(0, 0, 640, 360);
        List<String> sounds = new ArrayList<>();
        v.play(p, sounds::add, () -> { });
        Canvas c = new Canvas(Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888));
        v.draw(c);
        v.draw(c);
        // once, as it starts, in place of the swishes in and out
        assertEquals(java.util.Collections.singletonList("poster-rush"), sounds);
        v.stop();
        p.recycle();
        // the classic card keeps its swish
        assertEquals(Sfx.SWISH, FixturePosters.revealSound(false));
        assertFalse(sounds.contains(FixturePosters.revealSound(false)));
        // and the rush is in the apps' sounds
        try (java.io.InputStream in = ctx().getAssets().open("broadcast/sfx/poster-rush.ogg")) {
            assertTrue(in.read() >= 0);
        }
    }
}
