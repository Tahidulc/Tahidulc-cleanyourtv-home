package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * The full-screen players' window (Live TV's, films', Two games', a highlight clip's): the picture right to the screen's
 * edges, under the camera's cutout too (the family, 3 Dec: "no black panel where the notch is"), and only the controls
 * kept clear of it. The window lays out in the cutout (short edges from Android 9, always from 11, as the players' theme
 * Theme.TvHome.Player says too), edge to edge with see-through bars, hidden until a swipe brings them for a moment
 * (hidden again on coming back, a small window closed included). The video's view is never padded: the cutout's and the
 * bars' insets go to the controls' overlays alone (controls()).
 */
public final class FullScreen {
    private FullScreen() {}

    /** Pure: the window's cutout mode on an Android version: always from 11 (30), short edges from 9 (28). */
    static int cutoutMode(int sdk) {
        if (sdk >= 30) return WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        if (sdk >= 28) return WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return 0;
    }

    /** The window laid out in the camera's cutout as well (cutoutMode), as its theme says too. */
    public static void intoCutout(Window w) {
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = cutoutMode(Build.VERSION.SDK_INT);
            w.setAttributes(lp);
        }
    }

    /** The window as a player wants it, before its views are made. */
    public static void enter(Activity a) {
        Window w = a.getWindow();
        intoCutout(w);
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        hideBars(a);
    }

    /** The status and navigation bars put away; a swipe from the edge brings them for a moment (immersive sticky). */
    public static void hideBars(Activity a) {
        Window w = a.getWindow();
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(w, w.getDecorView());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(WindowInsetsCompat.Type.systemBars());
    }

    /** What the controls keep clear of: the cutout and the bars (while they show), each side the larger. */
    public static Insets controls(WindowInsetsCompat ins) {
        return ins.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
    }

    /**
     * On root's insets, each overlay padded clear of the cutout and the bars (controls()); the video, and everything else
     * under root, gets nothing. Then whatever else wants them (and), and the insets passed on unchanged.
     */
    public static void padControls(View root, java.util.function.Consumer<WindowInsetsCompat> and, View... overlays) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, ins) -> {
            Insets s = controls(ins);
            for (View o : overlays) if (o != null) o.setPadding(s.left, s.top, s.right, s.bottom);
            if (and != null) and.accept(ins);
            return ins;
        });
    }
}
