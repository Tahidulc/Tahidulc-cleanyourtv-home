package com.gathin.homefieldtv.engine;

import android.app.ActivityManager;
import android.content.Context;

/**
 * Whether this TV gives the app little memory: Android's own word for it (ActivityManager.isLowRamDevice), or an app
 * memory limit (its memoryClass, the Java heap the app may use) of SMALL_MB or less. The TCL 98C805K's is 192 MB with
 * about 150 MB free on the TV; the Google TV Streamer's 384. Read once a process and kept.
 *
 * <p>What it changes: Motion's Automatic is Light (the screens drawn flat), the player's buffer is Small unless the family
 * chose one (PlayerPrefs.buffer), and the catalogue is not held in memory, only its index (Catalog's lean store).
 *
 * <pre>
 *   MemoryTier.small(context)      the TV is a small-memory one
 *   MemoryTier.words(context)      why ("a 192 MB memory limit", "a low-memory TV"), "" when it isn't
 *   MemoryTier.pretend(192, true)  tests: as the TCL; forget() reads Android's values again
 * </pre>
 */
public final class MemoryTier {
    private MemoryTier() {}

    /** An app memory limit (MB) at or under this is a small-memory TV. */
    public static final int SMALL_MB = 192;
    /**
     * Below this a memoryClass is not a real TV's (no Android TV gives an app under 64 MB; the JVM's stand-in for tests
     * says 16): taken as unknown.
     */
    static final int REAL_MB = 64;

    private static volatile int memoryClass = -1;
    private static volatile boolean lowRam;
    private static volatile boolean pretended;

    private static void read(Context c) {
        if (memoryClass >= 0 || pretended) return;
        int mc = 0;
        boolean low = false;
        try {
            ActivityManager am = (ActivityManager) c.getApplicationContext().getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                mc = am.getMemoryClass();
                low = am.isLowRamDevice();
            }
        } catch (RuntimeException e) {
            // unknown: not small
        }
        lowRam = low;
        memoryClass = mc;
    }

    /** The app's memory limit in MB as Android gives it (0 unknown). */
    public static int memoryClass(Context c) {
        read(c);
        return memoryClass;
    }

    /** Whether this is a small-memory TV (isLowRamDevice, or a memory limit of SMALL_MB or less). */
    public static boolean small(Context c) {
        read(c);
        return small(memoryClass, lowRam);
    }

    /** Pure: a TV of this memory limit (MB, 0 unknown) and Android's low-RAM word is a small-memory one. */
    public static boolean small(int memoryClassMb, boolean lowRamDevice) {
        return lowRamDevice || memoryClassMb >= REAL_MB && memoryClassMb <= SMALL_MB;
    }

    /** Why it is small ("a 192 MB memory limit", "a low-memory TV"), "" when it isn't. */
    public static String words(Context c) {
        read(c);
        if (lowRam) return "a low-memory TV";
        if (small(memoryClass, false)) return "a " + memoryClass + " MB memory limit";
        return "";
    }

    /** Tests: as a TV with this memory limit (MB) and low-RAM word; memoryClassMb below 0 forgets (read again). */
    public static void pretend(int memoryClassMb, boolean lowRamDevice) {
        if (memoryClassMb < 0) {
            forget();
            return;
        }
        pretended = true;
        memoryClass = memoryClassMb;
        lowRam = lowRamDevice;
    }

    /** Tests: read again from Android (a test that set ShadowActivityManager's values). */
    public static void forget() {
        pretended = false;
        memoryClass = -1;
        lowRam = false;
    }
}
