package com.gathin.broadcast;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Window;

import java.util.function.BooleanSupplier;

/**
 * Button sounds (Settings' Button sounds, on as the app comes): the family's own click (broadcast/sfx/button-click.ogg)
 * as OK is pressed on the remote or something is tapped on the phone, and their back sound (button-back.ogg) as Back is
 * pressed or swiped. One SoundPool of two streams, loaded as the first screen opens (one asked for while it still loads
 * plays once loaded, as Sfx's). Played as the system's own sounds are (sonification, no audio focus), so a playing
 * programme is never ducked or paused under them. Hooked once for every screen of the app (install): each activity's
 * window passes its keys here, and its touches to the app's own hook (the phone's taps).
 */
public final class ButtonSound {
    private ButtonSound() { }

    private static final String TAG = "ButtonSound";
    /** What a key or a tap sounds: nothing, the click, the back sound. */
    public static final int NONE = 0, CLICK = 1, BACK = 2;
    static final String[] FILES = {null, "button-click", "button-back"};
    /** The switch in Settings, and as the app comes. */
    public static final String KEY = "button_sounds";
    public static final boolean DEFAULT_ON = true;
    /** How loud: on the TV (whose sounds go with the programme's volume) about the pop-ups' tab swish there. */
    public static final float GAIN = 0.6f;
    /** The same sound twice within this is one press (a tap the app sounds itself as well as the hook). */
    static final long AGAIN_MS = 80;
    /** One asked for while it loads is still played this long after. */
    static final long PENDING_MS = 600;

    /** Whether they play: Settings' switch, read as each screen opens and set as it is flipped. */
    public static volatile boolean on = DEFAULT_ON;

    private static SoundPool pool;
    private static final int[] ids = new int[FILES.length];
    private static final boolean[] loaded = new boolean[FILES.length];
    private static final long[] lastAt = new long[FILES.length];
    private static int pending = NONE;
    private static long pendingAt;

    /** Pure: the remote's OK keys. */
    public static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                || code == KeyEvent.KEYCODE_BUTTON_A;
    }

    /** Pure: the Back keys (the remote's, a keyboard's Escape, a game pad's B; the phone's back swipe comes as Back). */
    public static boolean isBack(int code) {
        return code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B;
    }

    /** Pure: what a key sounds: only as it goes down, never as it is held (repeats) or let go. */
    public static int forKey(int action, int code, int repeat) {
        if (action != KeyEvent.ACTION_DOWN || repeat != 0) return NONE;
        if (isOk(code)) return CLICK;
        if (isBack(code)) return BACK;
        return NONE;
    }

    /** A key on its way to a screen: its sound, if it has one and the sounds are on. */
    public static void key(KeyEvent e) {
        if (!on || e == null) return;
        int s = forKey(e.getAction(), e.getKeyCode(), e.getRepeatCount());
        if (s != NONE) play(s);
    }

    /** Both sounds loaded now, ahead of the first press. Main thread. */
    public static synchronized void warm(Context c) {
        if (pool != null) return;
        pool = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        pool.setOnLoadCompleteListener((p, id, status) -> {
            synchronized (ButtonSound.class) {
                for (int i = 1; i < ids.length; i++) {
                    if (ids[i] != id) continue;
                    loaded[i] = status == 0;
                    if (loaded[i] && pending == i && SystemClock.uptimeMillis() - pendingAt <= PENDING_MS) {
                        p.play(id, GAIN, GAIN, 1, 0, 1f);
                    }
                    if (pending == i) pending = NONE;
                }
            }
        });
        for (int i = 1; i < FILES.length; i++) {
            try (AssetFileDescriptor fd = c.getApplicationContext().getAssets().openFd("broadcast/sfx/" + FILES[i] + ".ogg")) {
                ids[i] = pool.load(fd, 1);
            } catch (Exception e) {
                ids[i] = 0;
                Log.w(TAG, "no " + FILES[i] + ": " + e);
            }
        }
    }

    /** CLICK or BACK now (nothing with the sounds off, before warm, or the same one again at once). */
    public static synchronized void play(int which) {
        if (!on || pool == null || which <= NONE || which >= FILES.length || ids[which] == 0) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastAt[which] < AGAIN_MS) return;
        lastAt[which] = now;
        // a click straight after Back (or the other way) is the same press: one sound
        int other = which == CLICK ? BACK : CLICK;
        if (now - lastAt[other] < AGAIN_MS) return;
        if (!loaded[which]) {
            pending = which;
            pendingAt = now;
            return;
        }
        pool.play(ids[which], GAIN, GAIN, 1, 0, 1f);
    }

    /** The app's own taps (the phone's): each touch on its way to a screen's views, in that screen's window. */
    public interface Touches {
        void touch(Window w, MotionEvent e);
    }

    /**
     * Every screen of the app hooked as it opens: the setting read, the sounds loaded, and its window's keys (and its
     * touches, to touches; null for none) passed here before the screen has them.
     */
    public static void install(Application app, BooleanSupplier setting, Touches touches) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle state) {
                on = setting.getAsBoolean();
                warm(a);
                Window w = a.getWindow();
                Window.Callback cb = w.getCallback();
                if (cb != null && !(cb instanceof ButtonWindow)) w.setCallback(new ButtonWindow(w, cb, touches));
            }

            @Override public void onActivityStarted(Activity a) { }

            @Override public void onActivityResumed(Activity a) { }

            @Override public void onActivityPaused(Activity a) { }

            @Override public void onActivityStopped(Activity a) { }

            @Override public void onActivitySaveInstanceState(Activity a, Bundle out) { }

            @Override public void onActivityDestroyed(Activity a) { }
        });
    }
}
