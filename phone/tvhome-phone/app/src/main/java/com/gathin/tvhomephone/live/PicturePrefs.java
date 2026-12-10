package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PicChoice;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › Appearance › Programme pictures, and the pictures chosen by hand (Change picture), kept on this phone, as
 * Homefield TV keeps its own: which pictures the family prefers (PicChoice.Prefs: a preset or their own order of the
 * sources; Automatic as it comes) in the "pictures" preferences, and each programme's or show's own picture
 * (PicChoice.Choices) in the app's files (live/picture-choices.tsv, read once off the main thread, written after a change).
 */
final class PicturePrefs {
    private PicturePrefs() {}

    private static volatile PicChoice.Prefs prefs;
    private static final PicChoice.Choices CHOICES = new PicChoice.Choices();
    private static volatile boolean loaded;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "picture-choices");
        t.setDaemon(true);
        return t;
    });

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("pictures", Context.MODE_PRIVATE);
    }

    /** Which pictures the family prefers (read once). */
    static PicChoice.Prefs prefs(Context c) {
        PicChoice.Prefs p = prefs;
        if (p != null) return p;
        if (c == null) return PicChoice.Prefs.DEFAULT;
        SharedPreferences s = sp(c);
        p = PicChoice.Prefs.of(s.getInt("preset", PicChoice.AUTO), s.getString("order", ""));
        prefs = p;
        return p;
    }

    static void setPrefs(Context c, PicChoice.Prefs p) {
        prefs = p;
        sp(c).edit().putInt("preset", p.preset).putString("order", p.preset == PicChoice.CUSTOM ? p.orderString() : "").apply();
    }

    /** The pictures chosen by hand, read from their file the first time (a worker's thread first). */
    static PicChoice.Choices choices(Context c) {
        if (!loaded) {
            synchronized (CHOICES) {
                if (!loaded) {
                    if (c != null) CHOICES.load(file(c), System.currentTimeMillis());
                    loaded = true;
                }
            }
        }
        return CHOICES;
    }

    static boolean loaded() {
        return loaded;
    }

    /** Written to their file, off the main thread (at once under test). */
    static void save(Context c) {
        Context app = c.getApplicationContext();
        if (ProgArt.UNDER_TEST) CHOICES.save(file(app));
        else IO.execute(() -> CHOICES.save(file(app)));
    }

    /** Tests: as a new start has it. */
    static void forgetForTests() {
        prefs = null;
        loaded = false;
        CHOICES.clear();
    }

    private static File file(Context c) {
        File dir = new File(c.getApplicationContext().getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, "picture-choices.tsv");
    }
}
