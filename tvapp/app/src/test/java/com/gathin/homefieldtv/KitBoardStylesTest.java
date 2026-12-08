package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AddedTime;
import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FullTimeSkin;
import com.gathin.broadcast.KitBoards;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * The kit boards on Homefield TV (Tiles V2, Stacked card, Broadcast Bar, Team Capsule, Sky Stack, Sky Ribbon): offered with the other looks, kept by name
 * as the phone keeps them (the same names), given Tiles' data, and as wide whatever the clock says (a tick never lays the
 * board out again).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class KitBoardStylesTest {
    private static final BoardBug.Style[] NEW = {BoardBug.Style.TILES_V2, BoardBug.Style.STACK_CARD, BoardBug.Style.BROADCAST_BAR,
            BoardBug.Style.TEAM_CAPSULE, BoardBug.Style.SKY_STACK, BoardBug.Style.SKY_RIBBON};

    @Test public void theyAreOfferedAndKeptByName() {
        Context c = RuntimeEnvironment.getApplication();
        for (BoardBug.Style s : NEW) {
            assertTrue(s.name(), Arrays.asList(BoardPrefs.looks()).contains(s));
            assertSame(s, BoardBug.Style.of(s.name()));
            assertEquals(s.name(), s.kind.name());
            assertEquals(s.kind.label, s.label);
            assertTrue(s.kind.kitted());
            assertTrue(s.kind.lab());
            BoardPrefs.setStyle(c, s);
            assertSame(s, BoardPrefs.style(c));
            assertEquals(s.name(), c.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).getString("style", ""));
        }
        assertEquals("Tiles V2", BoardBug.Style.TILES_V2.label);
        assertEquals("Broadcast Bar", BoardBug.Style.BROADCAST_BAR.label);
        assertEquals("Team Capsule", BoardBug.Style.TEAM_CAPSULE.label);
        assertEquals("Sky Stack", BoardBug.Style.SKY_STACK.label);
        assertEquals("Sky Ribbon", BoardBug.Style.SKY_RIBBON.label);
        // offered right after Tiles, in the same order as on the phone
        int at = Arrays.asList(BoardBug.Style.values()).indexOf(BoardBug.Style.TILES);
        for (int i = 0; i < NEW.length; i++) assertSame(NEW[i], BoardBug.Style.values()[at + 1 + i]);
    }

    @Test public void theyTakeTilesMomentsAndPopOuts() {
        for (BoardBug.Style s : NEW) {
            assertTrue(s.name(), AddedTime.drawsOwn(s.kind));
            assertFalse(s.name(), AddedTime.drawsInside(s.kind));
            // Tiles' pop-up strap (Classic's), and a full-time skin of its own in the watched competition's colour
            assertEquals("CLASSIC", BoardLayer.strapLook(s, "eng.1", "English Premier League"));
            FullTimeSkin.Skin skin = FullTimeSkin.of(s.name(), CompBug.Kind.PL);
            assertTrue(skin.kits && skin.mark);
            assertFalse(FullTimeSkin.DEFAULT.equals(skin.id));
        }
        // the Sky boards' pop-outs and full-time page keep their own blue and white, whatever the competition watched
        for (BoardBug.Style s : new BoardBug.Style[]{BoardBug.Style.SKY_STACK, BoardBug.Style.SKY_RIBBON}) {
            BoardBug b = new BoardBug(RuntimeEnvironment.getApplication());
            b.style(s);
            b.competition("esp.1", "LaLiga");
            BoardBug.StripLook strip = b.stripLook();
            assertEquals(KitBoards.SKY_PANEL, strip.ground);
            assertEquals(KitBoards.OBSIDIAN, strip.ink);
            assertEquals(KitBoards.SKY_ROYAL, strip.block);
            assertTrue(strip.light);
            assertEquals(KitBoards.SKY_ROYAL, FullTimeSkin.of(s.name(), CompBug.Kind.LALIGA).head);
        }
    }

    @Test public void aClockTickNeverLaysThemOutAgain() {
        Context ctx = RuntimeEnvironment.getApplication();
        for (BoardBug.Style s : NEW) {
            BoardBug b = new BoardBug(ctx);
            b.style(s);
            b.competition("eng.1", "Premier League");
            b.names("Northfield", "Riverside");
            b.set(look("01:30", ""));
            int bh = Math.round(60 * b.tall()), w = b.natural(bh);
            FrameLayout root = new FrameLayout(ctx);
            root.addView(b, new FrameLayout.LayoutParams(w, bh));
            root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1920, 1080);
            for (String clk : new String[]{"01:31", "12:07", "44:59", "88:08", "HT", "FT"}) {
                b.set(look(clk, ""));
                assertEquals(s + " " + clk, w, b.natural(bh));
                assertFalse(s + " " + clk, b.isLayoutRequested());
            }
            // the minutes added are drawn by the board's own clock: no wider for them either
            b.set(look("91:20", "+4"));
            assertEquals(s + " added", w, b.natural(bh));
            assertFalse(s + " added", b.isLayoutRequested());
            // nor for a goal that makes a figure two long, on the capsule (its centre has the room for "10 – 11") and the Sky
            // boards (their wells as wide whatever the score)
            if (s == BoardBug.Style.TEAM_CAPSULE || s == BoardBug.Style.SKY_STACK || s == BoardBug.Style.SKY_RIBBON) {
                BoardBug.Look ten = look("88:59", "+10");
                ten.score = "10–11";
                b.set(ten);
                assertEquals(s + " 10-11", w, b.natural(bh));
            }
        }
    }

    /**
     * Stacked card and Broadcast Bar stay exactly as they were drawn before Sky Stack and Sky Ribbon were made from them (the
     * same pixels for the same games: the light styles are a palette of theirs, never a change to them).
     */
    @Test public void stackedCardAndBroadcastBarAreDrawnAsBefore() {
        assertEquals("STACK_CARD", STACK_SIGNATURE, Long.toHexString(signature(BoardBug.Style.STACK_CARD)));
        assertEquals("BROADCAST_BAR", BAR_SIGNATURE, Long.toHexString(signature(BoardBug.Style.BROADCAST_BAR)));
    }

    private static final String STACK_SIGNATURE = "dd2ea0bd", BAR_SIGNATURE = "43fcf1a1";

    /** The board drawn for five moments of a game (kick-off, added time, half time, a two-figure score, a shootout), hashed. */
    static long signature(BoardBug.Style s) {
        Context ctx = RuntimeEnvironment.getApplication();
        CRC32 crc = new CRC32();
        String[][] cases = {{"0–0", "01:30", ""}, {"2–1", "91:20", "+4"}, {"1–0", "HT", ""}, {"10–11", "88:59", ""}, {"1–1 (4–3)", "FT", ""}};
        for (String[] c : cases) {
            BoardBug b = new BoardBug(ctx);
            b.style(s);
            b.competition("eng.1", "Premier League");
            b.names("Northfield", "Riverside");
            b.crests(true);
            b.images(standIn(0xFF111111, 48), standIn(0xFFEB172B, 48), null);
            BoardBug.Look l = look(c[1], c[2]);
            l.score = c[0];
            l.live = !"HT".equals(c[1]) && !"FT".equals(c[1]);
            l.stoppage = !c[2].isEmpty();
            l.homeBody = 0xFF111111;
            l.homeAlt = 0xFFFFFFFF;
            l.awayBody = 0xFFEB172B;
            l.awayAlt = 0xFFFFFFFF;
            b.set(l);
            b.animAt(100_000L);
            b.shownAt(1f);
            int bh = Math.round(60 * b.tall()), w = b.natural(bh);
            FrameLayout root = new FrameLayout(ctx);
            root.addView(b, new FrameLayout.LayoutParams(w, bh));
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, bh);
            Bitmap out = Bitmap.createBitmap(w, bh, Bitmap.Config.ARGB_8888);
            b.draw(new Canvas(out));
            int[] px = new int[w * bh];
            out.getPixels(px, 0, w, 0, 0, w, bh);
            crc.update(w);
            crc.update(bh);
            for (int p : px) {
                crc.update(p >>> 24);
                crc.update(p >>> 16);
                crc.update(p >>> 8);
                crc.update(p);
            }
        }
        return crc.getValue();
    }

    /** A stand-in crest (a plain shield, never a club's): its colour inside a gold rim. */
    static Bitmap standIn(int colour, int px) {
        Bitmap bm = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path s = new Path();
        s.moveTo(px * 0.12f, px * 0.08f);
        s.lineTo(px * 0.88f, px * 0.08f);
        s.lineTo(px * 0.88f, px * 0.5f);
        s.quadTo(px * 0.86f, px * 0.82f, px * 0.5f, px * 0.95f);
        s.quadTo(px * 0.14f, px * 0.82f, px * 0.12f, px * 0.5f);
        s.close();
        p.setColor(0xFFF2C94C);
        c.drawPath(s, p);
        c.scale(0.86f, 0.86f, px / 2f, px / 2f);
        p.setColor(colour);
        c.drawPath(s, p);
        return bm;
    }

    private static BoardBug.Look look(String clock, String added) {
        BoardBug.Look l = new BoardBug.Look();
        l.home = "NOR";
        l.away = "RIV";
        l.score = "1–0";
        l.clock = clock;
        l.added = added;
        l.live = true;
        l.homeColour = 0xFF151515;
        l.awayColour = 0xFFD6202A;
        return l;
    }
}
