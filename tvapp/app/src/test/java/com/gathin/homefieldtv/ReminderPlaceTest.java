package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Reminders;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;

/**
 * The reminder's card is always whole on the screen (a kick-off card was cut off at its left on a 98-inch TV): laid
 * out at 720p, 1080p and 4K, on screens smaller than the app's scale says (overscan, a size changed since), with long
 * titles and messages; inside its safe area (5 % in from each edge), its slide-in back to nothing, a game's title
 * kept clear of its picture. Invented clubs, programmes and channels.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ReminderPlaceTest {
    private static final ReminderCard.Face.Answer NONE = new ReminderCard.Face.Answer() {
        @Override public void ok() {}

        @Override public void close() {}

        @Override public void again() {}
    };

    @After public void after() {
        Exec.inline = false;
        Ui.init(RuntimeEnvironment.getApplication());
    }

    /** Screens {width, height} and the scale the app has for them: matching, and the scale out of step with the screen. */
    private static final float[][] SCREENS = {
            {1280, 720, 1280 / 1920f}, {1920, 1080, 1f}, {3840, 2160, 2f},
            // Overscanned or squeezed: the scale of a full 1080p screen on less of it.
            {1824, 1026, 1f}, {1280, 720, 1f}, {960, 540, 1f},
            // 4K's scale on a 1080p screen (a TV that changed its size after the app started).
            {1920, 1080, 2f}, {1366, 768, 1f}};

    private static void inside(String what, int sw, int sh, int l, int t, int r, int b) {
        float mx = sw * ReminderCard.SAFE, my = sh * ReminderCard.SAFE;
        assertTrue(what + ": left " + l + " inside " + mx, l >= mx - 0.5f);
        assertTrue(what + ": top " + t + " inside " + my, t >= my - 0.5f);
        assertTrue(what + ": right " + r + " inside " + (sw - mx), r <= sw - mx + 0.5f);
        assertTrue(what + ": bottom " + b + " inside " + (sh - my), b <= sh - my + 0.5f);
        assertTrue(what + ": not empty", r > l && b > t);
    }

    @Test public void placeKeepsTheCardInsideTheSafeAreaOnEveryScreen() {
        for (float[] s : SCREENS) {
            int sw = (int) s[0], sh = (int) s[1];
            for (int fullH : new int[]{Math.round(450 * s[2]), Math.round(560 * s[2]), Math.round(900 * s[2]), 5000}) {
                int[] at = ReminderCard.place(sw, sh, s[2], fullH);
                String what = sw + "x" + sh + " at " + s[2] + ", " + fullH + " tall";
                inside(what, sw, sh, at[0], at[1], at[0] + at[2], at[1] + at[3]);
                // The card keeps its shape when it is made smaller: its width and height by the same share.
                float k = at[2] / (ReminderCard.Face.W * s[2]);
                assertTrue(what + ": never wider than designed", k <= 1.0001f);
                assertEquals(what + ": its shape kept", fullH * k, at[3], 2f + fullH / (ReminderCard.Face.W * s[2]));
            }
        }
        // A 1080p TV as designed: the card at its full 800 px at the top right of the safe area.
        int[] at = ReminderCard.place(1920, 1080, 1f, 450);
        assertEquals(800, at[2]);
        assertEquals(450, at[3]);
        assertEquals(1920 - 96 - 800, at[0]);
        assertEquals(54, at[1]);
    }

    /** A game's card with a long title and message, laid out in its Stage at sw x sh with the scale s. */
    private static ReminderCard.Face laidOut(Context c, int sw, int sh, float s, String title) {
        Ui.s = s;
        long start = System.currentTimeMillis();
        Reminders.Reminder r = Reminders.Reminder.forGame("football:4040", "football", "Harbour Continental Champions Cup", "",
                title, start, "", "", "");
        ReminderCard.Face face = new ReminderCard.Face(c, r, NONE);
        ReminderCard.Stage stage = new ReminderCard.Stage(c, face);
        stage.measure(View.MeasureSpec.makeMeasureSpec(sw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(sh, View.MeasureSpec.EXACTLY));
        stage.layout(0, 0, sw, sh);
        return face;
    }

    @Test public void aKickOffCardWithALongTitleIsWholeOnEveryScreen() {
        Context app = RuntimeEnvironment.getApplication();
        ReminderCard.Looks.ready(app);
        String[] titles = {"Riverside Rovers v Harbour Athletic",
                "Kingsbridge Wanderers Football Club v Marlowe Harbour Athletic Association Reserves and Academy XI",
                "Wolverhamptonshireborough v Castleton"};
        for (float[] s : SCREENS) {
            int sw = (int) s[0], sh = (int) s[1];
            for (String t : titles) {
                ReminderCard.Face f = laidOut(app, sw, sh, s[2], t);
                String what = sw + "x" + sh + " at " + s[2] + ": " + t;
                inside(what, sw, sh, f.getLeft(), f.getTop(), f.getRight(), f.getBottom());
                // Its words wrap (an ellipsis only past three lines), none wider than the title's room, clear of the picture.
                android.text.StaticLayout l = f.titleLayout();
                float room = f.titleRoom(Ui.f(ReminderCard.Face.W));
                assertTrue(what + ": three lines at most", l.getLineCount() <= ReminderCard.Face.TITLE_LINES);
                for (int i = 0; i < l.getLineCount(); i++) {
                    // The line's words, its trailing space left out (StaticLayout counts it in getLineWidth).
                    CharSequence line = l.getText().subSequence(l.getLineStart(i), l.getLineEnd(i)).toString().trim();
                    float lw = l.getPaint().measureText(line, 0, line.length());
                    assertTrue(what + ": line " + i + " (" + lw + ") in its room " + room, lw <= room + 0.5f);
                }
                assertTrue(what + ": the title's room ends before the picture",
                        Ui.f(ReminderCard.Face.PAD) + room <= Ui.f(ReminderCard.Face.ART_L) - Ui.f(ReminderCard.Face.ART_GAP) + 0.5f);
                assertTrue(what + ": two lines of message at most", f.messageLines() <= ReminderCard.Face.MSG_LINES);
            }
        }
    }

    @Test public void theSlideInEndsWhereTheCardIs() {
        Context app = RuntimeEnvironment.getApplication();
        ReminderCard.Looks.ready(app);
        ReminderCard.Face f = laidOut(app, 1920, 1080, 1f, "Riverside Rovers v Harbour Athletic");
        ReminderCard.slideIn(f);
        assertTrue("starts to the right", f.getTranslationX() > 0f);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
        assertEquals(0f, f.getTranslationX(), 0.01f);
        assertEquals(1f, f.getAlpha(), 0.01f);
        // Cut short (the card answered at once): its slide is put back all the same.
        ReminderCard.slideIn(f);
        f.animate().cancel();
        assertEquals(0f, f.getTranslationX(), 0.01f);
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-land-mdpi") public void insideTheAppAt720p() {
        theCardInsideTheApp(1280, 720);
    }

    @Test public void insideTheAppAt1080p() {
        theCardInsideTheApp(1920, 1080);
    }

    @Test @Config(qualifiers = "w1920dp-h1080dp-land-xhdpi") public void insideTheAppAt4K() {
        theCardInsideTheApp(3840, 2160);
    }

    @Test @Config(qualifiers = "w960dp-h540dp-land-xhdpi") public void insideTheAppAt1080pOnADenserScreen() {
        theCardInsideTheApp(1920, 1080);
    }

    private static void theCardInsideTheApp(int sw, int sh) {
        Exec.inline = true;
        TvActivity a = Robolectric.buildActivity(TvActivity.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        long start = System.currentTimeMillis();
        Reminders.Reminder r = Reminders.Reminder.forGame("football:4041", "football", "Harbour League", "",
                "Kingsbridge Wanderers Football Club v Marlowe Harbour Athletic", start, "", "", "");
        ReminderCard.show(a, r);
        assertTrue(a.top() instanceof ReminderScreen);
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(sw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(sh, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, sw, sh);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
        ReminderCard.Stage stage = (ReminderCard.Stage) a.top().view();
        View f = stage.face;
        int[] on = new int[2];
        f.getLocationInWindow(on);
        int l = on[0] + Math.round(f.getTranslationX()), t = on[1];
        inside(sw + "x" + sh + " in the app", sw, sh, l, t, l + f.getWidth(), t + f.getHeight());
        assertEquals(0f, f.getTranslationX(), 0.01f);
        a.finish();
    }
}
