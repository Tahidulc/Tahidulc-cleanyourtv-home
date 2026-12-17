package com.gathin.homefieldtv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;

import com.gathin.broadcast.BroadcastPop;
import com.gathin.broadcast.LineupsBar;
import com.gathin.broadcast.LowerThird;
import com.gathin.broadcast.MatchCard;
import com.gathin.broadcast.PopUps;
import com.gathin.broadcast.TilesBoard;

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
 * The broadcast pop-ups and the match card on Homefield TV: half time and full time said once (the card, then its stats,
 * never the board's own HALF TIME or FULL TIME as well), the pop-ups' look and the card's switch in the menu and synced,
 * the line-ups keeping their own bar. With PREVIEW_OUT set, every kind drawn by the real drawing code (all in, and part
 * way through its motion) and the card's steps, to look at; a "pics" folder in it may hold home.png, away.png,
 * logo.png and photo.png for them. Made-up clubs and players.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class BroadcastPopUpsTest {
    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @Test public void halfTimeIsTheCardThenItsStatsNotTheBoardsAlert() {
        // the board's own moment at half time (pop-ups on or off): its HALF TIME alert
        String[] out = BoardLayer.momentOut("h1", "ht", com.gathin.broadcast.Moments.moment("h1", "ht"), true);
        assertEquals("HALF TIME", out[1]);
        String card = MatchCard.at("h1", "ht");
        assertEquals(MatchCard.HT, card);
        String[] left = MatchCard.replace(out, card);
        assertNull(left[1]);
        assertFalse(MatchCard.says(card, left[1]));
        // the card's stats carry the score instead
        assertEquals("Half time  ·  1-0", MatchCard.header(card, 1, 0));
    }

    @Test public void fullTimeIsTheCardThenItsStatsNotTheBoardsPopUpOrAlert() {
        for (boolean popups : new boolean[]{true, false}) {
            String kind = com.gathin.broadcast.Moments.moment("h2", "ft");
            String[] out = BoardLayer.momentOut("h2", "ft", kind, popups);
            assertTrue(out[0] != null || "FULL TIME".equals(out[1]));
            String[] left = MatchCard.replace(out, MatchCard.at("h2", "ft"));
            assertArrayEquals(new String[]{null, null}, left);
        }
        // the card switched off: as before
        assertEquals("HALF TIME", MatchCard.replace(BoardLayer.momentOut("h1", "ht", null, false), null)[1]);
    }

    @Test public void theMenuHasTheLookAndTheCard() {
        BoardMenu.MenuState m = new BoardMenu.MenuState();
        assertTrue(m.matchCard);
        assertEquals("Broadcast", m.notifyLook);
        assertTrue(String.join("\n", BoardMenu.menuLines(m)).contains("Match card"));
        assertTrue(String.join("\n", BoardMenu.menuLines(m)).contains("Pop-up look"));
    }

    @Test public void theirSettingsAreOnByDefault() {
        Context c = app();
        assertTrue(BoardPrefs.matchCardOn(c));
        assertEquals(PopUps.LOOK_BROADCAST, BoardPrefs.notifyLook(c));
        BoardPrefs.setNotifyLook(c, PopUps.LOOK_BOARD);
        BoardPrefs.setMatchCardOn(c, false);
        assertEquals(PopUps.LOOK_BOARD, BoardPrefs.notifyLook(c));
        assertFalse(BoardPrefs.matchCardOn(c));
    }

    /**
     * The pop-up sound: Mixed unless another is chosen (a stats page Rush, a card the swish), in the Sound page beside the
     * swishes; each "for all" overrides the kind.
     */
    @Test public void thePopUpSoundIsMixedUnlessOneIsChosenForAll() {
        Context c = app();
        assertEquals(com.gathin.broadcast.Sfx.POP_MIXED, BoardPrefs.popSound(c));
        assertEquals(com.gathin.broadcast.Sfx.RUSH_IN, BoardPrefs.popSfx(c, true, true));
        assertEquals(com.gathin.broadcast.Sfx.RUSH_OUT, BoardPrefs.popSfx(c, true, false));
        assertEquals(com.gathin.broadcast.Sfx.SWISH, BoardPrefs.popSfx(c, false, true));
        assertEquals(com.gathin.broadcast.Sfx.SWISH, BoardPrefs.popSfx(c, false, false));
        assertEquals("Mixed", new BoardMenu.MenuState().popSound);
        assertEquals("Sound", BoardMenu.where(BoardMenu.M_POP_SOUND));
        assertEquals(BoardMenu.CHOICE, BoardMenu.kind(BoardMenu.M_POP_SOUND));
        BoardPrefs.setPopSound(c, com.gathin.broadcast.Sfx.POP_WHOOSH);
        assertEquals(com.gathin.broadcast.Sfx.SWISH, BoardPrefs.popSfx(c, true, true));
        assertEquals(com.gathin.broadcast.Sfx.SWISH, BoardPrefs.popSfx(c, true, false));
        BoardPrefs.setPopSound(c, com.gathin.broadcast.Sfx.POP_RUSH);
        assertEquals(com.gathin.broadcast.Sfx.RUSH_IN, BoardPrefs.popSfx(c, false, true));
        BoardPrefs.setPopSound(c, com.gathin.broadcast.Sfx.POP_MATCHDAY);
        assertEquals(com.gathin.broadcast.Sfx.MATCHDAY_IN, BoardPrefs.popSfx(c, false, true));
        assertEquals(com.gathin.broadcast.Sfx.MATCHDAY_OUT, BoardPrefs.popSfx(c, true, false));
        BoardPrefs.setPopSound(c, null);
        assertEquals(com.gathin.broadcast.Sfx.POP_MIXED, BoardPrefs.popSound(c));
    }

    /**
     * A detailed pop-out (the stats) is heard with Rush once as it comes out; each turn of its pages has the quick swish,
     * so the long sound isn't played again at every page (Mixed). With one sound for all, its turns have that sound.
     */
    @Test public void aDetailedPopOutsPagesTurnWithTheQuickSwish() {
        Context c = app();
        BoardPrefs.setPopSound(c, null);
        BoardStats v = new BoardStats(c);
        assertTrue(v.detailed());
        v.swish(true);
        assertEquals(com.gathin.broadcast.Sfx.RUSH_IN, v.swishSound);
        v.pageSwish();
        assertEquals(com.gathin.broadcast.Sfx.SWISH, v.swishSound);
        BoardPrefs.setPopSound(c, com.gathin.broadcast.Sfx.POP_MATCHDAY);
        v.pageSwish();
        assertEquals(com.gathin.broadcast.Sfx.MATCHDAY_IN, v.swishSound);
        BoardPrefs.setPopSound(c, null);
    }

    @Test public void theLineupsKeepTheirBarAndPanelsAlwaysPopUp() {
        BoardDrop.Drop lineups = new BoardDrop.Drop();
        lineups.lineups = true;
        assertFalse(BoardDrop.broadcastable(lineups));
        BoardDrop.Drop goal = new BoardDrop.Drop();
        goal.chip = "GOAL";
        assertTrue(BoardDrop.broadcastable(goal));
        BoardDrop.Drop panel = new BoardDrop.Drop();
        panel.panel = BroadcastPop.panel("Match stats", "", null, null, null, "eng.1", "");
        assertTrue(BoardDrop.broadcastable(panel));
    }

    /** Every kind the pop-ups say, read into the nearest of the mock-ups' shapes, drawn ready and then only moved. */
    @Test public void everyKindIsDrawnReadyThenOnlyMoved() {
        Context c = app();
        LowerThird.Match m = new LowerThird.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.home = 1;
        m.away = 0;
        LowerThird.Alert goal = alert("GOAL", "Jordan Smith 23'", null);
        LowerThird.Alert yellow = alert("YELLOW CARD", "Jordan Smith 34'", null);
        LowerThird.Alert sub = alert("SUBSTITUTION", "63'", null);
        sub.on = new String[]{"Theo Reyes"};
        sub.off = new String[]{"Ari Long"};
        LowerThird.Alert var = alert("VAR", "Penalty overturned", null);
        var.pages = new String[][]{{"No penalty", "Penalty overturned"}, {"Why", "Contact outside the area"}};
        LowerThird.Alert ht = alert("HALF TIME", "Whitebrook 1–0 Riverside", null);
        LowerThird.Alert other = alert("WEATHER", "Light rain at the ground", null);
        int[] want = {BroadcastPop.GOAL, BroadcastPop.CARD, BroadcastPop.SUBS, -1, -1, -1};
        LowerThird.Alert[] all = {goal, yellow, sub, var, ht, other};
        Bitmap b = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        for (int i = 0; i < all.length; i++) {
            BroadcastPop.Spec s = BroadcastPop.of(LowerThird.note(all[i], m));
            if (want[i] >= 0) assertEquals(all[i].chip, want[i], s.type);
            assertFalse(all[i].chip, s.title.isEmpty() && s.centre.isEmpty() && s.rows.isEmpty());
            BroadcastPop.Frames f = BroadcastPop.render(c, s, 1920, 1080, 1f);
            assertTrue(all[i].chip, f.usable());
            // about the current pop-ups' size at 1080p: a lower third some 600 px across
            assertTrue(all[i].chip + " " + f.width, f.width > 350 && f.width < 1100);
            for (float t = 0f; t <= 1f; t += 0.05f) BroadcastPop.draw(cv, f, t);
            f.recycle();
            assertFalse(f.usable());
        }
        BroadcastPop.Frames p = BroadcastPop.render(c, BroadcastPop.areas("Who's on top", "", new int[]{40, 35, 25}, null, null, "", ""), 1920, 1080, 1f);
        assertTrue(p.usable() && p.height > 150);
        p.recycle();
        MatchCard.Card card = new MatchCard.Card();
        card.home = "Whitebrook";
        card.away = "Riverside";
        card.slug = "eng.1";
        MatchCard.Frames f = MatchCard.render(c, card, 1920, 1080);
        assertTrue(f.usable());
        Bitmap full = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas fc = new Canvas(full);
        for (long ms = 0; ms <= MatchCard.TOTAL_MS; ms += 100) MatchCard.draw(fc, f, ms, 1920, 1080);
        f.recycle();
        full.recycle();
        b.recycle();
    }

    /**
     * A substitution: one change the split bar (first name over surname, his number kept for the faint one behind), two
     * or more at once the stacked one, a row each, drawn ready with or without photos (the crest then, never a hole).
     */
    @Test public void aSubstitutionIsSplitAndADoubleIsStacked() {
        Context c = app();
        LowerThird.Match m = new LowerThird.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.homeCrest = pic("", 0xFFDB0007, "W");
        LowerThird.Alert sub = alert("SUBSTITUTION", "63'", null);
        sub.on = new String[]{"Theo Reyes"};
        sub.off = new String[]{"Ari Long"};
        sub.onFaces = new Bitmap[]{cutOutFigure(0xFFDB0007)};
        sub.subsMinute = "63";
        BroadcastPop.Spec s = BroadcastPop.of(LowerThird.note(sub, m));
        assertEquals(BroadcastPop.SUBS, s.type);
        assertEquals(1, s.changes.size());
        BroadcastPop.Change ch = s.changes.get(0);
        assertEquals("Ari", ch.offFirst);
        assertEquals("Long", ch.offLast);
        assertEquals("9", ch.offNumber);
        assertEquals("Reyes", ch.onLast);
        assertEquals("8", ch.onNumber);
        assertEquals("Whitebrook", s.club);
        assertEquals("63'", s.minute);
        assertTrue(BroadcastPop.cutOut(ch.onPic));
        BroadcastPop.Frames one = BroadcastPop.render(c, s, 1920, 1080, 1f);
        assertTrue(one.usable() && one.width < 1100);
        // a double: a row each, taller, held a second longer
        sub.on = new String[]{"Theo Reyes", "Dev Okafor"};
        sub.off = new String[]{"Ari Long", "Kai Morrow"};
        sub.onFaces = null;
        BroadcastPop.Spec two = BroadcastPop.of(LowerThird.note(sub, m));
        assertEquals(2, two.changes.size());
        assertEquals("Okafor", two.changes.get(1).onLast);
        assertEquals(BroadcastPop.HOLD_MS + 1000L, two.hold);
        BroadcastPop.note(two, "4 of 5 subs used");
        BroadcastPop.Frames f2 = BroadcastPop.render(c, two, 1920, 1080, 1f);
        assertTrue(f2.usable() && f2.height > one.height);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        for (float t = 0f; t <= 1f; t += 0.05f) {
            BroadcastPop.draw(cv, one, t);
            BroadcastPop.draw(cv, f2, t);
        }
        one.recycle();
        f2.recycle();
        b.recycle();
        // one name only: said as his surname
        sub.on = new String[]{"Pedrinho"};
        sub.off = new String[]{"Ari Long"};
        BroadcastPop.Change solo = BroadcastPop.of(LowerThird.note(sub, m)).changes.get(0);
        assertEquals("", solo.onFirst);
        assertEquals("Pedrinho", solo.onLast);
    }

    /** A made-up cut-out: a plain figure (head and shoulders in a kit's colour) on a see-through ground. */
    private static Bitmap cutOutFigure(int kit) {
        Bitmap b = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF4A4F63);
        cv.drawCircle(100, 62, 38, p);
        cv.drawRect(86, 90, 114, 124, p);
        p.setColor(kit);
        cv.drawRoundRect(new android.graphics.RectF(22, 118, 178, 260), 70, 70, p);
        p.setColor(0xFFFFFFFF);
        p.setStrokeWidth(6);
        cv.drawLine(84, 122, 100, 140, p);
        cv.drawLine(116, 122, 100, 140, p);
        return b;
    }

    // ---- previews --------------------------------------------------------------------------------------------------------

    private static Bitmap pic(String name, int fallback, String letters) {
        String dir = System.getProperty("preview.out", "");
        if (!dir.isEmpty()) {
            Bitmap b = BitmapFactory.decodeFile(new File(new File(dir, "pics"), name).getPath());
            if (b != null) return b;
        }
        Bitmap b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(fallback);
        cv.drawCircle(80, 80, 76, p);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(54);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(letters, 80, 98, p);
        return b;
    }

    private static List<String[]> rows(String... names) {
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            String[] p = new String[13];
            Arrays.fill(p, "");
            p[LineupsBar.P_NUMBER] = String.valueOf(7 + i);
            p[LineupsBar.P_NAME] = names[i];
            p[LineupsBar.P_POSITION] = "F";
            p[LineupsBar.P_ID] = String.valueOf(100 + i);
            out.add(p);
        }
        return out;
    }

    private static LowerThird.Alert alert(String chip, String line, Bitmap photo) {
        LowerThird.Alert a = new LowerThird.Alert();
        a.chip = chip;
        a.title = line;
        a.line = line;
        a.own = true;
        a.side = 1;
        a.photo = photo;
        a.homeRows = rows("Jordan Smith", "Theo Reyes", "Ari Long");
        a.awayRows = rows("Marco Okafor", "Eli Brandt");
        return a;
    }

    @Test public void previews() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        Context c = app();
        Bitmap home = pic("home.png", 0xFFDB0007, "WHI"), away = pic("away.png", 0xFF132257, "RIV"), logo = pic("logo.png", 0xFF3D195B, "L"),
                photo = pic("photo.png", 0xFF8899AA, "JS");
        LowerThird.Match m = new LowerThird.Match();
        m.homeName = "Whitebrook";
        m.awayName = "Riverside";
        m.homeCode = "WHI";
        m.awayCode = "RIV";
        m.home = 1;
        m.away = 0;
        m.homeKit = new TilesBoard.Kit("home", 0xFFDB0007, 0xFFFFFFFF, TilesBoard.Pattern.PLAIN, 0, false);
        m.awayKit = new TilesBoard.Kit("away", 0xFFFFFFFF, 0xFF132257, TilesBoard.Pattern.PLAIN, 0, false);
        m.homeCrest = home;
        m.awayCrest = away;
        m.compIcon = logo;
        List<Object[]> all = new ArrayList<>();
        LowerThird.Alert goal = alert("GOAL", "Jordan Smith 23'", photo);
        goal.player = "Jordan Smith";
        goal.minute = "23'";
        LowerThird.Alert yellow = alert("YELLOW CARD", "Jordan Smith 34'", photo);
        yellow.player = "Jordan Smith";
        LowerThird.Alert sub = alert("SUBSTITUTION", "63'", null);
        sub.on = new String[]{"Theo Reyes"};
        sub.off = new String[]{"Ari Long"};
        sub.subsMinute = "63'";
        LowerThird.Alert var = alert("VAR", "Penalty overturned", null);
        var.title = "No penalty";
        var.pages = new String[][]{{"No penalty", "Penalty overturned"}, {"Why", "Contact outside the area"}};
        LowerThird.Alert ht = alert("HALF TIME", "Whitebrook 1–0 Riverside", null);
        ht.side = 0;
        for (Object[] o : new Object[][]{{"goal", goal}, {"yellow", yellow}, {"sub", sub}, {"var", var}, {"strap", ht}}) {
            LowerThird.Alert a = (LowerThird.Alert) o[1];
            a.compSlug = "eng.1";
            all.add(new Object[]{o[0], BroadcastPop.of(LowerThird.note(a, m))});
        }
        List<String[]> stats = Arrays.asList(new String[]{"Possession", "58%", "42%"}, new String[]{"Shots", "9", "4"},
                new String[]{"On target", "4", "1"}, new String[]{"Corners", "5", "2"}, new String[]{"Fouls", "6", "9"});
        all.add(new Object[]{"stats-ht", BroadcastPop.panel(MatchCard.header(MatchCard.HT, 1, 0), "Whitebrook v Riverside",
                BroadcastPop.statRows(stats, 5), home, away, "eng.1", "")});
        all.add(new Object[]{"areas", BroadcastPop.areas("Who's on top", "Last 15 minutes", new int[]{46, 31, 23}, home, away, "eng.1", "")});
        all.add(new Object[]{"stats-europa", BroadcastPop.panel("Match stats", "Whitebrook v Riverside", BroadcastPop.statRows(stats, 3), home, away,
                "uefa.europa", "")});
        File dir = new File(out);
        dir.mkdirs();
        subsPreviews(c, dir, home, m);
        // each kind all in, and part way through coming in, over a pitch-green stand-in for the picture
        float[] steps = {0.1f, 0.25f, 0.45f, 0.7f, 1f};
        for (Object[] o : all) {
            BroadcastPop.Frames f = BroadcastPop.render(c, (BroadcastPop.Spec) o[1], 1920, 1080, 1f);
            Bitmap sheet = Bitmap.createBitmap(f.width, f.height * steps.length, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(sheet);
            cv.drawColor(0xFF2E5E3A);
            for (int i = 0; i < steps.length; i++) {
                cv.save();
                cv.translate(0, i * f.height);
                BroadcastPop.draw(cv, f, steps[i]);
                cv.restore();
            }
            save(sheet, new File(dir, "pop-" + o[0] + ".png"));
            f.recycle();
        }
        // the match card's steps at 1080p
        MatchCard.Card card = new MatchCard.Card();
        card.home = "Whitebrook";
        card.away = "Riverside";
        card.slug = "eng.1";
        card.homeKit = 0xFFDB0007;
        card.awayKit = 0xFFFFFFFF;
        card.homeCrest = home;
        card.awayCrest = away;
        card.logo = logo;
        MatchCard.Frames f = MatchCard.render(c, card, 1920, 1080);
        for (long ms : new long[]{150, 400, 600, 800, 1400, 2200}) {
            Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(b);
            cv.drawColor(0xFF2E5E3A);
            MatchCard.draw(cv, f, ms, 1920, 1080);
            save(b, new File(dir, "card-" + ms + "ms.png"));
        }
        f.recycle();
    }

    /**
     * The substitutions as on the TV at 1080p, bottom left over a pitch-green stand-in for the picture (a sheet of its
     * coming in beside each): one change with photos, one without (the crest), a double, a triple, another competition's.
     */
    private static void subsPreviews(Context c, File dir, Bitmap crest, LowerThird.Match m) throws Exception {
        String[][] on = {{"Theo Reyes"}, {"Theo Reyes"}, {"Theo Reyes", "Dev Okafor"}, {"Theo Reyes", "Dev Okafor", "Sam Brandt"},
                {"Theo Reyes", "Dev Okafor"}, {"Theo Reyes"}};
        String[][] off = {{"Ari Long"}, {"Ari Long"}, {"Ari Long", "Kai Morrow"}, {"Ari Long", "Kai Morrow", "Jon Vale"},
                {"Ari Long", "Kai Morrow"}, {"Ari Long"}};
        String[] names = {"sub-A-photos", "sub-A-crest", "sub-B-double", "sub-B-triple", "sub-B-europa", "sub-A-conference"};
        String[] comps = {"eng.1", "eng.1", "eng.1", "eng.1", "uefa.europa", "uefa.europa.conf"};
        boolean[] photos = {true, false, true, true, true, true};
        String[] used = {"", "", "4 of 5 subs used", "5 of 5 subs used", "", "3 of 5 subs used"};
        List<String[]> rows = rows("Jordan Smith", "Theo Reyes", "Ari Long", "Dev Okafor", "Kai Morrow", "Sam Brandt", "Jon Vale");
        for (int i = 0; i < names.length; i++) {
            LowerThird.Alert a = alert("SUBSTITUTION", "63'", null);
            a.homeRows = rows;
            a.on = on[i];
            a.off = off[i];
            a.subsMinute = "63";
            a.compSlug = comps[i];
            if (photos[i]) {
                a.onFaces = new Bitmap[on[i].length];
                a.offFaces = new Bitmap[off[i].length];
                for (int j = 0; j < on[i].length; j++) a.onFaces[j] = cutOutFigure(0xFFDB0007);
                // one going off with a square photo (the rounded box), the rest cut-outs
                for (int j = 0; j < off[i].length; j++) a.offFaces[j] = j == 1 ? squarePhoto() : cutOutFigure(0xFFB0000A);
            }
            BroadcastPop.Spec s = BroadcastPop.of(LowerThird.note(a, m));
            BroadcastPop.note(s, used[i]);
            BroadcastPop.Frames f = BroadcastPop.render(c, s, 1920, 1080, 1f);
            Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(screen);
            pitch(cv);
            cv.save();
            cv.translate(74, 1080 - 60 - f.height);
            BroadcastPop.draw(cv, f, 1f);
            cv.restore();
            save(screen, new File(dir, "pop-" + names[i] + ".png"));
            float[] steps = {0.1f, 0.3f, 0.5f, 0.65f, 0.85f, 1f};
            Bitmap sheet = Bitmap.createBitmap(f.width, f.height * steps.length, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sheet);
            sc.drawColor(0xFF2E5E3A);
            for (int j = 0; j < steps.length; j++) {
                sc.save();
                sc.translate(0, j * f.height);
                BroadcastPop.draw(sc, f, steps[j]);
                sc.restore();
            }
            save(sheet, new File(dir, "pop-" + names[i] + "-steps.png"));
            f.recycle();
        }
    }

    /** A made-up square head-and-shoulders photo (no see-through corners). */
    private static Bitmap squarePhoto() {
        Bitmap b = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(0xFF8D98AE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF3E4357);
        cv.drawCircle(90, 70, 36, p);
        p.setColor(0xFFB0000A);
        cv.drawRoundRect(new android.graphics.RectF(20, 120, 160, 240), 60, 60, p);
        return b;
    }

    /** A pitch-green stand-in for the picture, with its stripes. */
    private static void pitch(Canvas cv) {
        cv.drawColor(0xFF24452C);
        Paint p = new Paint();
        p.setColor(0xFF284B30);
        for (int x = 0; x < 1920; x += 320) cv.drawRect(x, 0, x + 160, 1080, p);
    }

    private static void save(Bitmap b, File to) throws Exception {
        try (FileOutputStream o = new FileOutputStream(to)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
