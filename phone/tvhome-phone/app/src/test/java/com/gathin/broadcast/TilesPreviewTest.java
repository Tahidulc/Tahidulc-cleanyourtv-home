package com.gathin.broadcast;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The Tiles board drawn off any TV or phone on four made-up games (one in each of the Premier League, La Liga, Serie A and
 * the Bundesliga: a striped kit, hoops, a plain pair, a change kit), and its coming in and going out frame by frame; each
 * checked to draw, the pictures written only when PREVIEW_OUT names a folder (preview.out). The crests and the logos are
 * stand-ins drawn here (circles, rings): nothing of the clubs' or the competitions' is kept.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class TilesPreviewTest {
    private static final int ROW = 150;

    /** A made-up game: names, ESPN-like colours (body, trim) for each side, the competition's slug and name. */
    private static final class Game {
        final String slug, comp, home, away, hc, ha, ac, aa, code1, code2, score, clock;

        Game(String slug, String comp, String home, String code1, String hc, String ha, String away, String code2, String ac, String aa,
                String score, String clock) {
            this.slug = slug;
            this.comp = comp;
            this.home = home;
            this.away = away;
            this.hc = hc;
            this.ha = ha;
            this.ac = ac;
            this.aa = aa;
            this.code1 = code1;
            this.code2 = code2;
            this.score = score;
            this.clock = clock;
        }
    }

    private static final Game[] GAMES = {
            new Game("eng.1", "English Premier League", "Newcastle United", "NEW", "ffffff", "241f20", "Everton", "EVE", "003399", "ffffff", "2–1", "23:49"),
            new Game("esp.1", "Spanish LaLiga", "Real Madrid", "RMA", "ffffff", "00529f", "Barcelona", "BAR", "a50044", "004d98", "0–0", "12:05"),
            new Game("ita.1", "Italian Serie A", "AC Milan", "MIL", "fb090b", "000000", "Juventus", "JUV", "000000", "ffffff", "1–1", "55:12"),
            new Game("ger.1", "German Bundesliga", "Bayern Munich", "BAY", "dc052d", "0066b2", "Borussia Dortmund", "BVB", "fde100", "000000", "3–2", "89:40"),
            new Game("eng.1", "English Premier League", "Leeds United", "LEE", "ffffff", "1d428a", "Burnley", "BUR", "6c1d45", "99d6ea", "0–1", "61:20"),
            new Game("eng.1", "English Premier League", "Liverpool", "LIV", "c8102e", "00b2a9", "Manchester United", "MUN", "da291c", "fbe122", "1–0", "34:02"),
    };

    private static int hex(String h) {
        return Worn.hex(h);
    }

    /** A stand-in crest: a disc in a colour with its code (no club's real crest). */
    private static Bitmap crest(String code, int colour) {
        Bitmap b = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(120, 120, 112, p);
        p.setColor(colour);
        c.drawCircle(120, 120, 94, p);
        p.setColor(CompBug.ink(colour));
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(64);
        c.drawText(code, 120, 144, p);
        return b;
    }

    /** A stand-in logo: a ring with a bar through it, white (for a dark ground); none of any competition's marks. */
    private static Bitmap logo() {
        Bitmap b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(34);
        c.drawCircle(150, 150, 110, p);
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.rotate(-30, 150, 150);
        c.drawRect(40, 128, 260, 172, p);
        c.restore();
        return b;
    }

    private static CompBug.Data data(Game g, boolean lite) {
        CompBug.Data d = new CompBug.Data();
        d.home = g.code1;
        d.away = g.code2;
        d.homeName = g.home;
        d.awayName = g.away;
        d.score = g.score;
        d.clock = g.clock;
        d.comp = g.comp;
        int hb = hex(g.hc), ha = hex(g.ha), ab = hex(g.ac), aa = hex(g.aa);
        // as the apps run it: the clash noted from the clubs' own colours, the kits worn, the kits' types, the tiles' kits
        String id = "preview-" + g.home + g.away;
        Worn.forget();
        Worn.infer(id, hb, ha, ab, aa);
        int[] worn = Worn.pick(Worn.get(id), hb, ha, ab, aa);
        TilesBoard.Kit[] kits = TilesBoard.choose(Worn.typesOf(id), worn[0], worn[1], worn[2], worn[3], g.home, g.away);
        d.homeKit = kits[0];
        d.awayKit = kits[1];
        d.homeColour = worn[0];
        d.awayColour = worn[2];
        d.compKind = CompBug.forGame(g.slug, g.comp);
        d.homeCrest = crest(g.code1, worn[0] == 0xFFFFFFFF ? worn[1] : worn[0]);
        d.awayCrest = crest(g.code2, worn[2] == 0xFFFFFFFF ? worn[3] : worn[2]);
        d.logo = logo();
        d.popLite = lite;
        return d;
    }

    /** A blurred stadium for a ground: dark, with soft coloured lights. */
    private static void stadium(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF3A3F2A, 0xFF15170F, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        int[] cols = {0xAAD9A441, 0x99C0533A, 0x884A6FA5, 0x88F2D17A, 0x77A0382F, 0x8855774A};
        for (int i = 0; i < 26; i++) {
            float x = (i * 977 % 1000) / 1000f * w, y = (i * 613 % 1000) / 1000f * h, r = h * (0.18f + (i * 37 % 10) / 40f);
            p.setShader(new RadialGradient(x, y, r, cols[i % cols.length], 0x00000000, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
        }
        p.setShader(null);
    }

    private static Bitmap shot(CompBug bug, CompBug.Data d, int w, int h) {
        float bh = ROW * CompBug.Kind.TILES.tall, bw = bug.natural(CompBug.Kind.TILES, d, bh);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        stadium(c, w, h);
        c.save();
        c.translate((w - bw) / 2f, (h - bh) / 2f);
        bug.draw(c, CompBug.Kind.TILES, d, bw, bh);
        c.restore();
        return b;
    }

    private static int inked(Bitmap a, Bitmap bg) {
        int[] pa = new int[a.getWidth() * a.getHeight()], pb = new int[pa.length];
        a.getPixels(pa, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        bg.getPixels(pb, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        int n = 0;
        for (int i = 0; i < pa.length; i++) if (pa[i] != pb[i]) n++;
        return n;
    }

    private static void write(Bitmap b, String name) throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        File to = new File(out, name);
        to.getParentFile().mkdirs();
        try (FileOutputStream f = new FileOutputStream(to)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }

    @Test
    public void fourGamesInTheirCompetitionsColoursAndKits() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        int w = 1000, h = 330;
        Bitmap empty = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        stadium(new Canvas(empty), w, h);
        Bitmap sheet = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sheet);
        for (int i = 0; i < GAMES.length; i++) {
            CompBug.Data d = data(GAMES[i], false);
            Bitmap b = shot(bug, d, w, h);
            assertTrue(GAMES[i].home + " draws", inked(b, empty) > w * h / 25);
            write(b, "tiles-" + (i + 1) + "-" + GAMES[i].code1.toLowerCase() + "-" + GAMES[i].code2.toLowerCase() + ".png");
            if (i < 4) sc.drawBitmap(b, (i % 2) * w, (i / 2) * h, null);
        }
        write(sheet, "tiles-four.png");
        // the striped and the hooped kit are drawn as patterns, not plain: the pictures differ from a plain kit's
        CompBug.Data striped = data(GAMES[0], false), plain = data(GAMES[0], false);
        plain.homeKit = new TilesBoard.Kit("home", striped.homeKit.body, striped.homeKit.body, TilesBoard.Pattern.PLAIN, 0, false);
        assertTrue(inked(shot(bug, striped, w, h), shot(bug, plain, w, h)) > 2000);
        // Lite, and coming in: still draws
        CompBug.Data lite = data(GAMES[0], true);
        lite.pop = 0.5f;
        assertTrue(inked(shot(bug, lite, w, h), empty) > 1000);
    }

    /** The coming in (0.9 s) and going out (0.6 s) at 30 frames a second, written as frames for ffmpeg. */
    @Test
    public void thePopInAndOutFrames() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        int w = 1280, h = 360, fps = 30, n = 0;
        Bitmap empty = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        stadium(new Canvas(empty), w, h);
        int moved = 0;
        Bitmap last = null;
        // 0.3 s of nothing, in 0.9 s, 1.4 s held, out 0.6 s, 0.4 s of nothing
        int lead = fps * 3 / 10, in = Math.round(TilesBoard.IN_MS * fps / 1000f), hold = Math.round(1.4f * fps),
                out = Math.round(TilesBoard.OUT_MS * fps / 1000f), tail = Math.round(0.4f * fps);
        for (int i = 0; i < lead + in + hold + out + tail; i++) {
            CompBug.Data d = data(GAMES[0], false);
            if (i < lead) d.pop = 0f;
            else if (i < lead + in) d.pop = (i - lead + 1) / (float) in;
            else if (i < lead + in + hold) d.pop = 1f;
            else if (i < lead + in + hold + out) {
                d.pop = 1f - (i - lead - in - hold + 1) / (float) out;
                d.popClosing = true;
            } else d.pop = 0f;
            d.popClosing = d.popClosing || i >= lead + in + hold;
            Bitmap b = shot(bug, d, w, h);
            if (last != null && inked(b, last) > 0) moved++;
            last = b;
            write(b, String.format("frames/f%04d.png", n++));
        }
        assertTrue("it moves", moved > in);
    }

    /**
     * The going out (0.6 s) at 30 frames a second: the score and clock fade as the tiles slide together over the panel and
     * squeeze it away, then, the tiles side by side, the whole board goes off. Frames for ffmpeg and three stills (board up,
     * tiles together, gone).
     */
    @Test
    public void theCloseFrames() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        int w = 1280, h = 360, fps = 30, n = 0;
        int hold = fps / 2, out = Math.round(TilesBoard.OUT_MS * fps / 1000f), tail = 8;
        Bitmap together = null, gone = null, up = null;
        boolean met = false;
        for (int i = 0; i < hold + out + tail; i++) {
            CompBug.Data d = data(GAMES[0], false);
            d.pop = i < hold ? 1f : i < hold + out ? 1f - (i - hold + 1) / (float) out : 0f;
            d.popClosing = i >= hold;
            Bitmap b = shot(bug, d, w, h);
            if (i == hold - 1) up = b;
            TilesBoard.Phase ph = TilesBoard.phase(d.pop, d.popClosing, false);
            if (!met && i >= hold && ph.slide == 0f && d.pop > 0f) {
                met = true;
                together = b;
            }
            if (i == hold + out + tail - 1) gone = b;
            write(b, String.format("close/c%04d.png", n++));
        }
        assertTrue("the tiles meet before the board goes", met);
        write(up, "tiles-close-1-up.png");
        write(together, "tiles-close-2-together.png");
        write(gone, "tiles-close-3-gone.png");
    }

    /** The tile's right edge, as drawn, is where a pop-out joined to the board starts (within a pixel). */
    @Test
    public void thePopOutStartsAtTheTilesRightEdge() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        for (int row : new int[]{60, 120, 200}) {
            float bh = row * CompBug.Kind.TILES.tall;
            CompBug.Data d = data(GAMES[0], false);
            int bw = Math.round(bug.natural(CompBug.Kind.TILES, d, bh));
            Bitmap b = Bitmap.createBitmap(bw, Math.round(bh), Bitmap.Config.ARGB_8888);
            bug.draw(new Canvas(b), CompBug.Kind.TILES, d, bw, bh);
            // along the middle of the panel's height, from the right: the first column the tile fills (opaque)
            int y = Math.round(row * (TilesBoard.PANEL_TOP + TilesBoard.PANEL_FOOT) / 2f), x = bw - 1;
            while (x > 0 && (b.getPixel(x, y) >>> 24) < 0xF0) x--;
            float edge = x + 1, expect = TilesBoard.stripLeft(bw, row);
            assertTrue("row " + row + ": tile edge " + edge + " vs " + expect, Math.abs(edge - expect) <= 1.5f);
            // the middle of the panel at the same height is the panel: the pop-out's height is the panel's
            TilesBoard.Join j = TilesBoard.join(row);
            assertTrue(j.top >= 0 && j.top + j.height <= row);
        }
    }

    /** The minutes added: a small tab under the middle panel in the competition's colour, the clock red, the same words as every look. */
    @Test
    public void theMinutesAddedHangFromThePanelInTheCompetitionsColour() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        int w = 1000, h = 330;
        Bitmap sheet = Bitmap.createBitmap(w, h * 2, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sheet);
        int row = 0;
        for (int g : new int[]{0, 1}) {
            CompBug.Data plain = data(GAMES[g], false), tabbed = data(GAMES[g], false);
            plain.clock = tabbed.clock = "90:41";
            plain.stoppage = tabbed.stoppage = true;
            tabbed.added = "+4";
            Bitmap a = shot(bug, plain, w, h), b = shot(bug, tabbed, w, h);
            // the board is no wider for it (the tab hangs from the panel), and it draws below the panel's foot
            float bh = ROW * CompBug.Kind.TILES.tall;
            assertTrue(bug.natural(CompBug.Kind.TILES, plain, bh) == bug.natural(CompBug.Kind.TILES, tabbed, bh));
            assertTrue(inked(b, a) > 800);
            sc.drawBitmap(b, 0, row++ * h, null);
        }
        write(sheet, "tiles-added-time.png");
    }
}
