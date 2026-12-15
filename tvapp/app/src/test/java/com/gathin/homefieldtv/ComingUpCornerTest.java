package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.ComingUpView;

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Coming up's pop-up on the TV sits small in the picture's bottom-left corner (ComingUp.corner): its panels at
 * POP_SCALE of their size, the row MARGIN in from the left and bottom edges, at most three in sight, nothing of it over
 * the rest of the picture; each panel's picture the two clubs' crests, never a player's photo. Previews from the real
 * drawing code when PREVIEW_OUT names a folder. Made-up clubs and channels.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ComingUpCornerTest {
    private static final long HOUR = 3_600_000L;
    private static final int HOME = 0xFF10B040, AWAY = 0xFF2040D0;

    @Test public void thePopUpIsInTheBottomLeftCornerAndSmaller() {
        float[] box = ComingUp.corner(1920, 1080, 8, ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
        assertEquals("48 px in from the left", 48f, box[0], 0.01f);
        assertEquals("48 px up from the bottom", 1080f - 48f, box[3], 0.01f);
        float panelH = box[3] - box[1];
        assertEquals("a panel at about 58 % of its full height", ComingUpArt.H * ComingUp.POP_SCALE, panelH, 0.01f);
        assertTrue(ComingUp.POP_SCALE >= 0.55f && ComingUp.POP_SCALE <= 0.6f);
        assertEquals("three across at most", 3, ComingUp.ACROSS);
        float three = 3 * ComingUpArt.W * ComingUp.POP_SCALE + 2 * (ComingUp.GAP + 2 * ComingUpArt.RING) * ComingUp.POP_SCALE;
        assertEquals(48f + three, box[2], 0.01f);
        assertTrue("well under half the screen's width", box[2] < 1920 * 0.45f);
        assertTrue("in the bottom half", box[1] > 1080 * 0.5f);
        // Fewer panels: a shorter row from the same corner.
        float[] one = ComingUp.corner(1920, 1080, 1, ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
        assertEquals(48f, one[0], 0.01f);
        assertEquals(48f + ComingUpArt.W * ComingUp.POP_SCALE, one[2], 0.01f);
        // At 720 high, the same place in proportion.
        float[] hd = ComingUp.corner(1280, 720, 8, ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
        assertEquals(32f, hd[0], 0.01f);
        assertEquals(720f - 32f, hd[3], 0.01f);
    }

    @Test public void drawnOnlyInTheCornerWithTheCrests() {
        Context c = RuntimeEnvironment.getApplication();
        ComingUpView v = popUp(c, panels(System.currentTimeMillis(), 6));
        Bitmap b = frame(v, 1920, 1080);
        float[] box = ComingUp.corner(1920, 1080, 6, ComingUpArt.W, ComingUpArt.H, ComingUpArt.RING);
        // Nothing over the top of the picture or its right half's upper part.
        for (int y = 0; y < 1080; y += 6) {
            for (int x = 0; x < 1920; x += 6) {
                if (y < 300 || x >= 960 && y < 540) assertEquals("clear at " + x + "," + y, 0, b.getPixel(x, y) >>> 24);
            }
        }
        // The crests drawn in the corner's panels, none outside them (the fourth panel and on are out of sight).
        int homeIn = 0, out = 0;
        float room = (ComingUpArt.RING + 14f) * ComingUp.POP_SCALE;
        for (int y = 0; y < 1080; y += 2) {
            for (int x = 0; x < 1920; x += 2) {
                int px = b.getPixel(x, y) | 0xFF000000;
                if (px != HOME && px != AWAY) continue;
                boolean inside = x >= box[0] - room && x <= box[2] + room && y >= box[1] - room && y <= box[3] + room;
                if (!inside) out++;
                else if (px == HOME) homeIn++;
            }
        }
        assertTrue("the home crests drawn: " + homeIn, homeIn > 200);
        assertEquals("nothing of a panel outside the corner's row", 0, out);
        b.recycle();
    }

    // ---- previews --------------------------------------------------------------------------------------------------

    @Test public void previews() throws Exception {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return;
        File out = new File(dir);
        assertTrue(out.isDirectory() || out.mkdirs());
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        // The pop-up over a match, the first panel the remote's.
        ComingUpView v = popUp(c, panels(now, 6));
        save(over(frame(v, 1920, 1080)), new File(out, "comingup-popup-1080.png"));
        // Moved right past the third: the row slid by one.
        for (int i = 0; i < 3; i++) v.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        idle(600);
        save(over(frame(v, 1920, 1080)), new File(out, "comingup-popup-slid-1080.png"));
        // Coming in (the swish's rise, mid-way).
        ComingUpView in = popUp(c, panels(now, 3), 160);
        save(over(frame(in, 1920, 1080)), new File(out, "comingup-popup-coming-in.png"));
        // At 720 high.
        save(over(frame(popUp(c, panels(now, 2)), 1280, 720)), new File(out, "comingup-popup-720.png"));
        // One panel of each kind at full size (Sports' row): crests, a missing crest's shield, a race, a tennis match.
        ComingUpArt art = new ComingUpArt(c, ZoneId.of("Europe/London"));
        List<ComingUp.Panel> kinds = panels(now, 2);
        kinds.get(1).awayCrest = "";
        kinds.get(1).awayKit = 0xFFFFD200;
        ComingUp.Panel race = new ComingUp.Panel();
        race.key = "f1:1";
        race.sport = ComingUp.F1;
        race.comp = "Formula 1";
        race.event = "Harbour Grand Prix";
        race.start = now + 26 * HOUR;
        race.channel = "Harbour Motors";
        ComingUp.Panel tennis = new ComingUp.Panel();
        tennis.key = "tennis:1";
        tennis.sport = ComingUp.TENNIS;
        tennis.comp = "Harbour Open";
        tennis.compLogo = "comp";
        tennis.home = "Server";
        tennis.away = "Volley";
        tennis.start = now + 3 * HOUR;
        tennis.channel = "Northgate Sports 2";
        kinds.add(race);
        kinds.add(tennis);
        Bitmap sheet = Bitmap.createBitmap(4 * 420, 660, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(sheet);
        sc.drawColor(0xFF101522);
        Map<String, Bitmap> pics = pics();
        for (int i = 0; i < kinds.size(); i++) {
            Bitmap p = art.panel(kinds.get(i), 1f, i == 0, false, true, now, (url, w, h) -> pics.get(url), i == 0);
            sc.drawBitmap(p, i * 420 + 8, 12, null);
            p.recycle();
        }
        save(sheet, new File(out, "comingup-panels-full-size.png"));
        // The phone's card (Sports' row on the phone): the same crests.
        Bitmap card = Bitmap.createBitmap(2 * 340 * 2, Math.round(ComingUpArt.CARD_H * 2) + 20, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(card);
        cc.drawColor(0xFF0B0D14);
        for (int i = 0; i < 2; i++) {
            Bitmap p = art.card(kinds.get(i == 0 ? 0 : 2), 320f, 2f, false, now, (url, w, h) -> pics.get(url));
            cc.drawBitmap(p, i * 680 + 10, 10, null);
            p.recycle();
        }
        save(card, new File(out, "comingup-phone-cards.png"));
    }

    // ---- made-up panels and pictures ---------------------------------------------------------------------------------

    private static List<ComingUp.Panel> panels(long now, int n) {
        String[][] clubs = {{"Harbour Town", "Riverside"}, {"Northgate", "Eastbrook United"}, {"Westfield", "Hillcrest"},
                {"Lakeside", "Old Mill"}, {"Southport Rovers", "Kingsbridge"}, {"Ashford", "Moorland"}};
        List<ComingUp.Panel> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ComingUp.Panel p = new ComingUp.Panel();
            p.key = "football:" + i;
            p.comp = i % 2 == 0 ? "Premier League" : "Championship";
            p.compLogo = "comp";
            p.home = clubs[i % clubs.length][0];
            p.away = clubs[i % clubs.length][1];
            p.homeCrest = "home";
            p.awayCrest = "away";
            p.homeKit = 0xFFC8102E;
            p.awayKit = 0xFF1B3F8F;
            p.start = now + (i + 2) * HOUR;
            p.channel = i % 2 == 0 ? "Northgate Sports 1" : "Northgate Sports 2";
            out.add(p);
        }
        if (n > 0) {
            out.get(0).live = true;
            out.get(0).status = "67'";
        }
        return out;
    }

    /** Crest-shaped pictures in two plain colours (the test looks for them), a competition's mark. */
    private static Map<String, Bitmap> pics() {
        Map<String, Bitmap> m = new HashMap<>();
        m.put("home", shield(HOME));
        m.put("away", shield(AWAY));
        Bitmap comp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF3D195B);
        new Canvas(comp).drawCircle(60, 60, 56, p);
        m.put("comp", comp);
        return m;
    }

    private static Bitmap shield(int colour) {
        Bitmap b = Bitmap.createBitmap(200, 240, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Path s = new Path();
        s.moveTo(10, 10);
        s.lineTo(190, 10);
        s.lineTo(190, 130);
        s.quadTo(190, 200, 100, 235);
        s.quadTo(10, 200, 10, 130);
        s.close();
        Paint p = new Paint();
        p.setColor(colour);
        c.drawPath(s, p);
        return b;
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static ComingUpView popUp(Context c, List<ComingUp.Panel> list) {
        return popUp(c, list, 1500);
    }

    private static ComingUpView popUp(Context c, List<ComingUp.Panel> list, long after) {
        ComingUpView v = new ComingUpView(c, ComingUpView.POPUP, true);
        v.setSound(false);
        Map<String, Bitmap> pics = pics();
        v.setPics((url, w, h) -> pics.get(url));
        v.setHost(new ComingUpView.Host() {
            @Override public boolean isSet(ComingUp.Panel p) {
                return p.key.endsWith("2");
            }

            @Override public void press(ComingUp.Panel p) {
            }

            @Override public void closed() {
            }
        });
        assertTrue(v.show(list));
        v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1920, 1080);
        idle(after);
        return v;
    }

    private static Bitmap frame(ComingUpView v, int w, int h) {
        if (v.getWidth() != w || v.getHeight() != h) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** The frame over a made-up pitch (the picture being watched). */
    private static Bitmap over(Bitmap top) {
        Bitmap b = Bitmap.createBitmap(top.getWidth(), top.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint g = new Paint();
        g.setShader(new LinearGradient(0, 0, 0, b.getHeight(), 0xFF2E7D32, 0xFF1B5E20, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, b.getWidth(), b.getHeight(), g);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x66FFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(b.getHeight() / 270f);
        for (int i = 1; i < 8; i++) c.drawLine(b.getWidth() * i / 8f, 0, b.getWidth() * i / 8f, b.getHeight(), line);
        c.drawCircle(b.getWidth() / 2f, b.getHeight() / 2f, b.getHeight() * 0.17f, line);
        c.drawBitmap(top, 0, 0, null);
        top.recycle();
        return b;
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
