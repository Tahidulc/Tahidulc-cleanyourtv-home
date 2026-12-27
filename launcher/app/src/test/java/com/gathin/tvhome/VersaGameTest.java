package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import org.junit.After;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Home's heading and big picture for a game of Versa TV's row (VersaGame, VersaScene). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi", application = android.app.Application.class)
public class VersaGameTest {
    @After public void after() {
        TapoStream.never = false;
        TapoMotion.never = false;
    }

    /** A poster like Versa TV's: words on a pale wall shading darker downwards, two figures on a sofa in two colours. */
    static Bitmap poster(boolean players) {
        Bitmap b = Bitmap.createBitmap(291, 463, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int y = 0; y < 463; y++) {
            p.setColor(Color.rgb(222 - y / 12, 220 - y / 12, 212 - y / 12));
            c.drawRect(0, y, 291, y + 1, p);
        }
        p.setColor(0xFF222222);
        c.drawRect(90, 20, 200, 34, p);
        c.drawRect(60, 60, 110, 90, p);
        c.drawRect(180, 60, 230, 90, p);
        if (!players) return b;
        p.setColor(0xFFA01818);
        c.drawRect(4, 270, 145, 400, p);
        p.setColor(0xFF3C78D8);
        c.drawRect(145, 270, 287, 400, p);
        for (int k = 0; k < 2; k++) {
            float x = 80 + k * 130;
            p.setColor(0xFF6B4630);
            c.drawCircle(x, 232, 16, p);
            p.setColor(k == 0 ? 0xFFD02020 : 0xFF2050C0);
            c.drawRect(x - 30, 246, x + 30, 340, p);
        }
        p.setColor(0xFF9A958C);
        c.drawRect(0, 400, 291, 463, p);
        return b;
    }

    @Test public void thePosterIsShadedIntoTheBackground() {
        VersaScene.Scene s = VersaScene.make(poster(true), 1f);
        assertNotNull(s);
        assertEquals(VersaScene.W, s.picture.getWidth());
        // Nothing at the hero's left edge or foot, the wall to its right edge, darker there; the player whole where one belongs.
        assertEquals(0, Color.alpha(s.picture.getPixel(1, 200)));
        assertEquals(255, Color.alpha(s.picture.getPixel(VersaScene.W - 2, 200)));
        assertTrue(Color.green(s.picture.getPixel(VersaScene.W - 2, 200)) < 110);
        assertEquals(0, Color.alpha(s.picture.getPixel(500, VersaScene.END + 2)));
        assertEquals(0xFF7F8CA8, VersaScene.colour(new int[100 * 100], 100, 100, 0, 50));
        float k = VersaScene.WIDE / 291f;
        int shirt = s.picture.getPixel(Math.round(VersaScene.X + 80 * k), Math.round(VersaScene.Y + 55 * k));
        assertTrue(Color.alpha(shirt) > 200);
        assertTrue(Color.red(shirt) > 90 && Color.green(shirt) < 60);
        // Between the heads the poster's own wall is there, turned down so white words read near it.
        int between = s.picture.getPixel(Math.round(VersaScene.X + 145 * k), Math.round(VersaScene.Y + 20 * k));
        assertTrue(Color.alpha(between) > 200);
        assertTrue(Color.green(between) < 170);
        assertTrue(Color.red(s.home) > Color.blue(s.home));
        assertTrue(Color.blue(s.away) > Color.red(s.away));
    }

