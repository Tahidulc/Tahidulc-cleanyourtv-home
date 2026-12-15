package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Paint;
import android.text.TextPaint;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The strip of match facts before kick-off, read from the sofa (PreStrip): its words never smaller than TEXT of its line,
 * white on a ground dark enough for them; a fact that doesn't fit widens it up to the room it is given, then goes on two
 * lines, then is shortened, never drawn smaller.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class PreStripTest {
    /** The strip's words' size before it was made bigger, in the board's heights (half the board high, 0.44 of that). */
    private static final float OLD_TEXT_OF_BOARD = 0.5f * 0.44f;

    private static List<PreFacts.Fact> facts(String... texts) {
        List<PreFacts.Fact> f = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) f.add(new PreFacts.Fact("k" + i, PreFacts.PIN, texts[i]));
        return f;
    }

    /** The strip laid out at its size for a line u high and at most most wide, as a host lays it out. */
    private static PreStrip laid(List<PreFacts.Fact> f, boolean lead, boolean tab, int u, int most) {
        Context c = RuntimeEnvironment.getApplication();
        PreStrip s = new PreStrip(c);
        FrameLayout host = new FrameLayout(c);
        host.addView(s, new FrameLayout.LayoutParams(1, 1));
        s.facts(f);
        s.lead(lead ? PreKick.IN : null, 0);
        s.lineups(tab, "OK");
        int[] size = s.sizeFor(u, most);
        s.measure(View.MeasureSpec.makeMeasureSpec(size[0], View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(size[1], View.MeasureSpec.EXACTLY));
        s.layout(0, 0, size[0], size[1]);
        return s;
    }

    @Test public void itsWordsAreAHalfBiggerThanBeforeAndNeverSmaller() {
        // a 1080p board (0.045 of the screen high) with the strip's line three quarters of it
        int board = 49, u = Math.round(board * 0.75f);
        assertTrue(PreStrip.textSize(u) >= 1.5f * OLD_TEXT_OF_BOARD * board - 0.01f);
        PreStrip s = laid(facts("Riverside Park · KO 20:00"), true, false, u, 864);
        assertEquals(PreStrip.textSize(u), s.textSizeNow(), 0.01f);
        // a long fact in little room: the same size, two lines
        s = laid(facts("Win chance: Riverside 46% · Draw 27% · Harbourside 27%", "Referee: J. Marlow · England"), true, true, u, 420);
        assertEquals(PreStrip.textSize(u), s.textSizeNow(), 0.01f);
    }

    @Test public void aShortFactOneLineAsWideAsItNeeds() {
        int u = 36;
        PreStrip s = laid(facts("Riverside Park · KO 20:00", "Last 5 meetings: RIV 2 · 1 draw · HAR 2"), true, false, u, 864);
        assertEquals(u, s.getHeight());
        assertTrue(s.getWidth() < 864);
        assertEquals(1, s.linesOf(0).length);
        assertEquals("Riverside Park · KO 20:00", s.linesOf(0)[0]);
        assertEquals("Last 5 meetings: RIV 2 · 1 draw · HAR 2", s.linesOf(1)[0]);
    }

    @Test public void aLongFactWidensThenWrapsNeverShrinks() {
        int u = 36, most = 600;
        String win = "Win chance: Riverside 46% · Draw 27% · Harbourside 27%";
        PreStrip s = laid(facts("Riverside Park · KO 20:00", win), true, true, u, most);
        // as wide as it may be, two lines high, its words at their size
        assertEquals(most, s.getWidth());
        assertEquals(Math.round(u * PreStrip.TWO), s.getHeight());
        assertEquals(PreStrip.textSize(u), s.textSizeNow(), 0.01f);
        String[] lines = s.linesOf(1);
        assertEquals(2, lines.length);
        // broken at a part, nothing lost, no " · " left at the break
        assertEquals(win.replace(" · ", " "), (lines[0] + " " + lines[1]).replace(" · ", " "));
        assertTrue(lines[0], !lines[0].endsWith("·") && !lines[1].startsWith("·"));
        // each line fits the room at the words' own size
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(PreStrip.textSize(u));
        float widest = 0f;
        for (String l : lines) widest = Math.max(widest, p.measureText(l));
        assertTrue(widest < most);
        // the short one still on one line
        assertEquals(1, s.linesOf(0).length);
    }

    @Test public void tooLongForTwoLinesIsShortenedNotShrunk() {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(20f);
        String s = "Unbeaten in 14 v Harbourside · first visit since 1987 · scored in each of their last 9 · 4 clean sheets in a row";
        float room = p.measureText("Unbeaten in 14 v Harbourside ·");
        String[] two = PreStrip.lines(s, p, room, 2);
        assertEquals(2, two.length);
        for (String l : two) assertTrue(l, p.measureText(l) <= room + 0.5f);
        assertEquals(20f, p.getTextSize(), 0f);
        // one line only: its last parts left off, else an ellipsis
        assertEquals("Riverside Park", PreStrip.lines("Riverside Park · KO 20:00", p, p.measureText("Riverside Park · KO"), 1)[0]);
        String one = PreStrip.lines("Maximiliano Fernández-Castellanos: 12 goals", p, 120f, 1)[0];
        assertTrue(one, one.endsWith("…") && p.measureText(one) <= 120.5f);
    }

    @Test public void whiteWordsOnAGroundDarkEnoughForThem() {
        // a light board's pop-outs (white ground, dark words): darkened under white words
        PreStrip.Look light = PreStrip.readable(new PreStrip.Look(0xFFF4F5F8, 0xFF0B1020, 0xFF5A6478, 0.3f));
        assertEquals(0xFFFFFFFF, light.ink);
        assertTrue(BoardColours.contrast(light.ink, light.ground) >= 7.0);
        assertTrue(light.ground >>> 24 >= 0xF2);
        assertTrue(BoardColours.contrast(light.dim | 0xFF000000, light.ground) >= 3.0);
        // the Sky boards' blue already dark enough: kept
        PreStrip.Look sky = PreStrip.Look.of(CompBug.Kind.SKY_STACK, 0, 0, 0, 0);
        assertEquals(KitBoards.SKY_ROYAL & 0xFFFFFF, PreStrip.readable(sky).ground & 0xFFFFFF);
    }

    @Test public void itsWidestIsAShareOfTheScreenNeverLessThanTheBoard() {
        assertEquals(864, PreStrip.most(1920, 400));
        assertEquals(1000, PreStrip.most(1920, 1000));
        assertEquals(300, PreStrip.most(300, 800));
    }
}
