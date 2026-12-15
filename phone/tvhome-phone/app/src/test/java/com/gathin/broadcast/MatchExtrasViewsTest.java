package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * The extras' views, as both apps draw them: the ticker's strip drawn once for what it says (never a frame: its crawl is
 * the strip moved), the Up next card's picture drawn once a card, my team's confetti kept to the board's corner, never
 * the picture's centre, and a lighter-motion TV's celebration the glow alone. Made-up clubs.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class MatchExtrasViewsTest {
    private Context c;

    @Before public void setUp() {
        ScoreTicker.inline = true;
        c = RuntimeEnvironment.getApplication();
    }

    private static void lay(View v, int w, int h) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
    }

    @Test public void theTickersStripIsDrawnOnlyWhenWhatItSaysChanges() {
        ScoreTicker t = new ScoreTicker(c);
        lay(t, 1600, 75);
        int was = t.builds;
        ScoreTicker.Item a = new ScoreTicker.Item("1", "eng.1", "NOR", "MIL", 1, 0, ScoreTicker.LIVE, false, "34'");
        t.items(new ArrayList<>(Arrays.asList(a)));
        int once = t.builds;
        assertTrue(once > was);
        Bitmap b = Bitmap.createBitmap(1600, 75, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 5; i++) t.draw(new Canvas(b));
        t.items(new ArrayList<>(Arrays.asList(new ScoreTicker.Item("1", "eng.1", "NOR", "MIL", 1, 0, ScoreTicker.LIVE, false, "34'"))));
        assertEquals("the same words, nothing drawn again", once, t.builds);
        assertTrue(t.flash("1", "Halden", "35'"));
        assertTrue(t.flashing());
        assertFalse(t.flash("2", "", ""));
    }

    @Test public void theCardIsDrawnOnceACard() {
        UpNextCard card = new UpNextCard(c);
        lay(card, 603, 177);
        UpNextCard.Data d = new UpNextCard.Data();
        d.home = "Eastgate City";
        d.away = "Westport";
        d.time = "20:00";
        d.soon = "in 12 min";
        d.channel = "on this channel";
        card.set(d);
        int once = card.builds;
        Bitmap b = Bitmap.createBitmap(603, 177, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 5; i++) card.draw(new Canvas(b));
        assertEquals(once, card.builds);
    }

    @Test public void theConfettiKeepsOutOfThePicturesCentre() {
        float[] top = MyTeamMark.confettiArea(new Rect(96, 54, 640, 112), 1920, 1080);
        assertTrue("under a board at the top, above the centre", top[3] <= 1080 * 0.25f + 1);
        float[] low = MyTeamMark.confettiArea(new Rect(700, 960, 1220, 1026), 1920, 1080);
        assertTrue("over a board at the bottom, below the centre", low[1] >= 1080 * 0.75f - 1);
        assertTrue(MyTeamMark.low(new Rect(700, 960, 1220, 1026), 1080));
        assertFalse(MyTeamMark.low(new Rect(96, 54, 640, 112), 1080));
    }

    @Test public void theOkKeyIsDrawnRoundWithItsRing() {
        float d = OkKey.size(30f);
        assertEquals(39.6f, d, 0.01f);
        Bitmap b = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888);
        OkKey.draw(new Canvas(b), 30, 30, d, 0xFF121316, 0xFFFFFFFF);
        assertEquals("the key's dot", 0xFFFFFFFF, b.getPixel(30, 30));
        assertEquals("the key", 0xFF121316, b.getPixel(30, 22));
        assertTrue("the gap between the key and the ring", (b.getPixel(30, 16) >>> 24) < 0x40);
        assertEquals("the ring", 0xFF121316, b.getPixel(13, 33));
        assertEquals("nothing outside", 0, b.getPixel(2, 2));
    }

    @Test public void theTagAndTheCelebration() {
        MyTeamMark m = new MyTeamMark(c);
        lay(m, 1920, 1080);
        m.board(96, 54, 640, 112);
        m.team(0xFFE3263D, "Riverside", true);
        assertTrue(m.tagShown());
        Rect tag = m.tagRect();
        assertFalse("never over the board", Rect.intersects(tag, new Rect(96, 54, 640, 112)));
        assertEquals("lined up with a left-hand board's left edge", 96, tag.left);
        m.board(1480, 54, 1824, 112);
        assertEquals("and a right-hand board's right edge", 1824, m.tagRect().right);
        m.board(96, 54, 640, 112);
        tag = m.tagRect();
        m.lightMotion(true);
        m.celebrate();
        assertTrue(m.celebrating());
        assertEquals(1, m.celebrations);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        m.draw(new Canvas(b));
        // the picture's centre untouched
        assertEquals(0, b.getPixel(960, 540));
        m.stopCelebrating();
        assertFalse(m.celebrating());
        m.team(0xFFE3263D, "Riverside", false);
        assertFalse(m.tagShown());
    }
}
