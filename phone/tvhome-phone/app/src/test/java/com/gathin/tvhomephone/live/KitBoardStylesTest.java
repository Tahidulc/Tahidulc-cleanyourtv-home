package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AddedTime;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;

/**
 * The kit boards on the phone (Tiles V2, Stacked card, Broadcast Bar, Team Capsule, Sky Stack, Sky Ribbon): in the looks' menu right after Tiles, kept
 * under the name Homefield TV keeps them by (the sync's board.style), and as wide whatever the clock says.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class KitBoardStylesTest {
    private static final OverlayBug.Style[] NEW = {OverlayBug.Style.TILES_V2, OverlayBug.Style.STACK_CARD, OverlayBug.Style.BROADCAST_BAR,
            OverlayBug.Style.TEAM_CAPSULE, OverlayBug.Style.SKY_STACK, OverlayBug.Style.SKY_RIBBON};

    @Test public void theyArePickedAndKeptByTheTvsNames() {
        Context c = RuntimeEnvironment.getApplication();
        int at = Arrays.asList(OverlayBug.Style.values()).indexOf(OverlayBug.Style.TILES);
        for (int i = 0; i < NEW.length; i++) {
            OverlayBug.Style s = NEW[i];
            assertSame(s, OverlayBug.Style.values()[at + 1 + i]);
            assertEquals(s.name(), s.kind.name());
            assertEquals(s.kind.label, s.label);
            assertTrue(s.kind.kitted());
            assertTrue(AddedTime.drawsOwn(s.kind));
            ScoreBoard.setStyle(c, s);
            assertSame(s, ScoreBoard.style(c));
            // what the sync passes on (board.style) is the name, and the name comes back as the look
            String kept = c.getSharedPreferences("score_overlay", Context.MODE_PRIVATE).getString("style", "");
            assertEquals(s.name(), kept);
            assertSame(s, OverlayBug.Style.of(kept));
        }
        assertEquals("TILES_V2", OverlayBug.Style.TILES_V2.name());
        assertEquals("STACK_CARD", OverlayBug.Style.STACK_CARD.name());
        assertEquals("BROADCAST_BAR", OverlayBug.Style.BROADCAST_BAR.name());
        assertEquals("TEAM_CAPSULE", OverlayBug.Style.TEAM_CAPSULE.name());
        assertEquals("Team Capsule", OverlayBug.Style.TEAM_CAPSULE.label);
        assertEquals("SKY_STACK", OverlayBug.Style.SKY_STACK.name());
        assertEquals("Sky Stack", OverlayBug.Style.SKY_STACK.label);
        assertEquals("SKY_RIBBON", OverlayBug.Style.SKY_RIBBON.name());
        assertEquals("Sky Ribbon", OverlayBug.Style.SKY_RIBBON.label);
        // the Sky boards' pop-outs are their own white with obsidian ink and a blue chip, whatever the competition
        OverlayBug b = new OverlayBug(c);
        b.style(OverlayBug.Style.SKY_RIBBON);
        b.competition("esp.1", "LaLiga");
        OverlayBug.StripLook strip = b.stripLook();
        assertEquals(com.gathin.broadcast.KitBoards.SKY_PANEL, strip.ground);
        assertEquals(com.gathin.broadcast.KitBoards.OBSIDIAN, strip.ink);
        assertEquals(com.gathin.broadcast.KitBoards.SKY_ROYAL, strip.block);
        assertTrue(strip.light);
    }

    @Test public void aClockTickNeverLaysThemOutAgain() {
        Context ctx = RuntimeEnvironment.getApplication();
        for (OverlayBug.Style s : NEW) {
            OverlayBug b = new OverlayBug(ctx);
            b.style(s);
            b.competition("eng.1", "Premier League");
            b.names("Northfield", "Riverside");
            int bh = Math.round(30 * s.tall * ctx.getResources().getDisplayMetrics().density);
            b.set(look("01:30", ""));
            int w = b.natural(bh);
            FrameLayout root = new FrameLayout(ctx);
            root.addView(b, new FrameLayout.LayoutParams(w, bh));
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 1920);
            for (String clk : new String[]{"01:31", "12:07", "44:59", "88:08", "HT", "FT"}) {
                b.set(look(clk, ""));
                assertEquals(s + " " + clk, w, b.natural(bh));
                assertFalse(s + " " + clk, b.isLayoutRequested());
            }
            if (s == OverlayBug.Style.TEAM_CAPSULE || s == OverlayBug.Style.SKY_STACK || s == OverlayBug.Style.SKY_RIBBON) {
                // the minutes added and a two-figure score fit in the capsule as it is
                b.set(look("91:20", "+4"));
                assertEquals(s + " added", w, b.natural(bh));
                OverlayBug.Look ten = look("88:59", "+10");
                ten.score = "10–11";
                b.set(ten);
                assertEquals(s + " 10-11", w, b.natural(bh));
            }
        }
    }

    private static OverlayBug.Look look(String clock, String added) {
        OverlayBug.Look l = new OverlayBug.Look();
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
