package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FixturePoster;
import com.gathin.broadcast.FixturePosters;
import com.gathin.broadcast.OtherSports;
import com.gathin.tvhomephone.glass.Glass;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The phone's Sports page with a fixture as its card poster: the featured game keeps its own look until its poster is
 * made (and when it has none), and shows the poster once it is, before kick-off, while it is on and once it is over. With
 * -Dpreview.out (PREVIEW_OUT) it also draws the page, a game's own page and More sports (made-up clubs and mannequins for
 * the posters; a rugby competition from ESPN's real answers and crests that a shell step put in &lt;preview.out&gt;/pics,
 * never kept in the repository).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w392dp-h850dp-port-xhdpi")
public class SportsPhonePostersTest {
    private static final int W = 784, H = 1700;

    private static final SportsScreen.Host HOST = new SportsScreen.Host() {
        @Override public void game(Game g) { }

        @Override public void watch(String channel) { }

        @Override public void table(String slug) { }

        @Override public void settings() { }
    };

    private int made;

    @Before public void before() {
        made = 0;
        SportsStills.maker = (in, w, h) -> {
            made++;
            FixturePoster.Model m = model(in);
            try {
                return FixturePoster.prepare(RuntimeEnvironment.getApplication(), m, w, h);
            } finally {
                m.recycle();
            }
        };
        SportsStills.reset();
    }

