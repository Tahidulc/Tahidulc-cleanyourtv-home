package com.gathin.broadcast;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Previews (with -Dpreview.out, PREVIEW_OUT) of the live pop-ups and the league table's look, drawn from real data a shell
 * step put in &lt;preview.out&gt;/pics (never kept in the repository): ESPN's standings, teams and rosters, the clubs' crests,
 * the competitions' logos, the channels' logos (tv-logo/tv-logos, as the TV's logo pack) and the players' real photos as
 * the app's PlayerFaces finds them (head-&lt;ESPN id&gt;.png), named in manifest.json and others.json. The diagonal banner at
 * LIVE, a home goal, an away goal, half time and full time, and for the other sports; the trophy goal alert for the
 * Premier League, the Champions League and LaLiga; the table as a pop-up (bottom left, top right) and as a page. Each on
 * a 1920 x 1080 picture where the family's pop-ups go, the board a plain box, and alone at a larger size. Off otherwise.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class LivePopUpsPreviewTest {
    private static final int SW = 1920, SH = 1080, BW = 420, BH = 72;
    private File pics, dir;
    private Context c;

    @Test public void previews() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        dir = new File(out);
        pics = new File(dir, "pics");
        if (!new File(pics, "manifest.json").isFile()) return;
        c = RuntimeEnvironment.getApplication();
        JSONObject manifest = new JSONObject(read("manifest.json"));
        JSONArray comps = manifest.getJSONArray("comps");
        for (int i = 0; i < comps.length(); i++) {
            JSONObject comp = comps.getJSONObject(i);
            Comp m = comp(comp);
            if (i == 0) banners(m);
            trophy(m, i == 0 ? PopUps.TOP_RIGHT : i == 1 ? PopUps.BOTTOM_RIGHT : PopUps.TOP_LEFT);
            table(m, i == 0 ? PopUps.BOTTOM_LEFT : i == 1 ? PopUps.TOP_RIGHT : PopUps.BOTTOM_RIGHT);
            if (i == 0) page(m);
        }
        if (new File(pics, "others.json").isFile()) others(new JSONObject(read("others.json")));
    }

    // ---- a competition as read -----------------------------------------------------------------------------------------------

    /** A competition, its match, its clubs in the table's order, each club's lead and the next photo found (the scorer's). */
    static final class Comp {
        String slug, name, home, away, channel;
        Bitmap logo, channelLogo;
        List<String> order = new ArrayList<>();
        Map<String, String> names = new HashMap<>();
        JSONObject teams;
        JSONObject standings;
        Map<String, ClubLeads.Lead> leads = new LinkedHashMap<>(), next = new LinkedHashMap<>();
        Map<String, Bitmap> photos = new HashMap<>();
    }

    private Comp comp(JSONObject o) throws Exception {
        Comp m = new Comp();
        m.slug = o.getString("slug");
        m.name = o.getString("name");
        m.home = o.getString("home");
        m.away = o.getString("away");
        m.channel = o.getString("channel");
        m.teams = o.getJSONObject("teams");
        m.logo = decode("league-" + m.slug + ".png", 256);
        m.channelLogo = decode(o.getString("channelLogo"), LivePopUps.LOGO_PX);
        m.standings = new JSONObject(read("st-" + m.slug + ".json"));
        m.order = ClubLeads.order(m.standings, m.names);
        // the leads as ClubLeads.warm finds them: the roster's candidates in turn, the first whose photo PlayerFaces found
        for (String club : ClubLeads.wanted(m.order, m.home, m.away)) {
            File roster = new File(pics, "roster-" + m.slug + "-" + club + ".json");
            if (!roster.isFile()) continue;
            List<FixturePosters.Starter> players = FixturePosters.roster(read(roster.getName()));
            for (ClubLeads.Lead l : ClubLeads.candidates(club, m.names.get(club), players, ClubLeads.CANDIDATES)) {
                Bitmap photo = decode("head-" + l.id + ".png", ClubLeads.PHOTO_PX);
                if (photo == null) continue;
                m.photos.put(l.id, photo);
                if (!m.leads.containsKey(club)) m.leads.put(club, l);
                else if (!m.next.containsKey(club)) m.next.put(club, l);
            }
        }
        return m;
    }

    private LivePopUpPlates.Side side(Comp m, String id, boolean withPhoto) {
        LivePopUpPlates.Side s = new LivePopUpPlates.Side();
        JSONObject t = m.teams.optJSONObject(id);
        s.id = id;
        s.code = t == null ? "" : t.optString("abbr");
        s.name = t == null ? m.names.getOrDefault(id, "") : t.optString("name");
        s.crest = decode("crest-" + id + ".png", LivePopUps.CREST_PX);
        ClubLeads.Lead l = m.leads.get(id);
        if (withPhoto && l != null) {
            s.photo = m.photos.get(l.id);
            s.player = l.name;
        }
        return s;
    }

    /** Each side's kit colours as the hosts pick them (Worn.pick: the clash rule; no kit named here). */
    private static void kits(Comp m, LivePopUpPlates.Side home, LivePopUpPlates.Side away) {
        JSONObject h = m.teams.optJSONObject(home.id), a = m.teams.optJSONObject(away.id);
        int[] k = Worn.pick(null, hex(h == null ? "" : h.optString("color")), hex(h == null ? "" : h.optString("alt")),
                hex(a == null ? "" : a.optString("color")), hex(a == null ? "" : a.optString("alt")));
        home.colour = k[0] != 0 ? k[0] : 0xFF8F2A2A;
        home.trim = k[1] != 0 ? k[1] : 0xFFFFFFFF;
        away.colour = k[2] != 0 ? k[2] : 0xFF2A3F8F;
        away.trim = k[3] != 0 ? k[3] : 0xFFFFFFFF;
    }

    private static int hex(String s) {
        try {
            return s == null || s.trim().isEmpty() ? 0 : 0xFF000000 | Integer.parseInt(s.trim().replace("#", ""), 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "Bruno Fernandes" as the boards write a scorer: "B. Fernandes" (one name kept whole). */
    private static String short_(String name) {
        String n = name == null ? "" : name.trim();
        int sp = n.indexOf(' ');
        return sp < 0 ? n : n.charAt(0) + ". " + n.substring(sp + 1);
    }

    // ---- the banner ----------------------------------------------------------------------------------------------------------

    private void banners(Comp m) throws Exception {
        String[][] moments = {{"live", "LIVE"}, {"restart", "goal-home"}, {"restart", "goal-away"}, {"half", "ht"}, {"full", "ft"}};
        String[] places = {PopUps.LOWER_THIRD, PopUps.BOTTOM_LEFT, PopUps.TOP_RIGHT, PopUps.LOWER_THIRD, PopUps.BOTTOM_RIGHT};
        for (int i = 0; i < moments.length; i++) {
            LivePopUpPlates.Banner d = new LivePopUpPlates.Banner();
            copy(side(m, m.home, true), d.a);
            copy(side(m, m.away, true), d.b);
            kits(m, d.a, d.b);
            d.kind = moments[i][0];
            d.compSlug = m.slug;
            d.compName = m.name;
            d.channelName = m.channel;
            d.channelLogo = m.channelLogo;
            d.clock = "63'";
            d.homeGoals = 2;
            d.awayGoals = 1;
            if ("half".equals(d.kind)) {
                d.homeGoals = 1;
                d.awayGoals = 1;
            }
            if (i == 1 || i == 2) {
                // the scorer: the side's next player with a photo; his photo in time (0.3 s), so he takes the side's place
                String club = i == 1 ? m.home : m.away;
                ClubLeads.Lead who = m.next.containsKey(club) ? m.next.get(club) : m.leads.get(club);
                d.scoring = i == 1 ? 1 : 2;
                if (i == 2) {
                    d.homeGoals = 1;
                    d.awayGoals = 1;
                }
                d.scorer = who == null ? "" : short_(who.name);
                d.minute = i == 1 ? "63'" : "71'";
                d.clock = d.minute;
                Bitmap own = who == null ? null : m.photos.get(who.id);
                if (i == 1) d.a.photo = LivePopUpPlates.sidePhoto(own, 300, d.a.photo);
                else d.b.photo = LivePopUpPlates.sidePhoto(own, 300, d.b.photo);
            }
            place("banner-" + moments[i][1].toLowerCase(Locale.ROOT), LivePopUpPlates.BANNER, places[i], w -> LivePopUpPlates.banner(c, d, w));
        }
    }

    private static void copy(LivePopUpPlates.Side from, LivePopUpPlates.Side to) {
        to.id = from.id;
        to.code = from.code;
        to.name = from.name;
        to.player = from.player;
        to.crest = from.crest;
        to.photo = from.photo;
    }

    // ---- the trophy goal alert -------------------------------------------------------------------------------------------------

    private void trophy(Comp m, String where) throws Exception {
        LivePopUpPlates.Trophy t = new LivePopUpPlates.Trophy();
        copy(side(m, m.home, false), t.a);
        copy(side(m, m.away, false), t.b);
        kits(m, t.a, t.b);
        t.homeGoals = 1;
        t.awayGoals = 0;
        t.scoring = 1;
        t.compSlug = m.slug;
        t.compName = m.name;
        t.channelName = m.channel;
        t.channelLogo = m.channelLogo;
        t.compIcon = m.logo == null ? null : SkyTable.white(m.logo, m.slug, m.name);
        Map<String, LivePopUpPlates.Pick> byClub = new LinkedHashMap<>();
        for (ClubLeads.Lead l : m.leads.values()) {
            LivePopUpPlates.Pick p = new LivePopUpPlates.Pick(l.club, l.name, l.headshot);
            p.photo = m.photos.get(l.id);
            byClub.put(l.club, p);
        }
        t.six.addAll(LivePopUpPlates.six(m.order, m.home, m.away, t.scoring, byClub));
        // the scorer (the home side's next player with a photo) in front, his photo in time: as LivePopUps.make
        ClubLeads.Lead who = m.next.containsKey(m.home) ? m.next.get(m.home) : m.leads.get(m.home);
        t.scorer = who == null ? "" : short_(who.name);
        t.minute = "27'";
        t.clock = "27'";
        for (LivePopUpPlates.Pick p : t.six) {
            if (who != null && m.home.equals(p.club)) {
                p.photo = m.photos.get(who.id);
                p.player = who.name;
            }
        }
        // the rule the alert keeps: six clubs, each once, both of the match's
        java.util.Set<String> clubs = new java.util.HashSet<>();
        for (LivePopUpPlates.Pick p : t.six) assertTrue(clubs.add(p.club));
        String key = m.slug.equals("eng.1") ? "pl" : m.slug.equals("uefa.champions") ? "ucl" : m.slug.equals("esp.1") ? "laliga" : m.slug;
        place("trophy-" + key, LivePopUpPlates.TROPHY, where, w -> LivePopUpPlates.trophy(c, t, w));
    }

    // ---- the table -----------------------------------------------------------------------------------------------------------

    /** The table's rows from ESPN's standings as the apps read them (Espn.table): place, id, short name, crest, figures. */
    private static List<SkyTable.Row> rows(JSONObject st) {
        List<SkyTable.Row> out = new ArrayList<>();
        JSONArray children = st.optJSONArray("children");
        for (int g = 0; children != null && g < children.length(); g++) {
            JSONObject s = children.optJSONObject(g).optJSONObject("standings");
            JSONArray entries = s == null ? null : s.optJSONArray("entries");
            for (int i = 0; entries != null && i < entries.length(); i++) {
                JSONObject e = entries.optJSONObject(i), t = e.optJSONObject("team");
                Map<String, String> v = new HashMap<>();
                JSONArray stats = e.optJSONArray("stats");
                for (int k = 0; stats != null && k < stats.length(); k++) v.put(stats.optJSONObject(k).optString("name"), stats.optJSONObject(k).optString("displayValue"));
                SkyTable.Row r = new SkyTable.Row(t.optString("id"), t.optString("shortDisplayName", t.optString("displayName")), "",
                        parse(v.getOrDefault("rank", String.valueOf(i + 1))), v.getOrDefault("gamesPlayed", ""), v.getOrDefault("points", ""),
                        v.getOrDefault("pointDifferential", ""));
                r.won = v.getOrDefault("wins", "");
                r.drawn = v.getOrDefault("ties", "");
                r.lost = v.getOrDefault("losses", "");
                out.add(r);
            }
        }
        out.sort((a, b) -> Integer.compare(a.pos, b.pos));
        return out;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private SkyTable.Data data(Comp m) {
        SkyTable.Data d = new SkyTable.Data();
        d.slug = m.slug;
        d.name = m.name;
        d.logo = m.logo;
        d.rows.addAll(rows(m.standings));
        d.lit.add(m.home);
        d.lit.add(m.away);
        for (SkyTable.Row r : d.rows) {
            Bitmap crest = decode("crest-" + r.id + ".png", SkyTable.POP_CREST_PX);
            if (crest != null) d.crests.put(r.id, crest);
        }
        return d;
    }

    private void table(Comp m, String where) throws Exception {
        SkyTable.Data d = data(m);
        float k = SkyTable.popScale(SW, SH);
        Bitmap pop = SkyTable.popUp(c, d, k);
        assertNotNull(pop);
        Bitmap shot = picture();
        int[] at = PopUps.at(where, SW, SH, boardX(), boardY(), BW, BH, pop.getWidth(), pop.getHeight());
        new Canvas(shot).drawBitmap(pop, at[0], at[1], null);
        String key = m.slug.equals("eng.1") ? "pl" : m.slug.equals("uefa.champions") ? "ucl" : m.slug.equals("esp.1") ? "laliga" : m.slug;
        save(shot, "table-" + key + "-popup-" + where.replace('_', '-'));
    }

    /** The TV's Sports page's table (its wide columns, every row, the remote on a row) on the page's dark ground. */
    private void page(Comp m) throws Exception {
        SkyTable.Data d = data(m);
        d.lit.clear();
        d.lit.add(m.home);
        Bitmap shot = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(shot);
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, 0, SH, 0xFF10141B, 0xFF07090D, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, SW, SH, bg);
        float k = 1.15f, x = 470, y = 150, w = 1380;
        cv.save();
        cv.clipRect(x - 40, y, x + w + 40, SH - 40);
        new SkyTable.Painter(c).wide(true).draw(cv, x, y, w, k, d, d.rows, null, 3, 1f);
        cv.restore();
        save(shot, "table-sports-page-tv");
        // the phone's: the three columns, the page's width
        Bitmap phone = Bitmap.createBitmap(1080, Math.round(SkyTable.height(d.rows, 1080 / SkyTable.width(1f))) + 80, Bitmap.Config.ARGB_8888);
        Canvas pc = new Canvas(phone);
        pc.drawColor(0xFF0E1116);
        new SkyTable.Painter(c).draw(pc, 0, 40, 1080, 1080 / SkyTable.width(1f), d, d.rows, null, -1, 0f);
        save(phone, "table-sports-page-phone");
    }

    // ---- other sports -------------------------------------------------------------------------------------------------------

    private void others(JSONObject o) throws Exception {
        for (String league : new String[]{"nba", "nfl"}) {
            JSONArray s = o.optJSONArray(league);
            if (s == null || s.length() < 2) continue;
            LivePopUpPlates.Side away = otherSide(s.getJSONObject(0)), home = otherSide(s.getJSONObject(1));
            boolean nba = "nba".equals(league);
            LivePopUpPlates.Banner d = LivePopUpPlates.teams(nba ? LivePopUpPlates.BASKETBALL : LivePopUpPlates.GRIDIRON, away, home,
                    hex(s.getJSONObject(0).optString("alt")), hex(s.getJSONObject(1).optString("alt")), nba ? "98" : "24", nba ? "102" : "21",
                    nba ? "Q3 4:12" : "4th 2:08", true, false, nba ? "NBA" : "NFL");
            d.channelName = nba ? "Sky Sports Main Event" : "Sky Sports NFL";
            d.channelLogo = decode("channel-sky-sports-main-event.png", LivePopUps.LOGO_PX);
            place("banner-" + league, LivePopUpPlates.BANNER, PopUps.LOWER_THIRD, w -> LivePopUpPlates.banner(c, d, w));
        }
        JSONArray f1 = o.optJSONArray("f1");
        if (f1 != null && f1.length() >= 2) {
            LivePopUpPlates.Side a = person(f1.getJSONObject(0), 0xFF27F4D2), b = person(f1.getJSONObject(1), 0xFF3671C6);
            LivePopUpPlates.Banner d = LivePopUpPlates.race(a, b, 1, 2, "+1.204", "Lap 34/57", false, "Formula 1");
            d.channelName = "Sky Sports F1";
            place("banner-f1", LivePopUpPlates.BANNER, PopUps.TOP_RIGHT, w -> LivePopUpPlates.banner(c, d, w));
        }
        JSONArray ufc = o.optJSONArray("ufc");
        if (ufc != null && ufc.length() >= 2) {
            SportBoard s = new SportBoard();
            s.sport = SportBoard.UFC;
            s.state = "in";
            s.round = 2;
            s.rounds = 5;
            s.secsIn = 79;
            s.event = ufc.getJSONObject(0).optString("event");
            board(s.a, ufc.getJSONObject(0));
            board(s.b, ufc.getJSONObject(1));
            LivePopUpPlates.Banner d = LivePopUpPlates.fromBoard(s, null);
            d.channelName = "TNT Sports 1";
            d.channelLogo = decode("channel-tnt-sports-1.png", LivePopUps.LOGO_PX);
            place("banner-ufc", LivePopUpPlates.BANNER, PopUps.BOTTOM_LEFT, w -> LivePopUpPlates.banner(c, d, w));
        }
        JSONArray tennis = o.optJSONArray("tennis");
        if (tennis != null && tennis.length() >= 2) {
            SportBoard s = new SportBoard();
            s.sport = SportBoard.TENNIS;
            s.state = "in";
            s.set = 3;
            s.bestOf = 5;
            s.event = tennis.getJSONObject(0).optString("event");
            board(s.a, tennis.getJSONObject(0));
            board(s.b, tennis.getJSONObject(1));
            s.a.games = new int[]{6, 4, 3};
            s.b.games = new int[]{3, 6, 2};
            s.a.points = "30";
            s.b.points = "15";
            s.a.serving = true;
            LivePopUpPlates.Banner d = LivePopUpPlates.fromBoard(s, null);
            d.channelName = "Sky Sports Tennis";
            place("banner-tennis", LivePopUpPlates.BANNER, PopUps.LOWER_THIRD, w -> LivePopUpPlates.banner(c, d, w));
        }
    }

    private LivePopUpPlates.Side otherSide(JSONObject t) {
        LivePopUpPlates.Side s = new LivePopUpPlates.Side();
        s.code = t.optString("abbr");
        s.name = t.optString("name");
        s.id = s.code.toLowerCase(Locale.ROOT);
        s.colour = hex(t.optString("color"));
        s.crest = decode(t.optString("logo"), LivePopUps.CREST_PX);
        s.photo = decode(t.optString("photo"), ClubLeads.PHOTO_PX);
        s.player = t.optString("player");
        return s;
    }

    private LivePopUpPlates.Side person(JSONObject p, int colour) {
        LivePopUpPlates.Side s = new LivePopUpPlates.Side();
        s.name = p.optString("name");
        s.code = LivePopUpPlates.surname(s.name).toUpperCase(Locale.ROOT);
        s.code = s.code.length() > 3 ? s.code.substring(0, 3) : s.code;
        s.player = s.name;
        s.colour = colour;
        s.crest = decode(p.optString("flag"), LivePopUps.CREST_PX);
        s.photo = decode(p.optString("photo"), ClubLeads.PHOTO_PX);
        return s;
    }

    private void board(SportBoard.Side to, JSONObject p) {
        to.name = p.optString("name");
        to.flag = decode(p.optString("flag"), 128);
        to.photo = decode(p.optString("photo"), ClubLeads.PHOTO_PX);
    }

    // ---- the pictures --------------------------------------------------------------------------------------------------------

    interface Plate {
        Bitmap at(int w);
    }

    private static int boardX() {
        return Math.round(SW * PopUps.SAFE);
    }

    private static int boardY() {
        return Math.round(SH * PopUps.SAFE);
    }

    /** A plate drawn at its TV size where the family's pop-ups go (the board at the top left), and alone, larger. */
    private void place(String name, String style, String where, Plate plate) throws Exception {
        int[] size = LivePopUpPlates.size(style, SW, SH, false);
        Bitmap b = plate.at(size[0]);
        assertNotNull(name, b);
        Bitmap shot = picture();
        int[] at = LivePopUpPlates.place(where, SW, SH, boardX(), boardY(), BW, BH, b.getWidth(), b.getHeight());
        Canvas cv = new Canvas(shot);
        // the plate's own soft shadow on the picture
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(0x66000000);
        sh.setMaskFilter(new android.graphics.BlurMaskFilter(18, android.graphics.BlurMaskFilter.Blur.NORMAL));
        cv.drawRect(at[0] + 6, at[1] + 10, at[0] + b.getWidth() - 6, at[1] + b.getHeight() + 6, sh);
        cv.drawBitmap(b, at[0], at[1], null);
        save(shot, name);
        Bitmap big = plate.at(1600);
        save(big, name + "-plate");
    }

    /** The picture behind: a pitch under evening lights (drawn, nobody in it), the board a plain box at the top left. */
    private static Bitmap picture() {
        Bitmap b = Bitmap.createBitmap(SW, SH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, SH, 0xFF1D3B22, 0xFF2F6B35, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, SW, SH, p);
        p.setShader(null);
        for (int i = 0; i < 12; i++) {
            p.setColor(i % 2 == 0 ? 0x0FFFFFFF : 0x00000000);
            cv.drawRect(i * SW / 12f, 0, (i + 1) * SW / 12f, SH, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setColor(0x80FFFFFF);
        cv.drawLine(SW / 2f, 0, SW / 2f, SH, p);
        cv.drawCircle(SW / 2f, SH / 2f, 170, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE60C1320);
        cv.drawRoundRect(new RectF(boardX(), boardY(), boardX() + BW, boardY() + BH), 10, 10, p);
        return b;
    }

    private Bitmap decode(String name, int px) {
        if (name == null || name.isEmpty()) return null;
        File f = new File(pics, name);
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        BitmapFactory.Options d = new BitmapFactory.Options();
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
        d.inSampleSize = s;
        return BitmapFactory.decodeFile(f.getPath(), d);
    }

    private String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(pics, name).toPath()), StandardCharsets.UTF_8);
    }

    private void save(Bitmap b, String name) throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
