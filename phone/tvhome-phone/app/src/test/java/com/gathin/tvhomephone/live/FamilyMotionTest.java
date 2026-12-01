package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.gathin.tvhomephone.glass.Motion;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * The family's animations in Live TV (glass/Motion): P1 the swipe to the next channel, P2 the pull to refresh with its
 * tuning dial, P3 the scoreboard's menu as a sheet, P5 the tablet's programme growing into the player. Each one's
 * trigger and where it ends, the same at once with Remove animations on, and the picture's other gestures (a double tap,
 * the hold and the board's layer over the touch) as they were.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FamilyMotionTest {
    @After public void phoneAsItIs() {
        Motion.forced = null;
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    private static void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    /** A screen of the phone's size with a frame to put things on. */
    private static FrameLayout screen(int wDp, int hDp) {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(a);
        a.setContentView(root, new FrameLayout.LayoutParams(Ui.dp(a, wDp), Ui.dp(a, hDp)));
        lay(root, wDp, hDp);
        return root;
    }

    private static void lay(View v, int wDp, int hDp) {
        Context c = v.getContext();
        v.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(c, wDp), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Ui.dp(c, hDp), View.MeasureSpec.EXACTLY));
        v.layout(0, 0, Ui.dp(c, wDp), Ui.dp(c, hDp));
    }

    // ---- the timings and curves -----------------------------------------------------------------------------------

    @Test public void theMockUpsPhasesRunAtTheirPaceAndTheTabletsGrowIsTheAskedFor() {
        assertEquals(450, Motion.ms(1f));
        assertEquals(450, GuideMorph.GROW_MS);
        assertEquals(50, OverlayMenu.ROW_GAP_MS);
        // the curves overshoot where the mock-ups' do, and the swipe's out doesn't
        assertTrue(peak(Motion.BOUNCE) > 1.02f);
        assertTrue(peak(Motion.SHEET) > 1.03f);
        assertTrue(peak(Motion.SPRING) > 1.005f);
        assertTrue(peak(Motion.POP) > 1.05f);
        assertEquals(1f, peak(Motion.OUT), 0.001f);
    }

    private static float peak(android.view.animation.Interpolator i) {
        float most = 0;
        for (int k = 0; k <= 100; k++) most = Math.max(most, i.getInterpolation(k / 100f));
        return most;
    }

    @Test public void removeAnimationsIsReadFromThePhone() {
        android.provider.Settings.Global.putFloat(context().getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        assertTrue(Motion.reduced(context()));
        android.provider.Settings.Global.putFloat(context().getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        assertFalse(Motion.reduced(context()));
    }

    // ---- P1: swipe to the next channel ------------------------------------------------------------------------------

    @Test public void p1ThePictureLeavesTheWayTheFingerWentAndComesBackInPlace() {
        assertEquals(-1, SwipeMotion.outSign(ChannelSwipe.NEXT));
        assertEquals(1, SwipeMotion.outSign(ChannelSwipe.PREVIOUS));
        FrameLayout root = screen(390, 219);
        View picture = new View(root.getContext()), veil = new View(root.getContext());
        root.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        root.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        veil.setVisibility(View.GONE);
        SwipeMotion.slide(picture, veil, ChannelSwipe.NEXT, 1000);
        assertEquals(View.VISIBLE, veil.getVisibility());
        idle(SwipeMotion.IN_MS * 3);
        assertEquals(0f, picture.getTranslationX(), 0.5f);
        assertEquals(1f, picture.getScaleX(), 0.001f);
        assertEquals(View.GONE, veil.getVisibility());
    }

    @Test public void p1WithRemoveAnimationsThePictureNeverMoves() {
        Motion.forced = true;
        FrameLayout root = screen(390, 219);
        View picture = new View(root.getContext()), veil = new View(root.getContext());
        root.addView(picture);
        root.addView(veil);
        SwipeMotion.slide(picture, veil, ChannelSwipe.PREVIOUS, 1000);
        assertEquals(0f, picture.getTranslationX(), 0f);
        assertEquals(1f, picture.getScaleX(), 0f);
        assertEquals(View.GONE, veil.getVisibility());
    }

    @Test public void p1TheNewChannelsLogoAndNameRiseInAtTheFootAndGo() {
        FrameLayout root = screen(390, 219);
        SwipeMotion.Badge b = new SwipeMotion.Badge(root.getContext());
        root.addView(b, new FrameLayout.LayoutParams(-2, -2));
        Channel ch = new Channel("x:104", "News 24", "UK | News", "", "http://example.invalid/104", "", "", "", 104);
        b.show(ch, 104);
        assertEquals("104 · News 24", b.words().toString());
        assertEquals(View.VISIBLE, b.getVisibility());
        assertTrue(b.getTranslationY() > 0);
        idle(SwipeMotion.BADGE_DELAY_MS + SwipeMotion.BADGE_IN_MS + 50);
        assertEquals(1f, b.getAlpha(), 0.01f);
        assertEquals(0f, b.getTranslationY(), 0.5f);
        idle(SwipeMotion.BADGE_STAY_MS + SwipeMotion.BADGE_OUT_MS + 100);
        assertEquals(View.GONE, b.getVisibility());
        assertEquals("News 24", SwipeMotion.words("News 24", 0));
    }

    /** The picture's touch, as the player has it: what each gesture reached. */
    private static final class Heard implements Gestures.Callback {
        final List<String> got = new ArrayList<>();

        @Override public void onTap() { got.add("tap"); }

        @Override public void onDoubleTap() { got.add("double"); }

        @Override public void onPinch(float scale) { got.add("pinch"); }

        @Override public void onPinchEnd(float scale) { }

        @Override public void onSwipe(int direction) { got.add("swipe" + direction); }

        @Override public boolean onFling(float startX, float width, float dx, float dy, float vx, float vy, long ms) {
            float density = RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
            int d = ChannelSwipe.direction(startX, width, dx, dy, vx, vy, ms, density);
            if (d == ChannelSwipe.NONE) return false;
            got.add(d == ChannelSwipe.NEXT ? "next" : "previous");
            return true;
        }
    }

    private static void touch(View v, Gestures g, int action, long down, long at, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, at, action, x, y, 0);
        g.onTouch(v, e);
        e.recycle();
    }

    @Test public void p1ASwipeChangesChannelAndADoubleTapAndAHoldStayTheirs() {
        FrameLayout root = screen(390, 219);
        View pic = new View(root.getContext());
        root.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        lay(root, 390, 219);
        Heard heard = new Heard();
        Gestures g = new Gestures(root.getContext(), heard, 48);
        float w = pic.getWidth(), y = pic.getHeight() / 2f;
        // a quick swipe to the left across the middle: the next channel
        long t = SystemClock.uptimeMillis();
        touch(pic, g, MotionEvent.ACTION_DOWN, t, t, w * 0.7f, y);
        for (int i = 1; i <= 5; i++) touch(pic, g, MotionEvent.ACTION_MOVE, t, t + i * 16, w * 0.7f - i * w * 0.09f, y);
        touch(pic, g, MotionEvent.ACTION_UP, t, t + 96, w * 0.25f, y);
        idle(400);
        assertEquals(List.of("next"), heard.got);
        // a double tap in the middle: the picture's size, never a change of channel
        heard.got.clear();
        t = SystemClock.uptimeMillis();
        touch(pic, g, MotionEvent.ACTION_DOWN, t, t, w / 2, y);
        touch(pic, g, MotionEvent.ACTION_UP, t, t + 40, w / 2, y);
        touch(pic, g, MotionEvent.ACTION_DOWN, t + 120, t + 120, w / 2, y);
        touch(pic, g, MotionEvent.ACTION_UP, t + 120, t + 160, w / 2, y);
        idle(400);
        assertEquals(List.of("double"), heard.got);
        // a finger held still and let go: no swipe, no change of channel
        heard.got.clear();
        t = SystemClock.uptimeMillis();
        touch(pic, g, MotionEvent.ACTION_DOWN, t, t, w / 2, y);
        idle(900);
        touch(pic, g, MotionEvent.ACTION_UP, t, t + 900, w / 2, y);
        idle(400);
        assertFalse(heard.got.contains("next"));
        assertFalse(heard.got.contains("previous"));
    }

    @Test public void p1TheBoardsStillGoOverTheTouchLayerWithTheVeilUnderIt() {
        FrameLayout root = screen(390, 844);
        Context c = root.getContext();
        root.addView(new View(c));      // the picture
        root.addView(new View(c));      // the veil
        View layer = new View(c);
        layer.setTag(Gestures.LAYER);
        root.addView(layer);
        root.addView(new View(c));      // the subtitles
        assertEquals(3, Gestures.over(root, 1));
        View board = new View(c);
        root.addView(board, Gestures.over(root, 1));
        assertSame(board, root.getChildAt(root.indexOfChild(layer) + 1));
    }

    // ---- P2: pull to refresh with a tuning dial ---------------------------------------------------------------------

    @Test public void p2ThePullFollowsAtHalfPaceAndOnlyPastTheThresholdRefreshes() {
        assertEquals(0f, TuningPull.travel(-10, 500), 0f);
        assertEquals(50f, TuningPull.travel(100, 500), 0.01f);
        assertTrue(TuningPull.travel(5000, 500) <= 500f);
        assertFalse(TuningPull.triggers(95, 96));
        assertTrue(TuningPull.triggers(96, 96));
        assertEquals("Tuning your playlist · 25,044 channels", TuningPull.line(context(), 25_044));
    }

    private static final class FakePlaylist implements TuningPull.Refresher {
        IntConsumer pending;
        int asked;

        @Override public void refresh(IntConsumer done) {
            asked++;
            pending = done;
        }

        @Override public int count() { return 25_044; }
    }

    @Test public void p2ItSpinsWhileThePlaylistIsReadThenSpringsBack() {
        FrameLayout root = screen(390, 844);
        TuningPull pull = new TuningPull(root.getContext());
        View list = new View(root.getContext());
        pull.addView(list, new FrameLayout.LayoutParams(-1, -1));
        root.addView(pull, new FrameLayout.LayoutParams(-1, -1));
        FakePlaylist p = new FakePlaylist();
        pull.setRefresher(p);
        pull.start();
        assertTrue(pull.refreshing());
        assertEquals(1, p.asked);
        idle(1200);
        float hold = Ui.dp(root.getContext(), TuningPull.HOLD_DP);
        assertEquals(hold, pull.pulled(), 1f);
        assertEquals(hold, list.getTranslationY(), 1f);
        assertEquals(1f, pull.head().getAlpha(), 0.01f);
        p.pending.accept(25_100);
        idle(TuningPull.LEAST_SPIN_MS + TuningPull.BACK_MS + 200);
        assertFalse(pull.refreshing());
        assertEquals(0f, pull.pulled(), 0.5f);
        assertEquals(0f, list.getTranslationY(), 0.5f);
        assertEquals(0f, pull.head().getAlpha(), 0.01f);
    }

    @Test public void p2WithRemoveAnimationsItWaitsInPlaceAndComesBackAtOnce() {
        Motion.forced = true;
        FrameLayout root = screen(390, 844);
        TuningPull pull = new TuningPull(root.getContext());
        View list = new View(root.getContext());
        pull.addView(list);
        root.addView(pull, new FrameLayout.LayoutParams(-1, -1));
        FakePlaylist p = new FakePlaylist();
        pull.setRefresher(p);
        pull.start();
        assertEquals(Ui.dp(root.getContext(), TuningPull.HOLD_DP), list.getTranslationY(), 1f);
        p.pending.accept(-1);
        idle(10);
        assertEquals(0f, list.getTranslationY(), 0f);
        assertFalse(pull.refreshing());
    }

    // ---- P3: the scoreboard's menu as a sheet -----------------------------------------------------------------------

    private static OverlayMenu sheet(FrameLayout root, AtomicInteger closed) {
        OverlayMenu m = new OverlayMenu(root.getContext(), root, OverlayMenu.BOARD, "Scoreboard", "NGT 1–0 CAS", () -> null,
                new OverlayMenu.Host() {
                    @Override public boolean tappedAt(float x, float y) { return false; }

                    @Override public void closed(OverlayMenu gone) { closed.incrementAndGet(); }
                });
        m.fill(x -> {
            for (int i = 0; i < 6; i++) x.body.addView(new View(root.getContext()), new LinearLayout.LayoutParams(-1, Ui.dp(root.getContext(), 54)));
        });
        return m;
    }

    @Test public void p3TheSheetSpringsUpOverADimmedPictureItsRowsInTurn() {
        FrameLayout root = screen(390, 844);
        AtomicInteger closed = new AtomicInteger();
        OverlayMenu m = sheet(root, closed);
        m.show(0, 0);
        lay(root, 390, 844);
        idle(20);
        assertTrue(m.sheet());
        View catcher = root.getChildAt(root.indexOfChild(m.panel) - 1);
        assertTrue(catcher.getBackground() != null);
        View last = m.body.getChildAt(5);
        idle(OverlayMenu.SHEET_MS + 600);
        assertEquals(0f, m.panel.getTranslationY(), 0.5f);
        assertEquals(1f, catcher.getAlpha(), 0.01f);
        assertEquals(1f, last.getAlpha(), 0.01f);
        assertEquals(0f, last.getTranslationY(), 0.5f);
        // a tap outside it: it slides back down and goes
        m.close();
        idle(OverlayMenu.DOWN_MS + 100);
        assertEquals(1, closed.get());
        assertEquals(-1, root.indexOfChild(m.panel));
        assertEquals(-1, root.indexOfChild(catcher));
    }

    @Test public void p3ADragDownClosesItAndAShortOneSpringsBack() {
        float d = context().getResources().getDisplayMetrics().density;
        assertTrue(OverlayMenu.dismisses(200, 600, 0, d));
        assertFalse(OverlayMenu.dismisses(60, 600, 0, d));
        assertTrue(OverlayMenu.dismisses(30, 600, 2000 * d, d));
        assertFalse(OverlayMenu.dismisses(2, 600, 2000 * d, d));
    }

    @Test public void p3WithRemoveAnimationsItIsJustThereAndJustGone() {
        Motion.forced = true;
        FrameLayout root = screen(390, 844);
        AtomicInteger closed = new AtomicInteger();
        OverlayMenu m = sheet(root, closed);
        m.show(0, 0);
        lay(root, 390, 844);
        idle(20);
        assertEquals(0f, m.panel.getTranslationY(), 0f);
        assertEquals(1f, m.panel.getAlpha(), 0f);
        assertEquals(1f, m.body.getChildAt(5).getAlpha(), 0f);
        m.close();
        assertEquals(-1, root.indexOfChild(m.panel));
    }

    // ---- P5: the programme grows into the player --------------------------------------------------------------------

    @Test public void p5TheCellGrowsIntoThePlayersPlaceAndBackIntoTheCell() {
        assertEquals(0xFF000000, GuideMorph.mix(0xFFFFFFFF, 1f));
        assertEquals(15, GuideMorph.lerp(10, 20, 0.5f));
        FrameLayout root = screen(1280, 800);
        Context c = root.getContext();
        Rect cell = new Rect(Ui.dp(c, 268), Ui.dp(c, 336), Ui.dp(c, 698), Ui.dp(c, 412));
        Rect player = new Rect(0, 0, root.getWidth(), root.getHeight());
        GuideMorph m = new GuideMorph(c, 0xFF3A1C14, "20:00 – 22:00", "The Lantern House");
        boolean[] done = new boolean[1];
        m.grow(root, cell, player, 0f, () -> done[0] = true);
        assertEquals(cell.width(), m.getWidth());
        assertEquals(Ui.dp(c, GuideMorph.CELL_RADIUS_DP), m.radiusNow(), 0.5f);
        idle(GuideMorph.GROW_MS);
        assertTrue(done[0]);
        assertEquals(player, new Rect(m.getLeft(), m.getTop(), m.getRight(), m.getBottom()));
        assertEquals(0f, m.radiusNow(), 0.01f);
        assertEquals(0f, m.words().getAlpha(), 0.01f);
        // Back: into the cell, then gone
        m.shrink(cell, null);
        idle(GuideMorph.GROW_MS + 20);
        assertEquals(cell, new Rect(m.getLeft(), m.getTop(), m.getRight(), m.getBottom()));
        idle(GuideMorph.FADE_MS + GuideMorph.WORDS_MS + 100);
        assertNull(m.getParent());
    }

    @Test public void p5TheGuideKnowsTheCardTapped() {
        GuideGrid.State st = new GuideGrid.State(context(), true);
        assertNotNull(st.tapped);
        assertTrue(st.tapped.isEmpty());
    }
}
