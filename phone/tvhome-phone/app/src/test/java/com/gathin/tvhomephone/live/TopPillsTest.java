package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.widget.ImageButton;

import com.gathin.tvhomephone.glass.Glass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Live TV's top bar of two pills (TopPills): both there, each icon doing its own thing, a long playlist name ending in
 * "…" before the icons on a 360dp phone, the pills keeping their own widths on a tablet, and white legible on the pills'
 * fill over a white ground as well as a black one.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w360dp-h780dp-xxhdpi")
public class TopPillsTest {
    private static final class Record implements TopPills.Actions {
        final List<String> done = new ArrayList<>();

        @Override public void playlist(View anchor) { done.add("playlist"); }

        @Override public void history() { done.add("history"); }

        @Override public void search() { done.add("search"); }

        @Override public void toggleView() { done.add("view"); }

        @Override public void cast() { done.add("cast"); }

        @Override public void more(View anchor) { done.add("more"); }
    }

    private static Context ctx() {
        return RuntimeEnvironment.getApplication();
    }

    private static int dp(float v) {
        return Math.round(v * ctx().getResources().getDisplayMetrics().density);
    }

    private static TopPills laid(TopPills p, int widthDp) {
        int w = dp(widthDp);
        p.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        p.layout(0, 0, w, p.getMeasuredHeight());
        return p;
    }

    @Test
    public void bothPillsAreThereFiftySixHighAndRound() {
        TopPills p = laid(new TopPills(ctx(), new Record()), 360);
        p.setName("Sanctuary", "Sanctuary. Choose which playlist");
        laid(p, 360);
        assertEquals(2, p.getChildCount());
        assertEquals(View.VISIBLE, p.left.getVisibility());
        assertEquals(View.VISIBLE, p.right.getVisibility());
        assertEquals(dp(56), p.left.getHeight());
        assertEquals(dp(56), p.right.getHeight());
        assertEquals(p.left.getTop(), p.right.getTop());
        assertEquals(dp(TopPills.MARGIN_NARROW_DP), p.left.getLeft());
        assertEquals(dp(360) - dp(TopPills.MARGIN_NARROW_DP), p.right.getRight());
        assertEquals(5, p.right.getChildCount());
        assertEquals("Sanctuary", p.name.getText().toString());
        assertEquals("Sanctuary. Choose which playlist", p.left.getContentDescription().toString());
        assertTrue(p.left.isClickable());
        assertNotNull(p.left.getBackground());
        assertNotNull(p.right.getBackground());
    }

    @Test
    public void everyIconIsAFortyFourDpTargetWithItsWords() {
        TopPills p = laid(new TopPills(ctx(), new Record()), 360);
        ImageButton[] icons = {p.history, p.search, p.view, p.cast, p.more};
        String[] words = {"Recently watched", "Search channels", "Now and Next list", "Cast", "More"};
        for (int i = 0; i < icons.length; i++) {
            assertEquals(icons[i], p.right.getChildAt(i));
            assertTrue(icons[i].getWidth() >= dp(44));
            assertTrue(icons[i].getHeight() >= dp(44));
            assertEquals(words[i], icons[i].getContentDescription().toString());
            assertNotNull(icons[i].getDrawable());
        }
        // Evenly spaced: each as wide as the others.
        for (ImageButton b : icons) assertEquals(icons[0].getWidth(), b.getWidth());
    }

    @Test
    public void eachIconDoesItsOwnThing() {
        Record r = new Record();
        TopPills p = laid(new TopPills(ctx(), r), 360);
        p.history.performClick();
        p.search.performClick();
        p.view.performClick();
        p.cast.performClick();
        p.more.performClick();
        p.left.performClick();
        assertEquals(Arrays.asList("history", "search", "view", "cast", "more", "playlist"), r.done);
    }

