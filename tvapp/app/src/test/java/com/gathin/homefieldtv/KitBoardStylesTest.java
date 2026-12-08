package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AddedTime;
import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.FullTimeSkin;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

/**
 * The kit boards on Homefield TV (Tiles V2, Stacked card, Broadcast Bar, Team Capsule): offered with the other looks, kept by name
 * as the phone keeps them (the same names), given Tiles' data, and as wide whatever the clock says (a tick never lays the
 * board out again).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class KitBoardStylesTest {
    private static final BoardBug.Style[] NEW = {BoardBug.Style.TILES_V2, BoardBug.Style.STACK_CARD, BoardBug.Style.BROADCAST_BAR,
            BoardBug.Style.TEAM_CAPSULE};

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
            // nor for a goal that makes a figure two long, on the capsule (its centre has the room for "10 – 11")
            if (s == BoardBug.Style.TEAM_CAPSULE) {
                BoardBug.Look ten = look("88:59", "+10");
                ten.score = "10–11";
                b.set(ten);
                assertEquals(s + " 10-11", w, b.natural(bh));
            }
        }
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
