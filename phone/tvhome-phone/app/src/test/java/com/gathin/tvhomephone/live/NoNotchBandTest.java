package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.TypedArray;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;

import com.gathin.tvhomephone.MainActivity;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.sports.ClipPlayerActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;

/**
 * No black band where the camera's notch is (the family, 3 Dec): every full-screen player's window lays out in the cutout
 * (short edges, always from Android 11), in its theme and at run time, edge to edge with the bars away; the picture is
 * never padded for the cutout, only the controls over it; and the main screen's ground goes under the cutout too.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w852dp-h393dp-land-xxhdpi")
public class NoNotchBandTest {
    private static final Class<?>[] PLAYERS = {PlayerActivity.class, VodPlayerActivity.class, TwoGamesActivity.class,
            ClipPlayerActivity.class};

    /** A landscape phone's insets: the cutout down the left, the navigation bar at the right (hidden bars say 0 top). */
    private static WindowInsets notch() {
        return new WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(96, 0, 0, 0))
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 0, 66, 0))
                .build().toWindowInsets();
    }

    @Test public void theCutoutModeByVersion() {
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, FullScreen.cutoutMode(30));
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, FullScreen.cutoutMode(35));
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, FullScreen.cutoutMode(28));
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, FullScreen.cutoutMode(29));
    }

    @Test public void everyPlayersThemeLaysOutInTheCutout() throws Exception {
        for (Class<?> k : PLAYERS) {
            ActivityInfo ai = RuntimeEnvironment.getApplication().getPackageManager()
                    .getActivityInfo(new android.content.ComponentName(RuntimeEnvironment.getApplication(), k), 0);
            assertEquals(k.getSimpleName(), R.style.Theme_TvHome_Player, ai.getThemeResource());
        }
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, themeMode(R.style.Theme_TvHome_Player));
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, themeMode(R.style.Theme_TvHome_Edge));
        ActivityInfo main = RuntimeEnvironment.getApplication().getPackageManager()
                .getActivityInfo(new android.content.ComponentName(RuntimeEnvironment.getApplication(), MainActivity.class), 0);
        assertEquals(R.style.Theme_TvHome_Edge, main.getThemeResource());
    }

    @Test @Config(sdk = 29) public void shortEdgesOnAndroid9And10() {
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, themeMode(R.style.Theme_TvHome_Player));
        Activity a = Robolectric.buildActivity(Activity.class).create().get();
        FullScreen.enter(a);
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, a.getWindow().getAttributes().layoutInDisplayCutoutMode);
    }

    private static int themeMode(int style) {
        TypedArray t = RuntimeEnvironment.getApplication().obtainStyledAttributes(style, new int[]{android.R.attr.windowLayoutInDisplayCutoutMode});
        try {
            return t.getInt(0, -1);
        } finally {
            t.recycle();
        }
    }

    @Test public void eachPlayersWindowIsInTheCutoutAtRunTime() {
        android.content.Context app = RuntimeEnvironment.getApplication();
        Intent[] intents = {
                new Intent(app, PlayerActivity.class).putExtra(PlayerActivity.EXTRA_KEY, "x:none"),
                new Intent(app, VodPlayerActivity.class).putExtra("url", "https://films.invalid/one.mp4").putExtra("title", "One"),
                new Intent(app, TwoGamesActivity.class),
                new Intent(app, ClipPlayerActivity.class).putExtra("url", "https://clips.invalid/one.mp4").putExtra("title", "One"),
        };
        for (Intent i : intents) {
            ActivityController<?> ac = Robolectric.buildActivity(activityClass(i), i);
            Activity a = (Activity) ac.create().get();
            String name = a.getClass().getSimpleName();
            assertEquals(name, WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, a.getWindow().getAttributes().layoutInDisplayCutoutMode);
            assertEquals(name, android.graphics.Color.TRANSPARENT, a.getWindow().getStatusBarColor());
            assertEquals(name, android.graphics.Color.TRANSPARENT, a.getWindow().getNavigationBarColor());
            ac.destroy();
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Activity> activityClass(Intent i) {
        try {
            return (Class<? extends Activity>) Class.forName(i.getComponent().getClassName());
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    // ---- the picture under the cutout, the controls clear of it -----------------------------------------------------------

    @Test public void onlyTheControlsAreInsetNeverThePicture() {
        android.content.Context c = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(c);
        View video = new View(c), controls = new FrameLayout(c);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1));
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));
        FullScreen.padControls(root, null, controls);
        root.dispatchApplyWindowInsets(notch());
        assertEquals(0, video.getPaddingLeft() + video.getPaddingTop() + video.getPaddingRight() + video.getPaddingBottom());
        assertEquals(96, controls.getPaddingLeft());
        assertEquals(66, controls.getPaddingRight());
    }

    @Test public void theFilmPlayersVideoFillsUnderTheCutoutAndItsControlsDont() throws Exception {
        Intent i = new Intent(RuntimeEnvironment.getApplication(), VodPlayerActivity.class)
                .putExtra("url", "https://films.invalid/one.mp4").putExtra("title", "One");
        ActivityController<VodPlayerActivity> ac = Robolectric.buildActivity(VodPlayerActivity.class, i).create();
        VodPlayerActivity a = ac.get();
        FrameLayout root = (FrameLayout) field(a, "root");
        root.dispatchApplyWindowInsets(notch());
        View video = (View) field(a, "view"), glass = (View) field(a, "glass");
        assertNoPadding(video);
        assertEquals(-1, video.getLayoutParams().width);
        assertEquals(-1, video.getLayoutParams().height);
        assertEquals(96, glass.getPaddingLeft());
        assertEquals(66, glass.getPaddingRight());
        ac.destroy();
    }

    @Test public void liveTvsFullScreenPictureFillsUnderTheCutout() throws Exception {
        Intent i = new Intent(RuntimeEnvironment.getApplication(), PlayerActivity.class).putExtra(PlayerActivity.EXTRA_KEY, "x:none");
        ActivityController<PlayerActivity> ac = Robolectric.buildActivity(PlayerActivity.class, i).create();
        PlayerActivity a = ac.get();
        FrameLayout root = (FrameLayout) field(a, "root");
        root.dispatchApplyWindowInsets(notch());
        View video = (View) field(a, "video"), top = (View) field(a, "top");
        assertNoPadding(video);
        assertEquals(0, ((FrameLayout.LayoutParams) video.getLayoutParams()).leftMargin);
        assertEquals(96, ((FrameLayout.LayoutParams) top.getLayoutParams()).leftMargin);
        ac.destroy();
    }

    @Test public void twoGamesPicturesFillUnderTheCutoutAndTheBarDoesnt() throws Exception {
        ActivityController<TwoGamesActivity> ac = Robolectric.buildActivity(TwoGamesActivity.class).create();
        TwoGamesActivity a = ac.get();
        FrameLayout root = (FrameLayout) field(a, "root");
        root.dispatchApplyWindowInsets(notch());
        assertNoPadding((View) field(a, "stage"));
        assertTrue(((View) field(a, "bar")).getPaddingLeft() >= 96);
        ac.destroy();
    }

    private static void assertNoPadding(View v) {
        assertEquals(0, v.getPaddingLeft());
        assertEquals(0, v.getPaddingTop());
        assertEquals(0, v.getPaddingRight());
        assertEquals(0, v.getPaddingBottom());
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
