package com.gathin.homefieldtv.captions;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The offline English speech model for automatic subtitles where the TV has no recogniser of its own: Vosk's small
 * US English model (Apache 2.0), fetched once when the family agrees, unpacked into the app's own storage and kept
 * there. Only the model is fetched; nothing about what is watched is sent anywhere. In memory there is one of it, kept
 * from one channel to the next and let go when it is not being used and the app is in the background or short of memory.
 */
public final class VoskModel {
    private VoskModel() {}

    public static final String NAME = "vosk-model-small-en-us-0.15";
    static final String URL = "https://alphacephei.com/vosk/models/" + NAME + ".zip";
    /** Its download, for the line asking first; and the room it takes once unpacked. */
    public static final int SIZE_MB = 40, UNPACKED_MB = 70;

    /** How the fetch goes, on the main thread. */
    public interface Progress {
        void progress(int percent);

        void done(boolean ok);
    }

    private static volatile boolean fetching;

    public static File dir(Context c) {
        return new File(c.getFilesDir(), "captions/" + NAME);
    }

    public static boolean ready(Context c) {
        return valid(dir(c));
    }

    public static boolean fetching() {
        return fetching;
    }

    // ---- the model in memory -------------------------------------------------------------------------------------

    /** Kept loaded this long after the last one to use it let go, so the next channel starts at once. */
    private static final long KEEP_MS = 60_000;
    private static final Object LOCK = new Object();
    private static org.vosk.Model loaded;
    private static int users;
    private static boolean hooked, warming;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LET_GO = VoskModel::trim;

    /**
     * The model in memory: one for the whole app, loaded the first time (slow: a second or more, never the main
     * thread) and shared by whoever asks next. Each use() is ended with done().
     */
    static org.vosk.Model use(Context c) throws IOException {
        Context app = c.getApplicationContext();
        hook(app);
        synchronized (LOCK) {
            MAIN.removeCallbacks(LET_GO);
            if (loaded == null) loaded = new org.vosk.Model(dir(app).getAbsolutePath());
            users++;
            return loaded;
        }
    }

    /** A use ended: the model stays a while for the next (another channel), then goes. */
    static void done() {
        synchronized (LOCK) {
            if (users > 0) users--;
            if (users == 0) {
                MAIN.removeCallbacks(LET_GO);
                MAIN.postDelayed(LET_GO, KEEP_MS);
            }
        }
    }

    /** The model loaded ahead of its first use (as a channel starts with automatic subtitles on), off the main thread. */
    public static void warm(Context c) {
        Context app = c.getApplicationContext();
        synchronized (LOCK) {
            if (loaded != null || warming || !ready(app)) return;
            warming = true;
        }
        Thread t = new Thread(() -> {
            try {
                use(app);
                done();
            } catch (IOException | RuntimeException | LinkageError ignored) {
                // whoever needs it will find out
            } finally {
                synchronized (LOCK) {
                    warming = false;
                }
            }
        }, "captions-warm");
        t.setDaemon(true);
        t.start();
    }

    /** The model out of memory when no one is using it (the app in the background, memory short, subtitles off). */
    public static void trim() {
        synchronized (LOCK) {
            MAIN.removeCallbacks(LET_GO);
            if (users > 0 || loaded == null) return;
            try {
                loaded.close();
            } catch (RuntimeException ignored) {
                // gone already
            }
            loaded = null;
        }
    }

    static boolean inMemory() {
        synchronized (LOCK) {
            return loaded != null;
        }
    }

    /** Once: the app going to the background or running short of memory lets the model go. */
    private static void hook(Context app) {
        synchronized (LOCK) {
            if (hooked) return;
            hooked = true;
        }
        try {
            app.registerComponentCallbacks(new android.content.ComponentCallbacks2() {
                @Override public void onTrimMemory(int level) {
                    // Running low while on screen, or no longer on screen at all.
                    if (level >= TRIM_MEMORY_RUNNING_LOW) trim();
                }

                @Override public void onConfigurationChanged(@androidx.annotation.NonNull android.content.res.Configuration c) { }

                @Override public void onLowMemory() {
                    trim();
                }
            });
        } catch (RuntimeException ignored) {
            // it is let go a minute after its last use all the same
        }
    }

    /** Pure: whether a folder holds a whole model (its acoustic model and its settings). */
    static boolean valid(File d) {
        return new File(d, "am/final.mdl").isFile() && new File(d, "conf/mfcc.conf").isFile();
    }

    /** Fetches and unpacks the model (once at a time); told how it goes on the main thread. */
    public static void download(Context c, Progress p) {
        Context app = c.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        if (fetching) return;
        fetching = true;
        new Thread(() -> {
            boolean ok = false;
            File zip = new File(app.getCacheDir(), NAME + ".zip.part");
            File tmp = new File(app.getFilesDir(), "captions/.unpacking");
            try {
                fetch(zip, percent -> main.post(() -> p.progress(percent)));
                deleteAll(tmp);
                try (InputStream in = new FileInputStream(zip)) {
                    unzip(in, tmp);
                }
                File inside = new File(tmp, NAME);
                File from = valid(inside) ? inside : valid(tmp) ? tmp : null;
                if (from != null) {
                    File to = dir(app);
                    deleteAll(to);
                    File parent = to.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("no room");
                    ok = from.renameTo(to) && valid(to);
                }
            } catch (IOException | RuntimeException ignored) {
                // told below
            } finally {
                if (!zip.delete()) zip.deleteOnExit();
                deleteAll(tmp);
                fetching = false;
            }
            boolean done = ok;
            main.post(() -> p.done(done));
        }, "captions-model").start();
    }

    private interface Percent {
        void at(int percent);
    }

    private static void fetch(File to, Percent p) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(URL).openConnection();
        try {
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            c.setRequestProperty("User-Agent", "Homefield");
            if (c.getResponseCode() != 200) throw new IOException("fetch said " + c.getResponseCode());
            long total = c.getContentLengthLong();
            File parent = to.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("no room");
            try (InputStream in = new BufferedInputStream(c.getInputStream()); OutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[64 * 1024];
                long got = 0;
                int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                    if (got > 200L * 1024 * 1024) throw new IOException("too big");
                    int pct = total > 0 ? (int) (got * 100 / total) : -1;
                    if (pct != last) {
                        last = pct;
                        p.at(pct);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
    }

    /** Pure Java: a zip unpacked into a folder, refusing any entry that would land outside it. */
    static void unzip(InputStream in, File into) throws IOException {
        String root = into.getCanonicalPath() + File.separator;
        if (!into.isDirectory() && !into.mkdirs()) throw new IOException("no room");
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(in))) {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            while ((e = z.getNextEntry()) != null) {
                File f = new File(into, e.getName());
                String path = f.getCanonicalPath();
                if (!path.startsWith(root)) throw new IOException("an entry outside the folder");
                if (e.isDirectory()) {
                    if (!f.isDirectory() && !f.mkdirs()) throw new IOException("no room");
                    continue;
                }
                File parent = f.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("no room");
                try (OutputStream out = new FileOutputStream(f)) {
                    int n;
                    while ((n = z.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
        }
    }

    static void deleteAll(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        if (!f.delete()) f.deleteOnExit();
    }
}
