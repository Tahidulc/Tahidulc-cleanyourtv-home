package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.PreKick;
import com.gathin.homefieldtv.sports.Game;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The facts' strip before kick-off under Homefield TV's board at 1080p, as BoardPreKick places it under a board of the
 * default size, in a few looks and with facts short and long (a made-up game, Riverside v Harbourside). Drawn into a
 * picture (prestrip.png) only when PREVIEW_OUT names a folder.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PreStripPreviewTest {
    private static final long KO = 1_800_000_000_000L;
    private static final int SW = 1920, SH = 1080, CROP_W = 1180, CROP_H = 230;

    private static Game game() {
        Game g = new Game();
        g.id = "9001";
        g.home = "RIV";
        g.away = "HAR";
        g.homeName = "Riverside";
        g.awayName = "Harbourside";
        g.homeId = "101";
        g.awayId = "202";
        g.venue = "Riverside Park";
        g.kickoff = KO;
        g.state = Game.PRE;
        return g;
    }

    private static List<PreFacts.Fact> facts(String icon, String first) {
        List<PreFacts.Fact> f = new ArrayList<>();
        f.add(new PreFacts.Fact("first", icon, first));
        f.add(new PreFacts.Fact("venue", PreFacts.PIN, "Riverside Park · KO 20:00"));
        f.add(new PreFacts.Fact("h2h", PreFacts.H2H, "Last 5 meetings: RIV 2 · 1 draw · HAR 2"));
        f.add(new PreFacts.Fact("ref", PreFacts.WHISTLE, "Referee: J. Marlow · England"));
        return f;
    }

    /** One scene: the board in a look and the strip under it with this fact shown, cropped to the screen's top left. */
    private static Bitmap scene(Context ctx, BoardBug.Style st, String icon, String fact, boolean lineups) {
        Game g = game();
        BoardBug b = new BoardBug(ctx);
        b.style(st);
        b.competition("eng.1", "Premier League");
        b.names("Riverside", "Harbourside");
        BoardPreKick pk = new BoardPreKick(ctx);
        long now = KO - 754_000L;
        BoardBug.Look l = pk.dress(g, BoardLayer.preLook(g), PreKick.FACTS, now, now, false, false);
        b.set(l);
        b.animAt(100_000L);
        b.shownAt(1f);
        // the board as BoardLayer has it by default: 0.045 of the screen high, at the top left
        int boardH = Math.round(0.045f * SH), bh = Math.round(boardH * b.tall()), bw = b.natural(bh);
        Rect board = new Rect(96, 54, 96 + bw, 54 + bh);
        FrameLayout root = new FrameLayout(ctx);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(bw, bh);
        bl.leftMargin = board.left;
        bl.topMargin = board.top;
        root.addView(pk.strip, new FrameLayout.LayoutParams(1, 1));
        root.addView(b, bl);
        pk.factsNow(facts(icon, fact), lineups);
        pk.place(b, board, boardH, SW, SH, true, PreKick.FACTS, now);
        pk.strip.animate().cancel();
        pk.strip.setAlpha(1f);
        assertEquals(View.VISIBLE, pk.strip.getVisibility());
        root.measure(View.MeasureSpec.makeMeasureSpec(SW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SH, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, SW, SH);
        Bitmap out = Bitmap.createBitmap(CROP_W, CROP_H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.drawColor(0xFF2E5E3A);   // a pitch-green stand-in for the picture
        root.draw(cv);
        return out;
    }

    @Test public void theStripUnderTheBoard() throws Exception {
        String out = System.getProperty("preview.out", "");
        if (out.isEmpty()) return;
        Context ctx = RuntimeEnvironment.getApplication();
        Object[][] scenes = {
                {"Classic, a short fact", BoardBug.Style.CLASSIC, PreFacts.PIN, "Riverside Park · KO 20:00", false},
                {"Classic, win chance, line-ups in", BoardBug.Style.CLASSIC, PreFacts.CHANCE, "Win chance: RIV 46% · Draw 27% · HAR 27%", true},
                {"Classic, a long fact, line-ups in", BoardBug.Style.CLASSIC, PreFacts.STREAK, "Harbourside have scored in each of their last 9 · 4 clean sheets in a row", true},
                {"Light, head to head", BoardBug.Style.LIGHT, PreFacts.H2H, "Last 5 meetings: RIV 2 · 1 draw · HAR 2", false},
                {"Sky Stack, line-ups in", BoardBug.Style.SKY_STACK, PreFacts.SHIRT, "Line-ups are in · 4-3-3 v 4-2-3-1", true},
                {"Team Capsule, a scorer", BoardBug.Style.TEAM_CAPSULE, PreFacts.BOOT, "J. Smith: 5 goals in 4 games", false},
        };
        int gap = 12, label = 30;
        Bitmap all = Bitmap.createBitmap(CROP_W, scenes.length * (CROP_H + label + gap), Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(all);
        cv.drawColor(0xFF161A22);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setTextSize(20);
        for (int i = 0; i < scenes.length; i++) {
            Object[] s = scenes[i];
            float y = i * (CROP_H + label + gap);
            cv.drawText((String) s[0], 12, y + 22, p);
            cv.drawBitmap(scene(ctx, (BoardBug.Style) s[1], (String) s[2], (String) s[3], (Boolean) s[4]), 0, y + label, null);
        }
        new File(out).mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(out, "prestrip.png"))) {
            all.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
