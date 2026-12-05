package com.gathin.homefieldtv;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;

import com.gathin.homefieldtv.engine.Exec;

import java.util.Locale;

/**
 * How much of 07's look and motion this TV draws (Settings › Appearance › Performance: Automatic, Full or Light). Full is
 * the mock-ups' every touch. Two lighter tiers below it:
 *
 * <p>Light (the family's TCL: "We need everything to be faster on the TCL"): the screens drawn flat. No programme pictures
 * behind the guide's cells (the remote's own aside), the info card or the live rows: their own colour instead; no
 * shadows, glows, sheens or the page's big blurred picture and its colour changing as the remote moves (one flat colour,
 * the theme's); the frosted panels one opaque colour; cards don't grow as the remote lands on them (a white ring says
 * where it is); no trailer plays by itself and the carousel doesn't move on by itself or slide; pictures read smaller.
 * Automatic is Light on a small-memory TV (MemoryTier: an app memory limit of 192 MB or less, or Android's low-RAM word)
 * or where the frames were measured over LIGHT_MS. Light includes Lite.
 *
 * <p>Lite (Automatic on a weaker chip with memory to spare) keeps the look and the motion (cards lift, rows slide,
 * pictures cross-fade) but leaves out
 * what costs a slow graphics chip most: the cards' tilt in perspective and the sheen of light across them, the picture
 * drifting under a lifted card's frame, the frosted panels taking a new picture while the remote moves, and the page's
 * big blurred picture swapped while the remote moves (its colour cross-fades instead; the picture comes when the remote
 * rests). The drawing pieces read lite() as they draw (Card07, Ground, Frost), so a change shows at once.
 *
 * <p>Automatic is Lite on a weaker TV: a Mali-G52-class graphics chip (the TCL's), under 3 GB of memory, or frames
 * measured over 18 ms in the first seconds of moving (FrameStats tells it, once a build); else Full (the Google TV
 * Streamer). The chip's name is read once per firmware, off the main thread, and kept.
 *
 * <pre>
 *   Motion.load(context)        when the app starts (TvActivity), before any screen draws
 *   Motion.lite()               while drawing: the Lite tier is on
 *   Motion.set(context, LITE)   Settings' choice (AUTO, FULL, LITE)
 *   Motion.words()              what Automatic chose and why ("Lite: a Mali-G52 graphics chip"), for Settings and the log
 * </pre>
 */
final class Motion {
    private Motion() {}

    /** Settings' choices: Automatic, Full, Light (LITE its name in the code and the saved choice, from before Light). */
    static final int AUTO = 0, FULL = 1, LITE = 2, LIGHT = LITE;
    static final String[] NAMES = {"Automatic", "Full", "Light"};
    /** Frames measured slower than this (the median of the first seconds of moving) make Automatic Light. */
    static final float LIGHT_MS = 33f;
    /** Frames measured slower than this, the median of the first seconds of moving, make Automatic Lite. */
    static final float SLOW_MS = 18f;
    /** Less memory than this makes Automatic Lite. */
    static final long SMALL_RAM = 3L << 30;