    @Test public void noPlayersNoPicture() {
        assertNull(VersaScene.make(poster(false), 1f));
        assertNull(VersaScene.make(Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888), 1f));
    }

    @Test public void leaguesDaysAndLogos() {
        assertEquals("basketball/nba", VersaGame.league("nba:401", "NBA"));
        assertEquals("soccer/eng.1", VersaGame.league("football:7", "Premier League"));
        assertNull(VersaGame.league("tennis:7", "ATP"));
        // 01:00 on the 27th in London is still the 26th's games in New York.
        assertEquals("20261226", VersaGame.day(1798333200000L));
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/bkn.png", VersaGame.dark("https://a.espncdn.com/i/teamlogos/nba/500/scoreboard/bkn.png"));
        assertEquals("https://a.espncdn.com/i/teamlogos/soccer/500/361.png", VersaGame.dark("https://a.espncdn.com/i/teamlogos/soccer/500/361.png"));
    }

    private static final String BOARD = "{\"leagues\":[{\"logos\":[{\"href\":\"https://a/leagues/500/nba.png\"}]}],\"events\":[{\"id\":\"9\"},{\"id\":\"401\","
            + "\"status\":{\"type\":{\"state\":\"in\",\"shortDetail\":\"5:30 - 4th\"}},\"competitions\":[{\"competitors\":["
            + "{\"homeAway\":\"home\",\"score\":\"110\",\"team\":{\"logo\":\"https://a/teamlogos/nba/500/scoreboard/wsh.png\"}},"
            + "{\"homeAway\":\"away\",\"score\":\"94\",\"team\":{\"logo\":\"https://a/teamlogos/nba/500/scoreboard/por.png\"}}]}]}]}";

    @Test public void theScoreboardIsReadByTheGamesId() throws Exception {
        VersaGame g = new VersaGame();
        g.key = "nba:401";
        g.line = "Today 22:00 \u00b7 NBA";
        assertEquals("V", g.middle());
        assertEquals("Today 22:00", g.when());
        assertTrue(g.parse(BOARD));
        assertEquals("110 \u2013 94", g.middle());
        assertEquals("LIVE \u00b7 5:30 - 4th", g.when());
        assertEquals("https://a/teamlogos/nba/500-dark/wsh.png", g.homeLogo);
        assertEquals("https://a/leagues/500/nba.png", g.compLogo);
        VersaGame other = new VersaGame();
        other.key = "nba:77";
        assertFalse(other.parse(BOARD));
    }

    private static HomeV2.Tile tile(String title, String channel, String image) {
        HomeV2.Tile t = new HomeV2.Tile();
        t.title = title;
        t.channel = channel;
        t.image = image;
        t.stream = "1.ts";
        return t;
    }

    @Test public void channelsAreMixedIn() {
        String w = "https://images.example/pd-image/a/16-9/640";
        List<HomeV2.Tile> live = VersaRow.pick(java.util.Arrays.asList(tile("Film", "One", w), tile("No picture", "Two", null), tile("Match", "Sport 1", w),
                tile("match", "Sport 1 UHD", w), tile("Bulletin", "News", w), tile("Quiz", "Three", w)));
        List<String> names = new ArrayList<>();
        for (HomeV2.Tile t : live) names.add(t.title);
        assertEquals(java.util.Arrays.asList("Match", "Film", "Quiz", "Bulletin"), names);
        assertNull("no live preview in a tall tile", live.get(0).stream);
        assertEquals(java.util.Arrays.asList("ON NOW", w, "", "", "Match"), java.util.Arrays.asList(VersaNow.parts(live.get(0).image)));
        List<HomeV2.Tile> games = new ArrayList<>();
        for (int i = 0; i < 5; i++) games.add(tile("G" + i, null, null));
        names.clear();
        for (HomeV2.Tile t : VersaRow.mix(games, live, new ArrayList<>())) names.add(t.title);
        assertEquals(java.util.Arrays.asList("G0", "G1", "Match", "G2", "G3", "Film", "G4", "Quiz", "Bulletin"), names);
        List<HomeV2.Tile> titles = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            HomeV2.Tile t = tile("T" + i, null, "https://images.example/" + i + ".jpg");
            t.tmdbId = 10 + i;
            t.tv = i == 3;
            titles.add(t);
        }
        titles = VersaRow.titles(titles, java.util.Arrays.asList("2026 \u00b7 Drama", "2026", "", "2025"));
        assertEquals("NEW FILM|https://images.example/0.jpg|tmdb:10:false|2026 \u00b7 Drama|T0", titles.get(0).image.substring(VersaNow.ART.length()));
        names.clear();
        for (HomeV2.Tile t : VersaRow.mix(games, live, titles)) names.add(t.title);
        assertEquals(java.util.Arrays.asList("G0", "G1", "Match", "T0", "G2", "G3", "Film", "T3", "G4", "Quiz", "T1", "Bulletin", "T2"), names);
    }

    @Test public void aChannelsCardIsOneOfVersasPosters() {
        Bitmap pic = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        pic.eraseColor(0xFF204060);
        Canvas c = new Canvas(pic);
        Paint p = new Paint();
        p.setColor(0xFFC89070);
        c.drawCircle(520, 150, 60, p);
        assertTrue("the person is in the picture", VersaNow.crop(pic, 1f).right > 560);
        Bitmap logo = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888);
        new Canvas(logo).drawRect(20, 20, 180, 60, white());
        int[] ink = VersaNow.ink(logo);
        assertEquals(1, ink[4]);
        assertEquals(20, ink[0]);
        Bitmap b = VersaNow.draw(VersaNow.NOW, pic, logo, "20:00 \u2013 21:00", "A very long programme name that needs cutting short somewhere", 291, 450, Typeface.DEFAULT_BOLD);
        assertTrue("the wall is pale", Color.red(b.getPixel(8, 60)) > 190);
        assertTrue("a white logo is inked", Color.red(b.getPixel(145, 65)) < 80);
        assertTrue("the picture is below", Color.blue(b.getPixel(10, 440)) < 140);
        p.setTextSize(14);
        assertEquals(2, VersaNow.lines("ONE TWO THREE FOUR FIVE SIX SEVEN EIGHT NINE TEN ELEVEN TWELVE THIRTEEN", p, 200).size());
    }

    private static Paint white() {
        Paint p = new Paint();
        p.setColor(Color.WHITE);
        return p;
    }

    // ---- previews (HERO_IN: posters under in/, logos under logos/) ----------------------------------------------------

    private static Object get(Object o, String n) throws Exception {
        Field f = HomeV2.class.getDeclaredField(n);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void idle(long ms) throws Exception {
        for (int i = 0; i < 8; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 8));
            Thread.sleep(250);
        }
    }

    @Test public void theDrawingWithoutWordsIsReadWhole() {
        Bitmap b = Bitmap.createBitmap(1280, 1600, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        // A wall lit from the right, with a crack across it, then two players on a sofa.
        p.setShader(new android.graphics.LinearGradient(0, 0, 1280, 0, 0xFFC8C4BC, 0xFFE4E2DC, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 1280, 1600, p);
        p.setShader(null);
        p.setColor(0xFFB4B0A8);
        cv.drawRect(100, 300, 900, 304, p);
        assertEquals(-1, VersaScene.heads(pixels(b), 1280, 1600));
        assertNull(VersaScene.make(b, 1f));
        p.setColor(0xFF302018);
        cv.drawRect(400, 620, 520, 800, p);
        cv.drawRect(800, 600, 920, 800, p);
        p.setColor(0xFF1040C0);
        cv.drawRect(120, 800, 640, 1400, p);
        p.setColor(0xFFC01020);
        cv.drawRect(640, 800, 1160, 1400, p);
        assertEquals(600, VersaScene.heads(pixels(b), 1280, 1600), 1);
        VersaScene.Scene s = VersaScene.make(b, 1f);
        assertNotNull(s);
        assertTrue(Color.blue(s.home) > Color.red(s.home));
        assertTrue(Color.red(s.away) > Color.blue(s.away));
        // The taller head at its place, the wall above it.
        int x = VersaScene.X + Math.round((860 - 15) * VersaScene.WIDE / 1250f);
        assertTrue(Color.red(s.picture.getPixel(x, VersaScene.Y - 8)) > 110);
        assertTrue(Color.red(s.picture.getPixel(x, VersaScene.Y + 8)) < 60);
    }

    private static int[] pixels(Bitmap b) {
        int[] px = new int[b.getWidth() * b.getHeight()];
        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return px;
    }

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", ""), in = System.getenv("HERO_IN");
        Assume.assumeTrue(!dir.isEmpty() && in != null);
        TapoStream.never = true;
        TapoMotion.never = true;
        Context c = RuntimeEnvironment.getApplication();
        for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) {
            d.mkdirs();
            Files.write(new File(d, "config.json").toPath(), "{\"launcher\":\"v2\"}".getBytes(StandardCharsets.UTF_8));
        }
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        idle(3000);
        Field vf = MainActivity.class.getDeclaredField("v2");
        vf.setAccessible(true);
        HomeV2 v2 = (HomeV2) vf.get(a);
        String[][] games = {
                {"pf3f37c6fe78300b0", "Wizards v Trail Blazers", "NBA", "nba_500-dark_wsh", "nba_500-dark_por", "leagues_500_nba", "110", "94", "in", "5:30 - 4th"},
                {"p6d72904cfa12bb4d", "Colts v Bengals", "NFL", "nfl_500-dark_ind", "nfl_500-dark_cin", "leagues_500_nfl", "", "", "pre", ""},
                {"pdf24e9d56bc514d6", "Nets v Pelicans", "NBA", "nba_500-dark_bkn", "nba_500-dark_no", "leagues_500_nba", "", "", "pre", ""},
                {"p21c985eadb411389", "Newcastle United v Manchester City", "Premier League", "soccer_500_361", "soccer_500_382", "pl", "0", "0", "in", "HT"},
                {"pc550753351f0a034", "Jazz v Pacers", "", null, null, null, "", "", "pre", ""}};
        BitmapCache cache = (BitmapCache) get(v2, "cache");
        List<HomeV2.Tile> tiles = new ArrayList<>();
        for (String[] g : games) {
            HomeV2.Tile t = new HomeV2.Tile();
            t.title = t.heroTitle = g[1];
            t.heroTop = "VERSA TV";
            t.image = t.heroImage = "content://com.homefield.app.games/poster/" + g[0] + ".png";
            t.game = new VersaGame();
            t.game.key = "x:1";
            t.game.comp = g[2];
            t.game.line = "Today 22:00 \u00b7 " + g[2];
            byte[] png = Files.readAllBytes(new File(in, "in/" + g[0] + ".png").toPath());
            shadowOf(c.getContentResolver()).registerInputStreamSupplier(Uri.parse(t.image), () -> new ByteArrayInputStream(png));
            cache.put(t.image + "@" + v2.px(HomeV2.TALL_W), HomeV2.trim(BitmapFactory.decodeByteArray(png, 0, png.length)));
            File big = new File(in, "art/" + g[0] + ".jpg");
            if (big.isFile()) {
                byte[] jpg = Files.readAllBytes(big.toPath());
                t.heroImage = "content://com.homefield.app.games/art/" + g[0] + ".jpg";
                shadowOf(c.getContentResolver()).registerInputStreamSupplier(Uri.parse(t.heroImage), () -> new ByteArrayInputStream(jpg));
            }
            if (g[3] != null) {
                t.game.homeLogo = g[3];
                t.game.awayLogo = g[4];
                t.game.compLogo = g[5];
                t.game.homeScore = g[6];
                t.game.awayScore = g[7];
                t.game.state = g[8];
                t.game.detail = g[9];
                for (int i = 3; i < 6; i++) cache.put(g[i] + "@" + v2.px(i == 5 ? 68 : 224), BitmapFactory.decodeFile(new File(in, "logos/" + g[i] + ".png").getPath()));
            }
            tiles.add(t);
        }
        // Live channels among them (HERO_IN/live: list.tsv, posters, wide pictures, logos), as the app mixes them.
        File list = new File(in, "live/list.tsv");
        List<HomeV2.Tile> live = new ArrayList<>();
        if (list.isFile()) {
            List<UkTv.Now> on = new ArrayList<>();
            List<String> lines = Files.readAllLines(list.toPath());
            for (int i = 0; i < lines.size(); i++) {
                String[] f = lines.get(i).split("\t");
                UkTv.Now n = new UkTv.Now();
                n.channel = f[0];
                n.title = f[1];
                n.start = Long.parseLong(f[2]) * 1000;
                n.end = Long.parseLong(f[3]) * 1000;
                n.image = "https://sky/pd-image/" + i + "/16-9/640";
                n.logo = "logo" + i;
                on.add(n);
            }
            live = VersaRow.pick(LiveRow.tiles(on, false, on.get(0).start + 1_800_000L, java.time.ZoneId.of("Europe/London"), x -> null, (x, y) -> () -> { }));
            for (HomeV2.Tile t : live) {
                String i = t.image.replaceAll(".*?/pd-image/(\\d+)/.*", "$1");
                String[] n = VersaNow.parts(t.image);
                int tw = Math.round(v2.px(HomeV2.TALL_W) * 1.2f);
                Bitmap logo = BitmapFactory.decodeFile(new File(in, "live/" + i + "l.png").getPath());
                cache.put(t.image + "@" + v2.px(HomeV2.TALL_W), VersaNow.draw(n[0], BitmapFactory.decodeFile(new File(in, "live/" + i + "w.jpg").getPath()), logo,
                        n[3], n[4], tw, Math.round(tw * HomeV2.TALL_H / (float) HomeV2.TALL_W), VersaNow.bold(c)));
                byte[] wide = Files.readAllBytes(new File(in, "live/" + i + "w.jpg").toPath());
                t.heroImage = "content://test/wide" + i;
                shadowOf(c.getContentResolver()).registerInputStreamSupplier(Uri.parse(t.heroImage), () -> new ByteArrayInputStream(wide));
            }
        }
        List<HomeV2.Tile> films = new ArrayList<>();
        for (int i = 0; i < 2 && new File(in, "films/" + i + ".jpg").isFile(); i++) {
            String[] f = new String(Files.readAllBytes(new File(in, "films/" + i + ".txt").toPath()), StandardCharsets.UTF_8).trim().split("\\|");
            HomeV2.Tile t = tile(f[0], null, "https://film/" + i);
            t.stream = null;
            t.heroTitle = f[0];
            t.heroMeta = f[2];
            t.tmdbId = 1 + i;
            t.tv = i == 1;
            byte[] wide = Files.readAllBytes(new File(in, "films/" + i + ".jpg").toPath());
            t.heroImage = "content://test/film" + i;
            shadowOf(c.getContentResolver()).registerInputStreamSupplier(Uri.parse(t.heroImage), () -> new ByteArrayInputStream(wide));
            int tw = Math.round(v2.px(HomeV2.TALL_W) * 1.2f);
            t.image = "film" + i;
            cache.put(t.image + "@" + v2.px(HomeV2.TALL_W), VersaNow.draw(i == 0 ? "NEW FILM" : "NEW SERIES", BitmapFactory.decodeByteArray(wide, 0, wide.length),
                    BitmapFactory.decodeFile(new File(in, "films/" + i + ".png").getPath()), f[1], f[0], tw, Math.round(tw * HomeV2.TALL_H / (float) HomeV2.TALL_W), VersaNow.bold(c)));
            films.add(t);
        }
        tiles = VersaRow.mix(tiles, live, films);
        @SuppressWarnings("unchecked") Map<String, List<HomeV2.Tile>> rows = (Map<String, List<HomeV2.Tile>>) get(v2, "rows");
        rows.put(HomeV2.VERSA, tiles);
        Method load = HomeV2.class.getDeclaredMethod("load", String.class);
        load.setAccessible(true);
        load.invoke(v2, HomeV2.VERSA);
        idle(1200);
        new File(dir).mkdirs();
        View root = a.getWindow().getDecorView();
        for (int i = 0; i < Math.min(6, tiles.size()); i++) {
            v2.hero(tiles.get(i));
            idle(6000);
            root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1920, 1080);
            Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(b));
            // (the background's cross-fade starts at its first drawing)
            idle(2000);
            root.draw(new Canvas(b));
            try (FileOutputStream o = new FileOutputStream(new File(dir, "hero" + i + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        }
    }
}
