package com.gathin.homefieldtv.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PicChoice;
import com.gathin.homefieldtv.engine.Exec;

import java.io.File;

/**
 * Settings › Appearance › Programme pictures, and the pictures chosen by hand (Change picture), kept on this TV:
 * which pictures the family prefers (PicChoice.Prefs: a preset or their own order of the sources, "pic_preset" and
 * "pic_order" in Look's preferences; Automatic as it comes), and each programme's or show's own picture (PicChoice.Choices,
 * in the app's files: live/picture-choices.tsv, read once off the main thread, written after each change).
 */
public final class PicturePrefs {
    private PicturePrefs() {}

    private static volatile PicChoice.Prefs prefs;
    private static final PicChoice.Choices choices = new PicChoice.Choices();
    private static volatile boolean loaded;

    /** Which pictures the family prefers (read once). */
    public static PicChoice.Prefs prefs(Context c) {
        PicChoice.Prefs p = prefs;
        if (p != null) return p;
        SharedPreferences sp = Look.prefs(c);
        p = PicChoice.Prefs.of(sp.getInt("pic_preset", PicChoice.AUTO), sp.getString("pic_order", ""));
        prefs = p;
        return p;
    }

    /** A preference kept (a preset, or CUSTOM with its order). */
    public static void setPrefs(Context c, PicChoice.Prefs p) {
        prefs = p;
        Look.prefs(c).edit().putInt("pic_preset", p.preset).putString("pic_order", p.preset == PicChoice.CUSTOM ? p.orderString() : "")
                .apply();
    }

    /** The pictures chosen by hand, read from their file the first time (a look-up's thread, or the main thread's first ask). */
    public static PicChoice.Choices choices(Context c) {
        if (!loaded) {
            synchronized (choices) {
                if (!loaded) {
                    choices.load(file(c), System.currentTimeMillis());
                    loaded = true;
                }
            }
        }
        return choices;
    }

    /** Whether the chosen pictures were read (a screen drawing never reads the file itself). */
    public static boolean loaded() {
        return loaded;
    }

    /** The chosen pictures written to their file, off the main thread. */
    public static void save(Context c) {
        Context app = c.getApplicationContext();
        if (Exec.inline) {
            choices.save(file(app));
            return;
        }
        Exec.io(() -> choices.save(file(app)));
    }

    /** Tests: as a new start has it (nothing chosen read yet, the preference read again). */
    public static void forgetForTests() {
        prefs = null;
        loaded = false;
        choices.clear();
    }

    private static File file(Context c) {
        File dir = new File(c.getApplicationContext().getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, "picture-choices.tsv");
    }
}