    @Test
    public void aLongNameEndsInAnEllipsisBeforeTheIconsOnA360dpPhone() {
        TopPills p = new TopPills(ctx(), new Record());
        String longName = "The Sanctuary Family Sports and Films Collection";
        p.setName(longName, longName);
        laid(p, 360);
        assertTrue(p.left.getRight() + dp(TopPills.GAP_DP) <= p.right.getLeft());
        assertTrue(p.name.getRight() <= p.left.getWidth());
        Layout l = p.name.getLayout();
        assertNotNull(l);
        assertTrue(l.getEllipsisCount(0) > 0);
        assertEquals(1, p.name.getLineCount());
        // The right pill keeps every icon whole.
        assertEquals(dp(360) - dp(TopPills.MARGIN_NARROW_DP), p.right.getRight());
    }

    @Test
    public void aShortNameIsNotCutAndThePillHugsIt() {
        TopPills p = new TopPills(ctx(), new Record());
        p.setName("TV", "TV");
        laid(p, 360);
        assertEquals(0, p.name.getLayout().getEllipsisCount(0));
        assertTrue(p.right.getLeft() - p.left.getRight() > dp(24));
    }

    @Test
    public void theMarginsAreAboutTwentyDp() {
        assertEquals(20, TopPills.marginDp(true, 900));
        assertEquals(16, TopPills.marginDp(false, 411));
        assertEquals(16, TopPills.marginDp(false, 393));
        assertEquals(12, TopPills.marginDp(false, 360));
    }

    @Test
    @Config(qualifiers = "w900dp-h600dp-xhdpi")
    public void onATabletThePillsKeepTheirOwnWidths() {
        TopPills p = new TopPills(ctx(), new Record());
        String longName = "The Sanctuary Family Sports and Films Collection, every channel of it, and more besides";
        p.setName(longName, longName);
        laid(p, 900);
        assertTrue(p.left.getWidth() <= dp(TopPills.MAX_LEFT_DP));
        assertTrue(p.right.getWidth() < dp(320));
        assertEquals(p.left.getTop(), p.right.getTop());
        assertEquals(dp(TopPills.MARGIN_TABLET_DP), p.left.getLeft());
        assertTrue(p.right.getLeft() - p.left.getRight() > dp(200));
        for (ImageButton b : new ImageButton[]{p.history, p.search, p.view, p.cast, p.more}) assertTrue(b.getWidth() >= dp(48));
    }

    @Test
    public void somethingBetweenThePillsTakesTheRoomLeft() {
        TopPills p = new TopPills(ctx(), new Record());
        p.setName("Sanctuary", "Sanctuary");
        View middle = new View(ctx());
        p.setMiddle(middle);
        laid(p, 800);
        assertEquals(3, p.getChildCount());
        assertEquals(p.left.getRight() + dp(TopPills.GAP_DP), middle.getLeft());
        assertEquals(p.right.getLeft() - dp(TopPills.GAP_DP), middle.getRight());
        p.setMiddle(null);
        assertEquals(2, p.getChildCount());
    }

    @Test
    public void whiteReadsOnThePillOverAnyGround() {
        for (int ground : new int[]{0xFFFFFFFF, 0xFF000000, 0xFFE0C040, 0xFF4A0E1A, 0xFF7FD0FF}) {
            int fill = over(Glass.PILL_TINT, ground);
            assertTrue("ground " + Integer.toHexString(ground), contrast(0xFFFFFFFF, fill) >= 4.5);
        }
        // Translucent: the ground shows through a little.
        assertFalse((Glass.PILL_TINT >>> 24) == 0xFF);
    }

    private static int over(int top, int under) {
        float a = (top >>> 24) / 255f;
        int r = Math.round(((top >> 16) & 255) * a + ((under >> 16) & 255) * (1 - a));
        int g = Math.round(((top >> 8) & 255) * a + ((under >> 8) & 255) * (1 - a));
        int b = Math.round((top & 255) * a + (under & 255) * (1 - a));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static double lum(int c) {
        double[] v = new double[3];
        int[] ch = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
        for (int i = 0; i < 3; i++) {
            double s = ch[i] / 255.0;
            v[i] = s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    private static double contrast(int a, int b) {
        double la = lum(a), lb = lum(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }
}
