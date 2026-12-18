package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpCollage;
import com.gathin.broadcast.ComingUpCollageArt;
import com.gathin.broadcast.ComingUpCollageView;
import com.gathin.broadcast.PopUps;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Coming up's collage poster drawn by the real drawing code (ComingUpCollageArt, ComingUpCollageView.card): within the
 * picture at every pop-up place and never more than ComingUpCollage.MOST_SH of its height; with PREVIEW_OUT set, written
 * to look at, the poster alone and the pop-up at three places, before and after its reminder is set. A "pics" folder in
 * it may hold the players' match photos, the ground, the crests and the league's mark; without them it is drawn with
 * what there is. The game and the channel are made up.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class ComingUpCollagePreviewTest {
    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    private static final int BX = 56, BY = 40, BW = 236, BH = 114;
    static final ZoneId LONDON = ZoneId.of("Europe/London");

    static ComingUpCollageArt.Inputs inputs(boolean logo) {
        ComingUpCollageArt.Inputs in = new ComingUpCollageArt.Inputs();
        // the players as the mock-up had them: eyes as found in the photos (the tools' eyes.json)
        in.homePhoto = pic("wirtz-photo.jpg");
        in.homeCx = 451;
        in.homeCy = 351;
        in.homeEd = 107;
        in.awayPhoto = pic("maddison-photo.jpg");
        in.awayCx = 504;
        in.awayCy = 593;
        in.awayEd = 63;
        in.stadium = pic("anfield.jpg");
        in.homeCrest = pic("crest-364.png");
        in.awayCrest = pic("crest-367.png");
        Bitmap pl = pic("pl-white.png");
        if (pl != null) in.compLogo = Bitmap.createBitmap(pl, 108, 14, 285, 286);
        in.homeKit = 0xC8102E;
        in.awayKit = 0xFFFFFF;
        in.comp = "Premier League";
        in.channel = "Sky Sports Main Event";
        in.channelLogo = logo ? channelLogo() : null;
        in.start = ZonedDateTime.of(2026, 12, 19, 17, 30, 0, 0, LONDON).toInstant().toEpochMilli();
        in.zone = LONDON;
        // drawn the morning of the game, as the pop-up's label below says
        in.now = in.start - 6 * 3_600_000L;
        return in;
    }

    /** A made-up channel logo: white words on nothing, as a playlist's logo for dark grounds is. */
    static Bitmap channelLogo() {
        Bitmap b = Bitmap.createBitmap(300, 80, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(44);
        c.drawText("sky", 8, 52, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(30);
        c.drawText("SPORTS", 96, 52, p);
        p.setColor(0xFFE8202A);
        c.drawRect(8, 62, 290, 68, p);
        return b;
    }

    static ComingUp.Panel panel(long start) {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "football:1";
        p.home = "Liverpool";
        p.away = "Tottenham Hotspur";
        p.homeCode = "LIV";
        p.awayCode = "TOT";
        p.start = start;
        return p;
    }

    @Test public void thePopUpFitsThePictureAtEveryPlaceAndIsAtMostItsShare() throws Exception {
        String dir = System.getProperty("preview.out", "");
        File out = dir.isEmpty() ? null : new File(dir);
        if (out != null) out.mkdirs();
        for (int fh : new int[]{720, 1080, 2160}) {
            int[] s = ComingUpCollage.size(fh);
            assertTrue(s[5] <= ComingUpCollage.MOST_SH * fh);
            assertEquals(Math.round(s[1] * ComingUpCollage.W / ComingUpCollage.H), s[0]);
        }
        boolean logo = true;
        ComingUpCollageArt.Inputs in = inputs(logo);
        int pw = ComingUpCollageView.posterWidth(1080);
        Bitmap poster = ComingUpCollageArt.poster(app(), in, pw);
        assertNotNull(poster);
        long now = in.start - 6 * 3_600_000L;
        ComingUp.Panel p = panel(in.start);
        String[] label = ComingUpCollage.label(p, now, LONDON);
        assertEquals("COMING UP LATER TODAY", label[0]);
        for (boolean set : new boolean[]{false, true}) {
            Bitmap card = ComingUpCollageView.card(app(), poster, label, ComingUpCollage.bar(true, set, in.start, LONDON), set, true, 1080);
            assertTrue(card.getHeight() <= ComingUpCollage.MOST_SH * 1080 + 1);
            for (String place : new String[]{PopUps.BOTTOM_LEFT, PopUps.LOWER_THIRD, PopUps.TOP_RIGHT, PopUps.BOTTOM_RIGHT, PopUps.UNDER, PopUps.CORNER}) {
                int[] at = PopUps.at(place, 1920, 1080, BX, BY, BW, BH, card.getWidth(), card.getHeight());
                assertTrue(place, at[0] >= 0 && at[1] >= 0 && at[0] + card.getWidth() <= 1920 && at[1] + card.getHeight() <= 1080);
                if (out == null || set && !PopUps.BOTTOM_LEFT.equals(place)) continue;
                if (!set && !(PopUps.BOTTOM_LEFT.equals(place) || PopUps.LOWER_THIRD.equals(place) || PopUps.TOP_RIGHT.equals(place))) continue;
                Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(b);
                pitch(cv);
                cv.drawBitmap(card, at[0], at[1], null);
                save(b, new File(out, "popup-" + place.replace('_', '-') + (set ? "-reminder-set" : "") + ".png"));
            }
        }
        if (out != null) {
            // the poster alone, big, as drawn for a 4K picture
            Bitmap big = ComingUpCollageArt.poster(app(), inputs(true), 1080);
            save(big, new File(out, "poster-1080.png"));
            Bitmap named = ComingUpCollageArt.poster(app(), inputs(false), 1080);
            save(named, new File(out, "poster-1080-channel-name.png"));
            // the phone: tap words
            Bitmap card = ComingUpCollageView.card(app(), poster, ComingUpCollage.label(p, in.start - 26 * 3_600_000L, LONDON),
                    ComingUpCollage.bar(false, false, in.start, LONDON), false, false, 1080);
            save(card, new File(out, "phone-card.png"));
        }
    }

    /** The sky in each competition's colour (the same game and players, only its competition changed). */
    @Test public void theSkyInEachCompetitionsColour() throws Exception {
        String[][] comps = {{"eng.1", "Premier League"}, {"uefa.champions", "Champions League"}, {"esp.1", "LaLiga"},
                {"ita.1", "Serie A"}, {"ger.1", "Bundesliga"}, {"eng.fa", "FA Cup"}, {"eng.league_cup", "Carabao Cup"},
                {"uefa.europa", "Europa League"}};
        // the free sky up at the top right: blue for the Premier League, red for LaLiga
        int[] tint = new int[2];
        for (int i = 0; i < 2; i++) {
            ComingUpCollageArt.Inputs in = inputs(false);
            in.compLogo = null;
            in.compSlug = comps[i == 0 ? 0 : 2][0];
            in.comp = comps[i == 0 ? 0 : 2][1];
            Bitmap b = ComingUpCollageArt.poster(app(), in, 216);
            tint[i] = b.getPixel(Math.round(b.getWidth() * 0.9f), Math.round(b.getHeight() * 0.04f));
        }
        assertTrue(Integer.toHexString(tint[0]), (tint[0] & 0xFF) > ((tint[0] >> 16) & 0xFF));
        assertTrue(Integer.toHexString(tint[1]), ((tint[1] >> 16) & 0xFF) > (tint[1] & 0xFF));
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir);
        for (String[] comp : comps) {
            ComingUpCollageArt.Inputs in = inputs(true);
            in.compLogo = null;
            in.compSlug = comp[0];
            in.comp = comp[1];
            save(ComingUpCollageArt.poster(app(), in, 540), new File(out, "sky-" + comp[0].replace('.', '-') + ".png"));
        }
    }

    @Test public void thePanelsInTheCollageLook() throws Exception {
        String dir = System.getProperty("preview.out", "");
        float k = 1080f / 1080f * ComingUp.POP_SCALE;
        int[] size = com.gathin.broadcast.ComingUpCollages.size(k);
        ComingUpCollageArt.Inputs in = inputs(true);
        Bitmap art = ComingUpCollageArt.poster(app(), in, size[0], ComingUpCollageArt.PANEL);
        assertNotNull(art);
        assertEquals(size[1], art.getHeight(), 1f);
        com.gathin.broadcast.ComingUpPoster poster = new com.gathin.broadcast.ComingUpPoster(app(), LONDON);
        ComingUp.Panel p = panel(in.start);
        p.sport = ComingUp.FOOTBALL;
        p.comp = in.comp;
        Bitmap a = poster.collagePanel(art, p, k, true, false, true, true);
        Bitmap b = poster.collagePanel(art, p, k, false, true, true, true);
        assertEquals(Math.round((com.gathin.broadcast.ComingUpArt.W + 2 * com.gathin.broadcast.ComingUpArt.RING) * k), a.getWidth());
        if (dir.isEmpty()) return;
        File out = new File(dir);
        // the TV's corner as Coming up has it before and after a match (ComingUp.corner): two panels, the first focused
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(screen);
        pitch(cv);
        float[] box = ComingUp.corner(1920, 1080, 2, com.gathin.broadcast.ComingUpArt.W, com.gathin.broadcast.ComingUpArt.H,
                com.gathin.broadcast.ComingUpArt.RING);
        float ring = com.gathin.broadcast.ComingUpArt.RING * k;
        cv.drawBitmap(a, box[0] - ring, box[1] - ring, null);
        cv.drawBitmap(b, box[0] - ring + a.getWidth() + (ComingUp.GAP) * k, box[1] - ring, null);
        save(screen, new File(out, "panels-tv-corner.png"));
        // big, to look at closely
        Bitmap big = ComingUpCollageArt.poster(app(), in, 760, ComingUpCollageArt.PANEL);
        save(poster.collageCard(big, p, 2f, false), new File(out, "panel-card-big.png"));
    }

    static Bitmap pic(String name) {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return null;
        Bitmap b = BitmapFactory.decodeFile(new File(new File(dir, "pics"), name).getPath());
        return b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
    }

    static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** A pitch and the scoreboard at the top left, as the mock-ups had them. */
    static void pitch(Canvas cv) {
        cv.drawColor(0xFF24452C);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF284B30);
        for (int x = 0; x < 1920; x += 320) cv.drawRect(x, 0, x + 160, 1080, p);
        p.setColor(0x30FFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        cv.drawLine(150, 230, 1770, 230, p);
        cv.drawLine(0, 900, 1920, 900, p);
        cv.drawCircle(960, 900, 150, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1E4FD8);
        cv.drawRoundRect(new android.graphics.RectF(BX, BY, BX + BW, BY + BH), 8, 8, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(30);
        cv.drawText("MCI  2 - 1  CHE", BX + 20, BY + 66, p);
    }
}
