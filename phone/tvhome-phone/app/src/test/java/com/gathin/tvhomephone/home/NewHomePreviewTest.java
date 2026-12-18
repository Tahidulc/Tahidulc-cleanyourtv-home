package com.gathin.tvhomephone.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Looper;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import com.gathin.tvhomephone.live.BreakingNews.Story;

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
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * The new Home drawn without a phone, upright and sideways, with made-up titles and channels and pictures drawn here
 * (abstract light bursts and skies, no people), saved as PNGs in the folder PREVIEW_OUT names; and a check that the
 * header's words keep clear of each other, the spotlight sits under the header, every row's first card starts at the
 * same content edge with the cards evenly spaced, and the bar sits inside the page at its foot. Skipped unless
 * PREVIEW_OUT is set; nothing here goes into the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class NewHomePreviewTest {
    private static final NewHomeScreen.Host HOST = new NewHomeScreen.Host() {
        @Override public void open(Pick p) { }

        @Override public void resume(Resume.Card k) { }

        @Override public void forget(Resume.Card k) { }

        @Override public void tune(LiveNow l) { }

        @Override public void story(Story s) { }

        @Override public void search() { }

        @Override public void live() { }

        @Override public void sports() { }

        @Override public void myList() { }

        @Override public void settings() { }
    };

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    // ---- made-up pictures -----------------------------------------------------------------------------------------

    private static final int[][] PALETTES = {
            {0xFFFFE14D, 0xFFFF8A1F, 0xFFFF3D2E, 0xFF2A0705}, {0xFF9BE7FF, 0xFF3D7BFF, 0xFF2B1F7A, 0xFF070A1F},
            {0xFFB8FFB0, 0xFF2EBD7A, 0xFF135A4A, 0xFF04140F}, {0xFFFFC2E8, 0xFFE0489A, 0xFF5A1A6A, 0xFF12051A},
            {0xFFFFE8B0, 0xFFE0A040, 0xFF8A3A1A, 0xFF1A0A05}, {0xFFD0C8FF, 0xFF8070FF, 0xFF30287A, 0xFF0A0820}};

    /** A light burst: streaks round a glowing core, in one palette (abstract, after the reference's hero). */
    private static File art(File dir, String name, int w, int h, int pal, long seed) throws Exception {
        File f = new File(dir, name + ".png");
        if (f.exists()) return f;
        int[] p = PALETTES[pal % PALETTES.length];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Random r = new Random(seed);
        float cx = w * (0.45f + r.nextFloat() * 0.25f), cy = h * (0.25f + r.nextFloat() * 0.2f);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new RadialGradient(cx, cy, Math.max(w, h) * 0.8f, new int[]{p[1], p[2], p[3]}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        Path ray = new Path();
        for (int i = 0; i < 140; i++) {
            double a = r.nextDouble() * Math.PI * 2, wd = 0.004 + r.nextDouble() * 0.02, len = Math.max(w, h) * (0.6 + r.nextDouble());
            ray.reset();
            ray.moveTo(cx, cy);
            ray.lineTo((float) (cx + Math.cos(a - wd) * len), (float) (cy + Math.sin(a - wd) * len));
            ray.lineTo((float) (cx + Math.cos(a + wd) * len), (float) (cy + Math.sin(a + wd) * len));
            ray.close();
            fill.setColor(p[i % 3]);
            fill.setAlpha(60 + r.nextInt(140));
            cv.drawPath(ray, fill);
        }
        fill.setAlpha(255);
        fill.setShader(new RadialGradient(cx, cy, Math.min(w, h) * 0.3f, new int[]{0xF2FFFFFF, p[0] & 0xCCFFFFFF, p[0] & 0x00FFFFFF},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, Math.min(w, h) * 0.3f, fill);
        fill.setShader(new LinearGradient(0, h * 0.5f, 0, h, 0x00000000, 0x99000000, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, fill);
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return f;
    }

    /** A poster: a sky in one palette, a horizon, a moon or planet, and the hills. */
    private static File poster(File dir, String name, int pal, long seed) throws Exception {
        File f = new File(dir, name + ".png");
        if (f.exists()) return f;
        int w = 300, h = 450;
        int[] p = PALETTES[pal % PALETTES.length];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Random r = new Random(seed);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(0, 0, 0, h, new int[]{p[3], p[2], p[1]}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, fill);
        fill.setShader(null);
        fill.setColor(p[0]);
        cv.drawCircle(w * (0.3f + r.nextFloat() * 0.4f), h * (0.28f + r.nextFloat() * 0.15f), w * (0.12f + r.nextFloat() * 0.1f), fill);
        for (int layer = 0; layer < 3; layer++) {
            Path hill = new Path();
            float base = h * (0.62f + layer * 0.12f);
            hill.moveTo(0, h);
            hill.lineTo(0, base);
            for (int x = 0; x <= w; x += 30) hill.lineTo(x, base - r.nextFloat() * h * 0.12f);
            hill.lineTo(w, h);
            hill.close();
            fill.setColor(Color.argb(255, Color.red(p[3]) + layer * 6, Color.green(p[3]) + layer * 4, Color.blue(p[3]) + layer * 8));
            fill.setAlpha(200 + layer * 25);
            cv.drawPath(hill, fill);
        }
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        return f;
    }

    // ---- made-up titles -------------------------------------------------------------------------------------------

    private static Pick pick(int id, boolean tv, String title, String year, String genre, String cert, int quality, double vote) {
        Pick p = new Pick();
        p.id = id;
        p.tv = tv;
        p.title = title;
        p.year = year;
        p.genre = genre;
        p.cert = cert;
        p.quality = quality;
        p.vote = vote;
        p.length = tv ? Pick.seasons(2) : Pick.runtime(118);
        return p;
    }

    private static Feed.Result feed(File pics) throws Exception {
        Feed.Result r = new Feed.Result();
        r.films = new Feed.Row();
        r.shows = new Feed.Row();
        r.fresh = new Feed.Row();
        String[] films = {"Solar Warden", "The Long Road", "Paper Harbour", "Quiet Engines", "Glass River", "After the Rain"};
        String[] shows = {"Harbour Street", "The Tidewater Files", "Lantern Hill", "Coldwater", "Signal Lost", "Mapmakers"};
        for (int i = 0; i < films.length; i++) {
            Pick p = pick(100 + i, false, films[i], "202" + (i % 5), new String[]{"Action", "Drama", "Thriller"}[i % 3],
                    i % 2 == 0 ? "12A" : "15", i % 3 == 0 ? 4 : 3, 7.9 - i * 0.3);
            p.backdrop = art(pics, "bd-f" + i, 1280, 720, i, 11 + i).getAbsolutePath();
            p.poster = poster(pics, "po-f" + i, i + 2, 31 + i).getAbsolutePath();
            r.films.picks.add(p);
        }
        for (int i = 0; i < shows.length; i++) {
            Pick p = pick(200 + i, true, shows[i], "202" + (i % 4), "Crime", "", 3, 8.4 - i * 0.4);
            p.backdrop = art(pics, "bd-s" + i, 1280, 720, i + 3, 51 + i).getAbsolutePath();
            p.poster = poster(pics, "po-s" + i, i + 4, 71 + i).getAbsolutePath();
            r.shows.picks.add(p);
        }
        for (int i = 0; i < 4; i++) {
            Pick p = pick(300 + i, i % 2 == 1, "New title " + (i + 1), "2026", "Comedy", "", 0, 0);
            p.poster = poster(pics, "po-n" + i, i + 1, 91 + i).getAbsolutePath();
            r.fresh.picks.add(p);
        }
        r.hero.add(r.films.picks.get(0));
        r.hero.add(r.shows.picks.get(0));
        r.hero.add(r.films.picks.get(1));
        return r;
    }

    private static List<Resume.Card> resume(File pics) throws Exception {
        List<Resume.Card> out = new ArrayList<>();
        String[][] rows = {{"Saltwater Kings", "S2 E4  ·  38m left", "S2 E4"}, {"Night Shift", "12m left", null},
                {"Far Meridian", "1h 12m left", null}};
        for (int i = 0; i < rows.length; i++) {
            Resume.Card k = new Resume.Card();
            k.title = rows[i][0];
            k.line = rows[i][1];
            k.badge = rows[i][2];
            k.tv = rows[i][2] != null;
            k.tmdb = 400 + i;
            k.progress = 0.62f - i * 0.2f;
            k.poster = art(pics, "cw" + i, 640, 360, i + 1, 121 + i).getAbsolutePath();
            out.add(k);
        }
        return out;
    }

    private static java.util.Map<String, Pick> arts(List<Resume.Card> cards) {
        java.util.Map<String, Pick> m = new java.util.HashMap<>();
        String[] genres = {"Drama", "Thriller", "Sci-fi"};
        for (int i = 0; i < cards.size(); i++) {
            Pick p = new Pick();
            p.title = cards.get(i).title;
            p.genre = genres[i];
            m.put(cards.get(i).key(), p);
        }
        return m;
    }

    private static List<LiveNow> live(File pics) throws Exception {
        List<LiveNow> out = new ArrayList<>();
        String[][] rows = {{"Riverside One", "Riverside v Northgate", "Next 21:45  Match Night"},
                {"City News", "The Evening Bulletin", "Next 22:00  Weather"}, {"Arts Channel", "Concert at the Hall", ""}};
        for (int i = 0; i < rows.length; i++) {
            LiveNow l = new LiveNow("k" + i, rows[i][0], "", i + 1, "");
            l.now = rows[i][1];
            l.next = rows[i][2];
            l.progress = 0.7f - i * 0.25f;
            l.picture = art(pics, "ln" + i, 320, 180, i + 2, 151 + i).getAbsolutePath();
            out.add(l);
        }
        return out;
    }

    private static Headlines.Read news(File pics) throws Exception {
        Headlines.Read r = new Headlines.Read();
        long now = System.currentTimeMillis();
        r.feeds.add(Arrays.asList(new Story("Council sets out plans for new riverside park", "", "https://www.bbc.co.uk/news/1", now - 12 * 60_000L,
                art(pics, "nw0", 640, 360, 1, 181).getAbsolutePath())));
        r.feeds.add(Arrays.asList(new Story("Late winner sends hosts top of the table", "", "https://www.bbc.co.uk/sport/1", now - 40 * 60_000L,
                art(pics, "nw1", 640, 360, 2, 182).getAbsolutePath())));
        return r;
    }

    // ---- the drawing ----------------------------------------------------------------------------------------------

    private void draw(String name, int w, int h) throws Exception {
        draw(name, w, h, false);
    }

    /** A football game to come on a channel, its collage kept on Coming up's shelf for Home's row as an earlier run drew it. */
    private static com.gathin.broadcast.ComingUp.Panel game(Activity a, File pics, int i, long start, String channel, boolean swap) {
        com.gathin.broadcast.ComingUp.Panel p = new com.gathin.broadcast.ComingUp.Panel();
        p.key = "football:home-preview-" + i;
        p.sport = com.gathin.broadcast.ComingUp.FOOTBALL;
        p.home = swap ? "Tottenham Hotspur" : "Liverpool";
        p.away = swap ? "Liverpool" : "Tottenham Hotspur";
        p.homeCode = swap ? "TOT" : "LIV";
        p.awayCode = swap ? "LIV" : "TOT";
        p.comp = "Premier League";
        p.compSlug = "eng.1";
        p.homeTeam = swap ? "367" : "364";
        p.awayTeam = swap ? "364" : "367";
        p.start = start;
        p.channel = channel;
        com.gathin.broadcast.ComingUpCollageArt.Inputs in = new com.gathin.broadcast.ComingUpCollageArt.Inputs();
        // the players' match photos and the ground, when the folder has them (eyes as measured); else drawn without
        Object[][] players = {{"wirtz-photo.jpg", 451f, 351f, 107f}, {"maddison-photo.jpg", 504f, 593f, 63f},
                {"vandijk-photo.jpg", 511.5f, 307f, 85.2f}, {"udogie-photo.jpg", 559.6f, 310.2f, 86f}};
        Object[] h = players[(i * 2) % 4], w = players[(i * 2 + 1) % 4];
        in.homePhoto = pic(pics, (String) h[0]);
        in.homeCx = (float) h[1];
        in.homeCy = (float) h[2];
        in.homeEd = (float) h[3];
        in.awayPhoto = pic(pics, (String) w[0]);
        in.awayCx = (float) w[1];
        in.awayCy = (float) w[2];
        in.awayEd = (float) w[3];
        in.stadium = pic(pics, "anfield.jpg");
        in.homeCrest = pic(pics, swap ? "crest-367.png" : "crest-364.png");
        in.awayCrest = pic(pics, swap ? "crest-364.png" : "crest-367.png");
        in.homeKit = swap ? 0xFFFFFF : 0xC8102E;
        in.awayKit = swap ? 0xC8102E : 0xFFFFFF;
        in.comp = p.comp;
        in.channel = channel;
        in.start = start;
        float k = 1f;
        int[] size = com.gathin.broadcast.ComingUpCollages.size(k);
        Bitmap art = com.gathin.broadcast.ComingUpCollageArt.poster(a, in, size[0], com.gathin.broadcast.ComingUpCollageArt.PANEL);
        Bitmap card = new com.gathin.broadcast.ComingUpPoster(a, java.time.ZoneId.systemDefault()).collageCard(art, p, k, false);
        com.gathin.broadcast.ComingUpShelf.put(a, com.gathin.broadcast.ComingUpShelf.name(com.gathin.broadcast.ComingUp.COLLAGE, p, "phone-home", false), card);
        return p;
    }

    private static Bitmap pic(File pics, String name) {
        Bitmap b = android.graphics.BitmapFactory.decodeFile(new File(pics, name).getPath());
        return b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
    }

    private void draw(String name, int w, int h, boolean coming) throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue("PREVIEW_OUT not set", !dir.isEmpty());
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        File pics = new File(out, "pictures");
        assertTrue(pics.isDirectory() || pics.mkdirs());
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        a.setTheme(com.gathin.tvhomephone.R.style.Theme_TvHome);
        NewHomeScreen s = new NewHomeScreen(a, HOST);
        s.name("Home");
        a.setContentView(s.view());
        List<Resume.Card> cards = resume(pics);
        s.resume(cards, arts(cards));
        s.feed(feed(pics));
        s.live(live(pics));
        List<Pick> mine = new ArrayList<>(feed(pics).shows.picks.subList(1, 5));
        s.favourites(mine);
        s.news(news(pics));
        if (coming) {
            // Coming up on your channels: five games, shown at once from the shelf (the "pics" folder of the TV's
            // collage previews, copied into PREVIEW_OUT, gives the players)
            long t0 = System.currentTimeMillis() + 3 * 3_600_000L;
            String[] chans = {"Sky Sports Main Event", "TNT Sports 1", "Sky Sports Premier League", "Sky Sports Main Event", "TNT Sports 2"};
            List<com.gathin.broadcast.ComingUp.Panel> games = new ArrayList<>();
            for (int i = 0; i < chans.length; i++) games.add(game(a, new File(out, "pics"), i, t0 + i * 86_400_000L, chans[i], i % 2 == 1));
            s.comingUp(games);
        }
        View root = a.getWindow().getDecorView();
        // Laid out, then the pictures given time to come (Glide reads them off the main thread), then laid out again.
        for (int round = 0; round < 30; round++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
            idle();
            Thread.sleep(200);
        }
        // A title with only a poster, and a guide picture that is one: kept whole at the card's side, as the cards
        // turn out once their pictures are read (Glide's answer comes too late to draw here).
        android.graphics.Bitmap posterBmp = android.graphics.BitmapFactory.decodeFile(poster(pics, "po-f2", 4, 33).getAbsolutePath());
        RecyclerView.ViewHolder cw = s.resumeS.row.findViewHolderForAdapterPosition(1);
        if (cw instanceof NewHomeScreen.ResumeHolder) {
            NewHomeScreen.ResumeHolder wh = (NewHomeScreen.ResumeHolder) cw;
            wh.portrait(true, "Night Shift");
            wh.picture.setImageBitmap(posterBmp);
        }
        RecyclerView.ViewHolder ln = s.liveS.row.findViewHolderForAdapterPosition(1);
        if (ln instanceof NewHomeScreen.LiveHolder) {
            NewHomeScreen.LiveHolder lh = (NewHomeScreen.LiveHolder) ln;
            lh.thumbWidth(lh.thumbH * 2 / 3);
            lh.picture.setImageBitmap(posterBmp);
        }
        for (int round = 0; round < 2; round++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
            idle();
        }
        // The whole page, as tall as it is, under its bar.
        overlaps(s, w, h);
        int tall = Math.max(h, s.col.getHeight() + s.scroll.getPaddingTop() + s.scroll.getPaddingBottom());
        Bitmap page = Bitmap.createBitmap(w, tall, Bitmap.Config.ARGB_8888);
        Canvas pc = new Canvas(page);
        android.graphics.drawable.Drawable g = Graphite.ground();
        g.setBounds(0, 0, w, tall);
        g.draw(pc);
        pc.save();
        pc.translate(0, s.scroll.getPaddingTop());
        s.col.draw(pc);
        pc.restore();
        save(page, new File(out, name + "-page.png"));
        // The first screen.
        Bitmap screen = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(screen));
        save(screen, new File(out, name + ".png"));
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /**
     * The header's words clear of each other and inside the page; the spotlight under the header; each row's first card
     * at the same content edge and its cards evenly spaced; the bar inside the page, at its foot.
     */
    private static void overlaps(NewHomeScreen s, int w, int h) {
        Rect avatar = box(s.avatar), name = box(s.name), hello = box(s.hello), time = box(s.time), date = box(s.date);
        for (Rect words : new Rect[]{hello, name}) {
            assertTrue("welcome after the avatar: " + words + " " + avatar, words.left >= avatar.right);
            assertTrue("welcome clear of the time: " + words + " " + time, !Rect.intersects(words, time));
            assertTrue("welcome clear of the date: " + words + " " + date, !Rect.intersects(words, date));
        }
        assertTrue("time and date inside the page", time.right <= w && date.right <= w);
        Rect spot = box(s.spot);
        assertTrue("spotlight under the header: " + spot + " " + avatar, spot.top >= Math.max(avatar.bottom, date.bottom));
        int edge = -1;
        for (NewHomeScreen.Section sec : new NewHomeScreen.Section[]{s.resumeS, s.liveS, s.recS, s.listS, s.freshS, s.newsS}) {
            if (sec.box.getVisibility() != View.VISIBLE || sec.row.getChildCount() == 0) continue;
            Rect first = box(sec.row.getChildAt(0));
            if (edge < 0) edge = first.left;
            assertEquals("every row starts at the same content edge", edge, first.left);
            int gap = -1;
            for (int i = 1; i < sec.row.getChildCount(); i++) {
                int g = box(sec.row.getChildAt(i)).left - box(sec.row.getChildAt(i - 1)).right;
                if (gap < 0) gap = g;
                assertEquals("cards evenly spaced", gap, g);
            }
        }
        assertTrue("a row laid out", edge >= 0);
        assertEquals("the content edge is the header's", s.header.getPaddingLeft(), edge);
        assertEquals("the app's own tab bar is used, not one of Home's", View.GONE, s.nav.getVisibility());
    }

    private static Rect box(View v) {
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    @Test @Config(qualifiers = "w392dp-h850dp-port-xhdpi")
    public void upright() throws Exception {
        draw("new-home-upright", 784, 1700);
    }

    @Test @Config(qualifiers = "w392dp-h850dp-port-xhdpi")
    public void uprightComingUp() throws Exception {
        draw("new-home-coming-up", 784, 1700, true);
    }

    @Test @Config(qualifiers = "w850dp-h392dp-land-xhdpi")
    public void sideways() throws Exception {
        draw("new-home-sideways", 1700, 784);
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    public void tablet() throws Exception {
        draw("new-home-tablet", 1600, 2560);
    }
}