    @After public void after() {
        SportsStills.maker = null;
        SportsStills.reset();
        SportCards.pictures = null;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    // ---- made-up art for the posters (no one's face, no club's crest) ----

    private static Bitmap crest(int colour, boolean ringed) {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        if (ringed) {
            c.drawCircle(128, 128, 120, p);
            p.setColor(0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(10);
            c.drawCircle(128, 128, 100, p);
            c.drawCircle(128, 128, 56, p);
        } else {
            Path s = new Path();
            s.moveTo(40, 30);
            s.lineTo(216, 30);
            s.lineTo(216, 140);
            s.cubicTo(216, 200, 160, 230, 128, 246);
            s.cubicTo(96, 230, 40, 200, 40, 140);
            s.close();
            c.drawPath(s, p);
        }
        return b;
    }

    private static Bitmap mannequin(int w, int shirt) {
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
        return b;
    }

    private static void cast(FixturePoster.Side s, int shirt) {
        for (FixturePoster.Player p : s.players) {
            p.photo = mannequin(500, shirt);
            float u = p.photo.getWidth() / 500f;
            p.eyes = new float[]{250 * u, 170 * u, 100 * u, 0.55f, 1};
        }
    }

    /** A made-up fixture's poster model from what the page asked for (its names and colours). */
    private static FixturePoster.Model model(FixturePosters.Inputs in) {
        FixturePoster.Model m = new FixturePoster.Model();
        m.gameId = in.gameId;
        m.home.name = in.match.homeName;
        m.home.body = in.match.homeColor | 0xFF000000;
        m.home.crest = crest(in.match.homeColor | 0xFF000000, false);
        m.away.name = in.match.awayName;
        m.away.body = in.match.awayColor | 0xFF000000;
        m.away.crest = crest(in.match.awayColor | 0xFF000000, true);
        cast(m.home, m.home.body);
        cast(m.away, m.away.body);
        m.venue = in.match.venue;
        m.comp = FixturePoster.compShades(CompBug.Kind.PL, "eng.1", "English Premier League");
        return m;
    }

    private static Game game(String id, String home, String away, String hc, String ac, int state, int hs, int as) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.league = "Premier League";
        g.leagueName = "Premier League";
        g.homeId = id + "h";
        g.awayId = id + "a";
        g.home = home.substring(0, 3).toUpperCase(java.util.Locale.UK);
        g.away = away.substring(0, 3).toUpperCase(java.util.Locale.UK);
        g.homeName = home;
        g.awayName = away;
        g.homeColor = hc;
        g.awayColor = ac;
        g.venue = "Kingsway Stadium";
        g.state = state;
        g.homeScore = hs;
        g.awayScore = as;
        g.kickoff = System.currentTimeMillis() + (state == Game.PRE ? 3 : -1) * 3_600_000L;
        if (state == Game.LIVE) {
            g.period = 2;
            g.clock = 66 * 60;
            g.detail = "66'";
        }
        return g;
    }

    private static FixtureStillView still(View v) {
        if (v instanceof FixtureStillView) return (FixtureStillView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                FixtureStillView f = still(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    private Activity page;

    private SportsScreen screen() {
        page = Robolectric.buildActivity(Activity.class).setup().get();
        page.setTheme(com.gathin.tvhomephone.R.style.Theme_TvHome);
        SportsScreen s = new SportsScreen(page, HOST);
        page.setContentView(s.view());
        lay(page.getWindow().getDecorView(), 1);
        return s;
    }

    private static void lay(View root, int rounds) {
        for (int i = 0; i < rounds; i++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, W, H);
            idle();
        }
    }

    @Test public void theFeaturedGameIsItsPosterBeforeWhileAndAfterIt() {
        SportsScreen s = screen();
        s.featured(game("p1", "Northbridge", "Southgate", "c8102e", "1d428a", Game.PRE, 0, 0), null, "Today");
        lay(page.getWindow().getDecorView(), 2);
        FixtureStillView v = still(s.view());
        assertNotNull(v);
        assertTrue(v.on());
        assertEquals(View.VISIBLE, v.getVisibility());
        assertEquals(1, made);
        // 16:9 at the card's width
        assertEquals(Math.round(v.getWidth() * 9f / 16f), v.getHeight());
        // the same game shown again (the page's parts landing): the picture kept, nothing made
        s.featured(game("p1", "Northbridge", "Southgate", "c8102e", "1d428a", Game.PRE, 0, 0), null, "Today");
        lay(page.getWindow().getDecorView(), 2);
        assertTrue(still(s.view()).on());
        assertEquals(1, made);
        // on, with a goal: a new picture of the same poster (its photos are not fetched again), then another at full time
        s.featured(game("p1", "Northbridge", "Southgate", "c8102e", "1d428a", Game.LIVE, 1, 0), null, null);
        lay(page.getWindow().getDecorView(), 2);
        assertTrue(still(s.view()).on());
        assertEquals(1, made);
        s.featured(game("p1", "Northbridge", "Southgate", "c8102e", "1d428a", Game.POST, 2, 1), null, null);
        lay(page.getWindow().getDecorView(), 2);
        assertTrue(still(s.view()).on());
        assertEquals(1, made);
        // only a few finished pictures are kept
        assertTrue(SportsStills.stills(page).size() <= SportsStills.KEEP);
    }

    @Test public void aGameWithNoPosterKeepsTheCardsOwnLook() {
        SportsStills.maker = (in, w, h) -> null;
        SportsStills.reset();
        SportsScreen s = screen();
        s.featured(game("p2", "Highmoor", "Lowfield", "7a263a", "6cabdd", Game.POST, 2, 1), null, null);
        lay(page.getWindow().getDecorView(), 2);
        FixtureStillView v = still(s.view());
        assertNotNull(v);
        assertFalse(v.on());
        assertEquals(View.GONE, v.getVisibility());
        assertEquals(0, v.getHeight());
    }

    // ---- previews ----------------------------------------------------------------------------------------------------

    private File out, pics;

    private void shot(SportsScreen s, String name) throws Exception {
        View root = page.getWindow().getDecorView();
        // laid out, then the pictures given time to come (Glide reads them off the main thread), then laid out again
        for (int round = 0; round < 12; round++) {
            lay(root, 1);
            Thread.sleep(150);
        }
        int tall = Math.max(400, s.col.getHeight());
        Bitmap b = Bitmap.createBitmap(W, tall, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Glass.GROUND);
        s.col.draw(c);
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** ESPN's picture kept in pics by a shell step (a rugby crest by its number, a competition's logo by its key), else as it was. */
    private String local(String url) {
        for (OtherSports.Entry e : OtherSports.ALL) {
            File f = new File(pics, "logo-" + e.key + ".png");
            if (!e.logo.isEmpty() && e.logo.equals(url) && f.isFile()) return f.getPath();
        }
        File f = new File(pics, "rugby-" + url.substring(url.lastIndexOf('/') + 1));
        return f.isFile() ? f.getPath() : url;
    }

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        pics = new File(out, "pics");
        SportCards.pictures = this::local;

        SportsScreen s = screen();
        s.featured(game("v1", "Northbridge", "Southgate", "c8102e", "1d428a", Game.PRE, 0, 0), null, "Today");
        shot(s, "phone-sports-poster-upcoming");
        s.featured(game("v2", "Eastfield", "Westbury", "1d428a", "fdb913", Game.LIVE, 1, 0), null, null);
        shot(s, "phone-sports-poster-live");

        // More sports: a rugby competition turned on, its games and table from ESPN's real answers; the list open
        OtherSports.Entry prem = OtherSports.of("rugby.prem");
        MoreFeeds.set(page, prem.key, true);
        List<MoreFeeds.Part> parts = new ArrayList<>();
        if (new File(pics, "sb-rugby.prem.json").isFile() && new File(pics, "st-rugby.prem.json").isFile()) {
            MoreFeeds.Part p = new MoreFeeds.Part(prem);
            p.games.addAll(OtherSports.games(new JSONObject(read("sb-rugby.prem.json")), prem));
            p.table = OtherSports.standings(new JSONObject(read("st-rugby.prem.json")), prem);
            parts.add(p);
        }
        s.featured(null, null, null);
        s.more(parts);
        shot(s, "phone-more-sports");
        s.moreOpen = true;
        s.more(new ArrayList<>());
        shot(s, "phone-more-sports-list");

        // a finished game's own page: the poster over its header card
        Game done = game("v3", "Highmoor", "Lowfield", "7a263a", "6cabdd", Game.POST, 2, 1);
        GameActivity g = Robolectric.buildActivity(GameActivity.class, GameActivity.intent(RuntimeEnvironment.getApplication(), done)).setup().get();
        g.previewChannel(null);
        View root = g.getWindow().getDecorView();
        for (int round = 0; round < 6; round++) {
            lay(root, 1);
            Thread.sleep(150);
        }
        FixtureStillView header = still(root);
        assertNotNull(header);
        assertTrue(header.on());
        Bitmap b = Bitmap.createBitmap(W, 1100, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, "phone-game-poster-finished.png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(pics, name).toPath()), StandardCharsets.UTF_8);
    }
}
