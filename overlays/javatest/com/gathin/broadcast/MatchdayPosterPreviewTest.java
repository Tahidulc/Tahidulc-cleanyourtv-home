package com.gathin.broadcast;

import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.robolectric.RuntimeEnvironment;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * Previews of the poster engine's eleven looks, to look at: every look before kick-off, at half time and at full time for
 * a real football fixture, then an NBA game, a Grand Prix and a fight, the Coming up panels, and one picture for each step
 * of the fallback (each look in turn when the ones before it cannot be made, then the collage). Real photos only, from
 * a "pics" folder the preview's shell step fills (never committed): the players' cut-outs with their eyes (eyes-*.json),
 * the crests and the competition's logo. Written only when PREVIEW_OUT names a folder (preview.out).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class MatchdayPosterPreviewTest {

    private static File out() {
        String o = System.getProperty("preview.out", "");
        return o.isEmpty() ? null : new File(o);
    }

    private static JSONObject eyes;

    private static JSONObject eyes(File pics) throws Exception {
        if (eyes != null) return eyes;
        JSONObject all = new JSONObject();
        for (String f : new String[]{"eyes-fb.json", "eyes-cut.json"}) {
            File j = new File(pics, f);
            if (!j.exists()) continue;
            JSONObject o = new JSONObject(new String(Files.readAllBytes(j.toPath()), StandardCharsets.UTF_8));
            String pre = f.equals("eyes-cut.json") ? "cut-" : "";
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                all.put(pre + k, o.getJSONObject(k));
            }
        }
        eyes = all;
        return all;
    }

    /** A real photo from the pics folder with its eyes; null when it is not there. */
    static MatchdayPoster.Pic pic(File pics, String name, boolean cutout) throws Exception {
        String file = name + (cutout || !name.startsWith("cut-") ? ".png" : "-photo.jpg");
        File f = new File(pics, file);
        if (!f.exists()) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getPath());
        if (b == null) return null;
        b = b.copy(Bitmap.Config.ARGB_8888, false);
        JSONObject e = eyes(pics).optJSONObject(name);
        if (e == null) return null;
        float k = b.getWidth() / (float) e.optDouble("w", b.getWidth());
        MatchdayPoster.Pic p = new MatchdayPoster.Pic();
        p.name = name;
        p.photo = b;
        p.cx = (float) e.getDouble("cx") * k;
        p.cy = (float) e.getDouble("cy") * k;
        p.ed = (float) e.getDouble("ed") * k;
        p.cutout = cutout;
        p.below = (cutout ? lowest(b) : b.getHeight()) - p.cy;
        return p;
    }

    /** The lowest row with anything solid in it. */
    static int lowest(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] row = new int[w];
        for (int y = h - 1; y >= 0; y--) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int c : row) if ((c >>> 24) > 24) return y + 1;
        }
        return 0;
    }

    static Bitmap img(File pics, String file) {
        File f = new File(pics, file);
        if (!f.exists()) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getPath());
        return b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
    }

    static void save(Bitmap b, File f) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    static long at(int y, int mo, int d, int h, int mi, String zone) {
        return ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ZoneId.of(zone)).toInstant().toEpochMilli();
    }

    static void add(MatchdayPoster.Side s, File pics, boolean cutout, String... names) throws Exception {
        for (String n : names) {
            MatchdayPoster.Pic p = pic(pics, n, cutout);
            if (p != null) s.pics.add(p);
        }
    }

    /**
     * The competition's logos as the app takes them: ESPN's for dark grounds and for light ones, and its icon cut from them
     * (CompIcons.icon: the Premier League's lion alone) in its colours and in white.
     */
    static void comp(MatchdayPoster.Data d, File pics, String dark, String light) {
        d.compDark = img(pics, dark);
        d.compLogo = img(pics, light);
        CompIcons.Icon ic = d.compDark == null && d.compLogo == null ? null : CompIcons.icon(d.compDark, d.compLogo, d.compSlug, d.comp);
        if (ic != null && ic.bitmap != null) {
            d.compIcon = ic.bitmap;
            d.compLight = MatchdayPoster.lightMark(ic);
        }
    }

    /** Arsenal v Manchester United at the Emirates: the kits as Worn picks them, real cut-outs, the real crests. */
    static MatchdayPoster.Data football(File pics) throws Exception {
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        d.fixtureId = "740912";
        d.sport = ComingUp.FOOTBALL;
        d.comp = "Premier League";
        d.compSlug = "eng.1";
        comp(d, pics, "pl-dark.png", "pl-light.png");
        d.compShades = FixturePoster.compShades(null, "eng.1", "Premier League");
        d.venue = "Emirates Stadium";
        d.city = "London";
        d.start = at(2026, 12, 20, 16, 30, "Europe/London");
        d.zone = ZoneId.of("Europe/London");
        d.channel = "Sky Sports Main Event";
        d.channelLogo = img(pics, "ch-sky-sports-main-event-uk.png");

        d.round = 16;
        d.home.name = "Arsenal";
        d.home.shortName = "Arsenal";
        d.home.code = "ARS";
        d.away.name = "Manchester United";
        d.away.shortName = "Man United";
        d.away.code = "MUN";
        int[] worn = Worn.pick(null, 0xFFEF0107, 0xFFFFFFFF, 0xFFDA291C, 0xFF1D2C5B);
        d.home.kit = worn[0];
        d.home.trim = worn[1];
        d.away.kit = worn[2];
        d.away.trim = worn[3];
        d.home.crest = img(pics, "ARS.png");
        d.away.crest = img(pics, "MUN.png");
        add(d.home, pics, true, "Bukayo_Saka", "Declan_Rice", "Martin_Odegaard", "William_Saliba", "Mikel_Merino", "Jurrien_Timber",
                "Riccardo_Calafiori", "Gabriel_Magalhaes");
        add(d.away, pics, true, "Bruno_Fernandes", "Bryan_Mbeumo", "cut-cunha", "Benjamin_Sesko", "cut-mount", "Patrick_Dorgu",
                "Lisandro_Martinez");
        return d;
    }

    @Test
    public void footballEveryLookEveryMoment() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data d = football(pics);
        for (PosterTheme t : PosterLooks.ORDER) {
            d.theme = t;
            int w = 1080, h = t.heightFor(w);
            for (String m : new String[]{MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT}) {
                Bitmap b = MatchdayPoster.make(c, t, d, m, 2, 1, w, h, h);
                if (b == null) continue;
                save(b, new File(out, "football/" + PosterLooks.name(t) + "-" + m + ".png"));
                b.recycle();
            }
        }
    }

    /** The two looks that show the ground, with a photo of a ground (a stand-in: any real one) as Stadiums would give. */
    @Test
    public void withAGroundPhoto() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data d = football(pics);
        d.stadium = img(pics, "stadium-standin.jpg");
        assumeTrue(d.stadium != null);
        for (PosterTheme t : new PosterTheme[]{PosterTheme.SPLIT_PANEL_CHIAROSCURO, PosterTheme.MATCHDAY_GLOW_SPLIT}) {
            Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 1080, t.heightFor(1080), t.heightFor(1080));
            if (b == null) continue;
            save(b, new File(out, "ground/" + PosterLooks.name(t) + ".png"));
            b.recycle();
        }
    }

    @Test
    public void otherSports() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        // the NBA: the Knicks at the Spurs
        MatchdayPoster.Data nba = new MatchdayPoster.Data();
        nba.fixtureId = "401810001";
        nba.sport = ComingUp.NBA;
        nba.comp = "NBA";
        nba.venue = "Frost Bank Center";
        nba.city = "San Antonio";
        nba.start = at(2026, 12, 25, 22, 0, "Europe/London");
        nba.zone = ZoneId.of("Europe/London");
        nba.channel = "Sky Sports Main Event";
        nba.channelLogo = img(pics, "ch-sky-sports-main-event-uk.png");
        nba.compSlug = "nba";
        comp(nba, pics, "nba-logo.png", "nba-logo.png");
        nba.home.name = "San Antonio Spurs";
        nba.home.shortName = "Spurs";
        nba.home.code = "SA";
        nba.home.kit = 0xFFC4CED4;
        nba.home.trim = 0xFF000000;
        nba.away.name = "New York Knicks";
        nba.away.shortName = "Knicks";
        nba.away.code = "NY";
        nba.away.kit = 0xFF006BB6;
        nba.away.trim = 0xFFF58426;
        nba.home.crest = img(pics, "nba-sa.png");
        nba.away.crest = img(pics, "nba-ny.png");
        add(nba.home, pics, true, "cut-wemby", "cut-castle");
        add(nba.away, pics, true, "cut-brunson", "cut-bridges");
        // a Grand Prix: two drivers, their constructors' colours
        MatchdayPoster.Data f1 = new MatchdayPoster.Data();
        f1.fixtureId = "f1-2026-abu-dhabi";
        f1.sport = ComingUp.F1;
        f1.comp = "Abu Dhabi Grand Prix";
        f1.venue = "Yas Marina Circuit";
        f1.city = "Abu Dhabi";
        f1.start = at(2026, 12, 6, 13, 0, "Europe/London");
        f1.zone = ZoneId.of("Europe/London");
        f1.channel = "Sky Sports F1";
        f1.channelLogo = img(pics, "ch-sky-sports-f1-uk.png");
        f1.compSlug = "f1";
        comp(f1, pics, "f1-logo.png", "f1-logo.png");
        f1.home.name = "Max Verstappen";
        f1.home.shortName = "Verstappen";
        f1.home.code = "VER";
        f1.home.kit = 0xFF3671C6;
        f1.home.trim = 0xFFFFD700;
        f1.away.name = "Lewis Hamilton";
        f1.away.shortName = "Hamilton";
        f1.away.code = "HAM";
        f1.away.kit = 0xFFE8002D;
        f1.away.trim = 0xFFFFFFFF;
        add(f1.home, pics, true, "cut-verstappen");
        add(f1.away, pics, true, "cut-hamilton");
        // a fight: the red corner and the blue
        MatchdayPoster.Data mma = new MatchdayPoster.Data();
        mma.fixtureId = "ufc-600";
        mma.sport = ComingUp.FIGHT;
        mma.comp = "UFC";
        mma.venue = "T-Mobile Arena";
        mma.city = "Las Vegas";
        mma.start = at(2026, 12, 13, 3, 0, "Europe/London");
        mma.zone = ZoneId.of("Europe/London");
        mma.channel = "TNT Sports 1";
        mma.channelLogo = img(pics, "ch-tnt-sports-1-uk.png");
        mma.compSlug = "ufc";
        comp(mma, pics, "ufc-logo.png", "ufc-logo.png");
        mma.home.name = "Joshua Van";
        mma.home.shortName = "Van";
        mma.home.code = "VAN";
        mma.home.kit = 0xFFC8102E;
        mma.home.trim = 0xFFFFFFFF;
        mma.away.name = "Manel Kape";
        mma.away.shortName = "Kape";
        mma.away.code = "KAP";
        mma.away.kit = 0xFF0A3D91;
        mma.away.trim = 0xFFFFFFFF;
        add(mma.home, pics, true, "cut-van2");
        add(mma.away, pics, true, "cut-kape");
        for (Object[] g : new Object[][]{{"nba", nba}, {"f1", f1}, {"mma", mma}}) {
            MatchdayPoster.Data d = (MatchdayPoster.Data) g[1];
            for (PosterTheme t : PosterLooks.suited(d.sport)) {
                d.theme = t;
                Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 1080, t.heightFor(1080), t.heightFor(1080));
                if (b == null) continue;
                save(b, new File(out, g[0] + "/" + PosterLooks.name(t) + ".png"));
                b.recycle();
            }
        }
    }

    /** The looks as Coming up's panels (taller than the looks: their quiet bands stretched), and the plates drawn. */
    @Test
    public void panelsAndDrawnPlates() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data d = football(pics);
        int pw = 760, ph = 1200, content = Math.round(ph * 540f / 600f);
        for (PosterTheme t : PosterLooks.ORDER) {
            Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, pw, ph, content);
            if (b == null) continue;
            save(b, new File(out, "panels/" + PosterLooks.name(t) + ".png"));
            b.recycle();
        }
        // the same without the bundled photographs: the plates drawn
        PosterPlates.usePhotos = false;
        try {
            for (PosterTheme t : new PosterTheme[]{PosterTheme.EDITORIAL_CHESTERFIELD, PosterTheme.SPLIT_GRUNGE_PROFILE,
                    PosterTheme.MONOCHROME_FACEOFF, PosterTheme.DIAGONAL_SIX_SLICE}) {
                Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 1080, t.heightFor(1080), t.heightFor(1080));
                if (b == null) continue;
                save(b, new File(out, "drawn/" + PosterLooks.name(t) + ".png"));
                b.recycle();
            }
        } finally {
            PosterPlates.usePhotos = true;
        }
    }

    /** A game's words and marks for the artwork's previews (no photos: the pictures have their players). */
    static MatchdayPoster.Data game(File pics, String home, String homeCode, int homeKit, int homeTrim, String away, String awayCode,
                                    int awayKit, int awayTrim, String comp, String slug, String logos, String venue, String city,
                                    long start, String channel, String channelLogo, int round) {
        MatchdayPoster.Data d = new MatchdayPoster.Data();
        d.fixtureId = "preview-" + homeCode + "-" + awayCode;
        d.sport = ComingUp.FOOTBALL;
        d.comp = comp;
        d.compSlug = slug;
        comp(d, pics, logos + "-dark.png", logos + "-light.png");
        d.compShades = FixturePoster.compShades(null, slug, comp);
        d.venue = venue;
        d.city = city;
        d.start = start;
        d.zone = ZoneId.of("Europe/London");
        d.channel = channel;
        d.channelLogo = img(pics, channelLogo);
        d.round = round;
        d.home.name = home;
        d.home.code = homeCode;
        d.away.name = away;
        d.away.code = awayCode;
        int[] worn = Worn.pick(null, homeKit, homeTrim, awayKit, awayTrim);
        d.home.kit = worn[0];
        d.home.trim = worn[1];
        d.away.kit = worn[2];
        d.away.trim = worn[3];
        d.home.crest = img(pics, homeCode + ".png");
        d.away.crest = img(pics, awayCode + ".png");
        return d;
    }

    /**
     * The user's own artwork (the private pack beside the previews, "art-pack": never committed): each picture before
     * kick-off, at half time and at full time at its own size, as a Coming up panel and as the card reveal at full time;
     * then a fixture with none (a pair's reverse: never its picture), the photos' looks as before.
     */
    @Test
    public void artPack() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File root = new File(out.getParentFile(), "art-pack");
        assumeTrue(new File(root, PosterArt.PACK).isFile());
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        PosterArt art = new PosterArt(c, (url, max) -> null).at("").assets(path -> {
            File f = new File(root, path);
            return f.isFile() ? new java.io.FileInputStream(f) : null;
        });
        Object[][] games = {
                {"86", "83", game(pics, "Real Madrid", "RMA", 0xFFFFFFFF, 0xFF00529F, "Barcelona", "BAR", 0xFFA50044, 0xFF004D98,
                        "LaLiga", "esp.1", "laliga", "Santiago Bernab\u00e9u", "Madrid", at(2026, 12, 20, 20, 0, "Europe/London"),
                        "Premier Sports 1", "ch-premier-sports-1-uk.png", 17)},
                {"382", "132", game(pics, "Manchester City", "MCI", 0xFF6CABDD, 0xFFFFFFFF, "Bayern Munich", "BAY", 0xFFDC052D, 0xFFFFFFFF,
                        "UEFA Champions League", "uefa.champions", "ucl", "Etihad Stadium", "Manchester", at(2026, 12, 13, 16, 30, "Europe/London"),
                        "TNT Sports 1", "ch-tnt-sports-1-uk.png", 0)},
                {"110", "103", game(pics, "Internazionale", "INT", 0xFF010E80, 0xFF000000, "AC Milan", "MIL", 0xFFFB090B, 0xFF000000,
                        "Serie A", "ita.1", "seriea", "San Siro", "Milan", at(2027, 1, 17, 19, 45, "Europe/London"),
                        "DAZN", "ch-dazn.png", 21)},
                {"360", "382", game(pics, "Manchester United", "MUN", 0xFFDA291C, 0xFF1D2C5B, "Manchester City", "MCI", 0xFF6CABDD, 0xFFFFFFFF,
                        "Premier League", "eng.1", "pl", "Old Trafford", "Manchester", at(2026, 12, 13, 16, 30, "Europe/London"),
                        "Sky Sports Main Event", "ch-sky-sports-main-event-uk.png", 16)},
                {"359", "360", game(pics, "Arsenal", "ARS", 0xFFEF0107, 0xFFFFFFFF, "Manchester United", "MUN", 0xFFDA291C, 0xFF1D2C5B,
                        "Premier League", "eng.1", "pl", "Emirates Stadium", "London", at(2026, 12, 20, 16, 30, "Europe/London"),
                        "Sky Sports Main Event", "ch-sky-sports-main-event-uk.png", 16)},
        };
        String[] moments = {MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT};
        int[][] scores = {{-1, -1}, {1, 0}, {2, 1}};
        for (Object[] g : games) {
            String home = (String) g[0], away = (String) g[1];
            MatchdayPoster.Data d = (MatchdayPoster.Data) g[2];
            String name = (d.home.code + "-" + d.away.code).toLowerCase(java.util.Locale.ROOT);
            artwork(c, art, d, ComingUp.FOOTBALL, home, away, new File(out, "art"), name);
            d.recycle();
        }
        // a fixture without artwork: Manchester United at home to Arsenal (the pair is Arsenal's at home: never its picture)
        assertTrue(art.peopleLooks("preview-MUN-ARS", ComingUp.FOOTBALL, "360", "359").isEmpty());
        MatchdayPoster.Data d = game(pics, "Manchester United", "MUN", 0xFFDA291C, 0xFF1D2C5B, "Arsenal", "ARS", 0xFFEF0107, 0xFFFFFFFF,
                "Premier League", "eng.1", "pl", "Old Trafford", "Manchester", at(2027, 1, 24, 16, 30, "Europe/London"),
                "Sky Sports Main Event", "ch-sky-sports-main-event-uk.png", 23);
        add(d.home, pics, true, "Bruno_Fernandes", "Bryan_Mbeumo", "cut-cunha", "Benjamin_Sesko", "cut-mount", "Patrick_Dorgu");
        add(d.away, pics, true, "Bukayo_Saka", "Declan_Rice", "Martin_Odegaard", "William_Saliba", "Mikel_Merino", "Jurrien_Timber");
        List<PosterTheme> chain = PosterLooks.chain(PosterLooks.SOFA, ComingUp.FOOTBALL);
        PosterTheme t = PosterLooks.first(chain, look -> MatchdayPoster.enough(look, d));
        assumeTrue(t != null);
        d.theme = t;
        for (int i = 0; i < moments.length; i++) {
            Bitmap b = MatchdayPoster.make(c, t, d, moments[i], scores[i][0], scores[i][1], 1080, t.heightFor(1080), t.heightFor(1080));
            save(b, new File(out, "art/no-art-mun-ars-" + PosterLooks.name(t) + "-" + moments[i] + ".png"));
            b.recycle();
        }
        d.recycle();
    }

    /**
     * A game's artwork with the apps' own words over it, for each look it has a picture with the players in: before
     * kick-off, at half time and at full time at the picture's own size, as a Coming up panel, and as the card reveal at
     * full time. Returns how many looks were drawn.
     */
    static int artwork(Context c, PosterArt art, MatchdayPoster.Data d, String sport, String home, String away, File dir,
                       String name) throws Exception {
        String[] moments = {MatchdayPoster.PRE, MatchdayPoster.HT, MatchdayPoster.FT};
        int[][] scores = {{-1, -1}, {1, 0}, {2, 1}};
        int drawn = 0;
        for (PosterTheme t : art.peopleLooks(d.fixtureId, sport, home, away)) {
            PosterArt.Plate e = art.entry(t, d.fixtureId, sport, home, away);
            Bitmap plate = art.picture(e, e.w, e.h);
            if (plate == null) continue;
            drawn++;
            d.theme = t;
            MatchdayPanels.people(d, plate, e);
            int pw = plate.getWidth(), ph = plate.getHeight();
            for (int i = 0; i < moments.length; i++) {
                Bitmap b = MatchdayPoster.make(c, t, d, moments[i], scores[i][0], scores[i][1], pw, ph, ph);
                save(b, new File(dir, name + "-" + PosterLooks.name(t) + "-" + moments[i] + ".png"));
                b.recycle();
            }
            // Coming up's panel (its own shape: the picture whole in it, a soft backdrop round it)
            Bitmap panel = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 760, 1200, 1080);
            save(panel, new File(dir, "panel-" + name + "-" + PosterLooks.name(t) + ".png"));
            panel.recycle();
            // the card reveal at full time, its moment made over the picture
            MatchdayPoster.Reveal r = MatchdayPoster.reveal(c, d, 1920, 1080);
            if (r != null) {
                r.setMoment(c, MatchdayPoster.FT, 2, 1);
                Bitmap frame = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
                r.draw(new android.graphics.Canvas(frame), 2_000L);
                save(frame, new File(dir, "reveal-" + name + "-" + PosterLooks.name(t) + "-ft.png"));
                frame.recycle();
                r.recycle();
            }
            FixturePoster.free(d.plate);
            d.plate = null;
            d.people = false;
        }
        return drawn;
    }

    /** The preview's logo files for a competition ("pl" for pl-dark.png and pl-light.png); "" when it has none. */
    static String logos(String competition) {
        switch (competition == null ? "" : competition) {
            case "eng.1": return "pl";
            case "esp.1": return "laliga";
            case "ita.1": return "seriea";
            case "uefa.champions": return "ucl";
            default: return "";
        }
    }

    /**
     * The sports app's poster service's pictures (its output folder as it is, in the private pack beside the previews at
     * "art-pack/posters/service": never committed): every game in its manifest, each of its pictures with the apps' own
     * words over it. The sides, kits, competition, ground and kick-off are the manifest's own; the crests come from the
     * "pics" folder by the sides' short names where the preview's shell step put them. The user's own pack is left out,
     * so every picture here is the service's.
     */
    @Test
    public void servicePack() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File root = new File(out.getParentFile(), "art-pack");
        File list = new File(root, PosterArt.SERVICE);
        assumeTrue(list.isFile());
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        PosterArt art = new PosterArt(c, (url, max) -> null).at("").assets(path -> {
            File f = new File(root, path);
            return !PosterArt.PACK.equals(path) && f.isFile() ? new java.io.FileInputStream(f) : null;
        });
        JSONObject fixtures = new JSONObject(new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8)).optJSONObject("fixtures");
        assumeTrue(fixtures != null);
        int drawn = 0;
        for (java.util.Iterator<String> it = fixtures.keys(); it.hasNext(); ) {
            String key = it.next(), id = PosterArt.id(key);
            JSONObject o = fixtures.optJSONObject(key);
            if (o == null || id.isEmpty()) continue;
            JSONObject home = o.optJSONObject("home"), away = o.optJSONObject("away"), venue = o.optJSONObject("venue");
            JSONObject hk = o.optJSONObject("resolvedHomeKit"), ak = o.optJSONObject("resolvedAwayKit");
            if (home == null || away == null) continue;
            String sport = o.optString("sport", ComingUp.FOOTBALL), league = o.optString("competitionId", "");
            long start;
            try {
                start = java.time.OffsetDateTime.parse(o.optString("start", "")).toInstant().toEpochMilli();
            } catch (Exception e) {
                start = at(2026, 12, 26, 15, 0, "Europe/London");
            }
            MatchdayPoster.Data d = game(pics, home.optString("name", ""), home.optString("abbr", ""),
                    PosterArt.hex(hk == null ? "" : hk.optString("primaryHex", "")), PosterArt.hex(hk == null ? "" : hk.optString("secondaryHex", "")),
                    away.optString("name", ""), away.optString("abbr", ""),
                    PosterArt.hex(ak == null ? "" : ak.optString("primaryHex", "")), PosterArt.hex(ak == null ? "" : ak.optString("secondaryHex", "")),
                    o.optString("competitionName", ""), league, logos(league),
                    venue == null ? "" : venue.optString("name", ""), venue == null ? "" : venue.optString("city", ""), start,
                    "Sky Sports Main Event", "ch-sky-sports-main-event-uk.png", 0);
            d.fixtureId = id;
            d.sport = sport;
            String name = (d.home.code + "-" + d.away.code).toLowerCase(java.util.Locale.ROOT);
            drawn += artwork(c, art, d, sport, home.optString("id", ""), away.optString("id", ""), new File(out, "service"), name);
            d.recycle();
        }
        assertTrue("the service's manifest lists a picture the folder does not have", drawn > 0);
    }

    /** A plate that left no room for the words: white all over, black all over, or a night ground with a bright sky and white shirts. */
    static Bitmap worst(String kind) {
        Bitmap b = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888);
        if ("white".equals(kind) || "black".equals(kind)) {
            b.eraseColor("white".equals(kind) ? 0xFFFFFFFF : 0xFF000000);
            return b;
        }
        android.graphics.Canvas cv = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, 0, 1350, new int[]{0xFFCFE2F4, 0xFF7FA6CC, 0xFF1A2238, 0xFF0A0D16},
                new float[]{0f, 0.16f, 0.34f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 1080, 1350, p);
        p.setShader(null);
        // two figures in white shirts, shoulders to the foot
        for (float cx : new float[]{300f, 780f}) {
            p.setColor(0xFFC9A28A);
            cv.drawOval(cx - 95f, 330f, cx + 95f, 590f, p);
            p.setColor(0xFFF4F4F2);
            cv.drawRoundRect(cx - 250f, 600f, cx + 250f, 1500f, 120f, 120f, p);
            p.setColor(0xFFD8D8D4);
            cv.drawRect(cx - 6f, 640f, cx + 6f, 1350f, p);
        }
        return b;
    }

    /**
     * The ground a drawn plate's words get (MatchdayPoster.guard): each look over the plates that left no room, with the
     * ground and without it; then the household's own pictures as if the service had drawn them, which must come out
     * exactly as they are (they left the room: the measure the ground is set from).
     */
    @Test
    public void grounds() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        for (PosterTheme t : PosterLooks.ORDER) {
            for (String kind : new String[]{"white", "black", "kit"}) {
                for (boolean drawn : new boolean[]{true, false}) {
                    MatchdayPoster.Data d = football(pics);
                    d.theme = t;
                    PosterArt.Plate e = new PosterArt.Plate();
                    e.people = true;
                    e.drawn = drawn;
                    MatchdayPanels.people(d, worst(kind), e);
                    Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 540, 675, 675);
                    save(b, new File(out, "ground/" + PosterLooks.name(t) + "-" + kind + (drawn ? "-guarded" : "-plain") + ".png"));
                    b.recycle();
                    d.plate.recycle();
                }
            }
        }
        File own = new File(out.getParentFile(), "art-pack/posters");
        String[][] looks = {{"sofa", "EDITORIAL_CHESTERFIELD"}, {"five", "SPLIT_PANEL_CHIAROSCURO"}, {"glow", "MATCHDAY_GLOW_SPLIT"},
                {"grunge", "SPLIT_GRUNGE_PROFILE"}, {"faceoff", "MONOCHROME_FACEOFF"}, {"six", "DIAGONAL_SIX_SLICE"}};
        StringBuilder report = new StringBuilder();
        File[] files = own.listFiles((dir, n) -> n.endsWith(".webp"));
        for (File file : files == null ? new File[0] : files) {
            PosterTheme t = null;
            for (String[] l : looks) if (file.getName().startsWith(l[0] + "_")) t = PosterTheme.valueOf(l[1]);
            if (t == null) continue;
            Bitmap plate = BitmapFactory.decodeFile(file.getPath());
            if (plate == null) continue;
            Bitmap[] made = new Bitmap[2];
            for (int i = 0; i < 2; i++) {
                MatchdayPoster.Data d = football(pics);
                d.theme = t;
                PosterArt.Plate e = new PosterArt.Plate();
                e.people = true;
                e.drawn = i == 0;
                MatchdayPanels.people(d, plate, e);
                made[i] = MatchdayPoster.make(c, t, d, MatchdayPoster.FT, 2, 1, plate.getWidth() / 2, plate.getHeight() / 2, plate.getHeight() / 2);
            }
            int differ = 0;
            for (int y = 0; y < made[0].getHeight(); y++) {
                for (int x = 0; x < made[0].getWidth(); x++) if (made[0].getPixel(x, y) != made[1].getPixel(x, y)) differ++;
            }
            report.append(file.getName()).append(": ").append(differ).append(" pixels differ\n");
            if (differ > 0) save(made[0], new File(out, "ground/own-" + file.getName().replace(".webp", "") + "-as-drawn.png"));
            made[0].recycle();
            made[1].recycle();
            plate.recycle();
        }
        new File(out, "ground").mkdirs();
        Files.write(new File(out, "ground/own-plates.txt").toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
        assertTrue("the household's own pictures left the room: no ground on any of them\n" + report, !report.toString().matches("(?s).*: [1-9].*"));
    }

    /** One picture for each step of the fallback: each look when the ones before it in the order cannot be made. */
    @Test
    public void fallbackSteps() throws Exception {
        File out = out();
        assumeTrue(out != null);
        File pics = new File(out, "pics");
        Context c = RuntimeEnvironment.getApplication();
        MatchdayPoster.Data d = football(pics);
        List<PosterTheme> chain = PosterLooks.chain(PosterLooks.SOFA, ComingUp.FOOTBALL);
        for (int step = 0; step < chain.size(); step++) {
            final int blocked = step;
            PosterTheme t = PosterLooks.first(chain, look -> chain.indexOf(look) >= blocked && MatchdayPoster.enough(look, d));
            if (t == null) break;
            Bitmap b = MatchdayPoster.make(c, t, d, MatchdayPoster.PRE, -1, -1, 760, 1200, 1080);
            save(b, new File(out, String.format(java.util.Locale.ROOT, "fallback/%02d-%s.png", step + 1, PosterLooks.name(t))));
            b.recycle();
        }
        // the last step: Coming up's collage, with the two sides' match photos (a game the pics folder has match photos of
        // both sides for: Liverpool's and Manchester United's, with their crests and kits)
        ComingUpCollageArt.Inputs in = new ComingUpCollageArt.Inputs();
        MatchdayPoster.Pic hp = pic(pics, "cut-wirtz", false), ap = pic(pics, "cut-cunha", false);
        int[] worn = Worn.pick(null, 0xFFC8102E, 0xFFFFFFFF, 0xFFDA291C, 0xFF1D2C5B);
        if (hp != null && ap != null) {
            in.homePhoto = hp.photo;
            in.homeCx = hp.cx;
            in.homeCy = hp.cy;
            in.homeEd = hp.ed;
            in.awayPhoto = ap.photo;
            in.awayCx = ap.cx;
            in.awayCy = ap.cy;
            in.awayEd = ap.ed;
            in.homeCrest = img(pics, "LIV.png");
            in.awayCrest = d.away.crest;
            in.compLogo = d.compLogo;
            in.homeKit = worn[0];
            in.awayKit = worn[2];
            in.comp = d.comp;
            in.compSlug = d.compSlug;
            in.channel = d.channel;
            in.start = d.start;
            in.zone = d.zone;
            Bitmap b = ComingUpCollageArt.poster(c, in, 760, ComingUpCollageArt.PANEL);
            if (b != null) save(b, new File(out, String.format(java.util.Locale.ROOT, "fallback/%02d-collage.png", chain.size() + 1)));
        }
    }
}
