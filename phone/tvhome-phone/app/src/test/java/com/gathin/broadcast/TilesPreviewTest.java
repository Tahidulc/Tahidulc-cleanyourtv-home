package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
        Bitmap sheet = Bitmap.createBitmap(w, h * 3, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sheet);
        int row = 0;
        for (int g : new int[]{0, 1, 2}) {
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

    // ---- the middle panel shows the competition's icon mark, never its name in words ------------------------------------------

    private static final String[][] COMPS = {
            {"Premier League", "eng.1", "pl"}, {"Championship", "eng.2", "championship"}, {"FA Cup", "eng.fa", "facup"},
            {"League Cup", "eng.league_cup", "leaguecup"}, {"La Liga", "esp.1", "laliga"}, {"Serie A", "ita.1", "seriea"},
            {"Bundesliga", "ger.1", "bundesliga"}, {"Ligue 1", "fra.1", "ligue1"}, {"Eredivisie", "ned.1", "eredivisie"},
            {"Scottish Premiership", "sco.1", "spfl"}, {"Liga Portugal", "por.1", "ligaportugal"}, {"MLS", "usa.1", "mls"},
            {"Champions League", "uefa.champions", "ucl"}, {"Europa League", "uefa.europa", "uel"},
            {"Conference League", "uefa.europa.conf", "uecl"}, {"Nations League", "uefa.nations", "nations"}};

    private static Bitmap mark(Context ctx, String key) throws Exception {
        try (java.io.InputStream in = ctx.getAssets().open("broadcast/marks/" + key + ".png")) {
            return android.graphics.BitmapFactory.decodeStream(in);
        }
    }

    /** The bounding box {l, t, r, b} of what two same-sized pictures differ in, in the rows between top and foot; null for none. */
    private static int[] differBox(Bitmap a, Bitmap b, int x0, int x1, int y0, int y1) {
        int l = Integer.MAX_VALUE, t = Integer.MAX_VALUE, r = -1, bt = -1;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    bt = Math.max(bt, y);
                }
            }
        }
        return r < 0 ? null : new int[]{l, t, r, bt};
    }

    @Test
    public void theMiddlePanelDrawsTheCompetitionsIconAloneAndNeverItsWords() throws Exception {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        StringBuilder none = new StringBuilder();
        int icons = 0;
        for (String[] c : COMPS) {
            CompBug.Data with = data(GAMES[0], false), without = data(GAMES[0], false);
            for (CompBug.Data d : new CompBug.Data[]{with, without}) {
                d.comp = c[0];
                d.compKind = CompBug.forGame(c[1], c[0]);
                d.score = "0–0";
                d.clock = "";
            }
            with.logo = mark(ctx, c[2]);
            without.logo = null;
            float bh = ROW * CompBug.Kind.TILES.tall;
            int bw = Math.round(bug.natural(CompBug.Kind.TILES, with, bh));
            Bitmap a = Bitmap.createBitmap(bw, Math.round(bh), Bitmap.Config.ARGB_8888), b = Bitmap.createBitmap(bw, Math.round(bh), Bitmap.Config.ARGB_8888);
            bug.draw(new Canvas(a), CompBug.Kind.TILES, with, bw, bh);
            bug.draw(new Canvas(b), CompBug.Kind.TILES, without, bw, bh);
            // the panel between the tiles, its height from top to foot
            float u = bh / TilesBoard.TALL;
            int x0 = Math.round(u * (TilesBoard.PAD + 1f) + u * 0.5f), x1 = Math.round(bw - u * (TilesBoard.PAD + 1f) - u * 0.5f);
            int y0 = Math.round(u * TilesBoard.PANEL_TOP) + 1, y1 = Math.round(u * TilesBoard.PANEL_FOOT) - 1;
            int[] box = differBox(a, b, x0, x1, y0, y1);
            if (box == null) {
                none.append(c[0]).append('\n');
                continue;
            }
            icons++;
            // an icon: about as wide as it is high (never the wide band of a wordmark), within the panel's height, centred
            float bwid = box[2] - box[0] + 1, bhei = box[3] - box[1] + 1, panel = y1 - y0;
            assertTrue(c[0] + " is an icon, not words: " + bwid + " x " + bhei, bwid / bhei < TilesBoard.ICON_ASPECT + 0.3f);
            assertTrue(c[0] + " fits the panel: " + bhei + " of " + panel, bhei <= panel * 0.96f && bhei >= panel * 0.3f);
            assertTrue(c[0] + " centred", Math.abs((box[0] + box[2]) / 2f - (x0 + x1) / 2f) < (x1 - x0) * 0.12f);
        }
        assertTrue("some competitions have an icon: " + icons, icons >= 6);
        String out = System.getProperty("preview.out", "");
        if (!out.isEmpty()) {
            new File(out).mkdirs();
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "tiles-competitions-no-icon.txt"))) {
                w.write(none.toString());
            }
        }
        // an emblem alone is drawn; a wide wordmark with nothing separable to cut is not drawn at all
        CompBug.Data emblem = data(GAMES[0], false), plain = data(GAMES[0], false), words = data(GAMES[0], false);
        Bitmap round = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Canvas rc = new Canvas(round);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        rc.drawCircle(60, 60, 54, p);
        Bitmap band = Bitmap.createBitmap(700, 100, Bitmap.Config.ARGB_8888);
        new Canvas(band).drawRect(0, 38, 700, 62, p);
        emblem.logo = round;
        words.logo = band;
        plain.logo = null;
        float bh = ROW * CompBug.Kind.TILES.tall;
        int bw = Math.round(bug.natural(CompBug.Kind.TILES, plain, bh));
        Bitmap[] got = new Bitmap[3];
        CompBug.Data[] ds = {plain, emblem, words};
        for (int k = 0; k < 3; k++) {
            ds[k].score = "0–0";
            ds[k].clock = "";
            got[k] = Bitmap.createBitmap(bw, Math.round(bh), Bitmap.Config.ARGB_8888);
            bug.draw(new Canvas(got[k]), CompBug.Kind.TILES, ds[k], bw, bh);
        }
        float u2 = bh / TilesBoard.TALL;
        int ax0 = Math.round(u2 * 1.6f), ax1 = Math.round(bw - u2 * 1.6f), ay0 = Math.round(u2 * 0.1f), ay1 = Math.round(u2 * 0.95f);
        assertNotNull("the emblem is drawn", differBox(got[0], got[1], ax0, ax1, ay0, ay1));
        assertNull("a wordmark with no icon in it is not drawn", differBox(got[0], got[2], ax0, ax1, ay0, ay1));
    }

    // ---- flat: the tiles and the board have no shadow, gloss, shading or rim ----------------------------------------------------

    @Test
    public void theTilesAreCompletelyFlatAndTheBoardCastsNoShadow() {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        int body = 0xFF1B458F, second = 0xFFFFFFFF;
        float bh = ROW * CompBug.Kind.TILES.tall;
        for (int pattern = 0; pattern < 2; pattern++) {
            CompBug.Data d = data(GAMES[0], false);
            d.homeKit = pattern == 0 ? new TilesBoard.Kit("home", body, body, null, 0, false)
                    : new TilesBoard.Kit("home", body, second, TilesBoard.Pattern.STRIPES, 5, true);
            d.homeCrest = null;
            d.awayCrest = null;
            d.score = "0–0";
            d.clock = "";
            int bw = Math.round(bug.natural(CompBug.Kind.TILES, d, bh)), hh = Math.round(bh);
            Bitmap b = Bitmap.createBitmap(bw, hh, Bitmap.Config.ARGB_8888);
            bug.draw(new Canvas(b), CompBug.Kind.TILES, d, bw, bh);
            float u = bh / TilesBoard.TALL;
            int left = Math.round(TilesBoard.PAD * u), size = Math.round(u);
            // no shadow: clear (nothing drawn) just below the tile, beside it and above it
            assertEquals("below", 0, b.getPixel(left + size / 5, size + 3) >>> 24);
            assertEquals("below, further", 0, b.getPixel(left + size / 5, size + Math.round(u * 0.1f)) >>> 24);
            assertEquals("left", 0, b.getPixel(Math.max(0, left - 3), size / 2) >>> 24);
            // no shading, gloss or rim: one colour from the top of the tile's body to its foot, and at its very edge
            // (plain: the body's own; striped: the body's stripes at the same column are the same colour top to foot)
            int x = left + Math.round(size * 0.035f), top = Math.round(size * 0.18f), mid = Math.round(size * 0.5f), foot = Math.round(size * 0.84f);
            int c0 = b.getPixel(x, top);
            assertEquals("top and middle", c0, b.getPixel(x, mid));
            assertEquals("top and foot", c0, b.getPixel(x, foot));
            assertEquals("the edge", c0, b.getPixel(left + 2, mid));
            if (pattern == 0) assertEquals("the kit's own colour", body, c0);
            else assertTrue("a stripe's flat colour", c0 == body || c0 == second);
            // the middle panel flat too: the same colour at its top and its foot, beside the score
            int px = Math.round(bw / 2f - u * 0.7f);
            int pt = Math.round(u * TilesBoard.PANEL_TOP) + 3, pf = Math.round(u * TilesBoard.PANEL_FOOT) - 3;
            assertEquals("panel flat", b.getPixel(px, pt), b.getPixel(px, pf));
        }
    }

    @Test
    public void theAddedTimeTabSpansTheBoardsWholeWidthUnderIt() {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        float bh = ROW * CompBug.Kind.TILES.tall;
        for (int game : new int[]{0, 1}) {
            CompBug.Data plain = data(GAMES[game], false), tabbed = data(GAMES[game], false);
            tabbed.added = "+4";
            int bw = Math.round(bug.natural(CompBug.Kind.TILES, plain, bh)), hh = Math.round(bh);
            Bitmap a = Bitmap.createBitmap(bw, hh, Bitmap.Config.ARGB_8888), b = Bitmap.createBitmap(bw, hh, Bitmap.Config.ARGB_8888);
            bug.draw(new Canvas(a), CompBug.Kind.TILES, plain, bw, bh);
            bug.draw(new Canvas(b), CompBug.Kind.TILES, tabbed, bw, bh);
            float u = bh / TilesBoard.TALL;
            // under the tiles (below their feet), in the tab's straight part: from the left tile's outer edge to the right tile's
            int y = Math.round(u * 1.1f), lo = -1, hi = -1;
            for (int x = 0; x < bw; x++) {
                if ((a.getPixel(x, y) != b.getPixel(x, y))) {
                    if (lo < 0) lo = x;
                    hi = x;
                }
            }
            assertTrue("drawn", lo >= 0);
            float left = TilesBoard.PAD * u, right = bw - TilesBoard.PAD * u;
            assertEquals("left edge " + lo, left, lo, 1.5f);
            assertEquals("right edge " + hi, right, hi + 1, 1.5f);
        }
    }

    /** ESPN's Premier League logo as the TV gets it (the league's logo address: a square), made up: a lion's head and crown over "Premier League". */
    static Bitmap espnLikePremierLeague() {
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
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(92);
        c.drawText("Premier", 110, 395, p);
        c.drawText("League", 110, 485, p);
        return b;
    }

    @Test
    public void thePremierLeaguePanelDrawsTheLionAloneNeverItsName() {
        Context ctx = RuntimeEnvironment.getApplication();
        CompBug bug = new CompBug(ctx);
        Bitmap logo = espnLikePremierLeague();
        // the cut: the lion with its crown, nothing of the letters (a head and its crown: taller than wide, well short of the whole)
        Bitmap icon = CompBug.iconCut(logo);
        assertNotNull(icon);
        assertTrue("icon " + icon.getWidth() + "x" + icon.getHeight(), icon.getHeight() < 330 && icon.getHeight() > 200 && icon.getWidth() < icon.getHeight());
        // drawn in the middle panel, with and without it: what the logo adds is that icon's shape (a square drawn whole would add its name too)
        CompBug.Data with = data(GAMES[0], false), without = data(GAMES[0], false);
        for (CompBug.Data d : new CompBug.Data[]{with, without}) {
            d.comp = "English Premier League";
            d.compKind = CompBug.forGame("eng.1", "English Premier League");
            d.score = "";   // no figures over it: only what the logo adds shows
            d.clock = "";
        }
        with.logo = logo;
        without.logo = null;
        float bh = ROW * CompBug.Kind.TILES.tall;
        int bw = Math.round(bug.natural(CompBug.Kind.TILES, with, bh)), hh = Math.round(bh);
        Bitmap a = Bitmap.createBitmap(bw, hh, Bitmap.Config.ARGB_8888), b = Bitmap.createBitmap(bw, hh, Bitmap.Config.ARGB_8888);
        bug.draw(new Canvas(a), CompBug.Kind.TILES, with, bw, bh);
        bug.draw(new Canvas(b), CompBug.Kind.TILES, without, bw, bh);
        float u = bh / TilesBoard.TALL;
        int x0 = Math.round(u * (TilesBoard.PAD + 1f) + u * 0.5f), x1 = Math.round(bw - u * (TilesBoard.PAD + 1f) - u * 0.5f);
        int y0 = Math.round(u * TilesBoard.PANEL_TOP) + 1, y1 = Math.round(u * TilesBoard.PANEL_FOOT) - 1;
        int[] box = differBox(a, b, x0, x1, y0, y1);
        assertNotNull("drawn", box);
        float bwid = box[2] - box[0] + 1, bhei = box[3] - box[1] + 1;
        // the lion's own shape (about 0.8 wide for high), not a square's (1.0 and more, its name in it)
        assertTrue("aspect " + bwid + " x " + bhei + " box " + box[0] + "," + box[1] + " icon " + icon.getWidth() + "x" + icon.getHeight() + " bw " + bw + " u " + u, bwid / bhei < 0.95f && bwid / bhei > 0.55f);
    }
}
