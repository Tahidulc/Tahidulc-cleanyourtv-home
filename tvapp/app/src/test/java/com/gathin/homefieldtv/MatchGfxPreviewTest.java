package com.gathin.homefieldtv;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.MatchGfx;
import com.gathin.broadcast.PopUps;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The football graphics (MatchGfx) drawn by the real drawing code (BroadcastPop.render and draw, MatchGfxArt), each
 * within the picture and of a sensible size at every pop-up place; with PREVIEW_OUT set, each written whole at two of the
 * family's places (bottom left and the lower third's middle) to look at. A "pics" folder in it may hold the players'
 * photos and the crests (Bukayo_Saka.png, ARS.png...); without them the crests' discs and plain figures stand in, as
 * they do in the apps. Clubs and players as the mock-ups had them; every figure made up.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class MatchGfxPreviewTest {
    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    private static final String[] PLACES = {PopUps.BOTTOM_LEFT, PopUps.LOWER_THIRD};
    /** The scoreboard's place in the previews: top left, as the mock-ups had it. */
    private static final int BX = 56, BY = 40, BW = 330, BH = 92;

    @Test public void everyGraphicFitsThePictureAtEveryPlace() throws Exception {
        String dir = System.getProperty("preview.out", "");
        File out = dir.isEmpty() ? null : new File(dir);
        if (out != null) out.mkdirs();
        List<BroadcastPop.Spec> all = specs();
        for (BroadcastPop.Spec s : all) {
            BroadcastPop.Frames f = BroadcastPop.render(app(), s, 1920, 1080, 1f);
            assertTrue(MatchGfx.word(s.gfx.kind), f.usable());
            assertTrue(MatchGfx.word(s.gfx.kind) + " width " + f.width, f.width > 300 && f.width <= 1920 * 0.9f + 60);
            assertTrue(MatchGfx.word(s.gfx.kind) + " height " + f.height, f.height > 80 && f.height < 1080 * 0.6f);
            String[] places = {PopUps.BOTTOM_LEFT, PopUps.BOTTOM_RIGHT, PopUps.TOP_RIGHT, PopUps.LOWER_THIRD, PopUps.UNDER, PopUps.CORNER};
            for (String place : places) {
                int[] at = PopUps.at(place, 1920, 1080, BX, BY, BW, BH, f.width, f.height);
                assertTrue(place, at[0] >= 0 && at[1] >= 0 && at[0] + f.width <= 1920 && at[1] + f.height <= 1080);
            }
            if (out == null) {
                f.recycle();
                continue;
            }
            for (String place : PLACES) {
                Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(b);
                pitch(cv);
                board(cv);
                int[] at = PopUps.at(place, 1920, 1080, BX, BY, BW, BH, f.width, f.height);
                cv.save();
                cv.translate(at[0], at[1]);
                BroadcastPop.draw(cv, f, 1f);
                cv.restore();
                save(b, new File(out, String.format(java.util.Locale.ROOT, "%02d-%s-%s.png", s.gfx.kind,
                        MatchGfx.word(s.gfx.kind).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+", "-"), place.replace('_', '-'))));
            }
            f.recycle();
        }
    }

    /** One of each, as the apps would make them (BoardGraphics), with made-up figures. */
    static List<BroadcastPop.Spec> specs() {
        List<BroadcastPop.Spec> out = new ArrayList<>();
        Bitmap ars = pic("ARS.png"), mun = pic("MUN.png"), mci = pic("MCI.png"), liv = pic("LIV.png");
        String slug = "eng.1", comp = "Premier League";

        // 1 the formations board
        MatchGfx.Card c = base(MatchGfx.FORMATIONS, "Starting line-ups", "Emirates Stadium", ars, mun);
        c.shapeA = "4-3-3";
        c.shapeB = "3-4-2-1";
        c.linesA.addAll(lines(true, new String[][]{{"Raya:1:David_Raya"}, {"Timber:12:Jurrien_Timber", "Saliba:2:William_Saliba", "Gabriel:6:Gabriel_Magalhaes", "Calafiori:33:Riccardo_Calafiori"},
                {"Ødegaard:8:Martin_Odegaard", "Zubimendi:36:", "Rice:41:Declan_Rice"}, {"Saka:7:Bukayo_Saka", "Gyökeres:14:", "Martinelli:11:"}}));
        c.linesB.addAll(lines(false, new String[][]{{"Lammens:31:Senne_Lammens"}, {"Yoro:15:", "De Ligt:4:", "Martínez:6:Lisandro_Martinez"},
                {"Amad:16:", "Fernandes:8:Bruno_Fernandes", "Mainoo:37:Kobbie_Mainoo", "Dorgu:13:Patrick_Dorgu"}, {"Mbeumo:19:Bryan_Mbeumo", "Cunha:10:Matheus_Cunha"}, {"Šeško:30:Benjamin_Sesko"}}));
        out.add(MatchGfx.spec(c, slug, comp));

        // 2 the officials (the referee from the summary; no season figures there, so no band)
        c = base(MatchGfx.OFFICIALS, "Match officials", "", ars, mun);
        c.title = "Michael Oliver";
        c.leftTab = MatchGfx.TAB_PHOTO;
        c.leftGround = 0xFF1B1D22;
        out.add(MatchGfx.spec(c, slug, comp));

        // 3 the tunnel
        c = base(MatchGfx.TUNNEL, "Live", "Emirates Stadium", ars, mun);
        c.title = "TEAMS ARE IN THE TUNNEL";
        c.big = MatchGfx.countdown(4 * 60_000L + 32_000L);
        c.leftTab = MatchGfx.TAB_COMP;
        c.leftPic = pic("PL-mark.png");
        c.kitA = 0xFFDB0007;
        c.kitA2 = 0xFFFFFFFF;
        c.kitB = 0xFFF4F1EA;
        c.kitB2 = 0xFF1C1C1C;
        out.add(MatchGfx.spec(c, slug, comp));

        // 4 milestone watch
        c = base(MatchGfx.WATCH, "Milestone watch", "", ars, mun);
        c.title = "ON THE BRINK TODAY";
        c.sub = "Arsenal v Man Utd";
        c.people.add(who("Bukayo Saka", "7", true, "Bukayo_Saka"));
        c.rows.add(new String[]{"1 GOAL AWAY", "9 Premier League goals this season, 15 games", "9", "NEXT: 10", ""});
        c.people.add(who("Bryan Mbeumo", "19", false, "Bryan_Mbeumo"));
        c.rows.add(new String[]{"1 GOAL AWAY", "14 Premier League goals this season, 15 games", "14", "NEXT: 15", ""});
        out.add(MatchGfx.spec(c, slug, comp));

        // 5 the penalty card
        c = base(MatchGfx.PENALTY, "Penalty", "Man Utd", mun, ars);
        c.people.add(who("Fernandes", "8", false, "Bruno_Fernandes"));
        c.people.add(who("Raya", "1", true, "David_Raya"));
        c.sub = "Scored 4 of 5 this season";
        c.note = "Saved 1 of 6 this season";
        c.minute = "71'";
        c.accent = 0xFFDA291C;
        out.add(MatchGfx.spec(c, slug, comp));

        // 6 a milestone
        c = base(MatchGfx.MILESTONE, "Milestone", "Arsenal", ars, mun);
        c.title = "10TH PREMIER LEAGUE GOAL THIS SEASON";
        c.sub = "Bukayo Saka  ·  23 mins";
        c.big = "10";
        c.leftTab = MatchGfx.TAB_PHOTO;
        c.leftPic = pic("Bukayo_Saka.png");
        c.leftGround = 0xFFDB0007;
        out.add(MatchGfx.spec(c, slug, comp));

        // 7 the Golden Boot race
        c = base(MatchGfx.BOOT, "Golden Boot race", "Premier League", mun, ars);
        c.title = "Šeško";
        c.sub = "Man Utd  ·  41 mins";
        c.big = "15";
        c.leftTab = MatchGfx.TAB_PHOTO;
        c.leftPic = pic("Benjamin_Sesko.png");
        c.leftGround = 0xFFDA291C;
        c.kitA = 0xFFDA291C;
        c.rows.add(new String[]{"1", "Haaland", "Man City", "18"});
        c.people.add(who("Haaland", "", false, "Erling_Haaland"));
        c.rows.add(new String[]{"2", "Šeško", "Man Utd", "15"});
        MatchGfx.Who s = who("Šeško", "", false, "Benjamin_Sesko");
        s.hi = true;
        c.people.add(s);
        c.rows.add(new String[]{"3", "Saka", "Arsenal", "11"});
        c.people.add(who("Saka", "", true, "Bukayo_Saka"));
        c.note = "Haaland 18, 3 clear";
        out.add(MatchGfx.spec(c, slug, comp));

        // 8 a run at risk
        c = base(MatchGfx.STREAK, "Streaks", "Arsenal", ars, mun);
        String[] st = MatchGfx.streak(results("WWDWWWDWW", new int[]{0, 0, 0, 0, 1, 0, 1, 0, 0}), true, true, "Raya");
        c.title = st[0];
        for (char ch : st[1].toCharArray()) c.form.add(String.valueOf(ch));
        c.sub = "Premier League, last " + st[1].length();
        c.band = st[2];
        c.bandLine = st[3];
        c.pill = st[4];
        c.pillRed = "1".equals(st[5]);
        c.people.add(who("Raya", "1", true, "David_Raya"));
        c.leftTab = MatchGfx.TAB_CREST;
        out.add(MatchGfx.spec(c, slug, comp));

        // 9 what they need
        c = base(MatchGfx.NEED, "Live table", "82 mins", ars, mun);
        c.title = "Arsenal need one goal to go top";
        c.sub = "Arsenal 1-1 Man Utd  ·  as it stands";
        c.note = "IF ARSENAL SCORE";
        c.rows.add(new String[]{"1", "Man City", "17", "+21", "38", "2nd", "", ""});
        c.rows.add(new String[]{"2", "Arsenal", "17", "+18", "37", "1st", "1", "1"});
        c.rows.add(new String[]{"3", "Liverpool", "17", "+12", "34", "3rd", "", ""});
        c.rows.add(null);
        c.rows.add(new String[]{"6", "Man Utd", "17", "+5", "28", "6th", "", "1"});
        out.add(MatchGfx.spec(c, slug, comp));

        // 10 a change of shape
        c = base(MatchGfx.SHAPE, "Shape change", "Arsenal", ars, mun);
        c.title = "Arsenal switch to 4-4-2";
        c.sub = "Merino on for Martinelli  ·  68 mins";
        c.shapeA = "4-3-3";
        c.shapeA2 = "4-4-2";
        c.linesA.addAll(lines(true, new String[][]{{"Raya:1:David_Raya"}, {"Timber:12:Jurrien_Timber", "Saliba:2:William_Saliba", "Gabriel:6:Gabriel_Magalhaes", "Calafiori:33:Riccardo_Calafiori"},
                {"Ødegaard:8:Martin_Odegaard", "Zubimendi:36:", "Rice:41:Declan_Rice"}, {"Saka:7:Bukayo_Saka", "Gyökeres:14:", "Martinelli:11:"}}));
        c.linesA2.addAll(lines(true, new String[][]{{"Raya:1:David_Raya"}, {"Timber:12:Jurrien_Timber", "Saliba:2:William_Saliba", "Gabriel:6:Gabriel_Magalhaes", "Calafiori:33:Riccardo_Calafiori"},
                {"Saka:7:Bukayo_Saka", "Ødegaard:8:Martin_Odegaard", "Zubimendi:36:", "Rice:41:Declan_Rice"}, {"Gyökeres:14:", "Merino:23:Mikel_Merino"}}));
        c.linesA2.get(3).get(1).hi = true;
        out.add(MatchGfx.spec(c, slug, comp));

        // 11 an injury: replaced
        c = base(MatchGfx.INJURY, "Injury update", "Arsenal", ars, mun);
        c.title = "Jurriën Timber";
        c.sub = "Can't continue  ·  replaced by Ben White";
        c.state = 2;
        c.people.add(who("Ben White", "4", true, ""));
        c.leftTab = MatchGfx.TAB_PHOTO;
        c.leftPic = pic("Jurrien_Timber.png");
        c.leftGround = 0xFFDB0007;
        out.add(MatchGfx.spec(c, slug, comp));

        // 12 expected goals at half time
        c = base(MatchGfx.XG, "Half time", "Expected goals", ars, mun);
        c.title = "Expected goals (xG)";
        c.sub = "First half  ·  Arsenal 1-1 Man Utd";
        float[][] a = {{6, .05f, 0}, {11, .12f, 0}, {18, .08f, 0}, {23, .38f, 1}, {29, .04f, 0}, {33, .21f, 0}, {38, .09f, 0}, {44, .27f, 0}};
        float[][] b = {{9, .03f, 0}, {27, .11f, 0}, {35, .06f, 0}, {41, .42f, 1}, {46, .05f, 0}};
        c.shotsA.addAll(Arrays.asList(a));
        c.shotsB.addAll(Arrays.asList(b));
        c.lastMinute = 47;
        c.people.add(who("Saka", "", true, "Bukayo_Saka"));
        c.people.add(who("Šeško", "", false, "Benjamin_Sesko"));
        out.add(MatchGfx.spec(c, slug, comp));

        // 13 average positions (no feed gives them yet: drawn from made-up places)
        c = base(MatchGfx.POSITIONS, "Half time", "Average positions", ars, mun);
        c.title = "Average positions";
        Object[][] pos = {{"Raya", "1", .06f, .5f, true, "David_Raya"}, {"Calafiori", "33", .36f, .16f, true, "Riccardo_Calafiori"}, {"Gabriel", "6", .27f, .38f, true, "Gabriel_Magalhaes"},
                {"Saliba", "2", .28f, .62f, true, "William_Saliba"}, {"Timber", "12", .37f, .85f, true, "Jurrien_Timber"}, {"Rice", "41", .46f, .34f, true, "Declan_Rice"},
                {"Zubimendi", "36", .44f, .55f, true, ""}, {"Ødegaard", "8", .57f, .66f, true, "Martin_Odegaard"}, {"Martinelli", "11", .61f, .14f, true, ""},
                {"Gyökeres", "14", .70f, .46f, true, ""}, {"Saka", "7", .62f, .87f, true, "Bukayo_Saka"},
                {"Lammens", "31", .95f, .5f, false, "Senne_Lammens"}, {"Yoro", "15", .81f, .30f, false, ""}, {"De Ligt", "4", .83f, .52f, false, ""},
                {"Martínez", "6", .80f, .73f, false, "Lisandro_Martinez"}, {"Amad", "16", .73f, .12f, false, ""}, {"Fernandes", "8", .61f, .40f, false, "Bruno_Fernandes"},
                {"Mainoo", "37", .66f, .62f, false, "Kobbie_Mainoo"}, {"Dorgu", "13", .75f, .88f, false, "Patrick_Dorgu"}, {"Mbeumo", "19", .52f, .22f, false, "Bryan_Mbeumo"},
                {"Cunha", "10", .49f, .78f, false, "Matheus_Cunha"}, {"Šeško", "30", .36f, .5f, false, "Benjamin_Sesko"}};
        for (Object[] p : pos) {
            MatchGfx.Who w = who((String) p[0], (String) p[1], (Boolean) p[4], (String) p[5]);
            w.x = (Float) p[2];
            w.y = (Float) p[3];
            c.people.add(w);
        }
        out.add(MatchGfx.spec(c, slug, comp));

        // 14 a shoot-out in a cup tie, in its colours
        c = base(MatchGfx.SHOOTOUT, "Penalty shoot-out", "Quarter-final", ars, mun);
        c.codeA = "ARS";
        c.codeB = "MUN";
        c.kicksA.addAll(Arrays.asList(1, 1, 0, 1, 1));
        c.kicksB.addAll(Arrays.asList(1, 1, 1, 0));
        c.next = 2;
        c.rightTab = MatchGfx.TAB_PHOTO;
        c.rightPic = pic("Bruno_Fernandes.png");
        c.kitB = 0xFFDA291C;
        c.rightCaption = MatchGfx.mustScore(c.kicksA, c.kicksB) == 2 ? "MUST SCORE" : "";
        out.add(MatchGfx.spec(c, "eng.league_cup", "Carabao Cup"));
        return out;
    }

    private static MatchGfx.Card base(int kind, String label, String extra, Bitmap a, Bitmap b) {
        MatchGfx.Card c = new MatchGfx.Card();
        c.kind = kind;
        c.label = label;
        c.extra = extra;
        c.nameA = "Arsenal";
        c.nameB = "Man Utd";
        c.crestA = a;
        c.crestB = b;
        c.kitA = 0xFFDB0007;
        c.kitB = 0xFFDA291C;
        return c;
    }

    private static List<List<MatchGfx.Who>> lines(boolean home, String[][] spec) {
        List<List<MatchGfx.Who>> out = new ArrayList<>();
        for (String[] line : spec) {
            List<MatchGfx.Who> l = new ArrayList<>();
            for (String p : line) {
                String[] f = p.split(":", -1);
                l.add(who(f[0], f[1], home, f[2]));
            }
            out.add(l);
        }
        return out;
    }

    private static MatchGfx.Who who(String name, String number, boolean home, String photo) {
        MatchGfx.Who w = new MatchGfx.Who(name, number, home);
        w.pic = photo == null || photo.isEmpty() ? null : pic(photo + ".png");
        return w;
    }

    private static List<MatchGfx.Result> results(String form, int[] against) {
        List<MatchGfx.Result> out = new ArrayList<>();
        for (int i = 0; i < form.length(); i++) {
            char r = form.charAt(i);
            int ga = against[i];
            out.add(new MatchGfx.Result(r == 'W' ? ga + 1 : r == 'D' ? ga : 0, r == 'L' ? 1 : ga));
        }
        return out;
    }

    private static Bitmap pic(String name) {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return null;
        return BitmapFactory.decodeFile(new File(new File(dir, "pics"), name).getPath());
    }

    private static void pitch(Canvas cv) {
        cv.drawColor(0xFF24452C);
        Paint p = new Paint();
        p.setColor(0xFF284B30);
        for (int x = 0; x < 1920; x += 320) cv.drawRect(x, 0, x + 160, 1080, p);
        p.setColor(0x30FFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        cv.drawLine(0, 760, 1920, 760, p);
        cv.drawCircle(960, 1000, 150, p);
    }

    private static void board(Canvas cv) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF1E4FD8);
        cv.drawRoundRect(new RectF(BX, BY, BX + BW, BY + BH), 8, 8, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(30);
        cv.drawText("ARS  1 - 1  MUN", BX + 24, BY + 58, p);
    }

    private static void save(Bitmap b, File to) throws Exception {
        try (FileOutputStream o = new FileOutputStream(to)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
