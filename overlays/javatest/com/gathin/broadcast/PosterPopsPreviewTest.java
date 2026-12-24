package com.gathin.broadcast;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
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
 * The card poster's looks as kick-off and goal pop-ups (PosterPops), to look at: the card at its real size on a 1080p
 * frame at several of the Pop-up places, beside the Classic pop-up's own place and size (an outline: that one is a
 * page, not drawn here), at the three Pop-up sizes, in each look there is artwork for, and on a phone. The pictures are
 * the app's own artwork pack's (the build adds it when it is there; without it nothing is drawn). Written only when
 * PREVIEW_OUT names a folder (preview.out); never committed.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PosterPopsPreviewTest {
    private static final int ACCENT = 0xFFFFB547;
    /** The Classic pop-up's own place on a 1080p frame (kickoff.js: the bar opens from 411 to 1509, its crests 94 round 918). */
    private static final RectF CLASSIC = new RectF(411, 824, 1509, 1012);
    /** A scoreboard top left, as most have it: {left, top, width, height}. */
    private static final int[] BOARD = {96, 54, 520, 96};

    private static File out() {
        String o = System.getProperty("preview.out", "");
        return o.isEmpty() ? null : new File(o, "popups");
    }

    private static void save(Bitmap b, File f) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** The artwork only: no network, no photos (a look with a finished picture needs none). */
    private static FixturePosters.World world(PosterArt art) {
        return new FixturePosters.World() {
            @Override public String json(String url) { return null; }
            @Override public List<String[]> photos(FixturePosters.Starter who, String club, String clubId) { return new ArrayList<>(); }
            @Override public float[] eyes(Bitmap photo) { return null; }
            @Override public Bitmap picture(String url, int px) { return null; }
            @Override public Bitmap stadium(String venue, String homeClub, String homeId) { return null; }
            @Override public PosterArt art() { return art; }
        };
    }

    /** A frame standing in for the picture: a pitch's greens, the scoreboard's place, the Classic pop-up's place. */
    private static Bitmap frame(int sw, int sh, int[] board, boolean classic, String say) {
        Bitmap b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, sh, 0xFF2F6B3A, 0xFF1C4426, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, sw, sh, p);
        p.setShader(null);
        p.setColor(0x14FFFFFF);
        for (int i = 0; i < 8; i += 2) cv.drawRect(i * sw / 8f, 0, (i + 1) * sw / 8f, sh, p);
        float k = sh / 1080f;
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(0xFFFFFFFF);
        t.setTextSize(24 * k);
        if (board[2] > 0) {
            p.setColor(0xE6101522);
            cv.drawRoundRect(new RectF(board[0], board[1], board[0] + board[2], board[1] + board[3]), 14 * k, 14 * k, p);
            cv.drawText("Scoreboard", board[0] + 24 * k, board[1] + board[3] / 2f + 9 * k, t);
        }
        if (classic) {
            float kx = sw / 1920f;
            RectF r = new RectF(CLASSIC.left * kx, CLASSIC.top * k, CLASSIC.right * kx, CLASSIC.bottom * k);
            Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
            d.setStyle(Paint.Style.STROKE);
            d.setStrokeWidth(3 * k);
            d.setColor(0xFFFFFFFF);
            d.setPathEffect(new DashPathEffect(new float[]{14 * k, 10 * k}, 0));
            cv.drawRoundRect(r, 10 * k, 10 * k, d);
            cv.drawText("Classic pop-up: its place and size (" + Math.round(r.width()) + " x " + Math.round(r.height()) + ")", r.left + 20 * k, r.top + 40 * k, t);
        }
        if (say != null) {
            t.setTextSize(28 * k);
            cv.drawText(say, sw / 2f - t.measureText(say) / 2f, sh * 0.5f, t);
        }
        return b;
    }

    /** A side's crest for a preview: the file named as its address ends, in the previews' own "crests-in" folder (none there: its code is lettered). */
    private static Bitmap crest(String url) {
        String o = System.getProperty("preview.out", "");
        if (o.isEmpty() || url == null || url.isEmpty()) return null;
        File f = new File(new File(o, "crests-in"), url.substring(url.lastIndexOf('/') + 1));
        return f.isFile() ? android.graphics.BitmapFactory.decodeFile(f.getPath()) : null;
    }

    /** The card as the apps make it: the picture, the moment's words, the two crests, the competition's shades. */
    private static Bitmap card(Context c, PosterPops.Still st, String kind, FixturePosters.Inputs in, int w, int h, int band) {
        return PosterPops.compose(c, st.picture, words(kind, in), crest(in.match.homeCrestUrl), crest(in.match.awayCrestUrl),
                BroadcastPop.shades("", "Premier League"), w, h, band);
    }

    private static PosterPops.Words words(String kind, FixturePosters.Inputs in) {
        BroadcastData.Match m = in.match;
        boolean goal = "restart".equals(kind);
        boolean score = goal || "full".equals(kind) || "second".equals(kind);
        return PosterPops.words(kind, m.homeName, m.awayName, m.homeShort, m.awayShort, score ? 2 : 0, score ? 1 : 0,
                goal ? TrySamples.SCORER : "", "", goal ? "67'" : "", "UEFA Champions League");
    }

    @Test public void theCardAtItsRealSizeBesideTheClassicPopUp() throws Exception {
        File out = out();
        assumeTrue("PREVIEW_OUT not set", out != null);
        Context c = RuntimeEnvironment.getApplication();
        PosterArt art = new PosterArt(c, (url, max) -> null);
        long now = System.currentTimeMillis();
        PosterArt.Manifest m = art.manifest(now);
        assumeTrue("no artwork pack in this build", m != null);
        List<PosterPreviews.Try> sofa = PosterPreviews.examples(m, PosterTheme.EDITORIAL_CHESTERFIELD, now);
        assumeTrue("no sofa artwork in the pack", !sofa.isEmpty());
        FixturePosters.World world = world(art);
        String look = PosterLooks.name(PosterTheme.EDITORIAL_CHESTERFIELD);
        FixturePosters.Inputs in = PosterPreviews.inputs(sofa.get(0), look);
        in.channel = "Homefield Sport";

        // the three Pop-up places, at the middle size: kick-off, then a goal
        int sw = 1920, sh = 1080;
        PosterPops.Still s = PosterPops.make(c, in, world, sw, sh, 1f, false);
        assertNotNull("the sofa's card was not made", s);
        String[][] shots = {{PopUps.BOTTOM_RIGHT, "kickoff"}, {PopUps.TOP_RIGHT, "restart"}, {PopUps.UNDER, "restart"}, {PopUps.BOTTOM_LEFT, "second"},
                {PopUps.LOWER_THIRD, "full"}};
        for (String[] shot : shots) {
            int[] f = PosterPops.fit(shot[0], s.aspect(), sw, sh, BOARD[0], BOARD[1], BOARD[2], BOARD[3], 1f, false);
            assertNotNull(shot[0], f);
            Bitmap card = card(c, s, shot[1], in, f[2], f[3], f[4]);
            boolean classic = true;
            Bitmap fr = frame(sw, sh, BOARD, classic, "Studio sofa poster, " + shot[1] + ", place " + shot[0] + ", size 1.5x: " + f[2] + " x " + f[3]);
            new Canvas(fr).drawBitmap(card, f[0], f[1], null);
            save(fr, new File(out, "tv-sofa-" + shot[1] + "-" + shot[0] + ".png"));
            card.recycle();
            fr.recycle();
        }
        s.recycle();

        // the three Pop-up sizes side by side (each made at its own size, as the app makes it)
        Bitmap fr = frame(sw, sh, new int[]{0, 0, 0, 0}, false, null);
        Canvas cv = new Canvas(fr);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(0xFFFFFFFF);
        t.setTextSize(26);
        int x = 96;
        for (String size : PopUps.SIZES) {
            float scale = PosterPops.scale(size);
            PosterPops.Still st = PosterPops.make(c, in, world, sw, sh, scale, false);
            assertNotNull(size, st);
            int[] box = PosterPops.size(st.aspect(), sw, sh, scale, false);
            Bitmap card = card(c, st, "restart", in, box[0], box[1], box[2]);
            cv.drawBitmap(card, x, sh - 54 - box[1], null);
            cv.drawText("Pop-up size " + PopUps.sizeWords(size) + ": " + box[0] + " x " + box[1], x, sh - 54 - box[1] - 16, t);
            x += box[0] + 120;
            card.recycle();
            st.recycle();
        }
        save(fr, new File(out, "tv-sofa-sizes.png"));
        fr.recycle();

        // every look the pack has artwork for: its kick-off, goal and full-time cards in a row, at the middle size
        fr = frame(2400, 3700, new int[]{0, 0, 0, 0}, false, null);
        cv = new Canvas(fr);
        t.setTextSize(26);
        int y = 70;
        List<Object[]> made = new ArrayList<>();
        for (PosterTheme theme : PosterTheme.values()) {
            List<PosterPreviews.Try> ex = PosterPreviews.examples(m, theme, now);
            if (ex.isEmpty()) continue;
            FixturePosters.Inputs ti = PosterPreviews.inputs(ex.get(0), PosterLooks.name(theme));
            ti.channel = "Homefield Sport";
            PosterPops.Still st = PosterPops.make(c, ti, world, sw, sh, 1f, false);
            if (st == null) continue;
            int[] box = PosterPops.size(st.aspect(), sw, sh, 1f, false);
            cv.drawText(PosterPops.words(PosterPops.PREFIX + PosterLooks.name(theme)) + ": " + box[0] + " x " + box[1], 40, y - 16, t);
            x = 40;
            for (String kind : new String[]{"kickoff", "restart", "full"}) {
                Bitmap card = card(c, st, kind, ti, box[0], box[1], box[2]);
                cv.drawBitmap(card, x, y, null);
                x += box[0] + 30;
                card.recycle();
            }
            y += box[1] + 80;
            made.add(new Object[]{theme, ti, st, box});
        }
        save(fr, new File(out, "tv-looks.png"));
        fr.recycle();

        // each look's way in: the card a fifth, two fifths, three fifths, four fifths of the way, and there
        float[] steps = {0.2f, 0.4f, 0.6f, 0.8f, 1f};
        fr = frame(2400, 3700, new int[]{0, 0, 0, 0}, false, null);
        cv = new Canvas(fr);
        y = 70;
        for (Object[] o : made) {
            PosterTheme theme = (PosterTheme) o[0];
            FixturePosters.Inputs ti = (FixturePosters.Inputs) o[1];
            PosterPops.Still st = (PosterPops.Still) o[2];
            int[] box = (int[]) o[3];
            float k = Math.min(1f, (2400 - 40 - 20 * steps.length) / (float) (steps.length * box[0]));
            cv.drawText(PosterPops.words(PosterPops.PREFIX + PosterLooks.name(theme)) + ": its way in", 40, y - 16, t);
            LivePopUpView v = new LivePopUpView(c);
            v.setLayoutParams(new android.widget.FrameLayout.LayoutParams(box[0], box[1]));
            v.layout(0, 0, box[0], box[1]);
            v.motion(PosterPops.motion(st.look), box[2]);
            v.show("full", card(c, st, "full", ti, box[0], box[1], box[2]), 60_000L, false, 0f, 0f, null, null);
            for (int i = 0; i < steps.length; i++) {
                v.at(steps[i]);
                cv.save();
                cv.translate(40 + i * (box[0] * k + 20), y);
                cv.scale(k, k);
                v.draw(cv);
                cv.restore();
            }
            v.stop();
            y += Math.round(box[1] * k) + 80;
            st.recycle();
        }
        save(fr, new File(out, "tv-motion.png"));
        fr.recycle();

        // a phone, held sideways: a taller share of a smaller picture
        int pw = 2340, ph = 1080;
        int[] pb = {70, 54, 560, 100};
        PosterPops.Still ps = PosterPops.make(c, in, world, pw, ph, 1f, true);
        assertNotNull(ps);
        for (String[] shot : new String[][]{{PopUps.BOTTOM_RIGHT, "restart"}, {PopUps.UNDER, "kickoff"}}) {
            int[] f = PosterPops.fit(shot[0], ps.aspect(), pw, ph, pb[0], pb[1], pb[2], pb[3], 1f, true);
            assertNotNull(f);
            Bitmap card = card(c, ps, shot[1], in, f[2], f[3], f[4]);
            Bitmap pf = frame(pw, ph, pb, false, "Phone: studio sofa poster, " + shot[1] + ", place " + shot[0] + ": " + f[2] + " x " + f[3]);
            new Canvas(pf).drawBitmap(card, f[0], f[1], null);
            save(pf, new File(out, "phone-sofa-" + shot[1] + "-" + shot[0] + ".png"));
            card.recycle();
            pf.recycle();
        }
        ps.recycle();
    }
}