    private static volatile boolean lite, light;
    private static int choice = AUTO;
    /** Why Automatic is Light ("" while it isn't): the memory, the frames measured. */
    private static volatile String lightWhy = "";
    /** The memory's part of it (MemoryTier.words), and frames measured over LIGHT_MS this build. */
    private static String memory = "";
    private static boolean slower;
    /** Why Automatic is Lite ("" while it is Full): the chip, the memory, the frames measured. */
    private static volatile String why = "";
    private static String gpu = "";
    private static long ram;
    private static boolean slow;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("motion", Context.MODE_PRIVATE);
    }

    /** Lite is on now (it is whenever Light is). */
    static boolean lite() {
        return lite;
    }

    /** Light is on now: the screens drawn flat (no programme pictures behind cells, shadows, glows or big pictures). */
    static boolean light() {
        return light;
    }

    /** Settings' choice: AUTO, FULL or LITE. */
    static int choice() {
        return choice;
    }

    /** The app starting: the choice, the chip's name (read once per firmware), the memory, a slow verdict kept. */
    static void load(Context c) {
        SharedPreferences p = prefs(c);
        choice = Math.max(AUTO, Math.min(LITE, p.getInt("choice", AUTO)));
        String fp = Build.FINGERPRINT == null ? "" : Build.FINGERPRINT;
        gpu = fp.equals(p.getString("gpu_for", null)) ? p.getString("gpu", "") : "";
        slow = p.getInt("slow_for", -1) == version(c);
        slower = p.getInt("slower_for", -1) == version(c);
        ram = totalRam(c);
        memory = com.gathin.homefieldtv.engine.MemoryTier.words(c);
        apply();
        if (gpu.isEmpty() && !Exec.inline) {
            Context app = c.getApplicationContext();
            Exec.io(() -> {
                String name = renderer();
                if (name == null) return;
                prefs(app).edit().putString("gpu", name).putString("gpu_for", fp).apply();
                Exec.main(() -> {
                    gpu = name;
                    apply();
                });
            });
        }
    }

    static void set(Context c, int v) {
        choice = Math.max(AUTO, Math.min(LITE, v));
        prefs(c).edit().putInt("choice", choice).apply();
        apply();
    }

    /**
     * FrameStats: the median frame time of the first seconds of moving (ms). Over SLOW_MS, Automatic turns Lite now and
     * for this build (a new one measures again); true when it did.
     */
    static boolean measured(Context c, float medianMs) {
        if (medianMs <= SLOW_MS || slow && (slower || medianMs <= LIGHT_MS)) return false;
        boolean was = lite, wasLight = light;
        slow = true;
        SharedPreferences.Editor e = prefs(c).edit().putInt("slow_for", version(c));
        // Over LIGHT_MS (the TCL's guide was 100 ms on Lite): Light, now and for this build.
        if (medianMs > LIGHT_MS) {
            slower = true;
            e.putInt("slower_for", version(c));
        }
        e.apply();
        apply();
        return lite && !was || light && !wasLight;
    }

    /** Whether the frames are still to be measured (Automatic, not Light yet, not measured over LIGHT_MS this build). */
    static boolean measuring() {
        return choice == AUTO && !light && !slower;
    }

    private static void apply() {
        String l = lightWhy(memory, slower);
        lightWhy = l;
        light = choice == LIGHT || choice == AUTO && !l.isEmpty();
        String w = autoWhy(gpu, ram, slow);
        why = w;
        lite = light || choice == LITE || choice == AUTO && !w.isEmpty();
    }

    /** Pure: why Automatic is Light with this memory (MemoryTier.words, "" for plenty) and frames measured over LIGHT_MS. */
    static String lightWhy(String memoryWords, boolean measuredSlower) {
        if (memoryWords != null && !memoryWords.isEmpty()) return memoryWords;
        if (measuredSlower) return "frames measured over " + Math.round(LIGHT_MS) + " ms";
        return "";
    }

    /** Pure: why Automatic is Lite on a TV with this chip, this memory (bytes, 0 unknown) and frames measured slow ("" Full). */
    static String autoWhy(String renderer, long totalRam, boolean measuredSlow) {
        if (weakGpu(renderer)) return "a " + renderer.trim() + " graphics chip";
        if (totalRam > 0 && totalRam < SMALL_RAM) return String.format(Locale.UK, "%.1f GB of memory", totalRam / (double) (1L << 30));
        if (measuredSlow) return "frames measured slow";
        return "";
    }

    /** Pure: a Mali-G52-class graphics chip (or older or smaller Mali): Mali-G52, G51, the T series, the 400s. */
    static boolean weakGpu(String renderer) {
        if (renderer == null) return false;
        String r = renderer.toLowerCase(Locale.ROOT).replace(" ", "");
        return r.contains("mali-g52") || r.contains("mali-g51") || r.contains("mali-t") || r.contains("mali-4");
    }

    /** Settings' and the log's words: the tier in use and, for Automatic, why ("Lite: a Mali-G52 graphics chip"). */
    static String words() {
        String w = why;
        if (choice == LIGHT) return "Light";
        if (choice == FULL) return "Full";
        if (light) return "Light: " + lightWhy;
        return lite ? "Lite: " + w : "Full";
    }

    /** What Automatic is on this TV, whatever is chosen: "Full", "Light (a 192 MB memory limit)", "Lite (a Mali-G52 graphics chip)". */
    static String autoWords() {
        String l = lightWhy(memory, slower);
        if (!l.isEmpty()) return "Light (" + l + ")";
        String w = autoWhy(gpu, ram, slow);
        return w.isEmpty() ? "Full" : "Lite (" + w + ")";
    }

    /** The memory log's short word: full, lite, light, auto-full, auto-lite or auto-light. */
    static String logWord() {
        return (choice == AUTO ? "auto-" : "") + (light ? "light" : lite ? "lite" : "full");
    }

    private static long totalRam(Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0;
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.totalMem;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static int version(Context c) {
        try {
            android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return (int) (Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode);
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException e) {
            return 0;
        }
    }

    /** The graphics chip's name (GL_RENDERER) from a tiny off-screen GL context; null when it can't be read. */
    private static String renderer() {
        EGLDisplay d = null;
        EGLContext ctx = null;
        EGLSurface s = null;
        try {
            d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (d == null || d == EGL14.EGL_NO_DISPLAY) return null;
            int[] v = new int[2];
            if (!EGL14.eglInitialize(d, v, 0, v, 1)) return null;
            int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE};
            EGLConfig[] configs = new EGLConfig[1];
            int[] n = new int[1];
            if (!EGL14.eglChooseConfig(d, attrs, 0, configs, 0, 1, n, 0) || n[0] < 1) return null;
            ctx = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            s = EGL14.eglCreatePbufferSurface(d, configs[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT || s == null || s == EGL14.EGL_NO_SURFACE) return null;
            if (!EGL14.eglMakeCurrent(d, s, s, ctx)) return null;
            String name = GLES20.glGetString(GLES20.GL_RENDERER);
            return name == null ? null : name.trim();
        } catch (RuntimeException | LinkageError e) {
            return null;
        } finally {
            try {
                if (d != null && d != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (s != null && s != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(d, s);
                    if (ctx != null && ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(d, ctx);
                }
            } catch (RuntimeException | LinkageError ignored) {
                // gone already
            }
        }
    }

    // ---- tests -------------------------------------------------------------------------------------------------------

    /** Tests and previews: Lite (or Full) at once, Light off (nothing kept). */
    static void force(boolean on) {
        choice = on ? LITE : FULL;
        lite = on;
        light = false;
    }

    /** Tests and previews: Light (and so Lite) at once, or Full (as Settings' choice, nothing kept). */
    static void forceLight(boolean on) {
        choice = on ? LIGHT : FULL;
        lite = on;
        light = on;
    }

    /** Tests: as a fresh start would see this chip and memory (the app's memory limit plenty). */
    static void pretend(String renderer, long totalRam, boolean measuredSlow) {
        choice = AUTO;
        gpu = renderer == null ? "" : renderer;
        ram = totalRam;
        slow = measuredSlow;
        slower = false;
        memory = "";
        apply();
    }

    /** Tests: as a fresh start would see the app's memory limit (MemoryTier.words, "" plenty) and frames over LIGHT_MS. */
    static void pretendMemory(String memoryWords, boolean measuredSlower) {
        memory = memoryWords == null ? "" : memoryWords;
        slower = measuredSlower;
        apply();
    }
}
