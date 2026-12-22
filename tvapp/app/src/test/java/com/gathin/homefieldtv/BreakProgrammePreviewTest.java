package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Looper;
import android.view.View;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.homefieldtv.breaks.Promo;
import com.gathin.homefieldtv.engine.Exec;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Previews of a break's programme at 1080p, written only when PREVIEW_OUT names a folder: every stats page before
 * kick-off, at half time and at full time (each as it holds once its numbers have counted), the wipe between two pages,
 * a page with the Back hint, every sting, the scoreboard menu's Before kick-off page with Broadcast mode on and off and
 * its home page, and Channel options. Made-up clubs and people; the pictures are stand-ins drawn here (a grey figure with
 * the person's initials, a plain shield with the club's letters), never a real crest, photo or logo.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class BreakProgrammePreviewTest {
    private static final int W = 1920, H = 1080;
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private static final int HOME_C = 0xFFB3122E, AWAY_C = 0xFF2E7DD1;
    private Context app;
    private File out;

    @Before public void setUp() {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        app = RuntimeEnvironment.getApplication();
        Exec.inline = true;
        Type.init(app);
        Ui.init(app);
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        Exec.inline = false;
        if (app != null) app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    // ---- the stats -------------------------------------------------------------------------------------------------------

    @Test public void everyStatsPage() throws Exception {
        Map<String, Bitmap> pics = new HashMap<>();
        Promo.Facts pre = pre(pics);
        List<Integer> all = Promo.pages(pre, pics.keySet(), null);
        assertEquals("every page before kick-off", Arrays.asList(Promo.COVER, Promo.KEY_HOME, Promo.MANAGERS, Promo.KEY_AWAY,
                Promo.H2H, Promo.LAST_FIVE, Promo.PLAYERS, Promo.SEASON, Promo.FORM, Promo.WIN, Promo.END), all);
        pages("pre", pre, pics, all);

        Promo.Facts half = soFar(Promo.HALF, pics);
        List<Integer> h = Promo.pages(half, pics.keySet(), null);
        assertEquals(Arrays.asList(Promo.SCORE, Promo.MATCH_STATS, Promo.STANDOUTS, Promo.END), h);
        pages("half", half, pics, h);

        Promo.Facts full = soFar(Promo.FULL, pics);
        List<Integer> f = Promo.pages(full, pics.keySet(), null);
        assertEquals(Arrays.asList(Promo.SCORE, Promo.MATCH_STATS, Promo.STANDOUTS, Promo.TABLE, Promo.END), f);
        pages("full", full, pics, f);

        // the wipe between two pages, part way; and a page as the programme shows it, the Back hint at its foot
        PromoView v = view(pre, pics, all);
        Bitmap b = frame();
        v.draw(new Canvas(b), W, H, 2, Promo.WIPE_MS / 2);
        save(b, "stats-pre-wipe.png");
        b = frame();
        Canvas c = new Canvas(b);
        v.draw(c, W, H, 4, Promo.COUNT_MS + 800L);
        IntroOverlay.SkipHint hint = new IntroOverlay.SkipHint(app, BreakProgramme.HINT);
        lay(hint);
        hint.draw(c);
        save(b, "stats-with-back-hint.png");
        v.stop();
    }

    private void pages(String set, Promo.Facts f, Map<String, Bitmap> pics, List<Integer> pages) throws Exception {
        PromoView v = view(f, pics, pages);
        for (int k = 0; k < pages.size(); k++) {
            int p = pages.get(k);
            Bitmap b = frame();
            long tau = p == Promo.COVER || p == Promo.END ? 2_400L : Promo.COUNT_MS + 800L;
            v.draw(new Canvas(b), W, H, k, tau);
            save(b, String.format(Locale.UK, "stats-%s-%02d-%s.png", set, k + 1, Promo.NAMES[p].replace("'", "").replace(' ', '-')));
        }
        v.stop();
    }

    private PromoView view(Promo.Facts f, Map<String, Bitmap> pics, List<Integer> pages) {
        PromoView v = new PromoView(app, LONDON);
        v.facts(f, pics);
        v.play(pages, null);
        return v;
    }

    // ---- the stings ------------------------------------------------------------------------------------------------------

    @Test public void everySting() throws Exception {
        BreakSting s = new BreakSting(app);
        int[] pl = BroadcastPop.shades("eng.1", "Premier League");
        int[] ucl = BroadcastPop.shades("uefa.champions", "Champions League");
        String fixture = "Whitebrook v Riverside";
        long now = 1_780_000_000_000L;
        sting(s, pl, BreakSting.OPEN, "Premier League", "Highlights", fixture, 2_400L, 1_400L, -1, now, "sting-open-pl.png");
        sting(s, pl, BreakSting.OPEN, "Premier League", "Highlights", fixture, 2_400L, 260L, -1, now, "sting-open-pl-sweep.png");
        sting(s, pl, BreakSting.TO_STATS, "Premier League", BreakProgramme.statsTitle(-1), fixture, 2_400L, 1_400L, -1, now,
                "sting-to-stats-pl.png");
        sting(s, pl, BreakSting.TO_CLIPS, "Premier League", "More highlights", fixture, 2_400L, 1_400L, -1, now,
                "sting-more-highlights-pl.png");
        sting(s, pl, BreakSting.GAP, "Premier League", "Highlights", "", 1_400L, 900L, -1, now, "sting-gap-pl.png");
        sting(s, pl, BreakSting.HAND_BACK, "Back to", fixture, "Premier League", 2_200L, 1_400L, now + 8_000L, now,
                "sting-hand-back-pl.png");
        sting(s, ucl, BreakSting.OPEN, "Champions League", "Highlights", fixture, 2_400L, 1_400L, -1, now, "sting-open-ucl.png");
        sting(s, ucl, BreakSting.TO_STATS, "Champions League", BreakProgramme.statsTitle(
                com.gathin.homefieldtv.breaks.BreakWindows.HALF_TIME), fixture, 2_400L, 1_400L, -1, now, "sting-to-stats-ucl-half-time.png");
    }

    private void sting(BreakSting s, int[] shades, int kind, String eyebrow, String title, String sub, long ms, long t, long backAt,
                       long now, String name) throws Exception {
        s.colours(shades);
        s.play(kind, eyebrow, title, sub, ms, backAt);
        Bitmap b = frame();
        s.draw(new Canvas(b), W, H, t, now);
        s.stop();
        save(b, name);
    }

    // ---- the settings --------------------------------------------------------------------------------------------------------

    @Test public void theMenuAndChannelOptions() throws Exception {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        BoardMenu menu = new BoardMenu(app, new BoardMenu.Host() {
            @Override public BoardMenu.MenuState state() {
                return m;
            }

            @Override public void step(int line, int step) {}

            @Override public boolean ok(int line) {
                return true;
            }
        }, null);
        lay(menu);
        menu.show();
        // the home page, the remote on the Before kick-off tile
        menu.at = BoardMenu.TILE + BoardMenu.P_BEFORE;
        menu.refresh();
        save(drawn(menu), "menu-home-before-kick-off-tile.png");
        // the page: Broadcast mode its first line, on
        menu.at = BoardMenu.M_BROADCAST;
        menu.refresh();
        save(drawn(menu), "menu-before-kick-off-broadcast-on.png");
        // the highlights' and the stats' own switches, further down
        menu.at = BoardMenu.M_BREAK_STATS;
        menu.refresh();
        save(drawn(menu), "menu-before-kick-off-highlights-and-stats.png");
        // the card's preview, right under Card reveal: its moment chosen with Left and Right, OK plays it
        m.reveal = com.gathin.broadcast.PosterLooks.SOFA;
        m.cardMoment = com.gathin.broadcast.FixturePosters.HT;
        menu.at = BoardMenu.M_CARD_NOW;
        menu.refresh();
        save(drawn(menu), "menu-before-kick-off-preview-card.png");
        m.reveal = com.gathin.broadcast.FixturePosters.POSTER;
        m.cardMoment = com.gathin.broadcast.FixturePosters.PRE;
        // off: the finer switches say they count only with it
        m.broadcast = false;
        menu.at = BoardMenu.M_BROADCAST;
        menu.refresh();
        save(drawn(menu), "menu-before-kick-off-broadcast-off.png");
        menu.close();

        // Channel options: Broadcast mode's switch and the way into the menu
        for (boolean on : new boolean[]{true, false}) {
            BoardPrefs.setBroadcastOn(app, on);
            List<RowList.Row> rows = new ArrayList<>();
            rows.add(RowList.Row.item(PlayerBar.START_OVER, "Watch from the start", "The programme on now, from its beginning"));
            rows.add(RowList.Row.item(PlayerBar.PICTURE, "Change picture", "The programme on now: every picture found for it"));
            rows.add(PlayerBar.broadcastRow(app));
            rows.add(RowList.Row.item(PlayerBar.BOARD_MENU, PlayerBar.BOARD_MENU_TITLE, PlayerBar.BOARD_MENU_WORDS));
            PickerCard card = new PickerCard(app);
            card.show("Channel options", rows, on ? 2 : 3);
            lay(card);
            save(drawn(card), on ? "channel-options-broadcast-on.png" : "channel-options-board-menu.png");
        }
    }

    // ---- made-up facts -----------------------------------------------------------------------------------------------------

    /** Before kick-off: two made-up clubs with everything the pages show. */
    private static Promo.Facts pre(Map<String, Bitmap> pics) {
        Promo.Facts f = base(Promo.PRE, pics);
        f.home.rank = 2;
        f.home.points = 33;
        f.home.played = 15;
        f.home.won = 10;
        f.home.drawn = 3;
        f.home.lost = 2;
        f.home.goalsFor = 31;
        f.home.goalsAgainst = 12;
        f.home.cleanSheets = 7;
        f.away.rank = 6;
        f.away.points = 25;
        f.away.played = 15;
        f.away.won = 7;
        f.away.drawn = 4;
        f.away.lost = 4;
        f.away.goalsFor = 24;
        f.away.goalsAgainst = 19;
        f.away.cleanSheets = 4;
        f.home.form.addAll(Arrays.asList(new Promo.Result("W", "Northgate", "2-0", "League", "H"),
                new Promo.Result("D", "Harbour Town", "1-1", "League", "A"), new Promo.Result("W", "Eastfield", "3-1", "Cup", "H"),
                new Promo.Result("L", "Kingsmoor", "0-1", "League", "A"), new Promo.Result("W", "Stonebridge", "4-2", "League", "H")));
        f.away.form.addAll(Arrays.asList(new Promo.Result("L", "Westvale", "1-2", "League", "A"),
                new Promo.Result("W", "Millbrook", "2-1", "League", "H"), new Promo.Result("W", "Ashford Vale", "1-0", "Cup", "A"),
                new Promo.Result("D", "Northgate", "2-2", "League", "H"), new Promo.Result("W", "Fernhill", "3-0", "League", "A")));

        Promo.Person ks = person(pics, "Ada Stone", HOME_C);
        ks.position = "Forward";
        ks.nation = "England";
        ks.age = 24;
        ks.number = 9;
        ks.apps = 15;
        ks.goals = 11;
        ks.assists = 4;
        ks.shots = 48;
        ks.onTarget = 22;
        f.home.keyMan = ks;
        Promo.Person kr = person(pics, "Bo Reed", AWAY_C);
        kr.position = "Midfielder";
        kr.nation = "Wales";
        kr.age = 27;
        kr.number = 8;
        kr.apps = 15;
        kr.goals = 6;
        kr.assists = 7;
        kr.shots = 31;
        kr.onTarget = 13;
        f.away.keyMan = kr;
        Promo.Person cm = person(pics, "Cal Moor", HOME_C);
        cm.nation = "Scotland";
        cm.age = 52;
        cm.games = 124;
        cm.won = 71;
        cm.drawn = 26;
        cm.lost = 27;
        cm.since = "Jul 2023";
        f.home.manager = cm;
        Promo.Person df = person(pics, "Dee Fenn", AWAY_C);
        df.nation = "Ireland";
        df.age = 47;
        df.games = 58;
        df.won = 27;
        df.drawn = 14;
        df.lost = 17;
        df.since = "Oct 2024";
        f.away.manager = df;

        f.meetings = 40;
        f.homeWins = 17;
        f.draws = 10;
        f.awayWins = 13;
        f.homeGoals = 61;
        f.awayGoals = 52;
        f.first = new Promo.Meeting("1 Sep 1923", "League", "Whitebrook", 2, "Riverside", 1);
        f.bigHome = new Promo.Meeting("12 Mar 1988", "League", "Whitebrook", 6, "Riverside", 0);
        f.bigAway = new Promo.Meeting("3 Nov 2001", "Cup", "Riverside", 4, "Whitebrook", 1);
        f.last.add(meeting("8 Mar 2026", "League", "Riverside", 1, "Whitebrook", 2, "Eli North 23'", "a", "Ada Stone 61'", "a",
                "Gus East 77'", "h"));
        f.last.add(meeting("14 Sep 2025", "League", "Whitebrook", 0, "Riverside", 0));
        f.last.add(meeting("2 Feb 2025", "League", "Riverside", 3, "Whitebrook", 1, "Bo Reed 11'", "h", "Hal West 40'", "h",
                "Ivy Hill 58'", "a", "Bo Reed 88'", "h"));
        f.last.add(meeting("29 Sep 2024", "League", "Whitebrook", 2, "Riverside", 2, "Ada Stone 5'", "h", "Jon Dale 33'", "a",
                "Fay South 70'", "a", "Eli North 90+2'", "h"));
        f.last.add(meeting("10 Jan 2024", "Cup", "Whitebrook", 1, "Riverside", 0, "Gus East 64'", "h"));

        f.duels.add(duel(pics, "Forwards", "Eli North", 9, 11, 4, 22, 15, "Fay South", 11, 8, 3, 17, 15));
        f.duels.add(duel(pics, "Playmakers", "Gus East", 10, 4, 9, 12, 15, "Hal West", 7, 3, 7, 9, 14));
        Promo.Person[] keepers = duel(pics, "Goalkeepers", "Ivy Hill", 1, 0, 0, 0, 15, "Jon Dale", 1, 0, 0, 0, 15);
        keepers[0].cleanSheets = 7;
        keepers[0].saves = 41;
        keepers[0].conceded = 12;
        keepers[1].cleanSheets = 4;
        keepers[1].saves = 52;
        keepers[1].conceded = 19;
        f.duels.add(keepers);
        f.win = new int[]{48, 27, 25};
        return f;
    }

    /** Half time or full time: the match so far, its stats and standouts (and at full time the table with today's result). */
    private static Promo.Facts soFar(int when, Map<String, Bitmap> pics) {
        Promo.Facts f = base(when, pics);
        boolean full = when == Promo.FULL;
        f.homeScore = full ? 2 : 1;
        f.awayScore = 1;
        f.goals.add(new String[]{"23'", "Ada Stone", "h", ""});
        f.goals.add(new String[]{"41'", "Bo Reed", "a", "pen"});
        if (full) f.goals.add(new String[]{"78'", "Gus East", "h", ""});
        f.stats.add(new String[]{"Possession", full ? "56%" : "58%", full ? "44%" : "42%"});
        f.stats.add(new String[]{"Expected goals (xG)", full ? "1.94" : "1.12", full ? "0.88" : "0.64"});
        f.stats.add(new String[]{"Shots", full ? "15" : "9", full ? "8" : "5"});
        f.stats.add(new String[]{"Shots on target", full ? "6" : "4", full ? "3" : "2"});
        f.stats.add(new String[]{"Corners", full ? "7" : "5", full ? "4" : "3"});
        f.stats.add(new String[]{"Fouls", full ? "11" : "6", full ? "13" : "7"});
        f.stats.add(new String[]{"Passes", full ? "514" : "268", full ? "402" : "197"});
        Promo.Person a = person(pics, "Ada Stone", HOME_C), b = person(pics, "Bo Reed", AWAY_C);
        a.role = "h";
        b.role = "a";
        a.rating = full ? "8.4" : "8.1";
        b.rating = full ? "7.3" : "7.6";
        f.standouts.add(a);
        f.standouts.add(b);
        if (full) {
            String[][] rows = {{"1", "Kingsmoor", "16", "+19", "38", "", "9100"}, {"2", "Whitebrook", "16", "+20", "36", "", "9001"},
                    {"3", "Northgate", "16", "+11", "31", "+1", "9102"}, {"4", "Harbour Town", "16", "+8", "30", "-1", "9103"},
                    {"5", "Stonebridge", "16", "+6", "28", "", "9104"}, {"6", "Eastfield", "16", "+4", "26", "+1", "9105"},
                    {"7", "Riverside", "16", "+4", "25", "-1", "9002"}};
            int[] others = {0xFF3C6E47, 0xFF6B4E9B, 0xFFB86B1E, 0xFF2F5F7A, 0xFF7A2F4E};
            int o = 0;
            for (String[] r : rows) {
                String crest = "https://stand-in.invalid/crest/row-" + r[6] + ".png";
                int colour = r[6].equals("9001") ? HOME_C : r[6].equals("9002") ? AWAY_C : others[o++ % others.length];
                pics.put(crest, shield(r[1].substring(0, 3).toUpperCase(Locale.UK), colour, 96));
                f.table.add(new String[]{r[0], r[1], r[2], r[3], r[4], r[5], r[6], crest});
            }
        }
        return f;
    }

    private static Promo.Facts base(int when, Map<String, Bitmap> pics) {
        Promo.Facts f = new Promo.Facts();
        f.when = when;
        f.comp = "Premier League";
        f.compKey = "pl";
        f.slug = "eng.1";
        f.venue = "Whitebrook Park";
        f.gameId = "770019";
        f.kickoff = ZonedDateTime.of(2026, 12, 19, 15, 0, 0, 0, LONDON).toInstant().toEpochMilli();
        f.shades = BroadcastPop.shades("eng.1", "Premier League");
        side(f.home, "Whitebrook", "WHI", "9001", HOME_C, pics);
        side(f.away, "Riverside", "RIV", "9002", AWAY_C, pics);
        return f;
    }

    private static void side(Promo.Side s, String name, String code, String id, int colour, Map<String, Bitmap> pics) {
        s.name = name;
        s.shortName = name;
        s.code = code;
        s.id = id;
        s.colour = colour;
        s.crest = "https://stand-in.invalid/crest/" + code.toLowerCase(Locale.UK) + ".png";
        pics.put(s.crest, shield(code, colour, 256));
    }

    private static Promo.Person person(Map<String, Bitmap> pics, String name, int shirt) {
        Promo.Person p = new Promo.Person(name, "https://stand-in.invalid/photo/" + name.toLowerCase(Locale.UK).replace(' ', '-') + ".png");
        if (!pics.containsKey(p.photo)) pics.put(p.photo, figure(name, shirt));
        return p;
    }

    private static Promo.Person[] duel(Map<String, Bitmap> pics, String role, String a, int na, int ga, int aa, int ota, int appsA,
                                       String b, int nb, int gb, int ab, int otb, int appsB) {
        Promo.Person h = person(pics, a, HOME_C), w = person(pics, b, AWAY_C);
        h.role = role;
        w.role = role;
        h.number = na;
        w.number = nb;
        h.goals = ga;
        w.goals = gb;
        h.assists = aa;
        w.assists = ab;
        h.onTarget = ota;
        w.onTarget = otb;
        h.apps = appsA;
        w.apps = appsB;
        return new Promo.Person[]{h, w};
    }

    /** A meeting with its scorers ({"Name 23'", "h" or "a"} in turn). */
    private static Promo.Meeting meeting(String date, String comp, String home, int hg, String away, int ag, String... goals) {
        Promo.Meeting m = new Promo.Meeting(date, comp, home, hg, away, ag);
        m.homeId = home.equals("Whitebrook") ? "9001" : "9002";
        m.awayId = away.equals("Whitebrook") ? "9001" : "9002";
        for (int i = 0; i + 1 < goals.length; i += 2) {
            String g = goals[i];
            int sp = g.lastIndexOf(' ');
            m.scorers.add(new String[]{g.substring(0, sp), g.substring(sp + 1), goals[i + 1]});
        }
        return m;
    }

    // ---- stand-in pictures ---------------------------------------------------------------------------------------------------

    /** A stand-in photo: a grey figure's head and shoulders, cut out (its top corners clear), the person's initials on it. */
    private static Bitmap figure(String name, int shirt) {
        Bitmap b = Bitmap.createBitmap(520, 640, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(shirt);
        c.drawRoundRect(new RectF(30f, 420f, 490f, 900f), 190f, 190f, p);
        p.setColor(0xFF8E949E);
        c.drawRect(214f, 300f, 306f, 446f, p);
        p.setShader(new LinearGradient(0f, 70f, 0f, 340f, 0xFFC9CED6, 0xFF9DA3AD, Shader.TileMode.CLAMP));
        c.drawOval(new RectF(150f, 64f, 370f, 344f), p);
        p.setShader(null);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(0xE6FFFFFF);
        t.setTextSize(96f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextAlign(Paint.Align.CENTER);
        StringBuilder in = new StringBuilder();
        for (String w : name.split(" ")) if (!w.isEmpty()) in.append(w.charAt(0));
        c.drawText(in.toString(), 260f, 580f, t);
        t.setTextSize(26f);
        t.setColor(0xB3FFFFFF);
        c.drawText("STAND-IN", 260f, 622f, t);
        return b;
    }

    /** A stand-in crest: a plain shield in the club's colour with its letters. */
    private static Bitmap shield(String code, int colour, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float k = size / 256f;
        c.scale(k, k);
        Path s = new Path();
        s.moveTo(34f, 22f);
        s.lineTo(222f, 22f);
        s.lineTo(222f, 122f);
        s.quadTo(222f, 206f, 128f, 240f);
        s.quadTo(34f, 206f, 34f, 122f);
        s.close();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        c.drawPath(s, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(12f);
        p.setColor(0xFFFFFFFF);
        c.drawPath(s, p);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(0xFFFFFFFF);
        t.setTextSize(62f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextAlign(Paint.Align.CENTER);
        c.drawText(code, 128f, 148f, t);
        return b;
    }

    // ---- drawing and saving ------------------------------------------------------------------------------------------------

    private static Bitmap frame() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFF000000);
        return b;
    }

    /** A stand-in for the live picture behind a menu: a dark pitch-green wash. */
    private static Bitmap behind() {
        Bitmap b = frame();
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, 0, H, 0xFF1D3B26, 0xFF0C1A10, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        return b;
    }

    private static void lay(View v) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
    }

    /** A view as it rests: its focus's glide (the menu's) done first. */
    private static Bitmap drawn(View v) {
        lay(v);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        Bitmap b = behind();
        v.draw(new Canvas(b));
        return b;
    }

    private void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(out, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
