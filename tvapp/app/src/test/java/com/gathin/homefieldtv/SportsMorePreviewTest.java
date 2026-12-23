package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FixturePoster;
import com.gathin.broadcast.OtherSports;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.MoreFeeds;
import com.gathin.homefieldtv.sports.SportsData;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Previews (with -Dpreview.out, PREVIEW_OUT) of the Sports page at 1920 x 1080: the game card with the fixture's card
 * poster while the remote is on a game still to come, one being played and one finished (made-up clubs, mannequins for
 * players), a game's own page with the poster in its header, and More sports: its list, a rugby competition's games in
 * today's list and its table under Tables, from ESPN's real answers and crests that a shell step put in
 * &lt;preview.out&gt;/pics (sb-rugby.prem.json, st-rugby.prem.json, rugby-&lt;id&gt;.png, league-rugby.prem.png; never
 * kept in the repository). Skipped otherwise.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class SportsMorePreviewTest {
    private ActivityController<TvActivity> controller;
    private TvActivity a;
    private File out, pics;

    @After public void after() {
        if (controller != null) controller.pause().stop().destroy();
        Exec.inline = false;
        SportsPosters.maker = null;
        SportsPosters.reset();
        MoreFeeds.use((File) null, null);
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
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
    private static FixturePoster.Model model(com.gathin.broadcast.FixturePosters.Inputs in) {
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

    private static SportsData.Item football(String id, String home, String away, String hc, String ac, int state, int hs, int as, String detail, long kickoff) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.league = "PL";
        g.leagueName = "Premier League";
        g.home = home.substring(0, 3).toUpperCase();
        g.away = away.substring(0, 3).toUpperCase();
        g.homeName = home;
        g.awayName = away;
        g.homeFull = home;
        g.awayFull = away;
        g.homeId = "h" + id;
        g.awayId = "a" + id;
        g.homeColor = hc;
        g.awayColor = ac;
        g.venue = "Kingsway";
        g.city = "Northbridge";
        g.state = state;
        g.homeScore = hs;
        g.awayScore = as;
        g.detail = detail;
        g.kickoff = kickoff;
        return SportsData.item(g);
    }

    private Bitmap png(String name) {
        File f = new File(pics, name);
        return f.isFile() ? BitmapFactory.decodeFile(f.getPath()) : null;
    }

    private String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(pics, name).toPath()), StandardCharsets.UTF_8);
    }

    /** The crest kept in pics for one of ESPN's rugby crests (".../500/25903.png": rugby-25903.png), as a file's address; else as it was. */
    private String local(String url) {
        if (url == null || url.isEmpty()) return "";
        String id = url.substring(url.lastIndexOf('/') + 1);
        File f = new File(pics, "rugby-" + id);
        return f.isFile() ? "file:" + f.getPath() : "";
    }

    @Test public void theSportsPageWithItsPostersAndMoreSports() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        pics = new File(out, "pics");
        Exec.inline = true;
        SportsPosters.maker = (in, w, h) -> {
            FixturePoster.Model m = model(in);
            try {
                return FixturePoster.prepare(org.robolectric.RuntimeEnvironment.getApplication(), m, w, h);
            } finally {
                m.recycle();
            }
        };
        SportsPosters.reset();
        controller = Robolectric.buildActivity(TvActivity.class).setup();
        a = controller.get();
        idle();
        MoreFeeds.set(a, "rugby.prem", true);
        MoreFeeds.set(a, "cricket", true);
        MoreFeeds.set(a, "tennis.atp", true);
        SportsScreen hub = new SportsScreen(a);
        a.push(hub);
        idle();
        long now = System.currentTimeMillis();
        List<SportsData.Item> list = new ArrayList<>();
        list.add(football("p2", "Eastfield", "Westbury", "1b458f", "f5d000", Game.LIVE, 1, 0, "67'", now - 80 * 60_000L));
        list.add(football("p1", "Northbridge", "Southgate", "c8102e", "14285a", Game.PRE, 0, 0, "", now + 3 * 3_600_000L));
        // a rugby competition's games from ESPN's real answer, when the shell step put it there
        OtherSports.Entry prem = OtherSports.of("rugby.prem");
        boolean rugby = new File(pics, "sb-rugby.prem.json").isFile();
        if (rugby) {
            for (OtherSports.Fixture f : OtherSports.games(new JSONObject(read("sb-rugby.prem.json")), prem)) {
                f.homeLogo = local(f.homeLogo);
                f.awayLogo = local(f.awayLogo);
                f.compLogo = "";
                list.add(MoreFeeds.item(f));
            }
            Bitmap logo = png("logo-rugby.prem.png");
            if (logo != null) hub.previewCompLogos.put("rugby.prem", logo);
        }
        OtherSports.Fixture c = new OtherSports.Fixture();
        c.id = "c1";
        c.entry = "cricket";
        c.comp = "Big Bash League";
        c.home = "Perth Scorchers";
        c.away = "Hobart Hurricanes";
        c.homeShort = "PS";
        c.awayShort = "HH";
        c.homeScore = "158/4";
        c.awayScore = "156/8";
        c.homeColour = "f05a28";
        c.awayColour = "674398";
        c.state = "post";
        c.detail = "Result";
        c.note = "Scorchers won by 6 wickets";
        c.start = now - 5 * 3_600_000L;
        list.add(MoreFeeds.item(c));
        list.add(football("p3", "Highmoor", "Lowfield", "6c1d45", "7bb1e0", Game.POST, 2, 1, "FT", now - 3 * 3_600_000L));
        hub.preview(list, new HashMap<String, List<Matching.Row>>());
        hub.zone = SportsScreen.LIST;
        hub.focus = 0;
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_UP);
        shot("tv-sports-poster-live");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-sports-poster-upcoming");
        for (int i = 2; i < list.size(); i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-sports-poster-finished");
        // the finished game's own page: the poster in its header
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        shot("tv-game-header-poster");
        press(KeyEvent.KEYCODE_BACK);
        if (rugby) {
            hub.focus = 2;
            press(KeyEvent.KEYCODE_DPAD_DOWN);
            press(KeyEvent.KEYCODE_DPAD_UP);
            shot("tv-sports-rugby-result");
        }
        hub.focus = list.size() - 2;
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_UP);
        shot("tv-sports-cricket-result");
        // More sports' list, each competition's logo as ESPN has it (pics/logo-<key>.png)
        Map<String, Bitmap> logos = new HashMap<>();
        for (OtherSports.Entry e : OtherSports.ALL) {
            Bitmap b = e.logo.isEmpty() ? null : png("logo-" + e.key + ".png");
            if (b != null) logos.put(e.logo, b);
        }
        hub.previewOther(null, null, logos);
        hub.zone = SportsScreen.PILLS;
        hub.pill = hub.section;
        while (hub.section < SportsScreen.MORE) press(KeyEvent.KEYCODE_DPAD_RIGHT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-more-sports-list");
        for (int i = 0; i < 12; i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-more-sports-list-down");
        // Tables: the rugby competition's table from ESPN's real standings, its crests and logo
        if (new File(pics, "st-rugby.prem.json").isFile()) {
            OtherSports.Table t = OtherSports.standings(new JSONObject(read("st-rugby.prem.json")), prem);
            Map<String, Bitmap> pictures = new HashMap<>();
            for (OtherSports.Row r : t.rows) {
                String id = r.logo.substring(r.logo.lastIndexOf('/') + 1);
                Bitmap b = png("rugby-" + id);
                if (b != null) pictures.put(r.logo, b);
            }
            hub.previewOther("rugby.prem", t, pictures);
        }
        OtherSports.Table atp = new OtherSports.Table();
        atp.title = "ATP rankings";
        atp.note = "Updated 17 Dec";
        atp.heads = new String[]{"Points", "Move"};
        String[] names = {"Aldo Marin", "Ben Okafor", "Carl Weiss", "Dev Anand", "Emil Novak", "Finn Larsen"};
        for (int i = 0; i < names.length; i++) {
            OtherSports.Row r = new OtherSports.Row();
            r.rank = String.valueOf(i + 1);
            r.name = names[i];
            r.flag = true;
            r.cells = new String[]{String.format(java.util.Locale.UK, "%,d", 10350 - i * 910), i == 1 ? "+2" : i == 3 ? "-1" : ""};
            atp.rows.add(r);
        }
        hub.previewOther("tennis.atp", atp, null);
        hub.zone = SportsScreen.PILLS;
        hub.pill = hub.section;
        while (hub.section > SportsScreen.TABLES) press(KeyEvent.KEYCODE_DPAD_LEFT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        for (int i = 0; i < Espn.TABLES.length; i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-tables-rugby");
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-tables-rugby-row");
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        shot("tv-tables-rankings");
    }

    private void shot(String name) throws Exception {
        idle();
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        // twice: the pictures that came in during the first draw are in the second
        root.draw(new Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
